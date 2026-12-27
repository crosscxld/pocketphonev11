package com.example.phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import javax.sound.sampled.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;
import java.util.concurrent.*;

public class Call {
    public enum State { IDLE, CALLING, RINGING, ACTIVE }
    public static volatile State state = State.IDLE;
    public static volatile String peer;
    public static volatile boolean muted;
    public static volatile boolean camera = true;
    private static Perspective oldView;
    private static volatile boolean encoding;
    private static int vw, vh;
    private static double due;
    private static boolean hasVideo;
    private static final Identifier VIDEO = Identifier.of("pocketphone", "video");
    private static final AudioFormat FORMAT = new AudioFormat(16000, 16, 1, true, false);
    private static final BlockingQueue<byte[]> SPEAKER = new ArrayBlockingQueue<>(10);

    public static void dial(String name) {
        if (state != State.IDLE) return;
        peer = name;
        state = State.CALLING;
        Net.send("ring", name, "");
    }

    public static void accept() {
        if (state != State.RINGING) return;
        Net.send("accept", peer, "");
        begin();
    }

    public static void hangup() {
        if (peer != null) Net.send("hangup", peer, "");
        end();
    }

    public static void end() {
        if (oldView != null) MinecraftClient.getInstance().options.setPerspective(oldView);
        oldView = null;
        state = State.IDLE;
        peer = null;
        hasVideo = false;
        muted = false;
        SPEAKER.clear();
        PhoneScreen.refresh();
    }

    public static void signal(String type, String from, String data) {
        if (type.equals("ring")) {
            if (state != State.IDLE) { Net.send("hangup", from, ""); return; }
            peer = from;
            state = State.RINGING;
            PhoneMod.notify("Incoming video call", from + " - open your phone");
            PhoneScreen.refresh();
        } else if (!from.equals(peer)) {
            return; // ignore anyone who is not in this call
        } else if (type.equals("accept") && state == State.CALLING) {
            begin();
        } else if (type.equals("hangup")) {
            end();
        } else if (type.equals("video") && state == State.ACTIVE) {
            show(data);
        }
    }

    // Mic and speaker only open once both sides have agreed to the call
    private static void begin() {
        state = State.ACTIVE;
        SPEAKER.clear();
        muted = Store.data.startMuted;
        camera = !Store.data.startVideoOff;
        oldView = MinecraftClient.getInstance().options.getPerspective();
        applyView();
        String with = peer;
        thread(() -> {
            try (TargetDataLine mic = openMic()) {
                mic.open(FORMAT);
                mic.start();
                byte[] buf = new byte[1280];
                while (state == State.ACTIVE && with.equals(peer)) {
                    int n = mic.read(buf, 0, buf.length);
                    volume(buf, n, Store.data.micVolume);
                    if (!muted && state == State.ACTIVE && with.equals(peer))
                        Net.send("audio", with, Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buf, n)));
                }
            } catch (Exception e) {
                MinecraftClient.getInstance().execute(() -> PhoneMod.notify("Microphone unavailable", "Check your system settings"));
            }
        });
        thread(() -> {
            try (SourceDataLine out = AudioSystem.getSourceDataLine(FORMAT)) {
                out.open(FORMAT, 6400);
                out.start();
                while (state == State.ACTIVE && with.equals(peer)) {
                    byte[] b = SPEAKER.poll(100, TimeUnit.MILLISECONDS);
                    if (b != null) {
                        volume(b, b.length, Store.data.speakerVolume);
                        out.write(b, 0, b.length & ~1);
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        PhoneScreen.refresh();
    }

    private static void thread(Runnable r) {
        Thread t = new Thread(r, "phone-audio");
        t.setDaemon(true);
        t.start();
    }

    public static void hear(String from, String data) {
        if (state != State.ACTIVE || !from.equals(peer)) return;
        byte[] sound = Base64.getDecoder().decode(data);
        while (!SPEAKER.offer(sound)) SPEAKER.poll();
    }

    public static void flip() {
        Store.data.selfie = !Store.data.selfie;
        Store.save();
        if (state == State.ACTIVE) applyView();
    }

    // The video is your own screen, so flipping also changes your view
    private static void applyView() {
        MinecraftClient.getInstance().options.setPerspective(
                Store.data.selfie ? Perspective.THIRD_PERSON_FRONT : Perspective.FIRST_PERSON);
    }

    private static TargetDataLine openMic() throws LineUnavailableException {
        for (Mixer.Info info : AudioSystem.getMixerInfo())
            if (info.getName().equals(Store.data.mic)) {
                try { return AudioSystem.getTargetDataLine(FORMAT, info); }
                catch (IllegalArgumentException ignored) { }
            }
        return AudioSystem.getTargetDataLine(FORMAT);
    }

    public static java.util.List<String> microphones() {
        java.util.List<String> names = new java.util.ArrayList<>();
        names.add("");
        for (Mixer.Info info : AudioSystem.getMixerInfo())
            if (AudioSystem.getMixer(info).isLineSupported(new DataLine.Info(TargetDataLine.class, FORMAT)))
                names.add(info.getName());
        return names;
    }

    private static void volume(byte[] b, int n, int percent) {
        if (percent == 100) return;
        for (int i = 0; i + 1 < n; i += 2) {
            int v = (short) ((b[i] & 255) | (b[i + 1] << 8));
            v = Math.max(-32768, Math.min(32767, v * percent / 100));
            b[i] = (byte) v;
            b[i + 1] = (byte) (v >> 8);
        }
    }

    /** Sends your game view at the chosen frame rate (20 per second at most). */
    public static void tick(MinecraftClient mc) {
        if (state != State.ACTIVE || !camera || mc.world == null || mc.currentScreen != null || PhoneScreen.held != null) return; // never film the phone
        due += Store.data.fps / 20.0;
        if (due < 1) return;
        due %= 1;
        if (encoding) return; // skip a frame instead of falling behind
        encoding = true;
        String to = peer;
        int w = Store.data.quality == 0 ? 160 : Store.data.quality == 1 ? 256 : 320, h = w * 9 / 16;
        ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), img -> {
            BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            try (img) {
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++)
                        small.setRGB(x, y, img.getColorArgb(x * img.getWidth() / w, y * img.getHeight() / h));
            }
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    if (state == State.ACTIVE && to.equals(peer)) Net.send("video", to, encode(small));
                } finally {
                    encoding = false;
                }
            });
        });
    }

    public static String encode(BufferedImage img) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "jpg", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            return "";
        }
    }

    /** Turns a received JPEG into a texture. Returns its size, or null if it can't be read. */
    public static int[] texture(Identifier id, String data) {
        try {
            BufferedImage in = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(data)));
            if (in == null || in.getWidth() > 640 || in.getHeight() > 640) return null;
            return upload(id, in);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    public static int[] upload(Identifier id, BufferedImage in) {
        NativeImage img = new NativeImage(in.getWidth(), in.getHeight(), false);
        for (int y = 0; y < in.getHeight(); y++)
            for (int x = 0; x < in.getWidth(); x++) img.setColorArgb(x, y, in.getRGB(x, y));
        MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(() -> "phone", img));
        return new int[]{in.getWidth(), in.getHeight()};
    }

    private static void show(String data) {
        int[] size = texture(VIDEO, data);
        hasVideo = size != null;
        if (hasVideo) { vw = size[0]; vh = size[1]; }
    }

    public static void draw(DrawContext c, int x, int y, int w, int h) {
        c.fill(x, y, x + w, y + h, 0xFF000000);
        if (hasVideo) c.drawTexture(RenderPipelines.GUI_TEXTURED, VIDEO, x, y, 0, 0, w, h, vw, vh, vw, vh);
    }
}

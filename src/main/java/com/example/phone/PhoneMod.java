package com.example.phone;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class PhoneMod implements ClientModInitializer {
    private static int shot = -1;
    private static boolean oldHud;
    private static Perspective oldView;

    public static void notify(String title, String body) {
        if (!Store.data.popups || Store.data.dnd) return;
        SystemToast.add(MinecraftClient.getInstance().getToastManager(), SystemToast.Type.PERIODIC_NOTIFICATION,
                Text.literal(title), Text.literal(body));
    }

    public static KeyBinding useKey;

    public static void takePhoto() { takePhoto(0); }

    public static void takePhoto(int seconds) {
        PhoneScreen.held = null;
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(null);
        oldHud = mc.options.hudHidden;
        oldView = mc.options.getPerspective();
        mc.options.setPerspective(Store.data.selfie ? Perspective.THIRD_PERSON_FRONT : Perspective.FIRST_PERSON);
        mc.options.hudHidden = true;
        shot = 10 + seconds * 20;
    }

    private static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(name, InputUtil.Type.KEYSYM, code, KeyBinding.Category.MISC));
    }

    @Override
    public void onInitializeClient() {
        KeyBinding open = key("Open Phone", GLFW.GLFW_KEY_P);
        KeyBinding hang = key("Phone: Hang Up", GLFW.GLFW_KEY_H);
        KeyBinding flip = key("Phone: Flip Camera", GLFW.GLFW_KEY_J);
        useKey = key("Phone: Use Phone / Play", GLFW.GLFW_KEY_LEFT_ALT);
        Net.start();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (open.wasPressed()) {
                if (PhoneScreen.held != null) PhoneScreen.held = null; // put it away
                else mc.setScreen(new PhoneScreen());
            }
            while (useKey.wasPressed()) if (PhoneScreen.held != null) mc.setScreen(PhoneScreen.held);
            if (mc.world == null) PhoneScreen.held = null;
            while (hang.wasPressed()) {
                if (Clock.ringing()) Clock.quiet();
                else if (Call.state != Call.State.IDLE) Call.hangup();
            }
            while (flip.wasPressed()) Call.flip();
            Call.tick(mc);
            Share.tick(mc);
            Clock.tick(mc);
            if (shot < 0) return;
            if (shot == 0) {
                ScreenshotRecorder.saveScreenshot(mc.runDirectory, mc.getFramebuffer(), msg -> { }); // no chat line
                mc.options.hudHidden = oldHud;
                mc.options.setPerspective(oldView);
                notify("Camera", "Photo saved");
            }
            shot--;
        });

        HudElementRegistry.addLast(Identifier.of("pocketphone", "sharing"), (c, counter) -> {
            if (Share.with != null) c.drawTextWithShadow(MinecraftClient.getInstance().textRenderer,
                    "Sharing location with " + Share.with, 6, 90, 0xFF6CFF6C);
        });

        // The phone stays on screen while you play normally
        HudElementRegistry.addLast(Identifier.of("pocketphone", "held"), (c, counter) -> {
            if (PhoneScreen.held != null && MinecraftClient.getInstance().currentScreen == null) {
                PhoneScreen.held.renderBackground(c, -1, -1, 0);
                PhoneScreen.held.render(c, -1, -1, 0);
            }
        });

        // Small call window in the corner so you can keep playing
        HudElementRegistry.addLast(Identifier.of("pocketphone", "call"), (c, counter) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (Call.state != Call.State.ACTIVE || mc.currentScreen != null) return;
            int w = new int[]{96, 128, 176}[Store.data.callSize], h = w * 9 / 16;
            int corner = Store.data.callCorner; // 0 top left, 1 top right, 2 bottom left, 3 bottom right
            int x = corner % 2 == 0 ? 6 : c.getScaledWindowWidth() - w - 6;
            int y = corner < 2 ? 6 : c.getScaledWindowHeight() - h - 60;
            Call.draw(c, x, y, w, h);
            c.drawTextWithShadow(mc.textRenderer, Call.peer + (Call.muted ? " (muted)" : ""), x, y + h + 2, 0xFFFFFFFF);
        });
    }
}

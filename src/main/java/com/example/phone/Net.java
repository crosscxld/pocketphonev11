package com.example.phone;

import com.google.gson.*;
import net.minecraft.client.MinecraftClient;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class Net {
    public static volatile Set<String> online = Set.of();
    public static volatile boolean connected;
    private static volatile Socket socket;
    private static final ThreadPoolExecutor OUT = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(100), r -> { Thread t = new Thread(r, "phone-send"); t.setDaemon(true); return t; },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    public static void start() {
        Thread t = new Thread(() -> {
            while (true) {
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(Store.data.host, Store.data.port), 5000);
                    socket = s;
                    JsonObject hello = json("hello", null);
                    hello.addProperty("name", MinecraftClient.getInstance().getSession().getUsername());
                    hello.addProperty("key", Store.data.code);
                    write(s, hello);
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    String line;
                    while ((line = in.readLine()) != null) handle(JsonParser.parseString(line).getAsJsonObject());
                } catch (Exception ignored) { }
                connected = false;
                online = Set.of();
                socket = null;
                MinecraftClient.getInstance().execute(Call::end);
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            }
        }, "phone-receive");
        t.setDaemon(true);
        t.start();
    }

    public static void reconnect() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }

    private static JsonObject json(String type, String to) {
        JsonObject o = new JsonObject();
        o.addProperty("t", type);
        if (to != null) o.addProperty("to", to);
        return o;
    }

    private static synchronized void write(Socket s, JsonObject o) throws IOException {
        s.getOutputStream().write((o + "\n").getBytes(StandardCharsets.UTF_8));
    }

    public static void send(String type, String to, String data) {
        Socket s = socket;
        if (s == null) return;
        JsonObject o = json(type, to);
        o.addProperty("data", data);
        OUT.execute(() -> {
            try { write(s, o); } catch (IOException ignored) { }
        });
    }

    private static void handle(JsonObject o) {
        String type = o.get("t").getAsString();
        if (type.equals("online")) {
            Set<String> names = new TreeSet<>();
            o.getAsJsonArray("names").forEach(n -> names.add(n.getAsString()));
            names.remove(MinecraftClient.getInstance().getSession().getUsername());
            online = names;
            connected = true;
        }
        String from = o.has("from") ? o.get("from").getAsString() : "";
        String data = o.has("data") ? o.get("data").getAsString() : "";
        if (type.equals("audio")) { Call.hear(from, data); return; }

        MinecraftClient.getInstance().execute(() -> {
            switch (type) {
                case "online" -> {
                    if (Call.peer != null && !online.contains(Call.peer)) Call.end();
                    PhoneScreen.refresh();
                }
                case "msg" -> {
                    Store.chat(from, "< " + data);
                    PhoneMod.notify("Message from " + from, data);
                }
                case "post" -> {
                    try {
                        Store.Post p = new Gson().fromJson(data, Store.Post.class);
                        if (p == null || p.image == null) return;
                        p.from = from; // the relay says who sent it, not the post
                        Store.post(p);
                        PhoneMod.notify("Snapgram", from + (p.story ? " added a story" : " posted a photo"));
                    } catch (JsonParseException ignored) { }
                    PhoneScreen.refresh();
                }
                case "ring", "accept", "hangup", "video" -> Call.signal(type, from, data);
                case "like" -> PhoneMod.notify("Snapgram", from + " liked your post");
                case "loc" -> Share.receive(from, data);
                case "unloc" -> Share.FRIENDS.remove(from);
                default -> { }
            }
        });
    }
}

package com.example.phone;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;
import java.util.*;

/** Everything here is saved to config/pocketphone.json. */
public class Store {
    public static class Post { public String from, image, caption, name, bio, avatar; public int color; public boolean story; public long time; }
    public List<Post> stories = new ArrayList<>();
    public int casePattern, wallStyle;
    public boolean thickCase, appNames = true;

    public String host = "localhost", code = "changeme", waypoint;
    public int port = 25599;
    public Map<String, List<String>> chats = new LinkedHashMap<>();
    public Set<String> liked = new HashSet<>();
    public List<Post> posts = new ArrayList<>();

    // settings
    public int frame, wallpaper, side = 0, fps = 15, quality = 1, micVolume = 100, speakerVolume = 100;
    public int callCorner = 1, callSize = 1;
    public boolean clock24 = true, popups = true, dnd, selfie, startMuted, startVideoOff;
    public String mic = "", wallpaperPhoto = "";
    public String passcode = "";
    public boolean snapDark;
    public static class Alarm { public int hour, minute; public boolean on = true; }
    public List<Alarm> alarms = new ArrayList<>();
    public List<String> notes = new ArrayList<>();

    // profile
    public String displayName = "", bio = "", avatar = "";
    public int nameColor;

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("pocketphone.json");
    public static Store data = load();

    private static Store load() {
        try {
            if (Files.exists(FILE)) return new Gson().fromJson(Files.readString(FILE), Store.class);
        } catch (Exception e) {
            try { Files.copy(FILE, FILE.resolveSibling("pocketphone.broken.json"), StandardCopyOption.REPLACE_EXISTING); }
            catch (Exception ignored) { }
        }
        return new Store();
    }

    public static void save() {
        try { Files.writeString(FILE, new Gson().toJson(data)); }
        catch (Exception e) { e.printStackTrace(); }
    }

    public static void chat(String who, String line) {
        data.chats.computeIfAbsent(who, k -> new ArrayList<>()).add(line);
        save();
    }

    public static void post(Post p) {
        if (p.story) {
            p.time = System.currentTimeMillis();
            data.stories.add(0, p);
            while (data.stories.size() > 15) data.stories.remove(data.stories.size() - 1);
            save();
            return;
        }
        data.posts.add(0, p);
        while (data.posts.size() > 30) data.posts.remove(data.posts.size() - 1);
        save();
    }
}

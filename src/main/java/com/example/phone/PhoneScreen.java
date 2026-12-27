package com.example.phone;

import com.google.gson.Gson;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.EditBoxWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

public class PhoneScreen extends Screen {
    private enum App { HOME, CONTACTS, CHAT, CALL_LIST, CALL, CAMERA, PHOTOS, PHOTO, FEED, PROFILE, SETTINGS, RELAY, MAPS, CLOCK, LOCK, NOTES, CALC, FRIENDS, ME, GAMES, COMPOSE, STORY }
    private static final int W = 164, H = 236;
    private static final String[] FRAMES = {"Netherite", "Iron", "Gold", "Diamond", "Amethyst", "Obsidian", "Rose", "Emerald", "Lapis"};
    private static final int[] FRAME_COLORS = {0xFF3B3437, 0xFFC9C9C9, 0xFFE8B830, 0xFF4FD6D0, 0xFF9A6FD6, 0xFF241A33, 0xFFF29CB7, 0xFF2FBF71, 0xFF2A55B8};
    private static final String[] WALLS = {"Night", "Grass", "Nether", "Ocean", "End", "Sunset", "Midnight", "Rose", "Mint", "Graphite"};
    private static final int[] WALL_COLORS = {0xFF1D2440, 0xFF35602B, 0xFF5A1E1E, 0xFF15506E, 0xFF2B1B3D, 0xFF4A2A6A, 0xFF05060F, 0xFFB0486A, 0xFF2E8C7A, 0xFF4A4A52};
    private static final int[] NAME_COLORS = {0xFFFFFFFF, 0xFFFF8AC0, 0xFF7FD4FF, 0xFF8CFF8C, 0xFFFFD75E};
    private static final String[] APP_NAMES = {"Chat", "Call", "Camera", "Photos", "Snapgram", "Maps", "Clock", "Settings", "Notes", "Calc", "Friends", "Games"};
    private static final App[] APPS = {App.CONTACTS, App.CALL_LIST, App.CAMERA, App.PHOTOS, App.FEED, App.MAPS, App.CLOCK, App.SETTINGS, App.NOTES, App.CALC, App.FRIENDS, App.GAMES};
    private static final int[] WALL_BOTTOM = {0xFF6D4C8F, 0xFF9CCB6B, 0xFFE06A3B, 0xFF4FC3C7, 0xFFB36AD1, 0xFFF28C50, 0xFF1C2A55, 0xFFF4B6C2, 0xFFB8EBC9, 0xFF121216};

    private static boolean unlocked;
    private boolean pulling, keypad;
    private double pull;
    private String viewing;
    private final List<Store.Post> grid = new ArrayList<>();
    private String typed = "", shown = "0", op = "", watching;
    private double total;
    private boolean fresh = true, settingCode;
    private int note = -1;
    private int game, composing, friendTab, mapTab, zoom = 1, story;
    private int clockTab, newHour = 7, newMinute;
    private double scroll;
    private final Set<Integer> requested = new HashSet<>();
    private EditBoxWidget editor;

    public static PhoneScreen held;
    private net.minecraft.client.option.Perspective savedView;
    private int timer;
    private App app = App.HOME;
    private String contact;
    private TextFieldWidget input, first, second, third;
    private final List<File> photos = new ArrayList<>();
    private final Map<Identifier, int[]> sizes = new HashMap<>();
    private int photo, post, page, x, y, loading;
    private boolean confirmDelete;

    public PhoneScreen() {
        super(Text.literal("Phone"));
        unlocked = false;
        app = Call.state != Call.State.IDLE ? App.CALL : App.LOCK;
    }

    public static void refresh() {
        if (MinecraftClient.getInstance().currentScreen instanceof PhoneScreen s
                && s.app != App.CHAT && s.app != App.RELAY && s.app != App.PROFILE && s.app != App.PHOTO && s.app != App.NOTES) {
            if (Call.state == Call.State.RINGING) s.app = App.CALL;
            else if (s.app == App.CALL && Call.state == Call.State.IDLE) s.app = App.HOME;
            s.clearAndInit();
        }
    }

    @Override public boolean shouldPause() { return false; }

    private void go(App next) {
        if (next == App.HOME && !unlocked && !Store.data.passcode.isEmpty()) next = App.LOCK;
        app = next;
        page = 0;
        confirmDelete = false;
        if (next == App.HOME) composing = 0;
        saveNote();
        editor = null;
        note = -1;
        restoreView();
        if (next == App.PHOTOS) loadList();
        clearAndInit();
    }

    private void button(String label, int bx, int by, int bw, int bh, Runnable action) {
        addDrawableChild(new Ui.Flat(x + bx, y + by, bw, bh, label, () -> {
            action.run();
            if (getFocused() instanceof Ui.Flat) setFocused(null);
        }));
    }

    private void colored(String label, int bx, int by, int bw, int color, Runnable action) {
        addDrawableChild(new Ui.Flat(x + bx, y + by, bw, 20, label, action).tint(color, 0xFFFFFFFF));
    }

    private void yellow(String label, int bx, int by, int bw, Runnable action) {
        addDrawableChild(new Ui.Flat(x + bx, y + by, bw, 16, label, action).tint(0xFF1C1C1E, 0xFFFFD60A));
    }

    // Notes save themselves whenever you leave them
    private void saveNote() {
        if (editor == null || note < 0) return;
        List<String> notes = Store.data.notes;
        String body = editor.getText();
        if (note < notes.size()) {
            if (body.isBlank()) { notes.remove(note); note = -1; }
            else notes.set(note, body);
        } else if (!body.isBlank()) notes.add(body);
        Store.save();
    }

    private TextFieldWidget field(int fy, String value, int max) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, x + 8, y + fy, W - 16, 18, Text.literal("Text"));
        f.setMaxLength(max);
        f.setText(value);
        return addDrawableChild(f);
    }

    // A settings row: click to change, saves right away
    private void option(int row, Supplier<String> label, Runnable change) {
        button(label.get(), 8, 44 + row * 22, W - 16, 20, () -> { change.run(); Store.save(); clearAndInit(); });
    }

    private static String onOff(boolean b) { return b ? "On" : "Off"; }

    @Override
    protected void init() {
        Store d = Store.data;
        x = d.side == 0 ? 10 : d.side == 2 ? width - W - 10 : (width - W) / 2;
        y = Math.max(2, height - H - 3);
        saveNote(); // keeps typing safe if the window is resized
        editor = null;
        input = null;
        held = null;
        if (app != App.HOME && app != App.LOCK && app != App.CAMERA) button("", 42, H - 16, 80, 14, () -> go(App.HOME));

        switch (app) {
            case HOME -> {
                for (int i = 0; i < APPS.length; i++) {
                    App target = APPS[i];
                    button("", 8 + (i % 4) * 38, 34 + (i / 4) * 42, 34, 38, () -> go(target));
                }
            }
            case CONTACTS, CALL_LIST -> contacts();
            case CHAT -> {
                input = field(H - 46, "", 200);
                input.setWidth(W - 56);
                button("Send", W - 44, H - 47, 36, 20, this::send);
            }
            case CALL -> {
                if (Call.state == Call.State.RINGING) {
                    colored("Accept", 10, H - 46, 70, 0xFF30B85A, Call::accept);
                    colored("Decline", 84, H - 46, 70, 0xFFE0443A, () -> { Call.hangup(); go(App.HOME); });
                } else {
                    button("Mute", 8, H - 68, 72, 20, () -> Call.muted = !Call.muted);
                    button("Video", 84, H - 68, 72, 20, () -> Call.camera = !Call.camera);
                    button("Flip", 8, H - 46, 72, 20, Call::flip);
                    colored("End", 84, H - 46, 72, 0xFFE0443A, () -> { Call.hangup(); go(App.HOME); });
                }
            }
            case CAMERA -> {
                if (savedView == null) savedView = client.options.getPerspective();
                applyLens();
                int mid = width / 2, low = height - 40;
                button("", mid - 16 - x, low - y, 32, 32, () -> PhoneMod.takePhoto(timer));
                button("Flip", mid + 40 - x, low + 6 - y, 44, 20, () -> { d.selfie = !d.selfie; Store.save(); applyLens(); });
                button("Gallery", mid - 120 - x, low + 6 - y, 48, 20, () -> go(App.PHOTOS));
                button(timer == 0 ? "Timer off" : timer + "s", 8 - x, 6 - y, 60, 18, () -> { timer = timer == 0 ? 3 : timer == 3 ? 10 : 0; clearAndInit(); });
                button("Close", width - 58 - x, 6 - y, 50, 18, () -> go(App.HOME));
                loadList();
                if (!photos.isEmpty()) load(Identifier.of("pocketphone", "last"), photos.get(0), 64);
            }
            case PHOTOS -> requested.clear(); // thumbnails load as you scroll to them
            case PHOTO -> {
                load(Identifier.of("pocketphone", "full"), photos.get(photo), 640);
                first = field(128, "", 60); // caption
                button("Post to Snapgram", 8, 150, W - 16, 20, () -> share(first.getText(), false));
                button("Set as avatar", 8, 172, 72, 20, () -> small(photos.get(photo), 48, 48, s -> { Store.data.avatar = s; Store.save(); PhoneMod.notify("Profile", "Avatar updated"); }));
                button("Wallpaper", 84, 172, 72, 20, () -> { Store.data.wallpaperPhoto = photos.get(photo).getName(); Store.save(); });
                button(confirmDelete ? "Really delete?" : "Delete", 8, 194, W - 16, 18, () -> {
                    if (confirmDelete && photos.get(photo).delete()) go(App.PHOTOS);
                    else { confirmDelete = true; clearAndInit(); }
                });
            }
            case FEED -> {
                button(d.snapDark ? "Light" : "Dark", 62, 26, 40, 15, () -> { d.snapDark = !d.snapDark; Store.save(); clearAndInit(); });
                d.stories.removeIf(p -> System.currentTimeMillis() - p.time > 86_400_000L);
                button("+ Story", 6, 45, 44, 20, () -> { composing = 2; go(App.PHOTOS); });
                for (int i = 0; i < Math.min(4, d.stories.size()); i++) {
                    int pick = i;
                    String n = d.stories.get(i).from;
                    colored(n.substring(0, 1).toUpperCase(), 54 + i * 26, 45, 23, 0xFF0F766E, () -> { story = pick; go(App.STORY); });
                }
                if (!d.posts.isEmpty()) {
                    showPost(post);
                    button("Profile", 108, 26, 48, 15, () -> { viewing = d.posts.get(post).from; go(App.ME); });
                    button("\u2764 Like", 8, 171, 46, 15, () -> {
                        Store.Post p = d.posts.get(post);
                        String id = String.valueOf(p.image.hashCode());
                        if (!d.liked.remove(id)) {
                            d.liked.add(id);
                            if (!p.from.equals(client.getSession().getUsername())) Net.send("like", p.from, "");
                        }
                        Store.save();
                    });
                    button("<", 104, 171, 24, 15, () -> { showPost(post - 1); clearAndInit(); });
                    button(">", 132, 171, 24, 15, () -> { showPost(post + 1); clearAndInit(); });
                }
                tabs();
            }
            case ME -> {
                String me = client.getSession().getUsername();
                if (viewing == null) viewing = me;
                grid.clear();
                for (Store.Post p : d.posts) if (p.from.equals(viewing)) grid.add(p);
                int pages = Math.max(1, (grid.size() + 8) / 9);
                page %= pages;
                for (int i = 0; i < 9 && page * 9 + i < grid.size(); i++) {
                    Store.Post p = grid.get(page * 9 + i);
                    showImage("grid" + i, p.image);
                    button("", 6 + (i % 3) * 51, 98 + (i / 3) * 31, 50, 30, () -> { post = d.posts.indexOf(p); go(App.FEED); });
                }
                showImage("face", viewing.equals(me) ? d.avatar : grid.isEmpty() ? "" : grid.get(0).avatar);
                for (int i = 0; i < d.stories.size(); i++) {
                    if (!d.stories.get(i).from.equals(viewing)) continue;
                    int pick = i;
                    colored("Story", 112, 40, 44, 0xFF0F766E, () -> { story = pick; go(App.STORY); });
                    break;
                }
                if (viewing.equals(me)) button("Edit profile", 8, 78, pages > 1 ? 100 : 148, 16, () -> go(App.PROFILE));
                if (pages > 1) button("More", 112, 78, 44, 16, () -> { page++; clearAndInit(); });
                tabs();
            }
            case PROFILE -> {
                first = field(78, d.displayName, 24);
                second = field(112, d.bio, 80);
                button("Name color", 8, 136, 72, 20, () -> d.nameColor = (d.nameColor + 1) % NAME_COLORS.length);
                button("Remove avatar", 84, 136, 72, 20, () -> d.avatar = "");
                button("Save", 47, 160, 70, 20, () -> {
                    d.displayName = first.getText().trim();
                    d.bio = second.getText().trim();
                    Store.save();
                    go(App.HOME);
                });
                showImage("me", d.avatar);
            }
            case SETTINGS -> settings();
            case RELAY -> {
                first = field(48, d.host, 100);
                second = field(84, String.valueOf(d.port), 5);
                third = field(120, d.code, 100);
                button("Save", 47, 148, 70, 20, () -> {
                    d.host = first.getText().trim();
                    d.code = third.getText();
                    try { d.port = Math.clamp(Integer.parseInt(second.getText().trim()), 1, 65535); }
                    catch (NumberFormatException ignored) { }
                    Store.save();
                    Net.reconnect();
                    go(App.HOME);
                });
            }
            case MAPS -> {
                button("Map", 4, H - 36, 77, 17, () -> { mapTab = 0; clearAndInit(); });
                button("Places", 83, H - 36, 77, 17, () -> { mapTab = 1; clearAndInit(); });
                if (mapTab == 0) {
                    button("-", 8, 181, 24, 15, () -> zoom = Math.min(4, zoom * 2));
                    button("+", 34, 181, 24, 15, () -> zoom = Math.max(1, zoom / 2));
                }
                button("Save spot", 90, mapTab == 0 ? 181 : 160, 66, 15, () -> { d.waypoint = position(); Store.save(); });
            }
            case GAMES -> {
                if (game == 0) {
                    String[] names = {"Snake", "2048", "Tic-tac-toe"};
                    for (int i = 0; i < 3; i++) {
                        int pick = i + 1;
                        button(names[i], 16, 52 + i * 34, W - 32, 28, () -> { game = pick; Games.start(pick); clearAndInit(); });
                    }
                    break;
                }
                button("Games", 6, H - 36, 50, 17, () -> { game = 0; clearAndInit(); });
                button("Restart", 108, H - 36, 50, 17, () -> { Games.start(game); clearAndInit(); });
                if (game == 3) {
                    for (int i = 0; i < 9; i++) {
                        int cell = i;
                        button(Games.board[i] == ' ' ? "-" : String.valueOf(Games.board[i]), 27 + i % 3 * 38, 50 + i / 3 * 38, 34, 34,
                                () -> { Games.play(cell); clearAndInit(); });
                    }
                } else {
                    button("^", 67, 163, 30, 16, () -> Games.move(game, 0, -1));
                    button("<", 34, 181, 30, 16, () -> Games.move(game, -1, 0));
                    button("v", 67, 181, 30, 16, () -> Games.move(game, 0, 1));
                    button(">", 100, 181, 30, 16, () -> Games.move(game, 1, 0));
                }
            }
            case COMPOSE -> {
                load(Identifier.of("pocketphone", "full"), photos.get(photo), 640);
                if (composing == 1) first = field(136, "", 60);
                colored(composing == 2 ? "Share story" : "Share post", 8, 164, W - 16, 0xFF0F766E, () -> {
                    share(composing == 1 ? first.getText() : "", composing == 2);
                    composing = 0;
                    go(App.FEED);
                });
                button("Cancel", 47, 190, 70, 18, () -> { composing = 0; go(App.FEED); });
            }
            case STORY -> {
                d.stories.removeIf(p -> System.currentTimeMillis() - p.time > 86_400_000L);
                if (!d.stories.isEmpty()) {
                    story = Math.floorMod(story, d.stories.size());
                    showImage("story", d.stories.get(story).image);
                }
                button("Next", 84, H - 40, 72, 18, () -> { story++; clearAndInit(); });
                button("Close", 8, H - 40, 72, 18, () -> go(App.FEED));
            }
            case LOCK -> {
                if (!settingCode && !keypad) break;
                String keys = "123456789<0";
                for (int i = 0; i < keys.length(); i++) {
                    char k = keys.charAt(i);
                    int slot = i == 10 ? 10 : i;
                    button(String.valueOf(k), 33 + (slot % 3) * 34, 96 + (slot / 3) * 26, 30, 22, () -> key(k));
                }
            }
            case NOTES -> {
                if (note >= 0) {
                    yellow("< Notes", 6, 30, 52, () -> { saveNote(); editor = null; note = -1; clearAndInit(); });
                    yellow("Delete", W - 52, 30, 46, () -> {
                        if (note < d.notes.size()) d.notes.remove(note);
                        editor = null; note = -1; Store.save(); clearAndInit();
                    });
                    editor = EditBoxWidget.builder().x(x + 6).y(y + 50).placeholder(Text.literal("Start writing..."))
                            .build(textRenderer, W - 16, H - 72, Text.literal("Note"));
                    editor.setMaxLength(4000);
                    editor.setText(note < d.notes.size() ? d.notes.get(note) : "");
                    addDrawableChild(editor);
                    setFocused(editor);
                } else {
                    int pages = Math.max(1, (d.notes.size() + 4) / 5);
                    page %= pages;
                    for (int i = page * 5; i < Math.min(d.notes.size(), page * 5 + 5); i++) {
                        int index = i;
                        button("", 6, 46 + (i % 5) * 28, W - 12, 26, () -> { note = index; clearAndInit(); });
                    }
                    yellow("+ New note", 6, H - 38, 76, () -> { note = d.notes.size(); clearAndInit(); });
                    if (pages > 1) yellow("More", W - 52, H - 38, 46, () -> { page++; clearAndInit(); });
                }
            }
            case CALC -> {
                String keys = "C~%/789*456-123+0.<=";
                for (int i = 0; i < keys.length(); i++) {
                    String k = keys.substring(i, i + 1);
                    int color = "/*-+=".contains(k) ? 0xFFFF9F0A : "C~%".contains(k) ? 0xFF636366 : 0xFF2C2C2E;
                    addDrawableChild(new Ui.Flat(x + 9 + (i % 4) * 37, y + 68 + (i / 4) * 28, 34, 25, k.equals("~") ? "+/-" : k, () -> calc(k)).tint(color, 0xFFFFFFFF));
                }
            }
            case FRIENDS -> {
                String[] tabs = watching == null ? new String[]{"People", "Sharing"} : new String[]{"Status", "Items", "Back"};
                for (int i = 0; i < tabs.length; i++) {
                    int tab = i, wide = 156 / tabs.length;
                    button(tabs[i], 4 + i * wide, H - 36, wide - 2, 17, () -> {
                        if (tab == 2) { watching = null; friendTab = 0; } else friendTab = tab;
                        clearAndInit();
                    });
                }
                if (watching != null) {
                    button(watching.equals(Share.with) ? "Stop sharing mine" : "Share mine with them", 8, H - 56, W - 16, 17, () -> {
                        boolean wasOn = watching.equals(Share.with);
                        Share.stop();
                        if (!wasOn) Share.with = watching;
                        clearAndInit();
                    });
                } else if (friendTab == 0) {
                    Set<String> names = new TreeSet<>(Net.online);
                    names.addAll(Share.FRIENDS.keySet());
                    int row = 0;
                    for (String n : names) {
                        if (row == 6) break;
                        button(n + (Share.FRIENDS.containsKey(n) ? " (sharing)" : ""), 8, 46 + row++ * 24, W - 16, 20, () -> { watching = n; clearAndInit(); });
                    }
                } else if (Share.with != null) button("Stop sharing", 30, 90, 104, 20, () -> { Share.stop(); clearAndInit(); });
            }
            case CLOCK -> {
                String[] tabs = {"Alarm", "Timer", "Watch", "World"};
                for (int i = 0; i < 4; i++) {
                    int tab = i;
                    addDrawableChild(new Ui.Flat(x + 4 + i * 39, y + H - 38, 38, 18, tabs[i], () -> { clockTab = tab; clearAndInit(); })
                            .tint(0xFF1C1C1E, clockTab == i ? 0xFFFF9F0A : 0xFF8E8E93));
                }
                if (Clock.ringing()) button("Stop ringing", 32, 30, 100, 18, () -> { Clock.quiet(); clearAndInit(); });
                if (clockTab == 0) {
                    for (int i = 0; i < Math.min(4, d.alarms.size()); i++) {
                        Store.Alarm al = d.alarms.get(i);
                        button(al.on ? "On" : "Off", 90, 52 + i * 22, 34, 18, () -> { al.on = !al.on; Store.save(); clearAndInit(); });
                        button("X", 130, 52 + i * 22, 24, 18, () -> { d.alarms.remove(al); Store.save(); clearAndInit(); });
                    }
                    button("Hour +", 8, 162, 46, 16, () -> newHour = (newHour + 1) % 24);
                    button("Min +", 58, 162, 46, 16, () -> newMinute = (newMinute + 1) % 60);
                    button("+10 min", 108, 162, 48, 16, () -> newMinute = (newMinute + 10) % 60);
                    button("Add alarm", 40, 182, 84, 16, () -> {
                        if (d.alarms.size() >= 4) return;
                        Store.Alarm al = new Store.Alarm();
                        al.hour = newHour; al.minute = newMinute;
                        d.alarms.add(al); Store.save(); clearAndInit();
                    });
                } else if (clockTab == 1) {
                    long[] adds = {10_000, 60_000, 300_000};
                    String[] labels = {"+10s", "+1m", "+5m"};
                    for (int i = 0; i < 3; i++) {
                        long add = adds[i];
                        button(labels[i], 8 + i * 51, 130, 46, 18, () -> {
                            if (!Clock.timerOn) Clock.timerSet = Clock.timerLeft = Math.min(Clock.timerLeft + add, 5_999_000);
                        });
                    }
                    button("Start / Pause", 8, 154, 90, 20, () -> {
                        if (Clock.timerOn) { Clock.timerLeft = Clock.timer(); Clock.timerOn = false; }
                        else if (Clock.timerLeft > 0) { Clock.timerEnd = System.currentTimeMillis() + Clock.timerLeft; Clock.timerOn = true; }
                    });
                    button("Clear", 102, 154, 54, 20, () -> { Clock.timerOn = false; Clock.timerSet = Clock.timerLeft = 0; });
                } else if (clockTab == 2) {
                    button("Start / Stop", 8, 130, 90, 20, () -> {
                        if (Clock.watchOn) { Clock.watchSaved = Clock.watch(); Clock.watchOn = false; }
                        else { Clock.watchStart = System.currentTimeMillis(); Clock.watchOn = true; }
                    });
                    button("Lap", 102, 130, 54, 20, () -> Clock.lap = Clock.watch());
                    button("Reset", 47, 154, 70, 20, () -> { Clock.watchOn = false; Clock.watchSaved = Clock.lap = 0; });
                }
            }
            default -> { }
        }
    }

    private static final int TOP = 44, CELL = 46;

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (app != App.PHOTOS) return super.mouseScrolled(mx, my, horizontal, vertical);
        int max = Math.max(0, (photos.size() + 2) / 3 * CELL - (H - 20 - TOP));
        scroll = Math.max(0, Math.min(max, scroll - vertical * 23));
        return true;
    }

    private void key(char k) {
        if (k == '<') typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
        else typed += k;
        if (typed.length() == 4) {
            if (settingCode) {
                Store.data.passcode = typed;
                Store.save();
                settingCode = false;
                unlocked = true;
                go(App.HOME);
            } else if (typed.equals(Store.data.passcode)) {
                unlocked = true;
                go(App.HOME);
            }
            typed = "";
        }
    }

    private void calc(String k) {
        if ("~%<".contains(k)) {
            if (shown.equals("Error")) return;
            if (k.equals("<")) shown = shown.length() < 2 || shown.length() == 2 && shown.startsWith("-") ? "0" : shown.substring(0, shown.length() - 1);
            else {
                var value = new java.math.BigDecimal(shown);
                shown = (k.equals("~") ? value.negate() : value.movePointLeft(2)).toPlainString();
            }
            fresh = false;
            return;
        }
        if (k.equals("C")) { shown = "0"; op = ""; total = 0; fresh = true; return; }
        if (shown.equals("Error")) return;
        if (Character.isDigit(k.charAt(0)) || k.equals(".")) {
            if (fresh) shown = "0";
            fresh = false;
            if (k.equals(".")) { if (!shown.contains(".")) shown += "."; }
            else if (shown.length() < 14) shown = shown.equals("0") ? k : shown + k;
            return;
        }
        double now = Double.parseDouble(shown);
        if (!fresh || op.isEmpty()) {
            total = switch (op) {
                case "+" -> total + now;
                case "-" -> total - now;
                case "*" -> total * now;
                case "/" -> total / now;
                default -> now;
            };
        }
        shown = Double.isFinite(total) ? new java.math.BigDecimal(total).round(new java.math.MathContext(10)).stripTrailingZeros().toPlainString() : "Error";
        op = k.equals("=") ? "" : k;
        fresh = true;
    }

    private void applyLens() {
        client.options.setPerspective(Store.data.selfie ? net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT
                : net.minecraft.client.option.Perspective.FIRST_PERSON);
    }

    private void restoreView() {
        if (savedView != null) client.options.setPerspective(savedView);
        savedView = null;
    }

    @Override
    public void removed() {
        saveNote();
        restoreView();
        super.removed();
    }

    private void putDown() {
        if (app == App.CAMERA) go(App.HOME);
        setFocused(null);
        client.setScreen(null);
        held = this;
    }

    // Keep walking, jumping and sneaking while the phone is open (unless you are typing)
    @Override
    public void tick() {
        if (app == App.GAMES) Games.tick(game);
        if (getFocused() instanceof TextFieldWidget || getFocused() instanceof EditBoxWidget) net.minecraft.client.option.KeyBinding.unpressAll();
        else net.minecraft.client.option.KeyBinding.updatePressedStates();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
        if (click.button() == 1 && app != App.CAMERA && (click.x() < x - 5 || click.x() > x + W + 5)) {
            putDown();
            return true;
        }
        if (app == App.LOCK && !keypad && !settingCode && click.x() >= x && click.x() <= x + W
                && click.y() >= y + H - 40 && click.y() <= y + H) {
            pulling = true;
            pull = 0;
            return true;
        }
        if (app == App.PHOTOS && click.button() == 0 && click.x() >= x + 2 && click.x() < x + 164
                && click.y() >= y + TOP && click.y() < y + H - 20) {
            int index = (int) (click.y() - y - TOP + scroll) / CELL * 3 + Math.min(2, (int) (click.x() - x - 2) / 54);
            if (index < photos.size()) { photo = index; go(composing > 0 ? App.COMPOSE : App.PHOTO); }
            return true;
        }
        boolean hit = super.mouseClicked(click, doubled);
        if (!hit) setFocused(null);
        return hit;
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.gui.Click click) {
        if (!pulling) return super.mouseReleased(click);
        pulling = false;
        if (pull > 50) {
            if (Store.data.passcode.isEmpty()) { unlocked = true; go(App.HOME); }
            else { keypad = true; clearAndInit(); }
        }
        pull = 0;
        return true;
    }

    // Drag outside the phone to look around
    @Override
    public boolean mouseDragged(net.minecraft.client.gui.Click click, double dx, double dy) {
        if (pulling) {
            pull = Math.max(0, Math.min(90, pull - dy));
            return true;
        }
        if (client.player != null && (app == App.CAMERA || click.x() < x - 5 || click.x() > x + W + 5)) {
            client.player.changeLookDirection(dx * 8, dy * 8);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    private void settings() {
        Store d = Store.data;
        if (page == 0) {
            option(0, () -> "Frame: " + FRAMES[d.frame], () -> d.frame = (d.frame + 1) % FRAMES.length);
            option(1, () -> "Wallpaper: " + (d.wallpaperPhoto.isEmpty() ? WALLS[d.wallpaper] : "Photo"), () -> {
                d.wallpaper = (d.wallpaper + 1) % WALLS.length;
                d.wallpaperPhoto = "";
            });
            option(2, () -> "Position: " + new String[]{"Left", "Center", "Right"}[d.side], () -> d.side = (d.side + 1) % 3);
            option(3, () -> "Clock: " + (d.clock24 ? "24h" : "12h"), () -> d.clock24 = !d.clock24);
            option(4, () -> "Pop-ups: " + onOff(d.popups), () -> d.popups = !d.popups);
            option(5, () -> "Do not disturb: " + onOff(d.dnd), () -> d.dnd = !d.dnd);
            button("Relay server...", 8, 178, W - 16, 20, () -> go(App.RELAY));
        } else if (page == 1) {
            option(0, () -> "Video FPS: " + d.fps, () -> d.fps = d.fps >= 20 ? 5 : d.fps + 5);
            option(1, () -> "Quality: " + new String[]{"Low", "Medium", "High"}[d.quality], () -> d.quality = (d.quality + 1) % 3);
            option(2, () -> "Call window: " + new String[]{"Small", "Medium", "Large"}[d.callSize], () -> d.callSize = (d.callSize + 1) % 3);
            option(3, () -> "Corner: " + new String[]{"Top left", "Top right", "Bottom left", "Bottom right"}[d.callCorner], () -> d.callCorner = (d.callCorner + 1) % 4);
            option(4, () -> "Lens: " + (d.selfie ? "Front" : "Back"), () -> d.selfie = !d.selfie);
            option(5, () -> "Start with video: " + onOff(!d.startVideoOff), () -> d.startVideoOff = !d.startVideoOff);
        } else if (page == 2) {
            option(0, () -> "Mic: " + (d.mic.isEmpty() ? "Default" : textRenderer.trimToWidth(d.mic, 110)), () -> {
                List<String> all = Call.microphones();
                d.mic = all.get((all.indexOf(d.mic) + 1) % all.size());
            });
            option(1, () -> "Mic volume: " + d.micVolume + "%", () -> d.micVolume = d.micVolume >= 200 ? 25 : d.micVolume + 25);
            option(2, () -> "Call volume: " + d.speakerVolume + "%", () -> d.speakerVolume = d.speakerVolume >= 200 ? 25 : d.speakerVolume + 25);
            option(3, () -> "Start muted: " + onOff(d.startMuted), () -> d.startMuted = !d.startMuted);
            button("Set passcode", 8, 132, W - 16, 20, () -> { settingCode = true; typed = ""; go(App.LOCK); });
            button("Remove passcode", 8, 154, W - 16, 20, () -> { d.passcode = ""; Store.save(); });
        } else {
            option(0, () -> "Case color: " + FRAMES[d.frame], () -> d.frame = (d.frame + 1) % FRAMES.length);
            option(1, () -> "Case: " + new String[]{"Plain", "Stripes", "Dots", "Checker"}[d.casePattern], () -> d.casePattern = (d.casePattern + 1) % 4);
            option(2, () -> "Thick case: " + onOff(d.thickCase), () -> d.thickCase = !d.thickCase);
            option(3, () -> "Wall style: " + new String[]{"Smooth", "Lines", "Stars", "Blocks"}[d.wallStyle], () -> d.wallStyle = (d.wallStyle + 1) % 4);
            option(4, () -> "App names: " + onOff(d.appNames), () -> d.appNames = !d.appNames);
        }
        button("More (" + (page + 1) + "/4)", 40, H - 36, 84, 20, () -> { page = (page + 1) % 4; clearAndInit(); });
    }

    private List<String> names() {
        Set<String> set = new LinkedHashSet<>(Net.online);
        if (app == App.CONTACTS) set.addAll(Store.data.chats.keySet());
        return new ArrayList<>(set);
    }

    private void contacts() {
        List<String> names = names();
        int pages = Math.max(1, (names.size() + 4) / 5);
        page %= pages;
        for (int i = page * 5; i < Math.min(names.size(), page * 5 + 5); i++) {
            String n = names.get(i);
            button("", 4, 46 + (i % 5) * 28, W - 8, 26, () -> {
                contact = n;
                if (app == App.CONTACTS) go(App.CHAT);
                else { Call.dial(n); go(App.CALL); }
            });
        }
        if (pages > 1) button("More", 52, H - 40, 60, 18, () -> { page++; clearAndInit(); });
    }

    private void send() {
        String text = input.getText().trim();
        if (text.isEmpty() || !Net.connected) return;
        Net.send("msg", contact, text);
        Store.chat(contact, "> " + text);
        input.setText("");
    }

    @Override
    public boolean keyPressed(KeyInput key) {
        if (app == App.GAMES && game > 0 && key.key() >= 262 && key.key() <= 265) { // arrow keys
            int k = key.key();
            Games.move(game, k == 262 ? 1 : k == 263 ? -1 : 0, k == 264 ? 1 : k == 265 ? -1 : 0);
            return true;
        }
        if (PhoneMod.useKey.matchesKey(key)) {
            putDown();
            return true;
        }
        if (input != null && (key.key() == 257 || key.key() == 335)) {
            send();
            return true;
        }
        return super.keyPressed(key);
    }

    private File folder() { return new File(client.runDirectory, "screenshots"); }

    private void loadList() {
        photos.clear();
        File[] files = folder().listFiles((dir, n) -> n.endsWith(".png"));
        if (files != null) photos.addAll(Arrays.asList(files));
        photos.sort(Comparator.comparingLong(File::lastModified).reversed());
    }

    private static BufferedImage scale(BufferedImage full, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = out.createGraphics();
        g.drawImage(full, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // Reads pictures in the background so the game doesn't stutter
    private void load(Identifier id, File file, int maxWidth) {
        sizes.remove(id);
        int ticket = loading;
        CompletableFuture.runAsync(() -> {
            try {
                BufferedImage full = ImageIO.read(file);
                if (full == null) return;
                int w = Math.min(maxWidth, full.getWidth());
                BufferedImage out = scale(full, w, Math.max(1, full.getHeight() * w / full.getWidth()));
                client.execute(() -> { if (ticket == loading) sizes.put(id, Call.upload(id, out)); });
            } catch (Exception ignored) { }
        });
    }

    @Override
    protected void clearAndInit() {
        loading++;
        super.clearAndInit();
    }

    private void small(File file, int w, int h, Consumer<String> done) {
        CompletableFuture.runAsync(() -> {
            try {
                BufferedImage full = ImageIO.read(file);
                if (full == null) return;
                String data = Call.encode(scale(full, w, h));
                client.execute(() -> done.accept(data));
            } catch (Exception ignored) { }
        });
    }

    private void share(String caption, boolean story) {
        if (!Net.connected) { PhoneMod.notify("Snapgram", "You're offline"); return; }
        small(photos.get(photo), 320, 180, data -> {
            Store d = Store.data;
            Store.Post p = new Store.Post();
            p.from = client.getSession().getUsername();
            p.image = data;
            p.story = story;
            p.caption = caption;
            p.name = d.displayName;
            p.bio = d.bio;
            p.avatar = d.avatar;
            p.color = d.nameColor;
            Net.send("post", null, new Gson().toJson(p));
            Store.post(p);
            PhoneMod.notify("Snapgram", "Posted to friends who are online");
        });
    }

    private void showImage(String name, String data) {
        Identifier id = Identifier.of("pocketphone", name);
        sizes.remove(id);
        if (data == null || data.isEmpty()) return;
        int[] size = Call.texture(id, data);
        if (size != null) sizes.put(id, size);
    }

    private void showPost(int index) {
        if (Store.data.posts.isEmpty()) return;
        post = Math.floorMod(index, Store.data.posts.size());
        showImage("post", Store.data.posts.get(post).image);
        showImage("avatar", Store.data.posts.get(post).avatar);
    }

    private boolean picture(DrawContext c, String name, int px, int py, int w, int h) {
        Identifier id = Identifier.of("pocketphone", name);
        int[] s = sizes.get(id);
        if (s == null) return false;
        c.drawTexture(RenderPipelines.GUI_TEXTURED, id, x + px, y + py, 0, 0, w, h, s[0], s[1], s[0], s[1]);
        return true;
    }

    private String position() {
        var p = client.player.getBlockPos();
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private void text(DrawContext c, String s, int px, int py, int color) {
        c.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(s, W - px - 4), x + px, y + py, color);
    }

    private void line(DrawContext c, String s, int py) { text(c, s, 8, py, 0xFFFFFFFF); }

    // Double-size centred text
    private void marker(DrawContext c, int dx, int dz, int color, String label) {
        if (Math.abs(dx) > 36 || Math.abs(dz) > 36) return;
        int px = x + 82 + dx * 2, py = y + 104 + dz * 2;
        Ui.round(c, px - 4, py - 4, px + 5, py + 5, 4, 0xFFFFFFFF, 0xFFFFFFFF);
        Ui.round(c, px - 3, py - 3, px + 4, py + 4, 3, color, color);
        if (!label.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, label, px, py + 6, 0xFFFFFFFF);
    }

    private void big(DrawContext c, String s, int cx, int py, int color) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(x + cx, y + py);
        c.getMatrices().scale(2, 2);
        c.drawCenteredTextWithShadow(textRenderer, s, 0, 0, color);
        c.getMatrices().popMatrix();
    }

    private void ink(DrawContext c, String s, int px, int py, int color) {
        c.drawText(textRenderer, textRenderer.trimToWidth(s, W - px - 6), x + px, y + py, color, false);
    }

    private void tabs() {
        button("Home", 8, H - 36, 46, 17, () -> go(App.FEED));
        button("+ New", 59, H - 36, 46, 17, () -> { composing = 1; go(App.PHOTOS); });
        button("Profile", 110, H - 36, 46, 17, () -> { viewing = null; go(App.ME); });
    }

    @Override
    public void renderBackground(DrawContext c, int mx, int my, float delta) {
        Store d = Store.data;
        if (app == App.CAMERA) { // clear viewfinder with grid lines and control bars
            for (int n = 1; n < 3; n++) {
                c.fill(width * n / 3, 30, width * n / 3 + 1, height - 48, 0x55FFFFFF);
                c.fill(0, 30 + (height - 78) * n / 3, width, 31 + (height - 78) * n / 3, 0x55FFFFFF);
            }
            c.fill(0, 0, width, 30, 0xB0000000);
            c.fill(0, height - 48, width, height, 0xB0000000);
            return;
        }
        int frame = FRAME_COLORS[d.frame];
        c.fill(x + W + 3, y + 52, x + W + 5, y + 84, frame); // side button
        c.fill(x - 5, y + 40, x - 3, y + 54, frame);
        c.fill(x - 5, y + 58, x - 3, y + 80, frame);
        int edge = d.thickCase ? 6 : 3;
        Ui.round(c, x - edge, y - edge + 2, x + W + edge, y + H + edge - 2, 19, frame, frame);
        for (int i = 14; i < H - 14 && d.casePattern > 0; i += d.casePattern == 2 ? 12 : 6) {
            int size = d.casePattern == 3 ? 3 : 2, shift = d.casePattern == 3 && i % 12 == 2 ? 2 : 0;
            c.fill(x - edge + shift, y + i, x - edge + shift + size, y + i + size, 0x90FFFFFF);
            c.fill(x + W + edge - size - shift, y + i, x + W + edge - shift, y + i + size, 0x90FFFFFF);
        }
        Ui.round(c, x - 1, y + 1, x + W + 1, y + H - 1, 17, 0xFF050505, 0xFF050505);
        Ui.round(c, x + 1, y + 3, x + W - 1, y + H - 3, 15, WALL_COLORS[d.wallpaper], WALL_BOTTOM[d.wallpaper]);
        if (!d.wallpaperPhoto.isEmpty()) {
            Identifier id = Identifier.of("pocketphone", "wall");
            if (!sizes.containsKey(id)) {
                sizes.put(id, null); // only try once
                File f = new File(folder(), d.wallpaperPhoto);
                CompletableFuture.runAsync(() -> {
                    try {
                        BufferedImage out = scale(ImageIO.read(f), 160, 230);
                        client.execute(() -> sizes.put(id, Call.upload(id, out)));
                    } catch (Exception ignored) { }
                });
            }
            picture(c, "wall", 3, 14, W - 6, H - 28);
        }
        if (app == App.HOME || app == App.LOCK) {
            for (int i = 0; i < 40 && d.wallStyle > 0; i++) {
                int px = x + 10 + i * 47 % (W - 24), py = y + 24 + i * 71 % (H - 48);
                if (d.wallStyle == 1) c.fill(x + 3, y + 22 + i * 5, x + W - 3, y + 23 + i * 5, 0x18FFFFFF);
                else c.fill(px, py, px + (d.wallStyle == 2 ? 2 : 9), py + (d.wallStyle == 2 ? 2 : 9), d.wallStyle == 2 ? 0x99FFFFFF : 0x22FFFFFF);
            }
        } else {
            int bg = (app == App.FEED || app == App.ME) && !d.snapDark ? 0xFFFFFFFF : 0xFF000000;
            Ui.round(c, x + 1, y + 3, x + W - 1, y + H - 3, 15, bg, bg);
        }
        Ui.round(c, x + 59, y + 6, x + 105, y + 17, 5, 0xFF050505, 0xFF050505);
        if (app != App.LOCK) c.fill(x + 57, y + H - 9, x + 107, y + H - 7, 0xFF9A9AA0);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        super.render(c, mx, my, delta);
        int fg = Store.data.snapDark ? 0xFFF2F2F2 : 0xFF111111;
        int muted = Store.data.snapDark ? 0xFF9A9AA2 : 0xFF6B6B70;
        if (client.world == null) return;
        Store d = Store.data;
        if (app == App.CAMERA) {
            int mid = width / 2, low = height - 40;
            Ui.round(c, mid - 16, low, mid + 16, low + 32, 16, 0xFFFFFFFF, 0xFFFFFFFF);
            Ui.round(c, mid - 13, low + 3, mid + 13, low + 29, 13, 0xFF000000, 0xFF000000);
            Ui.round(c, mid - 11, low + 5, mid + 11, low + 27, 11, 0xFFFFFFFF, 0xFFFFFFFF);
            picture(c, "last", mid - 68 - x, low - y, 32, 32);
            c.drawCenteredTextWithShadow(textRenderer, d.selfie ? "SELFIE" : "PHOTO", mid, 11, 0xFFFFD75E);
            return;
        }
        long t = (client.world.getTimeOfDay() + 6000) % 24000;
        long hour = t / 1000, minute = t % 1000 * 60 / 1000;
        String time = d.clock24 ? String.format("%02d:%02d", hour, minute)
                : String.format("%d:%02d%s", (hour + 11) % 12 + 1, minute, hour < 12 ? "am" : "pm");
        int status = (app == App.FEED || app == App.ME) && !d.snapDark ? 0xFF111111 : 0xFFFFFFFF;
        c.drawText(textRenderer, time, x + 14, y + 8, status, false);
        for (int i = 0; i < 4; i++) // signal bars dim when the relay is offline
            c.fill(x + W - 45 + i * 4, y + 13 - i * 2, x + W - 42 + i * 4, y + 15, Net.connected || i == 0 ? status : 0xFF77777C);
        c.fill(x + W - 26, y + 8, x + W - 11, y + 15, status);
        c.fill(x + W - 25, y + 9, x + W - 12, y + 14, 0xFF34C759);
        c.fill(x + W - 11, y + 10, x + W - 9, y + 13, status);

        switch (app) {
            case HOME -> {
                for (int i = 0; i < APPS.length; i++) {
                    int bx = x + 8 + (i % 4) * 38, by = y + 34 + (i / 4) * 42;
                    Ui.icon(c, i, bx + 5, by);
                    if (!d.appNames) continue;
                    c.getMatrices().pushMatrix();
                    c.getMatrices().translate(bx + 17, by + 27);
                    c.getMatrices().scale(0.7f, 0.7f);
                    c.drawCenteredTextWithShadow(textRenderer, APP_NAMES[i], 0, 0, 0xFFFFFFFF);
                    c.getMatrices().popMatrix();
                }
            }
            case CHAT -> {
                c.drawCenteredTextWithShadow(textRenderer, contact, x + W / 2, y + 31, 0xFFFFFFFF);
                List<String> log = d.chats.getOrDefault(contact, List.of());
                int bottom = H - 52; // newest message first, working upwards
                for (int i = log.size() - 1; i >= 0; i--) {
                    boolean mine = log.get(i).startsWith("> ");
                    var rows = textRenderer.wrapLines(Text.literal(log.get(i).substring(2)), 110);
                    int tall = rows.size() * 10 + 6;
                    if (bottom - tall < 43) break;
                    int wide = rows.stream().mapToInt(textRenderer::getWidth).max().orElse(0) + 10;
                    int left = mine ? W - 6 - wide : 6;
                    Ui.round(c, x + left, y + bottom - tall, x + left + wide, y + bottom, 7,
                            mine ? 0xFF2F7CF6 : 0xFF2C2C2E, mine ? 0xFF2F7CF6 : 0xFF2C2C2E);
                    for (int r = 0; r < rows.size(); r++)
                        c.drawTextWithShadow(textRenderer, rows.get(r), x + left + 5, y + bottom - tall + 4 + r * 10, 0xFFFFFFFF);
                    bottom -= tall + 4;
                }
            }
            case CALL -> {
                line(c, Call.state == Call.State.ACTIVE ? "In call: " + Call.peer
                        : Call.state == Call.State.RINGING ? Call.peer + " is calling"
                        : Call.peer != null ? "Calling " + Call.peer + "..." : "Call ended", 34);
                Call.draw(c, x + 6, y + 48, 152, 86);
                if (Call.muted) line(c, "Mic muted", 138);
                if (!Call.camera) line(c, "Your video is off", 148);
                line(c, "Close phone to share view", 158);
            }
            case PHOTOS -> {
                text(c, composing > 0 ? "Pick one" : "Photos", 8, 31, 0xFFFFFFFF);
                text(c, photos.size() + " items", 100, 31, 0xFF8E8E93);
                if (photos.isEmpty()) text(c, "No photos yet", 8, 60, 0xFF8E8E93);
                c.enableScissor(x + 1, y + TOP, x + W - 1, y + H - 20);
                for (int i = 0; i < photos.size(); i++) {
                    int py = TOP + (i / 3) * CELL - (int) scroll;
                    if (py > H - 20 || py + CELL < TOP) continue;
                    int px = 2 + (i % 3) * 54;
                    if (requested.add(i)) load(Identifier.of("pocketphone", "thumb" + i), photos.get(i), 96);
                    if (!picture(c, "thumb" + i, px, py, 52, CELL - 2))
                        c.fill(x + px, y + py, x + px + 52, y + py + CELL - 2, 0xFF1C1C1E);
                }
                c.disableScissor();
            }
            case PHOTO -> {
                picture(c, "full", 6, 34, 152, 86);
                line(c, "Caption:", 120);
            }
            case FEED -> {
                ink(c, "Snapgram", 8, 29, d.snapDark ? 0xFF5EEAD4 : 0xFF0F766E);
                if (d.posts.isEmpty()) ink(c, "No posts yet. Tap + New.", 8, 90, muted);
                else {
                    Store.Post p = d.posts.get(post);
                    boolean named = p.name != null && !p.name.isEmpty();
                    if (!picture(c, "avatar", 8, 70, 14, 14)) Ui.round(c, x + 8, y + 70, x + 22, y + 84, 7, 0xFF14B8A6, 0xFF14B8A6);
                    ink(c, named ? p.name : p.from, 27, 73, fg);
                    picture(c, "post", 6, 87, 152, 82);
                    ink(c, d.liked.contains(String.valueOf(p.image.hashCode())) ? "Liked" : (post + 1) + "/" + d.posts.size(), 62, 175, muted);
                    if (p.caption != null) ink(c, p.caption, 8, 190, fg);
                }
            }
            case ME -> {
                String me = client.getSession().getUsername();
                if (viewing == null) break;
                boolean mine = viewing.equals(me);
                Store.Post latest = grid.isEmpty() ? null : grid.get(0);
                String name = mine ? d.displayName : latest == null ? "" : latest.name;
                String bio = mine ? d.bio : latest == null ? "" : latest.bio;
                if (!picture(c, "face", 8, 30, 30, 30)) Ui.round(c, x + 8, y + 30, x + 38, y + 60, 15, 0xFF14B8A6, 0xFF0F766E);
                ink(c, name == null || name.isEmpty() ? viewing : name, 44, 33, fg);
                ink(c, grid.size() + (grid.size() == 1 ? " post" : " posts"), 44, 47, muted);
                if (bio != null) ink(c, bio, 8, 65, fg);
                for (int i = 0; i < 9 && page * 9 + i < grid.size(); i++) picture(c, "grid" + i, 6 + (i % 3) * 51, 98 + (i / 3) * 31, 50, 30);
            }
            case PROFILE -> {
                if (!picture(c, "me", 66, 28, 32, 32)) line(c, "Pick an avatar in Photos", 40);
                text(c, "Display name", 8, 68, NAME_COLORS[d.nameColor]);
                line(c, "Bio", 102);
            }
            case RELAY -> {
                line(c, "Relay address", 37);
                line(c, "Port", 73);
                line(c, "Group code", 109);
            }
            case CONTACTS, CALL_LIST -> {
                big(c, app == App.CONTACTS ? "Messages" : "Call", W / 2, 28, 0xFFFFFFFF);
                List<String> names = names();
                if (names.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, "No one is online", x + W / 2, y + 70, 0xFF8E8E93);
                for (int i = page * 5; i < Math.min(names.size(), page * 5 + 5); i++) {
                    String n = names.get(i);
                    int row = 46 + (i % 5) * 28;
                    Ui.round(c, x + 8, y + row + 3, x + 28, y + row + 23, 10, 0xFF7C8CF8, 0xFF4F5BD5);
                    c.drawCenteredTextWithShadow(textRenderer, n.substring(0, 1).toUpperCase(), x + 18, y + row + 9, 0xFFFFFFFF);
                    text(c, n, 34, row + 4, 0xFFFFFFFF);
                    List<String> log = d.chats.getOrDefault(n, List.of());
                    String under = app == App.CONTACTS && !log.isEmpty() ? log.get(log.size() - 1).substring(2)
                            : Net.online.contains(n) ? "Online" : "Offline";
                    text(c, under, 34, row + 15, 0xFF8E8E93);
                }
            }
            case SETTINGS -> big(c, "Settings", W / 2, 28, 0xFFFFFFFF);
            case MAPS -> {
                if (mapTab == 0) {
                    MapView.update(client, zoom);
                    c.drawTexture(RenderPipelines.GUI_TEXTURED, MapView.ID, x + 8, y + 30, 0, 0, 148, 148,
                            MapView.SIZE, MapView.SIZE, MapView.SIZE, MapView.SIZE);
                    var me = client.player.getBlockPos();
                    var server = client.getCurrentServerEntry();
                    String here = server == null ? "" : server.address;
                    for (var friend : Share.FRIENDS.entrySet()) { // friends on this server and world
                        Share.Info f = friend.getValue();
                        if (f.server.equals(here) && f.world.equals(client.world.getRegistryKey().getValue().getPath()))
                            marker(c, (f.x - me.getX()) / zoom, (f.z - me.getZ()) / zoom, 0xFF34C759, friend.getKey());
                    }
                    if (d.waypoint != null) {
                        String[] w = d.waypoint.split(" ");
                        marker(c, (Integer.parseInt(w[0]) - me.getX()) / zoom, (Integer.parseInt(w[2]) - me.getZ()) / zoom, 0xFFFF453A, "Saved");
                    }
                    marker(c, 0, 0, 0xFF2F7CF6, "");
                    text(c, "N", 80, 32, 0xFFFFFFFF);
                } else {
                    big(c, "Places", W / 2, 28, 0xFFFFFFFF);
                    line(c, "You: " + position(), 56);
                    line(c, "Facing: " + client.player.getHorizontalFacing().asString(), 72);
                    line(c, "Saved: " + (d.waypoint == null ? "none" : d.waypoint), 88);
                }
            }
            case GAMES -> {
                if (game == 0) big(c, "Games", W / 2, 28, 0xFFFFFFFF);
                else Games.draw(game, c, textRenderer, x, y);
            }
            case COMPOSE -> {
                c.drawCenteredTextWithShadow(textRenderer, composing == 2 ? "New story" : "New post", x + W / 2, y + 30, 0xFFFFFFFF);
                picture(c, "full", 6, 42, 152, 84);
                if (composing == 1) line(c, "Caption:", 127);
            }
            case STORY -> {
                if (d.stories.isEmpty()) line(c, "No stories right now", 90);
                else {
                    for (int i = 0; i < d.stories.size(); i++)
                        c.fill(x + 8 + i * 148 / d.stories.size(), y + 26, x + 7 + (i + 1) * 148 / d.stories.size(), y + 28, i <= story ? 0xFFFFFFFF : 0xFF55555A);
                    Store.Post p = d.stories.get(story);
                    text(c, p.from, 8, 34, 0xFFFFFFFF);
                    picture(c, "story", 3, 62, 158, 110);
                }
            }
            case CLOCK -> {
                if (clockTab == 0) {
                    for (int i = 0; i < Math.min(4, d.alarms.size()); i++) {
                        Store.Alarm al = d.alarms.get(i);
                        big(c, String.format("%02d:%02d", al.hour, al.minute), 36, 54 + i * 22, al.on ? 0xFFFFFFFF : 0xFF6B6B70);
                    }
                    c.drawCenteredTextWithShadow(textRenderer, "New: " + String.format("%02d:%02d", newHour, newMinute), x + W / 2, y + 150, 0xFFFF9F0A);
                } else if (clockTab == 1) big(c, Clock.format(Clock.timer()), W / 2, 74, 0xFFFFFFFF);
                else if (clockTab == 2) {
                    big(c, Clock.format(Clock.watch()) + "." + Clock.watch() / 100 % 10, W / 2, 74, 0xFFFFFFFF);
                    c.drawCenteredTextWithShadow(textRenderer, "Lap " + Clock.format(Clock.lap), x + W / 2, y + 108, 0xFF8E8E93);
                } else {
                    big(c, java.time.LocalTime.now().toString().substring(0, 5), W / 2, 60, 0xFFFFFFFF);
                    line(c, "Minecraft time: " + time, 100);
                    line(c, "Day " + (client.world.getTimeOfDay() / 24000 + 1), 114);
                }
            }
            case LOCK -> {
                int up = keypad || settingCode ? 0 : (int) pull / 2;
                c.getMatrices().pushMatrix();
                c.getMatrices().translate(x + W / 2f, y + 24 - up);
                c.getMatrices().scale(3, 3);
                c.drawCenteredTextWithShadow(textRenderer, time, 0, 0, 0xFFFFFFFF);
                c.getMatrices().popMatrix();
                c.drawCenteredTextWithShadow(textRenderer, java.time.LocalDate.now().toString(), x + W / 2, y + 52 - up, 0xFFE0E0E0);
                if (settingCode || keypad)
                    c.drawCenteredTextWithShadow(textRenderer, (settingCode ? "New code " : "Passcode ") + "*".repeat(typed.length()), x + W / 2, y + 80, 0xFFFFFFFF);
                else {
                    c.drawCenteredTextWithShadow(textRenderer, "Pull up to unlock", x + W / 2, y + H - 24 - (int) pull, 0xFFFFFFFF);
                    Ui.round(c, x + 47, y + H - 12 - (int) pull, x + 117, y + H - 8 - (int) pull, 2, 0xFFFFFFFF, 0xFFFFFFFF);
                }
            }
            case NOTES -> {
                if (note >= 0) break;
                text(c, "Notes", 8, 32, 0xFFFFD60A);
                if (d.notes.isEmpty()) text(c, "No notes yet", 8, 56, 0xFF8E8E93);
                for (int i = page * 5; i < Math.min(d.notes.size(), page * 5 + 5); i++) {
                    int row = 46 + (i % 5) * 28;
                    String[] parts = d.notes.get(i).strip().split("\n", 2);
                    Ui.round(c, x + 6, y + row, x + W - 6, y + row + 26, 6, 0xFF1C1C1E, 0xFF1C1C1E);
                    text(c, parts[0], 12, row + 4, 0xFFFFFFFF);
                    text(c, parts.length > 1 ? parts[1].replace('\n', ' ') : "No more text", 12, row + 15, 0xFF8E8E93);
                }
            }
            case CALC -> big(c, shown, W / 2, 44, 0xFFFFFFFF);
            case FRIENDS -> {
                if (watching == null) {
                    big(c, friendTab == 0 ? "Friends" : "Sharing", W / 2, 28, 0xFFFFFFFF);
                    if (friendTab == 1) c.drawCenteredTextWithShadow(textRenderer, Share.with == null ? "Your location is private" : "Sharing with " + Share.with, x + W / 2, y + 64, 0xFFFFFFFF);
                    break;
                }
                c.drawCenteredTextWithShadow(textRenderer, watching, x + W / 2, y + 28, 0xFFFFFFFF);
                Share.Info i = Share.FRIENDS.get(watching);
                if (i == null || i.slots == null || i.slots.size() < 36) line(c, "Not sharing with you", 56);
                else if (friendTab == 0) {
                    String[] rows = {"Server: " + i.server, "World: " + i.world, "XYZ: " + i.x + " " + i.y + " " + i.z,
                            "Holding: " + i.held, "Updated " + (System.currentTimeMillis() - i.received) / 1000 + "s ago", "Health " + (int) i.health + "/20"};
                    for (int n = 0; n < rows.length; n++) line(c, rows[n], 46 + n * 15);
                    c.fill(x + 8, y + 138, x + 156, y + 144, 0xFF3A3A3C);
                    c.fill(x + 8, y + 138, x + 8 + (int) (148 * Math.clamp(i.health / 20, 0f, 1f)), y + 144, 0xFFFF453A);
                } else {
                    line(c, "Inventory", 46);
                    line(c, "Hotbar", 126);
                    for (int n = 0; n < 36; n++) {
                        int px = x + 2 + n % 9 * 18, py = y + (n < 9 ? 138 : 40 + n / 9 * 18);
                        c.fill(px, py, px + 17, py + 17, 0xFF2C2C2E);
                        String[] slot = i.slots.get(n).split(",");
                        Identifier id = Identifier.tryParse(slot[0]);
                        if (id == null || slot.length < 2) continue;
                        ItemStack stack = new ItemStack(Registries.ITEM.get(id));
                        if (stack.isEmpty()) continue;
                        c.drawItem(stack, px, py);
                        if (!slot[1].equals("1")) c.drawTextWithShadow(textRenderer, slot[1], px + 17 - textRenderer.getWidth(slot[1]), py + 9, 0xFFFFFFFF);
                    }
                }
            }
            default -> { }
        }
    }
}

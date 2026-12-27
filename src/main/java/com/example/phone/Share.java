package com.example.phone;

import com.google.gson.Gson;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import java.util.*;

/** Location sharing: off until you choose a friend, and never saved between game launches. */
public class Share {
    public static class Info {
        public String server, world, held;
        public int x, y, z;
        public float health;
        public List<String> hotbar, inventory, slots;
        public transient long received;
    }

    public static String with;
    public static final Map<String, Info> FRIENDS = new HashMap<>();
    private static int ticks;

    public static void stop() {
        if (with != null) Net.send("unloc", with, "");
        with = null;
    }

    public static void tick(MinecraftClient mc) {
        if (with == null || ++ticks % 20 != 0) return;
        if (!Net.online.contains(with)) { with = null; return; }
        if (mc.player == null || mc.world == null) return;
        Info i = new Info();
        var server = mc.getCurrentServerEntry();
        i.server = server == null ? "Singleplayer / LAN" : server.address;
        i.world = mc.world.getRegistryKey().getValue().getPath();
        var p = mc.player.getBlockPos();
        i.x = p.getX(); i.y = p.getY(); i.z = p.getZ();
        i.health = mc.player.getHealth();
        i.held = name(mc.player.getMainHandStack());
        i.hotbar = new ArrayList<>();
        i.inventory = new ArrayList<>();
        i.slots = new ArrayList<>(); // "item id,count" for drawing the icons
        for (int n = 0; n < 36; n++) {
            ItemStack stack = mc.player.getInventory().getStack(n);
            i.slots.add(net.minecraft.registry.Registries.ITEM.getId(stack.getItem()) + "," + stack.getCount());
            if (!stack.isEmpty()) (n < 9 ? i.hotbar : i.inventory).add(name(stack));
        }
        Net.send("loc", with, new Gson().toJson(i));
    }

    private static String name(ItemStack s) {
        return s.isEmpty() ? "nothing" : s.getName().getString() + " x" + s.getCount();
    }

    public static void receive(String from, String data) {
        try {
            Info i = new Gson().fromJson(data, Info.class);
            if (i == null || i.hotbar == null || i.inventory == null) return;
            i.received = System.currentTimeMillis();
            FRIENDS.put(from, i);
        } catch (RuntimeException ignored) { }
    }
}

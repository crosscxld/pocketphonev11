package com.example.phone;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import java.awt.image.BufferedImage;

/** Top-down map of the chunks your game has loaded. */
public class MapView {
    public static final Identifier ID = Identifier.of("pocketphone", "map");
    public static final int SIZE = 74;
    private static long last;
    private static int lastZoom;

    public static void update(MinecraftClient mc, int zoom) {
        if (System.currentTimeMillis() - last < 1000 && zoom == lastZoom) return;
        last = System.currentTimeMillis();
        lastZoom = zoom;
        var world = mc.world;
        BlockPos me = mc.player.getBlockPos();
        BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        BlockPos.Mutable pos = new BlockPos.Mutable();
        boolean nether = world.getRegistryKey() == World.NETHER;
        for (int x = 0; x < SIZE; x++) {
            int previous = me.getY();
            for (int z = 0; z < SIZE; z++) {
                int wx = me.getX() + (x - SIZE / 2) * zoom, wz = me.getZ() + (z - SIZE / 2) * zoom;
                int y = nether ? me.getY() + 3 : world.getTopY(Heightmap.Type.WORLD_SURFACE, wx, wz) - 1;
                pos.set(wx, y, wz);
                BlockState state = world.getBlockState(pos);
                for (int n = 0; nether && state.isAir() && n < 24; n++) state = world.getBlockState(pos.set(wx, --y, wz));
                int color = state.getMapColor(world, pos).color;
                if (color == 0) color = 0x2C2C2E;
                int light = y > previous ? 112 : y < previous ? 82 : 98;
                previous = y;
                int r = Math.min(255, (color >> 16 & 255) * light / 100);
                int g = Math.min(255, (color >> 8 & 255) * light / 100);
                int b = Math.min(255, (color & 255) * light / 100);
                img.setRGB(x, z, 0xFF000000 | r << 16 | g << 8 | b);
            }
        }
        Call.upload(ID, img);
    }
}

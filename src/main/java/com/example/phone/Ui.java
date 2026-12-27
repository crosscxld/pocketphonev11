package com.example.phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;

/** Smooth shapes, flat buttons and the app icons. */
public class Ui {
    public static void round(DrawContext c, int x1, int y1, int x2, int y2, int r, int top, int bottom) {
        int h = y2 - y1;
        for (int row = 0; row < h; row++) {
            int edge = Math.min(row, h - 1 - row);
            int inset = edge >= r ? 0 : (int) Math.round(r - Math.sqrt(r * r - Math.pow(r - edge - 0.5, 2)));
            float t = (float) row / Math.max(1, h - 1);
            int color = 0;
            for (int s = 0; s < 32; s += 8) {
                int a = top >>> s & 255, b = bottom >>> s & 255;
                color |= (int) (a + (b - a) * t) << s;
            }
            c.fill(x1 + inset, y1 + row, x2 - inset, y1 + row + 1, color);
        }
    }

    // 8x8 glyphs, one byte per row
    private static final long[] GLYPHS = {
            0x007EFFFFFF7E2000L, // chat
            0x60F0E0604633170EL, // call
            0x0018FFE7C3E7FF00L, // camera
            0xFF81858DB9F181FFL, // photos
            0x1818187E7E181818L, // snapgram
            0x3C7E66667E3C1818L, // maps
            0x3C4A89898F81423CL, // clock
            0x18DBFF6666FFDB18L, // settings
            0x7E428142BD81BD7EL, // notes
            0xFF81FF99FF99FF00L, // calc
            0x6666006666FF0000L, // friends
            0x007EDBC3DBFF6600L  // games
    };
    private static final int[] TILES = {0xFF34C77B, 0xFF2FA8E0, 0xFF6B7280, 0xFFE8883A, 0xFF14B8A6,
            0xFF4F7DF3, 0xFF23232B, 0xFF8B8F98, 0xFFE5B72F, 0xFF57534E, 0xFF8B5CF6, 0xFFE0447C};

    public static void icon(DrawContext c, int i, int x, int y) {
        round(c, x, y, x + 24, y + 24, 7, TILES[i], TILES[i]);
        for (int row = 0; row < 8; row++)
            for (int col = 0; col < 8; col++)
                if ((GLYPHS[i] >>> (63 - row * 8 - col) & 1) != 0)
                    c.fill(x + 4 + col * 2, y + 4 + row * 2, x + 6 + col * 2, y + 6 + row * 2, 0xFFFFFFFF);
    }

    public static class Flat extends ClickableWidget {
        private final Runnable action;
        private int fill = 0xFF1C1C1E, ink = 0xFFFFFFFF;

        public Flat tint(int fill, int ink) {
            this.fill = fill;
            this.ink = ink;
            return this;
        }

        public Flat(int x, int y, int w, int h, String label, Runnable action) {
            super(x, y, w, h, Text.literal(label));
            this.action = action;
        }

        @Override
        protected void renderWidget(DrawContext c, int mx, int my, float delta) {
            var font = MinecraftClient.getInstance().textRenderer;
            if (getMessage().getString().isEmpty()) return; // invisible touch area
            int color = isHovered() ? fill + 0x00181818 : fill;
            round(c, getX(), getY(), getX() + width, getY() + height, Math.min(height / 2, 9), color, color);
            c.drawCenteredTextWithShadow(font, font.trimToWidth(getMessage().getString(), width - 6),
                    getX() + width / 2, getY() + (height - 8) / 2, ink);
        }

        @Override
        public void onClick(Click click, boolean doubled) { action.run(); }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) { appendDefaultNarrations(builder); }
    }
}

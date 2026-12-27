package com.example.phone;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import java.util.*;

/** 1 = Snake, 2 = 2048, 3 = Tic-tac-toe against the computer. */
public class Games {
    private static final Random RANDOM = new Random();
    private static final LinkedList<int[]> snake = new LinkedList<>();
    private static int[] apple;
    private static int dx, dy, lastDx, ticks, score;
    private static int lastDy;
    private static boolean over;
    private static final int[] tiles = new int[16];
    public static final char[] board = new char[9];

    public static void start(int game) {
        over = false;
        score = 0;
        if (game == 1) {
            snake.clear();
            snake.add(new int[]{5, 7});
            dx = 1; dy = 0; lastDx = 1; lastDy = 0;
            apple = new int[]{10, 7};
        } else if (game == 2) {
            Arrays.fill(tiles, 0);
            spawn();
            spawn();
        } else Arrays.fill(board, ' ');
    }

    public static void move(int game, int x, int y) {
        if (over) return;
        if (game == 1) {
            if (x != -lastDx || y != -lastDy) { dx = x; dy = y; }
        } else if (game == 2) slide(x, y);
    }

    public static void tick(int game) {
        if (game != 1 || over || ++ticks % 4 != 0) return;
        int[] head = {snake.getFirst()[0] + dx, snake.getFirst()[1] + dy};
        lastDx = dx;
        lastDy = dy;
        if (head[0] < 0 || head[1] < 0 || head[0] > 14 || head[1] > 14
                || snake.stream().anyMatch(p -> p[0] == head[0] && p[1] == head[1])) {
            over = true;
            return;
        }
        snake.addFirst(head);
        if (head[0] == apple[0] && head[1] == apple[1]) {
            score++;
            do apple = new int[]{RANDOM.nextInt(15), RANDOM.nextInt(15)};
            while (snake.stream().anyMatch(p -> p[0] == apple[0] && p[1] == apple[1]));
        } else snake.removeLast();
    }

    private static void spawn() {
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < 16; i++) if (tiles[i] == 0) free.add(i);
        if (!free.isEmpty()) tiles[free.get(RANDOM.nextInt(free.size()))] = RANDOM.nextInt(10) == 0 ? 4 : 2;
    }

    private static void slide(int x, int y) {
        boolean moved = false;
        for (int line = 0; line < 4; line++) {
            int[] at = new int[4];
            for (int i = 0; i < 4; i++) {
                int k = x + y > 0 ? 3 - i : i;
                at[i] = x != 0 ? line * 4 + k : k * 4 + line;
            }
            int[] out = new int[4];
            int n = 0;
            boolean merged = false;
            for (int i : at) {
                int v = tiles[i];
                if (v == 0) continue;
                if (n > 0 && out[n - 1] == v && !merged) { out[n - 1] *= 2; score += v * 2; merged = true; }
                else { out[n++] = v; merged = false; }
            }
            for (int i = 0; i < 4; i++) {
                moved |= tiles[at[i]] != out[i];
                tiles[at[i]] = out[i];
            }
        }
        if (moved) spawn();
    }

    private static boolean wins(char p) {
        int[][] lines = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};
        for (int[] l : lines) if (board[l[0]] == p && board[l[1]] == p && board[l[2]] == p) return true;
        return false;
    }

    public static void play(int cell) {
        if (over || board[cell] != ' ') return;
        board[cell] = 'X';
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < 9; i++) if (board[i] == ' ') free.add(i);
        if (wins('X') || free.isEmpty()) { over = true; return; }
        int choice = free.get(RANDOM.nextInt(free.size()));
        for (char p : new char[]{'X', 'O'}) // block, then prefer winning
            for (int i : free) {
                board[i] = p;
                if (wins(p)) choice = i;
                board[i] = ' ';
            }
        board[choice] = 'O';
        over = wins('O') || free.size() == 1;
    }

    public static void draw(int game, DrawContext c, TextRenderer font, int x, int y) {
        String status = "Score " + score + (over ? " - Game over" : "");
        if (game == 1) {
            c.fill(x + 22, y + 40, x + 142, y + 160, 0xFF1C1C1E);
            for (int[] p : snake) c.fill(x + 23 + p[0] * 8, y + 41 + p[1] * 8, x + 29 + p[0] * 8, y + 47 + p[1] * 8, 0xFF34C759);
            c.fill(x + 23 + apple[0] * 8, y + 41 + apple[1] * 8, x + 29 + apple[0] * 8, y + 47 + apple[1] * 8, 0xFFFF453A);
        } else if (game == 2) {
            for (int i = 0; i < 16; i++) {
                int px = x + 22 + i % 4 * 30, py = y + 40 + i / 4 * 30;
                int color = tiles[i] == 0 ? 0xFF1C1C1E : 0xFF000000 | 0xC06030 + Integer.numberOfTrailingZeros(tiles[i]) * 0x000F14;
                Ui.round(c, px, py, px + 28, py + 28, 5, color, color);
                if (tiles[i] > 0) c.drawCenteredTextWithShadow(font, String.valueOf(tiles[i]), px + 14, py + 10, 0xFFFFFFFF);
            }
        } else status = !over ? "You are X" : wins('X') ? "You win!" : wins('O') ? "Computer wins" : "Draw";
        c.drawCenteredTextWithShadow(font, status, x + 82, y + 28, 0xFFFFFFFF);
    }
}

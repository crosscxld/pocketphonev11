package com.example.phone;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import java.time.LocalTime;

/** Alarms, timer and stopwatch keep running while the phone is closed. */
public class Clock {
    public static long timerSet = 5 * 60_000, timerLeft = timerSet, timerEnd, watchStart, watchSaved, lap;
    public static boolean timerOn, watchOn;
    private static int ringTicks, lastMinute = -1;

    public static boolean ringing() { return ringTicks > 0; }
    public static void quiet() { ringTicks = 0; }
    public static long timer() { return timerOn ? Math.max(0, timerEnd - System.currentTimeMillis()) : timerLeft; }
    public static long watch() { return watchSaved + (watchOn ? System.currentTimeMillis() - watchStart : 0); }

    public static String format(long ms) {
        return String.format("%02d:%02d", ms / 60_000, ms / 1000 % 60);
    }

    private static void ring(String what) {
        ringTicks = 600; // 30 seconds
        SystemToast.add(MinecraftClient.getInstance().getToastManager(), SystemToast.Type.PERIODIC_NOTIFICATION,
                Text.literal(what), Text.literal("Press H to stop"));
    }

    public static void tick(MinecraftClient mc) {
        if (timerOn && timer() == 0) {
            timerOn = false;
            timerLeft = timerSet;
            ring("Timer done");
        }
        LocalTime now = LocalTime.now();
        int minute = now.getHour() * 60 + now.getMinute();
        if (minute != lastMinute) {
            lastMinute = minute;
            for (Store.Alarm a : Store.data.alarms)
                if (a.on && a.hour * 60 + a.minute == minute) ring("Alarm");
        }
        if (ringTicks > 0 && ringTicks-- % 10 == 0 && mc.player != null)
            mc.player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
    }
}

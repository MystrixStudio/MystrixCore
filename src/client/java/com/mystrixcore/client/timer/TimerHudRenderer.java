package com.mystrixcore.client.timer;

import com.mystrixcore.timer.network.ScopedTimerSyncPayload;
import com.mystrixcore.timer.network.TimerSyncPayload;
import com.mystrixcore.timer.registry.TimerSounds;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Renders legacy global timers and region-scoped timers without two HUDs fighting each other. */
public final class TimerHudRenderer {
    private static final int TOP_OFFSET = 4;
    private static final int TEXT_COLOR = 0xFFFFFFFF;

    private static TimerSyncPayload.DisplayState globalState = TimerSyncPayload.DisplayState.HIDDEN;
    private static int globalSeconds;
    private static long globalReceivedAtNanos;
    private static final Map<String, ScopedView> scoped = new LinkedHashMap<>();
    private static long touchSequence;

    private static SoundInstance currentSound;
    private static int lastFormattedSeconds = Integer.MIN_VALUE;
    private static String cachedText = "00:00";

    private TimerHudRenderer() {
    }

    public static void apply(TimerSyncPayload payload) {
        stopCurrentSound();
        globalState = payload.state();
        globalSeconds = Math.max(0, payload.secondsRemaining());
        globalReceivedAtNanos = System.nanoTime();
        invalidateTextCache();
        playCue(payload.soundCue());
    }

    public static void applyScoped(ScopedTimerSyncPayload payload) {
        stopCurrentSound();
        String id = payload.timerId();
        if (id == null || id.isBlank()) return;
        if (payload.state() == TimerSyncPayload.DisplayState.HIDDEN) {
            scoped.remove(id);
        } else {
            scoped.put(id, new ScopedView(payload.state(), Math.max(0, payload.secondsRemaining()), ++touchSequence, System.nanoTime()));
        }
        invalidateTextCache();
        playCue(payload.soundCue());
    }

    public static void clear() {
        stopCurrentSound();
        globalState = TimerSyncPayload.DisplayState.HIDDEN;
        globalSeconds = 0;
        globalReceivedAtNanos = 0L;
        scoped.clear();
        touchSequence = 0L;
        invalidateTextCache();
    }

    public static void render(GuiGraphics graphics, DeltaTracker tickCounter) {
        View view = activeView();
        if (view.state == TimerSyncPayload.DisplayState.HIDDEN) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) return;

        if (view.seconds != lastFormattedSeconds) {
            cachedText = (view.state == TimerSyncPayload.DisplayState.PAUSED ? "PAUSA · " : "") + formatDuration(view.seconds);
            lastFormattedSeconds = view.seconds;
        }

        Font font = minecraft.font;
        int x = (graphics.guiWidth() - font.width(cachedText)) / 2;
        graphics.drawString(font, cachedText, x, TOP_OFFSET, TEXT_COLOR, true);
    }

    private static View activeView() {
        ScopedView selected = null;
        for (ScopedView candidate : scoped.values()) {
            if (selected == null || candidate.touched > selected.touched) selected = candidate;
        }
        if (selected != null) {
            int seconds = selected.seconds;
            if (selected.state == TimerSyncPayload.DisplayState.RUNNING && seconds > 0) {
                long elapsedNanos = Math.max(0L, System.nanoTime() - selected.receivedAtNanos);
                long elapsedSeconds = elapsedNanos / 1_000_000_000L;
                seconds = (int) Math.max(0L, (long) seconds - elapsedSeconds);
            }
            return new View(selected.state, seconds);
        }
        int seconds = globalSeconds;
        if (globalState == TimerSyncPayload.DisplayState.RUNNING && seconds > 0 && globalReceivedAtNanos > 0L) {
            long elapsedNanos = Math.max(0L, System.nanoTime() - globalReceivedAtNanos);
            long elapsedSeconds = elapsedNanos / 1_000_000_000L;
            seconds = (int) Math.max(0L, (long) seconds - elapsedSeconds);
        }
        return new View(globalState, seconds);
    }

    private static void invalidateTextCache() {
        lastFormattedSeconds = Integer.MIN_VALUE;
    }

    private static void playCue(TimerSyncPayload.SoundCue cue) {
        SoundEvent sound = switch (cue) {
            case NORMAL -> TimerSounds.COUNTDOWN_NORMAL;
            case WARNING -> TimerSounds.COUNTDOWN_WARNING;
            case FINAL -> TimerSounds.COUNTDOWN_FINAL;
            case NONE -> null;
        };
        if (sound != null) {
            currentSound = SimpleSoundInstance.forUI(sound, 1.0F, 1.0F);
            Minecraft.getInstance().getSoundManager().play(currentSound);
        }
    }

    private static void stopCurrentSound() {
        if (currentSound != null) {
            Minecraft.getInstance().getSoundManager().stop(currentSound);
            currentSound = null;
        }
    }

    private static String formatDuration(int totalSeconds) {
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private record View(TimerSyncPayload.DisplayState state, int seconds) {}
    private record ScopedView(TimerSyncPayload.DisplayState state, int seconds, long touched, long receivedAtNanos) {}
}

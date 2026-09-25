package com.mystrixcore.client.timer;

import com.mystrixcore.client.ui.MystrixUiStyle;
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

/**
 * Renders the active timer. Global and region-scoped timers share the same view so they never
 * overlap; scoped timers have visual priority while the player belongs to them.
 */
public final class TimerHudRenderer {
    private static final int TOP_OFFSET = 8;

    private static TimerSyncPayload.DisplayState globalState = TimerSyncPayload.DisplayState.HIDDEN;
    private static int globalSeconds;
    private static long globalReceivedAtNanos;
    private static final Map<String, ScopedView> scoped = new LinkedHashMap<>();
    private static long touchSequence;

    private static SoundInstance currentSound;
    private static int lastFormattedSeconds = Integer.MIN_VALUE;
    private static String cachedText = "00:00";

    private TimerHudRenderer() {}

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
            scoped.put(id, new ScopedView(
                    payload.state(),
                    Math.max(0, payload.secondsRemaining()),
                    ++touchSequence,
                    System.nanoTime()
            ));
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

    public static boolean isVisible() {
        return globalState != TimerSyncPayload.DisplayState.HIDDEN || !scoped.isEmpty();
    }

    public static void render(GuiGraphics graphics, DeltaTracker tickCounter) {
        renderAt(graphics, tickCounter, TOP_OFFSET);
    }

    public static void renderAt(GuiGraphics graphics, DeltaTracker tickCounter, int topOffset) {
        View view = activeView();
        if (view.state == TimerSyncPayload.DisplayState.HIDDEN) return;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) return;

        if (view.seconds != lastFormattedSeconds) {
            cachedText = formatDuration(view.seconds);
            lastFormattedSeconds = view.seconds;
        }

        Font font = minecraft.font;
        int color = urgencyColor(view);
        int boxW = Math.max(64, font.width(cachedText) + 22);
        int x = (graphics.guiWidth() - boxW) / 2;

        MystrixUiStyle.panel(graphics, x, topOffset, boxW, 22, 0);
        graphics.fill(x, topOffset, x + 3, topOffset + 22, color);
        graphics.drawCenteredString(font, cachedText, graphics.guiWidth() / 2, topOffset + 7, color);
    }

    private static int urgencyColor(View view) {
        return switch (view.state) {
            case PAUSED, STOPWATCH_PAUSED -> MystrixUiStyle.WARNING;
            case COUNTDOWN_STOPPED, STOPWATCH_STOPPED -> MystrixUiStyle.MUTED;
            case FINISHED -> MystrixUiStyle.SUCCESS;
            case RUNNING -> view.seconds <= 10 ? MystrixUiStyle.ERROR
                    : view.seconds <= 30 ? MystrixUiStyle.WARNING : MystrixUiStyle.TEXT;
            default -> MystrixUiStyle.TEXT;
        };
    }

    private static View activeView() {
        ScopedView selected = null;
        for (ScopedView candidate : scoped.values()) {
            if (selected == null || candidate.touched > selected.touched) selected = candidate;
        }
        if (selected != null) {
            int seconds = interpolate(selected.state, selected.seconds, selected.receivedAtNanos);
            return new View(selected.state, seconds);
        }
        return new View(globalState, interpolate(globalState, globalSeconds, globalReceivedAtNanos));
    }

    private static int interpolate(TimerSyncPayload.DisplayState state, int baseSeconds, long receivedAtNanos) {
        if (receivedAtNanos <= 0L) return baseSeconds;
        long elapsedNanos = Math.max(0L, System.nanoTime() - receivedAtNanos);
        long elapsedSeconds = elapsedNanos / 1_000_000_000L;
        if (state == TimerSyncPayload.DisplayState.RUNNING) {
            return (int) Math.max(0L, (long) baseSeconds - elapsedSeconds);
        }
        if (state == TimerSyncPayload.DisplayState.STOPWATCH_RUNNING) {
            return (int) Math.min(Integer.MAX_VALUE, (long) baseSeconds + elapsedSeconds);
        }
        return baseSeconds;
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

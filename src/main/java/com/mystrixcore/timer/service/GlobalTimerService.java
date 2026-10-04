package com.mystrixcore.timer.service;

import com.mystrixcore.scheduler.CoreSchedulerService;
import com.mystrixcore.timer.TimerModule;
import com.mystrixcore.timer.network.TimerSyncPayload;
import com.mystrixcore.timer.util.TimerMessages;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * Global OP-controlled timer. Supports countdown and stopwatch modes without a ticking server loop.
 * The scheduler wakes only when a countdown needs warning/final updates.
 */
public final class GlobalTimerService {
    private static final int TICKS_PER_SECOND = 20;
    private static final int FINISHED_DISPLAY_TICKS = 60;
    private static final int WARNING_SECONDS = 10;
    private static final String WAKE_KEY = "mystrixcore:global_timer:wake";
    private static final String HIDE_KEY = "mystrixcore:global_timer:hide";

    private static TimerState state = TimerState.IDLE;
    private static TimerMode mode = TimerMode.COUNTDOWN;
    private static int baseTicks;
    private static long referenceTick;
    private static long generation;
    private static int lastDisplayedSecond = -1;
    private static boolean visible = true;
    private static boolean soundEnabled = false;

    private GlobalTimerService() {}

    /** Legacy compatibility: starts a countdown. */
    public static synchronized boolean start(MinecraftServer server, int durationSeconds) {
        return startCountdown(server, durationSeconds);
    }

    public static synchronized boolean startCountdown(MinecraftServer server, int durationSeconds) {
        if (!validSeconds(server, durationSeconds, false)) return false;
        cancelScheduled();
        mode = TimerMode.COUNTDOWN;
        state = TimerState.RUNNING;
        baseTicks = Math.multiplyExact(durationSeconds, TICKS_PER_SECOND);
        referenceTick = now();
        generation++;
        lastDisplayedSecond = durationSeconds;
        visible = true;
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info(
                "Countdown iniciado: " + formatDuration(durationSeconds)
                        + " | sonido=" + (soundEnabled ? "on" : "off") + "."
        ));
        scheduleNextWake(generation);
        return true;
    }

    public static synchronized boolean startStopwatch(MinecraftServer server) {
        return startStopwatch(server, 0);
    }

    public static synchronized boolean startStopwatch(MinecraftServer server, int initialSeconds) {
        if (!validSeconds(server, initialSeconds, true)) return false;
        cancelScheduled();
        mode = TimerMode.STOPWATCH;
        state = TimerState.RUNNING;
        baseTicks = Math.multiplyExact(initialSeconds, TICKS_PER_SECOND);
        referenceTick = now();
        generation++;
        lastDisplayedSecond = initialSeconds;
        visible = true;
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info("Cronómetro iniciado en " + formatDuration(initialSeconds) + "."));
        return true;
    }

    public static synchronized boolean pause(MinecraftServer server) {
        if (server == null || state != TimerState.RUNNING) return false;
        baseTicks = currentTicksInternal();
        state = TimerState.PAUSED;
        referenceTick = now();
        generation++;
        CoreSchedulerService.cancel(WAKE_KEY);
        lastDisplayedSecond = secondsForTicks(baseTicks);
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.warning(label() + " pausado en " + formatDuration(lastDisplayedSecond) + "."));
        return true;
    }

    public static synchronized boolean resume(MinecraftServer server) {
        if (server == null || state != TimerState.PAUSED) return false;
        if (mode == TimerMode.COUNTDOWN && baseTicks <= 0) return false;
        state = TimerState.RUNNING;
        referenceTick = now();
        generation++;
        lastDisplayedSecond = secondsForTicks(baseTicks);
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info(label() + " reanudado en " + formatDuration(lastDisplayedSecond) + "."));
        if (mode == TimerMode.COUNTDOWN) scheduleNextWake(generation);
        return true;
    }

    /** Stops and preserves the current displayed value. Use reset() to clear/hide it. */
    public static synchronized boolean stop(MinecraftServer server) {
        if (server == null || state == TimerState.IDLE) return false;
        if (state == TimerState.FINISHED) {
            baseTicks = 0;
        } else {
            baseTicks = currentTicksInternal();
        }
        state = TimerState.STOPPED;
        referenceTick = now();
        generation++;
        cancelScheduled();
        lastDisplayedSecond = secondsForTicks(baseTicks);
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.warning(label() + " detenido en " + formatDuration(lastDisplayedSecond) + "."));
        return true;
    }

    public static synchronized boolean reset(MinecraftServer server) {
        if (server == null) return false;
        boolean existed = state != TimerState.IDLE;
        resetInternal();
        broadcast(server, TimerSyncPayload.hidden());
        if (existed) notifyOperators(server, TimerMessages.warning("Timer reseteado."));
        return existed;
    }

    public static synchronized boolean setSeconds(MinecraftServer server, int seconds) {
        if (!validSeconds(server, seconds, true)) return false;
        if (state == TimerState.IDLE) {
            mode = TimerMode.COUNTDOWN;
            state = TimerState.STOPPED;
            visible = true;
        }
        baseTicks = Math.multiplyExact(seconds, TICKS_PER_SECOND);
        referenceTick = now();
        generation++;
        CoreSchedulerService.cancel(WAKE_KEY);
        if (state == TimerState.RUNNING && mode == TimerMode.COUNTDOWN) scheduleNextWake(generation);
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info(label() + " ajustado a " + formatDuration(seconds) + "."));
        return true;
    }

    public static synchronized boolean addSeconds(MinecraftServer server, int seconds) {
        if (server == null || state == TimerState.IDLE || seconds <= 0) return false;
        long next = (long) secondsValue() + seconds;
        if (next > TimerModule.TIMER_MAX_SECONDS) return false;
        return setSecondsPreservingState(server, (int) next);
    }

    public static synchronized boolean removeSeconds(MinecraftServer server, int seconds) {
        if (server == null || state == TimerState.IDLE || seconds <= 0) return false;
        int next = Math.max(0, secondsValue() - seconds);
        return setSecondsPreservingState(server, next);
    }

    private static boolean setSecondsPreservingState(MinecraftServer server, int seconds) {
        TimerState oldState = state;
        baseTicks = Math.multiplyExact(seconds, TICKS_PER_SECOND);
        referenceTick = now();
        generation++;
        state = oldState;
        CoreSchedulerService.cancel(WAKE_KEY);
        if (state == TimerState.RUNNING && mode == TimerMode.COUNTDOWN && seconds > 0) {
            scheduleNextWake(generation);
        }
        if (state == TimerState.RUNNING && mode == TimerMode.COUNTDOWN && seconds == 0) {
            finish(server);
            return true;
        }
        broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        return true;
    }

    public static synchronized boolean hide(MinecraftServer server) {
        if (server == null) return false;
        visible = false;
        broadcast(server, TimerSyncPayload.hidden());
        notifyOperators(server, TimerMessages.warning("HUD del timer ocultado; el estado sigue corriendo."));
        return true;
    }

    public static synchronized boolean show(MinecraftServer server) {
        if (server == null || state == TimerState.IDLE) return false;
        visible = true;
        broadcast(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info("HUD del timer visible."));
        return true;
    }

    /** Enables or disables countdown warning/final sounds. The preference survives timer reset. */
    public static synchronized boolean setSoundEnabled(MinecraftServer server, boolean enabled) {
        if (server == null) return false;
        soundEnabled = enabled;

        // Invalidate any pending wake so the scheduler immediately follows the new sound policy.
        generation++;
        CoreSchedulerService.cancel(WAKE_KEY);
        if (state == TimerState.RUNNING && mode == TimerMode.COUNTDOWN) {
            scheduleNextWake(generation);
        }

        // A NONE packet also stops a currently playing timer cue on the client.
        if (visible && state != TimerState.IDLE) {
            broadcast(server, currentPacket(TimerSyncPayload.SoundCue.NONE));
        }

        notifyOperators(server, enabled
                ? TimerMessages.success("Sonido del timer ACTIVADO.")
                : TimerMessages.warning("Sonido del timer DESACTIVADO."));
        return true;
    }

    public static synchronized void onPlayerLogin(ServerPlayer player) {
        if (player != null) sendIfSupported(player, visible ? currentPacket(TimerSyncPayload.SoundCue.NONE) : TimerSyncPayload.hidden());
    }

    public static synchronized void clear() {
        resetInternal();
    }

    public static synchronized boolean isActive() { return state != TimerState.IDLE; }
    public static synchronized boolean isPaused() { return state == TimerState.PAUSED; }
    public static synchronized boolean isStopped() { return state == TimerState.STOPPED; }
    public static synchronized boolean isFinished() { return state == TimerState.FINISHED; }
    public static synchronized boolean isStopwatch() { return mode == TimerMode.STOPWATCH; }
    public static synchronized boolean isVisible() { return visible; }
    public static synchronized boolean isSoundEnabled() { return soundEnabled; }

    public static synchronized int secondsRemaining() { return secondsValue(); }
    public static synchronized int secondsValue() { return secondsForTicks(currentTicksInternal()); }

    public static synchronized String statusText() {
        if (state == TimerState.IDLE) {
            return "No hay ningún timer activo. | sonido=" + (soundEnabled ? "on" : "off");
        }
        String stateText = switch (state) {
            case RUNNING -> "RUNNING";
            case PAUSED -> "PAUSED";
            case STOPPED -> "STOPPED";
            case FINISHED -> "FINISHED";
            case IDLE -> "IDLE";
        };
        return "Modo=" + mode.name().toLowerCase(Locale.ROOT)
                + " | estado=" + stateText
                + " | valor=" + formatDuration(secondsValue())
                + " | hud=" + (visible ? "visible" : "oculto")
                + " | sonido=" + (soundEnabled ? "on" : "off");
    }

    private static synchronized void wake(long expectedGeneration) {
        if (mode != TimerMode.COUNTDOWN || state != TimerState.RUNNING || generation != expectedGeneration) return;
        MinecraftServer server = CoreSchedulerService.server();
        if (server == null) return;

        int remaining = currentTicksInternal();
        if (remaining <= 0) {
            finish(server);
            return;
        }

        int seconds = secondsForTicks(remaining);
        if (soundEnabled && seconds <= WARNING_SECONDS && seconds != lastDisplayedSecond) {
            lastDisplayedSecond = seconds;
            broadcastIfVisible(server, currentPacket(TimerSyncPayload.SoundCue.WARNING));
        }
        scheduleNextWake(expectedGeneration);
    }

    private static synchronized void finish(MinecraftServer server) {
        mode = TimerMode.COUNTDOWN;
        state = TimerState.FINISHED;
        baseTicks = 0;
        referenceTick = now();
        generation++;
        lastDisplayedSecond = 0;
        CoreSchedulerService.cancel(WAKE_KEY);
        if (visible) {
            TimerSyncPayload.SoundCue cue = soundEnabled
                    ? TimerSyncPayload.SoundCue.FINAL
                    : TimerSyncPayload.SoundCue.NONE;
            broadcast(server, new TimerSyncPayload(TimerSyncPayload.DisplayState.FINISHED, 0, cue));
        }
        notifyOperators(server, TimerMessages.success("¡Tiempo terminado!"));
        long expectedGeneration = generation;
        CoreSchedulerService.scheduleUnique(HIDE_KEY, FINISHED_DISPLAY_TICKS, () -> hideFinished(expectedGeneration));
    }

    private static synchronized void hideFinished(long expectedGeneration) {
        if (state != TimerState.FINISHED || generation != expectedGeneration) return;
        MinecraftServer server = CoreSchedulerService.server();
        resetInternal();
        if (server != null) broadcast(server, TimerSyncPayload.hidden());
    }

    private static void scheduleNextWake(long expectedGeneration) {
        if (mode != TimerMode.COUNTDOWN || state != TimerState.RUNNING || generation != expectedGeneration) return;
        int remaining = currentTicksInternal();
        int delay;
        if (remaining <= 0) {
            delay = 1;
        } else if (!soundEnabled) {
            // With sounds disabled the client interpolates the HUD locally, so the server only wakes at zero.
            delay = remaining;
        } else {
            int seconds = secondsForTicks(remaining);
            if (seconds > WARNING_SECONDS) {
                delay = Math.max(1, remaining - (WARNING_SECONDS * TICKS_PER_SECOND));
            } else {
                delay = Math.min(remaining, ticksUntilNextDisplayedSecond(remaining));
            }
        }
        CoreSchedulerService.scheduleUnique(WAKE_KEY, Math.max(1, delay), () -> wake(expectedGeneration));
    }

    private static int currentTicksInternal() {
        if (state == TimerState.RUNNING) {
            long elapsed = Math.max(0L, now() - referenceTick);
            if (mode == TimerMode.COUNTDOWN) {
                return (int) Math.max(0L, (long) baseTicks - elapsed);
            }
            return (int) Math.min((long) TimerModule.TIMER_MAX_SECONDS * TICKS_PER_SECOND,
                    (long) baseTicks + elapsed);
        }
        return Math.max(0, baseTicks);
    }

    private static int ticksUntilNextDisplayedSecond(int ticks) {
        if (ticks <= 1) return 1;
        int mod = ticks % TICKS_PER_SECOND;
        return mod == 0 ? TICKS_PER_SECOND : mod;
    }

    private static int secondsForTicks(int ticks) {
        return ticks <= 0 ? 0 : (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
    }

    private static long now() { return CoreSchedulerService.currentTick(); }

    private static TimerSyncPayload currentPacket(TimerSyncPayload.SoundCue cue) {
        if (state == TimerState.IDLE) return TimerSyncPayload.hidden();
        int seconds = secondsValue();
        TimerSyncPayload.DisplayState displayState;
        if (mode == TimerMode.STOPWATCH) {
            displayState = switch (state) {
                case RUNNING -> TimerSyncPayload.DisplayState.STOPWATCH_RUNNING;
                case PAUSED -> TimerSyncPayload.DisplayState.STOPWATCH_PAUSED;
                case STOPPED -> TimerSyncPayload.DisplayState.STOPWATCH_STOPPED;
                case FINISHED -> TimerSyncPayload.DisplayState.STOPWATCH_STOPPED;
                case IDLE -> TimerSyncPayload.DisplayState.HIDDEN;
            };
        } else {
            displayState = switch (state) {
                case RUNNING -> TimerSyncPayload.DisplayState.RUNNING;
                case PAUSED -> TimerSyncPayload.DisplayState.PAUSED;
                case STOPPED -> TimerSyncPayload.DisplayState.COUNTDOWN_STOPPED;
                case FINISHED -> TimerSyncPayload.DisplayState.FINISHED;
                case IDLE -> TimerSyncPayload.DisplayState.HIDDEN;
            };
        }
        return new TimerSyncPayload(displayState, seconds, cue);
    }

    private static void broadcastIfVisible(MinecraftServer server, TimerSyncPayload payload) {
        if (visible) broadcast(server, payload);
    }

    private static void broadcast(MinecraftServer server, TimerSyncPayload payload) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sendIfSupported(player, payload);
    }

    private static void sendIfSupported(ServerPlayer player, TimerSyncPayload payload) {
        if (ServerPlayNetworking.canSend(player, TimerSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    private static void notifyOperators(MinecraftServer server, Component message) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.createCommandSourceStack().hasPermission(TimerModule.OPERATOR_PERMISSION_LEVEL)) {
                player.sendSystemMessage(message);
            }
        }
    }

    private static boolean validSeconds(MinecraftServer server, int seconds, boolean allowZero) {
        if (server == null) return false;
        if (seconds < (allowZero ? 0 : 1)) return false;
        return seconds <= TimerModule.TIMER_MAX_SECONDS;
    }

    private static String label() {
        return mode == TimerMode.STOPWATCH ? "Cronómetro" : "Countdown";
    }

    private static void resetInternal() {
        cancelScheduled();
        state = TimerState.IDLE;
        mode = TimerMode.COUNTDOWN;
        baseTicks = 0;
        referenceTick = 0L;
        generation++;
        lastDisplayedSecond = -1;
        visible = true;
    }

    private static void cancelScheduled() {
        CoreSchedulerService.cancel(WAKE_KEY);
        CoreSchedulerService.cancel(HIDE_KEY);
    }

    public static String formatDuration(int totalSeconds) {
        int hours = totalSeconds / 3600;
        int minutes = (totalSeconds % 3600) / 60;
        int seconds = totalSeconds % 60;
        if (hours > 0) return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private enum TimerState { IDLE, RUNNING, PAUSED, STOPPED, FINISHED }
    private enum TimerMode { COUNTDOWN, STOPWATCH }
}

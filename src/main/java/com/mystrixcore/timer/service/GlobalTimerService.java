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

/** Legacy singleton timer retained for compatibility, backed by the central Core deadline queue. */
public final class GlobalTimerService {
    private static final int TICKS_PER_SECOND = 20;
    private static final int FINISHED_DISPLAY_TICKS = 60;
    private static final int WARNING_SECONDS = 10;
    private static final String WAKE_KEY = "mystrixcore:global_timer:wake";
    private static final String HIDE_KEY = "mystrixcore:global_timer:hide";

    private static TimerState state = TimerState.IDLE;
    private static int remainingTicks;
    private static long deadlineTick;
    private static long generation;
    private static int lastDisplayedSecond = -1;

    private GlobalTimerService() {}

    public static synchronized boolean start(MinecraftServer server, int durationSeconds) {
        if (server == null || durationSeconds <= 0 || durationSeconds > TimerModule.TIMER_MAX_SECONDS) return false;
        cancelScheduled();
        remainingTicks = Math.multiplyExact(durationSeconds, TICKS_PER_SECOND);
        deadlineTick = now() + remainingTicks;
        generation++;
        lastDisplayedSecond = durationSeconds;
        state = TimerState.RUNNING;

        broadcast(server, displayPacket(durationSeconds, TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info("Temporizador iniciado: " + formatDuration(durationSeconds) + "."));
        scheduleNextWake(generation);
        return true;
    }

    public static synchronized boolean pause(MinecraftServer server) {
        if (server == null || state != TimerState.RUNNING) return false;
        remainingTicks = remainingTicksInternal();
        state = TimerState.PAUSED;
        generation++;
        CoreSchedulerService.cancel(WAKE_KEY);
        lastDisplayedSecond = secondsForTicks(remainingTicks);
        broadcast(server, displayPacket(lastDisplayedSecond, TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.warning("Temporizador pausado en " + formatDuration(lastDisplayedSecond) + "."));
        return true;
    }

    public static synchronized boolean resume(MinecraftServer server) {
        if (server == null || state != TimerState.PAUSED || remainingTicks <= 0) return false;
        state = TimerState.RUNNING;
        deadlineTick = now() + remainingTicks;
        generation++;
        lastDisplayedSecond = secondsForTicks(remainingTicks);
        broadcast(server, displayPacket(lastDisplayedSecond, TimerSyncPayload.SoundCue.NONE));
        notifyOperators(server, TimerMessages.info("Temporizador reanudado: " + formatDuration(lastDisplayedSecond) + "."));
        scheduleNextWake(generation);
        return true;
    }

    public static synchronized boolean stop(MinecraftServer server) {
        if (server == null || state == TimerState.IDLE) return false;
        resetInternal();
        broadcast(server, TimerSyncPayload.hidden());
        notifyOperators(server, TimerMessages.warning("El temporizador fue cancelado."));
        return true;
    }

    public static synchronized void onPlayerLogin(ServerPlayer player) {
        if (player != null) sendIfSupported(player, currentPacket());
    }

    public static synchronized void clear() {
        resetInternal();
    }

    public static synchronized boolean isActive() { return state != TimerState.IDLE; }
    public static synchronized boolean isPaused() { return state == TimerState.PAUSED; }
    public static synchronized boolean isFinished() { return state == TimerState.FINISHED; }

    public static synchronized int secondsRemaining() {
        return secondsForTicks(remainingTicksInternal());
    }

    public static synchronized String statusText() {
        if (state == TimerState.IDLE) return "No hay ningún temporizador activo.";
        if (state == TimerState.FINISHED) return "El temporizador terminó.";
        return "Tiempo restante: " + formatDuration(secondsRemaining())
                + (state == TimerState.PAUSED ? " (pausado)." : ".");
    }

    private static synchronized void wake(long expectedGeneration) {
        if (state != TimerState.RUNNING || generation != expectedGeneration) return;
        MinecraftServer server = CoreSchedulerService.server();
        if (server == null) return;

        int remaining = remainingTicksInternal();
        if (remaining <= 0) {
            finish(server);
            return;
        }
        remainingTicks = remaining;
        int seconds = secondsForTicks(remaining);
        if (seconds <= WARNING_SECONDS && seconds != lastDisplayedSecond) {
            lastDisplayedSecond = seconds;
            broadcast(server, displayPacket(seconds, TimerSyncPayload.SoundCue.WARNING));
        }
        scheduleNextWake(expectedGeneration);
    }

    private static void finish(MinecraftServer server) {
        state = TimerState.FINISHED;
        remainingTicks = 0;
        generation++;
        lastDisplayedSecond = 0;
        CoreSchedulerService.cancel(WAKE_KEY);
        broadcast(server, new TimerSyncPayload(TimerSyncPayload.DisplayState.FINISHED, 0, TimerSyncPayload.SoundCue.FINAL));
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
        if (state != TimerState.RUNNING || generation != expectedGeneration) return;
        int remaining = remainingTicksInternal();
        int delay;
        if (remaining <= 0) {
            delay = 1;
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

    private static int remainingTicksInternal() {
        if (state == TimerState.RUNNING) {
            long value = deadlineTick - now();
            return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, value));
        }
        return Math.max(0, remainingTicks);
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

    private static TimerSyncPayload currentPacket() {
        if (state == TimerState.IDLE) return TimerSyncPayload.hidden();
        if (state == TimerState.FINISHED) {
            return new TimerSyncPayload(TimerSyncPayload.DisplayState.FINISHED, 0, TimerSyncPayload.SoundCue.NONE);
        }
        return displayPacket(secondsRemaining(), TimerSyncPayload.SoundCue.NONE);
    }

    private static TimerSyncPayload displayPacket(int seconds, TimerSyncPayload.SoundCue cue) {
        TimerSyncPayload.DisplayState displayState = state == TimerState.PAUSED
                ? TimerSyncPayload.DisplayState.PAUSED
                : TimerSyncPayload.DisplayState.RUNNING;
        return new TimerSyncPayload(displayState, seconds, cue);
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

    private static void resetInternal() {
        cancelScheduled();
        state = TimerState.IDLE;
        remainingTicks = 0;
        deadlineTick = 0L;
        generation++;
        lastDisplayedSecond = -1;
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

    private enum TimerState { IDLE, RUNNING, PAUSED, FINISHED }
}

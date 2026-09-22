package com.mystrixcore.timer.service;

import com.mystrixcore.MystrixCore;
import com.mystrixcore.scheduler.CoreSchedulerService;
import com.mystrixcore.timer.TimerModule;
import com.mystrixcore.timer.network.ScopedTimerSyncPayload;
import com.mystrixcore.timer.network.TimerSyncPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Multi-timer runtime used by regions/minigames.
 *
 * <p>Named timers do not own a tick listener or a private scheduler. They schedule only their next
 * visible second/deadline in {@link CoreSchedulerService}, the single central MystrixCore queue.
 * Paused timers schedule no work at all.</p>
 */
public final class ScopedTimerService {
    private static final int TICKS_PER_SECOND = 20;
    private static final int FINISHED_DISPLAY_TICKS = 60;
    private static final int WARNING_SECONDS = 10;
    private static final int MAX_TIMER_ID = 128;
    private static final int MAX_DURATION_TICKS = TimerModule.TIMER_MAX_SECONDS * TICKS_PER_SECOND;
    private static final String SCHEDULER_PREFIX = "mystrixcore:scoped_timer:";

    private static final Map<String, TimerEntry> TIMERS = new HashMap<>();

    private ScopedTimerService() {}

    public static synchronized boolean start(
            MinecraftServer server,
            String rawTimerId,
            int durationTicks,
            Collection<UUID> audience,
            Runnable onFinished
    ) {
        String timerId = normalizeId(rawTimerId);
        if (server == null || timerId == null || durationTicks <= 0 || durationTicks > MAX_DURATION_TICKS) return false;

        TimerEntry previous = TIMERS.remove(timerId);
        cancelScheduled(timerId);
        if (previous != null) hideAudience(server, previous);

        TimerEntry timer = new TimerEntry(timerId, sanitizeAudience(audience), Math.max(1, durationTicks), onFinished);
        timer.state = State.RUNNING;
        timer.remainingTicks = timer.durationTicks;
        timer.deadlineTick = now() + timer.durationTicks;
        timer.generation++;
        timer.lastDisplayedSecond = secondsForTicks(timer.remainingTicks);
        TIMERS.put(timerId, timer);

        broadcast(timer, server, packet(timer, TimerSyncPayload.SoundCue.NONE));
        scheduleNextWake(timer);
        return true;
    }

    public static synchronized boolean pause(MinecraftServer server, String rawTimerId) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        if (server == null || timer == null || timer.state != State.RUNNING) return false;
        timer.remainingTicks = remainingTicks(timer);
        timer.state = State.PAUSED;
        timer.generation++;
        timer.lastDisplayedSecond = secondsForTicks(timer.remainingTicks);
        CoreSchedulerService.cancel(wakeKey(timer.id));
        broadcast(timer, server, packet(timer, TimerSyncPayload.SoundCue.NONE));
        return true;
    }

    public static synchronized boolean resume(MinecraftServer server, String rawTimerId) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        if (server == null || timer == null || timer.state != State.PAUSED || timer.remainingTicks <= 0) return false;
        timer.state = State.RUNNING;
        timer.deadlineTick = now() + timer.remainingTicks;
        timer.generation++;
        timer.lastDisplayedSecond = secondsForTicks(timer.remainingTicks);
        broadcast(timer, server, packet(timer, TimerSyncPayload.SoundCue.NONE));
        scheduleNextWake(timer);
        return true;
    }

    public static synchronized boolean stop(MinecraftServer server, String rawTimerId) {
        String timerId = normalizeId(rawTimerId);
        if (server == null || timerId == null) return false;
        TimerEntry timer = TIMERS.remove(timerId);
        cancelScheduled(timerId);
        if (timer == null) return false;
        timer.generation++;
        hideAudience(server, timer);
        return true;
    }

    public static synchronized boolean setAudience(MinecraftServer server, String rawTimerId, Collection<UUID> rawAudience) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        if (server == null || timer == null) return false;
        Set<UUID> next = sanitizeAudience(rawAudience);

        Set<UUID> removed = new HashSet<>(timer.audience);
        removed.removeAll(next);
        for (UUID id : removed) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) sendIfSupported(player, ScopedTimerSyncPayload.hidden(timer.id));
        }

        Set<UUID> added = new HashSet<>(next);
        added.removeAll(timer.audience);
        timer.audience.clear();
        timer.audience.addAll(next);
        ScopedTimerSyncPayload current = packet(timer, TimerSyncPayload.SoundCue.NONE);
        for (UUID id : added) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) sendIfSupported(player, current);
        }
        return true;
    }

    public static synchronized int remainingTicks(String rawTimerId) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        return timer == null ? -1 : remainingTicks(timer);
    }

    public static synchronized int secondsRemaining(String rawTimerId) {
        int ticks = remainingTicks(rawTimerId);
        return ticks < 0 ? -1 : secondsForTicks(ticks);
    }

    public static synchronized boolean isActive(String rawTimerId) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        return timer != null && timer.state != State.FINISHED;
    }

    public static synchronized boolean isPaused(String rawTimerId) {
        TimerEntry timer = TIMERS.get(normalizeId(rawTimerId));
        return timer != null && timer.state == State.PAUSED;
    }

    public static synchronized void onPlayerLogin(ServerPlayer player) {
        if (player == null) return;
        UUID id = player.getUUID();
        for (TimerEntry timer : TIMERS.values()) {
            if (timer.audience.contains(id)) sendIfSupported(player, packet(timer, TimerSyncPayload.SoundCue.NONE));
        }
    }

    public static synchronized void clear(MinecraftServer server) {
        if (server != null) {
            for (TimerEntry timer : new ArrayList<>(TIMERS.values())) hideAudience(server, timer);
        }
        CoreSchedulerService.cancelMatching(key -> key.startsWith(SCHEDULER_PREFIX));
        TIMERS.clear();
    }

    private static synchronized void wake(MinecraftServer server, String timerId, long generation) {
        TimerEntry timer = TIMERS.get(timerId);
        if (server == null || timer == null || timer.generation != generation || timer.state != State.RUNNING) return;

        int remaining = remainingTicks(timer);
        if (remaining <= 0) {
            finish(server, timer);
            return;
        }

        timer.remainingTicks = remaining;
        int seconds = secondsForTicks(remaining);
        // The client interpolates the normal countdown locally. Server traffic is only needed
        // for the warning window, lifecycle changes and final authority at zero.
        if (seconds <= WARNING_SECONDS && seconds != timer.lastDisplayedSecond) {
            timer.lastDisplayedSecond = seconds;
            broadcast(timer, server, packet(timer, TimerSyncPayload.SoundCue.WARNING));
        }
        scheduleNextWake(timer);
    }

    private static void finish(MinecraftServer server, TimerEntry timer) {
        timer.remainingTicks = 0;
        timer.state = State.FINISHED;
        timer.generation++;
        timer.lastDisplayedSecond = 0;
        CoreSchedulerService.cancel(wakeKey(timer.id));
        broadcast(timer, server, packet(timer, TimerSyncPayload.SoundCue.FINAL));

        Runnable callback = timer.onFinished;
        if (callback != null) {
            try {
                callback.run();
            } catch (Throwable error) {
                MystrixCore.LOGGER.error("Scoped timer '{}' completion callback failed", timer.id, error);
            }
        }

        // The callback is allowed to stop/replace this timer. Only hide this exact finished entry.
        if (TIMERS.get(timer.id) == timer && timer.state == State.FINISHED) {
            long generation = timer.generation;
            CoreSchedulerService.scheduleUnique(hideKey(timer.id), FINISHED_DISPLAY_TICKS,
                    () -> hideFinished(server, timer.id, generation));
        }
    }

    private static synchronized void hideFinished(MinecraftServer server, String timerId, long generation) {
        TimerEntry timer = TIMERS.get(timerId);
        if (timer == null || timer.generation != generation || timer.state != State.FINISHED) return;
        TIMERS.remove(timerId);
        hideAudience(server, timer);
    }

    private static void scheduleNextWake(TimerEntry timer) {
        if (timer.state != State.RUNNING) return;
        int remaining = remainingTicks(timer);
        long generation = timer.generation;
        if (remaining <= 0) {
            CoreSchedulerService.scheduleUnique(wakeKey(timer.id), 1,
                    () -> wake(CoreSchedulerService.server(), timer.id, generation));
            return;
        }
        int seconds = secondsForTicks(remaining);
        int delay;
        if (seconds > WARNING_SECONDS) {
            // Sleep until the warning window instead of waking once per second.
            delay = Math.max(1, remaining - (WARNING_SECONDS * TICKS_PER_SECOND));
        } else {
            delay = Math.min(remaining, ticksUntilNextDisplayedSecond(remaining));
        }
        CoreSchedulerService.scheduleUnique(wakeKey(timer.id), Math.max(1, delay),
                () -> wake(CoreSchedulerService.server(), timer.id, generation));
    }

    private static void cancelScheduled(String timerId) {
        CoreSchedulerService.cancel(wakeKey(timerId));
        CoreSchedulerService.cancel(hideKey(timerId));
    }

    private static String wakeKey(String timerId) { return SCHEDULER_PREFIX + "wake:" + timerId; }
    private static String hideKey(String timerId) { return SCHEDULER_PREFIX + "hide:" + timerId; }
    private static long now() { return CoreSchedulerService.currentTick(); }

    private static int remainingTicks(TimerEntry timer) {
        if (timer.state == State.RUNNING) {
            long remaining = timer.deadlineTick - now();
            return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, remaining));
        }
        return Math.max(0, timer.remainingTicks);
    }

    private static int ticksUntilNextDisplayedSecond(int remainingTicks) {
        if (remainingTicks <= 1) return 1;
        int mod = remainingTicks % TICKS_PER_SECOND;
        return mod == 0 ? TICKS_PER_SECOND : mod;
    }

    private static int secondsForTicks(int ticks) {
        return ticks <= 0 ? 0 : (ticks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND;
    }

    private static ScopedTimerSyncPayload packet(TimerEntry timer, TimerSyncPayload.SoundCue cue) {
        TimerSyncPayload.DisplayState display = switch (timer.state) {
            case RUNNING -> TimerSyncPayload.DisplayState.RUNNING;
            case PAUSED -> TimerSyncPayload.DisplayState.PAUSED;
            case FINISHED -> TimerSyncPayload.DisplayState.FINISHED;
        };
        return new ScopedTimerSyncPayload(timer.id, display, secondsForTicks(remainingTicks(timer)), cue);
    }

    private static void broadcast(TimerEntry timer, MinecraftServer server, ScopedTimerSyncPayload payload) {
        if (server == null) return;
        for (UUID id : timer.audience) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) sendIfSupported(player, payload);
        }
    }

    private static void hideAudience(MinecraftServer server, TimerEntry timer) {
        if (server == null) return;
        ScopedTimerSyncPayload hidden = ScopedTimerSyncPayload.hidden(timer.id);
        for (UUID id : timer.audience) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) sendIfSupported(player, hidden);
        }
    }

    private static void sendIfSupported(ServerPlayer player, ScopedTimerSyncPayload payload) {
        if (ServerPlayNetworking.canSend(player, ScopedTimerSyncPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    private static String normalizeId(String raw) {
        if (raw == null) return null;
        String value = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (value.isEmpty() || value.length() > MAX_TIMER_ID || !value.matches("[a-z0-9_.:/-]+")) return null;
        return value;
    }

    private static Set<UUID> sanitizeAudience(Collection<UUID> raw) {
        if (raw == null || raw.isEmpty()) return new HashSet<>();
        Set<UUID> result = new HashSet<>();
        for (UUID id : raw) if (id != null) result.add(id);
        return result;
    }

    private enum State { RUNNING, PAUSED, FINISHED }

    private static final class TimerEntry {
        private final String id;
        private final Set<UUID> audience;
        private final int durationTicks;
        private final Runnable onFinished;
        private State state;
        private int remainingTicks;
        private long deadlineTick;
        private long generation;
        private int lastDisplayedSecond;

        private TimerEntry(String id, Set<UUID> audience, int durationTicks, Runnable onFinished) {
            this.id = id;
            this.audience = audience;
            this.durationTicks = durationTicks;
            this.onFinished = onFinished;
        }
    }
}

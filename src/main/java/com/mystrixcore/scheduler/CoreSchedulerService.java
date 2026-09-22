package com.mystrixcore.scheduler;

import com.mystrixcore.MystrixCore;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Single central deadline queue for MystrixCore and every Mystrix subsystem.
 *
 * <p>The Fabric tick hot path is one queue peek. Subsystems schedule one-shot work and never own a
 * repeating tick listener. Keyed tasks are replaceable/cancellable and are removed eagerly from the
 * heap to avoid tombstone buildup.</p>
 */
public final class CoreSchedulerService {
    private static final Object LOCK = new Object();
    private static final PriorityQueue<Task> QUEUE = new PriorityQueue<>();
    private static final Map<String, Task> KEYED = new HashMap<>();
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private static volatile MinecraftServer server;
    private static volatile long currentTick;
    private static volatile long executedTasks;
    private static volatile long failedTasks;
    private static volatile long cappedTicks;
    private static volatile int maxTasksPerTick = 4096;

    private CoreSchedulerService() {}

    public static void attach(MinecraftServer minecraftServer) {
        synchronized (LOCK) {
            for (Task task : QUEUE) task.cancelled = true;
            QUEUE.clear();
            KEYED.clear();
        }
        server = minecraftServer;
        currentTick = 0L;
        executedTasks = 0L;
        failedTasks = 0L;
        cappedTicks = 0L;
    }

    public static void tick(MinecraftServer minecraftServer) {
        server = minecraftServer;
        currentTick++;
        List<Task> due = null;
        boolean capped = false;
        synchronized (LOCK) {
            int accepted = 0;
            while (accepted < maxTasksPerTick) {
                Task task = QUEUE.peek();
                if (task == null || task.dueTick > currentTick) break;
                QUEUE.poll();
                if (task.cancelled) continue;
                if (task.key != null && KEYED.get(task.key) != task) continue;
                if (task.key != null) KEYED.remove(task.key);
                if (due == null) due = new ArrayList<>(Math.min(maxTasksPerTick, 64));
                due.add(task);
                accepted++;
            }
            Task next = QUEUE.peek();
            capped = next != null && !next.cancelled && next.dueTick <= currentTick;
        }
        if (capped) cappedTicks++;
        if (due == null) return;
        for (Task task : due) {
            try {
                task.action.run();
                executedTasks++;
            } catch (Throwable error) {
                failedTasks++;
                MystrixCore.LOGGER.error("Scheduled Mystrix task failed (key={})", task.key, error);
            }
        }
    }

    public static void schedule(int delayTicks, Runnable action) {
        scheduleInternal(null, delayTicks, action, false);
    }

    public static void scheduleUnique(String key, int delayTicks, Runnable action) {
        requireKey(key);
        scheduleInternal(key, delayTicks, action, false);
    }

    public static void scheduleUniqueEarliest(String key, int delayTicks, Runnable action) {
        requireKey(key);
        scheduleInternal(key, delayTicks, action, true);
    }

    public static boolean cancel(String key) {
        if (key == null || key.isBlank()) return false;
        synchronized (LOCK) {
            Task task = KEYED.remove(key);
            if (task == null) return false;
            task.cancelled = true;
            QUEUE.remove(task);
            return true;
        }
    }

    public static int cancelMatching(Predicate<String> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        int cancelled = 0;
        synchronized (LOCK) {
            var iterator = KEYED.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, Task> entry = iterator.next();
                if (!predicate.test(entry.getKey())) continue;
                Task task = entry.getValue();
                task.cancelled = true;
                QUEUE.remove(task);
                iterator.remove();
                cancelled++;
            }
        }
        return cancelled;
    }

    public static long remainingTicks(String key) {
        if (key == null || key.isBlank()) return -1L;
        synchronized (LOCK) {
            Task task = KEYED.get(key);
            if (task == null || task.cancelled) return -1L;
            return Math.max(0L, task.dueTick - currentTick);
        }
    }

    public static long currentTick() { return currentTick; }
    public static long executedTasks() { return executedTasks; }
    public static long failedTasks() { return failedTasks; }
    public static long cappedTicks() { return cappedTicks; }
    public static int maxTasksPerTick() { return maxTasksPerTick; }

    public static void setMaxTasksPerTick(int value) {
        maxTasksPerTick = Math.max(64, Math.min(100_000, value));
    }
    public static MinecraftServer server() { return server; }

    public static int pendingTaskCount() {
        synchronized (LOCK) {
            int anonymous = 0;
            for (Task task : QUEUE) if (task.key == null && !task.cancelled) anonymous++;
            return KEYED.size() + anonymous;
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            for (Task task : QUEUE) task.cancelled = true;
            QUEUE.clear();
            KEYED.clear();
        }
        server = null;
        currentTick = 0L;
        cappedTicks = 0L;
    }

    private static void scheduleInternal(String key, int delayTicks, Runnable action, boolean keepEarliest) {
        Objects.requireNonNull(action, "action");
        long due = currentTick + Math.max(1, delayTicks);
        synchronized (LOCK) {
            if (key != null) {
                Task existing = KEYED.get(key);
                if (existing != null && !existing.cancelled) {
                    if (keepEarliest && existing.dueTick <= due) return;
                    existing.cancelled = true;
                    QUEUE.remove(existing);
                }
            }
            Task task = new Task(key, due, SEQUENCE.incrementAndGet(), action);
            QUEUE.add(task);
            if (key != null) KEYED.put(key, task);
        }
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("scheduler key cannot be blank");
        if (key.length() > 256) throw new IllegalArgumentException("scheduler key is too long");
    }

    private static final class Task implements Comparable<Task> {
        private final String key;
        private final long dueTick;
        private final long sequence;
        private final Runnable action;
        private boolean cancelled;

        private Task(String key, long dueTick, long sequence, Runnable action) {
            this.key = key;
            this.dueTick = dueTick;
            this.sequence = sequence;
            this.action = action;
        }

        @Override
        public int compareTo(Task other) {
            int due = Long.compare(dueTick, other.dueTick);
            return due != 0 ? due : Long.compare(sequence, other.sequence);
        }
    }
}

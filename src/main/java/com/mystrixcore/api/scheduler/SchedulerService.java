package com.mystrixcore.api.scheduler;

/** Shared one-shot scheduler contract. Implementations must not create one tick callback per task. */
public interface SchedulerService {
    void schedule(int delayTicks, Runnable action);
    void scheduleUnique(String key, int delayTicks, Runnable action);
    void scheduleUniqueEarliest(String key, int delayTicks, Runnable action);
    boolean cancel(String key);
    long remainingTicks(String key);
    long currentTick();
    int pendingTasks();
    long executedTasks();
    long failedTasks();
    long cappedTicks();
}

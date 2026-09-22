package com.mystrixcore.server.scheduler;

import com.mystrixcore.api.scheduler.SchedulerService;
import com.mystrixcore.scheduler.CoreSchedulerService;

/** Service-registry facade over the single static deadline queue. */
public final class CoreSchedulerFacade implements SchedulerService {
    @Override public void schedule(int delayTicks, Runnable action) { CoreSchedulerService.schedule(delayTicks, action); }
    @Override public void scheduleUnique(String key, int delayTicks, Runnable action) { CoreSchedulerService.scheduleUnique(key, delayTicks, action); }
    @Override public void scheduleUniqueEarliest(String key, int delayTicks, Runnable action) { CoreSchedulerService.scheduleUniqueEarliest(key, delayTicks, action); }
    @Override public boolean cancel(String key) { return CoreSchedulerService.cancel(key); }
    @Override public long remainingTicks(String key) { return CoreSchedulerService.remainingTicks(key); }
    @Override public long currentTick() { return CoreSchedulerService.currentTick(); }
    @Override public int pendingTasks() { return CoreSchedulerService.pendingTaskCount(); }
    @Override public long executedTasks() { return CoreSchedulerService.executedTasks(); }
    @Override public long failedTasks() { return CoreSchedulerService.failedTasks(); }
    @Override public long cappedTicks() { return CoreSchedulerService.cappedTicks(); }
}

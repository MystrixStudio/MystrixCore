package com.mystrixcore.timer.service;

import com.mystrixcore.scheduler.CoreSchedulerService;
import net.minecraft.server.MinecraftServer;

/** The single Fabric server-tick hot path owned by MystrixCore. */
public final class TimerRuntime {
    private TimerRuntime() {}

    public static void tick(MinecraftServer server) {
        // One queue peek on idle ticks. Timers and all Mystrix delayed work live in this queue.
        CoreSchedulerService.tick(server);
    }

    public static void clear(MinecraftServer server) {
        GlobalTimerService.clear();
        ScopedTimerService.clear(server);
        CoreSchedulerService.clear();
    }
}

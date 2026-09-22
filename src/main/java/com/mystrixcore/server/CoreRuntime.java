package com.mystrixcore.server;

import com.mystrixcore.scheduler.CoreSchedulerService;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Owns the single Fabric server-tick callback used by the Mystrix shared scheduler.
 *
 * <p>This runtime deliberately lives outside TimerMystrix. Timers, RegionAPI, TeamSelection,
 * PuzzleEngine and future modules may use the scheduler, but no feature module is responsible for
 * keeping Core's scheduling infrastructure alive.</p>
 */
public final class CoreRuntime {
    private static final AtomicBoolean INITIALIZED = new AtomicBoolean();

    private CoreRuntime() {}

    public static void initialize() {
        if (!INITIALIZED.compareAndSet(false, true)) return;

        ServerLifecycleEvents.SERVER_STARTED.register(CoreSchedulerService::attach);
        ServerTickEvents.END_SERVER_TICK.register(CoreSchedulerService::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CoreSchedulerService.clear());
    }
}

package com.mystrixcore.timer;

import com.mystrixcore.timer.command.TimerCommand;
import com.mystrixcore.timer.network.ScopedTimerSyncPayload;
import com.mystrixcore.timer.network.TimerSyncPayload;
import com.mystrixcore.timer.registry.TimerSounds;
import com.mystrixcore.timer.service.GlobalTimerService;
import com.mystrixcore.timer.service.ScopedTimerService;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

public final class TimerModule {
    public static final int OPERATOR_PERMISSION_LEVEL = 2;
    public static final int TIMER_MAX_SECONDS = 86_400;

    private TimerModule() {
    }

    public static void initialize() {
        TimerSounds.register();
        PayloadTypeRegistry.playS2C().register(TimerSyncPayload.TYPE, TimerSyncPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ScopedTimerSyncPayload.TYPE, ScopedTimerSyncPayload.CODEC);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                TimerCommand.register(dispatcher));

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            GlobalTimerService.onPlayerLogin(handler.player);
            ScopedTimerService.onPlayerLogin(handler.player);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            GlobalTimerService.clear();
            ScopedTimerService.clear(server);
        });
    }
}

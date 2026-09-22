package com.mystrixcore.client.timer;

import com.mystrixcore.timer.network.ScopedTimerSyncPayload;
import com.mystrixcore.timer.network.TimerSyncPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

public final class TimerClientModule {
    private TimerClientModule() {
    }

    public static void initialize() {
        ClientPlayNetworking.registerGlobalReceiver(TimerSyncPayload.TYPE, (payload, context) ->
                TimerHudRenderer.apply(payload));
        ClientPlayNetworking.registerGlobalReceiver(ScopedTimerSyncPayload.TYPE, (payload, context) ->
                TimerHudRenderer.applyScoped(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TimerHudRenderer.clear());
        HudRenderCallback.EVENT.register(TimerHudRenderer::render);
    }
}

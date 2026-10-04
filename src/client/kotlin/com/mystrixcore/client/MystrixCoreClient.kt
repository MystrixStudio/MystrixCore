package com.mystrixcore.client

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.hud.CoreHudElements
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.hud.MissionNoticeController
import com.mystrixcore.client.network.ClientCoreNetworking
import com.mystrixcore.client.cinematic.CinematicController
import com.mystrixcore.client.timer.TimerClientModule
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents

object MystrixCoreClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientCoreNetworking.registerReceiver()
        MystrixHud.init()
        CoreHudElements.registerAll()
        MissionNoticeController.initialize()
        TimerClientModule.initialize()

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> ClientCoreState.resetAll(); CinematicController.stop() }
    }
}

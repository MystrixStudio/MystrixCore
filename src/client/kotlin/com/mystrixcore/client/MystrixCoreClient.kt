package com.mystrixcore.client

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.cinematic.CinematicController
import com.mystrixcore.client.hud.CoreHudElements
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.network.ClientCoreNetworking
import com.mystrixcore.client.timer.TimerClientModule
import com.mystrixcore.client.ui.CoreDiagnosticsController
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents

object MystrixCoreClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientCoreNetworking.registerReceiver()
        MystrixHud.init()
        CoreHudElements.registerAll()
        TimerClientModule.initialize()
        CoreDiagnosticsController.initialize()

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            ClientCoreState.resetAll()
            MystrixHud.resetSessionFaults()
            CinematicController.stop()
        }
    }
}

package com.mystrixcore.client

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.assets.ClientRuntimeAssetManager
import com.mystrixcore.client.cinematic.CinematicController
import com.mystrixcore.client.hud.CoreHudElements
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.network.ClientCoreNetworking
import com.mystrixcore.client.timer.TimerClientModule
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents

object MystrixCoreClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientCoreNetworking.registerReceiver()
        ClientRuntimeAssetManager.initialize()
        MystrixHud.init()
        CoreHudElements.registerAll()
        TimerClientModule.initialize()

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            ClientCoreState.resetAll()
            MystrixHud.resetSessionFaults()
            CinematicController.stop()
            ClientRuntimeAssetManager.clearSession()
        }
    }
}

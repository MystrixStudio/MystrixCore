package com.mystrixcore.client

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.cinematic.CinematicController
import com.mystrixcore.client.hud.CoreHudElements
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.hud.MissionNoticeController
import com.mystrixcore.client.hud.WaitingTextureSupport
import com.mystrixcore.client.hud.ClientHudLayout
import com.mystrixcore.client.network.ClientCoreNetworking
import com.mystrixcore.client.timer.TimerClientModule
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents

object MystrixCoreClient : ClientModInitializer {
    override fun onInitializeClient() {
        ClientCoreNetworking.registerReceiver()
        MystrixHud.init()
        CoreHudElements.registerAll()
        MissionNoticeController.initialize()

        // HUD callbacks are rendered below vanilla screens. Register an after-render callback
        // for every screen so Window Status remains readable above ESC/options/mod menus.
        ScreenEvents.AFTER_INIT.register { client, screen, _, _ ->
            ScreenEvents.afterRender(screen).register { _, graphics, _, _, _ ->
                CoreHudElements.renderWindowStatusOverlay(graphics, client)
            }
        }

        TimerClientModule.initialize()

        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            ClientCoreState.resetAll()
            ClientHudLayout.reset()
            MystrixHud.resetSessionFaults()
            WaitingTextureSupport.invalidate()
            CinematicController.stop()
        }
    }
}

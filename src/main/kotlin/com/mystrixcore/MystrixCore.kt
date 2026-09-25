package com.mystrixcore

import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.assets.network.AssetNetwork
import com.mystrixcore.network.CoreNetworking
import com.mystrixcore.server.CoreCommands
import com.mystrixcore.server.CoreDiagnostics
import com.mystrixcore.server.CoreServerState
import com.mystrixcore.server.CoreRuntime
import com.mystrixcore.server.assets.AssetTransferManager
import com.mystrixcore.timer.TimerModule
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.resources.ResourceLocation
import org.slf4j.LoggerFactory

object MystrixCore : ModInitializer {
    const val MOD_ID: String = "mystrixcore"
    @JvmField val LOGGER = LoggerFactory.getLogger(MOD_ID)

    override fun onInitialize() {
        val startupConfig = MystrixCoreApi.config().reload()
        MystrixCoreApi.i18n().defaultLocale(startupConfig.defaultLanguage)
        MystrixCoreApi.bootstrapCoreServices()
        MystrixCoreApi.modules().register("mystrixcore", "MystrixCore", MystrixCoreApi.API_VERSION, MystrixCoreApi.API_VERSION)
        CoreDiagnostics.register()

        CoreNetworking.registerPayloadTypes()
        AssetNetwork.registerPayloadTypes()
        CoreNetworking.registerServerReceiver()
        AssetTransferManager.registerServerReceivers()
        CoreRuntime.initialize()
        CoreCommands.register()
        TimerModule.initialize()

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            CoreServerState.syncAllTo(handler.player)
            AssetTransferManager.syncAutoAssetsTo(handler.player)
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            MystrixCoreApi.i18n().clearPlayer(handler.player.uuid)
        }

        ServerLifecycleEvents.SERVER_STARTED.register { server ->
            // Re-register in case an embedded/integrated server was stopped and started in the same JVM.
            MystrixCoreApi.bootstrapCoreServices()
            CoreNetworking.resetSessionState()
            MystrixCoreApi.storage().attach(server)
            MystrixCoreApi.serverRuntimeAssets().attach(server)
            val cfg = MystrixCoreApi.config().reload()
            MystrixCoreApi.i18n().defaultLocale(cfg.defaultLanguage)
            MystrixCoreApi.recovery().setMaxPayloadBytes(cfg.recovery.maxPayloadBytes)
            MystrixCoreApi.audit().configure(cfg.audit.retentionDays, cfg.audit.segmentBytes)
            MystrixCoreApi.audit().attach(server)
        }

        ServerLifecycleEvents.SERVER_STOPPED.register { server ->
            CoreServerState.clear(server)
            AssetTransferManager.clearAll()
            MystrixCoreApi.serverRuntimeAssets().detach()
            MystrixCoreApi.audit().attach(null)
            MystrixCoreApi.storage().detach()
            CoreNetworking.resetSessionState()
            // Do not clear the service/module registries: Fabric mods stay loaded across an
            // integrated-server restart and would otherwise lose their API providers.
        }

        LOGGER.info(
            "MystrixCore initialized: API {} / protocol {} / event-driven shared services ready",
            MystrixCoreApi.API_VERSION,
            CoreNetworking.PROTOCOL_VERSION
        )
    }

    @JvmStatic
    fun id(path: String): ResourceLocation = ResourceLocation.fromNamespaceAndPath(MOD_ID, path)
}

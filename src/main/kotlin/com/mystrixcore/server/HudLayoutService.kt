package com.mystrixcore.server

import com.mystrixcore.MystrixCore
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.api.network.C2SHandlerOptions
import com.mystrixcore.hud.HudLayoutModel
import com.mystrixcore.hud.HudPlacement
import com.mystrixcore.network.CoreNetworking
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.Collections
import java.util.LinkedHashMap
import java.util.WeakHashMap

object HudLayoutService {
    private const val STORAGE_NAMESPACE = "mystrixcore"
    private const val STORAGE_KEY = "hud/layout.json"
    private const val SAVE_ACTION = "mystrixcore:hud_layout_save"

    private val layouts = Collections.synchronizedMap(
        WeakHashMap<MinecraftServer, LinkedHashMap<String, HudPlacement>>()
    )

    @Volatile
    private var initialized = false

    @JvmStatic
    @Synchronized
    fun initialize() {
        if (initialized) return
        initialized = true

        CoreNetworking.registerC2SHandler(
            SAVE_ACTION,
            C2SHandlerOptions(null, 250L, 16_384, true)
        ) { player, json ->
            if (!player.createCommandSourceStack().hasPermission(2)) {
                MystrixCore.LOGGER.warn("Rejected HUD layout save from non-operator {}", player.scoreboardName)
                return@registerC2SHandler
            }

            player.server.execute {
                try {
                    val next = HudLayoutModel.parse(json)
                    layouts[player.server] = next
                    persist(player.server, next)
                    broadcast(player.server)
                    player.sendSystemMessage(Component.literal("§aMystrix HUD layout guardado y sincronizado."))
                } catch (error: Throwable) {
                    MystrixCore.LOGGER.error("Invalid HUD layout from {}", player.scoreboardName, error)
                    player.sendSystemMessage(Component.literal("§cNo se pudo guardar el HUD layout. Revisa latest.log."))
                }
            }
        }
    }

    @JvmStatic
    fun attach(server: MinecraftServer) {
        val loaded = try {
            MystrixCoreApi.storage().readUtf8(STORAGE_NAMESPACE, STORAGE_KEY)
                .map(HudLayoutModel::parse)
                .orElseGet(HudLayoutModel::defaults)
        } catch (error: Throwable) {
            MystrixCore.LOGGER.error("Could not load persistent HUD layout; defaults will be used", error)
            HudLayoutModel.defaults()
        }
        layouts[server] = loaded
        MystrixCore.LOGGER.info("HUD layout ready: {} elements", loaded.size)
    }

    @JvmStatic
    fun detach(server: MinecraftServer) {
        layouts.remove(server)
    }

    @JvmStatic
    fun syncTo(player: ServerPlayer) {
        val layout = layouts[player.server] ?: HudLayoutModel.defaults()
        CoreNetworking.send(player, "mystrixcore:hud_layout", HudLayoutModel.toJson(layout))
    }

    @JvmStatic
    fun openEditor(player: ServerPlayer) {
        syncTo(player)
        CoreNetworking.send(player, "mystrixcore:hud_editor_open", "{}")
    }

    private fun persist(server: MinecraftServer, layout: Map<String, HudPlacement>) {
        if (!MystrixCoreApi.storage().isAttached) {
            throw IllegalStateException("Mystrix storage is not attached")
        }
        MystrixCoreApi.storage().writeUtf8(STORAGE_NAMESPACE, STORAGE_KEY, HudLayoutModel.toJson(layout))
    }

    private fun broadcast(server: MinecraftServer) {
        val layout = layouts[server] ?: HudLayoutModel.defaults()
        val json = HudLayoutModel.toJson(layout)
        server.playerList.players.forEach { CoreNetworking.send(it, "mystrixcore:hud_layout", json) }
    }
}

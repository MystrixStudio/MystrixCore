package com.mystrixcore.client.network

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mystrixcore.MystrixCore
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.CoreStage
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.camera.CameraLockController
import com.mystrixcore.client.cinematic.CinematicController
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.hud.ClientHudLayout
import com.mystrixcore.client.hud.HudLayoutEditorScreen
import com.mystrixcore.network.CoreC2SPayload
import com.mystrixcore.network.CoreNetworking
import com.mystrixcore.network.CoreS2CPayload
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.minecraft.client.Minecraft
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

object ClientCoreNetworking {
    private val customHandlers = ConcurrentHashMap<String, Consumer<String>>()

    fun registerReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(CoreS2CPayload.TYPE) { payload, _ ->
            val action = try {
                CoreNetworking.normalizeAction(payload.action)
            } catch (t: Throwable) {
                ClientCoreState.recordNetworkError("invalid_action", t)
                return@registerGlobalReceiver
            }

            ClientCoreState.recordNetworkAction(action)
            try {
                if (!handleBuiltin(action, payload.json)) {
                    customHandlers[action]?.accept(payload.json)
                }
            } catch (t: Throwable) {
                ClientCoreState.recordNetworkError(action, t)
                MystrixCore.LOGGER.error("S2C handler '{}' failed", action, t)
            }
        }
    }

    @JvmStatic
    fun registerCustomHandler(action: String, handler: Consumer<String>) {
        val normalized = CoreNetworking.normalizeAction(action)
        require(customHandlers.putIfAbsent(normalized, handler) == null) { "Mystrix S2C action already registered: $normalized" }
    }

    @JvmStatic
    fun unregisterCustomHandler(action: String) {
        customHandlers.remove(CoreNetworking.normalizeAction(action))
    }

    @JvmStatic
    fun registeredCustomActions(): List<String> = customHandlers.keys().toList().sorted()

    @JvmStatic
    fun send(action: String, json: String = "{}") {
        val normalized = CoreNetworking.normalizeAction(action)
        require(json.toByteArray(StandardCharsets.UTF_8).size <= 262_144) { "C2S JSON payload too large" }
        if (ClientPlayNetworking.canSend(CoreC2SPayload.TYPE)) ClientPlayNetworking.send(CoreC2SPayload(normalized, json))
    }

    private fun handleBuiltin(action: String, json: String): Boolean {
        val obj = JsonParser.parseString(json).asJsonObject
        when (action) {
            "mystrixcore:hello" -> {
                ClientCoreState.serverProtocol = obj.get("protocol")?.asInt ?: -1
                ClientCoreState.serverApiVersion = obj.get("api")?.asString ?: "0.0.0"
                send("mystrixcore:hello_ack", JsonObject().apply {
                    addProperty("protocol", CoreNetworking.PROTOCOL_VERSION)
                    addProperty("api", MystrixCoreApi.API_VERSION.toString())
                }.toString())
            }
            "mystrixcore:stage" -> {
                val next = CoreStage.valueOf(obj["value"].asString)
                if (ClientCoreState.stage != next) ClientCoreState.stageChangedAtMs = System.currentTimeMillis()
                ClientCoreState.stage = next
            }
            "mystrixcore:waiting" -> {
                ClientCoreState.waitingCurrent = obj.get("current")?.asInt?.coerceAtLeast(0) ?: 0
                ClientCoreState.waitingMax = obj.get("max")?.asInt?.coerceAtLeast(0) ?: 0
                ClientCoreState.waitingNames = obj.getAsJsonArray("names")?.map { it.asString } ?: emptyList()
                ClientCoreState.waitingVisible = obj.get("visible")?.asBoolean ?: true
                ClientCoreState.waitingGroupPlayer = obj.get("groupPlayer")?.asBoolean ?: true
                ClientCoreState.waitingPlayersLeft = obj.get("playersLeft")?.asInt?.coerceAtLeast(0)
                    ?: (ClientCoreState.waitingMax - ClientCoreState.waitingCurrent).coerceAtLeast(0)
                ClientCoreState.waitingUpdatedAtMs = System.currentTimeMillis()
            }
            "mystrixcore:mission_title" -> {
                val now = System.currentTimeMillis()
                val duration = obj.get("durationMs")?.asLong?.coerceIn(0L, 300_000L) ?: 4000L
                ClientCoreState.missionTitle = obj.get("text")?.asString ?: ""
                ClientCoreState.missionTitleStartedAtMs = now
                ClientCoreState.missionTitleUntilMs = now + duration
            }
            "mystrixcore:mission_notice" -> {
                val oldTitle = ClientCoreState.missionNoticeTitle
                val oldDescription = ClientCoreState.missionNoticeDescription
                val oldVisible = ClientCoreState.missionNoticeVisible
                val oldRevision = ClientCoreState.missionNoticeRevision

                ClientCoreState.missionNoticeEnabled = obj.get("enabled")?.asBoolean ?: true
                ClientCoreState.missionNoticeVisible = obj.get("visible")?.asBoolean ?: false
                ClientCoreState.missionNoticeAnimated = obj.get("animated")?.asBoolean ?: true
                ClientCoreState.missionNoticeTitle = obj.get("title")?.asString ?: ""
                ClientCoreState.missionNoticeDescription = obj.get("description")?.asString ?: ""
                ClientCoreState.missionNoticeColor = (obj.get("color")?.asInt ?: 0xFFFFFF) and 0xFFFFFF
                ClientCoreState.missionNoticeIcon = obj.get("icon")?.asString ?: ""
                ClientCoreState.missionNoticeRevision = obj.get("revision")?.asLong ?: oldRevision

                if (
                    (oldRevision != ClientCoreState.missionNoticeRevision && ClientCoreState.missionNoticeVisible) ||
                    (!oldVisible && ClientCoreState.missionNoticeVisible) ||
                    oldTitle != ClientCoreState.missionNoticeTitle ||
                    oldDescription != ClientCoreState.missionNoticeDescription
                ) {
                    ClientCoreState.missionNoticeStartedAtMs = System.currentTimeMillis()
                    ClientCoreState.missionNoticeLocalVisible = true
                }
            }
            "mystrixcore:window_status" -> {
                ClientCoreState.windowStatusEnabled = obj.get("enabled")?.asBoolean ?: false
            }
            "mystrixcore:perspective" -> {
                val perspective = CorePerspective.valueOf(obj["value"].asString)
                val locked = obj["locked"].asBoolean
                applyPerspective(perspective)
                ClientCoreState.lockedPerspective = if (locked && perspective != CorePerspective.NONE) perspective else null
            }
            "mystrixcore:vanish" -> {
                val uuid = UUID.fromString(obj["uuid"].asString)
                if (obj["value"].asBoolean) ClientCoreState.vanishedPlayers.add(uuid) else ClientCoreState.vanishedPlayers.remove(uuid)
            }
            "mystrixcore:vanish_snapshot" -> {
                ClientCoreState.vanishedPlayers.clear()
                obj["uuids"].asJsonArray.forEach { ClientCoreState.vanishedPlayers.add(UUID.fromString(it.asString)) }
            }
            "mystrixcore:pvp_biomes" -> {
                ClientCoreState.pvpBiomes.clear()
                obj["biomes"].asJsonArray.forEach { ClientCoreState.pvpBiomes.add(it.asString) }
            }
            "mystrixcore:config" -> ClientCoreState.syncedConfigs[obj["namespace"].asString] = obj["json"].asString
            "mystrixcore:hud_layout" -> ClientHudLayout.applyJson(json)
            "mystrixcore:hud_editor_open" -> Minecraft.getInstance().execute {
                Minecraft.getInstance().setScreen(HudLayoutEditorScreen())
            }
            "mystrixcore:cinematic_start" -> CinematicController.start(json)
            "mystrixcore:cinematic_stop" -> CinematicController.stop()
            "mystrixcore:hud_control" -> {
                when (obj.get("op")?.asString ?: "") {
                    "set" -> {
                        val id = obj.get("id")?.asString ?: return true
                        val enabled = obj.get("enabled")?.asBoolean ?: true
                        MystrixHud.setEnabled(id, enabled)
                    }
                    "reset" -> MystrixHud.resetSessionFaults()
                }
            }
            else -> return false
        }
        return true
    }

    private fun applyPerspective(perspective: CorePerspective) {
        CameraLockController.apply(perspective)
    }
}

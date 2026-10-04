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
import com.mystrixcore.network.CoreC2SPayload
import com.mystrixcore.network.CoreNetworking
import com.mystrixcore.network.CoreS2CPayload
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

object ClientCoreNetworking {
    private val customHandlers = ConcurrentHashMap<String, Consumer<String>>()

    fun registerReceiver() {
        ClientPlayNetworking.registerGlobalReceiver(CoreS2CPayload.TYPE) { payload, _ ->
            val action = try { CoreNetworking.normalizeAction(payload.action) } catch (_: Throwable) { return@registerGlobalReceiver }
            try {
                if (!handleBuiltin(action, payload.json)) {
                    customHandlers[action]?.accept(payload.json)
                }
            } catch (t: Throwable) {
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
            "mystrixcore:stage" -> ClientCoreState.stage = CoreStage.valueOf(obj["value"].asString)
            "mystrixcore:waiting" -> {
                ClientCoreState.waitingCurrent = obj["current"].asInt
                ClientCoreState.waitingMax = obj["max"].asInt
                ClientCoreState.waitingNames = obj["names"].asJsonArray.map { it.asString }
            }
            "mystrixcore:mission_title" -> {
                ClientCoreState.missionTitle = obj["text"].asString
                ClientCoreState.missionTitleUntilMs = System.currentTimeMillis() + obj["durationMs"].asLong
            }
            "mystrixcore:mission_notice" -> {
                ClientCoreState.missionNoticeEnabled = obj.get("enabled")?.asBoolean ?: false
                ClientCoreState.missionNoticeTitle = obj.get("title")?.asString ?: ""
                ClientCoreState.missionNoticeDescription = obj.get("description")?.asString ?: ""
                ClientCoreState.missionNoticeColorRgb = obj.get("color")?.asInt?.and(0xFFFFFF) ?: 0x00FF66
                ClientCoreState.missionNoticeIcon = obj.get("icon")?.asString ?: ""
                ClientCoreState.missionNoticeUpdatedAtMs = System.currentTimeMillis()
            }
            "mystrixcore:minecraft_policy" -> {
                ClientCoreState.minecraftPolicyBypass = obj.get("bypass")?.asBoolean ?: false
                ClientCoreState.blockedMinecraftFeatures.clear()
                obj.getAsJsonArray("blocked")?.forEach {
                    ClientCoreState.blockedMinecraftFeatures.add(it.asString)
                }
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
            "mystrixcore:cinematic_start" -> CinematicController.start(json)
            "mystrixcore:cinematic_stop" -> CinematicController.stop()
            else -> return false
        }
        return true
    }

    private fun applyPerspective(perspective: CorePerspective) {
        CameraLockController.apply(perspective)
    }
}

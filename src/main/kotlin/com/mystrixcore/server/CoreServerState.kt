package com.mystrixcore.server

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.CoreStage
import com.mystrixcore.control.MinecraftControlPolicy
import com.mystrixcore.network.CoreNetworking
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.Collections
import java.util.WeakHashMap

object CoreServerState {
    private val gson = Gson()

    private data class State(
        var stage: CoreStage = CoreStage.OPEN,
        var waitingCurrent: Int = 0,
        var waitingMax: Int = 0,
        var waitingNames: List<String> = emptyList(),
        var missionNoticeEnabled: Boolean = false,
        var missionNoticeTitle: String = "",
        var missionNoticeDescription: String = "",
        var missionNoticeColorRgb: Int = 0x00FF66,
        var missionNoticeIcon: String = "",
        var missionNoticeUpdatedAtMs: Long = 0L,
        val blockedMinecraftFeatures: MutableSet<String> = linkedSetOf(),
        val vanished: MutableSet<String> = linkedSetOf(),
        val pvpBiomes: MutableSet<String> = linkedSetOf(),
        val configs: MutableMap<String, String> = linkedMapOf()
    )

    private val states = Collections.synchronizedMap(WeakHashMap<MinecraftServer, State>())
    private fun state(server: MinecraftServer): State = states.getOrPut(server) { State() }

    @JvmStatic
    fun clear(server: MinecraftServer) {
        states.remove(server)
    }

    @JvmStatic
    fun syncAllTo(player: ServerPlayer) {
        CoreNetworking.sendHandshake(player)
        val s = state(player.server)
        CoreNetworking.send(player, "stage", JsonObject().apply { addProperty("value", s.stage.name) }.toString())
        sendWaiting(player, s)
        sendMissionNotice(player, s)
        sendMinecraftPolicy(player, s)
        sendVanishSnapshot(player, s)
        sendPvpBiomes(player, s)
        s.configs.forEach { (namespace, json) ->
            CoreNetworking.send(player, "config", JsonObject().apply {
                addProperty("namespace", namespace)
                addProperty("json", json)
            }.toString())
        }
    }

    @JvmStatic
    fun setStage(server: MinecraftServer, stage: CoreStage) {
        state(server).stage = stage
        broadcast(server, "stage", JsonObject().apply { addProperty("value", stage.name) })
    }

    @JvmStatic
    fun setWaiting(server: MinecraftServer, current: Int, max: Int, names: Collection<String> = emptyList()) {
        val s = state(server)
        s.waitingCurrent = current.coerceAtLeast(0)
        s.waitingMax = max.coerceAtLeast(0)
        s.waitingNames = names.take(100)
        server.playerList.players.forEach { sendWaiting(it, s) }
    }

    @JvmStatic
    fun showMissionTitle(player: ServerPlayer, text: String, durationMillis: Long = 4000L) {
        val payload = JsonObject().apply {
            addProperty("text", text.take(512))
            addProperty("durationMs", durationMillis.coerceIn(0L, 300_000L))
        }
        CoreNetworking.send(player, "mission_title", payload.toString())
    }

    @JvmStatic
    fun showMissionTitle(server: MinecraftServer, text: String, durationMillis: Long = 4000L) {
        val payload = JsonObject().apply {
            addProperty("text", text.take(512))
            addProperty("durationMs", durationMillis.coerceIn(0L, 300_000L))
        }
        broadcast(server, "mission_title", payload)
    }

    @JvmStatic
    fun setMissionNotice(
        server: MinecraftServer,
        title: String,
        description: String,
        colorRgb: Int,
        icon: ResourceLocation
    ) {
        val s = state(server)
        s.missionNoticeEnabled = true
        s.missionNoticeTitle = title.take(128)
        s.missionNoticeDescription = description.take(1024)
        s.missionNoticeColorRgb = colorRgb and 0xFFFFFF
        s.missionNoticeIcon = icon.toString()
        s.missionNoticeUpdatedAtMs = System.currentTimeMillis()
        syncMissionNotice(server, s)
    }

    @JvmStatic
    fun setMissionNoticeEnabled(server: MinecraftServer, enabled: Boolean) {
        val s = state(server)
        s.missionNoticeEnabled = enabled
        if (enabled) s.missionNoticeUpdatedAtMs = System.currentTimeMillis()
        syncMissionNotice(server, s)
    }

    @JvmStatic
    fun clearMissionNotice(server: MinecraftServer) {
        val s = state(server)
        s.missionNoticeEnabled = false
        s.missionNoticeTitle = ""
        s.missionNoticeDescription = ""
        s.missionNoticeIcon = ""
        s.missionNoticeUpdatedAtMs = System.currentTimeMillis()
        syncMissionNotice(server, s)
    }

    @JvmStatic
    fun missionNoticeStatus(server: MinecraftServer): String {
        val s = state(server)
        val color = "%06X".format(s.missionNoticeColorRgb and 0xFFFFFF)
        val icon = s.missionNoticeIcon.ifBlank { "none" }
        val title = s.missionNoticeTitle.ifBlank { "(vacío)" }
        return "enabled=${s.missionNoticeEnabled} color=#$color icon=$icon title=$title"
    }

    @JvmStatic
    fun setPerspective(player: ServerPlayer, perspective: CorePerspective, locked: Boolean) {
        CoreNetworking.send(player, "perspective", JsonObject().apply {
            addProperty("value", perspective.name)
            addProperty("locked", locked)
        }.toString())
    }

    @JvmStatic
    fun setVanish(server: MinecraftServer, playerUuid: String, vanished: Boolean) {
        val s = state(server)
        if (vanished) s.vanished.add(playerUuid) else s.vanished.remove(playerUuid)
        broadcast(server, "vanish", JsonObject().apply {
            addProperty("uuid", playerUuid)
            addProperty("value", vanished)
        })
    }

    @JvmStatic
    fun setPvpBiomes(server: MinecraftServer, biomes: Collection<ResourceLocation>) {
        val s = state(server)
        s.pvpBiomes.clear()
        s.pvpBiomes.addAll(biomes.map { it.toString() })
        server.playerList.players.forEach { sendPvpBiomes(it, s) }
    }

    @JvmStatic
    fun setMinecraftFeatureBlocked(server: MinecraftServer, featureRaw: String, blocked: Boolean): Boolean {
        val feature = MinecraftControlPolicy.normalize(featureRaw) ?: return false
        val s = state(server)

        if (feature == "all") {
            if (blocked) {
                s.blockedMinecraftFeatures.clear()
                s.blockedMinecraftFeatures.addAll(MinecraftControlPolicy.FEATURES)
            } else {
                s.blockedMinecraftFeatures.clear()
            }
        } else {
            if (blocked) s.blockedMinecraftFeatures.add(feature)
            else s.blockedMinecraftFeatures.remove(feature)
        }

        syncMinecraftPolicy(server, s)
        return true
    }

    @JvmStatic
    fun resetMinecraftPolicy(server: MinecraftServer) {
        val s = state(server)
        s.blockedMinecraftFeatures.clear()
        syncMinecraftPolicy(server, s)
    }

    @JvmStatic
    fun minecraftPolicyStatus(server: MinecraftServer): String {
        val blocked = state(server).blockedMinecraftFeatures
        return if (blocked.isEmpty()) "sin bloqueos" else blocked.sorted().joinToString(", ")
    }

    @JvmStatic
    fun syncMinecraftPolicy(server: MinecraftServer) {
        syncMinecraftPolicy(server, state(server))
    }

    @JvmStatic
    fun syncConfig(server: MinecraftServer, namespace: String, json: String) {
        require(namespace.matches(Regex("[a-z0-9_.-]{1,64}"))) { "Invalid config namespace" }
        require(json.length <= 200_000) { "Config payload too large" }
        require(JsonParser.parseString(json).isJsonObject) { "Config payload must be a JSON object" }
        state(server).configs[namespace] = json
        broadcast(server, "config", JsonObject().apply {
            addProperty("namespace", namespace)
            addProperty("json", json)
        })
    }

    private fun sendWaiting(player: ServerPlayer, s: State) {
        val names = JsonArray().apply { s.waitingNames.forEach { add(it) } }
        CoreNetworking.send(player, "waiting", JsonObject().apply {
            addProperty("current", s.waitingCurrent)
            addProperty("max", s.waitingMax)
            add("names", names)
        }.toString())
    }

    private fun syncMissionNotice(server: MinecraftServer, s: State) {
        server.playerList.players.forEach { sendMissionNotice(it, s) }
    }

    private fun sendMissionNotice(player: ServerPlayer, s: State) {
        CoreNetworking.send(player, "mission_notice", JsonObject().apply {
            addProperty("enabled", s.missionNoticeEnabled)
            addProperty("title", s.missionNoticeTitle)
            addProperty("description", s.missionNoticeDescription)
            addProperty("color", s.missionNoticeColorRgb and 0xFFFFFF)
            addProperty("icon", s.missionNoticeIcon)
            addProperty("updatedAtMs", s.missionNoticeUpdatedAtMs)
        }.toString())
    }

    private fun sendVanishSnapshot(player: ServerPlayer, s: State) {
        CoreNetworking.send(player, "vanish_snapshot", JsonObject().apply {
            add("uuids", JsonArray().apply { s.vanished.forEach { add(it) } })
        }.toString())
    }

    private fun syncMinecraftPolicy(server: MinecraftServer, s: State) {
        server.playerList.players.forEach { sendMinecraftPolicy(it, s) }
    }

    private fun sendMinecraftPolicy(player: ServerPlayer, s: State) {
        CoreNetworking.send(player, "minecraft_policy", JsonObject().apply {
            addProperty("bypass", player.createCommandSourceStack().hasPermission(2))
            add("blocked", JsonArray().apply {
                s.blockedMinecraftFeatures.sorted().forEach { add(it) }
            })
        }.toString())
    }

    private fun sendPvpBiomes(player: ServerPlayer, s: State) {
        CoreNetworking.send(player, "pvp_biomes", JsonObject().apply {
            add("biomes", JsonArray().apply { s.pvpBiomes.forEach { add(it) } })
        }.toString())
    }

    private fun broadcast(server: MinecraftServer, action: String, json: JsonObject) {
        CoreNetworking.broadcast(server.playerList.players, action, json.toString())
    }
}

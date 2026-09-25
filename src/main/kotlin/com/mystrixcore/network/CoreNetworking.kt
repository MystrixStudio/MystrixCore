package com.mystrixcore.network

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mystrixcore.MystrixCore
import com.mystrixcore.api.ApiVersion
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.api.network.C2SHandlerOptions
import com.mystrixcore.api.network.ClientProtocolInfo
import com.mystrixcore.api.network.NetworkStats
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.minecraft.server.level.ServerPlayer
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.function.BiConsumer

/**
 * Shared Mystrix network envelope.
 *
 * The wire payload stays intentionally small (action + JSON), while this layer adds action
 * namespaces, protocol negotiation, permission gates and per-player/action rate limits. No polling
 * or networking tick is installed.
 */
object CoreNetworking {
    const val PROTOCOL_VERSION: Int = 3

    private data class HandlerRegistration(
        val options: C2SHandlerOptions,
        val handler: BiConsumer<ServerPlayer, String>
    )

    private val c2sHandlers = ConcurrentHashMap<String, HandlerRegistration>()
    private val clientProtocols = ConcurrentHashMap<UUID, ClientProtocolInfo>()
    private val lastInvocationNanos = ConcurrentHashMap<String, Long>()

    private val acceptedC2S = AtomicLong()
    private val rejectedInvalidAction = AtomicLong()
    private val rejectedOversize = AtomicLong()
    private val rejectedHandshake = AtomicLong()
    private val rejectedPermission = AtomicLong()
    private val rejectedRateLimit = AtomicLong()
    private val handlerFailures = AtomicLong()

    fun registerPayloadTypes() {
        PayloadTypeRegistry.playS2C().register(CoreS2CPayload.TYPE, CoreS2CPayload.CODEC)
        PayloadTypeRegistry.playC2S().register(CoreC2SPayload.TYPE, CoreC2SPayload.CODEC)
    }

    fun registerServerReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CoreC2SPayload.TYPE) { payload, context ->
            val player = context.player()
            val action = try {
                normalizeAction(payload.action)
            } catch (_: IllegalArgumentException) {
                rejectedInvalidAction.incrementAndGet()
                return@registerGlobalReceiver
            }

            if (action == "mystrixcore:hello_ack") {
                handleHelloAck(player, payload.json)
                return@registerGlobalReceiver
            }

            val registration = c2sHandlers[action] ?: return@registerGlobalReceiver
            val options = registration.options
            val configuredMax = MystrixCoreApi.config().snapshot().network.maxJsonBytes
            val effectiveMax = minOf(options.maxJsonBytes(), configuredMax)
            if (payload.json.toByteArray(StandardCharsets.UTF_8).size > effectiveMax) {
                rejectedOversize.incrementAndGet()
                MystrixCore.LOGGER.warn("Rejected oversized Mystrix C2S action '{}' from {}", action, player.scoreboardName)
                return@registerGlobalReceiver
            }
            if (options.requireHandshake()) {
                val protocol = clientProtocols[player.uuid]
                val compatible = protocol != null && isCompatibleClient(protocol)
                if (!compatible) {
                    rejectedHandshake.incrementAndGet()
                    MystrixCore.LOGGER.warn("Rejected incompatible/pre-handshake Mystrix C2S action '{}' from {}", action, player.scoreboardName)
                    return@registerGlobalReceiver
                }
            }
            val permission = options.permissionNode()
            if (permission != null && !MystrixCoreApi.permissions().has(player, permission)) {
                rejectedPermission.incrementAndGet()
                MystrixCore.LOGGER.warn("Rejected unauthorized Mystrix C2S action '{}' from {}", action, player.scoreboardName)
                return@registerGlobalReceiver
            }
            if (!passesRateLimit(player.uuid, action, options.minIntervalMs())) {
                rejectedRateLimit.incrementAndGet()
                return@registerGlobalReceiver
            }

            try {
                registration.handler.accept(player, payload.json)
                acceptedC2S.incrementAndGet()
            } catch (t: Throwable) {
                handlerFailures.incrementAndGet()
                MystrixCore.LOGGER.error("C2S handler '{}' failed for {}", action, player.scoreboardName, t)
            }
        }

        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            clearClient(handler.player.uuid)
        }
    }

    @JvmStatic
    fun registerC2SHandler(action: String, handler: BiConsumer<ServerPlayer, String>) {
        registerC2SHandler(action, C2SHandlerOptions.trustedInternal(), handler)
    }

    @JvmStatic
    fun registerC2SHandler(action: String, options: C2SHandlerOptions, handler: BiConsumer<ServerPlayer, String>) {
        val normalized = normalizeAction(action)
        require(normalized != "mystrixcore:hello_ack") { "Reserved Mystrix action: $normalized" }
        require(c2sHandlers.putIfAbsent(normalized, HandlerRegistration(options, handler)) == null) {
            "Mystrix C2S action already registered: $normalized"
        }
    }

    @JvmStatic
    fun unregisterC2SHandler(action: String) {
        val normalized = normalizeAction(action)
        c2sHandlers.remove(normalized)
    }

    @JvmStatic
    fun send(player: ServerPlayer, action: String, json: String = "{}") {
        val normalized = normalizeAction(action)
        val configuredMax = MystrixCoreApi.config().snapshot().network.maxJsonBytes
        require(json.toByteArray(StandardCharsets.UTF_8).size <= configuredMax) { "S2C JSON payload too large" }
        if (ServerPlayNetworking.canSend(player, CoreS2CPayload.TYPE)) {
            ServerPlayNetworking.send(player, CoreS2CPayload(normalized, json))
        }
    }

    @JvmStatic
    fun broadcast(players: Iterable<ServerPlayer>, action: String, json: String = "{}") {
        players.forEach { send(it, action, json) }
    }

    @JvmStatic
    fun sendHandshake(player: ServerPlayer) {
        val payload = JsonObject().apply {
            addProperty("protocol", PROTOCOL_VERSION)
            addProperty("api", MystrixCoreApi.API_VERSION.toString())
        }
        send(player, "mystrixcore:hello", payload.toString())
    }

    @JvmStatic
    fun clientProtocol(playerUuid: UUID): ClientProtocolInfo? = clientProtocols[playerUuid]

    @JvmStatic
    fun clearClient(playerUuid: UUID) {
        clientProtocols.remove(playerUuid)
        val prefix = "$playerUuid|"
        lastInvocationNanos.keys.removeIf { it.startsWith(prefix) }
    }


    @JvmStatic
    fun stats(): NetworkStats {
        val incompatible = clientProtocols.values.count { info -> !isCompatibleClient(info) }
        return NetworkStats(
            c2sHandlers.size,
            clientProtocols.size,
            incompatible,
            acceptedC2S.get(),
            rejectedInvalidAction.get(),
            rejectedOversize.get(),
            rejectedHandshake.get(),
            rejectedPermission.get(),
            rejectedRateLimit.get(),
            handlerFailures.get()
        )
    }

    /** Clears only per-server-session state; registered handlers remain installed for the JVM lifetime. */
    @JvmStatic
    fun resetSessionState() {
        clientProtocols.clear()
        lastInvocationNanos.clear()
        acceptedC2S.set(0L)
        rejectedInvalidAction.set(0L)
        rejectedOversize.set(0L)
        rejectedHandshake.set(0L)
        rejectedPermission.set(0L)
        rejectedRateLimit.set(0L)
        handlerFailures.set(0L)
    }

    @JvmStatic
    fun normalizeAction(action: String): String {
        require(action.isNotBlank()) { "Invalid Mystrix action" }
        var value = action.trim().lowercase()
        if (!value.contains(':')) value = "mystrixcore:$value"
        require(value.length <= 128 && value.matches(Regex("[a-z0-9_.-]+:[a-z0-9_./-]+"))) {
            "Invalid Mystrix action: $action"
        }
        return value
    }

    private fun handleHelloAck(player: ServerPlayer, json: String) {
        try {
            val obj = JsonParser.parseString(json).asJsonObject
            val protocol = obj.get("protocol")?.asInt ?: -1
            val api = ApiVersion.parse(obj.get("api")?.asString ?: "0.0.0")
            clientProtocols[player.uuid] = ClientProtocolInfo(protocol, api, System.currentTimeMillis())
            if (!isCompatibleClient(ClientProtocolInfo(protocol, api, 0L))) {
                MystrixCore.LOGGER.warn(
                    "Mystrix protocol mismatch for {}: client protocol={} api={}, server protocol={} api={}",
                    player.scoreboardName, protocol, api, PROTOCOL_VERSION, MystrixCoreApi.API_VERSION
                )
            }
        } catch (t: Throwable) {
            MystrixCore.LOGGER.warn("Invalid Mystrix hello ACK from {}", player.scoreboardName, t)
        }
    }

    private fun isCompatibleClient(info: ClientProtocolInfo): Boolean =
        info.protocol() == PROTOCOL_VERSION && info.apiVersion().major() == MystrixCoreApi.API_VERSION.major()

    private fun passesRateLimit(player: UUID, action: String, configuredMinMs: Long): Boolean {
        val fallback = MystrixCoreApi.config().snapshot().network.defaultC2SMinIntervalMs.toLong()
        val minMs = maxOf(configuredMinMs, fallback)
        if (minMs <= 0L) return true
        val key = "$player|$action"
        val now = System.nanoTime()
        val previous = lastInvocationNanos.put(key, now) ?: return true
        return now - previous >= minMs * 1_000_000L
    }
}

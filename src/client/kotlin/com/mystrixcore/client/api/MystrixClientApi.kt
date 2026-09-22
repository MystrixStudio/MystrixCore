package com.mystrixcore.client.api

import com.mystrixcore.client.hud.HudElement
import com.mystrixcore.client.hud.MystrixHud
import com.mystrixcore.client.network.ClientCoreNetworking
import java.util.function.Consumer

/** Client API only; administration is intentionally command-first on the server. */
object MystrixClientApi {
    @JvmStatic fun registerHud(element: HudElement) = MystrixHud.register(element)
    @JvmStatic fun unregisterHud(id: String) = MystrixHud.unregister(id)
    @JvmStatic fun setHudEnabled(id: String, enabled: Boolean): Boolean = MystrixHud.setEnabled(id, enabled)
    @JvmStatic fun isHudEnabled(id: String): Boolean = MystrixHud.isEnabled(id)
    @JvmStatic fun hudEntries(): List<MystrixHud.EntrySnapshot> = MystrixHud.snapshot()

    @JvmStatic fun registerS2C(action: String, handler: Consumer<String>) = ClientCoreNetworking.registerCustomHandler(action, handler)
    @JvmStatic fun unregisterS2C(action: String) = ClientCoreNetworking.unregisterCustomHandler(action)
    @JvmStatic fun registeredS2CActions(): List<String> = ClientCoreNetworking.registeredCustomActions()
    @JvmStatic fun sendC2S(action: String, json: String = "{}") = ClientCoreNetworking.send(action, json)

    @JvmStatic fun getSyncedConfig(namespace: String): String? = ClientCoreState.syncedConfigs[namespace]
    @JvmStatic fun serverProtocol(): Int = ClientCoreState.serverProtocol
    @JvmStatic fun serverApiVersion(): String = ClientCoreState.serverApiVersion
    @JvmStatic fun lastNetworkAction(): String = ClientCoreState.lastNetworkAction
    @JvmStatic fun lastNetworkError(): String = ClientCoreState.lastNetworkError
}

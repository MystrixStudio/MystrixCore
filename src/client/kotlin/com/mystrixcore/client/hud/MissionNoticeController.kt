package com.mystrixcore.client.hud

import com.mojang.blaze3d.platform.InputConstants
import com.mystrixcore.client.api.ClientCoreState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.KeyMapping
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW

object MissionNoticeController {
    private val toggleKey = KeyBindingHelper.registerKeyBinding(
        KeyMapping(
            "key.mystrixcore.toggle_mission",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            "key.categories.mystrixcore"
        )
    )

    @JvmStatic
    fun initialize() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            while (toggleKey.consumeClick()) {
                ClientCoreState.missionNoticeLocalVisible = !ClientCoreState.missionNoticeLocalVisible
                val message = if (ClientCoreState.missionNoticeLocalVisible) {
                    Component.translatable("hud.mystrixcore.mission_shown")
                } else {
                    Component.translatable("hud.mystrixcore.mission_hidden")
                }
                client.player?.displayClientMessage(message, true)
            }
        }
    }
}

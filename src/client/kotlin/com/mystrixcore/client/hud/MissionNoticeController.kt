package com.mystrixcore.client.hud

import com.mojang.blaze3d.platform.InputConstants
import com.mystrixcore.client.api.ClientCoreState
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.KeyMapping
import org.lwjgl.glfw.GLFW

object MissionNoticeController {
    private val toggleKey: KeyMapping = KeyBindingHelper.registerKeyBinding(
        KeyMapping(
            "key.mystrixcore.mission_notice_toggle",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_O,
            "key.categories.mystrixcore"
        )
    )

    @JvmStatic
    fun initialize() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (client.screen != null) return@register
            while (toggleKey.consumeClick()) {
                if (!ClientCoreState.missionNoticeEnabled) continue
                if (ClientCoreState.missionNoticeTitle.isBlank() &&
                    ClientCoreState.missionNoticeDescription.isBlank()) continue

                ClientCoreState.missionNoticeLocalHidden =
                    !ClientCoreState.missionNoticeLocalHidden
            }
        }
    }

    @JvmStatic
    fun isHidden(): Boolean = ClientCoreState.missionNoticeLocalHidden
}

package com.mystrixcore.client.ui

import com.mojang.blaze3d.platform.InputConstants
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper
import net.minecraft.client.KeyMapping
import org.lwjgl.glfw.GLFW

object CoreDiagnosticsController {
    private val key = KeyBindingHelper.registerKeyBinding(
        KeyMapping("key.mystrixcore.diagnostics", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, "category.mystrixcore")
    )

    fun initialize() {
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            while (key.consumeClick()) {
                if (client.screen is CoreDiagnosticsScreen) client.setScreen(null)
                else client.setScreen(CoreDiagnosticsScreen(client.screen))
            }
        }
    }
}

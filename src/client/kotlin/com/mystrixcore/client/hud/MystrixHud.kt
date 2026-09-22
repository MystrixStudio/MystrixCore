package com.mystrixcore.client.hud

import com.mystrixcore.MystrixCore
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback

object MystrixHud {
    private val lock = Any()
    @Volatile private var elements: List<HudElement> = emptyList()

    fun init() {
        HudRenderCallback.EVENT.register(HudRenderCallback { graphics, tickCounter ->
            val client = net.minecraft.client.Minecraft.getInstance()
            if (client.options.hideGui) return@HudRenderCallback

            // Immutable snapshot: zero sorting/copying allocations in the render hot path.
            for (element in elements) {
                try {
                    if (element.shouldRender(client)) element.render(graphics, tickCounter, client)
                } catch (t: Throwable) {
                    MystrixCore.LOGGER.error("HUD element '{}' failed", element.id, t)
                }
            }
        })
    }

    @JvmStatic
    fun register(element: HudElement) {
        synchronized(lock) {
            elements = (elements.filterNot { it.id == element.id } + element).sortedBy { it.priority }
        }
    }

    @JvmStatic
    fun unregister(id: String) {
        synchronized(lock) {
            elements = elements.filterNot { it.id == id }
        }
    }
}

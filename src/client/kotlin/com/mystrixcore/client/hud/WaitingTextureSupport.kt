package com.mystrixcore.client.hud

import com.mystrixcore.MystrixCore
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.resources.ResourceLocation

/**
 * Resolves the Waiting artwork from the active client resource manager.
 *
 * MystrixAssets LivePack is expected to expose:
 * assets/mystrix/textures/gui/waiting.png
 */
object WaitingTextureSupport {
    private val candidates = listOf(
        ResourceLocation.fromNamespaceAndPath("mystrix", "textures/gui/waiting.png"),
        ResourceLocation.fromNamespaceAndPath("mystrixcore", "textures/gui/waiting.png"),
        ResourceLocation.fromNamespaceAndPath("mystrixassets", "textures/gui/waiting.png")
    )

    @Volatile private var resolved: ResourceLocation? = null
    @Volatile private var lastCheckMs: Long = 0L
    @Volatile private var lastWarnMs: Long = 0L

    @JvmStatic
    fun resolve(client: Minecraft): ResourceLocation? {
        val current = resolved
        if (current != null && client.resourceManager.getResource(current).isPresent) {
            return current
        }

        val now = System.currentTimeMillis()
        if (now - lastCheckMs < 1_000L) return null
        lastCheckMs = now

        val found = candidates.firstOrNull { client.resourceManager.getResource(it).isPresent }
        resolved = found

        if (found != null) {
            MystrixCore.LOGGER.info("Waiting HUD texture resolved: {}", found)
            lastWarnMs = 0L
            return found
        }

        if (lastWarnMs == 0L || now - lastWarnMs >= 10_000L) {
            lastWarnMs = now
            MystrixCore.LOGGER.warn(
                "Waiting HUD texture missing from client ResourceManager. Expected assets/mystrix/textures/gui/waiting.png"
            )
        }
        return null
    }

    @JvmStatic
    fun blit(graphics: GuiGraphics, client: Minecraft, x: Int, y: Int, width: Int, height: Int): Boolean {
        val texture = resolve(client) ?: return false
        graphics.blit(texture, x, y, 0f, 0f, width, height, width, height)
        return true
    }

    @JvmStatic
    fun invalidate() {
        resolved = null
        lastCheckMs = 0L
    }
}

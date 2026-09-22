package com.mystrixcore.client.hud

import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics

interface HudElement {
    val id: String
    val priority: Int get() = 0
    fun shouldRender(client: Minecraft): Boolean = true
    fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft)
}

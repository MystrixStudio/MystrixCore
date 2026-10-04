package com.mystrixcore.client.hud

import com.mystrixcore.api.CoreStage
import com.mystrixcore.client.api.ClientCoreState
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.max

object CoreHudElements {
    fun registerAll() {
        MystrixHud.register(WaitingHud)
        MystrixHud.register(MissionNoticeHud)
        MystrixHud.register(MissionTitleHud)
        MystrixHud.register(PvpHud)
    }

    private fun panel(graphics: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) {
        graphics.fill(x1, y1, x2, y2, 0xA8000000.toInt())
        graphics.fill(x1, y1, x2, y1 + 1, 0xFF8A45FF.toInt())
    }

    private object WaitingHud : HudElement {
        override val id = "mystrixcore:waiting"
        override val priority = 10
        override fun shouldRender(client: Minecraft) = ClientCoreState.stage == CoreStage.WAITING

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            val width = graphics.guiWidth()
            val title = Component.translatable("hud.mystrixcore.waiting").string
            val count = "${ClientCoreState.waitingCurrent}/${ClientCoreState.waitingMax}"
            val names = ClientCoreState.waitingNames.joinToString(", ").take(120)
            val boxW = max(180, max(font.width(title), max(font.width(count), font.width(names))) + 24)
            val x = (width - boxW) / 2
            val y = 18
            val h = if (names.isBlank()) 38 else 52
            panel(graphics, x, y, x + boxW, y + h)
            graphics.drawCenteredString(font, Component.literal(title), width / 2, y + 8, 0xFFFFFF)
            graphics.drawCenteredString(font, Component.literal(count), width / 2, y + 22, 0xD9B8FF)
            if (names.isNotBlank()) graphics.drawCenteredString(font, Component.literal(names), width / 2, y + 36, 0xBFBFBF)
        }
    }

    private object MissionTitleHud : HudElement {
        override val id = "mystrixcore:mission_title"
        override val priority = 30
        override fun shouldRender(client: Minecraft) = ClientCoreState.missionTitle.isNotBlank() && ClientCoreState.missionTitleUntilMs > System.currentTimeMillis()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val text = ClientCoreState.missionTitle
            val font = client.font
            val w = font.width(text) + 30
            val x = (graphics.guiWidth() - w) / 2
            val y = graphics.guiHeight() / 3
            panel(graphics, x, y, x + w, y + 28)
            graphics.drawCenteredString(font, Component.literal(text), graphics.guiWidth() / 2, y + 10, 0xFFFFFF)
        }
    }

    private object PvpHud : HudElement {
        override val id = "mystrixcore:pvp"
        override val priority = 40

        override fun shouldRender(client: Minecraft): Boolean {
            val player = client.player ?: return false
            val level = client.level ?: return false
            val key = level.getBiome(player.blockPosition()).unwrapKey()
            if (key.isEmpty) return false
            return ClientCoreState.pvpBiomes.contains(key.get().location().toString())
        }

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val text = Component.translatable("hud.mystrixcore.pvp_zone").string
            val font = client.font
            val x = graphics.guiWidth() - font.width(text) - 12
            panel(graphics, x - 6, 8, graphics.guiWidth() - 6, 23)
            graphics.drawString(font, Component.literal(text), x, 12, 0xFF5555, true)
        }
    }
}

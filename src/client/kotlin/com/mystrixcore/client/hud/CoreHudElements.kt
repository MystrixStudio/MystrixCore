package com.mystrixcore.client.hud

import com.mystrixcore.api.CoreStage
import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.ui.MystrixUiStyle
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.max

object CoreHudElements {
    fun registerAll() {
        MystrixHud.register(WaitingHud)
        MystrixHud.register(MissionTitleHud)
        MystrixHud.register(PvpHud)
    }

    private fun panel(graphics: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) {
        MystrixUiStyle.panel(graphics, x1, y1, x2 - x1, y2 - y1)
        graphics.fill(x1, y1, x2, y1 + 2, MystrixUiStyle.ACCENT)
    }

    private object WaitingHud : HudElement {
        override val id = "mystrixcore:waiting"
        override val priority = 10
        override fun shouldRender(client: Minecraft) = ClientCoreState.stage == CoreStage.WAITING

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            val width = graphics.guiWidth()
            val title = Component.translatable("hud.mystrixcore.waiting").string
            val maxPlayers = ClientCoreState.waitingMax.coerceAtLeast(0)
            val current = ClientCoreState.waitingCurrent.coerceAtLeast(0)
            val count = if (maxPlayers > 0) "$current/$maxPlayers" else current.toString()
            val names = ClientCoreState.waitingNames.joinToString(", ").take(120)
            val boxW = max(210, max(font.width(title), max(font.width(count), font.width(names))) + 28)
            val x = (width - boxW) / 2
            val y = 18
            val h = if (names.isBlank()) 48 else 62
            panel(graphics, x, y, x + boxW, y + h)

            graphics.drawCenteredString(font, Component.literal(title), width / 2, y + 9, MystrixUiStyle.TEXT)
            graphics.drawCenteredString(font, Component.literal("§d$count"), width / 2, y + 23, MystrixUiStyle.ACCENT)

            if (maxPlayers > 0) {
                val progress = (current.toDouble() / maxPlayers.toDouble()).coerceIn(0.0, 1.0)
                val barX = x + 12
                val barY = y + 36
                val barW = boxW - 24
                graphics.fill(barX, barY, barX + barW, barY + 4, 0x802A2B34.toInt())
                graphics.fill(barX, barY, barX + (barW * progress).toInt(), barY + 4, MystrixUiStyle.ACCENT)
            }

            if (names.isNotBlank()) {
                graphics.drawCenteredString(font, Component.literal("§7$names"), width / 2, y + 48, MystrixUiStyle.MUTED)
            }
        }
    }

    private object MissionTitleHud : HudElement {
        override val id = "mystrixcore:mission_title"
        override val priority = 30
        override fun shouldRender(client: Minecraft) =
            ClientCoreState.missionTitle.isNotBlank() && ClientCoreState.missionTitleUntilMs > System.currentTimeMillis()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val text = ClientCoreState.missionTitle
            val font = client.font
            val w = max(180, font.width(text) + 34)
            val x = (graphics.guiWidth() - w) / 2
            val y = graphics.guiHeight() / 3
            panel(graphics, x, y, x + w, y + 32)
            graphics.drawCenteredString(font, Component.literal("§f$text"), graphics.guiWidth() / 2, y + 12, MystrixUiStyle.TEXT)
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
            val boxW = font.width(text) + 20
            val x = graphics.guiWidth() - boxW - 8
            val y = 8
            MystrixUiStyle.panel(graphics, x, y, boxW, 20)
            graphics.fill(x, y, x + 2, y + 20, MystrixUiStyle.ERROR)
            graphics.drawString(font, Component.literal(text), x + 8, y + 6, MystrixUiStyle.ERROR, false)
        }
    }
}

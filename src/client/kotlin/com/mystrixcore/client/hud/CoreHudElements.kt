package com.mystrixcore.client.hud

import com.mystrixcore.api.CoreStage
import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.timer.TimerHudRenderer
import com.mystrixcore.client.ui.MystrixUiStyle
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.max
import kotlin.math.sin

object CoreHudElements {
    fun registerAll() {
        MystrixHud.register(WaitingHud)
        MystrixHud.register(TimerHud)
        MystrixHud.register(MissionTitleHud)
        MystrixHud.register(PvpHud)
        MystrixHud.register(WindowStatusHud)
    }

    private fun waitingIsVisible(): Boolean =
        ClientCoreState.stage == CoreStage.WAITING &&
            ClientCoreState.waitingVisible &&
            ClientCoreState.waitingGroupPlayer

    private object WaitingHud : HudElement {
        override val id = "mystrixcore:waiting"
        override val priority = 10
        override fun shouldRender(client: Minecraft) = waitingIsVisible()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            val width = graphics.guiWidth()
            val title = Component.translatable("hud.mystrixcore.waiting").string
            val maxPlayers = ClientCoreState.waitingMax.coerceAtLeast(0)
            val current = ClientCoreState.waitingCurrent.coerceAtLeast(0)
            val playersLeft = ClientCoreState.waitingPlayersLeft.coerceAtLeast(0)
            val count = if (maxPlayers > 0) "$current / $maxPlayers" else current.toString()

            val rawNames = ClientCoreState.waitingNames.joinToString("  •  ")
            val contentWidth = max(font.width(title), max(font.width(count), font.width(rawNames)))
            val maxBoxWidth = (width - 24).coerceAtLeast(140)
            val boxW = max(230, contentWidth + 28).coerceAtMost(maxBoxWidth)
            val x = (width - boxW) / 2
            val ageMs = (System.currentTimeMillis() - ClientCoreState.stageChangedAtMs).coerceAtLeast(0L)
            val enter = if (ClientCoreState.stageChangedAtMs <= 0L) 1f else (ageMs / 220f).coerceIn(0f, 1f)
            val y = (8 + 8 * enter).toInt()
            val hasNames = rawNames.isNotBlank()
            val h = if (hasNames) 78 else 64

            graphics.fill(
                x - 3, y - 3, x + boxW + 3, y + h + 3,
                MystrixUiStyle.withAlpha(MystrixUiStyle.ACCENT, 0.10f * enter)
            )
            MystrixUiStyle.panelAlpha(graphics, x, y, boxW, h, enter)
            graphics.fill(x, y, x + boxW, y + 2, MystrixUiStyle.withAlpha(MystrixUiStyle.ACCENT, enter))

            graphics.drawCenteredString(
                font, Component.literal(title), width / 2, y + 9,
                MystrixUiStyle.withAlpha(MystrixUiStyle.TEXT, enter)
            )
            graphics.drawCenteredString(
                font, Component.literal("§d$count"), width / 2, y + 23,
                MystrixUiStyle.withAlpha(MystrixUiStyle.ACCENT, enter)
            )

            if (maxPlayers > 0) {
                MystrixUiStyle.progress(
                    graphics,
                    x + 12,
                    y + 38,
                    boxW - 24,
                    4,
                    current.toDouble() / maxPlayers.toDouble(),
                    MystrixUiStyle.ACCENT
                )
                val left = Component.translatable("hud.mystrixcore.players_left", playersLeft)
                graphics.drawCenteredString(
                    font, left, width / 2, y + 47,
                    MystrixUiStyle.withAlpha(MystrixUiStyle.MUTED, enter)
                )
            }

            if (hasNames) {
                val names = MystrixUiStyle.ellipsize(font, rawNames, boxW - 24)
                graphics.drawCenteredString(
                    font, Component.literal(names), width / 2, y + 63,
                    MystrixUiStyle.withAlpha(MystrixUiStyle.MUTED, enter)
                )
            }
        }
    }

    private object TimerHud : HudElement {
        override val id = "mystrixcore:timer"
        override val priority = 20
        override fun shouldRender(client: Minecraft): Boolean = TimerHudRenderer.isVisible()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            TimerHudRenderer.renderAt(graphics, tickCounter, if (waitingIsVisible()) 102 else 8)
        }
    }

    private object MissionTitleHud : HudElement {
        override val id = "mystrixcore:mission_title"
        override val priority = 30
        override fun shouldRender(client: Minecraft) =
            ClientCoreState.missionTitle.isNotBlank() && ClientCoreState.missionTitleUntilMs > System.currentTimeMillis()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val now = System.currentTimeMillis()
            val remaining = (ClientCoreState.missionTitleUntilMs - now).coerceAtLeast(0L)
            val elapsed = (now - ClientCoreState.missionTitleStartedAtMs).coerceAtLeast(0L)
            val alpha = minOf(
                1f,
                (elapsed / 180f).coerceIn(0f, 1f),
                (remaining / 350f).coerceIn(0f, 1f)
            )

            val text = MystrixUiStyle.legacyText(ClientCoreState.missionTitle)
            val font = client.font
            val w = max(190, font.width(text) + 36).coerceAtMost((graphics.guiWidth() - 24).coerceAtLeast(150))
            val x = (graphics.guiWidth() - w) / 2
            val y = graphics.guiHeight() / 3

            MystrixUiStyle.panelAlpha(graphics, x, y, w, 34, alpha)
            graphics.drawCenteredString(
                font,
                text,
                graphics.guiWidth() / 2,
                y + 13,
                MystrixUiStyle.withAlpha(MystrixUiStyle.TEXT, alpha)
            )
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
            val text = Component.translatable("hud.mystrixcore.pvp_zone")
            val font = client.font
            val boxW = font.width(text) + 30
            val x = graphics.guiWidth() - boxW - 10
            val y = 10
            val pulse = (0.86 + 0.14 * sin((System.currentTimeMillis() % 1200L) / 1200.0 * Math.PI * 2.0)).toFloat()
            val color = MystrixUiStyle.withAlpha(MystrixUiStyle.ERROR, pulse)

            MystrixUiStyle.panel(graphics, x, y, boxW, 22)
            graphics.fill(x, y, x + 3, y + 22, color)
            graphics.drawString(font, Component.literal("⚔"), x + 8, y + 7, color, false)
            graphics.drawString(font, text, x + 19, y + 7, color, false)
        }
    }

    private object WindowStatusHud : HudElement {
        override val id = "mystrixcore:window_status"
        override val priority = 100
        override fun shouldRender(client: Minecraft): Boolean =
            ClientCoreState.windowStatusEnabled && !client.isWindowActive

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), 0x66000000)
            val title = Component.translatable("hud.mystrixcore.window_inactive")
            val hint = Component.translatable("hud.mystrixcore.window_inactive_hint")
            val w = max(font.width(title), font.width(hint)) + 36
            val boxW = w.coerceAtMost((graphics.guiWidth() - 24).coerceAtLeast(150))
            val x = (graphics.guiWidth() - boxW) / 2
            val y = (graphics.guiHeight() - 52) / 2

            MystrixUiStyle.panel(graphics, x, y, boxW, 52)
            graphics.fill(x, y, x + boxW, y + 2, MystrixUiStyle.WARNING)
            graphics.drawCenteredString(font, title, graphics.guiWidth() / 2, y + 13, MystrixUiStyle.WARNING)
            graphics.drawCenteredString(font, hint, graphics.guiWidth() / 2, y + 31, MystrixUiStyle.MUTED)
        }
    }
}

package com.mystrixcore.client.hud

import com.mystrixcore.api.CoreStage
import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.timer.TimerHudRenderer
import com.mystrixcore.hud.HudLayoutModel
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

object CoreHudElements {
    private const val WHITE: Int = -1
    private const val WAITING_DRAW_W = 270
    private const val WAITING_DRAW_H = 84

    fun registerAll() {
        MystrixHud.register(WaitingHud)
        MystrixHud.register(TimerHud)
        MystrixHud.register(MissionTitleHud)
        MystrixHud.register(PvpHud)
        MystrixHud.register(WindowStatusHud)
    }

    private fun waitingIsVisible(): Boolean =
        ClientCoreState.stage == CoreStage.WAITING &&
            ClientCoreState.waitingVisible

    private object WaitingHud : HudElement {
        override val id = HudLayoutModel.WAITING
        override val priority = 10
        override fun shouldRender(client: Minecraft) = waitingIsVisible()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            val maxPlayers = ClientCoreState.waitingMax.coerceAtLeast(0)
            val current = ClientCoreState.waitingCurrent.coerceAtLeast(0)
            val playersLeft = ClientCoreState.waitingPlayersLeft.coerceAtLeast(0)
            val count = if (maxPlayers > 0) "$current / $maxPlayers" else current.toString()

            // waiting.png is a fixed fullscreen background. Only the text block is movable.
            WaitingTextureSupport.blit(
                graphics,
                client,
                0,
                0,
                graphics.guiWidth(),
                graphics.guiHeight()
            )

            val lines = ArrayList<String>()
            lines += Component.translatable("hud.mystrixcore.waiting").string
            lines += count
            if (maxPlayers > 0) {
                lines += Component.translatable("hud.mystrixcore.players_left", playersLeft).string
            }

            val names = ClientCoreState.waitingNames.joinToString("  •  ")
            if (names.isNotBlank()) {
                lines += wrap(font, names, (graphics.guiWidth() - 32).coerceAtLeast(80))
            }

            val widest = lines.maxOfOrNull { font.width(it) } ?: 1
            val centerX = clampedCenterX(id, graphics, widest)
            var y = clampedY(id, graphics, lines.size * 12)

            lines.forEach { line ->
                graphics.drawCenteredString(font, Component.literal(line), centerX, y, WHITE)
                y += 12
            }
        }
    }

    private object TimerHud : HudElement {
        override val id = HudLayoutModel.TIMER
        override val priority = 20
        override fun shouldRender(client: Minecraft): Boolean = TimerHudRenderer.isVisible()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            TimerHudRenderer.renderAt(
                graphics,
                tickCounter,
                ClientHudLayout.pixelX(id, graphics.guiWidth()),
                ClientHudLayout.pixelY(id, graphics.guiHeight())
            )
        }
    }

    private object MissionTitleHud : HudElement {
        override val id = HudLayoutModel.MISSION
        override val priority = 30

        override fun shouldRender(client: Minecraft): Boolean =
            MissionNoticeRenderer.isVisible() ||
                (ClientCoreState.missionTitle.isNotBlank() &&
                    ClientCoreState.missionTitleUntilMs > System.currentTimeMillis())

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            if (MissionNoticeRenderer.isVisible()) {
                MissionNoticeRenderer.render(
                    graphics,
                    client,
                    ClientHudLayout.pixelX(id, graphics.guiWidth()),
                    ClientHudLayout.pixelY(id, graphics.guiHeight())
                )
                return
            }

            // Legacy /mystrix missiontitle compatibility
            val font = client.font
            val maxWidth = (graphics.guiWidth() - 40).coerceAtLeast(80)
            val lines = wrap(font, ClientCoreState.missionTitle, maxWidth)
            if (lines.isEmpty()) return

            val widest = lines.maxOfOrNull { font.width(it) } ?: 1
            val centerX = clampedCenterX(id, graphics, widest)
            var y = clampedY(id, graphics, lines.size * 12)

            lines.forEach { line ->
                graphics.drawCenteredString(font, Component.literal(line), centerX, y, WHITE)
                y += 12
            }
        }
    }

    private object PvpHud : HudElement {
        override val id = HudLayoutModel.PVP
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
            val centerX = clampedCenterX(id, graphics, client.font.width(text))
            val y = clampedY(id, graphics, 10)
            graphics.drawCenteredString(client.font, text, centerX, y, WHITE)
        }
    }

    private object WindowStatusHud : HudElement {
        override val id = HudLayoutModel.WINDOW
        override val priority = 100

        override fun shouldRender(client: Minecraft): Boolean =
            ClientCoreState.windowStatusEnabled && client.screen == null

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            renderWindowStatusOverlay(graphics, client)
        }
    }

    @JvmStatic
    fun renderWindowStatusOverlay(graphics: GuiGraphics, client: Minecraft) {
        if (!ClientCoreState.windowStatusEnabled) return

        val text = if (client.isWindowActive) {
            Component.translatable("hud.mystrixcore.window_active")
        } else {
            Component.translatable("hud.mystrixcore.window_inactive")
        }

        val centerX = clampedCenterX(HudLayoutModel.WINDOW, graphics, client.font.width(text))
        val y = clampedY(HudLayoutModel.WINDOW, graphics, 10)
        graphics.drawCenteredString(client.font, text, centerX, y, WHITE)
    }

    private fun clampedCenterX(id: String, graphics: GuiGraphics, contentWidth: Int): Int {
        val half = (contentWidth / 2 + 3).coerceAtLeast(3)
        val maxX = (graphics.guiWidth() - half).coerceAtLeast(half)
        return ClientHudLayout.pixelX(id, graphics.guiWidth()).coerceIn(half, maxX)
    }

    private fun clampedY(id: String, graphics: GuiGraphics, contentHeight: Int): Int {
        val maxY = (graphics.guiHeight() - contentHeight - 2).coerceAtLeast(2)
        return ClientHudLayout.pixelY(id, graphics.guiHeight()).coerceIn(2, maxY)
    }

    private fun wrap(font: Font, text: String, maxWidth: Int): List<String> {
        if (text.isBlank()) return emptyList()

        val output = ArrayList<String>()
        for (paragraph in text.replace("\r", "").split("\n")) {
            if (paragraph.isEmpty()) {
                output += ""
                continue
            }

            val words = paragraph.split(Regex("\\s+"))
            var line = ""
            for (word in words) {
                if (word.isEmpty()) continue
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (font.width(candidate) <= maxWidth) {
                    line = candidate
                    continue
                }

                if (line.isNotEmpty()) {
                    output += line
                    line = ""
                }

                if (font.width(word) <= maxWidth) {
                    line = word
                } else {
                    var rest = word
                    while (rest.isNotEmpty()) {
                        val part = font.plainSubstrByWidth(rest, maxWidth)
                        if (part.isEmpty()) break
                        output += part
                        rest = rest.substring(part.length)
                    }
                }
            }
            if (line.isNotEmpty()) output += line
        }
        return output
    }
}

package com.mystrixcore.client.hud

import com.mystrixcore.api.CoreStage
import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.timer.TimerHudRenderer
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

object CoreHudElements {
    private const val WHITE: Int = -1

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
            val center = graphics.guiWidth() / 2
            var y = 10

            graphics.drawCenteredString(
                font,
                Component.translatable("hud.mystrixcore.waiting"),
                center,
                y,
                WHITE
            )
            y += 14

            val maxPlayers = ClientCoreState.waitingMax.coerceAtLeast(0)
            val current = ClientCoreState.waitingCurrent.coerceAtLeast(0)
            val count = if (maxPlayers > 0) "$current / $maxPlayers" else current.toString()
            graphics.drawCenteredString(font, Component.literal(count), center, y, WHITE)
            y += 14

            if (maxPlayers > 0) {
                val playersLeft = ClientCoreState.waitingPlayersLeft.coerceAtLeast(0)
                graphics.drawCenteredString(
                    font,
                    Component.translatable("hud.mystrixcore.players_left", playersLeft),
                    center,
                    y,
                    WHITE
                )
                y += 14
            }

            val names = ClientCoreState.waitingNames.joinToString("  •  ")
            if (names.isNotBlank()) {
                for (line in wrap(font, names, (graphics.guiWidth() - 24).coerceAtLeast(80))) {
                    graphics.drawCenteredString(font, Component.literal(line), center, y, WHITE)
                    y += 11
                }
            }
        }
    }

    private object TimerHud : HudElement {
        override val id = "mystrixcore:timer"
        override val priority = 20
        override fun shouldRender(client: Minecraft): Boolean = TimerHudRenderer.isVisible()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            TimerHudRenderer.renderAt(graphics, tickCounter, if (waitingIsVisible()) 72 else 10)
        }
    }

    private object MissionTitleHud : HudElement {
        override val id = "mystrixcore:mission_title"
        override val priority = 30
        override fun shouldRender(client: Minecraft): Boolean =
            ClientCoreState.missionTitle.isNotBlank() &&
                ClientCoreState.missionTitleUntilMs > System.currentTimeMillis()

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            val font = client.font
            val maxWidth = (graphics.guiWidth() - 40).coerceAtLeast(80)
            val lines = wrap(font, ClientCoreState.missionTitle, maxWidth)
            if (lines.isEmpty()) return

            val centerX = graphics.guiWidth() / 2
            val totalHeight = lines.size * 12
            var y = (graphics.guiHeight() - totalHeight) / 3

            for (line in lines) {
                graphics.drawCenteredString(font, Component.literal(line), centerX, y, WHITE)
                y += 12
            }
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
            val x = graphics.guiWidth() - client.font.width(text) - 6
            val y = if (ClientCoreState.windowStatusEnabled) 20 else 6
            graphics.drawString(client.font, text, x, y, WHITE, true)
        }
    }

    private object WindowStatusHud : HudElement {
        override val id = "mystrixcore:window_status"
        override val priority = 100

        override fun shouldRender(client: Minecraft): Boolean =
            ClientCoreState.windowStatusEnabled && client.screen == null

        override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
            renderWindowStatusOverlay(graphics, client)
        }
    }

    /**
     * Public entrypoint used by the screen overlay hook so Window Status remains visible over ESC
     * and every other vanilla/mod screen.
     */
    @JvmStatic
    fun renderWindowStatusOverlay(graphics: GuiGraphics, client: Minecraft) {
        if (!ClientCoreState.windowStatusEnabled) return

        val text = if (client.isWindowActive) {
            Component.translatable("hud.mystrixcore.window_active")
        } else {
            Component.translatable("hud.mystrixcore.window_inactive")
        }
        val x = graphics.guiWidth() - client.font.width(text) - 6
        graphics.drawString(client.font, text, x, 6, WHITE, true)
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

package com.mystrixcore.client.ui

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.client.hud.MystrixHud
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** Read-only client diagnostics plus local HUD visibility controls. No server mutation happens here. */
class CoreDiagnosticsScreen(private val parent: Screen? = null) : Screen(Component.literal("MystrixCore · Diagnostics")) {
    private var page = 0
    private val pageSize = 8

    override fun init() {
        val x = width / 2 - 290
        val bottom = height - 38
        val entries = MystrixHud.snapshot()
        val maxPage = if (entries.isEmpty()) 0 else (entries.size - 1) / pageSize
        page = page.coerceIn(0, maxPage)

        addRenderableWidget(Button.builder(Component.literal("‹")) {
            if (page > 0) {
                page--
                rebuildWidgets()
            }
        }.bounds(x + 306, bottom, 34, 20).build())
        addRenderableWidget(Button.builder(Component.literal("›")) {
            if (page < maxPage) {
                page++
                rebuildWidgets()
            }
        }.bounds(x + 344, bottom, 34, 20).build())
        addRenderableWidget(Button.builder(Component.literal("Reset HUD faults")) {
            MystrixHud.resetSessionFaults()
            rebuildWidgets()
        }.bounds(x + 386, bottom, 108, 20).build())
        addRenderableWidget(Button.builder(Component.literal("Cerrar")) { onClose() }
            .bounds(x + 500, bottom, 80, 20).build())

        val from = (page * pageSize).coerceAtMost(entries.size)
        val to = (from + pageSize).coerceAtMost(entries.size)
        var y = 112
        for (entry in entries.subList(from, to)) {
            addRenderableWidget(Button.builder(Component.literal(if (entry.enabled) "§aON" else "§cOFF")) {
                MystrixHud.setEnabled(entry.id, !entry.enabled)
                rebuildWidgets()
            }.bounds(x + 500, y - 3, 72, 18).build())
            y += 24
        }
    }

    override fun onClose() {
        minecraft?.setScreen(parent)
    }

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        renderBackground(g, mouseX, mouseY, partialTick)
        val x = width / 2 - 290
        val y = 16
        val w = 580
        val h = height - 32
        MystrixUiStyle.panel(g, x, y, w, h, 34)

        g.drawString(font, Component.literal("§d§lMYSTRIX CORE §8/ §fDiagnostics"), x + 12, y + 9, MystrixUiStyle.TEXT, false)
        g.drawString(font, Component.literal("§8Estado cliente · sin cambios autoritativos al servidor"), x + 12, y + 21, MystrixUiStyle.MUTED, false)

        MystrixUiStyle.section(g, font, "CONEXIÓN / CORE", x + 10, 58, 278)
        MystrixUiStyle.section(g, font, "ESTADO SINCRONIZADO", x + 292, 58, 278)

        val connected = minecraft?.connection != null
        val protocol = if (ClientCoreState.serverProtocol >= 0) ClientCoreState.serverProtocol.toString() else "-"
        line(g, "Conexión", if (connected) "§aConectado" else "§8Offline", x + 18, 82)
        line(g, "Server protocol", protocol, x + 18, 96)
        line(g, "Server API", ClientCoreState.serverApiVersion.ifBlank { "-" }, x + 18, 110)
        line(g, "Última acción", ClientCoreState.lastNetworkAction.ifBlank { "-" }, x + 18, 124)
        line(g, "Paquetes core", ClientCoreState.networkPacketCount.toString(), x + 18, 138)
        line(g, "Último error", MystrixUiStyle.compact(ClientCoreState.lastNetworkError.ifBlank { "-" }, 35), x + 18, 152,
            if (ClientCoreState.lastNetworkError.isBlank()) MystrixUiStyle.MUTED else MystrixUiStyle.ERROR)

        line(g, "Stage", ClientCoreState.stage.name, x + 300, 82)
        line(g, "Waiting", "${ClientCoreState.waitingCurrent}/${ClientCoreState.waitingMax}", x + 300, 96)
        line(g, "Perspective", ClientCoreState.lockedPerspective?.name ?: "NONE", x + 300, 110)
        line(g, "Vanish snapshot", ClientCoreState.vanishedPlayers.size.toString(), x + 300, 124)
        line(g, "PvP biomes", ClientCoreState.pvpBiomes.size.toString(), x + 300, 138)
        line(g, "Synced configs", ClientCoreState.syncedConfigs.size.toString(), x + 300, 152)

        MystrixUiStyle.section(g, font, "HUD REGISTRY", x + 10, 178, 560)
        val entries = MystrixHud.snapshot()
        val maxPage = if (entries.isEmpty()) 0 else (entries.size - 1) / pageSize
        val from = (page * pageSize).coerceAtMost(entries.size)
        val to = (from + pageSize).coerceAtMost(entries.size)
        var rowY = 204
        if (entries.isEmpty()) {
            g.drawString(font, Component.literal("No hay elementos HUD registrados."), x + 18, rowY, MystrixUiStyle.MUTED, false)
        } else {
            for (entry in entries.subList(from, to)) {
                val statusColor = when {
                    entry.autoDisabled -> MystrixUiStyle.ERROR
                    entry.enabled -> MystrixUiStyle.SUCCESS
                    else -> MystrixUiStyle.MUTED
                }
                g.fill(x + 16, rowY - 4, x + 492, rowY + 15, 0x80202128.toInt())
                g.fill(x + 16, rowY - 4, x + 18, rowY + 15, statusColor)
                g.drawString(font, Component.literal(entry.id), x + 24, rowY, MystrixUiStyle.TEXT, false)
                g.drawString(font, Component.literal("§7prio ${entry.priority} §8· §7fail ${entry.failures}"), x + 320, rowY, MystrixUiStyle.MUTED, false)
                rowY += 24
            }
        }

        val mission = MystrixUiStyle.compact(ClientCoreState.missionTitle, 58)
        if (mission.isNotBlank()) {
            g.drawString(font, Component.literal("§7Mission title: §f$mission"), x + 18, height - 58, MystrixUiStyle.TEXT, false)
        }
        g.drawString(font, Component.literal("§8HUD ${entries.size} elemento(s) · página ${page + 1}/${maxPage + 1} · F8 abre/cierra este panel"),
            x + 18, height - 47, MystrixUiStyle.MUTED, false)

        super.render(g, mouseX, mouseY, partialTick)
    }

    private fun line(g: GuiGraphics, label: String, value: String, x: Int, y: Int, valueColor: Int = MystrixUiStyle.TEXT) {
        g.drawString(font, Component.literal("§7$label: "), x, y, MystrixUiStyle.MUTED, false)
        g.drawString(font, Component.literal(value), x + 92, y, valueColor, false)
    }

    override fun isPauseScreen() = false
}

package com.mystrixcore.client.hud

import com.mystrixcore.client.network.ClientCoreNetworking
import com.mystrixcore.hud.HudLayoutModel
import com.mystrixcore.hud.HudPlacement
import io.wispforest.owo.ui.base.BaseOwoScreen
import io.wispforest.owo.ui.component.Components
import io.wispforest.owo.ui.component.LabelComponent
import io.wispforest.owo.ui.container.Containers
import io.wispforest.owo.ui.container.FlowLayout
import io.wispforest.owo.ui.core.Insets
import io.wispforest.owo.ui.core.OwoUIAdapter
import io.wispforest.owo.ui.core.Positioning
import io.wispforest.owo.ui.core.Sizing
import io.wispforest.owo.ui.core.Surface
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
import kotlin.math.roundToInt

class HudLayoutEditorScreen : BaseOwoScreen<FlowLayout>(Component.literal("Mystrix HUD Layout")) {
    private val draft = ClientHudLayout.snapshot()
    private val previewRects = linkedMapOf<String, PreviewRect>()

    private var selectedId: String? = null
    private var dragging = false
    private var dragOffsetX = 0.0
    private var dragOffsetY = 0.0
    private var selectedLabel: LabelComponent? = null
    private var controlsPanel: FlowLayout? = null
    private var panelDragging = false
    private var panelDragOffsetX = 0.0
    private var panelDragOffsetY = 0.0

    override fun createAdapter(): OwoUIAdapter<FlowLayout> =
        OwoUIAdapter.create(this, Containers::verticalFlow)

    override fun build(rootComponent: FlowLayout) {
        val controls = Containers.verticalFlow(Sizing.fixed(205), Sizing.content())
        controlsPanel = controls
        controls.positioning(Positioning.absolute(panelX, panelY))
        controls.padding(Insets.of(9))
        controls.gap(5)
        controls.surface(Surface.panelWithInset(6))

        controls.child(
            Components.label(Component.literal("Editor HUD Mystrix"))
                .shadow(true)
        )
        controls.child(
            Components.label(Component.literal("Arrastra los textos. Flechas = ajuste fino."))
                .maxWidth(185)
        )

        selectedLabel = Components.label(Component.literal("Seleccionado: ninguno"))
            .maxWidth(185)
        controls.child(selectedLabel)

        controls.child(
            Components.button(Component.literal("Guardar para todos")) {
                ClientCoreNetworking.send(
                    "mystrixcore:hud_layout_save",
                    HudLayoutModel.toJson(draft)
                )
                onClose()
            }.horizontalSizing(Sizing.fill(100))
        )

        controls.child(
            Components.button(Component.literal("Restablecer posiciones")) {
                draft.clear()
                draft.putAll(HudLayoutModel.defaults())
                selectedId = null
                updateSelectionLabel()
            }.horizontalSizing(Sizing.fill(100))
        )

        controls.child(
            Components.button(Component.literal("Cancelar")) {
                onClose()
            }.horizontalSizing(Sizing.fill(100))
        )

        rootComponent.child(controls)
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
        graphics.fill(0, 0, width, height, 0x33000000)
        drawPreview(graphics)
        super.render(graphics, mouseX, mouseY, delta)
    }

    private fun drawPreview(graphics: GuiGraphics) {
        previewRects.clear()

        drawWaitingPreview(graphics)
        drawMultiline(graphics, HudLayoutModel.TIMER, listOf("15:22"))
        drawMultiline(graphics, HudLayoutModel.MISSION, listOf("ESCAPA DE LA NAVE"))
        drawMissionNoticePreview(graphics)
        drawMultiline(graphics, HudLayoutModel.PVP, listOf("Zona PvP"))
        drawMultiline(graphics, HudLayoutModel.WINDOW, listOf("Ventana: ACTIVA"))

        selectedId?.let { id ->
            previewRects[id]?.let { rect ->
                val color = 0xFFFFFFFF.toInt()
                graphics.fill(rect.left, rect.top, rect.right, rect.top + 1, color)
                graphics.fill(rect.left, rect.bottom - 1, rect.right, rect.bottom, color)
                graphics.fill(rect.left, rect.top, rect.left + 1, rect.bottom, color)
                graphics.fill(rect.right - 1, rect.top, rect.right, rect.bottom, color)
            }
        }
    }

    private fun drawWaitingPreview(graphics: GuiGraphics) {
        val font = minecraft?.font ?: return
        val id = HudLayoutModel.WAITING
        val point = draft[id] ?: HudLayoutModel.defaults().getValue(id)
        val centerX = (point.x * width).roundToInt().coerceIn(70, (width - 70).coerceAtLeast(70))
        val topY = (point.y * height).roundToInt().coerceIn(12, (height - 58).coerceAtLeast(12))

        val lines = listOf(
            "Esperando jugadores...",
            "3 / 10",
            "Faltan 7 jugador(es)",
            "GretoNow  •  WolfyVT  •  LordConix"
        )
        val widest = lines.maxOf { font.width(it) }
        lines.forEachIndexed { index, line ->
            graphics.drawCenteredString(font, Component.literal(line), centerX, topY + index * 11, 0xFFFFFFFF.toInt())
        }

        val left = (centerX - widest / 2 - 5).coerceAtLeast(0)
        val right = (centerX + widest / 2 + 5).coerceAtMost(width)
        graphics.drawString(
            font,
            Component.literal("Waiting · fondo fullscreen fijo"),
            left,
            (topY - 10).coerceAtLeast(0),
            0xFFB0B0B0.toInt(),
            true
        )
        previewRects[id] = PreviewRect(left, topY - 2, right, (topY + 48).coerceAtMost(height))
    }

    private fun drawMissionNoticePreview(graphics: GuiGraphics) {
        val font = minecraft?.font ?: return
        val id = HudLayoutModel.MISSION_NOTICE
        val point = draft[id] ?: HudLayoutModel.defaults().getValue(id)
        val centerX = (point.x * width).roundToInt().coerceIn(80, (width - 80).coerceAtLeast(80))
        val topY = (point.y * height).roundToInt().coerceIn(12, (height - 48).coerceAtLeast(12))

        val title = "● Notificación"
        val description = "¡Sigan a Eón y diríjanse al Punto de Reunión!"
        val hint = "[O] para ocultar aviso"
        val color = 0xFF00FF66.toInt()
        val blockWidth = maxOf(font.width(title), font.width(description), font.width(hint))
        val left = (centerX - blockWidth / 2).coerceAtLeast(0)

        graphics.drawString(font, Component.literal(title), left, topY, color, true)
        graphics.drawString(font, Component.literal(description), left, topY + 13, color, true)
        graphics.drawString(font, Component.literal(hint), left, topY + 31, 0xFFB8B8B8.toInt(), true)

        previewRects[id] = PreviewRect(
            left - 4,
            topY - 3,
            (left + blockWidth + 4).coerceAtMost(width),
            (topY + 43).coerceAtMost(height)
        )
    }

    private fun drawMultiline(graphics: GuiGraphics, id: String, lines: List<String>) {
        val font = minecraft?.font ?: return
        val point = draft[id] ?: HudLayoutModel.defaults().getValue(id)
        val centerX = (point.x * width).roundToInt().coerceIn(2, width - 2)
        val topY = (point.y * height).roundToInt().coerceIn(2, height - 12)

        val widest = lines.maxOfOrNull { font.width(it) } ?: 1
        val left = (centerX - widest / 2 - 5).coerceAtLeast(0)
        val right = (centerX + (widest + 1) / 2 + 5).coerceAtMost(width)
        val bottom = (topY + lines.size * 11 + 4).coerceAtMost(height)

        lines.forEachIndexed { index, line ->
            graphics.drawCenteredString(font, Component.literal(line), centerX, topY + index * 11, 0xFFFFFFFF.toInt())
        }

        val label = shortName(id)
        graphics.drawString(
            font,
            Component.literal(label),
            left + 2,
            (topY - 10).coerceAtLeast(0),
            0xFFB0B0B0.toInt(),
            true
        )

        previewRects[id] = PreviewRect(left, topY - 2, right, bottom)
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && isPanelHeader(mouseX, mouseY)) {
            panelDragging = true
            panelDragOffsetX = mouseX - panelX
            panelDragOffsetY = mouseY - panelY
            return true
        }

        if (super.mouseClicked(mouseX, mouseY, button)) return true
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false

        val hit = previewRects.entries.lastOrNull { (_, rect) -> rect.contains(mouseX, mouseY) } ?: return false
        selectedId = hit.key
        dragging = true

        val point = draft.getValue(hit.key)
        dragOffsetX = mouseX - point.x * width
        dragOffsetY = mouseY - point.y * height
        updateSelectionLabel()
        return true
    }

    override fun mouseDragged(
        mouseX: Double,
        mouseY: Double,
        button: Int,
        dragX: Double,
        dragY: Double
    ): Boolean {
        if (panelDragging && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            panelX = (mouseX - panelDragOffsetX).roundToInt()
                .coerceIn(0, (width - 205).coerceAtLeast(0))
            panelY = (mouseY - panelDragOffsetY).roundToInt()
                .coerceIn(0, (height - 40).coerceAtLeast(0))
            controlsPanel?.positioning(Positioning.absolute(panelX, panelY))
            return true
        }

        val id = selectedId
        if (dragging && id != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            updateDraftPoint(id, mouseX - dragOffsetX, mouseY - dragOffsetY)
            return true
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && panelDragging) {
            panelDragging = false
            return true
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && dragging) {
            dragging = false
            return true
        }
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val id = selectedId
        if (id != null && keyCode in setOf(
                GLFW.GLFW_KEY_LEFT,
                GLFW.GLFW_KEY_RIGHT,
                GLFW.GLFW_KEY_UP,
                GLFW.GLFW_KEY_DOWN
            )) {
            val point = draft.getValue(id)
            val step = if ((modifiers and GLFW.GLFW_MOD_SHIFT) != 0) 0.02 else 0.005
            val x = when (keyCode) {
                GLFW.GLFW_KEY_LEFT -> point.x - step
                GLFW.GLFW_KEY_RIGHT -> point.x + step
                else -> point.x
            }
            val y = when (keyCode) {
                GLFW.GLFW_KEY_UP -> point.y - step
                GLFW.GLFW_KEY_DOWN -> point.y + step
                else -> point.y
            }
            draft[id] = HudPlacement(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0))
            updateSelectionLabel()
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun isPauseScreen(): Boolean = false

    private fun isPanelHeader(mouseX: Double, mouseY: Double): Boolean =
        mouseX >= panelX && mouseX <= panelX + 205 &&
            mouseY >= panelY && mouseY <= panelY + 24

    private fun updateDraftPoint(id: String, pixelX: Double, pixelY: Double) {
        val x = (pixelX / width.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val y = (pixelY / height.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        draft[id] = HudPlacement(x, y)
        updateSelectionLabel()
    }

    private fun updateSelectionLabel() {
        val id = selectedId
        if (id == null) {
            selectedLabel?.text(Component.literal("Seleccionado: ninguno"))
            return
        }

        val point = draft[id] ?: return
        selectedLabel?.text(
            Component.literal(
                "Seleccionado: ${shortName(id)}\nX ${(point.x * 100).roundToInt()}% · Y ${(point.y * 100).roundToInt()}%"
            )
        )
    }

    private fun shortName(id: String): String = when (id) {
        HudLayoutModel.WAITING -> "Waiting"
        HudLayoutModel.TIMER -> "Timer"
        HudLayoutModel.MISSION -> "Mission Title"
        HudLayoutModel.MISSION_NOTICE -> "Mission Notice"
        HudLayoutModel.PVP -> "PvP"
        HudLayoutModel.WINDOW -> "Window Status"
        else -> id
    }

    private data class PreviewRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(x: Double, y: Double): Boolean = x >= left && x <= right && y >= top && y <= bottom
    }

    companion object {
        private var panelX: Int = 8
        private var panelY: Int = 8
    }
}

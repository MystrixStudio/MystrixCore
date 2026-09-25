package com.mystrixcore.client.hud

import com.mystrixcore.client.api.ClientCoreState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object MissionNoticeRenderer {
    private const val PANEL_ALPHA = 118
    private const val PADDING = 9
    private const val ICON_SIZE = 24
    private const val GAP = 7

    @JvmStatic
    fun isVisible(): Boolean =
        ClientCoreState.missionNoticeEnabled &&
            ClientCoreState.missionNoticeVisible &&
            ClientCoreState.missionNoticeLocalVisible &&
            (ClientCoreState.missionNoticeTitle.isNotBlank() ||
                ClientCoreState.missionNoticeDescription.isNotBlank())

    @JvmStatic
    fun render(graphics: GuiGraphics, client: Minecraft, centerX: Int, requestedY: Int) {
        val title = ClientCoreState.missionNoticeTitle
        val description = ClientCoreState.missionNoticeDescription
        val rgb = ClientCoreState.missionNoticeColor and 0xFFFFFF
        val icon = ClientCoreState.missionNoticeIcon
        val animated = ClientCoreState.missionNoticeAnimated

        renderCard(
            graphics = graphics,
            client = client,
            centerX = centerX,
            requestedY = requestedY,
            title = title,
            description = description,
            rgb = rgb,
            icon = icon,
            animated = animated,
            startedAtMs = ClientCoreState.missionNoticeStartedAtMs,
            hint = Component.translatable("hud.mystrixcore.mission_toggle_hint").string
        )
    }

    @JvmStatic
    fun renderPreview(graphics: GuiGraphics, client: Minecraft, centerX: Int, requestedY: Int) {
        val title = ClientCoreState.missionNoticeTitle.ifBlank { "Notificación:" }
        val description = ClientCoreState.missionNoticeDescription.ifBlank {
            "¡Sigan a Eón y diríjanse al Punto de Reunión!"
        }
        val color = if (ClientCoreState.missionNoticeTitle.isBlank()) 0x21E35F
            else ClientCoreState.missionNoticeColor
        renderCard(
            graphics,
            client,
            centerX,
            requestedY,
            title,
            description,
            color,
            ClientCoreState.missionNoticeIcon,
            false,
            0L,
            "[O] Ocultar/mostrar aviso"
        )
    }

    private fun renderCard(
        graphics: GuiGraphics,
        client: Minecraft,
        centerX: Int,
        requestedY: Int,
        title: String,
        description: String,
        rgb: Int,
        icon: String,
        animated: Boolean,
        startedAtMs: Long,
        hint: String
    ) {
        val font = client.font
        val screenW = graphics.guiWidth()
        val screenH = graphics.guiHeight()
        val maxCardW = min(310, (screenW - 16).coerceAtLeast(120))
        val textLimit = (maxCardW - PADDING * 2 - if (icon.isBlank()) 0 else ICON_SIZE + GAP)
            .coerceAtLeast(90)

        val descriptionLines = font.split(Component.literal(description), textLimit)
        val titleWidth = font.width(title)
        val descWidth = descriptionLines.maxOfOrNull { font.width(it) } ?: 0
        val hintWidth = font.width(hint)
        val textWidth = max(titleWidth, max(descWidth, hintWidth))
        val iconExtra = if (icon.isBlank()) 0 else ICON_SIZE + GAP
        val cardW = (PADDING * 2 + iconExtra + textWidth)
            .coerceAtLeast(150)
            .coerceAtMost(maxCardW)

        val bodyLines = max(1, descriptionLines.size)
        val cardH = PADDING + 11 + 5 + bodyLines * 10 + 9 + 10 + PADDING
        var left = (centerX - cardW / 2).coerceIn(4, (screenW - cardW - 4).coerceAtLeast(4))
        var top = requestedY.coerceIn(4, (screenH - cardH - 4).coerceAtLeast(4))

        val now = System.currentTimeMillis()
        var alpha = 255
        if (animated && startedAtMs > 0L) {
            val raw = ((now - startedAtMs).coerceAtLeast(0L) / 520f).coerceIn(0f, 1f)
            val eased = VeilMissionAnimation.easeOutCubic(raw)
            left += (-26f * (1f - eased)).roundToInt()
            alpha = (255f * eased).roundToInt().coerceIn(0, 255)
        }

        val panelAlpha = (PANEL_ALPHA * (alpha / 255f)).roundToInt().coerceIn(0, 255)
        graphics.fill(left, top, left + cardW, top + cardH, (panelAlpha shl 24))

        // Animated accent strip and title glow
        val pulse = if (animated) ((sin(now / 240.0) + 1.0) * 0.5).toFloat() else 0.35f
        val accentAlpha = (alpha * (0.72f + pulse * 0.28f)).roundToInt().coerceIn(0, 255)
        val accent = argb(accentAlpha, rgb)
        graphics.fill(left, top, left + 2, top + cardH, accent)

        var textX = left + PADDING
        val iconId = ResourceLocation.tryParse(icon)
        if (iconId != null && client.resourceManager.getResource(iconId).isPresent) {
            val iconY = top + PADDING
            graphics.blit(iconId, textX, iconY, 0f, 0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE)
            textX += ICON_SIZE + GAP
        }

        val titleY = top + PADDING
        val glowAlpha = (alpha * (0.12f + pulse * 0.16f)).roundToInt().coerceIn(0, 255)
        val glowColor = argb(glowAlpha, rgb)
        graphics.drawString(font, Component.literal(title), textX - 1, titleY, glowColor, false)
        graphics.drawString(font, Component.literal(title), textX + 1, titleY, glowColor, false)
        graphics.drawString(font, Component.literal(title), textX, titleY - 1, glowColor, false)
        graphics.drawString(font, Component.literal(title), textX, titleY + 1, glowColor, false)
        graphics.drawString(font, Component.literal(title), textX, titleY, argb(alpha, rgb), true)

        var y = titleY + 16
        val descriptionColor = argb((alpha * 0.96f).roundToInt(), rgb)
        if (descriptionLines.isEmpty()) {
            y += 10
        } else {
            descriptionLines.forEach { line ->
                graphics.drawString(font, line, textX, y, descriptionColor, true)
                y += 10
            }
        }

        y += 7
        graphics.drawString(
            font,
            Component.literal(hint),
            textX,
            y,
            argb((alpha * 0.68f).roundToInt(), 0xFFFFFF),
            true
        )
    }

    private fun argb(alpha: Int, rgb: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF)
}

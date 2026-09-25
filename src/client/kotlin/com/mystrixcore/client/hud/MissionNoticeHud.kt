package com.mystrixcore.client.hud

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.hud.HudLayoutModel
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import kotlin.math.max
import kotlin.math.roundToInt

object MissionNoticeHud : HudElement {
    override val id: String = HudLayoutModel.MISSION_NOTICE
    override val priority: Int = 25

    private const val PAD_X = 12
    private const val PAD_TOP = 10
    private const val PAD_BOTTOM = 10
    private const val ICON_SIZE = 14
    private const val ICON_GAP = 5
    private const val TITLE_TO_BODY = 7
    private const val BODY_LINE_H = 11
    private const val HINT_GAP = 14

    override fun shouldRender(client: Minecraft): Boolean =
        ClientCoreState.missionNoticeEnabled &&
            !ClientCoreState.missionNoticeLocalHidden &&
            (ClientCoreState.missionNoticeTitle.isNotBlank() || ClientCoreState.missionNoticeDescription.isNotBlank())

    override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
        val font = client.font
        val now = System.currentTimeMillis()
        val ageMs = (now - ClientCoreState.missionNoticeUpdatedAtMs).coerceAtLeast(0L)
        val entry = easeOutCubic((ageMs / 420.0).coerceIn(0.0, 1.0)).toFloat()
        val descriptionEntry = easeOutCubic(((ageMs - 90L) / 480.0).coerceIn(0.0, 1.0)).toFloat()

        val baseColor = ClientCoreState.missionNoticeColorRgb and 0xFFFFFF
        val titleColorRgb = shade(baseColor, 0.72f)
        val title = ClientCoreState.missionNoticeTitle
        val description = ClientCoreState.missionNoticeDescription

        val maxTextWidth = (graphics.guiWidth() * 0.30).roundToInt().coerceIn(150, 280)
        val descriptionLines = wrap(font, description, maxTextWidth)
        val icon = resolveIcon(client)

        val titleText = title
        val iconSpace = if (icon != null) ICON_SIZE + ICON_GAP else 0
        // +1 px accounts for the fake-bold second pass
        val titleWidth = iconSpace + font.width(titleText) + 1
        val descriptionWidth = descriptionLines.maxOfOrNull { font.width(it) } ?: 0

        // Deliberately fixed Spanish wording to match the event UI design.
        val hintText = "[Presiona O] para ocultar aviso"
        val hintWidth = font.width(hintText)

        val contentWidth = max(max(titleWidth, descriptionWidth), hintWidth)
            .coerceAtLeast(110)
            .coerceAtMost(maxTextWidth)
        val panelWidth = (contentWidth + PAD_X * 2)
            .coerceAtMost(graphics.guiWidth() - 8)
            .coerceAtLeast(140)

        val bodyHeight = max(1, descriptionLines.size) * BODY_LINE_H
        val panelHeight = PAD_TOP + 9 + TITLE_TO_BODY + bodyHeight + HINT_GAP + 9 + PAD_BOTTOM

        val anchorX = ClientHudLayout.pixelX(id, graphics.guiWidth())
        val anchorY = ClientHudLayout.pixelY(id, graphics.guiHeight())
        val slide = ((1f - entry) * -28f).roundToInt()

        var left = anchorX - panelWidth / 2 + slide
        var top = anchorY
        left = left.coerceIn(4, (graphics.guiWidth() - panelWidth - 4).coerceAtLeast(4))
        top = top.coerceIn(4, (graphics.guiHeight() - panelHeight - 4).coerceAtLeast(4))

        val panelAlpha = (150f * entry).roundToInt().coerceIn(0, 150)
        graphics.fill(left, top, left + panelWidth, top + panelHeight, argb(panelAlpha, 0x000000))

        val contentLeft = left + PAD_X
        val titleY = top + PAD_TOP

        var titleX = contentLeft
        if (icon != null) {
            graphics.blit(
                icon,
                titleX,
                titleY - 3,
                0f,
                0f,
                ICON_SIZE,
                ICON_SIZE,
                ICON_SIZE,
                ICON_SIZE
            )
            titleX += ICON_SIZE + ICON_GAP
        }

        val titleAlpha = (255f * entry).roundToInt().coerceIn(0, 255)
        val descAlpha = (255f * descriptionEntry).roundToInt().coerceIn(0, 255)

        val boldTitle = Component.literal(titleText)
        val boldColor = argb(titleAlpha, titleColorRgb)

        // Soft text-only aura. No quad/bar/background is drawn behind the title.
        val glowColor = argb((42f * entry).roundToInt().coerceIn(0, 42), titleColorRgb)
        graphics.drawString(font, boldTitle, titleX - 1, titleY, glowColor, false)
        graphics.drawString(font, boldTitle, titleX + 2, titleY, glowColor, false)
        graphics.drawString(font, boldTitle, titleX, titleY - 1, glowColor, false)
        graphics.drawString(font, boldTitle, titleX, titleY + 1, glowColor, false)

        // Vanilla font, fake-bold: second pass shifted 1 px to the right.
        graphics.drawString(
            font,
            boldTitle,
            titleX,
            titleY,
            boldColor,
            true
        )
        graphics.drawString(
            font,
            boldTitle,
            titleX + 1,
            titleY,
            boldColor,
            false
        )

        var y = titleY + 9 + TITLE_TO_BODY
        if (descriptionLines.isEmpty()) {
            y += BODY_LINE_H
        } else {
            descriptionLines.forEach { line ->
                graphics.drawString(
                    font,
                    Component.literal(line),
                    contentLeft,
                    y,
                    argb(descAlpha, baseColor),
                    true
                )
                y += BODY_LINE_H
            }
        }

        y += HINT_GAP
        graphics.drawString(
            font,
            Component.literal(hintText),
            contentLeft,
            y,
            argb((205f * descriptionEntry).roundToInt(), 0xD2D2D2),
            true
        )
    }

    private fun resolveIcon(client: Minecraft): ResourceLocation? {
        val raw = ClientCoreState.missionNoticeIcon
        if (
            raw.isBlank() ||
            raw.equals("none", ignoreCase = true) ||
            raw.equals("minecraft:none", ignoreCase = true) ||
            raw.equals("mystrixcore:none", ignoreCase = true)
        ) return null
        val id = ResourceLocation.tryParse(raw) ?: return null
        return if (client.resourceManager.getResource(id).isPresent) id else null
    }

    private fun wrap(font: Font, text: String, maxWidth: Int): List<String> {
        if (text.isBlank()) return emptyList()

        val output = ArrayList<String>()
        val safeWidth = maxWidth.coerceAtLeast(40)

        fun flushHardWrapped(token: String) {
            var remaining = token
            while (remaining.isNotEmpty()) {
                val part = font.plainSubstrByWidth(remaining, safeWidth)
                if (part.isEmpty()) {
                    // Defensive fallback for unusual glyph providers
                    output += remaining.take(1)
                    remaining = remaining.drop(1)
                } else {
                    output += part
                    remaining = remaining.substring(part.length)
                }
            }
        }

        text.replace("\r", "").split("\n").forEach { paragraph ->
            if (paragraph.isBlank()) {
                output += ""
                return@forEach
            }

            var line = ""

            paragraph.split(Regex("\\s+")).forEach { word ->
                if (word.isEmpty()) return@forEach

                // Even a single unbroken token is never allowed to exceed maxWidth
                if (font.width(word) > safeWidth) {
                    if (line.isNotEmpty()) {
                        output += line
                        line = ""
                    }
                    flushHardWrapped(word)
                    return@forEach
                }

                val candidate = if (line.isEmpty()) word else "$line $word"
                if (font.width(candidate) <= safeWidth) {
                    line = candidate
                } else {
                    if (line.isNotEmpty()) output += line
                    line = word
                }
            }

            if (line.isNotEmpty()) output += line
        }

        // Keep the notification safe on very small screens
        val maxLines = 10
        if (output.size <= maxLines) return output

        val clipped = output.take(maxLines).toMutableList()
        val last = clipped.lastOrNull().orEmpty()
        val ellipsis = "..."
        val room = (safeWidth - font.width(ellipsis)).coerceAtLeast(1)
        clipped[clipped.lastIndex] = font.plainSubstrByWidth(last, room) + ellipsis
        return clipped
    }

    private fun shade(rgb: Int, factor: Float): Int {
        val f = factor.coerceIn(0f, 1f)
        val r = (((rgb shr 16) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val g = (((rgb shr 8) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val b = ((rgb and 0xFF) * f).roundToInt().coerceIn(0, 255)
        return (r shl 16) or (g shl 8) or b
    }

    private fun argb(alpha: Int, rgb: Int): Int =
        ((alpha.coerceIn(0, 255) and 0xFF) shl 24) or (rgb and 0xFFFFFF)

    private fun easeOutCubic(value: Double): Double {
        val inv = 1.0 - value
        return 1.0 - inv * inv * inv
    }
}

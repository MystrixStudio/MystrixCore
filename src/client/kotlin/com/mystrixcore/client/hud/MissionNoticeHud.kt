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
    private const val TARGET_PANEL_W = 272
    private const val MIN_PANEL_W = 170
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

        // Reference-style card: width is stable and content grows vertically.
        val panelWidth = TARGET_PANEL_W
            .coerceAtMost((graphics.guiWidth() - 8).coerceAtLeast(MIN_PANEL_W))
            .coerceAtLeast(MIN_PANEL_W)
        val innerWidth = (panelWidth - PAD_X * 2).coerceAtLeast(80)

        val icon = resolveIcon(client)
        val iconSpace = if (icon != null) ICON_SIZE + ICON_GAP else 0
        val titleAvailableWidth = (innerWidth - iconSpace - 1).coerceAtLeast(40)
        val titleText = fitSingleLine(font, title, titleAvailableWidth)

        val fixedChromeHeight = PAD_TOP + 9 + TITLE_TO_BODY + HINT_GAP + 9 + PAD_BOTTOM
        val maxDescriptionLines = ((graphics.guiHeight() - fixedChromeHeight - 16) / BODY_LINE_H)
            .coerceIn(2, 12)
        val descriptionLines = wrap(font, description, innerWidth, maxDescriptionLines)

        // Deliberately fixed Spanish wording to match the event UI design.
        val hintText = "[Presiona O] para ocultar aviso"

        val bodyHeight = max(1, descriptionLines.size) * BODY_LINE_H
        val panelHeight = fixedChromeHeight + bodyHeight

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

    private fun fitSingleLine(font: Font, text: String, maxWidth: Int): String {
        if (font.width(text) <= maxWidth) return text
        val ellipsis = "..."
        val room = (maxWidth - font.width(ellipsis)).coerceAtLeast(1)
        return font.plainSubstrByWidth(text, room) + ellipsis
    }

    private fun wrap(font: Font, text: String, maxWidth: Int, maxLines: Int): List<String> {
        if (text.isBlank()) return emptyList()

        val output = ArrayList<String>()
        val safeWidth = maxWidth.coerceAtLeast(40)

        fun appendHardWrapped(token: String) {
            var remaining = token
            while (remaining.isNotEmpty() && output.size < maxLines) {
                val part = font.plainSubstrByWidth(remaining, safeWidth)
                if (part.isEmpty()) {
                    output += remaining.take(1)
                    remaining = remaining.drop(1)
                } else {
                    output += part
                    remaining = remaining.substring(part.length)
                }
            }
        }

        loop@ for (paragraph in text.replace("\r", "").split("\n")) {
            if (output.size >= maxLines) break

            if (paragraph.isBlank()) {
                output += ""
                continue
            }

            var line = ""
            for (word in paragraph.split(Regex("\\s+"))) {
                if (word.isEmpty()) continue
                if (output.size >= maxLines) break@loop

                if (font.width(word) > safeWidth) {
                    if (line.isNotEmpty()) {
                        output += line
                        line = ""
                        if (output.size >= maxLines) break@loop
                    }
                    appendHardWrapped(word)
                    continue
                }

                val candidate = if (line.isEmpty()) word else "$line $word"
                if (font.width(candidate) <= safeWidth) {
                    line = candidate
                } else {
                    if (line.isNotEmpty()) output += line
                    if (output.size >= maxLines) break@loop
                    line = word
                }
            }

            if (line.isNotEmpty() && output.size < maxLines) {
                output += line
            }
        }

        // If text was clipped by the screen-safe line limit, show an ellipsis.
        if (output.size >= maxLines) {
            val lastIndex = output.lastIndex
            if (lastIndex >= 0) {
                val ellipsis = "..."
                val room = (safeWidth - font.width(ellipsis)).coerceAtLeast(1)
                val last = output[lastIndex]
                output[lastIndex] = font.plainSubstrByWidth(last, room) + ellipsis
            }
        }

        return output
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

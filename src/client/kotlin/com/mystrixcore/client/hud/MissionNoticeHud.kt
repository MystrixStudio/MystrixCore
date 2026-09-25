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

    override fun shouldRender(client: Minecraft): Boolean =
        ClientCoreState.missionNoticeEnabled &&
            !ClientCoreState.missionNoticeLocalHidden &&
            (ClientCoreState.missionNoticeTitle.isNotBlank() || ClientCoreState.missionNoticeDescription.isNotBlank())

    override fun render(graphics: GuiGraphics, tickCounter: DeltaTracker, client: Minecraft) {
        val font = client.font
        val now = System.currentTimeMillis()
        val ageMs = (now - ClientCoreState.missionNoticeUpdatedAtMs).coerceAtLeast(0L)
        val entry = easeOutCubic((ageMs / 480.0).coerceIn(0.0, 1.0)).toFloat()
        val descriptionEntry = easeOutCubic(((ageMs - 110L) / 520.0).coerceIn(0.0, 1.0)).toFloat()

        val baseColor = ClientCoreState.missionNoticeColorRgb and 0xFFFFFF
        val title = ClientCoreState.missionNoticeTitle
        val description = ClientCoreState.missionNoticeDescription

        val maxTextWidth = (graphics.guiWidth() * 0.34).roundToInt().coerceIn(120, 300)
        val descriptionLines = wrap(font, description, maxTextWidth)
        val icon = resolveIcon(client)

        val titleWidth = font.width(title)
        val iconSpace = if (icon != null) 22 else 0
        val descriptionWidth = descriptionLines.maxOfOrNull { font.width(it) } ?: 0
        val hint = Component.translatable("hud.mystrixcore.mission_notice_hide_hint")
        val blockWidth = max(max(titleWidth + iconSpace, descriptionWidth), font.width(hint)).coerceAtLeast(80)

        val anchorX = ClientHudLayout.pixelX(id, graphics.guiWidth())
        val anchorY = ClientHudLayout.pixelY(id, graphics.guiHeight())
        val slide = ((1f - entry) * -34f).roundToInt()

        var left = anchorX - blockWidth / 2 + slide
        val top = anchorY.coerceIn(4, (graphics.guiHeight() - 40).coerceAtLeast(4))
        left = left.coerceIn(4, (graphics.guiWidth() - blockWidth - 4).coerceAtLeast(4))

        val titleAlpha = (255f * entry).roundToInt().coerceIn(0, 255)
        val descAlpha = (255f * descriptionEntry).roundToInt().coerceIn(0, 255)
        val titleColor = argb(titleAlpha, baseColor)
        val descriptionColor = argb(descAlpha, baseColor)

        val glowWidth = (blockWidth * entry).roundToInt().coerceAtLeast(1)
        if (!MissionVeilEffect.renderGlow(graphics, left, top + 11, glowWidth, baseColor, 0.70f * entry)) {
            graphics.fill(left, top + 11, left + glowWidth, top + 12, argb((120f * entry).roundToInt(), baseColor))
        }

        var titleX = left
        if (icon != null) {
            val iconY = top - 4
            graphics.blit(icon, left, iconY, 0f, 0f, 18, 18, 18, 18)
            titleX += 22
        }

        graphics.drawString(font, Component.literal(title), titleX, top, titleColor, true)

        var y = top + 17
        descriptionLines.forEach { line ->
            graphics.drawString(font, Component.literal(line), left, y, descriptionColor, true)
            y += 11
        }

        if (descriptionLines.isNotEmpty()) y += 7
        graphics.drawString(font, hint, left, y, argb((185f * descriptionEntry).roundToInt(), 0xD8D8D8), true)
    }

    private fun resolveIcon(client: Minecraft): ResourceLocation? {
        val raw = ClientCoreState.missionNoticeIcon
        if (raw.isBlank()) return null
        val id = ResourceLocation.tryParse(raw) ?: return null
        return if (client.resourceManager.getResource(id).isPresent) id else null
    }

    private fun wrap(font: Font, text: String, maxWidth: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val output = ArrayList<String>()
        text.replace("\r", "").split("\n").forEach { paragraph ->
            if (paragraph.isBlank()) {
                output += ""
                return@forEach
            }
            var line = ""
            paragraph.split(Regex("\\s+")).forEach { word ->
                val candidate = if (line.isEmpty()) word else "$line $word"
                if (font.width(candidate) <= maxWidth) {
                    line = candidate
                } else {
                    if (line.isNotEmpty()) output += line
                    line = word
                }
            }
            if (line.isNotEmpty()) output += line
        }
        return output.take(8)
    }

    private fun argb(alpha: Int, rgb: Int): Int =
        ((alpha.coerceIn(0, 255) and 0xFF) shl 24) or (rgb and 0xFFFFFF)

    private fun easeOutCubic(value: Double): Double {
        val inv = 1.0 - value
        return 1.0 - inv * inv * inv
    }
}

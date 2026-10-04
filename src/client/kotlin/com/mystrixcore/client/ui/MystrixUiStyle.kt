package com.mystrixcore.client.ui

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/** Shared vanilla-only drawing helpers for gameplay HUDs. */
object MystrixUiStyle {
    const val BG: Int = 0xE5121318.toInt()
    const val PANEL: Int = 0xE91C1D24.toInt()
    const val HEADER: Int = 0xEE24252E.toInt()
    const val BORDER: Int = 0xFF3A3B46.toInt()
    const val ACCENT: Int = 0xFFB66CFF.toInt()
    const val ACCENT_SOFT: Int = 0xFF8D58C7.toInt()
    const val TEXT: Int = 0xFFF2F2F4.toInt()
    const val MUTED: Int = 0xFF989AA5.toInt()
    const val SUCCESS: Int = 0xFF72D680.toInt()
    const val WARNING: Int = 0xFFFFC857.toInt()
    const val ERROR: Int = 0xFFFF6B72.toInt()

    @JvmStatic
    fun panel(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, headerHeight: Int = 0) {
        if (w <= 0 || h <= 0) return
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER)
        g.fill(x, y, x + w, y + h, PANEL)
        if (headerHeight > 0) {
            g.fill(x, y, x + w, y + headerHeight, HEADER)
            g.fill(x, y + headerHeight - 1, x + w, y + headerHeight, ACCENT)
        }
    }

    @JvmStatic
    fun panelAlpha(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, alpha: Float, accent: Int = ACCENT) {
        if (w <= 0 || h <= 0) return
        val a = alpha.coerceIn(0f, 1f)
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, withAlpha(BORDER, a))
        g.fill(x, y, x + w, y + h, withAlpha(PANEL, a))
        g.fill(x, y, x + w, y + 2, withAlpha(accent, a))
    }

    @JvmStatic
    fun section(g: GuiGraphics, font: Font, title: String, x: Int, y: Int, w: Int) {
        g.fill(x, y, x + w, y + 18, 0xC52A2B34.toInt())
        g.fill(x, y, x + 2, y + 18, ACCENT)
        g.drawString(font, Component.literal(title), x + 8, y + 5, TEXT, false)
    }

    @JvmStatic
    fun badge(g: GuiGraphics, font: Font, text: String, x: Int, y: Int, color: Int): Int {
        val w = font.width(text) + 10
        g.fill(x, y, x + w, y + 16, 0xCC24252D.toInt())
        g.fill(x, y, x + 2, y + 16, color)
        g.drawString(font, Component.literal(text), x + 6, y + 4, color, false)
        return w
    }

    @JvmStatic
    fun progress(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int, progress: Double, color: Int = ACCENT) {
        if (w <= 0 || h <= 0) return
        val clamped = progress.coerceIn(0.0, 1.0)
        g.fill(x, y, x + w, y + h, 0x802A2B34.toInt())
        if (clamped > 0.0) {
            g.fill(x, y, x + (w * clamped).roundToInt().coerceIn(0, w), y + h, color)
        }
    }

    @JvmStatic
    fun withAlpha(color: Int, alpha: Float): Int {
        val sourceAlpha = (color ushr 24) and 0xFF
        val outAlpha = (sourceAlpha * alpha.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (outAlpha shl 24) or (color and 0x00FFFFFF)
    }

    @JvmStatic
    fun ellipsize(font: Font, text: String, maxWidth: Int): String {
        if (text.isBlank() || maxWidth <= 0) return ""
        if (font.width(text) <= maxWidth) return text
        val suffix = "…"
        val available = (maxWidth - font.width(suffix)).coerceAtLeast(0)
        return font.plainSubstrByWidth(text, available).trimEnd() + suffix
    }

    /** Supports the legacy '&' formatting strings used by the old Eufonia HUD protocol. */
    @JvmStatic
    fun legacyText(text: String): Component {
        if ('&' !in text) return Component.literal(text)
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '&' && i + 1 < text.length) {
                val code = text[i + 1].lowercaseChar()
                if (code in "0123456789abcdefklmnor") {
                    out.append('§').append(code)
                    i += 2
                    continue
                }
            }
            out.append(c)
            i++
        }
        return Component.literal(out.toString())
    }
}

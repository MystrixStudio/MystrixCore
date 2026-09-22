package com.mystrixcore.client.ui

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component

/** Lightweight vanilla-only UI primitives shared by MystrixCore client screens and HUDs. */
object MystrixUiStyle {
    const val BG: Int = 0xE5121318.toInt()
    const val PANEL: Int = 0xE91C1D24.toInt()
    const val HEADER: Int = 0xEE24252E.toInt()
    const val BORDER: Int = 0xFF3A3B46.toInt()
    const val ACCENT: Int = 0xFFB66CFF.toInt()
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
    fun compact(value: String?, max: Int): String {
        if (value == null) return ""
        val clean = value.replace('\n', ' ').replace('\r', ' ')
        return if (clean.length <= max) clean else clean.substring(0, (max - 1).coerceAtLeast(0)) + "…"
    }
}

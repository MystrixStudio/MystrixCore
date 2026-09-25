package com.mystrixcore.client.hud

import com.mystrixcore.hud.HudLayoutModel
import com.mystrixcore.hud.HudPlacement
import java.util.LinkedHashMap
import kotlin.math.roundToInt

object ClientHudLayout {
    @Volatile
    private var placements: Map<String, HudPlacement> = HudLayoutModel.defaults()

    @JvmStatic
    fun applyJson(json: String) {
        placements = HudLayoutModel.parse(json)
    }

    @JvmStatic
    fun reset() {
        placements = HudLayoutModel.defaults()
    }

    @JvmStatic
    fun point(id: String): HudPlacement =
        placements[id] ?: HudLayoutModel.defaults().getValue(id)

    @JvmStatic
    fun snapshot(): LinkedHashMap<String, HudPlacement> = LinkedHashMap(placements)

    @JvmStatic
    fun pixelX(id: String, width: Int): Int =
        (point(id).x * width.coerceAtLeast(1)).roundToInt()

    @JvmStatic
    fun pixelY(id: String, height: Int): Int =
        (point(id).y * height.coerceAtLeast(1)).roundToInt()
}

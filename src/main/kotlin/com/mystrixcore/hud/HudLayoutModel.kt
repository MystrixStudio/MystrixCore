package com.mystrixcore.hud

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.LinkedHashMap

data class HudPlacement(val x: Double, val y: Double)

object HudLayoutModel {
    const val WAITING = "mystrixcore:waiting"
    const val TIMER = "mystrixcore:timer"
    const val MISSION = "mystrixcore:mission_title"
    const val MISSION_NOTICE = "mystrixcore:mission_notice"
    const val PVP = "mystrixcore:pvp"
    const val WINDOW = "mystrixcore:window_status"

    @JvmField
    val IDS: List<String> = listOf(WAITING, TIMER, MISSION, MISSION_NOTICE, PVP, WINDOW)

    private val defaults = linkedMapOf(
        WAITING to HudPlacement(0.50, 0.03),
        TIMER to HudPlacement(0.50, 0.14),
        MISSION to HudPlacement(0.50, 0.33),
        MISSION_NOTICE to HudPlacement(0.17, 0.07),
        PVP to HudPlacement(0.90, 0.08),
        WINDOW to HudPlacement(0.88, 0.03)
    )

    @JvmStatic
    fun defaults(): LinkedHashMap<String, HudPlacement> = LinkedHashMap(defaults)

    @JvmStatic
    fun parse(json: String): LinkedHashMap<String, HudPlacement> {
        val result = defaults()
        val root = JsonParser.parseString(json).asJsonObject
        val elements = root.getAsJsonObject("elements") ?: root

        IDS.forEach { id ->
            val point = elements.getAsJsonObject(id) ?: return@forEach
            val x = point.get("x")?.asDouble ?: return@forEach
            val y = point.get("y")?.asDouble ?: return@forEach
            if (!x.isFinite() || !y.isFinite()) return@forEach
            result[id] = HudPlacement(x.coerceIn(0.0, 1.0), y.coerceIn(0.0, 1.0))
        }
        return result
    }

    @JvmStatic
    fun toJson(layout: Map<String, HudPlacement>): String {
        val elements = JsonObject()
        IDS.forEach { id ->
            val fallback = defaults.getValue(id)
            val point = layout[id] ?: fallback
            elements.add(id, JsonObject().apply {
                addProperty("x", round4(point.x.coerceIn(0.0, 1.0)))
                addProperty("y", round4(point.y.coerceIn(0.0, 1.0)))
            })
        }
        return JsonObject().apply {
            addProperty("version", 1)
            add("elements", elements)
        }.toString()
    }

    private fun round4(value: Double): Double = kotlin.math.round(value * 10_000.0) / 10_000.0
}

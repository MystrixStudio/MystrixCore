package com.mystrixcore.client.hud

import com.mystrixcore.MystrixCore
import net.fabricmc.loader.api.FabricLoader
import kotlin.math.pow

/**
 * Uses Veil's Easing API when Veil 4.5+ is installed, without linking the dedicated-server artifact
 * against client rendering classes. The generated client descriptor requires Veil 4.5.0+.
 */
object VeilMissionAnimation {
    private data class Bridge(val instance: Any, val easeMethod: java.lang.reflect.Method)

    private val bridge: Bridge? by lazy {
        if (!FabricLoader.getInstance().isModLoaded("veil")) return@lazy null

        runCatching {
            val easingClass = Class.forName("foundry.veil.api.client.util.Easing")
            val instance = easingClass.enumConstants
                .first { (it as Enum<*>).name == "EASE_OUT_CUBIC" }
            val method = easingClass.getMethod("ease", java.lang.Float.TYPE)
            MystrixCore.LOGGER.info("Mission HUD animation: Veil easing bridge enabled")
            Bridge(instance, method)
        }.onFailure {
            MystrixCore.LOGGER.warn("Veil detected but Mission HUD easing bridge failed; using fallback", it)
        }.getOrNull()
    }

    @JvmStatic
    fun easeOutCubic(value: Float): Float {
        val x = value.coerceIn(0f, 1f)
        val b = bridge
        if (b != null) {
            val result = runCatching { b.easeMethod.invoke(b.instance, x) as Number }.getOrNull()
            if (result != null) return result.toFloat().coerceIn(0f, 1f)
        }
        return (1.0 - (1.0 - x).toDouble().pow(3.0)).toFloat()
    }
}

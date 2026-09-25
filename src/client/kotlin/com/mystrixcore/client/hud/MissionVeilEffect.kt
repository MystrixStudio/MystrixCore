package com.mystrixcore.client.hud

import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import com.mystrixcore.MystrixCore
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.resources.ResourceLocation
import java.lang.reflect.Method

/**
 * Veil 4.5.x bridge used by the Mission Notice title accent.
 *
 * The bridge is reflective so the dedicated-server artifact and Gradle compile classpath stay
 * independent from Veil classes. The generated client descriptor requires Veil >= 4.5.0.
 */
object MissionVeilEffect {
    private val SHADER = ResourceLocation.fromNamespaceAndPath("mystrixcore", "mission_notice_glow")

    @Volatile private var resolved = false
    @Volatile private var unavailable = false

    private var setShaderMethod: Method? = null
    private var unbindMethod: Method? = null
    private var bindMethod: Method? = null
    private var defaultsMethod: Method? = null

    @JvmStatic
    fun renderGlow(
        graphics: GuiGraphics,
        x: Int,
        y: Int,
        width: Int,
        colorRgb: Int,
        alpha: Float
    ): Boolean {
        if (width <= 0 || alpha <= 0f || unavailable) return false
        if (!FabricLoader.getInstance().isModLoaded("veil")) return false
        if (!resolveReflection()) return false

        return try {
            graphics.flush()

            val shader = setShaderMethod!!.invoke(null, SHADER) ?: return false
            bindMethod = bindMethod ?: shader.javaClass.getMethod("bind")
            defaultsMethod = defaultsMethod ?: shader.javaClass.getMethod(
                "setDefaultUniforms",
                VertexFormat.Mode::class.java
            )

            defaultsMethod!!.invoke(shader, VertexFormat.Mode.QUADS)
            bindMethod!!.invoke(shader)

            val r = ((colorRgb shr 16) and 0xFF) / 255f
            val g = ((colorRgb shr 8) and 0xFF) / 255f
            val b = (colorRgb and 0xFF) / 255f
            val a = alpha.coerceIn(0f, 1f)

            val matrix = graphics.pose().last().pose()
            val buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
            val left = x.toFloat()
            val right = (x + width).toFloat()
            val top = y.toFloat()
            val bottom = (y + 11).toFloat()

            buffer.addVertex(matrix, left, bottom, 0f).setColor(r, g, b, 0f)
            buffer.addVertex(matrix, right, bottom, 0f).setColor(r, g, b, 0f)
            buffer.addVertex(matrix, right, top, 0f).setColor(r, g, b, a)
            buffer.addVertex(matrix, left, top, 0f).setColor(r, g, b, a)
            BufferUploader.drawWithShader(buffer.buildOrThrow())

            unbindMethod!!.invoke(null)
            true
        } catch (error: Throwable) {
            unavailable = true
            MystrixCore.LOGGER.warn("Veil mission notice shader disabled after render failure: {}", error.toString())
            false
        }
    }

    private fun resolveReflection(): Boolean {
        if (resolved) return !unavailable
        synchronized(this) {
            if (resolved) return !unavailable
            resolved = true
            try {
                val renderSystem = Class.forName("foundry.veil.api.client.render.VeilRenderSystem")
                val shaderProgram = Class.forName("foundry.veil.api.client.render.shader.program.ShaderProgram")
                setShaderMethod = renderSystem.getMethod("setShader", ResourceLocation::class.java)
                unbindMethod = shaderProgram.getMethod("unbind")
            } catch (error: Throwable) {
                unavailable = true
                MystrixCore.LOGGER.warn("Veil 4.5.x API unavailable for Mission Notice shader: {}", error.toString())
            }
            return !unavailable
        }
    }
}

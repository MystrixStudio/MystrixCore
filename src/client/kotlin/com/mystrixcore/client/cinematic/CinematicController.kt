package com.mystrixcore.client.cinematic

import com.google.gson.Gson
import com.mystrixcore.MystrixCore
import com.mystrixcore.api.cinematic.CinematicEasing
import com.mystrixcore.api.cinematic.CinematicSequence

object CinematicController {
    data class CameraSample(
        val x: Double,
        val y: Double,
        val z: Double,
        val yaw: Float,
        val pitch: Float,
        val fov: Double
    )

    private const val FINAL_FRAME_GRACE_MS = 50L
    private val gson = Gson()
    @Volatile private var sequence: CinematicSequence? = null
    @Volatile private var startedAtMs: Long = 0L

    @JvmStatic
    fun start(json: String) {
        val parsed = gson.fromJson(json, CinematicSequence::class.java)
        validate(parsed)
        sequence = parsed
        startedAtMs = System.currentTimeMillis()
        MystrixCore.LOGGER.debug("Started cinematic with {} keyframes", parsed.keyframes.size)
    }

    @JvmStatic
    fun stop() {
        sequence = null
        startedAtMs = 0L
    }

    @JvmStatic
    fun isActive(): Boolean = sequence != null

    @JvmStatic
    fun sampleNow(): CameraSample? {
        val seq = sequence ?: return null
        val duration = seq.durationMs
        if (duration <= 0L) return null

        var elapsed = System.currentTimeMillis() - startedAtMs
        if (elapsed >= duration) {
            if (seq.loop) {
                elapsed %= duration
            } else {
                // Camera and FOV are sampled by two separate render hooks. Keep the
                // terminal keyframe alive for a tiny grace window so both hooks see
                // the same final state before the cinematic releases the camera.
                val last = seq.keyframes.last()
                if (elapsed <= duration + FINAL_FRAME_GRACE_MS) {
                    return CameraSample(last.x, last.y, last.z, last.yaw, last.pitch, last.fov)
                }
                stop()
                return null
            }
        }
        if (elapsed <= 0L) {
            val first = seq.keyframes.first()
            return CameraSample(first.x, first.y, first.z, first.yaw, first.pitch, first.fov)
        }

        val frames = seq.keyframes
        var low = 0
        var high = frames.lastIndex - 1
        var index = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (frames[mid + 1].timeMs <= elapsed) {
                low = mid + 1
            } else if (frames[mid].timeMs > elapsed) {
                high = mid - 1
            } else {
                index = mid
                break
            }
        }

        val a = frames[index]
        val b = frames[index + 1]
        val span = (b.timeMs - a.timeMs).coerceAtLeast(1L)
        val rawT = ((elapsed - a.timeMs).toDouble() / span.toDouble()).coerceIn(0.0, 1.0)
        val t = ease(rawT, b.easing)

        return CameraSample(
            lerp(a.x, b.x, t),
            lerp(a.y, b.y, t),
            lerp(a.z, b.z, t),
            lerpAngle(a.yaw, b.yaw, t),
            lerp(a.pitch.toDouble(), b.pitch.toDouble(), t).toFloat(),
            lerp(a.fov, b.fov, t)
        )
    }

    private fun validate(seq: CinematicSequence) {
        require(seq.keyframes.size in 2..256) { "Invalid cinematic keyframe count" }
        require(seq.keyframes.zipWithNext().all { (a, b) -> a.timeMs >= 0 && b.timeMs > a.timeMs }) { "Invalid cinematic timeline" }
        require(seq.durationMs in 1..600_000L) { "Invalid cinematic duration" }
        require(seq.keyframes.all { it.fov in 1.0..179.0 }) { "Invalid cinematic FOV" }
    }

    private fun ease(t: Double, easing: CinematicEasing): Double = when (easing) {
        CinematicEasing.LINEAR -> t
        CinematicEasing.EASE_IN -> t * t
        CinematicEasing.EASE_OUT -> 1.0 - (1.0 - t) * (1.0 - t)
        CinematicEasing.EASE_IN_OUT -> if (t < 0.5) 2.0 * t * t else 1.0 - (-2.0 * t + 2.0).let { it * it } / 2.0
        CinematicEasing.SMOOTHSTEP -> t * t * (3.0 - 2.0 * t)
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private fun lerpAngle(a: Float, b: Float, t: Double): Float {
        var delta = ((b - a + 540.0f) % 360.0f) - 180.0f
        if (delta < -180.0f) delta += 360.0f
        return (a + delta * t.toFloat())
    }
}

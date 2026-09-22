package com.mystrixcore.api.cinematic

enum class CinematicEasing {
    LINEAR,
    EASE_IN,
    EASE_OUT,
    EASE_IN_OUT,
    SMOOTHSTEP
}

data class CinematicKeyframe(
    val timeMs: Long,
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float,
    val pitch: Float,
    val fov: Double = 70.0,
    val easing: CinematicEasing = CinematicEasing.SMOOTHSTEP
)

data class CinematicSequence(
    val keyframes: List<CinematicKeyframe>,
    val loop: Boolean = false
) {
    init {
        require(keyframes.size >= 2) { "A cinematic requires at least 2 keyframes" }
        require(keyframes.size <= 256) { "A cinematic supports at most 256 keyframes" }
        require(keyframes.all { it.timeMs >= 0 }) { "Cinematic keyframe times cannot be negative" }
        require(keyframes.zipWithNext().all { (a, b) -> b.timeMs > a.timeMs }) { "Cinematic keyframe times must be strictly increasing" }
        require(keyframes.last().timeMs <= 600_000L) { "Cinematic duration cannot exceed 10 minutes" }
        require(keyframes.all { it.fov in 1.0..179.0 }) { "Cinematic FOV must be between 1 and 179" }
    }

    val durationMs: Long get() = keyframes.last().timeMs
}

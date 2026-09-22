package com.mystrixcore.client.camera

import com.mystrixcore.api.CorePerspective
import com.mystrixcore.client.api.ClientCoreState
import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft

object CameraLockController {
    private val bypass = ThreadLocal.withInitial { false }

    @JvmStatic
    fun isChangeAllowed(requested: CameraType): Boolean {
        if (bypass.get()) return true
        val locked = ClientCoreState.lockedPerspective ?: return true
        return requested == toCameraType(locked)
    }

    @JvmStatic
    fun apply(perspective: CorePerspective) {
        val cameraType = toCameraType(perspective) ?: return
        bypass.set(true)
        try {
            Minecraft.getInstance().options.setCameraType(cameraType)
        } finally {
            bypass.set(false)
        }
    }

    private fun toCameraType(perspective: CorePerspective): CameraType? = when (perspective) {
        CorePerspective.NONE -> null
        CorePerspective.FIRST_PERSON -> CameraType.FIRST_PERSON
        CorePerspective.THIRD_PERSON_BACK -> CameraType.THIRD_PERSON_BACK
        CorePerspective.THIRD_PERSON_FRONT -> CameraType.THIRD_PERSON_FRONT
    }
}

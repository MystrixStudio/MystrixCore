package com.mystrixcore.client.hud

import com.mystrixcore.MystrixCore
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback

object MystrixHud {
    data class EntrySnapshot(
        val id: String,
        val priority: Int,
        val enabled: Boolean,
        val failures: Int,
        val autoDisabled: Boolean
    )

    private data class Slot(
        val element: HudElement,
        val enabled: Boolean = true,
        val failures: Int = 0,
        val autoDisabled: Boolean = false
    )

    private val lock = Any()
    @Volatile private var initialized = false
    @Volatile private var slots: List<Slot> = emptyList()

    fun init() {
        synchronized(lock) {
            if (initialized) return
            initialized = true
        }

        HudRenderCallback.EVENT.register(HudRenderCallback { graphics, tickCounter ->
            val client = net.minecraft.client.Minecraft.getInstance()
            // Mystrix HUD is intentionally independent from vanilla F1/hideGui.
            if (client.screen is HudLayoutEditorScreen) return@HudRenderCallback

            // Immutable snapshot: no sorting/copying allocations in the render hot path.
            for (slot in slots) {
                if (!slot.enabled) continue
                try {
                    if (slot.element.shouldRender(client)) slot.element.render(graphics, tickCounter, client)
                } catch (t: Throwable) {
                    recordFailure(slot.element.id, t)
                }
            }
        })
    }

    @JvmStatic
    fun register(element: HudElement) {
        synchronized(lock) {
            val previous = slots.firstOrNull { it.element.id == element.id }
            val replacement = Slot(
                element = element,
                enabled = previous?.enabled ?: true,
                failures = previous?.failures ?: 0,
                autoDisabled = previous?.autoDisabled ?: false
            )
            slots = (slots.filterNot { it.element.id == element.id } + replacement)
                .sortedBy { it.element.priority }
        }
    }

    @JvmStatic
    fun unregister(id: String) {
        synchronized(lock) {
            slots = slots.filterNot { it.element.id == id }
        }
    }

    @JvmStatic
    fun setEnabled(id: String, enabled: Boolean): Boolean {
        synchronized(lock) {
            var changed = false
            slots = slots.map { slot ->
                if (slot.element.id != id) return@map slot
                changed = true
                slot.copy(
                    enabled = enabled,
                    failures = if (enabled) 0 else slot.failures,
                    autoDisabled = false
                )
            }
            return changed
        }
    }

    @JvmStatic
    fun isEnabled(id: String): Boolean = slots.firstOrNull { it.element.id == id }?.enabled == true

    @JvmStatic
    fun snapshot(): List<EntrySnapshot> = slots.map { slot ->
        EntrySnapshot(
            id = slot.element.id,
            priority = slot.element.priority,
            enabled = slot.enabled,
            failures = slot.failures,
            autoDisabled = slot.autoDisabled
        )
    }

    /** Clears automatic fault isolation after a disconnect or manual retry. Manual OFF toggles remain OFF. */
    @JvmStatic
    fun resetSessionFaults() {
        synchronized(lock) {
            slots = slots.map { slot ->
                if (slot.autoDisabled) slot.copy(enabled = true, failures = 0, autoDisabled = false)
                else slot.copy(failures = 0)
            }
        }
    }

    private fun recordFailure(id: String, throwable: Throwable) {
        var failures = 0
        var disabled = false
        synchronized(lock) {
            slots = slots.map { slot ->
                if (slot.element.id != id) return@map slot
                failures = slot.failures + 1
                disabled = failures >= 3
                slot.copy(
                    enabled = !disabled,
                    failures = failures,
                    autoDisabled = disabled
                )
            }
        }

        when {
            disabled -> MystrixCore.LOGGER.error(
                "HUD element '{}' failed {} times and was disabled for this client session",
                id, failures, throwable
            )
            failures == 1 -> MystrixCore.LOGGER.error("HUD element '{}' failed; two more failures will isolate it", id, throwable)
            else -> MystrixCore.LOGGER.warn("HUD element '{}' failed again ({}/3): {}", id, failures, throwable.toString())
        }
    }
}

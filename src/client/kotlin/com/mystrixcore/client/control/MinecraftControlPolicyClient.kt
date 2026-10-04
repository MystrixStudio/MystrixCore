package com.mystrixcore.client.control

import com.mystrixcore.client.api.ClientCoreState
import com.mystrixcore.control.MinecraftControlPolicy
import net.minecraft.client.KeyMapping
import org.lwjgl.glfw.GLFW

object MinecraftControlPolicyClient {
    @JvmStatic
    fun isBlocked(feature: String): Boolean =
        !ClientCoreState.minecraftPolicyBypass &&
            ClientCoreState.blockedMinecraftFeatures.contains(feature)

    @JvmStatic
    fun shouldBlockRawKey(key: Int, action: Int): Boolean {
        if (ClientCoreState.minecraftPolicyBypass) return false
        if (action != GLFW.GLFW_PRESS && action != GLFW.GLFW_REPEAT) return false

        return when (key) {
            GLFW.GLFW_KEY_F1 -> isBlocked(MinecraftControlPolicy.HIDE_GUI)
            GLFW.GLFW_KEY_F3 -> isBlocked(MinecraftControlPolicy.DEBUG)
            else -> false
        }
    }

    @JvmStatic
    fun isKeyMappingBlocked(mapping: KeyMapping): Boolean {
        if (ClientCoreState.minecraftPolicyBypass) return false
        val feature = featureFor(mapping.name) ?: return false
        return ClientCoreState.blockedMinecraftFeatures.contains(feature)
    }

    private fun featureFor(name: String): String? = when {
        name == "key.inventory" -> MinecraftControlPolicy.INVENTORY
        name == "key.drop" -> MinecraftControlPolicy.DROP
        name == "key.swapOffhand" -> MinecraftControlPolicy.SWAP_HANDS
        name == "key.attack" -> MinecraftControlPolicy.ATTACK
        name == "key.use" -> MinecraftControlPolicy.USE
        name == "key.pickItem" -> MinecraftControlPolicy.PICK_BLOCK
        name == "key.chat" -> MinecraftControlPolicy.CHAT
        name == "key.command" -> MinecraftControlPolicy.COMMAND
        name == "key.playerlist" -> MinecraftControlPolicy.PLAYER_LIST
        name == "key.socialInteractions" -> MinecraftControlPolicy.SOCIAL
        name == "key.advancements" -> MinecraftControlPolicy.ADVANCEMENTS
        name == "key.screenshot" -> MinecraftControlPolicy.SCREENSHOT
        name == "key.togglePerspective" -> MinecraftControlPolicy.PERSPECTIVE
        name == "key.fullscreen" -> MinecraftControlPolicy.FULLSCREEN
        name == "key.forward" || name == "key.left" || name == "key.back" || name == "key.right" ->
            MinecraftControlPolicy.MOVEMENT
        name == "key.jump" -> MinecraftControlPolicy.JUMP
        name == "key.sneak" -> MinecraftControlPolicy.SNEAK
        name == "key.sprint" -> MinecraftControlPolicy.SPRINT
        name.startsWith("key.hotbar.") -> MinecraftControlPolicy.HOTBAR
        else -> null
    }
}

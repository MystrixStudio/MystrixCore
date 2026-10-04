package com.mystrixcore.control

/**
 * Vanilla-client functions that MystrixCore may lock globally for non-operators.
 * Operators (permission level 2+) receive an automatic bypass from the server.
 */
object MinecraftControlPolicy {
    const val HIDE_GUI = "hide_gui"
    const val DEBUG = "debug"
    const val SCREENSHOT = "screenshot"
    const val PERSPECTIVE = "perspective"
    const val FULLSCREEN = "fullscreen"

    const val INVENTORY = "inventory"
    const val DROP = "drop"
    const val SWAP_HANDS = "swap_hands"
    const val ATTACK = "attack"
    const val USE = "use"
    const val PICK_BLOCK = "pick_block"
    const val CHAT = "chat"
    const val COMMAND = "command"
    const val PLAYER_LIST = "player_list"
    const val SOCIAL = "social"
    const val ADVANCEMENTS = "advancements"
    const val HOTBAR = "hotbar"

    const val MOVEMENT = "movement"
    const val JUMP = "jump"
    const val SNEAK = "sneak"
    const val SPRINT = "sprint"

    @JvmField
    val FEATURES: List<String> = listOf(
        HIDE_GUI,
        DEBUG,
        SCREENSHOT,
        PERSPECTIVE,
        FULLSCREEN,
        INVENTORY,
        DROP,
        SWAP_HANDS,
        ATTACK,
        USE,
        PICK_BLOCK,
        CHAT,
        COMMAND,
        PLAYER_LIST,
        SOCIAL,
        ADVANCEMENTS,
        HOTBAR,
        MOVEMENT,
        JUMP,
        SNEAK,
        SPRINT
    )

    @JvmStatic
    fun normalize(raw: String): String? {
        val value = raw.trim().lowercase().replace('-', '_')
        if (value == "all") return "all"
        return FEATURES.firstOrNull { it == value }
    }
}

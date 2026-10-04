package com.mystrixcore.client.api

import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.CoreStage
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object ClientCoreState {
    @Volatile var serverProtocol: Int = -1
    @Volatile var serverApiVersion: String = ""
    @Volatile var stage: CoreStage = CoreStage.OPEN
    @Volatile var waitingCurrent: Int = 0
    @Volatile var waitingMax: Int = 0
    @Volatile var waitingNames: List<String> = emptyList()
    @Volatile var missionTitle: String = ""
    @Volatile var missionTitleUntilMs: Long = 0L

    @Volatile var missionNoticeEnabled: Boolean = false
    @Volatile var missionNoticeTitle: String = ""
    @Volatile var missionNoticeDescription: String = ""
    @Volatile var missionNoticeColorRgb: Int = 0x00FF66
    @Volatile var missionNoticeIcon: String = ""
    @Volatile var missionNoticeUpdatedAtMs: Long = 0L
    @Volatile var missionNoticeLocalHidden: Boolean = false

    @Volatile var lockedPerspective: CorePerspective? = null

    @Volatile var minecraftPolicyBypass: Boolean = false
    val blockedMinecraftFeatures: MutableSet<String> = ConcurrentHashMap.newKeySet()

    val vanishedPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    val pvpBiomes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val syncedConfigs: MutableMap<String, String> = ConcurrentHashMap()

    @JvmStatic fun isVanished(uuid: UUID): Boolean = vanishedPlayers.contains(uuid)

    fun resetAll() {
        serverProtocol = -1
        serverApiVersion = ""
        stage = CoreStage.OPEN
        waitingCurrent = 0
        waitingMax = 0
        waitingNames = emptyList()
        missionTitle = ""
        missionTitleUntilMs = 0L
        missionNoticeEnabled = false
        missionNoticeTitle = ""
        missionNoticeDescription = ""
        missionNoticeColorRgb = 0x00FF66
        missionNoticeIcon = ""
        missionNoticeUpdatedAtMs = 0L
        missionNoticeLocalHidden = false
        lockedPerspective = null
        minecraftPolicyBypass = false
        blockedMinecraftFeatures.clear()
        vanishedPlayers.clear()
        pvpBiomes.clear()
        syncedConfigs.clear()
    }
}

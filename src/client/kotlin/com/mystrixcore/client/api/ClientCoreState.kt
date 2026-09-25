package com.mystrixcore.client.api

import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.CoreStage
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object ClientCoreState {
    @Volatile var serverProtocol: Int = -1
    @Volatile var serverApiVersion: String = ""

    @Volatile var stage: CoreStage = CoreStage.OPEN
    @Volatile var stageChangedAtMs: Long = 0L
    @Volatile var waitingCurrent: Int = 0
    @Volatile var waitingMax: Int = 0
    @Volatile var waitingNames: List<String> = emptyList()
    @Volatile var waitingVisible: Boolean = true
    @Volatile var waitingGroupPlayer: Boolean = true
    @Volatile var waitingPlayersLeft: Int = 0
    @Volatile var waitingUpdatedAtMs: Long = 0L

    // Legacy transient mission title
    @Volatile var missionTitle: String = ""
    @Volatile var missionTitleStartedAtMs: Long = 0L
    @Volatile var missionTitleUntilMs: Long = 0L

    // Persistent/dynamic mission notification controlled by the server
    @Volatile var missionNoticeEnabled: Boolean = true
    @Volatile var missionNoticeVisible: Boolean = false
    @Volatile var missionNoticeLocalVisible: Boolean = true
    @Volatile var missionNoticeAnimated: Boolean = true
    @Volatile var missionNoticeTitle: String = ""
    @Volatile var missionNoticeDescription: String = ""
    @Volatile var missionNoticeColor: Int = 0xFFFFFF
    @Volatile var missionNoticeIcon: String = ""
    @Volatile var missionNoticeStartedAtMs: Long = 0L
    @Volatile var missionNoticeRevision: Long = 0L

    @Volatile var windowStatusEnabled: Boolean = false
    @Volatile var lockedPerspective: CorePerspective? = null

    @Volatile var lastNetworkAction: String = ""
    @Volatile var lastNetworkPacketAtMs: Long = 0L
    @Volatile var networkPacketCount: Long = 0L
    @Volatile var lastNetworkError: String = ""

    val vanishedPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    val pvpBiomes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val syncedConfigs: MutableMap<String, String> = ConcurrentHashMap()

    @JvmStatic fun isVanished(uuid: UUID): Boolean = vanishedPlayers.contains(uuid)

    fun recordNetworkAction(action: String) {
        lastNetworkAction = action
        lastNetworkPacketAtMs = System.currentTimeMillis()
        networkPacketCount++
    }

    fun recordNetworkError(action: String, throwable: Throwable) {
        val type = throwable::class.simpleName ?: "Error"
        lastNetworkError = "$action · $type: ${throwable.message ?: "sin detalle"}"
    }

    fun resetAll() {
        serverProtocol = -1
        serverApiVersion = ""

        stage = CoreStage.OPEN
        stageChangedAtMs = 0L
        waitingCurrent = 0
        waitingMax = 0
        waitingNames = emptyList()
        waitingVisible = true
        waitingGroupPlayer = true
        waitingPlayersLeft = 0
        waitingUpdatedAtMs = 0L

        missionTitle = ""
        missionTitleStartedAtMs = 0L
        missionTitleUntilMs = 0L

        missionNoticeEnabled = true
        missionNoticeVisible = false
        missionNoticeLocalVisible = true
        missionNoticeAnimated = true
        missionNoticeTitle = ""
        missionNoticeDescription = ""
        missionNoticeColor = 0xFFFFFF
        missionNoticeIcon = ""
        missionNoticeStartedAtMs = 0L
        missionNoticeRevision = 0L

        windowStatusEnabled = false
        lockedPerspective = null

        lastNetworkAction = ""
        lastNetworkPacketAtMs = 0L
        networkPacketCount = 0L
        lastNetworkError = ""

        vanishedPlayers.clear()
        pvpBiomes.clear()
        syncedConfigs.clear()
    }
}

package com.mystrixcore.api

import com.google.gson.Gson
import com.mystrixcore.network.CoreNetworking
import com.mystrixcore.api.audit.AuditService
import com.mystrixcore.api.assets.RuntimeAssetService
import com.mystrixcore.api.config.CoreConfigService
import com.mystrixcore.api.diagnostic.DiagnosticService
import com.mystrixcore.api.event.MystrixEventBus
import com.mystrixcore.api.permission.MystrixPermissionService
import com.mystrixcore.api.service.MystrixServiceRegistry
import com.mystrixcore.api.module.MystrixModuleRegistry
import com.mystrixcore.api.i18n.LocalizationService
import com.mystrixcore.api.network.C2SHandlerOptions
import com.mystrixcore.api.network.ClientProtocolInfo
import com.mystrixcore.api.network.MystrixNetworkService
import com.mystrixcore.api.recovery.RecoveryJournalService
import com.mystrixcore.api.scheduler.SchedulerService
import com.mystrixcore.api.storage.StorageService
import com.mystrixcore.api.cinematic.CinematicSequence
import com.mystrixcore.server.CoreServerState
import com.mystrixcore.scheduler.CoreSchedulerService
import com.mystrixcore.server.storage.FileStorageService
import com.mystrixcore.server.assets.ServerRuntimeAssetService
import com.mystrixcore.server.network.CoreNetworkFacade
import com.mystrixcore.server.scheduler.CoreSchedulerFacade
import com.mystrixcore.timer.TimerModule
import com.mystrixcore.timer.service.GlobalTimerService
import com.mystrixcore.timer.service.ScopedTimerService
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.UUID
import java.util.Optional
import java.util.function.BiConsumer

/** Stable entry point intended for other Mystrix mods. */
object MystrixCoreApi {
    private val gson = Gson()

    /** Stable cross-mod API version. Major version changes are intentionally breaking. */
    @JvmField val API_VERSION: ApiVersion = ApiVersion.V2_1_0
    private val serviceRegistry = MystrixServiceRegistry()
    private val moduleRegistry = MystrixModuleRegistry(API_VERSION)
    private val eventBus = MystrixEventBus()
    private val permissionService = MystrixPermissionService()
    private val auditService = AuditService()
    private val diagnosticService = DiagnosticService()
    private val configService = CoreConfigService()
    private val storageService: StorageService = FileStorageService()
    private val recoveryService = RecoveryJournalService(storageService)
    private val localizationService = LocalizationService()
    private val schedulerFacade: SchedulerService = CoreSchedulerFacade()
    private val networkFacade: MystrixNetworkService = CoreNetworkFacade()
    private val runtimeAssetService = ServerRuntimeAssetService()

    @JvmStatic fun services(): MystrixServiceRegistry = serviceRegistry
    @JvmStatic fun modules(): MystrixModuleRegistry = moduleRegistry
    @JvmStatic fun events(): MystrixEventBus = eventBus
    @JvmStatic fun permissions(): MystrixPermissionService = permissionService
    @JvmStatic fun audit(): AuditService = auditService
    @JvmStatic fun diagnostics(): DiagnosticService = diagnosticService
    @JvmStatic fun config(): CoreConfigService = configService
    @JvmStatic fun storage(): StorageService = storageService
    @JvmStatic fun recovery(): RecoveryJournalService = recoveryService
    @JvmStatic fun i18n(): LocalizationService = localizationService
    @JvmStatic fun scheduler(): SchedulerService = schedulerFacade
    @JvmStatic fun network(): MystrixNetworkService = networkFacade
    @JvmStatic fun runtimeAssets(): Optional<RuntimeAssetService> = serviceRegistry.find(RuntimeAssetService::class.java)
    @JvmStatic fun serverRuntimeAssets(): ServerRuntimeAssetService = runtimeAssetService

    /** Registers Core-owned services exactly once. Safe to call again after an integrated-server restart. */
    @JvmStatic fun bootstrapCoreServices() {
        serviceRegistry.register(MystrixPermissionService::class.java, permissionService)
        serviceRegistry.register(MystrixEventBus::class.java, eventBus)
        serviceRegistry.register(AuditService::class.java, auditService)
        serviceRegistry.register(DiagnosticService::class.java, diagnosticService)
        serviceRegistry.register(CoreConfigService::class.java, configService)
        serviceRegistry.register(StorageService::class.java, storageService)
        serviceRegistry.register(RecoveryJournalService::class.java, recoveryService)
        serviceRegistry.register(LocalizationService::class.java, localizationService)
        serviceRegistry.register(SchedulerService::class.java, schedulerFacade)
        serviceRegistry.register(MystrixNetworkService::class.java, networkFacade)
        serviceRegistry.register(RuntimeAssetService::class.java, runtimeAssetService)
    }

    @JvmStatic fun requireApi(minimum: ApiVersion) {
        require(API_VERSION.isCompatibleWith(minimum)) {
            "MystrixCore API incompatible. Required >=$minimum with major ${minimum.major()}, installed $API_VERSION"
        }
    }
    @JvmStatic fun setStage(server: MinecraftServer, stage: CoreStage) = CoreServerState.setStage(server, stage)
    @JvmStatic fun setWaiting(server: MinecraftServer, current: Int, max: Int, names: Collection<String> = emptyList()) = CoreServerState.setWaiting(server, current, max, names)
    /** Starts the integrated TimerMystrix timer. The legacy template parameter is retained for binary/source migration but is not rendered by TimerMystrix. */
    @JvmStatic @JvmOverloads fun startTimer(server: MinecraftServer, durationMillis: Long, template: String = "{time}"): Boolean {
        val seconds = ((durationMillis.coerceAtLeast(1L) + 999L) / 1000L).coerceAtMost(TimerModule.TIMER_MAX_SECONDS.toLong()).toInt()
        return GlobalTimerService.start(server, seconds)
    }
    @JvmStatic fun pauseTimer(server: MinecraftServer): Boolean = GlobalTimerService.pause(server)
    @JvmStatic fun resumeTimer(server: MinecraftServer): Boolean = GlobalTimerService.resume(server)
    @JvmStatic fun stopTimer(server: MinecraftServer): Boolean = GlobalTimerService.stop(server)
    @JvmStatic fun timerSecondsRemaining(): Int = GlobalTimerService.secondsRemaining()
    @JvmStatic fun isTimerActive(): Boolean = GlobalTimerService.isActive()

    /** Starts/replaces one named timer. Timers share one central Core queue; no per-timer tick callback is created. */
    @JvmStatic fun startScopedTimerTicks(
        server: MinecraftServer,
        timerId: String,
        durationTicks: Int,
        audience: Collection<java.util.UUID>,
        onFinished: Runnable
    ): Boolean = ScopedTimerService.start(server, timerId, durationTicks, audience, onFinished)

    @JvmStatic fun pauseScopedTimer(server: MinecraftServer, timerId: String): Boolean =
        ScopedTimerService.pause(server, timerId)

    @JvmStatic fun resumeScopedTimer(server: MinecraftServer, timerId: String): Boolean =
        ScopedTimerService.resume(server, timerId)

    @JvmStatic fun stopScopedTimer(server: MinecraftServer, timerId: String): Boolean =
        ScopedTimerService.stop(server, timerId)

    @JvmStatic fun setScopedTimerAudience(server: MinecraftServer, timerId: String, audience: Collection<java.util.UUID>): Boolean =
        ScopedTimerService.setAudience(server, timerId, audience)

    @JvmStatic fun scopedTimerRemainingTicks(timerId: String): Int = ScopedTimerService.remainingTicks(timerId)
    @JvmStatic fun isScopedTimerActive(timerId: String): Boolean = ScopedTimerService.isActive(timerId)
    @JvmStatic fun isScopedTimerPaused(timerId: String): Boolean = ScopedTimerService.isPaused(timerId)

    /** Generic one-shot scheduler API shared by every Mystrix subsystem. */
    @JvmStatic fun scheduleTask(delayTicks: Int, action: Runnable) =
        CoreSchedulerService.schedule(delayTicks, action)

    @JvmStatic fun scheduleUniqueTask(key: String, delayTicks: Int, action: Runnable) =
        CoreSchedulerService.scheduleUnique(key, delayTicks, action)

    @JvmStatic fun scheduleUniqueEarliestTask(key: String, delayTicks: Int, action: Runnable) =
        CoreSchedulerService.scheduleUniqueEarliest(key, delayTicks, action)

    @JvmStatic fun cancelScheduledTask(key: String): Boolean = CoreSchedulerService.cancel(key)
    @JvmStatic fun remainingScheduledTicks(key: String): Long = CoreSchedulerService.remainingTicks(key)
    @JvmStatic fun schedulerCurrentTick(): Long = CoreSchedulerService.currentTick()
    @JvmStatic fun schedulerPendingTasks(): Int = CoreSchedulerService.pendingTaskCount()
    @JvmStatic fun schedulerExecutedTasks(): Long = CoreSchedulerService.executedTasks()
    @JvmStatic fun schedulerFailedTasks(): Long = CoreSchedulerService.failedTasks()
    @JvmStatic fun schedulerCappedTicks(): Long = CoreSchedulerService.cappedTicks()
    @JvmStatic fun schedulerMaxTasksPerTick(): Int = CoreSchedulerService.maxTasksPerTick()
    @JvmStatic fun showMissionTitle(player: ServerPlayer, text: String, durationMillis: Long = 4000L) = CoreServerState.showMissionTitle(player, text, durationMillis)
    @JvmStatic fun showMissionTitle(server: MinecraftServer, text: String, durationMillis: Long = 4000L) = CoreServerState.showMissionTitle(server, text, durationMillis)
    @JvmStatic fun setPerspective(player: ServerPlayer, perspective: CorePerspective, locked: Boolean = false) = CoreServerState.setPerspective(player, perspective, locked)
    @JvmStatic fun setVanish(server: MinecraftServer, playerUuid: String, vanished: Boolean) = CoreServerState.setVanish(server, playerUuid, vanished)
    @JvmStatic fun setPvpBiomes(server: MinecraftServer, biomes: Collection<ResourceLocation>) = CoreServerState.setPvpBiomes(server, biomes)
    @JvmStatic fun syncConfig(server: MinecraftServer, namespace: String, json: String) = CoreServerState.syncConfig(server, namespace, json)

    @JvmStatic fun playCinematic(player: ServerPlayer, sequence: CinematicSequence) = CoreNetworking.send(player, "cinematic_start", gson.toJson(sequence))
    @JvmStatic fun stopCinematic(player: ServerPlayer) = CoreNetworking.send(player, "cinematic_stop", "{}")
    @JvmStatic fun registerC2S(action: String, handler: BiConsumer<ServerPlayer, String>) = CoreNetworking.registerC2SHandler(action, handler)
    @JvmStatic fun registerC2S(action: String, options: C2SHandlerOptions, handler: BiConsumer<ServerPlayer, String>) = CoreNetworking.registerC2SHandler(action, options, handler)
    @JvmStatic fun unregisterC2S(action: String) = CoreNetworking.unregisterC2SHandler(action)
    @JvmStatic fun clientProtocol(playerUuid: UUID): ClientProtocolInfo? = CoreNetworking.clientProtocol(playerUuid)
    @JvmStatic fun sendCustom(player: ServerPlayer, action: String, json: String = "{}") = CoreNetworking.send(player, action, json)
}

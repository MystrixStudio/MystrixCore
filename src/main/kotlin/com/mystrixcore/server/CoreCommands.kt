package com.mystrixcore.server

import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.CoreStage
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.control.MinecraftControlPolicy
import com.mystrixcore.network.CoreNetworking
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.commands.arguments.ResourceLocationArgument
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation

/** All MystrixCore administration is command-first and OP-only. */
object CoreCommands {
    private val builtinHudIds = listOf(
        "mystrixcore:waiting",
        "mystrixcore:timer",
        "mystrixcore:mission_title",
        "mystrixcore:mission_notice",
        "mystrixcore:pvp",
        "mystrixcore:window_status"
    )

    fun register() {
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            dispatcher.register(buildRoot("mystrixcore"))
            dispatcher.register(buildRoot("mystrix"))
        }
    }

    private fun buildRoot(name: String) = Commands.literal(name)
        .requires { it.hasPermission(2) }
        .executes { ctx -> status(ctx.source) }
        .then(Commands.literal("status").executes { ctx -> status(ctx.source) })
        .then(Commands.literal("debug").executes { ctx -> debug(ctx.source) })
        .then(Commands.literal("modules").executes { ctx -> modules(ctx.source) })
        .then(Commands.literal("services").executes { ctx -> services(ctx.source) })
        .then(Commands.literal("network").then(Commands.literal("status").executes { ctx -> networkStatus(ctx.source) }))
        .then(Commands.literal("scheduler").then(Commands.literal("status").executes { ctx -> schedulerStatus(ctx.source) }))
        .then(Commands.literal("validate")
            .executes { ctx -> runDiagnostics(ctx.source, false) }
            .then(Commands.literal("repair").executes { ctx -> runDiagnostics(ctx.source, true) }))
        .then(Commands.literal("reload").executes { ctx -> reloadConfig(ctx.source) })
        .then(Commands.literal("stage")
            .then(Commands.argument("value", StringArgumentType.word())
                .suggests { _, builder -> SharedSuggestionProvider.suggest(listOf("closed", "maintenance", "waiting", "open"), builder) }
                .executes { ctx ->
                    val stage = try {
                        CoreStage.valueOf(StringArgumentType.getString(ctx, "value").uppercase())
                    } catch (_: IllegalArgumentException) {
                        ctx.source.sendFailure(Component.literal("§cStage inválido. Usa closed|maintenance|waiting|open."))
                        return@executes 0
                    }
                    CoreServerState.setStage(ctx.source.server, stage)
                    ctx.source.sendSuccess({ Component.literal("§aStage MystrixCore -> §f${stage.name}") }, false)
                    1
                }))
        .then(Commands.literal("waiting")
            .then(Commands.literal("visible")
                .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                    val visible = BoolArgumentType.getBool(ctx, "value")
                    CoreServerState.setWaitingVisible(ctx.source.server, visible)
                    ctx.source.sendSuccess({ Component.literal("§aWaiting HUD visible=$visible") }, false)
                    1
                }))
            .then(Commands.literal("playersleft")
                .then(Commands.argument("value", IntegerArgumentType.integer(0)).executes { ctx ->
                    val value = IntegerArgumentType.getInteger(ctx, "value")
                    CoreServerState.setWaitingPlayersLeft(ctx.source.server, value)
                    ctx.source.sendSuccess({ Component.literal("§aWaiting playersLeft=$value") }, false)
                    1
                }))
            .then(Commands.literal("names")
                .then(Commands.literal("clear").executes { ctx ->
                    CoreServerState.setWaitingNames(ctx.source.server, emptyList())
                    1
                })
                .then(Commands.argument("value", StringArgumentType.greedyString()).executes { ctx ->
                    val names = StringArgumentType.getString(ctx, "value")
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                    CoreServerState.setWaitingNames(ctx.source.server, names)
                    1
                }))
            .then(Commands.literal("namesfrom")
                .then(Commands.argument("targets", EntityArgument.players()).executes { ctx ->
                    val players = EntityArgument.getPlayers(ctx, "targets")
                    CoreServerState.setWaitingNames(ctx.source.server, players.map { it.scoreboardName })
                    1
                }))
            .then(Commands.argument("current", IntegerArgumentType.integer(0))
                .then(Commands.argument("max", IntegerArgumentType.integer(0)).executes { ctx ->
                    CoreServerState.setWaiting(
                        ctx.source.server,
                        IntegerArgumentType.getInteger(ctx, "current"),
                        IntegerArgumentType.getInteger(ctx, "max")
                    )
                    1
                })))
        .then(Commands.literal("missiontitle")
            .then(Commands.argument("targets", EntityArgument.players())
                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 300))
                    .then(Commands.argument("text", StringArgumentType.greedyString()).executes { ctx ->
                        val targets = EntityArgument.getPlayers(ctx, "targets")
                        val durationMs = IntegerArgumentType.getInteger(ctx, "seconds") * 1000L
                        val text = StringArgumentType.getString(ctx, "text")
                        targets.forEach { CoreServerState.showMissionTitle(it, text, durationMs) }
                        ctx.source.sendSuccess({ Component.literal("§aMission title enviado a ${targets.size} jugador(es).") }, false)
                        targets.size
                    }))))
        .then(Commands.literal("mission")
            .then(Commands.literal("show")
                .then(Commands.argument("color", StringArgumentType.string())
                    .then(Commands.argument("icon", StringArgumentType.word())
                        .suggests { _, builder -> SharedSuggestionProvider.suggest(listOf("none", "mystrix:textures/gui/icons/reunion.png"), builder) }
                        .then(Commands.argument("title", StringArgumentType.string())
                            .then(Commands.argument("description", StringArgumentType.greedyString()).executes { ctx ->
                                val colorRaw = StringArgumentType.getString(ctx, "color")
                                val color = parseMissionColor(colorRaw)
                                if (color == null) {
                                    ctx.source.sendFailure(Component.literal("§cColor inválido. Usa RRGGBB o white|green|red|blue|yellow|purple|cyan|orange."))
                                    return@executes 0
                                }

                                val iconRaw = StringArgumentType.getString(ctx, "icon")
                                val icon = if (iconRaw.equals("none", ignoreCase = true)) {
                                    ResourceLocation.fromNamespaceAndPath("mystrixcore", "none")
                                } else {
                                    ResourceLocation.tryParse(iconRaw)
                                }
                                if (icon == null) {
                                    ctx.source.sendFailure(Component.literal("§cIcono inválido. Usa none o namespace:ruta.png"))
                                    return@executes 0
                                }

                                val title = StringArgumentType.getString(ctx, "title")
                                val description = StringArgumentType.getString(ctx, "description")
                                CoreServerState.setMissionNotice(ctx.source.server, title, description, color, icon)
                                ctx.source.sendSuccess({ Component.literal("§aMission Notice actualizado para todos los clientes.") }, false)
                                1
                            })))))
            .then(Commands.literal("enabled")
                .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                    val enabled = BoolArgumentType.getBool(ctx, "value")
                    CoreServerState.setMissionNoticeEnabled(ctx.source.server, enabled)
                    ctx.source.sendSuccess({ Component.literal("§aMission Notice -> ${if (enabled) "ON" else "OFF"} global.") }, false)
                    1
                }))
            .then(Commands.literal("clear").executes { ctx ->
                CoreServerState.clearMissionNotice(ctx.source.server)
                ctx.source.sendSuccess({ Component.literal("§aMission Notice eliminado.") }, false)
                1
            })
            .then(Commands.literal("status").executes { ctx ->
                ctx.source.sendSuccess({ Component.literal("§dMission Notice §7${CoreServerState.missionNoticeStatus(ctx.source.server)}") }, false)
                1
            }))
        .then(Commands.literal("pvpbiome")
            .then(Commands.literal("add")
                .then(Commands.argument("id", ResourceLocationArgument.id()).executes { ctx ->
                    CoreServerState.addPvpBiome(ctx.source.server, ResourceLocationArgument.getId(ctx, "id"))
                    1
                }))
            .then(Commands.literal("remove")
                .then(Commands.argument("id", ResourceLocationArgument.id()).executes { ctx ->
                    CoreServerState.removePvpBiome(ctx.source.server, ResourceLocationArgument.getId(ctx, "id"))
                    1
                }))
            .then(Commands.literal("clear").executes { ctx ->
                CoreServerState.clearPvpBiomes(ctx.source.server)
                1
            }))
        .then(Commands.literal("windowstatus")
            .then(Commands.argument("enabled", BoolArgumentType.bool()).executes { ctx ->
                val enabled = BoolArgumentType.getBool(ctx, "enabled")
                CoreServerState.setWindowStatus(ctx.source.server, enabled)
                ctx.source.sendSuccess({ Component.literal("§aWindow status HUD -> ${if (enabled) "ON" else "OFF"}") }, false)
                1
            }))
        .then(Commands.literal("camera")
            .then(Commands.argument("perspective", StringArgumentType.word())
                .suggests { _, builder -> SharedSuggestionProvider.suggest(listOf("first_person", "third_person_back", "third_person_front", "none"), builder) }
                .then(Commands.argument("locked", BoolArgumentType.bool())
                    .executes { ctx ->
                        setCamera(
                            ctx.source,
                            StringArgumentType.getString(ctx, "perspective"),
                            BoolArgumentType.getBool(ctx, "locked"),
                            ctx.source.server.playerList.players
                        )
                    }
                    .then(Commands.argument("targets", EntityArgument.players()).executes { ctx ->
                        setCamera(
                            ctx.source,
                            StringArgumentType.getString(ctx, "perspective"),
                            BoolArgumentType.getBool(ctx, "locked"),
                            EntityArgument.getPlayers(ctx, "targets")
                        )
                    }))))
        .then(Commands.literal("vanish")
            .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                val player = ctx.source.playerOrException
                CoreServerState.setVanish(ctx.source.server, player.uuid.toString(), BoolArgumentType.getBool(ctx, "value"))
                1
            }))
        .then(Commands.literal("minecraft")
            .then(Commands.literal("list").executes { ctx ->
                ctx.source.sendSuccess({
                    Component.literal("§dFunciones bloqueables: §f${MinecraftControlPolicy.FEATURES.joinToString(", ")} §8| §fall")
                }, false)
                1
            })
            .then(Commands.literal("disable")
                .then(Commands.argument("feature", StringArgumentType.word())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(MinecraftControlPolicy.FEATURES + "all", builder) }
                    .executes { ctx ->
                        val feature = StringArgumentType.getString(ctx, "feature")
                        if (!CoreServerState.setMinecraftFeatureBlocked(ctx.source.server, feature, true)) {
                            ctx.source.sendFailure(Component.literal("§cFunción desconocida: $feature"))
                            return@executes 0
                        }
                        ctx.source.sendSuccess({ Component.literal("§aMinecraft function '$feature' -> DISABLED para no-OP.") }, false)
                        1
                    }))
            .then(Commands.literal("enable")
                .then(Commands.argument("feature", StringArgumentType.word())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(MinecraftControlPolicy.FEATURES + "all", builder) }
                    .executes { ctx ->
                        val feature = StringArgumentType.getString(ctx, "feature")
                        if (!CoreServerState.setMinecraftFeatureBlocked(ctx.source.server, feature, false)) {
                            ctx.source.sendFailure(Component.literal("§cFunción desconocida: $feature"))
                            return@executes 0
                        }
                        ctx.source.sendSuccess({ Component.literal("§aMinecraft function '$feature' -> ENABLED.") }, false)
                        1
                    }))
            .then(Commands.literal("reset").executes { ctx ->
                CoreServerState.resetMinecraftPolicy(ctx.source.server)
                ctx.source.sendSuccess({ Component.literal("§aPolítica Minecraft restablecida: sin bloqueos.") }, false)
                1
            })
            .then(Commands.literal("sync").executes { ctx ->
                CoreServerState.syncMinecraftPolicy(ctx.source.server)
                ctx.source.sendSuccess({ Component.literal("§aPolítica Minecraft resincronizada; bypass OP actualizado.") }, false)
                1
            })
            .then(Commands.literal("status").executes { ctx ->
                ctx.source.sendSuccess({
                    Component.literal("§dMinecraft policy §7blocked=§f${CoreServerState.minecraftPolicyStatus(ctx.source.server)} §8| §aOP bypass")
                }, false)
                1
            }))
        .then(Commands.literal("hud")
            .then(Commands.literal("editor").executes { ctx -> openHudEditor(ctx.source) })
            .then(Commands.literal("edit").executes { ctx -> openHudEditor(ctx.source) })
            .then(Commands.literal("list").executes { ctx -> hudList(ctx.source) })
            .then(Commands.literal("enable")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(builtinHudIds, builder) }
                    .executes { ctx ->
                        setHudGlobal(ctx.source, ResourceLocationArgument.getId(ctx, "id").toString(), true)
                    }))
            .then(Commands.literal("disable")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(builtinHudIds, builder) }
                    .executes { ctx ->
                        setHudGlobal(ctx.source, ResourceLocationArgument.getId(ctx, "id").toString(), false)
                    }))
            .then(Commands.literal("reset").executes { ctx ->
                resetHudGlobal(ctx.source)
            }))
        .then(Commands.literal("help").executes { ctx -> help(ctx.source) })

    private fun status(source: net.minecraft.commands.CommandSourceStack): Int {
        val modules = MystrixCoreApi.modules().snapshot()
        val stats = CoreNetworking.stats()
        source.sendSuccess({ Component.literal(
            "§dMystrixCore §fv${MystrixCoreApi.API_VERSION} §8| §7protocol=${CoreNetworking.PROTOCOL_VERSION} §8| §7modules=${modules.size} §8| §7clients=${stats.negotiatedClients()} §8| §7scheduler=${MystrixCoreApi.schedulerPendingTasks()}/${MystrixCoreApi.schedulerMaxTasksPerTick()} §8| §7storage=${if (MystrixCoreApi.storage().isAttached) "§aOK" else "§cOFF"}"
        ) }, false)
        return 1
    }

    private fun debug(source: net.minecraft.commands.CommandSourceStack): Int {
        status(source); modules(source); services(source); networkStatus(source); schedulerStatus(source)
        return 1
    }

    private fun modules(source: net.minecraft.commands.CommandSourceStack): Int {
        val modules = MystrixCoreApi.modules().snapshot()
        source.sendSuccess({ Component.literal("§dMódulos MystrixCore §7(${modules.size})") }, false)
        modules.forEach { module ->
            val color = when (module.state().name) { "READY" -> "§a"; "DEGRADED" -> "§e"; else -> "§c" }
            val detail = if (module.detail().isBlank()) "" else " §8- §7${module.detail()}"
            source.sendSuccess({ Component.literal("$color${module.displayName()} §fv${module.apiVersion()} §8(core>=${module.requiredCoreApi()})$detail") }, false)
        }
        return 1
    }

    private fun services(source: net.minecraft.commands.CommandSourceStack): Int {
        val services = MystrixCoreApi.services().snapshot().keys.map { it.simpleName }.sorted()
        source.sendSuccess({ Component.literal("§dServicios §7(${services.size}) §f${services.joinToString(", ").ifBlank { "ninguno" }}") }, false)
        return 1
    }

    private fun networkStatus(source: net.minecraft.commands.CommandSourceStack): Int {
        val s = CoreNetworking.stats()
        source.sendSuccess({ Component.literal(
            "§dNetwork §7handlers=${s.registeredC2SActions()} clients=${s.negotiatedClients()} incompatible=${s.incompatibleClients()} accepted=${s.acceptedC2S()} invalid=${s.rejectedInvalidAction()} oversize=${s.rejectedOversize()} handshake=${s.rejectedHandshake()} permission=${s.rejectedPermission()} rate=${s.rejectedRateLimit()} failures=${s.handlerFailures()}"
        ) }, false)
        return 1
    }

    private fun schedulerStatus(source: net.minecraft.commands.CommandSourceStack): Int {
        source.sendSuccess({ Component.literal("§dScheduler §7pending=${MystrixCoreApi.schedulerPendingTasks()} maxPerTick=${MystrixCoreApi.schedulerMaxTasksPerTick()}") }, false)
        return 1
    }

    private fun setCamera(
        source: net.minecraft.commands.CommandSourceStack,
        perspectiveName: String,
        locked: Boolean,
        targets: Collection<net.minecraft.server.level.ServerPlayer>
    ): Int {
        val perspective = try {
            CorePerspective.valueOf(perspectiveName.uppercase())
        } catch (_: IllegalArgumentException) {
            source.sendFailure(Component.literal("§cPerspectiva inválida. Usa first_person|third_person_back|third_person_front|none."))
            return 0
        }

        targets.forEach { CoreServerState.setPerspective(it, perspective, locked) }
        source.sendSuccess({
            Component.literal("§aCámara ${perspective.name.lowercase()} locked=$locked para ${targets.size} jugador(es).")
        }, false)
        return targets.size
    }
    private fun openHudEditor(source: net.minecraft.commands.CommandSourceStack): Int {
        val player = try {
            source.playerOrException
        } catch (_: Throwable) {
            source.sendFailure(Component.literal("§cEl editor HUD debe abrirse desde un jugador OP."))
            return 0
        }
        HudLayoutService.openEditor(player)
        source.sendSuccess({ Component.literal("§aEditor HUD abierto.") }, false)
        return 1
    }
    private fun hudList(source: net.minecraft.commands.CommandSourceStack): Int {
        source.sendSuccess({ Component.literal("§dHUD controlables por comando: §f${builtinHudIds.joinToString(", ")}") }, false)
        source.sendSuccess({ Component.literal("§8/mystrix hud enable|disable <id> · /mystrix hud reset §7(global)") }, false)
        return 1
    }

    private fun setHudGlobal(source: net.minecraft.commands.CommandSourceStack, id: String, enabled: Boolean): Int {
        val normalized = if (id.contains(':')) id.lowercase() else "mystrixcore:${id.lowercase()}"
        if (!CoreServerState.setHudEnabled(source.server, normalized, enabled)) {
            source.sendFailure(Component.literal("§cHUD desconocido: $normalized"))
            return 0
        }
        val players = source.server.playerList.playerCount
        source.sendSuccess({
            Component.literal("§aHUD $normalized -> ${if (enabled) "ON" else "OFF"} §7global para $players cliente(s).")
        }, false)
        return 1
    }

    private fun resetHudGlobal(source: net.minecraft.commands.CommandSourceStack): Int {
        CoreServerState.resetHudEnabled(source.server)
        source.sendSuccess({ Component.literal("§aTodos los HUD de MystrixCore -> ON global.") }, false)
        return 1
    }

    private fun parseMissionColor(raw: String): Int? {
        val normalized = raw.trim().lowercase().removePrefix("#")
        val named = when (normalized) {
            "white" -> 0xFFFFFF
            "green" -> 0x00FF66
            "red" -> 0xFF4040
            "blue" -> 0x4A8CFF
            "yellow" -> 0xFFE65A
            "purple", "violet" -> 0xC06CFF
            "cyan" -> 0x40E8FF
            "orange" -> 0xFF9A3D
            else -> null
        }
        if (named != null) return named
        if (!normalized.matches(Regex("[0-9a-f]{6}"))) return null
        return normalized.toIntOrNull(16)
    }
    private fun reloadConfig(source: net.minecraft.commands.CommandSourceStack): Int {
        val cfg = MystrixCoreApi.config().reload()
        MystrixCoreApi.i18n().defaultLocale(cfg.defaultLanguage)
        MystrixCoreApi.recovery().setMaxPayloadBytes(cfg.recovery.maxPayloadBytes)
        MystrixCoreApi.audit().configure(cfg.audit.retentionDays, cfg.audit.segmentBytes)
        val pruned = MystrixCoreApi.audit().pruneExpired()
        source.sendSuccess({ Component.literal("§aMystrixCore recargado. §7schedulerMax=${cfg.scheduler.maxTasksPerTick}, networkMax=${cfg.network.maxJsonBytes} B, auditPruned=$pruned") }, false)
        return 1
    }

    private fun runDiagnostics(source: net.minecraft.commands.CommandSourceStack, repair: Boolean): Int {
        val findings = MystrixCoreApi.diagnostics().runAll(repair)
        if (findings.isEmpty()) {
            source.sendSuccess({ Component.literal("§aMystrix validate: sin problemas registrados.") }, false)
            return 1
        }
        val errors = findings.count { it.severity().name == "ERROR" }
        val warnings = findings.count { it.severity().name == "WARNING" }
        source.sendSuccess({ Component.literal("§dMystrix validate §7| §c$errors errores §7| §e$warnings advertencias §7| total=${findings.size}") }, false)
        findings.take(30).forEach { finding ->
            val color = when (finding.severity().name) { "ERROR" -> "§c"; "WARNING" -> "§e"; else -> "§7" }
            source.sendSuccess({ Component.literal("$color[${finding.module()}/${finding.key()}] §f${finding.message()}") }, false)
        }
        if (findings.size > 30) source.sendSuccess({ Component.literal("§8… ${findings.size - 30} resultados adicionales") }, false)
        return if (errors == 0) 1 else 0
    }

    private fun help(source: net.minecraft.commands.CommandSourceStack): Int {
        source.sendSuccess({ Component.literal("§dMystrixCore comandos OP") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix status|debug|modules|services|validate|reload") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix network status · /mystrix scheduler status") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix stage <closed|maintenance|waiting|open>") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix waiting <actual> <max> · visible · playersleft · names §8(global)") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix mission show <color> <icon|none> \"title\" <description>") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix mission enabled <bool>|clear|status · missiontitle <targets> <seconds> <text>") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix pvpbiome add|remove|clear") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix windowstatus <bool> · camera · vanish") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix minecraft list|disable|enable|reset|status|sync §8- bloqueos globales, OP bypass") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix hud editor §8- mover/guardar HUD global con owo-lib") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix hud list|enable|disable|reset") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix timer help §8- countdown/cronómetro") }, false)
        return 1
    }
}

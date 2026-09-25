package com.mystrixcore.server

import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.network.CoreNetworking
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component

/** All MystrixCore administration is command-first and OP-only. */
object CoreCommands {
    private val builtinHudIds = listOf(
        "mystrixcore:waiting",
        "mystrixcore:timer",
        "mystrixcore:mission_title",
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
        .then(Commands.literal("waiting")
            .then(Commands.literal("visible")
                .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                    val visible = BoolArgumentType.getBool(ctx, "value")
                    val server = ctx.source.server
                    CoreServerState.setWaitingPresentation(server, visible, 0)
                    ctx.source.sendSuccess({ Component.literal("§aWaiting HUD visible=$visible") }, false)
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
                .then(Commands.argument("locked", BoolArgumentType.bool()).executes { ctx ->
                    val perspective = try {
                        CorePerspective.valueOf(StringArgumentType.getString(ctx, "perspective").uppercase())
                    } catch (_: IllegalArgumentException) {
                        ctx.source.sendFailure(Component.literal("§cPerspectiva inválida."))
                        return@executes 0
                    }
                    CoreServerState.setPerspective(ctx.source.playerOrException, perspective, BoolArgumentType.getBool(ctx, "locked"))
                    1
                })))
        .then(Commands.literal("vanish")
            .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                val player = ctx.source.playerOrException
                CoreServerState.setVanish(ctx.source.server, player.uuid.toString(), BoolArgumentType.getBool(ctx, "value"))
                1
            }))
        .then(Commands.literal("hud")
            .then(Commands.literal("list").executes { ctx -> hudList(ctx.source) })
            .then(Commands.literal("enable")
                .then(Commands.argument("id", StringArgumentType.word())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(builtinHudIds, builder) }
                    .then(Commands.argument("targets", EntityArgument.players()).executes { ctx ->
                        setHud(ctx.source, StringArgumentType.getString(ctx, "id"), true, EntityArgument.getPlayers(ctx, "targets"))
                    })))
            .then(Commands.literal("disable")
                .then(Commands.argument("id", StringArgumentType.word())
                    .suggests { _, builder -> SharedSuggestionProvider.suggest(builtinHudIds, builder) }
                    .then(Commands.argument("targets", EntityArgument.players()).executes { ctx ->
                        setHud(ctx.source, StringArgumentType.getString(ctx, "id"), false, EntityArgument.getPlayers(ctx, "targets"))
                    })))
            .then(Commands.literal("reset")
                .then(Commands.argument("targets", EntityArgument.players()).executes { ctx ->
                    resetHud(ctx.source, EntityArgument.getPlayers(ctx, "targets"))
                })))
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

    private fun hudList(source: net.minecraft.commands.CommandSourceStack): Int {
        source.sendSuccess({ Component.literal("§dHUD controlables por comando: §f${builtinHudIds.joinToString(", ")}") }, false)
        source.sendSuccess({ Component.literal("§8/mystrix hud enable|disable <id> <targets> · /mystrix hud reset <targets>") }, false)
        return 1
    }

    private fun setHud(source: net.minecraft.commands.CommandSourceStack, id: String, enabled: Boolean, targets: Collection<net.minecraft.server.level.ServerPlayer>): Int {
        val normalized = if (id.contains(':')) id.lowercase() else "mystrixcore:${id.lowercase()}"
        val json = "{\"op\":\"set\",\"id\":\"$normalized\",\"enabled\":$enabled}"
        targets.forEach { CoreNetworking.send(it, "mystrixcore:hud_control", json) }
        source.sendSuccess({ Component.literal("§aHUD $normalized -> ${if (enabled) "ON" else "OFF"} §7para ${targets.size} jugador(es).") }, false)
        return targets.size
    }

    private fun resetHud(source: net.minecraft.commands.CommandSourceStack, targets: Collection<net.minecraft.server.level.ServerPlayer>): Int {
        targets.forEach { CoreNetworking.send(it, "mystrixcore:hud_control", "{\"op\":\"reset\"}") }
        source.sendSuccess({ Component.literal("§aFallos automáticos de HUD reseteados para ${targets.size} jugador(es).") }, false)
        return targets.size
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
        source.sendSuccess({ Component.literal("§f/mystrix waiting <actual> <max> · waiting visible <bool>") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix windowstatus <bool> · camera · vanish") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix hud list|enable|disable|reset") }, false)
        source.sendSuccess({ Component.literal("§f/mystrix timer help §8- countdown/cronómetro") }, false)
        return 1
    }
}

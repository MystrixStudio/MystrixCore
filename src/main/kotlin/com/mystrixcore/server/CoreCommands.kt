package com.mystrixcore.server

import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.MystrixCoreApi
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component

object CoreCommands {
    fun register() {
        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            val root = Commands.literal("mystrixcore")
                .requires { it.hasPermission(2) }
                .then(Commands.literal("debug").executes { ctx ->
                    val services = MystrixCoreApi.services().snapshot().keys.map { it.simpleName }.sorted()
                    val modules = MystrixCoreApi.modules().snapshot()
                    ctx.source.sendSuccess({ Component.literal(
                        "§dMystrixCore §fv${MystrixCoreApi.API_VERSION} §7| protocol=${com.mystrixcore.network.CoreNetworking.PROTOCOL_VERSION} §7| modules=${modules.size} §7| services=${services.size} §7| scheduler=${MystrixCoreApi.schedulerPendingTasks()}/${MystrixCoreApi.schedulerMaxTasksPerTick()} §7| storage=${if (MystrixCoreApi.storage().isAttached) "OK" else "OFF"}"
                    ) }, false)
                    modules.forEach { module ->
                        val stateColor = when (module.state().name) { "READY" -> "§a"; "DEGRADED" -> "§e"; else -> "§c" }
                        val detail = if (module.detail().isBlank()) "" else " §8- §7${module.detail()}"
                        ctx.source.sendSuccess({ Component.literal("$stateColor${module.displayName()} §fv${module.apiVersion()} §8(core>=${module.requiredCoreApi()})$detail") }, false)
                    }
                    if (services.isNotEmpty()) {
                        ctx.source.sendSuccess({ Component.literal("§7Services: §f${services.joinToString(", ")}") }, false)
                    }
                    1
                })
                .then(Commands.literal("validate")
                    .executes { ctx -> runDiagnostics(ctx.source, false) }
                    .then(Commands.literal("repair").executes { ctx -> runDiagnostics(ctx.source, true) }))
                .then(Commands.literal("reload").executes { ctx -> reloadConfig(ctx.source) })
                .then(Commands.literal("waiting")
                    .then(Commands.argument("current", IntegerArgumentType.integer(0))
                        .then(Commands.argument("max", IntegerArgumentType.integer(0)).executes { ctx ->
                            CoreServerState.setWaiting(
                                ctx.source.server,
                                IntegerArgumentType.getInteger(ctx, "current"),
                                IntegerArgumentType.getInteger(ctx, "max")
                            )
                            1
                        })))
                .then(Commands.literal("camera")
                    .then(Commands.argument("perspective", StringArgumentType.word())
                        .then(Commands.argument("locked", BoolArgumentType.bool()).executes { ctx ->
                            val perspective = CorePerspective.valueOf(
                                StringArgumentType.getString(ctx, "perspective").uppercase()
                            )
                            CoreServerState.setPerspective(
                                ctx.source.playerOrException,
                                perspective,
                                BoolArgumentType.getBool(ctx, "locked")
                            )
                            1
                        })))
                .then(Commands.literal("vanish")
                    .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                        val player = ctx.source.playerOrException
                        CoreServerState.setVanish(
                            ctx.source.server,
                            player.uuid.toString(),
                            BoolArgumentType.getBool(ctx, "value")
                        )
                        1
                    }))
            dispatcher.register(root)
            // Friendly alias used by the rest of the suite documentation.
            dispatcher.register(Commands.literal("mystrix")
                .requires { it.hasPermission(2) }
                .then(Commands.literal("debug").executes { ctx ->
                    val services = MystrixCoreApi.services().snapshot().keys.map { it.simpleName }.sorted()
                    val modules = MystrixCoreApi.modules().snapshot()
                    ctx.source.sendSuccess({ Component.literal(
                        "§dMystrixCore §fv${MystrixCoreApi.API_VERSION} §7| protocol=${com.mystrixcore.network.CoreNetworking.PROTOCOL_VERSION} §7| modules=${modules.size} §7| services=${services.size} §7| scheduler=${MystrixCoreApi.schedulerPendingTasks()}/${MystrixCoreApi.schedulerMaxTasksPerTick()} §7| storage=${if (MystrixCoreApi.storage().isAttached) "OK" else "OFF"}"
                    ) }, false)
                    modules.forEach { module ->
                        val stateColor = when (module.state().name) { "READY" -> "§a"; "DEGRADED" -> "§e"; else -> "§c" }
                        ctx.source.sendSuccess({ Component.literal("$stateColor${module.displayName()} §fv${module.apiVersion()}") }, false)
                    }
                    1
                })
                .then(Commands.literal("validate").executes { ctx -> runDiagnostics(ctx.source, false) }
                    .then(Commands.literal("repair").executes { ctx -> runDiagnostics(ctx.source, true) }))
                .then(Commands.literal("reload").executes { ctx -> reloadConfig(ctx.source) }))
        }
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
}

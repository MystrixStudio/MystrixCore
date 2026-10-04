package com.mystrixcore.server

import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mystrixcore.api.CorePerspective
import com.mystrixcore.api.MystrixCoreApi
import com.mystrixcore.control.MinecraftControlPolicy
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation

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
                .then(missionTitleCommand())
                .then(missionCommand())
                .then(minecraftPolicyCommand())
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
                .then(Commands.literal("reload").executes { ctx -> reloadConfig(ctx.source) })
                .then(missionTitleCommand())
                .then(missionCommand())
                .then(minecraftPolicyCommand()))
        }
    }

    private fun minecraftPolicyCommand() = Commands.literal("minecraft")
        .then(Commands.literal("list").executes { ctx ->
            ctx.source.sendSuccess({
                Component.literal("§dFunciones bloqueables: §f${MinecraftControlPolicy.FEATURES.joinToString(", ")} §8| §fall")
            }, false)
            1
        })
        .then(Commands.literal("disable")
            .then(Commands.argument("feature", StringArgumentType.word())
                .suggests { _, builder ->
                    SharedSuggestionProvider.suggest(MinecraftControlPolicy.FEATURES + "all", builder)
                }
                .executes { ctx ->
                    val feature = StringArgumentType.getString(ctx, "feature")
                    if (!CoreServerState.setMinecraftFeatureBlocked(ctx.source.server, feature, true)) {
                        ctx.source.sendFailure(Component.literal("§cFunción desconocida: $feature"))
                        return@executes 0
                    }
                    ctx.source.sendSuccess({
                        Component.literal("§aMinecraft function '$feature' -> DISABLED para no-OP.")
                    }, false)
                    1
                }))
        .then(Commands.literal("enable")
            .then(Commands.argument("feature", StringArgumentType.word())
                .suggests { _, builder ->
                    SharedSuggestionProvider.suggest(MinecraftControlPolicy.FEATURES + "all", builder)
                }
                .executes { ctx ->
                    val feature = StringArgumentType.getString(ctx, "feature")
                    if (!CoreServerState.setMinecraftFeatureBlocked(ctx.source.server, feature, false)) {
                        ctx.source.sendFailure(Component.literal("§cFunción desconocida: $feature"))
                        return@executes 0
                    }
                    ctx.source.sendSuccess({
                        Component.literal("§aMinecraft function '$feature' -> ENABLED.")
                    }, false)
                    1
                }))
        .then(Commands.literal("reset").executes { ctx ->
            CoreServerState.resetMinecraftPolicy(ctx.source.server)
            ctx.source.sendSuccess({
                Component.literal("§aPolítica Minecraft restablecida: sin bloqueos.")
            }, false)
            1
        })
        .then(Commands.literal("sync").executes { ctx ->
            CoreServerState.syncMinecraftPolicy(ctx.source.server)
            ctx.source.sendSuccess({
                Component.literal("§aPolítica Minecraft resincronizada; bypass OP actualizado.")
            }, false)
            1
        })
        .then(Commands.literal("status").executes { ctx ->
            ctx.source.sendSuccess({
                Component.literal(
                    "§dMinecraft policy §7blocked=§f${CoreServerState.minecraftPolicyStatus(ctx.source.server)} §8| §aOP bypass"
                )
            }, false)
            1
        })

    private fun missionTitleCommand() = Commands.literal("missiontitle")
        .then(Commands.argument("targets", EntityArgument.players())
            .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 300))
                .then(Commands.argument("text", StringArgumentType.greedyString()).executes { ctx ->
                    val targets = EntityArgument.getPlayers(ctx, "targets")
                    val durationMs = IntegerArgumentType.getInteger(ctx, "seconds") * 1000L
                    val text = StringArgumentType.getString(ctx, "text")
                    targets.forEach { CoreServerState.showMissionTitle(it, text, durationMs) }
                    ctx.source.sendSuccess({
                        Component.literal("§aMission title enviado a ${targets.size} jugador(es).")
                    }, false)
                    targets.size
                })))

    private fun missionCommand() = Commands.literal("mission")
        .then(Commands.literal("show")
            .then(Commands.argument("color", StringArgumentType.string())
                .then(Commands.argument("icon", StringArgumentType.word())
                    .suggests { _, builder ->
                        SharedSuggestionProvider.suggest(
                            listOf("none", "mystrix:textures/gui/icons/reunion.png"),
                            builder
                        )
                    }
                    .then(Commands.argument("title", StringArgumentType.string())
                        .then(Commands.argument("description", StringArgumentType.greedyString()).executes { ctx ->
                            val colorRaw = StringArgumentType.getString(ctx, "color")
                            val color = parseMissionColor(colorRaw)
                            if (color == null) {
                                ctx.source.sendFailure(Component.literal(
                                    "§cColor inválido. Usa RRGGBB o white|green|red|blue|yellow|purple|cyan|orange."
                                ))
                                return@executes 0
                            }

                            val iconRaw = StringArgumentType.getString(ctx, "icon")
                            val icon = if (iconRaw.equals("none", ignoreCase = true)) {
                                ResourceLocation.fromNamespaceAndPath("mystrixcore", "none")
                            } else {
                                ResourceLocation.tryParse(iconRaw)
                            }
                            if (icon == null) {
                                ctx.source.sendFailure(Component.literal(
                                    "§cIcono inválido. Usa none o namespace:ruta.png"
                                ))
                                return@executes 0
                            }

                            val title = StringArgumentType.getString(ctx, "title")
                            val description = StringArgumentType.getString(ctx, "description")
                            CoreServerState.setMissionNotice(
                                ctx.source.server,
                                title,
                                description,
                                color,
                                icon
                            )
                            ctx.source.sendSuccess({
                                Component.literal("§aMission Notice actualizado para todos los clientes.")
                            }, false)
                            1
                        })))))
        .then(Commands.literal("enabled")
            .then(Commands.argument("value", BoolArgumentType.bool()).executes { ctx ->
                val enabled = BoolArgumentType.getBool(ctx, "value")
                CoreServerState.setMissionNoticeEnabled(ctx.source.server, enabled)
                ctx.source.sendSuccess({
                    Component.literal("§aMission Notice -> ${if (enabled) "ON" else "OFF"} global.")
                }, false)
                1
            }))
        .then(Commands.literal("clear").executes { ctx ->
            CoreServerState.clearMissionNotice(ctx.source.server)
            ctx.source.sendSuccess({ Component.literal("§aMission Notice eliminado.") }, false)
            1
        })
        .then(Commands.literal("status").executes { ctx ->
            ctx.source.sendSuccess({
                Component.literal("§dMission Notice §7${CoreServerState.missionNoticeStatus(ctx.source.server)}")
            }, false)
            1
        })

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
}

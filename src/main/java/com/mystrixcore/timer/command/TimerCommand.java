package com.mystrixcore.timer.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mystrixcore.timer.TimerModule;
import com.mystrixcore.timer.service.GlobalTimerService;
import com.mystrixcore.timer.util.DurationParser;
import com.mystrixcore.timer.util.TimerMessages;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** OP-only global timer commands. */
public final class TimerCommand {
    private TimerCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(root("mystrix"));
        dispatcher.register(root("mystrixcore"));
        // Legacy alias kept so old event scripts continue to work.
        dispatcher.register(root("addicional"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root(String rootName) {
        return Commands.literal(rootName)
                .requires(source -> source.hasPermission(TimerModule.OPERATOR_PERMISSION_LEVEL))
                .then(timerNode());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> timerNode() {
        return Commands.literal("timer")
                .executes(context -> timerStatus(context.getSource()))
                // Legacy: /mystrix timer 10m means countdown 10m.
                .then(Commands.argument("time", StringArgumentType.word())
                        .executes(context -> startCountdown(context.getSource(), StringArgumentType.getString(context, "time"))))
                .then(countdownNode("countdown"))
                .then(countdownNode("cuentaatras"))
                .then(stopwatchNode("stopwatch"))
                .then(stopwatchNode("cronometro"))
                .then(Commands.literal("pause").executes(context -> pauseTimer(context.getSource())))
                .then(Commands.literal("pausa").executes(context -> pauseTimer(context.getSource())))
                .then(Commands.literal("resume").executes(context -> resumeTimer(context.getSource())))
                .then(Commands.literal("reanudar").executes(context -> resumeTimer(context.getSource())))
                .then(Commands.literal("stop").executes(context -> stopTimer(context.getSource())))
                .then(Commands.literal("detener").executes(context -> stopTimer(context.getSource())))
                .then(Commands.literal("reset").executes(context -> resetTimer(context.getSource())))
                .then(Commands.literal("reiniciar").executes(context -> resetTimer(context.getSource())))
                .then(Commands.literal("status").executes(context -> timerStatus(context.getSource())))
                .then(Commands.literal("estado").executes(context -> timerStatus(context.getSource())))
                .then(Commands.literal("show").executes(context -> showTimer(context.getSource())))
                .then(Commands.literal("mostrar").executes(context -> showTimer(context.getSource())))
                .then(Commands.literal("hide").executes(context -> hideTimer(context.getSource())))
                .then(Commands.literal("ocultar").executes(context -> hideTimer(context.getSource())))
                .then(soundNode("sound"))
                .then(soundNode("sonido"))
                .then(Commands.literal("set")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> setTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("establecer")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> setTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("add")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> addTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("agregar")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> addTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> removeTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("quitar")
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> removeTimer(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("help").executes(context -> help(context.getSource())))
                .then(Commands.literal("ayuda").executes(context -> help(context.getSource())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> countdownNode(String literal) {
        return Commands.literal(literal)
                .then(Commands.argument("time", StringArgumentType.word())
                        .executes(context -> startCountdown(context.getSource(), StringArgumentType.getString(context, "time"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> stopwatchNode(String literal) {
        return Commands.literal(literal)
                .executes(context -> startStopwatch(context.getSource(), "0s"))
                .then(Commands.literal("start")
                        .executes(context -> startStopwatch(context.getSource(), "0s"))
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> startStopwatch(context.getSource(), StringArgumentType.getString(context, "time")))))
                .then(Commands.literal("iniciar")
                        .executes(context -> startStopwatch(context.getSource(), "0s"))
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> startStopwatch(context.getSource(), StringArgumentType.getString(context, "time")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> soundNode(String literal) {
        return Commands.literal(literal)
                .executes(context -> soundStatus(context.getSource()))
                .then(Commands.literal("on").executes(context -> setSound(context.getSource(), true)))
                .then(Commands.literal("off").executes(context -> setSound(context.getSource(), false)))
                .then(Commands.literal("si").executes(context -> setSound(context.getSource(), true)))
                .then(Commands.literal("no").executes(context -> setSound(context.getSource(), false)))
                .then(Commands.literal("activar").executes(context -> setSound(context.getSource(), true)))
                .then(Commands.literal("desactivar").executes(context -> setSound(context.getSource(), false)));
    }

    private static int startCountdown(CommandSourceStack source, String input) {
        Integer seconds = parse(source, input, false);
        if (seconds == null) return 0;
        if (!GlobalTimerService.startCountdown(source.getServer(), seconds)) {
            source.sendFailure(TimerMessages.error("No se pudo iniciar la cuenta regresiva."));
            return 0;
        }
        return 1;
    }

    private static int startStopwatch(CommandSourceStack source, String input) {
        Integer seconds = parse(source, input, true);
        if (seconds == null) return 0;
        if (!GlobalTimerService.startStopwatch(source.getServer(), seconds)) {
            source.sendFailure(TimerMessages.error("No se pudo iniciar el cronómetro."));
            return 0;
        }
        return 1;
    }

    private static int pauseTimer(CommandSourceStack source) {
        if (!GlobalTimerService.pause(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay un timer RUNNING para pausar."));
            return 0;
        }
        return 1;
    }

    private static int resumeTimer(CommandSourceStack source) {
        if (!GlobalTimerService.resume(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay un timer PAUSED para reanudar."));
            return 0;
        }
        return 1;
    }

    private static int stopTimer(CommandSourceStack source) {
        if (!GlobalTimerService.stop(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay ningún timer para detener."));
            return 0;
        }
        return 1;
    }

    private static int resetTimer(CommandSourceStack source) {
        if (!GlobalTimerService.reset(source.getServer())) {
            source.sendFailure(TimerMessages.error("No había ningún timer activo; el HUD igualmente quedó limpio."));
            return 0;
        }
        return 1;
    }

    private static int setTimer(CommandSourceStack source, String input) {
        Integer seconds = parse(source, input, true);
        if (seconds == null) return 0;
        return GlobalTimerService.setSeconds(source.getServer(), seconds) ? 1 : 0;
    }

    private static int addTimer(CommandSourceStack source, String input) {
        Integer seconds = parse(source, input, false);
        if (seconds == null) return 0;
        if (!GlobalTimerService.addSeconds(source.getServer(), seconds)) {
            source.sendFailure(TimerMessages.error("No se pudo añadir tiempo: revisa estado o límite máximo."));
            return 0;
        }
        return 1;
    }

    private static int removeTimer(CommandSourceStack source, String input) {
        Integer seconds = parse(source, input, false);
        if (seconds == null) return 0;
        if (!GlobalTimerService.removeSeconds(source.getServer(), seconds)) {
            source.sendFailure(TimerMessages.error("No se pudo retirar tiempo: no hay timer activo."));
            return 0;
        }
        return 1;
    }

    private static int showTimer(CommandSourceStack source) {
        if (!GlobalTimerService.show(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay timer para mostrar."));
            return 0;
        }
        return 1;
    }

    private static int hideTimer(CommandSourceStack source) {
        GlobalTimerService.hide(source.getServer());
        return 1;
    }

    private static int setSound(CommandSourceStack source, boolean enabled) {
        return GlobalTimerService.setSoundEnabled(source.getServer(), enabled) ? 1 : 0;
    }

    private static int soundStatus(CommandSourceStack source) {
        source.sendSuccess(() -> TimerMessages.info(
                "Sonido del timer: " + (GlobalTimerService.isSoundEnabled() ? "ACTIVADO" : "DESACTIVADO") + "."
        ), false);
        return 1;
    }

    private static int timerStatus(CommandSourceStack source) {
        Component status = GlobalTimerService.isActive()
                ? TimerMessages.info(GlobalTimerService.statusText())
                : TimerMessages.warning(GlobalTimerService.statusText());
        source.sendSuccess(() -> status, false);
        return 1;
    }

    private static int help(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("§dMystrix Timer §7(OP)"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer countdown|cuentaatras <10m|01:30|90s> §8- cuenta regresiva"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer stopwatch|cronometro [start|iniciar] [tiempo] §8- cronómetro ascendente"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer pause|pausa | resume|reanudar | stop|detener"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer reset|reiniciar | status|estado"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer set|establecer / add|agregar / remove|quitar <tiempo>"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer show|mostrar / hide|ocultar §8- solo HUD"), false);
        source.sendSuccess(() -> Component.literal("§f/mystrix timer sound|sonido <on|off|si|no> §8- sonido opcional; por defecto OFF"), false);
        source.sendSuccess(() -> Component.literal("§8También disponible bajo /mystrixcore timer ..."), false);
        return 1;
    }

    private static Integer parse(CommandSourceStack source, String input, boolean allowZero) {
        if (allowZero && (input.equals("0") || input.equals("0s") || input.equals("00:00"))) return 0;
        try {
            return DurationParser.parseSeconds(input, TimerModule.TIMER_MAX_SECONDS);
        } catch (IllegalArgumentException exception) {
            source.sendFailure(TimerMessages.error(exception.getMessage()));
            return null;
        }
    }
}

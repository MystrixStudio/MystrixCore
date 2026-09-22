package com.mystrixcore.timer.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mystrixcore.timer.TimerModule;
import com.mystrixcore.timer.service.GlobalTimerService;
import com.mystrixcore.timer.util.DurationParser;
import com.mystrixcore.timer.util.TimerMessages;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class TimerCommand {
    private TimerCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("addicional")
                .requires(source -> source.hasPermission(TimerModule.OPERATOR_PERMISSION_LEVEL))
                .then(Commands.literal("timer")
                        .executes(context -> timerStatus(context.getSource()))
                        .then(Commands.literal("pause").executes(context -> pauseTimer(context.getSource())))
                        .then(Commands.literal("resume").executes(context -> resumeTimer(context.getSource())))
                        .then(Commands.literal("stop").executes(context -> stopTimer(context.getSource())))
                        .then(Commands.literal("status").executes(context -> timerStatus(context.getSource())))
                        .then(Commands.argument("time", StringArgumentType.word())
                                .executes(context -> startTimer(context.getSource(), StringArgumentType.getString(context, "time"))))));
    }

    private static int startTimer(CommandSourceStack source, String input) {
        final int seconds;
        try {
            seconds = DurationParser.parseSeconds(input, TimerModule.TIMER_MAX_SECONDS);
        } catch (IllegalArgumentException exception) {
            source.sendFailure(TimerMessages.error(exception.getMessage()));
            return 0;
        }
        GlobalTimerService.start(source.getServer(), seconds);
        return 1;
    }

    private static int pauseTimer(CommandSourceStack source) {
        if (!GlobalTimerService.pause(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay un temporizador en ejecución para pausar."));
            return 0;
        }
        return 1;
    }

    private static int resumeTimer(CommandSourceStack source) {
        if (!GlobalTimerService.resume(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay un temporizador pausado para reanudar."));
            return 0;
        }
        return 1;
    }

    private static int stopTimer(CommandSourceStack source) {
        if (!GlobalTimerService.stop(source.getServer())) {
            source.sendFailure(TimerMessages.error("No hay ningún temporizador activo."));
            return 0;
        }
        return 1;
    }

    private static int timerStatus(CommandSourceStack source) {
        Component status = GlobalTimerService.isActive()
                ? TimerMessages.info(GlobalTimerService.statusText())
                : TimerMessages.warning(GlobalTimerService.statusText());
        source.sendSuccess(() -> status, false);
        return 1;
    }
}

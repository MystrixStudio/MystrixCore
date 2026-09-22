package com.mystrixcore.timer.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class TimerMessages {
    private static final String PREFIX_TEXT = "[Mystrix] ";

    private TimerMessages() {
    }

    public static MutableComponent prefix() {
        return Component.literal(PREFIX_TEXT).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD);
    }

    public static Component info(String text) {
        return prefix().append(Component.literal(text).withStyle(ChatFormatting.AQUA));
    }

    public static Component success(String text) {
        return prefix().append(Component.literal(text).withStyle(ChatFormatting.GREEN));
    }

    public static Component warning(String text) {
        return prefix().append(Component.literal(text).withStyle(ChatFormatting.YELLOW));
    }

    public static Component error(String text) {
        return prefix().append(Component.literal(text).withStyle(ChatFormatting.RED));
    }
}

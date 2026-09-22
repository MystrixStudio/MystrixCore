package com.mystrixcore.timer.registry;

import com.mystrixcore.MystrixCore;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class TimerSounds {
    public static final SoundEvent COUNTDOWN_NORMAL = SoundEvent.createVariableRangeEvent(MystrixCore.id("countdown_normal"));
    public static final SoundEvent COUNTDOWN_WARNING = SoundEvent.createVariableRangeEvent(MystrixCore.id("countdown_warning"));
    public static final SoundEvent COUNTDOWN_FINAL = SoundEvent.createVariableRangeEvent(MystrixCore.id("countdown_final"));

    private TimerSounds() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.SOUND_EVENT, MystrixCore.id("countdown_normal"), COUNTDOWN_NORMAL);
        Registry.register(BuiltInRegistries.SOUND_EVENT, MystrixCore.id("countdown_warning"), COUNTDOWN_WARNING);
        Registry.register(BuiltInRegistries.SOUND_EVENT, MystrixCore.id("countdown_final"), COUNTDOWN_FINAL);
    }
}

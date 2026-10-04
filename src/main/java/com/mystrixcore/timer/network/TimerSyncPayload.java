package com.mystrixcore.timer.network;

import com.mystrixcore.MystrixCore;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Global timer HUD state. The integer value is a displayed second counter:
 * countdown modes count down, stopwatch modes count up and stopped modes stay fixed.
 */
public record TimerSyncPayload(DisplayState state, int secondsRemaining, SoundCue soundCue)
        implements CustomPacketPayload {

    public static final Type<TimerSyncPayload> TYPE = new Type<>(MystrixCore.id("timer_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TimerSyncPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeEnum(payload.state);
                buffer.writeVarInt(Math.max(0, payload.secondsRemaining));
                buffer.writeEnum(payload.soundCue);
            },
            buffer -> new TimerSyncPayload(
                    buffer.readEnum(DisplayState.class),
                    Math.max(0, buffer.readVarInt()),
                    buffer.readEnum(SoundCue.class)
            )
    );

    public TimerSyncPayload {
        if (state == null) state = DisplayState.HIDDEN;
        if (soundCue == null) soundCue = SoundCue.NONE;
        secondsRemaining = Math.max(0, secondsRemaining);
    }

    public static TimerSyncPayload hidden() {
        return new TimerSyncPayload(DisplayState.HIDDEN, 0, SoundCue.NONE);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public enum DisplayState {
        HIDDEN,
        RUNNING,
        PAUSED,
        COUNTDOWN_STOPPED,
        STOPWATCH_RUNNING,
        STOPWATCH_PAUSED,
        STOPWATCH_STOPPED,
        FINISHED
    }

    public enum SoundCue {
        NONE,
        NORMAL,
        WARNING,
        FINAL
    }
}

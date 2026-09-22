package com.mystrixcore.timer.network;

import com.mystrixcore.MystrixCore;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client view of one named/scoped timer.
 *
 * <p>This payload is intentionally separate from the legacy global timer payload so existing
 * MystrixCore integrations keep working. A client can receive one global timer plus one scoped
 * timer; the HUD renderer gives scoped timers visual priority while the player belongs to them.</p>
 */
public record ScopedTimerSyncPayload(
        String timerId,
        TimerSyncPayload.DisplayState state,
        int secondsRemaining,
        TimerSyncPayload.SoundCue soundCue
) implements CustomPacketPayload {

    public static final Type<ScopedTimerSyncPayload> TYPE = new Type<>(MystrixCore.id("scoped_timer_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScopedTimerSyncPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeUtf(payload.timerId, 128);
                buffer.writeEnum(payload.state);
                buffer.writeVarInt(Math.max(0, payload.secondsRemaining));
                buffer.writeEnum(payload.soundCue);
            },
            buffer -> new ScopedTimerSyncPayload(
                    buffer.readUtf(128),
                    buffer.readEnum(TimerSyncPayload.DisplayState.class),
                    Math.max(0, buffer.readVarInt()),
                    buffer.readEnum(TimerSyncPayload.SoundCue.class)
            )
    );

    public ScopedTimerSyncPayload {
        if (timerId == null) timerId = "";
        timerId = timerId.trim();
        if (timerId.length() > 128) timerId = timerId.substring(0, 128);
        if (state == null) state = TimerSyncPayload.DisplayState.HIDDEN;
        if (soundCue == null) soundCue = TimerSyncPayload.SoundCue.NONE;
        secondsRemaining = Math.max(0, secondsRemaining);
    }

    public static ScopedTimerSyncPayload hidden(String timerId) {
        return new ScopedTimerSyncPayload(timerId, TimerSyncPayload.DisplayState.HIDDEN, 0, TimerSyncPayload.SoundCue.NONE);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

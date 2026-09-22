package com.mystrixcore.network

import com.mystrixcore.MystrixCore
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload

private const val MAX_ACTION = 128
private const val MAX_JSON = 262_144

data class CoreS2CPayload(val action: String, val json: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<CoreS2CPayload> = TYPE

    companion object {
        @JvmField val TYPE = CustomPacketPayload.Type<CoreS2CPayload>(MystrixCore.id("s2c"))
        @JvmField val CODEC: StreamCodec<RegistryFriendlyByteBuf, CoreS2CPayload> = StreamCodec.of(
            { buf, payload ->
                buf.writeUtf(payload.action, MAX_ACTION)
                buf.writeUtf(payload.json, MAX_JSON)
            },
            { buf -> CoreS2CPayload(buf.readUtf(MAX_ACTION), buf.readUtf(MAX_JSON)) }
        )
    }
}

data class CoreC2SPayload(val action: String, val json: String) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<CoreC2SPayload> = TYPE

    companion object {
        @JvmField val TYPE = CustomPacketPayload.Type<CoreC2SPayload>(MystrixCore.id("c2s"))
        @JvmField val CODEC: StreamCodec<RegistryFriendlyByteBuf, CoreC2SPayload> = StreamCodec.of(
            { buf, payload ->
                buf.writeUtf(payload.action, MAX_ACTION)
                buf.writeUtf(payload.json, MAX_JSON)
            },
            { buf -> CoreC2SPayload(buf.readUtf(MAX_ACTION), buf.readUtf(MAX_JSON)) }
        )
    }
}

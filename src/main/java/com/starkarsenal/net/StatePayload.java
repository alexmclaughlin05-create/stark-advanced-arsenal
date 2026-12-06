package com.starkarsenal.net;

import com.starkarsenal.StarkArsenal;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** data: [selWeapon, selAbility, hover, shieldTicks, overdriveTicks, wcd0..3, acd0..3] (cooldowns in ticks left). */
public record StatePayload(List<Integer> data) implements CustomPacketPayload {
    public static final Type<StatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StarkArsenal.MODID, "state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.<ByteBuf, Integer>list().apply(ByteBufCodecs.VAR_INT), StatePayload::data,
            StatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

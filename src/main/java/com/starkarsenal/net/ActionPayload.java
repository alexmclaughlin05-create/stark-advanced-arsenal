package com.starkarsenal.net;

import com.starkarsenal.StarkArsenal;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** type: 0 select weapon, 1 select ability, 2 fire weapon, 3 use ability. phase for fire: 0 press, 1 release. */
public record ActionPayload(int kind, int index, int phase, List<Integer> targets) implements CustomPacketPayload {
    public static final Type<ActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(StarkArsenal.MODID, "action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ActionPayload::kind,
            ByteBufCodecs.VAR_INT, ActionPayload::index,
            ByteBufCodecs.VAR_INT, ActionPayload::phase,
            ByteBufCodecs.<ByteBuf, Integer>list().apply(ByteBufCodecs.VAR_INT), ActionPayload::targets,
            ActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

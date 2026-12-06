package com.starkarsenal.net;

import com.starkarsenal.StarkArsenal;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A visual effect for clients to draw. type: 0 beam, 1 lightning arc, 2 shockwave, 3 blast, 4 missile trail. */
public record FxPayload(int type, int color, double ax, double ay, double az, double bx, double by, double bz, float f)
        implements CustomPacketPayload {
    public static final Type<FxPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(StarkArsenal.MODID, "fx"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FxPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.type);
                buf.writeInt(p.color);
                buf.writeDouble(p.ax);
                buf.writeDouble(p.ay);
                buf.writeDouble(p.az);
                buf.writeDouble(p.bx);
                buf.writeDouble(p.by);
                buf.writeDouble(p.bz);
                buf.writeFloat(p.f);
            },
            buf -> new FxPayload(buf.readByte(), buf.readInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

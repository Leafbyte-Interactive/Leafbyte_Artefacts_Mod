package site.leafbyteinteractive.artefacts.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record SuperExplosionPayload() implements CustomPacketPayload {
    public static final Type<SuperExplosionPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "super_explosion"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SuperExplosionPayload> CODEC =
            StreamCodec.unit(new SuperExplosionPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
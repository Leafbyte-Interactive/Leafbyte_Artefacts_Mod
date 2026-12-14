package site.leafbyteinteractive.artefacts.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record ToggleShieldPayload() implements CustomPacketPayload {
    public static final Type<ToggleShieldPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "toggle_shield"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ToggleShieldPayload> CODEC =
            StreamCodec.unit(new ToggleShieldPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package worldforged.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record TrialCinematicPayload(float targetYaw, float targetPitch, String animation,
                                    int durationTicks, double focusX, double focusY, double focusZ)
        implements CustomPacketPayload {
    public static final Type<TrialCinematicPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath("worldforged", "trial_cinematic"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TrialCinematicPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.FLOAT, TrialCinematicPayload::targetYaw,
                    ByteBufCodecs.FLOAT, TrialCinematicPayload::targetPitch,
                    ByteBufCodecs.STRING_UTF8, TrialCinematicPayload::animation,
                    ByteBufCodecs.VAR_INT, TrialCinematicPayload::durationTicks,
                    ByteBufCodecs.DOUBLE, TrialCinematicPayload::focusX,
                    ByteBufCodecs.DOUBLE, TrialCinematicPayload::focusY,
                    ByteBufCodecs.DOUBLE, TrialCinematicPayload::focusZ,
                    TrialCinematicPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

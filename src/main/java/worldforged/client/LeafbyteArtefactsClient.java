package worldforged.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.model.DefaultedEntityGeoModel;
import worldforged.entity.ModEntities;
import worldforged.entity.TrialBossEntity;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.CameraType;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranimcore.enums.PlayState;
import worldforged.network.TrialCinematicPayload;
import worldforged.network.SuperExplosionPayload;
import worldforged.network.ToggleShieldPayload;

public final class LeafbyteArtefactsClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("worldforged", "artefacts"));
    private static KeyMapping toggleShield;
    private static KeyMapping superExplosion;
    private static final Identifier PLAYER_ANIMATION_LAYER = Identifier.fromNamespaceAndPath("worldforged", "trial_cinematic");
    private static int cinematicPanTicks;
    private static float cinematicStartYaw;
    private static float cinematicStartPitch;
    private static float cinematicTargetYaw;
    private static float cinematicTargetPitch;
    private static String cinematicAnimation = "trial_intro";
    private static CameraType previousCameraType;
    private static int cinematicElapsed;

    @Override
    public void onInitializeClient() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(PLAYER_ANIMATION_LAYER, 1500,
                avatar -> new PlayerAnimationController(avatar,
                        (controller, state, animationSetter) -> PlayState.STOP));
        ClientPlayNetworking.registerGlobalReceiver(TrialCinematicPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().player == null) return;
                    // Begin slightly off-axis, then sweep the camera onto the boss.
                    // This makes the arrival cinematic visible even when the player was
                    // already facing the arena's centre.
                    cinematicTargetYaw = payload.targetYaw();
                    cinematicTargetPitch = payload.targetPitch();
                    cinematicAnimation = payload.animation();
                    if (cinematicAnimation.equals("forging_ritual") || cinematicAnimation.equals("trial_intro")) {
                        if (previousCameraType == null) previousCameraType = context.client().options.getCameraType();
                        context.client().options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    }
                    cinematicElapsed = 0;
                    cinematicStartYaw = cinematicTargetYaw + 32.0F;
                    cinematicStartPitch = Mth.clamp(cinematicTargetPitch + 9.0F, -80.0F, 80.0F);
                    context.client().player.setYRot(cinematicStartYaw);
                    context.client().player.setXRot(cinematicStartPitch);
                    cinematicPanTicks = Math.max(1, payload.durationTicks());
                    var layer = PlayerAnimationAccess.getPlayerAnimationLayer(
                            context.client().player, PLAYER_ANIMATION_LAYER);
                    if (layer instanceof PlayerAnimationController controller) {
                        controller.triggerAnimation(Identifier.fromNamespaceAndPath("worldforged", cinematicAnimation));
                    }
                }));
        EntityRendererRegistry.register(ModEntities.ARCANIST, context -> new GeoEntityRenderer<TrialBossEntity, LivingEntityRenderState>(context,
                new DefaultedEntityGeoModel<TrialBossEntity>(ModEntities.ARCANIST)));
        EntityRendererRegistry.register(ModEntities.ASTRAL_GUARDIAN, context -> new GeoEntityRenderer<TrialBossEntity, LivingEntityRenderState>(context,
                new DefaultedEntityGeoModel<TrialBossEntity>(ModEntities.ASTRAL_GUARDIAN)));
        EntityRendererRegistry.register(ModEntities.FORGEMASTER, context -> new GeoEntityRenderer<TrialBossEntity, LivingEntityRenderState>(context,
                new DefaultedEntityGeoModel<TrialBossEntity>(ModEntities.FORGEMASTER)));
        toggleShield = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldforged.toggle_shield",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_K,
                CATEGORY));
        superExplosion = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.worldforged.super_explosion",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_J,
                CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (cinematicPanTicks > 0 && client.player != null) {
                cinematicElapsed++;
                float yawOffset = 0.0F;
                // During the forging reveal, let the player visibly look around
                // the altar before the portal transition begins.
                if (cinematicAnimation.equals("forging_ritual")
                        && cinematicElapsed >= 100 && cinematicElapsed <= 128) {
                    float phase = (cinematicElapsed - 100) / 28.0F;
                    yawOffset = Mth.sin(phase * Mth.PI * 2.0F) * 24.0F;
                }
                float desiredYaw = cinematicTargetYaw + yawOffset;
                client.player.setYRot(Mth.rotLerp(0.12F, client.player.getYRot(), desiredYaw));
                client.player.setXRot(Mth.lerp(0.12F, client.player.getXRot(), cinematicTargetPitch));
                cinematicPanTicks--;
                if (cinematicPanTicks == 0 && previousCameraType != null) {
                    client.options.setCameraType(previousCameraType);
                    previousCameraType = null;
                }
            }
            while (toggleShield.consumeClick()) {
                if (client.player != null && client.getConnection() != null) {
                    ClientPlayNetworking.send(new ToggleShieldPayload());
                }
            }
            while (superExplosion.consumeClick()) {
                if (client.player != null && client.getConnection() != null) {
                    ClientPlayNetworking.send(new SuperExplosionPayload());
                }
            }
        });
    }
}

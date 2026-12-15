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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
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
    private static double cinematicFocusX, cinematicFocusY, cinematicFocusZ;
    private static Entity cinematicCamera;
    private static Entity previousCameraEntity;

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
                    cinematicFocusX = payload.focusX();
                    cinematicFocusY = payload.focusY();
                    cinematicFocusZ = payload.focusZ();
                    cinematicElapsed = 0;
                    if (context.client().level != null) {
                        if (previousCameraEntity == null) previousCameraEntity = context.client().getCameraEntity();
                        if (cinematicCamera != null) cinematicCamera.discard();
                        cinematicCamera = EntityTypes.ARMOR_STAND.create(
                                context.client().level, EntitySpawnReason.TRIGGERED);
                        if (cinematicCamera != null) {
                            cinematicCamera.setNoGravity(true);
                            cinematicCamera.setInvisible(true);
                            context.client().setCameraEntity(cinematicCamera);
                        }
                    }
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
            if (cinematicPanTicks > 0 && client.player != null && cinematicCamera != null) {
                cinematicElapsed++;
                double progress = Math.min(1.0, cinematicElapsed / (double) Math.max(1, cinematicPanTicks + cinematicElapsed - 1));
                double eased = progress * progress * (3.0 - 2.0 * progress);
                double focusX = cinematicFocusX;
                double focusY = cinematicFocusY;
                double focusZ = cinematicFocusZ;

                // The forging camera begins wide on the player and altar, circles the
                // converging artefacts, then moves toward the player as the rift opens.
                if (cinematicAnimation.equals("forging_ritual") && progress > 0.78) {
                    double pull = (progress - 0.78) / 0.22;
                    focusX = Mth.lerp((float) pull, cinematicFocusX, client.player.getX());
                    focusY = Mth.lerp((float) pull, cinematicFocusY, client.player.getY() + 1.0);
                    focusZ = Mth.lerp((float) pull, cinematicFocusZ, client.player.getZ());
                }

                double angle;
                double radius;
                double height;
                if (cinematicAnimation.equals("forging_ritual")) {
                    angle = -1.25 + eased * Math.PI * 1.45;
                    radius = 5.8 - eased * 1.8;
                    height = 2.3 + Math.sin(progress * Math.PI) * 0.7;
                } else if (cinematicAnimation.equals("trial_intro")) {
                    angle = -1.0 + eased * Math.PI * 1.15;
                    radius = 7.2 - eased * 1.0;
                    height = 2.5 + Math.sin(progress * Math.PI) * 1.0;
                } else {
                    angle = -0.8 + eased * Math.PI * 0.85;
                    radius = 3.8 - eased * 0.8;
                    height = 1.6 + Math.sin(progress * Math.PI) * 0.5;
                }

                double camX = focusX + Math.cos(angle) * radius;
                double camY = focusY + height;
                double camZ = focusZ + Math.sin(angle) * radius;
                cinematicCamera.setPos(camX, camY, camZ);
                double dx = focusX - camX;
                double dy = focusY - camY;
                double dz = focusZ - camZ;
                float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                cinematicCamera.setYRot(yaw);
                cinematicCamera.setXRot(pitch);

                cinematicPanTicks--;
                if (cinematicPanTicks <= 0) {
                    if (previousCameraEntity != null) client.setCameraEntity(previousCameraEntity);
                    if (cinematicCamera != null) cinematicCamera.discard();
                    cinematicCamera = null;
                    previousCameraEntity = null;
                }
            } else if (cinematicPanTicks > 0 && client.player == null) {
                cinematicPanTicks = 0;
                cinematicCamera = null;
                previousCameraEntity = null;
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

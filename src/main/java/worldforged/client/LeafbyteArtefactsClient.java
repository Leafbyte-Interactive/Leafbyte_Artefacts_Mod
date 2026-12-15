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
import net.minecraft.resources.Identifier;
import worldforged.network.SuperExplosionPayload;
import worldforged.network.ToggleShieldPayload;
import worldforged.network.TrialCinematicPayload;

public final class LeafbyteArtefactsClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("worldforged", "artefacts"));
    private static KeyMapping toggleShield;
    private static KeyMapping superExplosion;
    private static float cutsceneStartYaw;
    private static float cutsceneStartPitch;
    private static float cutsceneTargetYaw;
    private static float cutsceneTargetPitch;
    private static int cutsceneTicks;
    private static int cutsceneDuration;

    @Override
    public void onInitializeClient() {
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

        ClientPlayNetworking.registerGlobalReceiver(TrialCinematicPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().player == null
                            || !payload.animation().equals("pedestal_pickup")) return;
                    cutsceneStartYaw = context.client().player.getYRot();
                    cutsceneStartPitch = context.client().player.getXRot();
                    cutsceneTargetYaw = payload.targetYaw();
                    cutsceneTargetPitch = payload.targetPitch();
                    cutsceneDuration = Math.max(1, payload.durationTicks());
                    cutsceneTicks = cutsceneDuration;
                }));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player != null && cutsceneTicks > 0) {
                int elapsed = cutsceneDuration - cutsceneTicks + 1;
                float t = Math.min(1.0F, elapsed / (float) cutsceneDuration);
                float eased = t * t * (3.0F - 2.0F * t);
                float yawDelta = net.minecraft.util.Mth.wrapDegrees(cutsceneTargetYaw - cutsceneStartYaw);
                client.player.setYRot(cutsceneStartYaw + yawDelta * eased);
                client.player.setXRot(cutsceneStartPitch
                        + (cutsceneTargetPitch - cutsceneStartPitch) * eased);
                cutsceneTicks--;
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

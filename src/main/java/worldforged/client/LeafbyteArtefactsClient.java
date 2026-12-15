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
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranimcore.enums.PlayState;
import worldforged.network.SuperExplosionPayload;
import worldforged.network.ToggleShieldPayload;
import worldforged.network.TrialCinematicPayload;

public final class LeafbyteArtefactsClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath("worldforged", "artefacts"));
    private static KeyMapping toggleShield;
    private static KeyMapping superExplosion;
    private static final Identifier PLAYER_ANIMATION_LAYER = Identifier.fromNamespaceAndPath("worldforged", "trial_cinematic");

    @Override
    public void onInitializeClient() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(PLAYER_ANIMATION_LAYER, 1500,
                avatar -> new PlayerAnimationController(avatar,
                        (controller, state, animationSetter) -> PlayState.STOP));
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
                    if (context.client().player == null) return;
                    PlayerAnimationController controller = (PlayerAnimationController)
                            PlayerAnimationAccess.getPlayerAnimationLayer(
                                    context.client().player, PLAYER_ANIMATION_LAYER);
                    if (controller != null) {
                        controller.triggerAnimation(Identifier.fromNamespaceAndPath(
                                "worldforged", payload.animation()));
                    }
                }));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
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

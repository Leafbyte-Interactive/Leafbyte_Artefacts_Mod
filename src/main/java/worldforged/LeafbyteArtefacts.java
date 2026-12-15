package worldforged;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.InteractionResult;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import worldforged.block.ModBlocks;
import worldforged.command.WorldforgedCommands;
import worldforged.item.ModItems;
import worldforged.entity.ModEntities;
import worldforged.network.SuperExplosionPayload;
import worldforged.network.ToggleShieldPayload;
import worldforged.network.TrialCinematicPayload;
import worldforged.system.AnvilFusionAnimation;
import worldforged.system.BossTrialManager;
import worldforged.system.CrownHandler;
import worldforged.system.StaffHandler;
import worldforged.worldgen.WorldforgedSanctuary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LeafbyteArtefacts implements ModInitializer {
    public static final String MOD_ID = "worldforged";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final CrownHandler crownHandler = new CrownHandler();
    private final StaffHandler staffHandler = new StaffHandler();

    @Override
    public void onInitialize() {
        ModBlocks.initialize();
        ModItems.initialize();
        ModEntities.initialize();
        WorldforgedSanctuary.register();
        WorldforgedCommands.register();

        PayloadTypeRegistry.serverboundPlay().register(
                ToggleShieldPayload.TYPE, ToggleShieldPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                SuperExplosionPayload.TYPE, SuperExplosionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                TrialCinematicPayload.TYPE, TrialCinematicPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(ToggleShieldPayload.TYPE, (payload, context) -> {
            var player = context.player();
            boolean wearingCrown = player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.CROWN);
            boolean wieldingAetherion = player.getMainHandItem().is(ModItems.SUPER_STAFF)
                    || player.getOffhandItem().is(ModItems.SUPER_STAFF);
            if (!wearingCrown && !wieldingAetherion) {
                player.sendSystemMessage(Component.literal("You must wear the Crown or hold Aetherium."));
                return;
            }
            boolean enabled = CrownHandler.toggleLightningShield(player);
            player.sendSystemMessage(Component.literal(
                    "Lightning Shield " + (enabled ? "enabled" : "disabled") + "."));
        });

        ServerPlayNetworking.registerGlobalReceiver(SuperExplosionPayload.TYPE, (payload, context) -> {
            StaffHandler.superExplosion(context.player());
        });

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                !BossTrialManager.isProtectedArenaBlock(world, pos));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (BossTrialManager.isProtectedArenaBlock(world, hit.getBlockPos())
                    && player.getItemInHand(hand).getItem() instanceof net.minecraft.world.item.BlockItem) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
        LOGGER.info("The Worldforged initialised for Minecraft 26.3.");
    }

    private void onServerTick(MinecraftServer server) {
        AnvilFusionAnimation.tick(server);
        BossTrialManager.tick(server);
        crownHandler.tick(server);
        staffHandler.tick(server);
    }
}
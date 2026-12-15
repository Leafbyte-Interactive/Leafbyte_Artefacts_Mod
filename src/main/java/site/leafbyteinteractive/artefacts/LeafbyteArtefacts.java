package site.leafbyteinteractive.artefacts;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import site.leafbyteinteractive.artefacts.block.ModBlocks;
import site.leafbyteinteractive.artefacts.item.ModItems;
import site.leafbyteinteractive.artefacts.network.SuperExplosionPayload;
import site.leafbyteinteractive.artefacts.network.ToggleShieldPayload;
import site.leafbyteinteractive.artefacts.system.AnvilFusionAnimation;
import site.leafbyteinteractive.artefacts.system.CrownHandler;
import site.leafbyteinteractive.artefacts.system.StaffHandler;
import site.leafbyteinteractive.artefacts.worldgen.WorldforgedSanctuary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LeafbyteArtefacts implements ModInitializer {
    public static final String MOD_ID = "leafbyte_artefacts";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final CrownHandler crownHandler = new CrownHandler();
    private final StaffHandler staffHandler = new StaffHandler();

    @Override
    public void onInitialize() {
        ModBlocks.initialize();
        ModItems.initialize();
        WorldforgedSanctuary.register();

        PayloadTypeRegistry.serverboundPlay().register(
                ToggleShieldPayload.TYPE, ToggleShieldPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                SuperExplosionPayload.TYPE, SuperExplosionPayload.CODEC);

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

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
        LOGGER.info("The Worldforged initialised for Minecraft 26.3.");
    }

    private void onServerTick(MinecraftServer server) {
        AnvilFusionAnimation.tick(server);
        crownHandler.tick(server);
        staffHandler.tick(server);
    }
}
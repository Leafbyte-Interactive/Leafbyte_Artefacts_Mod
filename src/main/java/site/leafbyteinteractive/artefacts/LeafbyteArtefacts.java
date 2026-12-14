package site.leafbyteinteractive.artefacts;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import site.leafbyteinteractive.artefacts.block.ModBlocks;
import site.leafbyteinteractive.artefacts.item.ModItems;
import site.leafbyteinteractive.artefacts.system.CrownHandler;
import site.leafbyteinteractive.artefacts.system.StaffHandler;

public final class LeafbyteArtefacts implements ModInitializer {
    public static final String MOD_ID = "leafbyte_artefacts";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private final CrownHandler crownHandler = new CrownHandler();
    private final StaffHandler staffHandler = new StaffHandler();

    @Override
    public void onInitialize() {
        ModBlocks.initialize();
        ModItems.initialize();

        ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
        LOGGER.info("Leafbyte Interactive Artefacts initialised for Minecraft 26.3.");
    }

    private void onServerTick(MinecraftServer server) {
        crownHandler.tick(server);
        staffHandler.tick(server);
    }
}
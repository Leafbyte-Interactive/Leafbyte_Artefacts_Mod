package site.leafbyteinteractive.artefacts.worldgen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import site.leafbyteinteractive.artefacts.block.ModBlocks;\nimport org.slf4j.Logger;\nimport org.slf4j.LoggerFactory;

/**
 * Creates the one-time Worldforged Sanctuary in the Overworld.
 * Its completion flag is stored in the world's saved data, not in chunk state.
 */
public final class WorldforgedSanctuary {
    private static final Logger LOGGER = LoggerFactory.getLogger("leafbyte_artefacts/worldforged_sanctuary");\n    private static final int RADIUS = 13;
    private static final Codec<GenerationState> CODEC = Codec.BOOL.fieldOf("generated").codec()
            .xmap(GenerationState::new, state -> state.generated);

    private static final SavedDataType<GenerationState> STATE_TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "worldforged_sanctuary"),
            GenerationState::new,
            CODEC,
            null
    );

    private WorldforgedSanctuary() {}

    public static void register() {
        // Wait until the server has had time to initialise its spawn chunks.
        // SERVER_STARTED fires before those chunks are guaranteed to have terrain heightmaps.
        int[] ticks = {0};
        boolean[] finished = {false};
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (finished[0]) return;
            ticks[0]++;
            if (ticks[0] < 40 || ticks[0] % 200 != 0) return;

            ServerLevel level = server.overworld();
            GenerationState state = level.getDataStorage().computeIfAbsent(STATE_TYPE);
            if (state.generated) {
                finished[0] = true;
                return;
            }

            BlockPos spawn = level.getRespawnData().pos();
            BlockPos site = findFlatSite(level, spawn);
            if (site == null) {
                LOGGER.warn("No suitable flat 27x27 site found near world spawn yet; will retry.");
                return;
            }

            generate(level, site);
            state.generated = true;
            state.setDirty();
            finished[0] = true;
            LOGGER.info("Generated the Worldforged Sanctuary at {}.", site);
        });
    }


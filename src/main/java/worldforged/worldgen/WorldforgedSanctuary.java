package worldforged.worldgen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


/**
 * Places the Crown, Staff and temporary Forge once in the Overworld.
 * Each landmark has its own saved completion bit, so a missing template can
 * be added later and retried without duplicating landmarks already placed.
 */
public final class WorldforgedSanctuary {
    private static final Logger LOGGER = LoggerFactory.getLogger("worldforged/landmarks");
    private static final int LANDMARK_DISTANCE = 2500;
    private static final int FLAT_SEARCH_RADIUS = 128;
    private static final int FLAT_SEARCH_STEP = 4;
    private static final int MAX_TERRAIN_VARIATION = 2;
    private static final int FORGE_BIT = 1;
    private static final int CROWN_BIT = 2;
    private static final int STAFF_BIT = 4;

    private static final Codec<GenerationState> CODEC = Codec.INT.fieldOf("generated_mask").codec()
            .xmap(GenerationState::new, state -> state.generatedMask);

    // A new saved-data key intentionally avoids the old single-sanctuary flag.
    private static final SavedDataType<GenerationState> STATE_TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("worldforged", "worldforged_landmarks_v3"),
            GenerationState::new,
            CODEC,
            null
    );

    private WorldforgedSanctuary() {}

    public static void register() {
        int[] ticks = {0};
        boolean[] finished = {false};
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (finished[0]) return;
            ticks[0]++;
            if (ticks[0] < 40 || ticks[0] % 200 != 0) return;

            ServerLevel level = server.overworld();
            GenerationState state = level.getDataStorage().computeIfAbsent(STATE_TYPE);
            if (state.allGenerated()) {
                finished[0] = true;
                return;
            }

            BlockPos spawn = level.getRespawnData().pos();
            int spawnX = spawn.getX();
            int spawnZ = spawn.getZ();

            if (!state.has(FORGE_BIT)) {
                if (placeTemplate(level, "forge", spawnX, spawnZ)) {
                    state.mark(FORGE_BIT);
                    state.setDirty();
                }
            }

            if (!state.has(CROWN_BIT)) {
                if (placeTemplate(level, "crown", spawnX + LANDMARK_DISTANCE, spawnZ)) {
                    state.mark(CROWN_BIT);
                    state.setDirty();
                }
            }

            if (!state.has(STAFF_BIT)) {
                if (placeTemplate(level, "staff", spawnX - LANDMARK_DISTANCE, spawnZ)) {
                    state.mark(STAFF_BIT);
                    state.setDirty();
                }
            }

            if (state.allGenerated()) {
                finished[0] = true;
                LOGGER.info("All Worldforged landmarks have been generated.");
            }
        });
    }

    private static boolean placeTemplate(ServerLevel level, String name, int centerX, int centerZ) {
        Identifier id = Identifier.fromNamespaceAndPath("worldforged", name);
        // getOrCreate() loads the NBT resource from data/<namespace>/structure/.
        StructureTemplate template = level.getStructureTemplateManager().getOrCreate(id);
        if (template == null) {
            LOGGER.warn("Worldforged structure template {} could not be loaded; it will be retried.", id);
            return false;
        }
        var size = template.getSize();
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            LOGGER.error("Worldforged structure template {} has invalid dimensions: {}.", id, size);
            return false;
        }

        // Find a flat patch beneath the entire footprint instead of sampling
        // only the target centre. Heightmap values point to the first air block,
        // so the template's bottom layer sits on the ground at maxSurfaceY - 1.
        BlockPos origin = findFlatPlacement(level, centerX, centerZ, size.getX(), size.getZ());
        if (origin == null) {
            LOGGER.warn("No sufficiently flat surface found for Worldforged structure {} near ({}, {}); it will be retried.", id, centerX, centerZ);
            return false;
        }

        int minChunkX = originX >> 4;
        int maxChunkX = (originX + size.getX() - 1) >> 4;
        int minChunkZ = originZ >> 4;
        int maxChunkZ = (originZ + size.getZ() - 1) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                level.getChunk(chunkX, chunkZ);
            }
        }

        boolean placed = template.placeInWorld(
                level,
                origin,
                origin,
                new StructurePlaceSettings().setIgnoreEntities(true).addProcessor(BlockIgnoreProcessor.AIR),
                level.getRandom(),
                Block.UPDATE_ALL
        );
        if (placed) {
            LOGGER.info("Placed Worldforged structure {} at {} (template size {}).", id, origin, size);
        } else {
            LOGGER.warn("Minecraft did not place Worldforged structure {} at {}; it will be retried.", id, origin);
        }
        return placed;
    }


    private static BlockPos findFlatPlacement(ServerLevel level, int targetX, int targetZ, int width, int depth) {
        int bestVariation = Integer.MAX_VALUE;
        int bestDistance = Integer.MAX_VALUE;
        int bestX = targetX - width / 2;
        int bestZ = targetZ - depth / 2;
        int bestSurfaceY = Integer.MIN_VALUE;

        for (int offsetX = -FLAT_SEARCH_RADIUS; offsetX <= FLAT_SEARCH_RADIUS; offsetX += FLAT_SEARCH_STEP) {
            for (int offsetZ = -FLAT_SEARCH_RADIUS; offsetZ <= FLAT_SEARCH_RADIUS; offsetZ += FLAT_SEARCH_STEP) {
                int centerX = targetX + offsetX;
                int centerZ = targetZ + offsetZ;
                int originX = centerX - width / 2;
                int originZ = centerZ - depth / 2;
                int minSurfaceY = Integer.MAX_VALUE;
                int maxSurfaceY = Integer.MIN_VALUE;

                for (int x = 0; x < width; x++) {
                    for (int z = 0; z < depth; z++) {
                        int surfaceY = level.getHeight(
                                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                originX + x,
                                originZ + z
                        );
                        minSurfaceY = Math.min(minSurfaceY, surfaceY);
                        maxSurfaceY = Math.max(maxSurfaceY, surfaceY);
                    }
                }

                int variation = maxSurfaceY - minSurfaceY;
                int distance = offsetX * offsetX + offsetZ * offsetZ;
                if (variation < bestVariation || (variation == bestVariation && distance < bestDistance)) {
                    bestVariation = variation;
                    bestDistance = distance;
                    bestX = originX;
                    bestZ = originZ;
                    bestSurfaceY = maxSurfaceY;
                }
            }
        }

        if (bestVariation > MAX_TERRAIN_VARIATION) {
            return null;
        }
        return new BlockPos(bestX, bestSurfaceY - 1, bestZ);
    }

    private static final class GenerationState extends SavedData {
        private int generatedMask;

        private GenerationState() {
            this(0);
        }

        private GenerationState(int generatedMask) {
            this.generatedMask = generatedMask;
        }

        private boolean has(int bit) {
            return (generatedMask & bit) != 0;
        }

        private void mark(int bit) {
            generatedMask |= bit;
        }

        private boolean allGenerated() {
            return (generatedMask & (FORGE_BIT | CROWN_BIT | STAFF_BIT))
                    == (FORGE_BIT | CROWN_BIT | STAFF_BIT);
        }
    }
}

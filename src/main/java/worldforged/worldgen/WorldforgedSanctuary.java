package worldforged.worldgen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import worldforged.block.ModBlocks;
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
    private static final int FORGE_BIT = 1;
    private static final int CROWN_BIT = 2;
    private static final int STAFF_BIT = 4;

    private static final Codec<GenerationState> CODEC = Codec.INT.fieldOf("generated_mask").codec()
            .xmap(GenerationState::new, state -> state.generatedMask);

    // A new saved-data key intentionally avoids the old single-sanctuary flag.
    private static final SavedDataType<GenerationState> STATE_TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath("worldforged", "worldforged_landmarks"),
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
                generateForge(level, spawnX, spawnZ);
                state.mark(FORGE_BIT);
                state.setDirty();
                LOGGER.info("Generated the temporary Worldforged Forge near world spawn.");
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
        // get() only checks the manager's in-memory cache. getOrCreate()
        // also loads the NBT resource from data/<namespace>/structures/.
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

        // The saved template origin is its minimum corner. Centre the footprint
        // on the target X/Z coordinate, and let the posts sink one block below
        // the local surface so the structures do not hover above the terrain.
        int originX = centerX - size.getX() / 2;
        int originZ = centerZ - size.getZ() / 2;
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centerX, centerZ);
        int originY = surfaceY - 1;
        BlockPos origin = new BlockPos(originX, originY, originZ);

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
                new StructurePlaceSettings(),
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

    /**
     * Temporary central Forge landmark. This is deliberately a placeholder
     * until FORGE.nbt is supplied; it does not contain or consume either item.
     */
    private static void generateForge(ServerLevel level, int centerX, int centerZ) {
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centerX, centerZ);
        int floorY = surfaceY - 1;

        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) > 6) continue;
                Block floor = Math.max(Math.abs(x), Math.abs(z)) == 6
                        ? Blocks.POLISHED_BLACKSTONE_BRICKS
                        : Blocks.DEEPSLATE_TILES;
                place(level, centerX + x, floorY, centerZ + z, floor);
                if (Math.max(Math.abs(x), Math.abs(z)) < 5) {
                    place(level, centerX + x, floorY + 1, centerZ + z, Blocks.AIR);
                }
            }
        }

        for (int i = -4; i <= 4; i++) {
            place(level, centerX + i, floorY, centerZ - 4, Blocks.GILDED_BLACKSTONE);
            place(level, centerX + i, floorY, centerZ + 4, Blocks.GILDED_BLACKSTONE);
            place(level, centerX - 4, floorY, centerZ + i, Blocks.GILDED_BLACKSTONE);
            place(level, centerX + 4, floorY, centerZ + i, Blocks.GILDED_BLACKSTONE);
        }

        for (int x : new int[]{-5, 5}) {
            for (int z : new int[]{-5, 5}) {
                for (int y = 1; y <= 4; y++) {
                    place(level, centerX + x, floorY + y, centerZ + z,
                            y == 4 ? Blocks.GOLD_BLOCK : Blocks.CHISELED_POLISHED_BLACKSTONE);
                }
                place(level, centerX + x, floorY + 5, centerZ + z, Blocks.SOUL_LANTERN);
            }
        }

        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                place(level, centerX + x, floorY + 1, centerZ + z, Blocks.POLISHED_BLACKSTONE);
            }
        }
        place(level, centerX, floorY + 2, centerZ, ModBlocks.FUSION_ALTAR);
        place(level, centerX, floorY + 1, centerZ - 2, Blocks.GOLD_BLOCK);
        place(level, centerX, floorY + 1, centerZ + 2, Blocks.GOLD_BLOCK);
    }

    private static void place(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), Block.UPDATE_ALL);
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

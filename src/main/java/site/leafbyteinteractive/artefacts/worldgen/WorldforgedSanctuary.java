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
import site.leafbyteinteractive.artefacts.block.ModBlocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the one-time Worldforged Sanctuary in the Overworld.
 * Its completion flag is stored in the world's saved data, not in chunk state.
 */
public final class WorldforgedSanctuary {
    private static final Logger LOGGER = LoggerFactory.getLogger("leafbyte_artefacts/worldforged_sanctuary");
    private static final int RADIUS = 13;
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

    /**
     * Searches near world spawn for a naturally flat, dry, solid 27x27 footprint.
     * The entire footprint must have exactly the same surface height. Terrain
     * is not levelled to force a fit.
     */
    private static BlockPos findFlatSite(ServerLevel level, BlockPos spawn) {
        final int searchRadius = 128;
        final int maxHeightVariation = 0;

        // Search outward from spawn, checking the closest candidate areas first.
        for (int radius = 0; radius <= searchRadius; radius += 8) {
            for (int dx = -radius; dx <= radius; dx += 8) {
                for (int dz = -radius; dz <= radius; dz += 8) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;

                    int centerX = spawn.getX() + dx;
                    int centerZ = spawn.getZ() + dz;

                    // Load/generate the chunks first so their heightmaps contain real terrain.
                    int minChunkX = (centerX - RADIUS) >> 4;
                    int maxChunkX = (centerX + RADIUS) >> 4;
                    int minChunkZ = (centerZ - RADIUS) >> 4;
                    int maxChunkZ = (centerZ + RADIUS) >> 4;
                    for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                            level.getChunk(chunkX, chunkZ);
                        }
                    }
                    int minHeight = Integer.MAX_VALUE;
                    int maxHeight = Integer.MIN_VALUE;
                    boolean suitable = true;

                    for (int x = -RADIUS; x <= RADIUS && suitable; x++) {
                        for (int z = -RADIUS; z <= RADIUS; z++) {
                            int surfaceY = level.getHeight(
                                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                                    centerX + x, centerZ + z);
                            minHeight = Math.min(minHeight, surfaceY);
                            maxHeight = Math.max(maxHeight, surfaceY);

                            if (maxHeight - minHeight > maxHeightVariation
                                    || surfaceY <= level.getMinY() + 1
                                    || surfaceY >= level.getMaxY() - 10) {
                                suitable = false;
                                break;
                            }

                            BlockPos surfacePos = new BlockPos(centerX + x, surfaceY - 1, centerZ + z);
                            var surfaceState = level.getBlockState(surfacePos);
                            if (!surfaceState.getFluidState().isEmpty()
                                    || !surfaceState.isFaceSturdy(level, surfacePos, Direction.UP)) {
                                suitable = false;
                                break;
                            }
                        }
                    }

                    if (suitable) return new BlockPos(centerX, maxHeight, centerZ);
                }
            }
        }
        return null;
    }

    private static void generate(ServerLevel level, BlockPos site) {
        int centerX = site.getX();
        int centerZ = site.getZ();
        int floorY = site.getY();

        // Form a solid foundation and clear the courtyard volume.
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                int worldX = centerX + x;
                int worldZ = centerZ + z;
                int terrainTop = level.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) - 1;

                for (int y = terrainTop + 1; y < floorY; y++) {
                    level.setBlock(new BlockPos(worldX, y, worldZ),
                            Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_ALL);
                }
                for (int y = floorY + 1; y <= floorY + 9; y++) {
                    level.setBlock(new BlockPos(worldX, y, worldZ),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }

                Block floor = (Math.abs(x) == RADIUS || Math.abs(z) == RADIUS)
                        ? Blocks.POLISHED_BLACKSTONE_BRICKS : Blocks.DEEPSLATE_TILES;
                level.setBlock(new BlockPos(worldX, floorY, worldZ),
                        floor.defaultBlockState(), Block.UPDATE_ALL);
            }
        }

        // A gold-inlaid ring marks the sanctuary's inner boundary.
        for (int i = -10; i <= 10; i++) {
            place(level, centerX + i, floorY, centerZ - 10, Blocks.GILDED_BLACKSTONE);
            place(level, centerX + i, floorY, centerZ + 10, Blocks.GILDED_BLACKSTONE);
            place(level, centerX - 10, floorY, centerZ + i, Blocks.GILDED_BLACKSTONE);
            place(level, centerX + 10, floorY, centerZ + i, Blocks.GILDED_BLACKSTONE);
        }

        // Four tall corner pylons with luminous caps.
        for (int x : new int[]{-11, 11}) {
            for (int z : new int[]{-11, 11}) {
                for (int y = 1; y <= 6; y++) {
                    place(level, centerX + x, floorY + y, centerZ + z,
                            y == 6 ? Blocks.GOLD_BLOCK : Blocks.CHISELED_POLISHED_BLACKSTONE);
                }
                place(level, centerX + x, floorY + 7, centerZ + z, Blocks.SEA_LANTERN);
                place(level, centerX + x, floorY + 8, centerZ + z, Blocks.AMETHYST_BLOCK);
            }
        }

        // Open side galleries and a monumental entrance arch on the south side.
        for (int y = 1; y <= 4; y++) {
            place(level, centerX - 13, floorY + y, centerZ, Blocks.POLISHED_BLACKSTONE_BRICKS);
            place(level, centerX + 13, floorY + y, centerZ, Blocks.POLISHED_BLACKSTONE_BRICKS);
            if (y <= 3) {
                place(level, centerX - 8, floorY + y, centerZ + 13, Blocks.CHISELED_POLISHED_BLACKSTONE);
                place(level, centerX + 8, floorY + y, centerZ + 13, Blocks.CHISELED_POLISHED_BLACKSTONE);
            }
        }
        for (int x = -8; x <= 8; x++) {
            place(level, centerX + x, floorY + 4, centerZ + 13, Blocks.POLISHED_BLACKSTONE_BRICKS);
        }
        place(level, centerX - 8, floorY + 4, centerZ + 13, Blocks.GOLD_BLOCK);
        place(level, centerX + 8, floorY + 4, centerZ + 13, Blocks.GOLD_BLOCK);

        // A raised, concentric dais. The existing altar and pedestal blocks are used,
        // so their established display behaviour and fusion sequence remain untouched.
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) <= 3) {
                    place(level, centerX + x, floorY + 1, centerZ + z, Blocks.POLISHED_BLACKSTONE);
                }
            }
        }
        for (int i = -4; i <= 4; i++) {
            place(level, centerX + i, floorY + 1, centerZ - 4, Blocks.GOLD_BLOCK);
            place(level, centerX + i, floorY + 1, centerZ + 4, Blocks.GOLD_BLOCK);
            place(level, centerX - 4, floorY + 1, centerZ + i, Blocks.GOLD_BLOCK);
            place(level, centerX + 4, floorY + 1, centerZ + i, Blocks.GOLD_BLOCK);
        }

        // The Crown and Staff are each created once, already displayed on their pedestals.
        place(level, centerX - 5, floorY + 1, centerZ - 2, ModBlocks.CROWN_PEDESTAL);
        place(level, centerX + 5, floorY + 1, centerZ - 2, ModBlocks.STAFF_PEDESTAL);
        place(level, centerX, floorY + 1, centerZ - 2, ModBlocks.FUSION_ALTAR);

        // Crystal lamps flank the central approach.
        for (int z : new int[]{-7, 3, 7}) {
            for (int x : new int[]{-7, 7}) {
                place(level, centerX + x, floorY + 1, centerZ + z, Blocks.CHISELED_QUARTZ_BLOCK);
                place(level, centerX + x, floorY + 2, centerZ + z, Blocks.SEA_LANTERN);
                place(level, centerX + x, floorY + 3, centerZ + z, Blocks.AMETHYST_BLOCK);
            }
        }
    }

    private static void place(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static final class GenerationState extends SavedData {
        private boolean generated;

        private GenerationState() {
            this(false);
        }

        private GenerationState(boolean generated) {
            this.generated = generated;
        }
    }
}

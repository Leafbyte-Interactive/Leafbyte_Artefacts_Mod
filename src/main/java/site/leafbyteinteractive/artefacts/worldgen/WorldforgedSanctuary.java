package site.leafbyteinteractive.artefacts.worldgen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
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

/**
 * Creates the one-time Worldforged Sanctuary in the Overworld.
 * Its completion flag is stored in the world's saved data, not in chunk state.
 */
public final class WorldforgedSanctuary {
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
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerLevel level = server.overworld();
            GenerationState state = level.getDataStorage().computeIfAbsent(STATE_TYPE);
            if (state.generated) return;

            BlockPos site = findFlatSite(level, level.getRespawnData().pos());
            if (site == null) {
                // Leave the flag unset so generation can be retried on a later server start.
                return;
            }

            generate(level, site);
            state.generated = true;
            state.setDirty();
        });
    }

    /**
     * Searches near world spawn for a naturally flat, dry, solid 27x27 footprint.
     * A one-block variation is accepted for minor natural imperfections. Terrain
     * is not levelled to force a fit.
     */
    private static BlockPos findFlatSite(ServerLevel level, BlockPos spawn) {
        final int searchRadius = 128;
        final int maxHeightVariation = 1;

        // Search outward from spawn, checking the closest candidate areas first.
        for (int radius = 0; radius <= searchRadius; radius += 8) {
            for (int dx = -radius; dx <= radius; dx += 8) {
                for (int dz = -radius; dz <= radius; dz += 8) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;

                    int centerX = spawn.getX() + dx;
                    int centerZ = spawn.getZ() + dz;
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

package site.leafbyteinteractive.artefacts.worldgen;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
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
            CODEC
    );

    private WorldforgedSanctuary() {}

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerLevel level = server.overworld();
            GenerationState state = level.getDataStorage().computeIfAbsent(STATE_TYPE);
            if (state.generated) return;

            generate(level);
            state.generated = true;
            state.setDirty();
        });
    }

    private static void generate(ServerLevel level) {
        BlockPos originalSpawn = level.getSharedSpawnPos();
        int centerX = originalSpawn.getX();
        int centerZ = originalSpawn.getZ();

        // Find a common platform height for the entire sanctuary footprint.
        int floorY = level.getMinY() + 8;
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                floorY = Math.max(floorY, level.getHeight(
                        Heightmap.Types.WORLD_SURFACE, centerX + x, centerZ + z));
            }
        }
        floorY = Math.min(floorY, level.getMaxY() - 12);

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
                    place(level, centerX + x, floorY + 1, centerZ + z,
                            Blocks.POLISHED_BLACKSTONE.defaultBlockState().getBlock());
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

        // Keep the world spawn inside the sanctuary, facing the artefacts.
        level.setDefaultSpawnPos(new BlockPos(centerX, floorY + 1, centerZ + 5), 180.0F);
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

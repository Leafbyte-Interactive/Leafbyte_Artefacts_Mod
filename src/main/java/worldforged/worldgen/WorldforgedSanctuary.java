package worldforged.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;


/**
 * Places the Crown, Staff and temporary Forge once in the Overworld.
 * Each landmark has its own saved completion bit, so a missing template can
 * be added later and retried without duplicating landmarks already placed.
 */
public final class WorldforgedSanctuary {
    private static final Logger LOGGER = LoggerFactory.getLogger("worldforged/landmarks");
    private static final int LANDMARK_DISTANCE = 2500;
    private static final int SURFACE_SEARCH_RADIUS = 128;
    private static final int SURFACE_SEARCH_STEP = 16;
    private static final int TERRAIN_SAMPLE_STEP = 8;
    private static final int MAX_PREFERRED_TERRAIN_VARIATION = 5;
    private static final int FORGE_BIT = 1;
    private static final int CROWN_BIT = 2;
    private static final int STAFF_BIT = 4;

    private static final Codec<List<Integer>> POSITION_CODEC = Codec.INT.listOf();
    private static final Codec<GenerationState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("generated_mask").forGetter(state -> state.generatedMask),
            POSITION_CODEC.optionalFieldOf("forge_position", List.of())
                    .forGetter(state -> GenerationState.encodePosition(state.forgePosition)),
            POSITION_CODEC.optionalFieldOf("crown_position", List.of())
                    .forGetter(state -> GenerationState.encodePosition(state.crownPosition)),
            POSITION_CODEC.optionalFieldOf("staff_position", List.of())
                    .forGetter(state -> GenerationState.encodePosition(state.staffPosition))
    ).apply(instance, GenerationState::new));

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
                if (placeTemplate(level, "forge", spawnX, spawnZ, state)) {
                    state.mark(FORGE_BIT);
                    state.setDirty();
                }
            }

            if (!state.has(CROWN_BIT)) {
                if (placeTemplate(level, "crown", spawnX + LANDMARK_DISTANCE, spawnZ, state)) {
                    state.mark(CROWN_BIT);
                    state.setDirty();
                }
            }

            if (!state.has(STAFF_BIT)) {
                if (placeTemplate(level, "staff", spawnX - LANDMARK_DISTANCE, spawnZ, state)) {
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

    private static boolean placeTemplate(ServerLevel level, String name, int centerX, int centerZ, GenerationState state) {
        Identifier id = Identifier.fromNamespaceAndPath("worldforged", name);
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

        BlockPos origin = findSurfacePlacement(level, centerX, centerZ, size.getX(), size.getZ());
        if (origin == null) {
            LOGGER.warn("Could not find a surface position for Worldforged structure {} near ({}, {}).", id, centerX, centerZ);
            return false;
        }

        int originX = origin.getX();
        int originZ = origin.getZ();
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
            BlockPos landmarkCenter = new BlockPos(origin.getX() + size.getX() / 2, origin.getY(),
                    origin.getZ() + size.getZ() / 2);
            state.setPosition(name, landmarkCenter);
            state.setDirty();
            LOGGER.info("Placed Worldforged structure {} at {} (template size {}).", id, origin, size);
            applySanctuaryBiome(level, origin, size.getX(), size.getZ());
        } else {
            LOGGER.warn("Minecraft did not place Worldforged structure {} at {}; it will be retried.", id, origin);
        }
        return placed;
    }

    /**
     * Searches a broad area for the flattest terrain, then places the template
     * at the local surface height. A fallback to the best available patch is
     * intentional: ordinary terrain must not prevent a landmark from spawning.
     */
    private static BlockPos findSurfacePlacement(ServerLevel level, int targetX, int targetZ, int width, int depth) {
        int bestVariation = Integer.MAX_VALUE;
        int bestDistance = Integer.MAX_VALUE;
        int bestX = targetX - width / 2;
        int bestZ = targetZ - depth / 2;
        int bestSurfaceY = Integer.MIN_VALUE;
        Set<Long> preparedChunks = new HashSet<>();

        for (int offsetX = -SURFACE_SEARCH_RADIUS; offsetX <= SURFACE_SEARCH_RADIUS; offsetX += SURFACE_SEARCH_STEP) {
            for (int offsetZ = -SURFACE_SEARCH_RADIUS; offsetZ <= SURFACE_SEARCH_RADIUS; offsetZ += SURFACE_SEARCH_STEP) {
                int centerX = targetX + offsetX;
                int centerZ = targetZ + offsetZ;
                int candidateX = centerX - width / 2;
                int candidateZ = centerZ - depth / 2;
                int minSurfaceY = Integer.MAX_VALUE;
                int maxSurfaceY = Integer.MIN_VALUE;

                for (int x = 0; x < width; x += TERRAIN_SAMPLE_STEP) {
                    for (int z = 0; z < depth; z += TERRAIN_SAMPLE_STEP) {
                        int surfaceY = getPreparedSurfaceHeight(level, candidateX + x, candidateZ + z, preparedChunks);
                        minSurfaceY = Math.min(minSurfaceY, surfaceY);
                        maxSurfaceY = Math.max(maxSurfaceY, surfaceY);
                    }
                }

                // Include the far edges even when the footprint is not divisible by the sample step.
                int farX = getPreparedSurfaceHeight(level, candidateX + width - 1, candidateZ, preparedChunks);
                int farZ = getPreparedSurfaceHeight(level, candidateX, candidateZ + depth - 1, preparedChunks);
                int farCorner = getPreparedSurfaceHeight(level, candidateX + width - 1, candidateZ + depth - 1, preparedChunks);
                minSurfaceY = Math.min(minSurfaceY, Math.min(farX, Math.min(farZ, farCorner)));
                maxSurfaceY = Math.max(maxSurfaceY, Math.max(farX, Math.max(farZ, farCorner)));

                // Unloaded chunks can report the world's minimum build height.
                // Never accept that placeholder as a real terrain surface.
                if (minSurfaceY <= level.getMinY() + 1) {
                    continue;
                }

                int variation = maxSurfaceY - minSurfaceY;
                int distance = offsetX * offsetX + offsetZ * offsetZ;
                if (variation < bestVariation || (variation == bestVariation && distance < bestDistance)) {
                    bestVariation = variation;
                    bestDistance = distance;
                    bestX = candidateX;
                    bestZ = candidateZ;
                    bestSurfaceY = maxSurfaceY;
                }
            }
        }

        if (bestSurfaceY == Integer.MIN_VALUE) {
            LOGGER.warn("No generated terrain surface found near ({}, {}).", targetX, targetZ);
            return null;
        }
        if (bestVariation > MAX_PREFERRED_TERRAIN_VARIATION) {
            LOGGER.warn("No level patch found near ({}, {}); using the flattest available terrain ({} blocks of variation).",
                    targetX, targetZ, bestVariation);
        }
        // Heightmap values identify the first air block, so the bottom layer
        // of the template is placed on the highest sampled ground block.
        return new BlockPos(bestX, bestSurfaceY - 1, bestZ);
    }

    /**
     * Paints a compact, cold and hostile biome around each landmark.
     * fillbiome is split into 32x32x32 volumes to stay within vanilla's
     * per-command volume limit.
     */
    private static void applySanctuaryBiome(ServerLevel level, BlockPos origin, int width, int depth) {
        int span = Math.max(32, ((Math.max(width, depth) + 31) / 32) * 32);
        int centerX = origin.getX() + width / 2;
        int centerZ = origin.getZ() + depth / 2;
        int startX = centerX - span / 2;
        int startZ = centerZ - span / 2;
        int endY = level.getMaxY();

        for (int x = startX; x < startX + span; x += 32) {
            for (int z = startZ; z < startZ + span; z += 32) {
                for (int y = level.getMinY(); y < endY; y += 32) {
                    int maxY = Math.min(y + 31, endY - 1);
                    String command = "fillbiome " + x + " " + y + " " + z + " "
                            + (x + 31) + " " + maxY + " " + (z + 31)
                            + " worldforged:forged_wilds";
                    level.getServer().getCommands().performPrefixedCommand(
                            level.getServer().createCommandSourceStack(), command);
                }
            }
        }
        LOGGER.info("Applied the Forged Wilds biome around landmark at {}.", origin);
    }

    private static int getPreparedSurfaceHeight(ServerLevel level, int x, int z, Set<Long> preparedChunks) {
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        long chunkKey = ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
        if (preparedChunks.add(chunkKey)) {
            // Ensure terrain generation has completed before consulting its heightmap.
            level.getChunk(chunkX, chunkZ);
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Returns the saved center position of a generated landmark, or null if it has not spawned yet. */
    public static BlockPos getLandmarkPosition(ServerLevel level, String name) {
        return level.getDataStorage().computeIfAbsent(STATE_TYPE).position(name);
    }

    private static final class GenerationState extends SavedData {
        private int generatedMask;
        private BlockPos forgePosition;
        private BlockPos crownPosition;
        private BlockPos staffPosition;

        private GenerationState() {
            this(0, List.of(), List.of(), List.of());
        }

        private GenerationState(int generatedMask, List<Integer> forge, List<Integer> crown, List<Integer> staff) {
            this.generatedMask = generatedMask;
            this.forgePosition = decodePosition(forge);
            this.crownPosition = decodePosition(crown);
            this.staffPosition = decodePosition(staff);
        }

        private static BlockPos decodePosition(List<Integer> values) {
            return values.size() == 3 ? new BlockPos(values.get(0), values.get(1), values.get(2)) : null;
        }

        private static List<Integer> encodePosition(BlockPos position) {
            return position == null ? List.of() : List.of(position.getX(), position.getY(), position.getZ());
        }

        private BlockPos position(String name) {
            return switch (name) {
                case "forge" -> forgePosition;
                case "crown" -> crownPosition;
                case "staff" -> staffPosition;
                default -> null;
            };
        }

        private void setPosition(String name, BlockPos position) {
            switch (name) {
                case "forge" -> forgePosition = position;
                case "crown" -> crownPosition = position;
                case "staff" -> staffPosition = position;
            }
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

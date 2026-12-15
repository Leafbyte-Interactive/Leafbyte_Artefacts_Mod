package worldforged.command;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;
import java.util.Locale;
import worldforged.worldgen.WorldforgedSanctuary;

/** Utility commands for finding and travelling to The Worldforged's landmarks. */
public final class WorldforgedCommands {
    private static final int LANDMARK_DISTANCE = 2500;
    private static final int TELEPORT_SEARCH_RADIUS = 12;

    private WorldforgedCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("worldforged")
                        .then(Commands.literal("locate")
                                .executes(context -> locateAll(context.getSource().getServer().overworld(),
                                        message -> context.getSource().sendSuccess(message, false)))
                                .then(Commands.literal("forge").executes(context ->
                                        locate(context.getSource().getServer().overworld(), "Forge", 0, 0,
                                                message -> context.getSource().sendSuccess(message, false))))
                                .then(Commands.literal("crown").executes(context ->
                                        locate(context.getSource().getServer().overworld(), "Crown",
                                                LANDMARK_DISTANCE, 0, message -> context.getSource().sendSuccess(message, false))))
                                .then(Commands.literal("staff").executes(context ->
                                        locate(context.getSource().getServer().overworld(), "Staff",
                                                -LANDMARK_DISTANCE, 0, message -> context.getSource().sendSuccess(message, false)))))
                        .then(Commands.literal("tp")
                                .then(Commands.literal("forge").executes(context ->
                                        teleport(context.getSource().getPlayerOrException(),
                                                context.getSource().getServer().overworld(), "Forge")))
                                .then(Commands.literal("crown").executes(context ->
                                        teleport(context.getSource().getPlayerOrException(),
                                                context.getSource().getServer().overworld(), "Crown")))
                                .then(Commands.literal("staff").executes(context ->
                                        teleport(context.getSource().getPlayerOrException(),
                                                context.getSource().getServer().overworld(), "Staff"))))));
    }

    private static int locateAll(ServerLevel level,
                                 java.util.function.Consumer<java.util.function.Supplier<Component>> output) {
        output.accept(() -> Component.literal("The Worldforged landmark target locations (Overworld):"));
        locate(level, "Forge", 0, 0, output);
        locate(level, "Crown", LANDMARK_DISTANCE, 0, output);
        locate(level, "Staff", -LANDMARK_DISTANCE, 0, output);
        return Command.SINGLE_SUCCESS;
    }

    private static int locate(ServerLevel level, String name, int offsetX, int offsetZ,
                              java.util.function.Consumer<java.util.function.Supplier<Component>> output) {
        var spawn = level.getRespawnData().pos();
        BlockPos placed = WorldforgedSanctuary.getLandmarkPosition(level, name.toLowerCase(Locale.ROOT));
        int x = placed != null ? placed.getX() : spawn.getX() + offsetX;
        int z = placed != null ? placed.getZ() : spawn.getZ() + offsetZ;
        int y = placed != null ? placed.getY() : level.getMinY();
        String label = placed != null ? " position" : " target (not generated)";
        output.accept(() -> Component.literal(name + label + ": X=" + x + ", Y=" + y + ", Z=" + z));
        return Command.SINGLE_SUCCESS;
    }

    private static int teleport(ServerPlayer player, ServerLevel level, String name) {
        BlockPos placed = WorldforgedSanctuary.getLandmarkPosition(level, name.toLowerCase(Locale.ROOT));
        if (placed == null) {
            player.sendSystemMessage(Component.literal("The " + name
                    + " has not generated yet. Wait for landmark generation, then try again."));
            return Command.SINGLE_SUCCESS;
        }

        BlockPos landing = findSafeLanding(level, placed);
        if (landing == null) {
            player.sendSystemMessage(Component.literal("Couldn't find a safe landing spot near the "
                    + name + ". The landmark position is X=" + placed.getX() + ", Z=" + placed.getZ() + "."));
            return Command.SINGLE_SUCCESS;
        }

        player.teleportTo(level, landing.getX() + 0.5, landing.getY(), landing.getZ() + 0.5,
                Set.of(), player.getYRot(), player.getXRot(), false);
        player.sendSystemMessage(Component.literal("Teleported to the " + name + " landmark."));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Finds a safe landing spot near the structure's recorded surface height.
     * The saved landmark Y is the structure's base on the terrain, so searching
     * around that height avoids mistaking the world's bottom for the surface.
     */
    private static BlockPos findSafeLanding(ServerLevel level, BlockPos landmark) {
        int centerX = landmark.getX();
        int centerZ = landmark.getZ();
        int anchorY = landmark.getY();

        int minChunkX = (centerX - TELEPORT_SEARCH_RADIUS) >> 4;
        int maxChunkX = (centerX + TELEPORT_SEARCH_RADIUS) >> 4;
        int minChunkZ = (centerZ - TELEPORT_SEARCH_RADIUS) >> 4;
        int maxChunkZ = (centerZ + TELEPORT_SEARCH_RADIUS) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                level.getChunk(chunkX, chunkZ);
            }
        }

        for (int radius = 0; radius <= TELEPORT_SEARCH_RADIUS; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = centerX + dx;
                    int z = centerZ + dz;

                    // Check the recorded surface first, then alternate above/below it.
                    for (int verticalOffset = 0; verticalOffset <= 24; verticalOffset++) {
                        int[] offsets = verticalOffset == 0
                                ? new int[]{0}
                                : new int[]{verticalOffset, -verticalOffset};
                        for (int offset : offsets) {
                            int floorY = anchorY + offset;
                            if (floorY < level.getMinY() || floorY + 2 >= level.getMaxY()) continue;

                            BlockPos floorPos = new BlockPos(x, floorY, z);
                            BlockPos feetPos = floorPos.above();
                            BlockPos headPos = feetPos.above();
                            BlockState floor = level.getBlockState(floorPos);
                            BlockState feet = level.getBlockState(feetPos);
                            BlockState head = level.getBlockState(headPos);

                            if (!floor.getCollisionShape(level, floorPos).isEmpty()
                                    && feet.isAir()
                                    && head.isAir()
                                    && level.getFluidState(feetPos).isEmpty()
                                    && level.getFluidState(headPos).isEmpty()) {
                                return feetPos;
                            }
                        }
                    }
                }
            }
        }
        return null;
    }
}

package worldforged.command;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Set;
import java.util.Locale;
import worldforged.worldgen.WorldforgedSanctuary;

/** Utility commands for finding and travelling to The Worldforged's landmarks. */
public final class WorldforgedCommands {
    private static final int LANDMARK_DISTANCE = 2500;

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
                                                context.getSource().getServer().overworld(), "Forge", 0, 0)))
                                .then(Commands.literal("crown").executes(context ->
                                        teleport(context.getSource().getPlayerOrException(),
                                                context.getSource().getServer().overworld(), "Crown", LANDMARK_DISTANCE, 0)))
                                .then(Commands.literal("staff").executes(context ->
                                        teleport(context.getSource().getPlayerOrException(),
                                                context.getSource().getServer().overworld(), "Staff", -LANDMARK_DISTANCE, 0))))));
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
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        String label = placed != null ? " position" : " target";
        output.accept(() -> Component.literal(name + label + ": X=" + x + ", Y=" + surfaceY + ", Z=" + z));
        return Command.SINGLE_SUCCESS;
    }

    private static int teleport(ServerPlayer player, ServerLevel level, String name, int offsetX, int offsetZ) {
        BlockPos placed = WorldforgedSanctuary.getLandmarkPosition(level, name.toLowerCase(Locale.ROOT));
        if (placed == null) {
            player.sendSystemMessage(Component.literal("The " + name
                    + " has not generated yet. Wait for landmark generation, then try again."));
            return Command.SINGLE_SUCCESS;
        }
        int x = placed.getX();
        int z = placed.getZ();
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1;
        player.teleportTo(level, x + 0.5, y, z + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
        player.sendSystemMessage(Component.literal("Teleported to the " + name + " landmark."));
        return Command.SINGLE_SUCCESS;
    }
}

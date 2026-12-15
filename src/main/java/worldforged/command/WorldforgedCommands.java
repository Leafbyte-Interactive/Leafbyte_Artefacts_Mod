package worldforged.command;

import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/** Utility commands for finding The Worldforged's one-time landmarks. */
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
                                                -LANDMARK_DISTANCE, 0, message -> context.getSource().sendSuccess(message, false))))
                        )));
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
        int x = spawn.getX() + offsetX;
        int z = spawn.getZ() + offsetZ;
        int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        output.accept(() -> Component.literal(name + " target: X=" + x + ", Y=" + surfaceY
                + ", Z=" + z + "  |  Teleport: /tp @s " + x + " " + (surfaceY + 1) + " " + z));
        return Command.SINGLE_SUCCESS;
    }
}

package worldforged.system;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Owns isolated, player-specific artefact trials. Arenas are built far apart
 * in the Overworld, and all ownership/reward decisions are made server-side.
 */
public final class BossTrialManager {
    private static final Map<UUID, Trial> ACTIVE = new HashMap<>();
    private static final int ARENA_SIZE = 25;
    private static final int ARENA_WALL_HEIGHT = 7;

    private BossTrialManager() {}

    public static boolean begin(ServerPlayer player, ServerLevel source, BlockPos sourcePos,
                                String artefact) {
        if (ACTIVE.containsKey(player.getUUID())) {
            player.sendSystemMessage(Component.literal("You are already bound to an artefact trial."));
            return false;
        }

        ServerLevel arenaLevel = player.serverLevel().getServer().overworld();
        BlockPos arena = arenaOrigin(player.getUUID(), arenaLevel);
        buildArena(arenaLevel, arena);

        Mob boss = createBoss(arenaLevel, artefact);
        if (boss == null) {
            player.sendSystemMessage(Component.literal("The trial could not be formed. Your artefact remains here."));
            return false;
        }

        boss.setPos(arena.getX() + 0.5, arena.getY() + 1.0, arena.getZ() + 8.5);
        boss.setCustomName(Component.literal(bossName(artefact)));
        boss.setCustomNameVisible(true);
        boss.setPersistenceRequired();
        boss.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, Integer.MAX_VALUE, 1, false, true));
        boss.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Integer.MAX_VALUE, 0, false, true));
        arenaLevel.addFreshEntity(boss);

        Trial trial = new Trial(player.getUUID(), source, sourcePos.immutable(), artefact,
                arenaLevel, arena, boss, player.position(), player.getYRot(), player.getXRot());
        ACTIVE.put(player.getUUID(), trial);

        player.teleportTo(arenaLevel, arena.getX() + 0.5, arena.getY() + 1.0,
                arena.getZ() - 5.5, Set.of(), player.getYRot(), player.getXRot(), false);
        player.sendSystemMessage(Component.literal("TRIAL OF " + artefact.toUpperCase()
                + ": Defeat " + bossName(artefact) + " to claim the artefact."));
        arenaLevel.playSound(null, arena, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.0F, 0.8F);
        arenaLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                arena.getX() + 0.5, arena.getY() + 1.0, arena.getZ() + 0.5,
                100, 5.0, 2.0, 5.0, 0.12);
        return true;
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Trial trial = ACTIVE.get(player.getUUID());
            if (trial == null) continue;

            if (player.isDeadOrDying()) {
                fail(player, trial);
                continue;
            }

            // A disconnected owner can resume the same still-living encounter.
            // No other player is allowed to remain inside an active trial arena.
            if (player.level() != trial.arenaLevel
                    || player.position().distanceToSqr(trial.arena.getX() + 0.5,
                    trial.arena.getY() + 1.0, trial.arena.getZ() + 0.5) > 420.0) {
                player.teleportTo(trial.arenaLevel, trial.arena.getX() + 0.5,
                        trial.arena.getY() + 1.0, trial.arena.getZ() - 5.5,
                        Set.of(), player.getYRot(), player.getXRot(), false);
            }

            if (!trial.boss.isAlive()) {
                succeed(player, trial);
            }
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            for (Trial trial : ACTIVE.values()) {
                if (player.getUUID().equals(trial.owner)) continue;
                if (player.level() == trial.arenaLevel
                        && Math.abs(player.getX() - (trial.arena.getX() + 0.5)) < 18.0
                        && Math.abs(player.getZ() - (trial.arena.getZ() + 0.5)) < 18.0
                        && Math.abs(player.getY() - trial.arena.getY()) < 12.0) {
                    ServerLevel destination = server.overworld();
                    var spawn = destination.getRespawnData().pos();
                    player.teleportTo(destination, spawn.getX() + 0.5, spawn.getY() + 1.0,
                            spawn.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
                    player.sendSystemMessage(Component.literal("That trial belongs to another player."));
                }
            }
        }
    }

    private static void succeed(ServerPlayer player, Trial trial) {
        ACTIVE.remove(trial.owner);
        ItemStack reward = new ItemStack(BuiltInRegistries.ITEM.getValue(
                Identifier.fromNamespaceAndPath("worldforged", trial.artefact)));
        if (!player.getInventory().add(reward)) {
            trial.arenaLevel.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                    trial.arenaLevel, player.getX(), player.getY() + 1.0, player.getZ(), reward));
        }
        returnPlayer(player, trial);
        player.sendSystemMessage(Component.literal("TRIAL COMPLETE. " + trial.artefact.toUpperCase()
                + " is yours."));
        trial.arenaLevel.playSound(null, trial.arena, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                SoundSource.PLAYERS, 1.5F, 0.9F);
        clearArena(trial);
    }

    private static void fail(ServerPlayer player, Trial trial) {
        ACTIVE.remove(trial.owner);
        trial.boss.discard();
        returnPlayer(player, trial);
        player.sendSystemMessage(Component.literal("TRIAL FAILED. The artefact has been lost and must be reclaimed."));
        clearArena(trial);
        if (trial.source.getBlockState(trial.sourcePos).getBlock() instanceof worldforged.block.PedestalBlock) {
            worldforged.block.PedestalBlock.restoreDisplayedItem(trial.source, trial.sourcePos,
                    Identifier.fromNamespaceAndPath("worldforged", trial.artefact));
        } else if (trial.artefact.equals("super_staff")
                && trial.source.getBlockState(trial.sourcePos).getBlock() instanceof worldforged.block.FusionAltarBlock) {
            worldforged.block.FusionAltarBlock.restoreAetheriumDisplay(trial.source, trial.sourcePos);
        }
    }

    private static void returnPlayer(ServerPlayer player, Trial trial) {
        player.teleportTo(trial.source, trial.returnPosition.x, trial.returnPosition.y,
                trial.returnPosition.z, Set.of(), trial.returnYaw, trial.returnPitch, false);
    }

    private static Mob createBoss(ServerLevel level, String artefact) {
        EntityType<? extends Mob> type = switch (artefact) {
            case "staff" -> EntityTypes.WITCH;
            case "crown" -> EntityTypes.VINDICATOR;
            case "super_staff" -> EntityTypes.IRON_GOLEM;
            default -> null;
        };
        return type == null ? null : type.create(level, EntitySpawnReason.TRIGGERED);
    }

    private static String bossName(String artefact) {
        return switch (artefact) {
            case "staff" -> "The Arcanist";
            case "crown" -> "The Astral Guardian";
            case "super_staff" -> "The Forgemaster";
            default -> "The Guardian";
        };
    }

    private static BlockPos arenaOrigin(UUID owner, ServerLevel level) {
        long mixed = owner.getMostSignificantBits() ^ Long.rotateLeft(owner.getLeastSignificantBits(), 23);
        int gridX = (int) Math.floorMod(mixed, 100_000L);
        int gridZ = (int) Math.floorMod(Long.rotateRight(mixed, 17), 100_000L);
        int x = 20_000 + gridX * 32;
        int z = 20_000 + gridZ * 32;
        return new BlockPos(x, Math.min(180, level.getMaxY() - 20), z);
    }

    private static void buildArena(ServerLevel level, BlockPos origin) {
        int half = ARENA_SIZE / 2;
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                for (int y = 0; y <= ARENA_WALL_HEIGHT; y++) {
                    boolean edge = Math.abs(x) == half || Math.abs(z) == half;
                    if (y == 0) {
                        level.setBlock(origin.offset(x, y, z), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 3);
                    } else if (edge) {
                        level.setBlock(origin.offset(x, y, z), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 3);
                    } else if (y == ARENA_WALL_HEIGHT) {
                        level.setBlock(origin.offset(x, y, z), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 3);
                    } else {
                        level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                level.setBlock(origin.offset(x, 1, z), Blocks.AIR.defaultBlockState(), 3);
            }
        }
    }

    private static void clearArena(Trial trial) {
        int half = ARENA_SIZE / 2;
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                for (int y = 0; y <= ARENA_WALL_HEIGHT; y++) {
                    trial.arenaLevel.setBlock(trial.arena.offset(x, y, z),
                            Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
    }

    private static final class Trial {
        private final UUID owner;
        private final ServerLevel source;
        private final BlockPos sourcePos;
        private final String artefact;
        private final ServerLevel arenaLevel;
        private final BlockPos arena;
        private final Mob boss;
        private final Vec3 returnPosition;
        private final float returnYaw;
        private final float returnPitch;

        private Trial(UUID owner, ServerLevel source, BlockPos sourcePos, String artefact,
                      ServerLevel arenaLevel, BlockPos arena, Mob boss, Vec3 returnPosition,
                      float returnYaw, float returnPitch) {
            this.owner = owner;
            this.source = source;
            this.sourcePos = sourcePos;
            this.artefact = artefact;
            this.arenaLevel = arenaLevel;
            this.arena = arena;
            this.boss = boss;
            this.returnPosition = returnPosition;
            this.returnYaw = returnYaw;
            this.returnPitch = returnPitch;
        }
    }
}

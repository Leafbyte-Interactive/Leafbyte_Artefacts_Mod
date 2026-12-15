package worldforged.system;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.LinkedHashMap;
import net.minecraft.world.level.block.state.BlockState;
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
import worldforged.item.ModItems;
import worldforged.entity.ModEntities;
import worldforged.entity.TrialBossEntity;
import worldforged.network.TrialCinematicPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Owns isolated, player-specific artefact trials. Arenas are built far apart
 * in the Overworld, and all ownership/reward decisions are made server-side.
 */
public final class BossTrialManager {
    private static final Map<UUID, Trial> ACTIVE = new HashMap<>();
    private static final Set<String> COMPLETED = new HashSet<>();
    private static final int ARENA_SIZE = 41;
    private static final int ARENA_WALL_HEIGHT = 13;

    private BossTrialManager() {}

    public static boolean begin(ServerPlayer player, ServerLevel source, BlockPos sourcePos,
                                String artefact) {
        if (ACTIVE.containsKey(player.getUUID())) {
            player.sendSystemMessage(Component.literal("You are already bound to an artefact trial."));
            return false;
        }

        ServerLevel arenaLevel = source.getServer().overworld();
        BlockPos arena = arenaOrigin(player.getUUID(), artefact, arenaLevel);
        // Keep the private arena chunk loaded for the entire encounter.
        int chunkX = arena.getX() >> 4;
        int chunkZ = arena.getZ() >> 4;
        arenaLevel.setChunkForced(chunkX, chunkZ, true);
        arenaLevel.getChunkAt(arena);
        Map<BlockPos, BlockState> originalBlocks = snapshotArena(arenaLevel, arena);
        buildArena(arenaLevel, arena, artefact);

        Mob boss = createBoss(arenaLevel, artefact);
        if (boss == null) {
            player.sendSystemMessage(Component.literal("The trial could not be formed. Your artefact remains here."));
            return false;
        }

        boss.setPos(arena.getX() + 0.5, arena.getY() + 1.0, arena.getZ() + 8.5);
        // Explicitly initialise full health before the entity enters the world.
        // This prevents an uninitialised spawn from being mistaken for a defeated boss.
        boss.addEffect(new MobEffectInstance(MobEffects.HEALTH_BOOST, Integer.MAX_VALUE, 74, false, true));
        boss.setHealth(boss.getMaxHealth());
        boss.setCustomName(Component.literal(bossName(artefact)));
        boss.setCustomNameVisible(true);
        boss.setPersistenceRequired();
        boss.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, Integer.MAX_VALUE, 1, false, true));
        boss.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Integer.MAX_VALUE, 2, false, true));
        boss.addEffect(new MobEffectInstance(MobEffects.STRENGTH, Integer.MAX_VALUE, 2, false, true));
        boss.addEffect(new MobEffectInstance(MobEffects.SPEED, Integer.MAX_VALUE, 1, false, true));
        boss.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, Integer.MAX_VALUE, 0, false, true));
        if (!arenaLevel.addFreshEntity(boss)) {
            boss.discard();
            restoreArena(arenaLevel, originalBlocks);
            arenaLevel.setChunkForced(chunkX, chunkZ, false);
            player.sendSystemMessage(Component.literal("The trial could not summon its guardian. Your artefact remains here."));
            return false;
        }

        boss.setTarget(player);
        Trial trial = new Trial(player.getUUID(), source, sourcePos.immutable(), artefact,
                arenaLevel, arena, boss, originalBlocks, player.position(), player.getYRot(), player.getXRot());
        ACTIVE.put(player.getUUID(), trial);

        player.teleportTo(arenaLevel, arena.getX() + 0.5, arena.getY() + 1.0,
                arena.getZ() - 5.5, Set.of(), player.getYRot(), player.getXRot(), false);
        double lookX = boss.getX() - player.getX();
        double lookY = boss.getY() + boss.getBbHeight() * 0.55 - player.getEyeY();
        double lookZ = boss.getZ() - player.getZ();
        float cinematicYaw = (float) (Math.toDegrees(Math.atan2(lookZ, lookX)) - 90.0);
        float cinematicPitch = (float) -Math.toDegrees(Math.atan2(lookY, Math.sqrt(lookX * lookX + lookZ * lookZ)));
        ServerPlayNetworking.send(player, new TrialCinematicPayload(cinematicYaw, cinematicPitch));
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
            if (trial == null) {
                beginFromInventory(player);
                continue;
            }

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

            tickBossAbility(player, trial);

            // Only a genuine death completes the trial. A failed or removed spawn
            // must never be mistaken for a victory.
            // Give the spawned guardian time to initialise, and only award victory
            // when its health has actually reached zero during the encounter.
            trial.ticksActive++;
            if (trial.ticksActive >= 40 && trial.boss.getHealth() <= 0.0F) {
                succeed(player, trial);
            } else if (trial.boss.isRemoved()) {
                fail(player, trial);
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
        COMPLETED.add(completionKey(trial.owner, trial.artefact));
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
        } else {
            ItemStack lostArtefact = new ItemStack(BuiltInRegistries.ITEM.getValue(
                    Identifier.fromNamespaceAndPath("worldforged", trial.artefact)));
            trial.source.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                    trial.source, trial.returnPosition.x, trial.returnPosition.y + 0.5,
                    trial.returnPosition.z, lostArtefact));
        }
    }

    private static void beginFromInventory(ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            String artefact = stack.is(ModItems.STAFF) ? "staff"
                    : stack.is(ModItems.CROWN) ? "crown"
                    : stack.is(ModItems.SUPER_STAFF) ? "super_staff" : null;
            if (artefact == null || COMPLETED.contains(completionKey(player.getUUID(), artefact))) continue;

            BlockPos origin = player.blockPosition();
            if (begin(player, (ServerLevel) player.level(), origin, artefact)) {
                stack.shrink(1);
            }
            return;
        }
    }

    private static String completionKey(UUID player, String artefact) {
        return player + ":" + artefact;
    }

    private static void returnPlayer(ServerPlayer player, Trial trial) {
        player.teleportTo(trial.source, trial.returnPosition.x, trial.returnPosition.y,
                trial.returnPosition.z, Set.of(), trial.returnYaw, trial.returnPitch, false);
    }

    private static Mob createBoss(ServerLevel level, String artefact) {
        return switch (artefact) {
            case "staff" -> ModEntities.ARCANIST.create(level, EntitySpawnReason.TRIGGERED);
            case "crown" -> ModEntities.ASTRAL_GUARDIAN.create(level, EntitySpawnReason.TRIGGERED);
            case "super_staff" -> ModEntities.FORGEMASTER.create(level, EntitySpawnReason.TRIGGERED);
            default -> null;
        };
    }

    private static String bossName(String artefact) {
        return switch (artefact) {
            case "staff" -> "The Arcanist";
            case "crown" -> "The Astral Guardian";
            case "super_staff" -> "The Forgemaster";
            default -> "The Guardian";
        };
    }

    private static BlockPos arenaOrigin(UUID owner, String artefact, ServerLevel level) {
        long mixed = owner.getMostSignificantBits() ^ Long.rotateLeft(owner.getLeastSignificantBits(), 23);
        int gridX = (int) Math.floorMod(mixed, 256L);
        int gridZ = (int) Math.floorMod(Long.rotateRight(mixed, 17), 256L);
        int artefactOffset = switch (artefact) {
            case "staff" -> 0;
            case "crown" -> 80;
            default -> 160;
        };
        int x = (gridX - 128) * 256 + artefactOffset;
        int z = (gridZ - 128) * 256;
        return new BlockPos(x, Math.min(180, level.getMaxY() - 20), z);
    }

    private static void tickBossAbility(ServerPlayer player, Trial trial) {
        Mob boss = trial.boss;
        if (!boss.isAlive()) return;
        boss.setTarget(player);
        double distance = boss.distanceToSqr(player);
        if (distance > 3.2 * 3.2) {
            boss.getNavigation().moveTo(player, 1.25);
        } else if (boss.tickCount % 24 == 0) {
            boss.doHurtTarget(trial.arenaLevel, player);
        }
        float healthRatio = trial.boss.getHealth() / Math.max(1.0F, trial.boss.getMaxHealth());
        int attackInterval = healthRatio < 0.25F ? 35 : healthRatio < 0.55F ? 60 : 100;
        if (trial.boss.tickCount % attackInterval != 0
                || player.distanceToSqr(trial.boss) > 28.0 * 28.0) return;

        ServerLevel level = trial.arenaLevel;
        boolean enraged = healthRatio < 0.55F;
        Vec3 away = player.position().subtract(trial.boss.position());
        Vec3 knockback = away.lengthSqr() < 0.001 ? new Vec3(0.0, 0.5, 0.0)
                : away.normalize().scale(1.15).add(0.0, 0.45, 0.0);

        ((TrialBossEntity) trial.boss).triggerAnim("combat", "attack");
        switch (trial.artefact) {
            case "staff" -> {
                level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0,
                        player.getZ(), enraged ? 90 : 45, 0.75, 0.9, 0.75, 0.12);
                player.hurt(player.damageSources().magic(), enraged ? 10.0F : 7.0F);
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, enraged ? 100 : 60, enraged ? 2 : 1));
                if (enraged) {
                    for (int i = 0; i < 2; i++) {
                        Mob minion = EntityTypes.VEX.create(level, EntitySpawnReason.TRIGGERED);
                        if (minion != null) {
                            minion.setPos(player.getX() + (i == 0 ? -3.0 : 3.0),
                                    player.getY() + 1.0, player.getZ() + 2.0);
                            minion.setYRot(player.getYRot());
                            minion.setTarget(player);
                            minion.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200, 1));
                            level.addFreshEntity(minion);
                        }
                    }
                    trial.boss.teleportTo(trial.arenaLevel,
                            trial.arena.getX() + (level.getRandom().nextBoolean() ? -8 : 8),
                            trial.arena.getY() + 1.0,
                            trial.arena.getZ() + (level.getRandom().nextBoolean() ? -8 : 8),
                            Set.of(), trial.boss.getYRot(), trial.boss.getXRot(), false);
                }
            }
            case "crown" -> {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.0,
                        player.getZ(), enraged ? 110 : 55, 1.0, 1.1, 1.0, 0.16);
                player.hurt(player.damageSources().magic(), enraged ? 13.0F : 9.0F);
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 70, enraged ? 1 : 0));
                player.setDeltaMovement(player.getDeltaMovement().add(knockback.scale(enraged ? 1.8 : 1.0)));
                if (enraged) {
                    for (int i = 0; i < 3; i++) {
                        double angle = (Math.PI * 2.0 * i) / 3.0;
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                                player.getX() + Math.cos(angle) * 3.0, player.getY() + 0.1,
                                player.getZ() + Math.sin(angle) * 3.0, 1, 0, 0, 0, 0);
                        player.hurt(player.damageSources().magic(), 3.0F);
                    }
                }
            }
            case "super_staff" -> {
                level.sendParticles(ParticleTypes.LAVA, player.getX(), player.getY() + 0.2,
                        player.getZ(), enraged ? 55 : 28, 0.9, 0.2, 0.9, 0.06);
                level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.5,
                        player.getZ(), enraged ? 90 : 48, 1.0, 0.6, 1.0, 0.12);
                player.hurt(player.damageSources().magic(), enraged ? 16.0F : 11.0F);
                player.setDeltaMovement(player.getDeltaMovement().add(knockback.scale(enraged ? 2.0 : 1.35)));
                if (enraged) {
                    BlockPos hazard = player.blockPosition().below();
                    if (level.getBlockState(hazard).isAir()) {
                        level.setBlock(hazard, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                    }
                }
            }
        }
    }

    private static void buildArena(ServerLevel level, BlockPos origin, String artefact) {
        int half = ARENA_SIZE / 2;
        var wall = switch (artefact) {
            case "staff" -> Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            case "crown" -> Blocks.END_STONE_BRICKS.defaultBlockState();
            default -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        };
        var floor = switch (artefact) {
            case "staff" -> Blocks.PURPUR_BLOCK.defaultBlockState();
            case "crown" -> Blocks.QUARTZ_BRICKS.defaultBlockState();
            default -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
        };
        var pillar = switch (artefact) {
            case "staff" -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case "crown" -> Blocks.QUARTZ_PILLAR.defaultBlockState();
            default -> Blocks.BASALT.defaultBlockState();
        };
        var accent = switch (artefact) {
            case "staff" -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case "crown" -> Blocks.SEA_LANTERN.defaultBlockState();
            default -> Blocks.POLISHED_BASALT.defaultBlockState();
        };
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                for (int y = 0; y <= ARENA_WALL_HEIGHT; y++) {
                    boolean edge = Math.abs(x) == half || Math.abs(z) == half;
                    if (y == 0) {
                        level.setBlock(origin.offset(x, y, z), floor, 3);
                        level.setBlock(origin.offset(x, -1, z), Blocks.BEDROCK.defaultBlockState(), 3);
                    } else if (edge || y == ARENA_WALL_HEIGHT) {
                        level.setBlock(origin.offset(x, y, z), Blocks.REINFORCED_DEEPSLATE.defaultBlockState(), 3);
                    } else if (Math.abs(x) == half - 1 || Math.abs(z) == half - 1
                            || y == ARENA_WALL_HEIGHT - 1) {
                        level.setBlock(origin.offset(x, y, z), wall, 3);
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
        for (int x : new int[]{-9, 9}) {
            for (int z : new int[]{-9, 9}) {
                for (int y = 1; y <= 4; y++) {
                    level.setBlock(origin.offset(x, y, z), pillar, 3);
                }
                level.setBlock(origin.offset(x, 5, z), wall, 3);
            }
        }
        // Each sanctuary has its own floor plan and signature architecture.
        for (int x = -half + 2; x <= half - 2; x++) {
            for (int z = -half + 2; z <= half - 2; z++) {
                int ring = Math.max(Math.abs(x), Math.abs(z));
                boolean mark = switch (artefact) {
                    case "staff" -> ring == 5 || (Math.abs(x) == Math.abs(z) && ring > 7 && ring < 15);
                    case "crown" -> (Math.abs(x) + Math.abs(z)) % 9 == 0 || ring == 15;
                    default -> (x % 6 == 0 && z % 6 == 0) || (Math.abs(x) == 2 && Math.abs(z) > 5);
                };
                if (mark) {
                    level.setBlock(origin.offset(x, 0, z), accent, 3);
                }
            }
        }

        switch (artefact) {
            case "staff" -> {
                // Four floating-looking arcane pylons and a raised ritual dais.
                for (int x : new int[]{-13, 13}) for (int z : new int[]{-13, 13}) {
                    for (int y = 1; y <= 8; y++) level.setBlock(origin.offset(x, y, z), pillar, 3);
                    level.setBlock(origin.offset(x, 9, z), Blocks.END_ROD.defaultBlockState(), 3);
                }
                for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) == 3)
                        level.setBlock(origin.offset(x, 1, z), Blocks.PURPUR_PILLAR.defaultBlockState(), 3);
                }
            }
            case "crown" -> {
                // A celestial throne platform, luminous perimeter and star spires.
                for (int x : new int[]{-15, 15}) for (int z : new int[]{-15, 15}) {
                    for (int y = 1; y <= 10; y++) level.setBlock(origin.offset(x, y, z), pillar, 3);
                    level.setBlock(origin.offset(x, 11, z), Blocks.SEA_LANTERN.defaultBlockState(), 3);
                }
                for (int i = -17; i <= 17; i++) {
                    level.setBlock(origin.offset(i, 1, 0), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
                    level.setBlock(origin.offset(0, 1, i), Blocks.GOLD_BLOCK.defaultBlockState(), 3);
                }
                level.setBlock(origin.offset(0, 1, 0), Blocks.BEACON.defaultBlockState(), 3);
            }
            default -> {
                // The foundry floor is split by glowing magma channels and heavy vents.
                for (int x = -half + 4; x <= half - 4; x++) {
                    for (int z : new int[]{-8, 0, 8}) {
                        level.setBlock(origin.offset(x, 0, z), Blocks.POLISHED_BASALT.defaultBlockState(), 3);
                    }
                }
                for (int x : new int[]{-16, 16}) for (int z : new int[]{-16, 16}) {
                    for (int y = 1; y <= 6; y++) level.setBlock(origin.offset(x, y, z), Blocks.BASALT.defaultBlockState(), 3);
                    level.setBlock(origin.offset(x, 7, z), Blocks.CAMPFIRE.defaultBlockState(), 3);
                }
            }
        }
    }

    private static Map<BlockPos, BlockState> snapshotArena(ServerLevel level, BlockPos arena) {
        Map<BlockPos, BlockState> snapshot = new LinkedHashMap<>();
        int half = ARENA_SIZE / 2;
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                for (int y = -1; y <= ARENA_WALL_HEIGHT; y++) {
                    BlockPos pos = arena.offset(x, y, z).immutable();
                    snapshot.put(pos, level.getBlockState(pos));
                }
            }
        }
        return snapshot;
    }

    private static void restoreArena(ServerLevel level, Map<BlockPos, BlockState> snapshot) {
        for (Map.Entry<BlockPos, BlockState> entry : snapshot.entrySet()) {
            level.setBlock(entry.getKey(), entry.getValue(), 3);
        }
    }

    private static void clearArena(Trial trial) {
        restoreArena(trial.arenaLevel, trial.originalBlocks);
        trial.arenaLevel.setChunkForced(trial.arena.getX() >> 4, trial.arena.getZ() >> 4, false);
    }

    private static final class Trial {
        private final UUID owner;
        private final ServerLevel source;
        private final BlockPos sourcePos;
        private final String artefact;
        private final ServerLevel arenaLevel;
        private final BlockPos arena;
        private final Mob boss;
        private final Map<BlockPos, BlockState> originalBlocks;
        private final Vec3 returnPosition;
        private final float returnYaw;
        private final float returnPitch;
        private int ticksActive;

        private Trial(UUID owner, ServerLevel source, BlockPos sourcePos, String artefact,
                      ServerLevel arenaLevel, BlockPos arena, Mob boss,
                      Map<BlockPos, BlockState> originalBlocks, Vec3 returnPosition,
                      float returnYaw, float returnPitch) {
            this.owner = owner;
            this.source = source;
            this.sourcePos = sourcePos;
            this.artefact = artefact;
            this.arenaLevel = arenaLevel;
            this.arena = arena;
            this.boss = boss;
            this.originalBlocks = originalBlocks;
            this.returnPosition = returnPosition;
            this.returnYaw = returnYaw;
            this.returnPitch = returnPitch;
        }
    }
}

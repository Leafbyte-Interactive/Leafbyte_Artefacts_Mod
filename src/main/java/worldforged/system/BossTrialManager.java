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
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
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
            restoreArena(arenaLevel, originalBlocks);
            arenaLevel.setChunkForced(chunkX, chunkZ, false);
            player.sendSystemMessage(Component.literal("The trial could not be formed. Your artefact remains here."));
            return false;
        }

        double entranceHeight = artefact.equals("crown") ? 11.0 : 1.0;
        boss.setPos(arena.getX() + 0.5, arena.getY() + entranceHeight, arena.getZ() + 8.5);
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

        boss.setTarget(null);
        boss.getNavigation().stop();
        Trial trial = new Trial(player.getUUID(), source, sourcePos.immutable(), artefact,
                arenaLevel, arena, boss, originalBlocks, player.position(), player.getYRot(), player.getXRot());
        trial.bossBar.addPlayer(player);
        trial.bossBar.setProgress(1.0F);
        ACTIVE.put(player.getUUID(), trial);
        ((TrialBossEntity) boss).triggerAnim("combat", "rise");

        player.teleportTo(arenaLevel, arena.getX() + 0.5, arena.getY() + 1.0,
                arena.getZ() - 5.5, Set.of(), player.getYRot(), player.getXRot(), false);
        double lookX = boss.getX() - player.getX();
        double lookY = boss.getY() + boss.getBbHeight() * 0.55 - player.getEyeY();
        double lookZ = boss.getZ() - player.getZ();
        float cinematicYaw = (float) (Math.toDegrees(Math.atan2(lookZ, lookX)) - 90.0);
        float cinematicPitch = (float) -Math.toDegrees(Math.atan2(lookY, Math.sqrt(lookX * lookX + lookZ * lookZ)));
        ServerPlayNetworking.send(player,
                new TrialCinematicPayload(cinematicYaw, cinematicPitch, "trial_intro", 45));
        player.sendSystemMessage(Component.literal("TRIAL OF " + artefact.toUpperCase()
                + ": Defeat " + bossName(artefact) + " to claim the artefact."));
        arenaLevel.playSound(null, arena, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.0F, 0.8F);
        arenaLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                arena.getX() + 0.5, arena.getY() + 1.0, arena.getZ() + 0.5,
                100, 5.0, 2.0, 5.0, 0.12);
        switch (artefact) {
            case "staff" -> {
                // The Arcanist tears open a dark rift before stepping into the arena.
                arenaLevel.sendParticles(ParticleTypes.PORTAL, boss.getX(), boss.getY() + 1.0,
                        boss.getZ(), 150, 1.0, 1.6, 1.0, 0.18);
                arenaLevel.sendParticles(ParticleTypes.SOUL, boss.getX(), boss.getY() + 1.0,
                        boss.getZ(), 85, 0.8, 1.2, 0.8, 0.06);
                arenaLevel.playSound(null, boss.blockPosition(), SoundEvents.END_PORTAL_SPAWN,
                        SoundSource.HOSTILE, 1.7F, 0.7F);
            }
            case "crown" -> {
                // The Astral Guardian descends from the heavens in a column of light.
                arenaLevel.sendParticles(ParticleTypes.END_ROD, boss.getX(), boss.getY() + 1.0,
                        boss.getZ(), 110, 0.8, 2.5, 0.8, 0.08);
                arenaLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, boss.getX(), boss.getY(),
                        boss.getZ(), 75, 0.7, 1.2, 0.7, 0.08);
                arenaLevel.playSound(null, boss.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                        SoundSource.HOSTILE, 1.4F, 1.3F);
            }
            default -> {
                // The Forgemaster awakens from the foundry floor directly before the player.
                arenaLevel.sendParticles(ParticleTypes.LAVA, boss.getX(), arena.getY() + 1.0,
                        boss.getZ(), 95, 1.0, 0.25, 1.0, 0.035);
                arenaLevel.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, boss.getX(),
                        arena.getY() + 1.0, boss.getZ(), 75, 0.8, 1.2, 0.8, 0.02);
                arenaLevel.playSound(null, boss.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
                        SoundSource.HOSTILE, 1.8F, 0.5F);
            }
        }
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
                    trial.arena.getY() + 1.0, trial.arena.getZ() + 0.5) > 900.0) {
                player.teleportTo(trial.arenaLevel, trial.arena.getX() + 0.5,
                        trial.arena.getY() + 1.0, trial.arena.getZ() - 5.5,
                        Set.of(), player.getYRot(), player.getXRot(), false);
            }

            trial.ticksActive++;
            trial.bossBar.setProgress(Math.max(0.0F, Math.min(1.0F,
                    trial.boss.getHealth() / Math.max(1.0F, trial.boss.getMaxHealth()))));
            tickBossAbility(player, trial);

            // Only a genuine death completes the trial. A failed or removed spawn
            // must never be mistaken for a victory.
            // Give the spawned guardian time to initialise, and only award victory
            // when its health has actually reached zero during the encounter.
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

    /** True when a block is inside any currently active trial sanctuary. */
    public static boolean isProtectedArenaBlock(Level level, BlockPos pos) {
        for (Trial trial : ACTIVE.values()) {
            if (trial.arenaLevel != level) continue;
            if (Math.abs(pos.getX() - trial.arena.getX()) <= ARENA_SIZE / 2
                    && Math.abs(pos.getZ() - trial.arena.getZ()) <= ARENA_SIZE / 2
                    && pos.getY() >= trial.arena.getY() - 1
                    && pos.getY() <= trial.arena.getY() + ARENA_WALL_HEIGHT) {
                return true;
            }
        }
        return false;
    }

    private static void succeed(ServerPlayer player, Trial trial) {
        ACTIVE.remove(trial.owner);
        trial.bossBar.removeAllPlayers();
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
        trial.bossBar.removeAllPlayers();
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

        // Bosses hold their arena positions. Every attack has a readable windup,
        // a local hit zone and a recovery window in which the player can retaliate.
        boss.setTarget(null);
        boss.getNavigation().stop();

        if (trial.attackWindup > 0) {
            trial.attackWindup--;
            if (trial.attackWindup == 0) resolveBossAttack(player, trial);
            return;
        }
        if (trial.attackCooldown > 0) {
            trial.attackCooldown--;
            return;
        }

        int interval = switch (trial.artefact) {
            case "staff" -> 105;
            case "crown" -> 115;
            default -> 125;
        };
        if (trial.ticksActive < 45 || trial.ticksActive % interval != 0) return;

        trial.attackWindup = switch (trial.artefact) {
            case "staff" -> 24;
            case "crown" -> 38;
            default -> 45;
        };
        trial.attackCooldown = switch (trial.artefact) {
            case "staff" -> 86;
            case "crown" -> 105;
            default -> 115;
        };

        ServerLevel level = trial.arenaLevel;
        ((TrialBossEntity) boss).triggerAnim("combat", "attack");
        switch (trial.artefact) {
            case "staff" -> {
                level.sendParticles(ParticleTypes.WITCH, boss.getX(), boss.getY() + 1.4,
                        boss.getZ(), 55, 0.55, 0.7, 0.55, 0.04);
                level.playSound(null, boss.blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK,
                        SoundSource.HOSTILE, 1.2F, 0.7F);
            }
            case "crown" -> {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 0.1,
                        player.getZ(), 70, 1.0, 0.08, 1.0, 0.03);
                level.playSound(null, boss.blockPosition(), SoundEvents.BEACON_POWER_SELECT,
                        SoundSource.HOSTILE, 1.3F, 1.5F);
            }
            default -> {
                level.sendParticles(ParticleTypes.LAVA, boss.getX(), boss.getY() + 0.2,
                        boss.getZ(), 38, 0.9, 0.25, 0.9, 0.025);
                level.sendParticles(ParticleTypes.FLAME, boss.getX(), boss.getY() + 0.2,
                        boss.getZ(), 45, 1.0, 0.1, 1.0, 0.035);
                level.playSound(null, boss.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
                        SoundSource.HOSTILE, 1.5F, 0.55F);
            }
        }
    }

    private static void resolveBossAttack(ServerPlayer player, Trial trial) {
        Mob boss = trial.boss;
        if (!boss.isAlive() || !player.isAlive()) return;
        ServerLevel level = trial.arenaLevel;
        double distance = boss.distanceTo(player);
        boolean enraged = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) < 0.45F;

        switch (trial.artefact) {
            case "staff" -> {
                // The Arcanist's bolt reaches across the arena but deals modest damage.
                level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0,
                        player.getZ(), 36, 0.45, 0.65, 0.45, 0.045);
                level.sendParticles(ParticleTypes.ENCHANT, boss.getX(), boss.getY() + 1.5,
                        boss.getZ(), 22, 0.45, 0.55, 0.45, 0.08);
                player.hurt(player.damageSources().mobAttack(boss), enraged ? 7.0F : 5.0F);
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 0));
            }
            case "crown" -> {
                // A marked shockwave with a small hit radius and restrained knockback.
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, boss.getX(), boss.getY() + 0.4,
                        boss.getZ(), 95, 2.3, 0.25, 2.3, 0.12);
                level.playSound(null, boss.blockPosition(), SoundEvents.LIGHTNING_BOLT_IMPACT,
                        SoundSource.HOSTILE, 1.1F, 1.2F);
                if (distance <= 6.5) {
                    player.hurt(player.damageSources().mobAttack(boss), enraged ? 9.0F : 7.0F);
                    player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 35, 0));
                    Vec3 away = player.position().subtract(boss.position());
                    if (away.lengthSqr() > 0.001) {
                        player.setDeltaMovement(player.getDeltaMovement().add(away.normalize().scale(0.35)
                                .add(0.0, 0.12, 0.0)));
                    }
                }
            }
            case "super_staff" -> {
                // The Forgemaster's slam only punishes players who stay close.
                level.sendParticles(ParticleTypes.FLAME, boss.getX(), boss.getY() + 0.35,
                        boss.getZ(), 85, 2.6, 0.2, 2.6, 0.055);
                level.sendParticles(ParticleTypes.CLOUD, boss.getX(), boss.getY() + 0.2,
                        boss.getZ(), 35, 1.8, 0.08, 1.8, 0.06);
                level.playSound(null, boss.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(),
                        SoundSource.HOSTILE, 1.0F, 0.7F);
                if (distance <= 5.5) {
                    player.hurt(player.damageSources().mobAttack(boss), enraged ? 11.0F : 8.0F);
                    Vec3 away = player.position().subtract(boss.position());
                    if (away.lengthSqr() > 0.001) {
                        player.setDeltaMovement(player.getDeltaMovement().add(away.normalize().scale(0.5)
                                .add(0.0, 0.18, 0.0)));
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
                    level.setBlock(origin.offset(x, 7, z), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), 3);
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
        net.minecraft.world.phys.AABB bounds = new net.minecraft.world.phys.AABB(
                trial.arena.getX() - ARENA_SIZE / 2.0, trial.arena.getY() - 2.0,
                trial.arena.getZ() - ARENA_SIZE / 2.0,
                trial.arena.getX() + ARENA_SIZE / 2.0 + 1.0,
                trial.arena.getY() + ARENA_WALL_HEIGHT + 3.0,
                trial.arena.getZ() + ARENA_SIZE / 2.0 + 1.0);
        for (Mob mob : trial.arenaLevel.getEntitiesOfClass(Mob.class, bounds, Mob::isAlive)) {
            mob.discard();
        }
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
        private boolean minionsSummoned;
        private int attackWindup;
        private int attackCooldown;
        private final ServerBossEvent bossBar;

        private Trial(UUID owner, ServerLevel source, BlockPos sourcePos, String artefact,
                      ServerLevel arenaLevel, BlockPos arena, Mob boss,
                      Map<BlockPos, BlockState> originalBlocks, Vec3 returnPosition,
                      float returnYaw, float returnPitch) {
            this.owner = owner;
            this.bossBar = new ServerBossEvent(Component.literal(bossName(artefact)),
                    switch (artefact) {
                        case "staff" -> BossEvent.BossBarColor.PURPLE;
                        case "crown" -> BossEvent.BossBarColor.BLUE;
                        default -> BossEvent.BossBarColor.RED;
                    }, BossEvent.BossBarOverlay.PROGRESS);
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

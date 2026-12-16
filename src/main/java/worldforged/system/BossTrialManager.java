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
import net.minecraft.world.entity.EquipmentSlot;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import worldforged.network.TrialCinematicPayload;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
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
        boss.setHealth(boss.getMaxHealth());
        boss.setCustomName(Component.literal(bossName(artefact)));
        boss.setCustomNameVisible(true);
        boss.setPersistenceRequired();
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
        trial.entranceTicks = (artefact.equals("staff") || artefact.equals("crown")) ? 40 : 0;
        ACTIVE.put(player.getUUID(), trial);

        // Staff and Crown remain visibly equipped during their trials.
        // Aetherium stays at the altar: the Forgemaster guards it, and the
        // player must collect it from the altar after the encounter.
        if (!artefact.equals("super_staff")) {
            ItemStack trialArtefact = new ItemStack(BuiltInRegistries.ITEM.getValue(
                    Identifier.fromNamespaceAndPath("worldforged", artefact)));
            if (artefact.equals("crown")) {
            ItemStack oldHelmet = player.getItemBySlot(EquipmentSlot.HEAD).copy();
            if (!oldHelmet.isEmpty()) {
                if (!player.getInventory().add(oldHelmet.copy())) {
                    source.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                            source, player.getX(), player.getY() + 0.5, player.getZ(), oldHelmet.copy()));
                }
            }
            player.setItemSlot(EquipmentSlot.HEAD, trialArtefact);
        } else {
            ItemStack oldMainHand = player.getMainHandItem().copy();
            if (!oldMainHand.isEmpty()) {
                if (!player.getInventory().add(oldMainHand.copy())) {
                    source.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                            source, player.getX(), player.getY() + 0.5, player.getZ(), oldMainHand.copy()));
                }
            }
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, trialArtefact);
            }
        }

        // A brief camera glance at the pedestal is the only player cutscene.
        // The artefact is equipped before the transition, then the player vanishes.
        if (artefact.equals("staff") || artefact.equals("crown")) {
            double dx = sourcePos.getX() + 0.5 - player.getX();
            double dy = sourcePos.getY() + 1.15 - player.getEyeY();
            double dz = sourcePos.getZ() + 0.5 - player.getZ();
            float pickupYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pickupPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            trial.entranceTicks = 24;
            ServerPlayNetworking.send(player, new TrialCinematicPayload(
                    pickupYaw, pickupPitch, "pedestal_pickup", 24,
                    sourcePos.getX() + 0.5, sourcePos.getY() + 1.1, sourcePos.getZ() + 0.5));
        }

        if (trial.entranceTicks == 0) {
            player.teleportTo(arenaLevel, arena.getX() + 0.5, arena.getY() + 1.0,
                    arena.getZ() - 5.5, Set.of(), player.getYRot(), player.getXRot(), false);
            trial.bossBar.addPlayer(player);
            trial.bossBar.setProgress(1.0F);
        }
        player.sendSystemMessage(Component.literal(artefact.equals("super_staff")
                ? "TRIAL OF AETHERIUM: Defeat the Forgemaster. Aetherium will remain at the altar for you to collect."
                : "TRIAL OF " + artefact.toUpperCase()
                + ": Defeat " + bossName(artefact) + " to claim the artefact."));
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

            if (trial.entranceTicks > 0) {
                trial.entranceTicks--;
                if (trial.entranceTicks == 0) {
                    ServerLevel level = trial.arenaLevel;
                    Vec3 pickupPosition = player.position();
                    trial.source.sendParticles(ParticleTypes.REVERSE_PORTAL,
                            pickupPosition.x, pickupPosition.y + 1.0, pickupPosition.z,
                            55, 0.55, 0.9, 0.55, 0.12);
                    trial.source.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                            SoundSource.PLAYERS, 1.25F, 0.75F);
                    player.teleportTo(trial.arenaLevel, trial.arena.getX() + 0.5,
                            trial.arena.getY() + 1.0, trial.arena.getZ() - 5.5,
                            Set.of(), player.getYRot(), player.getXRot(), false);
                    trial.bossBar.addPlayer(player);
                    trial.bossBar.setProgress(1.0F);
                    trial.boss.setTarget(player);
                    level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0,
                            player.getZ(), 75, 0.7, 1.0, 0.7, 0.12);
                    level.playSound(null, trial.arena, SoundEvents.WITHER_SPAWN,
                            SoundSource.HOSTILE, 1.8F, 0.85F);
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                            trial.boss.getX(), trial.boss.getY() + 1.0, trial.boss.getZ(),
                            90, 1.2, 1.6, 1.2, 0.12);
                }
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
        // The Forgemaster guards the Aetherium, but does not hand it to the player.
        // It is restored to the altar for a separate collection interaction.
        returnPlayer(player, trial);
        if (trial.artefact.equals("super_staff")) {
            ItemStack reward = new ItemStack(ModItems.SUPER_STAFF);
            reward.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    Component.translatable("item.worldforged.super_staff"));
            if (!player.getInventory().add(reward)) {
                trial.source.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                        trial.source, trial.returnPosition.x, trial.returnPosition.y + 0.6,
                        trial.returnPosition.z, reward));
            }
            player.sendSystemMessage(Component.literal(
                    "FORGEMASTER DEFEATED. Aetherium is now yours."));
        } else {
            player.sendSystemMessage(Component.literal("TRIAL COMPLETE. " + trial.artefact.toUpperCase()
                    + " is yours."));
        }
        trial.arenaLevel.playSound(null, trial.arena, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                SoundSource.PLAYERS, 1.5F, 0.9F);
        clearArena(trial);
    }

    private static void fail(ServerPlayer player, Trial trial) {
        ACTIVE.remove(trial.owner);
        trial.bossBar.removeAllPlayers();
        trial.boss.discard();
        // Remove the trial copy on defeat, then return the display to its source.
        Identifier lostId = Identifier.fromNamespaceAndPath("worldforged", trial.artefact);
        if (!trial.artefact.equals("super_staff") && trial.artefact.equals("crown")
                && BuiltInRegistries.ITEM.getKey(player.getItemBySlot(EquipmentSlot.HEAD).getItem()).equals(lostId)) {
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        } else if (!trial.artefact.equals("super_staff") && !trial.artefact.equals("crown")
                && BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).equals(lostId)) {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        if (!trial.artefact.equals("super_staff")) {
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                if (!stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(lostId)) {
                    stack.shrink(1);
                    break;
                }
            }
        }
        returnPlayer(player, trial);
        player.sendSystemMessage(Component.literal("TRIAL FAILED. The artefact has been lost and must be reclaimed."));
        clearArena(trial);
        if (trial.artefact.equals("super_staff")) {
            worldforged.block.FusionAltarBlock.restoreAetheriumDisplay(trial.source, trial.sourcePos);
        } else if (trial.source.getBlockState(trial.sourcePos).getBlock() instanceof worldforged.block.PedestalBlock) {
            worldforged.block.PedestalBlock.restoreDisplayedItem(trial.source, trial.sourcePos,
                    Identifier.fromNamespaceAndPath("worldforged", trial.artefact));
        } else if (trial.artefact.equals("super_staff")) {
            // The fusion sequence may leave the altar's blockstate reset; the
            // source position remains authoritative even if its display vanished.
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
        // The player is the only valid target in this private arena.
        // Let the boss path and fight instead of cancelling its AI every tick.
        boss.setTarget(player);

        // The Arcanist's second phase calls two spectral Vexes into the duel.
        // They are confined to this trial and removed when its arena is cleared.
        if (trial.artefact.equals("staff") && !trial.minionsSummoned
                && boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) <= 0.60F) {
            trial.minionsSummoned = true;
            for (int side : new int[]{-1, 1}) {
                Mob minion = EntityTypes.VEX.create(trial.arenaLevel, EntitySpawnReason.TRIGGERED);
                if (minion == null) continue;
                minion.setPos(boss.getX() + side * 2.0, boss.getY() + 1.0, boss.getZ() + 1.5);
                minion.setTarget(player);
                minion.setPersistenceRequired();
                trial.arenaLevel.addFreshEntity(minion);
            }
            trial.arenaLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    boss.getX(), boss.getY() + 1.0, boss.getZ(), 100, 1.0, 1.3, 1.0, 0.12);
            trial.arenaLevel.sendParticles(ParticleTypes.SOUL,
                    boss.getX(), boss.getY() + 1.0, boss.getZ(), 65, 0.8, 1.0, 0.8, 0.08);
            trial.arenaLevel.playSound(null, boss.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON,
                    SoundSource.HOSTILE, 1.6F, 0.7F);
        }

        if (trial.attackWindup > 0) {
            trial.attackWindup--;
            if (trial.attackWindup == 0) resolveBossAttack(player, trial);
            return;
        }
        if (trial.attackCooldown > 0) {
            trial.attackCooldown--;
            return;
        }
        if (trial.ticksActive < 50) return;

        trial.activeAttack = trial.attackSequence++ % 4;
        trial.attackTarget = player.position();
        if (trial.artefact.equals("staff") && trial.activeAttack == 2) {
            // The Arcanist folds space and reappears on a flank before its rift strike.
            Vec3 oldPosition = boss.position();
            Vec3 away = boss.position().subtract(player.position());
            double angle = Math.atan2(away.z, away.x) + Math.PI * 0.72;
            double flankX = player.getX() + Math.cos(angle) * 7.0;
            double flankZ = player.getZ() + Math.sin(angle) * 7.0;
            levelTeleportEffect(trial.arenaLevel, oldPosition);
            boss.setPos(flankX, player.getY(), flankZ);
            levelTeleportEffect(trial.arenaLevel, boss.position());
            trial.arenaLevel.playSound(null, boss.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.HOSTILE, 1.6F, 0.55F);
        }
        trial.attackWindup = switch (trial.artefact) {
            case "staff" -> trial.activeAttack == 1 ? 42 : (trial.activeAttack == 3 ? 34 : 28);
            case "crown" -> trial.activeAttack == 2 ? 48 : (trial.activeAttack == 3 ? 52 : 38);
            default -> trial.activeAttack == 1 ? 52 : (trial.activeAttack == 3 ? 58 : 43);
        };
        boolean enraged = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) < 0.45F;
        trial.attackCooldown = switch (trial.artefact) {
            case "staff" -> enraged ? 58 : 82;
            case "crown" -> enraged ? 66 : 94;
            default -> enraged ? 72 : 105;
        };

        ServerLevel level = trial.arenaLevel;
        switch (trial.artefact) {
            case "staff" -> {
                if (trial.activeAttack == 0) {
                    level.sendParticles(ParticleTypes.WITCH, boss.getX(), boss.getY() + 1.4,
                            boss.getZ(), 55, 0.55, 0.7, 0.55, 0.04);
                } else if (trial.activeAttack == 1) {
                    ring(level, trial.attackTarget, 3.4, ParticleTypes.SOUL_FIRE_FLAME, 28);
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, trial.attackTarget.x,
                            trial.attackTarget.y + 0.1, trial.attackTarget.z, 45, 1.5, 0.2, 1.5, 0.03);
                } else if (trial.activeAttack == 2) {
                    level.sendParticles(ParticleTypes.PORTAL, boss.getX(), boss.getY() + 1.0,
                            boss.getZ(), 90, 0.8, 1.0, 0.8, 0.12);
                    level.sendParticles(ParticleTypes.ENCHANT, trial.attackTarget.x,
                            trial.attackTarget.y + 1.0, trial.attackTarget.z, 35, 0.7, 0.8, 0.7, 0.08);
                } else {
                    ring(level, trial.attackTarget, 5.0, ParticleTypes.WITCH, 55);
                    level.sendParticles(ParticleTypes.SOUL, trial.attackTarget.x,
                            trial.attackTarget.y + 1.2, trial.attackTarget.z, 65, 1.0, 1.0, 1.0, 0.12);
                }
                level.playSound(null, boss.blockPosition(), SoundEvents.EVOKER_PREPARE_ATTACK,
                        SoundSource.HOSTILE, 1.2F, 0.7F + trial.activeAttack * 0.18F);
            }
            case "crown" -> {
                if (trial.activeAttack == 0) {
                    ring(level, trial.attackTarget, 6.0, ParticleTypes.ELECTRIC_SPARK, 44);
                } else if (trial.activeAttack == 1) {
                    ring(level, trial.attackTarget, 2.8, ParticleTypes.END_ROD, 32);
                    level.sendParticles(ParticleTypes.FIREWORK, trial.attackTarget.x,
                            trial.attackTarget.y + 8.0, trial.attackTarget.z, 18, 0.8, 0.3, 0.8, 0.02);
                } else if (trial.activeAttack == 2) {
                    line(level, boss.position().add(0, 1.2, 0), trial.attackTarget.add(0, 1.0, 0),
                            ParticleTypes.END_ROD, 22);
                } else {
                    ring(level, trial.attackTarget, 4.2, ParticleTypes.END_ROD, 64);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, trial.attackTarget.x,
                            trial.attackTarget.y + 0.3, trial.attackTarget.z, 80, 1.8, 1.2, 1.8, 0.08);
                }
                level.playSound(null, boss.blockPosition(), SoundEvents.BEACON_POWER_SELECT,
                        SoundSource.HOSTILE, 1.3F, 1.2F + trial.activeAttack * 0.12F);
            }
            default -> {
                if (trial.activeAttack == 0) {
                    ring(level, boss.position(), 5.0, ParticleTypes.FLAME, 40);
                    level.sendParticles(ParticleTypes.LAVA, boss.getX(), boss.getY() + 0.2,
                            boss.getZ(), 30, 0.9, 0.25, 0.9, 0.025);
                } else if (trial.activeAttack == 1) {
                    line(level, boss.position(), trial.attackTarget, ParticleTypes.FLAME, 26);
                    line(level, boss.position().add(0, 0.1, 0), trial.attackTarget,
                            ParticleTypes.LAVA, 12);
                } else if (trial.activeAttack == 2) {
                    ring(level, boss.position(), 8.0, ParticleTypes.LAVA, 48);
                    level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, boss.getX(),
                            boss.getY() + 1.0, boss.getZ(), 45, 1.2, 0.8, 1.2, 0.025);
                } else {
                    ring(level, trial.attackTarget, 4.0, ParticleTypes.FLAME, 70);
                    level.sendParticles(ParticleTypes.LAVA, trial.attackTarget.x,
                            trial.attackTarget.y + 5.0, trial.attackTarget.z, 30, 0.8, 1.2, 0.8, 0.04);
                }
                level.playSound(null, boss.blockPosition(), SoundEvents.IRON_GOLEM_REPAIR,
                        SoundSource.HOSTILE, 1.5F, 0.48F + trial.activeAttack * 0.12F);
            }
        }
    }

    private static void resolveBossAttack(ServerPlayer player, Trial trial) {
        Mob boss = trial.boss;
        if (!boss.isAlive() || !player.isAlive()) return;
        ServerLevel level = trial.arenaLevel;
        Vec3 target = trial.attackTarget;
        Vec3 playerPos = player.position();
        double targetDistance = playerPos.distanceTo(target);
        boolean enraged = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) < 0.45F;
        float bonus = enraged ? 2.0F : 0.0F;

        switch (trial.artefact) {
            case "staff" -> {
                if (trial.activeAttack == 0) {
                    // Arcane bolt: reliable ranged pressure.
                    level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0,
                            player.getZ(), 36, 0.45, 0.65, 0.45, 0.045);
                    player.hurt(player.damageSources().mobAttack(boss), 5.0F + bonus);
                    player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 0));
                } else if (trial.activeAttack == 1) {
                    // Delayed rune detonation: step out of the marked circle.
                    ring(level, target, 3.4, ParticleTypes.SOUL, 42);
                    if (targetDistance <= 3.4) {
                        player.hurt(player.damageSources().magic(), 8.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 45, 0));
                    }
                } else if (trial.activeAttack == 2) {
                    // Rift burst: a close-range teleport strike. Keep distance to avoid it.
                    level.sendParticles(ParticleTypes.PORTAL, boss.getX(), boss.getY() + 1.0,
                            boss.getZ(), 100, 1.0, 1.2, 1.0, 0.15);
                    if (boss.distanceTo(player) <= 8.0) {
                        player.hurt(player.damageSources().magic(), 7.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0));
                    }
                } else {
                    // Arcane detonation: a wide marked rune that can be escaped before it bursts.
                    if (targetDistance <= 5.0) {
                        player.hurt(player.damageSources().magic(), 10.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 35, 0));
                    }
                    ring(level, target, 5.0, ParticleTypes.SOUL, 55);
                }
            }
            case "crown" -> {
                if (trial.activeAttack == 0) {
                    // Ground shockwave. Jump or get beyond the ring.
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, boss.getX(), boss.getY() + 0.4,
                            boss.getZ(), 95, 2.3, 0.25, 2.3, 0.12);
                    if (boss.distanceTo(player) <= 6.0) {
                        player.hurt(player.damageSources().mobAttack(boss), 7.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 35, 0));
                    }
                } else if (trial.activeAttack == 1) {
                    // Astral starfall targets the player's earlier position.
                    if (targetDistance <= 2.8) {
                        player.hurt(player.damageSources().magic(), 9.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 1));
                    }
                    level.sendParticles(ParticleTypes.END_ROD, target.x, target.y + 0.3,
                            target.z, 70, 1.0, 0.5, 1.0, 0.08);
                } else if (trial.activeAttack == 2) {
                    // A narrow lance. Moving sideways breaks the line.
                    if (distanceToSegment(playerPos.add(0, 0.9, 0),
                            boss.position().add(0, 1.2, 0), target.add(0, 1.0, 0)) < 1.45) {
                        player.hurt(player.damageSources().mobAttack(boss), 10.0F + bonus);
                    }
                    line(level, boss.position().add(0, 1.2, 0), target.add(0, 1.0, 0),
                            ParticleTypes.ELECTRIC_SPARK, 35);
                } else {
                    // Astral judgement: a delayed celestial pillar over the marked location.
                    if (targetDistance <= 4.2) {
                        player.hurt(player.damageSources().mobAttack(boss), 12.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 18, 0));
                    }
                    level.sendParticles(ParticleTypes.END_ROD, target.x, target.y + 5.0,
                            target.z, 65, 0.45, 2.2, 0.45, 0.06);
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, target.x, target.y + 0.2,
                            target.z, 95, 1.4, 0.25, 1.4, 0.08);
                }
            }
            case "super_staff" -> {
                if (trial.activeAttack == 0) {
                    // Hammer slam: punish standing too close to the Forgemaster.
                    level.sendParticles(ParticleTypes.FLAME, boss.getX(), boss.getY() + 0.35,
                            boss.getZ(), 85, 2.6, 0.2, 2.6, 0.055);
                    if (boss.distanceTo(player) <= 5.0) {
                        player.hurt(player.damageSources().mobAttack(boss), 8.0F + bonus);
                        knockBackGently(player, boss, 0.32);
                    }
                } else if (trial.activeAttack == 1) {
                    // Molten fissure travels along the marked line from the boss.
                    if (distanceToSegment(playerPos.add(0, 0.8, 0),
                            boss.position(), target) < 1.6) {
                        player.hurt(player.damageSources().mobAttack(boss), 9.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0));
                    }
                    line(level, boss.position(), target, ParticleTypes.FLAME, 45);
                } else if (trial.activeAttack == 2) {
                    // Furnace pulse is broad but can be escaped by creating distance.
                    if (boss.distanceTo(player) <= 8.0) {
                        player.hurt(player.damageSources().mobAttack(boss), 7.0F + bonus);
                        knockBackGently(player, boss, 0.28);
                    }
                    ring(level, boss.position(), 8.0, ParticleTypes.LAVA, 52);
                } else {
                    // Molten meteor: a delayed blast at the player's previous position.
                    if (targetDistance <= 4.0) {
                        player.hurt(player.damageSources().mobAttack(boss), 12.0F + bonus);
                        player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 55, 0));
                    }
                    ring(level, target, 4.0, ParticleTypes.FLAME, 70);
                    level.sendParticles(ParticleTypes.LAVA, target.x, target.y + 4.0,
                            target.z, 28, 0.7, 1.0, 0.7, 0.04);
                }
            }
        }
        boolean enragedNow = boss.getHealth() / Math.max(1.0F, boss.getMaxHealth()) < 0.45F;
        trial.attackCooldown = switch (trial.artefact) {
            case "staff" -> enragedNow ? 58 : 76;
            case "crown" -> enragedNow ? 66 : 88;
            default -> enragedNow ? 72 : 98;
        };
    }

    private static void levelTeleportEffect(ServerLevel level, Vec3 position) {
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, position.x, position.y + 1.0,
                position.z, 65, 0.55, 0.9, 0.55, 0.12);
        level.sendParticles(ParticleTypes.WITCH, position.x, position.y + 1.0,
                position.z, 24, 0.4, 0.6, 0.4, 0.05);
    }

    private static void ring(ServerLevel level, Vec3 centre, double radius,
                             net.minecraft.core.particles.ParticleOptions particle, int count) {
        for (int i = 0; i < count; i++) {
            double angle = Math.PI * 2.0 * i / count;
            level.sendParticles(particle, centre.x + Math.cos(angle) * radius,
                    centre.y + 0.12, centre.z + Math.sin(angle) * radius,
                    1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    private static void line(ServerLevel level, Vec3 from, Vec3 to,
                             net.minecraft.core.particles.ParticleOptions particle, int count) {
        Vec3 delta = to.subtract(from);
        for (int i = 0; i <= count; i++) {
            Vec3 point = from.add(delta.scale((double) i / count));
            level.sendParticles(particle, point.x, point.y + 0.15, point.z, 1,
                    0.0, 0.0, 0.0, 0.0);
        }
    }

    private static double distanceToSegment(Vec3 point, Vec3 start, Vec3 end) {
        Vec3 segment = end.subtract(start);
        double lengthSquared = segment.lengthSqr();
        if (lengthSquared < 0.0001) return point.distanceTo(start);
        double t = Math.max(0.0, Math.min(1.0, point.subtract(start).dot(segment) / lengthSquared));
        return point.distanceTo(start.add(segment.scale(t)));
    }

    private static void knockBackGently(ServerPlayer player, Mob boss, double strength) {
        Vec3 away = player.position().subtract(boss.position());
        if (away.lengthSqr() > 0.001) {
            player.setDeltaMovement(player.getDeltaMovement().add(
                    away.normalize().scale(strength).add(0.0, 0.10, 0.0)));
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
        var roomLight = switch (artefact) {
            case "staff" -> Blocks.GLOWSTONE.defaultBlockState();
            case "crown" -> Blocks.SEA_LANTERN.defaultBlockState();
            default -> Blocks.SHROOMLIGHT.defaultBlockState();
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
        // Stronger perimeter lighting keeps the entire arena readable while
        // retaining each guardian's colour palette and atmosphere.
        for (int offset = -18; offset <= 18; offset += 6) {
            for (int height : new int[]{3, 7, 10}) {
                level.setBlock(origin.offset(offset, height, -18), roomLight, 3);
                level.setBlock(origin.offset(offset, height, 18), roomLight, 3);
                level.setBlock(origin.offset(-18, height, offset), roomLight, 3);
                level.setBlock(origin.offset(18, height, offset), roomLight, 3);
            }
        }
        for (int x : new int[]{-12, -4, 4, 12}) {
            for (int z : new int[]{-12, -4, 4, 12}) {
                level.setBlock(origin.offset(x, 11, z), roomLight, 3);
            }
        }
        // The Arcanist's chamber is deliberately brighter than the other
        // sanctuaries: dense wall sconces and a broad ceiling-light grid keep
        // the purple palette visible without flattening the room's atmosphere.
        if (artefact.equals("staff")) {
            for (int offset = -18; offset <= 18; offset += 3) {
                for (int height : new int[]{2, 5, 8, 11}) {
                    level.setBlock(origin.offset(offset, height, -18), Blocks.GLOWSTONE.defaultBlockState(), 3);
                    level.setBlock(origin.offset(offset, height, 18), Blocks.GLOWSTONE.defaultBlockState(), 3);
                    level.setBlock(origin.offset(-18, height, offset), Blocks.GLOWSTONE.defaultBlockState(), 3);
                    level.setBlock(origin.offset(18, height, offset), Blocks.GLOWSTONE.defaultBlockState(), 3);
                }
            }
            for (int x = -15; x <= 15; x += 5) {
                for (int z = -15; z <= 15; z += 5) {
                    level.setBlock(origin.offset(x, 11, z), Blocks.GLOWSTONE.defaultBlockState(), 3);
                }
            }
            // Add a second, inset ceiling layer directly above the arena floor.
            // The existing wall lights alone leave the centre of this large room dim.
            for (int x = -15; x <= 15; x += 5) {
                for (int z = -15; z <= 15; z += 5) {
                    level.setBlock(origin.offset(x, 12, z), Blocks.SEA_LANTERN.defaultBlockState(), 3);
                }
            }
            // Invisible maximum-level light sources fill the gaps between the visible sconces.
            // This keeps the Arcanist arena bright even when the ceiling and pillars cast shadows.
            var invisibleLight = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
            for (int x = -15; x <= 15; x += 5) {
                for (int z = -15; z <= 15; z += 5) {
                    for (int y : new int[]{2, 6, 10}) {
                        level.setBlock(origin.offset(x, y, z), invisibleLight, 3);
                    }
                }
            }
            // Low-level light around the combat floor prevents deep shadows between pillars.
            for (int offset = -15; offset <= 15; offset += 5) {
                level.setBlock(origin.offset(offset, 2, -10), Blocks.GLOWSTONE.defaultBlockState(), 3);
                level.setBlock(origin.offset(offset, 2, 10), Blocks.GLOWSTONE.defaultBlockState(), 3);
                level.setBlock(origin.offset(-10, 2, offset), Blocks.GLOWSTONE.defaultBlockState(), 3);
                level.setBlock(origin.offset(10, 2, offset), Blocks.GLOWSTONE.defaultBlockState(), 3);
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
        private int entranceTicks = 36;
        private boolean minionsSummoned;
        private int attackWindup;
        private int attackCooldown;
        private int attackSequence;
        private int activeAttack;
        private Vec3 attackTarget = Vec3.ZERO;
        private final ServerBossEvent bossBar;

        private Trial(UUID owner, ServerLevel source, BlockPos sourcePos, String artefact,
                      ServerLevel arenaLevel, BlockPos arena, Mob boss,
                      Map<BlockPos, BlockState> originalBlocks, Vec3 returnPosition,
                      float returnYaw, float returnPitch) {
            this.owner = owner;
            this.bossBar = new ServerBossEvent(UUID.randomUUID(), Component.literal(bossName(artefact)),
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

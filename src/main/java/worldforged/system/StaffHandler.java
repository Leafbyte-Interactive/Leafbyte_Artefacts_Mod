package worldforged.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import worldforged.network.TrialCinematicPayload;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import worldforged.item.ModItems;

public final class StaffHandler {
    private static final Map<UUID, LivingEntity> SOUL_DRAINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> EXPLOSION_READY_AT = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CATACLYSM_CHARGES = new ConcurrentHashMap<>();
    private static final int CATACLYSM_CHARGE_TICKS = 80;
    private static final double SOUL_DRAIN_RANGE = 16.0;
    private static final double SUPER_EXPLOSION_RADIUS = 48.0;
    private static final float CATACLYSM_BLOCK_RADIUS = 42.0F;
    private static final int SUPER_EXPLOSION_COOLDOWN = 600;

    public static void attachSoulDrain(Player player, LivingEntity target) {
        SOUL_DRAINS.put(player.getUUID(), target);
    }

    public static void superExplosion(Player player) {
        if (player.level().isClientSide()) return;
        if (!player.getMainHandItem().is(ModItems.SUPER_STAFF)
                && !player.getOffhandItem().is(ModItems.SUPER_STAFF)) {
            player.sendSystemMessage(Component.literal("You must be holding Aetherion."));
            return;
        }
        if (CATACLYSM_CHARGES.containsKey(player.getUUID())) {
            player.sendSystemMessage(Component.literal("Cataclysm is already charging."));
            return;
        }

        int readyAt = EXPLOSION_READY_AT.getOrDefault(player.getUUID(), 0);
        if (player.tickCount < readyAt) {
            int seconds = Math.max(1, (readyAt - player.tickCount + 19) / 20);
            player.sendSystemMessage(Component.literal("Cataclysm recharging: " + seconds + "s."));
            return;
        }

        CATACLYSM_CHARGES.put(player.getUUID(), 0);
        player.sendSystemMessage(Component.literal("Aetherion is gathering power..."));
        if (player instanceof ServerPlayer serverPlayer) {
            double lx = player.getLookAngle().x;
            double lz = player.getLookAngle().z;
            float yaw = (float) (Math.toDegrees(Math.atan2(-lx, lz)));
            ServerPlayNetworking.send(serverPlayer,
                    new TrialCinematicPayload(yaw, 18.0F, "cataclysm_cast", CATACLYSM_CHARGE_TICKS,
                            player.getX(), player.getY() + 1.0, player.getZ()));
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.WITHER_SPAWN,
                SoundSource.PLAYERS, 1.4F, 1.35F);
    }

    private static void releaseSuperExplosion(Player player) {
        ServerLevel level = (ServerLevel) player.level();
        EXPLOSION_READY_AT.put(player.getUUID(), player.tickCount + SUPER_EXPLOSION_COOLDOWN);
        Vec3 centre = player.position().add(0.0, 0.5, 0.0);

        // A real vanilla explosion: it damages entities and destroys terrain, rather than
        // merely drawing explosion particles. TNT interaction gives it normal block-breaking rules.
        // Move the caster outside the blast's entity-damage query for this
        // synchronous operation, then restore them before the next server tick.
        // This protects the caster without granting lasting invulnerability.
        Vec3 originalPosition = player.position();
        float originalYaw = player.getYRot();
        float originalPitch = player.getXRot();
        // Vanilla's entity-damage query extends beyond the visible block radius.
        // Move well outside that query for the synchronous explosion, then restore
        // the caster immediately. A small offset still lets the blast hit its owner.
        player.setPos(centre.x + CATACLYSM_BLOCK_RADIUS * 2.5 + 16.0,
                originalPosition.y, centre.z);
        try {
            level.explode(player, centre.x, centre.y, centre.z,
                    CATACLYSM_BLOCK_RADIUS, false, Level.ExplosionInteraction.NONE);
        } finally {
            player.setPos(originalPosition.x, originalPosition.y, originalPosition.z);
            player.setYRot(originalYaw);
            player.setXRot(originalPitch);
        }

        // The visible shockwave and extra reach extend beyond the terrain blast.
        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(SUPER_EXPLOSION_RADIUS),
                entity -> entity != player && entity.isAlive()
                        && entity.distanceToSqr(player) <= SUPER_EXPLOSION_RADIUS * SUPER_EXPLOSION_RADIUS)) {
            double distance = Math.sqrt(target.distanceToSqr(player));
            double strength = 1.0 - distance / SUPER_EXPLOSION_RADIUS;
            if (distance > CATACLYSM_BLOCK_RADIUS) {
                target.hurt(player.damageSources().magic(), (float) (8.0 + 52.0 * strength));
            }
            if (distance > CATACLYSM_BLOCK_RADIUS && strength > 0.0) {
                Vec3 away = target.position().subtract(player.position());
                if (away.lengthSqr() > 0.0001) {
                    double push = 1.2 + 3.8 * strength;
                    target.setDeltaMovement(target.getDeltaMovement().add(
                            away.normalize().scale(push).add(0.0, 0.65 + strength, 0.0)));
                }
            }
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    18, 0.35, 0.45, 0.35, 0.09);
        }

        for (int ring = 1; ring <= 6; ring++) {
            double radius = SUPER_EXPLOSION_RADIUS * ring / 6.0;
            int points = ring * 56;
            for (int i = 0; i < points; i++) {
                double angle = Math.PI * 2.0 * i / points;
                double x = centre.x + Math.cos(angle) * radius;
                double z = centre.z + Math.sin(angle) * radius;
                level.sendParticles(ParticleTypes.EXPLOSION,
                        x, centre.y, z, 1, 0.25, 0.45, 0.25, 0.06);
                if (i % 2 == 0) {
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            x, centre.y, z, 2, 0.18, 0.4, 0.18, 0.055);
                }
            }
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                centre.x, centre.y, centre.z, 1, 0, 0, 0, 0);
        level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 5.0F, 0.55F);
        level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SPAWN,
                SoundSource.PLAYERS, 2.0F, 0.65F);
    }

    public static void superGravityBurst(Player player) {
        teleportToLookTarget(player);
    }

    public static void gravityBurst(Player player) {
        randomTeleport(player);
    }

    private static void randomTeleport(Player player) {
        if (!(player.level() instanceof ServerLevel level)) return;

        Vec3 origin = player.position();
        for (int attempt = 0; attempt < 48; attempt++) {
            double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
            double distance = 8.0 + Math.sqrt(player.getRandom().nextDouble()) * 42.0;
            int x = (int) Math.floor(origin.x + Math.cos(angle) * distance);
            int z = (int) Math.floor(origin.z + Math.sin(angle) * distance);
            BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    new BlockPos(x, player.blockPosition().getY(), z));
            Vec3 destination = new Vec3(x + 0.5, surface.getY(), z + 0.5);
            if (isSafeLanding(level, player, destination)) {
                teleportWithEffects(player, level, destination);
                return;
            }
        }

        player.sendSystemMessage(Component.literal("No safe destination found nearby."));
    }

    private static void teleportToLookTarget(Player player) {
        if (!(player.level() instanceof ServerLevel level)) return;

        HitResult hit = player.pick(64.0, 1.0F, false);
        Vec3 target = hit.getLocation();
        if (hit.getType() == HitResult.Type.MISS) {
            player.sendSystemMessage(Component.literal("No destination in sight."));
            return;
        }

        BlockPos centre = BlockPos.containing(target);
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int radius = 0; radius <= 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int x = centre.getX() + dx;
                    int z = centre.getZ() + dz;
                    BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            new BlockPos(x, centre.getY(), z));
                    Vec3 candidate = new Vec3(x + 0.5, surface.getY(), z + 0.5);
                    double verticalDifference = Math.abs(candidate.y - target.y);
                    if (verticalDifference > 8.0 || !isSafeLanding(level, player, candidate)) continue;
                    double distance = candidate.distanceToSqr(target);
                    if (distance < bestDistance) {
                        best = candidate;
                        bestDistance = distance;
                    }
                }
            }
            if (best != null) break;
        }

        if (best == null) {
            player.sendSystemMessage(Component.literal("That location has no safe landing spot."));
            return;
        }
        teleportWithEffects(player, level, best);
    }

    private static boolean isSafeLanding(ServerLevel level, Player player, Vec3 destination) {
        BlockPos feet = BlockPos.containing(destination);
        if (destination.y <= level.getMinY() || destination.y >= level.getMaxY() - 2) return false;
        if (level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty()) return false;
        if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()) return false;
        if (!level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) return false;
        return level.noCollision(player, player.getBoundingBox().move(
                destination.x - player.getX(), destination.y - player.getY(), destination.z - player.getZ()));
    }

    private static void teleportWithEffects(Player player, ServerLevel level, Vec3 destination) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        Vec3 origin = player.position().add(0.0, 0.9, 0.0);
        level.sendParticles(ParticleTypes.PORTAL, origin.x, origin.y, origin.z,
                45, 0.45, 0.65, 0.45, 0.18);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, origin.x, origin.y, origin.z,
                18, 0.3, 0.45, 0.3, 0.06);
        serverPlayer.teleportTo(level, destination.x, destination.y, destination.z,
                Set.of(), player.getYRot(), player.getXRot(), false);
        level.sendParticles(ParticleTypes.PORTAL, destination.x, destination.y + 0.9, destination.z,
                55, 0.5, 0.75, 0.5, 0.2);
        level.sendParticles(ParticleTypes.END_ROD, destination.x, destination.y + 0.9, destination.z,
                22, 0.3, 0.5, 0.3, 0.045);
        level.playSound(null, BlockPos.containing(destination), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 1.2F, 0.75F);
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) player.level();

            Integer chargeTicks = CATACLYSM_CHARGES.get(player.getUUID());
            if (chargeTicks != null) {
                boolean stillHoldingAetherion = player.getMainHandItem().is(ModItems.SUPER_STAFF)
                        || player.getOffhandItem().is(ModItems.SUPER_STAFF);
                if (!stillHoldingAetherion || !player.isAlive()) {
                    CATACLYSM_CHARGES.remove(player.getUUID());
                    player.sendSystemMessage(Component.literal("Cataclysm charging interrupted."));
                } else {
                    int elapsed = chargeTicks + 1;
                    CATACLYSM_CHARGES.put(player.getUUID(), elapsed);

                    double progress = Math.min(1.0, elapsed / (double) CATACLYSM_CHARGE_TICKS);
                    double radius = 0.8 + progress * 8.0;
                    double ringHeight = player.getY() + 0.8 + Math.sin(elapsed * 0.09) * 0.35;
                    int particles = 12 + (int) (progress * 18.0);
                    double rotation = elapsed * 0.12;
                    for (int i = 0; i < particles; i++) {
                        double angle = rotation + Math.PI * 2.0 * i / particles;
                        double x = player.getX() + Math.cos(angle) * radius;
                        double z = player.getZ() + Math.sin(angle) * radius;
                        double y = ringHeight + Math.sin(angle * 2.0 + elapsed * 0.08) * 0.45;
                        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z,
                                1, 0.025, 0.035, 0.025, 0.012 + progress * 0.018);
                        if (i % 2 == 0) {
                            level.sendParticles(ParticleTypes.END_ROD, x, y, z,
                                    1, 0.018, 0.025, 0.018, 0.004);
                        }
                    }
                    if (elapsed % 10 == 0) {
                        level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                                player.getX(), player.getY() + 0.8, player.getZ(),
                                5 + (int) (progress * 12), 0.16 + progress * 0.12,
                                0.16 + progress * 0.12, 0.16 + progress * 0.12, 0.025);
                        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_AMBIENT,
                                SoundSource.PLAYERS, 0.35F + (float) progress * 0.45F,
                                1.5F - (float) progress * 0.65F);
                    }
                    if (elapsed == 1 || elapsed == 40 || elapsed == 70) {
                        player.swing(player.getMainHandItem().is(ModItems.SUPER_STAFF)
                                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
                    }
                    if (elapsed >= CATACLYSM_CHARGE_TICKS) {
                        CATACLYSM_CHARGES.remove(player.getUUID());
                        player.swing(player.getMainHandItem().is(ModItems.SUPER_STAFF)
                                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
                        releaseSuperExplosion(player);
                    }
                }
            }

            if (player.tickCount % 2 == 0) {
                for (LargeFireball fireball : level.getEntitiesOfClass(
                        LargeFireball.class, player.getBoundingBox().inflate(64.0),
                        projectile -> projectile.getOwner() == player)) {
                    level.sendParticles(ParticleTypes.FLAME,
                            fireball.getX(), fireball.getY(), fireball.getZ(), 3, 0.07, 0.07, 0.07, 0.015);
                    level.sendParticles(ParticleTypes.SMOKE,
                            fireball.getX(), fireball.getY(), fireball.getZ(), 1, 0.035, 0.035, 0.035, 0.005);
                }
                for (PrimedTnt tnt : level.getEntitiesOfClass(
                        PrimedTnt.class, player.getBoundingBox().inflate(64.0),
                        projectile -> projectile.getOwner() == player)) {
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            tnt.getX(), tnt.getY() + 0.15, tnt.getZ(), 4, 0.07, 0.07, 0.07, 0.012);
                    level.sendParticles(ParticleTypes.SOUL,
                            tnt.getX(), tnt.getY() + 0.15, tnt.getZ(), 1, 0.04, 0.04, 0.04, 0.008);
                }
            }

            LivingEntity target = SOUL_DRAINS.get(player.getUUID());
            if (target == null) continue;

            if (!target.isAlive() || target.isRemoved() || target.level() != player.level()
                    || player.distanceToSqr(target) > SOUL_DRAIN_RANGE * SOUL_DRAIN_RANGE
                    || !player.isCrouching()) {
                SOUL_DRAINS.remove(player.getUUID());
                continue;
            }

            if (player.tickCount % 2 == 0) {
                Vec3 start = target.position().add(0.0, target.getBbHeight() * 0.65, 0.0);
                Vec3 side = player.getLookAngle().cross(new Vec3(0.0, 1.0, 0.0)).normalize().scale(0.38);
                Vec3 end = player.position().add(side).add(0.0, 0.12, 0.0);
                for (int i = 0; i <= 12; i++) {
                    double progress = i / 12.0;
                    Vec3 point = start.lerp(end, progress);
                    double wave = player.tickCount * 0.32 + i * 0.8;
                    Vec3 sway = new Vec3(Math.sin(wave) * 0.12, Math.cos(wave) * 0.07,
                            Math.cos(wave) * 0.12);
                    point = point.add(sway);
                    level.sendParticles(ParticleTypes.SOUL,
                            point.x, point.y, point.z, 2, 0.025, 0.025, 0.025, 0.012);
                    if (i % 2 == 0) {
                        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                                point.x, point.y, point.z, 1, 0.015, 0.015, 0.015, 0.005);
                    }
                }
                level.sendParticles(ParticleTypes.SOUL,
                        end.x, end.y, end.z, 3, 0.08, 0.08, 0.08, 0.025);
            }

            if (player.tickCount % 10 == 0) {
                float healthBefore = target.getHealth();
                target.hurt(player.damageSources().magic(), 1.0F);
                if (target.getHealth() < healthBefore) {
                    player.heal(1.0F);
                    level.sendParticles(ParticleTypes.SOUL,
                            target.getX(), target.getY() + target.getBbHeight() * 0.65,
                            target.getZ(), 8, 0.18, 0.22, 0.18, 0.04);
                }
            }
        }
    }
}
package site.leafbyteinteractive.artefacts.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import site.leafbyteinteractive.artefacts.item.ModItems;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;

public final class StaffHandler {
    private static final Map<UUID, LivingEntity> SOUL_DRAINS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ORIGINAL_INVULNERABILITY = new ConcurrentHashMap<>();
    private static final double SOUL_DRAIN_RANGE = 16.0;

    public static void attachSoulDrain(Player player, LivingEntity target) {
        SOUL_DRAINS.put(player.getUUID(), target);
    }

    public static void superGravityBurst(Player player) {
        if (player.level().isClientSide()) return;

        ServerLevel level = (ServerLevel) player.level();
        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(20.0),
                entity -> entity != player && entity.isAlive() && !(entity instanceof Player))) {
            Vec3 towardPlayer = player.position().subtract(target.position());
            double distance = Math.max(1.0, towardPlayer.length());
            Vec3 pull = towardPlayer.normalize().scale(Math.min(2.8, 18.0 / distance));
            target.setDeltaMovement(target.getDeltaMovement().add(pull));
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    32, 0.32, 0.38, 0.32, 0.12);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    12, 0.2, 0.25, 0.2, 0.045);
        }

        for (int i = 0; i < 64; i++) {
            double angle = Math.PI * 2.0 * i / 64.0;
            double x = player.getX() + Math.cos(angle) * 5.0;
            double z = player.getZ() + Math.sin(angle) * 5.0;
            level.sendParticles(ParticleTypes.END_ROD, x, player.getY() + 0.2, z,
                    2, 0.08, 0.22, 0.08, 0.045);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, player.getY() + 0.2, z,
                    2, 0.12, 0.18, 0.12, 0.025);
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                player.getX(), player.getY() + 1.0, player.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SPAWN,
                SoundSource.PLAYERS, 1.2F, 0.8F);
    }

    public static void gravityBurst(Player player) {
        if (player.level().isClientSide()) return;

        ServerLevel level = (ServerLevel) player.level();
        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(8.0),
                entity -> entity != player && entity.isAlive() && !(entity instanceof Player))) {
            Vec3 towardPlayer = player.position().subtract(target.position());
            double distance = Math.max(1.0, towardPlayer.length());
            Vec3 pull = towardPlayer.normalize().scale(Math.min(1.15, 5.0 / distance));
            target.setDeltaMovement(target.getDeltaMovement().add(pull));

            level.sendParticles(ParticleTypes.PORTAL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    18, 0.22, 0.28, 0.22, 0.08);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    8, 0.12, 0.18, 0.12, 0.04);
        }

        // A brief expanding-looking ring marks the centre of the gravity burst.
        for (int i = 0; i < 32; i++) {
            double angle = Math.PI * 2.0 * i / 32.0;
            double x = player.getX() + Math.cos(angle) * 2.2;
            double z = player.getZ() + Math.sin(angle) * 2.2;
            level.sendParticles(ParticleTypes.PORTAL, x, player.getY() + 0.15, z,
                    2, 0.08, 0.18, 0.08, 0.03);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    player.getX() + Math.cos(angle) * 1.25, player.getY() + 0.25,
                    player.getZ() + Math.sin(angle) * 1.25, 1, 0.035, 0.12, 0.035, 0.015);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.7F, 0.6F);
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) player.level();

            // The combined artefact rapidly restores its wielder and suppresses fire/fall damage.
            boolean wieldingSuperStaff = player.getMainHandItem().is(ModItems.SUPER_STAFF)
                    || player.getOffhandItem().is(ModItems.SUPER_STAFF);
            if (wieldingSuperStaff) {
                ORIGINAL_INVULNERABILITY.putIfAbsent(player.getUUID(),
                        player.isPermanentlyInvulnerable());
                player.setPermanentlyInvulnerable(true);
                player.heal(0.5F);
                player.clearFire();
                level.sendParticles(ParticleTypes.END_ROD,
                        player.getX(), player.getY() + player.getBbHeight() * 0.55, player.getZ(),
                        2, 0.22, 0.32, 0.22, 0.012);
            } else {
                Boolean original = ORIGINAL_INVULNERABILITY.remove(player.getUUID());
                if (original != null) player.setPermanentlyInvulnerable(original);
            }

            // Staff-launched fireballs leave a visible flame and smoke trail.
            if (player.tickCount % 2 == 0) {
                for (LargeFireball fireball : level.getEntitiesOfClass(
                        LargeFireball.class, player.getBoundingBox().inflate(64.0),
                        projectile -> projectile.getOwner() == player)) {
                    level.sendParticles(ParticleTypes.FLAME,
                            fireball.getX(), fireball.getY(), fireball.getZ(),
                            3, 0.07, 0.07, 0.07, 0.015);
                    level.sendParticles(ParticleTypes.SMOKE,
                            fireball.getX(), fireball.getY(), fireball.getZ(),
                            1, 0.035, 0.035, 0.035, 0.005);
                }
            }

            // Staff-launched TNT carries a visible soul-fire trail while travelling.
            if (player.tickCount % 2 == 0) {
                for (PrimedTnt tnt : level.getEntitiesOfClass(
                        PrimedTnt.class, player.getBoundingBox().inflate(64.0),
                        projectile -> projectile.getOwner() == player)) {
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            tnt.getX(), tnt.getY() + 0.15, tnt.getZ(),
                            4, 0.07, 0.07, 0.07, 0.012);
                    level.sendParticles(ParticleTypes.SOUL,
                            tnt.getX(), tnt.getY() + 0.15, tnt.getZ(),
                            1, 0.04, 0.04, 0.04, 0.008);
                }
            }

            LivingEntity target = SOUL_DRAINS.get(player.getUUID());
            if (target == null) continue;

            if (!target.isAlive()
                    || target.isRemoved()
                    || target.level() != player.level()
                    || player.distanceToSqr(target) > SOUL_DRAIN_RANGE * SOUL_DRAIN_RANGE) {
                SOUL_DRAINS.remove(player.getUUID());
                continue;
            }

            if (!player.isCrouching()) {
                // Releasing crouch immediately ends the channel.
                SOUL_DRAINS.remove(player.getUUID());
                continue;
            }

            if (player.isCrouching()) {
                // Draw a flowing soul stream from the target towards the wielder.
                if (player.tickCount % 2 == 0) {
                    Vec3 start = target.position().add(0.0, target.getBbHeight() * 0.65, 0.0);
                    Vec3 end = player.position().add(0.0, player.getBbHeight() * 0.65, 0.0);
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
                            end.x, end.y, end.z, 3, 0.12, 0.14, 0.12, 0.025);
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
}

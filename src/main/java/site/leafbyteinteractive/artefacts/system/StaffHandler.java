package site.leafbyteinteractive.artefacts.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class StaffHandler {
    private static final Map<UUID, LivingEntity> SOUL_DRAINS = new ConcurrentHashMap<>();
    private static final double SOUL_DRAIN_RANGE = 16.0;

    public static void attachSoulDrain(Player player, LivingEntity target) {
        SOUL_DRAINS.put(player.getUUID(), target);
    }

    public static void gravityBurst(Player player) {
        if (player.level().isClientSide()) return;

        for (LivingEntity target : player.level().getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(8.0),
                entity -> entity != player && entity.isAlive() && !(entity instanceof Player))) {
            Vec3 towardPlayer = player.position().subtract(target.position());
            double distance = Math.max(1.0, towardPlayer.length());
            Vec3 pull = towardPlayer.normalize().scale(Math.min(1.15, 5.0 / distance));
            target.setDeltaMovement(target.getDeltaMovement().add(pull));
            target.level().addParticle(ParticleTypes.PORTAL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    0.0, 0.08, 0.0);
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                SoundSource.PLAYERS, 0.7F, 0.6F);
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            LivingEntity target = SOUL_DRAINS.get(player.getUUID());
            if (target == null) continue;

            if (!target.isAlive()
                    || target.isRemoved()
                    || target.level() != player.level()
                    || player.distanceToSqr(target) > SOUL_DRAIN_RANGE * SOUL_DRAIN_RANGE) {
                SOUL_DRAINS.remove(player.getUUID());
                continue;
            }

            if (player.isCrouching() && player.tickCount % 10 == 0) {
                float healthBefore = target.getHealth();
                target.hurt(player.damageSources().magic(), 1.0F);
                if (target.getHealth() < healthBefore) {
                    player.heal(1.0F);
                    target.level().addParticle(ParticleTypes.SOUL,
                            target.getX(), target.getY() + target.getBbHeight() * 0.65, target.getZ(),
                            0.0, 0.08, 0.0);
                }
            }
        }
    }
}

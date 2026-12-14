package site.leafbyteinteractive.artefacts.item;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import site.leafbyteinteractive.artefacts.system.StaffHandler;

public final class StaffItem extends Item {
    public StaffItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        if (player.isCrouching()) {
            StaffHandler.gravityBurst(player);
        } else {
            Vec3 direction = player.getLookAngle().scale(1.6);
            LargeFireball fireball = new LargeFireball(level, player, direction, 3);
            fireball.setPos(player.getX(), player.getEyeY(), player.getZ());
            level.addFreshEntity(fireball);

            ServerLevel serverLevel = (ServerLevel) level;
            serverLevel.sendParticles(ParticleTypes.FLAME,
                    fireball.getX(), fireball.getY(), fireball.getZ(),
                    14, 0.18, 0.18, 0.18, 0.035);
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    fireball.getX(), fireball.getY(), fireball.getZ(),
                    7, 0.12, 0.12, 0.12, 0.025);
            serverLevel.sendParticles(ParticleTypes.SOUL,
                    player.getX(), player.getEyeY(), player.getZ(),
                    8, 0.18, 0.18, 0.18, 0.025);
            level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target == player || target.level().isClientSide()) return;

        ServerLevel level = (ServerLevel) target.level();

        if (player.isCrouching()) {
            // Crouching attacks are exclusively Soul Drain. They never launch TNT.
            StaffHandler.attachSoulDrain(player, target);
            level.sendParticles(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    22, 0.22, 0.3, 0.22, 0.06);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    12, 0.15, 0.22, 0.15, 0.035);
            target.level().playSound(null, target.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                    SoundSource.PLAYERS, 0.35F, 1.6F);
            return;
        }

        // Normal attacks launch TNT. Soul Drain is not attached in this mode.
        Vec3 direction = player.getLookAngle().normalize();
        PrimedTnt tnt = new PrimedTnt(player.level(),
                player.getX() + direction.x * 0.8,
                player.getEyeY() + direction.y * 0.8,
                player.getZ() + direction.z * 0.8,
                player);
        tnt.setFuse(40);
        tnt.setDeltaMovement(direction.scale(1.1).add(0.0, 0.2, 0.0));
        player.level().addFreshEntity(tnt);
        player.level().playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED,
                SoundSource.PLAYERS, 1.0F, 1.0F);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                tnt.getX(), tnt.getY(), tnt.getZ(),
                16, 0.12, 0.12, 0.12, 0.025);
        level.sendParticles(ParticleTypes.SOUL,
                tnt.getX(), tnt.getY(), tnt.getZ(),
                6, 0.08, 0.08, 0.08, 0.018);
    }
}

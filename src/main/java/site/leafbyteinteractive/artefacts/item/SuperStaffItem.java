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

public final class SuperStaffItem extends Item {
    public SuperStaffItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        if (player.isCrouching()) {
            StaffHandler.superGravityBurst(player);
            return InteractionResult.SUCCESS;
        }

        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.position().add(look.scale(1.9))
                .add(0.0, player.getBbHeight() * 0.48, 0.0);
        LargeFireball fireball = new LargeFireball(level, player, look.scale(1.8), 12);
        fireball.setPos(spawn.x, spawn.y, spawn.z);
        level.addFreshEntity(fireball);

        ServerLevel serverLevel = (ServerLevel) level;
        serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                spawn.x, spawn.y, spawn.z, 36, 0.28, 0.28, 0.28, 0.06);
        serverLevel.sendParticles(ParticleTypes.END_ROD,
                spawn.x, spawn.y, spawn.z, 22, 0.2, 0.2, 0.2, 0.045);
        level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SHOOT,
                SoundSource.PLAYERS, 1.4F, 0.65F);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target == player || target.level().isClientSide()) return;

        ServerLevel level = (ServerLevel) target.level();
        if (player.isCrouching()) {
            StaffHandler.attachSoulDrain(player, target);
            level.sendParticles(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    36, 0.3, 0.4, 0.3, 0.09);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    24, 0.22, 0.3, 0.22, 0.055);
            level.playSound(null, target.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                    SoundSource.PLAYERS, 0.8F, 0.8F);
            return;
        }

        Vec3 direction = player.getLookAngle().normalize();
        PrimedTnt tnt = new PrimedTnt(player.level(),
                player.getX() + direction.x * 1.0,
                player.getEyeY() + direction.y * 0.4,
                player.getZ() + direction.z * 1.0,
                player);
        tnt.setFuse(20);
        tnt.setDeltaMovement(direction.scale(1.6).add(0.0, 0.25, 0.0));
        player.level().addFreshEntity(tnt);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                tnt.getX(), tnt.getY(), tnt.getZ(), 28, 0.18, 0.18, 0.18, 0.04);
        level.sendParticles(ParticleTypes.END_ROD,
                tnt.getX(), tnt.getY(), tnt.getZ(), 12, 0.12, 0.12, 0.12, 0.025);
        level.playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED,
                SoundSource.PLAYERS, 1.5F, 0.7F);
    }
}

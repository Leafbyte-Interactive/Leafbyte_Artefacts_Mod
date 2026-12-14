package site.leafbyteinteractive.artefacts.item;

import net.minecraft.core.particles.ParticleTypes;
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
            Vec3 direction = player.getLookAngle().normalize();
            PrimedTnt tnt = new PrimedTnt(level,
                    player.getX() + direction.x * 0.8,
                    player.getY() + player.getEyeHeight() + direction.y * 0.8,
                    player.getZ() + direction.z * 0.8,
                    player);
            tnt.setFuse(40);
            tnt.setDeltaMovement(direction.scale(0.9).add(0.0, 0.25, 0.0));
            level.addFreshEntity(tnt);
            level.playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        } else {
            Vec3 direction = player.getLookAngle().scale(1.6);
            LargeFireball fireball = new LargeFireball(level, player, direction, 3);
            fireball.setPos(player.getX(), player.getEyeY(), player.getZ());
            level.addFreshEntity(fireball);
            level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, LivingEntity target) {
        if (player.level().isClientSide()) return true;

        StaffHandler.gravityBurst(player);
        return true;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target == player || target.level().isClientSide()) return;

        StaffHandler.attachSoulDrain(player, target);
        target.level().addParticle(ParticleTypes.SOUL,
                target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                0.0, 0.08, 0.0);
        target.level().playSound(null, target.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                SoundSource.PLAYERS, 0.35F, 1.6F);
    }
}

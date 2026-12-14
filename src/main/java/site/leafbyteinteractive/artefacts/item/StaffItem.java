package site.leafbyteinteractive.artefacts.item;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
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

public final class StaffItem extends Item {
    private static final Identifier STAFF_COOLDOWN =
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "staff_ability");

    public StaffItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.CONSUME;

        if (player.isCrouching()) {
            Vec3 direction = player.getLookAngle().normalize();
            PrimedTnt tnt = new PrimedTnt(level,
                    player.getX() + direction.x * 1.5,
                    player.getY() + player.getEyeHeight() + direction.y * 1.5,
                    player.getZ() + direction.z * 1.5,
                    player);
            tnt.setFuse(50);
            level.addFreshEntity(tnt);
            player.getCooldowns().addCooldown(STAFF_COOLDOWN, 60);
            level.playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 1.0F, 1.0F);
        } else {
            Vec3 direction = player.getLookAngle().scale(1.6);
            LargeFireball fireball = new LargeFireball(level, player, direction, 3);
            fireball.setPos(player.getX(), player.getEyeY(), player.getZ());
            level.addFreshEntity(fireball);
            player.getCooldowns().addCooldown(STAFF_COOLDOWN, 20);
            level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 1.0F);
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target.level().isClientSide()) return;

        if (player.isCrouching()) {
            if (player.getCooldowns().isOnCooldown(stack)) return;
            target.hurt(player.damageSources().playerAttack(player), 6.0F);
            player.heal(4.0F);
            target.level().addParticle(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    0.0, 0.08, 0.0);
            target.level().playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                    SoundSource.PLAYERS, 0.35F, 1.6F);
            player.getCooldowns().addCooldown(STAFF_COOLDOWN, 60);
        } else if (!player.getCooldowns().isOnCooldown(stack)) {
            target.hurt(player.damageSources().lightningBolt(), 12.0F);
            target.level().addParticle(ParticleTypes.ELECTRIC_SPARK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    0.2, 0.2, 0.2);
            player.getCooldowns().addCooldown(STAFF_COOLDOWN, 60);
        } else {
            Vec3 direction = target.position().subtract(player.position()).normalize();
            target.push(direction.x * 2.4, 0.75, direction.z * 2.4);
        }
    }
}

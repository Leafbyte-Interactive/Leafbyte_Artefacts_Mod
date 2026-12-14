package site.leafbyteinteractive.artefacts.item;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class StaffItem extends Item {
    public StaffItem(Properties properties) {
        super(properties);
    }

    private static boolean isStaffOnCooldown(Player player, ItemStack stack) {
        return player.getCooldowns().isOnCooldown(stack);
    }

    private static void startStaffCooldown(Player player, ItemStack stack, int ticks) {
        player.getCooldowns().addCooldown(stack, ticks);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (isStaffOnCooldown(player, stack)) return InteractionResult.CONSUME;

        if (player.isCrouching()) {
            Vec3 direction = player.getLookAngle().normalize();
            PrimedTnt tnt = new PrimedTnt(level,
                    player.getX() + direction.x * 1.5,
                    player.getY() + player.getEyeHeight() + direction.y * 1.5,
                    player.getZ() + direction.z * 1.5,
                    player);
            tnt.setFuse(50);
            level.addFreshEntity(tnt);
            startStaffCooldown(player, stack, 60);
            level.playSound(null, player.blockPosition(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 1.0F, 1.0F);
        } else {
            Vec3 direction = player.getLookAngle().scale(1.6);
            LargeFireball fireball = new LargeFireball(level, player, direction, 3);
            fireball.setPos(player.getX(), player.getEyeY(), player.getZ());
            level.addFreshEntity(fireball);
            startStaffCooldown(player, stack, 20);
            level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 1.0F);
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker instanceof Player player) || target.level().isClientSide()) return;

        if (player.isCrouching()) {
            if (isStaffOnCooldown(player, stack)) return;
            target.hurt(player.damageSources().playerAttack(player), 6.0F);
            player.heal(4.0F);
            target.level().addParticle(ParticleTypes.SOUL,
                    target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(),
                    0.0, 0.08, 0.0);
            target.level().playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                    SoundSource.PLAYERS, 0.35F, 1.6F);
            startStaffCooldown(player, stack, 60);
        } else if (!isStaffOnCooldown(player, stack)) {
            @SuppressWarnings("unchecked")
            EntityType<? extends LightningBolt> lightningType =
                    (EntityType<? extends LightningBolt>) BuiltInRegistries.ENTITY_TYPE.getValue(
                            Identifier.fromNamespaceAndPath("minecraft", "lightning_bolt"));
            if (lightningType == null) return;

            LightningBolt lightning = new LightningBolt(lightningType, target.level());
            lightning.setPos(target.getX(), target.getY(), target.getZ());
            if (player instanceof ServerPlayer serverPlayer) {
                lightning.setCause(serverPlayer);
            }
            target.level().addFreshEntity(lightning);
            target.level().addParticle(ParticleTypes.ELECTRIC_SPARK,
                    target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                    0.2, 0.2, 0.2);
            startStaffCooldown(player, stack, 60);
        } else {
            Vec3 awayFromPlayer = target.position().subtract(player.position());
            if (awayFromPlayer.lengthSqr() < 1.0E-6) {
                awayFromPlayer = player.getLookAngle();
            }
            target.knockback(2.4, -awayFromPlayer.x, -awayFromPlayer.z,
                    player.damageSources().playerAttack(player), 0.0F);
        }
    }
}

package site.leafbyteinteractive.artefacts.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import site.leafbyteinteractive.artefacts.item.ModItems;

public final class StaffHandler {
    private static final Map<UUID, LivingEntity> SOUL_DRAINS = new ConcurrentHashMap<>();
    private static final double SOUL_DRAIN_RANGE = 16.0;

    public static void attachSoulDrain(Player player, LivingEntity target) {
        SOUL_DRAINS.put(player.getUUID(), target);
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ItemStack mainHand = player.getItemBySlot(EquipmentSlot.MAINHAND);
            ItemStack offHand = player.getItemBySlot(EquipmentSlot.OFFHAND);
            boolean holdingStaff = mainHand.is(ModItems.STAFF) || offHand.is(ModItems.STAFF);

            // The Staff now creates a gravitational field instead of calling lightning.
            if (holdingStaff && player.tickCount % 5 == 0) {
                pullNearbyEntities(player);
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

            if (player.isCrouching() && player.tickCount % 10 == 0) {
                target.hurt(player.damageSources().magic(), 1.0F);
                player.heal(1.0F);
                target.level().addParticle(ParticleTypes.SOUL,
                        target.getX(), target.getY() + target.getBbHeight() * 0.65, target.getZ(),
                        0.0, 0.08, 0.0);
                target.level().playSound(null, target.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM,
                        SoundSource.PLAYERS, 0.2F, 1.8F);
            }
        }
    }

    private static void pullNearbyEntities(ServerPlayer player) {
        for (LivingEntity target : player.level().getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(8.0),
                entity -> entity != player && entity.isAlive()
                        && !(entity instanceof Player))) {
            Vec3 towardPlayer = player.position().subtract(target.position());
            double distance = Math.max(1.0, towardPlayer.length());
            Vec3 pull = towardPlayer.normalize().scale(Math.min(0.22, 1.4 / distance));
            target.setDeltaMovement(target.getDeltaMovement().add(pull));
        }
        player.level().addParticle(ParticleTypes.PORTAL,
                player.getX(), player.getY() + 1.0, player.getZ(), 0.0, 0.02, 0.0);
    }
}

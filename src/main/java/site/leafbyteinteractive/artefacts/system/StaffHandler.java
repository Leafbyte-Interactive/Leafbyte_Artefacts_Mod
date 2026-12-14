package site.leafbyteinteractive.artefacts.system;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import site.leafbyteinteractive.artefacts.item.ModItems;

public final class StaffHandler {
    private static final Map<UUID, UUID> SOUL_DRAINS = new ConcurrentHashMap<>();
    private static final double SOUL_DRAIN_RANGE = 16.0;
    private static final EntityType<? extends LightningBolt> LIGHTNING_TYPE = findLightningType();

    private static EntityType<? extends LightningBolt> findLightningType() {
        @SuppressWarnings("unchecked")
        EntityType<? extends LightningBolt> type =
                (EntityType<? extends LightningBolt>) BuiltInRegistries.ENTITY_TYPE.getValue(
                        Identifier.fromNamespaceAndPath("minecraft", "lightning_bolt"));
        return type;
    }

    public static void attachSoulDrain(Player player, LivingEntity target) {
        SOUL_DRAINS.put(player.getUUID(), target.getUUID());
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ItemStack mainHand = player.getItemBySlot(EquipmentSlot.MAINHAND);
            ItemStack offHand = player.getItemBySlot(EquipmentSlot.OFFHAND);
            boolean holdingStaff = mainHand.is(ModItems.STAFF) || offHand.is(ModItems.STAFF);

            if (holdingStaff && LIGHTNING_TYPE != null && player.tickCount % 20 == 0) {
                strikeNearPlayer(player);
            }

            UUID targetId = SOUL_DRAINS.get(player.getUUID());
            if (targetId == null) continue;

            Entity entity = player.serverLevel().getEntity(targetId);
            if (!(entity instanceof LivingEntity target)
                    || !target.isAlive()
                    || target.level() != player.level()
                    || player.distanceToSqr(target) > SOUL_DRAIN_RANGE * SOUL_DRAIN_RANGE) {
                SOUL_DRAINS.remove(player.getUUID());
                continue;
            }

            if (player.isCrouching() && player.tickCount % 10 == 0) {
                if (target.hurt(player.damageSources().magic(), 1.0F)) {
                    player.heal(1.0F);
                    player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL,
                            target.getX(), target.getY() + target.getBbHeight() * 0.65, target.getZ(),
                            5, 0.25, 0.35, 0.25, 0.02);
                }
            }
        }
    }

    private static void strikeNearPlayer(ServerPlayer player) {
        double angle = player.getRandom().nextDouble() * Math.PI * 2.0;
        double distance = 2.0 + player.getRandom().nextDouble() * 5.0;
        double x = player.getX() + Math.cos(angle) * distance;
        double z = player.getZ() + Math.sin(angle) * distance;
        LightningBolt lightning = new LightningBolt(LIGHTNING_TYPE, player.level());
        lightning.setPos(new Vec3(x, player.getY(), z));
        lightning.setCause(player);
        player.serverLevel().addFreshEntity(lightning);
    }
}

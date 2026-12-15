package worldforged.system;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import worldforged.item.ModItems;

public final class CrownHandler {
    private static final Set<UUID> LIGHTNING_SHIELD_ENABLED = new HashSet<>();
    private static final Map<UUID, Boolean> PREVIOUS_FLIGHT = new HashMap<>();
    private static final Map<UUID, Boolean> PREVIOUS_INVULNERABLE = new HashMap<>();
    private static final Map<UUID, Long> NEXT_LIGHTNING_TICK = new HashMap<>();
    private static final EntityType<? extends LightningBolt> LIGHTNING_TYPE = findLightningType();

    private static EntityType<? extends LightningBolt> findLightningType() {
        @SuppressWarnings("unchecked")
        EntityType<? extends LightningBolt> type =
                (EntityType<? extends LightningBolt>) BuiltInRegistries.ENTITY_TYPE.getValue(
                        Identifier.fromNamespaceAndPath("minecraft", "lightning_bolt"));
        return type;
    }

    public static boolean toggleLightningShield(ServerPlayer player) {
        UUID id = player.getUUID();
        if (LIGHTNING_SHIELD_ENABLED.remove(id)) return false;
        LIGHTNING_SHIELD_ENABLED.add(id);
        return true;
    }

    public static boolean toggleLightningShield(net.minecraft.world.entity.player.Player player) {
        UUID id = player.getUUID();
        if (LIGHTNING_SHIELD_ENABLED.remove(id)) return false;
        LIGHTNING_SHIELD_ENABLED.add(id);
        return true;
    }

    public static boolean isLightningShieldEnabled(UUID playerId) {
        return LIGHTNING_SHIELD_ENABLED.contains(playerId);
    }

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean wearingCrown = player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.CROWN);
            boolean wieldingAetherion = player.getMainHandItem().is(ModItems.SUPER_STAFF)
                    || player.getOffhandItem().is(ModItems.SUPER_STAFF);
            boolean empowered = wearingCrown || wieldingAetherion;
            boolean canReceiveEffects = !player.isCreative() && !player.isSpectator();

            if (empowered && canReceiveEffects) {
                PREVIOUS_FLIGHT.putIfAbsent(player.getUUID(), player.getAbilities().mayfly);
                if (wieldingAetherion) {
                    PREVIOUS_INVULNERABLE.putIfAbsent(player.getUUID(), player.getAbilities().invulnerable);
                    if (!player.getAbilities().invulnerable) {
                        player.getAbilities().invulnerable = true;
                        player.onUpdateAbilities();
                    }
                } else {
                    restoreInvulnerability(player);
                }
                if (!player.getAbilities().mayfly) {
                    player.getAbilities().mayfly = true;
                    player.onUpdateAbilities();
                }

                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 60, 2, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, true, false, true));

                if (LIGHTNING_SHIELD_ENABLED.contains(player.getUUID())) {
                    // A visible electrical halo confirms the shield is active.
                    if (player.tickCount % 4 == 0) {
                        for (int i = 0; i < 12; i++) {
                            double angle = Math.PI * 2.0 * i / 12.0 + player.tickCount * 0.035;
                            double x = player.getX() + Math.cos(angle) * 0.82;
                            double z = player.getZ() + Math.sin(angle) * 0.82;
                            ((ServerLevel) player.level()).sendParticles(ParticleTypes.ELECTRIC_SPARK,
                                    x, player.getY() + 0.65 + Math.sin(angle * 2.0) * 0.18, z,
                                    1, 0.0, 0.025, 0.0, 0.0);
                        }
                    }
                    ServerLevel level = (ServerLevel) player.level();
                    long gameTime = level.getGameTime();
                    long nextStrike = NEXT_LIGHTNING_TICK.getOrDefault(player.getUUID(), 0L);
                    if (gameTime >= nextStrike) {
                        strikeNearbyThreat(player, level);
                        NEXT_LIGHTNING_TICK.put(player.getUUID(), gameTime + 40L);
                    }
                }
            } else {
                restoreFlight(player);
                restoreInvulnerability(player);
            }
        }
    }

    private static void strikeNearbyThreat(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(
                LivingEntity.class, player.getBoundingBox().inflate(6.0),
                entity -> entity != player && entity.isAlive()
                        && !(entity instanceof ServerPlayer))) {
            LightningBolt bolt = new LightningBolt(LIGHTNING_TYPE, level);
            bolt.setPos(target.getX(), target.getY(), target.getZ());
            bolt.setCause(player);
            level.addFreshEntity(bolt);
        }
    }

    private void restoreInvulnerability(ServerPlayer player) {
        boolean wasInvulnerable = PREVIOUS_INVULNERABLE.getOrDefault(player.getUUID(), false);
        PREVIOUS_INVULNERABLE.remove(player.getUUID());
        if (!player.isCreative() && !player.isSpectator()
                && player.getAbilities().invulnerable != wasInvulnerable) {
            player.getAbilities().invulnerable = wasInvulnerable;
            player.onUpdateAbilities();
        }
    }

    private void restoreFlight(ServerPlayer player) {
        Boolean hadFlight = PREVIOUS_FLIGHT.remove(player.getUUID());
        boolean stillHasSuperStaff = player.getMainHandItem().is(ModItems.SUPER_STAFF)
                || player.getOffhandItem().is(ModItems.SUPER_STAFF);
        if (hadFlight != null && !hadFlight && !stillHasSuperStaff
                && !player.isCreative() && !player.isSpectator()) {
            player.getAbilities().flying = false;
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
        }
    }
}
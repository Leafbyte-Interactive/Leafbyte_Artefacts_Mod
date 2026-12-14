package site.leafbyteinteractive.artefacts.system;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import site.leafbyteinteractive.artefacts.item.ModItems;

public final class CrownHandler {
    private final Map<UUID, Boolean> previousFlight = new HashMap<>();

    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ItemStack helmet = player.getItemBySlot(EquipmentSlot.HEAD);
            boolean wearingCrown = helmet.is(ModItems.CROWN);
            boolean canReceiveEffects = player.gameMode.getGameModeForPlayer()
                    != net.minecraft.world.level.GameType.CREATIVE
                    && player.gameMode.getGameModeForPlayer()
                    != net.minecraft.world.level.GameType.SPECTATOR;

            if (wearingCrown && canReceiveEffects) {
                previousFlight.putIfAbsent(player.getUUID(), player.getAbilities().mayfly);
                player.getAbilities().mayfly = true;
                player.onUpdateAbilities();

                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 60, 2, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, true, false, true));
            } else {
                restoreFlight(player);
            }
        }
    }

    private void restoreFlight(ServerPlayer player) {
        Boolean hadFlight = previousFlight.remove(player.getUUID());
        if (hadFlight != null && !hadFlight
                && player.gameMode.getGameModeForPlayer() != net.minecraft.world.level.GameType.CREATIVE
                && player.gameMode.getGameModeForPlayer() != net.minecraft.world.level.GameType.SPECTATOR) {
            player.getAbilities().flying = false;
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
        }
    }
}

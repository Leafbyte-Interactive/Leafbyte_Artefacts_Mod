package site.leafbyteinteractive.artefacts.system;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import site.leafbyteinteractive.artefacts.item.ModItems;

public final class StaffHandler {
    public void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.getItemBySlot(EquipmentSlot.MAINHAND).is(ModItems.STAFF)
                    || player.getItemBySlot(EquipmentSlot.OFFHAND).is(ModItems.STAFF)) {
                player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, false, true));
            }
        }
    }
}

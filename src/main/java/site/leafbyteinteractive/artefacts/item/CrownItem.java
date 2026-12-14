package site.leafbyteinteractive.artefacts.item;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Item;
import site.leafbyteinteractive.artefacts.system.CrownHandler;

public final class CrownItem extends Item {
    public CrownItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!player.isCrouching()) return super.use(level, player, hand);
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        boolean enabled = CrownHandler.toggleLightningShield(player);
        player.displayClientMessage(
                net.minecraft.network.chat.Component.literal(
                        "Lightning Shield " + (enabled ? "enabled" : "disabled")),
                true);
        return InteractionResult.SUCCESS;
    }
}

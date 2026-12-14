package site.leafbyteinteractive.artefacts.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.leafbyteinteractive.artefacts.item.ModItems;
import site.leafbyteinteractive.artefacts.system.AnvilFusionAnimation;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Shadow @Final protected Container inputSlots;
    @Shadow @Final protected Container resultSlots;
    @Shadow @Final protected net.minecraft.world.inventory.ContainerLevelAccess access;
    @Shadow public int repairItemCountCost;

    @Inject(method = "createResultInternal", at = @At("TAIL"))
    private void leafbyteArtefacts$combineArtefacts(CallbackInfo ci) {
        ItemStack first = inputSlots.getItem(0);
        ItemStack second = inputSlots.getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));

        if (!validPair) return;

        ItemStack result = new ItemStack(ModItems.SUPER_STAFF);
        result.set(DataComponents.CUSTOM_NAME, Component.translatable("item.leafbyte_artefacts.super_staff"));
        resultSlots.setItem(0, result);
        resultSlots.setChanged();
        repairItemCountCost = 1;
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void leafbyteArtefacts$playFusionAnimation(Player player, ItemStack carried, CallbackInfo ci) {
        if (!carried.is(ModItems.SUPER_STAFF)) return;

        ItemStack first = inputSlots.getItem(0);
        ItemStack second = inputSlots.getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));
        if (!validPair) return;

        access.execute((level, pos) -> {
            if (level instanceof ServerLevel serverLevel) {
                AnvilFusionAnimation.start(serverLevel, pos, first, second);
            }
        });
    }
}

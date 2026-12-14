package site.leafbyteinteractive.artefacts.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.leafbyteinteractive.artefacts.item.ModItems;
import site.leafbyteinteractive.artefacts.system.AnvilFusionAnimation;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Shadow public int repairItemCountCost;
    @Shadow @Final private DataSlot cost;

    private ItemCombinerMenuAccessor leafbyteArtefacts$accessor() {
        return (ItemCombinerMenuAccessor) (Object) this;
    }

    @Inject(method = "createResult", at = @At("TAIL"))
    private void leafbyteArtefacts$combineArtefacts(CallbackInfo ci) {
        var slots = leafbyteArtefacts$accessor();
        ItemStack first = slots.leafbyteArtefacts$getInputSlots().getItem(0);
        ItemStack second = slots.leafbyteArtefacts$getInputSlots().getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));
        if (!validPair) return;

        ItemStack result = new ItemStack(ModItems.SUPER_STAFF);
        result.set(DataComponents.CUSTOM_NAME, Component.translatable("item.leafbyte_artefacts.super_staff"));
        slots.leafbyteArtefacts$getResultSlots().setItem(0, result);
        slots.leafbyteArtefacts$getResultSlots().setChanged();
        cost.set(1);
        repairItemCountCost = 1;
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void leafbyteArtefacts$playFusionAnimation(Player player, ItemStack carried, CallbackInfo ci) {
        if (!carried.is(ModItems.SUPER_STAFF)) return;
        var slots = leafbyteArtefacts$accessor();
        ItemStack first = slots.leafbyteArtefacts$getInputSlots().getItem(0);
        ItemStack second = slots.leafbyteArtefacts$getInputSlots().getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));
        if (!validPair) return;

        slots.leafbyteArtefacts$getAccess().execute((level, pos) -> {
            if (level instanceof ServerLevel serverLevel) {
                AnvilFusionAnimation.start(serverLevel, pos, first, second);
            }
        });
    }
}

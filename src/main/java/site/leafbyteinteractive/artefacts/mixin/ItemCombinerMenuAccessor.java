package site.leafbyteinteractive.artefacts.mixin;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemCombinerMenu.class)
public interface ItemCombinerMenuAccessor {
    @Accessor("inputSlots")
    Container leafbyteArtefacts$getInputSlots();

    @Accessor("resultSlots")
    ResultContainer leafbyteArtefacts$getResultSlots();

    @Accessor("access")
    ContainerLevelAccess leafbyteArtefacts$getAccess();
}

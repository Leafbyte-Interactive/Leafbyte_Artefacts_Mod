package site.leafbyteinteractive.artefacts.block;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PedestalBlock extends Block {
    public PedestalBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level,
                                           BlockPos pos, Player player, InteractionHand hand,
                                           BlockHitResult hit) {
        if (heldStack.isEmpty()) {
            return InteractionResult.PASS;
        }

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!findDisplayedItems(level, pos).isEmpty()) {
            return InteractionResult.CONSUME;
        }

        ItemStack displayedStack = heldStack.copyWithCount(1);
        ItemEntity display = new ItemEntity(level,
                pos.getX() + 0.5, pos.getY() + 1.08, pos.getZ() + 0.5,
                displayedStack);
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setPickUpDelay(32767);
        display.setNeverPickUp();
        level.addFreshEntity(display);

        if (!player.getAbilities().instabuild) {
            heldStack.shrink(1);
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        List<ItemEntity> displayedItems = findDisplayedItems(level, pos);
        if (displayedItems.isEmpty()) {
            return InteractionResult.PASS;
        }

        ItemEntity display = displayedItems.getFirst();
        ItemStack stack = display.getItem().copy();
        display.discard();

        if (!player.getInventory().add(stack)) {
            ItemEntity dropped = new ItemEntity(level, player.getX(), player.getY() + 1.0,
                    player.getZ(), stack);
            level.addFreshEntity(dropped);
        }

        return InteractionResult.SUCCESS;
    }

    private static List<ItemEntity> findDisplayedItems(Level level, BlockPos pos) {
        AABB area = new AABB(pos.getX() + 0.1, pos.getY() + 0.9, pos.getZ() + 0.1,
                pos.getX() + 0.9, pos.getY() + 1.8, pos.getZ() + 0.9);
        return level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved() && item.getPickUpDelay() == 32767);
    }
}
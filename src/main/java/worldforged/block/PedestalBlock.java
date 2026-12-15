package worldforged.block;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
    private final Identifier acceptedItem;
    private final ParticleOptions pickupParticle;

    public PedestalBlock(BlockBehaviour.Properties properties, Identifier acceptedItem,
                         ParticleOptions pickupParticle) {
        super(properties);
        this.acceptedItem = acceptedItem;
        this.pickupParticle = pickupParticle;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos,
                           BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !oldState.is(this)
                && findDisplayedItems(level, pos).isEmpty()) {
            spawnDisplayedItem(level, pos);
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level,
                                           BlockPos pos, Player player, InteractionHand hand,
                                           BlockHitResult hit) {
        if (!findDisplayedItems(level, pos).isEmpty()) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            return collectDisplayedItem(level, pos, player);
        }

        if (heldStack.isEmpty()
                || !BuiltInRegistries.ITEM.getKey(heldStack.getItem()).equals(acceptedItem)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        ItemEntity display = createDisplayEntity(level, pos, heldStack.copyWithCount(1));
        level.addFreshEntity(display);
        if (!player.getAbilities().instabuild) heldStack.shrink(1);
        playPlacementEffects((ServerLevel) level, pos);
        return InteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (findDisplayedItems(level, pos).isEmpty()) {
            player.sendSystemMessage(Component.literal("This pedestal is empty."));
            return InteractionResult.CONSUME;
        }
        return collectDisplayedItem(level, pos, player);
    }

    private InteractionResult collectDisplayedItem(Level level, BlockPos pos, Player player) {
        List<ItemEntity> displayedItems = findDisplayedItems(level, pos);
        if (displayedItems.isEmpty()) return InteractionResult.CONSUME;

        ItemEntity display = displayedItems.getFirst();
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
            return InteractionResult.CONSUME;
        }
        if (acceptedItem.getPath().equals("staff") || acceptedItem.getPath().equals("crown")) {
            if (!worldforged.system.BossTrialManager.begin(serverPlayer, (ServerLevel) level,
                    pos, acceptedItem.getPath())) {
                return InteractionResult.CONSUME;
            }
            display.discard();
        } else {
            ItemStack stack = display.getItem().copy();
            display.discard();
            if (!player.getInventory().add(stack)) {
                ItemEntity dropped = new ItemEntity(level, player.getX(), player.getY() + 1.0,
                        player.getZ(), stack);
                dropped.setPickUpDelay(0);
                level.addFreshEntity(dropped);
            }
        }

        ServerLevel serverLevel = (ServerLevel) level;
        serverLevel.sendParticles(pickupParticle, pos.getX() + 0.5, pos.getY() + 1.15,
                pos.getZ() + 0.5, 24, 0.22, 0.22, 0.22, 0.035);
        level.playSound(null, pos, SoundEvents.PLAYER_LEVELUP,
                SoundSource.BLOCKS, 0.65F, 1.35F);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level,
                                                BlockPos pos, boolean movedByPiston) {
        // Pedestals are intentionally non-dropping. Their displayed artefact is
        // destroyed with the pedestal so breaking and replacing it cannot duplicate it.
        for (ItemEntity display : findDisplayedItems(level, pos)) {
            display.discard();
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }


    public static void restoreDisplayedItem(ServerLevel level, BlockPos pos, Identifier itemId) {
        if (!level.getBlockState(pos).getBlock().defaultBlockState().isAir()
                && level.getEntitiesOfClass(ItemEntity.class,
                new AABB(pos.getX() + 0.1, pos.getY() + 0.9, pos.getZ() + 0.1,
                        pos.getX() + 0.9, pos.getY() + 2.0, pos.getZ() + 0.9),
                item -> !item.isRemoved()
                        && BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).equals(itemId)).isEmpty()) {
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(itemId));
            level.addFreshEntity(createRestoredDisplay(level, pos, stack));
        }
    }

    private static ItemEntity createRestoredDisplay(ServerLevel level, BlockPos pos, ItemStack stack) {
        ItemEntity display = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.08,
                pos.getZ() + 0.5, stack);
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setNeverPickUp();
        return display;
    }

    private void spawnDisplayedItem(Level level, BlockPos pos) {
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(acceptedItem));
        level.addFreshEntity(createDisplayEntity(level, pos, stack));
        playPlacementEffects((ServerLevel) level, pos);
    }

    private ItemEntity createDisplayEntity(Level level, BlockPos pos, ItemStack stack) {
        ItemEntity display = new ItemEntity(level,
                pos.getX() + 0.5, pos.getY() + 1.08, pos.getZ() + 0.5, stack);
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setNeverPickUp();
        return display;
    }

    private void playPlacementEffects(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT,
                SoundSource.BLOCKS, 0.8F, 1.25F);
        level.sendParticles(pickupParticle, pos.getX() + 0.5, pos.getY() + 1.15,
                pos.getZ() + 0.5, 18, 0.2, 0.18, 0.2, 0.025);
    }

    private List<ItemEntity> findDisplayedItems(Level level, BlockPos pos) {
        AABB area = new AABB(pos.getX() + 0.1, pos.getY() + 0.9, pos.getZ() + 0.1,
                pos.getX() + 0.9, pos.getY() + 2.0, pos.getZ() + 0.9);
        return level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved()
                        && BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).equals(acceptedItem));
    }
}

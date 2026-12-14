package site.leafbyteinteractive.artefacts.block;

import java.util.List;

import net.minecraft.core.BlockPos;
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
    private static final String DISPLAY_TAG = "leafbyte_artefacts_pedestal_display";
    private final Identifier acceptedItem;
    private final ParticleOptions pickupParticle;

    public PedestalBlock(BlockBehaviour.Properties properties, Identifier acceptedItem,
                         ParticleOptions pickupParticle) {
        super(properties);
        this.acceptedItem = acceptedItem;
        this.pickupParticle = pickupParticle;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level,
                                           BlockPos pos, Player player, InteractionHand hand,
                                           BlockHitResult hit) {
        if (heldStack.isEmpty()
                || !BuiltInRegistries.ITEM.getKey(heldStack.getItem()).equals(acceptedItem)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!findDisplayedItems(level, pos).isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "This pedestal already has an artefact displayed."), true);
            return InteractionResult.CONSUME;
        }

        ItemEntity display = new ItemEntity(level,
                pos.getX() + 0.5, pos.getY() + 1.08, pos.getZ() + 0.5,
                heldStack.copyWithCount(1));
        display.addTag(DISPLAY_TAG);
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setNeverPickUp();
        level.addFreshEntity(display);

        if (!player.getAbilities().instabuild) heldStack.shrink(1);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT,
                SoundSource.BLOCKS, 0.8F, 1.25F);
        level.sendParticles(pickupParticle, pos.getX() + 0.5, pos.getY() + 1.15,
                pos.getZ() + 0.5, 18, 0.2, 0.18, 0.2, 0.025);
        return InteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        List<ItemEntity> displayedItems = findDisplayedItems(level, pos);
        if (displayedItems.isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                    "Place the matching artefact here to display it."), true);
            return InteractionResult.CONSUME;
        }

        ItemEntity display = displayedItems.getFirst();
        ItemStack stack = display.getItem().copy();
        display.discard();
        if (!player.getInventory().add(stack)) {
            ItemEntity dropped = new ItemEntity(level, player.getX(), player.getY() + 1.0,
                    player.getZ(), stack);
            dropped.setPickUpDelay(0);
            level.addFreshEntity(dropped);
        }

        double x = pos.getX() + 0.5;
        double y = pos.getY() + 1.15;
        double z = pos.getZ() + 0.5;
        for (int i = 0; i < 24; i++) {
            double angle = Math.PI * 2.0 * i / 24.0;
            double dx = Math.cos(angle) * 0.28;
            double dz = Math.sin(angle) * 0.28;
            level.sendParticles(pickupParticle, x, y, z, 1, dx, 0.12 + (i % 3) * 0.04, dz, 0.01);
        }
        level.playSound(null, pos, SoundEvents.PLAYER_LEVELUP,
                SoundSource.BLOCKS, 0.65F, 1.35F);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos,
                         BlockState newState, boolean movedByPiston) {
        if (state.getBlock() != newState.getBlock() && !level.isClientSide()) {
            for (ItemEntity display : findDisplayedItems(level, pos)) {
                ItemStack stack = display.getItem().copy();
                display.discard();
                ItemEntity dropped = new ItemEntity(level,
                        pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, stack);
                dropped.setNoGravity(false);
                dropped.setPickUpDelay(0);
                dropped.setDeltaMovement(0.0, 0.08, 0.0);
                level.addFreshEntity(dropped);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    private static List<ItemEntity> findDisplayedItems(Level level, BlockPos pos) {
        AABB area = new AABB(pos.getX() + 0.1, pos.getY() + 0.9, pos.getZ() + 0.1,
                pos.getX() + 0.9, pos.getY() + 1.8, pos.getZ() + 0.9);
        return level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved() && item.getTags().contains(DISPLAY_TAG));
    }
}

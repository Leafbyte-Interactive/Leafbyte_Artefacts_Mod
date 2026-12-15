package worldforged.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import worldforged.item.ModItems;
import worldforged.system.AnvilFusionAnimation;

public final class FusionAltarBlock extends Block {
    public static final BooleanProperty HAS_CROWN = BooleanProperty.create("has_crown");
    public static final BooleanProperty HAS_STAFF = BooleanProperty.create("has_staff");

    public FusionAltarBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(HAS_CROWN, false)
                .setValue(HAS_STAFF, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HAS_CROWN, HAS_STAFF);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level,
                                           BlockPos pos, Player player, InteractionHand hand,
                                           BlockHitResult hit) {
        boolean crown = heldStack.is(ModItems.CROWN);
        boolean staff = heldStack.is(ModItems.STAFF);
        if (!crown && !staff) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;
            player.sendSystemMessage(Component.literal(
                    "The Worldforging Altar accepts only the Crown and the Staff."));
            // Consume this interaction so the off-hand/fallback interaction
            // cannot trigger the same response a second time.
            return InteractionResult.CONSUME;
        }
        if (level.isClientSide()) return InteractionResult.SUCCESS;

        boolean alreadyInserted = crown ? state.getValue(HAS_CROWN) : state.getValue(HAS_STAFF);
        if (alreadyInserted) {
            player.sendSystemMessage(Component.literal("That artefact is already resting in the altar."));
            return InteractionResult.CONSUME;
        }

        if (!player.getAbilities().instabuild) heldStack.shrink(1);
        BlockState updated = state.setValue(crown ? HAS_CROWN : HAS_STAFF, true);
        level.setBlock(pos, updated, Block.UPDATE_ALL);

        ServerLevel server = (ServerLevel) level;
        server.sendParticles(crown ? ParticleTypes.END_ROD : ParticleTypes.SOUL_FIRE_FLAME,
                pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5,
                28, 0.28, 0.22, 0.28, 0.035);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT,
                SoundSource.BLOCKS, 1.0F, crown ? 1.25F : 0.8F);

        if (updated.getValue(HAS_CROWN) && updated.getValue(HAS_STAFF)) {
            for (ItemEntity display : findAltarDisplays(level, pos)) display.discard();
            AnvilFusionAnimation.startAltar(server, pos, player.getUUID());
        } else {
            spawnAltarDisplay(level, pos, crown ? ModItems.CROWN.getDefaultInstance() : ModItems.STAFF.getDefaultInstance());
            player.sendSystemMessage(Component.literal(
                    "The altar accepts the " + (crown ? "Crown" : "Staff")
                            + ". Bring the other artefact to complete the fusion."));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)) {
            return InteractionResult.CONSUME;
        }
        ItemEntity aetherium = findAetheriumDisplay(level, pos);
        if (worldforged.system.BossTrialManager.claimAetherium(serverPlayer)) {
            if (aetherium != null) aetherium.discard();
            ItemStack reward = new ItemStack(ModItems.SUPER_STAFF);
            reward.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    Component.translatable("item.worldforged.super_staff"));
            if (!player.getInventory().add(reward)) {
                level.addFreshEntity(new ItemEntity(level, player.getX(), player.getY() + 0.6,
                        player.getZ(), reward));
            }
            player.sendSystemMessage(Component.literal("AETHERIUM CLAIMED. Its power is now yours."));
            level.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                    SoundSource.BLOCKS, 1.2F, 0.8F);
            return InteractionResult.CONSUME;
        }
        if (aetherium == null) {
            player.sendSystemMessage(Component.literal("The altar is dormant."));
            return InteractionResult.CONSUME;
        }
        if (worldforged.system.BossTrialManager.begin(serverPlayer, (ServerLevel) level,
                pos, "super_staff")) {
            aetherium.discard();
        }
        return InteractionResult.CONSUME;
    }

    public static void restoreAetheriumDisplay(ServerLevel level, BlockPos pos) {
        // Remove stale copies around the altar first. A dropped Aetherium item can
        // otherwise be mistaken for the pedestal display and remain unpickable.
        AABB area = new AABB(pos.getX() - 1.5, pos.getY() + 0.5, pos.getZ() - 1.5,
                pos.getX() + 2.5, pos.getY() + 3.0, pos.getZ() + 2.5);
        for (ItemEntity existing : level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved() && item.getItem().is(ModItems.SUPER_STAFF))) {
            existing.discard();
        }
        ItemEntity display = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.08,
                pos.getZ() + 0.5, new ItemStack(ModItems.SUPER_STAFF));
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setNeverPickUp();
        level.addFreshEntity(display);
    }

    private static ItemEntity findAetheriumDisplay(Level level, BlockPos pos) {
        AABB area = new AABB(pos.getX() + 0.12, pos.getY() + 0.9, pos.getZ() + 0.12,
                pos.getX() + 0.88, pos.getY() + 2.2, pos.getZ() + 0.88);
        return level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved() && item.getItem().is(ModItems.SUPER_STAFF))
                .stream().findFirst().orElse(null);
    }

    private static void spawnAltarDisplay(Level level, BlockPos pos, ItemStack stack) {
        ItemEntity display = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1.08,
                pos.getZ() + 0.5, stack);
        display.setNoGravity(true);
        display.setDeltaMovement(Vec3.ZERO);
        display.setNeverPickUp();
        level.addFreshEntity(display);
    }

    private static java.util.List<ItemEntity> findAltarDisplays(Level level, BlockPos pos) {
        AABB area = new AABB(pos.getX() + 0.12, pos.getY() + 0.9, pos.getZ() + 0.12,
                pos.getX() + 0.88, pos.getY() + 2.2, pos.getZ() + 0.88);
        return level.getEntitiesOfClass(ItemEntity.class, area,
                item -> !item.isRemoved()
                        && (item.getItem().is(ModItems.CROWN) || item.getItem().is(ModItems.STAFF)));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level,
                                                BlockPos pos, boolean movedByPiston) {
        for (ItemEntity display : findAltarDisplays(level, pos)) display.discard();
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
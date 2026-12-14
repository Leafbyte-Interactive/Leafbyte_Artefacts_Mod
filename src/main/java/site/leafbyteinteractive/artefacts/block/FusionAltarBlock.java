package site.leafbyteinteractive.artefacts.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import site.leafbyteinteractive.artefacts.item.ModItems;
import site.leafbyteinteractive.artefacts.system.AnvilFusionAnimation;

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
            if (!level.isClientSide()) {
                player.sendSystemMessage(Component.literal(
                        "The Worldforging Altar accepts only the Crown and the Staff."));
            }
            return InteractionResult.PASS;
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
            // The ingredients are consumed now, but their floating display entities remain
            // visible throughout the complete fusion sequence.
            AnvilFusionAnimation.startAltar(server, pos, player.getUUID());
        } else {
            player.sendSystemMessage(Component.literal(
                    "The altar accepts the " + (crown ? "Crown" : "Staff")
                            + ". Bring the other artefact to complete the fusion."));
        }
        return InteractionResult.CONSUME;
    }
}
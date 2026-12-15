package worldforged.mixin;

import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldforged.system.BossTrialManager;

@Mixin(Explosion.class)
public abstract class ExplosionMixin {
    @Shadow @Final private Level level;
    @Shadow @Final private ObjectArrayList<BlockPos> affectedBlocks;

    @Inject(method = "finalizeExplosion", at = @At("HEAD"))
    private void worldforged$protectTrialSanctuary(boolean particles, CallbackInfo ci) {
        affectedBlocks.removeIf(pos ->
                BossTrialManager.isProtectedArenaBlock(level, pos));
    }
}

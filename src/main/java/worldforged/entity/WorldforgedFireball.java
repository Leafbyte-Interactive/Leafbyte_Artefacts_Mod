package worldforged.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * A staff projectile whose terrain damage is not disabled by mobGriefing.
 * Entity impact damage remains the vanilla LargeFireball behaviour.
 */
public final class WorldforgedFireball extends LargeFireball {
    private final int terrainExplosionPower;

    public WorldforgedFireball(Level level, LivingEntity owner,
                               net.minecraft.world.phys.Vec3 direction, int explosionPower) {
        super(level, owner, direction, explosionPower);
        this.terrainExplosionPower = explosionPower;
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.explode(this, this.getX(), this.getY(), this.getZ(),
                    this.terrainExplosionPower, false, Level.ExplosionInteraction.TNT);
            this.discard();
        }
    }
}

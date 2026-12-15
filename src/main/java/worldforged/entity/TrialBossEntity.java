package worldforged.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public final class TrialBossEntity extends PathfinderMob implements GeoEntity {
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);

    public TrialBossEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 300.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.ATTACK_DAMAGE, 8.0)
                .add(Attributes.ATTACK_KNOCKBACK, 2.0)
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // The encounter controller assigns the sole trial owner as target.
        // Vanilla melee AI then makes each guardian actively close distance
        // and land real contact hits between its signature abilities.
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 48.0F));
    }

    private String bossKey() {
        return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String key = bossKey();
        RawAnimation idle = RawAnimation.begin().thenLoop("animation." + key + ".idle");
        RawAnimation walk = RawAnimation.begin().thenLoop("animation." + key + ".walk");
        RawAnimation rise = RawAnimation.begin().thenPlay("animation." + key + ".rise");
        RawAnimation bolt = RawAnimation.begin().thenPlay("animation." + key + ".bolt");
        RawAnimation rune = RawAnimation.begin().thenPlay("animation." + key + ".rune");
        RawAnimation rift = RawAnimation.begin().thenPlay("animation." + key + ".rift");
        RawAnimation detonation = RawAnimation.begin().thenPlay("animation." + key + ".detonation");
        RawAnimation shockwave = RawAnimation.begin().thenPlay("animation." + key + ".shockwave");
        RawAnimation starfall = RawAnimation.begin().thenPlay("animation." + key + ".starfall");
        RawAnimation lance = RawAnimation.begin().thenPlay("animation." + key + ".lance");
        RawAnimation judgement = RawAnimation.begin().thenPlay("animation." + key + ".judgement");
        RawAnimation slam = RawAnimation.begin().thenPlay("animation." + key + ".slam");
        RawAnimation fissure = RawAnimation.begin().thenPlay("animation." + key + ".fissure");
        RawAnimation pulse = RawAnimation.begin().thenPlay("animation." + key + ".pulse");
        RawAnimation meteor = RawAnimation.begin().thenPlay("animation." + key + ".meteor");
        controllers.add(new AnimationController<>( "movement", 5, state ->
                state.isMoving() ? state.setAndContinue(walk) : state.setAndContinue(idle)));
        controllers.add(new AnimationController<>("combat", 2, state -> PlayState.STOP)
                .triggerableAnim("rise", rise)
                .triggerableAnim("bolt", bolt).triggerableAnim("rune", rune)
                .triggerableAnim("rift", rift).triggerableAnim("detonation", detonation)
                .triggerableAnim("shockwave", shockwave).triggerableAnim("starfall", starfall)
                .triggerableAnim("lance", lance).triggerableAnim("judgement", judgement)
                .triggerableAnim("slam", slam).triggerableAnim("fissure", fissure)
                .triggerableAnim("pulse", pulse).triggerableAnim("meteor", meteor));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }
}

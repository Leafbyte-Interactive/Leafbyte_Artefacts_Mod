package site.leafbyteinteractive.artefacts.system;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import site.leafbyteinteractive.artefacts.item.ModItems;

/**
 * A server-driven, visible-to-everyone fusion sequence for the Crown and Staff.
 */
public final class AnvilFusionAnimation {
    private static final List<Fusion> ACTIVE = new ArrayList<>();
    private static final int DURATION = 58;

    private AnvilFusionAnimation() {}

    public static void start(ServerLevel level, BlockPos anvilPos, ItemStack crown, ItemStack staff) {
        double x = anvilPos.getX() + 0.5;
        double y = anvilPos.getY() + 1.25;
        double z = anvilPos.getZ() + 0.5;

        ItemEntity crownDisplay = new ItemEntity(level, x - 0.85, y, z, crown.copyWithCount(1));
        ItemEntity staffDisplay = new ItemEntity(level, x + 0.85, y, z, staff.copyWithCount(1));
        crownDisplay.setNoGravity(true);
        staffDisplay.setNoGravity(true);
        crownDisplay.setPickUpDelay(32767);
        staffDisplay.setPickUpDelay(32767);
        crownDisplay.setDeltaMovement(Vec3.ZERO);
        staffDisplay.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(crownDisplay);
        level.addFreshEntity(staffDisplay);

        ACTIVE.add(new Fusion(level, new Vec3(x, y, z), crownDisplay, staffDisplay));
    }

    public static void tick(MinecraftServer server) {
        Iterator<Fusion> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Fusion fusion = iterator.next();
            if (fusion.level.getServer() != server) continue;

            fusion.age++;
            if (fusion.age <= 42) {
                double progress = fusion.age / 42.0;
                double radius = 0.85 * (1.0 - progress);
                double height = 0.18 + progress * 1.25;
                double angle = fusion.age * 0.19;

                Vec3 crownPos = new Vec3(
                        fusion.centre.x + Math.cos(angle) * radius,
                        fusion.centre.y + height + Math.sin(angle * 1.7) * 0.12,
                        fusion.centre.z + Math.sin(angle) * radius);
                Vec3 staffPos = new Vec3(
                        fusion.centre.x + Math.cos(angle + Math.PI) * radius,
                        fusion.centre.y + height + Math.sin(angle * 1.7 + Math.PI) * 0.12,
                        fusion.centre.z + Math.sin(angle + Math.PI) * radius);
                fusion.crown.setPos(crownPos.x, crownPos.y, crownPos.z);
                fusion.staff.setPos(staffPos.x, staffPos.y, staffPos.z);

                for (int i = 0; i < 3; i++) {
                    double spin = angle + i * Math.PI * 2.0 / 3.0;
                    double ringRadius = 0.55 + Math.sin(progress * Math.PI) * 0.65;
                    double px = fusion.centre.x + Math.cos(spin) * ringRadius;
                    double pz = fusion.centre.z + Math.sin(spin) * ringRadius;
                    fusion.level.sendParticles(ParticleTypes.END_ROD, px,
                            fusion.centre.y + height * 0.65, pz, 2, 0.025, 0.04, 0.025, 0.005);
                    fusion.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px,
                            fusion.centre.y + height * 0.65, pz, 1, 0.02, 0.03, 0.02, 0.003);
                }

                fusion.level.sendParticles(ParticleTypes.ENCHANT,
                        fusion.centre.x, fusion.centre.y + height, fusion.centre.z,
                        8, 0.35, 0.28, 0.35, 0.8);
                if (fusion.age == 1 || fusion.age == 22) {
                    fusion.level.playSound(null, BlockPos.containing(fusion.centre.x, fusion.centre.y, fusion.centre.z),
                            SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.1F, 1.25F);
                }
            } else if (fusion.age == 43) {
                fusion.crown.discard();
                fusion.staff.discard();
                fusion.level.sendParticles(ParticleTypes.FLASH,
                        fusion.centre.x, fusion.centre.y + 1.35, fusion.centre.z, 1, 0, 0, 0, 0);
                fusion.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                        fusion.centre.x, fusion.centre.y + 1.2, fusion.centre.z, 1, 0, 0, 0, 0);
                fusion.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        fusion.centre.x, fusion.centre.y + 1.0, fusion.centre.z,
                        100, 0.5, 0.65, 0.5, 0.12);
                fusion.level.sendParticles(ParticleTypes.END_ROD,
                        fusion.centre.x, fusion.centre.y + 1.0, fusion.centre.z,
                        90, 0.65, 0.8, 0.65, 0.16);
                fusion.level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        fusion.centre.x, fusion.centre.y + 1.0, fusion.centre.z,
                        140, 0.7, 0.7, 0.7, 0.22);

                ItemEntity result = new ItemEntity(fusion.level,
                        fusion.centre.x, fusion.centre.y + 1.55, fusion.centre.z,
                        new ItemStack(ModItems.SUPER_STAFF));
                result.setNoGravity(true);
                result.setPickUpDelay(32767);
                fusion.level.addFreshEntity(result);
                fusion.resultDisplay = result;

                fusion.level.playSound(null, BlockPos.containing(fusion.centre),
                        SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 2.0F, 0.55F);
                fusion.level.playSound(null, BlockPos.containing(fusion.centre),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 2.0F, 0.7F);
                fusion.level.playSound(null, BlockPos.containing(fusion.centre),
                        SoundEvents.WITHER_SPAWN, SoundSource.BLOCKS, 1.2F, 1.3F);
            } else if (fusion.age < DURATION && fusion.resultDisplay != null) {
                double bob = Math.sin((fusion.age - 43) * 0.18) * 0.08;
                fusion.resultDisplay.setPos(fusion.centre.x,
                        fusion.centre.y + 1.55 + bob, fusion.centre.z);
                fusion.level.sendParticles(ParticleTypes.END_ROD,
                        fusion.centre.x, fusion.centre.y + 1.65 + bob, fusion.centre.z,
                        3, 0.12, 0.12, 0.12, 0.015);
            } else {
                fusion.crown.discard();
                fusion.staff.discard();
                if (fusion.resultDisplay != null) fusion.resultDisplay.discard();
                iterator.remove();
            }
        }
    }

    private static final class Fusion {
        private final ServerLevel level;
        private final Vec3 centre;
        private final ItemEntity crown;
        private final ItemEntity staff;
        private ItemEntity resultDisplay;
        private int age;

        private Fusion(ServerLevel level, Vec3 centre, ItemEntity crown, ItemEntity staff) {
            this.level = level;
            this.centre = centre;
            this.crown = crown;
            this.staff = staff;
        }
    }
}

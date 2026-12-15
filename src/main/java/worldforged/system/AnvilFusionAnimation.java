package worldforged.system;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Display.ItemDisplay;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import worldforged.block.FusionAltarBlock;
import worldforged.item.ModItems;
import worldforged.system.BossTrialManager;
import worldforged.network.TrialCinematicPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** A server-driven fusion sequence visible to everyone nearby. */
public final class AnvilFusionAnimation {
    private static final List<Fusion> ACTIVE = new ArrayList<>();
    private static final int ORBIT_DURATION = 100;
    private static final int REVEAL_DURATION = 42;
    private static final int DURATION = ORBIT_DURATION + REVEAL_DURATION;

    private AnvilFusionAnimation() {}

    /** Legacy entry point retained for compatibility with the former anvil integration. */
    public static void start(ServerLevel level, BlockPos pos, ItemStack crown, ItemStack staff) {
        begin(level, pos, crown, staff, null);
    }

    public static void startAltar(ServerLevel level, BlockPos pos, UUID owner) {
        begin(level, pos, new ItemStack(ModItems.CROWN), new ItemStack(ModItems.STAFF), owner);
    }

    private static void begin(ServerLevel level, BlockPos pos, ItemStack crown, ItemStack staff, UUID owner) {
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 1.35;
        double z = pos.getZ() + 0.5;
        ItemDisplay crownDisplay = display(level, x - 0.9, y, z, crown);
        ItemDisplay staffDisplay = display(level, x + 0.9, y, z, staff);
        level.addFreshEntity(crownDisplay);
        level.addFreshEntity(staffDisplay);
        ACTIVE.add(new Fusion(level, pos.immutable(), new Vec3(x, y, z),
                crownDisplay, staffDisplay, owner));
        if (owner != null) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            if (player != null) {
                double dx = x - player.getX();
                double dz = z - player.getZ();
                float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
                ServerPlayNetworking.send(player,
                        new TrialCinematicPayload(yaw, 22.0F, "forging_ritual", DURATION, x, y + 0.8, z));
            }
        }
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4F, 0.75F);
    }

    private static ItemDisplay display(ServerLevel level, double x, double y, double z, ItemStack stack) {
        ItemDisplay entity = new ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
        entity.setPos(x, y, z);
        entity.setItemStack(stack.copyWithCount(1));
        entity.setNoGravity(true);
        return entity;
    }

    /** Cubic smoothstep: zero velocity at both ends of a movement segment. */
    private static double ease(double t) {
        return t * t * (3.0 - 2.0 * t);
    }

    public static void tick(MinecraftServer server) {
        Iterator<Fusion> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Fusion f = iterator.next();
            if (f.level.getServer() != server) continue;
            f.age++;

            if (f.age <= ORBIT_DURATION) {
                double raw = f.age / (double) ORBIT_DURATION;
                double p = ease(raw);

                // Start exactly where the item entities were spawned. The old animation
                // started the crown on the opposite side, causing a visible first-tick snap.
                // Both artefacts now follow the same eased spiral and arrive with zero velocity.
                double angle = Math.PI + raw * Math.PI * 4.0;
                double radius = 0.9 * (1.0 - p);
                double height = 1.82 * p + Math.sin(raw * Math.PI) * 0.075;
                double sway = Math.sin(p * Math.PI * 2.0) * 0.045;

                Vec3 crownPos = new Vec3(
                        f.centre.x + Math.cos(angle) * radius,
                        f.centre.y + height + sway,
                        f.centre.z + Math.sin(angle) * radius);
                Vec3 staffPos = new Vec3(
                        f.centre.x - Math.cos(angle) * radius,
                        f.centre.y + height - sway,
                        f.centre.z - Math.sin(angle) * radius);

                f.crown.setPos(crownPos.x, crownPos.y, crownPos.z);
                f.staff.setPos(staffPos.x, staffPos.y, staffPos.z);
                // Spin each artefact independently while the pair circles the altar.
                float spin = (float) (raw * 720.0);
                f.crown.setYRot(spin);
                f.staff.setYRot(-spin);

                // A restrained particle trail follows the orbit instead of filling the
                // whole area with fast, noisy enchantment particles every tick.
                if (f.age % 2 == 0) {
                    f.level.sendParticles(ParticleTypes.END_ROD,
                            crownPos.x, crownPos.y, crownPos.z, 1, 0.012, 0.012, 0.012, 0.002);
                    f.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                            staffPos.x, staffPos.y, staffPos.z, 1, 0.012, 0.012, 0.012, 0.002);
                }
                if (f.age % 5 == 0) {
                    f.level.sendParticles(ParticleTypes.ENCHANT,
                            f.centre.x, f.centre.y + 0.45 + height * 0.55, f.centre.z,
                            3, 0.16, 0.12, 0.16, 0.025);
                }

                if (f.age == 28 || f.age == 62 || f.age == 90) {
                    f.level.playSound(null, f.pos, SoundEvents.BEACON_POWER_SELECT,
                            SoundSource.BLOCKS, 0.9F,
                            f.age == 28 ? 0.9F : (f.age == 62 ? 1.1F : 1.35F));
                }
            } else if (f.age == ORBIT_DURATION + 1) {
                f.crown.discard();
                f.staff.discard();

                ServerPlayer forger = f.owner == null ? null
                        : f.level.getServer().getPlayerList().getPlayer(f.owner);
                // The forger is the explosion source, protecting them from the blast.
                // Terrain and nearby entities still receive normal explosion effects.
                f.level.explode(forger, f.centre.x, f.centre.y + 0.55, f.centre.z,
                        4.5F, false, Level.ExplosionInteraction.NONE);

                // A short, deliberate fusion pulse separates the convergence from the reveal.
                f.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                        f.centre.x, f.centre.y + 1.82, f.centre.z, 1, 0, 0, 0, 0);
                f.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        f.centre.x, f.centre.y + 1.35, f.centre.z, 72, 0.38, 0.48, 0.38, 0.055);
                f.level.sendParticles(ParticleTypes.END_ROD,
                        f.centre.x, f.centre.y + 1.35, f.centre.z, 64, 0.42, 0.52, 0.42, 0.075);
                f.level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        f.centre.x, f.centre.y + 1.35, f.centre.z, 80, 0.45, 0.48, 0.45, 0.08);

                ItemStack result = namedAetherium();
                f.resultDisplay = display(f.level, f.centre.x, f.centre.y + 1.82, f.centre.z, result);
                f.level.addFreshEntity(f.resultDisplay);
                f.level.playSound(null, f.pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.8F, 0.6F);
                f.level.playSound(null, f.pos, SoundEvents.WITHER_SPAWN, SoundSource.BLOCKS, 1.2F, 1.3F);
                f.level.playSound(null, f.pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1.6F, 0.8F);
            } else if (f.age < DURATION && f.resultDisplay != null) {
                double reveal = (f.age - ORBIT_DURATION - 1) / (double) (REVEAL_DURATION - 1);
                double bob = Math.sin(reveal * Math.PI * 2.0) * 0.055;
                f.resultDisplay.setPos(f.centre.x, f.centre.y + 1.82 + bob, f.centre.z);

                if (f.age % 3 == 0) {
                    f.level.sendParticles(ParticleTypes.END_ROD,
                            f.centre.x, f.centre.y + 1.96 + bob, f.centre.z, 2,
                            0.07, 0.10, 0.07, 0.004);
                }

                // In the final beat, a rift opens around the forger and draws
                // the surrounding energy inward before the trial transition.
                if (f.age >= DURATION - 14) {
                    ServerPlayer forger = f.owner == null ? null
                            : f.level.getServer().getPlayerList().getPlayer(f.owner);
                    if (forger != null) {
                        if (f.age == DURATION - 14) {
                            f.level.playSound(null, forger.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                                    SoundSource.PLAYERS, 1.6F, 0.55F);
                        }
                        double px = forger.getX();
                        double py = forger.getY() + 0.9;
                        double pz = forger.getZ();
                        f.level.sendParticles(ParticleTypes.REVERSE_PORTAL, px, py, pz,
                                18, 0.55, 0.85, 0.55, 0.16);
                        f.level.sendParticles(ParticleTypes.PORTAL, px, py, pz,
                                12, 0.35, 0.65, 0.35, 0.22);
                        f.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz,
                                5, 0.18, 0.35, 0.18, 0.035);
                    }
                }
            } else {
                f.crown.discard();
                f.staff.discard();
                if (f.resultDisplay != null) f.resultDisplay.discard();
                if (f.owner != null) {
                    ServerPlayer player = f.level.getServer().getPlayerList().getPlayer(f.owner);
                    if (player != null) {
                        player.sendSystemMessage(Component.literal(
                                "THE WORLDFORGING IS COMPLETE. The Forgemaster awaits."));
                        BossTrialManager.begin(player, f.level, f.pos, "super_staff");
                    } else {
                        f.level.addFreshEntity(new ItemEntity(f.level, f.centre.x,
                                f.centre.y + 1.0, f.centre.z, namedAetherium()));
                    }
                    if (f.level.getBlockState(f.pos).hasProperty(FusionAltarBlock.HAS_CROWN)) {
                        f.level.setBlock(f.pos, f.level.getBlockState(f.pos)
                                .setValue(FusionAltarBlock.HAS_CROWN, false)
                                .setValue(FusionAltarBlock.HAS_STAFF, false), 3);
                    }
                }
                iterator.remove();
            }
        }
    }

    private static ItemStack namedAetherium() {
        ItemStack stack = new ItemStack(ModItems.SUPER_STAFF);
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.worldforged.super_staff"));
        return stack;
    }

    private static final class Fusion {
        private final ServerLevel level;
        private final BlockPos pos;
        private final Vec3 centre;
        private final ItemDisplay crown;
        private final ItemDisplay staff;
        private final UUID owner;
        private ItemDisplay resultDisplay;
        private int age;

        private Fusion(ServerLevel level, BlockPos pos, Vec3 centre,
                       ItemDisplay crown, ItemDisplay staff, UUID owner) {
            this.level = level;
            this.pos = pos;
            this.centre = centre;
            this.crown = crown;
            this.staff = staff;
            this.owner = owner;
        }
    }
}

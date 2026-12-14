package site.leafbyteinteractive.artefacts.system;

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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import site.leafbyteinteractive.artefacts.block.FusionAltarBlock;
import site.leafbyteinteractive.artefacts.item.ModItems;

/** A server-driven fusion sequence visible to everyone nearby. */
public final class AnvilFusionAnimation {
    private static final List<Fusion> ACTIVE = new ArrayList<>();
    private static final int ORBIT_DURATION = 84;
    private static final int DURATION = 126;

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
        ItemEntity crownDisplay = display(level, x - 0.9, y, z, crown);
        ItemEntity staffDisplay = display(level, x + 0.9, y, z, staff);
        level.addFreshEntity(crownDisplay);
        level.addFreshEntity(staffDisplay);
        ACTIVE.add(new Fusion(level, pos.immutable(), new Vec3(x, y, z),
                crownDisplay, staffDisplay, owner));
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4F, 0.75F);
    }

    private static ItemEntity display(ServerLevel level, double x, double y, double z, ItemStack stack) {
        ItemEntity entity = new ItemEntity(level, x, y, z, stack.copyWithCount(1));
        entity.setNoGravity(true);
        entity.setPickUpDelay(32767);
        entity.setDeltaMovement(Vec3.ZERO);
        return entity;
    }

    public static void tick(MinecraftServer server) {
        Iterator<Fusion> iterator = ACTIVE.iterator();
        while (iterator.hasNext()) {
            Fusion f = iterator.next();
            if (f.level.getServer() != server) continue;
            f.age++;

            if (f.age <= ORBIT_DURATION) {
                // Ease in and out so the artefacts accelerate gently, then settle into the core.
                double raw = f.age / (double) ORBIT_DURATION;
                double p = raw * raw * (3.0 - 2.0 * raw);
                double radius = 0.9 * (1.0 - p);
                double rise = 0.18 + p * 1.65;
                double angle = raw * Math.PI * 5.0;
                Vec3 a = new Vec3(f.centre.x + Math.cos(angle) * radius,
                        f.centre.y + rise + Math.sin(angle * 1.6) * 0.12,
                        f.centre.z + Math.sin(angle) * radius);
                Vec3 b = new Vec3(f.centre.x - Math.cos(angle) * radius,
                        f.centre.y + rise - Math.sin(angle * 1.6) * 0.12,
                        f.centre.z - Math.sin(angle) * radius);
                f.crown.setPos(a.x, a.y, a.z);
                f.staff.setPos(b.x, b.y, b.z);

                for (int i = 0; i < 4; i++) {
                    double theta = angle * 1.4 + i * Math.PI / 2.0;
                    double ring = 0.35 + Math.sin(raw * Math.PI) * 0.9;
                    double px = f.centre.x + Math.cos(theta) * ring;
                    double pz = f.centre.z + Math.sin(theta) * ring;
                    f.level.sendParticles(ParticleTypes.END_ROD, px, f.centre.y + rise * 0.7, pz,
                            3, 0.025, 0.035, 0.025, 0.004);
                    f.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, f.centre.y + rise * 0.7, pz,
                            2, 0.02, 0.03, 0.02, 0.003);
                }
                f.level.sendParticles(ParticleTypes.ENCHANT, f.centre.x, f.centre.y + rise,
                        f.centre.z, 10, 0.4, 0.3, 0.4, 0.7);
                if (f.age == 24 || f.age == 52 || f.age == 76) {
                    f.level.playSound(null, f.pos, SoundEvents.BEACON_POWER_SELECT,
                            SoundSource.BLOCKS, 1.2F, f.age == 24 ? 1.0F : (f.age == 52 ? 1.25F : 1.55F));
                }
            } else if (f.age == ORBIT_DURATION + 1) {
                f.crown.discard();
                f.staff.discard();
                f.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,
                        f.centre.x, f.centre.y + 1.5, f.centre.z, 1, 0, 0, 0, 0);
                f.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        f.centre.x, f.centre.y + 1.2, f.centre.z, 120, 0.55, 0.7, 0.55, 0.13);
                f.level.sendParticles(ParticleTypes.END_ROD,
                        f.centre.x, f.centre.y + 1.2, f.centre.z, 110, 0.7, 0.85, 0.7, 0.16);
                f.level.sendParticles(ParticleTypes.REVERSE_PORTAL,
                        f.centre.x, f.centre.y + 1.2, f.centre.z, 150, 0.75, 0.75, 0.75, 0.2);
                ItemStack result = namedAetherion();
                f.resultDisplay = display(f.level, f.centre.x, f.centre.y + 1.75, f.centre.z, result);
                f.level.addFreshEntity(f.resultDisplay);
                f.level.playSound(null, f.pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 2.0F, 0.55F);
                f.level.playSound(null, f.pos, SoundEvents.WITHER_SPAWN, SoundSource.BLOCKS, 1.4F, 1.25F);
                f.level.playSound(null, f.pos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 1.8F, 0.7F);
            } else if (f.age < DURATION && f.resultDisplay != null) {
                double bob = Math.sin((f.age - ORBIT_DURATION - 1) * 0.12) * 0.10;
                f.resultDisplay.setPos(f.centre.x, f.centre.y + 1.82 + bob, f.centre.z);
                f.level.sendParticles(ParticleTypes.END_ROD,
                        f.centre.x, f.centre.y + 1.92 + bob, f.centre.z, 4,
                        0.12, 0.14, 0.12, 0.012);
            } else {
                f.crown.discard();
                f.staff.discard();
                if (f.resultDisplay != null) f.resultDisplay.discard();
                if (f.owner != null) {
                    ServerPlayer player = f.level.getServer().getPlayerList().getPlayer(f.owner);
                    ItemStack reward = namedAetherion();
                    if (player != null) {
                        if (!player.getInventory().add(reward)) {
                            ItemEntity dropped = new ItemEntity(f.level, f.centre.x, f.centre.y + 1.0,
                                    f.centre.z, reward);
                            f.level.addFreshEntity(dropped);
                        }
                        player.sendSystemMessage(Component.literal(
                                "THE WORLDFORGING IS COMPLETE. Aetherion, the Worldforged, is yours."));
                    } else {
                        f.level.addFreshEntity(new ItemEntity(f.level, f.centre.x,
                                f.centre.y + 1.0, f.centre.z, reward));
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

    private static ItemStack namedAetherion() {
        ItemStack stack = new ItemStack(ModItems.SUPER_STAFF);
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.leafbyte_artefacts.super_staff"));
        return stack;
    }

    private static final class Fusion {
        private final ServerLevel level;
        private final BlockPos pos;
        private final Vec3 centre;
        private final ItemEntity crown;
        private final ItemEntity staff;
        private final UUID owner;
        private ItemEntity resultDisplay;
        private int age;

        private Fusion(ServerLevel level, BlockPos pos, Vec3 centre,
                       ItemEntity crown, ItemEntity staff, UUID owner) {
            this.level = level;
            this.pos = pos;
            this.centre = centre;
            this.crown = crown;
            this.staff = staff;
            this.owner = owner;
        }
    }
}
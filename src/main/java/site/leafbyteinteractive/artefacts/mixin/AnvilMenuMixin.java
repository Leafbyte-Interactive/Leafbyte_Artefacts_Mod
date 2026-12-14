package site.leafbyteinteractive.artefacts.mixin;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import site.leafbyteinteractive.artefacts.item.ModItems;

@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin {
    @Shadow @Final protected Container inputSlots;
    @Shadow @Final protected Container resultSlots;
    @Shadow @Final protected net.minecraft.world.inventory.ContainerLevelAccess access;
    @Shadow public int repairItemCountCost;

    @Inject(method = "createResultInternal", at = @At("TAIL"))
    private void leafbyteArtefacts$combineArtefacts(CallbackInfo ci) {
        ItemStack first = inputSlots.getItem(0);
        ItemStack second = inputSlots.getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));

        if (!validPair) return;

        ItemStack result = new ItemStack(ModItems.SUPER_STAFF);
        result.setHoverName(Component.translatable("item.leafbyte_artefacts.super_staff"));
        resultSlots.setItem(0, result);
        resultSlots.setChanged();
        repairItemCountCost = 1;
        ((AnvilMenu) (Object) this).setCost(12);
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void leafbyteArtefacts$playFusionAnimation(Player player, ItemStack carried, CallbackInfo ci) {
        if (!carried.is(ModItems.SUPER_STAFF)) return;

        ItemStack first = inputSlots.getItem(0);
        ItemStack second = inputSlots.getItem(1);
        boolean validPair = (first.is(ModItems.CROWN) && second.is(ModItems.STAFF))
                || (first.is(ModItems.STAFF) && second.is(ModItems.CROWN));
        if (!validPair) return;

        access.execute((level, pos) -> {
            if (!(level instanceof ServerLevel serverLevel)) return;
            double x = pos.getX() + 0.5;
            double y = pos.getY() + 1.15;
            double z = pos.getZ() + 0.5;

            // The two artefacts are pulled into orbit, fuse into a rising helix,
            // then collapse into one bright, explosive burst.
            serverLevel.sendParticles(ParticleTypes.FLASH, x, y + 0.5, z, 1, 0, 0, 0, 0);
            serverLevel.sendParticles(ParticleTypes.PORTAL, x, y, z,
                    180, 0.8, 0.55, 0.8, 0.22);
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y, z,
                    100, 0.55, 0.7, 0.55, 0.08);

            for (int ring = 0; ring < 5; ring++) {
                double radius = 0.45 + ring * 0.32;
                double height = 0.25 + ring * 0.22;
                int points = 64;
                for (int i = 0; i < points; i++) {
                    double angle = Math.PI * 2.0 * i / points + ring * 0.72;
                    double px = x + Math.cos(angle) * radius;
                    double pz = z + Math.sin(angle) * radius;
                    double py = y + Math.sin(angle * 2.0 + ring) * height;
                    serverLevel.sendParticles(ParticleTypes.END_ROD, px, py, pz, 1, 0, 0, 0, 0);
                    if (i % 2 == 0) {
                        serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                                px, py, pz, 1, 0.015, 0.025, 0.015, 0.005);
                    }
                    if (i % 4 == 0) {
                        serverLevel.sendParticles(ParticleTypes.REVERSE_PORTAL,
                                px, py + 0.08, pz, 1, 0.02, 0.02, 0.02, 0.01);
                    }
                }
            }

            for (int ring = 1; ring <= 3; ring++) {
                double radius = 1.0 + ring * 0.55;
                int points = 72;
                for (int i = 0; i < points; i++) {
                    double angle = Math.PI * 2.0 * i / points;
                    double px = x + Math.cos(angle) * radius;
                    double pz = z + Math.sin(angle) * radius;
                    serverLevel.sendParticles(ParticleTypes.END_ROD,
                            px, y + 0.1 + ring * 0.18, pz, 1, 0, 0.025, 0, 0.01);
                }
            }

            serverLevel.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0);
            serverLevel.sendParticles(ParticleTypes.FLASH, x, y, z, 1, 0, 0, 0, 0);
            serverLevel.playSound(null, pos, SoundEvents.ANVIL_USE,
                    SoundSource.BLOCKS, 1.8F, 0.55F);
            serverLevel.playSound(null, pos, SoundEvents.BEACON_ACTIVATE,
                    SoundSource.BLOCKS, 2.0F, 0.65F);
            serverLevel.playSound(null, pos, SoundEvents.WITHER_SPAWN,
                    SoundSource.BLOCKS, 1.25F, 1.35F);
        });
    }
}
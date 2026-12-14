package site.leafbyteinteractive.artefacts.item;

import java.util.function.Function;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import site.leafbyteinteractive.artefacts.block.ModBlocks;

public final class ModItems {
    private static final ResourceKey<CreativeModeTab> ARTEFACTS_TAB_KEY =
            ResourceKey.create(BuiltInRegistries.CREATIVE_MODE_TAB.key(),
                    Identifier.fromNamespaceAndPath("leafbyte_artefacts", "artefacts"));

    public static final Item CROWN = register("crown", CrownItem::new,
            new Item.Properties()
                    .setId(key("crown"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .equippable(EquipmentSlot.HEAD));

    public static final Item STAFF = register("staff", StaffItem::new,
            new Item.Properties()
                    .setId(key("staff"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant());

    public static final Item SUPER_STAFF = register("super_staff", SuperStaffItem::new,
            new Item.Properties()
                    .setId(key("super_staff"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant());

    public static final CreativeModeTab ARTEFACTS_TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            ARTEFACTS_TAB_KEY,
            FabricCreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.leafbyte_artefacts.artefacts"))
                    .icon(() -> new ItemStack(STAFF))
                    .displayItems((parameters, output) -> {
                        output.accept(CROWN);
                        output.accept(STAFF);
                        output.accept(SUPER_STAFF);
                        output.accept(ModBlocks.CROWN_PEDESTAL_ITEM);
                        output.accept(ModBlocks.STAFF_PEDESTAL_ITEM);
                        output.accept(ModBlocks.FUSION_ALTAR_ITEM);
                    })
                    .build());

    private ModItems() {}

    private static ResourceKey<Item> key(String path) {
        return ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("leafbyte_artefacts", path));
    }

    private static Item register(String path, Function<Item.Properties, Item> factory, Item.Properties properties) {
        return Registry.register(BuiltInRegistries.ITEM,
                Identifier.fromNamespaceAndPath("leafbyte_artefacts", path),
                factory.apply(properties));
    }

    public static void initialize() {
        // Referencing this class triggers static registration.
    }
}
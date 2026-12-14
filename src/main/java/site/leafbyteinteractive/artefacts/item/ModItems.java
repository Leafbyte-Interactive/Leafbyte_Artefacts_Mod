package site.leafbyteinteractive.artefacts.item;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ModItems {
    public static final Item CROWN = register("crown",
            new Item.Properties()
                    .setId(key("crown"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .equippable(EquipmentSlot.HEAD));

    public static final Item STAFF = register("staff",
            new Item.Properties()
                    .setId(key("staff"))
                    .stacksTo(1)
                    .rarity(Rarity.EPIC)
                    .fireResistant());

    private ModItems() {}

    private static ResourceKey<Item> key(String path) {
        return ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("leafbyte_artefacts", path));
    }

    private static Item register(String path, Item.Properties properties) {
        return Registry.register(Registries.ITEM,
                Identifier.fromNamespaceAndPath("leafbyte_artefacts", path),
                new Item(properties));
    }

    public static void initialize() {
        // Referencing this class triggers static registration.
    }
}

package site.leafbyteinteractive.artefacts.block;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class ModBlocks {
    public static final Block PEDESTAL = Registry.register(
            BuiltInRegistries.BLOCK,
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "pedestal"),
            new PedestalBlock(BlockBehaviour.Properties.of()
                    .setId(ResourceKey.create(Registries.BLOCK,
                            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "pedestal")))
                    .strength(2.0F)
                    .requiresCorrectToolForDrops()));

    public static final Item PEDESTAL_ITEM = Registry.register(
            BuiltInRegistries.ITEM,
            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "pedestal"),
            new BlockItem(PEDESTAL, new Item.Properties()
                    .setId(ResourceKey.create(Registries.ITEM,
                            Identifier.fromNamespaceAndPath("leafbyte_artefacts", "pedestal")))));

    private ModBlocks() {}

    public static void initialize() {
        // Referencing this class triggers static registration.
    }
}
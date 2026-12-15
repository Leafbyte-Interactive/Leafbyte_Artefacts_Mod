package site.leafbyteinteractive.artefacts.block;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class ModBlocks {
    public static final Block CROWN_PEDESTAL = registerPedestal("crown_pedestal",
            "crown", ParticleTypes.END_ROD, BlockBehaviour.Properties.of().strength(2.0F)
                    .noOcclusion().requiresCorrectToolForDrops());
    public static final Item CROWN_PEDESTAL_ITEM = registerBlockItem("crown_pedestal", CROWN_PEDESTAL);

    public static final Block STAFF_PEDESTAL = registerPedestal("staff_pedestal",
            "staff", ParticleTypes.SOUL_FIRE_FLAME, BlockBehaviour.Properties.of().strength(2.0F)
                    .noOcclusion().requiresCorrectToolForDrops());
    public static final Item STAFF_PEDESTAL_ITEM = registerBlockItem("staff_pedestal", STAFF_PEDESTAL);

    public static final Block FUSION_ALTAR = registerFusionAltar("fusion_altar",
            BlockBehaviour.Properties.of().strength(4.0F).noOcclusion().requiresCorrectToolForDrops());
    public static final Item FUSION_ALTAR_ITEM = registerBlockItem("fusion_altar", FUSION_ALTAR);

    private ModBlocks() {}

    private static Block registerPedestal(String name, String itemName,
                                          net.minecraft.core.particles.ParticleOptions particle,
                                          BlockBehaviour.Properties properties) {
        Identifier id = Identifier.fromNamespaceAndPath("leafbyte_artefacts", name);
        return Registry.register(BuiltInRegistries.BLOCK, id,
                new PedestalBlock(properties.setId(ResourceKey.create(Registries.BLOCK, id)),
                        Identifier.fromNamespaceAndPath("leafbyte_artefacts", itemName), particle));
    }

    private static Block registerFusionAltar(String name, BlockBehaviour.Properties properties) {
        Identifier id = Identifier.fromNamespaceAndPath("leafbyte_artefacts", name);
        Block block = new FusionAltarBlock(properties.setId(ResourceKey.create(Registries.BLOCK, id)));
        return Registry.register(BuiltInRegistries.BLOCK, id, block);
    }

    private static Item registerBlockItem(String name, Block block) {
        Identifier id = Identifier.fromNamespaceAndPath("leafbyte_artefacts", name);
        return Registry.register(BuiltInRegistries.ITEM, id,
                new BlockItem(block, new Item.Properties()
                        .setId(ResourceKey.create(Registries.ITEM, id))));
    }

    public static void initialize() {
        // Referencing this class triggers static registration.
    }
}
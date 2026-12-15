package worldforged.entity;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<TrialBossEntity> ARCANIST = register("arcanist", 1.05F, 2.8F);
    public static final EntityType<TrialBossEntity> ASTRAL_GUARDIAN = register("astral_guardian", 1.25F, 2.65F);
    public static final EntityType<TrialBossEntity> FORGEMASTER = register("forgemaster", 2.35F, 3.2F);

    private ModEntities() {}

    private static EntityType<TrialBossEntity> register(String path, float width, float height) {
        Identifier id = Identifier.fromNamespaceAndPath("worldforged", path);
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
        EntityType<TrialBossEntity> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.<TrialBossEntity>of(TrialBossEntity::new, MobCategory.MONSTER)
                        .sized(width, height)
                        .clientTrackingRange(12)
                        .build(key));
        FabricDefaultAttributeRegistry.register(type, TrialBossEntity.createAttributes());
        return type;
    }

    public static void initialize() {
        // Static registration.
    }
}

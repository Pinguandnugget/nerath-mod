package com.nerath;

import com.nerath.entity.NerathEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

public final class NerathEntities {
    private NerathEntities() {}

    // Hitbox: el nucleo del modelo mide ~3.7 x 2.9 bloques. GrabPath.BOX_HEIGHT debe coincidir con la altura.
    public static final EntityType<NerathEntity> NERATH = Registry.register(
            Registries.ENTITY_TYPE,
            NerathMod.id("nerath"),
            EntityType.Builder.create(NerathEntity::new, SpawnGroup.MONSTER)
                    .dimensions(3.8F, com.nerath.capture.GrabPath.BOX_HEIGHT)
                    .eyeHeight(2.1F)
                    .maxTrackingRange(10)      // 160 bloques: quien llega a ayudar ya la esta viendo
                    .trackingTickInterval(1)   // movimiento muy rapido -> actualizar cada tick
                    .makeFireImmune()
                    .build("nerath"));

    public static final Item NERATH_SPAWN_EGG = Registry.register(
            Registries.ITEM,
            NerathMod.id("nerath_spawn_egg"),
            new SpawnEggItem(NERATH, 0x12303B, 0x6FE3D2, new Item.Settings()));

    public static void register() {
        FabricDefaultAttributeRegistry.register(NERATH, NerathEntity.createAttributes());
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(entries -> entries.add(NERATH_SPAWN_EGG));
    }
}

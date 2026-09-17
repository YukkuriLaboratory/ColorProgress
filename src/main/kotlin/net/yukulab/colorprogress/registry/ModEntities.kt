package net.yukulab.colorprogress.registry

import net.fabricmc.fabric.api.`object`.builder.v1.entity.FabricDefaultAttributeRegistry
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.entity.ai.attributes.Attributes
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.boss.GontaroEntity

object ModEntities {
    private val gontaroKey = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "gontaro"))

    val GONTARO: EntityType<GontaroEntity> = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        gontaroKey,
        EntityType.Builder.of(::GontaroEntity, MobCategory.MISC)
            .sized(3f, 6f)
            .clientTrackingRange(10)
            .updateInterval(1)
            .build(gontaroKey),
    )

    fun init() {
        FabricDefaultAttributeRegistry.register(
            GONTARO,
            Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 640.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.MOVEMENT_SPEED, 0.0),
        )
    }
}

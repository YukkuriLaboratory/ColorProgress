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
import net.yukulab.colorprogress.boss.GontaroBreathCloud
import net.yukulab.colorprogress.boss.GontaroBreathEntity
import net.yukulab.colorprogress.boss.GontaroBrushEntity
import net.yukulab.colorprogress.boss.GontaroEntity
import net.yukulab.colorprogress.entity.ColorBrushEffectEntity

object ModEntities {
    private val brushEffectKey = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "color_brush_effect"))
    val COLOR_BRUSH_EFFECT: EntityType<ColorBrushEffectEntity> = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        brushEffectKey,
        EntityType.Builder.of(::ColorBrushEffectEntity, MobCategory.MISC)
            .sized(0.1f, 0.1f)
            .clientTrackingRange(32)
            .updateInterval(1)
            .build(brushEffectKey),
    )
    private val breathKey = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "gontaro_breath"))
    private val cloudKey = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "gontaro_breath_cloud"))
    val GONTARO_BREATH: EntityType<GontaroBreathEntity> = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        breathKey,
        EntityType.Builder.of(::GontaroBreathEntity, MobCategory.MISC).sized(0.25f, 0.25f)
            .clientTrackingRange(10).updateInterval(1).build(breathKey),
    )
    val GONTARO_BREATH_CLOUD: EntityType<GontaroBreathCloud> = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        cloudKey,
        EntityType.Builder.of(::GontaroBreathCloud, MobCategory.MISC).sized(6f, 0.5f)
            .clientTrackingRange(10).updateInterval(10).build(cloudKey),
    )
    private val brushOrbiterKey = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "gontaro_brush"))
    val GONTARO_BRUSH: EntityType<GontaroBrushEntity> = Registry.register(
        BuiltInRegistries.ENTITY_TYPE,
        brushOrbiterKey,
        EntityType.Builder.of(::GontaroBrushEntity, MobCategory.MISC)
            .sized(0.75f, 0.75f)
            .clientTrackingRange(10)
            .updateInterval(1)
            .build(brushOrbiterKey),
    )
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

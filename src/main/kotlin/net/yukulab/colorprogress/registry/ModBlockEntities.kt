package net.yukulab.colorprogress.registry

import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.level.block.entity.BlockEntityType
import net.yukulab.colorprogress.MOD_ID
import net.yukulab.colorprogress.altar.AltarBlockEntity

object ModBlockEntities {
    val ALTAR: BlockEntityType<AltarBlockEntity> = Registry.register(
        BuiltInRegistries.BLOCK_ENTITY_TYPE,
        Identifier.fromNamespaceAndPath(MOD_ID, "altar"),
        BlockEntityType(::AltarBlockEntity, setOf(ModBlocks.ALTAR)),
    )

    fun init() = Unit
}

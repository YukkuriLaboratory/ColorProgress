package net.yukulab.colorprogress.bossdim

import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.level.Level
import net.yukulab.colorprogress.MOD_ID

object ModBossDimension {
    val ID: Identifier = Identifier.fromNamespaceAndPath(MOD_ID, "boss_arena")
    val KEY: ResourceKey<Level> = ResourceKey.create(Registries.DIMENSION, ID)

    @JvmStatic
    fun isArena(level: Level): Boolean = level.dimension() == KEY

    fun init() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, ID, BossArenaChunkGenerator.CODEC)
    }
}

package net.yukulab.colorprogress.mixin.gametest;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.WorldLoader;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 26.3's GameTestServer bakes WorldPresets.FLAT_ALL_DIMENSIONS against an empty stem registry,
 * discarding every datapack dimension (our colorprogress:boss_arena). Merge the datapack stems back
 * so game tests see all dimensions, matching 26.2 behavior. GameTestServer is never used by
 * production servers, so this stays test-only.
 */
@Mixin(GameTestServer.class)
public abstract class GameTestServerDimensionsMixin {
	@WrapOperation(
		method = "lambda$create$1(Lnet/minecraft/world/level/LevelSettings;Lnet/minecraft/server/WorldLoader$DataLoadContext;)Lnet/minecraft/server/WorldLoader$DataLoadOutput;",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/levelgen/presets/WorldPreset;createWorldDimensions()Lnet/minecraft/world/level/levelgen/WorldDimensions;"
		)
	)
	private static WorldDimensions colorprogress$keepDatapackDimensions(
		WorldPreset preset,
		Operation<WorldDimensions> original,
		LevelSettings settings,
		WorldLoader.DataLoadContext context
	) {
		WorldDimensions presetDimensions = original.call(preset);
		Map<ResourceKey<LevelStem>, LevelStem> merged = new LinkedHashMap<>(presetDimensions.dimensions());
		context.datapackDimensions().lookupOrThrow(Registries.LEVEL_STEM).listElements()
			.forEach(holder -> merged.putIfAbsent(holder.key(), holder.value()));
		return new WorldDimensions(merged);
	}
}

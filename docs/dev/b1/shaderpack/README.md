# ColorProgress B1 shader-pack prototype

> **Visual status: verified headlessly with Iris 1.11.2, Sodium 0.9.1, and Mesa llvmpipe.** Client game tests retain PNG evidence under `build/`.

## Requirements

- Minecraft Java Edition 26.2
- Fabric Loader
- Iris 1.11.2 for Fabric 26.2
- Iris's required Sodium 0.9.1 build
- The ColorProgress mod containing the B1 `GrayscaleHook`

## Install

1. Copy the complete `ColorProgress-B1` directory into `.minecraft/shaderpacks/`.
2. Keep the directory name exactly `ColorProgress-B1`. The prototype hook deliberately targets that name.
3. Start Minecraft, open Iris's shader-pack screen, select `ColorProgress-B1`, and apply it.
4. Join a ColorProgress world. The server's initial unlock-state synchronization rewrites:

   `.minecraft/shaderpacks/ColorProgress-B1/shaders/lib/colorprogress_unlocked.glsl`

5. Each later unlock rewrites the same include and asks Iris to re-apply its current enabled state, which reloads the current shader pack.

For a manual smoke test without the mod, edit `UNLOCKED_MASK` in the include and use Iris's reload key. Iris 1.11.2 registers **R** as the reload key only when Iris debug options are enabled; otherwise re-apply the pack in the shader-pack screen. Useful masks are `0` (nothing), `1` (white), `2` (orange), `16384` (red), and `65535` (all 16 bits).

## Expected behavior

- With mask `0`, the rendered world scene should be grayscale.
- `colorprogress:altar` remains in its original color at every mask, including mask `0`.
- Unlocking a DyeColor restores blocks/items classified to that color by ID; unclassified pixels use a soft HSV hue threshold.
- Terrain, entities, particles, weather, hand-held objects, and other content already present in `colortex0` at the `final` pass should be affected together.
- GUI rendering after the shader pipeline may remain colored; this prototype targets the world backbuffer, not menu/UI assets.
- White, gray, light gray, and black have no stable hue. Their unlock bits cannot produce a meaningful hue-selective visual transition; already-near-gray pixels look nearly identical before and after desaturation.
- Brown and orange are distinct for ID-classified content (for example, wood/dirt versus copper). Their overlapping hues can still cause false positives in the HSV fallback.

## Prototype limitations

- It is a standalone minimal pack, not an overlay that can be combined with another shader pack.
- Unlock changes cause a full Iris shader reload and can visibly stall.
- HSV classification applies only to content without color IDs: particles, weather, sky, and entity bodies without item IDs. Lighting, fog, biome tint, and emissive effects can move these fragments between hue bands. Classification now runs before alpha blending, so water and stained glass do not reclassify the background's blended hue. Normal opacity still attenuates the background, and unlocked glass still tints locked objects.
- A final pass cannot identify a mob type or model part. Mobs become grayscale globally, but per-body-part restoration is not implemented.
- The hook intentionally does nothing if Iris is absent or this exact unpacked directory is absent. A zip pack cannot be edited in place by this prototype.

## ID classification mechanism

`ALTAR_ID = 10001` exempts `colorprogress:altar`. Other color IDs are `20000 + DyeColor.ordinal`, shared by `block.properties` and `item.properties`. Assignments use the same cascade as gameplay: server override → curated mapping → classifier → GRAY.

Both properties files are **generated**, not hand-maintained: `runDatagen` writes them into this directory's `ColorProgress-B1/shaders/`. At runtime, `ShaderPropertiesHook` rewrites the deployed copies when server color overrides synchronize and reloads Iris. Hand edits will be overwritten.

| Gbuffer programs | Iris ID source |
| --- | --- |
| `gbuffers_terrain`, `_terrain_solid`, `_terrain_cutout`, `_water` | `mc_Entity` (`SOURCE_MC_ENTITY`) |
| `gbuffers_block`, `_block_translucent` | `blockEntityId` (`SOURCE_BLOCK_ENTITY`) |
| `gbuffers_entities`, `_entities_translucent`, `_hand`, `_hand_water` | `currentRenderedItemId` (`SOURCE_ITEM`) |

The source defines have the `COLORPROGRESS_` prefix in GLSL. Framed block items resolve through block-property IDs (copper → 20001 → ORANGE); chests use the block-entity path (BROWN).

All three shared gbuffer fragments classify before compositing: IDs take precedence, and fragments without IDs use `lib/colorprogress_hsv_classify.glsl`. The HSV anchors and weights, including muted/warm red and blonde skin anchors, are unchanged. `final.fsh` only presents the composed color; it never classifies a mixture. `colortex1.r` retains the altar flag and `.g` records processed fragments, but final color no longer depends on blended flags. No third flag or extra render target is required. The flag buffer remains cleared to zero each frame.

See [translucent pixel evidence](../../translucent-compositing-report.md) for RED-to-GREEN water/glass sky cases and classified-object regression coverage.

GUI item icons (inventory, hotbar, containers) do not go through this ID classification; they use a separate metadata path. See `../../gui-item-metadata.md`.

See `../../b1-grayscale-research.md` for evidence, API details, and the per-part mob feasibility assessment.

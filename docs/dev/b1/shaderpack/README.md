# ColorProgress B1 shader-pack prototype

> **Visual status: verified headlessly with Minecraft 26.3, Iris 1.11.6+26.3 and Sodium 0.9.2+mc26.3.** Client game tests retain PNG evidence under `build/`.

## Requirements

- Minecraft Java Edition 26.3
- Fabric Loader
- Iris 1.11.6 for Fabric 26.3
- Iris's required Sodium 0.9.2 build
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
| `gbuffers_block`, `_block_translucent` | `blockEntityId` (`SOURCE_BLOCK_ENTITY`); the translucent moving block variant (the Iris program `moving_block`) reads `mc_Entity` first (below) |
| `gbuffers_entities`, `_entities_translucent`, `_hand`, `_hand_water` | `currentRenderedItemId` (`SOURCE_ITEM`); the entities programs also read `blockEntityId` and `entityId` (below) |
| `gbuffers_basic` (vanilla leash string only) | `COLORPROGRESS_LEASH_COLOR_ID`, patched in while Iris compiles the program named `leash` (below) |

### Entities, heads and the leash take the color of an item

Entities and placed heads that render no item ID follow the color (classification and assignment) of the item they correspond to. The bindings live in `EntityColorBindings` (`src/main/kotlin/.../color/`); `entity.properties` and `block.properties` are generated from them.

| Target | Item | Mechanism |
| --- | --- | --- |
| `wind_charge`, `breeze_wind_charge` | `wind_charge` | `entity.properties` (`40000 + dye`) |
| `trident`, `spectral_arrow`, `cod`, `salmon` | the same-named item (not the bucket) | `entity.properties` |
| `end_crystal`, `end_crystal_beam` (the pseudo entity Iris reports for the beams) | `end_crystal` | `entity.properties` |
| `leash_knot` | `lead` | `entity.properties`; it also moves whenever the lead's color changes, which reloads the pack and recompiles the leash |
| Leash string | `lead` | `COLORPROGRESS_LEASH_COLOR_ID` in `lib/gbuffers_basic.fsh` is `-1`; `LeashShaderMarker` rewrites that exact line to the lead's color ID only for the Iris program named `leash` |
| `armor_stand` body, `item_frame` / `glow_item_frame` frame | the same-named item | not in `entity.properties`: the body model alone is submitted with the dye-owned entity ID (`ArmorStandBodyColorMixin`, `ItemFrameBodyColorMixin`) so equipment, held items and framed contents keep their own colors |
| The 7 floor heads and 7 wall heads | the head item (wall heads resolve through it) | `block.properties` (`blockEntityId`), every head block is emitted even for the gray default |

The entities programs decide in this order: an explicit item ID or the altar, a valid `blockEntityId` (heads), a dye-owned `entityId`, the cow/pig/chicken coats, then the HSV guess. Every ID is range-checked: `-1`/`65535` are unregistered, `0` is reset and Iris writes `1` for block items, none of which is a color.

Paintings and the fishing bobber keep the HSV guess, as do plants. Item frames and block models are built by Fabric's renderer plugin (Sodium or Indigo), which never re-applies the entity ID Iris captured for them; `ExtendedBlockModelSubmitMixin` and the `*BlockModelBuildMixin`s in `colorprogress.iris.mixins.json` do that for dye-owned IDs. That config and the leash mixin are optional: a missing Iris or a changed target class disables only them (the plugin checks the target's shape and logs a warning).

### Blocks drawn by something other than the terrain

Falling blocks, blocks moved by pistons, the level renderer's temporary blocks (a landed falling block until its chunk is rebuilt), blocks carried by endermen, in minecarts and TNT minecarts, primed TNT, block displays and the blocks worn by mobs (snow golem head, iron golem flower, mushroom cow mushroom, copper golem and sulfur cube blocks) follow the color of **their block**, with the same ID table and overrides as a placed block. Two entry points of the game feed every one of them, so the fix hooks the entry points, not the entity types:

| Entry point | Callers | Cause | Fix |
| --- | --- | --- | --- |
| `BlockModelRenderState.submit` (Fabric's block model renderer builds it later) | enderman `CarriedBlockLayer`, minecart and TNT minecart (`AbstractMinecartRenderer`, `TntMinecartRenderer`), primed TNT (`TntRenderer`, through `TntMinecartRenderer.submitWhiteSolidBlock`), `DisplayRenderer`, `SnowGolemHeadLayer`, `IronGolemFlowerLayer`, `MushroomCowMushroomLayer`, `BlockDecorationLayer` (copper golem), `SulfurCubeInnerLayer` | Iris holds the entity, block entity and item ID only while the block is submitted; when the vertices are built they are long reset | `ExtendedBlockModelSubmitMixin` remembers all three (`IrisEntityColorCompat.IdSnapshot`); the `*BlockModelBuildMixin`s set them again around the vertex build and hand the previous ones back (`WrapMethod` + `finally`) |
| `OrderedSubmitNodeCollector.submitMovingBlock` (`MovingBlockFeatureRenderer`) | `FallingBlockRenderer`, `PistonHeadRenderer` (block and base), `LevelRenderer` temporary blocks (`LevelExtractor` queue) | the moving block renderer never sets the vertex block ID (`mc_Entity`) | `MovingBlockColorIdMixin` / `RenderTypeFeatureRendererIdMixin` mark the builder handed out for each quad with the ID of the submitted block state (`IrisMovingBlockCompat`) |

The moving block ID comes from Iris's own table (`WorldRenderingSettings.getBlockStateIds()`, the one placed blocks use), read once per build group: the altar (`10001`) and `20000-20015` are IDs, anything else is no ID and keeps the HSV guess. Iris types are reached by reflection; the hooks are optional (`require = 0`, shape-checked by `IrisCompatMixinPlugin`) and do nothing for another pack. The mark is reset when the builder changes, when a block without ID follows, and at the end of the group, even after an exception.

Solid and cutout moving blocks are drawn by the terrain programs (`mc_Entity`). Translucent ones are drawn by `gbuffers_block` with the Iris program `moving_block`, whose vertex format has `mc_Entity`, unlike block entities: `MovingBlockShaderMarker` rewrites the stub `colorprogressMovingBlockEntity()` in `lib/gbuffers_textured_lit.vsh` only while Iris compiles that program, and the fragment shader takes an altar or color `mc_Entity` ID before `blockEntityId`.

Measured and left as they are (they already follow the block color and are not moving blocks): placed chests, beds, shulker boxes, banners, signs and the chest minecart (`submitSpecialRenderer`). Particles and breaking cracks are not covered.

The source defines have the `COLORPROGRESS_` prefix in GLSL. Framed block items resolve through block-property IDs (copper → 20001 → ORANGE); chests use the block-entity path (BROWN).

All three shared gbuffer fragments classify before compositing: IDs take precedence, and fragments without IDs use `lib/colorprogress_hsv_classify.glsl`. The HSV anchors and weights, including muted/warm red and blonde skin anchors, are unchanged. `final.fsh` only presents the composed color; it never classifies a mixture. `colortex1.r` retains the altar flag and `.g` records processed fragments, but final color no longer depends on blended flags. No third flag or extra render target is required. The flag buffer remains cleared to zero each frame.

### End portal and end gateway starfield

With a shader pack Iris draws an end portal / end gateway as one `end_portal.png` quad, not vanilla's layered starfield, so no texture or HSV rule can tell what it should look like. The block entity programs therefore recompute it in `lib/colorprogress_end_surface.glsl` (a port of 26.3's `rendertype_end_portal.fsh`): the end sky texture times `COLORS[0]` plus one `end_portal.png` layer per color (15 for the portal, 16 for the gateway), each projected from the screen position and sampled with `texelFetch` + `fract`. The result is then judged like any other color ID, and it is composed before the grayscale-disabled shortcut so the surface is the vanilla starfield in both modes.

- **IDs**: `block.properties` writes the two blocks on ranges of their own, `50000 + DyeColor.ordinal` (end portal) and `50100 + DyeColor.ordinal` (end gateway), with the color they resolve to (override → curated BLACK). The shader maps them back to `20000 + ordinal` for the unlock test. They are read from `blockEntityId` only: `mc_Entity` is a signed 16 bit attribute and a moving block never carries them (`IrisMovingBlockCompat.normalize` keeps returning no ID for them).
- **End sky**: `shaders.properties` binds `minecraft:textures/environment/end_sky.png` to the `noisetex` sampler (`texture.gbuffers.noisetex`). Iris only binds a custom texture to a sampler name it already knows, and the pack has no other use for `noisetex`.
- **Locked**: the same starfield in the grayscale of its luminance (about as bright as the vanilla starfield).
- **Not reproduced**: the fog term of the vanilla shader, and the vanilla animation phase (it runs on the world time, the pack's on `frameTimeCounter / 1200`: the same speed, its own phase).
- **Not covered**: the end sky, the gateway beam and the portal/gateway particles (they keep the HSV guess), and any renderer other than Iris 1.11.6 (Iris 1.11.7 and ImmediatelyFast are untested).

See [translucent pixel evidence](../../translucent-compositing-report.md) for RED-to-GREEN water/glass sky cases and classified-object regression coverage.

GUI item icons (inventory, hotbar, containers) do not go through this ID classification; they use a separate metadata path. See `../../gui-item-metadata.md`.

See `../../b1-grayscale-research.md` for evidence, API details, and the per-part mob feasibility assessment.

# ColorProgress B1 shader-pack prototype

> **Visual status: UNVERIFIED (headless environment).** The pack structure and source were checked statically, but no rendered frame was observed.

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

## Expected behavior — UNVERIFIED

- With mask `0`, the rendered world scene should be grayscale.
- Unlocking a chromatic DyeColor should restore pixels near that target hue, with a soft threshold.
- Terrain, entities, particles, weather, hand-held objects, and other content already present in `colortex0` at the `final` pass should be affected together.
- GUI rendering after the shader pipeline may remain colored; this prototype targets the world backbuffer, not menu/UI assets.
- White, gray, light gray, and black have no stable hue. Their unlock bits cannot produce a meaningful hue-selective visual transition; already-near-gray pixels look nearly identical before and after desaturation.
- Brown is intentionally difficult: its hue overlaps orange and many wood/dirt pixels, so unlocking brown or orange is expected to restore false positives.

## Prototype limitations

- It is a standalone minimal pack, not an overlay that can be combined with another shader pack.
- Unlock changes cause a full Iris shader reload and can visibly stall.
- Classification is based on the final lit pixel, not block/item tags. Lighting, fog, biome tint, transparency, emissive effects, and post-processing can move a pixel into or out of a hue band.
- A final pass cannot identify a mob type or model part. Mobs become grayscale globally, but per-body-part restoration is not implemented.
- The hook intentionally does nothing if Iris is absent or this exact unpacked directory is absent. A zip pack cannot be edited in place by this prototype.

See `../../b1-grayscale-research.md` for evidence, API details, and the per-part mob feasibility assessment.

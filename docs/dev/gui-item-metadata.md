# GUI item metadata path: ID-based color categories for GUI item icons

Implemented across commits `f1213a0`, `9d63837`, `c2c4d6d`, `02ae814`, and `3d6121c`. Target: Fabric, Minecraft 26.2.

## Purpose

GUI item icons (inventory, hotbar, containers) do not go through the world-side Iris gbuffer ID classification (`item.properties` / `currentRenderedItemId`). They are rendered by `GuiRenderer` after the world pipeline and are desaturated by the separate `GuiGrayscalePass` + `gui_grayscale.fsh` fullscreen pass, which only sees final pixels and classifies them by HSV hue. That pass has no access to the `ItemStack` or its item ID, so server color **overrides** could never reach GUI icons: an item overridden from RED to BLUE was still hue-classified as red in the inventory, stayed grayscale under the RED mask, and falsely restored under the wrong mask.

The metadata path closes this hole by carrying the `DyeColor` category (including the override-resolved result of `ColorLookup.colorOf`) from the known `ItemStack` at extraction time down to a per-pixel side buffer that the final GUI shader consults before the HSV fallback.

## Data flow

1. **Tag at extraction.** `GuiGraphicsExtractorMixin` redirects `GuiGraphicsExtractor.item(...)`: just before `GuiRenderState.addItem(item)` it computes `ColorLookup.colorOf(stack).ordinal()` and stores it on the `GuiItemRenderState` through the duck-type interface `GuiItemCategoryHolder` (backed by `GuiItemRenderStateMixin`; default category is `-1` = none).
2. **Record at atlas submission.** `GuiRendererItemMetadataMixin` redirects `GuiRenderer.submitBlitFromItemAtlas(...)`: when the item atlas blit is added to the current layer, the `BlitRenderState` is registered into `GuiItemMetadataPass.REGISTERED` (an `IdentityHashMap`) together with the item's category ordinal.
3. **Mesh a twin draw.** During `addElementsToMeshes`, `GuiRendererItemMetadataMixin` sets the current `TraverseRange` (`BEFORE_BLUR` / `AFTER_BLUR`) on the pass; at the head of `addElementToMesh`, `GuiItemMetadataPass.onElementMeshed` checks the registration map, builds a **twin `BlitRenderState`** on a dedicated render pipeline (`colorprogress:pipeline/gui_item_metadata`), bakes the category into its vertex color via `GuiItemCategoryCodec.vertexColor` (`R = ordinal + 1`, alpha `0xFF`), and appends the built vertices to a `StagedVertexBuffer` (16 KiB, uploaded once per frame at the head of `draw`).
4. **Rasterize metadata.** `GuiItemMetadataPass.execute(range)` renders the staged twin quads into `metaTarget`, a window-sized `RG8_UNORM` color target with no depth. The core shader `core/gui_item_metadata.fsh` samples the item atlas alpha as **coverage** and writes `vec4(vertexColor.r, coverage, 0.0, 1.0)`; fully transparent atlas texels are discarded. Scissor rectangles from the originating blit are re-applied in window pixels so layered GUI layers clip identically. Draws are bucketed per `TraverseRange` so that metadata for GUI content preceding the menu blur can be flushed through the same `BEFORE_BLUR`/`AFTER_BLUR` split the vanilla renderer uses.
5. **Classify in the final GUI pass.** `post/gui_grayscale.fsh` samples `MetaSampler` first. If `coverage > 0` and the decoded category is a valid dye, the decision is purely `UnlockedMask`-based: unlocked category keeps the scene pixel, locked category returns Rec.709 luminance. Pixels without metadata fall back to the existing synchronized nearest-anchor HSV classification. The all-unlocked (`UnlockedMask == 65535`) bypass still returns the scene unchanged before either path.

## RG8 encoding

| Channel | Content |
| --- | --- |
| R | `GuiItemCategoryCodec.encode(color)` = `DyeColor.ordinal + 1`; `0` means "no category" |
| G | coverage: the item atlas alpha at this texel (`0` = no item pixel here) |

The fragment shader reconstructs the ordinal with `int(round(meta.r * 255.0)) - 1` and requires `meta.g > 0.0` plus a valid dye id before taking the metadata branch.

## Design decisions

- **No baked atlas, no cache invalidation.** The item atlas and the staged GUI target are never pre-desaturated. Both the metadata target and the grayscale composite are evaluated **every frame** in the final shader against the current `UnlockedMask`, so unlocking a color or synchronizing a server override needs no texture re-upload, no atlas rebuild, and no cache eviction: the same metadata pixels resolve differently on the next frame.
- **Per-frame clearing.** `GuiGrayscalePass.beginFrame()` clears both the GUI target and the metadata target; `process()` clears them again after composition, and `GuiItemMetadataPass.resetFrame()` (at `GuiRenderer.render` HEAD) plus `endFrame()` (at `draw` RETURN) drop the registration map, staged draws, and vertex buffer. Metadata from one frame can never leak into empty slots of the next.
- **Side target instead of depth/stencil tricks.** A dedicated `RG8` target keeps the semantics explicit and independent of the main target depth that GUI layering reuses.
- **Kill-switch.** The whole metadata path (registration, twin meshing, metadata draws) is disabled with the system property `-Dcolorprogress.guiItemMetadata=false`, returning the GUI shader to pure HSV classification without code changes.

## Accepted limitation

Metadata coverage is the item quad's atlas alpha. Anything drawn **on top of** an item later in the same pixel (tooltip frames, hover highlight, durability bars, count text, cooldown overlays) keeps that pixel's item category in `metaTarget`, so those decorations are evaluated as the item's category rather than by their own hue. The affected area is a few pixels of GUI decoration per occupied slot, which was accepted as the cost of exact per-item classification without intercepting every overlay draw.

## AltarScreen exception

`AltarScreen` keeps its GUI fully colored so offerings can be inspected. `GameRendererGrayscaleMixin` still calls `GuiGrayscalePass.processColored()` (mask `0xFFFF`) for the altar pass, and `GuiRendererGrayscaleMixin` flushes the `BEFORE_BLUR` metadata before that composition so the metadata draw ordering stays consistent. The all-unlocked bypass means the metadata content does not affect the altar result.

## Regression coverage

- `GuiItemOverrideClientGameTest` (client game test): places red wool in an inventory slot and the hotbar, then asserts with PNG evidence that under the RED mask the icon stays colored while under the BLUE mask it is grayscale, and that after a synchronized server override of `minecraft:red_wool` to BLUE the verdicts invert (gray under RED, restored under BLUE). This test is the direct regression lock for the metadata path.
- `GrayscaleGuiClientGameTest`: the `pale-oak` isolation case (PALE_OAK_LEAVES classified GRAY) now passes because the GRAY-unlocked capture is an item-category passthrough rather than an HSV near-gray sample, and frame-hygiene assertions confirm that cleared/empty slots carry no stale metadata (no colored leaks between captures).

Run with `scripts/run-clienttest-headless.sh runClientGameTest`; PNG evidence is retained under `build/` with the `gui-override-` prefix.

## World-side counterpart

World rendering uses the Iris gbuffer ID classification instead (`block.properties` / `item.properties`, `colortex1` flags, `final.fsh`). See `b1/shaderpack/README.md` for that mechanism; both paths share the same `ColorLookup` cascade (server override → curated mapping → classifier → GRAY), so a GUI icon and its placed block agree on the category.

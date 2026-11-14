# GUI freeze metadata (Minecraft 26.3)

## Scope and invariants

The powder-snow camera overlay and the eight `minecraft:hud/heart/frozen_*` sprites are **LIGHT_BLUE**. Pale cyan is not reclassified by changing HSV anchors. Both `gui_grayscale.fsh` and `gui_item_metadata.fsh` stay unchanged.

- **DC-1/2:** `HudFreezeMetadataMixin` redirects only the `extractTextureOverlay.blit` and `extractHeart.blitSprite` calls. The exact powder-snow texture and explicit eight sprite identifiers select two identity pipelines. Each derives from `GUI_TEXTURED_SNIPPET`, changing only its location. No registration occurs during extraction (the renderer resets registration later).
- **DC-3/4/9:** Meshing recognizes pipeline identity and makes an existing metadata twin with `DyeColor.LIGHT_BLUE.ordinal()`. Hearts do not split draws. Item-atlas/oversized-item registration, ordinals, decoration clear twins and shaders are unchanged. Metadata entries carry absolute vanilla draw indices; each executed prefix is consumed, never replayed at TAIL.
- **DC-5/6:** The renderer closes its render pass immediately before and after the frost draw. It executes the matching metadata prefix, classifies the current GUI target into an accumulation target, then clears only the working color/metadata targets. The original GUI depth lifetime is retained. Accumulation uses premultiplied-over (color AND alpha: ONE, ONE_MINUS_SRC_ALPHA). The rest of the GUI, including both blur ranges, stays in the same working targets until the original composition point. Only then is it classified and accumulated, and the accumulated result is blended to main once with the historical SRC_ALPHA blend. The pre-existing double-alpha behavior is deliberately not fixed.
- **DC-7/8:** All-unlocked, boss dimension, missing GUI target and `-Dcolorprogress.guiItemMetadata=false` skip separation. Frames without frost **and without a container dimmer boundary** do not allocate, clear or render the accumulation target. The dimmer transfer shares this same image (see [dimmer metadata](gui-dimmer-metadata.md)); bypass frames retain an already allocated image without allocation, resize or clear events. It is lazily created as one window-sized RGBA8 texture, no depth, resized on next use. Additional GPU image storage is exactly `4 * width * height` bytes (854×480: 1,639,680 bytes; 1920×1080: 8,294,400 bytes), excluding driver bookkeeping.
- **DC-10:** Altar BEFORE_BLUR uses the effective mask and flushes any accumulated content at the existing blur hook. AFTER_BLUR uses the colored path. Ordinary screens never flush accumulated GUI to main before blur.
- **DC-11:** Non-Blit tagged elements (e.g. tiled resource-pack hearts) are skipped safely with a once-only warning. NineSlice parts that become normal Blit states work as usual.
- **DC-12/13:** One existing `GrayscaleFreezeClientGameTest` entrypoint is extended; no new setting or dependency is added. Container gradients now preserve valid pre-dimmer metadata via metadata-only extraction and hole punching. Nonmetadata HUD remains on the original classify-after-dimmer path. The test-only legacy mixin disables only this new transfer; it does not add a production option. See [container regression and constraints](gui-dimmer-metadata.md).

## Counters and regression

`GuiGrayscalePass.frameStats()` is a render-thread snapshot, reset by `beginFrame()`. Counters distinguish boundary flushes, full-segment classifications, metadataExtractions, metadataHolePasses, final accumulation composites, extra vanilla GUI draw passes, boundary metadata passes, extra color clears, image allocations/resizes, and retained image bytes. For the frost path, the first two classification passes are added work; the final segment classification replaces the old main-target classification. Final accumulation composition is an added fullscreen pass. Metadata and ordinary GUI draw passes are separate from fullscreen classification passes.

The pixel fixture is a survival player in a sealed red/white/green concrete room, with a permanent fire-resistance icon overlapping the upper-right frost. A real initial freeze hit is followed by server-side invulnerability to prevent later natural freeze damage from changing the heart fixture. Camera/blocks are server synchronized before capture. FOV effects are disabled; a client-only gametest mixin holds the block-light factor at 1.4 while this fixture runs, eliminating vanilla random lightmap flicker from the ±2 comparisons. Natural health regeneration is disabled. These controls are used for both HEAD-code baselines and fixed-code captures and do not affect production or other tests. Screenshots use a fixed 854×480 window and GUI scale 2 and are restored afterward.

Coverage: blue-locked with GRAY unlocked; LIGHT_BLUE-only versus all-unlocked opaque frost/hearts (including #A8F7FF, #8DE4F4, #E1FCFF); CYAN-only/BLUE-only controls; translucent-frost red/green background reference ROIs; source-alpha-zero invariance; opaque effect-icon and crosshair invariance; normal/absorption heart controls; shader-OFF references; fixed work for different heart counts and frost opacity; lazy resize; inventory/Altar blur paths; boss-dimension bypass. RGB comparison tolerance is ±2. Source-alpha masks exclude exact nearest-sampler texel boundaries where GPU float rounding may choose either adjacent source texel; this does not relax the RGB tolerance. Existing blue-leak thresholds remain unchanged.

Pre-change captures were saved to `build/freeze-baseline/freeze-*.png` before production edits. When present, the regression compares the entire all-unlocked frozen frame against that baseline. In a clean checkout without these generated PNGs, same-run source/reference checks remain mandatory. The test-only `-Dcolorprogress.freezeBaseline=true` flag records baselines and requires the blue-locked bug to reproduce; it must not be used as a normal passing regression run.

Run (no desktop display connection):

```sh
TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest
nix develop -c ./gradlew test build
```

PNG paths, exact ROI bounds/counts, representative RGBs, maximum differences and frame counters are printed with the `ColorProgress freeze` prefix.

## Verified pixel evidence

The focused regression passed (`build/freeze-worker-focused-final.log`). Coordinates are physical pixels, origin top-left; rectangular bounds below contain the source-alpha/color selection, not necessarily every pixel in the rectangle. All RGB differences are measured per channel in 0–255 units. The original leak thresholds were not relaxed.

| Acceptance | PNGs under `build/` | ROI / selected pixels | Actual result / representative RGB |
|---|---|---|---|
| 1: GRAY open, blue dyes locked | `freeze-blue-locked-frozen.png`; pre-change `freeze-baseline/freeze-blue-locked-frozen.png` | Edge ring 104,648; heart-row `[243,396..408,427]` 5,312 | Edge cool pixels 7,192 → 0; heart cool pixels 192 → 0; edge blue pixels 196 → 0. |
| 2: LIGHT_BLUE frost | `freeze-{all-unlocked,light-blue-only}-frozen.png` | Opaque frost source mask in `[0,0..853,479]`, 30,363 | maxDiff **0**; `(0,0)` = `(106,204,230)` in both. |
| 2: LIGHT_BLUE hearts | Same pair | `[246,404..371,417]`, 1,088 | maxDiff **0**; `(248,404)` = `(76,186,216)` in both. |
| 2: formerly misclassified pale texels | Same pair plus `freeze-blue-locked-frozen.png` | #A8F7FF: 6,637; #8DE4F4: 190; #E1FCFF: 2,236 | All restored with maxDiff **0**. At `(47,0)`: locked `(231,231,231)` → `(168,247,255)`; `(40,8)`: `(211,211,211)` → `(141,228,244)`; `(100,0)`: `(246,246,246)` → `(225,252,255)`. |
| 2: CYAN-only / BLUE-only negative controls | `freeze-{cyan-only,blue-only}-frozen.png` | Same 30,363 frost + 1,088 heart pixels, each mask | max channel spread **0**; frost `(0,0)` = `(185,185,185)`; heart `(248,404)` = `(165,165,165)`. |
| 3: translucent frost / red world | `freeze-background-{all-unlocked,all-locked,light-blue-only}-partial.png` | Red reference selection `[558,0..853,311]`, 11,233 | Full reference `(578,0)` = `(63,17,16)` proves red background; locked `(27,27,27)`, LIGHT_BLUE `(25,27,27)`. Maximum red leakage dominance **−2**. |
| 3: translucent frost / green world | Same partial-reference trio | Green selection `[0,0..276,311]`, 6,787 | Full `(44,0)` = `(42,55,34)`; locked `(51,51,51)`, LIGHT_BLUE `(44,53,53)`. Maximum green leakage dominance **0**. |
| 4: frost alpha-zero invariance | `freeze-<mask>-{normal,frozen}.png`, all seven masks | Source alpha=0, excluding frozen hearts, 326,146 | maxDiff **1** (all-unlocked **0**), no pixels outside ±2; `(10,0)` LIGHT_BLUE = `(28,28,28)` both. |
| 4: overlapping non-target effect icon | Same seven pairs | Opaque icon `[814,10..841,41]`, 736 | maxDiff **0**; `(816,10)` LIGHT_BLUE = `(71,71,71)` both. |
| 4: destination-dependent CROSSHAIR | Same seven pairs | `[415,228..439,252]`, 625 | maxDiff **0**; `(415,228)` LIGHT_BLUE = `(76,76,76)` both. |
| 4: entire pre-change all-unlocked frame | `freeze-baseline/freeze-all-unlocked-frozen.png` vs `freeze-all-unlocked-frozen.png` | `[0,0..853,479]`, 409,920 | maxDiff **0**. Pre-change captures used HEAD production rendering code. |
| 5: non-frozen heart-row pre-change invariance | Baseline/current `freeze-<mask>-normal.png`, all seven masks | `[243,396..408,427]`, 5,312 per mask | maxDiff **0**. |
| 5: normal heart control | `freeze-nontarget-hearts-{all,red,light-blue}.png` | `[246,404..371,417]`, 1,056 | RED retains 1,056/1,056 colored pixels; `(248,404)` full/RED `(255,19,19)`, LIGHT_BLUE `(69,69,69)`; LIGHT_BLUE maxSpread **0**. |
| 5: absorption heart control | `freeze-nontarget-hearts-{all,gold,light-blue}.png` | `[246,384..275,397]`, 272 | ORANGE\|YELLOW retains 272/272 colored pixels; `(248,384)` full/gold `(212,175,55)`, LIGHT_BLUE `(174,174,174)`; LIGHT_BLUE maxSpread **0**. Gold follows the unchanged existing HSV classification. |
| DC-10: Altar AFTER_BLUR | `freeze-altar-blur-{light-blue,locked}.png` | `[327,170..527,310]`, 28,341 | maxDiff **0**. BEFORE_BLUR accumulation is flushed at the existing Altar hook. |

The partial-background scenario has an actual client freeze fraction of 0.3 and a hidden night-vision effect to expose the concrete colors. Expected values come from captured references, not an assumed alpha formula. Shader-OFF references (`freeze-shader-off-frozen.png`) also match all-unlocked opaque frost/hearts exactly (30,363 / 1,088 pixels, maxDiff 0).

### Measured frame work (acceptance 6)

| Frame | Boundaries | Segment classifications | Final accumulation blits | Extra GUI / metadata passes | Extra clears | Allocations / resizes (steady frame) |
|---|---:|---:|---:|---:|---:|---:|
| No frost/no screen, three consecutive frames | 0 | 0 | 0 | 0 / 0 | 0 | 0 / 0 |
| Frozen: full; partial (`ticksFrozen=90`); health 4 vs 20 | 2 | 3 | 1 | 1 / 1 | 5 | 0 / 0 |
| Frozen Altar BEFORE_BLUR | 2 | 3 | 1 | 1 / 1 | 5 | 0 / 0 |
| Frozen inventory | 3 | 3 | 1 | 2 / 2 | 6 | 0 / 0 |
| Nonfrozen container | 1 | 1 | 1 | 1 / 1 | 2 | 0 / 0 |
| All-unlocked frozen / boss-dimension frozen | 0 | 0 | 0 | 0 / 0 | 0 | 0 / 0 |
| Metadata disabled, frozen | 0 | 0 | 0 | 0 / 0 | 0 | 0 / 0 |

For this fixture the frozen path **without a container dimmer** adds five GPU render passes relative to the pre-frost path: two classifications, one final accumulation blit, one GUI range pass, one metadata pass. A nonfrozen container adds five (extraction, punch, final accumulation blit, GUI split, metadata prefix); a frozen container adds nine relative to pre-frost rendering. The dimmer shares the existing image; see the separate extraction/hole counters in [dimmer metadata](gui-dimmer-metadata.md). Counts are independent of heart count/freeze percentage. Retained image storage is 1,639,680 bytes at 854×480, and follows a tested resize to 894×500 (1,788,000 bytes). A retained target does not imply work on frost-free frames without a dimmer boundary. Allocation and resize counters are events, so the settled screenshots correctly show zero; only first use / the resize frame allocates or resizes.

`build/freeze-worker-disabled.log` passed with `JAVA_TOOL_OPTIONS=-Dcolorprogress.guiItemMetadata=false`: all added counters and image bytes were zero, and the original 7,192 edge / 192 heart cool-pixel bug reproduced as expected.

## Original frost change files

The following list and historical verification runs describe the frost fix before the subsequent dimmer extension; current dimmer files/results are in [gui-dimmer-metadata.md](gui-dimmer-metadata.md).

- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiFreezePipelines.java` (new)
- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiItemMetadataPass.java`
- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiGrayscalePass.java`
- `src/client/java/net/yukulab/colorprogress/mixin/client/HudFreezeMetadataMixin.java` (new)
- `src/client/java/net/yukulab/colorprogress/mixin/client/GuiRendererItemMetadataMixin.java`
- `src/client/java/net/yukulab/colorprogress/mixin/client/GuiRendererGrayscaleMixin.java`
- `src/client/resources/colorprogress.client.mixins.json`
- `src/gametest/kotlin/net/yukulab/colorprogress/GrayscaleFreezeClientGameTest.kt` (extends the supplied, initially untracked reproduction)
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/FreezeTestLightmapMixin.java` (new, tests only)
- `src/gametest/resources/colorprogress-test.mixins.json`
- `src/gametest/resources/fabric.mod.json` (the supplied freeze entry, exactly once)
- `docs/dev/gui-freeze-metadata.md` (new)
- `docs/dev/gui-item-metadata.md` (link)
- No GLSL, build dependency, configuration schema, unrelated source, commit or push changes.

## Verification results and remaining issue

All client runs used `TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest`, through the repository's private headless compositor. No `COLORPROGRESS_DISPLAY` was set.

| Run | Actual result | Log under `build/` |
|---|---|---|
| Pre-change rendering baseline, test-only `JAVA_TOOL_OPTIONS=-Dcolorprogress.freezeBaseline=true` | Passed the reproduction expectation; saved pre-fix PNGs | `freeze-worker-baseline-final.log` |
| Extended freeze regression alone | Passed | `freeze-worker-focused-final.log` |
| Same regression, `JAVA_TOOL_OPTIONS=-Dcolorprogress.guiItemMetadata=false` | Passed the legacy-path expectation, added work zero | `freeze-worker-disabled.log` |
| Entire 42-entrypoint client suite, fixed code | **Failed at existing `ToriiPortalParticleClientGameTest`** | `freeze-worker-client-all.log` |
| Torii alone, **HEAD rendering code** (five original rendering files/config restored; freeze fixture inactive) | Same failure reproduced | `freeze-worker-torii-head.log` |
| All other 41 client entrypoints, fixed code | **Passed**, including freeze, existing GUI/item override, Altar, world/shader regressions | `freeze-worker-client-without-torii.log` |
| `nix develop -c ./gradlew test build`, final code and all 42 registrations restored | **Passed**; unit **191/191**, server game tests **205/205**, ktlint/build passed | `freeze-worker-build.log`, `freeze-worker-build-final.log` |
| `git diff --check` | Passed | No whitespace errors |

Client entrypoints were reduced only temporarily for diagnosis; the final manifest retains all 42 and one freeze entry. All five rendering files and the full fixture were restored byte-for-byte to the tested fixed code before the final build. Generated `build/freeze-*.png` now contain the successful fixed-code 41-test run, not the disabled-metadata run.

**Acceptance 7 is not fully met:** the full client suite remains blocked by the pre-existing Torii fixture/particle failure. With shaders OFF and all-unlocked, both HEAD and fixed code report no neutral mist in cell 0,0 (961 reference pixels, zero neutral pixels, dimming ratio 1.000), missing red pillars/crossbar and no callback particles. Representative `(392,264)` is `(172,187,216)` before/after the expected portal in both versions. This unrelated test and the torii rendering are intentionally not modified.

The container-gradient limitation is superseded by [the metadata-only dimmer transfer](gui-dimmer-metadata.md). The existing final double-alpha blend remains unchanged. Resource-pack Tile/NineSlice variants were source/type-guard reviewed, not exercised with a replacement pack; unsupported non-Blit states have a once-only warning rather than an unsafe cast.

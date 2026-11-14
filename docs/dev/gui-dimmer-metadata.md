# Container dimmer metadata (Minecraft 26.3)

## Why metadata-only, not a HUD flush?

`Screen.extractTransparentBackground` draws the vanilla `0xC0101010` / `0xD0101010` gradient. Its existing rectangle clear twin erases HUD metadata. Classifying the entire HUD before the gradient is **not** equivalent for nonmetadata pixels: HSV classification is nonlinear and sees a different color before dimming.

Only valid metadata pixels are moved. If `W` is the working GUI, `A` the existing accumulation and `D` the dimmer, the operation is `A' = C(W) over A`, `W' = 0` **at valid metadata pixels only**. After the dimmer, `D over (C(W) over A) = (D over C(W)) over A`. Other working pixels stay where they were and retain classify-after-dimmer behavior.

The transfer covers **all valid metadata pixels preceding the first dimmer**, not just HUD items/hearts. A PopupScreen-shaped path also transfers its background screen's already-rendered slots.

## Constraint map

| Constraint | Implementation |
|---|---|
| SB-1 | Redirect only `Screen.extractTransparentBackground`'s `fillGradient(IIIIII)V`. An `innerFill` invoker reuses vanilla rectangle construction. `GUI_SNIPPET` differs only by pipeline location; coordinates, colors, pose, scissor and bounds are untouched. Metadata-disabled extraction calls vanilla. No extraction-time registration. |
| SB-2 | Recognize pipeline identity at meshing. `GuiBoundaryPlan` accepts one first-dimmer cut per frame and resets its latch/cuts with `resetFrame`. Later gradients retain their ordinary clear twins. Unsupported states get one warning and ordinary metadata rules, without casts. |
| SB-3 | Absolute draw index + `TraverseRange` + operation. Frost inserts full-segment cuts before/after itself; the dimmer inserts a metadata-only cut. Coincident cuts merge, full flush wins, hearts/items add no cuts. `executeBefore` consumes both ranges' prefixes, including BEFORE_BLUR at an AFTER_BLUR-start cut. |
| SB-4/5 | Existing all-unlocked/boss/disabled/missing-target bypass. No image disposal on bypass; retained RGBA8 bytes stay constant. No-frost/no-screen frames add no passes, clears or GPU allocations. Screen work is constant, independent of item/heart count. One existing accumulation image is shared; no additional production image. |
| SB-6 | Accumulation remains premultiplied-over (`ONE`, `ONE_MINUS_SRC_ALPHA`); final main-target composite stays at the existing point and retains the historical SRC_ALPHA/double-alpha behavior. Boundary passes do not attach/clear depth. Ordinary screens never flush GUI to main before blur. |
| SB-7/8 | Altar's effective-mask BEFORE_BLUR and colored AFTER_BLUR paths are unchanged, with no dimmer cut. Existing grayscale/metadata GLSL, anchors, item APIs, ordinals, clear twins, settings and dependencies are unchanged. |
| SB-9 | Clear metadata immediately after extraction/punch. An unregistered texture after the dimmer cannot inherit a pre-dimmer category. The dimmer's own clear twin is also retained. |
| MX-1/2 | Close vanilla render pass → execute metadata prefix → `gui_metadata_extract` into existing accumulation → `gui_metadata_punch` into working GUI → clear metadata. Validity matches `gui_grayscale.fsh:152-154`: `round(meta.r*255)-1` in `[0,16)`, coverage > 0. Classification matches its metadata branch (Rec.709, unchanged alpha). Coverage and alpha are not multiplied again. Punch writes RGBA zero with blending off and discards invalid pixels; it never samples its output image. |
| MX-3/4/6 | Source-alpha HUD ROIs alone are excluded from full-frame legacy comparisons (bounded to 4,096 pixels). Everything else, including vanilla tooltip/hover rendering, stays within ±2. Original-renderer PNGs are authoritative; the same-run legacy switch lives exclusively in the gametest mixin and is reset in `finally`. No production toggle and no increased tolerance. |

## Work accounting

`segmentClassifications` continues to count full-segment classifications, not metadata extractions. `metadataExtractions` and `metadataHolePasses` count the two new fullscreen operations.

| Frame (non-bypass) | Boundaries | Full classifications | Extractions | Hole passes | Final accumulation blits | Extra color clears |
|---|---:|---:|---:|---:|---:|---:|
| No frost, no screen | 0 | 0 | 0 | 0 | 0 | 0 |
| No frost, container | 1 | 1 | 1 | 1 | 1 | 2 |
| Frozen, no screen | 2 | 3 | 0 | 0 | 1 | 5 |
| Frozen, container | 3 | 3 | 1 | 1 | 1 | 6 |

All-unlocked, boss dimension and metadata-disabled bypasses have zero added-work counters. A cold accumulation image has zero bytes; a warm one retains `4 * windowWidth * windowHeight` bytes without clear/allocation/resize events. At 854×480 this is 1,639,680 bytes. Only first actual use or resize allocates/resizes.

## Pixel fixtures and reproducibility

`GrayscaleFreezeClientGameTest` invokes `GuiDimMetadataFixture` in the same sealed room. The fixture adds LIGHT_BLUE/CYAN hotbar and inventory/chest slots, normal/frozen hearts, food, XP, an infinite fire-resistance icon and a pink boss bar. It uses the real `InventoryScreen` and `ContainerScreen<ChestMenu>`. Window: 854×480, GUI scale 2. Server placement/teleport and packet/chunk synchronization follow the existing fixture.

The gametest-only lightmap fix, inventory avatar age/walk-animation pin, infinite effect duration and cleared recipe toasts remove time-dependent differences; they are used for both original and fixed captures. RGB tolerance remains ±2, and all-unlocked **entire frames** require maxDiff 0. Source texture alpha defines the ROIs independently of captured output; the three pale-heart source colors are selected separately.

Masks: all unlocked; blue dyes locked with GRAY open/closed; LIGHT_BLUE only, CYAN only, BLUE only, LIGHT_BLUE|CYAN, each with GRAY open/closed; RED only; PINK only. The five blue-mask families also compare their target pixels directly across GRAY toggles.

Original `205d170` drawing sources were restored temporarily before saving `build/dim-baseline-205d170/dim-*.png`; baseline mode requires the leak to reproduce. `DimMetadataLegacyMixin` later disables only `addDimmer`, preserving all frost/metadata code, and compares legacy captures to those PNGs in the same run. The saved PNGs are generated evidence, not packaged resources.

Additional tests:

- Opaque unregistered `#B02E26` blits after the dimmer overlap at least 32 physical HUD-metadata pixels, with an identical nonmetadata-position control.
- RG8 probe categories: valid LIGHT_BLUE, invalid encoded 0, invalid encoded 17, coverage 0, coverage 128/255, and adjacent unregistered pixels. Inputs include opaque and half-alpha texels.
- Test-only GPU readback PNGs preserve raw RGBA (vanilla screenshots force alpha to 255), testing classified alpha preservation, premultiplied RGB, exact zero punching, invalid-pixel preservation and an all-zero cleared metadata image.
- Popup-shaped extraction exercises BEFORE_BLUR HUD → blur → background slot → next stratum → AFTER_BLUR dimmer, and a dimmer exactly at AFTER_BLUR start. Consumed metadata cannot execute again.
- `GuiBoundaryPlanTest` covers range endpoints, first dimmer only, adjacent/coincident cuts, frost dominance in either registration order, and reset.

Commands (private headless display only):

```sh
TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest
nix develop -c ./gradlew test build
git diff --check
```

The `ColorProgress dim` / `ColorProgress freeze` logs contain physical ROI bounds, sample counts, representative RGB(A), maximum differences and frame counters. Readback PNGs use `build/dim-rgba-*.png`; ordinary captures use `build/dim-*.png`.

## Verified pixel evidence

Focused final run: `build/dim-focused-cold2.log` (passed). All bounds below are physical pixels, inclusive; ROIs are source-alpha shapes within those bounds, not whole rectangles. The authoritative original run is `build/dim-baseline-78.log`; newly added counter/probe checks were omitted when compiling against the original drawing API, without changing fixture geometry/masks. Its **78** saved frames subsequently matched same-run legacy captures exactly (409,920 pixels each, maxDiff **0**).

| Acceptance | PNG(s), relative to `build/` | ROI / samples | Measured result |
|---|---|---|---|
| A/B: frozen hearts under container dimmer | `dim-baseline-205d170/dim-inventory-frozen-blue-locked.png` → `dim-inventory-frozen-blue-locked.png` (also chest) | `[246,404..371,417]`, **1,120** | Original colored 448 → **0**; fixed maxSpread **0**. `(252,406)` `(38,57,59)` → `(54,54,54)`. |
| A/B: pale heart subset | Same pair | `[246,406..371,413]`, **224** | Original colored 160 → **0**; fixed maxSpread **0**. `(256,407)` `(45,61,62)` → `(57,57,57)`. |
| A/B: HUD LIGHT_BLUE dye | Same pair, also nonfrozen inventory/chest | `[250,448..281,473]`, **548** | Original colored 228 → **0**. `(262,450)` `(41,47,54)` → `(46,46,46)`; maxSpread **0**. |
| A/B: HUD CYAN dye | Same pair | `[290,446..321,473]`, **596** | Original colored 124 → **0**. `(304,448)` `(32,50,55)` → `(47,47,47)`; maxSpread **0**. |
| B: screen slots | Inventory/chest `dim-<screen>-<state>-<mask>.png` | Inventory LIGHT_BLUE `[266,248..297,273]`, **548**; CYAN `[302,246..333,273]`, **596** (chest locations logged independently) | Locked maxSpread **0**, preserved reference examples `(98,98,98)` / `(72,72,72)`. Slot restoration maxDiff **0**. |
| B: all masks / no screen / restoration / GRAY | All 78 main captures | **208** locked ROI checks; **130** restoration comparisons; **130** direct GRAY-toggle comparisons | Locked maxSpread **0**. Restoration against the same screen's all-unlocked reference maxDiff **1** (not a blue-dominance shortcut). GRAY invariance maxDiff **0**. |
| C/MX-3: non-target full-frame invariance | Every main fixed/legacy pair, including RED-only and PINK-only | **78** comparisons; 408,776 non-target pixels without frozen hearts, 407,656 with them. Excluded unions **1,144 / 2,264**, under the 4,096 cap | maxDiff **1**, within unchanged ±2. All-unlocked entire frames (409,920 pixels, six scenes) maxDiff **0**. |
| C: colored control visibility | `dim-<screen>-<state>-all.png` | Normal hearts / food / XP / effect icon / pink boss-bar ROIs logged in GUI units, sampled at 2× scale | Minimum colored counts **1,628 / 1,620 / 4,220 / 1,088 / 3,633**. These regions remain included in the non-target comparisons. |
| C/MX-4: actual hover/tooltip | `dim-tooltip-<chest>-<frozen>{,-legacy}.png`, four pairs | Whole frame except the same bounded HUD metadata masks | maxDiff **1**. Cursor-relative tooltip background is `(19,19,19)` in inventory, `(8,8,8)` in chest; visibility is asserted, not inferred from an empty region. |
| D: no stale metadata after dimmer | `dim-probe-OVERLAP-<frozen>-{all,light,red}.png`; `dim-offline-evidence.log` | `[250,442..281,473]`, **1,024** pixels; **548** overlap source HUD metadata, control translated +100 px | Both frost states: LIGHT_BLUE-only `(73,73,73)`, spread **0**; RED-only/all `(176,46,38)` at `(250,442)`, reference maxDiff **0**. Overlap/control maxDiff **0** throughout. |
| E: coverage and invalid metadata | `dim-probe-METADATA-<frozen>-{all,light,red}.png` | Six 24×24 physical cells; valid, category −1, category 16, coverage 0, coverage 128/255, unregistered neighbor | Invalid/neighbor cells match legacy within ±2; coverage 1 and 128/255 agree within ±2 over **576** pixels, including **288** half-alpha-input pixels. |
| E: raw RGBA, no extra coverage multiplication | `dim-rgba-<frozen>-{light,red}-{working-before,meta-before,working-after,accumulation,meta-after}.png` | **576** pixels per case, **288** half-alpha; representative `(330,268)` | Four cases, maxDiff **0**. Source `(88,23,19,128)` → unlocked `(88,23,19,128)` / locked `(37,37,37,128)`. Valid working RGBA becomes **(0,0,0,0)**; invalid/adjacent RGBA stays exact; metadata clears entirely to zero. |
| F: AFTER_BLUR prefix and range-start cut | `dim-probe-POPUP{,_EMPTY}-<frozen>-<mask>.png` | HUD LIGHT_BLUE **548**; background slot ROI separately derived from source alpha | Nonfrozen populated cut **17**, AFTER_BLUR start **16**; empty cut **16 = start**. Frozen populated cut **32**, start **31**. Prefix restoration maxDiff **1**; lock spread **0**. Calling `executeBefore(MAX_VALUE)` after consumption does no work. |
| F: boundary edge cases | `GuiBoundaryPlanTest` | Four unit tests | **4/4 passed**: range start/end, same-index merge/frost priority, adjacent cuts and reset. |
| G: cold and warm bypass | `dim-inventory-normal-all.png`; `freeze-boss-inventory-bypass.png`; metadata-disabled run | All added counters, retained bytes and allocation/resize/clear events asserted | Cold all-unlocked inventory: **0 bytes**, zero work. Warm all-unlocked/boss inventory: **1,639,680 bytes retained unchanged**, zero events. Metadata-disabled process: **0 bytes**, zero work throughout all 78 cases. |

The work counters matched every row of the accounting table above, in both inventory and chest. Settled frames had allocation/resize events **0/0**. Existing frost source-alpha, effect-icon, crosshair, normal/absorption-heart, resize and Altar checks also passed in the focused run. Neither tolerance nor exclusion area was widened to hide differences.

### Changed files

Production:

- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiBoundaryPlan.java`
- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiDimmerPipeline.java`
- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiGrayscalePass.java`
- `src/client/java/net/yukulab/colorprogress/client/postprocess/GuiItemMetadataPass.java`
- `src/client/java/net/yukulab/colorprogress/mixin/client/GuiGraphicsExtractorFillInvoker.java`
- `src/client/java/net/yukulab/colorprogress/mixin/client/GuiRendererGrayscaleMixin.java`
- `src/client/java/net/yukulab/colorprogress/mixin/client/ScreenDimmerMetadataMixin.java`
- `src/client/resources/colorprogress.client.mixins.json`
- `src/client/resources/assets/colorprogress/shaders/post/gui_metadata_extract.fsh`
- `src/client/resources/assets/colorprogress/shaders/post/gui_metadata_punch.fsh`

Tests:

- `src/gametest/java/net/yukulab/colorprogress/GuiMetadataProbeScreen.java`
- `src/gametest/java/net/yukulab/colorprogress/GuiMetadataReadback.java`
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/DimInventoryAnimationMixin.java`
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/DimMetadataLegacyMixin.java`
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/GuiMetadataProbeMixin.java`
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/GuiMetadataReadbackMixin.java`
- `src/gametest/java/net/yukulab/colorprogress/mixin/gametest/GuiProbeDrawIndexMixin.java`
- `src/gametest/kotlin/net/yukulab/colorprogress/GuiDimMetadataFixture.kt`
- `src/gametest/kotlin/net/yukulab/colorprogress/GrayscaleFreezeClientGameTest.kt`
- `src/gametest/resources/colorprogress-test.mixins.json`
- `src/gametest/resources/assets/colorprogress-test/shaders/core/probe_metadata.fsh`
- `src/gametest/resources/assets/colorprogress-test/textures/gui_metadata_probe.png`
- `src/test/kotlin/net/yukulab/colorprogress/client/postprocess/GuiBoundaryPlanTest.kt`

Documentation: this file, `docs/dev/gui-freeze-metadata.md`, `docs/dev/gui-item-metadata.md`.

## Commands, results and remaining failures

All client commands used the repository's private Weston headless/Xwayland script with `TMPDIR=/tmp`, never the desktop display and never `COLORPROGRESS_DISPLAY`. Nix/Java 25 commands ran with reviewed host access for the Nix daemon/GPU.

| Command / run | Actual result | Log under `build/` |
|---|---|---|
| Original drawing API + `JAVA_TOOL_OPTIONS=-Dcolorprogress.dimBaseline=true TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest` | Reproduction passed; 78 authoritative PNGs saved | `dim-baseline-78.log` |
| `TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest`, Freeze entrypoint only | Passed 78 main scenes, D/E/F probes, tooltip/cold-bypass additions and the existing Freeze checks | `dim-focused-cold2.log` |
| `JAVA_TOOL_OPTIONS=-Dcolorprogress.guiItemMetadata=false TMPDIR=/tmp scripts/run-clienttest-headless.sh runClientGameTest`, Freeze only | Passed all 78 legacy/bypass cases, added-work counters/bytes zero | `dim-disabled.log` |
| Same headless command, all 42 client entrypoints | Failed at existing `ToriiPortalParticleClientGameTest`: missing neutral mist, red pillars/crossbar and black particles | `dim-client-all.log` |
| Same headless command, temporarily excluding **only** Torii (41 entrypoints) | **Passed** in 8m43s, including DurabilityBar, GuiItemOverride, GrayscaleGui, GrayscaleFreeze, AltarScreen and the other world/entity/client regressions | `dim-client-without-torii.log` |
| `nix develop -c ./gradlew test` | **195/195** unit tests passed, including new boundary tests **4/4** | `dim-unit.log`, `test-results/test/TEST-*.xml` |
| `nix develop -c ./gradlew test build`, all 42 registrations restored byte-for-byte | **BUILD SUCCESSFUL** in 21s; unit up-to-date after the passing run, ktlint/check/jars passed; server log: `205 GAME TESTS COMPLETE`, `All 205 required tests passed`, **1 optional test failed** | `dim-build.log` |
| `git diff --check` | Passed, no whitespace errors | Command output empty |

The optional server failure is `torii_portal_game_test_legacy_single_portal_and_missing_entry_keep_their_return_destinations`: “Fallback must reach the overworld spawn on tick 0”. The pre-existing `freeze-worker-build-final.log` records the same optional failure. Neither that server test nor the known Torii visual failure is repaired by this client-only change. No required GUI regression remains failing.

The test manifest is restored to all **42** client / **38** server entrypoint registrations; it has no final diff. No production setting/property/dependency was added. `.omo/` was not modified; no commit or push was made. Resource-pack replacement states and arbitrary third-party destination-dependent blends were not runtime-tested; unsupported dimmer states retain the guarded ordinary-clear fallback with a once-only warning. The optional demonstration of the rejected whole-HUD flush was not added.

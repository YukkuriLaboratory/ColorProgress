# Synthetic player-skin HSV regression (2026-09-14)

## Pig skin PINK ownership regression (2026-09-27, GH#21/YKLB-130)

With only RED unlocked, part of a live pig's skin was restored red. The
`2026-09-26-test-play-findings/pig-red-only.png` report shows the temperate pig
texels -(230,121,115) h3.13/s.50, (228,104,106) h359.0/s.54, (198,97,90)
h3.89/s.55 and (137,71,70) h0.9/s.49 -(those are vanilla
`textures/entity/pig/pig_temperate.png` values; the in-game render reproduces
the same RGBs under noon lighting). All of them are nearer to
`MUTED_RED_HSV`/(12,.62) than to any other anchor, so they were RED-owned.

`PIG_PINK_HSV = (4/360,.53,1)` is a PINK-owned anchor in both the shared
shaderpack library and the GUI shader. Distances are
`circularHueDistance^2 + ((saturation - anchorSaturation) * .25)^2`.

| Sample | Winner (unchanged/new) | PIG_PINK distance | MUTED_RED distance |
|---|---|---:|---:|
| pig (230,121,115) | PIG_PINK / PINK (new owner) | .000062 | .003165 |
| pig (228,104,106) | PIG_PINK / PINK (new owner) | .000202 | .001662 |
| pig (198,97,90) | PIG_PINK / PINK (new owner) | .000015 | .000861 |
| pig (137,71,70) | PIG_PINK / PINK (new owner) | .000179 | .002020 |
| pig body (230,145,139) | PIG_PINK / PINK (new owner) | .001128 | .003638 |
| salmon (233,106,87) | MUTED_RED / RED (unchanged) | .000792 | .000095 |
| muted red control (145,73,55) | MUTED_RED / RED (unchanged) | .000311 | .000000 |
| warm red control (72,24,9) | WARM_RED / RED (unchanged) | .006645 | .000002 |
| red anchor control (176,46,37) | RED dye (unchanged) | .004227 | ~.000003 |
| blonde-25 (250,124,47) | BLONDE / YELLOW (unchanged) | .005193 | .006714 |
| orange control (250,118,5) | ORANGE dye (unchanged) | .013500 | .023592 |
| peach reimu (251,190,156) | PEACH / ORANGE (unchanged) | .027503 | .005181 |

`PigSkinColorClientGameTest` spawns a NoAI temperate pig on the white-concrete
client stage, captures shader-off / all-unlocked / locked / RED-only / PINK-only
PNGs (`build/pig-*.png`), picks up to six uniform 9x9 patches per distinct skin
texel color from the all-unlocked baseline (hue 0-8 deg, saturation .35-.65),
and requires >=95% of pixels: gray (channel spread <=8) under locked and
RED-only, restored within 12 of the baseline RGB under PINK-only. The darkest
shadow texels (137,71,70)/(190,80,77) are included because each color carries
its own sampling budget.

### Failing-first evidence (anchors removed)

`/tmp/opencode/pig-red4.log`, `BUILD FAILED in 29s`, 40 samples.

| Assertion | Pixel | Baseline | Actual RED output | Passing pixels |
|---|---|---|---|---|
| pig gray under RED-only | 379,249 | 228,104,106 | 228,104,106 | 12/40 |
| pig restored by PINK | 375,248 | 228,104,106 | 131,131,131 | 0/40 |
| locked gray | 375,248 | 228,104,106 | 131,131,131 | 40/40 |

The RED run additionally confirmed the muted red / warm red / blonde / orange
false-positive suites are untouched; only the pig changed hands.

### GREEN and regression evidence

Visible (non-headless) run `./gradlew runClientGameTest` with JDK 25 via mise:
`/tmp/opencode/pig-full-green.log`, `BUILD SUCCESSFUL in 8m 9s`.
All 30 registered client suites passed, including
`SkinColorClientGameTest` (muted red 1650/1660/1675 and warm red RED-owned;
blonde-25/30/35/45 YELLOW-owned 345/349/350/414), `SkinToneOrangeClientGameTest`
(orange 2722/2722) and every band/mask of the new pig suite
(locked 40/40 gray, RED-only 40/40 gray, PINK-only 40/40 restored to
`228,104,106` at xy=375,248).

`./gradlew build -x runGameTest`: `BUILD SUCCESSFUL in 11s`; ktlint clean.
`./gradlew runGameTest` fails pre-existing on
`colorprogress-test:boss_arena_game_test_floor_walls_and_void`
("floor at 5,7 on tick 0"); identical on clean main
(`/tmp/opencode/gametest-baseline.log`) and therefore not caused by this task.

## Files changed by this task

- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/colorprogress_hsv_classify.glsl`
- `src/client/resources/assets/colorprogress/shaders/post/gui_grayscale.fsh`
- `src/gametest/kotlin/net/yukulab/colorprogress/PigSkinColorClientGameTest.kt` (new)
- `src/gametest/resources/fabric.mod.json`
- `docs/dev/skin-color-classifier.md`

## Peach skin ownership regression (2026-09-17)

`SkinToneOrangeClientGameTest` creates a 64x64 dynamic skin texture and renders
it on a client-side `RemotePlayer`, using the existing suite's camera and noon
lighting. The face has three measured bands; the hat layer is transparent.
The fixture embeds the measured RGBs, so running tests does not require `temp/`.
Samples below were read with Pillow from the actual source PNGs at zero-based
coordinates, not from the approximate values in the bug report.

| PNG / pixel | RGB | H (degrees) | S | V | Brown distance | Orange distance | Peach distance |
|---|---|---:|---:|---:|---:|---:|---:|
| hakuireimu.png (10,12) | 251,190,156 | 21.473684 | .378486 | .984314 | .00369936 | .01617985 | .00003933 |
| hakuireimu.png (10,13) | 255,209,168 | 28.275862 | .341176 | 1 | .00487227 | .01839900 | .00023692 |
| hakuimarisa.png (10,12) | 255,225,193 | 30.967742 | .243137 | 1 | .00905304 | .02575543 | .00134341 |

Distance is `circularHueDistance^2 + ((saturation - anchorSaturation) * .25)^2`,
with hue normalized to [0,1]. `PEACH_HSV = (23/360,.36,1)` is owned by ORANGE
in both the shared shaderpack library and GUI shader. Its low saturation
separates these peach/cream samples from BROWN without changing hue windows,
the dye palette, or ownership of BLONDE and WARM_RED. The new anchor also
participates in ORANGE restoration weight. All three samples fall within the
full hue-match window and saturation-similarity plateau of this anchor.

| Existing control | Winning anchor / dye (unchanged) | Winning distance | Peach distance |
|---|---|---:|---:|
| orange (250,118,5) | ORANGE | .00058472 | .02419353 |
| blonde-25 (250,124,47) | BLONDE / YELLOW | .00030958 | .01276945 |
| blonde-30 (237,144,45) | BLONDE / YELLOW | .00003537 | .01314951 |
| blonde-35 (252,169,53) | BLONDE / YELLOW | .00028211 | .01264566 |
| blonde-45 (252,204,53) | YELLOW | .00011021 | .01545505 |
| muted red (145,73,55) | MUTED_RED / RED | .00000003 | .00518109 |
| warm red (72,24,9) | WARM_RED / RED | .00000219 | .01716251 |

The test captures shader-off, all-unlocked, locked, ORANGE-only and BROWN-only
PNGs (`build/skin-tone-*.png`). Samples come only from uniform interiors of
the all-unlocked baseline, with at least 12 pixels per band. ORANGE requires
channel spread >30 and maximum baseline RGB error <=12; locked/BROWN require
spread <=8. Each band/mask requires >=95% passing pixels and logs actual RGBs.

### Failing-first evidence

Before editing either shader, the focused run failed with
`Skin tone ORANGE ownership failures` and `BUILD FAILED in 49s`
(`/tmp/opencode/skin-tone-red-confirmed.log`). All locked samples passed.

| Band | Pixels | ORANGE-only (incorrect gray) | BROWN-only (incorrect color) |
|---|---:|---|---|
| reimu-10-12 | 1104 | 201,201,201 | 251,190,156 |
| reimu-10-13 | 345 | 216,216,216 | 255,209,168 |
| marisa-10-12 | 280 | 229,229,229 | 255,225,193 |

The earlier harness attempt compared shader-off and shader-on lighting and
failed before ownership assertions; it is not RED evidence. A later GREEN
attempt overlapped another client test using the same run directory and
failed its locked-state assertions; it is not accepted as GREEN evidence.

Fabric's current runner filters by `fabric.client.gametest.modid`, not class.
Focused iterations used a temporary Gradle init script to restrict only the
generated `processGametestResources` metadata to the new suite. Source
entrypoints retain the complete suite; full regression must run without that
script and regenerate resources.

`processResources` bundles `docs/dev/b1/shaderpack/ColorProgress-B1` into
`assets/colorprogress/shaderpack`. There is no second hand-maintained pack
under `src/main/resources`; `ShaderpackDeployer` copies the bundled resource
to the runtime shaderpacks directory on startup.

## Injection spike

The fixture uses a client-side `RemotePlayer` subclass overriding only `getSkin()`
and freezing `tick()`. This is the normal player entity/model rendering path,
not a GUI texture blit or a classified block/item. No held items or equipment
are supplied, so the entity pass has no classified item ID and `final.fsh`
performs HSV fallback. No production Kotlin or mixins were changed.
This avoids replacing every vanilla default skin or depending on downloaded
profile textures. Noon and stopped world time preserve the source RGBs.
The first harness attempt used changing lighting; its missing-sample failure
is explicitly NOT counted as TDD RED evidence.

## Synthetic resource

`assets/colorprogress-test/textures/entity/synthetic_skin.png` is a new 64x64
RGBA texture generated independently of `temp/`. The front head has four
blonde bands, the torso has three red bands, and one arm is saturated orange.
Other surfaces are neutral gray; outer-layer UV regions are transparent.

| Band | Source RGB | Actual hue / saturation |
|---|---|---|
| red anchor | 176,46,37 | 3.88 / .790 |
| muted red | 145,73,55 | 12.00 / .621 |
| dark red | 72,24,9 | 14.29 / .875 |
| blonde-25 | 250,124,47 | 22.76 / .812 |
| blonde-30 | 237,144,45 | 30.94 / .810 |
| blonde-35 | 252,169,53 | 34.97 / .790 |
| blonde-45 | 252,204,53 | 45.53 / .790 |
| orange control | 250,118,5 | 27.67 / .980 |

The first blonde name retains the requested cluster label; its supplied RGB
actually has hue 22.76 degrees, not 25. Samples are chosen from the all-unlocked
baseline, never from the expected result. At least 12 pixels per band are
required. Restoration requires maximum RGB error <=12; non-owners require
channel spread <=8; each assertion requires >=95% success.

## Classifier change

Retain the existing hue-plus-saturation distance and soft hue windows.
Add RED anchors `(12/360,.62,1)` and `(14/360,.88,1)`, and a YELLOW anchor
`(29/360,.80,1)`, using the existing `considerAnchor` mechanism. The same
anchors participate in restoration weight once that dye owns the pixel.
The GUI classifier has exactly the same additions.

Removing saturation globally was rejected because it is deliberately used
for existing Lime/Green and Pink/Magenta separation. Hue-only widening also
cannot distinguish overlapping blonde and genuinely orange hues. Additional
anchors preserve that saturation distinction without changing other hue
windows, water handling, flags, or any gbuffer pass.

This is a color-space heuristic, not semantic recognition of hair: identical
RGB values on another entity necessarily receive the same ownership. The
control demonstrates separation at saturation .98, not every possible orange.

## RED evidence (before shader edits)

Run: `scripts/run-clienttest-headless.sh runClientGameTest --offline
-Pkotlin.incremental=false -Pkotlin.compiler.execution.strategy=in-process`.
Log: `/tmp/opencode/skin-red-final.log`, `BUILD FAILED in 47s`.
Exception: `java.lang.IllegalStateException: Skin HSV ownership failures:`.
Screenshots were captured as `build/skin-{baseline,locked,red,orange,yellow}.png`.

| Assertion | Pixel | Baseline | Actual RED output | Passing pixels |
|---|---|---|---|---|
| muted red restored by RED | 508,321 | 145,73,55 | 87,87,87 | 0/2908 |
| dark red restored by RED | 515,362 | 72,24,9 | 33,33,33 | 0/2886 |
| dark red gray under ORANGE | 515,362 | 72,24,9 | 72,24,9 | 0/2886 |
| blonde-25 restored by YELLOW | 518,185 | 250,124,47 | 145,145,145 | 0/1377 |
| blonde-30 restored by YELLOW | 478,207 | 237,144,45 | 157,157,157 | 0/1458 |
| blonde-35 restored by YELLOW | 518,228 | 252,169,53 | 178,178,178 | 0/1393 |

The true-red anchor restored correctly; all locked bands were gray. This
isolates ownership failures rather than a disabled shader or missing fixture.
The RED run additionally showed an arm-edge sampling issue under ORANGE
(4286/4531). After the first shader run reproduced that pre-existing harness
issue, uniform-color sample erosion was increased from 2 to 8 pixels, without
relaxing any RGB tolerance or any existing-suite assertion. Counts below
therefore differ. The classifier defects above were zero-success entire bands,
not edge artifacts.

## GREEN and regression evidence

Full client run: `/tmp/opencode/skin-full.log`, `BUILD SUCCESSFUL in 5m 58s`.
All seven registered client suites ran, including the unchanged world shader,
GUI, face shading, ID-classification, altar screen and GUI item override suites.
All 32 new band/mask assertions passed with 100% sampled pixels.

| Band / owner | Pixel | GREEN output | Passing pixels |
|---|---|---|---|
| red anchor / RED | 516,280 | 176,46,37 | 1673/1673 |
| muted red / RED | 510,321 | 145,73,55 | 1660/1660 |
| dark red / RED | 515,362 | 72,24,9 | 1650/1650 |
| blonde-25 / YELLOW | 518,185 | 250,124,47 | 345/345 |
| blonde-30 / YELLOW | 484,207 | 237,144,45 | 414/414 |
| blonde-35 / YELLOW | 518,228 | 252,169,53 | 349/349 |
| blonde-45 / YELLOW | 518,249 | 252,204,53 | 350/350 |
| orange control / ORANGE | 452,320 | 250,118,5 | 2742/2742 |

Under ORANGE the dark-red sample is now `(33,33,33)` (1650/1650).
Under YELLOW the orange control stays `(138,138,138)` (2742/2742).
Current `build/skin-*.png` files are the GREEN captures; the previous RED
captures were overwritten, but their measured RGBs and failure text are retained
in the RED log and this report.

Deployment was verified through the runtime `ShaderpackDeployer` log and
source logic: `processResources` bundles the source pack, startup replaces the
runtime pack with the bundled pack, and Iris reports selecting ColorProgress-B1.
The observed RED-to-GREEN change verifies that the new shader was used.
`runGameTest` subsequently deletes the shared test run directory, so deployed
copies are not persistent evidence after that task.

`nix develop -c ./gradlew test runGameTest ktlintCheck --offline
-Pkotlin.incremental=false -Pkotlin.compiler.execution.strategy=in-process`:
BUILD SUCCESSFUL in 14s; unit tests 69/69, server game tests 20/20; ktlint clean.
The corresponding `./gradlew build` also completed successfully in 7s
(`/tmp/opencode/skin-build.log`).
Kotlin LSP is unavailable (installation previously declined); compilation and
ktlint supply static verification instead. The initial online attempt hit
asset-download failure and incremental cache errors; offline, nonincremental
in-process compilation avoided them without killing other Gradle processes.

## Files changed by this task

- `src/gametest/kotlin/net/yukulab/colorprogress/SkinColorClientGameTest.kt`
- `src/gametest/resources/fabric.mod.json`
- `src/gametest/resources/assets/colorprogress-test/textures/entity/synthetic_skin.png`
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/final.fsh`
- `src/client/resources/assets/colorprogress/shaders/post/gui_grayscale.fsh`
- `docs/dev/skin-color-classifier.md`

No commit was made. `temp/`, datagen/lang, gameplay, water and gbuffer passes
were not modified by this task.

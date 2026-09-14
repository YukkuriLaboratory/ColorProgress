# Synthetic player-skin HSV regression (2026-09-14)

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

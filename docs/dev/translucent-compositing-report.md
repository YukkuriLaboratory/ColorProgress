# Translucent compositing: RED to GREEN

2026-09-14, Minecraft 26.2, Iris 1.11.2, Sodium 0.9.1, Mesa llvmpipe.

## Architecture and alternatives

Classify each contributing fragment before alpha blending. Existing block/item IDs retain priority; only the fallback moves from final into the three shared gbuffer fragment implementations. Final presents colortex0 unchanged. The extracted HSV constants, anchors (including MUTED_RED/WARM_RED/BLONDE), nearest-anchor selection and weight boosts are unchanged; GUI's mirrored classifier needs no behavioral update.

Cheaper alternatives were considered first: preserving colortex1 flags cannot distinguish an unprocessed sky background from a processed translucent foreground. Running HSV only on water/glass likewise leaves the sky unprocessed. A third flag cannot reconstruct the original RGB after blending and would add encoding/blending complexity. A deferred pre-translucent fullscreen classification plus translucent-only processing could preserve opaque-pass behavior, but adds a pass and state contract. The chosen implementation edits only the shared fragments and eliminates post-blend classification for every layer without more buffers. Existing colortex1 RG flags remain allocated, but no longer control final color.

## Test and evidence

`TranslucentColorClientGameTest` is registered before the seven existing suites. Six scenes each capture shader-off, all-locked and single-color-unlocked PNGs. Each checks 289 samples in the central 65x65 area, requiring at least 100 samples and 90% passing pixels. Locked channel spread must be <=2; restored channel dominance >=20 (>=10 for opaque water's attenuated red wool). Representative coordinate is (443,256), image size 854x480.

The final RED run used the original post-compositing behavior (classifier extraction only), before reapplying the fix. Log: `/tmp/opencode/translucent-red-final.log`. Assertion: `Translucent hue must survive only its unlock before blending`.

| Scene | RED locked RGB | RED unlocked RGB | RED gray/restored | GREEN locked RGB | GREEN unlocked RGB | GREEN gray/restored |
| --- | --- | --- | --- | --- | --- | --- |
| red wool/water, RED | 39/39/39 | 53/35/36 | 289/289 | 39/39/39 | 53/35/36 | 289/289 |
| blue wool/water, BLUE | 39/39/39 | 23/38/100 | 289/289 | 39/39/39 | 23/38/100 | 289/289 |
| white wool/red glass, RED | 74/74/74 | 103/67/71 | 289/289 | 74/74/74 | 103/67/71 | 289/289 |
| locked blue wool/red glass, RED | 39/39/39 | 68/32/36 | 289/289 | 39/39/39 | 68/32/36 | 289/289 |
| sky/water, BLUE | 49/52/59 | 30/52/114 | **0/289** | 52/52/52 | 31/52/111 | **289/289** |
| sky/red glass, RED | 66/82/111 | 95/75/108 | **0/0** | 80/80/80 | 109/73/77 | **289/289** |

The water scene uses BLUE because the generated runtime properties assign water to BLUE and the measured sky hue is blue. The stronger discriminating case is all-locked: no phantom sky color may survive water. Red glass must tint an already-desaturated sky, not preserve its blue hue. White and locked blue wool confirm that glass tint is visible without restoring the object's blue family.

Important correction to the initial hypothesis: classified red wool already retains attenuated red through ID-classified water. An initial >=20 red threshold incorrectly failed due to normal opacity (and evolving water fixture), not the targeted classification defect. This is NOT claimed as RED-to-GREEN evidence. The final red assertion is regression coverage; the two sky cases provide genuine RED-to-GREEN proof. The blue-water case unlocks both water and wool, not an independently locked medium.

PNG files: `build/translucent-{red-water,blue-water,white-glass,blue-glass,sky-water,sky-glass}-{baseline,locked,unlocked}.png`. Subsequent runs overwrite these; retained GREEN images and the RGB table record the result. Earlier RED RGB values are preserved in the log above (RED PNGs were overwritten during iteration).

## Verification

- Full `scripts/run-clienttest-headless.sh runClientGameTest`: **BUILD SUCCESSFUL in 7m 47s**, log `/tmp/opencode/translucent-green.log`. New suite plus SkinColor, AltarScreen, GrayscaleShader, GrayscaleGui, FaceShading, ColorIdClassification and GuiItemOverride completed without changing existing assertions.
- `nix develop -c ./gradlew test runGameTest build`: **BUILD SUCCESSFUL in 8s**, final log `/tmp/opencode/translucent-build-verified.log`; server **20/20**, unit **69/69** across 18 XML suites, no failures/errors. Initial build detected only wrapping/indentation in the new test; formatting corrected and build rerun.
- Recursive diff of source and deployed shaderpack (excluding generated unlock mask and ID properties) returned no differences after GREEN. Runtime log confirms ShaderpackDeployer deployed the bundle.
- Kotlin LSP is unavailable (installation previously declined); Kotlin compilation and ktlint passed in the build.
- Non-fatal headless environment warnings: unavailable OpenAL/Vulkan loader and offline profile authentication. OpenGL llvmpipe rendering succeeded.

## Files changed by this task

- `src/gametest/kotlin/net/yukulab/colorprogress/TranslucentColorClientGameTest.kt`
- `src/gametest/resources/fabric.mod.json`
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/final.fsh`
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/colorprogress_hsv_classify.glsl` (new extraction)
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/colorprogress_classify.glsl`
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/gbuffers_basic.fsh`
- `docs/dev/b1/shaderpack/ColorProgress-B1/shaders/lib/gbuffers_textured.fsh`
- `docs/dev/b1/shaderpack/README.md`
- `docs/dev/b1-grayscale-research.md`
- This report.

No commits, gameplay Kotlin changes, lang/datagen edits or temp/ changes were made by this task.

# B1 experiment: grayscale world and mob color restoration

Research date: 2026-09-05. Target: Fabric, Minecraft 26.2.

> **World geometry now has automated software-renderer coverage.** The earlier conclusion that Sodium could not render chunks on llvmpipe was superseded on 2026-09-06: the client game-test harness was not synchronizing a server-authoritative player move and batched block updates correctly. Section 6 keeps the original negative result as history, records the fix, and separates the always-on vanilla render sanity check from real-GPU shader-effect verification.

## Executive verdict

Iris is available for Minecraft 26.2. The recommended B1 route is an Iris shader pack with a `final` fullscreen pass plus a generated GLSL include containing the 16-bit unlock mask. `GrayscaleHook` updates that include and, when Iris is present, reflectively calls the public Iris configuration API to re-apply the current enabled state. This avoids a compile/runtime dependency on Iris and preserves a no-op path when Iris or the prototype pack is absent.

The final pass is sufficient for the baseline requirement that the world and mobs lose color together. It is not sufficient for semantic classification or body-part restoration: it sees final pixels, not ColorProgress tags, entity types, UV regions, or model-part names. Per-part mobs require authored mask textures and a geometry-pass shader/resource pipeline, or renderer-specific Fabric code. That should be treated as a separate high-effort content project after the global effect is visually accepted.

## 1. Iris status for Minecraft 26.2

### Compatible release

The Modrinth API lists official Fabric releases for 26.2:

- **Iris 1.11.2+26.2-fabric**, published 2026-07-08. Its changelog says it updates to Sodium 0.9.1.
- Iris 1.11.1 and 1.11.0 also list 26.2; 1.11.0 is the first release whose changelog says “Adds support for Minecraft 26.2” and notes that Vulkan is unsupported.

Therefore the experiment does not need a vanilla core-shader fallback. The prototype targets Iris 1.11.2 and OpenGL. There were real 26.2 launch/render regressions around early 1.11.x/Sodium combinations (for example Iris issue #3176 and subsequent 26.2 fixes), so a real-machine test must use the exact Sodium version required by the selected Iris release rather than mixing arbitrary betas.

### Shader-pack format

Iris describes itself as compatible with existing OptiFine shader packs. Current Iris documentation defines named pipeline programs under a top-level `shaders/` directory. The relevant program is `final`:

- files: `shaders/final.vsh` and `shaders/final.fsh`;
- required stages: vertex and fragment;
- exactly one unsuffixed `final` program;
- it renders one fullscreen quad at the Minecraft window resolution;
- it writes to the backbuffer/screen output.

The prototype uses `#version 330 compatibility`, matching Iris's current first-shader guide and Base-330 recommendation. It uses the documented absolute include syntax `#include "/lib/colorprogress_unlocked.glsl"`.

There is no `pack_format` integer or shader-pack manifest version analogous to a resource pack. “Format” here means the OptiFine-compatible named-program layout implemented by Iris, with Iris-specific extensions where used. This prototype needs only the common program/include features and GLSL 3.30 compatibility profile.

## 2. Dynamic unlock-state mechanism

### Can ColorProgress push a custom uniform through the public Iris API?

**Verdict: not practically through public API v0.**

Inspection of Iris's 26.2 branch shows public API v0 revision 3. `IrisApi` exposes shader-in-use checks, the shader screen, configuration, text rendering, sun-path rotation, and render-pipeline assignment. It exposes no custom-uniform registration or arbitrary uniform setter. `IrisApiConfig` only exposes:

- `areShadersEnabled()`;
- `setShadersEnabledAndApply(boolean)`.

Iris's documented “custom uniforms” are expressions declared by the **shader pack** in `shaders.properties`. They can use Iris-provided uniforms, literals, variables, and supported expression functions. They do not provide a public bridge for an unrelated Fabric mod's `ClientUnlockState.unlockedMask`.

Internal Iris classes do have richer uniform machinery, but binding ColorProgress to those internals would be version-fragile and would violate the requirement not to add Iris as a dependency. A mixin or compatibility module could eventually add a true per-frame uniform, but that is no longer a small B1 prototype.

### Chosen fallback: generated include + Iris reload

The implemented fallback writes this file inside an **unpacked** shader-pack directory:

`shaderpacks/ColorProgress-B1/shaders/lib/colorprogress_unlocked.glsl`

Its complete state is one preprocessor definition:

```glsl
#define UNLOCKED_MASK 16384
```

The hook masks the incoming integer with `0xFFFF`, writes only when content changed, and uses an atomic replace where supported. Shader code tests each DyeColor ID with `(UNLOCKED_MASK & (1 << dyeId)) != 0`.

After writing, the hook reflectively invokes the public methods:

```java
IrisApi.getInstance().getConfig().setShadersEnabledAndApply(
    IrisApi.getInstance().getConfig().areShadersEnabled()
);
```

In Iris 1.11.2's 26.2 source, `IrisApiV0ConfigImpl#setShadersEnabledAndApply` saves the unchanged enabled value and calls internal `Iris.reload()`. `Iris.reload()` reinitializes config, destroys allocated shader resources, reloads the selected shader pack, and immediately recreates the pipeline when a level exists. This is an exact current API path, although using an “apply” call with an unchanged value as a reload operation is an API compatibility workaround rather than a purpose-built contract.

Iris also implements a reload key bound to **R**, but its 26.2 source consumes it only while Iris debug options are enabled. There is no `/iris reload` command in the inspected 26.2 tree. For manual testing, enable debug options and press R, or re-apply the pack in Iris's shader screen.

### Why this route

- No Gradle dependency or direct Iris class reference.
- Clean no-op when mod ID `iris` is absent.
- Clean no-op when the exact unpacked prototype path is absent.
- State changes are rare, so a full shader reload is acceptable for an experiment despite compilation delay/stutter.
- The generated file is easy to inspect and manually override.

It is not production-perfect. A future Iris-supported custom-uniform extension would be better because it would avoid disk writes and recompilation. Until such a public API exists, the generated include is less invasive than depending on Iris internals.

## 3. Shader approach

### Algorithm

The prototype's `final.fsh` samples `colortex0`, converts the final RGB pixel to HSV, and compares its hue with the 16 vanilla `DyeColor#getTextureDiffuseColor` constants in ID order. For every unlocked chromatic target it computes:

1. circular hue distance (so red wraps correctly across hue 0/1);
2. a soft hue match: full at distance <= 0.035, zero at >= 0.070;
3. a broad saturation-similarity weight to reduce obviously unrelated pixels;
4. a chroma/value guard so unstable hue from near-gray or nearly black pixels is ignored.

The output interpolates between Rec.709 luminance grayscale and the original pixel. The soft transition avoids hard posterized borders at hue thresholds.

### Important edge cases

- **Red wrap:** handled by `min(abs(a-b), 1-abs(a-b))`.
- **Brown versus orange/wood/dirt:** fundamentally ambiguous in a final image. Brown is dark orange in HSV. Unlocking either band will restore many wooden, dirt, skin, fire-lit, and orange/brown pixels that do not semantically belong to that DyeColor. Tight thresholds reduce but cannot solve this.
- **White, light gray, gray, black:** achromatic pixels have no meaningful hue. Their source RGB is already close to its grayscale result, so there is little or no visible transition to restore. The prototype deliberately excludes low-saturation target hues from hue matching. A semantic implementation would need material/tag IDs before the final pass.
- **Near-gray vanilla textures:** hue becomes numerically unstable as saturation approaches zero. `MIN_SATURATION` and a smooth chroma weight keep such pixels grayscale, even if they happen to calculate near an unlocked hue.
- **Lighting/fog/biome tint:** matching occurs after these effects. Colored light may make a neutral material pass a hue test; fog may suppress a real material hue. This is a pixel effect, not authoritative color classification.
- **Lily pads:** their fixed block tint `0x208030` is much bluer than vanilla GREEN dye. In the client game test, shaders-off lit pixels such as `(15, 54, 27)` had hue about 138.5 degrees, while GREEN dye's classifier anchor is about 77.7 degrees; the previous 25.2-degree no-match radius therefore left lily pads in an unclassified band. GREEN now has a second hue anchor at the vanilla lily-pad tint, using the same narrow soft thresholds. Sampled water remained blue-dominant and far outside this added band.
- **Transparency/emissive/glint/particles:** if present in `colortex0` before `final`, they are processed. Content rendered after the world pipeline (notably some GUI paths) is outside the guarantee.
- **All colors unlocked:** the prototype has an explicit `UNLOCKED_MASK == 65535` bypass, so the sampled scene is returned unchanged. Before all 16 bits are set, pixels between target hue bands or excluded for saturation/value can remain partly desaturated.
- **Altar is always colored:** Iris 1.11.2 loads `shaders/block.properties` and maps `block.10001=colorprogress:altar` into the OptiFine-compatible terrain material attribute `mc_Entity`. The opaque altar renders through the terrain/terrain-solid path. Those two vertex programs compare `mc_Entity.x` with `10001`, and their fragment programs use `/* DRAWBUFFERS:01 */` to write the marker into `colortex1`. `final.fsh` samples that marker and returns the original scene pixel before hue classification. Other terrain writes zero, so the rest of the world still desaturates normally. The marker was kept out of shared gbuffers includes to avoid exempting entities, hands, block entities, or particles. `gbuffers_damagedblock` remains unmarked by design.

### Performance

The pass is full-screen and therefore O(window pixels). The prototype performs one texture sample, RGB-to-HSV conversion, and a fixed 16-iteration loop with branches and HSV conversion for constants. Drivers may fold constant target conversion, but this has not been profiled. At 1920x1080 it is likely modest relative to a complex shader pack; at 4K or on integrated GPUs the 16 comparisons are material. Production optimization options are precomputed target HSV constants, bit-group early exits, and an all-unlocked bypass. **Performance is UNVERIFIED.**

### Do mobs become grayscale?

**Yes, verified in the headless Iris client game test.** The test places a stationary red sheep in front of a white concrete panel. With all colors locked the sheep is dark gray; after unlocking red, the same silhouette becomes red. A sheep-only central image region found 2,951 grayscale-to-red samples in the first full-program-set run. Iris documents `final` as the end-of-pipeline backbuffer pass, so entity pixels composed into `colortex0` are treated like terrain pixels. This satisfies “mobs have no color” globally. It does not satisfy semantic or body-part restoration.

## 4. Mob per-part restoration feasibility

The original issue asks for examples such as zombie green skin, blue shirt, and brown trousers returning independently.

### (i) Pure shader pack

**Entity type: possible in geometry passes. Body part: not generally available.**

Iris supports `shaders/entity.properties`, mapping entity identifiers to 16-bit IDs exposed as the `entityId` uniform in gbuffers and shadow shaders. Thus a `gbuffers_entities` program can distinguish a zombie from a skeleton. A `final` pass cannot: it has only screen buffers/uniforms and no direct geometry attributes.

Neither the reviewed Iris interface nor vanilla's submitted entity draw provides a generic semantic `head/torso/leg` ID. Minecraft 26.2's `LivingEntityRenderer` submits one base `EntityModel`, then separately submits optional renderer layers (armor, eyes, held items, etc.). Model vertices carry positions/UVs, not stable semantic body-part labels available to an arbitrary shader pack.

A pure shader solution is possible only with **authored knowledge**: per-entity texture/UV masks, exact texture atlases, or extra mask data written into a gbuffer while `entityId` is known. This is fragile across resource packs, model changes, emissive/overlay layers, baby variants, armor, and modded mobs. Estimate for a narrow vanilla proof (zombie only): 2–5 developer days plus art/testing. Estimate for robust vanilla mobs: several weeks of mask authoring and compatibility QA. Modded mobs are open-ended.

### (ii) Resource-pack texture swap and resource reload

The mod can generate/select grayscale and progressively recolored entity textures, then call Minecraft 26.2's public `Minecraft.reloadResourcePacks()`, which reloads the resource repository and resource manager. This provides exact texel/part control if every texture variant or mask is authored.

Costs and risks:

- up to many combinations per entity if variants are pre-rendered (16 independent colors is combinatorial);
- dynamic generation avoids combinations but requires robust image processing, mask assets, pack injection, and cache lifecycle;
- a full resource reload is much heavier and more disruptive than a shader reload;
- conflicts with user resource packs and model/texture replacements;
- multiplayer clients each need generated local assets.

Estimate: zombie-only prototype 3–7 days; a maintainable vanilla set 3–8 weeks including masks and resource-pack compatibility. Recommendation: not the first implementation, but viable for a curated mob list where exact art direction matters.

### (iii) Fabric rendering tint/layer approaches

Vanilla's renderer offers useful seams but no universal “desaturate this textured model part” switch. `LivingEntityRenderer#getModelTint` applies one ARGB tint to the base model, and renderer `RenderLayer`s can submit additional geometry such as armor or eyes. Fabric events/mixins can register or wrap renderers, copy model parts, or replace textures/render types.

Tint alone cannot convert arbitrary RGB textures to luminance; multiplicative tint can darken/color but cannot accurately grayscale. A custom render pipeline/shader could grayscale selected draws, while custom layers could redraw selected model parts, but the implementation becomes renderer/model-specific. It also risks double rendering, depth/outline/glowing interactions, armor and feature-layer ordering, and Sodium/Iris pipeline compatibility.

Estimate: one known humanoid family 1–2 weeks; broad vanilla coverage 1–2 months or more, with continuing maintenance. This is the most code-heavy option but can carry explicit model-part identity when exact per-part behavior is mandatory.

### Recommendation

1. Ship/test the global final-pass prototype first. It already makes mobs colorless with the world and restores approximate unlocked hues everywhere.
2. If false positives are unacceptable, move semantic world/entity classification into gbuffers using `block.properties`, `item.properties`, and `entity.properties`, writing a color-category buffer before `final`. This still does not solve body parts but improves whole-object correctness.
3. Treat per-part mobs as a curated asset feature. Use entity-specific mask textures sampled in `gbuffers_entities`, keyed by `entityId`, and support a deliberately small list (zombie first). Fall back to whole-mob/final-pass behavior for unsupported entities and resource-pack replacements.

## 5. Prototype contents and validation status

Location: `docs/dev/b1/shaderpack/ColorProgress-B1/`.

Files:

- `shaders/final.vsh`: documented compatibility-profile fullscreen vertex stage;
- `shaders/final.fsh`: HSV hue-selective desaturation;
- `shaders/block.properties`: maps `colorprogress:altar` to terrain material ID `10001`;
- 24 explicit gbuffers programs using three shared minimal stages (untextured, textured, and textured plus lightmap): `basic`, `textured`, `textured_lit`, `skybasic`, `skytextured`, `clouds`, `terrain`, `terrain_solid`, `terrain_cutout`, `damagedblock`, `block`, `block_translucent`, `beaconbeam`, `entities`, `entities_translucent`, `armor_glint`, `spidereyes`, `hand`, `hand_water`, `weather`, `water`, `particles`, `particles_translucent`, and `lightning`;
- `shaders/lib/colorprogress_unlocked.glsl`: generated mask include, initially zero;
- `shaders/shaders.properties`: selects Iris's mixed opaque/translucent particle ordering;
- `LICENSE`: CC0 declaration for prototype code;
- parent `README.md`: install and real-machine smoke-test instructions.

Validation performed in this environment:

- `glslangValidator` 16.4.0 accepted both stages after expanding the Iris-style include into the fragment source.
- A structural script confirmed the required pack paths, version directive, include, initial mask, and all-unlocked bypass.
- `nix develop -c ./gradlew ktlintFormat build` ran formatting and all ktlint checks, then failed in pre-existing/out-of-scope `src/main/kotlin/net/yukulab/colorprogress/command/AltarCommands.kt:24` because `hasPermission` is unresolved. The B1 hook did not produce a compiler diagnostic before that main-source failure, but a full green build cannot honestly be claimed.
- Kotlin LSP diagnostics were unavailable because `kotlin-ls` is not installed.

The automated suite verifies terrain, one opaque entity, lily pads, and the altar exemption under Iris on llvmpipe. The altar scene compares a shaders-off reference with mask `0`, requires saturated gem pixels in the altar screen region to remain colored, and independently requires neighboring red wool to become grayscale. FPS, GUI ordering, held items, clouds, weather, water/translucent geometry, particles, block entities, beacon beams, glints, emissive eyes, and lightning have explicit current Iris programs and compile in the complete pipeline, but their individual visual appearance is not separately asserted. Real-GPU performance and driver coverage remain **UNVERIFIED**.

## 6. Client game-test rendering investigation

### 2026-09-05 negative result (superseded 2026-09-06)

> **Superseded:** the observations below were real, but the diagnosis that llvmpipe/Sodium was the root cause was wrong. A visible, windowed run on a real GPU reproduced the same missing geometry, and correcting the test harness made the same world render under Xvfb/llvmpipe.

The automated Iris test could not produce trustworthy terrain pixels in this headless environment. Minecraft 26.2, Iris 1.11.2, and the compatible Sodium 0.9.1 runtime boot successfully on Xvfb using Mesa llvmpipe. Iris loads `ColorProgress-B1`, compiles and activates its pipeline, and `GrayscaleHook` updates `shaders/include/colorprogress_state.glsl` from mask `0` to `16384`. Reflective Iris reloads also complete. The final shader demonstrably affects rendered content: the sky changed from approximately `(112, 140, 212)` to `(115, 115, 115)` while locked, and a hand-written `UNLOCKED_MASK=65535` restored the colored sky.

However, **no block/chunk geometry renders at all** in the client game-test world. Screenshots contain only the sky and lower background hemisphere. Looking straight down produces a uniform untextured surface with no block edges. The server and client levels both contain the expected red wool, green wool, and white concrete at the camera location, and the main camera is at approximately `(0.5, 66.62, -3.5)`. Waiting 100 ticks, forcing chunk waits, moving away and back to reload chunks, and placing blocks server-side instead of client-side did not change the result. Disabling Iris shaders also did not change it: the locked, red-unlocked, and no-shader captures were byte-identical (`md5 603f1bb1`). This rules out the ColorProgress shader as the cause.

### Graphics and renderer evidence

- Renderer: `llvmpipe (LLVM 21.1.8, 256 bits)` on Mesa 26.2.2.
- Native run reported OpenGL 4.3; forcing `MESA_GL_VERSION_OVERRIDE=4.6` and `MESA_GLSL_VERSION_OVERRIDE=460` produced OpenGL 4.6 with the expected multidraw/buffer extensions, but chunks still did not render.
- `LIBGL_ALWAYS_SOFTWARE=1`, `MESA_DEBUG=1`, and `LIBGL_DEBUG=verbose` produced no OpenGL error associated with the missing chunk draw.
- Sodium reported no graphics adapter available through its probe and applied `NO_ERROR_CONTEXT_UNSUPPORTED`; `/dev/dri` is absent in the agent environment, so the host AMD GPU cannot be selected with `DRI_PRIME` or opened through a render node.
- The `Illegal option value 0 for Anisotropic Filtering` message remains after Sodium regenerates defaults and is not correlated with the missing geometry. Removing stale run data and regenerating configuration did not restore chunks.
- Current Sodium 0.9.x for Minecraft 26.2 no longer exposes the old selectable “multidraw versus oneshot” chunk-renderer setting. Terrain rendering was moved onto Mojang Blaze3D in Sodium 0.9.0, and the compatible 0.9.1 jar has one OpenGL `GLDrawContext` path rather than a configurable oneshot fallback.
- The only published Sodium 0.9.2 build for Minecraft 26.2 at the time of testing is `0.9.2-beta.1`. It declares a hard incompatibility with Iris 1.11.2 and Fabric Loader rejects the pair before Minecraft starts. Iris 1.11.2 explicitly targets Sodium 0.9.1, so upgrading only Sodium is not a valid workaround.

At the time, the evidence was interpreted as a Sodium 0.9.1/Blaze3D terrain-rendering incompatibility with llvmpipe or the Xvfb software-GL context. That interpretation is retained here only as investigation history. It was falsified by cross-GPU reproduction and by the corrected harness result below.

### 2026-09-06 root cause and fix

Fabric Client GameTest's `TestServerConnection` API documents two synchronization requirements that the test did not follow reliably:

- server-side block changes are batched until a tick, so the test must call `context.waitTick()` before `waitForClientboundPackets()`;
- `waitForChunksRender()` waits for downloaded chunks around the client chunk-cache view center and for `LevelRenderer.hasRenderedAllSections()`, making it the intended screenshot barrier.

The test also mixed server-authoritative teleportation with a direct client `LocalPlayer.snapTo(...)`. That client-side position overwrite is not an input API and can diverge from the position that drives server chunk delivery. The corrected flow is:

1. teleport the connected `ServerPlayer` to `(0.5, 65.0, -3.5)` on the integrated-server thread;
2. place the room and wool blocks server-side;
3. wait one game tick so block-change packets are emitted;
4. wait for the clientbound packet barrier;
5. use `context.input.lookAt(...)` to rotate the actual player view instead of moving the main camera or snapping the client player;
6. call `waitForChunksRender()` before screenshots, and repeat the render-only barrier after Iris pipeline reloads.

Fresh Xvfb/llvmpipe evidence after this change:

- `build/world-render-sanity.png` visibly contains red and green wool walls plus the white concrete floor;
- the PNG is 121,558 bytes at 854x480;
- the always-on assertion found 1,764 red-dominant and 1,206 green-dominant sampled pixels in the central world region;
- `runClientGameTest` exited zero with Iris explicitly disabled for this capture.

This establishes that vanilla/Sodium chunk geometry does render on llvmpipe in the client game-test environment. The prior blank screenshots came from test harness usage, not a graphics-stack incompatibility.

### Always-on sanity test and real-GPU shader verification

`GrayscaleShaderClientGameTest` has two layers, both always on:

1. Create the world, disable Iris shaders through the public API, capture `build/world-render-sanity.png`, and require substantial red-dominant and green-dominant pixel populations. This prevents a sky-only screenshot from passing.
2. Re-enable Iris, capture `build/shader-all-locked.png` and `build/shader-red-unlocked.png`, and require genuine grayscale-to-red pixel transitions. No property gate, no fallback, no weakened assertions.

### 2026-09-06 resolution: terrain requires `gbuffers_terrain` on MC 26.2

The final blocker was neither llvmpipe nor GPU access: with shaders enabled, terrain never reached `colortex0` — reproduced identically on llvmpipe and on a real AMD Radeon RX 7900 XTX (OpenGL 4.6, Mesa 26.2.2). A mask-keyed fullscreen probe proved the unlock-mask include and the reflective Iris reload work end to end, and a pass-through `final` probe proved the scene buffer itself lacked terrain.

Root cause: **a composite-only pack is not sufficient on MC 26.2 Iris**. Without an explicit `gbuffers_terrain` program, Iris 1.11.2 + Sodium 0.9.1 draws no chunk geometry at all (sky renders through Iris's own path, which made the failure look like "only sky"). Adding a minimal vanilla-style `gbuffers_terrain.vsh/.fsh` (gtexture x glcolor x lightmap into `colortex0`) restored terrain, and the full hue-preserving grayscale-to-red assertions now pass, verified on llvmpipe with pixel evidence (1,764 red / ~1,200 green sanity samples; grayscale-to-red transitions in the unlocked capture).

The prototype now ships the complete current Iris gbuffers set needed for normal gameplay rather than relying on fallback behavior that was ineffective for terrain on MC 26.2. The explicit programs cover basic untextured geometry; textured and lit geometry; sky, sun/moon, and clouds; solid, cutout, damaged, and translucent terrain/water; block entities; entities and translucent entities; hand and translucent hand content; particles and translucent particles; weather; beacon beams; armor/item glint; emissive eyes; and lightning/dragon death beams. Each pass preserves vanilla texture, vertex color, lightmap, and alpha as applicable; the final pass remains solely responsible for grayscale/hue restoration.

`gbuffers_line` is deliberately not supplied. A runtime toggle test showed that Iris 1.11.2 patches this program for Minecraft's core-profile line vertex format: an explicit `#version 330 compatibility` line program fails pack compilation with Mesa's “the compatibility profile is not supported”, while omitting it lets the documented `gbuffers_basic` fallback render block outlines/fishing lines and the complete pack load successfully. `gbuffers_entities_glowing` is also omitted because current Iris documentation explicitly says it is an OptiFine program not recognized by Iris. The documented `separateEntityDraws` option is not enabled because current Iris documentation warns that it is broken in newer versions; explicit translucent entity/block programs remain present for supported paths.

The client game test now proves opaque entity rendering with a red sheep isolated against white concrete. On the reference llvmpipe run, the no-shader room contained 698 red-dominant and 446 green-dominant sampled pixels, the whole-scene shader assertion found 698 grayscale-to-red samples, and the sheep-only region found 2,951 grayscale-to-red samples. The retained screenshots are `build/world-render-sanity.png`, `build/shader-all-locked.png`, and `build/shader-red-unlocked.png`.

Recommended verification:

1. Run `./gradlew runClientGameTest` (no extra properties needed).
2. Require exit zero and inspect `build/world-render-sanity.png` (colored wool room), `build/shader-all-locked.png` (fully grayscale room), and `build/shader-red-unlocked.png` (red wool restored, everything else still grayscale).
3. If the sanity PNG is sky-only, retain the PNG and full log as a test synchronization regression rather than presuming a renderer incompatibility.

## Sources

- Modrinth API, Iris versions filtered for Fabric/26.2: <https://api.modrinth.com/v2/project/YL57xq9U/version?game_versions=%5B%2226.2%22%5D&loaders=%5B%22fabric%22%5D>
- Iris 1.11.2 version record: <https://api.modrinth.com/v2/version/oaD6KQls>
- Iris `final` program documentation: <https://shaders.properties/current/reference/programs/final/>
- Iris program overview: <https://shaders.properties/current/reference/programs/overview/>
- Iris first shader-pack guide/Base-330 structure: <https://shaders.properties/current/guides/your-first-shaderpack/1_composite/>
- Iris custom uniforms: <https://shaders.properties/current/reference/shadersproperties/custom_uniforms/>
- Iris entity IDs and `entity.properties`: <https://shaders.properties/current/reference/miscellaneous/entity_properties/> and <https://shaders.properties/current/reference/uniforms/id/>
- Iris 26.2 source (`IrisApi`, `IrisApiConfig`, `IrisApiV0ConfigImpl`, `Iris#reload`): <https://github.com/IrisShaders/Iris/tree/26.2>
- 26.2 compatibility issue example: <https://github.com/IrisShaders/Iris/issues/3176>
- Original ColorProgress idea issue: <https://github.com/YukkuriLaboratory/idea/issues/1>
- Minecraft 26.2 loom sources inspected locally: `Minecraft#reloadResourcePacks`, `LivingEntityRenderer#submit`, `EntityRenderer#extractRenderState`, and `DyeColor`.
- Fabric Client GameTest API 6.0.1 source: `TestServerConnection` and `TestServerConnectionImpl` (`waitForClientboundPackets`, `waitForChunksRender`), plus `TestInput#lookAt`.
- Installed Iris 1.11.2 jar inspected locally: `IdMap` loads `block.properties`; `SodiumCoreTransformer`/`SodiumTransformer` replace compatibility `mc_Entity` with the packed Sodium terrain material ID; `ProgramDirectives` parses `DRAWBUFFERS` from fragment shader comments.

## 2026-09-06: synchronized foliage and GUI hue coverage

The world `final.fsh` and GUI `gui_grayscale.fsh` now contain the same dye palette,
supplemental anchors, and per-anchor hue/saturation weighting. GREEN includes the
existing lily-pad tint plus measured foliage (89 degrees, saturation 0.64) and
grass (94 degrees, saturation 0.40). PINK includes cherry shade/petal anchors at
287 and 307 degrees (saturation 0.40). Every anchor retains the original
0.035/0.070 full/no-match window; MIN_SATURATION and MIN_VALUE are unchanged.
Supplemental anchors compare saturation against their own reference, not the green dye.

Measurements came from one instrumented shaders-OFF capture per block, using
`Color.RGBtoHSB` on the central top-face region. Transparent leaf holes exposing
water/lily pads are excluded by RGB dominance, not mistaken for leaf colors.
The first capture gave oak 86.00–91.58 degrees (median 88.97), grass 92.73–96.00
(median 94.05), and cherry petals 275.17–319.02 (median 289.18). Representative
RGBs are oak (51,73,26), grass (56,73,43), and cherry (173,130,192).
The cherry range requires two narrow anchors rather than widening a global window.
Leaf fixtures are persistent to prevent decay between captures; each Iris reload
waits for chunk rendering. Do not run another client/datagen deployment against
the shared runtime while these captures execute (an initial run lost its pack).

Final headless pixel evidence (`build/{oak,grass,cherry}-{sanity,locked,green,pink}.png`):

| Surface | Selected samples | Gray at mask=0 | Restored within 8 RGB levels | Wrong-color leaks |
|---|---:|---:|---:|---:|
| Oak, GREEN | 5548 | 5548 | 5548 | 0 under PINK |
| Grass, GREEN | 5425 | 5425 | 5425 | 0 under PINK |
| Cherry petals, PINK | 5482 | 5482 | 5233 | 0 under GREEN |

The per-scene restoration gate is at least 95%; cherry is 95.46%, not a claim of
bit-identical restoration for every shaded/animated pixel. This is hue grading,
not tag-based material recoloring: genuine green texels/background visible through
cherry leaves can still follow GREEN. Data-side cherry classification is separate.

Inventory captures (`build/gui-{lily-pad,oak,grass}-{original,locked,green}.png`)
restore 150/150 lily-pad, 98/98 oak, and 72/72 grass selected pixels. GUI full-color
references use mask=65535. The GUI lily-pad hue is actually 107.03–108.57 degrees,
not the world fixed tint's 138.5; oak icons are 100.00–102.16 degrees. The synchronized
supplemental anchors cover these too. Full-restoration selection excludes V<0.16,
where the existing dark-pixel fade intentionally suppresses chroma (e.g. oak
RGB(12,28,4)); this fade has not been weakened.

Scope is the default test-world foliage/grass tint and inventory defaults.
Swamp and dark-forest biome tints are out of scope. Added pink anchors overlap
some purple/magenta hues; a final pixel classifier cannot distinguish identical
hues belonging to different materials.

Verification passed: `scripts/run-clienttest-headless.sh runClientGameTest` (旧 `/tmp/run-clienttest-headless.sh` コピーから移行),
`nix develop -c ./gradlew ktlintFormat test build runGameTest`, and
`nix develop -c ./gradlew runGameTest --rerun-tasks` (21/21 required server tests).
Existing red wool, sheep, altar exemption, lily-pad block and water-leak assertions
remain unchanged and pass. Kotlin LSP is unavailable; Gradle compilation and
ktlint provide the source checks.

## 2026-09-06: prevent altar exemption leaking into sky and covering leaves

The marker introduced by `4856a17` was only written by terrain/terrain_solid.
All other gbuffers programs wrote scene color without replacing the marker.
The sky cause is more specific than uninitialized GPU memory: inspection of the
cached `iris-1.11.2+26.2-fabric.jar` with Java 25 `javap -c -p` shows
`net.irisshaders.iris.targets.ClearPassCreator.lambda$createClearPasses$0`
initializes buffer 1 to `(1,1,1,1)` (legacy gdepth), then uses
`RenderTargetSettings.getClearColor().orElse(defaultColor)`. That white value
passes the final shader's `altarFlag > 0.5` exemption test.
`PackRenderTargetDirectives.acceptBufferDirectives` registers a const-vec4
directive and stores it in `RenderTargetSettings.clearColor`.

All three shared fragment bodies now declare `DRAWBUFFERS:01` and output a
zero marker with alpha 1 after the existing alpha discard. This covers basic
and textured sky, entities, hand, water, weather, particles, and damaged blocks
through their existing includes, without duplicating the output in each wrapper.
The lit include defaults to zero unless `COLORPROGRESS_TERRAIN` is defined;
terrain, terrain_solid, and terrain_cutout use `mc_Entity.x == 10001` instead.
Opaque leaf texels therefore replace the underlying altar marker with zero;
discarded holes leave the visible altar's marker untouched.

`final.fsh` explicitly enables per-frame clearing and sets
`colortex1ClearColor = vec4(0.0, 0.0, 0.0, 0.0)`. **Four arguments are required**:
the first verification exposed Iris 1.11.2's `DispatchingDirectiveHolder`
rejecting the valid GLSL shorthand `vec4(0.0)` with
`expected 4 arguments to a vec4 constructor, got 1`, followed by
`ArrayIndexOutOfBoundsException`. Expanding this single constant fixed pack loading.

One pre-fix instrumented client run captured both scenes. The initial sky
selector assumed strong blue and found zero samples; inspecting the PNG revealed
the unobstructed upper sky was pale `(181,181,191)`. The corrected assertion was
evaluated against that same saved pre-fix PNG using ImageIO (no extra client run):
5,350 samples, 5,350 failures at channel spread >2. The regression now samples
the fixed upper rectangle and also requires at least 100 chromatic reference
pixels, preventing an already-gray reference from making the test vacuous.

The leaf fixture adds persistent oak leaves at x=-3..-1, y=65..68, z=-1 in front
of the existing altar scene, without moving the camera. Within the existing altar
ROI, non-green saturated gem pixels from the unobstructed shaders-off image
identify the background. Green pixels at those coordinates in the leaf-covered
shaders-off image identify actual leaf texels; unchanged saturated gem pixels
identify holes. Both groups have minimum sample counts and separate assertions.

| Pixel evidence | Before fix | After fix |
|---|---:|---:|
| Sky samples / colored leaks | 5350 / 5350 | 5350 / 0 |
| Covering leaf samples / colored leaks | 687 / 687 | 687 / 0 |
| Hole samples / retained altar color | 80 / 80 | 80 / 80 |
| Direct saturated altar samples | 1128 | 1128 |
| Desaturated neighboring wool samples | 31421 | 31421 |

Representative locked RGBs: sky `(181,181,191)` -> `(182,182,182)`;
leaf at (483,179) `(38,55,19)` -> `(49,49,49)`; gem through a hole at
(594,181) stays `(52,78,175)`. PNGs are retained under `build/` as
`altar-{sanity,all-locked}.png` and `altar-through-leaves-{sanity,locked}.png`.
Existing red wool/sheep, direct altar, lily/water, oak/grass/cherry, and GUI
assertions were not changed and all pass.

Verification: `scripts/run-clienttest-headless.sh runClientGameTest` passed (旧 `/tmp/run-clienttest-headless.sh` コピーから移行);
`nix develop -c ./gradlew ktlintFormat test build runGameTest` passed (32 unit
tests, 21 required server tests); `nix develop -c ./gradlew runGameTest --rerun-tasks`
passed all 21 required tests again. Kotlin LSP remains unavailable; actual Kotlin
compilation, ktlint and Iris runtime compilation supplied the validation.

## 2026-09-06: exclusive nearest-anchor ownership

The former loop skipped locked colors and took the maximum of every unlocked
anchor window. A pixel could therefore return under multiple unrelated masks.
The failing-first world screenshots found 8208/8208 lime pixels restored by GREEN
and 8208/8208 red pixels restored by PINK. Blue/light-blue already happened to be
isolated in these fixtures, but their windows overlap elsewhere.

### Complete anchor audit

Calculated from the actual GLSL RGB table, before client execution (degrees):

| Dye | Base hue | Saturation | Supplemental ownership anchors (H, S) |
|---|---:|---:|---|
| WHITE | 170.043 | .0235 | excluded by saturation |
| ORANGE | 27.003 | .8836 | - |
| MAGENTA | 304.957 | .6080 | - |
| LIGHT_BLUE | 194.622 | .7339 | - |
| YELLOW | 48.189 | .7599 | - |
| LIME | 85.355 | .8442 | - |
| PINK | 342.109 | .4280 | (287,.40), (307,.40), new (311,.54) |
| GRAY | 196.389 | .1343 | - |
| LIGHT_GRAY | 60.000 | .0382 | excluded by saturation |
| CYAN | 180.000 | .8589 | - |
| PURPLE | 278.957 | .7282 | - |
| BLUE | 235.633 | .6471 | - |
| BROWN | 25.183 | .6183 | - |
| GREEN | 77.655 | .8225 | (89,.64), (94,.40), lily (129.992,.75), new inventory (102,.87) |
| RED | 3.481 | .7841 | - |
| BLACK | 240.000 | .1213 | - |

LIME is **85.36 degrees**, not 95-100. Lily's actual anchor is 129.99 degrees;
138.5 was the lit-world observation. GRAY and BLACK narrowly exceed the .12
target gate, so pure hue nearest-neighbor would incorrectly steal blue pixels.

Adjacent different-owner anchors, clockwise, with pure-hue midpoint reference:

| Neighboring anchors | Midpoint degrees |
|---|---:|
| RED / BROWN | 14.332 |
| BROWN / ORANGE | 26.093 |
| ORANGE / YELLOW | 37.596 |
| YELLOW / GREEN | 62.922 |
| GREEN / LIME | 81.505 |
| LIME / GREEN foliage | 87.178 |
| GREEN lily / CYAN | 154.996 |
| CYAN / LIGHT_BLUE | 187.311 |
| LIGHT_BLUE / GRAY | 195.506 |
| GRAY / BLUE | 216.011 |
| BLUE / BLACK | 237.816 |
| BLACK / PURPLE | 259.479 |
| PURPLE / PINK shade | 282.979 |
| PINK shade / MAGENTA | 295.978 |
| MAGENTA / PINK cherry | 305.978 |
| PINK / RED (wrap) | 352.795 |

Every listed neighbor overlaps the old 25.2-degree-radius support. Non-neighbor
overlaps also include red/orange, red/yellow, brown/yellow, orange/green,
yellow/lime, yellow/green-foliage/grass, green/lime versus other green anchors,
cyan/gray, light-blue/blue/black, gray/black, blue/purple, purple/magenta,
purple/pink-cherry, and magenta/pink-base/warm. More generally any two anchors
at circular separation <50.4 degrees have overlapping hue support. Same-owner
midpoints (foliage/grass 91.5, grass/item 98, item/lily 115.996,
pink-cherry/warm 309, warm/base 326.554) cannot cause cross-color leakage.

Both shaders now select exactly one owner over **all** eligible anchors,
independently of the unlock mask. Selection minimizes
`circularHueDistance^2 + (0.25 * saturationDifference)^2` (equivalently argmax
of negative distance). Strict `<` gives deterministic first-anchor tie breaking.
The table's hue midpoints are references, not unconditional runtime boundaries:
in normalized H/S coordinates the pairwise boundary is
`H=(Ha+Hb)/2 + .0625*((S-Sb)^2-(S-Sa)^2)/(2*(Hb-Ha))`, locally unwrapped.
This saturation term is necessary to preserve oak/grass/cherry while separating
the neighboring dyes. A plateaued smoothstep-weight argmax alone is not nearest
assignment: many anchors simultaneously score 1 and would depend on ID order.

Only the chosen owner's unlock bit is consulted. Its original maximum anchor
weight still determines restoration strength; all chroma/value gates and the
all-unlocked/altar bypasses are unchanged. Two extra **ownership-only** anchors
preserve previously verified ranges: oak inventory 100-102 degrees already
recorded above, and warm cherry RGB(164,75,148), H=310.8/S=.543. They do not widen
the old restoration windows. Pale oak receives no shader anchor.

This guarantees exclusive pixel ownership, not perfect semantic material
recognition: equal final H/S pixels from different materials remain ambiguous,
particularly orange/brown and biome/lighting-shifted foliage.

### Pixel and data evidence

| New case | World samples / restored or unchanged / wrong-mask leaks | GUI samples / restored or unchanged / leaks |
|---|---|---|
| LIME, wrong GREEN | 8208 / 8208 / 0 | 176 / 176 / 0 |
| RED, wrong PINK | 8208 / 8208 / 0 | 176 / 176 / 0 |
| PINK, wrong RED | 8208 / 8208 / 0 | 171 / 171 / 0 |
| BLUE, wrong LIGHT_BLUE | 8208 / 8208 / 0 | 176 / 176 / 0 |
| LIGHT_BLUE, wrong BLUE | 8208 / 8208 / 0 | 176 / 176 / 0 |
| Pale oak, GRAY and GREEN | 1033 / 1033 / 0 | 131 / 131 / 0 |

New wool cases require >=80% original channel spread on >=95% selected pixels,
and <=2 spread for **every** locked/wrong-mask sample. This preserves the existing
light-blue soft fade (e.g. (27,100,175) -> (37,98,161)); full RGB equality was
already false before this fix. Existing assertions were not weakened.
World oak/grass remain 5548/5548 and 5425/5425 restored. Cherry remains 5233
restored of 5486 selected (small animated-pixel count drift, still >95%).
Lily retains 2684 transitions and zero water leaks; altar 1128, neighboring wool
31421, sky 5350/0 leaks, covering leaves 687/0 leaks, altar holes 80/80.
GUI lily/oak/grass retain 150/150, 98/98, 72/72. PNGs: `build/isolation-*` and
`build/gui-isolation-*`, alongside the existing regression screenshots.

`CuratedColorMap` and both item/block green+gray tags move only pale_oak_leaves
to GRAY. Pale wood is pale cream/tan rather than the reported gray foliage;
logs/planks and other pale-oak entries are deliberately unchanged. GUI leaf RGB
(88,93,87), S=.065, remains (92,92,92) with GRAY unlocked, as intended by the
.12 saturation gate. Lit world leaves can be bluer, e.g. (43,45,53), but likewise
remain (45,45,45) under GRAY. The test asserts unchanged grayscale rather than
claiming every lit pixel has saturation below .12. GUI neutral slot-background
pixels are excluded from leaf evidence.

Gates passed: `scripts/run-clienttest-headless.sh runClientGameTest` and
`nix develop -c ./gradlew ktlintFormat test build runGameTest --rerun-tasks`
(39 tasks actually executed; all 20 required server tests passed after the
parallel Example cleanup). LSP daemon was unreachable; Kotlin compilation,
ktlint, unit tests and real Iris/GUI shader execution supplied validation.
# 2026-09-14: translucent compositing update

The historical final-pass HSV architecture and translucent limitation described below are superseded by per-fragment fallback classification in all shared gbuffers. IDs still take priority; HSV anchors/weights remain unchanged. Final now presents the already-classified alpha composite. Water/stained glass cannot exempt an unprocessed sky or reclassify a blended hue. Normal opacity and glass tint remain intentional. See [RED-to-GREEN pixel report](translucent-compositing-report.md) for evidence, alternatives, and regression results.

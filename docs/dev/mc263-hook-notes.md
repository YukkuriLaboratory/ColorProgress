# Minecraft 26.3 フック検証ノート

26.2→26.3 移行(Issue #7)で検証した実測値と根拠。26.2版は `mc262-hook-notes.md` 参照。
検証環境: 26.3 (client hash b8c93e1aee, decompiled 展開済み=`.gradle/loom-cache/minecraftMaven/...`)。
検証方法: build / unit(137/137) / runDatagen(生成物差分ゼロ) / runGameTest(88/88) / runClientGameTest(XWayland :0 上で全スイート合格) / runServer(`Done (1.800s)!`, boss_arena 次元稼働)。

## バージョンピン(確定値)

| 名前 | 値 |
|---|---|
| Minecraft | `26.3` (DataVersion 5023) |
| Fabric Loader | `0.19.5` |
| Fabric API | **`0.161.0+26.3` 以降必須** — `0.159.3+26.3` は自身の `fabric-renderer-api-v1` `LevelExtractorMixin` (`lambda$getViewBlockingState$1`) が 26.3 で解決不能になりクライアントが起動しない |
| fabric-language-kotlin | `1.14.1+kotlin.2.4.20` |
| Cloth Config | `26.3.158` |
| ModMenu | `21.0.0-beta.1` (26.3 は beta のみ) |
| Iris | `1.11.6+26.3-fabric` |
| Sodium | `mc26.3-0.9.2-fabric` |
| fabric-loom | `1.17.21` / Gradle `9.6.0` / Java `25` |
| pack format | data `121.0` / resource `97.1` (datagen 生成物の差分はゼロ=既定値踏襲) |

## ランタイム↔クライアント描画 (RenderPearl 時代)

Vanilla rendering backends: OpenGL(`com.mojang.renderpearl.backend.opengl.GlDevice`) と Vulkan。SDL3 (GLFW撤去)。

| 箇所 | 26.3 の実態 | 当社コード側の対応 |
|---|---|---|
| `GameRenderer` | `render()` 無引数化 + `extract(DeltaTracker)` 分離。GUI描画は `render()` 冒頭(GameRenderer.java:505)、`executePostPass`/`blitToScreen` は 514–553 | `GameRendererGrayscaleMixin` を `render()V` HEAD/TAIL に再アンカー(セマンティクス不変) |
| Fog | `net.minecraft.client.renderer.fog.FogRenderer.computeFogColor(Camera,float,ClientLevel,int,float,Vector4f)` private 存続 | `BossSkyColorMixin` 変更不要 |
| GUI | `GuiRenderer.render/prepare/prepareText/addElementsToMeshes/addElementToMesh/submitBlitFromItemAtlas/draw` 存続 | Gui系Mixin 変更不要 |
| PiP | `PictureInPictureRenderer.blitTexture` + `addBlitToCurrentLayer` 存続 | 変更不要 |
| RenderPearl API | パッケージ `com.mojang.blaze3d.*` → `com.mojang.renderpearl.api.*` へ全面移行 | `GuiGrayscalePass`/`GuiItemMetadataPass`: uniform は `COMBINED_IMAGE_SAMPLER`、sampler は `setUniform(int,String,GpuTextureView)`、`RenderSystem.getCompiledPipeline(pipeline)`、サブpass同名は **例外** のため `encoder.createCommandEncoder()` ごと回収 |
| `TextureTarget` | Ctor が `(String, GpuFormat color, @Nullable GpuFormat depth)` | 呼び出し側追従 |

## ShaderC GLSL ルール(26.3新制約)

`glslangValidator` 統合により **SPIR-V 風の interface 修飾が必須**:

1. `#extension GL_ARB_separate_shader_objects : require` (#version 直後, vanilla慣例)
2. すべての user in/out に `layout(location = N)`
3. ペアリング規則(バニラVSの out location):
   - `core/gui` → `vertexColor@0`
   - `core/position_tex_color` → `texCoord0@0, vertexColor@1`
   - `core/text` (IS_GUI) → `vertexColor@2, texCoord0@3`
   - `core/screenquad` → `texCoord@0`(gl_VertexIndex 駆動の頂点属性なし)
4. FS は `fragColor@0` に固定

該当ファイル: `src/client/resources/assets/colorprogress/shaders/{core/gui_metadata_clear,core/gui_item_metadata,core/gui_metadata_clear_text,post/gui_grayscale}.fsh`。
**ベースライン禁止事項**: `.glsl` には `@SuppressWarnings` 相当が無いため、 location を削って黙らせることは不可。

## ゲームテスト API 差分

| 26.3 変更 | 当面の対応 |
|---|---|
| `GameTestServer` が datapack 次元を破棄(`noDatapackDimensions`, GameTestServer.java:119) → `colorprogress:boss_arena` 消滅で既存37件が失敗 | **テスト専用** `GameTestServerDimensionsMixin` (src/gametest/java 配下) が `WorldPreset.createWorldDimensions` を `@WrapOperation` で包み、`DataLoadContext.datapackDimensions()` の `LEVEL_STEM` を合成。`colorprogress.client.mixins.json` とは別に gametest 用 `colorprogress-test.mixins.json` + gametest `fabric.mod.json` に `mixins` キー追加が必要 |
| `WorldLoader.DataLoadContext` | `datapackWorldRegistries()` と `datapackDimensions()` は別レイヤー。`dimension` レジストリは後者のみ |
| `TestFunction` builder: `maxTicks` → `requiredDuration`, `skyAccess` → `daylight`，`setupTicks` → `setupDuration` | 呼出し側追従(リフレクション不要) |
| `ClientGameTestContext.spawnParticle(position, velocity, type, args)` | シグネチャ完全変更(ParticleEffect は `SimpleParticleType` キャスト不可、`ClientParticleOptions` + 色成分は未使用)。変位・時間窓検証は引き続き可能 |
| `MinecraftServer.getStructureManager` → `getStructureTemplateManager` | gametest側呼出し更新 |

## 構造 / NBT

`StructureTemplate.placeInWorld` 経路は DataFixer で legacy `Name` 形式パレットを自動アップグレード(TemplateSource.java:71–75)。`torii.nbt` は **不変換のまま 26.3 でロード成功**(branch A)。`ToriiStructureLoadGameTest` が回帰テスト(6ファミリ全解決 + placeInWorld)。26.3 ブロックIDは per-color 定数廃止→`ColorCollection.pick`(`Blocks.CONCRETE.pick(DyeColor.RED)`)。

## ヘッドレス実行

- Mojang カスタム SDL (`SDL-3.4.14--128-NOTFOUND`) は Xvfb で GLX visual match に失敗する。`scripts/run-clienttest-headless.sh` は専用の Weston headless と Xwayland を起動する。
- ホストの `DISPLAY` / `WAYLAND_DISPLAY` / `WAYLAND_SOCKET` / `XAUTHORITY` を継承せず、専用の `XDG_RUNTIME_DIR` を作る。Weston が新規に確保した Xwayland の `DISPLAY` のみを Minecraft に渡し、`SDL_VIDEO_DRIVER=x11` を指定する。ユーザーのデスクトップへの接続や表示番号の再利用はしない。
- `COLORPROGRESS_DISPLAY` が設定されている場合は起動前にエラーにする。以前の `COLORPROGRESS_DISPLAY=0` による回避策はウィンドウをデスクトップへ表示するため使用禁止。
- Weston はリポジトリの Nix lock に従って取得する。終了時に専用ディスプレイと一時ディレクトリを削除し、Gradle の終了コードを返す。コンポジターのログは `build/reports/client-headless/weston.log` に残す。

## 今後のアップデート時チェックリスト

1. `GameTestServer.java` の dimension 処理を確認 → `GameTestServerDimensionsMixin` 再照合
2. `RenderPipelines` snippet の `withVertexShader` と当社 pipeline の FS location 照合
3. Fabric API の最小バージョン(`fabric-renderer-api-v1` mixin がバニラ rewrite に追随している版)
4. `GlBackend.loadLibrary`/`GlDevice` ctor (SDL 呼出し) — backend failure はここで例外化
5. DataFixer upgrade 動作 — 構造NBT手動変換が要るかどうかの分岐点

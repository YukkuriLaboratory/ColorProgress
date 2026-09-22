---
name: client-visual-testing
description: 視覚バグ、画面描画、シェーダーバグ、GUI描画、クライアントテスト追加を扱う。Fabric ClientGameTest の PNG/画素検証で再現・修正・回帰固定する。
---

# クライアント視覚テスト

## 適用条件

描画・シェーダー・GUI の視覚バグまたは機能変更では、まず `FabricClientGameTest` の画素ケースとして再現し、そのケースを通して修正し、回帰テストとして残す。これは `CLAUDE.md` の「視覚バグの回帰テスト方針」に従う手順であり、「目視で直った」だけでは完了としない。

## 実行

エージェントのシェルには表示サーバーがないため、リポジトリルートから次を使う。

```bash
scripts/run-clienttest-headless.sh runClientGameTest
```

スクリプトは専用の Weston headless と Xwayland を起動し、ユーザーのデスクトップには接続しない。Weston はリポジトリで固定した Nix の依存関係から取得する。`COLORPROGRESS_DISPLAY` は使用できない。ユーザーが明示的に可視実行を求めた場合のみ `./gradlew runClientGameTest` を使う。コンポジターのログは `build/reports/client-headless/weston.log` に残る。

## パイプライン早見表

- Iris 用パックの原本は `docs/dev/b1/shaderpack/ColorProgress-B1`。Gradle の `prepareGrayscaleShaderClientGameTest` が `build/run/clientGameTest/shaderpacks` と `config/iris.properties` を準備し、`runClientGameTest` がそれに依存する。
- 同じパックは jar の `assets/colorprogress/shaderpack` にバンドルされ、実行時は `ShaderpackDeployer` が Iris 用 `shaderpacks/ColorProgress-B1` へ配置する。
- `GrayscaleHook` は `shaders/lib/colorprogress_unlocked.glsl` の `UNLOCKED_MASK` を更新し、Iris の API をリフレクションで再読み込みする。
- GUI パスはワールドの Iris パイプラインとは別で、`src/client/.../postprocess` の一時 RenderTarget 合成を使う。接続点は `GameRendererGrayscaleMixin` と `GuiRendererGrayscaleMixin`。
- マスクの状態源は `ClientUnlockState`。

## 既存テストのパターン

- **ワールド＋シェーダー:** `src/gametest/kotlin/net/yukulab/colorprogress/GrayscaleShaderClientGameTest.kt`。部屋のfixtureを作り、ブロック配置・プレイヤー移動はサーバー側で行う。`context.waitTick()` → `waitForClientboundPackets()` → `waitForChunksRender()` の順で同期してから撮影する。
- **ハーネスの落とし穴:** `setBlockAndUpdate` をサーバー側で実行すること、server-authoritative な `teleportTo` の後に `waitTick` と `waitForClientboundPackets` を入れること、カメラは `context.input.lookAt` で固定してから `waitForChunksRender` することを省略しない。これを省くと、配置済みチャンクやプレイヤー移動がクライアントに届く前に撮影して、空の誤検証になり得る。
- **エンティティ:** 同ファイルの赤い羊の例に従い、AIを無効化 (`setNoAi(true)`) し、永続化 (`setPersistenceRequired()`) して画面中央へ固定する。
- **GUI:** `GrayscaleGuiClientGameTest.kt` と `AltarScreenClientGameTest.kt`。`setScreen` → `waitForScreen` を行い、スロットの画素領域を検証する。HUD領域もサンプリングし、ブラーを考慮した許容差（例: グレースケールの channel spread `<= 8`、色優位性・ゲインの閾値）を使う。
- **画素証拠:** `ImageIO` で PNG を読み、`PixelEvidence` の座標と before/after RGB を `println` する。ロック前後の遷移数を出し、脱色は `R≈G≈B`（channel spread の閾値）、色復元は対象色の優位性（例: red dominance）とゲインの閾値で判定する。代表RGBと件数を必ずログに残す。

## 新しい視覚ケースの追加チェックリスト

1. fixture のブロック・エンティティ・画面を用意する。
2. シェーダーOFFの基準画像を撮る。
3. ロック状態の画像を撮る。
4. 解放状態の画像を撮る。
5. 対象領域・非対象領域の画素アサーションを追加する。
6. 遷移数、代表RGB、失敗時の座標を evidence として出力する。
7. スクリーンショットが `build/*.png` に生成されることを確認する。

## 環境上の既知の注意

- OpenGL 4.3 以上を使う。専用の Weston headless はホストの GPU または Mesa のソフトウェアレンダラーで描画し、画面への出力は行わない。
- Iris は compatibility-profile のプログラムを使う。`gbuffers_line` は追加しない。
- `colortex1` は白クリアになることがあるため、すべての `gbuffers` プログラムでゼロ書きする。
- ktlint は `nix develop` 内で実行する。Java 25 は `nix develop -c ./gradlew` 経由だけを使う。
- 現在の基準値は `runGameTest` 20/20、unit 31。変更で数字が変わる場合は実行結果を確認する。

視覚修正を PNG の画素証拠なしに完了したと主張してはならない。

# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Fabric Minecraft Mod (Minecraft 26.3, year-based versioning since 2026) using Kotlin and Java 25. Mod ID: `colorprogress`, package: `net.yukulab.colorprogress`. Requires Fabric Loader 0.19.5+, Fabric API 0.161.0+26.3.

## Build Commands

```bash
./gradlew build          # ビルド（成果物は build/libs/ に出力）
./gradlew runClient      # 開発用クライアント起動
./gradlew runServer      # 開発用サーバー起動
./gradlew runDatagen     # データジェネレーション実行
```

## Testing

3種類のテストが用意されている。

```bash
./gradlew test                  # ユニットテスト（src/test/）
./gradlew runGameTest           # サーバーサイドゲームテスト（src/gametest/）
./gradlew runClientGameTest     # クライアントサイドゲームテスト
```

- **ユニットテスト**: JUnit 5 + `fabric-loader-junit`。Minecraft環境を必要とするテストでは `Bootstrap.bootStrap()` でブートストラップする。26.3 でも ItemStack 生成に component の bind が必要なため、テストセットアップで `bindComponents` を呼ぶ。
- **サーバーゲームテスト**: Fabric Game Test API（`net.fabricmc.fabric.api.gametest.v1.GameTest` アノテーション）。`fabric-gametest` エントリポイントの素のクラスに `@GameTest` 付きメソッド（引数は `GameTestHelper`）を定義し、ゲーム内ワールドでブロックやエンティティの検証を行う。`runGameTest` は `check` タスクにも連携されている。
- **クライアントゲームテスト**: クライアントサイドのゲームテスト。`runClientGameTest` で実行する。特定のテストだけ流すには `-Pcolorprogress.clientTests=HeldMagentaGlassPane,PurpleUnlockedMagentaGlass` のようにカンマ区切りで指定する（各名前はエントリポイントの FQCN への部分一致で、単純名・FQCN・前方一致のいずれも可。一致しない名前があると失敗する）。未指定なら全テストを実行する。`src/gametest/resources/fabric.mod.json` は編集不要で、`build/resources/gametest` 側の生成物だけが絞り込まれる。

テスト用ソースセットは `build.gradle.kts` の `fabricApi.configureTests` で自動生成される。ゲームテストは独自の `fabric.mod.json`（`src/gametest/resources/`）を持ち、テスト用Mod ID は `colorprogress-test`。`eula = true` により、テスト実行時のMinecraft EULA同意は自動化されている。

## Architecture

Fabric Loomの **split environment source sets** を使用し、サーバー/クライアントのコードを分離している。

- `src/main/` — サーバーサイド＆共有コード（エントリポイント: `ColorProgress.kt`）
- `src/client/` — クライアント専用コード（エントリポイント: `ColorProgressClient.kt`、DataGen: `ColorProgressDataGenerator.kt`）

エントリポイントは `fabric.mod.json` で定義され、全て `adapter: "kotlin"` を使用。

### Mixin

- `src/main/java/` — サーバーサイドMixin（設定: `colorprogress.mixins.json`）
- `src/client/java/` — クライアントサイドMixin（設定: `colorprogress.client.mixins.json`）

MixinはJavaで記述する（Kotlin非対応）。互換レベルはJava 25（JAVA_25）。

## Mod Config（設定システム）

**Cloth Config Auto Config** + **ModMenu** による設定管理を使用。

- `ModConfig.kt`（`src/main/`） — `@Config` アノテーション付き設定クラス。`ConfigData` を実装し、フィールドを `var` で定義するだけで設定項目になる。シリアライズは TOML（`Toml4jConfigSerializer`）。保存先は `config/colorprogress/general.toml`。
- `ColorProgress.onInitialize()` で `AutoConfig.register(ModConfig::class.java, ::Toml4jConfigSerializer)` により登録。
- `ModMenuIntegration.kt`（`src/client/`） — `ModMenuApi` を実装し、ModMenu の設定ボタンから Cloth Config の設定画面を開く。`fabric.mod.json` の `modmenu` エントリポイントとして登録。

設定値の取得:
```kotlin
val config = AutoConfig.getConfigHolder(ModConfig::class.java).config
```

設定項目の追加は `ModConfig` クラスにフィールドを追加するだけでよい。`@ConfigEntry` アノテーションでGUIのカスタマイズも可能。

## Key Configuration Files

- `build.gradle.kts` — ビルドスクリプト（Kotlin DSL）
- `settings.gradle.kts` — Gradleプロジェクト設定（Kotlin DSL）
- `gradle/libs.versions.toml` — Version Catalog（Minecraft/Fabric/Kotlin の依存関係バージョン管理）
- `gradle.properties` — Gradle設定とModメタデータ
- `fabric.mod.json` — Modメタデータ、エントリポイント、依存関係定義（`${version}` はビルド時に `processResources` で展開）
- マッピング: Minecraft 26.x は非難読化（unobfuscated）のためマッピング不使用。Loom プラグインIDは `net.fabricmc.fabric-loom`、依存関係の設定は通常の `implementation`/`api` を使用（`modImplementation`/`modApi`/`remapJar` は使わない）

## CI

GitHub Actions（`.github/workflows/build.yml`）がpush/PRで `./gradlew build` を実行。Java 25（Microsoft distribution）使用。

## 視覚バグの回帰テスト方針

描画・シェーダー系のバグ報告は、必ずクライアントゲームテストの画像検証ケースとして再現してから修正し、修正後もそのケースで回帰を固定する。

- パターン: `GrayscaleShaderClientGameTest` / `GrayscaleGuiClientGameTest` / `AltarScreenClientGameTest`（FabricClientGameTest + `takeScreenshot` + ImageIOピクセルアサーション）に従う。
- ヘッドレス実行はリポジトリ内の `scripts/run-clienttest-headless.sh`（専用の Weston headless + Xwayland）経由。ユーザーのデスクトップには接続せず、`COLORPROGRESS_DISPLAY` は指定しない。
- 「目視で直った」は未検証扱い。PNG上の画素証拠（遷移数・代表RGB）を出力に残すこと。

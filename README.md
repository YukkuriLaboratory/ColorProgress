# ColorProgress

ブロック全てがグレースケールになってしまった、色彩の失われた世界。祭壇に同色のブロック/アイテムを種類単位で捧げて16色を解放し、色を取り戻しながらボス討伐を目指す Fabric Mod です。

## 概要

- 未解放の色のブロック/アイテムはグレー表示され、入手・設置はできるもののクラフト・ツール使用等には使えません
- 祭壇に「解放したい色に属するブロック/アイテムを種類単位で捧げる」とその色が解放され、色付きになり使用可能になります
- 解放対象は羊毛（染料）と同じ全16色。ボスごとに対応色があり（例: ウィザー=黒、エンダードラゴン=紫）、対応色が未解放のボスにはダメージを与えられません
- 解放状態はワールド単位でホストのワールドセーブに保存し、シングルの LAN 公開によるマルチプレイを想定
- グレースケール表現は Iris + 専用シェーダーパックを前提としています（Sodium は Iris に同梱）

企画の詳細: [YukkuriLaboratory/idea#1](https://github.com/YukkuriLaboratory/idea/issues/1)

## 動作要件

- Java 25 以上
- Minecraft 26.2
- Fabric Loader 0.19.3 以上
- Fabric API 0.159.0+26.2 以上

## 開発環境のセットアップ

Nix + direnv を使用する場合（Java 25 を含む devShell が有効になります）:

```bash
direnv allow
```

Java 25 以上が PATH にあれば direnv は不要です。ビルドして動作確認:

```bash
./gradlew build
```

## ビルド・実行

```bash
./gradlew build          # ビルド（成果物は build/libs/ に出力）
./gradlew runClient      # 開発用クライアント起動
./gradlew runServer      # 開発用サーバー起動
./gradlew runDatagen     # データジェネレーション実行
```

## テスト

```bash
./gradlew test               # ユニットテスト
./gradlew runGameTest        # サーバーサイドゲームテスト
./gradlew runClientGameTest  # クライアントサイドゲームテスト
```

## プロジェクト構成

```
src/
├── main/           # サーバーサイド & 共有コード
│   ├── kotlin/     #   Kotlin ソース（エントリポイント、設定、ネットワーク）
│   ├── java/       #   サーバーサイド Mixin
│   └── resources/  #   fabric.mod.json、Mixin 設定
├── client/         # クライアント専用コード
│   ├── kotlin/     #   クライアントエントリポイント、ModMenu 統合、DataGen
│   ├── java/       #   クライアントサイド Mixin
│   └── resources/
└── gametest/       # ゲームテスト
    └── resources/  #   テスト用 fabric.mod.json
```

## 主要な設定ファイル

| ファイル | 説明 |
|---|---|
| `build.gradle.kts` | ビルドスクリプト（Kotlin DSL） |
| `gradle/libs.versions.toml` | Version Catalog（依存関係バージョン管理） |
| `gradle.properties` | Mod メタデータ・Gradle 設定 |
| `src/main/resources/fabric.mod.json` | Mod メタデータ・エントリポイント定義 |

## ライセンス

[CC0 1.0 Universal](LICENSE)

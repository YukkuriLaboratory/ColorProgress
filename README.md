# ColorProgress

ブロック全てがグレースケールになってしまった、色彩の失われた世界。祭壇（Altar）に同色のブロック/アイテムを種類単位で捧げて16色を解放し、色を取り戻しながらボス討伐を目指す Fabric Mod です。

企画の詳細: [YukkuriLaboratory/idea#1](https://github.com/YukkuriLaboratory/idea/issues/1)

## ゲームプレイ

### グレースケールの世界と色の解放

- 世界は未解放の色がグレースケールに失われている、というコンセプトの Mod です
- 解放対象は羊毛（染料）と同じ全16色。各色に「解放に必要なアイテム種類数」のしきい値が定められており、祭壇にその色に属するブロック/アイテムを**種類単位**で捧げるとカウントが進み、しきい値に達するとその色が解放されます
- しきい値は Cloth Config で色ごとに設定可能（デフォルト: 16種類/色）
- 解放状態はワールド単位でサーバー（ホスト）側に保存するサーバー権限方式です。シングルの LAN 公開によるマルチプレイを想定しており、参加時と解放時に全プレイヤーへ同期されるため、途中参加したプレイヤーも最新の解放状態を反映します

### 未解放色の使用制限

未解放の色のアイテム/ブロックは入手・設置はできるものの、以下の用途では使用できません（各制限は Cloth Config で ON/OFF 可能）:

- クラフト（祭壇のレシピは除外）
- ブロックへの使用・インタラクション
- ツールとしての使用
- 攻撃
- 飲食・アイテムの使用
- 装備
- 燃料
- エンチャント
- 村人との取引
- ピグリン（ピグリンが拾わず、物々交換もできません）
- ボスへのダメージ

### ボスと色の対応

- ボスごとに対応色があり、対応色が未解放の間はそのボスにダメージを与えられません
- デフォルトは ウィザー=黒、エンダードラゴン=紫。設定 `bossColors`（`エンティティID=色名` のリスト）で変更可能です

## データ（カラータグ）

- 16色 × item/block の計32個のタグを `data/colorprogress/tags/{item,block}/color/` に同梱し、バニラの全アイテム/ブロックを色ごとに分類済みです
- タグはデータパックで上書き可能です（色の分類を差し替えられます）
- 再生成は `./gradlew runDatagen`。ヘッドレス環境では 26.2 のクライアント datagen が OpenGL を起動するため、GL ライブラリを `LD_LIBRARY_PATH` に指定する必要がある点に注意してください

## 設定

ModMenu の設定ボタン（Cloth Config）から編集できます。保存先は `config/colorprogress.toml`。

| 設定 | 内容 |
|---|---|
| `requiredTypesPerColor` | 色ごとの解放しきい値（必要アイテム種類数） |
| `bossColors` | ボスと対応色のマッピング |
| `craftingExemptRecipes` | クラフト制限の除外レシピ |
| `restrictions` | 上記の各使用制限の ON/OFF |

## B1 研究課題（未実装）

- Iris ベースのグレースケールシェーダーは意図的に未実装です（B1 研究課題）。未解放色を実際にグレー表示する描画統合は今後の課題です
- クライアント側の接続ポイントは `GrayscaleHook.onUnlockStateChanged(mask)`（`src/client/kotlin/net/yukulab/colorprogress/GrayscaleHook.kt`）。解放状態の変化時に呼び出されるため、ここに Iris シェーダー連携を実装する想定です
- 現時点の視覚的な影響はクライアント側の状態スタブ（`ClientUnlockState` / `ClientUnlockView`）のみです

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

Java 25 以上が PATH にあれば direnv は不要です。

## ビルド・実行・テスト

```bash
./gradlew build              # ビルド（成果物は build/libs/ に出力）
./gradlew runClient          # 開発用クライアント起動
./gradlew runServer          # 開発用サーバー起動
./gradlew runDatagen         # データジェネレーション実行
./gradlew test               # ユニットテスト
./gradlew runGameTest        # サーバーサイドゲームテスト
./gradlew runClientGameTest  # クライアントサイドゲームテスト
```

## プロジェクト構成

```
src/
├── main/           # サーバーサイド & 共有コード
│   ├── kotlin/     #   エントリポイント、色判定/解放状態、祭壇、使用制限、同期、設定
│   ├── java/       #   サーバーサイド Mixin
│   └── resources/  #   fabric.mod.json、Mixin 設定（生成タグは src/main/generated に出力）
├── client/         # クライアント専用コード
│   ├── kotlin/     #   クライアントエントリポイント、Altar 画面、ModMenu 統合、DataGen
│   ├── java/       #   クライアントサイド Mixin
│   └── resources/
└── gametest/       # ゲームテスト
    └── resources/  #   テスト用 fabric.mod.json
```

## ライセンス

[CC0 1.0 Universal](LICENSE)

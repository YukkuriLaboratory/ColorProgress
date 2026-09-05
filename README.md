# ColorProgress

ブロック全てがグレースケールになってしまった、色彩の失われた世界。祭壇（Altar）に同色のブロック/アイテムを種類単位で捧げて16色を解放し、色を取り戻しながらボス討伐を目指す Fabric Mod です。

企画の詳細: [YukkuriLaboratory/idea#1](https://github.com/YukkuriLaboratory/idea/issues/1)

## 遊び方

1. 新しくワールドを作成します（全16色は最初からロックされた状態で始まります）
2. 管理者コマンド `/colorprogress altar place` を実行して祭壇（Altar）を設置します（撤去は `/colorprogress altar remove`）
3. 祭壇を右クリックして画面を開き、各色に対応したブロック/アイテムを捧げます
4. 同色のアイテムを「必要種類数」の種類数だけ捧げると、その色が解放されて世界が少しずつ色づきます
5. 16色すべてを解放し、ボス討伐を目指しましょう

- 祭壇は破壊できず、クラフトや採取でも入手できません。設置と撤去はコマンドからのみ行えます

## ゲームプレイ

### グレースケールの世界と色の解放

- 世界は未解放の色がグレースケールに失われている、というコンセプトの Mod です
- 解放対象は羊毛（染料）と同じ全16色。各色に「解放に必要なアイテム種類数」のしきい値が定められており、祭壇にその色に属するブロック/アイテムを**種類単位**で捧げるとカウントが進み、しきい値に達するとその色が解放されます
- しきい値は Cloth Config で色ごとに設定可能（デフォルト: 16種類/色）
- 解放状態はワールド単位でサーバー（ホスト）側に保存するサーバー権限方式です。シングルの LAN 公開によるマルチプレイを想定しており、参加時と解放時に全プレイヤーへ同期されるため、途中参加したプレイヤーも最新の解放状態を反映します

### 祭壇（Altar）

- 祭壇は破壊できないブロックです。クラフトレシピ・ルート・クリエイティブタブからの入手手段はなく、管理者コマンドでのみ設置・撤去できます
    - 設置: `/colorprogress altar place [pos]`（座標省略時は実行者の現在位置）
    - 撤去: `/colorprogress altar remove [pos]`（座標省略時は実行者の視線先。コンソールから実行する場合は座標の指定が必要です）
    - いずれのコマンドも権限レベル 2 が必要です
- 祭壇の画面には16色の解放状況を一覧するパネル（4x4）があります。各マスには対応する羊毛のアイコンを表示し、未解放の色は「捧げた種類数/必要種類数」、解放済みの色は「解放済み」ラベルで示されます

### 色名の表示

- アイテムのツールチップに、そのアイテムが分類される色の名前を表示します
- 視点の先にあるブロックの色名をクロスヘアの横に表示します
- 色名にはバニラの `color.minecraft.*` 翻訳キーを使用しているため、クライアントの言語設定に追従します（日本語環境では「茶色」など）

### 未解放色の使用制限

未解放の色のアイテム/ブロックは入手・設置はできるものの、以下の用途では使用できません（各制限は Cloth Config で ON/OFF 可能）:

- クラフト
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
| `craftingExemptRecipes` | クラフト制限の除外レシピ（デフォルトは空） |
| `restrictions` | 上記の各使用制限の ON/OFF |
| `autoDeployShaderpack` | Iris がある環境で同梱の B1 シェーダーパックを自動配置・有効化するか（デフォルトは有効） |

## B1 研究課題（プロトタイプ）

- 未解放色をグレースケール表示する描画統合の実現方法について B1 研究課題として調査を行い、結果を [docs/dev/b1-grayscale-research.md](docs/dev/b1-grayscale-research.md) にまとめています
- 調査に基づく Iris 用のプロトタイプシェーダーパックを `docs/dev/b1/shaderpack/` に同梱しています。`runClientGameTest` で実描画の自動検証（全ロック時はグレースケール、赤解放時は赤のみ復元）まで通過済みです。なお MC 26.2 の Iris では composite だけのパックでは地形が描画されないため、パックには `gbuffers_terrain` が必須です（詳細は研究ノート参照）
- Iris が導入された環境では、Mod jar に同梱されたシェーダーパックがゲーム起動時に `<ゲームディレクトリ>/shaderpacks/ColorProgress-B1/` へ自動配置されます。Iris でシェーダーパックを未選択の場合に限り `ColorProgress-B1` を自動選択して有効化し、別のパックが選択済みならその選択を尊重します。自動デプロイは設定 `autoDeployShaderpack` で無効化できます。グレースケール表示には Iris と Sodium の導入が必要です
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

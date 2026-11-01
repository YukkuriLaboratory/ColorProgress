# ColorProgress

ブロック全てがグレースケールになってしまった、色彩の失われた世界。色彩の社（Color Shrine）に同色のブロック/アイテムを種類単位で捧げて16色を解放し、色を取り戻しながらボス討伐を目指す Fabric Mod です。

企画の詳細: [YukkuriLaboratory/idea#1](https://github.com/YukkuriLaboratory/idea/issues/1)

## プレイヤーガイド

### 動作環境

- Minecraft 26.3
- Java 25 以上

### 前提MOD（必須）

- [Fabric Loader](https://fabricmc.net/use/) 0.19.5 以上（インストーラーはリンク先から）
- [Fabric API](https://modrinth.com/mod/fabric-api) 0.161.0+26.3 以上
- [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin)
- [Cloth Config](https://modrinth.com/mod/cloth-config) 26.3.158 以上

### 推奨MOD（任意）

- [Iris](https://modrinth.com/mod/iris) 1.11.6+26.3-fabric ＋ [Sodium](https://modrinth.com/mod/sodium) mc26.3-0.9.2-fabric
    - グレースケール表現の本体です。Iris 導入時は同梱のシェーダーパックが初回起動時に自動デプロイ・自動有効化されます
    - 無くても起動・進行は可能ですが、世界はカラーのまま表示されます
    - 26.3 では Iris 1.11.6+26.3-fabric と Sodium mc26.3-0.9.2-fabric のペアを使ってください
- [ModMenu](https://modrinth.com/mod/modmenu) (26.3 対応版は現在 21.0.0-beta.1)
    - ModMenu の設定ボタンから設定画面を開くために使用します

### 遊び方

1. 世界は全16色がロックされた状態で始まります。セットアップは不要で、新規ワールドでも既存ワールドへの導入でも同じです
2. 管理者が `/colorprogress altar place` を実行して色彩の社を設置します（OP 権限レベル 2 が必要。座標省略時は実行者の位置、`/colorprogress altar place <x> <y> <z>` のように座標指定も可能。`/colorprogress altar place <x> <y> <z> <facing>` で正面の方角を指定できます）
3. 色彩の社を右クリックして画面を開き、ブロック/アイテムを入れて「奉納」ボタンを押します
4. 同色の異なる種類を規定数（既定 16 種類）集めると、その色が解放されて世界が少しずつ色づきます
5. 色彩の社の画面では鳥居を囲む16色の台座で進捗を確認できます。解放済みの色には狐火が灯り、台座ホバーで進捗、クリックで納品一覧を確認できます。ポーションを奉納した場合は「治癒のポーション」のように何のポーションかが奉納時と納品一覧に表示されます
6. 色彩の社の撤去は `/colorprogress altar remove` です（省略時は視線先の色彩の社。コンソールからは座標指定が必要です）

色彩の社についての注意:

- 色彩の社は破壊できず、レシピもなく、クリエイティブタブにも出ません。通常の設置・撤去はコマンドで行い、ボスへの追跡時には鳥居へ置き換わります
- 進行はワールド単位でサーバー（ホスト）側に保存され、マルチ/LAN では参加時と解放時に全プレイヤーへ同期されます。ワールドをまたいだ進行の持ち越しはありません

全16色解放後に管理者が `/colorprogress boss unlock` を実行すると、色彩の社の「ゴンたろうを追いかける」ボタンを使えます。押すと幅8・高さ8・奥行き3マスの範囲を鳥居へ置き換え、装飾床を地面に合わせて設置します。周囲には物を置かず、黒いモヤのゲートをくぐって決戦場へ進んでください。初回討伐後の帰還用鳥居は保存された入口につながります。

### 設定

ModMenu の設定ボタン（Cloth Config）または `config/colorprogress/general.toml` を直接編集できます。

- `requiredTypesPerColor`: 色ごとの解放に必要なアイテム種類数（既定: 各色 16）
- `bossColors`: ボスと対応色のマッピング（`エンティティID=色名` のリスト。既定: `minecraft:wither=black`, `minecraft:ender_dragon=purple`, `minecraft:evoker=gray`, `minecraft:piglin_brute=yellow`, `minecraft:elder_guardian=cyan`, `minecraft:warden=green`）
- `gontaro`: ボス「ゴンたろう」関連の設定（汎用ボスの対応色 `bossColors` とは別枠の折りたたみカテゴリ）
    - `gontaro.maxHealth`: 最大体力（既定: 640）
    - `gontaro.summonCount`: ボス戦フェーズごとの各種召喚モブ数（既定: 4。エンダーマイト・シルバーフィッシュ・フグ・ハチは5倍、ヴェックスは3倍、ファントムは2倍、イリュージョナーは半分（端数切り捨て）。灰色はラクダハスクとハスク・パーチドの騎乗組数。赤フェーズのTNTは安全地帯が移る3ウェーブで、この設定の影響を受けません）
    - `gontaro.guardianSummonMultiplier`: ガーディアンだけの召喚数倍率（既定: 1.0、範囲: 0.5〜1.5）。基本召喚数に掛けて端数を切り捨てます。基本数4なら0.5で2体、1.0で4体、1.5で6体です。基本数1・倍率0.5なら0体になり、フグや他の召喚モブ数には影響しません。
    - `gontaro.forcedPhaseTicks`: 現在のフェーズの経過時間に達すると召喚体を全て消去する時間 tick（既定: 24000）
    - `gontaro.breathIntervalTicks`: ブレス発射間隔 tick（既定: 100。ブレスはゴンたろうの口ではなく周回する筆の先端から放たれます）
    - `gontaro.breathStopTicks`: ボス戦中に筆へ矢などの投射物を当てると、この時間ブレスの発射と筆の周回を止める tick（既定: 200。停止中の再命中では延長されず、飛行中・残留中のブレスには影響しません）
    - `gontaro.breathStopCooldownTicks`: ブレス停止の終了後、筆を再中断できるまでの tick（既定: 200、最小: 0）。停止中・クールタイム中も、命中時の音とパーティクルは周囲のプレイヤーに共有されます。
- `restrictions`: 未解放色の各使用制限の ON/OFF（11 カテゴリのトグル。詳しくは次節）
- `autoDeployShaderpack`: Iris 導入時に同梱シェーダーパックを自動デプロイ・有効化するか（既定: true。Iris を他の用途に使っていて自動選択を外したい場合は false に）
- `craftingExemptRecipes`: クラフト制限から免除するレシピ ID の一覧（既定: 空）

ヴェックスがアリーナの外へ逃げた際の救出先は、ゴンたろう本人の現在位置です。救出時は以前の移動目標と突進状態を解除します。

### 未解放色の制限

未解放の色のアイテム/ブロックは入手・設置はできますが、以下の用途では使えません（制限ごとに ON/OFF 可能）:

- クラフト
- ブロックとのインタラクト（未解放色のブロックの GUI を開けません）
- ツール性能（素手相当になります）
- 攻撃
- 食事・ポーションなどアイテムの使用
- 装備
- 投擲
- 燃料
- エンチャント
- 村人との取引
- ピグリンによる金の拾得と物々交換

一方で、採掘・拾得・設置・Q キーでの破棄は制限されません。

また、ボスは対応色が未解放の間はダメージを与えられず、実質無敵です（既定はウィザー=黒、エンダードラゴン=紫、エヴォーカー=灰色、ピグリンブルート=黄色、エルダーガーディアン=青緑色、ウォーデン=緑色）。

グレースケール表示の例外:

- 色彩の社のワールドブロックは常にカラーで表示されます
- 色彩の社の画面の UI はカラーのままです（捧げものの色を確認するため）

## 詳細仕様

### グレースケールの世界と色の解放

- 解放対象は羊毛（染料）と同じ全16色。各色に「解放に必要なアイテム種類数」のしきい値があり、色彩の社にその色に属するブロック/アイテムを**種類単位**で捧げるとカウントが進み、しきい値に達するとその色が解放されます
- 解放状態はワールド単位でサーバー（ホスト）側に保存するサーバー権限方式で、シングルの LAN 公開によるマルチプレイを想定しています。参加時と解放時に全プレイヤーへ同期されるため、途中参加のプレイヤーも最新の解放状態を反映します

### 色彩の社コマンド

- 設置: `/colorprogress altar place [pos] [facing]`（座標省略時は実行者の現在位置、`facing` は正面の方角 `north`/`south`/`east`/`west`。省略時は `north`）
- 撤去: `/colorprogress altar remove [pos]`（座標省略時は実行者の視線先。コンソールから実行する場合は座標の指定が必要）
- グレースケール: `/colorprogress grayscale on|off`（世界のグレースケールを強制ON/OFF。通常は全色解放時に自動でONになり、`off` で色を取り戻します）
- いずれのコマンドも権限レベル 2 が必要です

### 色名の表示

- アイテムのツールチップに、そのアイテムが分類される色の名前を表示します
- 視点の先にあるブロックの色名をクロスヘアの横に表示します
- 色名にはバニラの `color.minecraft.*` 翻訳キーを使用しているため、クライアントの言語設定に追従します（日本語環境では「茶色」など）

### 色の割り当て

色の割り当ては `config/colorprogress/color-assignments.toml`（`/colorprogress color` コマンド）で行います。datapack タグによる色上書きは廃止しました（shader が反映しないため）。

## 開発者向け

### 戦闘テスト用コマンド

以下は `runClient` / `runServer` など Fabric の開発環境でのみ登録されます。プレイヤーから実行し、権限レベル 2 が必要です。

- `/colorprogress dev boss start <phase>`: 指定したフェーズ（1〜16）からゴンたろう戦を開始します。全16色とボスコンテンツを解放し、実行者をサバイバルに切り替えてアリーナへ転送します。体力は設定された最大値まで全回復して開始します。全滅して再入場待ちになった後も、フェーズを指定し直して再戦できます。他のプレイヤーが戦闘を続けている間は開始できません。
- `/colorprogress dev kit`: ネザライト防具一式・ネザライトの剣・弓を各1点、矢256本、ステーキ64個、通常の金リンゴ10個、治癒のスプラッシュポーション（即時回復I）10本を受け取ります。防具・剣・弓はそれぞれエンチャントテーブルの30レベル相当で毎回ランダムにエンチャントされます。装備はインベントリに入り、入り切らないアイテムは足元に落ちます。

フェーズ番号は次の順です。

| 番号 | 色 | 番号 | 色 |
| --- | --- | --- | --- |
| 1 | 緑 | 9 | 黄色 |
| 2 | 白 | 10 | 茶色 |
| 3 | 赤紫色 | 11 | 青緑色 |
| 4 | 桃色 | 12 | 空色 |
| 5 | 赤 | 13 | 黄緑色 |
| 6 | 灰色 | 14 | 青 |
| 7 | 橙色 | 15 | 紫 |
| 8 | 薄灰色 | 16 | 黒 |

### B1 研究（グレースケール描画）

- グレースケール表示の描画統合は B1 研究課題として調査し、[docs/dev/b1-grayscale-research.md](docs/dev/b1-grayscale-research.md) にまとめています
- Iris 用プロトタイプシェーダーパックは `docs/dev/b1/shaderpack/` に同梱し、Mod jar にもバンドルして実行時に自動デプロイします。`runClientGameTest` で実描画の自動検証（全ロック時はグレースケール、赤解放時は赤のみ復元、色彩の社は常時カラー）まで通過済みです
- 実装の詳細（シェーダー構成、Iris/Sodium の接続ポイント、フック一覧）は研究ノートと [docs/dev/](docs/dev/) 配下のノートを参照してください

### 開発環境のセットアップ

Nix + direnv を使用する場合（Java 25 を含む devShell が有効になります）:

```bash
direnv allow
```

Java 25 以上が PATH にあれば direnv は不要です。

### ビルド・実行・テスト

```bash
./gradlew build              # ビルド（成果物は build/libs/ に出力）
./gradlew runClient          # 開発用クライアント起動
./gradlew runServer          # 開発用サーバー起動
./gradlew runDatagen         # データジェネレーション実行
./gradlew test               # ユニットテスト
./gradlew runGameTest        # サーバーサイドゲームテスト
./gradlew runClientGameTest  # クライアントサイドゲームテスト
```

- ヘッドレス環境では `scripts/run-clienttest-headless.sh runClientGameTest` を使用します。専用の Weston headless と Xwayland を自動起動し、ユーザーのデスクトップには表示しません。Weston はリポジトリで固定した Nix の依存関係から取得し、ログは `build/reports/client-headless/weston.log` に保存します。`COLORPROGRESS_DISPLAY` は使用できません。
- 描画・シェーダー系のバグ修正は、クライアントゲームテストの画像検証ケース（`takeScreenshot` + ピクセルアサーション）で再現・回帰固定する方針です

### プロジェクト構成

```
src/
├── main/           # サーバーサイド & 共有コード
│   ├── kotlin/     #   エントリポイント、色判定/解放状態、色彩の社、使用制限、同期、設定
│   ├── java/       #   サーバーサイド Mixin
│   └── resources/  #   fabric.mod.json、Mixin 設定
├── client/         # クライアント専用コード
│   ├── kotlin/     #   クライアントエントリポイント、色彩の社（Altar）画面、ModMenu 統合、DataGen
│   ├── java/       #   クライアントサイド Mixin
│   └── resources/
└── gametest/       # ゲームテスト
    └── resources/  #   テスト用 fabric.mod.json
```

## ライセンス

[CC0 1.0 Universal](LICENSE)

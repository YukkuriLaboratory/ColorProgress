---
name: mod-config-entry
description: "Cloth Config (AutoConfig) + ModMenu の設定項目追加の完全手順。ModConfig フィールド追加から lang/datagen・翻訳テスト・README まで、翻訳キー(text.autoconfig.<modid>/<config>.option.<field>)の漏れを防ぐチェックリストを提供する。config追加,設定項目追加,翻訳キー未設定,ModMenu設定画面を扱うとき必須"
---

# /mod-config-entry — 設定項目追加の完全手順

ColorProgress プロジェクトで **ModConfig (Cloth Config AutoConfig) に新しい設定項目を追加する** ときの標準手順。
「GUI に生キー(`text.autoconfig.colorprogress/general.option.xxx`)が出る」「lang 追加忘れ」はこの手順で防ぐ。

## 背景: 翻訳キーの導出規則

Cloth Config は設定項目のラベルを以下のキーで引く:

```text
text.autoconfig.<modid>/<config名>.option.<フィールド名>
```

このプロジェクトでは `modid=colorprogress`, config名=`general`。
**キーは自動導出されるため、翻訳を書かなければ GUI には生キーが表示される** — コンパイルは通り、サーバーテストも全て緑のまま見逃される。

### ツールチップ (`.@Tooltip`) は使っていない

AutoConfig は `<ラベルのキー>.@Tooltip` の翻訳を **`@ConfigEntry.Gui.Tooltip` を付けたフィールドにしか表示しない**。
このプロジェクトの ModConfig はツールチップを使っておらず、注釈なしで書いた `.@Tooltip` の翻訳は画面に出ないまま古くなる
(以前は召喚倍率の既定値を 1.0 と書いたまま、実際の既定値 4.0 に追従していなかった)。

- 注釈のないフィールドに `.@Tooltip` キーを追加しない。`ConfigTooltipKeysTest` (ユニットテスト) が LangEntries と生成 JSON の両方で検出して落ちる
- ツールチップを導入する場合は GUI の変更として扱い、`@ConfigEntry.Gui.Tooltip` と `.@Tooltip` キーを同時に追加し、`ConfigLangClientGameTest` にも検証を追加する
- 説明文に既定値を直書きすると、初期値の変更時に追従漏れが起きる。既定値は README の「設定」節に書く

ネストしたフィールド(折りたたみオブジェクト内の子フィールドなど)は **親パス込み** のキーになる:

```text
text.autoconfig.<modid>/<config名>.option.<親>.<子>
```

既存例: `requiredTypesPerColor.white`, `restrictions.trade` など。

### lang のデータフロー (datagen 駆動)

1. `src/client/kotlin/net/yukulab/colorprogress/datagen/LangEntries.kt` — `LangEntry(key, english, japanese)` リストが**唯一の正**
2. `EnglishLanguageProvider` / `JapaneseLanguageProvider` がそれを `add()` する
3. `./gradlew runDatagen` が `src/main/generated/assets/colorprogress/lang/{en_us,ja_jp}.json` を再生成
4. **generated の JSON はコミット対象**。`runDatagen` の差分も必ずコミットに含める

> `src/main/generated/` を手編集するのは禁止。次の datagen で消える。

## 型・構造別の作業分岐

| 種類 | キー | 既定値テスト | GUI / 備考 |
|------|------|--------------|------------|
| トップレベル `Int` など | `option.<field>` | `assertEquals(既定値, config.<field>)` | 素の `Int var` は数値ボックスで自動レンダリング |
| トップレベル `Boolean` | `option.<field>` | `assertTrue` / `assertFalse` | トグルとして表示 |
| ネスト項目 | `option.<親>.<子>` | 親オブジェクト経由で既定値検証 | 親ラベルと各子ラベルを**個別に** LangEntries へ追加 |
| `MutableList<String>` などリスト | `option.<field>` | 要素まで比較(空が契約なら `isEmpty()`) | 文字列リスト UI で表示 |
| 折りたたみオブジェクト | `option.<field>` (親) | — | 既存コードと同じ `@ConfigEntry.Gui.CollapsibleObject` を使用 |

その他の UI 制約(数値範囲など)を付ける場合は、導入中の Cloth Config バージョンで利用可能な具体的なアノテーションを既存コードまたは公式 API で確認してから付けること(存在しないアノテーション名を推測で書かない)。

## 追加手順 (全 7 ステップ)

| # | ファイル / コマンド | やること |
|---|---------------------|----------|
| 1 | `src/main/kotlin/net/yukulab/colorprogress/ModConfig.kt` | `var <field>: <型> = <既定値>` を追加 + JP の KDoc。上表の分岐に従い必要なら `@ConfigEntry.Gui.CollapsibleObject` 等 |
| 2 | `src/test/kotlin/.../ModConfigDefaultsTest.kt` | 既定値アサーションを追加 (construction-only でなく**具体値**) |
| 3 | `src/client/kotlin/.../datagen/LangEntries.kt` | **ラベルの LangEntry (en+ja) は必須**。`.@Tooltip` は追加しない(上記「ツールチップ」参照)。既存エントリと同一フォーマットで、系統の近い位置に挿入 |
| 4 | `./gradlew runDatagen` | generated JSON を再生成し、`en_us.json`・`ja_jp.json` の双方に追加したキーが生成されたことを差分(キー名・内容)で確認 |
| 5 | `src/gametest/kotlin/.../ConfigLangClientGameTest.kt` | `translations` リストにラベルの `Translation(...)` を追加 |
| 6 | `README.md` の「設定」節 | `<field>` 箇条書きを既定値付きで追加 |
| 7 | 検証 (下表) | 4 ゲート全緑 |

### 検証ゲート (これを省略しない)

```bash
./gradlew test                                         # ユニット (ModConfigDefaultsTest・ConfigTooltipKeysTest を含む)
./gradlew runGameTest                                  # サーバーサイド
./scripts/run-clienttest-headless.sh runClientGameTest # クライアントサイド (ConfigLang を含む)
./gradlew build                                        # 最終統合 (check が gametest も走る)
```

**重要**:

- `run-clienttest-headless.sh` は引数をそのまま `./gradlew` に渡すラッパーなので、**`runClientGameTest` タスク名を必ず明示する**。専用の Weston headless と Xwayland を自動起動するため、`COLORPROGRESS_DISPLAY` は指定しない。
- `runGameTest` は **クライアント gametest を含まない**。翻訳キーはクライアント側テストでしか検知できない

## 検出テストの役割分担

- `ConfigLangClientGameTest` — 指定キーが `I18n.get()` で生キーでなく**かつ期待文字列を含む**かを ja_jp/en_us 両方で検証。新項目追加時は**ここに追記しないと RED→GREEN にならない**。アサーションは先頭の失敗で止まる即報式なので、複数キーの欠落を調査したい局面では一時的に失敗集約へ書き換えてよいが、コミットには残さず元に戻すこと
- `ConfigScreenClientGameTest` — `requiredTypesPerColor` の折りたたみを展開し、16 色の整数入力とそのラベルが正しく表示されることを検証する。**新しいトップレベル項目・他型の項目・ツールチップはこのテストの検査対象ではない**ため、生キー漏れの網羅的バックストップとしては機能しない — 翻訳の保証は `ConfigLangClientGameTest` への追記で取ること
- `ConfigTooltipKeysTest` — `.@Tooltip` の翻訳キーが `@ConfigEntry.Gui.Tooltip` 付きのフィールドにだけ存在することを、LangEntries と生成 JSON (en_us/ja_jp) で検証する。`runDatagen` の再生成忘れもここで落ちる

推奨 TDD 順序: **先に 5 (テスト) を書く → client test RED → 3–4 (lang) → client test GREEN**。これで「キー忘れ」をテスト自体が再現・回帰固定する。

## よくある漏れ (チェックリスト)

設定項目追加の PR/作業完了前に全て確認:

- [ ] LangEntries.kt にラベルが両言語で入っている (注釈のないフィールドに `.@Tooltip` を足していない)
- [ ] `./gradlew runDatagen` を実行し generated JSON が更新されている (差分がコミットに含まれる)
- [ ] ConfigLangClientGameTest の `translations` に追記した
- [ ] クライアント gametest を実際に流した (`run-clienttest-headless.sh runClientGameTest`)
- [ ] README「設定」節を更新した
- [ ] ModConfigDefaultsTest に既定値アサーションがある

## 補足

- AutoConfig 登録 (`AutoConfig.register(ModConfig::class.java, ...)`) は `ColorProgress.onInitialize()` で済んでいる — 新フィールドに登録作業は不要
- シリアライズは TOML、保存先は `config/colorprogress/general.toml`。生成 JSON ではなくこちらがユーザー設定の実体
- 既存の `general.toml` に書かれた値はコードの初期値より優先される。初期値を変えても既存ファイルの値は変わらない (画面のリセットボタンでは新しい初期値に戻る)
- 使用側では `coerceAtLeast(1)` などの防御コーディングを推奨 (手編集 TOML 由来の不正値対策)

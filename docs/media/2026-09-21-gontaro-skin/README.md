# 2026-09-21 ゴンたろう 16色スキン関連素材

ゴンたろうの 16 色分スキン（テクスチャ）の話で共有された参考画像です。元は Discord の添付ファイルで、CDN リンクが期限切れになるためリポジトリに退避しています。

- `altar_fox.png` — 博士（しう）が共有したキツネのテクスチャ。16 色分の色差分を用意する際の元ネタ（issue #2）
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1551516485288198244

補足: 16 色分のテクスチャ本体は 2026-09-22 に助手の魔理沙から提供されました（下記 `provided/`）。詳細は issue #2 を参照。

## 提供されたスキン（`provided/`）

助手の魔理沙から提供されたテクスチャ一式です（**黒以外の15色分**）。

- `provided/altar_fox._color.zip` — 提供時のオリジナル zip
- `provided/altar_fox_<color>.png` — 展開済みの15枚。**224x80** で `gontaro_base.png` および現行の `gontaro_phase_*.png` と同一サイズ（モデル差し替えなしで置き換え可能）
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1551902159279362068

実装時は `src/main/resources/assets/colorprogress/textures/entity/boss/gontaro_phase_<color>.png` にリネームして配置し、datagen の生成（`BossTextureGenerator`）を外します（黒フェーズは `gontaro_base.png` をそのまま使用）。詳細は issue #2 を参照。

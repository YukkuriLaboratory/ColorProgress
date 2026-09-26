# 2026-09-26 テストプレイ報告素材（第2弾）

博士（しう）が 2026-09-26 のテストプレイで共有した画像・動画と、提供されたアイテム画像素材です。元は Discord の添付ファイルで、CDN リンクが期限切れになるためリポジトリに退避しています。実装時の参照用に置いているもので、ビルド成果物には含めません。

## スクリーンショット

- `pig-red-only.png` — 赤のみ解放状態のブタ。肌の一部が赤く戻ってしまっている（issue #21）
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1553348893423575102
- `growing-wheat-colored.png` — 成長途中の小麦だけが着色されている畑（issue #22）
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1553348995324186686

## 動画（ビートルートの未着色、issue #23）

- `beetroot/beetroot-crop-uncolored.mp4` — 赤解放・黄緑＆緑未解放で生育させたビートルート。成長中・完全成長・ドロップアイテムが未着色で、拾ってインベントリに入れると着色される
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1553349157748604993
  - 元ファイル: `javaw_2026-09-26_13-42-28-482.mp4`（43,225,049 bytes / 1920x1080 / 60fps / 14.04 秒）。リポジトリ容量のため **1280x720・CRF30・音声なしに再エンコード**しています（1.0MB）
- `beetroot/beetroot-t02s.png` / `-t06s.png` / `-t10s.png` / `-t14s.png` — 上記動画の静止フレーム（2/6/10/14 秒地点）。issue に書いた画素値の根拠

## 提供されたアイテム画像素材（`provided/`、issue #24）

`color_brush.zip`（84,106 bytes）として提供された色彩の筆のアイテム画像一式です。レビューしやすいよう展開済みのファイルも同じディレクトリに置いています（zip が原本）。

- `provided/color_brush.png` — 現行の `src/main/resources/assets/colorprogress/textures/item/color_brush.png` とは別物
  （sha256 先頭12桁: 提供 45624eecf5aa / 現行 6bb28240232e）
- `provided/color_brush_<色>.png` — 16 色分。現在どこからも参照されていない（用途は未決定）
- `provided/color_brush.json` — item モデル（`format_version: 26.3`、三人称・一人称・地面の display 調整入り）
  - 元メッセージ: https://discord.com/channels/383631251573047296/1001381185173323797/1553349282311053484

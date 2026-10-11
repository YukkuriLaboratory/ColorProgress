# 解放済みの色を光源の明るさから切り離す (#44)

## 原因

HSV フォールバック（`lib/colorprogress_hsv_classify.glsl` の `colorprogressApplyHsv`）と
農場動物の種別判定（`lib/colorprogress_entity_classify.glsl`）は、**ライトマップ適用後**の色を
判定に使っていた。`MIN_VALUE = 0.08` は明度の下限なので、暗所ではテクスチャ本来の色（明度
1.0 近く）でもライトマップ倍率をかけた `hsv.z` が 0.08 未満になり、解放済みの dye でも
輝度への置換（白黒化）が走っていた。昼は明度が足りるため色が残るという報告どおりの挙動。

対象は色 ID を持たないフラグメントのみ（エンティティ・地形・水・パーティクルなど）。
色 ID 付きのアイテム／ブロックは解放ビットだけを見るので影響しない。

## 修正

判定（色相・彩度・明度の HSV とアンカー距離）を **ライトマップ適用前** のテクスチャ色
（`texture(gtexture, texcoord) * glcolor`）で行い、白黒化のミックス先だけライト適用後の色にする。

- `colorprogressApplyHsv(unlit, lit)` / `colorprogressApply(id, unlit, color)` /
  `colorprogressApplyFarmAnimal(entityId, unlit, color)` に分離したパラメータを追加
- `lib/gbuffers_textured_lit.fsh` はライトマップを掛ける前に `unlit` を確保して渡す
- ライトマップを持たない `lib/gbuffers_textured.fsh` / `lib/gbuffers_basic.fsh` /
  `gbuffers_lightning.fsh` は同一色を両方に渡す（挙動不変）

暗い場所が暗く見えること自体（ライトマップによる陰影）は維持される。完全な闇で黒くなる
のは許容で、色味の消失だけを防ぐ。

## 検証

- `glslangValidator -S frag` で `gbuffers_textured_lit` / `gbuffers_textured` /
  `gbuffers_basic` / `gbuffers_lightning` / `gbuffers_entities` / `gbuffers_terrain_solid` /
  `gbuffers_water` のフラグメントシェーダーがエラーなしでパースされること（include を
  インライン展開した上で検証）。
- 回帰は `GrayscaleDarknessClientGameTest` で固定する。密閉した光源ゼロの石室に赤ヒツジ
  （HSV フォールバック経路。ウール系ブロックやアイテムは明示色 ID を持つため本件の対象外）
  を置き、シェーダーOFF 基準画像でコート座標を選んだうえで mask=RED と mask=0 で撮影する。
  - 修正前の再現（旧シェーダー）: 解放状態でも全コート画素が `(5,5,5)` に白黒化
    （retained=0/1035）
  - 修正後: 解放状態は `(12,3,3)` と赤優位を保持（retained=1035/1036）、ロック状態は
    `(5,5,5)` のまま（grayscale=1036/1036）
  - スクリーンショット: `build/dark-off.png` / `build/dark-red-unlocked.png` /
    `build/dark-all-locked.png`
  - 昼光条件下の既存クライアントゲームテスト（`GrayscaleShaderClientGameTest` 等）は、昼の
    ライトマップが近似の定数倍で色相をほとんど動かさないため判定は変わらない（本修正込みで
    全クライアント・サーバーゲームテスト通過を確認）。ヘッドレス実行インフラは Linux 用
    （Weston + Xwayland）のため macOS では要 `runClientGameTest`（可視ウィンドウ）実行。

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
- 画素検証（夜間・洞窟で解放済みヒツジ等の色が残ること）のワールド内確認は今回の受け入れ
  条項に応じて別途実施する。既存の昼光条件下のクライアントゲームテスト
  （`GrayscaleShaderClientGameTest` 等）は、昼のライトマップが近似の定数倍で色相を
  ほとんど動かさないため判定結果が変わらない前提で regression を共有する。

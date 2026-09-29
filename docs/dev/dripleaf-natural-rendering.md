# 自然生成のドリップリーフの描画確認 (#43)

`WaterloggedBigDripleafClientGameTest` は、従来の水没した大きな葉に加え、自然生成に近い水面の配置を二種類確認する。

- 大きなドリップリーフ: 水源と同じ位置に `big_dripleaf_stem[waterlogged=true]`、その上に葉。
- 小さなドリップリーフ: 水源と同じ位置に `small_dripleaf[half=lower,waterlogged=true]`、その上に乾いた上半分。Minecraft 26.3 に `small_dripleaf_stem` という別ブロックは存在しない。

各配置をシェーダー OFF、全色ロック、青のみ解放、青と緑を解放した状態で撮影する。水と葉の領域で、ロック中は元画像と同じ形のグレースケール、青のみで水、青と緑で葉が復元されることを画素で検証する。

この再現配置では、シェーダー OFF と青・緑解放時の水と葉に欠けは見つからなかった。報告画像の個体と同じブロック状態かは不明なため、現地で再発する場合は F3 の Targeted Block と座標を記録して追加検証する。

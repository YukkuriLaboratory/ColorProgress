# ReplayMod レジストリ同期互換処理（Issue #70）

## 前提と方式

Fabric は configuration の registry sync をクライアントスレッドへ enqueue する。実サーバーは完了返信を待つが、ReplayMod の sender は次のパケットをデコードする。ID 表の clear/rebuild と recipe sync のデコードが重なると、参加者の録画の再生でチャンク等の復元が失敗する（[ReplayMod#1180](https://github.com/ReplayMod/ReplayMod/issues/1180)）。録画ファイルを書き換える必要はない。

- **採用:** Fabric 本来の Runnable をクライアントスレッドで実行し、再生 sender だけ FutureTask で最大5秒待つ。クライアントスレッドから来た場合は直接実行する。
- **不採用:** sender 上での remap はメインスレッドの registry 読み取りとの競合を作る。無期限の待機は、時刻移動・終了処理が sender を待つとデッドロックする。
- **待機失敗:** タイムアウト・割り込み・実行失敗時は再生チャンネルを閉じ、例外でその処理を止める。未開始の remap は cancel し、遅れて別の再生へ作用させない。既に実行中の remap は割り込まない。同期未完了のままデコードを再開するフォールバックはしない。
- **返信:** 同じ再生接続だけ SyncComplete の送信を省く。再生には返信を待つサーバーがなく、configuration 終了後に送ると play の codec で ClassCastException になるため。通常接続は元の sendPacket を呼ぶ。

ColorProgress のペイロード処理・色の復元・シェーダーの処理は変更しない。

## 接続判定と更新時の扱い

対象 Context の packetListener から Connection と channel を取得し、次の両方を要求する。

1. channel が Netty の EmbeddedChannel。
2. pipeline のハンドラー（またはその親クラス）が ReplayMod の FullReplaySender / QuickReplaySender の完全修飾名に一致。

ReplayMod 2.6.28 の ReplayHandler.setup は、この pipeline を作成してからパケットを流す。本物のマルチは SocketChannel、統合サーバーは LocalChannel であり、録画用ハンドラーだけでは一致しない。EmbeddedChannel 単独では他 Mod と区別できない。スレッド名は変更可能で、同期再生も識別できない。グローバル getReplayHandler のリフレクションは当該接続と結び付かず、初期化・終了中の状態にも依存するため使わない。ReplayMod のクラスはロード／リンクしない。

クライアント専用 Mixin プラグインは ReplayMod がない場合は3つの互換 Mixin を適用しない。Fabric 内部 handler は ASM でメソッドの descriptor・static 属性・呼び出し先を事前確認する。見つからない／変わった場合は互換処理を無効にし、警告を一度だけ出す。追加で @Pseudo と require = 0 を使用する。警告は互換処理全体で一度に制限するため、後続の別原因の警告も省略される。再試行でのログ増殖防止を優先した診断上の制約である。

Fabric の receivePacket / lambda$receivePacket$0、Minecraft の connection/channel フィールド、ReplayMod の sender クラス名には依存する。将来の変更時には互換処理が無効になり、元の競合が戻る可能性がある。また、クライアントスレッドが5秒超停止した正常な再生も、安全側に倒して停止する。

## 回帰確認

通常の build は追加22件のユニットテストを含む。barrier と接続分類は Minecraft の起動・Bootstrap を必要としない。待機中のデコード抑止と可視性、メインスレッドからの直接実行、タイムアウト、割り込み、失敗、拒否、実行中タスクを interrupt しないこと、通常接続の不一致、Fabric の形状変更を検証する。

`ReplayRegistrySyncContractTest` は実依存の Fabric class と製品 Mixin の bytecode を読み、対象クラス・呼び出し先・引数・Coerce・require = 0 の整合性を確認する。また、本番の timeout 後処理が EmbeddedChannel を閉じ、後続パケットが decoder に届かず、キャンセル済み remap も実行されないことを確認する。実行は `./gradlew test --tests '*ReplayRegistrySyncContractTest'`。これは静的なフック契約と失敗処理のテストであり、Knot 上での Mixin 変換適用を自動起動するものではない。実際の適用は以下の実機再生・export で確認した。

実機確認では報告者の mrpack（Axiom 除外）と既存 mcpr のコピーを使い、修正前後それぞれ新規 JVM・新規インスタンスで24回再生する。専用 Weston headless を使い、デスクトップには接続しない。再生開始後9秒・13秒の壁時計時刻で、チャンク数・カメラ位置・DecoderException と PNG を記録する。ゲーム tick は失敗時に止まり得るため、計測は render frame から行う。

PNG は ImageIO で GUI／チャットを避けた右側ワールド領域（1280×720 の x=900..1179, y=420..599）を調べる。水平隣接画素の RGB 差の合計が24以上になる件数を数え、300未満を未描画と判定する。PNG 判定とチャンク0、DecoderException の一致を確認する。失敗12回のうちカメラ位置は9回が(0,0,0)、3回は正しい位置まで復元されたがチャンク0のままだった。位置だけで成功と判定しない。正常時はチャンク3725、位置(6.5,-60,-2.5)、この領域の遷移数4114、代表画素(1040,500)はRGB(95,95,95)。失敗時は遷移0、代表RGB(210,210,210)（地平線）または(0,0,0)（停止した未ロード画面）だった。

検証用 launcher・driver・画像解析器は製品 jar へ含めない。サンプル録画や modpack もリポジトリへ追加しない。

### 2026-11-06 の実測

環境: MC 26.3 / Loader 0.20.1 / Fabric API 0.165.0+26.3 / ReplayMod 26.3-2.6.28 / mrpack の他 Mod（Axiom 除外）、Java 25、専用 Weston + RX 7900 XTX。mrpack の描画設定は維持し、非表示ウィンドウ1280×720・最大60fps・フォーカス喪失時ポーズ無効で統一した。

| jar | 再生回数 | 未ロード失敗 | DecoderException のあった回 | 画像アサート |
|---|---:|---:|---:|---|
| main cdcffea | 24 | 12（地平線5・黒画面7） | 12 | 未ロード12回／描画12回とチャンク判定が一致 |
| 修正版 | 24 | 0 | 0 | 24/24で床の画素遷移4114・代表RGB(95,95,95) |

修正後の全回で SyncCompletePayload の ClassCastException と互換処理の失敗警告も0件。Mixin export の bytecode でも待機／返信抑制の接続を確認した。比較用 driver は双方で同一で、計測後のプロセス終了コード143は予定した終了であり再生失敗数には含めない。

build は ktlint・ユニット185実行（追加22件、パラメータ化を含む）・サーバー GameTest 202件を通過。途中、既存ポータル／帰還の1〜2テストが断続的に失敗した。生成済み world の再利用時だけでなく新規 world でも発生しており、原因は未特定。独立した新規 world で再検証し全件通過した。範囲外のポータル実装やテストは変更していない。

通常接続は専用 Weston 上のLANホスト・参加者1組で確認した（同じ Mod 構成、描画／シミュレーション距離8、参加後20秒以上滞在）。ホストは LocalChannel、参加者は暗号化・圧縮ありの NioSocketChannel で、ともに再生判定 false、チャンク329を確認。参加者の録画1,654,426バイト・ホストの録画1,805,912バイトが保存され、metaData.json / recording.tmcpr の存在と ZIP 全エントリの CRC が2/2件正常だった。ローカル試験用 driver は Mojang 認証だけを回避しており、オンライン認証・外部WANは未検証。初期試行では起動直後の録画が ReplayMod の未完了録画復旧ダイアログに拾われ保存が失敗したため、driver のタイトル待機を15秒にしてから再試験した。製品コードは変更していない。

ReplayMod の jar だけを外したクライアントでも1/1回起動・既存ワールド入場し、チャンク1225を確認した。互換 accessor は非適用で、クラスロードの致命的エラーはなかった。

追加の故障注入では、remap を enqueue する直前にメインスレッドを一度だけ6.5秒止めた。5.001秒で待機がタイムアウトし、警告1件・DecoderException 0件、メインスレッドの復帰と終了可能な状態を確認した。ただし再生はチャンク0のまま停止し、自動復旧はしない。タイムアウトは成功扱いにせず、再度再生を開始する必要がある。この故障注入は上表の24回とは別枠。故障注入 Mixin／設定は製品には含めない。

実験成果物は作業時の `$TMPDIR/i70fix/` に置いた。`validation-summary.json`、`final-build.log`、追加検証の `review-build2.log`／`review-unit-all.log`、`baseline-pixel-check.log`／`fixed-pixel-check.log`、`results/{baseline-r,fixed-r}-01..24/`（state・console・PNG）、`results/lan6-{host,guest}-01/`、`results/noreplay-01/`、`results/timeout-once-01/`、`instances/lan6-{host,guest}-01/replay_recordings/recording/`、および launcher・driver・画像検証ソースを含む。これは一時領域であり evorch の再起動時に消える。

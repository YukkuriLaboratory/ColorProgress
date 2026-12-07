package net.yukulab.colorprogress.datagen

internal data class LangEntry(val key: String, val english: String, val japanese: String)

internal val langEntries = listOf(
    LangEntry("item.colorprogress.color_brush", "Color Brush", "色彩の筆"),
    LangEntry("entity.colorprogress.gontaro", "Gontaro", "ゴンたろう"),
    LangEntry("entity.colorprogress.gontaro_breath", "Gontaro's Breath", "ゴンたろうのブレス"),
    LangEntry("entity.colorprogress.gontaro_breath_cloud", "Gontaro's Breath", "ゴンたろうのブレス"),
    LangEntry("boss.colorprogress.gontaro", "Gontaro", "ゴンたろう"),
    LangEntry("commands.colorprogress.color.override.success", "Color override set: %s = %s", "色の上書きを設定しました: %s = %s"),
    LangEntry("commands.colorprogress.color.remove.success", "Color override removed: %s", "色の上書きを削除しました: %s"),
    LangEntry("commands.colorprogress.color.remove.missing", "No color override exists for %s.", "%s の色の上書きはありません。"),
    LangEntry("commands.colorprogress.color.invalid", "Unknown dye color: %s", "不明な染料の色名です: %s"),
    LangEntry("commands.colorprogress.color.query", "%s = %s (source: %s)", "%s = %s (判定元: %s)"),
    LangEntry("commands.colorprogress.color.query.state", "%s[%s=%s] = %s", "%s[%s=%s] = %s"),
    LangEntry(
        "commands.colorprogress.color.unknown_id",
        "Unknown item or block: %s",
        "不明なアイテムまたはブロックです: %s",
    ),
    LangEntry("commands.colorprogress.color.list.entry", "%s = %s", "%s = %s"),
    LangEntry("commands.colorprogress.color.list.empty", "No color overrides are configured.", "色の上書きは設定されていません。"),
    LangEntry(
        "commands.colorprogress.color.save_failed",
        "Unable to save color assignments. See the server log.",
        "色の設定を保存できませんでした。サーバーログを確認してください。",
    ),
    LangEntry("itemGroup.colorprogress.main", "ColorProgress", "ColorProgress"),
    LangEntry("block.colorprogress.altar", "Color Shrine", "色彩の社"),
    LangEntry("block.colorprogress.torii_portal", "Torii Portal", "鳥居ポータル"),
    LangEntry("container.colorprogress.altar", "Color Shrine", "色彩の社"),
    LangEntry("screen.colorprogress.altar.offer", "Offer", "奉納"),
    LangEntry("screen.colorprogress.altar.devotion_completed", "[DEVOTION COMPLETE]", "[奉納完了]"),
    LangEntry("screen.colorprogress.altar.chase_gontaro", "Chase Gontaro", "ゴンたろうを追いかける"),
    LangEntry("commands.colorprogress.boss.unlock.incomplete", "Unlock all 16 colors first.", "先に全16色を解放してください。"),
    LangEntry("commands.colorprogress.boss.unlock.already_unlocked", "Boss content is already unlocked.", "ボスコンテンツはすでに解放されています。"),
    LangEntry("commands.colorprogress.boss.unlock.success", "Boss content unlocked.", "ボスコンテンツを解放しました。"),
    LangEntry("commands.colorprogress.boss.start.locked", "Boss content is still locked.", "ボスコンテンツはまだ解放されていません。"),
    LangEntry("commands.colorprogress.boss.start.already_active", "The boss fight is already active.", "ボス戦はすでに開始されています。"),
    LangEntry("commands.colorprogress.boss.start.unavailable", "The boss arena is unavailable.", "ボスアリーナを利用できません。"),
    LangEntry("commands.colorprogress.boss.start.success", "Boss fight started.", "ボス戦を開始しました。"),
    LangEntry("commands.colorprogress.boss.stop.not_active", "The boss fight is not active.", "ボス戦は開始されていません。"),
    LangEntry("commands.colorprogress.boss.stop.success", "Boss fight stopped.", "ボス戦を停止しました。"),
    LangEntry(
        "commands.colorprogress.dev.boss.start.success",
        "All colors and boss content unlocked. Switched to Survival and entered the arena. Gontaro fight started at phase %s (%s).",
        "全色とボスコンテンツを解放し、サバイバルに切り替えてアリーナへ移動しました。ゴンたろう戦をフェーズ%s（%s）から開始しました。",
    ),
    LangEntry(
        "commands.colorprogress.dev.kit.success",
        "Received level-30 enchanted netherite armor, sword and bow, 256 arrows, 64 steak, 10 golden apples and 10 splash healing potions.",
        "30レベル相当のエンチャント付きネザライト防具・剣と弓、矢256本、ステーキ64個、金リンゴ10個、治癒のスプラッシュポーション10本を付与しました。",
    ),
    LangEntry("commands.colorprogress.grayscale.on.success", "Forced world grayscale enabled.", "世界のグレースケール強制表示をONにしました。"),
    LangEntry("commands.colorprogress.grayscale.off.success", "Forced world grayscale disabled.", "世界のグレースケール強制表示をOFFにしました。"),
    LangEntry("message.colorprogress.chase.locked", "Boss content is still locked.", "ボスコンテンツはまだ解放されていません。"),
    LangEntry("message.colorprogress.chase.missing_altar", "No color shrine position is registered.", "色彩の社の位置が登録されていません。"),
    LangEntry("message.colorprogress.chase.blocked", "The torii cannot be placed at this location.", "この場所に鳥居を設置できません。"),
    LangEntry(
        "message.colorprogress.altar.place.wrong_dimension",
        "The altar can only be placed in the Overworld.",
        "祭壇はオーバーワールドにのみ設置できます。",
    ),
    LangEntry(
        "message.colorprogress.altar.place.already_placed",
        "The altar has already been placed in this world.",
        "このワールドには既に祭壇が設置されています。",
    ),
    LangEntry(
        "message.colorprogress.altar.place.no_room",
        "The torii would not fit here, so the altar cannot be placed.",
        "ここには鳥居が収まらないため、祭壇を設置できません。",
    ),
    LangEntry("screen.colorprogress.altar.no_offered_items", "No items offered yet.", "まだ何も捧げられていません。"),
    LangEntry("screen.colorprogress.altar.unlocked", "UNLOCKED", "解放済み"),
    LangEntry("screen.colorprogress.altar.already_unlocked", "That color is already unlocked.", "その色はすでに解放されています。"),
    LangEntry("screen.colorprogress.altar.already_offered", "That item type has already been offered.", "その種類はすでに捧げられています。"),
    LangEntry("message.colorprogress.already_unlocked", "%s is already unlocked.", "%sはすでに解放されています。"),
    LangEntry(
        "message.colorprogress.already_offered",
        "This item type has already been offered for %s.",
        "この種類は%sへの供物としてすでに捧げられています。",
    ),
    LangEntry("message.colorprogress.accepted_progress", "%s offering accepted: %s/%s", "%sへの供物を受け取りました: %s/%s"),
    LangEntry(
        "message.colorprogress.accepted_potion",
        "%s offering accepted: %s/%s (%s)",
        "%sへの供物を受け取りました: %s/%s（%s）",
    ),
    LangEntry(
        "message.colorprogress.unlocked_potion",
        "%s unlocked: %s/%s (%s)",
        "%sを解放しました: %s/%s（%s）",
    ),
    LangEntry("message.colorprogress.locked_item", "%s is still locked.", "%sはまだ解放されていません。"),
    LangEntry("commands.colorprogress.altar.place.success", "Color Shrine placed at %s, %s, %s", "色彩の社を%s, %s, %sに設置しました"),
    LangEntry(
        "commands.colorprogress.altar.place.invalid_facing",
        "%s is not a horizontal direction. Use north, south, east or west.",
        "%sは方角ではありません。north/south/east/west を指定してください。",
    ),
    LangEntry(
        "commands.colorprogress.altar.place.blocked",
        "Cannot place a color shrine at %s, %s, %s: the position is not replaceable.",
        "%s, %s, %sには色彩の社を設置できません: 対象の位置が置き換え可能ではありません。",
    ),
    LangEntry("commands.colorprogress.altar.remove.success", "Color Shrine removed from %s, %s, %s", "%s, %s, %sの色彩の社を撤去しました"),
    LangEntry("commands.colorprogress.altar.remove.not_altar", "There is no color shrine at %s, %s, %s.", "%s, %s, %sに色彩の社はありません。"),
    LangEntry(
        "commands.colorprogress.altar.remove.need_pos",
        "A position is required when the command is not executed by a player.",
        "プレイヤー以外が実行する場合は位置の指定が必要です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.title", "ColorProgress", "ColorProgress 設定"),
    LangEntry("text.autoconfig.colorprogress/general.option.autoDeployShaderpack", "Auto-deploy shader pack", "シェーダーパックの自動デプロイ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.autoDeployShaderpack.@Tooltip",
        "Deploy the bundled B1 shader pack next to Iris and select it when no shader pack has been chosen yet.",
        "Iris 環境で同梱の B1 シェーダーパックを自動デプロイし、未選択の場合のみ有効化します。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor", "Offering types required per color", "色ごとの解放に必要な種類数"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.requiredTypesPerColor.@Tooltip",
        "Map each dye color name to the number of distinct item types that must be offered at the color shrine to unlock it (default: 16).",
        "染料の色名ごとに、解放に必要な供物の種類数を設定します。色彩の社に同じ種類を複数捧げても増えません。既定は各色16種類です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro", "Gontaro boss", "ボス「ゴンたろう」"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.forcedPhaseTicks",
        "Summon timeout per boss phase (ticks)",
        "ボス各フェーズの召喚体クリアまでの時間(tick)",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.forcedPhaseTicks.@Tooltip",
        "Clear all summoned mobs once this many ticks have passed in the current boss phase (default: 24000; " +
            "minimum: 1).",
        "現在のボスフェーズの経過時間に達すると召喚体を全て消去します(既定: 24000、最小: 1)。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.breathIntervalTicks", "Boss breath interval (ticks)", "ボスのブレス間隔(tick)"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.breathIntervalTicks.@Tooltip",
        "Fire breath at all surviving players in the arena every N ticks of the current boss phase (default: 100; " +
            "minimum: 1).",
        "現在のボスフェーズの経過中、N tick ごとにアリーナ内の生存プレイヤー全員へブレスを放ちます(既定: 100、最小: 1)。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.breathStopTicks",
        "Breath stop after brush hit (ticks)",
        "筆に矢を当てた後のブレス停止時間(tick)",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.breathStopTicks.@Tooltip",
        "When a projectile hits the orbiting brush outside its interruption cooldown, breath launches and the " +
            "brush orbit pause for this many ticks (default: 200; minimum: 1). Further hits do not extend the pause. " +
            "Breaths already in flight and their lingering clouds are unaffected.",
        "周回する筆に矢などの投射物が当たると、クールタイム中を除き、この時間ブレスの発射と筆の周回を止めます" +
            "(既定: 200、最小: 1)。停止中の再命中では延長されず、飛行中・残留中のブレスには影響しません。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.breathStopCooldownTicks",
        "Brush interruption cooldown (ticks)",
        "筆の再中断クールタイム(tick)",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.breathStopCooldownTicks.@Tooltip",
        "After the breath stop ends, wait this many ticks before another projectile can interrupt the brush " +
            "(default: 200; minimum: 0). Hits still produce sound and particles during this cooldown.",
        "ブレス停止が終了してから、再び投射物で筆を中断できるまでの時間です(既定: 200、最小: 0)。" +
            "クールタイム中の命中でも音とパーティクルは発生します。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.maxHealth",
        "Boss max health",
        "ボスの最大体力",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.maxHealth.@Tooltip",
        "Set the boss's maximum health for boss fights (default: 640; minimum: 1).",
        "ボス戦でのボスの最大体力を設定します(既定: 640、最小: 1)。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.summonCount",
        "Summoned mobs per species",
        "フェーズごとの各種召喚モブ数",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.summonCount.@Tooltip",
        "Base count per species (default: 4; minimum: 1). " +
            "Endermites, silverfish, pufferfish and bees use 5x; vexes use 3x; phantoms use 2x; illusioners use half (rounded down). " +
            "Gray uses this many camel-husk groups. TNT uses 3 fixed waves.",
        "各種の基本召喚数を設定します(既定: 4、最小: 1)。" +
            "エンダーマイト・シルバーフィッシュ・フグ・ハチは5倍、ヴェックスは3倍、ファントムは2倍、イリュージョナーは半分(端数切り捨て)。" +
            "灰色はラクダハスクの騎乗組数です。TNTはこの値に関係なく固定3ウェーブです。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.guardianSummonMultiplier",
        "Guardian summon multiplier",
        "ガーディアン召喚数の倍率",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.guardianSummonMultiplier.@Tooltip",
        "Scale guardian summons only (default: 1.0; range: 0.5-1.5). " +
            "Multiply the base count, then round down; pufferfish and other mobs are unchanged.",
        "ガーディアンだけの召喚数倍率です(既定: 1.0、範囲: 0.5〜1.5)。" +
            "基本召喚数に掛けて端数を切り捨てます。フグや他のモブには影響しません。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers",
        "Summon multiplier per phase",
        "フェーズ別の召喚数倍率",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.@Tooltip",
        "Scale the number of summoned mobs for each color phase (default: 1.0; range: 0.1-10.0). " +
            "The result of the base count and species multipliers is multiplied by this value and rounded down; " +
            "this multiplier alone never reduces a species that would spawn to 0 (minimum 1). " +
            "The guardian multiplier is applied in addition. " +
            "The red (TNT) phase is not configurable.",
        "色フェーズごとに召喚モブ数を倍率で調整します(既定: 1.0、範囲: 0.1〜10.0)。" +
            "基本召喚数と種別倍率を適用した結果にこの値を掛けて端数を切り捨てます。この倍率だけで、召喚されるはずの種が0体になることはありません(最低1体)。" +
            "ガーディアン倍率とは別に両方が掛かります。赤(TNT)フェーズは設定できません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.white", "White phase", "白色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.white.@Tooltip",
        "Summon count multiplier for the white phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "白色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.orange", "Orange phase", "橙色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.orange.@Tooltip",
        "Summon count multiplier for the orange phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "橙色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.magenta", "Magenta phase", "赤紫色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.magenta.@Tooltip",
        "Summon count multiplier for the magenta phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "赤紫色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.light_blue", "Light Blue phase", "空色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.light_blue.@Tooltip",
        "Summon count multiplier for the light blue phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "空色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.yellow", "Yellow phase", "黄色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.yellow.@Tooltip",
        "Summon count multiplier for the yellow phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "黄色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.lime", "Lime phase", "黄緑色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.lime.@Tooltip",
        "Summon count multiplier for the lime phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "黄緑色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.pink", "Pink phase", "桃色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.pink.@Tooltip",
        "Summon count multiplier for the pink phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "桃色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.gray", "Gray phase", "灰色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.gray.@Tooltip",
        "Summon count multiplier for the gray phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "灰色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.light_gray", "Light Gray phase", "薄灰色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.light_gray.@Tooltip",
        "Summon count multiplier for the light gray phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "薄灰色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.cyan", "Cyan phase", "青緑色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.cyan.@Tooltip",
        "Summon count multiplier for the cyan phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "青緑色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.purple", "Purple phase", "紫色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.purple.@Tooltip",
        "Summon count multiplier for the purple phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "紫色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.blue", "Blue phase", "青色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.blue.@Tooltip",
        "Summon count multiplier for the blue phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "青色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.brown", "Brown phase", "茶色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.brown.@Tooltip",
        "Summon count multiplier for the brown phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "茶色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.green", "Green phase", "緑色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.green.@Tooltip",
        "Summon count multiplier for the green phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "緑色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.black", "Black phase", "黒色フェーズ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.gontaro.phaseSummonMultipliers.black.@Tooltip",
        "Summon count multiplier for the black phase (default: 1.0; range: 0.1-10.0). Rounded down; this multiplier alone never reduces a species to 0.",
        "黒色フェーズの召喚数倍率です(既定: 1.0、範囲: 0.1〜10.0)。端数は切り捨て。この倍率だけで0体になることはありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.white", "White", "白色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.orange", "Orange", "橙色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.magenta", "Magenta", "赤紫色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.light_blue", "Light Blue", "空色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.yellow", "Yellow", "黄色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.lime", "Lime", "黄緑色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.pink", "Pink", "桃色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.gray", "Gray", "灰色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.light_gray", "Light Gray", "薄灰色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.cyan", "Cyan", "青緑色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.purple", "Purple", "紫色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.blue", "Blue", "青色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.brown", "Brown", "茶色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.green", "Green", "緑色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.red", "Red", "赤色"),
    LangEntry("text.autoconfig.colorprogress/general.option.requiredTypesPerColor.black", "Black", "黒色"),
    LangEntry("text.autoconfig.colorprogress/general.option.bossColors", "Boss color requirements", "ボスの対応色"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.bossColors.@Tooltip",
        "Entries use entity_id=color (defaults: minecraft:wither=black, minecraft:ender_dragon=purple, " +
            "minecraft:evoker=gray, minecraft:piglin_brute=yellow, minecraft:elder_guardian=cyan, minecraft:warden=green). " +
            "With boss damage restriction enabled, each boss is invulnerable until its color is unlocked. Defeating it does not unlock the color.",
        "エンティティID=色名で指定します（既定: minecraft:wither=black、minecraft:ender_dragon=purple、" +
            "minecraft:evoker=gray、minecraft:piglin_brute=yellow、minecraft:elder_guardian=cyan、minecraft:warden=green）。" +
            "ボスへのダメージ制限が有効な間は、対応色を解放するまでダメージを与えられません。討伐による色の解放ではありません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.craftingExemptRecipes", "Exempt crafting recipes", "クラフト制限の対象外レシピ"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.craftingExemptRecipes.@Tooltip",
        "Recipe IDs (namespace:path) that may be crafted even with ingredients of locked colors. Empty by default.",
        "未解放色の材料でもクラフトできるレシピのID（名前空間:パス）を指定します。既定では空です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions", "Locked-color restrictions", "未解放色の使用制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.@Tooltip",
        "Expand to configure each restriction. Enabled toggles restrict actions until the relevant color is unlocked; disabled toggles remove that restriction.",
        "展開すると各制限を設定できます。有効にした項目は対応色を解放するまで制限され、無効にした項目は制限されません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.crafting", "Restrict crafting", "クラフトを制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.crafting.@Tooltip",
        "Prevent crafting with ingredients of locked colors, except for recipes in the exempt list.",
        "未解放色のアイテムを材料にしたクラフトを禁止します。対象外レシピに指定したものは除きます。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.blockInteraction", "Restrict block interaction", "ブロックの操作を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.blockInteraction.@Tooltip",
        "Prevent interacting with blocks of locked colors or using locked-color items on blocks. The color shrine and block placement remain available.",
        "未解放色のブロックの操作や、未解放色のアイテムによるブロックへの使用を禁止します。色彩の社の操作とブロックの設置は制限しません。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.tool", "Restrict tool effectiveness", "ツールの採掘性能を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.tool.@Tooltip",
        "Make tools of locked colors mine at bare-hand speed and prevent drops that require a suitable tool. Mining itself is still allowed.",
        "未解放色のツールの採掘速度を素手相当にし、適切なツールが必要なドロップを得られなくします。採掘自体は可能です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.attack", "Restrict attacks", "攻撃を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.attack.@Tooltip",
        "Prevent attacking entities while holding an item of a locked color in your main hand. Empty-hand attacks remain available.",
        "メインハンドに未解放色のアイテムを持っている間は、エンティティへの攻撃を禁止します。素手での攻撃は可能です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.consumeUse", "Restrict item use", "アイテムの使用を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.consumeUse.@Tooltip",
        "Prevent using held items of locked colors, including eating, drinking potions, and throwing projectiles.",
        "未解放色の手持ちアイテムの使用を禁止します。食事、ポーションの飲用、投擲などが対象です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.equip", "Restrict equipping", "装備を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.equip.@Tooltip",
        "Prevent placing locked-color items in armor slots. Also blocks using held items of locked colors, including right-click equipping.",
        "未解放色のアイテムを防具スロットに入れることを禁止します。右クリックでの装備を含め、未解放色の手持ちアイテムの使用も制限します。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.fuel", "Restrict fuel", "燃料の使用を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.fuel.@Tooltip",
        "Prevent furnaces, blast furnaces, and smokers from burning items of locked colors as fuel.",
        "未解放色のアイテムを、かまど・溶鉱炉・燻製器の燃料として使えなくします。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.enchant", "Restrict enchanting and anvil use", "エンチャント・金床の使用を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.enchant.@Tooltip",
        "Prevent enchanting items of locked colors at an enchanting table and using them in either input slot of an anvil.",
        "未解放色のアイテムへのエンチャントテーブルでの付与と、金床の素材としての使用を禁止します。金床では両方の入力欄が対象です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.trade", "Restrict trading", "取引を制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.trade.@Tooltip",
        "Prevent trades with villagers and wandering traders if any payment or received item has a locked color.",
        "村人や行商人との取引で、支払うアイテムまたは受け取るアイテムに未解放色が含まれる場合は取引を禁止します。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.piglin",
        "Restrict piglin pickup and bartering",
        "ピグリンの拾得・物々交換を制限",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.piglin.@Tooltip",
        "Prevent piglins from picking up items of locked colors or accepting them from players for bartering.",
        "ピグリンが未解放色のアイテムを拾うことや、プレイヤーから受け取って物々交換することを禁止します。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.restrictions.bossDamage", "Restrict damage to bosses", "ボスへのダメージを制限"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.bossDamage.@Tooltip",
        "Make entities listed in boss color requirements immune to all damage until their assigned color is unlocked, including the Ender Dragon.",
        "ボスの対応色に登録したエンティティは、その色を解放するまであらゆるダメージを受けなくなります。エンダードラゴンにも適用されます。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.endPortal",
        "Restrict end portal activation",
        "エンドポータルの開通を制限",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.endPortal.@Tooltip",
        "Prevent placing eyes of ender in end portal frames until lime is unlocked.",
        "黄緑を解放するまで、エンドポータルフレームにエンダーアイをはめられなくします。",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.netherPortal",
        "Restrict nether portal activation",
        "ネザーポータルの開通を制限",
    ),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.restrictions.netherPortal.@Tooltip",
        "Prevent nether portals from opening until black is unlocked.",
        "黒を解放するまで、ネザーポータルが開通しなくします。",
    ),
)

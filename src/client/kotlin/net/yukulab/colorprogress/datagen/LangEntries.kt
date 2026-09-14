package net.yukulab.colorprogress.datagen

internal data class LangEntry(val key: String, val english: String, val japanese: String)

internal val langEntries = listOf(
    LangEntry("commands.colorprogress.color.override.success", "Color override set: %s = %s", "色の上書きを設定しました: %s = %s"),
    LangEntry("commands.colorprogress.color.remove.success", "Color override removed: %s", "色の上書きを削除しました: %s"),
    LangEntry("commands.colorprogress.color.remove.missing", "No color override exists for %s.", "%s の色の上書きはありません。"),
    LangEntry("commands.colorprogress.color.invalid", "Unknown dye color: %s", "不明な染料の色名です: %s"),
    LangEntry("commands.colorprogress.color.query", "%s = %s (source: %s)", "%s = %s (判定元: %s)"),
    LangEntry("commands.colorprogress.color.list.entry", "%s = %s", "%s = %s"),
    LangEntry("commands.colorprogress.color.list.empty", "No color overrides are configured.", "色の上書きは設定されていません。"),
    LangEntry(
        "commands.colorprogress.color.save_failed",
        "Unable to save color assignments. See the server log.",
        "色の設定を保存できませんでした。サーバーログを確認してください。",
    ),
    LangEntry("block.colorprogress.altar", "Altar", "祭壇"),
    LangEntry("container.colorprogress.altar", "Altar", "祭壇"),
    LangEntry("screen.colorprogress.altar.offer", "Offer", "色を捧げる"),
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
    LangEntry("message.colorprogress.locked_item", "%s is still locked.", "%sはまだ解放されていません。"),
    LangEntry("commands.colorprogress.altar.place.success", "Altar placed at %s, %s, %s", "祭壇を%s, %s, %sに設置しました"),
    LangEntry(
        "commands.colorprogress.altar.place.blocked",
        "Cannot place an altar at %s, %s, %s: the position is not replaceable.",
        "%s, %s, %sには祭壇を設置できません: 対象の位置が置き換え可能ではありません。",
    ),
    LangEntry("commands.colorprogress.altar.remove.success", "Altar removed from %s, %s, %s", "%s, %s, %sの祭壇を撤去しました"),
    LangEntry("commands.colorprogress.altar.remove.not_altar", "There is no altar at %s, %s, %s.", "%s, %s, %sに祭壇はありません。"),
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
        "Map each dye color name to the number of distinct item types that must be offered at the altar to unlock it (default: 16).",
        "染料の色名ごとに、解放に必要な供物の種類数を設定します。祭壇に同じ種類を複数捧げても増えません。既定は各色16種類です。",
    ),
    LangEntry("text.autoconfig.colorprogress/general.option.bossColors", "Boss color requirements", "ボスの対応色"),
    LangEntry(
        "text.autoconfig.colorprogress/general.option.bossColors.@Tooltip",
        "Entries use entity_id=color (defaults: minecraft:wither=black, minecraft:ender_dragon=purple). " +
            "With boss damage restriction enabled, each boss is invulnerable until its color is unlocked. Defeating it does not unlock the color.",
        "エンティティID=色名で指定します（既定: minecraft:wither=black、minecraft:ender_dragon=purple）。" +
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
        "Prevent interacting with blocks of locked colors or using locked-color items on blocks. The altar and block placement remain available.",
        "未解放色のブロックの操作や、未解放色のアイテムによるブロックへの使用を禁止します。祭壇の操作とブロックの設置は制限しません。",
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
)

package content.minigame.shadesofmortton

import content.data.Quests
import content.clue.ClueLevel
import content.clue.ScrollBoxes
import content.quest.shadesofmortton.ShadesOfMortton
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * The shade catacombs under Mort'ton, translated from the 2004 script (`game_mortton/mortton_catacombs.rs2`): the
 * doors in the mound north of the town open to anyone Razmire has told of the lair who carries a shade key; inside,
 * the steel, black and silver doors want a key of their metal or better to go in (never to come out), and each of
 * the hundred chests takes the one key of its metal and trim, which dissolves in the lock.
 */
class ShadeCatacombs : InteractionListener {

    /** A row of a chest's table: the roll must be under [under]; four times in ten [alt] replaces [item]. */
    class Loot(val under: Int, val item: Int, val min: Int = 1, val max: Int = 1, val alt: Int = -1)

    /** A chest tier: its roll, the rolls that are a clue, the value the chest makes up in coins, and its swamp paste. */
    class Tier(val name: String, val roll: Int, val clue: IntRange, val clueLevel: ClueLevel, val value: IntRange, val paste: IntRange, val table: Array<Loot>)

    companion object {
        // Confirmed by tile. The chests run red, brown, crimson, black, purple within bronze, steel, black, silver.
        const val ENTRANCE = 31294        // 3483,3320
        const val EXIT = 34947            // 3492,9726
        const val BRONZE_DOOR = 4106
        const val STEEL_DOOR = 4107
        const val BLACK_DOOR = 4108
        const val SILVER_DOOR = 4109
        const val FIRST_CHEST = 4111
        const val OPEN_CHEST = 4131
        const val FIRST_KEY = 3450
        val CHESTS = (FIRST_CHEST until FIRST_CHEST + 20).toList().toIntArray()
        val KEYS = (FIRST_KEY until FIRST_KEY + 20).toList().toIntArray()
        private val TRIMS = arrayOf("red", "brown", "crimson", "black", "purple")

        val INSIDE: Location = Location.create(3493, 9725, 0)
        val OUTSIDE: Location = Location.create(3485, 3322, 0)

        private val BRONZE_TABLE = arrayOf(
            Loot(102, 1353, 1, 1), // Steel axe
            Loot(96, 1389, 1, 1), // Magic staff
            Loot(90, 1424, 1, 1), // Steel mace
            Loot(87, 2355, 3, 3), // Silver bar
            Loot(81, 1729, 1, 1), // Amulet of defence
            Loot(72, 1217, 1, 1), // Black dagger
            Loot(66, 1233, 1, 1), // Black dagger(p)
            Loot(61, 1209, 1, 1), // Mithril dagger
            Loot(56, 1225, 1, 1), // Mithril dagger(p)
            Loot(52, 1241, 1, 1), // Steel spear
            Loot(48, 1255, 1, 1), // Steel spear(p)
            Loot(44, 1281, 1, 1), // Steel sword
            Loot(40, 1325, 1, 1), // Steel scimitar
            Loot(37, 1426, 1, 1), // Black mace
            Loot(35, 1361, 1, 1), // Black axe
            Loot(34, 1295, 1, 1), // Steel longsword
            Loot(33, 4580, 1, 1), // Black spear
            Loot(32, 562, 10, 29), // Chaos rune
            Loot(17, 1141, 1, 1), // Steel med helm
            Loot(12, 2357, 3, 3), // Gold bar
            Loot(7, 2359, 3, 3), // Mithril bar
            Loot(2, 1637, 1, 1), // Sapphire ring
        )
        private val STEEL_TABLE = arrayOf(
            Loot(135, 1520, 5, 14), // Willow logs (noted)
            Loot(125, 562, 10, 29, 561), // Chaos rune, or 4 in 10 Nature rune
            Loot(104, 1428, 1, 1), // Mithril mace
            Loot(97, 1283, 1, 1), // Black sword
            Loot(93, 1193, 1, 1), // Steel kiteshield
            Loot(91, 1725, 1, 1), // Amulet of strength
            Loot(81, 1327, 1, 1), // Black scimitar
            Loot(71, 1339, 1, 1), // Steel warhammer
            Loot(64, 1341, 1, 1), // Black warhammer
            Loot(57, 1365, 1, 1), // Steel battleaxe
            Loot(51, 1243, 1, 1), // Mithril spear
            Loot(47, 1257, 1, 1), // Mithril spear(p)
            Loot(43, 1211, 1, 1), // Adamant dagger
            Loot(39, 1285, 1, 1), // Mithril sword
            Loot(36, 1297, 1, 1), // Black longsword
            Loot(34, 1311, 1, 1), // Steel 2h sword
            Loot(33, 4580, 1, 1), // Black spear
            Loot(31, 1227, 1, 1), // Adamant dagger(p)
            Loot(30, 1151, 1, 1), // Black med helm
            Loot(23, 1097, 1, 1), // Studded chaps
            Loot(18, 1105, 1, 1), // Steel chainbody
            Loot(13, 1143, 1, 1), // Mithril med helm
            Loot(10, 2361, 3, 3), // Adamantite bar
            Loot(4, 1639, 1, 1), // Emerald ring
            Loot(2, 3470, 1, 1), // Fine cloth
        )
        private val BLACK_TABLE = arrayOf(
            Loot(142, 1520, 10, 10, 1516), // Willow logs (noted), or 4 in 10 Yew logs (noted)
            Loot(126, 561, 10, 29, 560), // Nature rune, or 4 in 10 Death rune
            Loot(120, 1083, 1, 1), // Steel plateskirt
            Loot(114, 1641, 1, 1), // Ruby ring
            Loot(107, 1299, 1, 1), // Mithril longsword
            Loot(101, 1357, 1, 1), // Adamant axe
            Loot(91, 1367, 1, 1), // Black battleaxe
            Loot(88, 1329, 1, 1), // Mithril scimitar
            Loot(86, 1179, 1, 1), // Black sq shield
            Loot(79, 1165, 1, 1), // Black full helm
            Loot(77, 1727, 1, 1), // Amulet of magic
            Loot(75, 3678, 1, 1), // Flamtaer hammer
            Loot(64, 1428, 1, 1), // Mithril mace
            Loot(58, 1315, 1, 1), // Mithril 2h sword
            Loot(56, 1343, 1, 1), // Mithril warhammer
            Loot(54, 1369, 1, 1), // Mithril battleaxe
            Loot(52, 1331, 1, 1), // Adamant scimitar
            Loot(50, 1287, 1, 1), // Adamant sword
            Loot(48, 1313, 1, 1), // Black 2h sword
            Loot(46, 1195, 1, 1), // Black kiteshield
            Loot(40, 1159, 1, 1), // Mithril full helm
            Loot(34, 1107, 1, 1), // Black chainbody
            Loot(29, 1181, 1, 1), // Mithril sq shield
            Loot(23, 1077, 1, 1), // Black platelegs
            Loot(19, 1197, 1, 1), // Mithril kiteshield
            Loot(17, 1071, 1, 1), // Mithril platelegs
            Loot(15, 1109, 1, 1), // Mithril chainbody
            Loot(13, 1145, 1, 1), // Adamant med helm
            Loot(11, 1381, 1, 1), // Staff of air
            Loot(10, 1383, 1, 1), // Staff of water
            Loot(9, 1385, 1, 1), // Staff of earth
            Loot(8, 1387, 1, 1), // Staff of fire
            Loot(7, 3470, 1, 1), // Fine cloth
        )
        private val SILVER_TABLE = arrayOf(
            Loot(153, 1516, 5, 14, 1514), // Yew logs (noted), or 4 in 10 Magic logs (noted)
            Loot(148, 4580, 1, 1), // Black spear
            Loot(141, 1245, 1, 1), // Adamant spear
            Loot(130, 1259, 1, 1), // Adamant spear(p)
            Loot(119, 1085, 1, 1), // Mithril plateskirt
            Loot(115, 560, 10, 29, 565), // Death rune, or 4 in 10 Blood rune
            Loot(100, 1301, 1, 1), // Adamant longsword
            Loot(97, 3678, 1, 1), // Flamtaer hammer
            Loot(93, 1161, 1, 1), // Adamant full helm
            Loot(86, 1643, 1, 1), // Diamond ring
            Loot(80, 1731, 1, 1), // Amulet of power
            Loot(78, 1183, 1, 1), // Adamant sq shield
            Loot(76, 1125, 1, 1), // Black platebody
            Loot(72, 1345, 1, 1), // Adamant warhammer
            Loot(69, 1371, 1, 1), // Adamant battleaxe
            Loot(66, 1111, 1, 1), // Adamant chainbody
            Loot(63, 1121, 1, 1), // Mithril platebody
            Loot(61, 1199, 1, 1), // Adamant kiteshield
            Loot(58, 1317, 1, 1), // Adamant 2h sword
            Loot(55, 1073, 1, 1), // Adamant platelegs
            Loot(52, 1091, 1, 1), // Adamant plateskirt
            Loot(49, 1391, 1, 1), // Battlestaff
            Loot(40, 1161, 1, 1), // Adamant full helm
            Loot(30, 1123, 1, 1), // Adamant platebody
            Loot(28, 1147, 1, 1), // Rune med helm
            Loot(25, 1289, 1, 1), // Rune sword
            Loot(22, 1333, 1, 1), // Rune scimitar
            Loot(20, 1303, 1, 1), // Rune longsword
            Loot(19, 1113, 1, 1), // Rune chainbody
            Loot(18, 3470, 1, 1), // Fine cloth
        )

        val TIERS = arrayOf(
            Tier("bronze", 102, 72..73, ClueLevel.EASY, 400..600, 5..10, BRONZE_TABLE),
            Tier("steel", 135, 82..84, ClueLevel.MEDIUM, 900..1100, 15..30, STEEL_TABLE),
            Tier("black", 142, 70..73, ClueLevel.MEDIUM, 1500..2000, 25..40, BLACK_TABLE),
            Tier("silver", 153, 80..81, ClueLevel.HARD, 3600..7000, 25..40, SILVER_TABLE)
        )

        private fun between(range: IntRange) = RandomFunction.random(range.first, range.last + 1)

        /** Keys of metal [tier] (0 bronze to 3 silver) or better in the inventory. */
        fun hasKey(player: Player, tier: Int) = KEYS.any { it >= FIRST_KEY + tier * 5 && inInventory(player, it) }

        fun knowsLair(player: Player) = ShadesOfMortton.flag(player, "lair") || isQuestComplete(player, Quests.SHADES_OF_MORTTON)

        /** The chest's treasure for a key of trim [trim] (1 red to 5 purple: a rarer trim shifts the roll to the better end). */
        fun roll(tier: Tier, trim: Int, roll: Int = RandomFunction.random(tier.roll)): Item {
            val temp = 1 + roll - trim
            if (temp in tier.clue) return ScrollBoxes.box(tier.clueLevel)
            val row = tier.table.last { temp < it.under || it === tier.table[0] }
            val id = if (row.alt != -1 && RandomFunction.random(10) >= 6) row.alt else row.item
            return Item(id, RandomFunction.random(row.min, row.max + 1))
        }

        fun openChest(player: Player, chest: Scenery) {
            val index = chest.id - FIRST_CHEST
            val tier = TIERS[index / 5]
            val key = FIRST_KEY + index
            if (!removeItem(player, Item(key))) {
                sendMessage(player, "You don't have the correct key.")
                sendMessage(player, "You need a ${tier.name} key with a ${TRIMS[index % 5]} trim to open this chest.")
                return
            }
            var treasure = roll(tier, index % 5 + 1)
            while (ScrollBoxes.level(treasure.id)?.let { ScrollBoxes.room(player, it) } == 0) treasure = roll(tier, index % 5 + 1) // no room for the box: another treasure
            val coins = (between(tier.value) - treasure.definition.value * treasure.amount) / 3
            val paste = between(tier.paste)
            replaceScenery(chest, OPEN_CHEST, 4)
            animate(player, 832)
            addItemOrDrop(player, treasure.id, treasure.amount)
            if (coins > 0) platform.market.CoinFlow.pay(player, "chests", coins)
            addItemOrDrop(player, ShadesOfMortton.SWAMP_PASTE, paste)
            sendMessage(player, "You find $paste doses of swamp paste at the bottom of the chest.")
            if (coins > 0) sendDoubleItemDialogue(player, treasure.id, ShadesOfMortton.COINS, "You find some treasure and $coins gold coins. The key strangely dissolves into the chest lock.")
            else sendItemDialogue(player, treasure.id, "You find some treasure. The key strangely dissolves into the chest lock.")
        }

        /** A tomb door: going in (standing on the door's side of its wall) needs a key of [tier] or better. */
        fun passDoor(player: Player, door: Scenery, tier: Int) {
            val entering = if (door.rotation % 2 == 1) player.location.y == door.location.y else player.location.x == door.location.x
            if (entering && tier > 0 && !hasKey(player, tier)) {
                sendMessage(player, "You need a key to open this door.")
                return
            }
            sendMessage(player, if (entering) "You open the ominous tomb door." else "You walk back through the ominous door.")
            handleAutowalkDoor(player, door)
        }
    }

    override fun defineListeners() {
        on(ENTRANCE, IntType.SCENERY, "open") { player, _ ->
            if (!knowsLair(player) || !hasKey(player, 0)) {
                sendMessage(player, "The door seems locked. Perhaps you need a key.")
            } else {
                sendMessage(player, "You use your Shade key to unlock the door.")
                teleport(player, INSIDE)
            }
            return@on true
        }
        on(EXIT, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "You make your way back out of the Shade tombs.")
            teleport(player, OUTSIDE)
            return@on true
        }
        for ((tier, door) in intArrayOf(BRONZE_DOOR, STEEL_DOOR, BLACK_DOOR, SILVER_DOOR).withIndex()) {
            on(door, IntType.SCENERY, "open") { player, node ->
                passDoor(player, node as Scenery, tier)
                return@on true
            }
        }
        on(CHESTS, IntType.SCENERY, "open") { player, node ->
            openChest(player, node as Scenery)
            return@on true
        }
        onUseWith(IntType.SCENERY, KEYS, *CHESTS) { player, _, with ->
            openChest(player, with as Scenery)
            return@onUseWith true
        }
    }
}

package content.minigame.shadesofmortton

import content.quest.shadesofmortton.ShadesOfMortton
import content.quest.shadesofmortton.ShadesOfMorttonListeners.Companion.statRandom
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * Pyre logs and the funeral pyres south and west of Mort'ton, translated from the 2004 script
 * (`game_mortton/mortton_pyre.rs2`): sacred oil on logs makes pyre logs; pyre logs go on a pyre, shade remains on the
 * logs, and a tinderbox sets it alight. The shade's spirit leaves a key or coins on the stone stand beside the pyre.
 * A pyre belongs to whoever laid its logs and is cleared if left for 49 ticks.
 */
class MorttonPyres : InteractionListener, TickListener {

    /** A kind of pyre log. XP is at x1; [low] and [high] are the 2004 lighting roll; [tier] is the highest shade it burns. */
    class Logs(
        val log: Int, val pyreLog: Int, val level: Int, val doses: Int, val createXp: Double, val fireXp: Double,
        val prayerBonus: Double, val low: Int, val high: Int, val tier: Int, val loaded: Int, val withRemains: Int
    )

    /** Remains: the shade's tier, Prayer XP, coins, and its keys (the better set first, with each set's chance in 1000). */
    class Remains(
        val item: Int, val tier: Int, val prayerXp: Double, val coins: IntRange,
        val highChance: Int, val high: IntArray, val lowChance: Int, val low: IntArray
    )

    class Pyre(val owner: String, val logs: Logs, var scenery: Scenery, var remains: Remains? = null, var expires: Int)

    companion object {
        const val PYRE = 4093
        private const val PYRE_TICKS = 49

        // 4099 and 4105 (2004's magic pyre) are empty in this cache, so magic logs show as the yew pyre.
        val LOGS = arrayOf(
            Logs(1511, 3438, 5, 2, 20.0, 50.0, 0.0, 64, 512, 0, 4094, 4100),
            Logs(1521, 3440, 20, 2, 20.0, 70.0, 8.0, 57, 506, 0, 4095, 4101),
            Logs(1519, 3442, 35, 3, 40.0, 100.0, 8.5, 50, 500, 1, 4096, 4102),
            Logs(1517, 3444, 50, 3, 40.0, 175.0, 9.0, 44, 494, 1, 4097, 4103),
            Logs(1515, 3446, 65, 4, 60.0, 255.0, 9.5, 38, 488, 2, 4098, 4104),
            Logs(1513, 3448, 80, 4, 60.0, 404.5, 10.0, 34, 482, 3, 4098, 4104)
        )
        val LOADED = LOGS.map { it.loaded }.distinct().toIntArray()
        val WITH_REMAINS = LOGS.map { it.withRemains }.distinct().toIntArray()

        // Keys run red, brown, crimson, black, purple from 3450 (bronze), 3455 (steel), 3460 (black), 3465 (silver)
        val REMAINS = arrayOf(
            Remains(3396, 0, 25.0, 400..500, 790, intArrayOf(3450, 3451, 3452), 0, intArrayOf()),                  // Loar
            Remains(3398, 0, 37.5, 600..700, 665, intArrayOf(3455, 3456, 3457), 125, intArrayOf(3453, 3454)),      // Phrin
            Remains(3400, 1, 59.5, 700..800, 665, intArrayOf(3460, 3461, 3462), 125, intArrayOf(3458, 3459)),      // Riyl
            Remains(3402, 2, 82.5, 800..900, 508, intArrayOf(3465, 3466, 3467), 282, intArrayOf(3463, 3464)),      // Asyn
            Remains(3404, 3, 100.0, 2200..3200, 0, intArrayOf(), 790, intArrayOf(3468, 3469, 3465, 3466, 3467))   // Fiyr
        )

        /** The stone stands (4065), one beside each pyre: the reward appears on the stand. */
        private val STANDS = intArrayOf(
            3461, 3282, 3461, 3294, 3463, 3270, 3465, 3278, 3465, 3286, 3465, 3290, 3465, 3298, 3467, 3266, 3467, 3274,
            3469, 3282, 3469, 3294, 3471, 3270, 3472, 3268, 3476, 3264, 3476, 3272, 3480, 3268, 3496, 3268, 3500, 3264,
            3500, 3272, 3503, 3275, 3504, 3268, 3507, 3271, 3507, 3279, 3511, 3275
        ).toList().chunked(2).map { Location.create(it[0], it[1], 0) }.toSet()

        val pyres = HashMap<Location, Pyre>()

        /** The stand of the pyre at [pyre]: one tile off either end of its three tiles. */
        fun stand(pyre: Location): Location =
            listOf(pyre.transform(3, 0, 0), pyre.transform(-1, 0, 0), pyre.transform(0, -1, 0), pyre.transform(0, 3, 0))
                .firstOrNull { it in STANDS } ?: pyre

        private fun show(pyre: Pyre, id: Int) {
            val next = pyre.scenery.transform(id)
            SceneryBuilder.replace(pyre.scenery, next)
            pyre.scenery = next
        }

        private fun clear(tile: Location) {
            pyres.remove(tile)?.let { show(it, PYRE) }
        }

        private fun mine(player: Player, tile: Location): Pyre? = pyres[tile]?.takeIf { it.owner == player.name }

        /** Sacred oil on logs: pyre logs, for two to four doses by the kind of log. */
        fun oilLogs(player: Player, oil: Item, log: Item) {
            val logs = LOGS.first { it.log == log.id }
            val doses = ShadesOfMortton.dosesIn(ShadesOfMortton.SACRED_OIL, oil.id)
            if (ShadesOfMortton.stage(player) < ShadesOfMortton.CREATED_SACRED_OIL) {
                sendMessage(player, "This sacred oil doesn't seem fresh. You should make your own.")
                return
            }
            if (doses < logs.doses) {
                sendMessage(player, "${log.name}: This needs ${logs.doses} doses of sacred oil.")
                return
            }
            sendMessage(player, "You use the ${oil.name} on the ${log.name} and get ${Item(logs.pyreLog).name}.")
            val left = doses - logs.doses
            player.inventory.replace(Item(if (left == 0) ShadesOfMortton.VIAL else ShadesOfMortton.SACRED_OIL[4 - left]), oil.slot)
            player.inventory.replace(Item(logs.pyreLog), log.slot)
            rewardXP(player, Skills.FIREMAKING, logs.createXp)
            if (ShadesOfMortton.stage(player) == ShadesOfMortton.CREATED_SACRED_OIL) ShadesOfMortton.setStage(player, ShadesOfMortton.CREATED_PYRE_LOGS)
        }

        fun addLogs(player: Player, item: Item, pyre: Scenery) {
            val logs = LOGS.first { it.pyreLog == item.id }
            when {
                ShadesOfMortton.stage(player) < ShadesOfMortton.CREATED_PYRE_LOGS ->
                    sendMessage(player, "You can't do that until you have made your own funeral pyre logs.")
                getDynLevel(player, Skills.FIREMAKING) < logs.level ->
                    sendMessage(player, "You need a Firemaking level of ${logs.level} to make a pyre from these logs.")
                pyres.values.any { it.owner == player.name } -> sendMessage(player, "You have already started a funeral.")
                pyres.containsKey(pyre.location) -> sendMessage(player, "This funeral pyre is not yours.")
                removeItem(player, Item(item.id)) -> {
                    animate(player, 832)
                    sendMessage(player, "You put some logs on the pyre.")
                    val state = Pyre(player.name, logs, pyre, null, GameWorld.ticks + PYRE_TICKS)
                    pyres[pyre.location] = state
                    show(state, logs.loaded)
                    ShadesOfMortton.setStage(player, ShadesOfMortton.LOGS_ON_PYRE)
                }
            }
        }

        fun addRemains(player: Player, item: Item, tile: Location) {
            val pyre = mine(player, tile)
            if (pyre == null) {
                sendMessage(player, "This funeral pyre is not yours.")
                return
            }
            if (pyre.remains != null || !removeItem(player, Item(item.id))) return
            pyre.remains = REMAINS.first { it.item == item.id }
            pyre.expires = GameWorld.ticks + PYRE_TICKS
            show(pyre, pyre.logs.withRemains)
            animate(player, 832)
            sendMessage(player, "You place the shade's remains on the logs.")
        }

        /** Lighting: an attempt every three ticks; remains too strong for the logs spoil the pyre. */
        fun light(player: Player, tile: Location) {
            val pyre = mine(player, tile)
            when {
                pyre == null -> sendMessage(player, "This funeral pyre is not yours.")
                pyre.remains == null -> sendMessage(player, "You should add some pyre logs and some suitable remains before you light the pyre.")
                !inInventory(player, ShadesOfMortton.TINDERBOX) -> sendMessage(player, "You'll need a tinderbox to light a funeral pyre.")
                else -> {
                    sendMessage(player, "You attempt to light the funeral pyre.")
                    animate(player, 733)
                    pyre.expires = GameWorld.ticks + PYRE_TICKS
                    player.pulseManager.run(object : Pulse(3, player) {
                        override fun pulse(): Boolean {
                            if (pyres[tile] !== pyre) return true
                            if (!statRandom(getDynLevel(player, Skills.FIREMAKING), pyre.logs.low, pyre.logs.high)) {
                                animate(player, 733)
                                pyre.expires = GameWorld.ticks + PYRE_TICKS
                                return false
                            }
                            burn(player, tile, pyre)
                            return true
                        }
                    })
                }
            }
        }

        private fun burn(player: Player, tile: Location, pyre: Pyre) {
            val remains = pyre.remains ?: return
            clear(tile)
            if (pyre.logs.tier < remains.tier) {
                sendMessage(player, "You failed to light the funeral pyre.")
                return
            }
            rewardXP(player, Skills.FIREMAKING, pyre.logs.fireXp)
            rewardXP(player, Skills.PRAYER, remains.prayerXp + pyre.logs.prayerBonus)
            ShadesOfMortton.setStage(player, ShadesOfMortton.LIT_PYRE)
            sendMessage(player, "The shade's spirit rises from the pyre. Something appears on the stone stand beside it.")
            val (id, amount) = reward(remains)
            produceGroundItem(player, id, amount, stand(tile))
        }

        /** The pyre south of the town that the quest's guide names. */
        val QUEST_PYRE: Location = Location.create(3504, 3275, 0)

        /**
         * The quest helper's cremation (puzzle shades-cremate): on the player's own pyre the remains, then Light; with no
         * pyre of theirs (it is cleared after 49 ticks alone, five seconds on a 100 ms world) carried pyre logs onto the
         * quest's pyre again. Null past the stage, or with nothing to put on.
         */
        fun cremateMove(player: Player): Map<String, Any>? {
            if (ShadesOfMortton.stage(player) != ShadesOfMortton.LOGS_ON_PYRE) return null
            val own = pyres.entries.firstOrNull { it.value.owner == player.name }
            if (own != null) {
                val (tile, pyre) = own
                val target = mapOf("name" to "Funeral pyre", "x" to tile.x, "y" to tile.y, "z" to tile.z)
                if (pyre.remains != null) return mapOf("action" to mapOf("option" to "Light"), "target" to target)
                val remains = REMAINS.firstOrNull { inInventory(player, it.item) && it.tier <= pyre.logs.tier } ?: return null
                return mapOf("action" to mapOf("use" to getItemName(remains.item)), "target" to target)
            }
            val logs = LOGS.firstOrNull { inInventory(player, it.pyreLog) } ?: LOGS[0]
            return mapOf("action" to mapOf("use" to getItemName(logs.pyreLog)),
                "items" to listOf(mapOf("item" to getItemName(logs.pyreLog), "id" to logs.pyreLog)),
                "target" to mapOf("name" to "Funeral Pyre", "x" to QUEST_PYRE.x, "y" to QUEST_PYRE.y, "z" to QUEST_PYRE.z))
        }

        /** What a shade's spirit leaves: one of its better keys, one of its lesser keys, or coins. */
        fun reward(remains: Remains, roll: Int = RandomFunction.random(1000)): Pair<Int, Int> = when {
            roll < remains.highChance -> Pair(remains.high[RandomFunction.random(remains.high.size)], 1)
            roll < remains.highChance + remains.lowChance -> Pair(remains.low[RandomFunction.random(remains.low.size)], 1)
            else -> Pair(ShadesOfMortton.COINS, RandomFunction.random(remains.coins.first, remains.coins.last + 1))
        }
    }

    override fun defineListeners() {
        onUseWith(IntType.ITEM, ShadesOfMortton.SACRED_OIL, *LOGS.map { it.log }.toIntArray()) { player, used, with ->
            oilLogs(player, used as Item, with as Item)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LOGS.map { it.pyreLog }.toIntArray(), PYRE) { player, used, with ->
            addLogs(player, used as Item, with as Scenery)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LOGS.map { it.log }.toIntArray(), PYRE) { player, used, _ ->
            sendItemDialogue(player, (used as Item).id, "These logs won't burn hot enough to cremate the dead. You need to make pyre logs.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, REMAINS.map { it.item }.toIntArray(), PYRE) { player, _, _ ->
            sendMessage(player, "You need to put wood on the pyre before adding the remains.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, REMAINS.map { it.item }.toIntArray(), *LOADED) { player, used, with ->
            addRemains(player, used as Item, (with as Scenery).location)
            return@onUseWith true
        }
        on(WITH_REMAINS, IntType.SCENERY, "light") { player, node ->
            light(player, (node as Scenery).location)
            return@on true
        }
        onUseWith(IntType.SCENERY, ShadesOfMortton.TINDERBOX, *WITH_REMAINS) { player, _, with ->
            light(player, (with as Scenery).location)
            return@onUseWith true
        }
    }

    /** A pyre left alone for 49 ticks is cleared, logs, remains and all. */
    override fun tick() {
        if (pyres.isEmpty()) return
        pyres.filterValues { it.expires < GameWorld.ticks }.keys.toList().forEach { clear(it) }
    }
}

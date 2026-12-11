package content.minigame.roguesden

import core.api.openDialogue
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import content.system.CollectionLog
import org.rs09.consts.Items
import java.util.concurrent.ConcurrentHashMap

/**
 * The Rogues' Den maze (released 22 June 2005, removed December 2011): Brian O'Richard's run from the doorway to the
 * centre's wall safes with nothing carried but his mystic jewel. Obstacles drain Agility, traps searched drain Thieving,
 * a trap set off or a guard's grab ends the run; the further the player got, the more each drained level pays. The
 * safes at the centre roll on the player's Thieving for a rogue kit, a rogue's equipment crate or a gem.
 *
 * Numbers: OSRS's (Mod Ash's safe roll, 12 XP a level at the safes, the per-region fractions as luna-rs measured them);
 * obstacle costs from the 2009 wiki's table (ledge 5, bridge 2 a tile, bars 5, blades and pendulums 3, the shortcut
 * door 10 Thieving, each search 1 Thieving).
 */
object RoguesDen {
    const val BRIAN = 2266
    const val JEWEL = Items.MYSTIC_JEWEL_5561
    const val FLASH_POWDER = Items.FLASH_POWDER_5559
    const val ROGUE_KIT = Items.ROGUE_KIT_5558
    const val RIGHT_TILE = 5568
    val TILES = listOf(RIGHT_TILE, 5569, 5570, 5571)
    /** Rogue mask, top, trousers, gloves, boots. */
    val ROGUE_PIECES = listOf(5554, 5553, 5555, 5556, 5557)
    /** What the maze takes back on the way out: its own floor items. The jewel is kept for the next run. */
    val MAZE_ITEMS = TILES + listOf(FLASH_POWDER)

    const val LEDGE_COST = 5
    const val BEAM_COST_PER_TILE = 2
    const val BARS_COST = 5
    const val JUMP_COST = 3
    const val SHORTCUT_COST = 10
    const val SHORTCUT_LEVEL = 80

    /** The lobby side of the doorway, where every run ends, and the first tile inside. */
    val START: Location = Location(3056, 4990, 1)
    val INSIDE: Location = Location(3056, 4992, 1)
    val SAFE_ROOM = 3010..3022 to 5041..5054
    /** The door north of the safes that never opens. */
    val SEALED_DOOR: Location = Location(3021, 5055, 1)

    private val NOT_FAR = arrayOf("Oh dear, you really didn't get very far did you?")
    private val NOT_BAD = arrayOf("Well you didn't do too badly, but you didn't make it", "nearly as far as others have.")
    private val SO_FAR = arrayOf("Amazing, you made it so far!")
    private val PRIZE = arrayOf("Wow you even managed to get the prize, well done!")

    enum class Exit { FAIL, JEWEL, SAFE, LOGOUT }

    /** A region of the maze and the XP per drained level it pays a player leaving from it. */
    class Region(val seed: Location, val multiplier: (Location) -> Double) {
        constructor(x: Int, y: Int, value: Double) : this(Location(x, y, 1), { value })
    }

    /** The regions, earliest first; a tile takes the first region whose flood reaches it. */
    val REGIONS = listOf(
        // the first room: nothing until past its pendulum
        Region(Location(3056, 4993, 1)) { if (it.x >= 3040) 0.0 else 0.2 },
        Region(3020, 4996, 0.2),
        // the second room: the first grill, past the hanging ledge, past the floor blades, past the pendulum row
        Region(Location(2975, 5010, 1)) {
            when {
                it.x >= 2989 -> 0.3
                it.y >= 5028 -> 1.2
                it.y >= 5020 -> 1.0
                else -> 0.4
            }
        },
        Region(2968, 5011, 0.4),
        // across the beam, then past the west corridor's wall traps
        Region(Location(2962, 5053, 1)) { if (it.y >= 5056) 5.0 else 3.0 },
        Region(2971, 5064, 6.0),
        // through the passage by the shortcut and past its floor blade
        Region(Location(2956, 5080, 1)) { if (it.y >= 5076) 6.8 else 5.0 },
        Region(2962, 5105, 7.5), Region(2972, 5094, 7.5), Region(2970, 5085, 8.0), Region(2968, 5079, 8.0),
        Region(3010, 5088, 9.0), Region(3027, 5080, 10.0),
        // the grill room's cells
        Region(3033, 5079, 10.5), Region(3035, 5068, 10.5), Region(3033, 5073, 10.5), Region(3035, 5073, 10.5),
        Region(3038, 5070, 10.5), Region(3038, 5073, 10.5), Region(3038, 5077, 10.5), Region(3042, 5067, 10.5),
        Region(3041, 5070, 10.5), Region(3041, 5073, 10.5), Region(3041, 5077, 10.5), Region(3044, 5073, 10.5),
        Region(3044, 5079, 10.5),
        // the north and east
        Region(Location(3000, 5105, 1)) {
            when {
                it.y >= 5095 -> 8.0
                it.y >= 5031 -> 8.5
                else -> 9.0
            }
        },
        Region(3025, 5021, 9.0), Region(3036, 5021, 9.0), Region(3044, 5022, 9.0),
        Region(3030, 5012, 9.0), Region(3038, 5013, 9.0), Region(3045, 5014, 9.0),
        Region(3000, 5020, 9.5), Region(3005, 5018, 9.5), Region(3005, 5023, 9.5), Region(3016, 5021, 9.5),
        Region(2980, 5045, 10.0),
        // the chest room
        Region(3053, 5043, 4.2), Region(3054, 5065, 4.2), Region(3057, 5030, 4.2),
        Region(3047, 5037, 11.0), Region(3040, 5040, 11.0), Region(3040, 5056, 11.0),
        Region(3012, 5033, 11.2),
        // round the centre, and the safe room
        Region(2992, 5060, 11.5), Region(3018, 5066, 11.5), Region(2995, 5050, 11.5)
    )

    /** A player's run through the maze. */
    class Run(var agility: Int, var thieving: Int) {
        var agilitySpent = 0
        var thievingSpent = 0
        /** The XP per drained level of the last region the player stood in. */
        var multiplier = 0.0
        /** Set once the player goes through a gallery door: the run then pays nothing. */
        var forfeited = false
        /** Set when the run is ending, so nothing else fires. */
        var leaving = false
        /** Set when the safe paid out, for Brian's line. */
        var prize = false
        /** Traps disarmed for this player, by their object's tile, with the tiles that set them off. */
        val disarmed = HashMap<Location, List<Location>>()
        /** The trap the player clicked to search, which doesn't fire while they walk up to it, until [searchingUntil]. */
        var searching: Location? = null
        var searchingUntil = 0
        /** The tiles stepped onto since the last check, and the crossing stood on at the last check. */
        val walked = ArrayList<Location>()
        var crossing = -1
        /** The gear door's nine dials (0 up, 1 right, 2 down, 3 left), scrambled on the first opening of the run. */
        var dials: IntArray? = null
    }

    /** Players inside, checked every tick by [RoguesDenTick]. */
    val inside: MutableMap<Player, Run> = ConcurrentHashMap()

    fun run(player: Player): Run? = inside[player]

    fun hasAccess(player: Player): Boolean = player.getAttribute("/save:roguesden:access", false)
    fun grantAccess(player: Player) = player.setAttribute("/save:roguesden:access", true)
    fun pendingCrates(player: Player): Int = player.getAttribute("/save:roguesden:crates", 0)
    fun setPendingCrates(player: Player, n: Int) {
        if (n <= 0) player.removeAttribute("roguesden:crates") else player.setAttribute("/save:roguesden:crates", n)
    }

    fun meetsLevels(player: Player): Boolean =
        player.skills.getStaticLevel(Skills.THIEVING) >= 50 && player.skills.getStaticLevel(Skills.AGILITY) >= 50

    /** The skill Brian tells the player to train, or null when both are 50. */
    fun missingSkill(player: Player): String? = when {
        player.skills.getStaticLevel(Skills.THIEVING) < 50 -> "Thieving"
        player.skills.getStaticLevel(Skills.AGILITY) < 50 -> "Agility"
        else -> null
    }

    enum class Entry { OK, NO_JEWEL, CARRYING, FOLLOWER }

    /** Whether the doorway lets the player in: the jewel and nothing else, nothing worn, no follower. */
    fun entryCheck(player: Player): Entry = when {
        player.inventory.getAmount(JEWEL) == 0 -> Entry.NO_JEWEL
        player.inventory.toArray().any { it != null && it.id != JEWEL } || player.equipment.itemCount() > 0 -> Entry.CARRYING
        player.familiarManager.hasFamiliar() -> Entry.FOLLOWER
        else -> Entry.OK
    }

    /** Starts a run: Prayer drops to nothing, Agility and Thieving go to their normal levels. */
    fun enter(player: Player) {
        player.skills.setLevel(Skills.AGILITY, player.skills.getStaticLevel(Skills.AGILITY))
        player.skills.setLevel(Skills.THIEVING, player.skills.getStaticLevel(Skills.THIEVING))
        player.prayer.reset()
        player.skills.setLevel(Skills.PRAYER, 0)
        inside[player] = Run(player.skills.getLevel(Skills.AGILITY), player.skills.getLevel(Skills.THIEVING))
    }

    /** Spends [points] of [skill] on an obstacle; false, spending nothing, when the player hasn't enough. */
    fun spend(player: Player, skill: Int, points: Int): Boolean {
        val run = run(player) ?: return false
        val level = player.skills.getLevel(skill)
        if (level < points) return false
        player.skills.setLevel(skill, level - points)
        if (skill == Skills.AGILITY) {
            run.agilitySpent += points
            run.agility = level - points
        } else {
            run.thievingSpent += points
            run.thieving = level - points
        }
        return true
    }

    /** Ends the run with a trap: [message] and [trap]'s animation now, [playerAnim] on the player, out 3 ticks later. */
    fun fail(player: Player, message: String? = null, playerAnim: Int = -1, trap: RoguesDenMap.PlacedTrap? = null) {
        val run = run(player) ?: return
        if (run.leaving) return
        run.leaving = true
        message?.let { sendMessage(player, it) }
        trap?.let { core.api.animateScenery(it.scenery, it.type.trapAnim) }
        player.walkingQueue.reset()
        player.lock(4)
        if (playerAnim != -1) player.animate(Animation(playerAnim))
        core.api.runTask(player, 3) { leave(player, Exit.FAIL) }
    }

    fun inSafeRoom(l: Location) = l.z == 1 && l.x in SAFE_ROOM.first && l.y in SAFE_ROOM.second

    /**
     * Takes the player out to the lobby, puts their levels back, takes the maze's floor items and pays the run's
     * experience with Brian's line. On logout only the levels and the place are put back.
     */
    fun leave(player: Player, exit: Exit) {
        val run = inside.remove(player)
        val from = player.location
        player.walkingQueue.reset()
        player.animate(Animation(-1))
        player.skills.setLevel(Skills.AGILITY, player.skills.getStaticLevel(Skills.AGILITY))
        player.skills.setLevel(Skills.THIEVING, player.skills.getStaticLevel(Skills.THIEVING))
        player.skills.setLevel(Skills.PRAYER, player.skills.getStaticLevel(Skills.PRAYER))
        for (id in MAZE_ITEMS) {
            val amount = player.inventory.getAmount(id)
            if (amount > 0) player.inventory.remove(Item(id, amount))
        }
        if (exit == Exit.LOGOUT) {
            player.location = START
            return
        }
        player.properties.teleportLocation = START
        if (run == null) return
        val multiplier = experiencePerLevel(run, exit)
        val agilityXp = run.agilitySpent * multiplier
        val thievingXp = run.thievingSpent * multiplier
        if (agilityXp > 0) player.skills.addExperience(Skills.AGILITY, agilityXp, true)
        if (thievingXp > 0) player.skills.addExperience(Skills.THIEVING, thievingXp, true)
        val line = when {
            multiplier == 0.0 -> NOT_FAR
            exit == Exit.SAFE && run.prize -> PRIZE
            exit == Exit.SAFE || inSafeRoom(from) -> SO_FAR
            else -> NOT_BAD
        }
        openDialogue(player, BrianOutcomeDialogue(line, if (multiplier > 0.0) thievingXp.toInt() else -1, agilityXp.toInt()))
    }

    fun experiencePerLevel(run: Run, exit: Exit): Double = when {
        run.forfeited -> 0.0
        exit == Exit.SAFE -> 12.0
        else -> run.multiplier
    }

    enum class Prize { NOTHING, KIT, CRATE, GEM }

    /**
     * The centre safe's roll (Mod Ash, 2020): a number 0-199 above the player's Thieving slips half the time, the other
     * half costs a level and rolls on; the roll is 3/8 a kit, else a crate (or, as 2009 also paid, a gem 1 in 8).
     */
    fun safeRoll(player: Player, roll: Int = RandomFunction.random(200), coin: Boolean = RandomFunction.random(2) == 0,
                 prize: Int = RandomFunction.random(8)): Prize {
        if (roll > player.skills.getLevel(Skills.THIEVING)) {
            if (coin) return Prize.NOTHING
            spend(player, Skills.THIEVING, 1)
        }
        return when {
            prize < 3 -> Prize.KIT
            prize < 7 -> Prize.CRATE
            else -> Prize.GEM
        }
    }

    /** The lobby safes' uncut gems, by weight out of 128 (25+56+21 coins make the rest). */
    val GEMS = listOf(Items.UNCUT_SAPPHIRE_1623 to 12, Items.UNCUT_EMERALD_1621 to 9, Items.UNCUT_RUBY_1619 to 4, Items.UNCUT_DIAMOND_1617 to 1)

    /** Pays the safe's [prize]; true when something was given. */
    fun pay(player: Player, prize: Prize): Boolean {
        val run = run(player)
        when (prize) {
            Prize.NOTHING -> return false
            Prize.KIT -> core.api.addItemOrDrop(player, ROGUE_KIT)
            Prize.CRATE -> setPendingCrates(player, pendingCrates(player) + 1)
            Prize.GEM -> {
                val total = GEMS.sumOf { it.second }
                var pick = RandomFunction.random(total)
                val gem = GEMS.first { pick -= it.second; pick < 0 }.first
                core.api.addItemOrDrop(player, gem)
            }
        }
        run?.prize = true
        return true
    }

    /** Opens a rogue's equipment crate: the chosen piece (or a kit) into the pack. */
    fun openCrate(player: Player, item: Int): Boolean {
        val pending = pendingCrates(player)
        if (pending <= 0) return false
        setPendingCrates(player, pending - 1)
        core.api.addItemOrDrop(player, item)
        if (item in ROGUE_PIECES) CollectionLog.obtain(player, item)
        return true
    }

    /**
     * Rogue equipment's pickpocketing bonus: each piece worn is a 15% chance of twice the loot, the whole set always.
     * Adds a copy of each item in [loot] when it pays; true when it did.
     */
    @JvmStatic
    fun doubleLoot(player: Player, loot: MutableList<Item>, roll: Int = RandomFunction.random(100)): Boolean {
        val worn = ROGUE_PIECES.count { player.equipment.contains(it, 1) }
        if (worn == 0 || (worn < ROGUE_PIECES.size && roll >= 15 * worn)) return false
        loot.addAll(loot.map { Item(it.id, it.amount) })
        sendMessage(player, "Your rogue clothing allows you to steal twice as much loot!")
        return true
    }

    /** The gear door: dial [index] turns, and the dials above, below and to each side turn the other way. */
    fun turn(dials: IntArray, index: Int, clockwise: Boolean) {
        val step = if (clockwise) 1 else 3
        dials[index] = (dials[index] + step) % 4
        val row = index / 3
        val col = index % 3
        for ((r, c) in listOf(row - 1 to col, row + 1 to col, row to col - 1, row to col + 1)) {
            if (r in 0..2 && c in 0..2) dials[r * 3 + c] = (dials[r * 3 + c] + 4 - step) % 4
        }
    }
}

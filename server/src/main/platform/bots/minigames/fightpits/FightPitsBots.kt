package platform.bots.minigames.fightpits

import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Place
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.Tactics
import platform.bots.minigames.pick
import kotlin.random.Random

/**
 * The TzHaar Fight Pit's regulars, so one person has a game: while a person is in TzHaar city or the pit, a handful
 * of bots (`minigame_bots_pits`, default 6) go in through the door like anyone (object 9369, so the pit's own plugin
 * counts them), wait in the lobby, are taken into the pit when a round starts, and fight until one is left. The pit is
 * a safe death: a beaten bot wakes in the lobby and waits for the next round. The bots come at the levels of the people
 * about ([Levels.matched]), and walk out one by one for others when those people go and others come; how they fight is [Pvp], and whom [Tactics]. A bot's combat level counts for a quarter
 * towards the winner's Tokkul (TzhaarFightPitsPlugin), so a person beating bots is paid less than beating people.
 * When nobody is about, they walk out and log off.
 */
object FightPitsBots : PopulationController("pits") {
    const val DEFAULT = 6
    private val OUTSIDE = ZoneBorders(2397, 5178, 2401, 5181)
    val LOBBY = ZoneBorders(2394, 5169, 2404, 5175)
    val PIT = ZoneBorders(2368, 5120, 2420, 5167)
    private val NEAR = ZoneBorders(2368, 5056, 2560, 5190)
    private val DOOR = Location(2399, 5176, 0)
    private const val DOOR_ID = 9369
    /** in a pit of fewer than [FULL], the place of the one bot that stands [STRONGER] levels above the person */
    private const val STRONG = 4
    private const val STRONGER = 25
    private const val FULL = 10
    /** the place of the bot being logged in, from [newProfile] to [dress] */
    private var place: Place? = null

    private val BANDS = listOf(50 to 15, 70 to 30, 90 to 30, 110 to 25)
    private val LINES = listOf("gl all", "gg", "who's champ?", "1 left", "come on then", "tokkul time", "nice", "rematch",
        "ty", "so close", "don't run", "next round", "lol", "brb food", "watch the orb", "JalYt", "gz champ")

    override val spawnArea: ZoneBorders get() = OUTSIDE

    override fun peopleAround() = people().any { NEAR.insideBorder(it.location) }

    override fun population(): Int {
        if (!peopleAround()) return 0
        return ServerConfigParser.tomlData?.getLong("world.minigame_bots_pits", DEFAULT.toLong())?.toInt() ?: DEFAULT
    }

    /** The people the round is for: those in the lobby and the pit, else whoever is about the city. */
    private fun opponents(): List<Player> {
        val near = people().filter { NEAR.insideBorder(it.location) }
        return near.filter { LOBBY.insideBorder(it.location) || PIT.insideBorder(it.location) }.ifEmpty { near }
    }

    override fun newProfile(): BotProfile {
        val people = opponents()
        place = if (people.isEmpty()) null else Place.next(bots.filter { !it.retiring }, people)
        // a pit too small for a maxed player has one fighter well above the person
        val combat = place?.let { if (it.n == STRONG && population() < FULL) (people.maxOf { p -> p.properties.currentCombatLevel } + STRONGER).coerceAtMost(Levels.MAXED) else Levels.matched(people, it.n) }
        val levels = HashMap(Levels.combat(combat?.let { Levels.centreFor(it) } ?: pick(BANDS) { it.second }.first.coerceAtMost(99), 10))
        val roll = Random.nextInt(100)
        val style = if (roll < 15) "mage" else if (roll < 40) "ranged" else "melee"
        when (style) {
            "mage" -> levels[Skills.MAGIC] = Levels.around(levels.getValue(Skills.MAGIC) + 12, 6)
            "ranged" -> levels[Skills.RANGE] = Levels.around(levels.getValue(Skills.RANGE) + 12, 6)
        }
        if (combat != null) levels.putAll(Levels.tuned(levels, combat))
        val lead = when (style) { "mage" -> levels.getValue(Skills.MAGIC); "ranged" -> levels.getValue(Skills.RANGE); else -> levels.getValue(Skills.ATTACK) }
        return BotProfile(style, levels, Levels.tierFor(lead, levels.getValue(Skills.DEFENCE)), Random.nextDouble(0.5, 1.0), Competence.roll(place?.let { Levels.maxed(it.n) } == true))
    }

    override fun dress(bot: MinigameBot) {
        Gear.dress(bot.player, bot.profile.gearTier, ranged = bot.profile.role == "ranged", mage = bot.profile.role == "mage")
        if (!platform.rl.Seats.rl(bot, key)) Gear.swaps(bot) // a policy fights with what it was trained in
        restock(bot)
        Place.give(bot, place)
    }

    /** Between rounds, one bot at a time that was built around people who are gone makes way for one built around those who came. */
    override fun organise() {
        val people = opponents()
        if (people.isEmpty() || bots.any { it.retiring }) return
        bots.firstOrNull { !inPit(it) && Place.of(it)?.suits(people) != true }?.retiring = true
    }

    private fun food(bot: MinigameBot) = Gear.foodFor(bot.profile.gearTier)

    private fun restock(bot: MinigameBot) {
        val p = bot.player
        val want = 4 + bot.profile.competence.ordinal * 2
        val have = p.inventory.getAmount(food(bot))
        if (have < want) p.inventory.add(Item(food(bot), want - have))
        Tactics.refill(bot)
    }

    private fun inPit(bot: MinigameBot) = PIT.insideBorder(bot.player.location)
    private fun inLobby(bot: MinigameBot) = LOBBY.insideBorder(bot.player.location)

    /** In the pit, the round must play out: a bot leaves from the lobby or outside. */
    override fun committed(bot: MinigameBot) = inPit(bot)

    override fun readyToLeave(bot: MinigameBot) = !inPit(bot) && !inLobby(bot)

    override fun leaving(bot: MinigameBot) {
        bot.player.inventory.remove(Item(6529, bot.player.inventory.getAmount(6529))) // the bot's Tokkul goes with it
    }

    private fun door(bot: MinigameBot) {
        val door = RegionManager.getObject(DOOR) ?: return
        if (door.id != DOOR_ID || bot.busy()) return
        bot.interact(door, "pass")
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        if (!bot.ready() || p.locks.isMovementLocked) return
        bot.acted()
        when {
            inPit(bot) -> {
                bot.memory["pit"] = true
                val foes = RegionManager.getLocalPlayers(p.location, 14).filter { it !== p && it.isActive && !it.isInvisible && PIT.insideBorder(it.location) && bot.canAttack(it) }
                if (Pvp.fight(bot, foes, foods = intArrayOf(food(bot)), picks = Tactics.picks(bot, foes))) {
                    if (Random.nextInt(150) == 0) bot.say(LINES.random())
                    return
                }
                if (bot.busy()) return
                // nobody in reach: towards the nearest fighter, else about the middle
                val near = RegionManager.getLocalPlayers(p.location, 40).filter { it !== p && !it.isInvisible && PIT.insideBorder(it.location) }.minByOrNull { it.location.getDistance(p.location) }
                bot.task = if (near != null) "hunting" else "champion, waiting"
                if (near != null) bot.walkTo(near.location) else if (Random.nextInt(6) == 0) bot.idleAround(Location(2398, 5150, 0), 6)
            }
            inLobby(bot) -> {
                if (bot.memory.remove("pit") != null) { bot.gamesPlayed++; Pvp.forget(bot) }
                p.fullRestore()
                restock(bot)
                if (bot.retiring) { bot.task = "leaving"; door(bot); return }
                bot.task = "waiting for the next round"
                if (Random.nextInt(40) == 0) bot.say(LINES.random())
                else if (!bot.busy() && Random.nextInt(5) == 0) bot.idleAround(Location(2399, 5172, 0), 3)
            }
            else -> {
                if (bot.retiring) return
                bot.task = "going in"
                if (bot.near(DOOR, 1)) door(bot) else if (!bot.busy()) bot.walkTo(Location(2399, 5177, 0))
            }
        }
    }
}

/** Its own ticker, beside MinigameBots' list. */
class FightPitsBotsTicker : TickListener {
    override fun tick() {
        try { FightPitsBots.tick() } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.ERR, "fight pits bots: $e") }
    }
}

package platform.bots.minigames.clanwars

import content.minigame.clanwars.ClanWarsFreeForAll
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.Place
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.Tactics
import platform.bots.minigames.pick
import kotlin.random.Random

/**
 * The Challenge Hall's free-for-all arenas, as busy as they were: two thirds of the bots (`minigame_bots_ffa`) in the
 * white portal's safe arena and the rest in the red portal's dangerous one. They fight as the arenas' regulars did, in a
 * knot just north of the non-combat line: in over the line with a pack of food, onto whoever their skill picks
 * ([Pvp.choose] of [Tactics.picks]: the nearest, their attacker, or the hurt), back over the line when the food is gone to eat up and
 * restock (the bank trip, which those arenas' players made through the portal), and in again. A death in the safe arena
 * puts a bot back by the portal like anyone; one that dies in the dangerous arena is gone, and another logs in.
 *
 * While a person is in an arena, or in the hall outside with nobody in, three of its bots in four are built around their
 * level ([Levels.matched]: a bell curve, a maxed player or two among them) and the fourth is whoever it was. A bot changes only where nobody sees it, or as
 * it comes back in by the portal ([fit]). How they fight is [Pvp].
 */
object FfaBots : PopulationController("ffa") {
    private val SAFE = ClanWarsFreeForAll.SAFE
    private val DANGEROUS = ClanWarsFreeForAll.DANGEROUS
    private var next = SAFE
    private val HALL = ZoneBorders(3250, 3660, 3295, 3710)
    /** tiles within which a person sees a bot */
    private const val SIGHT = 16
    /** the place of the bot being dressed, from [profile] to [dress] */
    private var place: Place? = null

    override val spawnArea: ZoneBorders get() = next.arrival

    /** mostly the mid and high levels who lived in those arenas, a few low ones trying their luck */
    private val BANDS = listOf(40 to 15, 60 to 30, 78 to 30, 92 to 25)
    private val LINES = listOf("gf", "gg", "lol", "1v1 me", "no safing", "dds lol", "nice spec", "pile him", "ty for the kill", "brb food", "who wants a fight",
        "so close", "pray flick much", "out of food", "stop running", "noob", "rematch", "u got lucky", "team?", "no team", "gl")

    override fun peopleAround() = people().any { arenaOf(it) != null }

    private fun arenaOf(p: Player): ClanWarsFreeForAll.Arena? = listOf(SAFE, DANGEROUS).firstOrNull { it.arena.insideBorder(p.location.x, p.location.y) }
    private fun home(bot: MinigameBot) = if (bot.profile.role.endsWith("dangerous")) DANGEROUS else SAFE

    /** The people [arena]'s bots are matched to: those in it, else those who may walk in from the hall. */
    private fun visitors(arena: ClanWarsFreeForAll.Arena): List<Player> =
        people().let { all -> all.filter { arenaOf(it) === arena }.ifEmpty { all.filter { HALL.insideBorder(it.location) } } }

    override fun newProfile(): BotProfile {
        val here = bots.filter { home(it) === next && !it.retiring }
        val matched = here.filter { Place.of(it) != null }
        return profile(next, matched, if (matched.size > here.size - here.size / 4) emptyList() else visitors(next))
    }

    /** A regular of [arena] built around [visitors] in the first place none of [matched] holds, or with none of them, any of its mix. */
    private fun profile(arena: ClanWarsFreeForAll.Arena, matched: List<MinigameBot>, visitors: List<Player>): BotProfile {
        place = if (visitors.isEmpty()) null else Place.next(matched, visitors)
        val combat = place?.let { Levels.matched(visitors, it.n) }
        val levels = HashMap(Levels.combat(combat?.let { Levels.centreFor(it) } ?: pick(BANDS) { it.second }.first, 10))
        val roll = Random.nextInt(100)
        val style = if (roll < 22) "mage" else if (roll < 48) "ranged" else "melee"
        when (style) { "mage" -> levels[Skills.MAGIC] = Levels.around(levels.getValue(Skills.MAGIC) + 12, 6); "ranged" -> levels[Skills.RANGE] = Levels.around(levels.getValue(Skills.RANGE) + 12, 6) }
        if (combat != null) levels.putAll(Levels.tuned(levels, combat))
        val lead = when (style) { "mage" -> levels.getValue(Skills.MAGIC); "ranged" -> levels.getValue(Skills.RANGE); else -> levels.getValue(Skills.ATTACK) }
        return BotProfile("$style:${if (arena === DANGEROUS) "dangerous" else "safe"}", levels, Levels.tierFor(lead, levels.getValue(Skills.DEFENCE)), Random.nextDouble(0.5, 1.0), Competence.roll(place?.let { Levels.maxed(it.n) } == true))
    }

    override fun dress(bot: MinigameBot) {
        val style = bot.profile.role.substringBefore(':')
        Gear.dress(bot.player, bot.profile.gearTier, ranged = style == "ranged", mage = style == "mage")
        if (!platform.rl.Seats.rl(bot, key)) Gear.swaps(bot) // a policy fights with what it was trained in
        restock(bot)
        Place.give(bot, place)
    }

    private fun food(bot: MinigameBot) = Gear.foodFor(bot.profile.gearTier)
    private fun restock(bot: MinigameBot) {
        val p = bot.player
        val have = p.inventory.getAmount(food(bot))
        val want = 6 + bot.profile.competence.ordinal * 2
        if (have < want) p.inventory.add(Item(food(bot), want - have))
        Tactics.refill(bot)
        p.fullRestore()
    }

    /** A bot never holds a place it must keep: it leaves between fights. */
    override fun committed(bot: MinigameBot) = bot.fighting()

    override fun organise() {
        val safe = bots.count { home(it) === SAFE }
        next = if (safe * 3 < bots.size * 2 || bots.isEmpty()) SAFE else DANGEROUS
        // killed in the dangerous arena (it wakes far away): gone
        for (b in bots) if (arenaOf(b.player) == null && b.player.properties.teleportLocation == null) b.retiring = true
        for (arena in listOf(SAFE, DANGEROUS)) fit(arena)
    }

    /** Three bots of [arena] in four built around its visitors, one changed a tick, out of sight or just back by the portal. */
    private fun fit(arena: ClanWarsFreeForAll.Arena) {
        val visitors = visitors(arena)
        val here = bots.filter { home(it) === arena && !it.retiring }
        val matched = here.filter { Place.of(it)?.suits(visitors) == true && visitors.isNotEmpty() }
        var changed = false
        for (b in here) {
            val at = b.player.location
            val was = b.memory.put("at", at) as? Location
            val back = was != null && !arena.fighting(at) && was.getDistance(at) > 4 // beaten, and by the portal again
            if (changed || b in matched || arenaOf(b.player) !== arena || b.player.skills.lifepoints <= 0) continue
            // with nobody about, the arena goes back to its own mix
            if (if (visitors.isEmpty()) Place.of(b) == null else matched.size >= here.size - here.size / 4) continue
            if (!back && (b.fighting() || visitors.any { it.location.withinDistance(at, SIGHT) })) continue
            b.memory.clear()
            b.memory["at"] = at
            refit(b, profile(arena, matched, visitors))
            changed = true
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val arena = arenaOf(p) ?: return
        if (!bot.ready() || p.locks.isMovementLocked) return
        bot.acted()
        val fightZone = arena.fighting(p.location)
        if (!fightZone) {
            // south of the line: safe. Eat up, restock, a word, then back in
            Pvp.pray(bot, null)
            if ("rest" !in bot.memory) Pvp.forget(bot)
            val until = bot.memory.getOrPut("rest") { bot.now + Random.nextInt(8, 30) } as Int
            if (bot.now < until) {
                bot.task = "resting behind the line"
                if (Random.nextInt(30) == 0) bot.say(LINES.random()) else if (!bot.busy() && Random.nextInt(4) == 0) bot.idleAround(p.location, 2)
                return
            }
            restock(bot)
            bot.task = "going in"
            // the knot of the fight: a little way north of the line, across the arena's middle
            val a = arena.arena
            val mid = (a.southWestX + a.northEastX) / 2
            if (!bot.busy()) bot.walkTo(Location(mid + Random.nextInt(-14, 15), arena.line + Random.nextInt(3, 18), 0))
            return
        }
        bot.memory.remove("rest")
        // out of food and nearly dead: the skilled step back over the line; the rest fight on (and die, and come back)
        if (Pvp.beaten(bot, food(bot)) || (p.inventory.getAmount(food(bot)) == 0 && bot.hp < bot.maxHp / 2 && bot.profile.competence != Competence.NOVICE && Random.nextInt(3) == 0)) {
            bot.task = "running for the line"
            p.properties.combatPulse.stop()
            bot.walkTo(Location(p.location.x, arena.line - 2, 0))
            return
        }
        val foes = RegionManager.getLocalPlayers(p.location, 9).filter { it !== p && it.isActive && arena.fighting(it.location) && bot.canAttack(it) }
        if (Pvp.fight(bot, foes, foods = intArrayOf(food(bot)), picks = Tactics.picks(bot, foes))) {
            if (Random.nextInt(120) == 0) bot.say(LINES.random())
            return
        }
        if (bot.busy()) return
        // nobody in reach: toward the nearest player in the fighting half, else about the knot
        val near = RegionManager.getLocalPlayers(p.location, 30).filter { it !== p && arena.fighting(it.location) }.minByOrNull { it.location.getDistance(p.location) }
        bot.task = "looking for a fight"
        if (near != null) bot.walkTo(near.location)
        else { val a = arena.arena; bot.walkTo(Location((a.southWestX + a.northEastX) / 2 + Random.nextInt(-14, 15), arena.line + Random.nextInt(3, 18), 0)) }
    }
}

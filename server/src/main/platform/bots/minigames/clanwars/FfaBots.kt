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
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.pick
import kotlin.random.Random

/**
 * The Challenge Hall's free-for-all arenas, as busy as they were: two thirds of the bots (`minigame_bots_ffa`) in the
 * white portal's safe arena and the rest in the red portal's dangerous one. They fight as the arenas' regulars did, in a
 * knot just north of the non-combat line: in over the line with a pack of food, onto whoever their skill picks
 * ([Pvp.choose]: the nearest, their attacker, or the pile), back over the line when the food is gone to eat up and
 * restock (the bank trip, which those arenas' players made through the portal), and in again. A death in the safe arena
 * puts a bot back by the portal like anyone; one that dies in the dangerous arena is gone, and another logs in.
 */
object FfaBots : PopulationController("ffa") {
    private val SAFE = ClanWarsFreeForAll.SAFE
    private val DANGEROUS = ClanWarsFreeForAll.DANGEROUS
    private var next = SAFE

    override val spawnArea: ZoneBorders get() = next.arrival

    /** mostly the mid and high levels who lived in those arenas, a few low ones trying their luck */
    private val BANDS = listOf(40 to 15, 60 to 30, 78 to 30, 92 to 25)
    private val LINES = listOf("gf", "gg", "lol", "1v1 me", "no safing", "dds lol", "nice spec", "pile him", "ty for the kill", "brb food", "who wants a fight",
        "so close", "pray flick much", "out of food", "stop running", "noob", "rematch", "u got lucky", "team?", "no team", "gl")

    override fun peopleAround() = people().any { arenaOf(it) != null }

    private fun arenaOf(p: Player): ClanWarsFreeForAll.Arena? = listOf(SAFE, DANGEROUS).firstOrNull { it.arena.insideBorder(p.location.x, p.location.y) }
    private fun home(bot: MinigameBot) = if (bot.profile.role.endsWith("dangerous")) DANGEROUS else SAFE

    override fun newProfile(): BotProfile {
        val levels = HashMap(Levels.combat(pick(BANDS) { it.second }.first, 10))
        val roll = Random.nextInt(100)
        val style = if (roll < 22) "mage" else if (roll < 48) "ranged" else "melee"
        when (style) { "mage" -> levels[Skills.MAGIC] = Levels.around(levels.getValue(Skills.MAGIC) + 12, 6); "ranged" -> levels[Skills.RANGE] = Levels.around(levels.getValue(Skills.RANGE) + 12, 6) }
        val lead = when (style) { "mage" -> levels.getValue(Skills.MAGIC); "ranged" -> levels.getValue(Skills.RANGE); else -> levels.getValue(Skills.ATTACK) }
        return BotProfile("$style:${if (next === DANGEROUS) "dangerous" else "safe"}", levels, Levels.tierFor(lead, levels.getValue(Skills.DEFENCE)), Random.nextDouble(0.5, 1.0), Competence.roll())
    }

    override fun dress(bot: MinigameBot) {
        val style = bot.profile.role.substringBefore(':')
        Gear.dress(bot.player, bot.profile.gearTier, ranged = style == "ranged", mage = style == "mage")
        restock(bot)
    }

    private fun food(bot: MinigameBot) = Gear.foodFor(bot.profile.gearTier)
    private fun restock(bot: MinigameBot) {
        val p = bot.player
        val have = p.inventory.getAmount(food(bot))
        val want = 6 + bot.profile.competence.ordinal * 2
        if (have < want) p.inventory.add(Item(food(bot), want - have))
        p.fullRestore()
    }

    /** A bot never holds a place it must keep: it leaves between fights. */
    override fun committed(bot: MinigameBot) = bot.fighting()

    override fun organise() {
        val safe = bots.count { home(it) === SAFE }
        next = if (safe * 3 < bots.size * 2 || bots.isEmpty()) SAFE else DANGEROUS
        // killed in the dangerous arena (it wakes far away): gone
        for (b in bots) if (arenaOf(b.player) == null && b.player.properties.teleportLocation == null) b.retiring = true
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
        val allies = emptyList<MinigameBot>() // free for all: nobody's pile but your own
        if (Pvp.fight(bot, foes, allies, food(bot))) {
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

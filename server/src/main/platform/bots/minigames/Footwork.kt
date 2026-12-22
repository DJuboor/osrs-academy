package platform.bots.minigames

import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import kotlin.random.Random

/**
 * Where a bot stands in a fight. It walks only while its own attack recharges, so no swing is lost to a step:
 * - a foe held in place is stepped away from (a bow or a spell in hand) or under (a blade: neither can swing on one tile),
 *   and the bot is back in time for its own swing ([step]);
 * - hurt, with food left, against a foe that can be got away from (held, a walk behind, or shooting past a wall), it
 *   breaks off, eats its fill out of reach and comes back ([breakOff], [away]);
 * - beside others under a caster's eye, it steps clear so one barrage doesn't hit them all ([spread]).
 * Which of these a bot does at all is its [Pvp.Trick]s'.
 */
object Footwork {
    private const val STEPPED = "pvp:stepped"
    private const val AWAY = "pvp:away"
    private const val REST = "pvp:rest"
    private const val FOODS = "pvp:foods"
    private const val ROOTED = "pvp:rooted"
    /** ticks a bot stays out of a fight to eat, at most, and before it breaks off again */
    private const val AWAY_TICKS = 14
    private const val REST_TICKS = 30
    /** the share of its hitpoints a bot breaks off under, and comes back at */
    private const val HURT = 0.45
    private const val HEALED = 0.8

    /** The game's rules keep the bot where it stands (a duel without movement) until [forget]. */
    fun root(bot: MinigameBot) { bot.memory[ROOTED] = true }

    fun forget(bot: MinigameBot) { for (k in listOf(STEPPED, AWAY, REST, FOODS, ROOTED)) bot.memory.remove(k) }

    /** Whether the bot can't walk: frozen, bound, or held by the rules. */
    fun stuck(bot: MinigameBot) = bot.memory[ROOTED] == true || Pvp.held(bot.player) > 0

    /** A brain that walks the bot somewhere has the last word: a step of the fight's own is over. */
    fun leave(bot: MinigameBot) { bot.memory.remove(STEPPED); bot.memory.remove(AWAY) }

    /** The bot goes elsewhere (a walk, a creature): [Pvp.tick] doesn't pull it back to whom it was on until it is sent at them again. */
    fun turnAway(bot: MinigameBot) { leave(bot); bot.memory.remove("pvp:on") }

    /** Whether the bot is out of its fight to eat ([breakOff]): its game leaves it be until it is back. */
    fun isAway(bot: MinigameBot) = bot.memory[AWAY] != null

    /** Mid-step or away: an attack click now would undo it. */
    fun isBusy(bot: MinigameBot) = isAway(bot) || bot.memory[STEPPED] != null

    /** The step in the bot's recharge against a held [foe]; true while the bot is on it and should not swing yet. */
    fun step(bot: MinigameBot, foe: Player): Boolean {
        val p = bot.player
        val m = bot.memory
        val wait = Pvp.wait(p)
        val under = p.location == foe.location
        if (m[STEPPED] != null) {
            if (stuck(bot)) { m.remove(STEPPED); return false }
            when {
                wait <= 1 || !under && Pvp.held(foe) == 0 -> { m.remove(STEPPED); Pvp.swing(bot, foe) }
                under && wait == 2 -> beside(foe)?.let { bot.stepTo(it) }
            }
            return true
        }
        if (wait < 3 || Pvp.held(foe) < 2 || stuck(bot) || !Pvp.knows(bot, Pvp.Trick.STEP) || Pvp.handsFull(p)) return false
        val gap = Pvp.gap(p.location, foe.location)
        val to = if (Pvp.kit(bot) == Pvp.Style.MELEE) foe.location.takeIf { gap == 1 && Pvp.wait(foe) < wait && Pvp.target(bot) === foe }
            else if (gap <= 2 && Pvp.kit(foe) == Pvp.Style.MELEE) ring(p, 3, minOf(5, 2 * (wait - 1))).filter { Pvp.gap(it, foe.location) in 3..6 && sees(it, foe.location) }.maxByOrNull { Pvp.gap(it, foe.location) }
            else null
        if (to == null || !bot.stepTo(to)) return false
        m[STEPPED] = bot.now
        m["pvp:steps"] = (m["pvp:steps"] as? Int ?: 0) + 1
        return true
    }

    /**
     * Hurt and able to get out of [foe]'s reach: off it goes, to eat [foods] there and come back. True if it went (or is
     * already out). False for a bot that doesn't know to, has nothing to eat, or would only be hit on the way.
     */
    fun breakOff(bot: MinigameBot, foe: Player, vararg foods: Int): Boolean {
        if (isAway(bot)) return true
        val p = bot.player
        if (bot.hp > bot.maxHp * HURT || stuck(bot) || Pvp.handsFull(p) || !Pvp.knows(bot, Pvp.Trick.HEAL)) return false
        if (bot.now < (bot.memory[REST] as? Int ?: 0) || foods.sumOf { p.inventory.getAmount(it) } < 2) return false
        val to = refuge(bot, foe) ?: return false
        if (!bot.stepTo(to)) return false
        bot.memory[AWAY] = bot.now
        bot.memory[FOODS] = foods
        bot.task = "backing off to eat"
        return true
    }

    /** The bot's tick out of its fight with [foe]: a bite whenever one goes down, back once healed, caught or out of food. */
    fun away(bot: MinigameBot, foe: Player): Boolean {
        val since = bot.memory[AWAY] as? Int ?: return false
        val p = bot.player
        val foods = bot.memory[FOODS] as? IntArray ?: Gear.FOOD
        val caught = bot.now - since > 3 && Pvp.gap(p.location, foe.location) <= 1 && Pvp.held(foe) == 0
        if (caught || stuck(bot) || bot.now - since > AWAY_TICKS || bot.hp >= bot.maxHp * HEALED || foods.none { p.inventory.containsItem(Item(it)) }) {
            bot.memory.remove(AWAY); bot.memory.remove(FOODS)
            bot.memory[REST] = bot.now + REST_TICKS
            Pvp.swing(bot, foe)
            return true
        }
        Pvp.eat(bot, foods)
        if (!p.walkingQueue.isMoving && exposed(p.location, foe)) refuge(bot, foe)?.let { bot.stepTo(it) }
        return true
    }

    /** Whether [foe] could hit someone on [at] within a tick or two from where it stands. */
    private fun exposed(at: Location, foe: Player): Boolean {
        val gap = Pvp.gap(at, foe.location)
        return if (Pvp.kit(foe) == Pvp.Style.MELEE) gap <= 1 || gap <= 4 && Pvp.held(foe) == 0 else gap <= 10 && sees(foe.location, at)
    }

    /** A tile out of [foe]'s reach the bot can get to before it is caught: off from a meleer held or a walk behind, behind a wall from a shot. */
    private fun refuge(bot: MinigameBot, foe: Player): Location? {
        val p = bot.player
        if (Pvp.kit(foe) == Pvp.Style.MELEE) {
            if (Pvp.held(foe) < 3 && Pvp.gap(p.location, foe.location) < 3) return null
            return ring(p, 5, 8).maxByOrNull { Pvp.gap(it, foe.location) }?.takeIf { Pvp.gap(it, foe.location) > Pvp.gap(p.location, foe.location) }
        }
        return cover(p, foe)
    }

    /** The nearest tile a few steps from [p] that [foe] has no line of sight to, of those [ok]. */
    fun cover(p: Player, foe: Player, ok: (Location) -> Boolean = { true }): Location? =
        ring(p, 2, 6).filter { ok(it) && !sees(foe.location, it) }.minByOrNull { Pvp.gap(it, p.location) }

    /**
     * Clear of the others when a caster among [foes] could catch them all in one barrage: a step or two, taken while the
     * bot's attack recharges, to a tile nobody else is beside. True if it stepped.
     */
    fun spread(bot: MinigameBot, foes: Collection<Player>): Boolean {
        val p = bot.player
        if (Pvp.wait(p) < 2 || stuck(bot) || Pvp.handsFull(p) || !p.properties.isMultiZone || !Pvp.knows(bot, Pvp.Trick.SPREAD)) return false
        if (bot.now < (bot.memory["pvp:spread"] as? Int ?: 0)) return false
        if (foes.none { Pvp.kit(it) == Pvp.Style.MAGIC && it.location.withinDistance(p.location, 10) }) return false
        val target = Pvp.target(bot)
        fun crowd(at: Location) = RegionManager.getLocalPlayers(at, 2).count { it !== p && it !== target && Pvp.gap(it.location, at) <= 1 }
        if (crowd(p.location) == 0) return false
        val melee = Pvp.kit(bot) == Pvp.Style.MELEE && target != null
        val to = ring(p, 1, 2).filter { (!melee || Pvp.gap(it, target!!.location) == 1) && crowd(it) == 0 }.randomOrNull() ?: return false
        if (!bot.stepTo(to)) return false
        bot.memory["pvp:spread"] = bot.now + 6
        bot.memory[STEPPED] = bot.now
        bot.task = "spacing out against barrage"
        return true
    }

    /** Whether nothing stands between two tiles for a shot. */
    fun sees(from: Location, to: Location): Boolean = from == to ||
        Pathfinder.PROJECTILE.find(from, 1, to, 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag).isSuccessful

    private fun free(l: Location) = RegionManager.getClippingFlag(l.z, l.x, l.y) == 0

    private fun beside(o: Player): Location? = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled().map { (x, y) -> o.location.transform(x, y, 0) }.firstOrNull { free(it) && sees(it, o.location) }

    /** Some free tiles from [near] to [far] off [p], a couple of dozen at most. */
    private fun ring(p: Player, near: Int, far: Int): List<Location> {
        val out = ArrayList<Location>()
        for (dx in -far..far) for (dy in -far..far) if (maxOf(Math.abs(dx), Math.abs(dy)) >= near) out.add(p.location.transform(dx, dy, 0))
        return out.shuffled(Random).asSequence().filter { free(it) }.take(24).toList()
    }
}

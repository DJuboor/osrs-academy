package platform.bots.minigames

import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import kotlin.random.Random

/**
 * What a good player does in a team fight besides hitting: steps out of a clump when a mage is about, aims a barrage at
 * one, leaves a fight it can't win, keeps its health up between fights. How often, and whether at all, is the bot's
 * [Competence]; the games' brains (Castle Wars, Soul Wars) say when.
 */
object Tactics {
    fun knows(bot: MinigameBot, from: Competence) = bot.profile.competence.ordinal >= from.ordinal

    /** How far a mage's spell reaches, and how near its neighbours a barrage hits. */
    private const val SPELL_REACH = 10
    private const val SPREAD_EVERY = 8

    private fun off(a: Location, b: Location) = if (a.z != b.z) 99 else maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))

    /**
     * Steps clear of teammates standing beside it while an enemy mage is in reach: a barrage hits everyone within a tile of
     * its target. True if the bot stepped. A novice never thinks of it and an average player does one time in three.
     */
    fun spread(bot: MinigameBot, mates: Collection<Player>, foes: Collection<Player>): Boolean {
        if (!knows(bot, Competence.AVERAGE) || bot.now < (bot.memory["spread:next"] as? Int ?: 0)) return false
        val p = bot.player
        val here = p.location
        if (p.walkingQueue.isMoving || p.locks.isMovementLocked || p.timers.getTimer("frozen") != null) return false
        val others = mates.filter { it !== p && it.isActive && off(it.location, here) <= 3 }
        if (others.none { off(it.location, here) <= 1 }) return false
        if (foes.none { off(it.location, here) <= SPELL_REACH && Pvp.kit(it) == Pvp.Style.MAGIC }) return false
        bot.memory["spread:next"] = bot.now + SPREAD_EVERY
        if (!knows(bot, Competence.SKILLED) && Random.nextInt(3) != 0) return false
        // a melee fighter keeps its target in reach; anyone else has the room to step anywhere
        val target = (p.properties.combatPulse.getVictim() as? Player)?.takeIf { p.properties.combatPulse.isAttacking && Pvp.kit(bot) == Pvp.Style.MELEE }?.location
        val to = (-2..2).flatMap { dx -> (-2..2).map { dy -> here.transform(dx, dy, 0) } }.filter { t ->
            t != here && others.none { off(it.location, t) <= 1 } && (target == null || off(target, t) == 1) && RegionManager.isTeleportPermitted(t)
        }.minByOrNull { off(it, here) * 4 + Random.nextInt(3) } ?: return false
        bot.task = "spreading out"
        bot.walkTo(to)
        return true
    }

    /** The one of [foes] whose neighbours a barrage would hit as well, for a mage who looks for it; null when none stand together. */
    fun clump(bot: MinigameBot, foes: Collection<Player>): Player? {
        if (!knows(bot, Competence.SKILLED) || Pvp.kit(bot) != Pvp.Style.MAGIC) return null
        return foes.map { f -> f to foes.count { off(it.location, f.location) <= 1 } }.filter { it.second >= 2 }.maxByOrNull { it.second }?.first
    }

    /** Whether the fight here is one to leave: hurt, and more of them than of us, by two at least. */
    fun outmatched(bot: MinigameBot, mates: Int, foes: Int) = knows(bot, Competence.SKILLED) && bot.hp < bot.maxHp * 0.5 && foes >= mates + 2

    /** Uses the first [bandage] it carries on itself when under [share] of its hitpoints. */
    fun heal(bot: MinigameBot, bandage: Int, share: Double): Boolean {
        if (bot.hp >= bot.maxHp * share) return false
        val slot = bot.player.inventory.getSlot(Item(bandage))
        return slot >= 0 && bot.interact(bot.player.inventory.get(slot), "Heal")
    }

    /** Bandages a hurt teammate beside it, the carrier of whatever the game is about first. */
    fun tend(bot: MinigameBot, bandage: Int, mates: Collection<Player>, first: Player? = null): Boolean {
        if (!bot.player.inventory.contains(bandage, 1)) return false
        val hurt = mates.filter { it !== bot.player && it.isActive && it.skills.lifepoints > 0 && off(it.location, bot.player.location) <= 1 && it.skills.lifepoints < it.skills.maximumLifepoints * 0.7 }
        val who = hurt.firstOrNull { it === first } ?: hurt.minByOrNull { it.skills.lifepoints } ?: return false
        if (!bot.useItemOn(bandage, who)) return false
        bot.task = "bandaging ${who.username}"
        return true
    }

    /** Eats what it carries under [share] of its hitpoints, whatever its habit: a runner who can't fight back eats early. */
    fun eat(bot: MinigameBot, share: Double, vararg foods: Int): Boolean {
        if (bot.hp >= bot.maxHp * share) return false
        val slot = foods.map { bot.player.inventory.getSlot(Item(it)) }.firstOrNull { it >= 0 } ?: return false
        return bot.interact(bot.player.inventory.get(slot), "eat")
    }

    /** Whether [bot] has been told to fight someone it can't get at: it stands still, out of its weapon's reach, for a few ticks. */
    fun stalled(bot: MinigameBot, target: Player): Boolean {
        val at = bot.player.location
        val key = Triple(at.x, at.y, at.z)
        if (bot.memory["stall:at"] != key) { bot.memory["stall:at"] = key; bot.memory["stall:since"] = bot.now; return false }
        val reach = if (Pvp.kit(bot) == Pvp.Style.MELEE) 1 else 7
        return off(at, target.location) > reach && bot.now - (bot.memory["stall:since"] as Int) >= 4
    }
}

package platform.bots.minigames

import core.api.hasTimerActive
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import kotlin.random.Random

/**
 * What a good player adds to a plain fight ([Pvp]) in an open field: whom to hit and where to stand. Every part of it
 * follows [Competence], so a beginner meets opponents who play as beginners do: a novice hits whoever is nearest and
 * stands still; an average player turns on its attacker and goes for the hurt; a skilled one follows a call, freezes and
 * catches a knot of enemies in one barrage, steps out of a frozen fighter's reach and eats sooner with two on it; an
 * elite one does the same with hardly a slip. It reads only what a player sees: health bars, overhead prayers, weapons, who swings at
 * whom, and who stands frozen.
 */
object Tactics {
    /** ticks between two steps of [footwork]: a fighter that steps every tick never swings */
    private const val STEP_EVERY = 6

    /** air, water, earth, fire, chaos, death and blood */
    private val RUNES = setOf(556, 555, 557, 554, 562, 560, 565)

    fun frozen(p: Player) = hasTimerActive(p, "frozen")

    private fun apart(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))
    private fun health(p: Player) = p.skills.lifepoints.toDouble() / p.skills.maximumLifepoints.coerceAtLeast(1)
    private fun ancient(bot: MinigameBot) = Pvp.kit(bot) == Pvp.Style.MAGIC && bot.player.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId

    /**
     * Whom to fight of [foes]: the hurt first, then the near, whoever is on the bot, its side's pile ([allies]) and the
     * [called] target. The skilled leave a target praying against their style, and one with another enemy at its elbow
     * who would join in; an ancient mage likes a knot, and a target that can be frozen.
     */
    fun choose(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList(), called: Player? = null): Player? {
        if (foes.isEmpty()) return null
        val c = bot.profile.competence
        if (c == Competence.NOVICE) return Pvp.choose(bot, foes)
        val here = bot.player.location
        val current = Pvp.target(bot)
        val on = Pvp.attackers(bot, foes)
        val style = Pvp.kit(bot)
        val skilled = c.ordinal >= Competence.SKILLED.ordinal
        val piled = if (skilled) allies.mapNotNull { Pvp.target(it) }.groupingBy { it }.eachCount() else emptyMap()
        val barrage = skilled && ancient(bot)
        return foes.maxByOrNull { o ->
            val hp = health(o)
            var worth = 2.5 * (1 - hp) - 0.15 * apart(o.location, here)
            if (hp < 0.25) worth += 1.0
            if (o === current) worth += 0.6
            if (o in on) worth += if (skilled) 0.5 else 1.5
            if (o === called) worth += 2.0
            if (skilled) {
                worth += 0.4 * (piled[o] ?: 0).coerceAtMost(3)
                if (Pvp.protecting(o) == style) worth -= if (c == Competence.ELITE) 1.5 else 0.8
                if (style != Pvp.Style.MELEE && frozen(o)) worth += 0.4
                val beside = foes.count { it !== o && apart(it.location, o.location) <= 1 }
                if (barrage) worth += 0.4 * beside.coerceAtMost(3) + (if (!frozen(o) && !hasTimerActive(o, "frozen:immunity")) 0.4 else 0.0)
                else if (style == Pvp.Style.MELEE && allies.isEmpty()) worth -= 0.3 * beside.coerceAtMost(3)
            }
            worth
        }
    }

    /**
     * Eats by the competence's threshold ([Pvp.sustain]), and the skilled by the fight as well: sooner with two or more
     * on them, and not at all while one more hit would finish [foe].
     */
    fun sustain(bot: MinigameBot, foe: Player?, attackers: Int, vararg foods: Int): Boolean {
        val c = bot.profile.competence
        if (c.ordinal < Competence.SKILLED.ordinal) return Pvp.sustain(bot, *foods)
        if (foe != null && attackers < 2 && health(foe) < 0.12 && bot.hp > bot.maxHp * 0.35) return false
        if (!bot.eatIfLow(*foods, at = c.eatAt + if (attackers > 1) 0.12 else 0.0)) return false
        return c != Competence.ELITE
    }

    /**
     * A step away from melee fighters who can't follow: out of reach of the frozen, for a ranger or mage to go on
     * shooting and for anyone hurt to eat; and a ranger or mage backs off between shots. [open] says where the game lets
     * it stand. True if it stepped.
     */
    fun footwork(bot: MinigameBot, foes: Collection<Player>, open: (Location) -> Boolean): Boolean {
        val c = bot.profile.competence
        if (c == Competence.NOVICE || (c == Competence.AVERAGE && Random.nextInt(3) != 0)) return false
        val p = bot.player
        if (frozen(p) || p.locks.isMovementLocked || bot.now < (bot.memory["stepAt"] as? Int ?: 0)) return false
        val here = p.location
        val melee = Pvp.attackers(bot, foes).filter { Pvp.styleOf(it) == Pvp.Style.MELEE && apart(it.location, here) <= 1 }
        if (melee.isEmpty()) return false
        val shoots = Pvp.kit(bot) != Pvp.Style.MELEE
        val stuck = melee.all { frozen(it) }
        val reloading = p.properties.combatPulse.getNextAttack() - bot.now >= 2
        if (!(stuck && (shoots || bot.hp < bot.maxHp * 0.4)) && !(shoots && reloading)) return false
        bot.memory["stepAt"] = bot.now + STEP_EVERY
        val far = if (stuck) 5 else 3
        val to = (1..14).map { here.transform(Random.nextInt(-far, far + 1), Random.nextInt(-far, far + 1), 0) }
            .filter { t -> melee.all { apart(it.location, t) >= 2 } && open(t) && RegionManager.isTeleportPermitted(t) }
            .maxByOrNull { t -> melee.minOf { apart(it.location, t) } - 0.5 * foes.count { it !in melee && apart(it.location, t) <= 1 } } ?: return false
        bot.task = "stepping out of reach"
        bot.walkTo(to)
        return true
    }

    /** Arrows and runes for the next fight, between fights: a regular who stays for many runs out of neither. */
    fun refill(bot: MinigameBot) {
        val p = bot.player
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 100) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
        for (rune in p.inventory.toArray().filterNotNull()) if (rune.id in RUNES && rune.amount < 1000) p.inventory.add(Item(rune.id, 1000))
    }

    /**
     * One decision of a fight in the open: eat, pray against whoever is on the bot, pick a target, mind its feet, fight.
     * False when there is nobody to fight.
     */
    fun fight(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList(), called: Player? = null,
              foods: IntArray = Gear.FOOD, open: (Location) -> Boolean): Boolean {
        val on = Pvp.attackers(bot, foes)
        if (sustain(bot, Pvp.target(bot), on.size, *foods)) return true
        val foe = choose(bot, foes, allies, called)
        // against the style most of them hit with, the nearest of those first
        val styles = on.groupingBy { Pvp.styleOf(it) }.eachCount()
        Pvp.pray(bot, on.maxByOrNull { styles.getValue(Pvp.styleOf(it)) } ?: foe?.takeIf { it.properties.combatPulse.getVictim() === bot.player })
        if (foe == null) { bot.memory.remove("pvp:target"); return false }
        if (footwork(bot, foes, open)) return true
        Pvp.engage(bot, foe)
        return true
    }
}

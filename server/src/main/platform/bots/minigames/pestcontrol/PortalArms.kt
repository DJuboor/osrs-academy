package platform.bots.minigames.pestcontrol

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import platform.bots.minigames.Arms
import platform.bots.minigames.Gear
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp

/**
 * The one weapon a Pest Control bot may carry beside its own, and which of the two it holds against what. Each portal has one
 * weak spot (purple ranged, blue magic, yellow stab and slash, red crush: the zeros in its defence, npc_configs) and is hard
 * to everything else. Nobody brings a weapon for all four: beside its own a bot has a mace, a blade, a bow, a staff, its special
 * weapon or nothing, at random, and is simply less use on the portals neither suits. Everything but a portal it fights with its own.
 */
object PortalArms {
    /** player attributes: the weapons it changes between, its own first; and the shield it was dressed with */
    private const val CARRIED = "bot:pc-weapons"
    private const val SHIELD = "bot:pc-shield"

    /** By the level it asks, best first: maces for crush, blades for stab and slash, and bows with their arrows. */
    private val MACES = listOf(60 to 1434, 40 to 1432, 30 to 1430, 20 to 1428, 5 to 1424, 1 to 1420)
    private val BLADES = listOf(70 to 4151, 60 to 4587, 40 to 1333, 30 to 1331, 20 to 1329, 5 to 1325, 1 to 1323)
    private val BOWS = listOf(Triple(50, Gear.MSB, 892), Triple(30, 853, 890), Triple(20, 849, 886), Triple(1, 841, 884))
    /** staff of fire, mystic fire staff */
    private const val STAFF = 1387
    private const val MYSTIC_STAFF = 1401
    /** how far a weapon for the portal's weak spot is preferred: the other must be this much better to be used instead */
    private const val WEAK_SPOT = 1.5
    /** how much better another weapon has to be than the one in hand to change to it */
    private const val STAY = 1.05

    /**
     * Gives [bot], dressed already, at most one weapon beside its own, drawn at random from the kinds its own is not. The special
     * weapon it was dressed with is one of the draws, and leaves the pack when another comes up.
     */
    fun pack(bot: MinigameBot) {
        val p = bot.player
        fun lv(s: Int) = p.skills.getStaticLevel(s)
        val own = p.getAttribute(Gear.MAIN, 0)
        p.removeAttribute(CARRIED)
        if (own == 0) return
        val special = p.getAttribute(Gear.SPEC, 0).takeIf { it != 0 && it != own }
        val mine = blows(own)
        val draws = ArrayList<Int?>()
        draws += null
        if (special != null) draws += special
        if (2 !in mine) draws += MACES.first { lv(Skills.ATTACK) >= it.first }.second
        if (0 !in mine && 1 !in mine) draws += BLADES.first { lv(Skills.ATTACK) >= it.first }.second
        val bow = BOWS.first { lv(Skills.RANGE) >= it.first }
        if (4 !in mine) draws += bow.second
        val staff = if (minOf(lv(Skills.ATTACK), lv(Skills.MAGIC)) >= 40) MYSTIC_STAFF else STAFF
        if (3 !in mine) draws += staff
        val extra = draws.random()
        if (extra != null && extra == special) return // carried and used as Gear packed it ([Pvp.specials])
        if (special != null) { p.inventory.remove(Item(special)); p.removeAttribute(Gear.SPEC) }
        if (extra == null) return
        p.inventory.add(Item(extra))
        if (extra == bow.second) p.equipment.replace(Item(bow.third, 200), EquipmentContainer.SLOT_ARROWS)
        if (extra == staff) Pvp.equipMage(p)
        p.setAttribute(CARRIED, listOf(own, extra))
        p.setAttribute(SHIELD, p.equipment.get(EquipmentContainer.SLOT_SHIELD)?.id ?: 0)
    }

    private fun carried(p: Player): List<Int> = p.getAttribute<List<Int>?>(CARRIED, null) ?: emptyList()

    /** The weapon for [target]: on a [portal] the better of the two the bot carries, against a pest its own. */
    fun take(bot: MinigameBot, target: NPC, portal: Boolean) {
        val p = bot.player
        val all = carried(p)
        if (all.size < 2) return
        val held = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id ?: 0
        val main = p.getAttribute(Gear.MAIN, 0)
        val best = if (portal) best(bot, target, main) else all[0]
        if (best != held) {
            if (Gear.twoHanded(best) && p.equipment.get(EquipmentContainer.SLOT_SHIELD) != null && p.inventory.freeSlots() < 2) return
            p.properties.spell = null
            if (!bot.rewear(best, EquipmentContainer.SLOT_WEAPON)) return
            p.properties.combatPulse.updateStyle()
        }
        p.setAttribute(Gear.MAIN, best)
        val shield = p.getAttribute(SHIELD, 0)
        if (shield != 0 && !Gear.twoHanded(best) && p.equipment.get(EquipmentContainer.SLOT_SHIELD) == null) bot.rewear(shield, EquipmentContainer.SLOT_SHIELD)
        // only a bow in hand specs itself: the bot has no other special weapon
        if (best == Gear.MSB || best == Gear.DARK_BOW) p.setAttribute(Gear.SPEC, best) else p.removeAttribute(Gear.SPEC)
    }

    /** The blows [weapon] can deal, as places of the bonuses: only those it has a stance for (a whip never crushes, however good the gloves). */
    private fun blows(weapon: Int): List<Int> {
        val name = Item(weapon).name.lowercase()
        val b = Arms.bonuses(weapon)
        return when { "staff" in name -> listOf(3); "bow" in name -> listOf(4); else -> (0..2).filter { b.getOrElse(it) { 0 } > 0 } }
    }

    /** Whether [weapon] hits [target] where it is weakest. */
    internal fun suits(weapon: Int, target: NPC): Boolean {
        val d = target.properties.bonuses
        val weakest = (5..9).minOf { d[it] }
        return blows(weapon).any { d[it + 5] == weakest }
    }

    /** The weapon the bot carries that is worth most against [target], the one in hand ([now]) unless another is clearly better. */
    internal fun best(bot: MinigameBot, target: NPC, now: Int): Int =
        carried(bot.player).maxByOrNull { worth(bot, it, target) * (if (it == now) STAY else 1.0) * (if (suits(it, target)) WEAK_SPOT else 1.0) } ?: now

    /** What [weapon] takes off [target] a tick, by the game's own rolls: the bot's levels and what else it wears against the defence. */
    internal fun worth(bot: MinigameBot, weapon: Int, target: NPC): Double {
        val p = bot.player
        val b = p.properties.bonuses.copyOf()
        val w = Arms.bonuses(weapon)
        val shield = p.equipment.get(EquipmentContainer.SLOT_SHIELD)?.id ?: 0
        val off = Arms.bonuses(p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id ?: 0)
        val hand = if (Gear.twoHanded(weapon)) Arms.bonuses(shield) else null
        val back = if (shield == 0 && !Gear.twoHanded(weapon)) Arms.bonuses(p.getAttribute(SHIELD, 0)) else null
        for (i in b.indices) b[i] += (w.getOrElse(i) { 0 }) - (off.getOrElse(i) { 0 }) - (hand?.getOrElse(i) { 0 } ?: 0) + (back?.getOrElse(i) { 0 } ?: 0)
        val d = target.properties.bonuses
        fun lv(s: Int) = p.skills.getLevel(s) + 8.0
        fun lands(level: Double, at: Int, guard: Int) = Arms.lands(level * (b[at] + 64), (target.skills.getLevel(guard) + 9.0) * (d[at + 5] + 64).coerceAtLeast(1))
        val speed = Item(weapon).definition.getConfiguration(ItemConfigParser.ATTACK_SPEED, 4)
        val blows = blows(weapon)
        return when (blows.firstOrNull()) {
            null -> 0.0
            3 -> (Pvp.spell(bot, null) ?: return 0.0).let { lands(lv(Skills.MAGIC), 3, Skills.MAGIC) * it.getMaximumImpact(p, target, BattleState(p, target)) / 5 }
            4 -> lands(lv(Skills.RANGE), 4, Skills.DEFENCE) * lv(Skills.RANGE) * (b[14] + 64) / 640 / (speed - 1)
            else -> blows.maxOf { lands(lv(Skills.ATTACK), it, Skills.DEFENCE) } * lv(Skills.STRENGTH) * (b[11] + 64) / 640 / speed
        }
    }
}

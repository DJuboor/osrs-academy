package content.minigame.dungeoneering

import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player

/**
 * The end screen's titles (the wiki's Dungeoneering/Titles, 2011-07-19 capture): "At the end of a Floor ... players will
 * receive Titles based on their gameplay. The titles do not alter the amount of Dungeoneering experience received ... a
 * player may earn up to a total of 6 titles", "firstly aligned from combat to non-combat, and then from green (positive)
 * to yellow (neutral) to red (negative)", "It's Too Easy! will appear first". The titles here are those whose rule the page
 * gives and a floor can count: Berserker, Battle-mage and Sharp Shooter (the most melee, magic and ranged damage, bosses'
 * not counted; "Dealing any ... damage in solo raiding automatically gains this title"), It's Too Easy! (all three), Kill
 * Stealer (the most killing blows, two or more players), Most Deaths (a tie gives it to no one), Nine Lives (died eight
 * times), Survivor (did not die), Leecher (never left the start room, two or more players) and Nothing Special (no other
 * title, two or more players). Each title's colour is ours where the page names none.
 */
object Titles {
    enum class Colour(val tag: String) { GREEN("<col=00ff00>"), YELLOW("<col=ffff00>"), RED("<col=ff0000>") }

    /** What [d]'s floor has counted of each member, by name. */
    class Tally {
        val damage = HashMap<CombatStyle, Int>()
        var kills = 0
        var leftStart = false
    }

    private val tallies = java.util.WeakHashMap<Dungeon, HashMap<String, Tally>>()
    private fun tally(d: Dungeon, p: Player) = tallies.getOrPut(d) { HashMap() }.getOrPut(p.name) { Tally() }

    /** A hit landing on [m], one of [d]'s monsters: the attacker's damage of its style (a boss's not counted). */
    fun hit(m: DungeonMonster, state: BattleState) {
        val d = m.dungeon ?: return
        val p = state.attacker as? Player ?: return
        val style = state.style ?: return
        if (m.boss) return
        val dealt = maxOf(0, state.estimatedHit) + maxOf(0, state.secondaryHit)
        if (dealt > 0) tally(d, p).damage.merge(style, dealt, Int::plus)
    }

    /** [m] died to [killer]: their killing blow. */
    fun killed(m: DungeonMonster, killer: core.game.node.entity.Entity?) {
        val d = m.dungeon ?: return
        (killer as? Player)?.takeIf { it in d.players }?.let { tally(d, it).kills++ }
    }

    /** [p] went through a door into [room]. */
    fun entered(d: Dungeon, p: Player, room: Int) { if (room != d.layout.start) tally(d, p).leftStart = true }

    /** Each member's titles, in the page's order, at most six. */
    fun of(d: Dungeon): Map<String, List<Pair<String, Colour>>> {
        val members = d.players.map { it.name }
        val t = members.associateWith { tallies[d]?.get(it) ?: Tally() }
        val solo = members.size == 1
        fun most(style: CombatStyle): String? {
            val best = t.maxByOrNull { it.value.damage[style] ?: 0 } ?: return null
            val n = best.value.damage[style] ?: 0
            return if (n > 0 && (solo || t.count { (it.value.damage[style] ?: 0) == n } == 1)) best.key else null
        }
        val berserker = most(CombatStyle.MELEE); val mage = most(CombatStyle.MAGIC); val shooter = most(CombatStyle.RANGE)
        val deaths = members.associateWith { d.deaths[it] ?: 0 }
        val mostDeaths = deaths.maxByOrNull { it.value }?.takeIf { e -> e.value > 0 && deaths.count { it.value == e.value } == 1 }?.key
        val killer = if (solo) null else t.maxByOrNull { it.value.kills }?.takeIf { e -> e.value.kills > 0 && t.count { it.value.kills == e.value.kills } == 1 }?.key
        return members.associateWith { name ->
            val out = ArrayList<Pair<String, Colour>>()
            val all3 = berserker == name && mage == name && shooter == name
            if (all3) out += "It's Too Easy!" to Colour.GREEN
            if (berserker == name) out += "Berserker" to Colour.GREEN
            if (mage == name) out += "Battle-mage" to Colour.GREEN
            if (shooter == name) out += "Sharp Shooter" to Colour.GREEN
            if (killer == name) out += "Kill Stealer" to Colour.YELLOW
            if (mostDeaths == name) out += "Most Deaths" to Colour.RED
            if ((deaths[name] ?: 0) >= 8) out += "Nine Lives" to Colour.YELLOW
            if ((deaths[name] ?: 0) == 0) out += "Survivor" to Colour.GREEN
            if (!solo && t.getValue(name).leftStart.not()) out += "Leecher" to Colour.RED
            if (out.isEmpty() && !solo) out += "Nothing Special" to Colour.YELLOW
            out.take(6)
        }
    }
}

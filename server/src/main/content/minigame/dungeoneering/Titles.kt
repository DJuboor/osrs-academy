package content.minigame.dungeoneering

import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player

/**
 * The end screen's titles (the wiki's Dungeoneering/Titles, 2011-07-19 capture): "At the end of a Floor ... players will
 * receive Titles based on their gameplay. The titles do not alter the amount of Dungeoneering experience received ... a
 * player may earn up to a total of 6 titles", "firstly aligned from combat to non-combat, and then from green (positive)
 * to yellow (neutral) to red (negative)", "It's Too Easy! will appear first". The titles here are those whose rule the page
 * gives and a floor can count: Berserker, Battle-mage and Sharpshooter (the most melee, magic and ranged damage, bosses'
 * not counted; "Dealing any ... damage in solo raiding automatically gains this title"), It's Too Easy! (all three), Kill
 * Stealer (the most killing blows, two or more players), Most Deaths (a tie gives it to no one), Nine Lives (died eight
 * times), Survivor (did not die), Leecher (never left the start room, two or more players) and Nothing Special (no other
 * title, two or more players). Their names, colours and the rule shown under the mouse are the screen's own (634's enums
 * 2857 to 2859, by [Title.id]).
 */
object Titles {
    /** A title by its number in the screen's enums, and its name there. */
    enum class Title(val id: Int, val label: String) {
        LEECHER(2, "Leecher"), BERSERKER(3, "Berserker"), SHARPSHOOTER(4, "Sharpshooter"), BATTLE_MAGE(5, "Battle-mage"),
        NINE_LIVES(8, "Nine Lives"), SURVIVOR(14, "Survivor"), MOST_DEATHS(15, "Most Deaths"), KILL_STEALER(19, "Kill Stealer"),
        NOTHING_SPECIAL(33, "Nothing Special"), TOO_EASY(50, "It's Too Easy!"),
    }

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
    fun of(d: Dungeon): Map<String, List<Title>> {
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
            val out = ArrayList<Title>()
            val all3 = berserker == name && mage == name && shooter == name
            if (all3) out += Title.TOO_EASY
            if (berserker == name) out += Title.BERSERKER
            if (mage == name) out += Title.BATTLE_MAGE
            if (shooter == name) out += Title.SHARPSHOOTER
            if (killer == name) out += Title.KILL_STEALER
            if (mostDeaths == name) out += Title.MOST_DEATHS
            if ((deaths[name] ?: 0) >= 8) out += Title.NINE_LIVES
            if ((deaths[name] ?: 0) == 0) out += Title.SURVIVOR
            if (!solo && t.getValue(name).leftStart.not()) out += Title.LEECHER
            if (out.isEmpty() && !solo) out += Title.NOTHING_SPECIAL
            out.take(6)
        }
    }
}

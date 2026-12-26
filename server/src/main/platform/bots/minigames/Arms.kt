package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import kotlin.random.Random

/** What a bot wears to fight in one style: its weapon, and by slot the shield, body and legs that go with it (0: nothing). */
class Arm(val style: Pvp.Style, var weapon: Int, val worn: MutableMap<Int, Int>)

/**
 * The second and third styles a bot carries beside its own ([Gear.swaps] packs them), and when it changes to one: the swing
 * that comes due goes out in the style that hurts the foe most as it stands there, by its armour, its overhead and
 * how far off it is. A foe that prays against the whip is shot, one held out of reach is shot, one in d'hide is cut.
 * The change is made late, so the foe sees it as late as the bot's [Competence] manages: an elite player a tick before the
 * swing with every piece at once, an average one two or three ticks before and a piece at a time.
 */
object Arms {
    /** player attribute: the bot's [Arm] by style, its own style's first; absent for a bot with one style */
    const val KEY = "bot:arms"
    /** the bot's memory: the styles and the equipment slots its game's rules close ([close]) */
    private const val CLOSED = "pvp:closed"
    private const val BARE = "pvp:bare"
    /** how much better another style has to be before a bot changes to it: this share of its hardest hit, a tick */
    private const val STAY = 0.005
    /** what a hit taken weighs against one dealt, choosing what to wear for a swing */
    private const val GUARD = 0.5
    private val SLOTS = intArrayOf(EquipmentContainer.SLOT_SHIELD, EquipmentContainer.SLOT_CHEST, EquipmentContainer.SLOT_LEGS)
    /** how many ticks before its swing a bot changes weapon, and how many pieces it changes in a tick, novice to elite */
    private val LEAD = arrayOf(3..4, 2..3, 1..2, 1..1)
    private val PIECES = intArrayOf(1, 2, 3, 6)

    fun of(p: Player): Map<Pvp.Style, Arm> = p.getAttribute<Map<Pvp.Style, Arm>?>(KEY, null) ?: emptyMap()

    /** What [p]'s arms are made of, for a game that clears a bot's pack: its weapons, pieces and runes. */
    fun items(p: Player): Set<Int> = if (of(p).isEmpty()) emptySet() else of(p).values.flatMap { it.worn.values + it.weapon }.toSet() + Gear.RUNES.toSet()

    /**
     * The game's rules close [styles], and the equipment [slots] nothing may go in, until [forget]: the bot never changes to
     * them, and leaves its own style for one still open.
     */
    fun close(bot: MinigameBot, styles: Set<Pvp.Style>, slots: Set<Int> = emptySet()) { bot.memory[CLOSED] = styles; bot.memory[BARE] = slots }

    @Suppress("UNCHECKED_CAST")
    private fun bare(bot: MinigameBot) = bot.memory[BARE] as? Set<Int> ?: emptySet()

    @Suppress("UNCHECKED_CAST")
    private fun open(bot: MinigameBot): List<Arm> {
        val p = bot.player
        val closed = bot.memory[CLOSED] as? Set<Pvp.Style> ?: emptySet()
        val bare = bare(bot)
        return of(p).values.filter { it.style !in closed && has(p, it.weapon) && !(EquipmentContainer.SLOT_SHIELD in bare && Gear.twoHanded(it.weapon)) && when (it.style) {
            Pvp.Style.RANGED -> (p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.amount ?: 0) > 0
            Pvp.Style.MAGIC -> Pvp.spell(bot, null) != null
            else -> true
        } }
    }

    private fun has(p: Player, id: Int) = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == id || p.inventory.containsItem(Item(id))

    /** Back to the bot's own style, its own pieces on, and the rules of the last game forgotten. */
    fun forget(bot: MinigameBot) {
        bot.memory.remove(CLOSED); bot.memory.remove(BARE); bot.memory.remove("pvp:swapAt")
        of(bot.player).values.firstOrNull()?.let { put(bot, it, 9) }
    }

    /** The style for the coming swing at [foe]: the best of the bot's by [worth], its present one if there is little in it. */
    fun best(bot: MinigameBot, foe: Player): Arm? {
        val arms = open(bot)
        if (arms.isEmpty()) return null
        val now = Pvp.kit(bot)
        // a slip is a change it doesn't think of
        if (Pvp.slips(bot)) arms.firstOrNull { it.style == now }?.let { return it }
        return arms.maxByOrNull { worth(bot, it, foe) + (if (it.style == now) STAY * Pvp.hardest(bot.player, now) else 0.0) }
    }

    /**
     * The bot's swing at [foe] nearly due: into the arm for it, and the click that swings it. Called every tick of a fight;
     * does nothing for a bot with one style.
     */
    fun turn(bot: MinigameBot, foe: Player) {
        val p = bot.player
        val arms = of(p)
        if (arms.size < 2 || Pvp.handsFull(p) || specced(p) || EquipmentContainer.SLOT_WEAPON in bare(bot)) return
        val level = bot.profile.competence.ordinal
        val wait = Pvp.wait(p)
        val lead = bot.memory.getOrPut("pvp:lead") { LEAD[level].random() } as Int
        val current = arms[Pvp.kit(bot)]
        if (wait > lead) { current?.let { put(bot, it, PIECES[level]) }; return }
        val swing = p.properties.combatPulse.getNextAttack()
        // one choice a swing; an elite player looks once more on the last tick
        if (bot.memory["pvp:swapAt"] == swing && !(level == Competence.ELITE.ordinal && wait <= 1)) { current?.let { put(bot, it, PIECES[level]) }; return }
        bot.memory["pvp:swapAt"] = swing
        bot.memory.remove("pvp:lead")
        val arm = best(bot, foe) ?: return
        if (arm !== current) bot.memory["pvp:swaps"] = (bot.memory["pvp:swaps"] as? Int ?: 0) + 1
        if (!put(bot, arm, PIECES[level]) || arm === current) return
        Pvp.swing(bot, foe)
    }

    /** Whether the special's weapon is out: the fight's weapon comes back before anything else is worn. */
    private fun specced(p: Player): Boolean {
        val spec = p.getAttribute(Gear.SPEC, 0)
        return spec != 0 && spec != p.getAttribute(Gear.MAIN, 0) && p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == spec
    }

    /** Wears [arm], weapon first, [pieces] at most this tick; false when its weapon would not go on. */
    private fun put(bot: MinigameBot, arm: Arm, pieces: Int): Boolean {
        val p = bot.player
        var left = pieces
        val held = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id ?: 0
        if (held != arm.weapon) {
            // gear wears down as it is fought in (a Barrows piece changes id): what comes off is what goes back on
            of(p).values.firstOrNull { it.weapon == p.getAttribute(Gear.MAIN, 0) && it !== arm }?.let { if (held != 0 && held != p.getAttribute(Gear.SPEC, 0)) it.weapon = held }
            if (Gear.twoHanded(arm.weapon) && p.equipment.get(EquipmentContainer.SLOT_SHIELD) != null && p.inventory.freeSlots() < 1) return false
            p.properties.spell = null
            if (!bot.rewear(arm.weapon, EquipmentContainer.SLOT_WEAPON)) return false
            p.properties.combatPulse.updateStyle()
            left--
        }
        p.setAttribute(Gear.MAIN, arm.weapon)
        for (slot in SLOTS) {
            if (left <= 0) break
            val want = arm.worn[slot] ?: continue
            if (slot in bare(bot)) continue
            val on = p.equipment.get(slot)?.id ?: 0
            if (want == 0 || want == on || slot == EquipmentContainer.SLOT_SHIELD && Gear.twoHanded(arm.weapon)) continue
            if (!p.inventory.containsItem(Item(want))) { if (of(p).values.none { it !== arm && it.worn[slot] == on }) arm.worn[slot] = on; continue }
            bot.rewear(want, slot)
            left--
        }
        return true
    }

    /**
     * What a swing of [arm] at [foe] is worth a tick, as a player judges it: its own levels and gear, the foe's armour (worn
     * for all to see) and about the Defence a player of its combat level has, its overhead, and the walk to reach it; less
     * what the foe's own style would take off it in what it would be wearing.
     */
    fun worth(bot: MinigameBot, arm: Arm, foe: Player): Double {
        val p = bot.player
        val b = p.properties.bonuses.copyOf()
        val change = SLOTS.map { it to (arm.worn[it] ?: 0) } + (EquipmentContainer.SLOT_WEAPON to arm.weapon)
        for ((slot, id) in change) {
            val on = p.equipment.get(slot)?.id ?: 0
            if (on == id) continue
            bonuses(on).forEachIndexed { i, v -> if (i < b.size) b[i] -= v }
            bonuses(id).forEachIndexed { i, v -> if (i < b.size) b[i] += v }
        }
        val level = (foe.properties.currentCombatLevel / 1.28).coerceIn(1.0, 99.0) + 9
        fun lv(s: Int) = p.skills.getLevel(s).toDouble()
        val (attack, at, most) = when (arm.style) {
            Pvp.Style.MELEE -> (0..2).maxByOrNull { b[it] }!!.let { Triple((lv(Skills.ATTACK) + 8) * (b[it] + 64), it, (lv(Skills.STRENGTH) + 8) * (b[11] + 64) / 640) }
            Pvp.Style.RANGED -> Triple((lv(Skills.RANGE) + 8) * (b[4] + 64), 4, (lv(Skills.RANGE) + 8) * (b[14] + 64) / 640)
            Pvp.Style.MAGIC -> {
                val spell = Pvp.spell(bot, foe) ?: return -99.0
                Triple((lv(Skills.MAGIC) + 8) * (b[3] + 64), 3, spell.getMaximumImpact(p, foe, BattleState(p, foe)).toDouble())
            }
        }
        val defence = level * (foe.properties.bonuses[at + 5] + 64).coerceAtLeast(1)
        val chance = lands(attack, defence)
        val speed = if (arm.style == Pvp.Style.MAGIC) 5 else Item(arm.weapon).definition.getConfiguration(ItemConfigParser.ATTACK_SPEED, 4) - (if (arm.style == Pvp.Style.RANGED) 1 else 0)
        var worth = chance * most / 2 / speed
        if (Pvp.protecting(foe) == arm.style) worth *= 0.6
        val gap = Pvp.gap(p.location, foe.location)
        if (arm.style == Pvp.Style.MELEE && gap > 1) worth *= if (Footwork.stuck(bot)) 0.0 else if (gap <= 2) 0.9 else 0.7
        // a freeze keeps a meleer off for the swings after it
        if (arm.style == Pvp.Style.MAGIC && Pvp.binds(bot, foe)) worth *= if (Pvp.kit(foe) == Pvp.Style.MELEE) 1.4 else 1.15
        // the foe's swing back: its style's best attack bonus on what it wears, against the armour this arm leaves on
        val f = foe.properties.bonuses
        val theirs = Pvp.styleOf(foe)
        val by = when (theirs) { Pvp.Style.MELEE -> (0..2).maxByOrNull { f[it] }!!; Pvp.Style.RANGED -> 4; Pvp.Style.MAGIC -> 3 }
        val guard = if (by == 3) lv(Skills.MAGIC) * 0.7 + lv(Skills.DEFENCE) * 0.3 else lv(Skills.DEFENCE)
        val taken = lands(level * (f[by] + 64), (guard + 9) * (b[by + 5] + 64).coerceAtLeast(1)) * Pvp.hardest(foe, theirs) / 2 / 5 * (if (Pvp.protecting(p) == theirs) 0.6 else 1.0)
        return worth - taken * GUARD
    }

    /** The chance an attack roll beats a defence roll. */
    internal fun lands(attack: Double, defence: Double) = if (attack > defence) 1 - (defence + 2) / (2 * (attack + 1)) else attack.coerceAtLeast(0.0) / (2 * (defence + 1))

    private val BONUSES = HashMap<Int, IntArray>()
    internal fun bonuses(id: Int): IntArray = if (id == 0) NONE else BONUSES.getOrPut(id) { Item(id).definition.getConfiguration<IntArray>(ItemConfigParser.BONUS, NONE) ?: NONE }
    private val NONE = IntArray(0)
}

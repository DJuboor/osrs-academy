package content.minigame.dungeoneering

import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueFile
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.SpellType
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.tools.END_DIALOGUE
import kotlin.random.Random

/**
 * The ring of kinship's classes (19 July 2010's Dungeoneering 1.5; the 2011 wiki's Ring of kinship/Classes): twelve,
 * three each for melee, ranged, magic and skilling, each bought tier by tier to 10 with tokens ([COSTS]). One is the
 * ring's at a time: Switch-to turns the ring into that class's (634's 18817-18828, ours [FIRST_RING] on), and a class
 * works only with its ring worn inside a dungeon. One reset (19 August 2010) refunds every token spent on them.
 *
 * The Customise interface is 634's (993, ours 1122, the cache tool's DG_634_IFACES), its components keeping 634's
 * numbers. Its scripts are not ported, so the world fills it: the tab's three rows (634's names and descriptions, each
 * class's ring, the tier bar slid to its tier), the selected tab, the upgrade and reset dialogs. The tier texts are 634's
 * (its enums 3089-3100), made here from each class's percentages.
 *
 * Ours where the sources are silent: the interface's Quick-switch on a row puts the class on the ring's Quick-switch
 * menu (or takes it off; with none put there the menu lists every class bought); the blaster's slow delays the target's
 * next attack by 2 ticks and its snare holds it 5 (one cast); a skill task's failure damage is the skill doors'.
 */
object KinshipClasses {
    const val IFACE = 1122
    /** The class rings, ours: 634's 18817-18828 at 20316 on, in [Kin]'s order (the cache tool's DG_634). */
    const val FIRST_RING = 20316
    /** A tier's price in tokens, the first to the tenth. */
    val COSTS = intArrayOf(135, 175, 335, 660, 1_360, 3_400, 6_800, 18_750, 58_600, 233_000)
    val PLAIN get() = Dg.obj(Dungeon.RING_OF_KINSHIP)

    private val ELEVENTHS = IntArray(10) { 11 + it }
    private val THIRDS = intArrayOf(20, 23, 27, 30, 33, 37, 40, 43, 47, 50)

    /** A class: 634's name and description (its structs 525 to 1019), each tier's percentage and its tier text. */
    enum class Kin(val title: String, val about: String, val pct: IntArray, val text: (Int, Int) -> String) {
        TANK("Tank", "Damage is reduced when wielding a shield.", IntArray(10) { 6 + it }, { p, _ -> "$p% Damage reduction when wielding a shield." }),
        TACTICIAN("Tactician", "Increases chance of hitting in accurate stance.", ELEVENTHS, { p, _ -> "+$p% Chance of hitting when in accurate stance." }),
        BERSERKER("Berserker", "Increases damage when in aggressive stance.", ELEVENTHS, { p, _ -> "+$p% Strength levels when calculating damage with aggressive stance." }),
        SNIPER("Sniper", "Increases chance of max-hit in long-range stance.", THIRDS, { p, _ -> "$p% Chance of achieving a max-hit in long-range stance." }),
        KEEN_EYE("Keen-eye", "Chance of reducing target's Defence when in accurate stance.", intArrayOf(40, 47, 53, 60, 67, 73, 80, 87, 93, 100),
            { p, _ -> "$p% Chance of removing 1 from your opponents' Defence in accurate stance." }),
        DESPERADO("Desperado", "Increases Ranged levels when in the rapid stance.", ELEVENTHS, { p, _ -> "+$p% Ranged levels when calculating damage in rapid stance." }),
        BLAZER("Blazer", "Elemental spell damage is increased.", IntArray(10) { 5 * (it + 1) }, { p, _ -> "$p% Chance of dealing 50% additional damage, over time, with elemental spells." }),
        BLASTER("Blaster", "Chance to slow down your opponents' attack speed and snare them.", IntArray(10) { 12 + 2 * it },
            { p, _ -> "$p% Chance to slow your opponents' attack speed down and snare them with elemental spells." }),
        BLITZER("Blitzer", "Increases chance of casting elemental spells faster.", IntArray(10) { 10 * (it + 1) }, { p, _ -> "$p% Chance of casting elemental spells faster." }),
        MEDIC("Medic", "Increases the amount you heal other players.", THIRDS, { p, _ -> "+$p% Health bonus when healing another player." }),
        GATHERER("Gatherer", "Chance of extra resources and skill task damage reduction.", THIRDS,
            { p, _ -> "$p% Chance of extra resources; $p% Damage reduction upon failing a skill task." }),
        ARTISAN("Artisan", "Chance of saving resources and increasing rune production.", THIRDS,
            { p, t -> "$p% Chance of saving resources; $p% Damage reduction upon failing a skill task; +$t Runecrafting level${if (t == 1) "" else "s"} when crafting multiple runes." });

        val ring get() = FIRST_RING + ordinal

        /** 634's tier line: "No current bonus." at 0, "N/A." past 10. */
        fun tierText(t: Int): String = when (t) { 0 -> "No current bonus."; in 1..10 -> "Tier $t: ${text(pct[t - 1], t)}"; else -> "N/A." }
    }

    private const val TIERS = "/save:dg:kin-tiers"
    private const val RESET_USED = "/save:dg:kin-reset"
    private const val QUICK = "/save:dg:kin-quick"
    private const val TAB = "dg:kin-tab"
    private const val UPGRADING = "dg:kin-upgrading"

    fun tier(p: Player, k: Kin): Int = tiers(p)[k.ordinal]
    private fun tiers(p: Player): IntArray = getAttribute(p, TIERS, "").split(',').map { it.toIntOrNull() ?: 0 }.let { l -> IntArray(12) { l.getOrElse(it) { 0 } } }
    private fun setTiers(p: Player, t: IntArray) = setAttribute(p, TIERS, t.joinToString(","))
    fun resetsLeft(p: Player): Int = if (getAttribute(p, RESET_USED, false)) 0 else 1
    private fun quick(p: Player): List<Kin> = getAttribute(p, QUICK, "").split(',').mapNotNull { it.toIntOrNull()?.let { i -> Kin.values().getOrNull(i) } }

    fun kinOf(id: Int): Kin? = Kin.values().getOrNull(id - FIRST_RING)
    fun isRing(id: Int): Boolean = id == PLAIN || kinOf(id) != null

    /** The class of the ring [p] wears or carries, if a class's. */
    fun current(p: Player): Kin? = (p.equipment.toArray() + p.inventory.toArray()).firstNotNullOfOrNull { it?.let { i -> kinOf(i.id) } }

    /** The class [p]'s worn ring gives and its tier: inside a dungeon only, and only a class bought. */
    fun active(p: Player): Pair<Kin, Int>? {
        if (Dungeon.of(p) == null) return null
        val k = kinOf(getItemFromEquipment(p, EquipmentSlot.RING)?.id ?: return null) ?: return null
        return tier(p, k).takeIf { it > 0 }?.let { k to it }
    }

    private fun pct(p: Player, k: Kin): Int = active(p)?.takeIf { it.first == k }?.let { k.pct[it.second - 1] } ?: 0

    /** Whether [p]'s class [k] comes off this time: its tier's percentage. */
    fun roll(p: Player, k: Kin, rnd: Random = Random): Boolean = pct(p, k).let { it > 0 && rnd.nextInt(100) < it }

    // ---- what the classes do: the combat, healing and skilling code calls these ----

    /** The level multiplier [e]'s class gives [skill] in its stance: the tactician's Attack (accurate), the berserker's Strength (aggressive), the desperado's Ranged (rapid). */
    @JvmStatic fun levelBoost(e: Entity?, skill: Int): Double {
        if (e !is Player) return 1.0
        val (k, t) = active(e) ?: return 1.0
        val style = e.properties.attackStyle.style
        val on = when (k) {
            Kin.TACTICIAN -> skill == Skills.ATTACK && style == WeaponInterface.STYLE_ACCURATE
            Kin.BERSERKER -> skill == Skills.STRENGTH && style == WeaponInterface.STYLE_AGGRESSIVE
            Kin.DESPERADO -> skill == Skills.RANGE && style == WeaponInterface.STYLE_RAPID
            else -> false
        }
        return if (on) 1 + k.pct[t - 1] / 100.0 else 1.0
    }

    /** A spell of the four elements' strikes, bolts, blasts and waves. */
    private fun elemental(state: BattleState): Boolean =
        state.style == CombatStyle.MAGIC && state.spell?.type in setOf(SpellType.STRIKE, SpellType.BOLT, SpellType.BLAST, SpellType.WAVE)

    /** A shield worn, not a defender nor a blast- or surgebox (2011: "This does not apply to defenders or blast/surgeboxes"). */
    fun shielded(p: Player): Boolean = getItemFromEquipment(p, EquipmentSlot.SHIELD)?.name?.lowercase()?.let { !it.contains("defender") && !it.endsWith("box") } == true

    /** A swing of [attacker]'s at [victim], before its hits are formatted: the tank's cut, the sniper, keen-eye, blazer and blaster. */
    @JvmStatic fun adjust(attacker: Entity, victim: Entity, state: BattleState, rnd: Random = Random) {
        if (victim is Player) active(victim)?.let { (k, t) ->
            if (k == Kin.TANK && shielded(victim)) {
                val keep = 100 - k.pct[t - 1]
                if (state.estimatedHit > 0) state.estimatedHit = (state.estimatedHit * keep + 50) / 100
                if (state.secondaryHit > 0) state.secondaryHit = (state.secondaryHit * keep + 50) / 100
            }
        }
        if (attacker !is Player) return
        val (k, t) = active(attacker) ?: return
        val hit = state.estimatedHit
        if (rnd.nextInt(100) >= k.pct[t - 1]) return
        val style = attacker.properties.attackStyle.style
        when (k) {
            Kin.SNIPER -> if (state.style == CombatStyle.RANGE && style == WeaponInterface.STYLE_LONG_RANGE && hit > 0)
                state.estimatedHit = maxOf(hit, state.maximumHit).coerceAtMost(victim.skills.lifepoints)
            Kin.KEEN_EYE -> if (state.style == CombatStyle.RANGE && style == WeaponInterface.STYLE_RANGE_ACCURATE && hit > 0)
                victim.skills.updateLevel(Skills.DEFENCE, -1, 0)
            Kin.BLAZER -> if (elemental(state) && hit >= 10) burn(attacker, victim, hit / 10)
            Kin.BLASTER -> if (elemental(state) && hit >= 0) {
                if ((victim as? DungeonMonster)?.fight !is Dreadnaut) { victim.walkingQueue.reset(); victim.locks.lockMovement(5) } // he can't be snared (Tip.It)
                victim.properties.combatPulse.delayNextAttack(2)
            }
            else -> {}
        }
    }

    /** The blazer's burn: [damage] (a tenth of the hit) each of the next five ticks, a burn already going going on beside it. */
    private fun burn(attacker: Entity, victim: Entity, damage: Int) {
        GameWorld.Pulser.submit(object : Pulse(1) {
            var left = 5
            override fun pulse(): Boolean {
                if (victim.isActive.not() || victim.skills.lifepoints < 1) return true
                victim.impactHandler.manualHit(attacker, damage, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
                return --left == 0
            }
        })
    }

    /** Whether [e]'s next cast is a tick sooner: the blitzer, casting an elemental spell. */
    @JvmStatic fun castsFaster(e: Entity, rnd: Random = Random): Boolean {
        if (e !is Player) return false
        val spell = e.properties.spell ?: e.properties.autocastSpell ?: return false
        return spell.type in setOf(SpellType.STRIKE, SpellType.BOLT, SpellType.BLAST, SpellType.WAVE) && roll(e, Kin.BLITZER, rnd)
    }

    /** What [amount] healed on another player by [healer] comes to: the medic's bonus. */
    @JvmStatic fun medic(healer: Player, amount: Int): Int = amount + amount * pct(healer, Kin.MEDIC) / 100

    /** A failed skill task's [damage] to [p]: the gatherer's or artisan's cut, rounded. */
    fun failDamage(p: Player, damage: Int): Int = (damage * (100 - maxOf(pct(p, Kin.GATHERER), pct(p, Kin.ARTISAN))) + 50) / 100

    /** The artisan's Runecrafting levels for runes made, one a tier. */
    fun runecrafting(p: Player): Int = active(p)?.takeIf { it.first == Kin.ARTISAN }?.second ?: 0

    // ---- buying, switching and the reset ----

    /** [p] buys [k]'s next tier: null, or why not. */
    fun upgrade(p: Player, k: Kin): String? {
        val t = tier(p, k)
        if (t >= 10) return "Your ${k.title.lowercase()} class is fully upgraded."
        if (!Dungeoneering.spendTokens(p, COSTS[t])) return "You need ${"%,d".format(COSTS[t])} Dungeoneering tokens to upgrade that."
        setTiers(p, tiers(p).also { it[k.ordinal] = t + 1 })
        return null
    }

    /** [p]'s ring, worn or carried, becomes [k]'s ([k] null: the plain ring): null, or why not. */
    fun switchTo(p: Player, k: Kin?): String? {
        if (k != null && tier(p, k) == 0) return "You need to upgrade the ${k.title.lowercase()} class before you can switch to it."
        val to = k?.ring ?: PLAIN
        for (c in listOf(p.equipment, p.inventory)) {
            val slot = c.toArray().indexOfFirst { it != null && isRing(it.id) }
            if (slot < 0) continue
            if (c.get(slot).id != to) c.replace(Item(to), slot)
            return null
        }
        return "You need your ring of kinship with you to change its class."
    }

    /** [p]'s one reset: every class back to nothing and every token spent on them back; null, or why not. */
    fun reset(p: Player): String? {
        if (resetsLeft(p) == 0) return "Sorry, you have no remaining resets."
        val refund = tiers(p).sumOf { t -> COSTS.take(t).sum() }
        setTiers(p, IntArray(12)); setAttribute(p, RESET_USED, true); removeAttribute(p, QUICK)
        switchTo(p, null)
        Dungeoneering.addTokens(p, refund)
        return null
    }

    /** The ring's Quick-switch: the classes put on it, else every class bought, to switch to in a menu. */
    fun quickSwitch(p: Player) {
        val bought = Kin.values().filter { tier(p, it) > 0 }
        val list = quick(p).filter { it in bought }.ifEmpty { bought }.filter { it != current(p) }
        if (list.isEmpty()) { sendMessage(p, "You have no other class to switch to: customise the ring to buy one."); return }
        pick(p, "Switch to", list.map { it.title }) { i -> say(p, switchTo(p, list[i]) ?: "Your ring of kinship is now a ${list[i].title.lowercase()} ring.") }
    }

    /** A menu of [labels] four to a page with "More...", or five when they fit; one alone is picked unasked (a menu holds two to five). */
    internal fun pick(p: Player, title: String, labels: List<String>, from: Int = 0, then: (Int) -> Unit) {
        if (labels.size == 1) { then(0); return }
        val page = if (labels.size - from <= 5) labels.drop(from) else labels.subList(from, from + 4) + "More..."
        openDialogue(p, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> options(*page.toTypedArray(), title = title).also { stage++ }
                    1 -> {
                        end(); stage = END_DIALOGUE
                        val i = from + buttonID - 1
                        if (page[buttonID - 1] == "More...") pick(p, title, labels, from + 4, then) else then(i)
                    }
                }
            }
        })
    }

    private fun say(p: Player, msg: String) = sendMessage(p, msg)

    // ---- the Customise interface: 634's 993, its component numbers ----

    private class Row(val name: Int, val desc: Int, val ring: Int, val fill: Int, val switchBox: Int, val switchText: Int, val upgrade: Int)
    private val ROWS = listOf(Row(132, 133, 134, 160, 137, 138, 139), Row(39, 40, 41, 67, 44, 45, 46), Row(81, 82, 83, 109, 86, 87, 88))
    private val TAB_SELECT = intArrayOf(257, 242, 227, 212)
    private val TAB_LIT = intArrayOf(254, 239, 224, 209)
    private val TAB_LINE = intArrayOf(194, 195, 196, 197)
    private const val CLASS = 188; private const val CLOSE = 174; private const val RESET = 190
    private const val RESET_DIALOG = 191; private const val RESET_TEXT = 18; private const val RESET_LEFT = 20
    private const val RESET_CONFIRM = 22; private const val RESET_GREY = 23; private const val RESET_CANCEL = 303
    private const val UPGRADE_DIALOG = 261; private const val UPGRADE_TEXT = 276; private const val UPGRADE_COST = 277
    private const val TOKENS = 298; private const val CONFIRM = 279; private const val CANCEL = 278
    /** A tier bar's fill: 250 wide, a tier each 25. */
    private const val BAR = 250

    fun open(p: Player) {
        setAttribute(p, TAB, (current(p)?.ordinal ?: 0) / 3)
        p.interfaceManager.open(Component(IFACE))
        setComponentVisibility(p, IFACE, UPGRADE_DIALOG, true)
        setComponentVisibility(p, IFACE, RESET_DIALOG, true)
        draw(p)
    }

    fun draw(p: Player) {
        val tab = getAttribute(p, TAB, 0)
        for (i in 0..3) { setComponentVisibility(p, IFACE, TAB_LIT[i], i != tab); setComponentVisibility(p, IFACE, TAB_LINE[i], i != tab) }
        val current = current(p)
        setInterfaceText(p, "Class : ${current?.title ?: "None"}", IFACE, CLASS)
        for ((r, row) in ROWS.withIndex()) {
            val k = Kin.values()[tab * 3 + r]; val t = tier(p, k)
            setInterfaceText(p, k.title, IFACE, row.name)
            setInterfaceText(p, k.about, IFACE, row.desc)
            sendItemOnInterface(p, IFACE, row.ring, k.ring)
            PacketRepository.send(RepositionChild::class.java, ChildPositionContext(p, IFACE, row.fill, -BAR * (10 - t) / 10, 0))
            setComponentVisibility(p, IFACE, row.switchBox, false) // 634 showed it on mouse-over, by script
            setInterfaceText(p, if (k == current) "In use" else "Switch-to", IFACE, row.switchText)
            setComponentVisibility(p, IFACE, row.upgrade, t >= 10)
        }
    }

    private fun rowKin(p: Player, component: Int): Kin? =
        ROWS.indexOfFirst { component == it.switchBox || component == it.upgrade }.takeIf { it >= 0 }?.let { Kin.values()[getAttribute(p, TAB, 0) * 3 + it] }

    /** A click on [component] with [opcode] (155 the first option, 196 the second). */
    fun click(p: Player, component: Int, opcode: Int) {
        val k = rowKin(p, component)
        when {
            component == CLOSE -> closeInterface(p)
            component in TAB_SELECT -> { setAttribute(p, TAB, TAB_SELECT.indexOf(component)); draw(p) }
            k != null && ROWS.any { it.switchBox == component } -> if (opcode == 155) {
                switchTo(p, k)?.let { say(p, it) }; draw(p)
            } else {
                val q = quick(p)
                val now = if (k in q) q - k else q + k
                setAttribute(p, QUICK, now.joinToString(",") { "${it.ordinal}" })
                say(p, if (k in now) "Quick-switch will offer the ${k.title.lowercase()} class." else "Quick-switch will no longer offer the ${k.title.lowercase()} class.")
            }
            k != null -> {
                setAttribute(p, UPGRADING, k.ordinal)
                val t = tier(p, k)
                setInterfaceText(p, "Current: ${k.tierText(t)}<br>Next: ${k.tierText(t + 1)}", IFACE, UPGRADE_TEXT)
                setInterfaceText(p, "Upgrade cost: ${"%,d".format(COSTS[t])}", IFACE, UPGRADE_COST)
                setInterfaceText(p, "%,d".format(Dungeoneering.tokens(p)), IFACE, TOKENS)
                setComponentVisibility(p, IFACE, UPGRADE_DIALOG, false)
            }
            component == CONFIRM -> {
                setComponentVisibility(p, IFACE, UPGRADE_DIALOG, true)
                Kin.values().getOrNull(getAttribute(p, UPGRADING, -1))?.let { upgrade(p, it) }?.let { say(p, it) }
                draw(p)
            }
            component == CANCEL -> setComponentVisibility(p, IFACE, UPGRADE_DIALOG, true)
            component == RESET -> {
                val left = resetsLeft(p)
                setInterfaceText(p, if (left > 0) "Reset every class, and have back every token spent on them?" else "Sorry, you have no remaining resets.", IFACE, RESET_TEXT)
                setInterfaceText(p, "$left", IFACE, RESET_LEFT)
                setComponentVisibility(p, IFACE, RESET_CONFIRM, left == 0)
                setComponentVisibility(p, IFACE, RESET_GREY, left > 0)
                setComponentVisibility(p, IFACE, RESET_DIALOG, false)
            }
            component == RESET_CONFIRM -> {
                setComponentVisibility(p, IFACE, RESET_DIALOG, true)
                say(p, reset(p) ?: "Your ring of kinship's classes are reset, and their tokens returned.")
                draw(p)
            }
            component == RESET_CANCEL -> setComponentVisibility(p, IFACE, RESET_DIALOG, true)
        }
    }
}

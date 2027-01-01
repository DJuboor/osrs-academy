package content.minigame.dungeoneering

import content.minigame.dungeoneering.RewardItems as R
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.combat.spell.SpellType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The Rewards trader's goods that hold or stand in for runes (the 2011 wiki):
 *  - the nature and law staves hold up to [STAFF_MAX] of their rune (use the runes on the staff; Inspect, Empty) and,
 *    wielded, give them to spells before the pack does, one cast in ten using none (content.skill.slayer.RunePouchSpells
 *    counts and takes them);
 *  - the tome of frost, in the shield slot, is endless water runes (content.skill.magic.SpellUtils.usingStaff);
 *  - the magical blastbox holds bolt charges (2 air and 1 chaos rune each) or blast charges (3 air, 1 death) and the
 *    celestial surgebox wave charges (5 air, 1 blood): Charge fills the box from the pack in the chosen mode, emptying
 *    the other mode's first, Check/Empty tells and empties it, and a box in the shield slot gives a matching spell
 *    one charge's runes. 530 has no surge spells, so the surgebox is wave only. Every fifth landed bolt or blast with
 *    the blastbox worn (wave with the surgebox) adds a quarter of its hit as a second hit ([critical]).
 * What they hold is the player's (saved attributes), as a rune pouch's: one of each box or staff is all anyone needs.
 */
object RewardRunes {
    const val STAFF_MAX = 1000
    private val STAFF_RUNES = mapOf(R.NATURE_STAFF to Items.NATURE_RUNE_561, R.LAW_STAFF to Items.LAW_RUNE_563)
    private fun staffKey(staff: Int) = "/save:dg:staff:$staff"

    fun staffHolds(p: Player, staff: Int): Int = p.getAttribute(staffKey(staff), 0)

    /** [rune]s the wielded nature or law staff holds for a spell. */
    @JvmStatic fun stored(p: Player, rune: Int): Int {
        val staff = p.equipment[EquipmentSlot.WEAPON.ordinal]?.id ?: return 0
        if (staff == content.boss.early.EarlyBosses.STAFF) return content.boss.early.GiantItems.stored(p, rune)
        return if (STAFF_RUNES[staff] == rune) staffHolds(p, staff) else 0
    }

    /** Of [n] [rune]s a spell uses, those the wielded staff gives; a cast in ten ([save] under 0.1) takes none from it.
     *  [save] is drawn only when the staff holds [rune]: every cast's runes pass here, and a draw for one without the staff
     *  moved the rolls of every caster's fight (a duel's own, platform.rl.Rolls). */
    @JvmStatic @JvmOverloads fun take(p: Player, rune: Int, n: Int, save: Double? = null): Int {
        val have = stored(p, rune)
        if (have <= 0) return 0
        if (p.equipment[EquipmentSlot.WEAPON.ordinal].id == content.boss.early.EarlyBosses.STAFF) return content.boss.early.GiantItems.take(p, n)
        val given = minOf(n, have)
        if ((save ?: RandomFunction.RANDOM.nextDouble()) >= 0.1) setAttribute(p, staffKey(p.equipment[EquipmentSlot.WEAPON.ordinal].id), have - given)
        return given
    }

    fun chargeStaff(p: Player, staff: Int) {
        val rune = STAFF_RUNES[staff] ?: return
        val n = minOf(amountInInventory(p, rune), STAFF_MAX - staffHolds(p, staff))
        if (n <= 0) { sendMessage(p, if (staffHolds(p, staff) >= STAFF_MAX) "Your staff can hold no more runes." else "You have no ${getItemName(rune).lowercase()}s."); return }
        if (!removeItem(p, Item(rune, n))) return
        setAttribute(p, staffKey(staff), staffHolds(p, staff) + n)
        sendMessage(p, "You charge your staff with $n ${getItemName(rune).lowercase()}s. It holds ${staffHolds(p, staff)}.")
    }

    fun emptyStaff(p: Player, staff: Int) {
        val n = staffHolds(p, staff)
        if (n <= 0) { sendMessage(p, "Your staff holds no runes."); return }
        if (!addItem(p, STAFF_RUNES[staff]!!, n)) { sendMessage(p, "You have no room for the runes."); return }
        setAttribute(p, staffKey(staff), 0)
    }

    /** The tome of frost in the shield slot: a spell's water runes are free. */
    @JvmStatic fun tome(p: Player) = p.equipment[EquipmentSlot.SHIELD.ordinal]?.id == R.TOME_OF_FROST

    /** A box's mode: the spells it serves and one charge's runes. */
    enum class Mode(val box: Int, val type: SpellType, val runes: List<Item>) {
        BOLT(R.MAGICAL_BLASTBOX, SpellType.BOLT, listOf(Item(Items.AIR_RUNE_556, 2), Item(Items.CHAOS_RUNE_562, 1))),
        BLAST(R.MAGICAL_BLASTBOX, SpellType.BLAST, listOf(Item(Items.AIR_RUNE_556, 3), Item(Items.DEATH_RUNE_560, 1))),
        WAVE(R.CELESTIAL_SURGEBOX, SpellType.WAVE, listOf(Item(Items.AIR_RUNE_556, 5), Item(Items.BLOOD_RUNE_565, 1)));
    }

    private fun modeKey(box: Int) = "/save:dg:box:$box:mode"
    private fun chargeKey(box: Int) = "/save:dg:box:$box:charges"
    fun mode(p: Player, box: Int): Mode? = Mode.values().getOrNull(p.getAttribute(modeKey(box), -1))
    fun charges(p: Player, box: Int): Int = p.getAttribute(chargeKey(box), 0)
    private const val SUPPLIED = "dg:box-supplied"

    /** Fills [mode]'s box with as many charges as the pack's runes make, first emptying another mode's charges into the pack. */
    fun charge(p: Player, mode: Mode) {
        val box = mode.box
        if (mode(p, box) != mode && charges(p, box) > 0 && !empty(p, box)) return
        val n = mode.runes.minOf { amountInInventory(p, it.id) / it.amount }.coerceAtMost(Int.MAX_VALUE - if (mode(p, box) == mode) charges(p, box) else 0)
        if (n <= 0) { sendMessage(p, "You need ${mode.runes.joinToString(" and ") { "${it.amount} ${getItemName(it.id).lowercase()}" }} for each charge."); return }
        for (r in mode.runes) if (!removeItem(p, Item(r.id, r.amount * n))) return
        setAttribute(p, modeKey(box), mode.ordinal)
        setAttribute(p, chargeKey(box), charges(p, box) + n)
        sendMessage(p, "You charge the box with $n ${mode.name.lowercase()} charges. It holds ${charges(p, box)}.")
    }

    /** The box's charges back to the pack as runes, as many as its stacks can hold; false if any had no room. */
    fun empty(p: Player, box: Int): Boolean {
        val m = mode(p, box); val n = charges(p, box)
        if (m == null || n <= 0) return true
        if (freeSlots(p) < m.runes.count { amountInInventory(p, it.id) == 0 }) { sendMessage(p, "You have no room for the runes."); return false }
        val fit = minOf(n, m.runes.minOf { (Int.MAX_VALUE - amountInInventory(p, it.id)) / it.amount })
        for (r in m.runes) if (fit > 0) addItem(p, r.id, r.amount * fit)
        setAttribute(p, chargeKey(box), n - fit)
        if (fit < n) sendMessage(p, "You have no room for the rest of the runes.")
        return fit == n
    }

    /**
     * [spell]'s runes as [p]'s pack must give them: a worn box in the spell's mode with a charge gives one charge's runes
     * (MagicSpell.meetsRequirements); [used] then takes the charge.
     */
    @JvmStatic fun runes(p: Player, spell: MagicSpell, runes: Array<Item>): Array<Item> {
        p.removeAttribute(SUPPLIED)
        val type = (spell as? CombatSpell)?.type ?: return runes
        val box = p.equipment[EquipmentSlot.SHIELD.ordinal]?.id ?: return runes
        val m = mode(p, box) ?: return runes
        if (m.box != box || m.type != type || charges(p, box) <= 0) return runes
        p.setAttribute(SUPPLIED, box)
        return runes.mapNotNull { r ->
            val give = m.runes.firstOrNull { it.id == r.id }?.amount ?: 0
            if (r.amount > give) Item(r.id, r.amount - give) else null
        }.toTypedArray()
    }

    @JvmStatic fun used(p: Player) {
        val box = p.getAttribute(SUPPLIED, -1)
        p.removeAttribute(SUPPLIED)
        if (box > 0) setAttribute(p, chargeKey(box), (charges(p, box) - 1).coerceAtLeast(0))
    }

    private const val CASTS = "dg:box-casts"

    /** The extra hit for [hit] ([hit] < 0: a splash): a quarter of every fifth landed spell the worn box serves. */
    @JvmStatic fun critical(e: Entity?, spell: MagicSpell?, hit: Int): Int {
        if (e !is Player || hit < 0) return 0
        val type = (spell as? CombatSpell)?.type ?: return 0
        val box = e.equipment[EquipmentSlot.SHIELD.ordinal]?.id ?: return 0
        if (Mode.values().none { it.box == box && it.type == type }) return 0
        val n = e.getAttribute(CASTS, 0) + 1
        e.setAttribute(CASTS, n)
        return if (n % 5 == 0) hit / 4 else 0
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            for ((staff, rune) in STAFF_RUNES) onUseWith(IntType.ITEM, rune, staff) { player, _, _ -> chargeStaff(player, staff); true }
            on(STAFF_RUNES.keys.toIntArray(), IntType.ITEM, "inspect") { player, node ->
                sendMessage(player, "Your staff holds ${staffHolds(player, node.id)} ${getItemName(STAFF_RUNES[node.id]!!).lowercase()}s."); true
            }
            on(STAFF_RUNES.keys.toIntArray(), IntType.ITEM, "empty") { player, node -> emptyStaff(player, node.id); true }
            on(R.MAGICAL_BLASTBOX, IntType.ITEM, "charge") { player, _ ->
                sendDialogueOptions(player, "Charge the box for which spells?", "Bolt spells (2 air and 1 chaos rune a charge)", "Blast spells (3 air and 1 death rune a charge)")
                addDialogueAction(player) { p, button -> when (button) { 2 -> charge(p, Mode.BOLT); 3 -> charge(p, Mode.BLAST) } }
                true
            }
            on(R.CELESTIAL_SURGEBOX, IntType.ITEM, "charge") { player, _ -> charge(player, Mode.WAVE); true }
            on(intArrayOf(R.MAGICAL_BLASTBOX, R.CELESTIAL_SURGEBOX), IntType.ITEM, "check/empty") { player, node ->
                val m = mode(player, node.id); val n = charges(player, node.id)
                if (m == null || n <= 0) { sendMessage(player, "The box is empty."); return@on true }
                sendDialogueOptions(player, "The box holds $n ${m.name.lowercase()} charges.", "Empty it.", "Keep them.")
                addDialogueAction(player) { p, button -> if (button == 2) empty(p, node.id) }
                true
            }
        }
    }
}

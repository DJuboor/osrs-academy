package content.minigame.stealingcreation

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import kotlin.math.ceil
import kotlin.math.min

/**
 * The charge of the reward items (the December 2008 rule, as the 2009 articles have it): a sacred clay tool doubles the
 * XP of its skill while it is carried or on the toolbelt (a volatile clay tool gives 120% on top, [VOLATILE_RATE]), and a
 * sacred clay armour piece the combat XP of its style while worn, until the bonus XP it holds is spent. Spent armour keeps
 * its stats; a spent tool turns back into its base at no charge (in 2009 it crumbled to dust; the academy keeps it so it can be
 * recharged), and the Rewards mystic recharges either for 20 points. The charge is a fraction of [FULL], so a proto-tool
 * reshaped between forms keeps its percentage: a tool's charge belongs to its base (the proto-tool or the volatile tool),
 * an armour piece's to itself.
 */
object StealingCreationRewards {
    const val FULL = 10_000
    const val RECHARGE_POINTS = 20

    /** The tool forms, indices into SACRED_TOOL_FORMS and VOLATILE_TOOL_FORMS. */
    const val PICKAXE = 0
    const val HATCHET = 1
    const val HARPOON = 2
    const val NET = 3
    /** The volatile forms' bonus: 120% of the XP, where the sacred clay forms' is 100% (the Volatile Tool article). */
    const val VOLATILE_RATE = 1.2
    /** The clay harpoon's and butterfly net's own animations (the arena's class-5 tools', as SkillingTool's clay pickaxe and hatchet). */
    const val HARPOON_ANIMATION = 10617
    const val NET_ANIMATION = 10622

    /** A tool form (an index into SACRED_TOOL_FORMS and VOLATILE_TOOL_FORMS): the skills it doubles. */
    private val TOOL_SKILLS = arrayOf(
        intArrayOf(Skills.MINING), intArrayOf(Skills.WOODCUTTING), intArrayOf(Skills.FISHING), intArrayOf(Skills.HUNTER),
        intArrayOf(Skills.FLETCHING), intArrayOf(Skills.SMITHING, Skills.CONSTRUCTION), intArrayOf(Skills.CRAFTING),
    )
    /**
     * The bonus XP a full tool gives in each form: half the totals the 2009 articles report (pickaxe about 15k, hatchet
     * about 40k, harpoon 100 sharks at 220, butterfly net unstated so as the pickaxe, knife about 77k, hammer 64,125
     * smithing, needle about 44k).
     */
    val TOOL_CHARGE = intArrayOf(7_500, 20_000, 11_000, 7_500, 38_500, 32_000, 22_000)
    /** The bonus XP a full armour piece gives: half the 33,300 combat XP of the platebody and bow articles. */
    const val ARMOUR_CHARGE = 16_650

    private val MELEE = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS)
    private val MAGIC = intArrayOf(Skills.MAGIC, Skills.DEFENCE, Skills.HITPOINTS)
    private val RANGE = intArrayOf(Skills.RANGE, Skills.DEFENCE, Skills.HITPOINTS)
    /** armour piece -> the skills it doubles */
    val ARMOUR = mapOf(
        Items.SACRED_CLAY_PLATEBODY_14094 to MELEE, Items.SACRED_CLAY_PLATELEGS_14095 to MELEE, Items.SACRED_CLAY_HELM_14096 to MELEE, Items.SACRED_CLAY_SCIMITAR_14097 to MELEE,
        Items.SACRED_CLAY_ROBE_TOP_14114 to MAGIC, Items.SACRED_CLAY_ROBE_BOTTOM_14115 to MAGIC, Items.SACRED_CLAY_HAT_14116 to MAGIC, Items.SACRED_CLAY_STAFF_14117 to MAGIC,
        Items.SACRED_CLAY_BODY_14118 to RANGE, Items.SACRED_CLAY_CHAPS_14119 to RANGE, Items.SACRED_CLAY_COIF_14120 to RANGE, Items.SACRED_CLAY_BOW_14121 to RANGE,
    )

    fun chargeKey(item: Int) = "/save:sc:charge:$item"

    /** The charge left on [item] (a tool's base or an armour piece), out of [FULL]; one never charged is full. */
    fun charge(player: Player, item: Int): Int = getAttribute(player, chargeKey(item), FULL)

    /** The form (a [PICKAXE]... index) of a sacred or volatile tool [id], or -1. */
    @JvmStatic
    fun formOf(id: Int): Int = StealingCreation.SACRED_TOOL_FORMS.indexOf(id).takeIf { it >= 0 } ?: StealingCreation.VOLATILE_TOOL_FORMS.indexOf(id)

    /** The base the tool form [tool] turns back into: the volatile tool for a volatile form, else the proto-tool. */
    fun baseOf(tool: Int) = if (tool in StealingCreation.VOLATILE_TOOL_FORMS) StealingCreation.VOLATILE_TOOL else StealingCreation.PROTO_TOOL

    /**
     * The reward tool of [form] in use: the one on the toolbelt (Toolbelt.rewardTool), else the first carried, sacred clay
     * before volatile; -1 if none.
     */
    @JvmStatic
    fun toolInUse(player: Player, form: Int): Int {
        val belted = content.item.Toolbelt.rewardTool(player, form)
        if (belted != -1) return belted
        return intArrayOf(StealingCreation.SACRED_TOOL_FORMS[form], StealingCreation.VOLATILE_TOOL_FORMS[form]).firstOrNull { inEquipmentOrInventory(player, it) } ?: -1
    }

    /**
     * The bonus XP a charged reward adds to [xp] gained in [skill]: the tool of the skill in use ([toolInUse]), else the
     * first worn armour piece of the style. Called from Skills.addExperience with the XP as it would otherwise be given.
     */
    @JvmStatic
    fun bonus(player: Player, skill: Int, xp: Double): Double {
        if (xp <= 0.0) return 0.0
        for (i in TOOL_SKILLS.indices) {
            if (skill !in TOOL_SKILLS[i]) continue
            val tool = toolInUse(player, i)
            if (tool != -1) return drawTool(player, tool, TOOL_CHARGE[i], xp)
        }
        for ((piece, skills) in ARMOUR) {
            if (skill in skills && inEquipment(player, piece) && charge(player, piece) > 0) return draw(player, piece, ARMOUR_CHARGE, xp)
        }
        return 0.0
    }

    /** Takes up to [xp] of bonus from the armour [piece]'s charge, [total] XP when full; it stays on when spent. */
    private fun draw(player: Player, piece: Int, total: Int, xp: Double): Double {
        val left = charge(player, piece)
        if (left <= 0) return 0.0
        val bonus = min(xp, left.toDouble() * total / FULL)
        val remaining = left - ceil(bonus * FULL / total).toInt()
        setAttribute(player, chargeKey(piece), maxOf(remaining, 0))
        if (remaining <= 0) sendMessage(player, "Your ${getItemName(piece).lowercase()} has run out of charge. The Rewards mystic can recharge it.")
        return bonus
    }

    /**
     * Takes the bonus for [xp] from the [tool] form's base charge, [total] base XP when full (a volatile form gives
     * [VOLATILE_RATE] of it). When it runs out the tool turns back into its base at no charge ([spend]).
     */
    private fun drawTool(player: Player, tool: Int, total: Int, xp: Double): Double {
        val base = baseOf(tool)
        val rate = if (base == StealingCreation.VOLATILE_TOOL) VOLATILE_RATE else 1.0
        val left = charge(player, base)
        if (left <= 0) { spend(player, tool, base); return 0.0 }
        val bonus = min(xp, left.toDouble() * total / FULL) * rate
        val remaining = left - ceil(bonus / rate * FULL / total).toInt()
        setAttribute(player, chargeKey(base), maxOf(remaining, 0))
        if (remaining <= 0) spend(player, tool, base)
        return bonus
    }

    /** A spent [tool] turns back into its [base]: off the toolbelt into the inventory (or the bank), or where it's carried. */
    private fun spend(player: Player, tool: Int, base: Int) {
        val name = getItemName(tool).lowercase()
        val into = getItemName(base).lowercase().let { if (it.first() in "aeiou") "an $it" else "a $it" }
        if (content.item.Toolbelt.rewardTool(player, formOf(tool)) == tool) {
            content.item.Toolbelt.spent(player, tool, base)
            sendMessage(player, "Your $name has run out of charge and leaves your toolbelt as $into. The Rewards mystic can recharge it.")
            return
        }
        val slot = player.inventory.getSlot(Item(tool))
        if (slot >= 0) player.inventory.replace(Item(base), slot)
        else if (player.equipment.remove(Item(tool))) addItemOrBank(player, base)
        sendMessage(player, "Your $name has run out of charge and turns back into $into. The Rewards mystic can recharge it.")
    }

    /** The morphic armour and weapons by slot, each in its melee, ranger's and mage's form. */
    val MORPHIC = listOf(
        intArrayOf(Items.SACRED_CLAY_PLATEBODY_14094, Items.SACRED_CLAY_BODY_14118, Items.SACRED_CLAY_ROBE_TOP_14114),
        intArrayOf(Items.SACRED_CLAY_PLATELEGS_14095, Items.SACRED_CLAY_CHAPS_14119, Items.SACRED_CLAY_ROBE_BOTTOM_14115),
        intArrayOf(Items.SACRED_CLAY_HELM_14096, Items.SACRED_CLAY_COIF_14120, Items.SACRED_CLAY_HAT_14116),
        intArrayOf(Items.SACRED_CLAY_SCIMITAR_14097, Items.SACRED_CLAY_BOW_14121, Items.SACRED_CLAY_STAFF_14117),
    )

    /** The style (0 melee, 1 ranged, 2 magic) of a morphic piece, or -1. */
    fun styleOf(id: Int): Int = MORPHIC.firstNotNullOfOrNull { f -> f.indexOf(id).takeIf { it >= 0 } } ?: -1

    /**
     * Transform: the morphic piece in inventory [slot] turns to the next style (melee, ranged, magic), and the morphic
     * pieces worn change with it, as the shop's description says; each keeps its charge.
     */
    fun transform(player: Player, slot: Int) {
        val item = player.inventory.get(slot) ?: return
        val style = (styleOf(item.id) + 1) % 3
        player.inventory.replace(Item(morph(player, item.id, style)), slot)
        for (worn in player.equipment.toArray().filterNotNull()) {
            if (styleOf(worn.id) in 0..2 && styleOf(worn.id) != style) player.equipment.replace(Item(morph(player, worn.id, style)), worn.slot)
        }
        sendMessage(player, "Your morphic equipment takes its ${arrayOf("melee", "ranged", "magic")[style]} form.")
    }

    /** The form of [id] in [style], its charge moved over. */
    private fun morph(player: Player, id: Int, style: Int): Int {
        val to = MORPHIC.first { id in it }[style]
        val charge = getAttribute<Int?>(player, chargeKey(id), null)
        removeAttribute(player, chargeKey(id))
        if (charge != null) setAttribute(player, chargeKey(to), charge)
        return to
    }

    /** Whether [player] carries [base] or one of its tool forms (on the toolbelt too). */
    private fun carriesTool(player: Player, base: Int): Boolean {
        val forms = if (base == StealingCreation.VOLATILE_TOOL) StealingCreation.VOLATILE_TOOL_FORMS else StealingCreation.SACRED_TOOL_FORMS
        return inEquipmentOrInventory(player, base) || forms.any { inEquipmentOrInventory(player, it) }
    }

    /**
     * Recharges every used armour piece the player wears or carries and every tool base whose tool (or a form of it) is
     * carried or belted, [RECHARGE_POINTS] each, as far as the points go.
     */
    fun recharge(player: Player): Int {
        var done = 0
        for (piece in ARMOUR.keys + listOf(StealingCreation.PROTO_TOOL, StealingCreation.VOLATILE_TOOL)) {
            val carried = if (piece in ARMOUR) inEquipmentOrInventory(player, piece) else carriesTool(player, piece)
            if (!carried || charge(player, piece) >= FULL) continue
            val points = getAttribute(player, StealingCreation.REWARD_POINTS, 0)
            if (points < RECHARGE_POINTS) break
            setAttribute(player, StealingCreation.REWARD_POINTS, points - RECHARGE_POINTS)
            removeAttribute(player, chargeKey(piece))
            done++
        }
        return done
    }
}

/**
 * The Rewards mystic's shop: 530's Stealing Creation Reward Shop (interface 811), its six rewards in their columns (the
 * volatile tool, the morphic tool, and the morphic body, leg and head armour and weapon, which this world sells in their
 * melee form; Transform turns them to ranger's or mage's). The world writes each price green when the points cover it
 * and red when not, and the points left; a column's Select-reward chooses it, Purchase buys one and Recharge recharges
 * the spent armour and tools carried ([StealingCreationRewards.recharge]).
 */
object StealingCreationShop {
    const val IFACE = 811
    const val PURCHASE = 28
    const val RECHARGE = 29
    const val TOTAL = 32
    /** 811's reward columns -> the item each sells, in its order. */
    val COLUMNS = linkedMapOf(
        21 to StealingCreation.VOLATILE_TOOL, 22 to StealingCreation.PROTO_TOOL, 23 to Items.SACRED_CLAY_PLATEBODY_14094,
        24 to Items.SACRED_CLAY_PLATELEGS_14095, 25 to Items.SACRED_CLAY_HELM_14096, 26 to Items.SACRED_CLAY_SCIMITAR_14097,
    )
    /** each column's price text, which 811's own load script fills with the prices uncoloured */
    val PRICE = mapOf(21 to 127, 22 to 65, 23 to 49, 24 to 106, 25 to 92, 26 to 78)
    const val AFFORDABLE = "00ff00"
    const val UNAFFORDABLE = "ff0000"
    private const val SELECTED = "sc:shop-selected"

    fun open(player: Player) {
        removeAttribute(player, SELECTED)
        player.interfaceManager.open(core.game.component.Component(IFACE))
        refresh(player)
    }

    /** A price as 811 shows it ("30<br>points."), green if [points] cover it, red if not. */
    fun priceText(price: Int, points: Int): String {
        val col = "<col=${if (points >= price) AFFORDABLE else UNAFFORDABLE}>"
        return "$col$price<br>${col}points."
    }

    fun refresh(player: Player) {
        val points = getAttribute(player, StealingCreation.REWARD_POINTS, 0)
        for ((column, item) in COLUMNS) sendString(player, priceText(StealingCreation.SHOP[item]!!, points), IFACE, PRICE[column]!!)
        sendString(player, points.toString(), IFACE, TOTAL)
    }

    fun click(player: Player, button: Int) {
        when (button) {
            in COLUMNS.keys -> setAttribute(player, SELECTED, button)
            PURCHASE -> {
                val item = COLUMNS[getAttribute(player, SELECTED, 0)]
                if (item == null) sendMessage(player, "Select a reward first.") else buy(player, item)
            }
            RECHARGE -> {
                val done = StealingCreationRewards.recharge(player)
                sendMessage(player, if (done == 0) "You carry no spent sacred clay armour or tools, or cannot pay the ${StealingCreationRewards.RECHARGE_POINTS} points to recharge them."
                    else "The Rewards mystic recharges $done of your sacred clay rewards.")
            }
        }
        refresh(player)
    }

    /** Buys one [item] for its price in reward points; false, with the reason sent, if it can't. */
    fun buy(player: Player, item: Int): Boolean {
        val price = StealingCreation.SHOP[item] ?: return false
        val points = getAttribute(player, StealingCreation.REWARD_POINTS, 0)
        if (points < price) { sendMessage(player, "That costs $price reward points and you have $points."); return false }
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return false }
        setAttribute(player, StealingCreation.REWARD_POINTS, points - price)
        // a tool's charge belongs to its base: a new one starts full (and so does a spent one of the same kind)
        if (item == StealingCreation.PROTO_TOOL || item == StealingCreation.VOLATILE_TOOL) removeAttribute(player, StealingCreationRewards.chargeKey(item))
        player.inventory.add(Item(item))
        content.system.CollectionLog.obtain(player, item) // academy: the collection log's Stealing Creation
        sendMessage(player, "The Rewards mystic hands you ${getItemName(item).lowercase().let { if (it.first() in "aeiou") "an $it" else "a $it" }}. You have ${points - price} reward point${if (points - price == 1) "" else "s"} left.")
        return true
    }

    class Listener : core.game.interaction.InterfaceListener {
        override fun defineInterfaceListeners() {
            on(IFACE) { player, _, _, button, _, _ ->
                click(player, button)
                true
            }
        }
    }
}

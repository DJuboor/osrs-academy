package content.minigame.dungeoneering

import core.api.*
import core.game.component.Component
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * The Rewards trader's shop: 601's interface (940, ours 1120, components keeping 601's numbers) with the item list its
 * scripts built made by the cache tool (Rs601.kt's rewardCells: [CELLS], three components a cell from [FIRST_CELL]).
 * The stock is 2011's Dungeoneering/Rewards page with its prices and levels, cheapest first, the experience first of
 * all; left out are the bonecrusher, the gem bag, the coal bag and the charming imp (the 2010-2013
 * rewards in their place, the herbicide, the ring of vigour, the scrolls, the tome of frost, the spirit cape, the amulet
 * of zealots and the surgebox among them). An item [p] cannot yet have (too few tokens or too low a level) shows on red.
 */
object Rewards {
    const val IFACE = 1120
    /** A reward: its obj (ours), its price in tokens and the Dungeoneering level to buy it. */
    data class Reward(val id: Int, val cost: Int, val level: Int)

    /** The experience reward: a token a point (Tokens page, 2010-04), as many as [p] likes. */
    const val XP = 19748
    val STOCK: List<Reward> = listOf(
        Reward(XP, 1, 1),
        Reward(19733, 6_500, 30), Reward(20305, 8_500, 30), Reward(19730, 10_000, 45), Reward(19736, 10_000, 25),
        Reward(19742, 10_000, 45), Reward(19741, 12_500, 53), Reward(19734, 15_500, 50), Reward(20306, 17_000, 60),
        Reward(20309, 20_000, 49), Reward(20302, 20_000, 55), Reward(19735, 30_500, 70), Reward(20304, 34_000, 21),
        Reward(20307, 35_000, 90), Reward(20310, 40_000, 48), Reward(19765, 40_000, 45), Reward(19767, 40_000, 45),
        Reward(19769, 40_000, 45), Reward(19771, 40_000, 45), Reward(19773, 40_000, 45), Reward(20303, 40_000, 30),
        Reward(19746, 43_000, 48), Reward(19740, 44_000, 60), Reward(20311, 45_000, 50), Reward(19747, 48_000, 73),
        Reward(20301, 50_000, 62), Reward(20308, 65_000, 70), Reward(20313, 85_000, 80),
        Reward(20312, 140_000, 74), Reward(19744, 153_000, 77),
        Reward(19749, 200_000, 80), Reward(19751, 200_000, 80), Reward(19753, 200_000, 80), Reward(19755, 200_000, 80),
        Reward(19757, 200_000, 80), Reward(19759, 200_000, 80), Reward(19761, 200_000, 80), Reward(19763, 200_000, 80),
    )

    // 601's 940
    private const val CLOSE = 20; private const val TOKENS = 31; private const val PROMPT = 40
    private const val INFO = 41; private const val CONFIRM_BOX = 42; private const val NAME = 43; private const val ICON = 44
    private const val COST = 62; private const val BUY = 64; private const val LOCK = 67; private const val LOCK_TEXT = 68
    private const val CONFIRM = 48; private const val CANCEL = 50
    /** The generated cells (Rs601.kt's rewardCells): a blue ground, a red one and the item, from 940's last component on. */
    const val FIRST_CELL = 69; const val CELLS = 49
    private const val SELECTED = "dg:reward"

    fun blue(i: Int) = FIRST_CELL + 3 * i
    fun red(i: Int) = FIRST_CELL + 3 * i + 1
    fun item(i: Int) = FIRST_CELL + 3 * i + 2

    /** Null if [p] can buy [r] now, else why not. */
    fun why(p: Player, r: Reward): String? = when {
        getStatLevel(p, Skills.DUNGEONEERING) < r.level -> "You need a Dungeoneering level of ${r.level} to buy that."
        Dungeoneering.tokens(p) < r.cost -> "You need ${"%,d".format(r.cost)} Dungeoneering tokens to buy that."
        else -> null
    }

    /** [p] buys [r] with tokens: null, or why not. The experience reward takes an amount instead ([buyXp]). */
    fun buy(p: Player, r: Reward): String? {
        why(p, r)?.let { return it }
        if (freeSlots(p) < 1) return "You don't have enough inventory space."
        if (!Dungeoneering.spendTokens(p, r.cost)) return "You need ${"%,d".format(r.cost)} Dungeoneering tokens to buy that."
        p.inventory.add(RewardItems.bought(r.id))
        return null
    }

    /** [p] trades [n] tokens for as much Dungeoneering experience, one for one. */
    fun buyXp(p: Player, n: Int): String? {
        if (n < 1) return null
        if (!Dungeoneering.spendTokens(p, n)) return "You don't have that many tokens."
        p.skills.addExperience(Skills.DUNGEONEERING, n.toDouble(), false)
        return "You spend ${"%,d".format(n)} tokens for ${"%,d".format(n)} Dungeoneering experience."
    }

    fun open(p: Player) {
        p.interfaceManager.open(Component(IFACE))
        removeAttribute(p, SELECTED)
        draw(p)
    }

    fun draw(p: Player) {
        setInterfaceText(p, "%,d".format(Dungeoneering.tokens(p)), IFACE, TOKENS)
        for (i in 0 until CELLS) {
            val r = STOCK.getOrNull(i)
            setComponentVisibility(p, IFACE, item(i), r == null)
            setComponentVisibility(p, IFACE, blue(i), r == null || why(p, r) != null)
            setComponentVisibility(p, IFACE, red(i), r == null || why(p, r) == null)
            if (r != null) sendItemOnInterface(p, IFACE, item(i), r.id)
        }
        val sel = STOCK.getOrNull(getAttribute(p, SELECTED, -1))
        for (c in listOf(INFO, NAME, ICON)) setComponentVisibility(p, IFACE, c, sel == null)
        setComponentVisibility(p, IFACE, PROMPT, sel != null)
        setComponentVisibility(p, IFACE, CONFIRM_BOX, true)
        if (sel == null) return
        setInterfaceText(p, itemDefinition(sel.id).name, IFACE, NAME)
        sendItemOnInterface(p, IFACE, ICON, sel.id)
        setInterfaceText(p, if (sel.id == XP) "1 : 1xp" else "%,d".format(sel.cost), IFACE, COST)
        val low = getStatLevel(p, Skills.DUNGEONEERING) < sel.level
        setComponentVisibility(p, IFACE, LOCK, !low); setComponentVisibility(p, IFACE, LOCK_TEXT, !low)
        if (low) setInterfaceText(p, "Dungeoneering ${sel.level} required", IFACE, LOCK_TEXT)
    }

    /** A click on [component] (601's numbers, the cells' from [FIRST_CELL]). */
    fun click(p: Player, component: Int) {
        val sel = STOCK.getOrNull(getAttribute(p, SELECTED, -1))
        when {
            component == CLOSE -> closeInterface(p)
            component >= FIRST_CELL && (component - FIRST_CELL) % 3 == 2 -> {
                setAttribute(p, SELECTED, (component - FIRST_CELL) / 3); draw(p)
            }
            component == BUY && sel != null -> if (sel.id == XP) {
                sendInputDialogue(p, true, "How many tokens? (you have ${"%,d".format(Dungeoneering.tokens(p))})") { v ->
                    val n = (v as? Int ?: v.toString().toIntOrNull() ?: 0).coerceIn(0, Dungeoneering.tokens(p))
                    buyXp(p, n)?.let { sendMessage(p, it) }
                    if (p.interfaceManager.hasMainComponent(IFACE)) draw(p)
                }
            } else {
                val no = why(p, sel)
                if (no != null) sendMessage(p, no)
                else { setComponentVisibility(p, IFACE, INFO, true); setComponentVisibility(p, IFACE, CONFIRM_BOX, false) }
            }
            component == CONFIRM && sel != null -> {
                sendMessage(p, buy(p, sel) ?: "You buy the ${itemDefinition(sel.id).name.lowercase()}.")
                draw(p)
            }
            component == CANCEL -> draw(p)
        }
    }
}

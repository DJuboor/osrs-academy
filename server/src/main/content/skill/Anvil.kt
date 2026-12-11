package content.skill

import content.skill.smithing.BarType
import content.skill.smithing.Bars
import content.skill.smithing.SmithingBuilder
import content.skill.smithing.SmithingPulse
import content.skill.smithing.SmithingType
import core.api.amountInInventory
import core.api.getVarp
import core.api.sendInputDialogue
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * OSRS's anvil (its interface 312) over 530's (300), which the academy client draws (the client's AcademyAnvil) while [VARP]
 * names the bar: "What would you like to make?" over a grid of five rows of six, each cell the item, its name and
 * how many bars it takes (green when the inventory has them), greyed when its recipe ([MakeX.Recipe]) isn't met; the quantity
 * buttons 1, 5, 10, Other, X and All down the right, shared with [MakeX]'s. A cell's click smiths that many with
 * SmithingPulse, as 530's buttons did; a greyed cell's makes nothing (the client shows what it needs).
 *
 * The cells go by kind, a row each, as OSRS's do ([LAYOUT]): blades, axes and hammers, body armour, helms and shields,
 * ammunition; the odd items fill the ends of the rows.
 */
object Anvil {
    /** The bar the open anvil smiths (its item id); 0 leaves 300 to 530's look. */
    const val VARP = 3463
    /** 3520..3549: cell i, as [pack]; 0 for an empty cell. */
    const val VARP_CELL = 3520 // academy: 30 cells, 3520-3549 (the client's VarpDomain holds 4000); at 3464 they overran 3480 (the minigame timer) and 3489 (the client hides the player)
    const val CELLS = 30

    /** The client's components on 300 after its 274: the quantity buttons and the cells. */
    const val QTY = 274 // 274..279: 1, 5, 10, Other, X, All
    const val CELL = 280 // 280..309
    const val CLOSE = 310
    const val RECIPE = 311 // 311..340: cell i's recipe, as MakeX.Recipe.encode ("" for an empty cell)
    const val IFACE = 300

    /** The thirty cells, row by row (six to a row). The oil lantern frame (iron) has the bullseye lantern's (steel) cell. */
    val LAYOUT = listOf(
        SmithingType.TYPE_DAGGER, SmithingType.TYPE_SWORD, SmithingType.TYPE_SCIMITAR, SmithingType.TYPE_LONGSWORD, SmithingType.TYPE_TWO_HAND_SWORD, SmithingType.TYPE_CLAWS,
        SmithingType.TYPE_AXE, SmithingType.TYPE_MACE, SmithingType.TYPE_WARHAMMER, SmithingType.TYPE_BATTLE_AXE, SmithingType.TYPE_PICKAXE, SmithingType.TYPE_GRAPPLE_TIP,
        SmithingType.TYPE_CHAINBODY, SmithingType.TYPE_PLATELEG, SmithingType.TYPE_PLATE_SKIRT, SmithingType.TYPE_PLATEBODY, SmithingType.TYPE_STUDS, SmithingType.TYPE_WIRE,
        SmithingType.TYPE_MEDIUM_HELM, SmithingType.TYPE_FULL_HELM, SmithingType.TYPE_SQUARE_SHIELD, SmithingType.TYPE_KITE_SHIELD, SmithingType.TYPE_BULLSEYE, SmithingType.TYPE_SPIT_IRON,
        SmithingType.TYPE_DART_TIP, SmithingType.TYPE_ARROW_TIP, SmithingType.TYPE_THROWING_KNIFE, SmithingType.TYPE_CROSSBOW_BOLT, SmithingType.TYPE_CROSSBOW_LIMB, SmithingType.TYPE_NAIL,
    )

    /** The cell of a smithing type. */
    fun cell(type: SmithingType): Int = LAYOUT.indexOf(if (type == SmithingType.TYPE_OIL_LANTERN) SmithingType.TYPE_BULLSEYE else type)

    /** A cell's varp: the item, how many one smithing makes, and the bars it takes. */
    fun pack(item: Int, amount: Int, bars: Int): Int = item or (amount.coerceIn(1, 255) shl 16) or (bars.coerceIn(1, 7) shl 24)

    /** What smithing [bar] takes: its Smithing level and its bars. */
    fun recipe(bar: Bars): MakeX.Recipe = MakeX.Recipe(Skills.SMITHING, bar.level, listOf(Item(bar.barType.barType, bar.smithingType.required)))

    /** What the anvil for [type] offers, by cell. */
    fun cells(type: BarType): Array<Bars?> {
        val out = arrayOfNulls<Bars>(CELLS)
        for (b in Bars.getBars(type)) out[cell(b.smithingType)] = b
        return out
    }

    /** Called as 530's anvil opens for [type] (SmithingBuilder.build): the cells for the client to draw. */
    @JvmStatic fun opened(player: Player, type: BarType) {
        val cells = cells(type)
        for (i in 0 until CELLS) {
            val b = cells[i]
            setVarp(player, VARP_CELL + i, if (b == null) 0 else pack(b.product, b.smithingType.productAmount, b.smithingType.required))
            player.packetDispatch.sendString(if (b == null) "" else recipe(b).encode(player), IFACE, RECIPE + i)
        }
        setVarp(player, MakeX.VARP_QTY, getVarp(player, MakeX.VARP_QTY), true)
        setVarp(player, MakeX.VARP_X, getVarp(player, MakeX.VARP_X), true)
        setVarp(player, VARP, type.barType)
    }

    /** How many a click on [bar]'s cell smiths, by the chosen quantity (All: what the inventory's bars make). */
    fun amount(player: Player, bar: Bars): Int = when (MakeX.quantity(player)) {
        MakeX.Quantity.ONE -> 1
        MakeX.Quantity.FIVE -> 5
        MakeX.Quantity.TEN -> 10
        MakeX.Quantity.OTHER -> getVarp(player, MakeX.VARP_X).coerceAtLeast(1)
        MakeX.Quantity.ALL -> amountInInventory(player, bar.barType.barType) / bar.smithingType.required
    }

    /** A click on one of the client's components on 300; false if it isn't one (530's own buttons go on as before). */
    @JvmStatic fun button(player: Player, button: Int): Boolean {
        if (button < QTY || button > CLOSE) return false
        if (button == CLOSE) return true.also { player.interfaceManager.close() }
        val type = player.getAttribute<BarType?>("smith-type", null) ?: return true
        when (button) {
            in CELL until CELL + CELLS -> {
                val bar = cells(type)[button - CELL] ?: return true
                if (!recipe(bar).met(player)) return true // the client shows what it needs
                val n = amount(player, bar)
                if (n > 0) player.pulseManager.run(SmithingPulse(player, Item(bar.product, n), bar, n))
            }
            QTY + MakeX.BUTTON_X -> sendInputDialogue(player, true, "Enter amount:") { value ->
                val n = MakeX.amountOf(value)
                if (n > 0) MakeX.custom(player, n)
                if (player.interfaceManager.opened?.id != IFACE) SmithingBuilder(Item(type.barType)).build(player)
            }
            else -> {
                val q = MakeX.Quantity.values().firstOrNull { it.button == button - QTY } ?: return true
                if (q != MakeX.Quantity.OTHER || getVarp(player, MakeX.VARP_X) > 0) MakeX.choose(player, q)
            }
        }
        return true
    }
}

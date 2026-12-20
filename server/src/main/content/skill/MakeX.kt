package content.skill

import core.api.getVarp
import core.api.sendInputDialogue
import core.api.setVarp
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import content.item.Toolbelt

/**
 * OSRS's Make-X menu (its interface 270, "skillmulti") in place of 530's make dialogues: the chat box asks "What would
 * you like to make?" over a row of up to [MAX] items, each with its name, and the quantity buttons 1, 5, 10, the last
 * custom amount (Other), X and All. A quantity button only chooses; clicking an item (or pressing its number, or space
 * for the first) makes that many. The chosen quantity and the custom amount stay with the player, as OSRS's do.
 *
 * The academy client draws it (the client's AcademyMakeX) over 530's chat box interface 309 (SKILL_MULTI1) while [VARP_MENU] says
 * how many items there are; its components after 309's own 8 are below and the same in the client. What is made is up
 * to the menu's [Menu.make], the skill's own pulse as before: no change to xp, rates or requirements.
 */
object MakeX {
    const val IFACE = 309
    /** The open menu's item count; 0 leaves 309 to 530's look. */
    const val VARP_MENU = 3450
    /** The chosen quantity: an index into [Quantity]. Saved. */
    const val VARP_QTY = 3451
    /** The custom amount the Other button makes (0: none yet). Saved. */
    const val VARP_X = 3452
    /**
     * 3700..3709: item i, as its id | its amount shl 16. Not 3453..3462, where the Barrows drop dials (3456), the respawn
     * dial (3457), the XP rate (3458), the players online (3459) and the farming tracker (3460) are also sent: whichever
     * came last was drawn, so a furnace's adamant bar showed as item 781 (the players online) and the like.
     */
    const val VARP_ITEM = 3700
    /** OSRS's has room for 18; this world's longest menu is the furnace's 9. */
    const val MAX = 10

    /** The client's components on 309: the quantity buttons, the items, their names, the title and the items' verb. */
    const val QTY = 8 // 8..13: 1, 5, 10, Other, X, All
    const val ITEM = 14 // 14..23
    const val NAME = 24 // 24..33
    const val TITLE = 34
    const val VERB = 35
    const val RECIPE = 36 // 36..45: item i's recipe, as [Recipe.encode] ("" for none)

    enum class Quantity(val button: Int) { ONE(0), FIVE(1), TEN(2), OTHER(3), ALL(5) }
    const val BUTTON_X = 4

    private const val OPEN = "academy:makex"

    /**
     * What making one of an item takes: a level in a skill and the materials carried. The client greys an item whose
     * recipe isn't met and shows what it needs; a click on it makes nothing.
     */
    class Recipe @JvmOverloads constructor(val skill: Int, val level: Int, val materials: List<Item>, private val smelting: Boolean = false) {
        private fun count(player: Player, id: Int) = when {
            smelting -> content.system.MiningBag.available(player, id)
            platform.scaling.Batching.batch > 1 -> platform.scaling.Batching.held(player, id)
            else -> player.inventory.getAmount(id)
        }

        fun met(player: Player): Boolean =
            // Summoning's current level is its points: a pouch needs the level itself
            (if (skill == core.game.node.entity.skill.Skills.SUMMONING) player.skills.getStaticLevel(skill) else player.skills.getLevel(skill)) >= level &&
                materials.all { count(player, it.id) >= it.amount || Toolbelt.holds(player, it.id) } // noted inputs count: a batched action takes them

        /** Optional trailing fields are toolbelt availability and extra units in notes or the mining bag. */
        fun encode(player: Player): String = "$skill:$level;" + materials.joinToString(",") {
            val extra = count(player, it.id) - player.inventory.getAmount(it.id)
            val belt = if (Toolbelt.holds(player, it.id)) 1 else 0
            "${it.id}:${it.amount}" + when {
                extra > 0 -> ":$belt:$extra"
                belt == 1 -> ":1"
                else -> ""
            }
        }
    }

    /**
     * What a menu offers: its items (an amount over 1 shows on the icon), their names, the chat box's title, the verb
     * on an item's option, how many "All" makes of item i, the making of n of item i, and each item's recipe (null:
     * never greyed).
     */
    class Menu(
        val items: List<Item>,
        val names: List<String> = items.map { it.name },
        val title: String = "What would you like to make?",
        val verb: String = "Make",
        val all: (Int) -> Int,
        val make: (index: Int, amount: Int) -> Unit,
        val recipes: List<Recipe?> = items.map { null },
    ) {
        init { require(items.size in 1..MAX && names.size == items.size && recipes.size == items.size) { "a Make-X menu has 1..$MAX named items" } }
    }

    /** Opens [menu] in the chat box, in place of any dialogue (a click on the menu would close that, and the chat box with it). */
    @JvmStatic fun open(player: Player, menu: Menu) {
        player.dialogueInterpreter.close()
        player.interfaceManager.openChatbox(IFACE)
        for (i in menu.items.indices) {
            val item = menu.items[i]
            setVarp(player, VARP_ITEM + i, item.id or (item.amount.coerceIn(1, 0x7fff) shl 16))
            player.packetDispatch.sendString(menu.names[i], IFACE, NAME + i)
            player.packetDispatch.sendString(menu.recipes[i]?.encode(player) ?: "", IFACE, RECIPE + i)
        }
        player.packetDispatch.sendString(menu.title, IFACE, TITLE)
        player.packetDispatch.sendString(menu.verb, IFACE, VERB)
        setVarp(player, VARP_QTY, getVarp(player, VARP_QTY), true)
        setVarp(player, VARP_X, getVarp(player, VARP_X), true)
        setVarp(player, VARP_MENU, menu.items.size)
        player.setAttribute(OPEN, menu)
    }

    /**
     * A skill dialogue (SkillDialogueHandler: fletching, gems, pottery, herblore and the rest) as a Make-X menu, each
     * item's recipe from [SkillDialogueHandler.recipeOf]: most skill dialogues name theirs and grey what can't be made;
     * one that doesn't override it sends none and is never greyed.
     */
    @JvmStatic fun open(player: Player, handler: SkillDialogueHandler) {
        val items = handler.items.toList()
        open(player, Menu(items, items.map { handler.nameOf(it) }, all = { handler.getAll(it) }, make = { i, n -> handler.create(n, i) },
            recipes = items.indices.map { handler.recipeOf(it) }))
    }

    /** The menu open in [player]'s chat box, if any. */
    @JvmStatic fun menu(player: Player): Menu? =
        if (player.interfaceManager.chatbox?.id == IFACE) player.getAttribute<Menu?>(OPEN, null) else null

    fun quantity(player: Player): Quantity = Quantity.values().getOrElse(getVarp(player, VARP_QTY)) { Quantity.ONE }

    /** How many a click on item [index] makes, by the chosen quantity. */
    fun amount(player: Player, menu: Menu, index: Int): Int = when (quantity(player)) {
        Quantity.ONE -> 1
        Quantity.FIVE -> 5
        Quantity.TEN -> 10
        Quantity.OTHER -> getVarp(player, VARP_X).coerceAtLeast(1)
        Quantity.ALL -> menu.all(index)
    }

    fun choose(player: Player, quantity: Quantity) = setVarp(player, VARP_QTY, quantity.ordinal, true)

    /** The custom amount entered with X: Other makes it from now on, and is chosen. */
    fun custom(player: Player, amount: Int) {
        setVarp(player, VARP_X, amount.coerceIn(1, Int.MAX_VALUE), true)
        choose(player, Quantity.OTHER)
    }

    /** Makes [amount] of item [index] of the open menu, closing it first. */
    @JvmStatic fun make(player: Player, index: Int, amount: Int) {
        val menu = menu(player) ?: return
        if (index !in menu.items.indices) return
        player.removeAttribute(OPEN)
        player.interfaceManager.closeChatbox()
        if (amount > 0) menu.make(index, amount)
    }

    /** A click on one of the client's components on 309; false if it isn't one. */
    @JvmStatic fun button(player: Player, button: Int): Boolean {
        val menu = menu(player) ?: return false
        when (button) {
            in ITEM until ITEM + menu.items.size -> {
                val i = button - ITEM
                if (menu.recipes[i]?.met(player) != false) make(player, i, amount(player, menu, i)) // unmet: the client shows what it needs
            }
            QTY + BUTTON_X -> sendInputDialogue(player, true, "Enter amount:") { value ->
                val n = amountOf(value)
                if (n > 0) custom(player, n)
                open(player, menu) // OSRS's menu is still there, with Other chosen
            }
            in QTY until QTY + 6 -> {
                val q = Quantity.values().firstOrNull { it.button == button - QTY } ?: return true
                if (q != Quantity.OTHER || getVarp(player, VARP_X) > 0) choose(player, q)
            }
            else -> return false
        }
        return true
    }

    /** An input box's answer as a whole number (the box gives a number, or text for a "5k"-style answer). */
    fun amountOf(value: Any): Int = when (value) {
        is Int -> value
        is String -> value.trim().lowercase().let {
            val mult = when { it.endsWith("k") -> 1_000; it.endsWith("m") -> 1_000_000; else -> 1 }
            (it.trimEnd('k', 'm').toLongOrNull() ?: 0L).times(mult).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        }
        else -> 0
    }
}

/** The clicks on the Make-X menu's buttons and items. */
class MakeXListeners : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(MakeX.IFACE) { player, _, _, button, _, _ -> MakeX.button(player, button) }
    }
}

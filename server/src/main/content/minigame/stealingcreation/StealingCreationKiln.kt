package content.minigame.stealingcreation

import content.minigame.stealingcreation.StealingCreation.Kind
import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * The creation kiln: a clay goes in, one item of the chosen kind and class comes out. The kiln picks the highest
 * class of clay you hold that your skill allows, as the 2009 article says; the menu is the kiln's [Window].
 */
object StealingCreationKiln {
    /**
     * What the window lists, in its groups' order (the client's AcademyKiln lays them out the same): tools; melee weapons and
     * armour; bow, arrows and ranger armour; staff, elemental and catalytic runes and mage armour; food, potion, barrier,
     * summoning pouch and deposit scroll.
     */
    val ITEMS = listOf(
        Kind.PICKAXE, Kind.HATCHET, Kind.HARPOON, Kind.NET,
        Kind.DAGGER, Kind.SCIMITAR, Kind.WARHAMMER, Kind.HELM, Kind.PLATEBODY, Kind.PLATELEGS,
        Kind.BOW, Kind.ARROWS, Kind.COIF, Kind.LEATHER_BODY, Kind.CHAPS,
        Kind.STAFF, Kind.ELEMENTAL_RUNES, Kind.CATALYTIC_RUNES, Kind.HAT, Kind.ROBE_TOP, Kind.ROBE_BOTTOM,
        Kind.FOOD, Kind.POTION, Kind.BARRIER, Kind.POUCH, Kind.SCROLL,
    )

    /**
     * The best class of clay [player] carries that their [kind] skill lets them work, or 0. Pouches and scrolls go by the
     * Summoning points left, not the level (the 2009 article: "based upon the player's CURRENT remaining Summoning Points").
     */
    fun usableClass(player: Player, kind: Kind): Int {
        val level = if (kind.skill == core.game.node.entity.skill.Skills.SUMMONING) getDynLevel(player, kind.skill) else getStatLevel(player, kind.skill)
        for (c in 5 downTo 1) {
            if (player.inventory.containsItem(Item(Kind.CLAY.item(c))) && level >= StealingCreation.levelFor(c)) return c
        }
        return 0
    }

    /**
     * Turns one clay into [kind] at the best usable class (or [clazz] when given), scoring 15 points a class.
     * Returns the class made, or 0 with the reason sent to the player.
     */
    fun make(player: Player, game: StealingCreationGame, kind: Kind, clazz: Int = usableClass(player, kind)): Int {
        if (clazz == 0) {
            val have = (5 downTo 1).firstOrNull { player.inventory.containsItem(Item(Kind.CLAY.item(it))) }
            if (have == null) sendMessage(player, "You need some sacred clay to use the kiln.")
            else sendMessage(player, "You need a ${Skills.name(kind.skill)} level of ${StealingCreation.levelFor(have)} to make class $have items.")
            return 0
        }
        val product = Item(kind.item(clazz), kind.made(clazz))
        if (!player.inventory.remove(Item(Kind.CLAY.item(clazz)))) return 0
        if (!player.inventory.add(product)) {
            player.inventory.add(Item(Kind.CLAY.item(clazz)))
            sendMessage(player, "You don't have enough inventory space.")
            return 0
        }
        game.addScore(player, StealingCreation.PROCESS_POINTS * clazz, "processing")
        game.tally(player)[2]++
        animate(player, 899)
        sendMessage(player, "You shape the class $clazz clay into ${if (product.amount > 1) "some " else ""}${getItemName(product.id).lowercase()}.")
        return clazz
    }

    /** Shapes up to [n] clay into [kind], one at a time as [make] does; stops when the clay or the space runs out. */
    fun makeMany(player: Player, game: StealingCreationGame, kind: Kind, n: Int): Int {
        var made = 0
        while (made < n && (made == 0 || usableClass(player, kind) > 0) && make(player, game, kind) > 0) made++
        return made
    }

    /**
     * The kiln's window: everything it makes, grouped, each with its icon at the class of clay it would use, its name
     * and its cost, and the 1 / 4 / 8 / All buttons that choose how many a click makes ([VARP_QTY], kept in the save).
     * 530's kiln interface (813) is a tabbed list of names with Make-1/5/X/All, no icons or costs, and lists items this
     * arena doesn't make (summoning, seven potions), so the academy client draws this window on its id
     * instead, as the client's AcademyKiln; the world fills it with the icons, names and costs and handles its clicks.
     */
    object Window {
        const val IFACE = 813
        const val CLOSE = 0
        const val QTY = 1   // 1..4: 1, 4, 8, All
        const val TITLE = 5 // the clay in hand
        const val ITEM = 6  // the items' buttons, in [ITEMS] order
        val ICON = ITEM + ITEMS.size
        val NAME = ICON + ITEMS.size
        val COST = NAME + ITEMS.size
        const val VARP_QTY = 3497
        val AMOUNTS = intArrayOf(1, 4, 8, Int.MAX_VALUE)

        fun open(player: Player) {
            player.interfaceManager.open(core.game.component.Component(IFACE))
            setVarp(player, VARP_QTY, getVarp(player, VARP_QTY), true)
            refresh(player)
        }

        /** The icons, names and costs for the clay [player] holds now. */
        fun refresh(player: Player) {
            val held = (5 downTo 1).firstOrNull { player.inventory.containsItem(Item(Kind.CLAY.item(it))) }
            val count = if (held == null) 0 else player.inventory.getAmount(Kind.CLAY.item(held))
            sendString(player, if (held == null) "You have no sacred clay." else "Class $held clay: $count", IFACE, TITLE)
            for ((i, kind) in ITEMS.withIndex()) {
                val clazz = usableClass(player, kind)
                player.packetDispatch.sendItemOnInterface(kind.item(if (clazz > 0) clazz else held ?: 1), kind.made(if (clazz > 0) clazz else held ?: 1), IFACE, ICON + i)
                sendString(player, kind.label, IFACE, NAME + i)
                sendString(player, costText(player, kind, held, clazz), IFACE, COST + i)
            }
        }

        /** "1 clay" when it can be made; otherwise why not, in red. */
        fun costText(player: Player, kind: Kind, held: Int?, clazz: Int): String = when {
            clazz > 0 -> "1 clay"
            held == null -> "<col=a0a0a0>1 clay"
            else -> "<col=ff3030>Level ${StealingCreation.levelFor((1..5).first { player.inventory.containsItem(Item(Kind.CLAY.item(it))) })}"
        }

        /** How many a click on an item makes, by the chosen quantity. */
        fun amount(player: Player): Int = AMOUNTS.getOrElse(getVarp(player, VARP_QTY)) { 1 }

        fun click(player: Player, button: Int) {
            when (button) {
                CLOSE -> player.interfaceManager.close()
                in QTY until QTY + AMOUNTS.size -> setVarp(player, VARP_QTY, button - QTY, true)
                in ITEM until ITEM + ITEMS.size -> {
                    val game = StealingCreationGame.of(player)
                    if (game == null) { player.interfaceManager.close(); return }
                    makeMany(player, game, ITEMS[button - ITEM], amount(player))
                    refresh(player)
                }
            }
        }
    }

    class WindowListener : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(Window.IFACE) { player, _, _, button, _, _ ->
                Window.click(player, button)
                true
            }
        }
    }

    private object Skills {
        fun name(skill: Int) = core.game.node.entity.skill.Skills.SKILL_NAME[skill]
    }
}

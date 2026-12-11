package content.minigame.dungeoneering

import core.api.*
import core.game.component.Component
import core.game.node.entity.player.Player

/**
 * The Smuggler's Bind option, 2013's Bound items setup (since 13 November 2012; the 2014 Smuggler page: "choose up to 3
 * presets of combinations of different binds"): the bound items above, three loadouts below, each of up to [Binds.active]
 * items by level, the ticked one taken each floor. 2013 dragged items about; here a bound item's options put it in a
 * loadout or destroy it, a loadout item's Clear takes it out, a tick (Start-with) picks the loadout for the next floor and
 * the arrow (Use) also takes it now. The cache tool builds the interface (DgBinds2013.kt), whose component numbers these are.
 */
object BindSetup {
    const val IFACE = 1171
    private const val CLOSE = 14; private const val TRASH = 36; private const val HELP = 38; private const val DONE = 111
    private const val POOL_ITEM = 26
    private const val GREEN = 39; private const val OLIVE = 54; private const val RED = 69
    private const val SLOT_ITEM = 84
    private const val BOX = 99; private const val TICKED = 102; private const val USE = 105
    private const val EXTRA_GROUND = 112; private const val EXTRA_ITEM = 114

    /** The component showing pool slot [i]: ten in two rows of five, the eleventh and twelfth a sixth column. */
    private fun poolItem(i: Int) = if (i < 10) POOL_ITEM + i else EXTRA_ITEM + i - 10
    private fun poolSlot(component: Int) = when (component) { in POOL_ITEM until POOL_ITEM + 10 -> component - POOL_ITEM; in EXTRA_ITEM..EXTRA_ITEM + 1 -> component - EXTRA_ITEM + 10; else -> null }

    /** 2013's help text (the question mark's), with 530's options for its drags. */
    const val HELP_TEXT = "You have 3 loadout bars. To set up a loadout, choose a loadout on an item you've bound in the section above. To unbind an item, destroy it."

    fun open(p: Player) {
        p.interfaceManager.open(Component(IFACE))
        draw(p)
    }

    fun draw(p: Player) {
        val pool = Binds.items(p)
        val twelve = Binds.pool(p) > 10
        for (i in 0 until 12) {
            setComponentVisibility(p, IFACE, poolItem(i), i !in pool.indices)
            if (i in pool.indices) sendItemOnInterface(p, IFACE, poolItem(i), pool[i])
        }
        for (r in 0 until 2) setComponentVisibility(p, IFACE, EXTRA_GROUND + r, !twelve)
        setComponentVisibility(p, IFACE, TRASH, twelve) // the sixth column takes its place
        val active = Binds.active(p)
        for (n in 0 until Binds.LOADOUTS) {
            val ids = Binds.loadout(p, n)
            for (i in 0 until 5) {
                val k = n * 5 + i
                // each row its colour (2013's: green, olive, red), its slots past the level's count hidden
                for ((row, first) in listOf(GREEN, OLIVE, RED).withIndex()) setComponentVisibility(p, IFACE, first + k, row != n || i >= active)
                setComponentVisibility(p, IFACE, SLOT_ITEM + k, i !in ids.indices)
                if (i in ids.indices) sendItemOnInterface(p, IFACE, SLOT_ITEM + k, ids[i])
            }
            setComponentVisibility(p, IFACE, BOX + n, n == Binds.start(p))
            setComponentVisibility(p, IFACE, TICKED + n, n != Binds.start(p))
        }
    }

    /** A click on [component] with option [opcode] (155 the first, 196, 124, 199 the next). */
    fun click(p: Player, component: Int, opcode: Int) {
        val option = listOf(155, 196, 124, 199).indexOf(opcode)
        when (component) {
            CLOSE, DONE -> { closeInterface(p); return }
            TRASH, HELP -> sendMessage(p, HELP_TEXT)
            in POOL_ITEM until POOL_ITEM + 10, EXTRA_ITEM, EXTRA_ITEM + 1 -> {
                val id = Binds.items(p).getOrNull(poolSlot(component)!!) ?: return
                if (option == 3) {
                    p.dialogueInterpreter.sendDestroyItem(id, "The item will be unbound; you will have to bind it again.")
                    addDialogueAction(p) { pl, button -> if (button == 3) { Binds.destroy(pl, id); if (pl.interfaceManager.hasMainComponent(IFACE)) draw(pl) } }
                    return
                }
                if (option in 0 until Binds.LOADOUTS) Binds.addTo(p, option, id)?.let { sendMessage(p, it) }
            }
            in SLOT_ITEM until SLOT_ITEM + 15 -> Binds.clear(p, (component - SLOT_ITEM) / 5, (component - SLOT_ITEM) % 5)
            in BOX until BOX + 3 -> Binds.setStart(p, component - BOX)
            in TICKED until TICKED + 3 -> Binds.setStart(p, component - TICKED)
            in USE until USE + 3 -> { Binds.use(p, component - USE); sendMessage(p, "You take loadout ${component - USE + 1}'s bound items.") }
            else -> return
        }
        draw(p)
    }
}

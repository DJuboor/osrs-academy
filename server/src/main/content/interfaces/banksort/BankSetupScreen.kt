package content.interfaces.banksort

import content.interfaces.BankPresets
import content.interfaces.BankTabIcons
import core.api.sendMessage
import core.api.sendString
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * The Sort button's setup screen, over the bank's grid: a style, Auto tabs or tabs of one's own, and under Customise which group goes to
 * which tab, their order and each one's layout, all shown on the player's own bank. The world lays it out and says what to draw ([SCREEN], a
 * hidden text); the client draws it and answers with clicks and drags. Sort there saves the setup and sorts. Closed with its X, the screen keeps
 * what was changed, while the bank and the Sort button go by the setup that is saved. Clean up bank ([BankCleanup]) is shown the same way.
 *
 * SCREEN is records ending with "|", their fields split by "~": "setup" (style, flags, the tab in view, the title); "T" a tab (its icon); "G" a group
 * (name, icon, count, tab, layouts, the one chosen, gold line, order); "S" a block (a line above it or not, its groups, its cells). A cell is an
 * item or "_" and its letters ([BankSetups.marks]); ":n" says the cells after it are group n's. Clicks name a cell by its number, counting them all.
 * "K" ([kits]) names what can be saved as a preset, and the cells that offer it.
 */
object BankSetupScreen {
    const val SCREEN = 820
    const val BAR = 822
    const val TABS = 823
    const val GROUPS = 824
    const val LAYOUTS = 825
    const val STARS = 826
    const val TURNS = 827
    const val CELLS = 828
    val BUTTONS = BAR..CELLS

    private const val OP_1 = 155
    private const val OP_2 = 196
    private const val OP_3 = 124
    private const val OP_4 = 199
    private const val OP_5 = 234
    private const val NEW_TAB = 9
    val STYLES = listOf("Combat", "Skills", "Gear", "Value")
    private val GOLD = listOf("melee", "ranged", "magic")
    private val GEAR = GOLD + listOf("void", "slayer")
    /** The layouts that have a gold line: across and down. */
    private const val GOLD_LAYOUTS = 2

    enum class Mode { BANK, SETUP, CLEAN }

    /** A cell of the screen as it was sent, and the tab of the setup it lies in. */
    class Shown(val cell: Cell, val tab: Int)

    /** What the window shows, while it is open. */
    class View {
        var mode = Mode.BANK
        /** Customise: 't' on Tabs, 's' on Layouts, null closed. */
        var customise: Char? = null
        var now = false
        var tab = 0
        /** Tabs made here that hold no group yet. */
        val made = HashSet<Int>()
        var cells: List<Shown> = emptyList()
        val clean = BankCleanup.View()
    }

    fun say(player: Player, text: String) = sendMessage(player, text)

    /** The bank opened, or shows the player's own side again: no screen over it. */
    @JvmStatic fun opened(player: Player) {
        close(player)
        sendString(player, "", BankSetups.BANK, SCREEN)
        BankSetups.show(player)
    }

    /** The window goes, or shows the group's storage. */
    @JvmStatic fun close(player: Player) {
        leave(player)
        BankSetups.of(player).screen.clean.close()
    }

    /** Back to the bank itself. */
    fun leave(player: Player) {
        val state = BankSetups.of(player)
        done(state)
        state.screen.mode = Mode.BANK
        state.saved?.let { if (it !== state.setup && BankSetups.write(it) == state.setup?.let(BankSetups::write)) state.setup = it } // nothing was changed
        draw(player)
    }

    /** Leaves Customise: a tab without a group is not made. */
    private fun done(state: BankState) {
        state.screen.run { customise = null; tab = 0; made.clear() }
        drop(state)
    }

    private fun drop(state: BankState) {
        val setup = state.setup ?: return
        setup.autoTabs.tabs.removeAll { !BankSetups.stays(state, setup, it) }
        setup.ownTabs.tabs.removeAll { it.key !in state.ownLinks && !BankSetups.stays(state, setup, it) }
    }

    fun draw(player: Player) {
        if (!player.interfaceManager.hasMainComponent(BankSetups.BANK)) return
        val state = BankSetups.of(player)
        sendString(player, when (state.screen.mode) { Mode.BANK -> ""; Mode.SETUP -> setup(player, state); Mode.CLEAN -> BankCleanup.text(player, state) }, BankSetups.BANK, SCREEN)
    }

    // ---- the setup, as text

    private fun setup(player: Player, state: BankState): String {
        val view = state.screen
        val setup = BankSetups.prepare(player, state)
        val groups = BankPlan.groups(setup.style)
        val number = groups.withIndex().associate { it.value.key to it.index }
        val sections = BankSetups.plan(player, state, setup, BankSetups.pieces(player, state, setup))
        val tabs = setup.tabs.tabs
        if (view.tab > tabs.size) view.tab = 0
        val flags = (if (setup.auto) "a" else "") + (if (setup.missing) "m" else "") + (if (view.now) "w" else "") + (view.customise ?: "") +
            (if (view.customise != null && state.history.isNotEmpty()) "u" else "") + (if (setup.edited) "e" else "")
        val title = (if (view.customise != null) "Customise: " else "Sort setup: ") + if (view.now) "bank as it is now" else STYLES[setup.style] + if (setup.edited) " (yours)" else ""
        val out = StringBuilder("setup~${setup.style}~${flags.ifEmpty { "-" }}~${view.tab}~$title|")
        if (!view.now) tabs.forEach { out.append("T~${icon(player, state, setup, it)}|") }
        val counts = sections.flatMap { it.blocks }.flatMap { it.cells }.filter { it.piece?.owned == true && !it.copy }.groupingBy { it.group }.eachCount()
        for (group in groups) {
            val layout = setup.layout[group.key] ?: 0
            out.append("G~${group.name}~${group.icon}~${counts[group.key] ?: 0}~${tabs.indexOfFirst { group.key in it.groups } + 1}~")
            out.append(if (group.layouts.size > 1) group.layouts.joinToString(";") { (picture, name) -> "$picture=$name" } else "-")
            out.append("~$layout~").append(if (group.key in GOLD && layout < GOLD_LAYOUTS) (if (setup.gold[group.key] == true) "1" else "0") else "-")
            out.append("~").append(if (group.turns) (if (group.key in setup.turned) "1" else "0") else "-").append("|")
        }
        val cells = ArrayList<Shown>()
        if (view.now) {
            // as under View all: what is in no tab, then tab by tab
            val slots = (0 until player.bank.itemCount()).groupBy { slot -> player.bank.getTabByItemSlot(slot).takeIf { it in 1..BankSetups.TABS } ?: 0 }.toSortedMap()
            slots.values.forEachIndexed { i, tab ->
                val items = tab.mapNotNull(player.bank::get)
                out.append("S~${if (i > 0) 1 else 0}~~${items.joinToString(" ") { it.id.toString() }}|")
                items.mapTo(cells) { Shown(Cell(BankSetups.piece(player, it.id), ""), 0) }
            }
        } else if (view.customise != 't') {
            var first = true
            for (section in sections) {
                if (view.tab > 0 && section.tab !== tabs[view.tab - 1]) continue
                section.blocks.forEachIndexed { i, block ->
                    out.append("S~${if (i == 0 && !first) 1 else 0}~${block.groups.mapNotNull(number::get).joinToString(" ")}~")
                    var last = ""
                    out.append(block.cells.joinToString(" ") { cell ->
                        val group = number[cell.group]?.takeIf { cell.group != last }?.let { ":$it " }.orEmpty()
                        last = cell.group
                        group + (cell.piece?.id?.toString() ?: "_") + BankSetups.marks(cell, setup)
                    }).append("|")
                    block.cells.mapTo(cells) { Shown(it, section.tab?.key ?: 0) }
                    first = false
                }
            }
        }
        view.cells = cells
        if (!view.now) out.append(kits(player, state, setup, cells.map { (it.cell.piece?.id ?: 0) to it.cell.group.takeIf { _ -> it.cell.edge != null } }))
        return out.toString()
    }

    /** A tab's icon: the one the player chose in the bank, else the setup's, else the first item of the bank's tab. */
    private fun icon(player: Player, state: BankState, setup: Setup, tab: Tab): Int {
        val at = state.links(setup).indexOf(tab.key).takeIf { it > 0 } ?: return tab.icon
        return BankTabIcons.icon(player, at).takeIf { it > 0 && it !in state.icons } ?: tab.icon.takeIf { it > 0 } ?: BankTabIcons.items(player, at).firstOrNull() ?: 0
    }

    // ---- clicks

    /** A click on the Sort button's options or the screen; what it does not know it leaves alone. */
    fun click(player: Player, button: Int, opcode: Int, slot: Int) {
        if (!BankSetups.open(player)) return
        val state = BankSetups.of(player)
        val view = state.screen
        if (button == BankSetups.SORT) return when (opcode) {
            OP_1 -> BankSetups.click(player)
            OP_2 -> open(player, Mode.SETUP)
            OP_3 -> open(player, Mode.CLEAN)
            OP_4 -> undoSort(player)
            OP_5 -> resetSort(player)
            else -> {}
        }
        when (view.mode) {
            Mode.CLEAN -> BankCleanup.click(player, state, button, opcode, slot)
            Mode.SETUP -> setupClick(player, state, button, opcode, slot)
            Mode.BANK -> if (button == CELLS) bankClick(player, slot, opcode)
        }
    }

    private fun open(player: Player, mode: Mode) {
        val state = BankSetups.of(player)
        done(state)
        if (mode == Mode.SETUP && state.setup === state.saved) state.setup = state.setup?.let(BankSetups::copy)
        state.screen.mode = mode
        state.screen.now = false
        state.screen.clean.open()
        draw(player)
    }

    private fun undoSort(player: Player) {
        if (!BankSetups.undo(player)) return
        leave(player)
        say(player, "Back to how it was.")
    }

    private fun resetSort(player: Player) {
        leave(player)
        say(player, if (BankSetups.reset(player)) "Your bank's sorting is back to default. Right-click Sort (or hold it) to undo, until you log out."
            else "Your bank's sorting is at its default already.")
    }

    /** An edit of the setup, which Undo takes back. */
    private fun edit(player: Player, state: BankState, change: (Setup) -> Unit) {
        val setup = state.setup ?: return
        BankSetups.keep(state)
        state.screen.now = false
        change(setup)
        setup.edited = true
        drop(state)
        draw(player)
    }

    private fun setupClick(player: Player, state: BankState, button: Int, opcode: Int, slot: Int) {
        val view = state.screen
        val setup = state.setup ?: return
        val groups = BankPlan.groups(setup.style)
        if (button == CELLS) return cellClick(player, state, opcode, slot)
        if (opcode != OP_1) return
        when (button) {
            BAR -> bar(player, state, setup, slot)
            TABS -> if (slot == NEW_TAB) { if (!view.now) newTab(player, state) } else if (slot in 0..setup.tabs.tabs.size && !view.now) { view.tab = slot; draw(player) }
            GROUPS -> if (view.customise == 't' && view.tab > 0 && !view.now) groups.getOrNull(slot)?.let { group ->
                val here = group.key in setup.tabs.tabs.getOrNull(view.tab - 1)?.groups.orEmpty()
                toTab(player, state, group, if (here) 0 else view.tab)
            }
            LAYOUTS -> groups.getOrNull(slot / 10)?.takeIf { slot >= 0 && it.layouts.size > 1 && slot % 10 < it.layouts.size }?.let { group ->
                edit(player, state) { unpin(it, group.key); it.layout[group.key] = slot % 10 }
            }
            STARS -> groups.getOrNull(slot)?.takeIf { it.key in GOLD }?.let { group ->
                edit(player, state) { unpin(it, group.key); it.gold[group.key] = it.gold[group.key] != true }
                say(player, if (setup.gold[group.key] == true) "The best piece you own for each slot comes first, in gold." else "Sets only.")
            }
            TURNS -> groups.getOrNull(slot)?.takeIf { it.turns }?.let { group -> edit(player, state) { unpin(it, group.key); if (!it.turned.remove(group.key)) it.turned.add(group.key) } }
        }
    }

    private fun bar(player: Player, state: BankState, setup: Setup, control: Int) {
        val view = state.screen
        fun style(style: Int) {
            BankSetups.keep(state)
            view.now = false; view.tab = 0
            state.setup = BankSetups.styled(player, state, style, setup)
            draw(player)
        }
        when (control) {
            in 0..3 -> style(control)
            4 -> {
                BankSetups.keep(state)
                view.now = false; view.tab = 0
                setup.auto = !setup.auto
                draw(player)
                say(player, if (setup.auto) "Groups become bank tabs. Later deposits go to their tab." else "No tabs are made for you. Press + to make your own.")
            }
            5 -> {
                setup.missing = !setup.missing
                draw(player)
                say(player, if (setup.missing) "Pieces you have never owned show as outlines. They use no bank space." else "Pieces you have never owned are filled in or left out.")
            }
            6 -> { view.customise = 't'; view.now = false; draw(player) }
            7 -> if (BankSetups.sort(player)) { leave(player); say(player, "Sorted, and saved for the Sort button. Right-click Sort (or hold it) to change the setup or undo.") }
            8 -> { view.customise = 't'; draw(player) }
            9 -> { view.customise = 's'; draw(player) }
            10 -> newTab(player, state)
            11 -> state.history.removeLastOrNull()?.let { was ->
                state.setup = was.also { it.missing = setup.missing }
                view.now = false
                draw(player)
            }
            12 -> { style(setup.style); say(player, "${STYLES[setup.style]} is back to its own layout.") }
            13 -> { done(state); draw(player) }
            14 -> { view.now = !view.now; view.tab = 0; draw(player) }
            15 -> { leave(player); say(player, "Right-click Sort (or hold it) to set it up.") }
        }
    }

    private fun newTab(player: Player, state: BankState) {
        val setup = state.setup ?: return
        if (setup.tabs.tabs.size >= BankSetups.TABS) return
        BankSetups.keep(state)
        val tab = Tab(state.nextKey())
        state.screen.made += tab.key
        setup.tabs.tabs += tab
        setup.edited = true
        if (setup.auto) setup.laid = true
        state.screen.run { customise = 't'; now = false; this.tab = setup.tabs.tabs.size }
        draw(player)
        say(player, "A new tab. Click the groups that go in it.")
    }

    // ---- groups

    /** The run of gear a pin of [group]'s lies in: the first of its neighbours that are gear too. */
    private fun run(setup: Setup, group: String): String {
        if (group !in GEAR) return group
        val list = setup.tabs.tabs.find { group in it.groups }?.groups ?: setup.tabs.free
        return list.subList(0, list.indexOf(group) + 1).takeLastWhile { it in GEAR }.first()
    }

    private fun unpin(setup: Setup, group: String) { setup.pins.remove(run(setup, group)) }

    /** [group] out of where it is, and put by [place]: a run of gear that changes keeps none of its pins. */
    private fun move(player: Player, state: BankState, group: BankPlan.Group, place: (Tabs) -> Unit) = edit(player, state) { setup ->
        if (group.key in GEAR) GEAR.forEach { unpin(setup, it) }
        (setup.tabs.tabs.map { it.groups } + listOf(setup.tabs.free)).forEach { it.remove(group.key) }
        place(setup.tabs)
        if (setup.auto) setup.laid = true
    }

    /** [group] to tab [tab] of the setup: 0 none, [NEW_TAB] a new one. */
    private fun toTab(player: Player, state: BankState, group: BankPlan.Group, tab: Int) {
        val setup = state.setup ?: return
        val tabs = setup.tabs.tabs
        if (tab == NEW_TAB && tabs.size >= BankSetups.TABS || tab != NEW_TAB && tab !in 0..tabs.size) return
        val to = tabs.getOrNull(tab - 1)
        move(player, state, group) {
            when {
                tab == NEW_TAB -> it.tabs += Tab(state.nextKey(), group.icon, mutableListOf(group.key))
                to == null -> it.free += group.key
                else -> { to.groups += group.key; if (to.icon == 0) to.icon = group.icon }
            }
        }
        val now = setup.tabs.tabs.indexOfFirst { group.key in it.groups } + 1
        say(player, "${group.name}: ${if (now > 0) "tab $now" else if (setup.auto) "no tab" else "left where it is"}.")
    }

    // ---- items

    private fun cellClick(player: Player, state: BankState, opcode: Int, n: Int) {
        val shown = state.screen.cells.getOrNull(n) ?: return
        val piece = shown.cell.piece ?: return
        val setup = state.setup ?: return
        when (opcode) {
            OP_1 -> say(player, describe(player, state, setup, piece, shown.cell.copy))
            OP_2 -> if (!state.screen.now && piece.owned) save(player, state, setup, piece, shown.cell.group.takeIf { shown.cell.edge != null })
            OP_3 -> if (!state.screen.now) {
                edit(player, state) { BankSetups.unpin(setup, piece.id); setup.moved.remove(piece.id) }
                say(player, "Sort places ${piece.name} again.")
            }
        }
    }

    /** A click on a cell of the sorted bank itself: what its item's own options do not say. */
    private fun bankClick(player: Player, n: Int, opcode: Int) {
        val state = BankSetups.sorted(player) ?: return
        val (_, spot) = BankSetups.cell(state, n)?.takeIf { it.second.id > 0 } ?: return
        val piece = BankSetups.piece(player, spot.id)
        val setup = state.saved!!
        when (opcode) {
            OP_1 -> say(player, describe(player, state, setup, piece, 'c' in spot.marks))
            OP_2 -> if ('o' !in spot.marks) save(player, state, setup, piece, spot.group.takeIf { spot.marks.any { it in "gab" } })
            OP_3 -> { BankSetups.release(player, state, spot.id); say(player, "Sort places ${piece.name} again.") }
        }
    }

    private fun describe(player: Player, state: BankState, setup: Setup, piece: Piece, copy: Boolean): String {
        if (copy) return "${piece.name} is best here too. It is one item in one bank space, shown again."
        val home = BankPlan.groupOf(piece, setup, BankSetups.pieces(player, state, setup))
        val group = BankPlan.groups(setup.style).find { it.key == home }?.name
        val amount = player.bank.getAmount(piece.id)
        return piece.name + (if (amount > 1) " x %,d".format(amount) else "") + "." + (if (group != null) " Group: $group." else "") + (if (piece.price > 1) " %,d gp each.".format(piece.price) else "")
    }

    // ---- presets

    /** The slots a gold line fills. */
    private const val HEAD = 0
    private const val WEAPON = 3
    private const val SHIELD = 5
    private const val AMMUNITION = 13

    /** Every item in the group it is of itself, whatever the style and the tabs. */
    fun lines(setup: Setup?) = Setup(style = BankPlan.COMBAT, autoTabs = Tabs(free = BankPlan.groups(BankPlan.COMBAT).mapTo(ArrayList()) { it.key }),
        moved = setup?.moved.orEmpty().filterValues { !it.startsWith(BankPlan.TAB) }.toMutableMap())

    /** The gear of each set of two pieces or more. */
    private fun sets(homes: Map<Piece, String>) = homes.filterValues { it in GEAR }.keys.filter { it.set !in LOOSE }.groupBy { it.set }.filterValues { it.size > 1 }

    /** The style of the Void worn with [helm]. */
    private fun void(helm: Piece?) = VOID.keys.find { helm != null && it in helm.name.lowercase() }

    private fun named(piece: Piece, set: List<Piece>) =
        if (piece.set == "Void") "Void ${void(if (piece.slot == HEAD) piece else set.find { it.slot == HEAD }).orEmpty()}".trim() else piece.set.replaceFirstChar(Char::uppercase)

    /** The "K" records of [cells], each an item and the gold line it lies in: the names of their presets ([kit]), with the numbers of the cells. */
    fun kits(player: Player, state: BankState, setup: Setup?, cells: List<Pair<Int, String?>>): String {
        val names = sets(BankPlan.homes(BankSetups.pieces(player, state, setup).filter { it.owned }, lines(setup))).values
            .flatMap { set -> set.filter { it.kind != "every" }.map { it.id to named(it, set) } }.toMap()
        return cells.withIndex().filter { it.value.first > 0 }.groupBy { (_, cell) -> cell.second?.replaceFirstChar(Char::uppercase) ?: names[cell.first] }
            .entries.joinToString("") { (name, of) -> if (name == null) "" else "K~$name~${of.joinToString(" ") { it.index.toString() }}|" }
    }

    /** What is worn with item [id]: with [gold] (a gold line's style) that line, else its set over its style's gold line. Null for what is of neither. */
    fun kit(player: Player, state: BankState, setup: Setup?, id: Int, gold: String?): Pair<String, Map<Int, Piece>>? {
        val pieces = BankSetups.pieces(player, state, setup).filter { it.owned }
        val lines = lines(setup)
        val line = BankPlan.plan(pieces, lines).flatMap { it.blocks }.flatMap { it.cells }.filter { it.edge != null && it.piece != null }
        fun best(style: String) = line.filter { it.group == style }.associateTo(LinkedHashMap()) { it.piece!!.slot to it.piece }
        if (gold != null) return gold.replaceFirstChar(Char::uppercase) to best(gold).also { if (it[WEAPON]?.let(::twoHanded) == true) it.remove(SHIELD) }
        val homes = BankPlan.homes(pieces, lines)
        val piece = pieces.find { it.id == id && it.kind != "every" } ?: return null
        val set = sets(homes)[piece.set]?.takeIf { piece in it } ?: return null
        val helm = if (piece.slot == HEAD) piece else set.find { it.slot == HEAD }
        val worn = best((if (piece.set == "Void") VOID[void(helm)] else null) ?: homes.getValue(piece).takeIf { it in GOLD } ?: "melee")
        for (own in set) if (own.slot >= 0 && (own.slot != HEAD || own === helm) && !(piece.set == "Slayer" && own.slot == WEAPON && own !== piece && piece.slot == WEAPON)) worn[own.slot] = own
        if (worn[WEAPON]?.let(::twoHanded) == true) { worn.remove(SHIELD); if (worn[WEAPON] in set) worn.remove(AMMUNITION) }
        return named(piece, set) to worn
    }
    private val LOOSE = setOf("shared", "offhand", "weapons", "bolts", "arrows", "cosmetic")
    /** What a Void helm's name says, and the style it is worn for. */
    private val VOID = mapOf("melee" to "melee", "ranger" to "ranged", "mage" to "magic")
    private fun twoHanded(piece: Piece) = Item(piece.id).definition.getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false)

    private fun save(player: Player, state: BankState, setup: Setup, piece: Piece, gold: String?) {
        val (name, worn) = kit(player, state, setup, piece.id, gold) ?: return
        val at = BankPresets.add(player, name, worn.mapValues { (_, p) -> Item(p.id, if (Item(p.id).definition.isStackable) maxOf(1, player.bank.getAmount(p.id)) else 1) })
        if (at < 0) return say(player, "All ${BankPresets.COUNT} of your presets are in use. Delete one to save another.")
        leave(player)
        BankPresets.preview(player, at)
        say(player, "$name is in your presets. Add food and potions on the presets screen.")
    }

    // ---- drags

    /**
     * A drag that begins on the screen, or on a group: [from] and [slot] to [to] and [toSlot], as the client names them. True when it was one of these.
     */
    @JvmStatic fun drag(player: Player, from: Int, slot: Int, to: Int, toSlot: Int): Boolean {
        if (from != GROUPS && from != CELLS) return false
        val state = BankSetups.of(player)
        val setup = state.setup
        val view = state.screen
        if (!BankSetups.open(player) || view.mode != Mode.SETUP || view.now || setup == null) return true
        val groups = BankPlan.groups(setup.style)
        if (from == GROUPS) {
            val group = groups.getOrNull(slot) ?: return true
            if (to == TABS) toTab(player, state, group, toSlot)
            else if (to == GROUPS && toSlot >= 0) groups.getOrNull(toSlot / 2)?.takeIf { it !== group }?.let { by ->
                move(player, state, group) { tabs ->
                    val list = tabs.tabs.find { by.key in it.groups }?.groups ?: tabs.free
                    list.add(list.indexOf(by.key) + toSlot % 2, group.key)
                }
            }
            return true
        }
        val shown = view.cells.getOrNull(slot) ?: return true
        val piece = shown.cell.piece?.takeIf { it.owned && !shown.cell.copy } ?: return true
        when (to) {
            CELLS -> view.cells.getOrNull(toSlot)?.takeIf { it !== shown }?.let { target ->
                val cell = target.cell
                edit(player, state) { BankSetups.pin(it, piece.id, shown.cell.run, shown.tab, Spot(0, "", cell.group, cell.run, cell.at), target.tab) }
                say(player, "${piece.name} stays there when you sort. Right-click it to undo that.")
            }
            GROUPS -> if (toSlot >= 0) groups.getOrNull(toSlot / 2)?.takeIf { it.key != shown.cell.group }?.let { sendTo(player, state, piece, it.key, it.name) }
            TABS -> if (toSlot in 0..setup.tabs.tabs.size) {
                val tab = setup.tabs.tabs.getOrNull(toSlot - 1)
                val group = (tab?.groups ?: setup.tabs.free).firstOrNull()
                if (group != null) groups.find { it.key == group }?.let { sendTo(player, state, piece, it.key, it.name) }
                else if (tab != null) sendTo(player, state, piece, BankPlan.TAB + tab.key, "tab $toSlot")
            }
        }
        return true
    }

    private fun sendTo(player: Player, state: BankState, piece: Piece, group: String, name: String) {
        edit(player, state) {
            BankSetups.unpin(it, piece.id); it.moved.remove(piece.id)
            if (BankPlan.groupOf(piece, it, BankSetups.pieces(player, state, it)) != group) it.moved[piece.id] = group
        }
        say(player, "${piece.name} now always goes to $name.")
    }
}

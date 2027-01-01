package content.interfaces.banksort

import content.interfaces.BankSort
import content.interfaces.BankTabIcons
import content.interfaces.PotionStore
import content.item.ItemFamily
import content.system.groupironman.GroupStorage
import core.api.PersistPlayer
import core.api.getAttribute
import core.api.log
import core.api.sendString
import core.api.setVarp
import core.game.container.impl.BankContainer
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import platform.relay.Passage

/**
 * One cell of the bank as the last sort laid it out: item [id] (0 none), its [marks] as the messages write them (c a copy, o an outline,
 * p moved by hand, m sent to another group or tab, and a gold line's g, a or b), and the [group], [run] and place there ([at]) a pin names. Only a cell that fills up a row where a tab was closed has no group.
 */
class Spot(var id: Int, var marks: String, val group: String = "", val run: String = "", val at: Int = 0) {
    /** Whether the item itself stands here, not a copy of it nor the outline of one the player never had. */
    val real get() = id > 0 && 'c' !in marks && 'o' !in marks
}

/** What the last sort put in one tab of the setup, by the tab's [key]; 0 the untabbed items. */
class Shelf(val key: Int, val spots: MutableList<Spot>)

/** What the world keeps of a player's bank sort. */
class BankState {
    /** What the setup screen shows, once they have looked at it. */
    var setup: Setup? = null
    /**
     * What they last pressed Sort on there: the bank stands by it, and the Sort button sorts by it; until then the button does what it does
     * without one. The same as [setup], but for what was changed on the screen since.
     */
    var saved: Setup? = null
    private var last = OWN_KEYS
    /** Which tab of the setup each tab of the bank (1-8) is, 0 none: Auto tabs' and the player's own. */
    val autoLinks = IntArray(BankSetups.TABS + 1)
    val ownLinks = IntArray(BankSetups.TABS + 1)
    fun links(setup: Setup?) = if (setup?.auto == true) autoLinks else ownLinks
    /** Those of the setup the bank stands by. */
    val links get() = links(saved ?: setup)
    /** Where the last sort put everything; null before the first and once it is undone. */
    var pattern: MutableList<Shelf>? = null
    /** What Clean up bank destroyed since the player logged in: it can be taken back. */
    val destroyed = ArrayList<Item>()
    /** The tab icons the last sort chose, not the player. */
    var icons: Set<Int> = emptySet()
    /** The setup before each of the last [BankSetups.STEPS] edits, for the screen's Undo; not saved. */
    val history = ArrayList<Setup>()
    val screen = BankSetupScreen.View()
    /** Whether the deposit under way makes a tab again that had emptied. */
    var remade = false

    fun nextKey(): Int = ++last

    /** A setup brought back from outside this state: no new tab takes the number of one of its own. */
    fun met(setup: Setup) { last = maxOf(last, (setup.autoTabs.tabs + setup.ownTabs.tabs).maxOfOrNull { it.key } ?: 0) }

    /** As for a player who never sorted, but for what Clean up bank can give back. */
    fun forget() {
        setup = null; saved = null; pattern = null
        autoLinks.fill(0); ownLinks.fill(0)
        icons = emptySet()
        history.clear()
    }

    /** Where the last sort put item [id] itself. */
    fun find(id: Int): Pair<Shelf, Spot>? = pattern?.firstNotNullOfOrNull { s -> s.spots.find { it.id == id && it.real }?.let { s to it } }

    fun toJson(): JSONObject = JSONObject().also { json ->
        json["v"] = 1
        setup?.let { json["setup"] = BankSetups.write(it) }
        json["saved"] = saved?.let { if (it === setup) true else BankSetups.write(it) } ?: false
        json["last"] = last
        json["autoLinks"] = JSONArray().apply { addAll(autoLinks.toList()) }
        json["ownLinks"] = JSONArray().apply { addAll(ownLinks.toList()) }
        pattern?.let { json["pattern"] = BankSetups.write(it) }
        json["icons"] = JSONArray().apply { addAll(icons) }
    }

    fun read(json: JSONObject) {
        val setup = BankSetups.setup(json["setup"] as? JSONObject ?: return)
        val saved = json["saved"].let { if (it is JSONObject) BankSetups.setup(it) else setup.takeIf { _ -> it == true } }
        val pattern = (json["pattern"] as? JSONArray)?.let(BankSetups::shelves)
        for ((name, links) in listOf("autoLinks" to autoLinks, "ownLinks" to ownLinks))
            (json[name] as JSONArray).take(links.size).forEachIndexed { i, key -> links[i] = (key as Number).toInt() }
        last = (json["last"] as Number).toInt()
        icons = (json["icons"] as? JSONArray).orEmpty().map { (it as Number).toInt() }.toSet()
        this.setup = setup
        this.saved = saved
        this.pattern = pattern
    }

    private companion object {
        /** The tabs players make are numbered from here, past every style's own. */
        const val OWN_KEYS = 1000
    }
}

/**
 * How a player's bank is sorted: their setup, the sort itself, and what follows from it. [BankPlan] says where everything goes;
 * here that is done to the bank, which only ever changes its order ([BankContainer.rearrange] takes nothing but its own items, each once).
 *
 * The sorted bank is sent as the pattern ([PATTERN]): every tab's cells in order, the empty ones and those of items that are
 * out of the bank too. It stays as the last sort made it: what is deposited later stands after it, and an item taken out keeps its cell. A move by hand
 * and a tab moved, closed or made by hand change it, and the setup with it, so the next sort leaves them as they are.
 */
object BankSetups {
    const val BANK = 762
    /** The Sort button. */
    const val SORT = BankSort.BUTTON
    const val TABS = 8
    const val STEPS = 40
    /** The hidden text that says where the sorted items stand. */
    const val PATTERN = 821
    /** Bit 0: this world has the setup screen; bit 1: a setup is saved; bit 2: the last sort can be undone; bit 3: it can put the bank back to the default. */
    const val VARP = 3511
    private const val ROW = 10
    private const val KEY = "academy:bank-setup"
    /** The bank before the last sort, as text: it goes along when the player changes servers, and ends with the login. */
    private const val BEFORE = "academy:bank-before-sort"
    private const val UNTABBED = BankContainer.TAB_SIZE - 1

    @JvmStatic fun of(player: Player): BankState = known(player) ?: BankState().also { player.setAttribute(KEY, it) }
    private fun known(player: Player?): BankState? = player?.getAttribute(KEY, null as BankState?)

    /** [player]'s state while their bank stands as a setup sorted it, else null: the bank is as it is without one. */
    fun sorted(player: Player): BankState? = known(player)?.takeIf { it.saved != null && it.pattern != null }

    /** Whether the player's own bank is on their screen. */
    fun open(player: Player) = player.interfaceManager.hasMainComponent(BANK) && !GroupStorage.shown(player)

    // ---- what the client is told

    @JvmStatic fun send(player: Player) { if (player.interfaceManager.hasMainComponent(BANK)) show(player) }

    /** As [send], for a bank that is just being opened. */
    fun show(player: Player) {
        val state = sorted(player)?.takeIf { !GroupStorage.shown(player) }
        sendString(player, state?.let { text(player, it) }.orEmpty(), BANK, PATTERN)
        setVarp(player, VARP, 1 or (if (known(player)?.saved != null) 2 else 0) or (if (undoable(player)) 4 else 0) or 8)
    }

    /** The pattern's shelves as the bank has them: each with its tab, the untabbed items last. */
    private fun shown(state: BankState): List<Pair<Int, Shelf>> {
        val shelves = state.pattern.orEmpty()
        return (1..TABS).mapNotNull { t -> shelves.find { it.key != 0 && it.key == state.links[t] }?.let { t to it } } + shelves.filter { it.key == 0 }.map { 0 to it }
    }

    fun text(player: Player, state: BankState): String = shown(state).joinToString("") { (tab, shelf) ->
        "Q~$tab~" + shelf.spots.joinToString(" ") { s -> (if (s.id > 0) s.id.toString() else "_") + s.marks.filter { it in "copm" } } + "|"
    } + BankSetupScreen.kits(player, state, state.saved, shown(state).flatMap { it.second.spots }.map { s -> s.id to s.group.takeIf { s.marks.any { it in "gab" } } })

    /** Cell [n] of the pattern as it was sent, with its shelf. */
    fun cell(state: BankState, n: Int): Pair<Shelf, Spot>? {
        var i = n
        for ((_, shelf) in shown(state)) { if (i in shelf.spots.indices) return shelf to shelf.spots[i]; i -= shelf.spots.size }
        return null
    }

    // ---- what is sorted

    /** Item [id]'s facts. */
    fun piece(player: Player, id: Int): Piece = BankFacts.of(id, player.bank.getAmount(id))

    /**
     * What a sort is asked about: each item of the bank (two stacks of one item, of different charges, count as one here), then what the
     * player has on them whose place is kept, and with Missing the outlines. Not [fresh]: only what the last sort placed, and [also].
     */
    fun pieces(player: Player, state: BankState, setup: Setup?, fresh: Boolean = true, also: Set<Int> = emptySet()): List<Piece> {
        val banked = LinkedHashMap<Int, Int>()
        for (item in PotionStore.view(player, player.bank.toArray())) if (item != null) banked.merge(item.id, item.amount) { a, b -> minOf(a.toLong() + b, Int.MAX_VALUE.toLong()).toInt() }
        val carried = (player.inventory.toArray() + player.equipment.toArray()).mapNotNull { it?.toUnnotedItem()?.id }.toSet()
        val families = carried.map(ItemFamily::of).toSet()
        val placed = LinkedHashSet<Int>().also { ids -> state.pattern?.forEach { shelf -> shelf.spots.forEach { if (it.real) ids.add(it.id) } } }
        val out = ArrayList<Piece>()
        for ((id, amount) in banked) if (fresh || id in placed || id in also) out += BankFacts.of(id, amount)
        for (id in placed) if (id !in banked && (!fresh || ItemFamily.of(id) in families)) out += BankFacts.of(id, 0)
        if (setup?.missing == true) {
            val has = out.map { it.id }.toSet()
            out += BankFacts.missing(out + carried.filter { it !in has }.map { BankFacts.of(it, 0) }).filter { it.id !in has }
        }
        return out.sortedWith(ALIKE) // what stands where never hangs on the order the bank had
    }

    private val ALIKE = compareBy<Piece>({ Piece.KINDS.indexOf(it.kind) }, { it.order }, { it.id })

    /** [style] as it comes, for the player's bank; each group once. */
    fun styled(player: Player, state: BankState, style: Int, was: Setup? = null): Setup = copy(BankPlan.style(style, pieces(player, state, was), was))

    /** The player's setup [was], made or brought up to date with the bank: Auto tabs' own tabs for what it holds, or the bank's own tabs. */
    fun prepare(player: Player, state: BankState, was: Setup? = state.setup): Setup {
        val bank = player.bank
        bank.tidy()
        val setup = was ?: styled(player, state, BankPlan.COMBAT).also {
            // the "new items" tab the bank makes by itself is no tab of the player's
            it.auto = used(bank) == 0 || used(bank) == 1 && bank.markedTab == 1 && !bank.isMarkChosen
            state.setup = it
        }
        if (!setup.laid) styled(player, state, setup.style, setup).autoTabs.let { made ->
            setup.autoTabs.tabs.clear(); setup.autoTabs.tabs.addAll(made.tabs)
            setup.autoTabs.free.clear(); setup.autoTabs.free.addAll(made.free)
        }
        if (!setup.auto) follow(player, state, setup)
        setup.moved.values.removeAll { it.startsWith(BankPlan.TAB) && it != BankPlan.TAB + 0 && (setup.autoTabs.tabs + setup.ownTabs.tabs).none { t -> it == BankPlan.TAB + t.key } }
        return setup
    }

    private fun used(bank: BankContainer) = (1..TABS).count { bank.getItemsInTab(it) > 0 }

    /** Whether a tab of the setup stays though it has no group: items were sent to it, or it was made on the screen just now. */
    fun stays(state: BankState, setup: Setup, tab: Tab) = tab.groups.isNotEmpty() || tab.key in state.screen.made || setup.moved.containsValue(BankPlan.TAB + tab.key)

    /** Auto tabs off: the bank's own tabs are the setup's, in the bank's order, with the groups they were given. */
    private fun follow(player: Player, state: BankState, setup: Setup) {
        val own = setup.ownTabs
        val links = state.ownLinks
        val count = used(player.bank)
        links.fill(0, count + 1)
        own.tabs.removeAll { it.key !in links && !stays(state, setup, it) }
        for (t in 1..count) if (own.tabs.none { it.key == links[t] }) {
            // one that Auto tabs made keeps its groups, or is the one of the player's own that has any of them; one that the saved setup knows keeps its number
            val auto = setup.autoTabs.tabs.find { it.key == state.autoLinks[t] }
            val tab = own.tabs.find { links[t] == 0 && it.key !in links && auto != null && it.groups.any(auto.groups::contains) }
                ?: Tab(links[t].takeIf { it != 0 } ?: state.nextKey(), 0, auto?.groups.orEmpty().filter { it in own.free }.toMutableList()).also { own.tabs.add(it); own.free.removeAll(it.groups) }
            links[t] = tab.key
        }
        inOrder(own, links)
        while (own.tabs.size > TABS) own.tabs.remove(own.tabs.last { it.key !in links }.also { own.free.addAll(it.groups) })
    }

    /** [tabs] as the bank has them; one the bank does not hold now stays behind the one before it. True when that moved any. */
    private fun inOrder(tabs: Tabs, links: IntArray): Boolean {
        val was = tabs.tabs.toList()
        val runs = arrayListOf(ArrayList<Tab>())
        for (tab in was) { if (tab.key in links) runs.add(ArrayList()); runs.last().add(tab) }
        val now = runs[0] + links.filter { it != 0 }.mapNotNull { key -> runs.drop(1).find { it[0].key == key } }.flatten()
        tabs.tabs.clear(); tabs.tabs.addAll(now)
        return was != now
    }

    /** Where everything goes by [setup]. */
    fun plan(player: Player, state: BankState, setup: Setup, pieces: List<Piece>): List<Section> {
        val bank = player.bank
        val links = state.links(setup)
        val now = HashMap<Int, Int>()
        for (slot in 0 until bank.itemCount()) bank.get(slot)?.let { now.putIfAbsent(it.id, links.getOrElse(bank.getTabByItemSlot(slot)) { 0 }) }
        state.pattern?.forEach { shelf -> shelf.spots.forEach { if (it.real) now.putIfAbsent(it.id, shelf.key) } }
        return BankPlan.plan(pieces, setup) { now[it.id] ?: 0 }
    }

    /** [cell]'s letters. */
    fun marks(cell: Cell, setup: Setup): String {
        val piece = cell.piece
        return (if (piece == null) "" else (if (cell.copy) "c" else "") + (if (piece.owned) "" else "o") +
            (if (cell.copy) "" else if (setup.pins.values.any { piece.id in it }) "p" else if (piece.id in setup.moved) "m" else "")) + (cell.edge ?: "")
    }

    private fun pattern(sections: List<Section>, setup: Setup): MutableList<Shelf> = sections.mapTo(ArrayList()) { section ->
        val spots = ArrayList<Spot>()
        for (block in section.blocks) {
            while (spots.size % ROW != 0) spots += spots.last().let { Spot(0, "", it.group, it.run, it.at + 1) } // the row's room goes on from its last item
            block.cells.mapTo(spots) { Spot(it.piece?.id ?: 0, marks(it, setup), it.group, it.run, it.at) }
        }
        Shelf(section.tab?.key ?: 0, spots)
    }

    // ---- the sort

    /** Sorts the whole bank by [by], which is saved with that; [view]: the tab looked at then, as far as there is one. */
    fun sort(player: Player, by: Setup? = of(player).setup, view: Int = 0): Boolean {
        val state = of(player)
        player.bank.tidy()
        val before = before(player, state)
        val setup = prepare(player, state, by)
        val sections = plan(player, state, setup, pieces(player, state, setup))
        if (!arrange(player, state, setup, sections, true, view)) return false
        player.setAttribute(BEFORE, before)
        state.saved = setup
        placed(player, state, sections)
        return true
    }

    /** The bank after a change by hand: what the last sort placed as the saved setup now has it, the rest where it is. */
    private fun again(player: Player, state: BankState, also: Set<Int>) {
        val setup = state.saved!!
        val sections = plan(player, state, setup, pieces(player, state, setup, false, also))
        if (arrange(player, state, setup, sections, false)) placed(player, state, sections) else send(player)
    }

    private fun placed(player: Player, state: BankState, sections: List<Section>) {
        state.pattern = pattern(sections, state.saved!!)
        val icons = sections.mapNotNull { s -> s.tab?.let { state.links.indexOf(it.key) to it.icon } }.filter { it.first > 0 && it.second > 0 }.toMap()
        state.icons = BankTabIcons.suggest(player, state.icons, icons)
        send(player)
    }

    /**
     * The bank put in the order of [sections]. An item they do not name stays in the tab it is in, at the end; after a [fresh] sort that is only one a
     * second stack stands beside. The mark for new items and the tab looked at ([view]; -1 the one it is) follow their tabs.
     */
    private fun arrange(player: Player, state: BankState, setup: Setup, sections: List<Section>, fresh: Boolean, view: Int = -1): Boolean {
        val bank = player.bank
        val links = state.links(setup)
        val count = bank.itemCount()
        val slots = (0 until count).groupByTo(LinkedHashMap()) { bank.get(it)?.id ?: 0 }
        fun key(tab: Int) = if (tab !in 1..TABS) 0 else links[tab].takeIf { it != 0 } ?: -tab
        val tabs = LinkedHashMap<Int, ArrayList<Int>>()
        tabs[0] = ArrayList()
        for (section in sections) {
            val here = tabs.getOrPut(section.tab?.key ?: 0) { ArrayList() }
            for (block in section.blocks) for (cell in block.cells) if (!cell.copy) cell.piece?.let { slots.remove(it.id) }?.let(here::addAll)
        }
        for (slot in slots.values.flatten().sorted()) {
            val key = key(bank.getTabByItemSlot(slot))
            (tabs[key] ?: if (fresh) tabs.getValue(0) else tabs.getOrPut(key) { ArrayList() }).add(slot)
        }
        val made = tabs.entries.filter { it.key != 0 && it.value.isNotEmpty() }
        val kept = made.take(TABS)
        fun now(tab: Int) = kept.indexOfFirst { it.key == key(tab) } + 1
        val marked = bank.markedTab
        val mark = when {
            marked in 1..TABS && now(marked) > 0 -> now(marked)
            setup.auto && (fresh || marked != 0) -> -1 // each group has its place: what has none goes to the end
            else -> minOf(marked, 0)
        }
        val looked = if (view < 0) now(bank.tabIndex) else if (view <= kept.size) view else 0
        val order = kept.flatMap { it.value } + tabs.getValue(0) + made.drop(TABS).flatMap { it.value }
        if (!bank.rearrange(order.toIntArray(), kept.map { it.value.size }.toIntArray(), mark, looked)) {
            log(BankSetups::class.java, Log.ERR, "${player.name}'s bank could not take its sorted order")
            return false
        }
        state.autoLinks.fill(0); state.ownLinks.fill(0)
        kept.forEachIndexed { i, (key, _) -> links[i + 1] = maxOf(key, 0) }
        return true
    }

    // ---- undoing it

    /** The bank and what it stands by, as text; [all]: with what only [reset] takes away, the tab icons the player chose and a setup never sorted by. */
    private fun before(player: Player, state: BankState, all: Boolean = false): String = JSONObject().also { json ->
        val bank = player.bank
        json["items"] = JSONArray().apply { for (slot in 0 until bank.itemCount()) add(bank.get(slot).idHash) }
        json["sizes"] = JSONArray().apply { for (t in 1..TABS) add(bank.getItemsInTab(t)) }
        json["autoLinks"] = JSONArray().apply { addAll(state.autoLinks.toList()) }
        json["ownLinks"] = JSONArray().apply { addAll(state.ownLinks.toList()) }
        json["mark"] = bank.markedTab; json["chosen"] = bank.isMarkChosen
        state.saved?.let { json["setup"] = write(it) }
        state.pattern?.let { json["pattern"] = write(it) }
        json["icons"] = JSONArray().apply { addAll(state.icons) }
        if (all) {
            json["chosenIcons"] = JSONArray().apply { addAll((BankTabIcons.chosen(player) - state.icons).sorted()) }
            state.setup?.takeIf { it !== state.saved }?.let { json["unsaved"] = write(it) }
        }
    }.toJSONString()

    fun undoable(player: Player) = player.getAttribute<String?>(BEFORE, null) != null

    /** The bank as it was before the last sort, for everything that is still there, and the setup it stood by; what came since goes to the end. */
    fun undo(player: Player): Boolean {
        val was = JSONParser().parse(player.getAttribute<String?>(BEFORE, null) ?: return false) as JSONObject
        player.removeAttribute(BEFORE)
        fun ints(name: String) = (was[name] as JSONArray).map { (it as Number).toInt() }
        val state = of(player)
        val bank = player.bank
        bank.tidy()
        // each item's slot now: the very one, else one of its kind (another charge), else a variant of it
        val hashes = ints("items")
        val left = (0 until bank.itemCount()).toCollection(LinkedHashSet())
        val slots = arrayOfNulls<Int>(hashes.size)
        for (same in listOf<(Item, Int) -> Boolean>({ item, hash -> item.idHash == hash }, { item, hash -> item.id == id(hash) }, { item, hash -> ItemFamily.same(item.id, id(hash)) }))
            hashes.forEachIndexed { i, hash -> if (slots[i] == null) left.find { same(bank.get(it), hash) }?.let { slots[i] = it; left.remove(it) } }
        var from = 0
        val tabs = ints("sizes").map { size -> slots.slice(from until from + size).filterNotNull().also { from += size } }
        val kept = (1..TABS).filter { tabs[it - 1].isNotEmpty() }
        val order = kept.flatMap { tabs[it - 1] } + slots.drop(from).filterNotNull() + left
        val mark = (was["mark"] as Number).toInt()
        if (!bank.rearrange(order.toIntArray(), kept.map { tabs[it - 1].size }.toIntArray(), if (mark > 0) kept.indexOf(mark) + 1 else mark, 0)) return false
        bank.isMarkChosen = was["chosen"] == true
        for ((name, links) in listOf("autoLinks" to state.autoLinks, "ownLinks" to state.ownLinks)) {
            val old = ints(name)
            links.fill(0)
            kept.forEachIndexed { i, t -> links[i + 1] = old[t] }
        }
        state.pattern = (was["pattern"] as? JSONArray)?.let(::shelves)
        (was["setup"] as? JSONObject)?.let(::setup)?.let { back ->
            if (state.setup?.let(::write) != write(back)) keep(state)
            state.setup = back; state.saved = back
            state.met(back)
        }
        (was["unsaved"] as? JSONObject)?.let(::setup)?.let { state.setup = it; state.met(it) }
        if ("chosenIcons" in was) BankTabIcons.choose(player, ints("chosenIcons").toSet())
        state.icons = BankTabIcons.suggest(player, state.icons, ints("icons").associateBy { icon -> (1..TABS).find { icon in BankTabIcons.items(player, it) } ?: 0 }.minus(0))
        send(player)
        return true
    }

    private fun id(hash: Int) = hash shr 16 and 0xFFFF

    /**
     * The bank as if the player had never changed how it is sorted: no setup, no tabs, no tab icons or tab for new items of their choosing, and
     * everything in one list in the order the Sort button gives without a setup. [undo] takes it back. False when it was so already.
     */
    fun reset(player: Player): Boolean {
        val state = of(player)
        val bank = player.bank
        bank.tidy()
        val was = before(player, state, true)
        val count = bank.itemCount()
        if (!bank.rearrange(IntArray(count) { it }, IntArray(0), 0, 0)) {
            log(BankSetups::class.java, Log.ERR, "${player.name}'s bank could not take its default order")
            return false
        }
        BankSort.sort(player, 0, count)
        state.forget()
        BankTabIcons.choose(player, emptySet())
        bank.refresh()
        val changed = before(player, state, true) != was
        if (changed) player.setAttribute(BEFORE, was) // else the last sort can still be undone
        send(player)
        return changed
    }

    // ---- what is banked later

    /**
     * The tab of the bank where a deposit of [id] goes by the setup: that of the cell kept for it, else its group's; -1 to the untabbed
     * items' end, 0 as without a setup (always, while the bank is not sorted by one). A cell kept for another variant of it, or outlining it, is its own from now on.
     */
    @JvmStatic fun tabFor(player: Player, id: Int): Int {
        val state = sorted(player) ?: return 0
        val setup = state.saved!!
        val bank = player.bank
        if (bank.getSlot(Item(id)) >= 0) return 0 // onto its own stack or placeholder
        val spots = state.pattern!!.flatMap { shelf -> shelf.spots.map { shelf to it } }
        val kept = state.find(id) ?: spots.find { it.second.id == id && 'o' in it.second.marks }
            ?: spots.find { (_, s) -> s.real && ItemFamily.same(s.id, id) && bank.getAmount(s.id) == 0 }
        if (kept != null) {
            val (shelf, spot) = kept
            if (spot.id != id || 'o' in spot.marks) became(player, spot.id, id)
            if (shelf.key == 0) return -1
            val tab = state.links.indexOf(shelf.key)
            if (tab > 0) return tab
            val next = used(bank) + 1
            if (next <= TABS && bank.freeSlot() >= 0 && setup.tabs.tabs.any { it.key == shelf.key }) { state.links[next] = shelf.key; state.remade = true; return next } // its tab had emptied: it is made again
        }
        if (bank.isMarkChosen) return if (bank.markedTab in 1..TABS && bank.getItemsInTab(bank.markedTab) > 0) bank.markedTab else 0
        val piece = piece(player, id)
        val home = BankPlan.groupOf(piece, setup, pieces(player, state, setup) + piece)
        val key = if (home.startsWith(BankPlan.TAB)) home.substring(1).toInt() else setup.tabs.tabs.find { home in it.groups }?.key ?: if (setup.auto) 0 else return 0
        return if (key == 0) -1 else maxOf(state.links.indexOf(key), 0)
    }

    /** Item [id] stands where [was] did: another variant of it that is out of the bank, or its outline. */
    @JvmStatic fun became(player: Player, was: Int, id: Int) {
        val state = sorted(player) ?: return
        if (was != id && state.find(id) != null) return // it has a cell of its own
        state.pattern!!.flatMap { it.spots }.filter { it.id == was }.forEach { it.id = id; it.marks = it.marks.replace("o", "") }
        for (setup in setOfNotNull(state.saved, state.setup)) { // where it was put by hand is where it is put
            for (pins in setup.pins.values) pins.remove(was)?.let { pins.putIfAbsent(id, it) }
            setup.moved.remove(was)?.let { setup.moved.putIfAbsent(id, it) }
        }
        send(player)
    }

    /** After a deposit: a tab [tabFor] made again goes where it stood among the others. */
    @JvmStatic fun settle(player: Player) {
        val state = sorted(player)?.takeIf { it.remade } ?: return
        state.remade = false
        val order = state.saved!!.tabs.tabs.map { it.key }
        val last = used(player.bank)
        val before = state.links.take(last).drop(1).indexOfFirst { it != 0 && order.indexOf(it) > order.indexOf(state.links[last]) } + 1
        if (before > 0) player.bank.moveTab(last, before) else send(player)
    }

    /**
     * The bank's tabs changed their numbers: tab t is [now]`[t]` (0: it is gone). The setup's tabs follow, and the pattern. [closed]: the
     * tab was closed by hand, its items among the untabbed ones: so are its groups from now on.
     */
    @JvmStatic fun renumbered(player: Player?, now: IntArray, closed: Boolean) {
        val state = known(player) ?: return
        val setup = state.setup ?: return
        if ((1..TABS).none { now[it] != it && (state.autoLinks[it] != 0 || state.ownLinks[it] != 0) }) return
        val gone = (1..TABS).filter { closed && now[it] == 0 }.map { state.links[it] }.filter { it != 0 }
        for (links in listOf(state.autoLinks, state.ownLinks)) {
            val was = links.copyOf()
            links.fill(0)
            for (t in 1..TABS) if (now[t] in 1..TABS) links[now[t]] = was[t]
        }
        val auto = (state.saved ?: setup).auto
        for (each in setOfNotNull(state.saved, setup)) {
            val tabs = if (auto) each.autoTabs else each.ownTabs
            val closing = tabs.tabs.filter { it.key in gone }
            tabs.tabs.removeAll(closing); closing.forEach { tabs.free.addAll(it.groups) }
            each.moved.values.removeAll { group -> gone.any { group == BankPlan.TAB + it } }
            if (inOrder(tabs, state.links) || closing.isNotEmpty()) { each.edited = true; if (auto) each.laid = true }
        }
        for (key in gone) {
            val shelves = state.pattern ?: continue
            val shelf = shelves.find { it.key == key } ?: continue
            val rest = shelves.find { it.key == 0 } ?: continue
            if (rest.spots.isNotEmpty()) while (rest.spots.size % ROW != 0) rest.spots += Spot(0, "")
            rest.spots += shelf.spots
            shelves.remove(shelf)
        }
        send(player!!)
    }

    // ---- moves by hand

    /** The setup before an edit, for Undo on the setup screen. */
    fun keep(state: BankState) {
        val setup = state.setup ?: return
        state.history += copy(setup)
        if (state.history.size > STEPS) state.history.removeAt(0)
    }

    /** The saved setup, about to change with the bank by hand: the screen shows it again, and its Undo brings back what was changed there. */
    private fun byHand(state: BankState): Setup {
        if (state.setup !== state.saved) { keep(state); state.setup = state.saved }
        keep(state)
        return state.saved!!
    }

    fun unpin(setup: Setup, id: Int) = setup.pins.values.forEach { it.remove(id) }

    /**
     * Item [id], laid out in [run] of tab [from], stays at [to] of tab [key] from now on. With Auto tabs off a group without a tab lies in
     * whichever tab it was put: an item sent into its part there belongs to that tab.
     */
    fun pin(setup: Setup, id: Int, run: String, from: Int, to: Spot, key: Int) {
        unpin(setup, id)
        if (from != key && !setup.auto && !to.group.startsWith(BankPlan.TAB) && setup.tabs.tabs.none { to.group in it.groups }) { setup.moved[id] = BankPlan.TAB + key; return }
        if (run != to.run || from != key) setup.moved[id] = to.group
        setup.pins.getOrPut(to.run) { HashMap() }[id] = to.at
    }

    private fun slotOf(player: Player, hash: Int) = (0 until player.bank.itemCount()).first { player.bank.get(it)?.idHash == hash }

    /** The bank's item in [slot] dropped on the pattern's cell [to] (in [shelf]): it stays there when sorted. */
    fun place(player: Player, state: BankState, slot: Int, shelf: Shelf, to: Spot) {
        val bank = player.bank
        val item = bank.get(slot) ?: return
        if (to.group.isEmpty() || to.id == item.id && to.real) return bank.refresh() // the client has moved it already
        val setup = byHand(state)
        val home = BankPlan.groupOf(piece(player, item.id), setup, pieces(player, state, setup))
        val run = state.find(item.id)?.second?.run ?: state.pattern!!.firstNotNullOfOrNull { s -> s.spots.find { it.group == home }?.run } ?: home
        var from = state.links.getOrElse(bank.getTabByItemSlot(slot)) { 0 }
        if (from != shelf.key && !setup.auto && !to.group.startsWith(BankPlan.TAB) && setup.tabs.tabs.none { to.group in it.groups }) {
            bank.moveToTab(slot, state.links.indexOf(shelf.key).takeIf { it > 0 && shelf.key != 0 } ?: UNTABBED)
            from = shelf.key
        }
        pin(setup, item.id, run, from, to, shelf.key)
        setup.edited = true
        again(player, state, setOf(item.id))
        BankSetupScreen.say(player, "${item.name} stays there when you sort. Right-click it to undo that.")
    }

    /** The bank's item in [slot] dropped on the button of tab [tab] ([UNTABBED]: View all): it goes there, and belongs there from now on. */
    private fun toTab(player: Player, state: BankState, slot: Int, tab: Int) {
        val bank = player.bank
        val item = bank.get(slot) ?: return
        if (tab != UNTABBED && used(bank) == TABS && bank.getItemsInTab(tab) == 0) return bank.refresh() // there is no ninth
        val setup = byHand(state)
        bank.moveToTab(slot, tab)
        val at = bank.getTabByItemSlot(slotOf(player, item.idHash))
        if (at in 1..TABS && setup.tabs.tabs.none { it.key == state.links[at] }) { // a tab of its own, by "+"
            val made = Tab(state.links[at].takeIf { it != 0 } ?: state.nextKey())
            setup.tabs.tabs.add((setup.tabs.tabs.indexOfFirst { it.key == state.links[at - 1] && it.key != 0 } + 1).takeIf { it > 0 } ?: setup.tabs.tabs.size, made)
            state.links[at] = made.key
            if (setup.auto) setup.laid = true
        }
        val key = state.links.getOrElse(at) { 0 }
        unpin(setup, item.id); setup.moved.remove(item.id)
        val home = BankPlan.groupOf(piece(player, item.id), setup, pieces(player, state, setup))
        if ((setup.tabs.tabs.find { home in it.groups }?.key ?: if (setup.auto) 0 else key) != key) setup.moved[item.id] = BankPlan.TAB + key
        setup.edited = true
        again(player, state, setOf(item.id))
        BankSetupScreen.say(player, if (key == 0) "${item.name} now stays outside the tabs." else "${item.name} now always goes to tab ${state.links.indexOf(key)}.")
    }

    /** "Let Sort place it": [id] is where it would be if it had never been moved. */
    fun release(player: Player, state: BankState, id: Int) {
        val setup = byHand(state)
        unpin(setup, id); setup.moved.remove(id)
        setup.edited = true
        again(player, state, setOf(id))
    }

    /** Items [gone] from the bank for good leave the sorted bank with their cells, or are [back] in their place. */
    fun changed(player: Player, gone: Set<Int> = emptySet(), back: Set<Int> = emptySet()) {
        val state = sorted(player) ?: return
        val left = gone.filter { player.bank.getAmount(it) == 0 }.toSet()
        for (shelf in state.pattern!!) for (spot in shelf.spots) if (spot.id in left) { spot.id = 0; spot.marks = spot.marks.filter { it in "gab" } }
        again(player, state, back)
    }

    /** A drag of the bank's item in [slot] onto the grid ([component] 73, a slot), the pattern's cells or a tab's button. False: the bank does as it does without a setup. */
    @JvmStatic fun drag(player: Player, slot: Int, component: Int, to: Int): Boolean {
        val state = sorted(player) ?: return false
        val tab = BankContainer.getArrayIndex(component)
        when {
            component == BankSetupScreen.CELLS -> cell(state, to)?.let { (shelf, spot) -> place(player, state, slot, shelf, spot) } ?: player.bank.refresh()
            component == GRID -> state.find(player.bank.get(to)?.id ?: return false)?.let { (shelf, spot) -> place(player, state, slot, shelf, spot) } ?: return false
            tab > 0 -> toTab(player, state, slot, tab)
            else -> return false
        }
        return true
    }
    private const val GRID = 73

    // ---- saved

    private fun ints(of: Any?) = (of as JSONArray).map { (it as Number).toInt() }

    private fun write(tabs: Tabs) = JSONObject().also { json ->
        json["tabs"] = JSONArray().apply { tabs.tabs.forEach { t -> add(JSONObject().also { it["key"] = t.key; it["icon"] = t.icon; it["groups"] = t.groups.joinToString(" ") }) } }
        json["free"] = tabs.free.joinToString(" ")
    }

    fun write(setup: Setup): JSONObject = JSONObject().also { json ->
        json["style"] = setup.style; json["auto"] = setup.auto; json["missing"] = setup.missing; json["edited"] = setup.edited; json["laid"] = setup.laid
        json["autoTabs"] = write(setup.autoTabs); json["ownTabs"] = write(setup.ownTabs)
        json["layout"] = JSONObject(setup.layout); json["turned"] = setup.turned.joinToString(" "); json["gold"] = JSONObject(setup.gold)
        json["moved"] = JSONObject().apply { setup.moved.forEach { (id, group) -> put(id.toString(), group) } }
        json["pins"] = JSONObject().apply { setup.pins.forEach { (run, pins) -> if (pins.isNotEmpty()) put(run, JSONObject().apply { pins.forEach { (id, at) -> put(id.toString(), at) } }) } }
    }

    /** A saved setup; whatever else it holds, each group of its style is in it once, and no other. */
    fun setup(json: JSONObject): Setup {
        val style = (json["style"] as Number).toInt()
        require(style in 0..3) { "style $style" }
        val groups = BankPlan.groups(style).map { it.key }
        fun words(of: Any?) = of.toString().split(' ').filter { it.isNotEmpty() }
        fun tabs(of: Any?): Tabs {
            val left = groups.toMutableList()
            fun known(of: Any?) = words(of).filterTo(ArrayList()) { left.remove(it) }
            val tabs = ((of as JSONObject)["tabs"] as JSONArray).take(TABS).map { it as JSONObject }.mapTo(ArrayList()) { Tab((it["key"] as Number).toInt(), (it["icon"] as Number).toInt(), known(it["groups"])) }
            return Tabs(tabs, known(of["free"]).also { it.addAll(left) })
        }
        return Setup(style, json["auto"] == true, json["missing"] == true, json["edited"] == true, tabs(json["autoTabs"]), tabs(json["ownTabs"]), laid = json["laid"] == true).also { s ->
            (json["layout"] as JSONObject).forEach { (k, v) -> s.layout[k.toString()] = (v as Number).toInt() }
            s.turned += words(json["turned"])
            (json["gold"] as JSONObject).forEach { (k, v) -> s.gold[k.toString()] = v == true }
            (json["moved"] as JSONObject).forEach { (k, v) -> s.moved[k.toString().toInt()] = v.toString() }
            (json["pins"] as JSONObject).forEach { (run, pins) -> s.pins[run.toString()] = HashMap<Int, Int>().also { of -> (pins as JSONObject).forEach { (id, at) -> of[id.toString().toInt()] = (at as Number).toInt().coerceIn(0, BankContainer.SIZE * 2) } } }
        }
    }

    fun copy(setup: Setup): Setup = setup(write(setup))

    /** The pattern as text, a word a cell: the item and its marks, its group and run (numbers in the shelf's own list) and its place there. */
    fun write(pattern: List<Shelf>): JSONArray = JSONArray().apply {
        for (shelf in pattern) add(JSONObject().also { json ->
            val names = shelf.spots.flatMap { listOf(it.group, it.run) }.distinct()
            json["key"] = shelf.key
            json["groups"] = names.joinToString(",")
            json["cells"] = shelf.spots.joinToString(" ") { if (it.group.isEmpty()) "_" else "${it.id}${it.marks}.${names.indexOf(it.group)}.${names.indexOf(it.run)}.${it.at}" }
        })
    }

    fun shelves(json: JSONArray): MutableList<Shelf> = json.mapTo(ArrayList()) { s ->
        val shelf = s as JSONObject
        val names = shelf["groups"].toString().split(',')
        Shelf((shelf["key"] as Number).toInt(), shelf["cells"].toString().split(' ').filter { it.isNotEmpty() }.mapTo(ArrayList()) { word ->
            if (word == "_") Spot(0, "") else word.split('.').let { (item, group, run, at) ->
                val id = item.takeWhile(Char::isDigit)
                Spot(id.toInt(), item.substring(id.length), names[group.toInt()], names[run.toInt()], at.toInt())
            }
        })
    }

    /** The Sort button: the player's setup once one is saved, else the order the bank has without one. */
    fun click(player: Player) {
        if (!open(player)) return
        val state = of(player)
        val setup = state.saved ?: return BankSort.click(player)
        val view = player.bank.tabIndex
        BankSetupScreen.leave(player)
        if (sort(player, setup, if (view in 1..TABS) view else 0)) BankSetupScreen.say(player, "Sorted your way: ${BankSetupScreen.STYLES[setup.style]}${if (setup.edited) ", with your changes." else "."}")
    }

    /** What is saved: the sort, and what was destroyed. */
    fun save(player: Player): JSONObject? = known(player)?.takeIf { it.setup != null || it.destroyed.isNotEmpty() }?.let { state ->
        state.toJson().also { json -> json["destroyed"] = JSONArray().apply { state.destroyed.forEach { add(JSONArray().apply { add(it.id); add(it.amount); add(it.charge) }) } } }
    }

    fun load(player: Player, json: JSONObject) {
        val state = try { BankState().also { it.read(json) } } catch (e: Exception) {
            log(BankSetups::class.java, Log.WARN, "${player.name}'s bank setup can't be read ($e): they have none")
            BankState()
        }
        if (Passage.mutes(player)) (json["destroyed"] as? JSONArray)?.forEach { item -> runCatching { ints(item).let { (id, amount, charge) -> Item(id, amount, charge) } }.onSuccess { state.destroyed += it } }
        player.setAttribute(KEY, state)
    }
}

/**
 * The sort under "academyBankSetup" in the player's save. What Clean up bank destroyed is with it for one who changes servers while
 * they play: at a login it is gone for good.
 */
class BankSetupsSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) { BankSetups.save(player)?.let { save["academyBankSetup"] = it } }
    override fun parsePlayer(player: Player, data: JSONObject) { (data["academyBankSetup"] as? JSONObject)?.let { BankSetups.load(player, it) } }
}

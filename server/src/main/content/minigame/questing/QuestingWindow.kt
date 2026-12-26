package content.minigame.questing

import core.api.LoginListener
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.setInterfaceText
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location

/**
 * The Questing world's windows (mockups b, c1, c2, e, e2, f, f2), one interface (530's unused 767) that the client lays
 * out page by page (the client's rt4.AcademyQuesting) from two texts the world sends: HEAD, the page and its header fields
 * ("|" between fields), and DATA, its rows ("~" between rows, "|" between a row's fields, the row's kind first). Clicks
 * come back on the components below. The pages:
 *  - SELECT (b): the quest list by length with your best and the record, the selected quest's current run, best, record
 *    and trophy times, Set Up Speedrun and Leaderboard, the points with Info and Reward Shop. It opens at login.
 *  - STANDARD (c1), OPEN (c2): kit select; Open edits a draft loadout (search, add, wear, remove) on Standard's stats,
 *    loads and saves builds (QuestingBuilds), and Start run sets the run up (Questing.start).
 *  - BOARD (e): a quest's board by category or bracket, filtered to people or agents, with what the top 10 carry and your
 *    places; a row's View kit opens RUN (e2), its Copy kit saves the kit to your builds (a full list replaces the build
 *    picked on the Open page). Also opened by Read on the noticeboard in Varrock Square.
 *  - SHOP (f, f2): the reward shop's two tabs (QuestingShop); Eliza in Varrock Square opens it on both worlds.
 * The quest tab's speedrun list on this world (the client's rt4.AcademyDiary) is sent to 274 ([QUEST_TAB]).
 */
object QuestingWindow {
    const val IFACE = 767
    const val CLOSE = 1
    const val HEAD = 2
    const val DATA = 3
    const val TAB = 220 // 220..223
    const val FILTER = 224 // 224..226: All, People, Agents
    const val INFO = 230
    const val SHOP = 231
    const val SETUP = 232
    const val BOARD = 233
    const val START = 234
    const val BACK = 235
    const val LOAD = 236
    const val SAVE = 237
    const val COPY = 238
    const val SEARCH = 239
    /** Quest select in a run: Abandon run, which asks Reset or Abandon as OSRS's Abandon Speedrun does. */
    const val ABANDON = 240
    const val ROW = 300 // 300..499: a quest, a board row, a build, a shop cell
    const val WORN = 500 // 500..513: a worn slot by equipment slot
    const val CARRIED = 520 // 520..547
    const val RESULT = 550 // 550..557: an item search's results
    /** The quest tab's speedrun list (274, after the client's AcademyDiary's own components) and its foot. */
    const val QUEST_TAB_IFACE = 274
    const val QUEST_TAB = 260
    /** The speedrun list's click on 274: the speedrun menu (quest select). */
    const val QUEST_TAB_MENU = 261
    /** The client's Speedrun orb (the client's AcademyQuestingOrb): a click on the window pane (746, or 548 fixed) at
     *  this child, which no pane has, so it holds whatever page the quest tab shows. */
    const val ORB = 900

    const val SELECT = 0
    const val STANDARD = 1
    const val OPEN = 2
    const val BOARD_PAGE = 3
    const val RUN = 4
    const val SHOP_PAGE = 5

    val LENGTHS = listOf("Very Short", "Short", "Medium", "Long", "Very Long")
    val BOARD_TABS = listOf(Kits.STANDARD to null, Kits.OPEN to "100k", Kits.OPEN to "1m", Kits.OPEN to "any")
    val FILTERS = listOf<Set<String>?>(null, setOf("player", "copilot"), setOf("resident", "rl"))
    const val RESULTS = 4

    /** The IF button packets of a component's ops 1-5. */
    private val OPS = mapOf(155 to 1, 196 to 2, 124 to 3, 199 to 4, 234 to 5)

    /** Varrock Square on Questing: the noticeboard (530's loc 4642, Read) and Eliza (NPC 8729, OSRS's spot). */
    const val NOTICEBOARD = 4642
    val NOTICEBOARD_AT = Location(3222, 3430, 0)
    private val noticeboard = java.util.concurrent.atomic.AtomicBoolean()

    /** The square's noticeboard, put down once its region is loaded (the first login; added at startup it never showed). Every
     *  530 noticeboard (962, 4642, 9694, 11755) is a wall decoration, its one model of shape 4: put down as a shape-10 loc
     *  it had no model to draw, and the client showed nothing. */
    fun noticeboard() {
        if (Questing.on && noticeboard.compareAndSet(false, true)) SceneryBuilder.add(Scenery(NOTICEBOARD, NOTICEBOARD_AT, 4, 2))
    }
    const val ELIZA = 8729

    class State {
        var page = SELECT
        var quest: String = "Cook's Assistant"
        var category = 0
        var tab = 0
        var filter = 0
        var shopTab = QuestingShop.SPEEDRUN
        var viewing: Long = -1
        var draft = QuestingBuilds.Kit(emptyList(), emptyList())
        var build = 0
        var search = ""
        var results: List<Int> = emptyList()
        var board: List<Map<String, Any?>> = emptyList()
        var shopCells: List<QuestingShop.Entry> = emptyList()
        /** The balance and each cell's status as the page shows them. */
        var shopBalance = 0
        var shopStatus: List<String> = emptyList()
        /** The window was opened on quest select (the orb, the quest tab, a login): Close on another page goes back to it. */
        var menu = false
    }

    private const val ATTR = "academy:questing-window"
    fun state(p: Player): State = p.getAttribute<State>(ATTR, null) ?: State().also { p.setAttribute(ATTR, it) }

    /** The quests with a Standard kit, grouped by length and named in order. */
    fun quests(): List<Kit> = Kits.standard().values.sortedWith(compareBy({ LENGTHS.indexOf(it.length).let { i -> if (i < 0) 2 else i } }, { it.quest.questName }))

    private fun time(ticks: Int?) = ticks?.let { QuestingBuilds.time(it) } ?: "-"
    private fun short(ticks: Int) = QuestingBuilds.time(ticks).substringBefore('.')
    private fun n(v: Number) = "%,d".format(v.toLong())

    fun open(p: Player, page: Int) {
        val s = state(p)
        s.page = page
        s.menu = page == SELECT
        if (p.interfaceManager.opened?.id != IFACE) p.interfaceManager.open(Component(IFACE))
        refresh(p)
    }

    /** Sends the page's texts. */
    fun refresh(p: Player) {
        val (head, data) = texts(p)
        setInterfaceText(p, data.joinToString("~"), IFACE, DATA)
        setInterfaceText(p, head, IFACE, HEAD) // last: the client lays out when HEAD changes
    }

    /** The page's HEAD and DATA rows. */
    fun texts(p: Player): Pair<String, List<String>> {
        val s = state(p)
        return try {
            when (s.page) {
                STANDARD -> standard(p, s)
                OPEN -> open(p, s)
                BOARD_PAGE -> board(p, s)
                RUN -> run(p, s)
                SHOP_PAGE -> shop(p, s)
                else -> select(p, s)
            }
        } catch (e: IllegalStateException) { // no account database on this world
            "${s.page}|${s.quest}" to emptyList()
        }
    }

    private fun String.clean() = replace("|", "/").replace("~", "-")
    private fun row(vararg f: Any?) = f.joinToString("|") { it?.toString()?.clean() ?: "" }

    // ---- SELECT (b) ----
    private fun select(p: Player, s: State): Pair<String, List<String>> {
        val account = Questing.key(p)
        val cat = if (s.category == 0) Kits.STANDARD else Kits.OPEN
        val bests = QuestingStore.bests(account, cat)
        val records = QuestingStore.records(cat)
        val rows = ArrayList<String>()
        var group = ""
        for (k in quests()) {
            if (k.length != group) { group = k.length; rows.add(row("H", group)) }
            val name = k.quest.questName
            rows.add(row("Q", name, time(bests[name]), time(records[name]?.second), if (bests[name] != null) 1 else 0, if (name == s.quest) 1 else 0))
        }
        val q = s.quest
        // the run going, whichever quest is picked: its time, and the quest it is of (the page offers Abandon run for it)
        val run = Questing.runs[account]
        val pb = bests[q]
        val place = pb?.let { QuestingStore.place(account, q, cat, null) }
        val wr = records[q]
        val trophies = QuestingStore.trophies(q)
        val met = trophies?.withIndex()?.sumOf { (i, t) -> if (pb != null && pb <= t) 1 shl i else 0 } ?: 0
        val head = row(SELECT, q, s.category, n(QuestingStore.balance(account)), run?.let { time(it.ticks()) } ?: "-",
            time(pb), pb?.let { "${n(it)} ticks${place?.let { (r, of) -> ", #$r of $of" } ?: ""}" } ?: "",
            time(wr?.second), wr?.let { "${QuestingBuilds.display(it.first)}, ${n(it.second)} ticks" } ?: "",
            trophies?.joinToString(",") { short(it) } ?: "", met, if (trophies == null) "Trophy times are set after two weeks of runs." else "",
            run?.kit?.quest?.questName ?: "")
        return head to rows
    }

    private fun questTabRows(p: Player): String {
        val bests = QuestingStore.bests(Questing.key(p), Kits.STANDARD)
        var group = ""
        val rows = ArrayList<String>()
        for (k in quests()) {
            if (k.length != group) { group = k.length; rows.add(row("H", group)) }
            rows.add(row("Q", k.quest.questName, if (bests[k.quest.questName] != null) 1 else 0, if (k.quest.questName == state(p).quest) 1 else 0))
        }
        val tiers = QuestingShop.trophies(Questing.key(p))
        val got = tiers.count { it.toGo == 0 }
        rows.add(row("F", "Questing Points: ${n(QuestingStore.balance(Questing.key(p)))}", "Trophies: $got of ${tiers.size}"))
        return rows.joinToString("~")
    }

    /** The quest tab's speedrun list (274's QUEST_TAB), on the Questing world. */
    fun questTab(p: Player) {
        if (!Questing.on) return
        try { setInterfaceText(p, questTabRows(p), QUEST_TAB_IFACE, QUEST_TAB) } catch (e: IllegalStateException) { }
    }

    // ---- STANDARD (c1) ----
    /** The order the kit select lists levels in (mockup c1): the combat skills, then the skilling ones by the skills tab. */
    private val STAT_ORDER = listOf("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic", "Agility", "Mining", "Smithing",
        "Firemaking", "Woodcutting", "Crafting", "Herblore", "Fishing", "Thieving", "Cooking", "Fletching", "Runecrafting", "Slayer", "Farming",
        "Construction", "Hunter", "Summoning")
    private fun statRows(kit: Kit) = kit.stats.entries.sortedBy { STAT_ORDER.indexOf(it.key).let { i -> if (i < 0) 99 else i } }.map { row("S", it.key, it.value) }

    private fun standard(p: Player, s: State): Pair<String, List<String>> {
        val kit = Kits.standard(Kits.quest(s.quest))
        val rows = ArrayList(statRows(kit))
        kit.inventory.forEach { rows.add(row("I", it.id, it.amount, it.name)) }
        kit.worn.forEach { rows.add(row("I", it.id, it.amount, "${it.name} (worn)")) }
        val points = Kits.questPoints(kit.runQuests)
        val guide = platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(kit.quest), p.username)
        @Suppress("UNCHECKED_CAST")
        val steps = guide?.get("steps") as? List<Map<String, Any?>>
        // the guide's first step in its order, past its recovery steps (Dragon Slayer's order opens with leaving Melzar's Maze)
        val first = (guide?.get("order") as? List<*>)?.mapNotNull { id -> steps?.firstOrNull { it["id"] == id } }?.firstOrNull { it["kind"] != "recovery" }
            ?: steps?.firstOrNull { it["kind"] != "recovery" }
        val start = (first?.get("target") as? Map<*, *>)?.get("name")
        val unlocks = listOf("Quest points: $points",
            if (kit.quests.isEmpty()) "No other quest needed" else "Every quest ${kit.quest.questName} needs: done",
            "Every other quest: not started",
            "Starts at ${start ?: "the quest's start"}: timer runs at once")
        val bank = kit.bank.joinToString(", ") { "+${n(it.amount)} ${it.name.lowercase()}${if (it.amount > 1 && !it.name.endsWith("s")) "s" else ""}" }.let { if (it.isEmpty()) "" else "$it in the bank" }
        return row(STANDARD, s.quest, unlocks.joinToString("^"), bank, if (kit.derived) "derived" else "") to rows
    }

    // ---- OPEN (c2) ----
    /** Why the kit's stats or quests can't use [id] (red in the window), or null. */
    fun refusal(kit: Kit, id: Int): String? {
        val def = ItemDefinition.forId(id)
        val needs = def.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS) ?: emptyMap()
        val level = { skill: Int -> kit.stats.entries.firstOrNull { it.key.equals(Skills.SKILL_NAME[skill], true) }?.value ?: if (skill == Skills.HITPOINTS) 10 else 1 }
        return needs.entries.firstOrNull { (sk, l) -> sk in Skills.SKILL_NAME.indices && level(sk) < l }?.let { (sk, l) -> "needs ${Skills.SKILL_NAME[sk]} $l" }
    }

    private fun draftKit(s: State): Kit? = try { Kits.open(Kits.quest(s.quest), s.draft.worn(), s.draft.carried()) } catch (e: IllegalArgumentException) { null }

    private fun open(p: Player, s: State): Pair<String, List<String>> {
        val std = Kits.standard(Kits.quest(s.quest))
        val rows = ArrayList(statRows(std))
        for (it in s.draft.worn) rows.add(row("W", it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1), it.id, it.amount))
        for (it in s.draft.inventory) rows.add(row("C", it.id, it.amount, if (refusal(std, it.id) != null) 1 else 0))
        for (b in QuestingBuilds.list(Questing.key(p), s.quest)) {
            val k = try { Kits.open(Kits.quest(s.quest), b.kit.worn(), b.kit.carried()) } catch (e: IllegalArgumentException) { null }
            rows.add(row("B", b.slot, b.name, k?.let { Kits.label(it.bracket) } ?: "-", k?.let { value(it.value) } ?: "-", if (b.slot == s.build) 1 else 0))
        }
        for (id in s.results) rows.add(row("R", id, n(platform.market.Prices.worth(listOf(id to 1))), if (refusal(std, id) != null) 1 else 0, refusal(std, id) ?: ""))
        val kit = draftKit(s)
        return row(OPEN, s.quest, kit?.let { n(it.value) } ?: "-", kit?.let { "Open ${Kits.label(it.bracket)}" } ?: "-", s.search) to rows
    }

    private fun value(v: Long) = when {
        v >= 1_000_000 -> "%.1fM".format(v / 1_000_000.0)
        v >= 1_000 -> "${v / 1000}k"
        else -> v.toString()
    }

    // ---- BOARD (e) ----
    private fun kind(source: String?) = when (source) { "rl" -> "RL"; "resident" -> "resident"; "copilot" -> "co-pilot"; else -> "" }

    private fun board(p: Player, s: State): Pair<String, List<String>> {
        val (cat, bracket) = BOARD_TABS[s.tab]
        val all = QuestingStore.board(s.quest, cat, bracket, null, 100)
        val shown = all.filter { r -> FILTERS[s.filter]?.contains(r["source"]) ?: true }
        s.board = shown
        val me = Questing.key(p)
        val rows = ArrayList<String>()
        for ((i, r) in shown.withIndex()) {
            val kit = r["kit"] as? Map<*, *>
            val ids = ((kit?.get("worn") as? List<*>).orEmpty() + (kit?.get("inventory") as? List<*>).orEmpty())
                .mapNotNull { (it as? Map<*, *>)?.get("id") }.distinct().take(4)
            val ticks = (r["ticks"] as Number).toInt()
            val tag = listOfNotNull(kind(r["source"]?.toString()).takeIf { it.isNotEmpty() }, "multi".takeIf { QuestingStore.multi(r) }).joinToString(", ")
            rows.add(row("L", r["rank"] ?: "-", QuestingBuilds.display(r["account"].toString()), tag, n(ticks), time(ticks),
                value((r["kit_value"] as Number).toLong()), ids.joinToString(","), if (r["account"] == me) 1 else 0))
        }
        val top = shown.take(10)
        top.flatMap { r -> ((r["kit"] as? Map<*, *>)?.let { (it["worn"] as? List<*>).orEmpty() + (it["inventory"] as? List<*>).orEmpty() }.orEmpty())
            .mapNotNull { (it as? Map<*, *>)?.get("id")?.toString() }.distinct() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6).forEach { rows.add(row("T", it.key, "${it.value} of ${top.size}")) }
        for ((label, c) in listOf("Open <= 100k" to (Kits.OPEN to "100k"), "Open <= 1M" to (Kits.OPEN to "1m"), "Standard" to (Kits.STANDARD to null))) {
            QuestingStore.place(me, s.quest, c.first, c.second)?.let { (r, of) -> rows.add(row("Y", label, "#$r of $of")) }
        }
        return row(BOARD_PAGE, s.quest, s.tab, s.filter) to rows
    }

    // ---- RUN (e2) ----
    private fun run(p: Player, s: State): Pair<String, List<String>> {
        val r = QuestingStore.run(s.viewing) ?: return row(RUN, "No such run", "", "") to emptyList()
        val quest = r["quest"].toString()
        val std = Kits.standard(Kits.quest(quest))
        val rows = ArrayList(statRows(std))
        val kit = QuestingBuilds.kit(r["kit"] as? Map<*, *>)
        for (it in kit.worn) rows.add(row("W", it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1), it.id, it.amount))
        for (it in kit.inventory) rows.add(row("C", it.id, it.amount, 0))
        val ticks = (r["ticks"] as Number).toInt()
        val cat = r["category"].toString()
        val bracket = r["bracket"]?.toString()?.takeIf { it.isNotEmpty() }
        val label = if (cat == Kits.OPEN) "Open ${Kits.label(bracket ?: "any")}" else "Standard"
        val place = QuestingStore.place(r["account"].toString(), quest, cat, bracket)
        val splits = (r["splits"] as? List<*>)?.size ?: 0
        val date = java.time.Instant.ofEpochMilli((r["finished"] as Number).toLong()).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        val runner = QuestingBuilds.display(r["account"].toString())
        val value = (r["kit_value"] as Number).toLong()
        for ((a, b) in listOf("Runner" to runner, "Rank" to (place?.let { "#${it.first} of ${it.second}" } ?: "-"), "Time" to time(ticks),
            "Ticks" to n(ticks), "Splits" to splits.toString(), "Ran on" to "${date.dayOfMonth} ${date.month.name.lowercase().replaceFirstChar { it.uppercase() }}",
            "Guide" to (r["guide"]?.toString() ?: "none"), "Kit value" to n(value))) rows.add(row("K", a, b))
        rows.add(row("V", n(value), label))
        return row(RUN, "$runner's kit: $quest", place?.let { "#${it.first} in $label" } ?: label, "${time(ticks)}   ${n(ticks)} ticks") to rows
    }

    // ---- SHOP (f, f2) ----
    private fun shop(p: Player, s: State): Pair<String, List<String>> {
        val account = Questing.key(p)
        val owned = QuestingShop.owned(p)
        val balance = QuestingStore.balance(account)
        val tiers = QuestingShop.trophies(account)
        val rows = ArrayList<String>()
        val cells = ArrayList<QuestingShop.Entry>()
        fun colour(text: String, price: Int) = when { text == "Owned" || text == "Claim" -> "g"; text.endsWith("to go") -> "w"; price > balance -> "r"; else -> "y" }
        if (s.shopTab == QuestingShop.SPEEDRUN) {
            val entries = QuestingShop.SPEEDRUN_ENTRIES
            fun band(e: QuestingShop.Entry) {
                val st = QuestingShop.status(owned, e, balance)
                val sub = if (st == "Owned") "Owned" else "%,d, %s".format(e.price, e.sub)
                rows.add(row("N", e.name, sub, if (st == "Owned") "g" else "y", e.items.joinToString(";") { "$it::" }))
                e.items.forEach { cells.add(e) }
            }
            // the mockup's order: the outfits, the single rewards, the Questing cape, the trophies
            entries.filter { it.id.startsWith("adventurer") }.forEach(::band)
            val singles = entries.filter { it.tier < 0 && it.items.size == 1 }
            if (singles.isNotEmpty()) {
                rows.add(row("N", "Speedrun", "each", "y", singles.joinToString(";") { e -> val st = QuestingShop.status(owned, e, balance); "${e.items[0]}:$st:${colour(st, e.price)}" }))
                singles.forEach { cells.add(it) }
            }
            entries.filter { it.id == "questing-cape" }.forEach(::band)
            val trophies = entries.filter { it.tier >= 0 }
            rows.add(row("N", "Trophies", "free, by tier", "y", trophies.joinToString(";") { e -> val st = QuestingShop.status(owned, e, balance, tiers); "${e.items[0]}:$st:${colour(st, 0)}" }))
            trophies.forEach { cells.add(it) }
        } else {
            for ((year, entries) in QuestingShop.HOLIDAY_ENTRIES.groupBy { QuestingShop.tierYear(it.items[0]) }.toSortedMap(compareByDescending { it })) {
                val price = entries[0].price
                rows.add(row("N", year, "${n(price)} each", "y", entries.joinToString(";") { e -> val st = QuestingShop.status(owned, e, balance); "${e.items[0]}:$st:${colour(st, e.price)}" }))
                cells.addAll(entries)
            }
            val rares = QuestingShop.RARE_ENTRIES
            rows.add(row("N", "Rares", "1,500", "y", rares.joinToString(";") { e -> val st = QuestingShop.status(owned, e, balance); "${e.items[0]}:$st:${colour(st, e.price)}" }))
            cells.addAll(rares)
        }
        s.shopCells = cells
        s.shopBalance = balance
        s.shopStatus = cells.map { QuestingShop.status(owned, it, balance, tiers) }
        val subtitle = if (s.shopTab == QuestingShop.SPEEDRUN) "Speedrun rewards, earned here." else "Every holiday item, earned here."
        return row(SHOP_PAGE, s.shopTab, n(balance), subtitle) to rows
    }

    // ---- clicks ----
    fun click(p: Player, opcode: Int, button: Int): Boolean {
        val s = state(p)
        val op = OPS[opcode] ?: 1
        when (button) {
            // a page reached from quest select closes back to it, so the menu is never lost (Reward Shop, then Close)
            CLOSE -> if (s.menu && s.page != SELECT) s.page = SELECT else { p.interfaceManager.close(); return true }
            ABANDON -> { abandon(p); return true }
            INFO -> sendMessage(p, "Questing Points: 5 for a quest's first clear; in Standard 10, 30, 80 and 200 for its bronze to platinum times, once each; 1 for a repeat under bronze, ten a day.")
            SHOP -> s.page = SHOP_PAGE
            SETUP -> s.page = if (s.category == 0) STANDARD else OPEN
            BOARD -> { s.tab = if (s.category == 0) 0 else 2; s.page = BOARD_PAGE }
            BACK -> s.page = when (s.page) { RUN -> BOARD_PAGE; else -> SELECT }
            START -> {
                try {
                    start(p)
                    return true // the setup closed the window
                } catch (e: IllegalArgumentException) { sendMessage(p, e.message ?: "That kit can't start a run.") }
                catch (e: IllegalStateException) { sendMessage(p, e.message ?: "Runs are on the Questing world.") }
            }
            LOAD -> QuestingBuilds.list(Questing.key(p), s.quest).firstOrNull { it.slot == s.build }?.let { s.draft = it.kit } ?: sendMessage(p, "Pick a build first.")
            SAVE -> {
                sendInputDialogue(p, false, "Name this build:") { value ->
                    try {
                        val full = QuestingBuilds.list(Questing.key(p), s.quest).size >= QuestingBuilds.PER_QUEST
                        val slot = QuestingBuilds.save(Questing.key(p), s.quest, value.toString().replace('_', ' ').trim().ifEmpty { "Build" }, s.draft, if (full && s.build > 0) s.build else null)
                        s.build = slot
                        sendMessage(p, "Saved as build $slot for ${s.quest}.")
                    } catch (e: QuestingBuilds.Full) { sendMessage(p, e.message!!) }
                    refresh(p)
                }
                return true
            }
            COPY -> copy(p, s, s.viewing)
            SEARCH -> {
                sendInputDialogue(p, false, "Find an item:") { value ->
                    s.search = value.toString().replace('_', ' ').trim() // the input box sends spaces as underscores
                    s.results = search(s.search)
                    refresh(p)
                }
                return true
            }
            in TAB until TAB + 4 -> when (s.page) {
                SELECT -> s.category = (button - TAB).coerceAtMost(1)
                STANDARD, OPEN -> s.page = if (button == TAB) STANDARD else OPEN
                BOARD_PAGE -> s.tab = button - TAB
                SHOP_PAGE -> s.shopTab = (button - TAB).coerceAtMost(1)
            }
            in FILTER until FILTER + 3 -> s.filter = button - FILTER
            in ROW until ROW + 200 -> row(p, s, button - ROW, op)
            in WORN until WORN + 14 -> s.draft = QuestingBuilds.Kit(s.draft.worn.filter { it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) != button - WORN }, s.draft.inventory)
            in CARRIED until CARRIED + 28 -> s.draft = QuestingBuilds.Kit(s.draft.worn, s.draft.inventory.filterIndexed { i, _ -> i != button - CARRIED })
            in RESULT until RESULT + RESULTS -> s.results.getOrNull(button - RESULT)?.let { add(p, s, it, op == 2) }
            else -> return false
        }
        if (p.interfaceManager.opened?.id == IFACE) refresh(p)
        return true
    }

    /** Start run, the Standard or Open page's button (and a player's AI's `questing` start): the quest picked, in the
     *  page's category, an Open run with the page's draft kit. */
    fun start(p: Player): Questing.Run {
        val s = state(p)
        return Questing.start(p, s.quest, if (s.page == OPEN) Kits.OPEN else Kits.STANDARD, s.draft.worn(), s.draft.carried(), null)
    }

    /** Abandon run's Abandon (and a player's AI's `questing` abandon): the run ended unrecorded, quest select open again. */
    fun abandonRun(p: Player): Boolean {
        if (!Questing.abandon(p)) return false
        open(p, SELECT)
        return true
    }

    private fun row(p: Player, s: State, i: Int, op: Int) {
        when (s.page) {
            SELECT -> quests().getOrNull(i)?.let { s.quest = it.quest.questName; questTab(p) }
            OPEN -> QuestingBuilds.list(Questing.key(p), s.quest).getOrNull(i)?.let { s.build = it.slot; if (op == 2) s.draft = it.kit }
            BOARD_PAGE -> s.board.getOrNull(i)?.let { r ->
                val id = (r["id"] as Number).toLong()
                if (op == 2) copy(p, s, id) else { s.viewing = id; s.page = RUN }
            }
            SHOP_PAGE -> s.shopCells.getOrNull(i)?.let { e ->
                when (op) {
                    1 -> sendMessage(p, if (e.tier >= 0) "${e.name}: free, once every quest meets its time." else "${e.name}: %,d Questing Points. Diango will give it back free if you lose it.".format(e.price))
                    2 -> QuestingShop.buy(p, e)?.let { sendMessage(p, it) }
                    else -> sendMessage(p, ItemDefinition.forId(e.items[0]).examine)
                }
            }
        }
    }

    /** Copy kit: run [id]'s loadout into the builds for its quest; into a full list it replaces the build picked on the Open page. */
    private fun copy(p: Player, s: State, id: Long) {
        try {
            val slot = try { QuestingBuilds.copy(Questing.key(p), id, null) } catch (e: QuestingBuilds.Full) {
                if (s.build <= 0) throw e
                QuestingBuilds.copy(Questing.key(p), id, s.build)
            }
            val b = QuestingBuilds.list(Questing.key(p), QuestingStore.run(id)!!["quest"].toString()).first { it.slot == slot }
            sendMessage(p, "${b.name.substringBeforeLast(' ')}'s kit is saved to your builds for ${s.quest} as '${b.name}'.")
            sendMessage(p, "Load it from Set Up Speedrun, Open.")
        } catch (e: QuestingBuilds.Full) { sendMessage(p, e.message!!) }
    }

    /** Tradeable items whose names match [text] ("rune*": starting with "rune", else containing it), the first [RESULTS]. */
    fun search(text: String): List<Int> {
        if (text.isBlank()) return emptyList()
        val t = text.lowercase().trimEnd('*')
        val prefix = text.endsWith("*")
        // names that start with the text first (the input box drops a "*"), then those that hold it
        val found = ItemDefinition.getDefinitions().values.filter { d ->
            val n = d.name?.lowercase() ?: return@filter false
            n != "null" && d.isTradeable && d.isUnnoted && (if (prefix) n.startsWith(t) else t in n)
        }
        return found.sortedWith(compareBy({ !it.name.lowercase().startsWith(t) }, { it.id })).map { it.id }.distinct().take(RESULTS)
    }

    private fun add(p: Player, s: State, id: Int, wear: Boolean) {
        val item = Item(id, if (ItemDefinition.forId(id).isStackable) 1 else 1)
        val slot = item.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1)
        if (wear && slot >= 0) {
            s.draft = QuestingBuilds.Kit(s.draft.worn.filter { it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) != slot } + item, s.draft.inventory)
        } else {
            val stack = s.draft.inventory.indexOfFirst { it.id == id && it.definition.isStackable }
            s.draft = if (stack >= 0) QuestingBuilds.Kit(s.draft.worn, s.draft.inventory.mapIndexed { i, it -> if (i == stack) Item(id, it.amount + 1) else it })
                else if (s.draft.inventory.size >= 28) { sendMessage(p, "A kit carries 28."); s.draft }
                else QuestingBuilds.Kit(s.draft.worn, s.draft.inventory + item)
        }
    }

    /**
     * Abandon run: as OSRS's Abandon Speedrun, a choice of Reset (the same quest and kit set up again, the clock
     * from zero) or Abandon (Questing.abandon: no record, the character back between runs in Lumbridge).
     */
    fun abandon(p: Player) {
        val run = Questing.runs[Questing.key(p)] ?: return
        val quest = run.kit.quest.questName
        p.interfaceManager.close()
        core.api.sendDialogueOptions(p, "Your $quest speedrun", "Reset: start $quest again", "Abandon the run", "Keep going")
        core.api.addDialogueAction(p) { player, button ->
            if (Questing.runs[Questing.key(player)] !== run) return@addDialogueAction
            when (button) {
                2 -> try { Questing.reset(player) } catch (e: IllegalArgumentException) { sendMessage(player, e.message ?: "That run can't be set up again.") }
                3 -> abandonRun(player)
            }
        }
    }

    /** Read on the noticeboard: the board of the quest last looked at. */
    fun readBoard(p: Player) {
        val s = state(p)
        s.tab = 0
        open(p, BOARD_PAGE)
    }
}

class QuestingWindowListener : InterfaceListener, InteractionListener {
    override fun defineInterfaceListeners() {
        on(QuestingWindow.IFACE) { player, _, opcode, button, _, _ -> QuestingWindow.click(player, opcode, button) }
        // the quest tab's speedrun list and the client's Speedrun orb (the client's AcademyQuestingOrb): the menu, in a run too
        val menu = { player: Player -> if (Questing.on) QuestingWindow.open(player, QuestingWindow.SELECT) }
        on(QuestingWindow.QUEST_TAB_IFACE, QuestingWindow.QUEST_TAB_MENU) { player, _, _, _, _, _ -> menu(player); true }
        for (pane in listOf(core.game.node.entity.player.link.InterfaceManager.WINDOWS_PANE, org.rs09.consts.Components.TOPLEVEL_FULLSCREEN_746)) {
            on(pane, QuestingWindow.ORB) { player, _, _, _, _, _ -> menu(player); true }
        }
    }

    override fun defineListeners() {
        on(QuestingWindow.NOTICEBOARD, IntType.SCENERY, "read") { player, node ->
            if (!Questing.on || node.location != QuestingWindow.NOTICEBOARD_AT) return@on false
            QuestingWindow.readBoard(player)
            true
        }
        on(QuestingWindow.ELIZA, IntType.NPC, "talk-to") { player, _ ->
            core.api.sendNPCDialogue(player, QuestingWindow.ELIZA, "Questing Points buy speedrun rewards and every holiday item here. Want a look?")
            core.api.addDialogueAction(player) { p, _ -> QuestingWindow.open(p, QuestingWindow.SHOP_PAGE) }
            true
        }
        on(QuestingWindow.ELIZA, IntType.NPC, "trade") { player, _ -> QuestingWindow.open(player, QuestingWindow.SHOP_PAGE); true }
    }
}

/** On Questing: the window at login (OSRS's way, no lobby walk), the quest tab's speedrun list, and the square's noticeboard. */
class QuestingWindowLogin : LoginListener {
    override fun login(player: Player) {
        if (!Questing.on || player.isArtificial) return
        // a few ticks on: the client decodes its interfaces again as the login completes, and what was sent before is lost.
        // A world pulse: login listeners run before the player's init, which drops the player's own pulses
        val moved = platform.relay.Passage.mutes(player) // come from another server as they play: the window is a login's
        core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(5) {
            override fun pulse(): Boolean {
                if (!player.isActive) return true
                QuestingWindow.noticeboard()
                QuestingWindow.questTab(player)
                if (!moved && player.session !is platform.agent.AgentSession && Questing.runs[Questing.key(player)] == null) QuestingWindow.open(player, QuestingWindow.SELECT)
                return true
            }
        })
    }
}

package tests

import content.item.ItemFamily
import MockPlayer
import MockSession
import TestUtils
import content.interfaces.BankPresets
import content.interfaces.BankSort
import content.interfaces.BankTabIcons
import content.interfaces.PotionStore
import content.interfaces.banksort.BankPlan
import content.interfaces.banksort.BankSetupScreen
import content.interfaces.banksort.BankSetups
import content.interfaces.banksort.BankSetupsSave
import core.api.getVarp
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.item.Item
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.entity.player.info.login.PlayerSaveParser
import org.junit.jupiter.api.AfterAll
import content.interfaces.banksort.BankFacts
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.relay.Passage
import java.io.File
import kotlin.random.Random

/**
 * The bank sorted by a player's own setup (content.interfaces.banksort): nothing is made, lost, split or joined by it whatever is clicked or dragged;
 * what the client is sent for the design's bank is what the design shows (src/test/resources/banksort/messages); and tabs, deposits, moves by hand,
 * undo, clean-up, presets and the save do as the setup says.
 */
class BankSetupsTest {
    companion object {
        private const val DATA = "src/test/resources/banksort"
        init {
            TestUtils.preTestSetup()
            content.interfaces.BankInterface().defineInterfaceListeners(); content.interfaces.Listeners().defineInterfaceListeners()
            if (PlayerSaver.contentHooks.none { it is BankSetupsSave }) { PlayerSaver.contentHooks += BankSetupsSave(); PlayerSaveParser.contentHooks += BankSetupsSave() }
        }

        /** The design's items: name, amount, group, set, slot, level, price; and the game's id of each. */
        private val items = ((JSONParser().parse(File("$DATA/bank-plan.json").readText()) as JSONObject)["items"] as JSONArray).map { it as JSONArray }
        private val real = (JSONParser().parse(File("$DATA/ids.json").readText()) as JSONObject).map { (i, id) -> i.toString().toInt() to (id as Long).toInt() }.toMap()
        /** Canifis's gloves have the picture; the design means those worn with every style, the Culinaromancer's. */
        private const val PICTURED = 2902
        private const val GLOVES = 7453

        /** The design's prices, as the exchange's guide prices. */
        private fun prices() {
            val of = items.mapIndexed { i, x -> real.getValue(i).let { if (it == PICTURED) GLOVES else it } to (x[6] as Long).toInt() }.toMap()
            GEDB.init(File.createTempFile("bank-setups", ".db").also { it.deleteOnExit() }.path)
            of.keys.forEach(PriceIndex::allowItem)
            GEDB.run { db -> db.prepareStatement("UPDATE price_index SET value = ? WHERE item_id = ?;").use { q -> of.forEach { (id, price) -> q.setInt(1, price); q.setInt(2, id); q.addBatch() }; q.executeBatch() } }
            forget()
        }
        /** The prices BankFacts read last are read again. */
        private fun forget() = BankFacts::class.java.getDeclaredField("read").also { it.isAccessible = true }.setLong(BankFacts, 0L)
        init { prices() }
        @AfterAll @JvmStatic fun after() = forget()
        private const val SORT = 155
        private const val BAR = 822
        private const val TABS = 823
        private const val GROUPS = 824
        private const val LAYOUTS = 825
        private const val STARS = 826
        private const val TURNS = 827
        private const val CELLS = 828
        private const val GRID = 73
        private const val MARK = "/save:academy:bank-new-tab"
    }

    private fun player(name: String): Player = TestUtils.getMockPlayer(name).also(::empty)
    private fun empty(p: Player) {
        p.bank.clear(); p.inventory.clear(); p.equipment.clear()
        for (i in p.bank.tabStartSlot.indices) p.bank.tabStartSlot[i] = 0
        PotionStore.of(p).deposit = false // potions stay in the bank
        for (a in listOf(MARK, "/save:academy:bank-new-chosen", "/save:academy:bank-placeholders", "/save:academy:bank-tab-icons", "academy:bank-setup", "academy:bank-before-sort", "academy:bank-presets")) p.removeAttribute(a)
        p.bank.tabIndex = 0
    }
    private fun open(p: Player) { p.interfaceManager.open(Component(762)) }

    /** The bank's tabs, and last what is outside them. */
    private fun fill(p: Player, vararg tabs: List<Item>) {
        var at = 0
        for (t in 1..10) {
            p.bank.tabStartSlot[t] = at
            if (t < tabs.size) for (item in tabs[t - 1]) p.bank.toArray()[at++] = item
        }
        for (item in tabs.last()) p.bank.toArray()[at++] = item
        open(p)
    }

    private fun click(p: Player, button: Int, slot: Int = 0, option: Int = 0) = InterfaceListeners.run(p, Component(762), listOf(155, 196, 124, 199)[option], button, slot, -1)
    private fun drag(p: Player, from: Int, slot: Int, to: Int, toSlot: Int) {
        PacketProcessor.enqueue(Packet.SlotSwitchMultiComponent(p, 762, from, slot, 762, to, toSlot))
        PacketProcessor.processQueue()
    }
    /** What the client was last sent for a text of the bank's: [SCREEN] or [PATTERN]. */
    private fun sent(p: Player, child: Int): String {
        PacketWriteQueue.flush()
        val texts = p.getAttribute("test:bank-texts", HashMap<Int, String>())
        p.setAttribute("test:bank-texts", texts)
        val packets = (p.session as MockSession).receivedPackets
        for (k in packets) if (k.opcode == 171) {
            val hash = intArrayOf(1, 0, 3, 2).fold(0) { v, i -> v shl 8 or (k.payload[i].toInt() and 0xff) }
            if (hash ushr 16 == 762) texts[hash and 0xffff] = String(k.payload, 4, k.payload.drop(4).indexOf(0.toByte()), Charsets.ISO_8859_1)
        }
        packets.clear()
        return texts[child].orEmpty()
    }
    private fun screen(p: Player) = sent(p, BankSetupScreen.SCREEN)
    private fun pattern(p: Player) = sent(p, BankSetups.PATTERN)
    private fun state(p: Player) = BankSetups.of(p)
    private fun tab(p: Player, id: Int) = p.bank.getTabByItemSlot(p.bank.getSlot(Item(id))).let { if (it == 10) 0 else it }
    private fun ids(p: Player, tab: Int): List<Int> { val s = p.bank.tabStartSlot; return (if (tab == 0) s[10] until p.bank.itemCount() else s[tab] until s[tab + 1]).map { p.bank.get(it).id } }

    /** All the bank holds, item by item, whatever the order. */
    private fun contents(p: Player) = p.bank.toArray().filterNotNull().map { Triple(it.id, it.charge, it.amount) }.sortedWith(compareBy({ it.first }, { it.second }, { it.third }))

    /** What is wrong with the bank's tabs, its links to the setup or the pattern; null for nothing. */
    private fun broken(p: Player): String? {
        val bank = p.bank
        val n = bank.itemCount()
        val starts = bank.tabStartSlot
        for (i in 0 until n) if (bank.get(i) == null) return "a hole at $i of $n"
        for (t in 1..9) if (starts[t + 1] < starts[t]) return "tabs overlap: ${starts.toList()}"
        if (starts[1] != 0 || starts[10] > n) return "tabs hold ${starts[1]}..${starts[10]} of $n"
        val used = (1..9).takeWhile { bank.getItemsInTab(it) > 0 }.size
        if (starts[10] != starts[used + 1] || used > 8) return "an empty tab between: ${starts.toList()}"
        if (p.getAttribute(MARK, 0) > used) return "the mark is on tab ${p.getAttribute(MARK, 0)} of $used"
        val state = state(p)
        val setup = state.setup ?: return null
        val links = state.links.toList()
        if (links.drop(used + 1).any { it != 0 }) return "a link to a tab that is not there: $links of $used"
        if (links.filter { it != 0 }.let { it.size != it.toSet().size }) return "two tabs are one: $links"
        for ((tabs, groups) in listOfNotNull(setup, state.saved).flatMap { s -> listOf(s.autoTabs, s.ownTabs).map { it to BankPlan.groups(s.style).map { g -> g.key }.sorted() } }) {
            if ((tabs.tabs.flatMap { it.groups } + tabs.free).sorted() != groups) return "groups ${tabs.tabs.map { it.groups }} ${tabs.free}"
            if (tabs.tabs.map { it.key }.let { it.size != it.toSet().size }) return "tab keys ${tabs.tabs.map { it.key }}"
        }
        state.pattern?.flatMap { it.spots }?.filter { it.real }?.groupBy { it.id }?.values?.find { it.size > 1 }?.let { return "two cells for ${it[0].id}" }
        return null
    }

    /** Right after a sort each tab holds its items in the pattern's reading order (two stacks of one item, of different charges, side by side), and no others. */
    private fun unlike(p: Player): String? {
        val shown = pattern(p).split('|').filter { it.startsWith("Q") }.associate { r -> r.split('~').let { it[1].toInt() to it[2].split(' ').filter { c -> c.isNotEmpty() && c[0] != '_' && 'c' !in c && 'o' !in c }.map { c -> c.takeWhile(Char::isDigit).toInt() }.filter { id -> p.bank.getSlot(Item(id)) >= 0 } } }
        for (t in 0..8) { val held = ids(p, t).fold(ArrayList<Int>()) { l, id -> if (l.lastOrNull() != id) l.add(id); l }; if (held != shown[t].orEmpty()) return "tab $t holds $held and shows ${shown[t]}" }
        return null
    }

    // ---- nothing is lost

    private val pool = intArrayOf(995, 1163, 1127, 1079, 1201, 4131, 1247, 1237, 5730, 2503, 2497, 2491, 857, 841, 861, 892, 890, 1381, 565, 560, 563, 561, 562, 558, 556, 385, 9791, 9790, 9789,
        882, 3497, 14660, 1351, 449, 447, 444, 453, 1511, 1617, 1265, 8794, 1755, 2347, 1733, 7936, 303, 5509, 1734, 590, 4716, 4718, 4720, 4722, 4880, 4881, 4151, 11665, 11664, 11663, 8839, 8840, 2434,
        139, 141, 143, 199, 249, 221, 5295, 536, 1038, 1925, 1965, 592, 11283, 6570, 6737, 11694, 4708, 4712, 4714, 4710, 10828, 6585, 6731, 2550, 2552, 2554, 1712, 1710, 1704, 3853, 9185, 9243)

    private fun randomBank(p: Player, rnd: Random) {
        empty(p)
        val full = rnd.nextInt(12) == 0
        val count = if (full) 496 else rnd.nextInt(1, 90)
        val taken = HashSet<Int>()
        val items = ArrayList<Item>()
        while (items.size < count) {
            val id = if (full || rnd.nextInt(3) == 0) rnd.nextInt(1, 14000) else pool[rnd.nextInt(pool.size)]
            val item = Item(id, if (rnd.nextInt(6) == 0) 0 else rnd.nextInt(1, 5000), if (rnd.nextInt(8) == 0) rnd.nextInt(1, 900) else 1000)
            if (item.definition.name.let { it == null || it == "null" } || item.definition.isUnnoted.not() || !taken.add(if (item.amount == 0) id else item.idHash) || item.amount == 0 && items.any { it.id == id } || items.any { it.id == id && it.amount == 0 }) continue
            items += item
        }
        val cuts = List(rnd.nextInt(9)) { rnd.nextInt(items.size + 1) }.sorted()
        var from = 0
        val tabs = (cuts + items.size).map { items.subList(from, it).toList().also { l -> from += l.size } }
        val (last, first) = tabs.last() to tabs.dropLast(1).filter { it.isNotEmpty() }
        fill(p, *(first + listOf(last)).toTypedArray())
        if (rnd.nextInt(4) == 0) p.bank.setNewItemsTab(rnd.nextInt(9))
        if (rnd.nextInt(5) == 0 && !full) { // untidy: a hole, and a tab that counts it
            p.bank.toArray()[rnd.nextInt(items.size)] = null
        }
        if (rnd.nextBoolean()) p.setAttribute("/save:academy:bank-placeholders", true)
    }

    private fun slot(rnd: Random) = when (rnd.nextInt(10)) { 0 -> -1; 1 -> 65535; 2 -> rnd.nextInt(-5, 5000); else -> rnd.nextInt(0, 120) }

    @Test fun nothingClickedOrDraggedMakesLosesSplitsOrJoinsAnItem() {
        val p = player("banksetupsafe")
        val found = LinkedHashMap<String, String>()
        var sorts = 0; var pinned = 0
        for (seed in 1..2500) {
            val rnd = Random(seed)
            randomBank(p, rnd)
            var expected = contents(p)
            var untidy = broken(p) != null
            val log = ArrayList<String>()
            if (rnd.nextInt(4) > 0) { // most are sorted by a setup already, and half of those have its screen open again
                click(p, SORT, 0, 1); click(p, BAR, rnd.nextInt(4)); if (rnd.nextBoolean()) click(p, BAR, 4); if (rnd.nextInt(3) == 0) click(p, BAR, 5)
                click(p, BAR, 7)
                val now = contents(p)
                (broken(p) ?: unlike(p) ?: if (now != expected) "the items: gone ${expected - now.toSet()} come ${now - expected.toSet()}" else null)?.let { found.putIfAbsent("first sort", "seed $seed: $it") }
                untidy = false; sorts++
                if (rnd.nextBoolean()) { click(p, SORT, 0, 1); if (rnd.nextBoolean()) click(p, BAR, 6) }
            }
            for (step in 0 until 30) {
                val what: String
                val closed = state(p).screen.mode
                val n = p.bank.itemCount().coerceAtLeast(1)
                try {
                    when (rnd.nextInt(17)) {
                        0, 1 -> { what = "sort option"; click(p, SORT, 0, rnd.nextInt(4)) }
                        2, 3 -> { val c = rnd.nextInt(20); what = "bar $c"; click(p, BAR, c) }
                        4 -> { val s = rnd.nextInt(-2, 12); what = "tab $s"; click(p, TABS, s) }
                        5 -> { val b = rnd.nextInt(GROUPS, CELLS); val s = if (b == LAYOUTS) rnd.nextInt(-3, 250) else slot(rnd); what = "group list $b $s"; click(p, b, s) }
                        6 -> { val s = slot(rnd); val o = rnd.nextInt(4); what = "cell $s option $o"; click(p, CELLS, s, o) }
                        7 -> { val a = rnd.nextInt(-1, 26); val b = rnd.nextInt(-1, 11); what = "group $a to tab $b"; drag(p, GROUPS, a, TABS, b) }
                        8 -> { val a = rnd.nextInt(-1, 26); val b = rnd.nextInt(-1, 52); what = "group $a to group $b"; drag(p, GROUPS, a, GROUPS, b) }
                        9 -> { val a = slot(rnd); val b = slot(rnd); val c = listOf(CELLS, GROUPS, TABS)[rnd.nextInt(3)]; what = "cell $a to $c $b"; drag(p, CELLS, a, c, if (c == TABS) b % 11 else b) }
                        10 -> { val a = rnd.nextInt(n); val b = slot(rnd); what = "slot $a to cell $b"; drag(p, GRID, a, CELLS, b) }
                        11 -> { val a = rnd.nextInt(n); val b = slot(rnd); what = "slot $a to slot $b"; p.bank.isInsertItems = rnd.nextBoolean(); drag(p, GRID, a, GRID, b) }
                        12 -> { val a = rnd.nextInt(n); val t = rnd.nextInt(10); what = "slot $a to tab button $t"; drag(p, GRID, a, 41 - 2 * t, 0) }
                        13 -> { val a = rnd.nextInt(1, 9); val b = rnd.nextInt(1, 9); what = "tab $a moved to $b"; p.bank.moveTab(a, b) }
                        14 -> { val t = rnd.nextInt(1, 9); what = "tab $t closed"; if (p.bank.getItemsInTab(t) > 0) p.bank.collapseTab(t) }
                        15 -> { // taken out, and back in
                            what = "a withdrawal and a deposit"
                            p.bank.tidy()
                            val slot = rnd.nextInt(n)
                            val held = p.bank.get(slot)
                            if (held != null && held.amount > 0) {
                                p.bank.takeItem(slot, held.amount)
                                if (rnd.nextBoolean()) p.bank.tabIndex = rnd.nextInt(9)
                                if (rnd.nextBoolean()) click(p, SORT)
                                for (i in 0 until 28) if (p.inventory.get(i) != null) p.bank.addItem(i, Int.MAX_VALUE)
                            }
                        }
                        else -> { what = "a new item"; p.inventory.add(Item(pool[rnd.nextInt(pool.size)])); p.bank.addItem(0, 1); p.inventory.clear(); expected = contents(p) }
                    }
                } catch (e: Exception) { throw AssertionError("seed $seed step $step after ${log.takeLast(6)}", e) }
                log += what
                val now = contents(p)
                // only which placeholder of one item, of whichever charge, stands is the withdrawal's own matter
                val same = if (what == "a withdrawal and a deposit") (now + p.inventory.toArray().filterNotNull().map { it.toUnnotedItem() }.map { Triple(it.id, it.charge, it.amount) }).filter { it.third > 0 }.groupBy { it.first to it.second }.mapValues { (_, v) -> v.sumOf { it.third } } ==
                    expected.filter { it.third > 0 }.associate { (it.first to it.second) to it.third } else now == expected
                val why = (if (!same) "the items: gone ${expected - now.toSet()} come ${now - expected.toSet()}" else null) ?: { if (untidy) { p.bank.tidy(); untidy = false }; broken(p) ?: if (what == "bar 7" && closed != state(p).screen.mode) unlike(p).also { sorts++ } else null }()
                if (why != null) { found.putIfAbsent(what.replace(Regex("-?\\d+"), "#") + why.take(12), "seed $seed step $step: $why after ${log.takeLast(6)}"); break }
                expected = now
                if (state(p).setup?.pins?.values?.any { it.isNotEmpty() } == true) pinned++
                p.inventory.clear() // what cannot be banked, or finds no room
            }
            if (found.size > 6) break
        }
        assertTrue(found.isEmpty(), "\n" + found.values.joinToString("\n"))
        assertTrue(sorts > 1500 && pinned > 10000, "$sorts sorts and $pinned steps with items moved by hand: too few to tell")
    }

    @Test fun undoPutsBackExactlyWhatWasThereAndASecondSortMovesNothing() {
        val p = player("banksetupundo")
        for (seed in 1..400) {
            val rnd = Random(seed)
            randomBank(p, rnd)
            p.bank.tidy()
            click(p, SORT, 0, 1)
            click(p, BAR, rnd.nextInt(4))
            if (rnd.nextBoolean()) click(p, BAR, 4)
            if (rnd.nextBoolean()) click(p, BAR, 5)
            fun same(was: Pair<List<String>, List<Int>>, now: Pair<List<String>, List<Int>>, what: String) = assertEquals(emptyList<Any>(), was.first.zip(now.first).withIndex().filter { it.value.first != it.value.second } +
                was.second.zip(now.second).filter { it.first != it.second }, "seed $seed: $what")
            fun now() = p.bank.toArray().filterNotNull().map { "${it.id} ${it.charge} ${it.amount}" } to p.bank.tabStartSlot.toList()
            val before = now()
            click(p, BAR, 7)
            assertNull(broken(p) ?: unlike(p), "seed $seed")
            val sorted = now()
            val pattern = pattern(p)
            val icons = state(p).icons
            assertEquals(5 or 2, getVarp(p, 3511) and 7)
            click(p, SORT)
            same(sorted, now(), "a second sort")
            assertEquals(pattern, pattern(p), "seed $seed: a second sort's pattern")
            click(p, SORT, 0, 3)
            same(sorted, now(), "undoing the second")
            assertEquals(icons, state(p).icons, "seed $seed: the tabs' icons after undoing the second")
            assertEquals(3, getVarp(p, 3511) and 7)
            empty(p); randomBank(p, Random(seed)); p.bank.tidy(); click(p, SORT, 0, 1); click(p, BAR, 7); click(p, SORT, 0, 3)
            same(before, now(), "undoing the first")
        }
    }

    // ---- the design's messages

    private fun file(name: String) = File("$DATA/messages/$name").readText().trim()

    /** The design's bank, and the choices each of its texts was made with. */
    private fun sample(p: Player) {
        empty(p)
        fill(p, (JSONParser().parse(file("bank.json")) as JSONArray).map { (it as JSONArray).let { (id, amount) -> Item((id as Long).toInt().let { if (it == PICTURED) GLOVES else it }, (amount as Long).toInt()) } })
        click(p, SORT, 0, 1)
        click(p, BAR, 0)
    }

    @Test fun theDesignsBankIsSentAsTheDesignShowsIt() {
        val p = player("banksetuptext")
        val out = ArrayList<String>()
        // The game has numbers for two orders the design took by hand: a karambwan heals 18, a monkfish 16; a steel titan asks for 99 Summoning, a bunyip 68.
        val numbers = mapOf("3144" to "7946", "7946" to "3144", "12029" to "12790", "12790" to "12029")
        fun real(name: String) = Regex("(?<![\\d,])\\d+").replace(file(name)) { m -> if (m.value == "$PICTURED") "$GLOVES" else if (name.startsWith("clean") || "now" in name) m.value else numbers[m.value].takeIf { "value" !in name } ?: m.value }
        fun same(name: String, was: String) {
            val a = real(name).split('|'); val b = was.trim().split('|').filterNot { it.startsWith("K~") } // the names of presets, which the design has in its menus
            if (a.size != b.size) out += "$name: ${a.size} records expected, ${b.size} were"
            a.zip(b).forEachIndexed { i, (x, y) ->
                if (x == y) return@forEachIndexed
                val (e, w) = x.split('~') to y.split('~')
                e.zip(w).forEachIndexed { f, (s, t) -> if (s != t) {
                    val (m, n) = s.split(' ') to t.split(' ')
                    // what the setup holds alike (one price, one order) stands by its number, in the design as its bank had it
                    fun alike(a: String, b: String): Boolean { val (p, q) = listOf(a, b).map { BankFacts.of(it.takeWhile(Char::isDigit).toIntOrNull() ?: return false, 1) }; return if ("value" in name) p.price == q.price else p.kind == q.kind && p.order == q.order }
                    if (m.size > 3 && m.sorted() == n.sorted() && m.zip(n).all { (a, b) -> a == b || alike(a, b) }) return@forEachIndexed
                    out += "$name record $i field $f (${m.size}, ${n.size}): " + if (m.size > 3) (0 until maxOf(m.size, n.size)).filter { m.getOrNull(it) != n.getOrNull(it) }.joinToString(", ") { "$it ${m.getOrNull(it)}>${n.getOrNull(it)}" } else "$s > $t"
                } }
                if (e.size != w.size) out += "$name record $i: ${e.size} fields expected, ${w.size} were"
            }
        }
        fun shown() = screen(p)
        fun setup(name: String) = same("$name.screen.txt", shown())

        sample(p); setup("setup-combat")
        click(p, BAR, 14); setup("setup-now"); click(p, BAR, 14)
        click(p, BAR, 6); setup("tabs-list")
        click(p, TABS, 2); setup("tabs-list-tab2"); click(p, TABS, 0)
        click(p, BAR, 9); setup("layouts"); click(p, BAR, 13)
        click(p, BAR, 1); setup("setup-skills")
        click(p, BAR, 3); setup("setup-value")
        click(p, BAR, 2); setup("setup-gear")
        click(p, TABS, 1); setup("setup-gear-tab1"); click(p, TABS, 0)
        click(p, BAR, 6); click(p, BAR, 9); setup("layouts-gear"); click(p, BAR, 13)

        sample(p); click(p, BAR, 7); same("bank-combat.pattern.txt", pattern(p))
        fun cell(id: Int): Int = pattern(p).split('|').flatMap { it.substringAfterLast('~').split(' ') }.filter { it.isNotEmpty() }.indexOfFirst { it.takeWhile(Char::isDigit) == "$id" && 'c' !in it }
        drag(p, GRID, p.bank.getSlot(Item(4151)), CELLS, cell(4749))
        drag(p, GRID, p.bank.getSlot(Item(557)), CELLS, cell(4697))
        same("bank-moved.pattern.txt", pattern(p))

        sample(p); click(p, BAR, 4); click(p, BAR, 10); click(p, GROUPS, 9); click(p, GROUPS, 5); click(p, BAR, 10); click(p, GROUPS, 10); click(p, GROUPS, 11)
        setup("own-tabs-list")
        click(p, BAR, 13); setup("own-setup")
        click(p, BAR, 7); same("bank-own.pattern.txt", pattern(p))

        sample(p); click(p, SORT, 0, 2); setup("clean")
        click(p, BAR, 30); setup("clean-marked")
        click(p, BAR, 22); setup("clean-ask")
        assertTrue(out.isEmpty(), "\n" + out.joinToString("\n"))
    }

    @Test fun missingPiecesAreOutlinesAndNoItemsOfTheBank() {
        val p = sorted("banksetupmissing", listOf(4716, 4720, 1163, 995))
        val before = contents(p)
        click(p, BAR, 5); assertTrue("4722o" in screen(p) && "4718o" in screen(p), screen(p))
        click(p, BAR, 7); assertEquals(before, contents(p)); assertTrue("4722o" in pattern(p))
        deposit(p, 4722) // found at last: the outline was its place
        assertTrue(" 4722 " in pattern(p)); assertFalse("4722o" in pattern(p))
        assertNull(broken(p))
    }

    @Test fun nowShowsTheBankTabByTab() {
        val p = sorted("banksetupnow", listOf(1277, 1171), listOf(995))
        click(p, BAR, 14)
        assertEquals(listOf("S~0~~995", "S~1~~1277 1171"), screen(p).split('|').filter { it.startsWith("S~") })
    }

    @Test fun anItemStaysInTheRoomAfterItsRow() {
        val p = sorted("banksetuproom", listOf(995, 1277, 1171, 1351, 590, 1511))
        click(p, BAR, 7)
        val room = cell(pattern(p), 1277) / 10 * 10 + 8
        assertTrue(room / 10 < cell(pattern(p), 1351) / 10, pattern(p))
        drag(p, GRID, p.bank.getSlot(Item(1277)), CELLS, room)
        assertEquals(room, cell(pattern(p), 1277), pattern(p))
        click(p, SORT); assertEquals(room, cell(pattern(p), 1277), pattern(p))
        assertNull(broken(p))
    }

    // ---- what follows from a setup

    /** Sorted by a setup with Auto tabs off and no tabs: [tabs] become tabs of the player's own. */
    private fun sorted(name: String, vararg tabs: List<Int>, auto: Boolean = false): Player {
        val p = player(name)
        fill(p, *tabs.map { it.map { id -> Item(id, 5) } }.toTypedArray())
        click(p, SORT, 0, 1)
        if (state(p).setup!!.auto != auto) click(p, BAR, 4)
        return p
    }
    private fun number(p: Player, key: String) = BankPlan.groups(state(p).setup!!.style).indexOfFirst { it.key == key }
    private fun deposit(p: Player, id: Int, n: Int = 1) { p.inventory.clear(); p.inventory.add(Item(id, n)); p.bank.addItem(0, n); p.inventory.clear() }
    private fun take(p: Player, id: Int) { p.inventory.clear(); p.bank.takeItem(p.bank.getSlot(Item(id)), Int.MAX_VALUE) }
    private fun cell(text: String, id: Int): Int = text.split('|').filter { it.startsWith("Q") || it.startsWith("S") }.flatMap { it.substringAfterLast('~').split(' ') }.filter { it.isNotEmpty() && it[0] != ':' }
        .indexOfFirst { it.takeWhile(Char::isDigit) == "$id" && 'c' !in it }

    @Test fun untilASetupIsSavedTheButtonSortsAsWithoutOne() {
        val (a, b) = player("banksetupnone") to player("banksetupplain")
        for (p in listOf(a, b)) fill(p, listOf(385, 1163, 995, 4151).map { Item(it, 3) }, listOf(1965, 556, 1127).map { Item(it) })
        assertEquals("" to "", screen(a) to pattern(a))
        assertEquals(1, getVarp(a, 3511) and 7)
        click(a, SORT, 0, 1); assertTrue(screen(a).startsWith("setup~0~"))
        click(a, BAR, 15); assertEquals("", screen(a))
        click(a, SORT); BankSort.click(b)
        assertEquals(listOf(ids(b, 1), ids(b, 0)), listOf(ids(a, 1), ids(a, 0)))
        assertEquals("", pattern(a))
    }

    @Test fun aGroupGivenATabGoesThereWholeAndTheRestStaysInItsOwn() {
        val p = sorted("banksetupown", listOf(385, 556, 1965), listOf(560, 4151), listOf(379, 995))
        assertFalse(state(p).setup!!.auto)
        click(p, BAR, 6); drag(p, GROUPS, number(p, "food"), TABS, 2); drag(p, GROUPS, number(p, "runes"), TABS, BankSetups.TABS + 1); click(p, BAR, 7)
        assertEquals(setOf(1965), ids(p, 1).toSet())
        assertEquals(setOf(4151, 385, 379), ids(p, 2).toSet())
        assertEquals(setOf(556, 560), ids(p, 3).toSet())
        assertEquals(listOf(995), ids(p, 0))
        // its tab moved, the group follows; closed, it stays outside the tabs
        p.bank.moveTab(3, 1)
        deposit(p, 565); assertEquals(1, tab(p, 565))
        click(p, SORT); assertEquals(setOf(556, 560, 565), ids(p, 1).toSet())
        p.bank.collapseTab(1); click(p, SORT)
        assertEquals(setOf(556, 560, 565, 995), ids(p, 0).toSet())
        assertNull(broken(p))
    }

    @Test fun aDepositGoesToItsCellElseItsGroupsTabUnlessTheNewItemsTabWasChosen() {
        val p = sorted("banksetupdeposit", listOf(385, 379), listOf(4151, 1163, 1127), listOf(995))
        click(p, BAR, 6); drag(p, GROUPS, number(p, "food"), TABS, 1); drag(p, GROUPS, number(p, "melee"), TABS, 2); click(p, BAR, 7)
        deposit(p, 373); assertEquals(1, tab(p, 373), "a new food")
        deposit(p, 1079); assertEquals(2, tab(p, 1079), "new armour")
        take(p, 4151); assertTrue("4151" in pattern(p), "its cell is kept while it is out")
        deposit(p, 4151); assertEquals(2, tab(p, 4151))
        p.bank.setNewItemsTab(1); deposit(p, 1333); assertEquals(1, tab(p, 1333), "New items here")
        take(p, 1333); deposit(p, 1127); assertEquals(2, tab(p, 1127), "what is there goes to its stack")
        // a tab emptied by withdrawals is made again where it stood
        p.bank.setNewItemsTab(0)
        take(p, 385); take(p, 379); take(p, 373); assertEquals(setOf(4151, 1163, 1127, 1079), ids(p, 1).toSet())
        deposit(p, 379); assertEquals(listOf(379), ids(p, 1)); assertEquals(2, tab(p, 4151))
        assertNull(broken(p))
    }

    @Test fun anItemMovedByHandStaysThereWhenSortedUntilLetGo() {
        val p = sorted("banksetuphand", listOf(995, 556, 555, 557, 554, 560, 565))
        click(p, BAR, 7)
        val before = ids(p, 0)
        drag(p, GRID, p.bank.getSlot(Item(556)), GRID, p.bank.getSlot(Item(565)))
        val moved = ids(p, 0); assertNotEquals(before, moved)
        assertTrue("556p" in pattern(p))
        click(p, SORT); assertEquals(moved, ids(p, 0))
        click(p, CELLS, cell(pattern(p), 556), 2)
        assertEquals(before, ids(p, 0)); assertFalse("p" in pattern(p))
        // onto a tab's button: it belongs there
        drag(p, GRID, p.bank.getSlot(Item(995)), 39, 0); click(p, SORT)
        assertEquals(listOf(995), ids(p, 1))
        drag(p, GRID, p.bank.getSlot(Item(995)), 41, 0); click(p, SORT)
        assertEquals(before.toSet(), ids(p, 0).toSet())
        assertNull(broken(p))
        // with Auto tabs its group is somewhere else: its menu gives it back
        val q = sorted("banksetupsent", listOf(995, 556, 555, 557, 554, 560, 565), auto = true)
        click(q, BAR, 7)
        drag(q, GRID, q.bank.getSlot(Item(995)), 39, 0); assertTrue("995m" in pattern(q))
        click(q, CELLS, cell(pattern(q), 995), 2); assertFalse("995m" in pattern(q))
        assertNull(broken(q))
    }

    @Test fun anItemMovedByHandStaysThereAsAnotherOfItsVariants() {
        val p = sorted("banksetupworn", listOf(995, 556, 555, 4708, 560, 565), auto = true)
        click(p, BAR, 7)
        drag(p, GRID, p.bank.getSlot(Item(4708)), 39, 0); assertTrue("4708m" in pattern(p)) // Ahrim's hood, sent to a tab
        take(p, 4708); deposit(p, 4856) // and banked again worn
        val at = tab(p, 4856); assertTrue("4856m" in pattern(p))
        click(p, SORT); assertEquals(at, tab(p, 4856)); assertTrue("4856m" in pattern(p))
        assertNull(broken(p))
        val q = sorted("banksetupwornpin", listOf(4708, 4712, 4714, 4710))
        click(q, BAR, 7)
        val before = ids(q, 0)
        drag(q, GRID, 0, GRID, before.lastIndex); assertTrue("${before[0]}p" in pattern(q))
        val moved = ids(q, 0); assertNotEquals(before, moved)
        val worn = ItemFamily.of(before[0]).let { fresh -> (4856..4999).first { ItemFamily.of(it) == fresh } }
        take(q, before[0]); deposit(q, worn)
        click(q, SORT); assertEquals(moved.map { if (it == before[0]) worn else it }, ids(q, 0)); assertTrue("${worn}p" in pattern(q))
        assertNull(broken(q))
    }

    @Test fun theScreensUndoTakesBackEditsAndResetTheStylesOwn() {
        val p = sorted("banksetupedit", listOf(995, 556, 385, 4151, 1163, 1127), auto = true)
        val first = screen(p)
        click(p, BAR, 6); click(p, BAR, 9)
        click(p, LAYOUTS, number(p, "melee") * 10 + 1); click(p, STARS, number(p, "melee")); click(p, TURNS, number(p, "food"))
        assertTrue("(yours)" in screen(p))
        repeat(3) { click(p, BAR, 11) }
        click(p, BAR, 13); assertEquals(first, screen(p))
        click(p, STARS, number(p, "melee")); click(p, BAR, 12); assertEquals(first, screen(p))
        for (i in 1..12) click(p, BAR, 10)
        assertEquals(8, state(p).setup!!.tabs.tabs.size)
        click(p, BAR, 13); assertEquals(0, state(p).setup!!.tabs.tabs.size, "tabs without a group are not made")
    }

    // ---- a setup that is only looked at, and one that is taken back

    /** The bank stands as it was sorted: [tabs], what is [shown] of them, an item of each out and in again, and the Sort button. */
    private fun stands(p: Player, tabs: List<List<Int>>, shown: String, why: String) {
        assertEquals(tabs, (0..8).map { ids(p, it) }, why)
        p.interfaceManager.close(); open(p)
        assertEquals(shown, pattern(p), "$why: the pattern")
        for ((t, tab) in tabs.withIndex()) if (tab.isNotEmpty()) { take(p, tab.last()); deposit(p, tab.last(), 5); assertEquals(t, tab(p, tab.last()), "$why: ${tab.last()} out and in") }
        assertEquals(shown, pattern(p), "$why: the pattern after that")
        click(p, SORT); assertEquals(tabs, (0..8).map { ids(p, it) }, "$why: sorted again")
        assertNull(broken(p))
    }
    private fun three(name: String) = sorted(name, listOf(385, 373, 379), listOf(1163, 1127, 4151), listOf(556, 555, 557), listOf(995)).also { click(it, BAR, 7) }

    @Test fun aSetupClosedWithoutSortLeavesTheBankAndTheButtonAsTheyWere() {
        val p = three("banksetuplook")
        val tabs = (0..8).map { ids(p, it) }
        val shown = pattern(p)
        for (look in listOf(listOf(4), listOf(2), listOf(3, 4, 4), listOf(1, 4, 5), listOf(3, 12, 10))) {
            click(p, SORT, 0, 1); for (c in look) click(p, BAR, c)
            val seen = screen(p)
            click(p, BAR, 15)
            stands(p, tabs, shown, "after $look")
            if (10 !in look) { click(p, SORT, 0, 1); assertEquals(seen, screen(p), "the screen keeps what was chosen there"); click(p, BAR, 15) }
        }
        // an item moved by hand changes its own tab, by the setup the bank stands by
        drag(p, GRID, p.bank.getSlot(Item(tabs[1][0])), GRID, p.bank.getSlot(Item(tabs[1][1])))
        assertEquals(tabs.map { it.toSet() }, (0..8).map { ids(p, it).toSet() }); assertNotEquals(tabs[1], ids(p, 1)); assertEquals(tabs.drop(2), (2..8).map { ids(p, it) })
        val moved = ids(p, 1); click(p, SORT); assertEquals(moved, ids(p, 1), "it stays there when sorted")
        assertFalse(state(p).setup!!.auto)
        // and so does a tab closed with another setup on the screen
        click(p, SORT, 0, 1); click(p, BAR, 4); click(p, BAR, 15); p.bank.collapseTab(2)
        assertEquals(listOf(moved.toSet(), setOf(555, 556, 557)), (1..2).map { ids(p, it).toSet() })
        assertTrue("Q~2~" in pattern(p) && "Q~3~" !in pattern(p), pattern(p)); assertNull(broken(p))
    }

    @Test fun undoBringsBackTheSetupTheBankStoodBy() {
        val p = three("banksetupback")
        val tabs = (0..8).map { ids(p, it) }
        val shown = pattern(p)
        click(p, SORT, 0, 1); click(p, BAR, 4); click(p, BAR, 7); assertTrue(state(p).setup!!.auto)
        click(p, SORT, 0, 3)
        stands(p, tabs, shown, "undone")
        click(p, SORT, 0, 1); assertFalse(state(p).setup!!.auto); click(p, BAR, 6); click(p, BAR, 11)
        assertTrue(state(p).setup!!.auto, "the setup it was tried with is one Undo away")
    }

    private fun reset(p: Player) = InterfaceListeners.run(p, Component(762), 234, BankSetups.SORT, 0, -1)

    @Test fun aResetBankIsAsOnePlayersNeverChangedAndUndoTakesItBack() {
        val p = player("banksetupreset")
        var tried = 0
        for (seed in 1..200) {
            val rnd = Random(seed)
            randomBank(p, rnd)
            p.bank.tidy()
            if (p.bank.toArray().filterNotNull().any { item -> List(40) { BankSort.key(item.id, p).level }.toSet().size > 1 }) continue // a food that heals at random: Sort has no one place for it
            tried++
            // sorted by a setup, sorted and undone, looked at only, or none at all
            val how = rnd.nextInt(4)
            if (how < 3) { click(p, SORT, 0, 1); click(p, BAR, rnd.nextInt(4)); if (rnd.nextBoolean()) click(p, BAR, 4) }
            if (how < 2) click(p, BAR, 7)
            if (how == 0 && rnd.nextBoolean()) { click(p, SORT, 0, 1); click(p, BAR, 12) } // and changed on the screen since
            if (how == 1) click(p, SORT, 0, 3)
            for (t in 1..8) if (rnd.nextInt(3) == 0) BankTabIcons.items(p, t).randomOrNull(rnd)?.let { BankTabIcons.pick(p, t, BankPresets.PICK_ITEM + it) }
            BankSetupScreen.leave(p)
            fun now() = listOf(p.bank.toArray().filterNotNull().map { "${it.id} ${it.charge} ${it.amount}" }, p.bank.tabStartSlot.toList(), p.bank.markedTab, p.bank.isMarkChosen, pattern(p),
                (1..8).map { BankTabIcons.icon(p, it) }, state(p).icons intersect BankTabIcons.chosen(p), state(p).links.toList(), state(p).setup?.let { BankSetups.write(it).toString() }, state(p).saved?.let { BankSetups.write(it).toString() })
            val before = now()
            val held = contents(p)
            reset(p)
            assertEquals(held, contents(p), "seed $seed")
            assertNull(broken(p), "seed $seed")
            assertEquals(p.bank.itemCount(), ids(p, 0).size, "seed $seed: no tabs")
            assertEquals("", pattern(p)); assertEquals("", screen(p))
            assertNull(state(p).setup); assertNull(state(p).saved)
            assertEquals(0, p.bank.markedTab); assertFalse(p.bank.isMarkChosen)
            assertNull(p.getAttribute<String?>("/save:academy:bank-tab-icons", null))
            assertTrue(JSONObject().also { BankSetupsSave().savePlayer(p, it) }.isEmpty(), "nothing is left in the save")
            assertEquals(8 or 1, getVarp(p, 3511) and 11, "seed $seed: Sort goes by no setup")
            val reset = ids(p, 0)
            click(p, SORT); assertEquals(reset, ids(p, 0), "seed $seed: in the order Sort gives")
            reset(p) // nothing to do: the undo stays
            assertEquals(reset, ids(p, 0))
            assertTrue(BankSetups.undoable(p))
            click(p, SORT, 0, 3)
            assertEquals(before, now(), "seed $seed, $how: undone")
            assertNull(broken(p), "seed $seed: undone")
        }
        assertTrue(tried > 150, "$tried banks")
    }

    @Test fun afterAResetTheBankTakesDepositsAndSetupsAsANewOne() {
        val p = sorted("banksetupresetnew", listOf(385, 379), listOf(4151, 1163, 1127), listOf(995, 556, 560))
        click(p, BAR, 6); click(p, BAR, 10); drag(p, GROUPS, number(p, "food"), TABS, 1); click(p, BAR, 7)
        val made = state(p).setup!!.ownTabs.tabs.map { it.key } + state(p).setup!!.autoTabs.tabs.map { it.key }
        reset(p)
        deposit(p, 1511); assertEquals(1, tab(p, 1511), "the bank's own tab for new items, as at first")
        assertNull(broken(p))
        p.removeAttribute("academy:bank-setup") // as on another server, which is told nothing of a player without a setup
        click(p, SORT, 0, 3)
        assertNull(broken(p))
        val setup = state(p).setup!!
        assertEquals(made.toSet(), (setup.ownTabs.tabs + setup.autoTabs.tabs).map { it.key }.toSet())
        assertTrue(state(p).nextKey() > made.max(), "no two tabs of one number")
        reset(p)
        click(p, SORT, 0, 1); assertTrue(screen(p).startsWith("setup~0~")); assertFalse(state(p).setup!!.edited)
        click(p, BAR, 7); assertNull(broken(p) ?: unlike(p))
    }

    @Test fun anItemThatChangedWhileItWasOutHasItsCellBack() {
        for (placeholders in listOf(true, false)) {
            val p = sorted("banksetupworn$placeholders", listOf(4716, 1127, 4151, 1163), listOf(995))
            p.setAttribute("/save:academy:bank-placeholders", placeholders)
            click(p, BAR, 7)
            val shown = pattern(p)
            take(p, 4716); deposit(p, 4880) // Dharok's helm, worn down
            assertEquals(shown.replace("4716", "4880"), pattern(p), "placeholders $placeholders"); assertEquals(1, tab(p, 4880))
            assertNull(broken(p))
        }
    }

    // ---- kept

    @Test fun aSetupIsReadBackFromItsSaveAndOneThatCannotBeReadIsNone() {
        val p = sorted("banksetupsave", listOf(385, 379), listOf(4151, 1163, 1127), listOf(995, 556, 560))
        click(p, BAR, 6); drag(p, GROUPS, number(p, "food"), TABS, 1); click(p, BAR, 7)
        drag(p, GRID, p.bank.getSlot(Item(556)), GRID, p.bank.getSlot(Item(560)))
        val saved = JSONObject().also { BankSetupsSave().savePlayer(p, it) }
        val text = saved.toJSONString()
        val before = pattern(p)
        fun read(json: JSONObject) { p.removeAttribute("academy:bank-setup"); BankSetupsSave().parsePlayer(p, json); BankSetups.send(p) }
        read(JSONParser().parse(text) as JSONObject)
        assertEquals(before, pattern(p))
        assertEquals(text, JSONObject().also { BankSetupsSave().savePlayer(p, it) }.toJSONString())
        val items = contents(p)
        val rnd = Random(4)
        repeat(300) { // cut, or a piece of it gone or of another kind: at worst there is no setup
            val json = JSONParser().parse(text) as JSONObject
            var at = json["academyBankSetup"] as JSONObject
            while (true) { val k = at.keys.toList()[rnd.nextInt(at.size)]; val v = at[k]; if (v is JSONObject && v.isNotEmpty() && rnd.nextInt(3) > 0) { at = v; continue }
                if (rnd.nextBoolean()) at.remove(k) else (at as MutableMap<Any?, Any?>)[k] = listOf("x", -7L, JSONArray(), JSONObject(), null)[rnd.nextInt(5)]; break }
            read(json)
            click(p, SORT, 0, 1); click(p, BAR, 7); click(p, SORT)
            assertEquals(items, contents(p)); assertNull(broken(p), "$json")
        }
    }

    @Test fun aChangeOfServersKeepsTheSetupTheUndoAndWhatCanBeTakenBackALoginOnlyTheSetup() {
        val p = sorted("banksetuppass", listOf(1965, 385, 556, 4151, 1127))
        p.details.saveParsed = true
        click(p, BAR, 7)
        click(p, SORT, 0, 2); click(p, CELLS, 0); click(p, BAR, 22); click(p, BAR, 24)
        assertEquals(1, state(p).destroyed.size)
        val before = BankSetups.text(p, state(p))
        p.interfaceManager.close()
        val save = JSONParser().parse(PlayerSaver(p).populate().toJSONString()) as JSONObject
        TestUtils.advanceTicks(4, false)
        val text = Passage.pack(p).toJSONString()
        Passage.gone(p)
        val q = Passage.arrive(listOf(JSONParser().parse(text) as JSONObject)) { MockSession() }.single()
        try {
            assertEquals(before, BankSetups.text(q, state(q)))
            assertTrue(BankSetups.undoable(q))
            assertEquals(1965, state(q).destroyed.single().id)
        } finally { q.details.saveParsed = false; Passage.gone(q) }
        val r = player("banksetuplogin")
        BankSetupsSave().parsePlayer(r, save)
        assertEquals(before, BankSetups.text(r, state(r))); assertTrue(state(r).destroyed.isEmpty())
    }

    // ---- clean up, and presets

    @Test fun cleanUpDestroysOnlyWhatWasMarkedAndGivesItBack() {
        val p = sorted("banksetupclean", listOf(1965, 1925, 385, 11694, 4151, 995, 9813, 4716, 1127))
        click(p, BAR, 7)
        val before = contents(p)
        click(p, SORT, 0, 2)
        click(p, BAR, 24); assertEquals(before, contents(p), "nothing was asked")
        click(p, BAR, 30)
        val cells = state(p).screen.clean.cells
        for (i in cells.indices) click(p, CELLS, i)
        val marked = state(p).screen.clean.marked.map { it shr 16 and 0xffff }.toSet()
        assertTrue(marked.containsAll(listOf(1965, 1925, 1127, 385)), "$marked")
        assertTrue(marked.none { it in listOf(11694, 995, 9813) }, "locked: $marked")
        click(p, BAR, 22); assertTrue("|A~" in screen(p)); click(p, BAR, 24)
        assertEquals(before.filter { it.first !in marked }, contents(p))
        assertNull(broken(p))
        click(p, BAR, 20); assertEquals(before, contents(p)); assertTrue(state(p).destroyed.isEmpty())
        assertNull(broken(p))
    }

    @Test fun aSectionsMarkAllIsItsOwnWithTheOnesBeforeItEmpty() {
        val p = sorted("banksetupmarkall", listOf(1131, 1129, 590, 995))
        click(p, SORT, 0, 2)
        val sections = screen(p).split('|').filter { it.startsWith("C~") }.map { it.split('~') }
        for ((n, name) in listOf(1 to "Outgrown gear and ammo", 2 to "Stacks worth under 10k")) {
            assertEquals(name, sections.getOrNull(n)?.get(1), "$sections")
            click(p, BAR, 30 + n)
            assertEquals(sections[n][5].split(' ').filter { 'l' !in it }.map(String::toInt).toSet(), state(p).screen.clean.marked.map { it shr 16 and 0xffff }.toSet())
            click(p, BAR, 21)
        }
    }

    @Test fun aBeginnersOnlySwordIsNoJunk() {
        val p = sorted("banksetupfirst", listOf(1277, 1965))
        click(p, SORT, 0, 2)
        assertTrue(screen(p).split('|').first { it.startsWith("C~Junk") }.endsWith("~1965"), screen(p))
    }

    @Test fun aGoldLineAndASetAreSavedAsPresetsAndASeventhIsRefused() {
        val p = sorted("banksetuppreset", listOf(4151, 1163, 1127, 1079, 1201, 6570, 4716, 4718, 4720, 4722, 1725))
        click(p, BAR, 7)
        val gold = sent(p, BankSetups.PATTERN).let { cell(it, 4151) }
        fun named(text: String, name: String) = text.split('|').first { it.startsWith("K~$name~") }.substringAfterLast('~').split(' ').map(String::toInt)
        assertTrue(gold in named(pattern(p), "Melee"))
        assertEquals(listOf(cell(pattern(p), 4718)), named(pattern(p), "Dharok")) // the rest of it lies in the gold line
        click(p, SORT, 0, 1); click(p, CELLS, cell(screen(p), 4151), 1)
        assertEquals(4151, BankPresets.of(p)[0]?.worn?.get(3)?.id); assertEquals("Melee", BankPresets.of(p)[0]?.name)
        assertTrue(gold >= 0)
        click(p, SORT, 0, 1); click(p, CELLS, cell(screen(p), 4718), 1) // the whip has the gold line's place
        val dharok = BankPresets.of(p)[1]!!
        assertEquals(listOf(4716, 4718, 4720, 4722), listOf(0, 3, 4, 7).map { dharok.worn[it]?.id }); assertNull(dharok.worn[5], "two hands")
        repeat(6) { click(p, SORT, 0, 1); click(p, CELLS, cell(screen(p), 4716), 1) }
        assertEquals(6, BankPresets.of(p).count { it != null })
    }

    @Test fun nothingAnswersWithTheBankShut() {
        val p = sorted("banksetupshut", listOf(4151, 1163, 556))
        p.interfaceManager.close()
        val before = ids(p, 0)
        click(p, BAR, 7); drag(p, GRID, 0, GRID, 2); drag(p, CELLS, 0, CELLS, 1)
        assertEquals(before, ids(p, 0)); assertNull(state(p).saved)
    }
}

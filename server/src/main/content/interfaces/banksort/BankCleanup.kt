package content.interfaces.banksort

import content.skill.summoning.Pets
import core.api.playAudio
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Sounds
import platform.live.EconomyWatch

/**
 * Clean up bank, one of the Sort button's options: the bank under four headings (junk, gear outgrown, stacks worth little, the rest), where
 * items are marked and then destroyed together, after one question that shows them all. What is worth 100,000 or more, cannot be traded or belongs to
 * a quest is locked until the player unlocks it. What was destroyed can be taken back until they log out.
 *
 * An item that the game lets nobody drop or destroy, or that does something of its own when it goes, is not destroyed here.
 */
object BankCleanup {
    private const val DEAR = 100_000
    private const val SMALL_STACK = 10_000L
    private const val OUTGROWN_LEVEL = 40
    private const val REST = 3
    private val SECTIONS = listOf("Junk", "Outgrown gear and ammo", "Stacks worth under 10k", "Everything else")
    /** Low-level gear that is still used: staves that give runes, thrown weapons, rune arrows. */
    private val IN_USE = Regex("fire staff|mud staff|knife|dart|rune arrow", RegexOption.IGNORE_CASE)
    private val KEPT = setOf("money", "pouch", "capes", "every", "quest")

    /** What is marked and unlocked, by id and charge, and whether the question is open. */
    class View {
        val marked = LinkedHashSet<Int>()
        val unlocked = HashSet<Int>()
        var asking = false
        var cells: List<Int> = emptyList()
        fun open() { marked.clear(); asking = false }
        fun close() { open(); unlocked.clear() }
    }

    private class Entry(val item: Item, val piece: Piece) {
        val worth get() = piece.price.toLong() * item.amount
    }

    fun gp(n: Long): String = when {
        n >= 10_000_000 -> "${n / 1_000_000}m"
        n >= 1_000_000 -> "%.1fm".format(java.util.Locale.ROOT, n / 1e6)
        n >= 10_000 -> "${n / 1000}k"
        else -> "%,d".format(java.util.Locale.ROOT, n)
    }

    /** Whether the game lets go of [item] for good, and nothing else happens then. */
    private fun goes(item: Item): Boolean {
        val options = listOf("drop", "destroy", "dissolve")
        return options.any(item.definition::hasAction) && options.none { InteractionListeners.get(item.id, IntType.ITEM.ordinal, it) != null } && Pets.forId(item.id) == null
    }

    private fun guarded(e: Entry) = e.piece.price >= DEAR || e.piece.kind in KEPT || e.piece.kind != "junk" && (e.piece.price < 1 || !e.item.definition.isTradeable)
    private fun locked(view: View, e: Entry) = !goes(e.item) || e.item.idHash !in view.unlocked && guarded(e)

    /** What the bank holds, by heading. A placeholder and a potion kept in the potion storage are no items of the bank's. */
    private fun sections(player: Player, state: BankState): List<List<Entry>> {
        val out = SECTIONS.map { ArrayList<Entry>() }
        val entries = player.bank.toArray().filter { it != null && it.amount > 0 }.map { Entry(it, BankFacts.of(it.id, it.amount)) }
        val junk = BankPlan.junk(entries.map { it.piece }, state.setup?.moved.orEmpty())
        for (e in entries) {
            val (item, p) = e.item to e.piece
            out[when {
                p in junk -> 0
                p.kind == "junk" -> REST // the gear of who owns no better
                outgrown(item, p) -> 1
                p.price > 0 && e.worth < SMALL_STACK -> 2
                else -> REST
            }] += e
        }
        out[REST].sortWith(compareBy({ locked(state.screen.clean, it) }, { it.worth }))
        return out
    }

    private fun outgrown(item: Item, p: Piece) = p.slot >= 0 && p.kind in listOf("melee", "ranged", "magic") && p.level <= OUTGROWN_LEVEL && p.price > 0 &&
        p.set !in listOf("Void", "Slayer", "shared") && !IN_USE.containsMatchIn(p.name) &&
        !item.definition.getConfiguration(core.game.system.config.ItemConfigParser.HAS_SPECIAL, false)

    private fun marked(player: Player, view: View) = player.bank.toArray().filterNotNull().filter { it.amount > 0 && it.idHash in view.marked }.map { Entry(it, BankFacts.of(it.id, it.amount)) }

    fun text(player: Player, state: BankState): String {
        val view = state.screen.clean
        val marked = marked(player, view)
        val out = StringBuilder("clean~${marked.size}~${gp(marked.sumOf { it.worth })}~${state.destroyed.size}|")
        val cells = ArrayList<Int>()
        sections(player, state).forEachIndexed { n, section ->
            if (section.isEmpty()) return@forEachIndexed
            val all = if (n == REST) "-" else if (section.filterNot { locked(view, it) }.all { it.item.idHash in view.marked }) "1" else "0"
            out.append("C~${SECTIONS[n]}~${section.size}~${gp(section.sumOf { it.worth })}~$all~")
            out.append(section.joinToString(" ") { e -> "${e.item.id}${if (e.item.idHash in view.marked) "k" else ""}${if (locked(view, e)) "l" else ""}" }).append("|")
            section.mapTo(cells) { it.item.idHash }
        }
        if (view.asking && marked.isNotEmpty()) out.append("A~${marked.size}~${gp(marked.sumOf { it.worth })}~${marked.joinToString(" ") { it.item.id.toString() }}|")
        view.cells = cells
        return out.toString()
    }

    fun click(player: Player, state: BankState, button: Int, opcode: Int, slot: Int) {
        val view = state.screen.clean
        when (button) {
            BankSetupScreen.CELLS -> cell(player, view, view.cells.getOrNull(slot) ?: return, opcode)
            BankSetupScreen.BAR -> when (slot) {
                20 -> takeBack(player, state)
                21 -> view.marked.clear()
                22 -> view.asking = view.marked.isNotEmpty()
                23, 15 -> return BankSetupScreen.leave(player)
                24 -> { if (!view.asking) return; destroy(player, state) }
                25 -> view.asking = false
                in 30 until 30 + REST -> sections(player, state)[slot - 30].filterNot { locked(view, it) }.map { it.item.idHash }.let { if (view.marked.containsAll(it)) view.marked.removeAll(it.toSet()) else view.marked += it }
                else -> return
            }
            else -> return
        }
        BankSetupScreen.draw(player)
    }

    private fun cell(player: Player, view: View, hash: Int, opcode: Int) {
        val item = player.bank.toArray().find { it != null && it.amount > 0 && it.idHash == hash } ?: return
        val e = Entry(item, BankFacts.of(item.id, item.amount))
        fun say(text: String) = BankSetupScreen.say(player, "${item.name} $text")
        when (opcode) {
            155 -> when {
                !goes(item) -> say("can't be destroyed here.")
                locked(view, e) -> say("is locked${if (e.piece.price >= DEAR) ": worth ${gp(e.piece.price.toLong())}" else if (item.definition.isTradeable) "" else ": it cannot be traded"}. Right-click it to unlock.")
                else -> { view.marked += hash; view.asking = false }
            }
            196 -> { view.marked -= hash; view.asking = false }
            124 -> if (!goes(item)) say("can't be destroyed here.") else if (view.unlocked.add(hash) && guarded(e)) say("can be marked now.")
        }
    }

    private fun destroy(player: Player, state: BankState) {
        val view = state.screen.clean
        var n = 0
        for (e in marked(player, view)) {
            if (locked(view, e)) continue
            val item = Item(e.item.id, e.item.amount, e.item.charge)
            if (!player.bank.remove(item, player.bank.getSlotHash(item), false)) continue
            state.destroyed += item
            EconomyWatch.passed(player, item.id, -item.amount.toLong())
            n++
        }
        view.open()
        player.bank.refresh()
        BankSetups.changed(player, gone = state.destroyed.takeLast(n).map { it.id }.toSet())
        if (n > 0) playAudio(player, Sounds.DESTROY_OBJECT_2381)
        BankSetupScreen.say(player, "Destroyed $n. $n bank ${if (n == 1) "space is" else "spaces are"} free.")
    }

    /** Everything destroyed goes back as a deposit; what the bank has no room for can still be taken back later. */
    private fun takeBack(player: Player, state: BankState) {
        val was = state.destroyed.toList()
        if (was.isEmpty()) return
        state.destroyed.clear()
        for (item in was) {
            if (player.bank.getMaximumAdd(item) >= item.amount && player.bank.deposit(Item(item.id, item.amount, item.charge), false)) EconomyWatch.passed(player, item.id, item.amount.toLong())
            else state.destroyed += item
        }
        player.bank.refresh()
        BankSetups.changed(player, back = (was - state.destroyed.toSet()).map { it.id }.toSet())
        val n = was.size - state.destroyed.size
        BankSetupScreen.say(player, "$n ${if (n == 1) "item is" else "items are"} back in your bank." + if (state.destroyed.isEmpty()) "" else " There is no room for the other ${state.destroyed.size}.")
    }
}

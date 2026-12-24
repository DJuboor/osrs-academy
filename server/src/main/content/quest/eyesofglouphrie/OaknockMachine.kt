package content.quest.eyesofglouphrie

import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ATTR_TARGETS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GOT_DISCS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.OPERATIONAL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.UNLOCKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.VB_TARGET
import core.api.*
import core.game.component.Component
import core.game.container.access.InterfaceContainer
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * Oaknock's machine and exchanger: the crystal disc puzzle, per player.
 *
 * A disc is worth its colour (red 1 ... violet 7) times its sides (circle 1, triangle 3, square 4, pentagon 5); the
 * machine panel's chart says so. The lock (interface 630) wants one disc worth the number it shows; the open machine
 * (interface 172) wants one disc, then two, then three, each group summing to its number; the exchanger (interface
 * 613) swaps up to three discs worth up to 35 for others of the same total. The discs are picked out of a side panel
 * (interface 602, the player's own inventory). The numbers are rolled once per player, so the server knows the
 * answer: [puzzleClicks] lists the clicks that solve the player's own machine for quest_helper and the tools.
 *
 * Interfaces and their varps are this cache's: the client scripts 1324-1327 draw each number (varbits 2510-2513)
 * and its lamp from the values in (varbits 2539-2542); varps 849-855 show the discs in the slots, 856 the disc in
 * hand, 1065-1070 the exchanger's in and out trays (script 1440).
 */
object OaknockMachine {
    const val LOCK = 630
    const val OPERATE = 172
    const val EXCHANGER = 613
    const val SIDE = 602

    // lock
    const val LOCK_INSERT = 8
    const val LOCK_UNLOCK = 12
    // open machine
    val OP_INSERT = intArrayOf(21, 22, 23)
    val OP_ACTIVATE = intArrayOf(24, 25, 26, 36)
    const val OP_CANCEL = 35
    // exchanger
    val EX_INSERT = intArrayOf(20, 21)
    const val EX_OPERATE = 4
    const val EX_CANCEL = 3

    const val VARP_LOCK = 849
    val VARP_OP = intArrayOf(850, 851, 852, 853, 854, 855)
    const val VARP_HAND = 856
    val VARP_EX_IN = intArrayOf(1065, 1066, 1067)
    val VARP_EX_OUT = intArrayOf(1068, 1069, 1070)
    const val VB_LOCK_VALUE = 2539
    val VB_OP_VALUE = intArrayOf(2540, 2541, 2542)

    const val ATTR_HELD = "/save:eyes:held"
    const val ATTR_LOCK = "/save:eyes:lock"
    const val ATTR_OP = "/save:eyes:op"
    const val ATTR_EX_IN = "/save:eyes:ex-in"
    const val ATTR_EX_OUT = "/save:eyes:ex-out"

    const val FIRST_DISC = 9597
    const val LAST_DISC = 9624
    /** Never offered by anyone: the 2009 machine has no yellow circle to give. */
    const val YELLOW_CIRCLE = 9605
    private val SIDES = intArrayOf(1, 3, 4, 5)
    /** Which group each of the six operate slots belongs to. */
    private val GROUP = intArrayOf(0, 1, 1, 2, 2, 2)

    fun isDisc(id: Int) = id in FIRST_DISC..LAST_DISC
    fun value(id: Int): Int = if (!isDisc(id)) 0 else ((id - FIRST_DISC) / 4 + 1) * SIDES[(id - FIRST_DISC) % 4]
    private val OBTAINABLE = (FIRST_DISC..LAST_DISC).filter { it != YELLOW_CIRCLE }
    /** Every value one disc can carry. */
    val SINGLE_VALUES = OBTAINABLE.map { value(it) }.distinct().sorted()
    /** Brimstail never hands out circles or red discs. */
    val BRIMSTAIL_DISCS = OBTAINABLE.filter { (it - FIRST_DISC) / 4 >= 1 && (it - FIRST_DISC) % 4 != 0 }
    fun discsOfValue(v: Int) = OBTAINABLE.filter { value(it) == v }
    fun name(id: Int) = getItemName(id).lowercase()

    // ---- saved state -------------------------------------------------------------------------------------------

    private fun ints(player: Player, attr: String, n: Int): IntArray {
        val s = getAttribute(player, attr, "")
        val parts = s.split(',').mapNotNull { it.trim().toIntOrNull() }
        return IntArray(n) { parts.getOrElse(it) { -1 } }
    }
    private fun store(player: Player, attr: String, v: IntArray) = setAttribute(player, attr, v.joinToString(","))

    fun held(player: Player) = getAttribute(player, ATTR_HELD, -1)
    fun lockDisc(player: Player) = getAttribute(player, ATTR_LOCK, -1)
    fun opDiscs(player: Player) = ints(player, ATTR_OP, 6)
    fun exIn(player: Player) = ints(player, ATTR_EX_IN, 3)
    fun exOut(player: Player) = ints(player, ATTR_EX_OUT, 3)

    /** The four numbers: the lock's, then the open machine's one-, two- and three-disc numbers. */
    fun targets(player: Player): IntArray {
        val t = ints(player, ATTR_TARGETS, 4)
        if (t.all { it > 0 }) return t
        val v = SINGLE_VALUES
        val roll = intArrayOf(
            v.random(),
            v.random(),
            generateSequence { v.random() + v.random() }.first { it <= 63 },
            generateSequence { v.random() + v.random() + v.random() }.first { it <= 63 })
        store(player, ATTR_TARGETS, roll)
        return roll
    }

    /** Whether every disc the player has, in the pack or the machines, is worth less than the numbers still to be met: the
     * exchanger keeps a disc's worth, so nothing but more discs helps. */
    fun short(player: Player): Boolean {
        val pack = player.inventory.toArray().filterNotNull().sumOf { value(it.id) * it.amount }
        val machines = (opDiscs(player) + exIn(player) + lockDisc(player)).sumOf { value(it) }
        val t = targets(player)
        return pack + machines < t.drop(1).sum() + if (EyesOfGlouphrie.stage(player) < UNLOCKED) t[0] else 0
    }

    fun groupSum(discs: IntArray, group: Int) = discs.indices.filter { GROUP[it] == group }.sumOf { value(discs[it]) }

    fun refresh(player: Player) {
        val stage = EyesOfGlouphrie.stage(player)
        val t = if (stage >= GOT_DISCS && stage < 100) targets(player) else IntArray(4)
        for (i in 0 until 4) setVarbit(player, VB_TARGET[i], t[i].coerceAtLeast(0))
        setVarp(player, VARP_HAND, held(player))
        setVarp(player, VARP_LOCK, lockDisc(player))
        setVarbit(player, VB_LOCK_VALUE, value(lockDisc(player)))
        val op = opDiscs(player)
        for (i in 0 until 6) setVarp(player, VARP_OP[i], op[i])
        for (g in 0 until 3) setVarbit(player, VB_OP_VALUE[g], groupSum(op, g).coerceAtMost(if (g == 0) 63 else 127))
        val ein = exIn(player); val eout = exOut(player)
        for (i in 0 until 3) { setVarp(player, VARP_EX_IN[i], ein[i]); setVarp(player, VARP_EX_OUT[i], eout[i]) }
    }

    /** Hand back every disc still in a slot (the lock, the machine, the exchanger's in tray) and forget the rest. */
    fun clear(player: Player) {
        val back = ArrayList<Int>()
        lockDisc(player).let { if (isDisc(it)) back.add(it) }
        opDiscs(player).filter { isDisc(it) }.forEach { back.add(it) }
        exIn(player).filter { isDisc(it) }.forEach { back.add(it) }
        removeAttributes(player, ATTR_HELD, ATTR_LOCK, ATTR_OP, ATTR_EX_IN, ATTR_EX_OUT)
        back.forEach { addItemOrDrop(player, it) }
        refresh(player)
    }

    // ---- opening ----------------------------------------------------------------------------------------------

    fun open(player: Player, iface: Int) {
        refresh(player)
        player.interfaceManager.open(Component(iface)).setCloseEvent { p, _ ->
            onClosed(p, iface)
            p.interfaceManager.closeSingleTab()
            true
        }
        player.interfaceManager.openSingleTab(Component(SIDE))
        showSide(player)
    }

    fun showSide(player: Player) {
        InterfaceContainer.generateItems(player, player.inventory.toArray(), arrayOf("Select"), SIDE, 0, 7, 4)
    }

    private fun onClosed(player: Player, iface: Int) {
        if (iface != EXCHANGER) return
        val out = exOut(player)
        val ins = exIn(player)
        if (out.any { isDisc(it) }) {
            // the offer shown in the window is taken as the exchanger closes
            out.filter { isDisc(it) }.forEach { addItemOrDrop(player, it) }
            sendMessage(player, "The discs shown in the window clunk out of the machine into your hands.")
        } else if (ins.any { isDisc(it) }) {
            ins.filter { isDisc(it) }.forEach { addItemOrDrop(player, it) }
            sendMessage(player, "The discs you put into the slot, clunk out into your hand.")
        }
        removeAttributes(player, ATTR_EX_IN, ATTR_EX_OUT)
        refresh(player)
    }

    // ---- the side panel ---------------------------------------------------------------------------------------

    fun select(player: Player, slot: Int) {
        val item = player.inventory[slot] ?: return
        if (!isDisc(item.id)) {
            sendMessage(player, "That won't fit in the machine.")
            return
        }
        setAttribute(player, ATTR_HELD, item.id)
        refresh(player)
    }

    /** Takes the disc in hand out of the inventory, or null with the cache's own complaint. */
    private fun takeHeld(player: Player, noneMessage: String): Int? {
        val held = held(player)
        if (!isDisc(held) || !inInventory(player, held)) {
            removeAttribute(player, ATTR_HELD)
            refresh(player)
            sendMessage(player, noneMessage)
            return null
        }
        removeItem(player, held)
        if (!inInventory(player, held)) removeAttribute(player, ATTR_HELD)
        return held
    }

    // ---- the lock ---------------------------------------------------------------------------------------------

    fun lockInsert(player: Player) {
        val disc = takeHeld(player, "No disc selected.") ?: return
        val old = lockDisc(player)
        if (isDisc(old)) addItemOrDrop(player, old)
        setAttribute(player, ATTR_LOCK, disc)
        refresh(player); showSide(player)
    }

    fun lockUnlock(player: Player) {
        val disc = lockDisc(player)
        if (!isDisc(disc) || value(disc) != targets(player)[0]) {
            sendMessage(player, "You have not unlocked the machine yet...")
            return
        }
        removeAttribute(player, ATTR_LOCK)
        addItemOrDrop(player, disc)
        closeInterface(player)
        EyesOfGlouphrie.setStage(player, UNLOCKED)
        sendMessage(player, "The front panel of the machine is unlocked! Well done.")
    }

    // ---- the open machine -------------------------------------------------------------------------------------

    fun opInsert(player: Player, group: Int) {
        val op = opDiscs(player)
        val free = op.indices.firstOrNull { GROUP[it] == group && !isDisc(op[it]) }
        if (free == null) {
            sendMessage(player, "There's no room for another disc in that slot.")
            return
        }
        val disc = takeHeld(player, "No disc selected.") ?: return
        op[free] = disc
        store(player, ATTR_OP, op)
        refresh(player); showSide(player)
    }

    fun opCancel(player: Player) {
        val op = opDiscs(player)
        op.filter { isDisc(it) }.forEach { addItemOrDrop(player, it) }
        removeAttribute(player, ATTR_OP)
        sendMessage(player, "The discs you have put in clunk out.")
        refresh(player); showSide(player)
    }

    fun solved(player: Player): Boolean {
        val op = opDiscs(player)
        val t = targets(player)
        return op.all { isDisc(it) } && (0 until 3).all { groupSum(op, it) == t[it + 1] }
    }

    fun opActivate(player: Player) {
        if (!solved(player)) {
            sendMessage(player, "The machine is still not fully operational.")
            return
        }
        removeAttribute(player, ATTR_OP)
        closeInterface(player)
        sendMessage(player, "The machine is now fully operational. Congratulations!")
        EyesOfGlouphrie.setStage(player, OPERATIONAL)
        EyesListeners.reveal(player)
    }

    // ---- the exchanger ----------------------------------------------------------------------------------------

    fun exInsert(player: Player) {
        if (exOut(player).any { isDisc(it) }) {
            sendMessage(player, "You cannot add more discs after you have exchanged.")
            return
        }
        val ins = exIn(player)
        val free = ins.indexOfFirst { !isDisc(it) }
        val held = held(player)
        if (free < 0 || (isDisc(held) && ins.sumOf { value(it) } + value(held) > 35)) {
            sendMessage(player, "The exchanger won't take any more than that.")
            return
        }
        val disc = takeHeld(player, "No coin selected.") ?: return
        ins[free] = disc
        store(player, ATTR_EX_IN, ins)
        refresh(player); showSide(player)
    }

    fun exOperate(player: Player) {
        val ins = exIn(player).filter { isDisc(it) }
        if (ins.isEmpty()) {
            sendMessage(player, "Not a lot happens. Maybe you need to insert a disc first...")
            return
        }
        store(player, ATTR_EX_OUT, offer(ins.sumOf { value(it) }, ins).let { o -> IntArray(3) { o.getOrElse(it) { -1 } } })
        sendMessage(player, "You hear the machine make some whirring noises.")
        refresh(player)
    }

    fun exCancel(player: Player) {
        val ins = exIn(player).filter { isDisc(it) }
        if (ins.isEmpty()) {
            sendMessage(player, "You press the button. Not a lot happens...")
            return
        }
        ins.forEach { addItemOrDrop(player, it) }
        removeAttributes(player, ATTR_EX_IN, ATTR_EX_OUT)
        sendMessage(player, "The discs you put into the slot, clunk out into your hand.")
        refresh(player); showSide(player)
    }

    /** One to three obtainable discs worth [total] between them, other than the ones put in when there is a choice. */
    fun offer(total: Int, given: List<Int>): List<Int> {
        var fallback: List<Int>? = null
        repeat(400) {
            val k = RandomFunction.random(1, 4)
            val picks = ArrayList<Int>()
            var left = total
            for (i in 0 until k - 1) {
                val options = OBTAINABLE.filter { value(it) < left }
                if (options.isEmpty()) break
                val d = options.random()
                picks.add(d); left -= value(d)
            }
            val last = discsOfValue(left)
            if (left > 0 && last.isNotEmpty()) {
                picks.add(last.random())
                if (picks.sorted() != given.sorted()) return picks
                fallback = picks
            }
        }
        return fallback ?: given
    }

    // ---- the answer -------------------------------------------------------------------------------------------

    /**
     * Toward a disc worth [want] at the exchanger: up to three carried discs summing to it (else the least over it, up
     * to 35) go in and the exchanger is operated. Its offer is taken when it closes (the next Unlock closes it); an
     * offer without the value is fed back in the same way. With too little to put in, Brimstail hands out more.
     */
    private fun exchange(player: Player, want: Int, have: List<Int>): List<Map<String, Any>> {
        val give = (1..3).flatMap { sets(have.indices.toList(), it) }.filter { s -> s.sumOf { value(have[it]) } in want..35 }
            .minByOrNull { s -> s.sumOf { value(have[it]) } * 4 + s.size }
            ?: return listOf(linkedMapOf("note" to "You carry no disc worth $want and too little to exchange for one: ask Brimstail for more."), brimstail(player))
        return exchange(player, give, have, "You carry no disc worth $want")
    }

    /** The exchanger's clicks for the discs at the places [give] of [have]. */
    private fun exchange(player: Player, give: List<Int>, have: List<Int>, why: String): List<Map<String, Any>> {
        val out = ArrayList<Map<String, Any>>()
        out.add(linkedMapOf("note" to "$why: put discs worth ${give.sumOf { value(have[it]) }} into Oaknock's exchanger and Operate it; its offer is yours as it closes."))
        out.add(linkedMapOf("object" to "Oaknock's exchanger", "x" to 2391, "y" to 9826, "option" to "Use"))
        // [have] lists the discs slot by slot, one entry per disc in a stack: the slot each entry is in
        val slotOf = player.inventory.toArray().withIndex().filter { (_, i) -> i != null && isDisc(i.id) }.flatMap { (s, i) -> List(i!!.amount) { s } }
        for (i in give) {
            out.add(linkedMapOf("interface" to SIDE, "component" to 0, "slot" to slotOf[i], "item" to have[i], "option" to "Select"))
            out.add(click(EXCHANGER, EX_INSERT[0], "Insert"))
        }
        out.add(click(EXCHANGER, EX_OPERATE, "Operate"))
        return out
    }

    private fun brimstail(player: Player) = linkedMapOf<String, Any>("npc" to "Brimstail", "x" to 2409, "y" to 9817, "option" to "Talk-to",
        "say" to if (EyesOfGlouphrie.stage(player) < UNLOCKED) "I can't work out what to do with these discs!" else "I think Oaknock's machine is now unlocked, what do I do now?")
    private fun click(iface: Int, component: Int, option: String) =
        linkedMapOf<String, Any>("interface" to iface, "component" to component, "option" to option)
    private fun pick(player: Player, id: Int): Map<String, Any>? {
        val slot = player.inventory.toArray().indexOfFirst { it != null && it.id == id }
        if (slot < 0) return null
        return linkedMapOf("interface" to SIDE, "component" to 0, "slot" to slot, "item" to id, "option" to "Select")
    }

    /** Every choice of [n] of [from]. */
    private fun sets(from: List<Int>, n: Int): List<List<Int>> = if (n == 0) listOf(emptyList()) else
        from.indices.flatMap { i -> sets(from.drop(i + 1), n - 1).map { listOf(from[i]) + it } }

    /**
     * The carried discs (places in [have]) that fill the machine's three groups, one disc worth t[1], two worth t[2] and
     * three worth t[3]: all of them, else the filling that uses the most discs, null for a group still to be made.
     */
    fun groups(have: List<Int>, t: IntArray): List<List<Int>?> {
        fun fill(g: Int, free: List<Int>): List<List<Int>?> {
            if (g == 3) return emptyList()
            var best: List<List<Int>?> = emptyList()
            // discs of the same worth fill a slot alike: one choice for each set of worths
            for (c in sets(free, g + 1).filter { s -> s.sumOf { value(have[it]) } == t[g + 1] }.distinctBy { s -> s.map { value(have[it]) }.sorted() } + listOf(null)) {
                val all = listOf(c) + fill(g + 1, free - (c ?: emptyList()).toSet())
                if (best.isEmpty() || all.sumOf { it?.size ?: 0 } > best.sumOf { it?.size ?: 0 }) best = all
                if (null !in best) break
            }
            return best
        }
        return fill(0, have.indices.toList())
    }

    /**
     * What to put into the exchanger when the discs do not fill the machine: never one of a group that is filled. The
     * least that can come back as the disc the next group lacks, else the most of the rest or,
     * half the time, any of it: the most alone can come round again for ever.
     */
    fun give(have: List<Int>, t: IntArray): List<Int> {
        val filled = groups(have, t)
        // a few of each size are choice enough: every triple of a full pack would hold up the game
        val spare = (have.indices - filled.filterNotNull().flatten().toSet()).sortedBy { value(have[it]) }.let { if (it.size <= 10) it else it.take(5) + it.takeLast(5) }
        val g = filled.indexOf(null)
        fun worth(s: List<Int>) = s.sumOf { value(have[it]) }
        val toward = sets(spare, g).flatMap { c ->
            val last = t[g + 1] - worth(c)
            if (last <= 0 || discsOfValue(last).isEmpty()) emptyList()
            else (1..3).flatMap { sets(spare - c.toSet(), it) }.filter { worth(it) in last..35 }.map { it to (worth(it) - last) * 4 + it.size }
        }
        toward.minByOrNull { it.second }?.let { return it.first }
        val any = (1..3).flatMap { sets(spare.ifEmpty { have.indices.toList() }, it) }.filter { worth(it) <= 35 }
        return if (RandomFunction.random(2) == 0) any.random() else any.maxBy { worth(it) * 4 + it.size }
    }

    /** Assigns inventory discs to the open machine's three groups, or null if the inventory cannot. */
    fun assignment(have: List<Int>, t: IntArray, already: IntArray): List<List<Int>>? {
        val need = (0 until 3).map { g -> intArrayOf(1, 2, 3)[g] - already.indices.count { GROUP[it] == g && isDisc(already[it]) } }
        val needSum = (0 until 3).map { g -> t[g + 1] - groupSum(already, g) }
        val pool = have.toMutableList()
        val result = ArrayList<List<Int>>()
        fun choose(n: Int, sum: Int, from: List<Int>): List<Int>? {
            if (n == 0) return if (sum == 0) emptyList() else null
            for ((i, d) in from.withIndex()) {
                if (value(d) > sum) continue
                choose(n - 1, sum - value(d), from.drop(i + 1))?.let { return listOf(d) + it }
            }
            return null
        }
        for (g in 0 until 3) {
            val c = choose(need[g], needSum[g], pool.sortedByDescending { value(it) }) ?: return null
            c.forEach { pool.remove(it) }
            result.add(c)
        }
        return result
    }

    /**
     * The clicks that open this player's lock or start their machine with the discs they carry, or, when they lack
     * the discs, one entry saying which values to get (from the exchanger or Brimstail). Null outside the puzzle.
     */
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        val stage = EyesOfGlouphrie.stage(player)
        if (stage !in GOT_DISCS until OPERATIONAL) return null
        val t = targets(player)
        val have = player.inventory.toArray().filterNotNull().filter { isDisc(it.id) }.flatMap { i -> List(i.amount) { i.id } }
        val out = ArrayList<Map<String, Any>>()
        if (stage < UNLOCKED) {
            out.add(linkedMapOf("note" to "Unlock Oaknock's Machine: one disc worth ${t[0]} (${discsOfValue(t[0]).joinToString(" or ") { name(it) }})."))
            if (value(lockDisc(player)) != t[0]) {
                val d = have.firstOrNull { value(it) == t[0] }
                    ?: return out + exchange(player, t[0], have)
                out.add(pick(player, d)!!)
                out.add(click(LOCK, LOCK_INSERT, "Insert coin"))
            }
            out.add(click(LOCK, LOCK_UNLOCK, "Unlock machine"))
            return out
        }
        out.add(linkedMapOf("note" to "Operate Oaknock's Machine: one disc worth ${t[1]}, two worth ${t[2]}, three worth ${t[3]}."))
        val started = opDiscs(player).any { isDisc(it) }
        val a = if (started) assignment(have, t, opDiscs(player)) else groups(have, t).takeIf { null !in it }?.map { c -> c!!.map { have[it] } }
        if (a == null) {
            // discs left in the machine come back first: the exchanger's clicks name carried discs by slot
            if (started) return out + click(OPERATE, OP_CANCEL, "Cancel")
            if (short(player)) return out + listOf(linkedMapOf("note" to "Your discs are worth too little for those sums: ask Brimstail for more."), brimstail(player))
            return out + exchange(player, give(have, t), have, "Your discs do not make those sums yet")
        }
        for (g in 0 until 3) for (d in a[g]) {
            out.add(pick(player, d) ?: continue)
            out.add(click(OPERATE, OP_INSERT[g], "Insert coin"))
        }
        out.add(click(OPERATE, OP_ACTIVATE[3], "Activate machine"))
        return out
    }
}

/** Buttons of the lock, the open machine, the exchanger and the disc panel. */
class OaknockMachineInterfaces : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(OaknockMachine.SIDE) { player, _, _, _, slot, _ ->
            OaknockMachine.select(player, slot)
            return@on true
        }
        on(OaknockMachine.LOCK) { player, _, _, button, _, _ ->
            when (button) {
                OaknockMachine.LOCK_INSERT -> OaknockMachine.lockInsert(player)
                OaknockMachine.LOCK_UNLOCK -> OaknockMachine.lockUnlock(player)
            }
            return@on true
        }
        on(OaknockMachine.OPERATE) { player, _, _, button, _, _ ->
            when (button) {
                in OaknockMachine.OP_INSERT -> OaknockMachine.opInsert(player, OaknockMachine.OP_INSERT.indexOf(button))
                in OaknockMachine.OP_ACTIVATE -> OaknockMachine.opActivate(player)
                OaknockMachine.OP_CANCEL -> OaknockMachine.opCancel(player)
            }
            return@on true
        }
        on(OaknockMachine.EXCHANGER) { player, _, _, button, _, _ ->
            when (button) {
                in OaknockMachine.EX_INSERT -> OaknockMachine.exInsert(player)
                OaknockMachine.EX_OPERATE -> OaknockMachine.exOperate(player)
                OaknockMachine.EX_CANCEL -> OaknockMachine.exCancel(player)
            }
            return@on true
        }
    }
}

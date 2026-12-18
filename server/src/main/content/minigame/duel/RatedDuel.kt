package content.minigame.duel

import core.api.*
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.request.RequestModule
import core.game.node.entity.player.link.request.RequestType
import core.game.node.item.Item
import platform.agent.ToolError
import platform.live.Ladder
import platform.rl.Duel
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The Ladder's rated duels at the game client (platform.live.Ladder holds their rules). The challenge dialog's third row,
 * Rated Duel, with the player's rating: the challenger picks the ladder (duel-kits, or a bring-your-own-kit bracket) and
 * the other accepts as for any duel. On duel-kits both see the drawn kit on the duel-kits screen and accept it; on a
 * bracket each builds a kit (Equip Your Character, from the worn tab, made the kit builder) and seals it (Items Kept on
 * Death, made the seal). The Duel Arena's scoreboards' Rated duel builds a kit for a bracket alone: sealed, it queues on
 * the bracket's ladder. The cache tool builds the screens (DuelScreens.kt), whose component numbers these are.
 */
object RatedDuel {
    const val DIALOG = 640; const val KITS = 1192; const val BUILDER = 1193; const val SEAL = 1194; const val PACK = 1195
    private const val DUEL_TYPE_VARP = 283

    // the challenge dialog's third row
    const val RADIO = 29; const val TICK = 30; const val LABEL = 31; const val RATING = 32

    // the duel-kits screen
    private const val K_FOE = 14; private const val K_FOE_RATING = 16
    private const val K_RATING = 19; private const val K_RECORD = 21; private const val K_KIT = 26
    const val K_ACCEPT = 82; private const val K_DECLINE = 87; private const val K_STATUS = 92; private const val K_PACK = 97
    /** The kits the screen lists as radio rows (a row's name, its record one after, three apart). */
    private const val K_ROWS = 6

    /** The paperdoll's slots in the screens' order (equipment slots); each one's item is the screen's first + 3 per slot, its silhouette one before. */
    private val DOLL = intArrayOf(0, 1, 2, 13, 3, 4, 5, 7, 9, 10, 12)
    private const val K_DOLL = 51; private const val B_DOLL = 21

    // the kit builder
    private const val B_TITLE = 11; private const val B_WORTH = 52; private const val B_BAR_FILL = 56; private const val B_QUERY = 62
    private const val B_RESULT = 70; private const val RESULTS = 24; private const val B_FOUND = 118
    private const val B_SLOT = 119; private const val B_KIT = 135; private const val B_QTY = 137
    private const val B_SAVE = 153; private const val B_SELECT = 157; private const val B_DELETE = 161
    private const val BAR = 118

    // the seal
    private const val S_WORN = 16; private const val S_PACK = 28; private const val S_INFO = 58; private const val S_WORTH = 60; const val S_SEAL = 61

    /** The withdraw quantities: 1, 4, X (the amount asked), All. */
    private val QTYS = intArrayOf(1, 4, -1, Int.MAX_VALUE)

    private const val RATED = "duel:rated"
    /** The ladder a challenger picked, before the other accepts. */
    private const val PICKED = "rated:picked"
    /** The bracket a kit is being built for (its ladder): the worn tab's Equip Your Character and Items Kept on Death are the kit builder and the seal while set. */
    const val BUILDING = "rated:ladder"
    private const val KIT = "rated:kit"; private const val SLOT = "rated:slot"; private const val QTY = "rated:qty"; private const val X = "rated:x"
    private const val FOUND = "rated:found"

    // ---- the challenge ----

    /** The offer, its own chat line at the other's client ("wishes to duel with you (rated)", Accept challenge as a friendly offer's). */
    val REQUEST = RequestType("Sending rated duel offer...", ":duelrated:", object : RequestModule {
        override fun open(player: Player?, target: Player?) = accepted(player!!, target!!)
    })

    private fun rating(r: Double?) = r?.let { "%,d".format(it.roundToInt()) } ?: "new"

    /** The challenge dialog opened on [p]: Friendly chosen, the Rated row unticked, [p]'s duel-kits rating beside it. */
    @JvmStatic fun dialog(p: Player) {
        p.setAttribute(RATED, false)
        setComponentVisibility(p, DIALOG, TICK, true)
        setInterfaceText(p, rating(Ladder.standing(Ladder.personOf(p.username)).rating), DIALOG, RATING)
    }

    /** A row of the dialog chosen: Rated ([rated]) or not. */
    @JvmStatic fun choose(p: Player, rated: Boolean) {
        p.setAttribute(RATED, rated)
        setComponentVisibility(p, DIALOG, TICK, !rated)
        if (rated) { p.setAttribute("duel:staked", false); setVarp(p, DUEL_TYPE_VARP, 3 shl 26) }
    }

    @JvmStatic fun rated(p: Player): Boolean = p.getAttribute(RATED, false)

    /** Challenge! on Rated: [p] picks the ladder, then the offer goes to [other]. */
    @JvmStatic fun challenge(p: Player, other: Player) {
        p.interfaceManager.close()
        pickLadder(p, "Rated duel with ${other.username}:") { ladder ->
            p.setAttribute(PICKED, ladder)
            if (p.requestManager.request(other, REQUEST)) other.sendMessage("${p.username} offers a rated duel: ${describe(ladder)}.")
        }
    }

    private fun describe(ladder: String) = if (ladder == Ladder.KITS) "Fixed Gear, a kit drawn for both" else "bring your own kit, ${Ladder.bracketName(ladder)}"

    /** The Ladder's tabs as a choice: Fixed Gear (duel-kits), then each bring-your-own-kit bracket with its cap and level budget. */
    private fun tabs(): List<Pair<String, String>> = listOf(Ladder.KITS to "Fixed Gear: a kit drawn for you both") +
        Ladder.BRACKETS.map { (k, b) -> "${Ladder.BYOK}/$k" to "${b.tab}: ${b.gold?.let { "kit up to ${Ladder.short(it)}" } ?: "any kit"}, ${if (b.levels >= Ladder.MAXED.values.sum()) "every level 99" else "${b.levels} levels"}" }

    /** Asks [p] for a ladder: one of the Ladder's tabs ([tabs]). */
    fun pickLadder(p: Player, title: String, done: (String) -> Unit) {
        val tabs = tabs()
        sendDialogueOptions(p, title, *tabs.map { it.second }.toTypedArray())
        addDialogueAction(p) { _, b -> tabs.getOrNull(b - 2)?.let { done(it.first) } }
    }

    private val SHORT = listOf("Att", "Def", "Str", "HP", "Rng", "Pray", "Mag")

    /** Asks [p] how to spend [ladder]'s combat levels (Ladder.spends), then [done]; one way only (every level 99) is taken as is. */
    private fun pickLevels(p: Player, ladder: String, done: (Map<String, Int>) -> Unit) {
        val ways = Ladder.spends(ladder).entries.toList()
        if (ways.size == 1) return done(ways[0].value)
        sendDialogueOptions(p, "Spend your ${Ladder.bracket(ladder).levels} combat levels:", *ways.map { (k, v) ->
            "${k.replaceFirstChar { it.uppercase() }}: " + v.values.zip(SHORT).joinToString(" ") { (lv, s) -> "$lv $s" } }.toTypedArray())
        addDialogueAction(p) { _, b -> ways.getOrNull(b - 2)?.let { done(it.value) } }
    }

    /** [p] took up [challenger]'s rated duel: both into the Ladder, on the duel-kits screen or the kit builder. */
    fun accepted(p: Player, challenger: Player) {
        val ladder = challenger.getAttribute<String>(PICKED, null) ?: return
        challenger.removeAttribute(PICKED)
        val o = try {
            Ladder.challenge(challenger.username, Ladder.person(challenger.username), p.username, Ladder.person(p.username), ladder)
        } catch (e: ToolError) { for (x in listOf(p, challenger)) x.sendMessage("The rated duel is off: ${e.message}."); return }
        if (o.ladder == Ladder.KITS) { kitsScreen(challenger); kitsScreen(p); return }
        for (x in listOf(challenger, p)) {
            build(x, ladder)
            x.sendMessage("Build your kit for ${Ladder.bracketName(ladder)}, then seal it from the worn tab's Items Kept on Death.")
        }
    }

    // ---- the duel-kits screen ----

    /** What [b] carries, a pack slot each (stacks one slot): its other sets' pieces and items, potions, runes and food. */
    fun packOf(b: Duel.Build): List<Pair<Int, Int>> =
        ((b.sets.drop(1).flatten() + b.items).filter { it !in b.sets[0] }.distinct().map { it to 1 } +
            b.potions.flatMap { (ids, k) -> List(k) { ids[0] to 1 } } + b.runes +
            List(b.foods) { b.food to 1 } + List(b.combos) { b.combo to 1 }).take(Ladder.PACK)

    private fun kitsScreen(p: Player) {
        val o = Ladder.offer(p.username) ?: return
        val kit = o.kit ?: return
        p.interfaceManager.open(Component(KITS))
        val me = key(p.username); val foe = o.foe(me)
        setInterfaceText(p, foe.replace('_', ' ').replaceFirstChar { it.uppercase() }, KITS, K_FOE)
        setInterfaceText(p, rating(Ladder.standing(o.entrants[foe]).rating), KITS, K_FOE_RATING)
        val s = Ladder.standing(o.entrants[me])
        setInterfaceText(p, rating(s.rating), KITS, K_RATING)
        setInterfaceText(p, "${s.won}-${s.lost}", KITS, K_RECORD)
        // the radio rows: the drawn kit, then the kits most played, each with your record in it
        val played = Duel.KITS.filter { it.name != kit.name }.sortedByDescending { k -> s.byKit[k.name]?.sum() ?: 0 }
        (listOf(kit) + played).take(K_ROWS).forEachIndexed { i, k ->
            setInterfaceText(p, Ladder.kitName(k.name), KITS, K_KIT + 3 * i)
            setInterfaceText(p, s.byKit[k.name]?.let { "${it[0]}-${it[1]}" } ?: "-", KITS, K_KIT + 3 * i + 1)
        }
        worn(p, KITS, K_DOLL, kit.sets[0].associateBy { Duel.slot(it) }.mapValues { it.value to 1 } + listOfNotNull(kit.ammo?.let { 13 to it }))
        items(p, KITS, K_PACK, packOf(kit), Ladder.PACK)
        setInterfaceText(p, "", KITS, K_STATUS)
    }

    /** The paperdoll from [first] (an item each 3 components, its silhouette before it): [worn] by equipment slot. */
    private fun worn(p: Player, iface: Int, first: Int, worn: Map<Int, Pair<Int, Int>>) {
        DOLL.forEachIndexed { i, slot ->
            val w = worn[slot]
            setComponentVisibility(p, iface, first + 3 * i - 1, w != null)
            setComponentVisibility(p, iface, first + 3 * i, w == null)
            if (w != null) sendItemOnInterface(p, iface, first + 3 * i, w.first, w.second)
        }
    }

    /** [n] item components from [first] (a step of [step]), [items] in the first, the rest hidden. */
    private fun items(p: Player, iface: Int, first: Int, items: List<Pair<Int, Int>>, n: Int, step: Int = 1) {
        for (i in 0 until n) {
            val it = items.getOrNull(i)
            setComponentVisibility(p, iface, first + step * i, it == null)
            if (it != null) sendItemOnInterface(p, iface, first + step * i, it.first, it.second)
        }
    }

    private fun key(name: String) = platform.live.Live.key(name)

    private fun kitsClick(p: Player, button: Int) {
        val me = key(p.username)
        when (button) {
            K_ACCEPT -> {
                val o = Ladder.offer(me) ?: run { p.interfaceManager.close(); return }
                val foe = online(o.foe(me))
                try {
                    if (Ladder.accept(me) == null) {
                        setInterfaceText(p, "Waiting for the other player...", KITS, K_STATUS)
                        foe?.let { setInterfaceText(it, "The other player has accepted.", KITS, K_STATUS) }
                    }
                } catch (e: ToolError) { p.interfaceManager.close(); p.sendMessage("The rated duel is off: ${e.message}.") }
            }
            K_DECLINE -> p.interfaceManager.close()
        }
    }

    private fun online(name: String): Player? = core.game.world.repository.Repository.getPlayerByName(name)

    /** [p] left the duel-kits screen before the match: the challenge is off for both. */
    private fun kitsClosed(p: Player) {
        val me = key(p.username)
        val o = Ladder.offer(me) ?: return
        Ladder.dropOffer(me)
        online(o.foe(me))?.let { foe ->
            if (foe.interfaceManager.hasMainComponent(KITS)) foe.interfaceManager.close()
            foe.sendMessage("${p.username} declined the rated duel.")
        }
    }

    // ---- the kit builder ----

    /** The Duel Arena's scoreboard's Rated duel: a kit for a bracket of [p]'s pick, sealed onto its ladder. */
    fun scoreboard(p: Player) {
        p.removeAttribute(Tournament.REGISTERING) // a kit begun at a registrar and left: this one queues
        pickLadder(p, "Rated duel: the Ladder") { ladder ->
            if (ladder == Ladder.KITS) {
                try { Ladder.join(p.username, Ladder.person(p.username), Ladder.KITS); p.sendMessage("You queue for duel-kits: a kit is drawn when you are matched.") }
                catch (e: ToolError) { p.sendMessage("The Ladder: ${e.message}.") }
            } else {
                build(p, ladder)
                p.sendMessage("Build your kit for ${Ladder.bracketName(ladder)}, then seal it from the worn tab's Items Kept on Death.")
            }
        }
    }

    /** [p] builds a kit for [ladder]: its combat levels chosen ([pickLevels]), then the kit builder open, its slot 1 chosen. */
    fun build(p: Player, ladder: String) {
        p.setAttribute(BUILDING, ladder)
        pickLevels(p, ladder) { levels ->
            p.setAttribute(KIT, p.getAttribute(KIT, Ladder.Kit()).with(levels))
            openBuilder(p)
        }
    }

    /** Whether [p] builds a kit now: not in a duel or a Ladder seat, where the builder's preview (everyone's view of the
     *  player) would show the opponent a kit that is not worn. */
    private fun building(p: Player): Boolean = p.getAttribute<String>(BUILDING, null) != null &&
        p.getExtension<DuelSession>(DuelSession::class.java) == null && !platform.rl.Seat.seated(p)

    /** The worn tab's Equip Your Character while [p] builds a kit: the kit builder. */
    @JvmStatic fun builderInstead(p: Player): Boolean = building(p).also { if (it) openBuilder(p) }

    /** The worn tab's Items Kept on Death while [p] builds a kit: the seal. */
    @JvmStatic fun sealInstead(p: Player): Boolean = building(p).also { if (it) openSeal(p) }

    private fun kit(p: Player): Ladder.Kit = p.getAttribute(KIT, Ladder.Kit())
    private fun ladder(p: Player): String = p.getAttribute(BUILDING, Ladder.KITS)

    private fun openBuilder(p: Player) {
        p.interfaceManager.open(Component(BUILDER))
        p.interfaceManager.openSingleTab(Component(PACK))
        p.setAttribute("typed", { q: String -> search(p, q) })
        setInterfaceText(p, "Build your kit: ${Ladder.bracketName(ladder(p))}", BUILDER, B_TITLE)
        setInterfaceText(p, "", BUILDER, B_QUERY)
        search(p, "")
        drawKit(p)
        drawSlots(p)
        drawQty(p)
    }

    private val traded = ConcurrentHashMap<Int, Boolean>()
    private fun priceText(id: Int): String =
        if (traded.getOrPut(id) { core.game.ge.PriceIndex.canTrade(id) }) Ladder.short(Ladder.priceOf(id)) else "alch"

    /** The search's results for [query]: the first [RESULTS] the Ladder lists, their prices above them. */
    fun search(p: Player, query: String) {
        val found = Ladder.search(query)
        p.setAttribute(FOUND, found)
        for (i in 0 until RESULTS) {
            val id = found.getOrNull(i)
            setComponentVisibility(p, BUILDER, B_RESULT + 2 * i, id == null)
            setComponentVisibility(p, BUILDER, B_RESULT + 2 * i + 1, id == null)
            if (id != null) { sendItemOnInterface(p, BUILDER, B_RESULT + 2 * i, id, 1); setInterfaceText(p, priceText(id), BUILDER, B_RESULT + 2 * i + 1) }
        }
        setInterfaceText(p, if (query.isBlank()) "Type to search" else "${found.size} found", BUILDER, B_FOUND)
    }

    /** The kit on the paperdoll, the character and the side panel, and its worth against the budget. */
    private fun drawKit(p: Player) {
        val k = kit(p)
        worn(p, BUILDER, B_DOLL, k.worn)
        items(p, PACK, 1, k.pack, Ladder.PACK)
        p.appearance.preview = arrayOfNulls<Item>(14).also { a -> k.worn.forEach { (s, v) -> if (s in a.indices) a[s] = Item(v.first, v.second) } }
        p.appearance.sync()
        val budget = Ladder.budgetOf(ladder(p))
        val shown = Ladder.worthOf(k)
        setInterfaceText(p, "Kit: <col=ffffff>${Ladder.short(shown)}</col> ${budget?.let { "of ${Ladder.short(it)}" } ?: "no budget"}", BUILDER, B_WORTH)
        val fill = if (budget == null) 0 else (BAR * minOf(1.0, shown.toDouble() / budget)).roundToInt()
        p.packetDispatch.sendRepositionOnInterface(BUILDER, B_BAR_FILL, fill - BAR, 0)
    }

    private fun drawSlots(p: Player) {
        val saved = Ladder.kits(account(p))
        val chosen = p.getAttribute(SLOT, 1)
        for (n in 1..Ladder.SLOTS) {
            val c = B_SLOT + 4 * (n - 1)
            setComponentVisibility(p, BUILDER, c + 2, n != chosen)
            setInterfaceText(p, "<col=${if (n == chosen) "ff981f" else if (n in saved) "ffffff" else "786e5a"}>$n", BUILDER, c + 3)
        }
        setInterfaceText(p, "Kit $chosen", BUILDER, B_KIT)
    }

    private fun drawQty(p: Player) {
        val q = p.getAttribute(QTY, 0)
        for (i in QTYS.indices) {
            val c = B_QTY + 4 * i
            setComponentVisibility(p, BUILDER, c + 2, i != q)
            setInterfaceText(p, "<col=${if (i == q) "ff981f" else "ffffff"}>${listOf("1", "4", "X", "All")[i]}", BUILDER, c + 3)
        }
    }

    private fun account(p: Player) = platform.accounts.Characters.owner(key(p.username))

    private fun builderClick(p: Player, button: Int) {
        val ladder = ladder(p)
        when (button) {
            in B_RESULT until B_RESULT + 2 * RESULTS step 2 -> {
                val id = p.getAttribute<List<Int>>(FOUND, emptyList()).getOrNull((button - B_RESULT) / 2) ?: return
                val q = QTYS[p.getAttribute(QTY, 0)]
                change(p) { Ladder.add(it, id, if (q < 0) p.getAttribute(X, 1) else q, ladder) }
            }
            B_SAVE -> try { Ladder.saveKit(account(p), p.getAttribute(SLOT, 1), kit(p)); p.sendMessage("Kit ${p.getAttribute(SLOT, 1)} saved."); drawSlots(p) }
                catch (e: ToolError) { p.sendMessage(e.message ?: "") }
            B_SELECT -> {
                val k = Ladder.kits(account(p))[p.getAttribute(SLOT, 1)] ?: return p.sendMessage("Kit ${p.getAttribute(SLOT, 1)} is empty.")
                p.setAttribute(KIT, k.with(kit(p).stats)); drawKit(p)
            }
            B_DELETE -> try { Ladder.saveKit(account(p), p.getAttribute(SLOT, 1), null); drawSlots(p) } catch (e: ToolError) { p.sendMessage(e.message ?: "") }
            in B_SLOT until B_SLOT + 4 * Ladder.SLOTS step 4 -> { p.setAttribute(SLOT, (button - B_SLOT) / 4 + 1); drawSlots(p) }
            in B_QTY until B_QTY + 4 * QTYS.size step 4 -> {
                val i = (button - B_QTY) / 4
                if (QTYS[i] < 0) sendInputDialogue(p, true, "Enter amount:") { v -> p.setAttribute(X, maxOf(1, (v as? Int) ?: v.toString().toIntOrNull() ?: 1)); p.setAttribute(QTY, i); drawQty(p) }
                else { p.setAttribute(QTY, i); drawQty(p) }
            }
            else -> DOLL.indexOfFirst { B_DOLL + 3 * DOLL.indexOf(it) == button }.takeIf { it >= 0 }?.let { i -> change(p) { Ladder.unwear(it, DOLL[i]) } }
        }
    }

    /** The kit changed by [how] and drawn again; why not: a message. */
    private fun change(p: Player, how: (Ladder.Kit) -> Ladder.Kit) {
        try { p.setAttribute(KIT, how(kit(p))) } catch (e: ToolError) { p.sendMessage(e.message ?: "") }
        drawKit(p)
    }

    private fun packClick(p: Player, button: Int, opcode: Int) {
        val i = button - 1
        val have = kit(p).pack.getOrNull(i) ?: return
        change(p) { Ladder.drop(it, i, if (opcode == 155) 1 else have.second) }
    }

    private fun builderClosed(p: Player) {
        p.removeAttribute("typed")
        p.appearance.preview = null
        p.appearance.sync()
        p.interfaceManager.closeSingleTab()
    }

    // ---- the seal ----

    private fun openSeal(p: Player) {
        val k = kit(p); val ladder = ladder(p)
        p.interfaceManager.open(Component(SEAL))
        items(p, SEAL, S_WORN, k.worn.entries.sortedBy { it.key }.map { it.value }, 11)
        items(p, SEAL, S_PACK, k.pack, Ladder.PACK)
        val budget = Ladder.budgetOf(ladder)
        val worth = Ladder.worthOf(k)
        val why = try { Ladder.checked(k, ladder); null } catch (e: ToolError) { e.message }
        val o = Ladder.offer(key(p.username))
        val lines = listOf("Bracket:", "<col=ffffff>${Ladder.bracketName(ladder)}", "") +
            (if (why != null) listOf("<col=ff0000>Not yet: $why.") else if (p.getAttribute(Tournament.REGISTERING, 0) != 0)
                listOf("Sealed, it registers you with Registrar ${p.getAttribute(Tournament.REGISTERING, 0)}: the entry fee leaves your backpack.") else if (o != null) listOf("Your opponent's kit is sealed too; both are shown when the fight starts.")
            else listOf("Sealed, it queues on the bracket's ladder; your opponent's kit is sealed too, both shown when the fight starts."))
        setInterfaceText(p, lines.joinToString("<br>"), SEAL, S_INFO)
        setInterfaceText(p, "<col=ffffff>${"%,d".format(worth)}</col> ${budget?.let { "of ${Ladder.short(it)}" } ?: "(no budget)"}", SEAL, S_WORTH)
    }

    private fun sealClick(p: Player) {
        val me = key(p.username)
        val ladder = ladder(p)
        val sealed = try { Ladder.checked(kit(p), ladder) } catch (e: ToolError) { return p.sendMessage("The kit can't be sealed: ${e.message}.") }
        val o = Ladder.offer(me)
        val registrar = p.getAttribute(Tournament.REGISTERING, 0)
        try {
            if (registrar != 0) {
                val b = platform.live.Tournaments.register(p, Ladder.person(p.username), registrar, sealed)
                p.removeAttribute(Tournament.REGISTERING)
                p.sendMessage("Your kit is sealed: you are registered for Registrar $registrar's tournament, ${"%,d".format(b.fee)} coins paid.")
            } else if (o != null && o.ladder == ladder) {
                if (Ladder.accept(me, sealed) == null) p.sendMessage("Your kit is sealed: waiting for the other player's.")
            } else {
                Ladder.join(me, Ladder.person(p.username), ladder, sealed.first, sealed.second)
                p.sendMessage("Your kit is sealed: you queue on ${Ladder.bracketName(ladder)}.")
            }
        } catch (e: ToolError) { return p.sendMessage("${if (registrar != 0) "The registrar" else "The Ladder"}: ${e.message}.") }
        p.removeAttribute(BUILDING)
        p.interfaceManager.close()
    }

    class Screens : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(KITS) { p, _, _, button, _, _ -> kitsClick(p, button); true }
            onClose(KITS) { p, _ -> kitsClosed(p); true }
            on(BUILDER) { p, _, _, button, _, _ -> builderClick(p, button); true }
            onClose(BUILDER) { p, _ -> builderClosed(p); true }
            on(PACK) { p, _, opcode, button, _, _ -> packClick(p, button, opcode); true }
            on(SEAL) { p, _, _, button, _, _ -> if (button == S_SEAL) sealClick(p); true }
        }
    }
}

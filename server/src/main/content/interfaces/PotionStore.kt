package content.interfaces

import content.data.consumables.Consumables
import content.skill.herblore.UnfinishedPotion
import content.system.groupironman.GroupStorage
import core.api.PersistPlayer
import core.api.getAttribute
import core.api.getVarp
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.sendString
import core.api.setVarp
import core.game.container.impl.BankContainer
import core.cache.def.impl.ItemDefinition
import core.game.consumable.BarbarianMix
import core.game.consumable.Potion
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.rs09.consts.Items
import platform.agent.AgentSession

/**
 * OSRS's potion storage in the bank, which the academy client adds to 762 as a view
 * over the item grid like Show worn items (the client's AcademyPotionStore), built from the OSRS wiki's screenshot of it.
 *
 * Every potion of a kind is held as that kind's doses, and the vials they came in as one count, as OSRS holds them:
 * storing a potion adds its doses and a vial, taking one out takes its doses and a vial. A kind is listed once, as the
 * potion its doses are withdrawn as: the dose of the first potion stored, kept until every dose is out, as OSRS
 * remembers it, or the one the player picks with Doses > (n), OSRS's right-click dosage. With it, how many of those the doses make and the doses themselves. Withdraw-1/5/10/X/All take that many
 * potions, the last one smaller when the doses run short, noted if the bank is withdrawing notes; with no vial left,
 * "You don't have any vials." Up to [FAVOURITES] kinds are favourites, listed first and, as in OSRS, there only. Nothing here takes bank space.
 *
 * What goes in: with the view open, a storable potion or an empty vial deposited from the inventory (one, or Deposit
 * inventory); from any view while "Deposit potions here" is on (OSRS's bank setting "Always deposit to potion store"):
 * on for a person until they turn it off (one who deposits potions looks for them
 * here), off for a player the agent layer logged in or a scripted bot, whose bank code reads the bank's slots, not the
 * store; only a choice is saved ([State.deposit]), so an agent login's default never becomes the person's. And "Store
 * the bank's potions", the button's second op and, while the bank holds any, a button under the view's rows ([STORE],
 * counted in [VARP_BANKED]), moves every storable potion in the bank in, each leaving its slot as a withdrawal does.
 * A bank preset takes a potion from the store when the bank has none (BankPresets.withdraw).
 *
 * Show in bank (a linked slot showing the full-dose potions left, in the bank too): a kind's heart's second op ([HEART], persisted with the favourites in [State.shown]) gives it one
 * linked slot in the bank's grid, the kind's full-dose potion at the whole full potions its doses make (doses / its
 * full dose, rounded down: 2-dose deposits add up), 0 like a placeholder under one full potion. The slot is a
 * placeholder of that potion in [BankContainer] (amount 0: no item, so the bank's value, the agent layer's tools and
 * a quest's bank check see none, and the potion storage keeps every dose); only the bank sent to the client carries the
 * count ([view]). So it lives in a tab, drags, sorts where that potion would (BankSort sorts a placeholder as its item),
 * and Release all placeholders leaves it. Its Withdraw-1/5/10/X/All take full-dose potions from the store, doses and
 * vials as a row's withdrawal ([bankClick]); every deposit of the kind goes to the store, the setting on or off (the
 * bank's inventory deposits, Deposit inventory, a preset's banking and the bank's plain add: [routes]); a preset or a
 * search finds the potion as before. Showing a kind takes the bank's stacks of it into the store, the slot staying
 * where the kind first stood (else the new item's place: the tab viewed or the "new" one); hiding it, or Release on the
 * slot, takes the slot away. The slot still fills one of the bank's slots; the bank's space count leaves it out.
 *
 * Storable ([KINDS]): OSRS's list (its cache's enums 4826 and 4829) as far as this world has the potions: every
 * four-dose potion in Consumables, the potions that are not drunk ([UNDRUNK]), the barbarian mixes (two doses) and
 * Herblore's unfinished potions (one "dose" each) but those OSRS keeps out ([KEPT_OUT]). Past OSRS's list: the overload,
 * Guthix rest and the potions OSRS does not have. Not Stealing Creation's five-dose potions, which never leave that game.
 *
 * To the client: the rows as one container ([INV]), each the kind's item at its withdraw dose with the kind's doses as
 * its amount, favourites first, then potions by name, mixes by name, unfinished potions by name (OSRS's order); where each section starts in
 * the hidden text [SECTIONS] ("Favourites:0,Potions:2,Unfinished Potions:9"); the vials in [VARP_VIALS]; how many storable
 * potions the bank's slots hold in [VARP_BANKED]; and [VARP_STATE]: bit 0 this world has the store, bit 1 the view is
 * open, bit 2 deposits of potions go to it.
 */
object PotionStore {
    const val BANK = 762
    const val TOGGLE = 600 // the bar's last button (fixed mode: left of Show worn items): Potion storage, Store the bank's potions, Deposit potions here
    const val VIALS = 601 // the "Vials: n" count: Withdraw-1/5/10/X/All
    const val SECTIONS = 602
    const val STORE = 603 // the view's "Store the bank's potions"
    const val SHOWN = 604 // hidden text: the shown kinds' rows, then their linked slots' items ("0,3;2434,2440")
    const val CELL = 610 // 610..705: the row in container slot n
    const val CELLS = 96
    const val HEART = 710 // 710..805: its favourite heart; op 2 Show in bank / Hide from bank
    const val INV = 622 // past EquipStats.ALWAYS (621)
    const val VARP_STATE = 3500
    const val VARP_VIALS = 3501
    const val VARP_BANKED = 3510 // after the bank tabs' icons (BankTabIcons.VARP_ICON, 3502..3509)
    const val HAS = 1
    const val OPEN = 2
    const val DEPOSIT = 4
    const val FAVOURITES = 8
    const val VIAL = Items.VIAL_229
    private const val KEY = "academy:potion-store"
    private const val TOLD = "academy:potion-store-told"
    /** The IF button packets for a component's ops 1..10. */
    private val OPCODES = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64, 53, 9)
    private const val LAST_X = -2
    private const val X = -1
    /** A row's ops 1-6, then Doses > (1)..(4) as ops 7-10. */
    private val AMOUNTS = intArrayOf(1, 5, 10, LAST_X, X, Int.MAX_VALUE)

    /** A kind of potion: its items from the most doses to one. */
    class Kind(val ids: IntArray, val unfinished: Boolean, val mix: Boolean = false) {
        /** The kind's name in the save and its place in the lists: its full-dose item. */
        val key get() = ids[0]
        val full get() = ids.size
        /** Whether it goes in; one that does not ([KEPT_OUT]) but was stored before still lists and comes out. */
        val storable get() = key !in KEPT_OUT
        fun item(dose: Int) = ids[ids.size - dose]
        fun dose(id: Int) = ids.size - ids.indexOf(id)
        val name: String by lazy { ItemDefinition.forId(key).name.orEmpty() }
    }

    /** OSRS's storable potions that are not drunk: compost potion, Guthix balance, serum 207 and the weapon poisons. */
    private val UNDRUNK = listOf(
        intArrayOf(Items.COMPOST_POTION4_6470, Items.COMPOST_POTION3_6472, Items.COMPOST_POTION2_6474, Items.COMPOST_POTION1_6476),
        intArrayOf(Items.GUTHIX_BALANCE4_7660, Items.GUTHIX_BALANCE3_7662, Items.GUTHIX_BALANCE2_7664, Items.GUTHIX_BALANCE1_7666),
        intArrayOf(Items.SERUM_207_4_3408, Items.SERUM_207_3_3410, Items.SERUM_207_2_3412, Items.SERUM_207_1_3414),
        intArrayOf(Items.WEAPON_POISON_187), intArrayOf(Items.WEAPON_POISON_PLUS_5937), intArrayOf(Items.WEAPON_POISON_PLUS_PLUS_5940))

    /** The unfinished potions OSRS's storage does not take. */
    private val KEPT_OUT = setOf(Items.ROGUES_PURSE_POTIONUNF_4840, Items.MAGIC_ESSENCEUNF_9019, Items.WEAPON_POISON_PLUSUNF_5936,
        Items.WEAPON_POISON_PLUS_PLUSUNF_5939, Items.ANTIPOISON_PLUSUNF_5942, Items.ANTIPOISON_PLUS_PLUSUNF_5951)

    val KINDS: List<Kind> by lazy {
        (Consumables.values().map { it.consumable }.filterIsInstance<Potion>().filter { it.ids.size == 4 || it is BarbarianMix }.map { Kind(it.ids, false, it is BarbarianMix) } +
            UNDRUNK.map { Kind(it, false) } +
            UnfinishedPotion.values().map { Kind(intArrayOf(it.potion.id), true) }).distinctBy { it.key }
    }
    private val byItem: Map<Int, Kind> by lazy { KINDS.flatMap { k -> k.ids.map { it to k } }.toMap() }

    /** The kind [id] (a potion, noted or not) is a dose of, or null. */
    @JvmStatic fun kind(id: Int): Kind? = byItem[unnoted(id)]

    /** The kind [id] goes into the store as, or null: [kind] without those OSRS keeps out. */
    @JvmStatic fun accepts(id: Int): Kind? = kind(id)?.takeIf { it.storable }

    private fun unnoted(id: Int): Int = ItemDefinition.forId(id).let { if (it.isUnnoted) id else it.noteId }

    /** A player's store; [deposit]: whether potions deposited from any view go to it, as the player chose; null until they do ([deposits]). */
    class State(var deposit: Boolean? = null) {
        /** Doses by kind ([Kind.key]). */
        val doses = HashMap<Int, Int>()
        var vials = 0
        val favourites = HashSet<Int>()
        /** The dose a kind is withdrawn as: its first stored potion's, or the player's pick. */
        val withdrawAs = HashMap<Int, Int>()
        /** The kinds shown in the bank, each as one linked slot ([Kind.key]). */
        val shown = HashSet<Int>()

        /** The whole full-dose potions [kind]'s doses make: its linked slot's count. */
        fun count(kind: Kind) = (doses[kind.key] ?: 0) / kind.full

        /** [n] potions of [kind] at [dose] in, with their vials; the first in sets the dose the kind comes out as. */
        fun add(kind: Kind, dose: Int, n: Int) {
            if (n < 1) return
            val held = doses[kind.key] ?: 0
            if (held < 1) withdrawAs[kind.key] = dose
            doses[kind.key] = held + n * dose
            vials += n
        }

        fun dose(kind: Kind) = withdrawAs[kind.key]?.coerceIn(1, kind.full) ?: kind.full
    }

    /** Whether deposits go to the store until the player says: a person's do; an agent layer login's and a scripted bot's, whose code reads the bank's slots, do not. */
    private fun depositsByDefault(player: Player) = player.session !is AgentSession && !player.isArtificial

    @JvmStatic fun of(player: Player): State = player.getAttribute(KEY, null as State?) ?: State().also { player.setAttribute(KEY, it) }

    /** Whether potions deposited from any view go to the store: the player's choice, else the default for how they logged in. */
    fun deposits(player: Player): Boolean = of(player).deposit ?: depositsByDefault(player)

    private fun open(player: Player) = player.interfaceManager.hasMainComponent(BANK)

    /** Closes the view (Show worn items opened over it). */
    @JvmStatic fun closeView(player: Player) = setVarp(player, VARP_STATE, getVarp(player, VARP_STATE) and OPEN.inv())

    private fun viewing(player: Player) = open(player) && getVarp(player, VARP_STATE) and OPEN != 0

    /** The rows as the client lists them: favourites, then the other potions, mixes and unfinished potions holding doses; a kind has one row. */
    fun rows(state: State): List<Kind> {
        val inOrder = compareBy<Kind>({ it.unfinished }, { it.mix }, { it.name.lowercase() })
        val (favourites, others) = KINDS.sortedWith(inOrder).partition { it.key in state.favourites }
        return favourites + others.filter { (state.doses[it.key] ?: 0) > 0 || it.key in state.shown } // a shown kind stays listed, to hide it again
    }

    /** The bank opened: the client may show the button; the view starts closed. */
    @JvmStatic fun opened(player: Player) {
        setVarp(player, VARP_STATE, HAS or (if (deposits(player)) DEPOSIT else 0))
        refresh(player)
    }

    fun refresh(player: Player) {
        if (!open(player)) return sendLinked(player)
        val state = of(player)
        val rows = rows(state).take(CELLS)
        val items = rows.map { Item(it.item(state.dose(it)), state.doses[it.key] ?: 0) }.toTypedArray()
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -2, INV, items, CELLS, false))
        val potions = state.favourites.size.coerceAtMost(rows.size)
        val unfinished = rows.indices.firstOrNull { it >= potions && rows[it].unfinished } ?: rows.size
        sendString(player, "Favourites:0,Potions:$potions" + (if (unfinished < rows.size) ",Unfinished Potions:$unfinished" else ""), BANK, SECTIONS)
        // the shown rows, for their hearts' Show in bank or Hide from bank, and the linked slots' items, for the bank's value
        sendString(player, rows.indices.filter { rows[it].key in state.shown }.joinToString(",") + ";" + state.shown.joinToString(","), BANK, SHOWN)
        setVarp(player, VARP_VIALS, state.vials)
        sendBanked(player)
        sendLinked(player)
    }

    /** The kind whose linked slot holds [id] (a shown kind's full-dose potion), or null. */
    @JvmStatic fun linked(player: Player, id: Int): Kind? = if (id in of(player).shown) kind(id) else null

    /** Whether the bank's adding [id] goes to the store: a shown kind's potions never take a bank slot. */
    @JvmStatic fun routes(player: Player, id: Int): Boolean = accepts(id)?.let { it.key in of(player).shown } == true

    /** The bank as the client is sent it: each linked slot (a shown kind's placeholder) at its kind's count. */
    @JvmStatic fun view(player: Player, items: Array<Item?>): Array<Item?> {
        val state = of(player)
        if (state.shown.isEmpty()) return items
        return Array(items.size) { i ->
            val it = items[i]
            if (it != null && it.amount == 0 && it.id in state.shown) Item(it.id, state.count(kind(it.id)!!), it.charge) else it
        }
    }

    /** The linked slots' counts to the client's bank, open or not, as the store changes; not while it holds the group's storage or the PIN hides the bank. */
    private fun sendLinked(player: Player) {
        val bank = player.bank
        if (of(player).shown.isEmpty() || GroupStorage.shown(player) || BankContainer.hidden(player)) return
        val items = bank.toArray()
        val slots = items.indices.filter { items[it]?.let { i -> i.amount == 0 && linked(player, i.id) != null } == true }.toIntArray()
        if (slots.isNotEmpty()) PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, BANK, 64000, 95, view(player, items), false, *slots))
    }

    /** A shown kind's potions the bank was given ([routes]) into the store, doses and vials; true. */
    @JvmStatic fun store(player: Player, item: Item): Boolean {
        val kind = accepts(item.id) ?: return false
        of(player).add(kind, kind.dose(unnoted(item.id)), item.amount)
        refresh(player)
        return true
    }

    /**
     * Shows [kind] in the bank as a linked slot, or hides it. Shown, the bank's stacks of it go into the store, the slot
     * taking the place of its full-dose potion's (else of the first of its doses), or the new item's place.
     */
    fun show(player: Player, kind: Kind, on: Boolean) {
        val state = of(player)
        val bank = player.bank
        bank.tidy()
        val slotOf = { (0 until bank.capacity()).firstOrNull { bank.get(it)?.id == kind.key } }
        if (!on) {
            state.shown.remove(kind.key)
            slotOf()?.let { if (bank.get(it).amount == 0) bank.releasePlaceholder(it) }
            refresh(player)
            return
        }
        if (!kind.storable) return
        state.shown.add(kind.key)
        val anchor = slotOf() ?: (0 until bank.capacity()).firstOrNull { bank.get(it)?.let { i -> kind(i.id) == kind } == true }
        val first = if ((state.doses[kind.key] ?: 0) > 0) null else bank.toArray().firstOrNull { it != null && it.amount > 0 && kind(it.id) == kind }?.let { kind.dose(it.id) }
        fun take(item: Item) = state.add(kind, kind.dose(item.id), item.amount)
        if (anchor != null) {
            take(bank.get(anchor))
            bank.replace(Item(kind.key, 0), anchor, false) // a placeholder stays one (BankContainer.replace)
        }
        for (slot in bank.capacity() - 1 downTo 0) {
            val item = bank.get(slot) ?: continue
            if (item.amount < 1 || kind(item.id) != kind) continue
            take(item)
            bank.removeFromSlot(slot, item.amount)
        }
        if (first != null) state.withdrawAs[kind.key] = first // the bank's first of the kind, though its last went in first
        if (anchor == null && !bank.addPlaceholder(kind.key)) {
            state.shown.remove(kind.key)
            sendMessage(player, "Make a space in your bank, then use Show in bank on this potion.")
        }
        bank.refresh()
        bank.setTabConfigurations()
        refresh(player)
    }

    /**
     * A click on the bank's grid at [slot]: a linked slot's Withdraw-1/5/10/X/All take full-dose potions from the store,
     * Withdraw-All but one all but one, and Release (sent as Withdraw-All but one, under one full potion) hides the kind.
     * False for any other slot, and for Examine: the bank's own.
     */
    @JvmStatic fun bankClick(player: Player, slot: Int, opcode: Int): Boolean {
        val item = player.bank.get(slot) ?: return false
        if (item.amount != 0 || opcode == 9) return false
        val kind = linked(player, item.id) ?: return false
        val count = of(player).count(kind)
        when (opcode) {
            155 -> withdrawFull(player, kind, 1)
            196 -> withdrawFull(player, kind, 5)
            124 -> withdrawFull(player, kind, 10)
            199 -> amount(player, LAST_X) { withdrawFull(player, kind, it) }
            234 -> amount(player, X) { withdrawFull(player, kind, it) }
            168 -> withdrawFull(player, kind, count)
            166 -> if (count == 0) show(player, kind, false) else withdrawFull(player, kind, count - 1)
        }
        return true
    }

    /** Up to [amount] full-dose potions of [kind] from the store into the inventory (noted while the bank withdraws notes). */
    fun withdrawFull(player: Player, kind: Kind, amount: Int): Int {
        val state = of(player)
        val n = minOf(amount, state.count(kind))
        if (n < 1) return 0
        if (state.vials < 1) {
            sendMessage(player, "You don't have any vials.")
            return 0
        }
        val got = give(player, kind.key, minOf(n, state.vials))
        if (got < 1) {
            sendMessage(player, "Not enough space in your inventory.")
            return 0
        }
        take(state, kind, got * kind.full, got)
        player.inventory.update()
        refresh(player)
        return got
    }

    /** How many storable potions the bank's own slots hold, for the view's Store the bank's potions; as the bank changes too (BankContainer). */
    @JvmStatic fun sendBanked(player: Player) {
        val n = player.bank.toArray().sumOf { if (it != null && accepts(it.id) != null) it.amount.toLong() else 0L }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        setVarp(player, VARP_BANKED, n) // every time, as BankTabIcons.send
    }

    /** Whether a deposit of [item] from the inventory goes to the store and not the bank's tabs. */
    @JvmStatic fun takes(player: Player, item: Item): Boolean = when {
        accepts(item.id) != null -> viewing(player) || deposits(player) || routes(player, item.id)
        unnoted(item.id) == VIAL -> viewing(player)
        else -> false
    }

    /** Stores up to [amount] of the inventory's [slot] (a potion, or an empty vial); returns how many went in. */
    @JvmStatic fun deposit(player: Player, slot: Int, amount: Int): Int {
        val item = player.inventory.get(slot) ?: return 0
        val state = of(player)
        val kind = accepts(item.id)
        if (kind == null && unnoted(item.id) != VIAL) return 0
        val each = kind?.dose(unnoted(item.id)) ?: 0
        val held = if (kind != null) state.doses[kind.key] ?: 0 else 0
        val room = minOf(Int.MAX_VALUE - state.vials, if (each > 0) (Int.MAX_VALUE - held) / each else Int.MAX_VALUE)
        val n = minOf(amount, player.inventory.getAmount(item), room)
        if (n < 1 || !player.inventory.remove(Item(item.id, n), slot, false)) return 0
        if (kind != null) state.add(kind, each, n) else state.vials += n
        platform.live.EconomyWatch.passed(player, item.id, -n.toLong())
        player.inventory.update()
        refresh(player)
        if (!viewing(player) && player.getAttribute(TOLD, false) != true) { // once a login: where it went, and how to choose otherwise
            player.setAttribute(TOLD, true)
            sendMessage(player, "Your potions are safe in the bank's potion storage: click the potion rack button to see them.")
            sendMessage(player, "To keep potions in your bank tabs, right-click that button and choose Deposit potions here.")
        }
        return n
    }

    /** Takes [doses] of [kind] and a vial for each of the [potions] they went into, or nothing. */
    private fun take(state: State, kind: Kind, doses: Int, potions: Int): Boolean {
        val held = state.doses[kind.key] ?: 0
        if (doses < 1 || potions < 1 || doses > held || potions > state.vials) return false
        if (held == doses) state.doses.remove(kind.key) else state.doses[kind.key] = held - doses
        state.vials -= potions
        return true
    }

    /**
     * Withdraws up to [amount] potions of [kind] at the dose the player set, the last one smaller when the doses run
     * short, into the inventory (noted while the bank withdraws notes); returns how many came out.
     */
    fun withdraw(player: Player, kind: Kind, amount: Int): Int {
        val state = of(player)
        val dose = state.dose(kind)
        var left = minOf(amount, state.vials)
        if (amount > 0 && (state.doses[kind.key] ?: 0) > 0 && state.vials < 1) {
            sendMessage(player, "You don't have any vials.")
            return 0
        }
        var out = 0
        while (left > 0) {
            val held = state.doses[kind.key] ?: 0
            if (held < 1) break
            val d = minOf(dose, held) // the last potion holds what is left
            val n = if (d == dose) minOf(left, held / dose) else 1
            val got = give(player, kind.item(d), n)
            if (got < 1) {
                if (out == 0) sendMessage(player, "Not enough space in your inventory.")
                break
            }
            take(state, kind, got * d, got)
            out += got
            left -= got
            if (got < n) break
        }
        if (out > 0) {
            player.inventory.update()
            refresh(player)
        }
        return out
    }

    /** Puts up to [n] of [id] in the inventory, as notes while the bank withdraws them; returns how many fit. */
    private fun give(player: Player, id: Int, n: Int): Int {
        val note = ItemDefinition.forId(id).noteId
        val out = if (player.bank.isNoteItems && note > 0) note else id
        val fits = minOf(n, player.inventory.getMaximumAdd(Item(out)))
        return if (fits > 0 && player.inventory.add(Item(out, fits), false)) fits.also { platform.live.EconomyWatch.passed(player, out, it.toLong()) } else 0
    }

    /** A bank preset's potion the bank has none of: up to [n] of exactly [id] (unnoted) from the store; returns how many. */
    @JvmStatic fun withdrawExact(player: Player, id: Int, n: Int): Int {
        val kind = kind(id) ?: return 0
        val state = of(player)
        val d = kind.dose(id)
        val fits = minOf(n, (state.doses[kind.key] ?: 0) / d, state.vials, player.inventory.getMaximumAdd(Item(id)))
        if (fits < 1 || !player.inventory.add(Item(id, fits), false)) return 0
        take(state, kind, fits * d, fits)
        platform.live.EconomyWatch.passed(player, id, fits.toLong())
        refresh(player)
        return fits
    }

    /** Empty vials out of the store, as many as the inventory takes; returns how many. */
    fun withdrawVials(player: Player, amount: Int): Int {
        val state = of(player)
        val n = give(player, VIAL, minOf(amount, state.vials))
        if (n < 1) {
            sendMessage(player, if (state.vials < 1) "You don't have any vials." else "Not enough space in your inventory.")
            return 0
        }
        state.vials -= n
        player.inventory.update()
        refresh(player)
        return n
    }

    /** Every storable potion in the bank into the store, each leaving its slot as a withdrawal does; returns how many potions moved. */
    fun storeBank(player: Player): Int {
        val state = of(player)
        var moved = 0
        val first = HashMap<Kind, Int>() // each kind's first dose in the bank, for the kinds the store has none of
        for (item in player.bank.toArray()) if (item != null && item.amount > 0) accepts(item.id)?.let { if ((state.doses[it.key] ?: 0) < 1) first.putIfAbsent(it, it.dose(item.id)) }
        for (slot in player.bank.capacity() - 1 downTo 0) {
            val item = player.bank.get(slot) ?: continue
            val kind = accepts(item.id) ?: continue
            val each = kind.dose(item.id)
            val held = state.doses[kind.key] ?: 0
            val n = minOf(item.amount, Int.MAX_VALUE - state.vials, (Int.MAX_VALUE - held) / each)
            if (n < 1 || !player.bank.removeFromSlot(slot, n)) continue
            state.add(kind, each, n)
            moved += n
        }
        first.forEach { (kind, dose) -> if ((state.doses[kind.key] ?: 0) > 0) state.withdrawAs[kind.key] = dose }
        if (moved > 0) player.bank.refresh()
        refresh(player)
        return moved
    }

    private fun storeBankSaying(player: Player) =
        storeBank(player).let { sendMessage(player, if (it > 0) "You store ${"%,d".format(it)} potions from your bank." else "Your bank holds no potions to store.") }

    /** A click on the store's button, vials or a row; false if [button] is none of them. */
    @JvmStatic fun click(player: Player, button: Int, opcode: Int): Boolean {
        if (!open(player)) return true
        val state = of(player)
        val op = OPCODES.indexOf(opcode)
        when (button) {
            TOGGLE -> when (op) {
                0 -> {
                    setVarp(player, VARP_STATE, getVarp(player, VARP_STATE) xor OPEN)
                    if (viewing(player)) setVarp(player, BankWorn.VARP_OPEN, 0, true) // one view over the grid at a time
                    refresh(player)
                }
                1 -> storeBankSaying(player)
                2 -> {
                    val on = !deposits(player)
                    state.deposit = on
                    setVarp(player, VARP_STATE, (getVarp(player, VARP_STATE) and DEPOSIT.inv()) or (if (on) DEPOSIT else 0))
                    sendMessage(player, if (on) "Potions you deposit now go to your potion storage." else "Potions you deposit now go to your bank, unless the potion storage is open.")
                }
            }
            STORE -> storeBankSaying(player)
            VIALS -> if (op in 0..5) amount(player, AMOUNTS[op]) { withdrawVials(player, it) }
            in CELL until CELL + CELLS -> {
                val kind = rows(state).getOrNull(button - CELL) ?: return true
                when (op) {
                    in 0..5 -> amount(player, AMOUNTS[op]) { withdraw(player, kind, it) }
                    in 6..9 -> if (op - 5 <= kind.full) { state.withdrawAs[kind.key] = op - 5; refresh(player) }
                }
            }
            in HEART until HEART + CELLS -> {
                val kind = rows(state).getOrNull(button - HEART) ?: return true
                if (op == 1) return true.also { show(player, kind, kind.key !in state.shown) }
                if (!state.favourites.remove(kind.key)) {
                    if (state.favourites.size >= FAVOURITES) sendMessage(player, "You can have at most $FAVOURITES favourite potions.")
                    else {
                        state.favourites.add(kind.key)
                        if (kind.key !in state.shown) show(player, kind, true)
                    }
                }
                refresh(player)
            }
            else -> return false
        }
        return true
    }

    /** Runs [move] with what an op's amount stands for: itself, the bank's last X, or a number asked for. */
    private fun amount(player: Player, amount: Int, move: (Int) -> Unit) {
        when (amount) {
            LAST_X -> move(player.bank.lastAmountX)
            X -> sendInputDialogue(player, true, "Enter amount:") { value -> (value as? Int)?.takeIf { it > 0 }?.let { player.bank.updateLastAmountX(it); if (open(player)) move(it) } }
            else -> move(amount)
        }
    }
}

/** Saves the store under "academyPotionStore" in the player's save. */
class PotionStoreSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val s = PotionStore.of(player)
        if (s.doses.isEmpty() && s.vials == 0 && s.favourites.isEmpty() && s.withdrawAs.isEmpty() && s.shown.isEmpty() && s.deposit == null) return
        fun map(m: Map<Int, Int>) = JSONObject().also { json -> m.forEach { (k, v) -> json[k.toString()] = v.toString() } }
        save["academyPotionStore"] = JSONObject().also {
            it["doses"] = map(s.doses)
            it["vials"] = s.vials.toString()
            it["favourites"] = JSONArray().also { a -> s.favourites.forEach { f -> a.add(f.toString()) } }
            it["withdrawAs"] = map(s.withdrawAs)
            it["shown"] = JSONArray().also { a -> s.shown.forEach { k -> a.add(k.toString()) } }
            s.deposit?.let { d -> it["deposit"] = d } // only a choice: an agent layer login's default is no person's
        }
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val json = data["academyPotionStore"] as? JSONObject ?: return
        val s = PotionStore.of(player)
        fun load(into: MutableMap<Int, Int>, key: String) = (json[key] as? JSONObject)?.forEach { (k, v) -> into[k.toString().toInt()] = v.toString().toInt() }
        load(s.doses, "doses")
        load(s.withdrawAs, "withdrawAs")
        s.vials = json["vials"]?.toString()?.toInt() ?: 0
        (json["favourites"] as? JSONArray)?.forEach { s.favourites.add(it.toString().toInt()) }
        (json["shown"] as? JSONArray)?.forEach { s.shown.add(it.toString().toInt()) }
        (json["deposit"] as? Boolean)?.let { s.deposit = it } // unsaved: the default for the login (deposits)
    }
}

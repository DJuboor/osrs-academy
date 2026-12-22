package content.minigame.dungeoneering

import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * Binding (the wiki's Dungeoneering page, Binding, 2010-2013; 2013's rules): an item found in a
 * dungeon is bound by its Bind option, becoming its "(b)" copy (601's 15775-16272, ours shifted), which every later
 * floor gives back. Since 13 November 2012 up to [pool] items are bound at once, and three loadouts of them are set up at
 * the Smuggler ([BindSetup]), each of up to [Floors.binds] items by Dungeoneering level (2013's five); the start-with
 * loadout's items come each floor. Apart from them one kind of ammunition (arrows or runes, 2013's captures), up to
 * [AMMO], binding more adding to the stack. A bound item starts each
 * floor worn where it can be (2011: "will always begin a raid with this item wielded"), the rest in the pack;
 * destroying a bound item unbinds it. The binds are kept between floors and logins; the items themselves, as all a
 * dungeon gives, stay behind when you leave.
 */
object Binds {
    /** 2013's Stacked task starts a floor with 225 of the one kind bound (2010's pages: 125). */
    const val AMMO = 225
    /** Items bound at once: 2013's ten, twelve with the Hard Daemonheim Tasks' aura. */
    fun pool(p: Player) = DaemonheimTasks.pool(p)
    const val LOADOUTS = 3
    private const val ITEMS = "/save:dg:binds"
    private const val START = "/save:dg:loadout-start"
    private fun loadoutKey(n: Int) = "/save:dg:loadout-$n"
    private const val AMMO_KIND = "/save:dg:bound-ammo"
    private const val AMMO_COUNT = "/save:dg:bound-ammo-count"

    /** The bound copies, ours: 601's 15775-16272 shifted. */
    val BOUND = Dg.obj(15775)..Dg.obj(16272)

    /** 530's sapphire, emerald, ruby and diamond amulets: 601 has their (b) copies, and the cache tool gives them Bind (Edits.kt). */
    val AMULETS = listOf(1694, 1696, 1698, 1700)

    /**
     * Each bindable item's bound copy, by its name with " (b)": a floor's own items (601 gives them the Bind option) and
     * the gem amulets.
     */
    val boundOf: Map<Int, Int> by lazy {
        val byName = BOUND.mapNotNull { id -> ItemDefinition.forId(id)?.name?.takeIf { it.endsWith(" (b)") }?.let { it.removeSuffix(" (b)").lowercase() to id } }.toMap()
        ((Dg.obj(15707)..Dg.obj(18329)).filter { it !in BOUND } + AMULETS).mapNotNull { id ->
            val d = ItemDefinition.forId(id) ?: return@mapNotNull null
            if (!d.isUnnoted) null else byName[d.name?.lowercase()]?.let { id to it }
        }.toMap()
    }

    /** The bound copy of Daemonheim's rune [id] ("... rune (b)"), cast as the rune itself; null for any other id. */
    fun boundRune(id: Int): Int? = boundOf[id]?.takeIf { ItemDefinition.forId(it)?.name?.endsWith("rune (b)") == true }

    fun isAmmo(id: Int): Boolean =ItemDefinition.forId(id)?.name?.let { it.endsWith("rune (b)") || it.contains("arrows") } == true

    fun items(p: Player): List<Int> = p.getAttribute(ITEMS, "").split(',').filter { it.isNotEmpty() }.map { it.toInt() }
    /** The bound ammunition: its kind and count, if any. */
    fun ammo(p: Player): List<Pair<Int, Int>> = listOfNotNull(p.getAttribute(AMMO_KIND, -1).takeIf { it > 0 }?.let { it to p.getAttribute(AMMO_COUNT, 0) })
    private fun saveItems(p: Player, ids: List<Int>) = setAttribute(p, ITEMS, ids.joinToString(","))

    /** [p]'s binds are [ids], bound copies, all in the start-with loadout, and [AMMO] of [ammo]: a bot companion comes with some. */
    fun keep(p: Player, ids: List<Int>, ammo: Int? = null) {
        saveItems(p, ids); saveLoadout(p, start(p), ids)
        if (ammo != null) { setAttribute(p, AMMO_KIND, ammo); setAttribute(p, AMMO_COUNT, AMMO) }
    }

    /** The bound items [p] may take onto a floor at their Dungeoneering level. */
    fun active(p: Player): Int = Floors.binds(getStatLevel(p, core.game.node.entity.skill.Skills.DUNGEONEERING))

    /** Loadout [n]'s bound items, in slot order (a loadout never set yet holds the first binds, as one saved before 2013's pool did). */
    fun loadout(p: Player, n: Int): List<Int> {
        val saved: String? = p.getAttribute(loadoutKey(n), null as String?)
        val ids = saved?.split(',')?.filter { it.isNotEmpty() }?.map { it.toInt() } ?: if (n == 0) items(p).take(active(p)) else emptyList()
        return ids.filter { it in items(p) }
    }
    private fun saveLoadout(p: Player, n: Int, ids: List<Int>) = setAttribute(p, loadoutKey(n), ids.joinToString(","))

    /** The loadout [p] starts each floor with. */
    fun start(p: Player): Int = p.getAttribute(START, 0)
    fun setStart(p: Player, n: Int) {
        if (n != start(p)) DaemonheimTasks.complete(p, DaemonheimTasks.Task.CHANGE_OF_DRESS)
        setAttribute(p, START, n)
    }

    /** Puts the bound [id] in loadout [n]'s next slot: null, or why not. */
    fun addTo(p: Player, n: Int, id: Int): String? {
        val have = loadout(p, n)
        if (id !in items(p)) return "That item isn't bound."
        if (id in have) return "That item is already in loadout ${n + 1}."
        if (have.size >= active(p)) return "You can only take ${active(p)} bound item${if (active(p) == 1) "" else "s"} into a dungeon at your level."
        saveLoadout(p, n, have + id)
        return null
    }

    /** Empties loadout [n]'s [slot]. */
    fun clear(p: Player, n: Int, slot: Int) = loadout(p, n).let { if (slot in it.indices) saveLoadout(p, n, it - it[slot]) }

    /**
     * Loadout [n] becomes [p]'s start-with one and is taken now: the bound items carried that it leaves out go back, its
     * own come as at a floor's start.
     */
    fun use(p: Player, n: Int) {
        setStart(p, n)
        val take = worn(p)
        for (id in items(p) - take.toSet()) {
            val k = amountInInventory(p, id)
            if (k > 0) p.inventory.remove(Item(id, k)) else if (p.equipment.getAmount(id) > 0) p.equipment.remove(Item(id, p.equipment.getAmount(id)))
        }
        for (id in take) if (amountInInventory(p, id) + p.equipment.getAmount(id) == 0) wear(p, id)
    }

    /** The start-with loadout's items, as many as [p]'s level allows. */
    fun worn(p: Player): List<Int> = loadout(p, start(p)).take(active(p))

    /** [p] binds the [item] in their pack: null, or why not. */
    fun bind(p: Player, item: Item): String? {
        if (Dungeon.of(p) == null) return "You can only bind items inside Daemonheim."
        val bound = boundOf[item.id] ?: return "You can't bind that."
        if (isAmmo(bound)) {
            val kind = p.getAttribute(AMMO_KIND, -1)
            if (kind > 0 && kind != bound) return "You already have ammunition bound: destroy it first."
            val have = if (kind == bound) p.getAttribute(AMMO_COUNT, 0) else 0
            val n = minOf(item.amount, AMMO - have)
            if (n <= 0) return "You can't bind more than $AMMO of your ammunition."
            if (!p.inventory.remove(Item(item.id, n))) return null
            p.inventory.add(Item(bound, n))
            setAttribute(p, AMMO_KIND, bound); setAttribute(p, AMMO_COUNT, have + n)
            return null
        }
        val have = items(p)
        if (bound in have) return "You already have that item bound."
        if (have.size >= pool(p)) return "You must destroy a currently bound item before you can bind another."
        val starting = loadout(p, start(p))
        if (!p.inventory.remove(Item(item.id, 1))) return null
        p.inventory.add(Item(bound, 1))
        saveItems(p, have + bound)
        if (starting.size < active(p)) saveLoadout(p, start(p), starting + bound) // it comes next floor while there is room
        return null
    }

    /** [p] destroys the bound [id] (from their pack or what they wear): it is unbound. */
    fun destroy(p: Player, id: Int) {
        val n = amountInInventory(p, id)
        if (n > 0) p.inventory.remove(Item(id, n)) else p.equipment.remove(Item(id, p.equipment.getAmount(id)))
        if (p.getAttribute(AMMO_KIND, -1) == id) { removeAttribute(p, AMMO_KIND); removeAttribute(p, AMMO_COUNT); return }
        val loadouts = (0 until LOADOUTS).map { loadout(p, it) }
        saveItems(p, items(p) - id)
        loadouts.forEachIndexed { n, ids -> saveLoadout(p, n, ids - id) }
    }

    /** [id] worn where it can be (what was there goes to the pack), else in the pack. */
    private fun wear(p: Player, id: Int) {
        val slot = equipSlot(id)
        if (slot == null) { addItemOrDrop(p, id); return }
        p.equipment[slot.ordinal]?.let { old -> p.equipment.remove(old); addItemOrDrop(p, old.id, old.amount) }
        if (!p.equipment.add(Item(id), true, false)) addItemOrDrop(p, id)
    }

    /** As a floor starts: the start-with loadout's items worn where they can be (what the kit put there goes to the pack), each ammunition up to [AMMO]. */
    fun give(p: Player) {
        for (id in worn(p)) wear(p, id)
        for ((id, n) in ammo(p)) {
            val count = minOf(n, AMMO)
            val slot = equipSlot(id)
            if (slot != null && p.equipment[slot.ordinal] == null) p.equipment.add(Item(id, count), true, false) else addItemOrDrop(p, id, count)
        }
    }
}

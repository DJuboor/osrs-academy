package content.interfaces

import content.skill.slayer.SlayerEquipmentFlags
import content.skill.summoning.BurdenBeast
import core.api.InputType
import core.api.PersistPlayer
import core.api.addDialogueAction
import core.api.getVarp
import core.api.sendDialogueOptions
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.sendString
import core.api.setVarp
import core.cache.def.impl.ItemDefinition
import core.game.global.action.EquipHandler
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import content.item.ItemFamily
import content.skill.prayer.AncientCurses
import content.skill.prayer.QuickPrayers
import content.skill.slayer.RewardItems
import content.skill.slayer.RunePouchVarps
import content.skill.slayer.SlayerRewards
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import java.util.concurrent.CompletableFuture

/**
 * One bank preset: what was worn (by equipment slot), the 28 inventory slots, what the beast of burden carried, and the
 * rune pouch's runes (null when no pouch was carried, which leaves the pouch alone on loading). [icon] is as the client
 * reads it ([BankPresets.VARP_ICON]): 0 none, an item's id + 1, or [BankPresets.SKILL_ICON] + a skill.
 */
class BankPreset(var name: String, var icon: Int = 0) {
    val worn = arrayOfNulls<Item>(14)
    val inventory = arrayOfNulls<Item>(28)
    val familiar = ArrayList<Item>()
    var pouch: LinkedHashMap<Int, Int>? = null
    /** The spellbook (its interface) and the quick-prayers (QuickPrayers' bits, the curses' with [curses]) it was saved with; null in one saved before they were kept. */
    var book: Int? = null
    var prayers: Int? = null
    var curses = false

    fun toJson(): JSONObject = JSONObject().also { json ->
        fun items(items: Array<Item?>) = JSONArray().also { a -> items.forEachIndexed { slot, it -> if (it != null) a.add(JSONArray().apply { add(slot); add(it.id); add(it.amount) }) } }
        json["name"] = name
        json["icon"] = icon
        json["worn"] = items(worn)
        json["inventory"] = items(inventory)
        json["familiar"] = items(familiar.toTypedArray())
        book?.let { json["book"] = it }
        prayers?.let { json["prayers"] = it; json["curses"] = curses }
        pouch?.let { p -> json["pouch"] = JSONObject().also { o -> p.forEach { (id, n) -> o[id.toString()] = n } } }
    }

    companion object {
        private fun int(v: Any?) = v.toString().toInt()

        fun parse(json: JSONObject): BankPreset = BankPreset(json["name"].toString(), int(json["icon"])).also { p ->
            fun read(key: String, put: (Int, Item) -> Unit) = (json[key] as? JSONArray)?.forEach {
                val e = it as JSONArray
                put(int(e[0]), Item(int(e[1]), int(e[2])))
            }
            read("worn") { slot, item -> p.worn[slot] = item }
            read("inventory") { slot, item -> p.inventory[slot] = item }
            read("familiar") { _, item -> p.familiar.add(item) }
            p.book = json["book"]?.let(::int)
            p.prayers = json["prayers"]?.let(::int)
            p.curses = json["curses"] == true
            (json["pouch"] as? JSONObject)?.let { o -> p.pouch = LinkedHashMap<Int, Int>().also { m -> o.forEach { (id, n) -> m[int(id)] = int(n) } } }
        }
    }
}

/** What a load did: items the bank was short of, what couldn't be worn, what stayed out for a full bank, and so on. */
class PresetReport {
    val missing = LinkedHashMap<String, Int>()
    val unworn = ArrayList<String>()
    var stayed = 0
    var noFamiliar = false
    var familiarFull = false
    /** What the setup asks for that a bank can't give: another spellbook, the other prayer book. */
    val notes = ArrayList<String>()

    fun miss(id: Int, n: Int) {
        if (n > 0) missing.merge(ItemDefinition.forId(id).name, n, Int::plus)
    }

    fun messages(name: String): List<String> {
        val out = ArrayList<String>()
        out += if (missing.isEmpty()) "Loaded $name." else "Loaded $name. Missing: " + missing.entries.joinToString(", ") { (n, c) -> if (c > 1) "$c x $n" else n } + "."
        if (unworn.isNotEmpty()) out += "You couldn't wear: " + unworn.joinToString(", ") + "."
        if (stayed > 0) out += "Your bank is full: ${if (stayed == 1) "an item" else "$stayed items"} stayed where ${if (stayed == 1) "it was" else "they were"}."
        if (noFamiliar) out += "You have no beast of burden: its items were skipped."
        if (familiarFull) out += "Your familiar couldn't take everything."
        out += notes
        return out
    }
}

/**
 * Bank presets (OSRS-style loadouts): up to [COUNT] (six) per player, each the worn equipment, the inventory's 28 slots, the
 * beast of burden's items and the rune pouch's runes. The academy client draws them as tabs down the bank's left side
 * (the client's AcademyBankPresets) once this world says it handles them ([VARP_FLAGS] bit 0). A tab's left click shows the
 * preset in place of the bank's grid ([preview]: Load, Save current setup, Cancel); its other ops are Save current setup,
 * Rename, Change icon, Delete and Load. Change icon opens the client's searchable picker (items, skills, OSRS's bosses).
 *
 * Loading goes through the bank's own deposit and withdrawal (placeholders, tabs and a full bank behave as for clicks):
 * whatever isn't in the preset is deposited, then the preset's items are withdrawn into their slots, worn through the
 * normal equip checks. Nothing is created or destroyed: a full bank leaves the rest where it is, and only free space
 * is withdrawn into.
 */
object BankPresets {
    const val COUNT = 6
    const val BANK = 762
    /** Bit 0: this world handles presets; bit 1 + i: preset i is saved. */
    const val VARP_FLAGS = 3404
    const val VARP_ICON = 3405 // 3405..3412: preset i's icon
    /** The tab whose icon is being picked (1-6, or [BankTabIcons.PICKER] + a bank tab), 0 with the picker closed. */
    const val VARP_PICKER = 3413
    /**
     * The preset shown in place of the grid (1-6 in the low byte), 0 with the bank's grid shown; + [PREVIEW_POUCH_BIT] if it
     * has a pouch part, [PREVIEW_ENHANCED_BIT] if the player's pouch is enhanced (its fourth slot open), [PREVIEW_FAMILIAR_BIT]
     * while the familiar's items are shown in place of the inventory, and the familiar's capacity from [PREVIEW_CAPACITY_SHIFT].
     */
    const val VARP_PREVIEW = 3414
    const val PREVIEW_POUCH_BIT = 1 shl 8
    const val PREVIEW_ENHANCED_BIT = 1 shl 9
    const val PREVIEW_FAMILIAR_BIT = 1 shl 10
    const val PREVIEW_CAPACITY_SHIFT = 11
    const val SKILL_ICON = 1 shl 16
    const val BOSS_ICON = 2 shl 16
    /** OSRS's boss icons the picker offers (the client's sprites/osrs/bosses), in this order. */
    val BOSSES = listOf("Chaos Elemental", "Commander Zilyana", "Corporeal Beast", "Dagannoth Prime", "Dagannoth Rex", "Dagannoth Supreme",
        "General Graardor", "Giant Mole", "Kalphite Queen", "King Black Dragon", "Kree'arra", "K'ril Tsutsaroth", "TzTok-Jad")
    const val TAB = 300 // 300..307
    const val NAME = 308 // 308..315: the tabs' names, as the client shows them
    /** The picker's results: a click's slot is the choice ([PICK_ITEM] + an item, [PICK_SKILL] + a skill, [PICK_BOSS] + a boss). */
    const val PICK = 316
    const val PICK_ITEM = 200
    const val PICK_SKILL = 30000
    const val PICK_BOSS = 31000
    const val PICK_CANCEL = 376
    const val PREVIEW_LOAD = 377
    const val PREVIEW_SAVE = 378
    const val PREVIEW_CANCEL = 379
    /** The preview's Inventory | Familiar switch. */
    const val PREVIEW_INVENTORY = 380
    const val PREVIEW_FAMILIAR = 381
    /** The preview's contents for the client, as inventories of these ids: worn (14), inventory (28), familiar, pouch (5). */
    const val INV_WORN = 617
    const val INV_INVENTORY = 618
    const val INV_FAMILIAR = 619
    const val INV_POUCH = 620
    private const val OP_VIEW = 155
    private const val OP_SAVE = 196
    private const val OP_RENAME = 124
    private const val OP_ICON = 199
    private const val OP_DELETE = 234
    private const val OP_LOAD = 168
    private const val OP_SHARE = 166
    private const val OP_IMPORT = 64
    private val shares = PresetShares()

    private const val KEY = "academy:bank-presets"

    @JvmStatic fun of(player: Player): Array<BankPreset?> = player.getAttribute(KEY, null as Array<BankPreset?>?)
        ?: arrayOfNulls<BankPreset>(COUNT).also { player.setAttribute(KEY, it) }

    /** The bank opened: the tabs' states, names and icons, the picker and the preview closed. */
    @JvmStatic fun opened(player: Player) {
        setVarp(player, VARP_PICKER, 0)
        setVarp(player, VARP_PREVIEW, 0)
        send(player)
    }

    fun send(player: Player) {
        val presets = of(player)
        var flags = 1
        presets.forEachIndexed { i, p ->
            if (p != null) flags = flags or (1 shl (i + 1))
            setVarp(player, VARP_ICON + i, p?.icon ?: 0)
            sendString(player, p?.name ?: "", BANK, NAME + i)
        }
        setVarp(player, VARP_FLAGS, flags)
    }

    /** A click on a tab, the picker or the preview; false if [button] is none of them. [slot]: the picker's choice. */
    @JvmStatic fun click(player: Player, button: Int, opcode: Int, slot: Int = -1): Boolean {
        val shown = getVarp(player, VARP_PREVIEW) and 0xFF
        when (button) {
            in TAB until TAB + COUNT -> tab(player, button - TAB, opcode)
            PICK -> pick(player, slot)
            PICK_CANCEL -> setVarp(player, VARP_PICKER, 0)
            PREVIEW_LOAD -> of(player).getOrNull(shown - 1)?.let { p ->
                if (!player.bank.isOpen) return true
                setVarp(player, VARP_PREVIEW, 0)
                load(player, p).messages(p.name).forEach { sendMessage(player, it) }
            }
            PREVIEW_SAVE -> if (shown > 0) saveAs(player, shown - 1)
            PREVIEW_CANCEL -> setVarp(player, VARP_PREVIEW, 0)
            PREVIEW_INVENTORY, PREVIEW_FAMILIAR -> if (shown > 0) {
                val v = getVarp(player, VARP_PREVIEW)
                setVarp(player, VARP_PREVIEW, if (button == PREVIEW_FAMILIAR) v or PREVIEW_FAMILIAR_BIT else v and PREVIEW_FAMILIAR_BIT.inv())
            }
            else -> return false
        }
        return true
    }

    private fun saveAs(player: Player, i: Int) {
        val presets = of(player)
        val old = presets[i]
        presets[i] = save(player, old?.name ?: "Preset ${i + 1}", old?.icon)
        sendMessage(player, "Saved your current setup as ${presets[i]!!.name}.")
        send(player)
        if (getVarp(player, VARP_PREVIEW) and 0xFF == i + 1) preview(player, i)
    }

    /** [question] to the setup store off the game thread; [then] with its answer on it, while the player is here. */
    private fun <T> ask(player: Player, question: () -> T, then: (T) -> Unit) {
        val answer = CompletableFuture.supplyAsync(question)
        GameWorld.Pulser.submit(object : Pulse(1, player) {
            override fun pulse(): Boolean {
                if (!player.isActive) return true
                if (!answer.isDone) return false
                if (answer.isCompletedExceptionally) sendMessage(player, "Setup codes can't be reached right now. Try again in a moment.")
                else then(answer.join())
                return true
            }
        })
    }

    /** A shared setup put in the empty preset [i], shown before anything moves. */
    internal fun import(player: Player, i: Int, copy: BankPreset?) {
        if (copy == null) return sendMessage(player, "There is no setup with that code.")
        if (of(player)[i] != null) return sendMessage(player, "Choose an empty preset.")
        of(player)[i] = copy
        send(player)
        preview(player, i)
        sendMessage(player, "Imported ${copy.name}. Check the preview before choosing Load.")
        (notes(player, copy) + PresetShares.alternatives(player, copy)).take(4).forEach { sendMessage(player, it) }
    }

    /** What is [worn] (by equipment slot) alone, as a new preset in the first empty one: which, or -1 when all are in use. */
    fun add(player: Player, name: String, worn: Map<Int, Item>): Int {
        val presets = of(player)
        val i = presets.indexOfFirst { it == null }
        if (i < 0) return -1
        presets[i] = BankPreset(name, ((worn[3] ?: worn.values.firstOrNull())?.id ?: -1) + 1).also { p -> worn.forEach { (slot, item) -> p.worn[slot] = item } }
        send(player)
        return i
    }

    private val BOOKS = mapOf(SpellBook.MODERN.interfaceId to "standard spellbook", SpellBook.ANCIENT.interfaceId to "Ancient Magicks", SpellBook.LUNAR.interfaceId to "Lunar spellbook")

    /** The books [preset] was saved with that [player] doesn't have open. */
    private fun notes(player: Player, preset: BankPreset): List<String> {
        val out = ArrayList<String>()
        val book = BOOKS[preset.book]
        if (book != null && preset.book != player.spellBookManager.spellBook) out += "This setup uses the $book."
        if (preset.prayers != null && preset.curses != AncientCurses.isCursing(player)) out += "This setup uses the ${if (preset.curses) "Ancient Curses" else "standard prayers"}."
        return out
    }

    private fun tab(player: Player, i: Int, opcode: Int) {
        val presets = of(player)
        val preset = presets[i]
        if (opcode == OP_SHARE || opcode == OP_IMPORT) {
            if (!player.bank.isOpen) return
            if (opcode == OP_SHARE && preset != null) {
                val setup = preset.toJson()
                ask(player, { shares.share(setup) }) { code ->
                    sendMessage(player, "Setup code $code works on every world. To use it, right-click an empty preset and choose Import setup.") // the client copies the code (AcademyChat.setupCode)
                }
            } else if (opcode == OP_IMPORT && preset == null) {
                sendInputDialogue(player, InputType.STRING_SHORT, "Paste or enter a setup code") { value ->
                    ask(player, { shares.find(value.toString()) }) { copy ->
                        if (player.bank.isOpen && !content.system.groupironman.GroupStorage.shown(player)) import(player, i, copy)
                    }
                }
            }
            return
        }
        if (preset == null || opcode == OP_SAVE) {
            if (opcode == OP_SAVE || opcode == OP_VIEW) saveAs(player, i)
            return
        }
        when (opcode) {
            OP_VIEW -> if (getVarp(player, VARP_PREVIEW) and 0xFF == i + 1) setVarp(player, VARP_PREVIEW, 0) else preview(player, i)
            OP_LOAD -> {
                if (!player.bank.isOpen) return
                setVarp(player, VARP_PREVIEW, 0)
                load(player, preset).messages(preset.name).forEach { sendMessage(player, it) }
            }
            OP_RENAME -> sendInputDialogue(player, InputType.STRING_SHORT, "Enter a name for this preset:") { value ->
                val name = value.toString().trim().take(20)
                if (name.isNotEmpty() && presets[i] === preset) {
                    preset.name = name.replaceFirstChar { it.uppercase() }
                    send(player)
                }
            }
            OP_ICON -> setVarp(player, VARP_PICKER, i + 1)
            OP_DELETE -> {
                sendDialogueOptions(player, "Delete ${preset.name}?", "Yes, delete it.", "No.")
                addDialogueAction(player) { p, b ->
                    if (b == 2 && presets[i] === preset) {
                        presets[i] = null
                        if (getVarp(p, VARP_PREVIEW) and 0xFF == i + 1) setVarp(p, VARP_PREVIEW, 0)
                        sendMessage(p, "Deleted ${preset.name}.")
                        send(p)
                    }
                }
            }
        }
    }

    /** Shows preset [i] in place of the grid: its worn items, inventory, familiar's items and pouch's runes. */
    fun preview(player: Player, i: Int) {
        val p = of(player)[i] ?: return
        fun inv(key: Int, items: Array<Item?>) = PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -2, key, items, items.size, false))
        inv(INV_WORN, p.worn.copyOf())
        inv(INV_INVENTORY, p.inventory.copyOf())
        inv(INV_FAMILIAR, Array(30) { p.familiar.getOrNull(it) })
        val runes = p.pouch?.entries?.toList() ?: emptyList()
        inv(INV_POUCH, Array(RunePouchVarps.SLOTS) { k -> runes.getOrNull(k)?.let { Item(it.key, it.value) } })
        // the familiar's grid: the summoned beast's size, else as many cells as were saved
        val capacity = (player.familiarManager.familiar as? BurdenBeast)?.container?.capacity() ?: p.familiar.size
        val familiarShown = getVarp(player, VARP_PREVIEW) and 0xFF == i + 1 && getVarp(player, VARP_PREVIEW) and PREVIEW_FAMILIAR_BIT != 0
        setVarp(player, VARP_PREVIEW, (i + 1) or (if (p.pouch != null) PREVIEW_POUCH_BIT else 0)
            or (if (SlayerRewards.of(player).enhancedPouch) PREVIEW_ENHANCED_BIT else 0) or (if (familiarShown) PREVIEW_FAMILIAR_BIT else 0)
            or (minOf(capacity, 30) shl PREVIEW_CAPACITY_SHIFT))
    }

    /** The icon a picker choice stands for, or null if it is no choice: a skill, a boss or a named item. */
    fun icon(choice: Int): Int? = when {
        choice >= PICK_BOSS -> (choice - PICK_BOSS).takeIf { it < BOSSES.size }?.let { BOSS_ICON + it }
        choice >= PICK_SKILL -> (choice - PICK_SKILL).takeIf { it < Skills.NUM_SKILLS }?.let { SKILL_ICON + it }
        choice >= PICK_ITEM && ItemDefinition.getDefinitions().containsKey(choice - PICK_ITEM) ->
            ItemDefinition.forId(choice - PICK_ITEM).name?.takeIf { it.isNotEmpty() && it != "null" }?.let { choice - PICK_ITEM + 1 }
        else -> null
    }

    private fun pick(player: Player, choice: Int) {
        val picking = getVarp(player, VARP_PICKER)
        if (picking > BankTabIcons.PICKER) return BankTabIcons.pick(player, picking - BankTabIcons.PICKER, choice)
        val preset = of(player).getOrNull(getVarp(player, VARP_PICKER) - 1) ?: return
        preset.icon = icon(choice) ?: return
        setVarp(player, VARP_PICKER, 0)
        send(player)
    }

    /** The player's current setup as a preset; its icon [icon], else the weapon, else the first item, else Attack's. */
    fun save(player: Player, name: String, icon: Int? = null): BankPreset {
        val p = BankPreset(name)
        for (slot in 0 until 14) p.worn[slot] = player.equipment.get(slot)?.let { Item(it.id, it.amount) }
        for (slot in 0 until 28) p.inventory[slot] = player.inventory.get(slot)?.let { Item(it.id, it.amount) }
        (player.familiarManager.familiar as? BurdenBeast)?.container?.toArray()?.filterNotNull()?.forEach { p.familiar.add(Item(it.id, it.amount)) }
        if (player.inventory.containsAtLeastOneItem(RewardItems.POUCHES)) p.pouch = LinkedHashMap(SlayerRewards.of(player).pouch.contents)
        p.book = player.spellBookManager.spellBook.takeIf { it in BOOKS }
        p.curses = AncientCurses.isCursing(player)
        p.prayers = QuickPrayers.mask(player)
        val first = player.equipment.get(3) ?: p.worn.firstOrNull { it != null } ?: p.inventory.firstOrNull { it != null }
        p.icon = icon ?: first?.let { it.toUnnotedItem().id + 1 } ?: SKILL_ICON
        return p
    }

    // ---- loading ----

    private val DOSE = Regex("""^(.*?)\s*\((\d+)\)$""")

    /** An item's family (its name less a trailing "(n)") and its n, 0 without one. */
    fun family(id: Int): Pair<String, Int> {
        val name = ItemDefinition.forId(id).name ?: ""
        val m = DOSE.find(name) ?: return name.lowercase() to 0
        return m.groupValues[1].lowercase() to m.groupValues[2].toInt()
    }

    /**
     * The bank slot to take [id] (unnoted) from: its own, else another variant of it (ItemFamily: a recoloured Max cape),
     * the least worn of a degrading family (a Barrows piece's 100 before its 25, its own state or not), else its family's
     * highest charge or dose; -1 for none.
     */
    fun source(player: Player, id: Int): Int {
        val bank = player.bank
        var variant = -1
        var variantRank = Int.MAX_VALUE
        var best = -1
        var bestN = -1
        val (fam, _) = family(id)
        for (slot in 0 until bank.capacity()) {
            val it = bank.get(slot) ?: continue
            if (it.amount < 1) continue
            if (ItemFamily.same(it.id, id)) {
                val rank = ItemFamily.rank(it.id)
                if (it.id == id && rank == 0) return slot
                if (rank < variantRank || rank == variantRank && it.id == id) {
                    variant = slot
                    variantRank = rank
                }
            }
            if (fam.isEmpty() || !ItemDefinition.forId(it.id).isUnnoted) continue
            val (f, n) = family(it.id)
            if (f == fam && n > bestN) {
                best = slot
                bestN = n
            }
        }
        return if (variant >= 0) variant else best
    }

    /** Loads [preset] from the open bank; what it couldn't do is in the report. */
    fun load(player: Player, preset: BankPreset): PresetReport {
        val r = PresetReport()
        val noting = player.bank.isNoteItems
        val beast = player.familiarManager.familiar as? BurdenBeast
        try {
            depositFamiliar(player, beast, preset, r)
            depositPouch(player, preset, r)
            depositInventory(player, preset, r)
            depositWorn(player, preset, r)
            player.bank.update()
            withdrawWorn(player, preset, r)
            fillPouch(player, preset, r)
            withdrawFamiliar(player, beast, preset, r)
            withdrawInventory(player, preset, r)
            r.notes += notes(player, preset)
            preset.prayers?.takeIf { it != 0 && preset.curses == AncientCurses.isCursing(player) }?.let { QuickPrayers.choose(player, it) }
        } finally {
            if (player.bank.isNoteItems != noting) player.bank.isNoteItems = noting
            player.bank.update()
            player.inventory.update()
            player.equipment.update()
        }
        return r
    }

    /** Room in the bank for [item] as a deposit (its unnoted form), as the bank's own deposit checks it. */
    private fun bankTakes(player: Player, item: Item): Boolean = player.bank.getMaximumAdd(Item(item.id, item.amount)) >= item.amount

    /** Whether the bank takes [item] at all; if not, the bank's own message, and it stays where it is. */
    private fun bankable(player: Player, item: Item): Boolean {
        if (player.bank.canAdd(item)) return true
        sendMessage(player, "A magical force prevents you from banking the ${item.name}.")
        return false
    }

    private fun depositFamiliar(player: Player, beast: BurdenBeast?, preset: BankPreset, r: PresetReport) {
        if (beast == null) {
            if (preset.familiar.isNotEmpty()) r.noFamiliar = true
            return
        }
        val keep = HashMap<Int, Int>()
        preset.familiar.forEach { keep.merge(it.id, it.amount, Int::plus) }
        val c = beast.container
        for (slot in 0 until c.capacity()) {
            val item = c.get(slot) ?: continue
            val kept = minOf(item.amount, keep[item.id] ?: 0)
            keep[item.id] = (keep[item.id] ?: 0) - kept
            val excess = item.amount - kept
            if (excess < 1) continue
            val out = Item(item.id, excess, item.charge)
            if (!bankable(player, item)) continue
            if (!bankTakes(player, out.toUnnotedItem())) { r.stayed++; continue }
            if (c.remove(out, slot, false)) player.bank.deposit(out.toUnnotedItem(), false) // the bank's beast of burden deposit (dumpContainer)
        }
        c.update()
    }

    private fun depositPouch(player: Player, preset: BankPreset, r: PresetReport) {
        val want = preset.pouch ?: return
        val pouch = SlayerRewards.of(player).pouch
        for ((id, n) in pouch.contents.entries.toList()) {
            val excess = n - (want[id] ?: 0)
            if (excess < 1) continue
            if (!bankTakes(player, Item(id, excess))) { r.stayed++; continue }
            pouch.take(id, excess)
            player.bank.deposit(Item(id, excess), false)
        }
        RunePouchVarps.send(player)
    }

    /** Each slot not holding its preset item goes to the bank, as Deposit-All; a stack over the preset's, its excess. */
    private fun depositInventory(player: Player, preset: BankPreset, r: PresetReport) {
        val inv = player.inventory
        for (slot in 0 until 28) {
            val item = inv.get(slot) ?: continue
            val want = preset.inventory[slot]
            val n = when {
                want == null || !ItemFamily.same(want.id, item.id) -> item.amount
                item.definition.isStackable -> item.amount - want.amount
                else -> 0
            }
            if (n < 1 || !bankable(player, item)) continue
            if (!bankTakes(player, Item(item.id, n).toUnnotedItem())) { r.stayed++; continue }
            player.bank.addItem(slot, n)
        }
    }

    /** As the bank's Deposit worn items, each slot not wearing its preset item (or wearing more of a stack). */
    private fun depositWorn(player: Player, preset: BankPreset, r: PresetReport) {
        val eq = player.equipment
        for (slot in 0 until 14) {
            val item = eq.get(slot) ?: continue
            val want = preset.worn[slot]
            val n = when {
                want == null || !ItemFamily.same(want.id, item.id) -> item.amount
                item.definition.isStackable -> item.amount - want.amount
                else -> 0
            }
            if (n < 1) continue
            val out = Item(item.id, n, item.charge)
            if (!bankable(player, item)) continue
            if (!bankTakes(player, out.toUnnotedItem())) { r.stayed++; continue }
            if (n == item.amount && !InteractionListeners.run(item.id, player, item, false)) {
                sendMessage(player, "A magical force prevents you from removing your ${item.name}.")
                continue
            }
            if (eq.remove(out, slot, false)) {
                player.bank.deposit(out.toUnnotedItem(), false)
                if (SlayerEquipmentFlags.isSlayerEq(item.id)) SlayerEquipmentFlags.updateFlags(player)
            }
        }
        eq.update()
    }

    /**
     * Withdraws up to [n] of [id] through the bank's own withdrawal (noted if [id] is a note), from its own slot or its
     * family's; returns how many came out. Only into free space: nothing when the inventory has no room.
     */
    private fun withdraw(player: Player, id: Int, n: Int): Int {
        val def = ItemDefinition.forId(id)
        val noted = !def.isUnnoted
        val unnoted = if (noted) def.noteId else id
        val slot = source(player, unnoted)
        if (slot < 0) return if (noted) 0 else PotionStore.withdrawExact(player, id, n) // a potion the bank has none of: the potion storage's
        val from = player.bank.get(slot)
        val outId = if (noted) ItemDefinition.forId(from.id).noteId else from.id
        if (noted && outId < 0) return 0
        val stackable = ItemDefinition.forId(outId).isStackable
        val amount = if (stackable) minOf(n, from.amount) else 1
        if (player.inventory.getMaximumAdd(Item(outId, amount)) < amount) return 0
        if (player.bank.isNoteItems != noted) player.bank.isNoteItems = noted
        val before = player.inventory.getAmount(outId)
        player.bank.takeItem(slot, amount)
        return player.inventory.getAmount(outId) - before
    }

    /** The inventory slot a withdrawal changed, against the inventory [before] it; -1 for none. */
    private fun landed(player: Player, before: Array<Item?>): Int {
        for (s in 0 until 28) {
            val now = player.inventory.get(s) ?: continue
            val was = before[s]
            if (was == null || was.id != now.id || was.amount != now.amount) return s
        }
        return -1
    }

    private fun withdrawWorn(player: Player, preset: BankPreset, r: PresetReport) {
        val eq = player.equipment
        for (slot in 0 until 14) {
            val want = preset.worn[slot] ?: continue
            val worn = eq.get(slot)
            if (worn != null && ItemFamily.same(worn.id, want.id)) {
                val more = want.amount - worn.amount
                if (more > 0 && worn.definition.isStackable) topUpWorn(player, want.id, more, r)
                continue
            }
            if (worn != null) { r.miss(want.id, want.amount); continue } // still wearing what the full bank couldn't take
            withRoom(player) { wearFromBank(player, slot, want, r) }
        }
    }

    private fun wearFromBank(player: Player, slot: Int, want: Item, r: PresetReport) {
        val before = player.inventory.toArray().copyOf()
        val stackable = ItemDefinition.forId(want.id).isStackable
        val got = withdraw(player, want.id, if (stackable) want.amount else 1)
        if (got < 1) return r.miss(want.id, want.amount)
        if (got < want.amount && stackable) r.miss(want.id, want.amount - got)
        val at = landed(player, before)
        val item = player.inventory.get(at) ?: return
        if (stackable && before[at] != null) { // onto a stack the inventory keeps: only what came out is worn
            if (!equipPart(player, item.id, got)) r.unworn += item.name
            return
        }
        EquipHandler().handleEquip(player, item)
        if (player.equipment.get(slot)?.id != item.id && player.inventory.get(at)?.id == item.id) r.unworn += item.name + " (in your inventory)"
    }

    private fun topUpWorn(player: Player, id: Int, n: Int, r: PresetReport) = withRoom(player) {
        val got = withdraw(player, id, n)
        if (got < n) r.miss(id, n - got)
        if (got > 0 && !equipPart(player, id, got)) r.unworn += ItemDefinition.forId(id).name
    }

    /**
     * Runs [block], which withdraws an item to wear, with a slot to pass it through when the inventory is full (already the
     * preset's 28): the last slot's item steps aside and goes back after. Anything [block] left in the slot (an item
     * that couldn't be worn) returns to the bank, as a full inventory has no room for it.
     */
    private fun withRoom(player: Player, block: () -> Unit) {
        val inv = player.inventory
        if (inv.freeSlots() > 0) return block()
        val slot = inv.capacity() - 1
        val held = inv.get(slot)
        inv.replace(null, slot, false)
        try {
            block()
        } finally {
            inv.get(slot)?.let { player.bank.addItem(slot, it.amount) }
            if (inv.get(slot) == null) inv.replace(held, slot, false)
            else if (!inv.add(held)) player.bank.deposit(held.toUnnotedItem(), false)
        }
    }

    /** Moves [n] of a stack from the inventory onto the worn stack, with the equip checks ([EquipmentContainer.add]). */
    private fun equipPart(player: Player, id: Int, n: Int): Boolean {
        val item = Item(id, n)
        if (!player.inventory.remove(item)) return false
        if (player.equipment.add(item, true, false)) return true
        player.inventory.add(item)
        return false
    }

    private fun fillPouch(player: Player, preset: BankPreset, r: PresetReport) {
        val want = preset.pouch ?: return
        val pouch = SlayerRewards.of(player).pouch
        for ((id, n) in want) {
            val need = minOf(n - pouch.amount(id), pouch.room(id))
            if (need < 1) { if (n > pouch.amount(id)) r.miss(id, n - pouch.amount(id)); continue }
            val got = withdraw(player, id, need)
            if (got > 0 && player.inventory.remove(Item(id, got))) pouch.add(id, got)
            r.miss(id, n - pouch.amount(id))
        }
        RunePouchVarps.send(player)
    }

    private fun withdrawFamiliar(player: Player, beast: BurdenBeast?, preset: BankPreset, r: PresetReport) {
        if (beast == null) return
        val c = beast.container
        val want = LinkedHashMap<Int, Int>()
        preset.familiar.forEach { want.merge(it.id, it.amount, Int::plus) }
        for ((id, n) in want) {
            var need = n - c.getAmount(id)
            val stackable = ItemDefinition.forId(id).isStackable
            while (need > 0) {
                val before = player.inventory.toArray().copyOf()
                val got = withdraw(player, id, need)
                if (got < 1) break
                val at = landed(player, before)
                val item = player.inventory.get(at) ?: break
                val had = c.getAmount(item.id)
                beast.transfer(if (stackable) Item(item.id, got) else item, got, false)
                val moved = c.getAmount(item.id) - had
                need -= moved
                if (moved < got) { // the familiar refused it (too valuable, full): back to the bank it came from
                    val back = player.inventory.getSlot(Item(item.id))
                    if (back >= 0) player.bank.addItem(back, got - moved)
                    r.familiarFull = true
                    break
                }
                if (stackable) break
            }
            r.miss(id, need)
        }
    }

    /** Each preset slot: kept if it already holds the item (a stack topped up), else withdrawn and moved into it. */
    private fun withdrawInventory(player: Player, preset: BankPreset, r: PresetReport) {
        val inv = player.inventory
        for (slot in 0 until 28) {
            val want = preset.inventory[slot] ?: continue
            val cur = inv.get(slot)
            if (cur != null && ItemFamily.same(cur.id, want.id)) {
                val more = want.amount - cur.amount
                if (more > 0 && cur.definition.isStackable) r.miss(want.id, more - withdraw(player, want.id, more))
                continue
            }
            val before = inv.toArray().copyOf()
            val got = withdraw(player, want.id, want.amount)
            if (got < 1) { r.miss(want.id, want.amount); continue }
            if (ItemDefinition.forId(want.id).isStackable) r.miss(want.id, want.amount - got)
            val at = landed(player, before)
            if (at < 0 || at == slot) continue
            val item = inv.get(at)
            val other = inv.get(slot) // something the bank couldn't take, or couldn't be worn: it swaps places
            inv.replace(other, at, false)
            inv.replace(item, slot, false)
        }
        inv.update()
    }
}

/** Saves the presets under "academyBankPresets" in the player's save. */
class BankPresetsSave : PersistPlayer {
    override fun savePlayer(player: Player, save: JSONObject) {
        val presets = BankPresets.of(player)
        if (presets.all { it == null }) return
        save["academyBankPresets"] = JSONObject().also { json -> presets.forEachIndexed { i, p -> if (p != null) json[i.toString()] = p.toJson() } }
    }

    override fun parsePlayer(player: Player, data: JSONObject) {
        val json = data["academyBankPresets"] as? JSONObject ?: return
        val presets = BankPresets.of(player)
        presets.fill(null)
        json.forEach { (i, p) -> i.toString().toIntOrNull()?.takeIf { it in 0 until BankPresets.COUNT }?.let { presets[it] = BankPreset.parse(p as JSONObject) } }
    }
}

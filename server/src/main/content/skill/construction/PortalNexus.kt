package content.skill.construction

import content.data.Quests
import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.Decoration
import content.skill.construction.ScryingPool
import content.quest.plaguecity.PlagueCityListeners
import content.quest.recipefordisaster.Guest
import core.api.getAttribute
import core.api.hasRequirement
import core.api.inInventory
import core.api.isQuestComplete
import core.api.sendMessage
import core.api.setAttribute
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone
import org.rs09.consts.Items

/**
 * OSRS's Portal Nexus on the portal chamber's teleport focus space, in its three tiers (Decoration's
 * MARBLE/GILDED/CRYSTALLINE_PORTAL_NEXUS; the locs, models and swirl are server/tools/cache's NEW_LOCS). As OSRS's:
 *
 * - A destination is OSRS's nexus teleport (its structs 450-1255, param 659 its id) where the place is in this world,
 *   added in Configuration once the player has its spell's Magic level (unboosted) and quest, for 1,000 times the
 *   spell's runes from the inventory, paid once. Each tier holds 4, 8 or 41; the slots' order is the menu's and its
 *   keys'. Taking one out costs its runes again to put back; Upgrade keeps them.
 * - Teleport goes to the left-click destination (the first slot unless one is ticked), Teleport Menu opens OSRS's
 *   window (the client's AcademyPortalNexus, on 530's unused 770) with the slots keyed 1-9 then A-Z, and Scry Mode looks
 *   at a place through the scrying pool's view instead (the Wilderness's only counted, as OSRS's).
 * - Marble and gilded have Upgrade (building mode), to the next tier for OSRS's upgrade materials.
 *
 * The window is one text (DATA) the world sends and the client lays out; its clicks come back as components.
 */
object PortalNexus {
    const val MARBLE = 42005
    const val GILDED = 42006
    const val CRYSTALLINE = 42007
    val SLOTS = mapOf(MARBLE to 4, GILDED to 8, CRYSTALLINE to 41)
    /** The tiers' models (server/tools/cache NEW_MODELS), drawn in the window. */
    private val MODELS = mapOf(MARBLE to 45720, GILDED to 45721, CRYSTALLINE to 45722)
    private val DECORATIONS = mapOf(MARBLE to Decoration.MARBLE_PORTAL_NEXUS, GILDED to Decoration.GILDED_PORTAL_NEXUS,
        CRYSTALLINE to Decoration.CRYSTALLINE_PORTAL_NEXUS)

    const val IFACE = 770
    // the window's components (the client's AcademyPortalNexus)
    const val CLOSE = 1
    const val DATA = 2
    const val TELEPORT_MODE = 3
    const val SCRY_MODE = 4
    const val ADD = 5
    const val REMOVE = 6
    const val LEFT_CLICK = 7
    const val DONE = 8
    const val CONFIRM = 9
    const val CANCEL = 10
    const val SET_LEFT = 11 // the >> to the right panel, as the Left-click tick
    const val LAST = 12
    private const val PREVIOUS = "/save:academy:nexus-last"
    const val ROW = 20 // 20..60: the teleport menu's rows, in slot order
    const val AVAILABLE = 61 // 61..101: Configuration's available list
    const val SLOT = 102 // 102..142: Configuration's slots
    private const val ROWS = 41

    /** The paid destinations in slot order, their ids comma-separated, and the ticked left-click one. */
    private const val PAID = "/save:academy:nexus-slots"
    private const val LEFT = "/save:academy:nexus-left"
    // the open window's state: its nexus, mode, Scry Mode, selection ("a3", "s1") and the change awaiting Confirm
    private const val OPEN = "academy:nexus-open"
    private const val CONFIG = "academy:nexus-config"
    private const val SCRY = "academy:nexus-scry"
    private const val SELECTED = "academy:nexus-selected"
    private const val PENDING = "academy:nexus-pending"

    class Destination(val id: Int, val name: String, val icon: Int, val location: Location, val magic: Int, val runes: List<Item>,
        val needs: (Player) -> Boolean = { true })

    private fun runes(vararg pairs: Pair<Int, Int>) = pairs.map { Item(it.first, it.second) }
    private val priestInPeril = { p: Player -> isQuestComplete(p, Quests.PRIEST_IN_PERIL) }
    private val desertTreasure = { p: Player -> isQuestComplete(p, Quests.DESERT_TREASURE) }
    private val lunarDiplomacy = { p: Player -> hasRequirement(p, Quests.LUNAR_DIPLOMACY, false) } // the quest
    private const val LAW = Items.LAW_RUNE_563
    private const val SOUL = Items.SOUL_RUNE_566
    private const val BLOOD = Items.BLOOD_RUNE_565
    private const val ASTRAL = Items.ASTRAL_RUNE_9075

    /**
     * OSRS's nexus destinations whose place this world has, in OSRS's order (param 659): id, name, icon (param 675),
     * Magic level (673) and runes (664-671), and the spell's quest; where to as this world's spell (or, for the
     * Arceuus places, as OSRS's) lands. Left out: the Grand Exchange, Seers' Village and Yanille variants (diary
     * options of Varrock, Camelot and Watchtower), Kourend, Civitas illa Fortis, the Arceuus Library, Battlefront,
     * Troll Stronghold, Weiss and the Cemetery (not in this world) and the Ape Atoll Dungeon (no landing spot known).
     */
    val DESTINATIONS: List<Destination> = listOf(
        Destination(1, "Varrock", 27, Location.create(3213, 3424, 0), 25, runes(LAW to 1000, Items.FIRE_RUNE_554 to 1000, Items.AIR_RUNE_556 to 3000)),
        Destination(2, "Lumbridge", 30, Location.create(3221, 3219, 0), 31, runes(LAW to 1000, Items.EARTH_RUNE_557 to 1000, Items.AIR_RUNE_556 to 3000)),
        Destination(3, "Falador", 33, Location.create(2965, 3378, 0), 37, runes(LAW to 1000, Items.WATER_RUNE_555 to 1000, Items.AIR_RUNE_556 to 3000)),
        Destination(4, "Camelot", 37, Location.create(2758, 3478, 0), 45, runes(LAW to 1000, Items.AIR_RUNE_556 to 5000)),
        Destination(5, "Ardougne", 54, Location.create(2662, 3307, 0), 51, runes(LAW to 2000, Items.WATER_RUNE_555 to 2000)) {
            getAttribute(it, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, false) },
        Destination(6, "Watchtower", 55, Location.create(2549, 3112, 0), 58, runes(LAW to 2000, Items.EARTH_RUNE_557 to 2000)) {
            isQuestComplete(it, Quests.WATCHTOWER) },
        Destination(7, "Senntisten", 342, Location.create(3320, 3338, 0), 60, runes(LAW to 2000, SOUL to 1000), desertTreasure),
        Destination(8, "Marim", 357, Location.create(2795, 2798, 1), 64,
            runes(LAW to 2000, Items.FIRE_RUNE_554 to 2000, Items.WATER_RUNE_555 to 2000, Items.BANANA_1964 to 1000)) { Guest.AWOWOGEI.freed(it) }, // bananas as notes: 1,000 don't fit a backpack otherwise
        Destination(9, "Kharyrll", 343, Location.create(3493, 3472, 0), 66, runes(LAW to 2000, BLOOD to 1000), desertTreasure),
        Destination(10, "Lunar Isle", 544, Location.create(2111, 3916, 0), 69, runes(LAW to 1000, ASTRAL to 2000, Items.EARTH_RUNE_557 to 2000), lunarDiplomacy),
        // academy: Trollheim (OSRS's 11), landing as the spell does (content.travel.Trollheim)
        Destination(11, "Trollheim", 323, Location.create(2891, 3678, 0), 61, runes(LAW to 2000, Items.FIRE_RUNE_554 to 2000)) {
            hasRequirement(it, Quests.EADGARS_RUSE, false) },
        Destination(12, "Waterbirth Island", 545, Location.create(2527, 3739, 0), 72, runes(LAW to 1000, ASTRAL to 2000, Items.WATER_RUNE_555 to 1000), lunarDiplomacy),
        Destination(13, "Fishing Guild", 555, Location.create(2611, 3393, 0), 85, runes(LAW to 3000, ASTRAL to 3000, Items.WATER_RUNE_555 to 10000), lunarDiplomacy),
        Destination(14, "Annakarl", 347, Location.create(3287, 3883, 0), 90, runes(LAW to 2000, BLOOD to 2000), desertTreasure),
        Destination(16, "Catherby", 556, Location.create(2804, 3433, 0), 87, runes(LAW to 3000, ASTRAL to 3000, Items.WATER_RUNE_555 to 10000), lunarDiplomacy),
        Destination(17, "Ghorrock", 348, Location.create(2972, 3873, 0), 96, runes(LAW to 2000, Items.WATER_RUNE_555 to 8000), desertTreasure),
        Destination(18, "Carrallanger", 346, Location.create(3217, 3676, 0), 84, runes(LAW to 2000, SOUL to 2000), desertTreasure),
        Destination(21, "Draynor Manor", 1253, Location.create(3108, 3352, 0), 17, runes(LAW to 1000, Items.EARTH_RUNE_557 to 1000, Items.WATER_RUNE_555 to 1000)),
        Destination(23, "Mind Altar", 1256, Location.create(2979, 3509, 0), 28, runes(LAW to 1000, Items.MIND_RUNE_558 to 2000)),
        Destination(24, "Salve Graveyard", 1258, Location.create(3433, 3461, 0), 34, runes(SOUL to 2000, LAW to 1000), priestInPeril),
        Destination(25, "Fenken' Castle", 1259, Location.create(3546, 3528, 0), 48, runes(SOUL to 1000, LAW to 1000, Items.EARTH_RUNE_557 to 1000), priestInPeril),
        Destination(26, "West Ardougne", 1260, Location.create(2500, 3291, 0), 61, runes(SOUL to 2000, LAW to 2000)) { isQuestComplete(it, Quests.BIOHAZARD) },
        Destination(27, "Harmony Island", 1261, Location.create(3797, 2866, 0), 65, runes(SOUL to 1000, LAW to 1000, Items.NATURE_RUNE_561 to 1000)) {
            isQuestComplete(it, Quests.THE_GREAT_BRAIN_ROBBERY) },
        Destination(29, "Barrows", 1262, Location.create(3565, 3316, 0), 83, runes(SOUL to 2000, BLOOD to 1000, LAW to 2000), priestInPeril),
    )

    fun byId(id: Int): Destination? = DESTINATIONS.firstOrNull { it.id == id }

    /** Whether the player may add [d]: its spell's Magic level, unboosted, and its quest. */
    fun eligible(player: Player, d: Destination): Boolean = player.skills.getStaticLevel(Skills.MAGIC) >= d.magic && d.needs(player)

    /** Whose nexus [player] is at: the owner of the house he stands in (a guest uses the owner's destinations, and changes nothing). */
    private fun owner(player: Player): Player = Poh.houseAt(player)?.let(HouseChests::owner) ?: player

    /** Every destination the owner has paid for, in slot order. */
    private fun paid(player: Player): List<Destination> =
        getAttribute(owner(player), PAID, "").split(",").mapNotNull { it.toIntOrNull()?.let(::byId) }

    /** The paid destinations [nexus] has slots for, in slot order: a lesser nexus shows only its tier's. */
    fun slots(player: Player, nexus: Int): List<Destination> = paid(player).take(SLOTS.getValue(nexus))

    private fun setSlots(player: Player, slots: List<Destination>) = setAttribute(player, PAID, slots.joinToString(",") { it.id.toString() })

    /** The destinations that can be added: eligible and not paid for. */
    fun available(player: Player): List<Destination> = paid(player).let { s -> DESTINATIONS.filter { it !in s && eligible(player, it) } }

    /** The destinations Configuration can't offer yet, with what each needs; null if none. The window leaves them out
     *  as OSRS's does, so without this a destination above the player's Magic looks lost. */
    fun lockedNote(player: Player): String? {
        val paid = paid(player)
        val magic = player.skills.getStaticLevel(Skills.MAGIC)
        val locked = DESTINATIONS.filter { it !in paid && !eligible(player, it) }.sortedBy { it.magic }
        if (locked.isEmpty()) return null
        return "Not yet available: " + locked.joinToString(", ") { d ->
            val needs = listOfNotNull("level ${d.magic} Magic".takeIf { magic < d.magic }, "its quest".takeIf { !d.needs(player) })
            "${d.name} (${needs.joinToString(" and ")})"
        } + "."
    }

    /** The left click's destination: the ticked one, else the first slot. */
    fun leftClick(player: Player, nexus: Int): Destination? =
        byId(getAttribute(owner(player), LEFT, -1))?.takeIf { it in slots(player, nexus) } ?: slots(player, nexus).firstOrNull()

    /** Puts [d] in the next slot for its runes, from the inventory; false (with the reason said) if it can't. */
    fun add(player: Player, nexus: Int, d: Destination): Boolean {
        val slots = paid(player)
        when {
            owner(player) !== player -> return false
            d in slots -> return false
            !eligible(player, d) -> sendMessage(player, "You need level ${d.magic} Magic and the spell's quest to add ${d.name}.")
            slots.size >= SLOTS.getValue(nexus) -> sendMessage(player, "Your portal nexus has no free slots. Upgrade it for more.")
            !platform.scaling.Scaling.freeConstruction && !player.inventory.containsItems(*d.runes.toTypedArray()) -> sendMessage(player, "You need ${cost(d)} in your inventory to add ${d.name}.")
            else -> {
                if (!platform.scaling.Scaling.freeConstruction) player.inventory.remove(*d.runes.toTypedArray()) // academy: free_construction
                setSlots(player, slots + d)
                sendMessage(player, "You add ${d.name} to your portal nexus.")
                return true
            }
        }
        return false
    }

    /** Takes [d] out of its slot; its runes are not given back. */
    fun remove(player: Player, d: Destination) {
        if (owner(player) !== player) return
        setSlots(player, paid(player) - d)
        if (getAttribute(player, LEFT, -1) == d.id) player.removeAttribute(LEFT.removePrefix("/save:"))
    }

    fun cost(d: Destination): String = d.runes.joinToString(", ") { "%,d x %s".format(it.amount, it.name) + if (it.definition.isUnnoted) "" else " (noted)" }

    /** Remember the visitor's choice, but check the current owner's slots again on every click. */
    fun last(player: Player, nexus: Int): Destination? {
        val id = getAttribute(player, PREVIOUS, -1)
        return slots(player, nexus).firstOrNull { it.id == id }
    }

    fun teleport(player: Player, d: Destination) {
        player.interfaceManager.close()
        if (player.isTeleBlocked) {
            sendMessage(player, "A magical force prevents you from teleporting.")
            return
        }
        val landing = if (d.id == 11) content.travel.Trollheim.landing() else d.location
        if (player.teleporter.send(landing, TeleportType.NORMAL)) setAttribute(player, PREVIOUS, d.id)
    }

    /** Scry Mode: the scrying pool's look at [d]; a Wilderness place only counts the players there, as OSRS's. */
    fun scry(player: Player, d: Destination) {
        player.interfaceManager.close()
        if (WildernessZone.isInZone(d.location)) {
            val near = core.game.world.repository.Repository.players.count { it.location.withinDistance(d.location, 32) }
            sendMessage(player, "You can't scry into the Wilderness, but you sense $near ${if (near == 1) "player" else "players"} near ${d.name}.")
            return
        }
        ScryingPool.view(player, d.name, d.location)
    }

    fun openMenu(player: Player, nexus: Int) = open(player, nexus, config = false)

    fun openConfig(player: Player, nexus: Int) = open(player, nexus, config = true)

    private fun open(player: Player, nexus: Int, config: Boolean) {
        if (config && owner(player) !== player) {
            sendMessage(player, "Only the owner of the house can configure its portal nexus.")
            return
        }
        if (!config && slots(player, nexus).isEmpty()) {
            sendMessage(player, "The portal nexus has no destinations yet. Use Configuration to add some.")
            return
        }
        player.interfaceManager.open(Component(IFACE))
        setAttribute(player, OPEN, nexus)
        setAttribute(player, CONFIG, config)
        setAttribute(player, SCRY, false)
        player.removeAttribute(SELECTED)
        player.removeAttribute(PENDING)
        send(player)
        if (config) lockedNote(player)?.let { sendMessage(player, it) }
    }

    /**
     * The window's text, '|' between its fields: mode (T or C), the nexus model, its slots, the left click's name,
     * Scry Mode (1), the selection, the change awaiting Confirm ("add:rune*n,..." or "remove"), the available list
     * and the slots ("icon~name" with ',' between them) and how many destinations there are.
     */
    fun data(player: Player): String {
        val nexus = getAttribute(player, OPEN, MARBLE)
        fun list(l: List<Destination>) = l.joinToString(",") { "${it.icon}~${it.name}" }
        val pending = getAttribute(player, PENDING, "")
        val confirm = when {
            pending.startsWith("add:") -> "add:" + byId(pending.removePrefix("add:").toInt())!!.runes.joinToString(",") { "${it.id}*${it.amount}" }
            else -> pending
        }
        return listOf(if (getAttribute(player, CONFIG, false)) "C" else "T", MODELS.getValue(nexus), SLOTS.getValue(nexus),
            leftClick(player, nexus)?.name ?: "", if (getAttribute(player, SCRY, false)) 1 else 0, getAttribute(player, SELECTED, ""), confirm,
            list(available(player)), list(slots(player, nexus)), DESTINATIONS.size, last(player, nexus)?.name ?: "").joinToString("|")
    }

    private fun send(player: Player) = player.packetDispatch.sendString(data(player), IFACE, DATA)

    /** The open window's buttons as a player reads them (the client draws them from [data]): component to label and option. */
    fun buttons(player: Player): Map<Int, Pair<String, List<String>>> {
        val nexus = getAttribute(player, OPEN, MARBLE)
        val out = linkedMapOf(CLOSE to ("Close" to listOf("Close")))
        if (!getAttribute(player, CONFIG, false)) {
            if (!getAttribute(player, SCRY, false)) last(player, nexus)?.let { out[LAST] = it.name to listOf("Last destination") }
            out[TELEPORT_MODE] = "Teleport Mode" to listOf("Select"); out[SCRY_MODE] = "Scry Mode" to listOf("Select")
            slots(player, nexus).forEachIndexed { i, d -> out[ROW + i] = d.name to listOf(if (getAttribute(player, SCRY, false)) "Scry" else "Teleport") }
            return out
        }
        available(player).forEachIndexed { i, d -> out[AVAILABLE + i] = "available: ${d.name}" to listOf("Select") }
        slots(player, nexus).forEachIndexed { i, d -> out[SLOT + i] = "slot ${i + 1}: ${d.name}" to listOf("Select") }
        out[ADD] = "Add the selected available teleport" to listOf("Add"); out[REMOVE] = "Remove the selected slot" to listOf("Remove")
        out[LEFT_CLICK] = "Make the selected slot the left-click teleport" to listOf("Left-click")
        if (getAttribute(player, PENDING, "").isNotEmpty()) { out[CONFIRM] = "Confirm" to listOf("Confirm"); out[CANCEL] = "Cancel" to listOf("Cancel") }
        out[DONE] = "Done" to listOf("Done")
        return out
    }

    /** A click on the window. */
    fun click(player: Player, button: Int) {
        val nexus = getAttribute(player, OPEN, MARBLE)
        val selected = getAttribute(player, SELECTED, "")
        val pick = selected.drop(1).toIntOrNull()
        if (button in intArrayOf(ADD, REMOVE, CONFIRM, LEFT_CLICK, SET_LEFT) && owner(player) !== player) return // only the owner configures
        when (button) {
            LAST -> {
                if (!getAttribute(player, CONFIG, false) && !getAttribute(player, SCRY, false))
                    last(player, nexus)?.let { teleport(player, it) }
                return
            }
            CLOSE, DONE -> { player.interfaceManager.close(); return }
            TELEPORT_MODE, SCRY_MODE -> setAttribute(player, SCRY, button == SCRY_MODE)
            in ROW until ROW + ROWS -> {
                val d = slots(player, nexus).getOrNull(button - ROW) ?: return
                if (getAttribute(player, SCRY, false)) scry(player, d) else teleport(player, d)
                return
            }
            in AVAILABLE until AVAILABLE + ROWS -> setAttribute(player, SELECTED, "a${button - AVAILABLE}")
            in SLOT until SLOT + ROWS -> setAttribute(player, SELECTED, "s${button - SLOT}")
            ADD -> {
                val d = if (selected.startsWith("a") && pick != null) available(player).getOrNull(pick) else null
                if (d == null) sendMessage(player, "Select an available teleport to add.")
                else if (paid(player).size >= SLOTS.getValue(nexus)) sendMessage(player, "Your portal nexus has no free slots. Upgrade it for more.")
                else setAttribute(player, PENDING, "add:${d.id}")
            }
            REMOVE -> if (selected.startsWith("s") && pick != null && pick < slots(player, nexus).size) setAttribute(player, PENDING, "remove")
                else sendMessage(player, "Select a teleport in your slots to remove.")
            CONFIRM -> {
                val pending = getAttribute(player, PENDING, "")
                player.removeAttribute(PENDING)
                if (pending.startsWith("add:")) {
                    if (add(player, nexus, byId(pending.removePrefix("add:").toInt())!!)) player.removeAttribute(SELECTED)
                } else if (pending == "remove" && pick != null) {
                    slots(player, nexus).getOrNull(pick)?.let { remove(player, it) }
                    player.removeAttribute(SELECTED)
                }
            }
            CANCEL -> player.removeAttribute(PENDING)
            LEFT_CLICK, SET_LEFT -> {
                val d = if (selected.startsWith("s") && pick != null) slots(player, nexus).getOrNull(pick) else null
                if (d == null) sendMessage(player, "Select a teleport in your slots to make it the left-click option.")
                else if (leftClick(player, nexus) == d && getAttribute(player, LEFT, -1) == d.id) player.removeAttribute(LEFT.removePrefix("/save:"))
                else setAttribute(player, LEFT, d.id)
            }
            else -> return
        }
        send(player)
    }

    /** Upgrade (building mode): marble to gilded, gilded to crystalline, for OSRS's upgrade materials; the slots stay. */
    fun upgrade(player: Player, nexus: Scenery) {
        val next = DECORATIONS[nexus.id + 1] ?: return
        val hotspot = player.houseManager.getRoom(nexus.location)?.getHotspot(BuildHotspot.TELEPORT_FOCUS) ?: return
        if (!player.houseManager.isBuildingMode) return sendMessage(player, "You have to be in building mode to do this.")
        upgradeRefusal(player, next)?.let { return sendMessage(player, it) }
        BuildingUtils.buildDecoration(player, hotspot, next, nexus)
    }

    /** Why [player] can't upgrade to [next], or null: its level, a hammer and a saw, and its materials (none under
     *  free_construction, as for the rest of building). */
    fun upgradeRefusal(player: Player, next: Decoration): String? = when {
        player.skills.getStaticLevel(Skills.CONSTRUCTION) < next.level -> "You need a Construction level of ${next.level} to upgrade this."
        !inInventory(player, Items.HAMMER_2347) || !inInventory(player, Items.SAW_8794) -> "You need a hammer and a saw to upgrade this."
        !platform.scaling.Scaling.freeConstruction && !player.inventory.containsItems(*next.items) ->
            "You need ${next.items.joinToString(" and ") { "${it.amount} x ${it.name.lowercase()}" }} to upgrade this."
        else -> null
    }
}

class PortalNexusListener : InteractionListener, InterfaceListener {
    private val ids = PortalNexus.SLOTS.keys.toIntArray()

    override fun defineListeners() {
        on(ids, IntType.SCENERY, "teleport") { player, node ->
            val d = PortalNexus.leftClick(player, node.id)
            if (d == null) sendMessage(player, "The portal nexus has no destinations yet. Use Configuration to add some.")
            else PortalNexus.teleport(player, d)
            return@on true
        }
        on(ids, IntType.SCENERY, "teleport menu") { player, node ->
            PortalNexus.openMenu(player, node.id)
            return@on true
        }
        on(ids, IntType.SCENERY, "configuration") { player, node ->
            PortalNexus.openConfig(player, node.id)
            return@on true
        }
        on(intArrayOf(PortalNexus.MARBLE, PortalNexus.GILDED), IntType.SCENERY, "upgrade") { player, node ->
            PortalNexus.upgrade(player, node as Scenery)
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(PortalNexus.IFACE) { player, _, _, button, _, _ ->
            PortalNexus.click(player, button)
            true
        }
    }
}

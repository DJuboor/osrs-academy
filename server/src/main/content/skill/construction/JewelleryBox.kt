package content.skill.construction

import content.data.EnchantedJewellery
import content.skill.construction.BuildHotspot
import core.api.sendString
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.component.Component
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * OSRS's jewellery box, built on the achievement gallery's jewellery box space as OSRS's (AchievementGallery), in
 * OSRS's three tiers ([TIERS]): Basic (Construction 81) holds the ring of dueling's and games necklace's teleports,
 * Fancy (86) adds the combat bracelet's and skills necklace's, Ornate (91) the ring of wealth's and amulet of glory's.
 * The space's menu lists all three: each builds on the empty space for its materials and those of the tiers below it,
 * and a box's Upgrade builds a better one for the steps between. 530's ring of wealth has no teleports of its own, so
 * the ornate box's are OSRS's ring's places that 530 has. Unlimited and free, for the owner and guests alike. Teleport
 * Menu opens OSRS's jewellery box window (the client's AcademyJewelleryBox): a panel per piece, the places the box holds
 * keyed 1-9 then A-O, under the box's name; a click or the key goes there.
 */
object JewelleryBox {
    const val BASIC = 42040
    const val FANCY = 42041
    const val ORNATE = 42042

    class Place(val name: String, val location: Location)

    /** A piece of jewellery as a panel of the window: its icon, name and places, and the boxes that hold it. */
    class Piece(val icon: Int, val places: List<Place>, val boxes: Set<Int>)

    /** Each piece's places, as its own Rub menu has them (EnchantedJewellery). */
    private fun places(jewellery: EnchantedJewellery): List<Place> =
        jewellery.options.zip(jewellery.locations).filter { !it.first.startsWith("Nowhere") }.map { (option, at) -> Place(option.removeSuffix("."), at) }

    /** The ring of wealth's places in OSRS's (530's ring has none): those of OSRS's four that 530's map has. */
    private val WEALTH = listOf(
        Place("Miscellania", Location.create(2535, 3862, 0)),
        Place("Grand Exchange", Location.create(3164, 3478, 0)),
        Place("Falador Park", Location.create(2996, 3375, 0)),
    )

    /** The window's panels in OSRS's order, two to a row. */
    val PIECES = listOf(
        Piece(Items.RING_OF_DUELLING8_2552, places(EnchantedJewellery.RING_OF_DUELING), setOf(BASIC, FANCY, ORNATE)),
        Piece(Items.GAMES_NECKLACE8_3853, places(EnchantedJewellery.GAMES_NECKLACE), setOf(BASIC, FANCY, ORNATE)),
        Piece(Items.COMBAT_BRACELET4_11118, places(EnchantedJewellery.COMBAT_BRACELET), setOf(FANCY, ORNATE)),
        Piece(Items.SKILLS_NECKLACE4_11105, places(EnchantedJewellery.SKILLS_NECKLACE), setOf(FANCY, ORNATE)),
        Piece(Items.RING_OF_WEALTH_2572, WEALTH, setOf(ORNATE)),
        Piece(Items.AMULET_OF_GLORY4_1712, places(EnchantedJewellery.AMULET_OF_GLORY), setOf(ORNATE)),
    )
    val BOXES = intArrayOf(BASIC, FANCY, ORNATE)

    /** OSRS's tiers: the basic box's materials, then each upgrade's. */
    @JvmField val TIERS = Tiers(BASIC, "jewellery box", listOf("Basic", "Fancy", "Ornate"),
        listOf(
            listOf(Item(Items.BOLT_OF_CLOTH_8790), Item(Items.STEEL_BAR_2353), Item(Items.GAMES_NECKLACE8_3853, 3), Item(Items.RING_OF_DUELLING8_2552, 3)),
            listOf(Item(Items.GOLD_LEAF_8784), Item(Items.SKILLS_NECKLACE4_11105, 5), Item(Items.COMBAT_BRACELET4_11118, 5)),
            listOf(Item(Items.GOLD_LEAF_8784, 2), Item(Items.AMULET_OF_GLORY4_1712, 8), Item(Items.RING_OF_WEALTH_2572, 8)),
        ),
        listOf(605, 1350, 2680),
        { BuildHotspot.JEWELLERY_BOX_SPACE }, { BuildHotspot.JEWELLERY_BOX_SPACE.decorations.toList() })

    /** The places [box] holds, in the window's order: row n of the window is the nth. */
    fun held(box: Int): List<Place> = PIECES.filter { box in it.boxes }.flatMap { it.places }

    // the window (the client's AcademyJewelleryBox), on 530's unused 760
    const val IFACE = 760
    const val CLOSE = 1
    const val PANELS = 2
    const val ROW = 3
    const val LAST = 27 // 3..26 are the 24 places
    private const val PREVIOUS = "/save:academy:box-last"

    fun last(player: Player, box: Int): Place? {
        val saved = player.getAttribute(PREVIOUS, "")
        return held(box).firstOrNull { it.name == saved }
    }
    private const val OPEN_BOX = "academy:jewellery-box"

    /** The window's panels as the client reads them: "obj~held~place;place..." each, '|' between. */
    fun panels(box: Int): String = PIECES.joinToString("|") { piece ->
        "${piece.icon}~${if (box in piece.boxes) 1 else 0}~${piece.places.joinToString(";") { it.name }}"
    }

    /** The window's title, OSRS's: the box's name. */
    fun title(box: Int): String = "${listOf("Basic", "Fancy", "Ornate")[box - BASIC]} Jewellery Box"

    /** Teleport Menu: OSRS's jewellery box window, every piece shown and those [box] holds keyed to their places. */
    fun open(player: Player, box: Int) {
        player.interfaceManager.open(Component(IFACE))?.setCloseEvent { p, _ ->
            p.removeAttribute(OPEN_BOX)
            true
        }
        player.setAttribute(OPEN_BOX, box)
        val shortcut = last(player, box)?.let { "|${it.name}" } ?: ""
        sendString(player, "${title(box)}#${panels(box)}$shortcut", IFACE, PANELS)
    }

    /** The open window's buttons as a player reads them (the client draws them from [panels]): component to label and option. */
    fun buttons(player: Player): Map<Int, Pair<String, List<String>>> =
        buildMap {
            val box = player.getAttribute(OPEN_BOX, -1)
            put(CLOSE, "Close" to listOf("Close"))
            last(player, box)?.let { put(LAST, it.name to listOf("Last destination")) }
            held(box).forEachIndexed { i, place -> put(ROW + i, place.name to listOf("Teleport")) }
        }

    /** A click on the window: Close, or row n (its key sends the same), the nth place the box holds. */
    fun click(player: Player, button: Int) {
        val box = player.getAttribute(OPEN_BOX, -1)
        val place = if (button == LAST) last(player, box) else held(box).getOrNull(button - ROW)
        player.interfaceManager.close()
        if (button != CLOSE && place != null) teleport(player, place)
    }

    fun teleport(player: Player, place: Place) {
        if (player.isTeleBlocked) {
            sendMessage(player, "A magical force prevents you from teleporting.")
            return
        }
        if (player.teleporter.send(place.location, TeleportType.NORMAL)) player.setAttribute(PREVIOUS, place.name)
    }
}

class JewelleryBoxListener : InteractionListener, InterfaceListener {
    override fun defineInterfaceListeners() {
        on(JewelleryBox.IFACE) { player, _, _, button, _, _ -> JewelleryBox.click(player, button); true }
    }

    override fun defineListeners() {
        on(JewelleryBox.BOXES, IntType.SCENERY, "teleport menu") { player, node ->
            JewelleryBox.open(player, node.id)
            return@on true
        }
        on(intArrayOf(JewelleryBox.BASIC, JewelleryBox.FANCY), IntType.SCENERY, "upgrade") { player, node ->
            JewelleryBox.TIERS.openUpgradeMenu(player, node as Scenery)
            return@on true
        }
    }
}

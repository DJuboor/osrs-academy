package content.area.polypore

import core.api.*
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation

/**
 * The Polypore Dungeon (28 November 2011), from build 699 (server/tools/cache/src/Polypore699.kt holds the ids): the
 * cave on the River Salve's island south of Mort Myre, the four floors joined by vines, the 73 Agility gaps to the east
 * part, the 82 Dungeoneering resource dungeon, the neem drupe vines and the Merchant. The creatures are
 * [PolyporeCreatures]; the oil, staff and armour [PolyporeItems].
 *
 * As January 2012's wiki has it: Enter on the island's cave; the steps by the Merchant lead out. A vine holds six drupes
 * for each person, one growing back every five seconds; picked with a pestle and mortar and a jug (or a jug of oil short
 * of 2,000) about, a drupe goes straight into the jug. The mysterious entrance takes 82 Dungeoneering and gives 13,500
 * Dungeoneering XP the first time. The Merchant sells supplies and keeps the dungeon's flakes, spores and one jug of oil
 * (Exchange), up to 8,191 spores.
 */
object Polypore {
    // npcs (699's id - 1700)
    const val GRIFOLAPINE = 12988
    const val FUNGAL_MAGE = 12990
    const val FUNGAL_RODENT = 12992
    const val INFESTED_AXE = 12994
    const val GANODERMIC_BEAST = 12996
    const val GANODERMIC_RUNT = 12998
    const val GRIFOLAROO = 13000
    const val MERCHANT = 12920
    const val SKINWEAVER = 12981

    // objs (699's id - 1500)
    const val NEEM_OIL = 20944
    const val NEEM_DRUPE = 20945
    const val GORAJIAN_MUSHROOM = 20946
    const val SPORE = 20948
    const val FUNGAL_FLAKE = 20949
    const val GRIFOLIC_FLAKE = 20950
    const val GANODERMIC_FLAKE = 20951
    const val VISOR_WEB = 20952
    const val LEGGINGS_WEB = 20954
    const val PONCHO_WEB = 20956
    const val STAFF = 20994
    const val STAFF_DEGRADED = 20996
    const val STAFF_SPENT = 20997
    const val STICK = 20998
    const val JUG = 1935
    const val PESTLE_AND_MORTAR = 233
    const val FIRE_RUNE = 554
    const val NEEDLE = 1733
    const val THREAD = 1734

    // locs (Polypore699.kt's POLYPORE_LOCS)
    const val STEPS = 45900
    const val GAP_WEST = 45901
    const val GAP_EAST = 45902
    const val VINE_DOWN = 45903
    const val VINE_DOWN_TOP = 45904
    const val VINE_UP = 45905
    const val VINE_UP_BOTTOM = 45906
    const val DRUPES = 45907
    const val DRUPES_GRIFOLIC = 45909
    const val MYSTERIOUS_ENTRANCE = 45911
    const val CAVE_ENTRANCE = 45912

    /** Inside, by the steps out (the Merchant's floor, the top). */
    val INSIDE: Location = Location.create(4620, 5458, 3)
    /** Before the island's cave mouth. */
    val OUTSIDE: Location = Location.create(3410, 3328, 0)
    /** The mysterious entrance's two sides: before it on the first floor, and in the resource dungeon. */
    val RESOURCE_OUT: Location = Location.create(4662, 5489, 3)
    val RESOURCE_IN: Location = Location.create(4695, 5625, 3)
    /** The open tile before the Skinweaver's throne (she sits at 4646, 5383). */
    val BEFORE_THRONE: Location = Location.create(4646, 5385, 0)

    const val DRUPES_A_VINE = 6
    const val DRUPE_TICKS = 8
    const val OIL_MAX = 2000
    const val RESOURCE_LEVEL = 82
    const val RESOURCE_XP = 13500.0
    const val GAP_LEVEL = 73
    /** 699 seqs 15458 and 15459, ported (Polypore699.kt). */
    const val GAP_LEAP = 12711
    const val GAP_LANDING = 12712
    const val SPORE_STORE_MAX = 8191

    /** The cave on the island and its 2011 dressing, as build 711's square 13620 places them (ours, x y type rotation). */
    val ISLAND: List<Scenery> = listOf(
        Scenery(CAVE_ENTRANCE, Location.create(3410, 3330, 0), 10, 0), Scenery(45913, Location.create(3409, 3330, 0), 10, 0),
        Scenery(45914, Location.create(3404, 3330, 0), 10, 1), Scenery(45915, Location.create(3411, 3329, 0), 22, 0),
        Scenery(45918, Location.create(3403, 3328, 0), 10, 3), Scenery(45918, Location.create(3406, 3331, 0), 10, 1),
        Scenery(45918, Location.create(3408, 3329, 0), 10, 3), Scenery(45918, Location.create(3411, 3328, 0), 10, 1),
        Scenery(45919, Location.create(3406, 3332, 0), 10, 0), Scenery(45920, Location.create(3405, 3329, 0), 10, 3),
        Scenery(45920, Location.create(3408, 3334, 0), 10, 3), Scenery(45921, Location.create(3407, 3333, 0), 10, 0),
        Scenery(45922, Location.create(3403, 3330, 0), 10, 3), Scenery(45922, Location.create(3406, 3333, 0), 10, 3),
        Scenery(45917, Location.create(3412, 3336, 0), 4, 0),
    )

    /** The flakes, spores and oil the Merchant keeps. */
    val STORED = intArrayOf(FUNGAL_FLAKE, GRIFOLIC_FLAKE, GANODERMIC_FLAKE, SPORE)
    fun storeAttr(id: Int) = "/save:polypore:store:$id"
    const val STORED_OIL = "/save:polypore:store:oil"
    const val RESOURCE_SEEN = "/save:polypore:resource-dungeon"

    /** Drupes on the vine at [at] for [player]: six, less those picked, one back each [DRUPE_TICKS]. */
    fun drupesLeft(player: Player, at: Location): Int {
        val picked = getAttribute(player, "polypore:picked:${at.x},${at.y},${at.z}", 0)
        val since = getAttribute(player, "polypore:picked-at:${at.x},${at.y},${at.z}", 0)
        return (DRUPES_A_VINE - picked + (getWorldTicks() - since) / DRUPE_TICKS).coerceIn(0, DRUPES_A_VINE)
    }

    /** A drupe from the vine at [at]: into a jug when a pestle and mortar and one with room are about, else the pack. */
    fun pick(player: Player, at: Location) {
        val left = drupesLeft(player, at)
        if (left <= 0) { sendMessage(player, "There are no drupes left on this vine."); return }
        val jug = PolyporeItems.oilWithRoom(player)
        if (jug == null && freeSlots(player) == 0 && !inInventory(player, NEEM_DRUPE)) {
            sendMessage(player, "You don't have enough inventory space."); return
        }
        animate(player, Animation(2280))
        setAttribute(player, "polypore:picked:${at.x},${at.y},${at.z}", DRUPES_A_VINE - (left - 1))
        setAttribute(player, "polypore:picked-at:${at.x},${at.y},${at.z}", getWorldTicks())
        if (jug != null) {
            PolyporeItems.addOil(player, jug, 1)
            sendMessage(player, "You pick a neem drupe and squish it into your jug.")
        } else {
            addItem(player, NEEM_DRUPE)
            sendMessage(player, "You pick a neem drupe.")
        }
    }

    /**
     * Where a vine climbed from [from] lands: by the up vine on the floor below beside it, or by its tile on the floor
     * above; the nearest open tile within two, as a vine can block its own tile.
     */
    fun vineLanding(from: Location, down: Boolean): Location? {
        val (dz, ends) = if (down) -1 to intArrayOf(VINE_UP, VINE_UP_BOTTOM) else 1 to intArrayOf(VINE_DOWN, VINE_DOWN_TOP)
        for (dx in -1..1) for (dy in -1..1) {
            val o = RegionManager.getObject(from.transform(dx, dy, dz)) ?: continue
            if (o.id in ends) return openNear(o.location)
        }
        return if (down) null else openNear(from.transform(0, 0, 1))
    }

    private fun openNear(l: Location): Location =
        (-2..2).flatMap { dx -> (-2..2).map { dy -> l.transform(dx, dy, 0) } }
            .sortedBy { maxOf(Math.abs(it.x - l.x), Math.abs(it.y - l.y)) }
            .firstOrNull { !RegionManager.isClipped(it) } ?: l

    /** Where a gap jumped from at [from] lands: past the gap's other side, two tiles on in the way it faces. */
    fun gapLanding(from: Location): Location {
        val other = listOf(-2, 2).map { from.transform(it, 0, 0) }.first { o ->
            RegionManager.getObject(o)?.id.let { it == GAP_WEST || it == GAP_EAST }
        }
        return other.transform(if (other.x > from.x) 1 else -1, 0, 0)
    }
}

class PolyporeDungeon : InteractionListener, core.api.StartupListener {
    override fun startup() {
        for (s in Polypore.ISLAND) addLastingScenery(s)
        // multi-combat past the gaps and in the resource dungeon, the rest single (January 2012's page): their own squares
        for (region in intArrayOf(18773, 18775)) core.game.world.map.zone.impl.MultiwayCombatZone.getInstance().registerRegion(region)
    }

    override fun defineListeners() {
        on(Polypore.CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, Polypore.INSIDE); true
        }
        on(Polypore.STEPS, IntType.SCENERY, "climb") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), Polypore.OUTSIDE); true
        }
        on(intArrayOf(Polypore.VINE_DOWN, Polypore.VINE_DOWN_TOP), IntType.SCENERY, "climb-down") { player, node ->
            Polypore.vineLanding(node.location, true)?.let { ClimbActionHandler.climb(player, Animation(827), it) }; true
        }
        on(intArrayOf(Polypore.VINE_UP, Polypore.VINE_UP_BOTTOM), IntType.SCENERY, "climb-up") { player, node ->
            ClimbActionHandler.climb(player, Animation(828), Polypore.vineLanding(node.location, false)!!); true
        }
        on(intArrayOf(Polypore.GAP_WEST, Polypore.GAP_EAST), IntType.SCENERY, "jump") { player, node ->
            if (!hasLevelDyn(player, Skills.AGILITY, Polypore.GAP_LEVEL)) {
                sendMessage(player, "You need an Agility level of ${Polypore.GAP_LEVEL} to jump this gap."); return@on true
            }
            val to = Polypore.gapLanding(node.location)
            lock(player, 3)
            face(player, to)
            animate(player, Animation(Polypore.GAP_LEAP)) // 699's own pair: the leap out of sight, then the drop onto the far side
            queueScript(player, 2) { teleport(player, to); animate(player, Animation(Polypore.GAP_LANDING)); stopExecuting(player) }
            true
        }
        on(Polypore.MYSTERIOUS_ENTRANCE, IntType.SCENERY, "enter") { player, node ->
            val inside = node.location.y > 5560
            if (inside) { teleport(player, Polypore.RESOURCE_OUT); return@on true }
            if (!hasLevelDyn(player, Skills.DUNGEONEERING, Polypore.RESOURCE_LEVEL)) {
                sendMessage(player, "You need a Dungeoneering level of ${Polypore.RESOURCE_LEVEL} to enter this resource dungeon."); return@on true
            }
            teleport(player, Polypore.RESOURCE_IN)
            if (!getAttribute(player, Polypore.RESOURCE_SEEN, false)) {
                setAttribute(player, Polypore.RESOURCE_SEEN, true)
                rewardXP(player, Skills.DUNGEONEERING, Polypore.RESOURCE_XP)
            }
            true
        }
        on(intArrayOf(Polypore.DRUPES, Polypore.DRUPES_GRIFOLIC), IntType.SCENERY, "pick") { player, node ->
            Polypore.pick(player, node.location); true
        }
        on(Polypore.MERCHANT, IntType.NPC, "exchange") { player, _ -> PolyporeItems.exchange(player); true }
    }
}

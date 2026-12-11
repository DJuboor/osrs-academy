package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.BuildingUtils
import content.skill.construction.ConstructionInterface
import content.skill.construction.Decoration
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Animations 5244 (hunting-bolt fletch), 3674/3675 (windchimes/organ player), 3576/3577 (chime/bell object): OSRS
 *   gameval ids, which match this cache for 2006 POH content (OSRS's 3676 is this cache's BUILD_MID_ANIM). The
 *   bells' player animation (3674, the windchimes one) is a guess: no source names one.
 * - Sounds 2225 and 932 are the OSRS wiki's sound ids; not confirmed in the 530 cache.
 * - Music cache id 39 for Organ Music 1 is OSRS's cache id; not confirmed in the 530 cache.
 * - Long kebbit bolts level 42 and both xp values are OSRS's (no 2009 figure locally).
 * - Gold candlesticks given Firemaking 30 like the others (its page is silent).
 * - Cage Build-in opening the floor's build menu is my reading of the option; no source describes it.
 */

/**
 * Furniture options the cache offers that nothing answered (board item s-construction-dead-furniture): the chapel's
 * instruments play, tool stores and clockmaker's benches upgrade in place, and an oubliette cage's Build-in reaches the
 * floor under it. The dressers' Preen is ShavingStandHandler's, the chapel torches' Light BurnerListener's, the head
 * trophies' Talk-to MountedHeads'.
 */
object DeadFurniture {
    const val WINDCHIMES = 13214
    const val BELLS = 13215
    const val ORGAN = 13216

    // OSRS ids, which match this cache for 2006 POH content (its build animation 3676 is this cache's too)
    const val HUMAN_PLAY_WINDCHIMES = 3674
    const val HUMAN_PLAY_ORGAN = 3675
    const val WINDCHIMES_SWAY = 3576
    const val BELLS_SWING = 3577
    const val WINDCHIMES_SOUND = 2225 // windchimes_1
    const val BELLS_SOUND = 932 // bell_peal
    const val ORGAN_MUSIC = 39 // "Organ Music 1", the church organ's track

    @JvmField val TOOL_STORES = intArrayOf(13699, 13700, 13701, 13702)
    @JvmField val CLOCKMAKERS_BENCHES = intArrayOf(13709, 13710, 13711)
    @JvmField val CAGES = intArrayOf(13313, 13316, 13319, 13322, 13325)

    fun play(player: Player, instrument: Scenery) {
        when (instrument.id) {
            WINDCHIMES -> {
                animate(player, HUMAN_PLAY_WINDCHIMES)
                animateScenery(instrument, WINDCHIMES_SWAY)
                playAudio(player, WINDCHIMES_SOUND, location = instrument.location)
            }
            BELLS -> {
                animate(player, HUMAN_PLAY_WINDCHIMES)
                animateScenery(instrument, BELLS_SWING)
                playAudio(player, BELLS_SOUND, location = instrument.location)
            }
            ORGAN -> {
                animate(player, HUMAN_PLAY_ORGAN)
                // the organ's tune is a music track: heard with music on, and it plays on after the player walks away
                player.musicPlayer.play(MusicEntry(ORGAN_MUSIC, "Organ Music", -1))
            }
        }
    }

    /** Upgrade: the next tier on the same spot, for that tier's own materials and experience (as building it would). */
    fun upgrade(player: Player, built: Scenery) {
        val next = Decoration.forObjectId(built.id + 1) ?: return
        PohBuild.upgrade(player, built, next)
    }

    /**
     * Build-in: once a cage stands in the oubliette its floor squares are inside it, so the cage opens the build menu of
     * the floor's first square, as the floor's own Build would (the linked squares are built together).
     */
    fun buildIn(player: Player, cage: Scenery) {
        val house = player.houseManager
        if (!house.isBuildingMode || !house.isInHouse(player)) {
            sendMessage(player, "You have to be in building mode to do this.")
            return
        }
        val loc = cage.location
        val room = house.getRoom(loc) ?: return
        val floor = room.hotspots.firstOrNull { it.hotspot == BuildHotspot.FLOOR_MID } ?: return
        val spot = RegionManager.getObject(loc.transform(floor.currentX - loc.chunkOffsetX, floor.currentY - loc.chunkOffsetY, 0))
        if (spot == null || !spot.definition.hasAction("build")) {
            sendMessage(player, "There is already a floor built in the cage. Remove it from the floor to change it.")
            return
        }
        setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT_OBJ, spot)
        setAttribute(player, ConstructionInterface.ATTRIBUTE_HOTSPOT, floor)
        BuildingUtils.openBuildInterface(player, BuildHotspot.FLOOR_MID)
    }
}

class DeadFurnitureListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(DeadFurniture.WINDCHIMES, DeadFurniture.BELLS, DeadFurniture.ORGAN), IntType.SCENERY, "play") { player, node ->
            DeadFurniture.play(player, node as Scenery)
            true
        }
        on(DeadFurniture.TOOL_STORES + DeadFurniture.CLOCKMAKERS_BENCHES, IntType.SCENERY, "upgrade") { player, node ->
            DeadFurniture.upgrade(player, node as Scenery)
            true
        }
        on(DeadFurniture.CAGES, IntType.SCENERY, "build-in") { player, node ->
            DeadFurniture.buildIn(player, node as Scenery)
            true
        }
    }
}

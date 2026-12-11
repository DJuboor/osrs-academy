package content.boss.nex

import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * Nex and the Ancient Prison: a port of OSRS's Nex (2022) and The Frozen Door. Every id here is new in
 * server/tools/cache Edits.kt (NEW_OBJS 16000-16016, NEW_NPCS 8700-8712, NEW_ANIMS 11200-11227, NEW_SPOTS 2100-2108,
 * the barrier and altar, 45000-45001, ported with the map in OsrsMap.kt) or 530's own.
 *
 * The prison is region 11601, plane 0, OSRS's own map ported (server/tools/cache OsrsMap.kt): the outer prison west
 * (Nex's followers, the ancient essence count), the lobby with Ashuelot (x 2900-2908), the ancient barrier at x 2909 and
 * Nex's chamber east of it, a mage in each corner.
 */
object NexIds {
    // items
    const val FROZEN_KEY = 16000
    const val PIECE_ARMADYL = 16001
    const val PIECE_BANDOS = 16002
    const val PIECE_ZAMORAK = 16003
    const val PIECE_SARADOMIN = 16004
    @JvmField val PIECES = intArrayOf(PIECE_ARMADYL, PIECE_BANDOS, PIECE_ZAMORAK, PIECE_SARADOMIN)
    const val LETTER = 16005
    const val TORVA_HELM = 16006
    const val TORVA_BODY = 16007
    const val TORVA_LEGS = 16008
    const val VIRTUS_MASK = 16009
    const val VIRTUS_TOP = 16010
    const val VIRTUS_BOTTOM = 16011
    const val ZARYTE_CROSSBOW = 16012
    const val ZARYTE_VAMBRACES = 16013
    const val ANCIENT_HILT = 16014
    const val ANCIENT_GODSWORD = 16015
    const val NEXLING_ITEM = 16016

    // npcs
    const val NEX = 8700
    const val FUMUS = 8701
    const val UMBRA = 8702
    const val CRUOR = 8703
    const val GLACIES = 8704
    @JvmField val MAGES = intArrayOf(FUMUS, UMBRA, CRUOR, GLACIES)
    const val ASHUELOT = 8705
    const val SPIRITUAL_WARRIOR = 8706
    const val SPIRITUAL_RANGER = 8707
    const val SPIRITUAL_MAGE = 8708
    const val BLOOD_REAVER = 8709
    const val SIPHON_REAVER = 8710
    const val NEXLING = 8711
    const val MESSENGER = 8712
    @JvmField val FOLLOWERS = intArrayOf(SPIRITUAL_WARRIOR, SPIRITUAL_RANGER, SPIRITUAL_MAGE, BLOOD_REAVER)

    // the four generals (GodwarsBossNPC) and the piece each holds
    @JvmField val GENERAL_PIECES = mapOf(6222 to PIECE_ARMADYL, 6260 to PIECE_BANDOS, 6203 to PIECE_ZAMORAK, 6247 to PIECE_SARADOMIN)

    // locs
    @JvmField val FROZEN_DOORS = intArrayOf(26380, 26381)
    const val BARRIER = 45000
    const val ALTAR = 45001

    // seqs (OSRS's, NEW_ANIMS)
    const val ANIM_READY = 11200
    const val ANIM_DASH = 11202
    const val ANIM_TURMOIL = 11203
    const val ANIM_ATTACK = 11204
    const val ANIM_BLAST = 11205
    const val ANIM_SIPHON = 11206
    const val ANIM_DEATH = 11207
    const val ANIM_DEFEND = 11208
    const val ANIM_SMASH = 11209
    const val ANIM_SPIN = 11210
    const val ANIM_CAST_ALT = 11211
    const val ANIM_CAST = 11212
    const val ANIM_SUMMON = 11224
    const val REAVER_DEATH = 11214
    const val REAVER_ATTACK = 11216
    const val REAVER_DEFEND = 11218

    // spots: OSRS's (NEW_SPOTS) and 530's Ancient Magicks
    const val SPOT_SHADOW = 2100
    const val SPOT_SOUL_SPLIT = 2101
    const val SPOT_LEECH = 2102
    const val SPOT_LEECH_HIT = 2103
    const val SPOT_WRATH_RISE = 2104
    const val SPOT_WRATH = 2105
    const val SPOT_SIPHON = 2106
    const val SPOT_TURMOIL = 2107
    const val SPOT_SUMMON = 2108
    const val SMOKE_PROJ = 391
    const val SMOKE_HIT = 390
    const val SHADOW_HIT = 383
    const val BLOOD_HIT = 377
    const val BLOOD_PROJ = 374
    const val ICE_PROJ = 368
    const val ICE_HIT = 369

    // tiles, as OSRS's map has them
    @JvmField val PRISON = ZoneBorders(2880, 5184, 2943, 5247, 0)
    @JvmField val CHAMBER = ZoneBorders(2910, 5188, 2942, 5218, 0)
    /** West of the barrier, where Ashuelot keeps the safe room: Nex's followers don't come in. */
    @JvmField val SAFE_ROOM = ZoneBorders(2900, 5199, 2908, 5207, 0)
    @JvmField val ARRIVAL: Location = Location.create(2881, 5225, 0)
    /** The frozen door's prison side (a copy of the God Wars Dungeon's door, spawned at start-up). */
    @JvmField val PRISON_DOOR: Location = Location.create(2881, 5227, 0)
    /** In front of the frozen door in the God Wars Dungeon. */
    @JvmField val GWD_SIDE: Location = Location.create(2885, 5279, 2)
    @JvmField val ASHUELOT_SPOT: Location = Location.create(2904, 5203, 0)
    @JvmField val ALTAR_SPOT: Location = Location.create(2939, 5202, 0)
    /** Where the altar's teleport lands: outside the safe room, so the essence count is owed again (OSRS's). */
    @JvmField val ALTAR_EXIT: Location = Location.create(2902, 5203, 0)
    @JvmField val NEX_SPAWN: Location = Location.create(2924, 5202, 0)
    @JvmField val CENTRE: Location = Location.create(2925, 5203, 0)
    @JvmField val MAGE_SPOTS = mapOf(
        FUMUS to Location.create(2914, 5215, 0), UMBRA to Location.create(2936, 5215, 0),
        CRUOR to Location.create(2936, 5191, 0), GLACIES to Location.create(2914, 5191, 0),
    )

    // attributes
    const val ATTR_LETTER = "/save:nex:letter"           // 0 none, 1 delivered, 2 read
    const val ATTR_DESTROYED = "/save:nex:letter-destroyed" // destroyed unread, for the messenger's lines
    const val ATTR_DOOR = "/save:nex:door"               // the frozen door opened with the key (permanent)
    const val ATTR_MET = "/save:nex:ashuelot"            // Ashuelot's first talk done
    const val ATTR_KC = "/save:gwd:zaroskc"              // ancient essence
    const val ATTR_ALTAR = "nex:altar-recharge"

    @JvmStatic fun doorOpen(player: Player): Boolean = player.getAttribute(ATTR_DOOR, false)
}

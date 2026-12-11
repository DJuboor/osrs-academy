package academy.cache

/**
 * Daemonheim's surface from 601 (content: content.area.daemonheim): the peninsula and castle, 601's squares 53-54 x 57-59
 * whole, with the open sea east of the ferry's jetty (55_57, 55_58: rs601_cache.py region exports them all). 530's
 * 53_57-53_59 are open sea without a loc, so nothing of ours goes; 54_* and 55_* are squares 530 has not. Then Al
 * Kharid's jetty and the Fremennik ship: 601's tiles and locs in a box of our Al Kharid square (601 dug the shore
 * back there for it; the rest of 601's square is its later rework of Al Kharid, which stays out). 601 draws the sea in
 * another colour on 530's water texture: it stays our sea.
 *
 * Ids: npcs 601's + 289, as Dungeoneering's (the shipmasters 9996-9997, the warrior 9998, the banker 9999, Estrith,
 * Sonje, Wiglaf and the birds 10003-10008, the chickens 11545-11546); the entrance and the hall's barriers fixed at
 * 57000-57006 and the castle's staircases at 57996-57999, the other locs from 57007 up; models 124000-127999, seqs
 * 12600-12699, spots 2900-2919, framesets 3800-3849, framebases 3600-3619, BAS 1850-1869.
 */
val DAEMONHEIM_IDS = Rs575Ids(models = 124000..127999, locs = 57000..57999, npcs = 9996..11546, seqs = 12600..12699, spots = 2900..2919,
    framesets = 3800..3849, bases = 3600..3619, npcShift = 289, bass = 1850..1869, keep530 = true, keepFaceColour = true)

/** The squares ported whole, and the Al Kharid square the jetty goes into: the world map draws each from our map ([editWorldMapSquares]). */
val DAEMONHEIM_SQUARES = listOf(13625, 13626, 13627, 13881, 13882, 13883, 14137, 14138)
const val AL_KHARID_JETTY_SQUARE = 12849

val DAEMONHEIM_601: List<Rs575Port> = listOf(
    // 601's blocks nothing (opcode 74), but its tiles are alcoves in the hall's wall corners: a walk there stood inside the wall
    Rs575Loc(48496, DAEMONHEIM_IDS, id = 57000, note = "Dungeon entrance (both of the castle's)", solid = true),
    Rs575Loc(49251, DAEMONHEIM_IDS, id = 57001, note = "Frozen barrier"),
    Rs575Loc(49252, DAEMONHEIM_IDS, id = 57002, note = "Abandoned 1 barrier"),
    Rs575Loc(49253, DAEMONHEIM_IDS, id = 57003, note = "Furnished barrier"),
    Rs575Loc(49254, DAEMONHEIM_IDS, id = 57004, note = "Abandoned 2 barrier"),
    Rs575Loc(49255, DAEMONHEIM_IDS, id = 57005, note = "Free-for-all barrier"),
    Rs575Loc(49256, DAEMONHEIM_IDS, id = 57006, note = "Free-for-all barrier"),
    // the castle's staircases: up from the hall (west, east), then down from the upper floor (west, east)
    Rs575Loc(48612, DAEMONHEIM_IDS, id = 57996, note = "Staircase up (west)"),
    Rs575Loc(48611, DAEMONHEIM_IDS, id = 57997, note = "Staircase up (east)"),
    Rs575Loc(50567, DAEMONHEIM_IDS, id = 57998, note = "Staircase down (west)"),
    Rs575Loc(50568, DAEMONHEIM_IDS, id = 57999, note = "Staircase down (east)"),
) + listOf(9707, 9708, 9709, 9710, 9714, 9715, 9716, 9717, 9718, 9719, 11256, 11257).map { Rs575Npc(it, DAEMONHEIM_IDS) } +
    DAEMONHEIM_SQUARES.map { Rs575Region(it, DAEMONHEIM_IDS, sameTextures = true, note = "Daemonheim") } +
    Rs575Region(AL_KHARID_JETTY_SQUARE, DAEMONHEIM_IDS, rects = listOf(3249..3261 to 3163..3177), sameTextures = true,
        note = "Al Kharid's jetty and the Fremennik ship")

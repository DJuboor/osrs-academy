package content.minigame.clanwars

import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * The five clan-versus-clan maps of the Challenge Hall's purple portal (the 9 September 2008 update, as the 530 cache
 * has them): each is copied whole for a war, so two wars never share a map. Coordinates are the original map's; a war
 * moves them onto its copy. [copy] runs from region boundary to region boundary (its north-east corner exclusive, as
 * DynamicRegion.create reads it). The south clan (the challenger's) starts by the south portal and the north clan by
 * the north one; a knocked-out fighter watches from its side's viewing room. [multi] is the multi-way part.
 */
enum class ClanWarsArena(
    val title: String,
    val copy: ZoneBorders,
    val southStart: ZoneBorders,
    val northStart: ZoneBorders,
    val southView: ZoneBorders,
    val northView: ZoneBorders,
    val multi: ZoneBorders?,
    /** the spiked wall across the middle that falls when the countdown ends (Clan Wars Classic only) */
    val wall: Boolean = false,
) {
    // the original map, whose ground stands on plane 1 with the bridge flag (so the server's plane 0)
    CLASSIC("Clan Wars Classic", ZoneBorders(3264, 3712, 3328, 3840),
        ZoneBorders(3298, 3722, 3301, 3722), ZoneBorders(3290, 3830, 3293, 3830),
        ZoneBorders(3319, 3763, 3321, 3773), ZoneBorders(3319, 3778, 3321, 3788),
        ZoneBorders(3264, 3732, 3327, 3820), wall = true),
    // a barren plateau with curved bones; viewing booths down its west side
    PLATEAU("Plateau", ZoneBorders(2816, 5888, 2944, 5952),
        ZoneBorders(2880, 5900, 2884, 5901), ZoneBorders(2880, 5939, 2884, 5940),
        ZoneBorders(2847, 5897, 2853, 5916), ZoneBorders(2847, 5922, 2853, 5944),
        ZoneBorders(2856, 5893, 2912, 5948)),
    // a grey mine of rocks with two sheds in the middle, each a viewing room; multi-way only in the middle
    FORSAKEN_MINE("Forsaken Mine", ZoneBorders(2880, 5504, 2944, 5568),
        ZoneBorders(2888, 5515, 2892, 5516), ZoneBorders(2928, 5556, 2932, 5557),
        ZoneBorders(2906, 5534, 2909, 5539), ZoneBorders(2914, 5534, 2917, 5539),
        ZoneBorders(2884, 5524, 2939, 5547)),
    // dead trees everywhere and single-way combat, so piling doesn't help
    BLASTED_FOREST("Blasted Forest", ZoneBorders(2880, 5632, 2944, 5696),
        ZoneBorders(2889, 5641, 2893, 5642), ZoneBorders(2927, 5684, 2931, 5685),
        ZoneBorders(2891, 5658, 2895, 5662), ZoneBorders(2927, 5664, 2931, 5668),
        null),
    // a grassy field of stone turrets; the viewing gallery runs round it upstairs
    TURRETS("Turrets", ZoneBorders(2688, 5504, 2752, 5632),
        ZoneBorders(2727, 5511, 2731, 5512), ZoneBorders(2705, 5622, 2709, 5623),
        ZoneBorders(2696, 5506, 2744, 5506, 1), ZoneBorders(2696, 5629, 2744, 5629, 1),
        ZoneBorders(2692, 5508, 2747, 5627));

    companion object {
        /** the portals that lead out of an arena or its viewing rooms, back to the Challenge Hall */
        val EXITS = intArrayOf(28139, 28140, 28214, 38694, 38695, 38696, 38697)
    }
}

/**
 * How a war is won, as the 2009 challenge's Victory options: [kills] 0 is knock-out (the last clan standing wins and
 * no-one may rejoin once the battle begins), else the first clan to that many kills (fighters rejoin after dying);
 * [minutes] a time limit, after which the clan with the most kills wins. [code] and [timeCode] are what the war's
 * overlay reads (varbits 5280 and 5281: enum 1605's kill targets, 15 for most kills, and the time limits' index).
 */
enum class ClanWarsVictory(val title: String, val kills: Int, val minutes: Int, val code: Int, val timeCode: Int) {
    KNOCK_OUT("Knock-out (no run-ins)", 0, 0, 0, 0),
    KILLS_25("First to 25 kills", 25, 0, 1, 0),
    KILLS_50("First to 50 kills", 50, 0, 2, 0),
    MOST_KILLS("Most kills in 5 minutes", 0, 5, 15, 1);

    val runIns: Boolean get() = this != KNOCK_OUT
}

/**
 * What the leaders agreed. [size] is the most fighters a side may field (1 is the two leaders alone); 0 is everyone
 * who steps through the portal.
 */
data class ClanWarSettings(val arena: ClanWarsArena, val victory: ClanWarsVictory, val size: Int = 0) {
    val sizeTitle: String get() = SIZES.firstOrNull { it.first == size }?.second ?: "$size a side"

    companion object {
        /** the sizes a challenger is offered, in the menu's order */
        val SIZES = listOf(1 to "1 v 1 (leaders only)", 5 to "5 a side", 10 to "10 a side", 20 to "20 a side", 0 to "Everyone")
    }
}

/** A whole box of a [ZoneBorders] moved onto a war's copy of its arena. */
fun ZoneBorders.moved(from: ZoneBorders, base: Location): ZoneBorders {
    val dx = base.x - from.southWestX
    val dy = base.y - from.southWestY
    return ZoneBorders(southWestX + dx, southWestY + dy, northEastX + dx, northEastY + dy, plane)
}

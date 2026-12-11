package content.skill.prayer

import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.player.link.prayer.PrayerType.*

/**
 * The curses' animations and graphics: RuneScape build 575's own (OpenRS2 cache 2269), ported by the cache tool
 * (server/tools/cache/src/Curses575.kt): its spotanims 2213-2266 sit at 2350-2403 (575's id + 137), its seqs at 575's id - 960 (Curses575.kt).
 */
object CurseIds {
    private fun spot(rs575: Int) = rs575 + 137

    val GFX_PROTECT_ITEM = spot(2213)
    val GFX_TURMOIL = spot(2226)
    val GFX_BERSERKER = spot(2266)
    val GFX_SOUL_SPLIT_PROJECTILE = spot(2263)
    val GFX_SOUL_SPLIT_HEAL = spot(2264)
    val GFX_WRATH = spot(2259)
    val GFX_WRATH_PROJECTILE = spot(2260)
    val GFX_WRATH_HIT = spot(2261)

    const val ANIM_PROTECT_ITEM = 11607 // 575 12567
    const val ANIM_TURMOIL = 11605 // 575 12565
    const val ANIM_BERSERKER = 11629 // 575 12589
    const val ANIM_DEFLECT = 11613 // 575 12573: a swiping reach (unconfirmed)
    const val ANIM_SAP = 11609 // 575 12569
    const val ANIM_LEECH = 11615 // 575 12575 (unconfirmed)
    const val ANIM_TO_CURSES = 11603 // 575 12563: the Zaros altar's kneel
    const val ANIM_TO_PRAYERS = 11604 // 575 12564

    fun deflectGfx(style: CombatStyle) = when (style) {
        CombatStyle.MELEE -> spot(2230)
        CombatStyle.RANGE -> spot(2229)
        CombatStyle.MAGIC -> spot(2228)
    }

    /** A sap's or leech's graphics: [cast] on its owner (saps only), [projectile], [hit] on the target. */
    class Drain(val cast: Int?, val projectile: Int, val hit: Int)

    fun drainGfx(t: PrayerType): Drain? = when (t) {
        SAP_WARRIOR -> Drain(spot(2214), spot(2215), spot(2216))
        SAP_RANGER -> Drain(spot(2217), spot(2218), spot(2219))
        SAP_MAGE -> Drain(spot(2220), spot(2221), spot(2222))
        SAP_SPIRIT -> Drain(spot(2223), spot(2224), spot(2225))
        LEECH_ATTACK -> Drain(null, spot(2231), spot(2232))
        LEECH_RANGED -> Drain(null, spot(2236), spot(2238))
        LEECH_MAGIC -> Drain(null, spot(2240), spot(2242))
        LEECH_DEFENCE -> Drain(null, spot(2244), spot(2246))
        LEECH_STRENGTH -> Drain(null, spot(2248), spot(2250))
        LEECH_ENERGY -> Drain(null, spot(2252), spot(2254))
        LEECH_SPECIAL_ATTACK -> Drain(null, spot(2256), spot(2258))
        else -> null
    }
}

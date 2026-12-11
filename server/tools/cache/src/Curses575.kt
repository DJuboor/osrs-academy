package academy.cache

import academy.cache.FlatModel.Companion.hsl
import academy.cache.FlatModel.Companion.light
import academy.cache.FlatModel.Companion.turn

/**
 * The Ancient Curses' assets from 575 (content: the Temple at Senntisten): the prayer head icons, the curses'
 * spotanims (575 id + 137) with their models and seqs, and the player seqs the curses play (575 id - 960; on 575's
 * player framebase 0, which keeps 530's: [RIG_BASES]). Models 64000-64199, framesets 3100-3149, framebases 2700-2719.
 * The Altar of Zaros (the restored temple's, and a POH chapel copy) takes models 64400-64419 and locs 59200-59219.
 */
private val CURSE_IDS = Rs575Ids(models = 64000..64199, seqs = 11600..11699, spots = 2350..2403, framesets = 3100..3149, bases = 2700..2719)
private val ALTAR_IDS = Rs575Ids(models = 64400..64419, locs = 59200..59219, seqs = 11633..11699, framesets = 3150..3159, bases = 2720..2729)

private fun curseSeq(rs575: Int, note: String) = Rs575Seq(rs575, CURSE_IDS, id = rs575 - 960, note = note)
private fun curseSpot(rs575: Int, note: String) = Rs575Spot(rs575, CURSE_IDS, id = rs575 + 137, note = note)

/**
 * The POH chapel's Zarosian altar (loc 59201, Edits.kt): 575's Altar of Zaros (base 50588, its four flames 50587, which
 * the temple's loc animates with seq 11633) turned 45 degrees so the posts stand at the space's corners, and recoloured
 * from 575's own tints: its marble (575 texture 213) black-purple, its stone (388) silver, the Zaros cross's
 * heart (388 at lightness 78) and the flames (110) violet. 575 drew its flames with a fire texture 530 lacks; drawn
 * plain, 575's 12-unit wisps read as needles, so each is three times as wide about its post's middle (129 out), filling
 * the post's bowl. Models 64402-64403.
 */
val ZAROS_FLAT_MODELS = listOf(
    FlatModel(64402, 50588, rs575 = true, reshape = { turn(it, 45) }) { t, c ->
        when {
            t == 213 -> hsl(51, 3, 8 + light(c) / 4)
            t == 388 && light(c) == 78 -> hsl(50, 7, 52)
            else -> hsl(42, 1, 40 + light(c) * 3 / 5)
        }
    },
    FlatModel(64403, 50587, rs575 = true, reshape = { v ->
        for (axis in intArrayOf(0, 2)) {
            val post = if (v[axis] > 60) 129 else if (v[axis] < -60) -129 else 0
            v[axis] = post + 3 * (v[axis] - post)
        }
        turn(v, 45)
    }) { _, c -> hsl(48 + (c shr 10) - 4, 7, light(c) * 11 / 10 - 10) },
)

val CURSES_575: List<Rs575Port> = listOf(
    // headicons_prayer: 575's 21 frames, 530's 12 first (the curses' deflects, soul split and wrath after)
    Rs575Sprite(440, same = 0..11, note = "headicons_prayer"),
    // the player's casts, on the player framebase
    curseSeq(12563, "kneels, arms raised: the Zaros altar's (to the curses)"),
    curseSeq(12564, "the Zaros altar's other (back to the standard prayers)"),
    curseSeq(12565, "Turmoil: crouches, arms raised"),
    curseSeq(12567, "Protect Item: crouches"),
    curseSeq(12569, "sap: points"),
    curseSeq(12573, "a swiping reach (deflect or leech: unconfirmed)"),
    curseSeq(12575, "bows, then arms raised (leech: unconfirmed)"),
    curseSeq(12583, "arms raised, then doubled over (Wrath: unconfirmed)"),
    curseSeq(12584, "a punch to the ground (unconfirmed)"),
    curseSeq(12589, "Berserker: crouches, arms raised"),
    curseSeq(12591, "curse cast"),
    curseSeq(12592, "curse cast"),
    // the spotanims' own seqs, each into its own id the same way
    curseSeq(12566, "Turmoil's gfx"), curseSeq(12568, "Protect Item's gfx"), curseSeq(12570, "sap gfx (on the caster)"),
    curseSeq(12571, "sap projectile"), curseSeq(12572, "sap impact"), curseSeq(12574, "deflect gfx"),
    curseSeq(12576, "leech gfx"), curseSeq(12577, "leech gfx"), curseSeq(12578, "leech gfx"), curseSeq(12579, "leech gfx"),
    curseSeq(12580, "wrath gfx"), curseSeq(12581, "wrath gfx"), curseSeq(12582, "wrath gfx"),
    curseSeq(12585, "soul split gfx"), curseSeq(12586, "soul split gfx"), curseSeq(12587, "soul split gfx"), curseSeq(12588, "soul split gfx"),
    curseSeq(12590, "Berserker's gfx"),
    // the curses' spotanims
    curseSpot(2213, "Protect Item"),
    curseSpot(2214, "Sap Warrior: cast"), curseSpot(2215, "Sap Warrior: projectile"), curseSpot(2216, "Sap Warrior: impact"),
    curseSpot(2217, "Sap Ranger: cast"), curseSpot(2218, "Sap Ranger: projectile"), curseSpot(2219, "Sap Ranger: impact"),
    curseSpot(2220, "Sap Mage: cast"), curseSpot(2221, "Sap Mage: projectile"), curseSpot(2222, "Sap Mage: impact"),
    curseSpot(2223, "Sap Spirit: cast"), curseSpot(2224, "Sap Spirit: projectile"), curseSpot(2225, "Sap Spirit: impact"),
    curseSpot(2226, "Turmoil"), curseSpot(2227, "deflect (its fourth colour, model 50779: Deflect Summoning?)"),
    curseSpot(2228, "Deflect Melee"), curseSpot(2229, "Deflect Missiles"), curseSpot(2230, "Deflect Magic"),
    // the leeches, four each (by their models' colours, in 575's order): a bolt (seq 12576), spikes (12577) and a burst in two
    // timings (12578, 12579)
    *listOf("Attack", "Ranged", "Magic", "Defence", "Strength", "Energy", "Special Attack").flatMapIndexed { i, stat ->
        (2231 + 4 * i..2234 + 4 * i).map { s -> curseSpot(s, "Leech $stat") }
    }.toTypedArray(),
    curseSpot(2259, "Wrath"), curseSpot(2260, "Wrath"), curseSpot(2261, "Wrath"), curseSpot(2262, "Soul Split"),
    curseSpot(2263, "Soul Split: projectile"), curseSpot(2264, "Soul Split: projectile back"), curseSpot(2265, "Soul Split"),
    curseSpot(2266, "Berserker"),
    // the Altar of Zaros (575's 3 by 3 altar, op Pray, seq 9639): the restored Senntisten temple's (the POH chapel's copy,
    // 59201, is a NewLoc on the gilded altar's definition: Edits.kt)
    Rs575Loc(47120, ALTAR_IDS, id = 59200, note = "Altar of Zaros (the temple at Senntisten)"),
    // the restored temple at Senntisten (x 3136-3199, y 5696-5759; empty in 530's map), whole: its Altar of Zaros is 59200
    // above; its other locs 59220-59399, models 64420-64999
    Rs575Region(12633, Rs575Ids(models = 64420..64999, locs = 59220..59399, seqs = 11633..11699, framesets = 3160..3199, bases = 2730..2759),
        note = "the temple at Senntisten, restored"),
)

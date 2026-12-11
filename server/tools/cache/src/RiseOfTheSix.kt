package academy.cache

import academy.cache.FlatModel.Companion.hsl
import academy.cache.FlatModel.Companion.light

/*
 * Rise of the Six (RuneScape's 2013 Barrows boss fight, content.minigame.riseofthesix, whose ids mirror these): the six
 * brothers' shadows, the well in the Barrows that leads down, the split arena with the shadow portal down its middle, the
 * shadow realm, the chest and the collapsing tunnel out. The brothers and the chest are RuneScape 2013's own (OpenRS2's
 * cache 465: npcs 18538-18545, models/rs2013_<model>.dat; their animations 530's, below), the brothers' plate and
 * leather, which 2013 drew from textures 530 hasn't, lifted to the pale grey of 2013's shots; 2013's well and portal are
 * an invisible face and particles, so ours are built for it (models/kk_*.dat); the Corporeal Beast's cave as the arena
 * (its east chamber split down the middle) and a darkened copy as the shadow realm; the Kalphite Lair's upper tunnels,
 * unlit, as the way out.
 * Ids: npcs 8810-8815, models 54546-54549, 54564-54565, 54606 and 54610-54621, spotanim 2256, render animation 1522, locs 44810-44816, map
 * squares 7716-7718.
 */

/**
 * Each brother: 530's npc he copies (and whose stances and moves he keeps, but Torag's and Verac's, below), his name and
 * 2013's models (body, weapon).
 * 2013's own animations for them don't come across: they run on 2013's player framebase, 347 transforms with bone
 * labels past 255, and cut to 530's 255 a stand folds them up (so do the brothers' own 2013 seqs, 18288-21940: all on
 * that framebase). So the 2013 models are re-rigged onto 530's player skeleton, which the copied npcs' animations move:
 * - each 2013 bone (its own vertex label) moves with the 530 labels its vertices lie nearest on 530's model of the
 *   brother, only those with a tenth of its votes and that move with its main one (their centres never 16 apart in
 *   his seqs on 530's model), so a robe panel beside a hanging hand never follows the hand;
 * - each face then lies wholly on one label (of its corners', the one that swings least), its corners copied where a
 *   neighbour's face takes another: rigid pieces, which can't stretch (RiseOfTheSixTest);
 * - 530 turns a limb about the centre of all the vertices on a few labels (the shoulders' 4 joint vertices): where a
 *   swing that moves ours turns about a label ours lacks, or whose centre or share lies off 530's, vertices that only
 *   set that centre are added on it (each held by a face of no area, which draws nothing but keeps it through the
 *   client's merge of the npc's models);
 * - the weapon, which 2013 holds level at the hip, turned onto 530's (principal axes, each end chosen by eye beside
 *   530's posed by his stand), its centre on 530's weapon's centre (530's swings turn about it), every vertex labelled 50,
 *   the held weapon's. Torag's (one double-headed hammer) and Verac's (a long spiked flail) are held in both hands under
 *   the head, where 530's brothers swing two hammers and a chain one-handed: theirs are laid end to end over a 530
 *   two-handed weapon whose moves they take instead (render animation 1522, the maul's stand 1662 and walk 1663; Torag
 *   the granite maul's 1665, Verac the Tzhaar-ket-om's 2661; both block as the maul, 1666), so the head does the striking.
 */
private data class Brother(val from: Int, val name: String, val body: Int, val weapon: Int)
private val BROTHERS = listOf(
    Brother(2025, "Ahrim the Blighted", 91490, 91521),
    Brother(2026, "Dharok the Wretched", 91497, 91500),
    Brother(2027, "Guthan the Infested", 91494, 91531),
    Brother(2028, "Karil the Tainted", 91491, 91511),
    Brother(2029, "Torag the Corrupted", 91492, 91513),
    Brother(2030, "Verac the Defiled", 91496, 91506),
)

/** Their models as ours: 54610 on, body then weapon, a brother after another. */
private fun brotherModel(i: Int, weapon: Boolean) = 54610 + 2 * i + if (weapon) 1 else 0

/** The well and the portal, built for them (models/kk_*.dat): a ruined sandstone well, a dark ring in near-black purple fire round a swirl (its seq 11473, Effects2013.kt); the chest 2013's. */
val SIX_MODELS = listOf(NewModel(54564, file = "kk_54564.dat"), NewModel(54565, file = "kk_54565.dat"), NewModel(54606, file = "rs2013_27886.dat")) +
    BROTHERS.flatMapIndexed { i, b -> listOf(NewModel(brotherModel(i, false), file = "rs2013_${b.body}.dat"), NewModel(brotherModel(i, true), file = "rs2013_${b.weapon}.dat")) }

val SIX_FLAT_MODELS = listOf(
    // the toxic cloud (4086) as the tunnel's purple gas
    FlatModel(54546, 4086, opaque = false) { _, _ -> hsl(50, 5, 40) },
    // Guthan's impaling spike: a stalagmite (693) in shadow
    FlatModel(54547, 693) { _, _ -> hsl(52, 3, 14) },
    // the rift's rocks down the arena's middle: the Kalphite Lair's rock pile (11799) dark
    FlatModel(54549, 11799) { _, c -> hsl(52, 1, 10 + light(c) / 5) },
)

private val ATTACK = listOf(null, "Attack", null, null, null)

/** Torag's and Verac's stance: a two-handed weapon's, the granite maul's (530's render animation 27). */
val SIX_BAS = listOf(NewBas(1522, stand = 1662, walk = 1663, run = 1664))

val SIX_NPCS = BROTHERS.mapIndexed { i, b ->
    NewNpc(8810 + i, from = b.from, name = b.name, level = 650, scale = 100, recolour = emptyMap(), options = ATTACK,
        look = NpcLook(listOf(brotherModel(i, false), brotherModel(i, true)), size = 1, bas = if (b.from == 2029 || b.from == 2030) 1522 else null))
}

private val NO_OPTIONS = listOf<String?>(null, null, null, null, null)

val SIX_LOCS = listOf(
    NewLoc(44810, from = 3305, name = "Well", options = listOf("Climb-down", null, null, null, null), models = listOf(54564), size = 2, interactive = true),
    NewLoc(44811, from = 23598, name = "Shadow portal", options = listOf("Enter", null, null, null, null), models = listOf(54565), size = 3,
        interactive = true, anim = 11473),
    NewLoc(44812, from = 6775, name = "Chest", options = listOf("Open", null, null, null, null), models = listOf(54606), size = 2),
    NewLoc(44813, from = 3832, name = "Rope", options = listOf("Climb-up", null, null, null, null), models = listOf(1487)),
    NewLoc(44814, from = 26578, name = "Shadow gas", options = NO_OPTIONS, models = listOf(54546), size = 3, anim = 11320, scale = 160),
    NewLoc(44815, from = 26578, name = "Shadow spike", options = NO_OPTIONS, models = listOf(54547), scale = 120),
    NewLoc(44816, from = 23598, name = "Rocks", options = NO_OPTIONS, models = listOf(54549)),
)

val SIX_SPOTS = listOf(
    // a shadow pit, a falling shadow: the Shilo gas cloud (11163, untextured) black-violet
    NewSpot(2256, model = 11163, anim = 3124, recolour = listOf(8427, 7644, 7128, 6096, 5056, 8417).associateWith { hsl(50, 4, 10 + light(it) / 5) }),
)

/** The well in the Barrows, among the huts west of the brothers' wall. */
val SIX_LOC_ADDITIONS = listOf(LocAddition(44810, 0, 3540, 3309))

/**
 * The arena's tiles (map square 7716, from the Corporeal Beast's cave, 11844 plane 2): its east chamber, x 30-54, the
 * rift down x 42 with the portal on it, the neck west of it shut. The chamber's floor dusty mauve (underlay 74).
 */
private val RIFT = (20..44).filter { it !in 30..32 }.map { MapLoc(44816, 0, 42, it, 10, it % 4) } + MapLoc(44811, 0, 41, 30, 10, 0) +
    (26..36).map { MapLoc(44816, 0, 29, it, 10, it % 4) }

val SIX_TEMPLATES = listOf(
    StyleTemplate(7716, 0, 11844, 2, emptyMap(), underlays = mapOf(63 to 74, 64 to 74, 148 to 6, 147 to 6), add = RIFT),
    // the shadow realm: the same, unlit
    StyleTemplate(7717, 0, 11844, 2, emptyMap(), underlays = mapOf(63 to 149, 64 to 6, 148 to 149, 147 to 149), add = RIFT),
    // the way out: the Kalphite Lair's upper tunnels, unlit, from their east cave south to a rope up
    StyleTemplate(7718, 0, 13972, 2, mapOf(3829 to -1, 23609 to -1, 23598 to 44816, 23599 to 44816), underlays = mapOf(14 to 6, 129 to 149, 13 to 6),
        add = listOf(MapLoc(44813, 0, 46, 6, 10, 0))),
)

package academy.cache

import org.openrs2.cache.Cache
import java.nio.file.Files
import java.nio.file.Path

/*
 * The systems 2010-2011 monsters drop into: from build 634 (OpenRS2 cache 283, 9 December 2010; `RS634=1
 * rs575_cache.py obj` exports them into rs634) the ancient effigies of 15 June 2010 and their dragonkin lamp, and the
 * court summons of 9 June 2010. Ids: objs 21600-21699 (634's o is ours o + 2843), models 161000-161099.
 */
private val C12_634_IDS = Rs575Ids(models = 161000..161099, objs = 21600..21699, objShift = 21600 - 18757, keepFaceColour = true)

val C12_634: List<Rs575Port> = listOf(
    Rs575Obj(18778, C12_634_IDS, note = "Starved ancient effigy"), Rs575Obj(18779, C12_634_IDS, note = "Nourished ancient effigy"),
    Rs575Obj(18780, C12_634_IDS, note = "Sated ancient effigy"), Rs575Obj(18781, C12_634_IDS, note = "Gorged ancient effigy"),
    Rs575Obj(18782, C12_634_IDS, note = "Dragonkin lamp"), Rs575Obj(18783, C12_634_IDS, note = "Antique lamp (Historian Minas's, for an effigy)"),
)

/*
 * From build 699 (OpenRS2 cache 1610, 6 January 2012; `rs699_cache.py obj` exports them into rs699): the accursed and
 * infernal urns of 15 February 2011 (content.skill.prayer.PrayerUrns), each (nr)'s noted form with it. Ids: objs
 * 21720-21739 (699's o is ours o + 5305), models 161100-161199.
 */
private val C12_URN_IDS = Rs575Ids(models = 161100..161199, objs = 21720..21739, objShift = 21720 - 20415, keepFaceColour = true)

val C12_699: List<Rs575Port> = listOf(20415 to "unf", 20416 to "nr", 20418 to "r", 20419 to "filling", 20420 to "full").flatMap { (o, form) ->
    listOf(Rs575Obj(o, C12_URN_IDS, note = "Accursed urn ($form)"), Rs575Obj(o + 6, C12_URN_IDS, note = "Infernal urn ($form)"))
}

/** These systems' skill guide rows: the urns in Crafting's pottery (two soft clay shaped at a potter's wheel, fired in a pottery oven), fellstalk and morchella. */
val C12_GUIDE_ROWS: List<GuideRow> = listOf(
    GuideRow(1000, 3, 26, 21721, "Members: Accursed urn", "accursed urns", lead = "Members can now craft and fire ", tail = "."),
    GuideRow(1000, 3, 62, 21727, "Members: Infernal urn", "infernal urns", lead = "Members can now craft and fire ", tail = "."),
    // fellstalk and morchella: Farming's herbs and special patches, Herblore's cleaning and potions
    GuideRow(1014, 6, 91, 21706, "Fellstalk", "fellstalk", lead = "You can now plant ", tail = "."),
    GuideRow(1014, 7, 74, 21702, "Morchella mushroom", "morchella mushrooms", lead = "You can now plant ", tail = "."),
    GuideRow(1002, 1, 91, 21704, "Fellstalk", "fellstalk", lead = "You can now clean ", tail = "."),
    GuideRow(1002, 0, 91, 21708, "Fellstalk potion (unf)", "fellstalk potions (unf)", lead = "You can now make ", tail = ".", note = "Vial of water & clean fellstalk"),
    GuideRow(1002, 0, 94, 21712, "Prayer renewal", "prayer renewal potions", lead = "You can now make ", tail = ".", note = "Fellstalk potion (unf) & morchella mushroom"),
)

/*
 * From build 699: September 2011's fellstalk and morchella mushrooms (content.skill.farming, content.skill.herblore's
 * PrayerRenewal). Objs 21700-21719 (699's o is ours o + 80), each with its noted form, and the spore's stack looks
 * (699's 21616-21619, which the shift would put below the range) at 21740-21743; models 161200-161299; the
 * patches' looks at locs 45100-45139 (699's herb patches show fellstalk at their states 60-66, which 530's patches
 * spend on other herbs, so ours take 110-116, free in 530's; 699's mushroom patch shows morchella at 26-50, free in 530's).
 */
private val C12_FARM_IDS = Rs575Ids(models = 161200..161299, locs = 45100..45139, objs = 21700..21719, objShift = 21700 - 21620, keepFaceColour = true)

/** 699's fellstalk looks: on the four herb patches, and on the Troll Stronghold's, planted, three growing, grown. */
private val FELLSTALK_LOOKS = listOf(21101, 21127, 21159, 21178, 21185)
private val TROLL_FELLSTALK_LOOKS = listOf(21188, 21204, 21221, 21222, 21230)

/** 699's mushroom patch (loc 8337) states 26-50: morchella's six growing, nine to pick, five diseased, five dead. */
private val MORCHELLA_STATES = listOf(17789, 17790, 17791, 17792, 17793, 17794, 17795, 17796, 17797, 17798, 17800, 17802, 17803, 17804, 17806,
    17807, 17809, 17811, 17812, 17813, 17814, 17815, 17816, 17817, 17818)

private val C12_LOCS = (FELLSTALK_LOOKS + TROLL_FELLSTALK_LOOKS + MORCHELLA_STATES).withIndex().associate { (i, l) -> l to 45100 + i }

val C12_FARM_699: List<Rs575Port> = listOf(
    "Morchella mushroom spore", "Fellstalk seed", "Morchella mushroom", "Clean fellstalk", "Grimy fellstalk", "Fellstalk potion (unf)",
    "Prayer renewal (4)", "Prayer renewal (3)", "Prayer renewal (2)", "Prayer renewal (1)",
).let { notes -> listOf(21620, 21621, 21622, 21624, 21626, 21628, 21630, 21632, 21634, 21636).zip(notes) }
    .map { (o, note) -> Rs575Obj(o, C12_FARM_IDS, note = note) } +
    (21616..21619).map { Rs575Obj(it, C12_FARM_IDS, id = it + 124, note = "a stack of Morchella mushroom spores") } +
    C12_LOCS.map { (l, id) -> Rs575Loc(l, C12_FARM_IDS, id = id, note = "a fellstalk or morchella look") }

/** Our patches' multiloc states (CacheEdit): the herb patches' 110-116 and the Canifis mushroom patch's 26-50. */
val C12_LOC_STATES: Map<Int, Map<Int, Int>> = listOf(8150, 8151, 8152, 8153).associateWith { herbStates(FELLSTALK_LOOKS) } +
    (18816 to herbStates(TROLL_FELLSTALK_LOOKS)) +
    (8337 to MORCHELLA_STATES.withIndex().associate { (i, l) -> 26 + i to C12_LOCS.getValue(l) })

/** Planted, three growing and grown (three picks left) at 110-116, as 530's torstol is at 103-109. */
private fun herbStates(looks: List<Int>) = (0..6).associate { s -> 110 + s to C12_LOCS.getValue(looks[minOf(s, 4)]) }

/*
 * Court Cases (9 June 2010) from build 634: the summons, case reports, crime scene viewing orb and magnifying
 * glass, the evidence and the rewards (objs 18757-18777 at the shift above, so 21600-21620; the barrister top and rainbow
 * afro at 21640 on), and the courthouse's clerk, judge, jury, counsel, defendants and witnesses 634 adds (11452-11465 at
 * 14400 on, 12189-12241 at 14420 on). Models 161300-161849 (the interfaces' 161850-161899); their render animations
 * at seqs 13700-13779 (pinned in ids/634.txt), framesets 4400-4439, framebases 4000-4039 and BAS 2150-2179 (the scene
 * locs' take the rest: 13780-13799, 4440-4449, 4040-4049).
 */
private val COURT_IDS = Rs575Ids(models = 161300..161849, objs = 21600..21620, objShift = 21600 - 18757, seqs = 13700..13779,
    framesets = 4400..4439, bases = 4000..4039, bass = 2150..2179, keepFaceColour = true)
private val COURT_LATE_IDS = COURT_IDS.copy(objs = 21640..21659, objShift = 21640 - 19735)
private val COURT_NPC_IDS = COURT_IDS.copy(npcs = 14400..14413, npcShift = 14400 - 11452)
private val COURT_NPC2_IDS = COURT_IDS.copy(npcs = 14420..14499, npcShift = 14420 - 12189)

val C12_COURT_634: List<Rs575Port> get() = COURT_634_MODELS.map { (m, id) -> Rs575Model(m, COURT_IDS, id = id, note = "Court Cases interface model") } + listOf(
    "Court summons", "Case report 1", "Case report 2", "Case report 3", "Crime scene viewing orb", "Magnifying glass",
    "Mission machine", "Magical amplifier", "Bat in a box", "Nightstick", "Humble pie", "Mystery box",
    "Dossier photo", "Dossier photo", "Dossier photo", "Dossier photo", "Dossier photo", "Dossier photo", "Dossier photo",
    "Barrister wig", "Gavel",
).mapIndexed { i, note -> Rs575Obj(18757 + i, COURT_IDS, note = note) } +
    listOf(Rs575Obj(19735, COURT_LATE_IDS, note = "Barrister top"), Rs575Obj(19747, COURT_LATE_IDS, note = "Rainbow afro")) +
    listOf("Mugger (level: 6)", "Roger Murray", "River troll", "Moira", "Molly", "Arresting officer", "Botros", "Oliver B'Gard",
        "Richard Maney", "Clerk", "Court judge", "Jury", "Defender", "Prosecutor")
        .mapIndexed { i, note -> Rs575Npc(11452 + i, COURT_NPC_IDS, note = note) } +
    listOf(12189 to "Mime", 12190 to "Gamdin", 12191 to "Gamdin", 12192 to "Vidar Ilknot", 12193 to "H.A.M. member", 12194 to "H.A.M. guard",
        12229 to "H.A.M. member", 12230 to "Barbarian", 12231 to "Wizard", 12232 to "Ernest", 12233 to "Flora", 12234 to "Party Pete",
        12235 to "Ikis Krum", 12236 to "Frozen Ikis Krum", 12237 to "Ikis Krum", 12238 to "Will", 12239 to "Sawmill operator",
        12240 to "Simon Sez", 12241 to "Frog")
        .map { (n, note) -> Rs575Npc(n, COURT_NPC2_IDS, note = note) } +
    COURT_634_SEQS.map { (s, id) -> Rs575Seq(s, COURT_IDS, id = id, note = "Court Cases juror's idle") }

/*
 * The crime scenes' locs 634 adds (55302-55339: the graves, mausoleum and dirt, the laboratory's sack, feather and strange
 * machine, the H.A.M. cell's receipt and doors, the party's amplifier and frozen guests), which only cache 283 holds: ported
 * beside Dungeoneering's 634-only locs (Rs601.kt's rs634, from rs601/634) at 45140 + (l - 55302), models 161900-161999.
 */
// the scene locs port with Dungeoneering's 634 porter (its pins in ids/dungeoneering.txt), so their animations take the
// top of the court's ranges, which the court's own port leaves alone
private val COURT_SCENE_IDS = Rs575Ids(models = 161900..161999, locs = 45140..45199, seqs = 13780..13799, framesets = 4440..4449,
    bases = 4040..4049, keepFaceColour = true)
val C12_COURT_SCENE_634: List<Rs575Port> get() = (55302..55339).map { Rs575Loc(it, COURT_SCENE_IDS, id = 45140 + it - 55302, note = "Court Cases crime scene") } +
    listOf(Rs575Loc(4409, COURT_SCENE_IDS, id = 45178, note = "Court Cases filing cabinet (634 named our nameless 4409)"),
        Rs575Loc(4410, COURT_SCENE_IDS, id = 45179, note = "Court Cases filing cabinet, open")) +
    COURT_ROOM_634.map { (l, id) -> Rs575Loc(l, COURT_SCENE_IDS, id = id, note = "Court Cases courtroom") }

/*
 * The courtroom as 634 furnished it (its square 28_66, cache 283's key): the scales-of-justice banners (634's loc 4422, a
 * wall decoration) two on each side wall and two on the north wall, and the blue rug (4435 its ends, 4436 its edges,
 * 4440 its middle) before the judge and up the aisle, in place of 530's floor decoration on those tiles. 634 reused
 * these ids (530's 4422 is a barricade, the rest blank), so they take ours. 634 moves the north wall a tile
 * north; ours stays, its two banners a tile south on the same wall. The east wall's six decorations (530's 26030),
 * which 634 has not, are taken out.
 */
val COURT_ROOM_634 = mapOf(4422 to 45180, 4435 to 45181, 4436 to 45182, 4440 to 45183)
private fun courtroom(l: Int, x: Int, y: Int, type: Int, rot: Int) = LocAddition(COURT_ROOM_634.getValue(l), 0, x, y, type, rot)

val COURT_LOC_REMOVALS = listOf(
    LocRemoval(0, 1817..1822, 4269..4271, setOf(25830, 25831)),
    LocRemoval(0, 1819..1820, 4262..4266, setOf(25830, 25831)),
    LocRemoval(0, 1825..1825, 4259..4274, setOf(26030)),
)

val COURT_LOC_ADDITIONS = listOf(
    courtroom(4422, 1814, 4263, 4, 0), courtroom(4422, 1814, 4265, 4, 0), courtroom(4422, 1825, 4263, 4, 2),
    courtroom(4422, 1825, 4265, 4, 2), courtroom(4422, 1818, 4276, 4, 1), courtroom(4422, 1821, 4276, 4, 1),
    courtroom(4435, 1817, 4269, 22, 3), courtroom(4435, 1817, 4271, 22, 0), courtroom(4435, 1822, 4269, 22, 2),
    courtroom(4435, 1822, 4271, 22, 1), courtroom(4435, 1819, 4262, 22, 3), courtroom(4435, 1819, 4266, 22, 0),
    courtroom(4435, 1820, 4262, 22, 2), courtroom(4435, 1820, 4266, 22, 1),
    courtroom(4436, 1817, 4270, 22, 3), courtroom(4436, 1822, 4270, 22, 1),
) + (1818..1821).flatMap { x -> listOf(courtroom(4436, x, 4269, 22, 2), courtroom(4436, x, 4271, 22, 0), courtroom(4440, x, 4270, 22, 1)) } +
    (4263..4265).flatMap { y -> listOf(courtroom(4436, 1819, y, 22, 3), courtroom(4436, 1820, y, 22, 1)) }

/*
 * The court's two 634 interfaces, each into one of ours whole: the fingerprint match (986 -> 1190) and the jury (987 ->
 * 1191), exported by `rs601_cache.py 634 iface` and kept apart in rs601/634court (Dungeoneering's 634 interfaces move
 * every sprite of rs601/634 they find into their own ids, in group order). The models they show (the prints, the jurors'
 * figures, the frames) are 634's at fixed ids, [COURT_634_MODELS]; a sprite 530 has not alike goes to 9800-9899. The
 * jurors' figures idle on 634's own seqs, [COURT_634_SEQS].
 */
val COURT_634_IFACES = mapOf(986 to 1190, 987 to 1191)
val COURT_634_MODELS: Map<Int, Int> = (listOf(25798) + (57722..57748)).withIndex().associate { (i, m) -> m to 161850 + i }
val COURT_634_SPRITES = 9800..9899

/** The jurors' idle animations: 634's seqs (`RS634=1 rs575_cache.py seq`, rs634/) at fixed ids, the rest of the court's seq range. */
val COURT_634_SEQS: Map<Int, Int> = ((14701..14711) + 12287).withIndex().associate { (i, s) -> s to 13729 + i }

fun portCourt634Interfaces(cache: Cache, dir: Path, dryRun: Boolean) {
    fun ours(a: Int, g: Int, f: Int): ByteArray? =
        if (!cache.exists(a, g, f)) null else cache.read(a, g, f).let { try { io.netty.buffer.ByteBufUtil.getBytes(it) } finally { it.release() } }
    fun alike(a: ByteArray, b: ByteArray?): Boolean {
        if (b == null) return false
        val x = Sprites.decode(a); val y = Sprites.decode(b)
        return x.size == y.size && x.indices.all { (Sprites.difference(x[it], y[it]) ?: 99.0) <= 4.0 }
    }
    var changed = 0
    fun write(a: Int, g: Int, f: Int, bytes: ByteArray) {
        if (ours(a, g, f)?.contentEquals(bytes) == true) return
        changed++
        if (!dryRun) cache.write(a, g, f, io.netty.buffer.Unpooled.wrappedBuffer(bytes))
    }
    val court = dir.resolveSibling("634court")
    val moved = HashMap<Int, Int>()
    val free = COURT_634_SPRITES.iterator()
    for ((from, _) in COURT_634_IFACES) for (f in court.resolve("iface/$from").toFile().list()!!) {
        val d = Files.readAllBytes(court.resolve("iface/$from/$f"))
        if (d[1].toInt() and 0x7f != 5) continue
        val at = 2 + (if (d[1].toInt() and 0x80 != 0) (2 until d.size).first { d[it] == 0.toByte() } - 1 else 0) + 17
        val g = java.nio.ByteBuffer.wrap(d, at, 4).int
        if (g == -1 || g in moved) continue
        val file = listOf(court.resolve("sprite/$g.dat"), dir.resolve("sprite/$g.dat")).first { Files.exists(it) }
        val mine = Files.readAllBytes(file)
        if (alike(mine, ours(8, g, 0))) continue
        val to = free.next().also { moved[g] = it }
        write(8, to, 0, mine)
    }
    for ((from, to) in COURT_634_IFACES) {
        val files = court.resolve("iface/$from").toFile().list()!!.filter { it.endsWith(".dat") }.map { it.removeSuffix(".dat").toInt() }.sorted()
        check(files == files.indices.toList()) { "634 interface $from: components not 0 until ${files.size}" }
        for (f in files) write(INTERFACES, to, f, if601To530(Files.readAllBytes(court.resolve("iface/$from/$f.dat")), moved = moved, models = COURT_634_MODELS, seqs = COURT_634_SEQS))
        println("634 interface $from -> $to: ${files.size} components, sprites moved $moved")
    }
    println("Court Cases' 634 interfaces: ${if (changed == 0) "nothing to change" else if (dryRun) "$changed would change" else "$changed changed"}")
}

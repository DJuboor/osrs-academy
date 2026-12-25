package academy.cache

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

// ---- Dungeoneering: the Daemonheim spellbook, 634's (cache 283's interface 950) ----

/** Ours: interfaces 1170-1179 are this file's; content.minigame.dungeoneering.DgSpellbook mirrors its components. */
const val DG_SPELLBOOK = 1170

/** Its autocast list: 530's (319, a staff's Spell button) with this book's sixteen spells in it and the four surges after them. */
const val DG_AUTOCAST = 1179
private const val AUTOCAST_319 = 319
/** The book's combat spells as the list holds them, a tier a row: air, water, earth, fire. The bottom row is the surges. */
private val AUTOCAST_SPELLS = listOf(25, 27, 28, 30, 32, 36, 37, 41, 42, 43, 45, 47, 48, 49, 54, 58, 61, 62, 63, 66)

/** 634's spellbook, as `rs601_cache.py spellbook` exports it to rs634/. */
private const val SPELLBOOK_634 = 950

/**
 * 634's sprite groups the book shows that 530 has nothing alike at: defensive casting's shield, the four filters, the
 * autocast frames (2191-2197) and the surges' icons, lit and dim (500, 501, 811, 814-818), to ours 9184-9198 (sprites
 * 9170-9199 are this file's).
 */
val SPELLBOOK_MOVED: Map<Int, Int> = listOf(2191, 2192, 2193, 2194, 2195, 2196, 2197, 500, 501, 811, 814, 815, 816, 817, 818)
    .zip(9184..9198).toMap()

/** The gatestone spells' icons, at their own ids: 601's ([DG_SPRITES] keeps 2834-3064 for them), which 601's ports never show. */
val SPELLBOOK_OWN = 3056..3059

/** The runes the spells name (634's overworld ids, as 530's spellbook does) to Daemonheim's (601's 17780-17793, ours + 1400). */
val SPELLBOOK_RUNES = mapOf(556 to 19180, 555 to 19181, 557 to 19182, 554 to 19183, 558 to 19184, 562 to 19185, 560 to 19186,
    565 to 19187, 559 to 19188, 564 to 19189, 9075 to 19190, 561 to 19191, 563 to 19192, 566 to 19193)

/**
 * The clientscripts its handlers run that 530 has alike at those ids: the spell's own (6: icon lit or dim by level and
 * runes, and its tooltip, as 530's spellbook calls it) and the sort buttons' (2057-2061, as 530's). Gatestone Teleport's
 * (2271, which 530 hasn't) is 6 with no runes. The filters', defensive casting's and the autocast frame's (785, 941,
 * 1117-1128) are 634's own under ids 530 uses otherwise: those buttons are the server's (DgSpellbook).
 */
val SPELLBOOK_SCRIPTS = setOf(6, 2057, 2058, 2060, 2061)

/**
 * One of 634's if3 components in 530's layout. 634 writes a sprite's four bytes and a text's one more than 530 reads,
 * and a target verb after the circumfix, which 530 keeps in the circumfix; its target fields and server flags are 530's.
 * Handlers running [SPELLBOOK_SCRIPTS] stay, pointed at ours: the tooltip layer's component, the icons ([moved]) and the
 * runes ([SPELLBOOK_RUNES]); the others go, and with them their triggers.
 */
fun spellbookComponent(d: ByteArray, moved: (Int) -> Int): ByteArray {
    val b = ByteBuffer.wrap(d)
    val bytes = ByteArrayOutputStream()
    val out = DataOutputStream(bytes)
    fun u8() = b.get().toInt() and 0xff
    fun copy(n: Int) { out.write(d, b.position(), n); b.position(b.position() + n) }
    fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(d, f, b.position() - f - 1, Charsets.ISO_8859_1) }
    fun put(s: String) { out.write(s.toByteArray(Charsets.ISO_8859_1)); out.write(0) }
    check(u8() == 255) { "not an if3 component" }
    out.write(255)
    val t = u8()
    out.write(t)
    if (t and 0x80 != 0) put(str())
    copy(17) // client code, x, y, width, height, the four modes, the layer, hidden
    when (t and 0x7f) {
        0 -> copy(5)
        5 -> { out.writeInt(moved(b.int)); copy(11); b.int }
        4 -> { copy(2); put(str()); copy(8); b.get() }
        3, 9 -> copy(6)
        else -> error("if3 type ${t and 0x7f}")
    }
    val flags = (u8() shl 16) or (u8() shl 8) or u8()
    out.write(flags ushr 16); out.write(flags ushr 8); out.write(flags)
    check(u8() == 0) { "key codes" }
    out.write(0)
    put(str())
    val opFlags = u8()
    out.write(opFlags)
    repeat(opFlags and 0xf) { put(str()) }
    if (opFlags shr 4 > 0) copy(3)
    if (opFlags shr 4 > 1) copy(3)
    copy(3)
    val circumfix = str()
    put(str().ifEmpty { circumfix })
    if ((flags shr 11) and 0x7f != 0) copy(6)
    var kept = false
    repeat(20) {
        val args: MutableList<Any> = MutableList(u8()) { if (u8() == 0) b.int else str() }
        val script = args.firstOrNull() as? Int
        if (script == null || (script !in SPELLBOOK_SCRIPTS && script != 2271)) { out.write(0); return@repeat }
        kept = true
        if (script == 2271) args[0] = 6
        if (args[0] == 6) {
            val c = args[2] as Int
            check(c ushr 16 == SPELLBOOK_634) { "script 6's component $c" }
            args[2] = (DG_SPELLBOOK shl 16) or (c and 0xffff)
            args[3] = moved(args[3] as Int); args[4] = moved(args[4] as Int)
            for (i in 8..14 step 2) args[i] = SPELLBOOK_RUNES[args[i] as Int] ?: args[i].also { check(it == -1) { "rune $it" } }
        }
        out.write(args.size)
        for (a in args) if (a is Int) { out.write(0); out.writeInt(a) } else { out.write(1); put(a as String) }
    }
    repeat(5) {
        val n = u8()
        if (kept) { out.write(n); copy(4 * n) } else { out.write(0); b.position(b.position() + 4 * n) }
    }
    check(!b.hasRemaining()) { "${b.remaining()} bytes past the triggers" }
    return bytes.toByteArray()
}

/**
 * Ports 634's spellbook into ours at [DG_SPELLBOOK] whole, from [dir] (rs634/): the sprites 530 lacks placed
 * ([SPELLBOOK_MOVED], [SPELLBOOK_OWN]). Every other it shows is a spell 530's spellbooks have, at the same id: 634 redrew
 * those icons (2010), and the book keeps 530's, as our standard and lunar books show them ([ours] must hold each).
 */
fun portDgSpellbook(dir: Path, write: (Int, Int, Int, ByteArray) -> Unit, ours: (Int, Int, Int) -> ByteArray?) {
    for (g in SPELLBOOK_MOVED.keys + SPELLBOOK_OWN) {
        val mine = Files.readAllBytes(dir.resolve("sprite/$g.dat"))
        write(8, SPELLBOOK_MOVED[g] ?: g, 0, mine)
    }
    val shown = HashSet<Int>()
    val files = dir.resolve("iface/$SPELLBOOK_634").toFile().list()!!.filter { it.endsWith(".dat") }.map { it.removeSuffix(".dat").toInt() }.sorted()
    check(files == files.indices.toList()) { "634 interface $SPELLBOOK_634: components not 0 until ${files.size}" }
    val moved = { g: Int -> SPELLBOOK_MOVED[g] ?: g }
    for (f in files) write(INTERFACES, DG_SPELLBOOK, f, spellbookComponent(Files.readAllBytes(dir.resolve("iface/$SPELLBOOK_634/$f.dat"))) { g ->
        if (g >= 0) shown += g
        moved(g)
    })
    for (g in shown) if (g !in SPELLBOOK_MOVED && g !in SPELLBOOK_OWN) checkNotNull(ours(8, g, 0)) { "634 sprite $g: 530 has none: add it to SPELLBOOK_MOVED" }
    println("634 interface $SPELLBOOK_634 -> $DG_SPELLBOOK: ${files.size} components")
}

/** Where a 530 if3 sprite component's handlers start. */
private fun handlersAt(d: ByteArray): Int {
    val b = ByteBuffer.wrap(d)
    fun u8() = b.get().toInt() and 0xff
    fun skip(n: Int) = b.position(b.position() + n)
    fun str() { while (b.get() != 0.toByte()) Unit }
    check(u8() == 255 && u8() == 5) { "not an if3 sprite" }
    skip(17 + 15) // place and layer; the sprite, its angle and its look
    val flags = (u8() shl 16) or (u8() shl 8) or u8()
    check(u8() == 0) { "key codes" }
    str()
    val ops = u8()
    repeat(ops and 0xf) { str() }
    if (ops shr 4 > 0) skip(3)
    if (ops shr 4 > 1) skip(3)
    skip(3)
    str()
    if ((flags shr 11) and 0x7f != 0) skip(6)
    return b.position()
}

/**
 * Builds [DG_AUTOCAST]: each spell a button of 319's with the icon, level, runes and tooltip the book's own component has,
 * four a row; then 319's Cancel and the layer its tooltips draw on. The book must be in place.
 */
fun buildDgAutocast(write: (Int, Int, Int, ByteArray) -> Unit, ours: (Int, Int, Int) -> ByteArray?) {
    val button = checkNotNull(ours(INTERFACES, AUTOCAST_319, 0))
    val head = button.copyOf(handlersAt(button))
    val tooltip = AUTOCAST_SPELLS.size + 1
    AUTOCAST_SPELLS.forEachIndexed { i, c ->
        val spell = checkNotNull(ours(INTERFACES, DG_SPELLBOOK, c))
        val out = head + spell.copyOfRange(handlersAt(spell), spell.size)
        val b = ByteBuffer.wrap(out)
        b.putShort(4, (24 + 40 * (i % 4)).toShort()).putShort(6, (14 + 45 * (i / 4)).toShort())
        // script 6's arguments, a type byte before each: the script, the spell's component, the tooltips' layer, the icon dim and lit
        val args = head.size + 1
        check(b.getInt(args + 1) == 6 && b.getInt(args + 11) ushr 16 == DG_SPELLBOOK) { "component $c runs another script" }
        b.putInt(args + 11, (DG_AUTOCAST shl 16) or tooltip)
        b.putInt(19, b.getInt(args + 16))
        write(INTERFACES, DG_AUTOCAST, i, out)
    }
    write(INTERFACES, DG_AUTOCAST, tooltip - 1, checkNotNull(ours(INTERFACES, AUTOCAST_319, 16)))
    write(INTERFACES, DG_AUTOCAST, tooltip, checkNotNull(ours(INTERFACES, AUTOCAST_319, 17)))
}

/**
 * The surges as 634 casts them (GregHib/void's 634 spell tables: each element's cast seq without and with a staff, its
 * cast spot, projectile and impact; Fire Surge throws two projectiles of one and one of the other). Ids (this file's):
 * spots 3170-3199, seqs 13580-13609, framesets 4350-4379, framebases 3950-3979, models 160000-160999. The cast
 * seqs and the spots take fixed ids, in these orders, which content.minigame.dungeoneering.DgSpellbook names; what they
 * pull with them is allocated.
 */
private val SURGE_IDS = Rs575Ids(models = 160000..160999, seqs = 13580..13609, spots = 3170..3199, framesets = 4350..4379, bases = 3950..3979)
val SURGE_SEQS = listOf(10546, 14221, 10542, 14220, 14209, 14222, 2791, 14223)
val SURGE_SPOTS = listOf(457, 461, 2700, 2701, 2707, 2711, 2717, 2722, 2727, 2728, 2735, 2736, 2741)
val SURGES_634: List<Rs575Port> get() = SURGE_SEQS.mapIndexed { i, s -> Rs575Seq(s, SURGE_IDS, id = 13580 + i, note = "Surge cast") } +
    SURGE_SPOTS.mapIndexed { i, s -> Rs575Spot(s, SURGE_IDS, id = 3170 + i, note = "Surge") }

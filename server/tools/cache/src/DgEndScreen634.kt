package academy.cache

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path

// ---- Dungeoneering: the end-of-floor screen, 634's (cache 283's interface 933), run by Jagex's own clientscripts ----

/** Ours; content.minigame.dungeoneering.EndScreen mirrors its components, which keep 634's numbers. */
const val DG_END_SCREEN = 761

/** 634's, as `rs601_cache.py endscreen` exports it to rs634/endscreen/. */
private const val END_SCREEN_634 = 933

/**
 * 634's clientscripts whose ids 530 uses for others, to ours: the numbered boxes shown (949) and coloured (950-953, 1199).
 * The rest (2275-3276) keep theirs, which 530 leaves free.
 */
val END_SCRIPTS_MOVED = mapOf(950 to 3277, 951 to 3278, 952 to 3279, 953 to 3280, 1199 to 3281, 949 to 3282)

/** Our own: a click anywhere on the window finishes the animation, as its arrow does; the five names; the boxes once it is over. */
const val END_CLICK = 3283
const val END_NAMES = 3284
const val END_BOXES = 3285

/** The 634 scripts these name: the timer (the animation, a step each 20 ms client cycle), the arrow's, and the skulls' extra time. */
private const val END_TIMER = 3267
private const val END_SKIP = 3276
private const val END_DEATHS_TIME = 3265

/** The animation's length without a skull's extra time, and the point its arrow goes (3267's locals 9-36 and 9-34 added up). */
private const val END_LENGTH = 1650
private const val END_ARROW_GOES = 1350

/** The lines that show a loss: difficulty, complexity, guide mode and deaths; the total's percentage is never one. */
private val END_LOSSES = listOf(59, 60, 67, 77).map { (END_SCREEN_634 shl 16) or it }

/** The arrow's sprites (dim, then under the mouse): 530 has others at those ids. */
private val END_SPRITES_MOVED = mapOf(777 to DG_MOVED.getValue(777), 1732 to 3075)

/**
 * 634 colours a sprite by its component (a u32 after its flips: each pixel times it), which 530 cannot: the sizes red,
 * yellow and green, the green arrows and the unbalanced party's red frame. Each sprite and colour it shows is ours here,
 * the colour in the sprite's own palette.
 */
private val END_TINTS = listOf(1148 to 0xff0000, 1148 to 0xffff00, 1148 to 0x66ff00, 1535 to 0x64ff00, 1533 to 0x64ff00,
    3063 to 0xffff00, 3063 to 0x66ff00, 2853 to 0xff3232, 2854 to 0xff3232, 2855 to 0xff3232).withIndex().associate { (i, t) -> t to 9160 + i }

/** Sprite group [d] with its palette times [colour]. */
private fun tinted(d: ByteArray, colour: Int): ByteArray {
    fun u8(i: Int) = d[i].toInt() and 0xff
    // the end of a group: the palette, then the width, height and palette's size - 1, eight bytes a sprite, and their count
    val foot = d.size - 7 - 8 * ((u8(d.size - 2) shl 8) or u8(d.size - 1))
    return d.copyOf().also { for (i in foot - 3 * u8(foot + 4) until foot) it[i] = (u8(i) * (colour shr (8 * ((foot - 1 - i) % 3)) and 0xff) / 255).toByte() }
}

/** The sprite and the colour of 634's sprite component [d], or null: none (0), or white, which changes nothing. */
private fun tint(d: ByteArray): Pair<Int, Int>? {
    if (d[1].toInt() != 5) return null
    val b = java.nio.ByteBuffer.wrap(d, 19, 19)
    val sprite = b.int
    b.position(19 + 15)
    return (sprite to (b.int and 0xffffff)).takeIf { it.second != 0 && it.second != 0xffffff }
}

/**
 * What the world sends (EndScreen.kt's Varc) in place of what 634's scripts worked out from its varbits and its own fixed
 * percentages, so that the screen always adds up to the XP the world paid. All are varcs 530's scripts leave free.
 */
object EndVarc {
    const val MEDIUM = 1322; const val LARGE = 1323; const val BONUS_MOST = 1324; const val DIFFICULTY = 1325
    const val COMPLEXITY = 1326; const val GUIDE = 1327; const val DEATHS_KEPT = 1328
    const val XP = 1329; const val TOKENS_FROM = 1330; const val TOKENS = 1331; const val DEATHS = 1332; const val PRESTIGE = 1333
}

private const val INT = 0; private const val VARP = 1; private const val STRING = 3; private const val JUMP = 6; private const val IF_LESS = 9
private const val RETURN_OP = 21; private const val VARBIT = 25; private const val IF_AT_LEAST = 32; private const val LOCAL = 33
private const val STRING_LOCAL = 35; private const val GOSUB = 40; private const val VARC = 42; private const val SET_VARCSTR = 48
private const val IS_MEMBER = 3312; private const val ADD = 4000; private const val DIVIDE = 4003; private const val TO_STRING = 4106

/** A clientscript of 530's written from its [ops], with no switches; [strings] are its string arguments. */
fun cs2(ops: List<Pair<Int, Any>>, strings: Int = 0): ByteArray {
    val bytes = ByteArrayOutputStream(); val out = DataOutputStream(bytes)
    out.write(0) // no name
    for ((op, v) in ops) {
        out.writeShort(op)
        if (op < 100 && op != RETURN_OP) out.writeInt(v as Int) else out.write(v as Int)
    }
    out.writeInt(ops.size)
    out.writeShort(0); out.writeShort(strings); out.writeShort(0); out.writeShort(strings) // locals, then arguments: ints, strings
    out.writeShort(0) // no switch block
    return bytes.toByteArray().also { Cs2(it) }
}

/** A value naming one of 634's screen's components, as ours. */
private fun endUid(v: Int) = if (v ushr 16 == END_SCREEN_634) (DG_END_SCREEN shl 16) or (v and 0xffff) else v

/** 634's end screen script [id] ([d]) for ours: its components, the scripts it calls, and [EndVarc] for its varbits and percentages. */
fun endScript(id: Int, d: ByteArray): ByteArray {
    val cs = Cs2(d)
    fun put(at: Int, op: Int, v: Any) { cs.ops[at] = op; cs.operands[at] = v }
    fun find(vararg want: Pair<Int, Any?>): List<Int> =
        (0..cs.ops.size - want.size).filter { i -> want.indices.all { cs.ops[i + it] == want[it].first && (want[it].second == null || cs.operands[i + it] == want[it].second) } }
    /** Puts varc [v] in place of the sum from [from] up to the store of local [local] after it. */
    fun sum(from: Int, v: Int, local: Int) {
        val to = (from until cs.ops.size).first { cs.ops[it] == 34 && cs.operands[it] == local }
        check(to - from in 2..30) { "end screen script $id: the sum at $from ends at $to" }
        put(from, VARC, v); put(from + 1, JUMP, to - from - 2)
    }
    if (id == 3274 || id == 3275) return cs2(listOf(VARC to (if (id == 3274) EndVarc.COMPLEXITY else EndVarc.GUIDE), RETURN_OP to 0))
    if (id == END_TIMER || id == END_SKIP) {
        find(INT to 10000, VARBIT to 7554).also { check(it.size == 1) }.forEach { sum(it, EndVarc.DEATHS_KEPT, 41) }
        // the last two sums, from the average XP (varc 1239) to the total: the XP's, then the tokens'
        val totals = find(VARC to 1239, 34 to 0, INT to 10000)
        check(totals.size == 2) { "end screen script $id: ${totals.size} totals" }
        sum(totals[0] + 2, EndVarc.XP, 1)
        put(totals[1], VARC, EndVarc.TOKENS_FROM); sum(totals[1] + 2, EndVarc.TOKENS, 1)
        // a loss is rounded as a gain is: it added a half to both, and -12% read -11%
        val shown = find(INT to 50, ADD to null, INT to 100, DIVIDE to null, TO_STRING to null, STRING to "%", 37 to 2)
        check(shown.isNotEmpty()) { "end screen script $id: no percentages" }
        shown.filter { cs.operands[it + 7] in END_LOSSES }.also { check(it.isNotEmpty()) { "end screen script $id: no losses" } }.forEach { put(it, INT, -50) }
    }
    if (id == 3273) find(LOCAL to 1, LOCAL to 2, LOCAL to 0).also { check(it.size == 1) }.forEach { put(it + 2, VARC, EndVarc.DIFFICULTY) }
    for (i in cs.ops.indices) {
        val v = cs.operands[i]
        when (cs.ops[i]) {
            INT -> when (v) {
                792 -> put(i, VARC, EndVarc.MEDIUM); 1583 -> put(i, VARC, EndVarc.LARGE); 1267 -> put(i, VARC, EndVarc.BONUS_MOST)
                else -> put(i, INT, endUid(v as Int))
            }
            VARBIT -> put(i, VARC, when (v) { 7554 -> EndVarc.DEATHS; 7550, 7551 -> EndVarc.PRESTIGE; else -> error("end screen script $id: varbit $v") })
            VARP -> { check(v == 1780) { "end screen script $id: varp $v" }; put(i, INT, 0) } // the tokens held: "n/a" at the most
            IS_MEMBER -> put(i, INT, 1) // a member's prestige goes to 60, others' to 35
            GOSUB -> END_SCRIPTS_MOVED[v]?.let { put(i, GOSUB, it) }
        }
    }
    cs.switches.forEach { t -> val was = t.toMap(); t.clear(); was.forEach { (k, jump) -> t[endUid(k)] = jump } }
    if (id == END_TIMER) { // and the numbered boxes come once the arrow goes; 634's timer left them to the world
        check(cs.ops.last() == RETURN_OP)
        cs.ops.add(cs.ops.size - 1, GOSUB); cs.operands.add(cs.operands.size - 1, END_BOXES)
    }
    return cs.encode()
}

/** Ports the end screen from [dir]: every component with its handlers, the scripts, the titles' names, colours and rules, the sprites and sounds. */
fun portDgEndScreen(dir: Path, write: (Int, Int, Int, ByteArray) -> Unit, ours: (Int, Int, Int) -> ByteArray?) {
    fun ids(sub: String): List<Int> = dir.resolve(sub).toFile().list()!!.filter { it.endsWith(".dat") }.map { it.removeSuffix(".dat").toInt() }.sorted()
    fun read(sub: String, id: Int) = Files.readAllBytes(dir.resolve("$sub/$id.dat"))
    /** Writes [bytes] at an id 530 leaves free (or that an earlier run wrote alike). */
    fun fresh(archive: Int, id: Int, bytes: ByteArray) {
        val have = ours(archive, id, 0)
        check(have == null || have.contentEquals(bytes)) { "end screen: $archive:$id is taken" }
        write(archive, id, 0, bytes)
    }
    for (s in ids("sprite")) fresh(8, END_SPRITES_MOVED[s] ?: s, read("sprite", s))
    for ((t, id) in END_TINTS) fresh(8, id, tinted(checkNotNull(ours(8, t.first, 0)), t.second))
    for (s in ids("synth")) fresh(SYNTHS, s, read("synth", s))
    for (e in ids("enum")) write(ENUM_ARCHIVE, e ushr 8, e and 0xff, read("enum", e))
    for (s in ids("script")) fresh(SCRIPTS, END_SCRIPTS_MOVED[s] ?: s, endScript(s, read("script", s)))
    val length = listOf(GOSUB to END_DEATHS_TIME, INT to END_LENGTH, ADD to 0)
    fresh(SCRIPTS, END_CLICK, cs2(listOf(VARC to 1186) + length + listOf(IF_LESS to 1, JUMP to 1, GOSUB to END_SKIP, RETURN_OP to 0)))
    fresh(SCRIPTS, END_NAMES, cs2((0 until 5).flatMap { listOf(STRING_LOCAL to it, SET_VARCSTR to 310 + it) } + (RETURN_OP to 0), strings = 5))
    fresh(SCRIPTS, END_BOXES, cs2(listOf(VARC to 1186, GOSUB to END_DEATHS_TIME, INT to END_ARROW_GOES, ADD to 0, IF_AT_LEAST to 1, JUMP to 1,
        GOSUB to END_SCRIPTS_MOVED.getValue(949), RETURN_OP to 0)))
    val files = ids("iface")
    check(files == files.indices.toList()) { "634 interface $END_SCREEN_634: components not 0 until ${files.size}" }
    for (f in files) {
        val d = read("iface", f)
        val tinted = tint(d)?.let { mapOf(it.first to END_TINTS.getValue(it)) }.orEmpty()
        write(INTERFACES, DG_END_SCREEN, f, if601To530(d, keepHooks = true, moved = DG_MOVED + END_SPRITES_MOVED + tinted) { h, args ->
            when {
                args.isEmpty() -> if (f == 1 && h == 11) listOf(END_CLICK) else args // the window's own click: anywhere on it
                args[0] == END_SKIP -> listOf(END_CLICK)
                else -> listOf(END_SCRIPTS_MOVED[args[0]] ?: args[0]) + args.drop(1).map { if (it is Int) END_SPRITES_MOVED[it] ?: endUid(it) else it }
            }
        })
    }
    println("634 interface $END_SCREEN_634 -> $DG_END_SCREEN: ${files.size} components with their handlers, ${ids("script").size + 3} clientscripts")
}

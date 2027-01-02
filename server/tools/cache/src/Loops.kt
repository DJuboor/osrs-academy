package academy.cache

import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import java.io.ByteArrayOutputStream
import java.nio.file.Path
import kotlin.math.floor

/**
 * Loops that go round without a seam (Toddwick 2027-01-02: windmills jolted back to their start).
 *
 * The client blends each frame of an animation into the next, and a loop's last into its first. 2009's loops were drawn
 * for a client that didn't: a windmill's sails turn a quarter and start again, which looks the same on a sail of four
 * arms only while nothing is drawn between the two. Blended, the sails swung the quarter back in one step.
 *
 * What Jagex did when its own client came to blend them (RuneScape 667 of 2011, archive.openrs2.org 278: seqs 472, 1729,
 * 3231, 3230, 5857, 6495, 1731, and 4896 in 841's) is done here to every such loop of the cache ([Spin]): played on until
 * the part has gone the whole way round, at an even speed, and marked to be blended always (opcode 15). Their speed stays
 * 2009's, where Jagex changed it too. Where something starts anew instead of going round (a drip, a bubble, a door that
 * falls back), the step to the start is not blended ([Cut]), by the two flags a frame's transform has for it, as in
 * Jagex's own 11742, 13117 and 13407.
 *
 * A seq keeps its id, so whatever plays it does still; its frames are its own, in a new frameset ([FIRST_FRAMESET] on, in
 * this list's order), for others may share the old ones. Found by measuring each looping seq of the cache's locs, npcs'
 * stances and projectiles, and those the server plays on a loc, on its models: the package rooscape-seamlessloops has the measuring and what was left alone.
 * A longer loop also plays longer where it is played once, as a graphic or an action: none of the longer ones here is.
 */
sealed class Loop { abstract val seq: Int }

/** A part that goes round: transform [transform]'s angle on [axis] (0 x, 1 y, 2 z) makes [turns] whole turns over the new loop, backwards when negative. */
class Turn(val transform: Int, val axis: Char, val turns: Int)

/**
 * [seq]'s loop played [copies] times over as one, [turns] spread evenly over it. [lead]: the loop lacks its first frame
 * (5857, whose sails skip an eighth of each quarter), so each copy gets one more, as long as the first.
 */
class Spin(override val seq: Int, val copies: Int, vararg val turns: Turn, val lead: Boolean = false) : Loop()

/** [Spin] for what goes round by stops and starts: each copy keeps its own steps, and begins where the one before it ended. */
class Roll(override val seq: Int, val copies: Int, vararg val turns: Turn) : Loop()

/** [seq]'s step from its last frame to its first isn't blended: for [transforms], or the whole pose when none is named. */
class Cut(override val seq: Int, vararg val transforms: Int) : Loop()

/**
 * [seq] begins again where each part has gone on to the next one's place, a conveyor belt's slats: the last frame goes on
 * as it came until its last tick, and that isn't blended.
 */
class Onward(override val seq: Int) : Loop()

/** [seq] without its last frame, which is its first once more: the loop stood still there. */
class Closed(override val seq: Int) : Loop()

/** [seq] played to its end and back again: it rises all through and has no way down of its own. */
class Back(override val seq: Int) : Loop()

private const val FIRST_FRAMESET = 5100
private infix fun Pair<Int, Char>.by(turns: Int) = Turn(first, second, turns)

val LOOPS: List<Loop> = listOf(
    // a part of a turn, over and over
    Spin(472, 4, 1 to 'x' by 1), // windmill sails (1779, 5626, 22425)
    Spin(5857, 4, 1 to 'x' by 1, lead = true), // windmill sails (22418)
    Spin(6495, 6, 1 to 'x' by 1), // windmill sails of six (24065, 36872, 36873)
    Spin(1729, 4, 1 to 'z' by -1), // water wheels
    Spin(456, 4, 2 to 'y' by -1), // whirlpool
    Spin(907, 4, 1 to 'y' by 1), // spinning pole
    Spin(3231, 4, 1 to 'y' by 1),
    Spin(2657, 2, 1 to 'y' by 1, 4 to 'y' by -1), // orbs
    Spin(3230, 2, 23 to 'y' by 1), // rat wheel, treadmill
    Spin(3584, 4, 17 to 'y' by 1), // elemental balance
    Spin(3718, 2, 6 to 'y' by 1), // toy mouse's key
    Spin(4896, 3, 1 to 'x' by -2, 3 to 'x' by 4, 5 to 'x' by 8), // the elemental workshop's cogs, either way
    Spin(4906, 3, 1 to 'x' by 2, 3 to 'x' by -4, 5 to 'x' by -8),
    Spin(2436, 4, 1 to 'x' by 1, 3 to 'x' by 1, 5 to 'x' by -1, 7 to 'z' by 1, 13 to 'z' by -1), // the Blast Furnace's gears and its belt
    Onward(2435),
    Spin(5737, 2, 1 to 'z' by 2, 5 to 'z' by 1), // steam generator
    Spin(5738, 2, 1 to 'x' by 1, 18 to 'x' by 1, 22 to 'x' by 2, 26 to 'x' by 1), // spinning light
    Spin(6038, 2, 31 to 'y' by -3), // chimney, cogs
    Spin(7286, 2, 28 to 'y' by 1, 46 to 'y' by 1), // torch
    Spin(8969, 4, 1 to 'x' by 1, 3 to 'y' by 1), // a signpost's wind cups and pinwheels
    Spin(10000, 2, 219 to 'y' by 1), // Pentyn
    Spin(1958, 4, 15 to 'z' by 1), // the projectiles of ice rush and burst
    Spin(1960, 4, 15 to 'z' by 1, 17 to 'z' by -1),
    Roll(3070, 4, 1 to 'x' by 1), // a stone block that tips over and over (10875)
    // the whole way round, its last step longer or shorter than the others
    Spin(224, 1, 5 to 'x' by 1, 10 to 'x' by -1, 10 to 'z' by 1, 15 to 'y' by 1, 15 to 'z' by 1, 20 to 'x' by 1, 20 to 'y' by -1),
    Spin(332, 1, 13 to 'y' by -1, 21 to 'y' by 1), // spirit tree
    Spin(505, 1, 1 to 'y' by 1),
    Spin(1347, 1, 1 to 'y' by 1, 3 to 'y' by -1, 5 to 'x' by 1), // lighting mechanisms
    Spin(1348, 1, 1 to 'z' by -1, 3 to 'y' by 1),
    Spin(1349, 1, 1 to 'z' by 1),
    Spin(1731, 1, 1 to 'y' by 1), // millstones
    Spin(1908, 1, 1 to 'z' by -1, 4 to 'z' by 1), // portal
    Spin(2882, 1, 1 to 'y' by -1), // sand storm
    Spin(3578, 1, 1 to 'y' by 1, 3 to 'y' by -4), // small orrery
    Spin(4005, 1, 10 to 'y' by 1), // pinball posts
    Spin(4006, 1, 10 to 'y' by 1),
    Spin(4022, 1, 4 to 'z' by 1, 6 to 'z' by 1), // lift engine
    Spin(5825, 1, 2 to 'y' by 1), // spinning pipe
    Spin(6493, 1, 1 to 'x' by -1, 3 to 'y' by -1), // mill
    Spin(6494, 1, 1 to 'y' by -1),
    Spin(6737, 1, 7 to 'y' by 1), // whirlpool
    Spin(6878, 1, 19 to 'y' by 1), // portals
    Spin(6879, 1, 19 to 'y' by 1),
    Spin(6880, 1, 19 to 'y' by 1),
    Spin(7543, 1, 36 to 'y' by 1), // snow
    Spin(10176, 1, 245 to 'y' by 1, 249 to 'y' by -1), // portal
    Spin(11156, 1, 5 to 'z' by 1), // portal nexus
    Spin(13069, 1, 1 to 'y' by 1), // crystals
    Closed(3173), // portal machine
    Back(3580), Back(3581), // elemental sphere, crystal of power
    // things that start anew: scenery
    Cut(480), Cut(493), Cut(1845), Cut(1909), Cut(1937, 19), Cut(2174), Cut(2709), Cut(3100), Cut(3247),
    Cut(3472), Cut(3700), Cut(3835), Cut(4013), Cut(4014), Cut(4015), Cut(4240), Cut(4241, 10, 11, 12), Cut(4246),
    Cut(4557), Cut(5564), Cut(5829), Cut(5909, 30), Cut(9011), Cut(9651), Cut(9652, 79), Cut(9970, 1, 2, 5, 6, 9, 10), Cut(11332, 1),
    Cut(11961), Cut(11963, 1), Cut(12001, 79), Cut(12002), Cut(13231, 79),
    // projectiles
    Cut(643), Cut(1160), Cut(1966), Cut(1973), Cut(2083),
    // and npcs
    Cut(1292), Cut(1308), Cut(1646), Cut(1753), Cut(2351), Cut(2353), Cut(2356), Cut(2362), Cut(2724), Cut(2726),
    Cut(2727), Cut(2893), Cut(3563), Cut(3728), Cut(3729), Cut(3853), Cut(4706, 40, 44), Cut(4707, 40, 44), Cut(5563),
    Cut(9028),
)

fun editLoops(root: Path, dryRun: Boolean) {
    check(LOOPS.map { it.seq }.toSet().size == LOOPS.size) { "a seq is listed twice" }
    openCache(root).use { cache ->
        var changed = 0
        LOOPS.forEachIndexed { i, loop ->
            val group = FIRST_FRAMESET + i
            val old = LoopSeq.decode(cache.read(SEQS, loop.seq ushr 7, loop.seq and 0x7f).bytes())
            if (old.frames.all { it ushr 16 == group }) return@forEachIndexed
            check(!cache.exists(FRAMES, group)) { "frame group $group is already another" }
            val (seq, frames) = seamless(cache, loop, old)
            val files = frames.map { it.encode() }
            check(files.zip(frames).all { (b, f) -> LoopFrame.decode(b, f.types).encode().contentEquals(b) }) { "seq ${loop.seq}: encoding" }
            // the frames that come out the same are one file
            val ids = files.map { it.toList() }.distinct()
            val made = seq.copy(frames = files.map { (group shl 16) or ids.indexOf(it.toList()) }).encode()
            println("seq ${loop.seq}: ${loop.javaClass.simpleName.lowercase()}, ${old.frames.size} frames -> ${files.size}, in frame group $group")
            changed++
            if (dryRun) return@forEachIndexed
            ids.forEachIndexed { file, b -> cache.write(FRAMES, group, file, Unpooled.wrappedBuffer(b.toByteArray())) }
            cache.write(SEQS, loop.seq ushr 7, loop.seq and 0x7f, Unpooled.wrappedBuffer(made))
        }
        println(if (changed == 0) "loops: unchanged" else "loops: $changed of ${LOOPS.size} seqs")
    }
}

/** [loop]'s new seq (its frame ids still to be given) and frames. */
private fun seamless(cache: Cache, loop: Loop, old: LoopSeq): Pair<LoopSeq, List<LoopFrame>> {
    val frames = old.frames.map { id ->
        val b = cache.read(FRAMES, id ushr 16, id and 0xffff).bytes()
        LoopFrame.decode(b, Anim.types(cache.read(BASES, u16(b, 0), 0).bytes()))
    }
    // what loops: an npc's stance from its first frame, a loc or spot from its replay offset
    val start = if (old.replay in 1 until frames.size) frames.size - old.replay else 0
    val last = frames.size - 1
    val body = (start..last).toList()
    // the new frames: each the old one it is (-1, a lead's: the first's with no sound), and how long it lasts
    val order: List<Int> = (0 until start) + when (loop) {
        is Spin -> List(loop.copies) { (if (loop.lead) listOf(-1) else emptyList()) + body }.flatten()
        is Roll -> List(loop.copies) { body }.flatten()
        is Onward -> body + last
        is Cut -> body
        is Closed -> body - last
        is Back -> body + body.drop(1).dropLast(1).reversed()
    }
    val delays = order.map { old.delays[if (it < 0) start else it] }.toMutableList()
    val made = order.map { frames[if (it < 0) start else it].copy() }
    when (loop) {
        is Spin -> {
            val total = delays.drop(start).sum()
            for (turn in loop.turns) {
                val axis = turn.axis - 'x'
                check(made[start].types[turn.transform] == 2) { "seq ${loop.seq}: transform ${turn.transform} isn't a turn" }
                // a lead comes before the loop's own first frame, whose angle is one step on already
                val from = if (loop.lead) 0 else made[start].angle(turn.transform, axis)
                var at = 0
                for (i in start until made.size) {
                    made[i].turnTo(turn.transform, axis, Math.floorMod(from + floor(2048.0 * turn.turns * at / total + 0.5).toInt(), 2048))
                    at += delays[i]
                }
            }
        }
        is Onward -> {
            val end = made.size - 1
            val ticks = delays[end - 1]
            delays[end - 1] = ticks - 1
            delays[end] = 1
            for (t in frames[last].set()) {
                for (axis in 0..2) when (made[end].types[t]) {
                    1 -> made[end].run { moveTo(t, axis, move(t, axis) + (move(t, axis) - frames[last - 1].move(t, axis)) * (ticks - 1) / ticks) }
                    2 -> made[end].run {
                        val step = Math.floorMod(angle(t, axis) - frames[last - 1].angle(t, axis) + 1024, 2048) - 1024
                        if (step != 0) turnTo(t, axis, Math.floorMod(angle(t, axis) + step * (ticks - 1) / ticks, 2048))
                    }
                    else -> error("seq ${loop.seq}: transform $t is neither a move nor a turn")
                }
                made[end].flag(t, 2)
                made[start].flag(t, 1)
            }
        }
        is Roll -> for (turn in loop.turns) for (i in start until made.size) {
            val axis = turn.axis - 'x'
            made[i].turnTo(turn.transform, axis, Math.floorMod(made[i].angle(turn.transform, axis) + 2048 * turn.turns * ((i - start) / body.size) / loop.copies, 2048))
        }
        is Cut -> {
            val named = loop.transforms.toList().ifEmpty { frames[last].set() + frames[start].set() }
            check(named.any { it in frames[last].set() || it in frames[start].set() }) { "seq ${loop.seq}: neither end has ${loop.transforms.toList()}" }
            for (t in named) { made[last].flag(t, 2); made[start].flag(t, 1) }
        }
        is Closed, is Back -> {}
    }
    val seq = old.copy(delays = delays, tween = old.tween || loop is Spin || loop is Roll || loop is Onward,
        replay = if (old.replay == -1) -1 else made.size - start,
        heads = old.heads?.let { h -> order.map { h[if (it < 0) start else it] } },
        // a sound is the old frame's that began it, not the one played on the way back
        sounds = old.sounds?.let { s -> order.mapIndexed { i, f -> if (f < 0 || loop is Back && i >= frames.size) byteArrayOf(0) else s.getOrNull(f) ?: byteArrayOf(0) } })
    return seq to made
}

/** 530's frame (the client's AnimFrame): per transform its flags byte (x, y, z given, then the two blending flags) and raw values. */
class LoopFrame(private val base: Int, val types: IntArray, private val flags: MutableList<Int>, private val values: MutableList<IntArray>) {
    fun copy() = LoopFrame(base, types, flags.toMutableList(), values.map { it.clone() }.toMutableList())
    fun set(): Set<Int> = flags.indices.filter { flags[it] != 0 }.toSet()

    /** A turn's angle in 2048ths: its raw value holds the eighths of a 256th in the bits above the low byte. */
    fun angle(t: Int, axis: Int): Int = if (t >= flags.size || flags[t] shr axis and 1 == 0) 0 else values[t][axis].let { ((it and 0xff) shl 3) or (it shr 8 and 7) }

    fun turnTo(t: Int, axis: Int, angle: Int) {
        while (flags.size <= t) { flags += 0; values += IntArray(3) }
        flags[t] = flags[t] or (1 shl axis)
        values[t][axis] = (angle ushr 3) or ((angle and 7) shl 8)
    }

    fun move(t: Int, axis: Int): Int = if (t >= flags.size || flags[t] shr axis and 1 == 0) 0 else values[t][axis]

    fun moveTo(t: Int, axis: Int, to: Int) {
        if (to != 0) flags[t] = flags[t] or (1 shl axis)
        values[t][axis] = to
    }

    fun flag(t: Int, flag: Int) { if (t < flags.size && flags[t] != 0) flags[t] = flags[t] or (flag shl 3) }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(base ushr 8); out.write(base); out.write(flags.size)
        flags.forEach(out::write)
        for (t in flags.indices) for (axis in 0..2) if (flags[t] shr axis and 1 != 0) {
            val v = values[t][axis]
            if (v in -64..63) out.write(v + 64) else { out.write((v + 49152) ushr 8); out.write(v + 49152) }
        }
        return out.toByteArray()
    }

    companion object {
        fun decode(b: ByteArray, types: IntArray): LoopFrame {
            val n = b[2].toInt() and 0xff
            var at = 3 + n
            val flags = MutableList(n) { b[3 + it].toInt() and 0xff }
            val values = MutableList(n) { t -> IntArray(3) { axis ->
                if (flags[t] shr axis and 1 == 0) 0
                else if (b[at] >= 0) b[at++] - 64
                else (u16(b, at) - 49152).also { at += 2 }
            } }
            check(at == b.size) { "frame: ${b.size - at} bytes after its transforms" }
            return LoopFrame(u16(b, 0), types, flags, values)
        }
    }
}

/** 530's seq (the client's SeqType): what goes frame by frame taken apart, the [rest] as it is. */
data class LoopSeq(val delays: List<Int>, val frames: List<Int>, val replay: Int, val tween: Boolean, val heads: List<Int>?, val sounds: List<ByteArray>?, val rest: List<ByteArray>) {
    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v ushr 8); out.write(v) }
        out.write(1); w16(frames.size); delays.forEach(::w16); frames.forEach { w16(it and 0xffff) }; frames.forEach { w16(it ushr 16) }
        if (replay != -1) { out.write(2); w16(replay) }
        rest.forEach { out.write(it) }
        heads?.let { h -> out.write(12); out.write(h.size); h.forEach { w16(it and 0xffff) }; h.forEach { w16(it ushr 16) } }
        sounds?.let { s -> out.write(13); w16(s.size); s.forEach { out.write(it) } }
        if (tween) out.write(15)
        out.write(0)
        return out.toByteArray()
    }

    companion object {
        fun decode(b: ByteArray): LoopSeq {
            var at = 0
            fun u8() = b[at++].toInt() and 0xff
            fun w() = u16(b, at).also { at += 2 }
            fun ids(n: Int): List<Int> { val low = List(n) { w() }; return low.map { it or (w() shl 16) } }
            var delays = emptyList<Int>(); var frames = emptyList<Int>(); var replay = -1; var tween = false
            var heads: List<Int>? = null; var sounds: List<ByteArray>? = null
            val rest = ArrayList<ByteArray>()
            while (true) {
                val from = at
                when (val op = u8()) {
                    0 -> break
                    1 -> { val n = w(); delays = List(n) { w() }; frames = ids(n) }
                    2 -> replay = w()
                    12 -> heads = ids(u8())
                    13 -> sounds = List(w()) { val s = at; val n = u8(); if (n > 0) at += 3 + 2 * (n - 1); b.copyOfRange(s, at) }
                    15 -> tween = true
                    else -> {
                        at += when (op) { 3 -> (b[at].toInt() and 0xff) + 1; 4, 14, 16 -> 0; 5, 8, 9, 10, 11 -> 1; 6, 7 -> 2; else -> error("seq opcode $op") }
                        rest += b.copyOfRange(from, at)
                    }
                }
            }
            check(at == b.size) { "seq: ${b.size - at} bytes after its end" }
            return LoopSeq(delays, frames, replay, tween, heads, sounds, rest)
        }
    }
}

private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)

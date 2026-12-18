package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

/**
 * the spellbooks' rune counts know what stands in for Daemonheim's runes.
 *
 * Clientscript 19 is the count a spell's tooltip shows under each rune (script 21 asks it, rune by rune): endless for a
 * wielded staff of the element, else the pack's runes. It names only the surface's runes and staves, and Daemonheim's
 * book shows Daemonheim's runes (DgSpellbook634.kt), so a wielded Daemonheim staff counted nothing and its spells showed
 * "0/2" in red although the server casts them (content.skill.magic.SpellUtils.usingStaff). A block put before the
 * script's own answers, for each of Daemonheim's runes, the server's reckoning: a wielded staff of the element (plain,
 * empowered or bound, DgSpellbook.STAVES) is endless, else the pack's runes and their bound copies (Binds.boundRune). It
 * also gives the surface's water rune the tome of frost (RewardRunes.tome), worn in the shield slot. Other runes pass
 * the block untouched.
 */
object StaffRunes {
    const val SCRIPT = 19

    /** Daemonheim's runes (ours, 601's + 1400): Air to Soul. Each one's bound copy is 1689 below it. */
    val RUNES = 19180..19193
    const val BOUND_OFFSET = 1689

    /** The staves that are a Daemonheim rune: plain, empowered, and their bound copies. */
    val STAVES = mapOf(
        19180 to listOf(18409, 18411, 17569, 17570), // air
        19181 to listOf(18397, 18399, 17563, 17564), // water
        19182 to listOf(18401, 18403, 17565, 17566), // earth
        19183 to listOf(18405, 18407, 17567, 17568), // fire
    )

    const val WATER_RUNE = 555
    const val TOME_OF_FROST = 19746

    private const val PUSH = 0; private const val LOAD = 33; private const val JUMP = 6; private const val IF_EQ = 8
    private const val IF_GT = 10; private const val RETURN = 21; private const val INV_TOTAL = 3303; private const val ADD = 4000
    private const val WORN = 94; private const val PACK = 93; private const val ENDLESS = 99999999

    /** The block's instructions, opcode to operand, in order. */
    fun block(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        fun worn(obj: Int) { // a worn [obj]: endless
            out += PUSH to WORN; out += PUSH to obj; out += INV_TOTAL to 0; out += PUSH to 0; out += IF_GT to 1
            out += JUMP to 2; out += PUSH to ENDLESS; out += RETURN to 0
        }
        fun case(rune: Int, body: () -> Unit) { // rune == arg 0: [body], which returns
            val inner = ArrayList<Pair<Int, Int>>()
            val outer = ArrayList(out); out.clear(); body(); inner += out; out.clear(); out += outer
            out += LOAD to 0; out += PUSH to rune; out += IF_EQ to 1; out += JUMP to inner.size; out += inner
        }
        for (rune in RUNES) case(rune) {
            STAVES[rune]?.forEach { worn(it) }
            out += PUSH to PACK; out += PUSH to rune; out += INV_TOTAL to 0
            out += PUSH to PACK; out += PUSH to rune - BOUND_OFFSET; out += INV_TOTAL to 0
            out += ADD to 0; out += RETURN to 0
        }
        case(WATER_RUNE) { worn(TOME_OF_FROST) } // falls on to the script's own water rune count
        return out
    }

    /** Puts [block] at the head of [cs]; false if it is there already. Jumps and switches are relative, so nothing moves. */
    fun apply(cs: Cs2): Boolean {
        val b = block()
        if (cs.ops.size >= b.size && b.indices.all { cs.ops[it] == b[it].first && cs.operands[it] == b[it].second }) return false
        cs.ops.addAll(0, b.map { it.first })
        cs.operands.addAll(0, b.map { it.second })
        return true
    }
}

/** Applies [StaffRunes] to clientscript 19. */
fun editStaffRunes(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        val script = StaffRunes.SCRIPT
        val buf = cache.read(SCRIPTS, script, 0)
        val have = try { io.netty.buffer.ByteBufUtil.getBytes(buf) } finally { buf.release() }
        val cs = Cs2(have)
        check(cs.encode().contentEquals(have)) { "clientscript $script: re-encoding changed it" }
        println("clientscript $script: Daemonheim's runes and staves" + if (StaffRunes.apply(cs)) "" else " (unchanged)")
        val bytes = cs.encode()
        check(Cs2(bytes).encode().contentEquals(bytes)) { "clientscript $script: encoding" }
        if (!dryRun && !bytes.contentEquals(have)) cache.write(SCRIPTS, script, 0, Unpooled.wrappedBuffer(bytes))
    }
}

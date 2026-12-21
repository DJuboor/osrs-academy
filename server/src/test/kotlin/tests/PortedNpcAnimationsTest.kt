package tests

import TestUtils
import core.ServerConstants
import core.cache.Cache
import core.cache.def.impl.AnimationDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.RenderAnimationDefinition
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The npc configs name our seq ids, which the cache tool gives ported seqs: each animation a ported npc's config names
 * (attack, block, death) must be made for that npc's skeleton, the framebase its stand and walk play on (a base of the
 * same layout counts: 601 keeps copies). A change that moved the Warped seqs one id on had every Warped boss die with
 * its attack or block with another boss's swing, and nothing noticed.
 */
class PortedNpcAnimationsTest {
    companion object {
        /** 530's last npc (the cache tool's RS530_LAST.NPC): past it every npc is ported. */
        const val LAST_530_NPC = 8590
        private val KEYS = listOf("melee_animation", "range_animation", "magic_animation", "defence_animation", "death_animation")

        /** The priority 601 gives a death seq, over any swing's or block's. */
        const val DEATH_PRIORITY = 10

        /** Mismatches older than this test, each its own follow-up; one fixed comes off the list (the test says so). */
        val KNOWN = mapOf(
            "Skeleton looter" to "530's skeleton fighters' seqs on the looter's own skeleton (f7ab9a2d7)",
            "Animated book" to "its stand is 530's 3023, its swings 601's on another base (a702f43ca)",
            "Death spawn" to "its attack 12939 is on a base of its own (2a9dd51af)",
            "Iron dragon" to "601's dragon swings on its 634 skeleton (80f334c9c)",
        ) + listOf("Adept", "Brah", "Brave", "Cub", "Keen", "Little", "Naabe", "Naïve", "Ramokee", "Sachem", "Wise")
            .associate { "$it skinweaver" to "its attack 12537 is on a four-bone base of its own (deb23823d)" }

        /** [seq]'s skeleton: the layout of its first frame's base (named by the frame file's first two bytes). */
        fun base(seq: Int, memo: HashMap<Int, String?>): String? = memo.getOrPut(seq) {
            val first = AnimationDefinition.forId(seq)?.anIntArray2139?.firstOrNull() ?: return@getOrPut null
            val f = Cache.getIndexes()[0].getFileData(first ushr 16, first and 0xffff) ?: return@getOrPut null
            val b = Cache.getIndexes()[1].getFileData(((f[0].toInt() and 0xff) shl 8) or (f[1].toInt() and 0xff), 0) ?: return@getOrPut null
            // its layout: each transform's type and the bones it moves (not its shadow flags or parts, which copies vary)
            val m = b[0].toInt() and 0xff
            var at = 1 + 5 * m // past the types, shadow flags, parts (two bytes each) and the bone counts
            val bones = (0 until m).map { i -> val c = b[1 + 4 * m + i].toInt() and 0xff; b.copyOfRange(at, at + c).also { at += c }.joinToString(",") }
            b.copyOfRange(1, 1 + m).joinToString(",") + "|" + bones.joinToString(";")
        }
    }

    @Test fun every_ported_npc_s_config_animations_are_made_for_its_skeleton() {
        TestUtils.preTestSetup()
        val memo = HashMap<Int, String?>()
        val wrong = sortedMapOf<String, MutableSet<String>>()
        for (e in JSONParser().parse(File(ServerConstants.CONFIG_PATH, "npc_configs.json").reader()) as JSONArray) {
            e as JSONObject
            val id = e["id"].toString().toInt()
            if (id <= LAST_530_NPC) continue
            val bas = NPCDefinition.forId(id)?.renderAnimationId ?: continue
            if (bas < 0) continue
            val r = RenderAnimationDefinition.forId(bas) ?: continue
            val skeletons = listOf(r.standAnimationId, r.walkAnimationId).filter { it >= 0 }.mapNotNull { base(it, memo) }.toSet()
            if (skeletons.isEmpty()) continue
            for (k in KEYS) {
                val seq = e[k]?.toString()?.toIntOrNull()?.takeIf { it > 0 } ?: continue
                if (base(seq, memo) !in skeletons) wrong.getOrPut(e["name"].toString()) { sortedSetOf() } += "$k $seq"
            }
        }
        val unknown = wrong.filterKeys { it !in KNOWN }.map { (name, s) -> "$name: ${s.joinToString()}" }
        assertEquals(emptyList<String>(), unknown, "config animations not made for the npc's skeleton (a seq id moved? see server/tools/cache/ids)")
        assertEquals(emptyList<String>(), KNOWN.keys.filter { it !in wrong }, "fixed: take them off KNOWN")
    }

    /** A seq that plays over every other and holds its last frame is a fall: only a death may name it, and no npc strikes or blocks with its own death. */
    @Test fun no_living_ported_npc_plays_a_death() {
        TestUtils.preTestSetup()
        val wrong = sortedSetOf<String>()
        for (e in JSONParser().parse(File(ServerConstants.CONFIG_PATH, "npc_configs.json").reader()) as JSONArray) {
            e as JSONObject
            if (e["id"].toString().toInt() <= LAST_530_NPC) continue
            fun seq(k: String) = e[k]?.toString()?.toIntOrNull()?.takeIf { it > 0 }
            for (k in KEYS - "death_animation") {
                val seq = seq(k) ?: continue
                val def = AnimationDefinition.forId(seq) ?: continue
                if (seq == seq("death_animation") || (def.anInt2142 == DEATH_PRIORITY && def.anInt2163 == 1)) wrong += "${e["name"]}: $k $seq"
            }
        }
        assertEquals(emptyList<String>(), wrong.toList(), "a living npc falls as if dead")
    }
}

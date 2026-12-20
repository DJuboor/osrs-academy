package core.rl

import core.game.system.config.ServerConfigParser
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import platform.rl.Castle
import java.io.File
import java.util.zip.GZIPInputStream

/**
 * A graded fight played on the world (platform.rl.Playback): the kernel's record of practice seed 0 (rs_rl.tape,
 * tests/golden/tape_*.json.gz) drawn on env_reset's characters ends as the grade did: each actor's hitpoints the
 * record's last, General Graardor's deaths the trip's kills, Castle Wars' score the game's, its barricades standing where
 * the game's last frame has them and its tunnels' rocks as they lie.
 */
@Suppress("UNCHECKED_CAST")
class PlaybackTest {
    companion object {
        init {
            KernelGoldenTest
            core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance())
        }
        @AfterAll @JvmStatic fun restore() { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null; ReplayTest.restore() }

        private fun record(name: String): Map<String, Any?> =
            JSONValue.parse(GZIPInputStream(File(KernelGoldenTest.dir, name).inputStream()).reader().readText()) as Map<String, Any?>
    }

    private val k = KernelGoldenTest()

    /** [rec] played whole on [names]: the world's hitpoints and deaths an actor, and its score. */
    private fun play(rec: Map<String, Any?>, names: List<String>): Map<String, Any?> {
        var out = k.tool("env_playback", "record" to rec, "players" to names)
        while (out["done"] != true) out = k.tool("env_playback", "ticks" to 200)
        return out
    }

    private fun lastHp(rec: Map<String, Any?>) = ((rec["frames"] as List<Map<String, Any?>>).last()["a"] as List<List<Number>>).map { it[3].toInt() }

    @Test fun graardorsGradedTripEndsWithItsKillsAndHitpoints() {
        KernelEpisodeGoldenTest().setup()
        LockstepTest.lockstep {
            k.tool("env_reset", "players" to listOf("rlpb0"), "task" to "boss_seat_hour", "general" to "graardor", "seed" to 0L, "one_trip" to true, "familiar" to "none")
            val rec = record("tape_graardor.json.gz")
            val out = play(rec, listOf("rlpb0"))
            assertEquals(lastHp(rec), out["hp"], "each actor's hitpoints: the player's, the general's and his bodyguards'")
            assertEquals((rec["result"] as Map<String, Any?>)["kills"].let { (it as Number).toInt() }, (out["deaths"] as List<Int>)[1], "the general's deaths: the trip's kills")
            assertEquals(1, (out["deaths"] as List<Int>)[0], "the player's death that ended the trip")
            k.tool("env_playback", "end" to true)
        }
    }

    @Test fun aCallSentAgainPlaysNothingAndTheEndHoldsPastItsLastFrame() {
        KernelEpisodeGoldenTest().setup()
        LockstepTest.lockstep {
            k.tool("env_reset", "players" to listOf("rlpb1"), "task" to "boss_seat_hour", "general" to "graardor", "seed" to 0L, "one_trip" to true, "familiar" to "none")
            val rec = record("tape_graardor.json.gz")
            val frames = (rec["frames"] as List<*>).size
            val first = k.tool("env_playback", "record" to rec, "players" to listOf("rlpb1"))["at"] as Number
            assertEquals(first.toInt() + 5, k.tool("env_playback", "ticks" to 5, "from" to first)["at"], "a chunk plays its frames")
            assertEquals(first.toInt() + 5, k.tool("env_playback", "ticks" to 5, "from" to first)["at"], "the same chunk sent again plays none")
            val end = k.tool("env_playback", "ticks" to frames + 10)
            assertEquals(listOf(frames, true), listOf(end["at"], end["done"]), "the record played to its last frame")
            assertEquals(frames, k.tool("env_playback", "ticks" to 5, "players" to listOf("rlpb1"))["at"], "a call past the end plays nothing")
            k.tool("env_playback", "end" to true, "players" to listOf("rlpb1"))
            assertEquals(true, k.tool("env_playback", "end" to true, "players" to listOf("rlpb1"))["done"], "an end sent again ends nothing more")
        }
    }

    @Test fun runningScoresFollowTheRecordingAcrossUnchangedFrames() {
        KernelEpisodeGoldenTest().setup()
        LockstepTest.lockstep {
            val names = listOf("rlpf1", "rlpf2")
            k.tool("env_reset", "players" to names, "task" to "boss_seat_hour", "general" to "graardor", "seed" to 0L, "one_trip" to true, "familiar" to "none")
            val start = (record("tape_graardor.json.gz")["frames"] as List<Map<String, Any?>>).first()
            val frame = mapOf("a" to (start["a"] as List<*>).take(1))
            for ((task, keys) in listOf("fist-of-guthix" to names, "stealing-creation" to listOf("blue", "red"))) {
                val frames = listOf(
                    frame + ("n" to mapOf("0" to listOf(-1, 99))),
                    frame + mapOf("s" to mapOf("score" to listOf(17, 8)), "i" to mapOf("0" to listOf(listOf(3, 14295, 1)))),
                    frame,
                    frame + mapOf("s" to mapOf("score" to listOf(17, 19)), "i" to mapOf("0" to emptyList<Any>()))
                )
                k.tool("env_playback", "record" to mapOf("task" to task, "frames" to frames), "players" to names)
                try {
                    val pack = platform.agent.Agents.get(names[0])!!.player!!.inventory
                    assertEquals(null, platform.rl.Playback.score(names))
                    k.tool("env_playback", "ticks" to 2)
                    assertEquals(14295, pack[3]?.id)
                    assertEquals(keys.zip(listOf(17, 8)).toMap(), platform.rl.Playback.score(names))
                    k.tool("env_playback", "ticks" to 1)
                    assertEquals(null, pack[3])
                    assertEquals(keys.zip(listOf(17, 19)).toMap(), platform.rl.Playback.score(names))
                } finally {
                    k.tool("env_playback", "end" to true)
                }
            }
        }
    }

    @Test fun castleWarsGradedGameEndsWithItsScoreHitpointsAndBarricades() {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        Castle.ready()
        LockstepTest.lockstep {
            val names = (0 until 40).map { "rlpc$it" }
            k.tool("env_reset", "players" to names, "task" to "castlewars", "seed" to 0L, "cw_ticks" to 2000)
            val rec = record("tape_castlewars.json.gz")
            val out = play(rec, names)
            val row = rec["result"] as Map<String, Any?>
            assertEquals(mapOf("Saradomin" to (row["for"] as Number).toInt(), "Zamorak" to (row["against"] as Number).toInt()), out["score"], "the game's score, side a Saradomin's")
            assertEquals(lastHp(rec), out["hp"], "each seat's hitpoints")
            assertEquals(out["score"], platform.rl.Playback.score(names), "the score the replay keeps")
            val last = (rec["frames"] as List<Map<String, Any?>>).last { it["s"] != null }["s"] as Map<String, Any?>
            fun standing() = core.game.world.repository.Repository.npcs.filter { it is content.minigame.castlewars.CastleWarsBarricade && it.isActive }
                .map { listOf(it.id, it.location.x, it.location.y, it.location.z) }.sortedBy { it.toString() }
            val bars = (last["bars"] as List<List<Number>>).map { b -> b.map { it.toInt() } }
            val teams = content.minigame.castlewars.CastleWarsTeam.values()
            assert(bars.isNotEmpty()) { "the game's last frame has a barricade up" }
            assertEquals(bars.map { listOf(if (it[5] == 1) content.minigame.castlewars.CastleWars.burningBarricade else teams[it[1]].barricade, it[2], it[3], it[4]) }.sortedBy { it.toString() },
                standing(), "a barricade the game's own NPC on each tile the game has one, the ones knocked down gone")
            assertEquals((last["mouths"] as List<Number>).map { it.toInt() }, platform.rl.Playback.mouths(names), "the tunnels' rocks the replay keeps")
            k.tool("env_playback", "end" to true)
            assertEquals(emptyList<List<Int>>(), standing(), "the run's barricades gone with it")
        }
    }
}

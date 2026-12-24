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

    /** Follow a local tile all the way back through the copy to the public map, including a walk back. */
    @Test fun corpLairKeepsItsPlaneAndOffstageSeatsHaveNoMapPosition() {
        KernelEpisodeGoldenTest().setup()
        LockstepTest.lockstep {
            val names = (0..3).map { "rlcorp$it" }
            k.tool("env_reset", "players" to names, "task" to "boss_seat_hour", "general" to "corp", "room" to 4,
                "walk_back" to true, "one_trip" to true, "seed" to 0L, "familiar" to "none")
            val player = platform.agent.Agents.get(names.first())!!.player!!
            val spawn = listOf(0, 15, 0, 99, -1, 1)
            val frame = mapOf("a" to listOf(spawn))
            val frames = listOf(frame + ("n" to mapOf("0" to listOf(-1, 99))), frame,
                mapOf("a" to listOf(listOf(-4096, -4096, 0, 99, -1, 1))), frame)
            try {
                k.tool("env_playback", "record" to mapOf("task" to "corp", "frames" to frames), "players" to names)
                k.tool("env_playback", "ticks" to 1)
                val at = player.location
                val shift = platform.live.LeagueReplays.homeShift(at.x, at.y)
                assertEquals(listOf(2974, 4384, 2), listOf(at.x + shift.first, at.y + shift.second, at.z))
                k.tool("env_playback", "ticks" to 1)
                assertEquals(false, player in platform.rl.Playback.view(names)!!.visible)
                assertEquals(at, player.location)
                k.tool("env_playback", "ticks" to 1)
                assertEquals(true, player in platform.rl.Playback.view(names)!!.visible)
            } finally {
                k.tool("env_playback", "end" to true, "players" to names)
                k.tool("env_logout", "players" to names)
            }
        }
    }

    @Test fun infernoLocalTileIsInsideItsActualInstance() {
        KernelInfernoGoldenTest()
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        platform.rl.PlayArea.forced = emptyList()
        LockstepTest.lockstep {
            val names = listOf("rlinf0")
            k.tool("env_reset", "player" to names.first(), "task" to "inferno", "wave" to 1, "seed" to 0L)
            val player = platform.agent.Agents.get(names.first())!!.player!!
            val frame = mapOf("a" to listOf(listOf(31, 18, 0, 99, -1, 1)))
            val frames = listOf(frame + ("n" to mapOf("0" to listOf(-1, 99))), frame)
            try {
                play(mapOf("task" to "zuk", "frames" to frames), names)
                val at = player.location
                val shift = platform.live.LeagueReplays.homeShift(at.x, at.y)
                assertEquals(listOf(2271, 5330, 0), listOf(at.x + shift.first, at.y + shift.second, at.z))
            } finally {
                k.tool("env_playback", "end" to true, "players" to names)
                k.tool("env_logout", "players" to names)
            }
        }
    }

    /** Each of the Inferno's monsters keeps a name of its own while it stands, attacks as itself, and goes once its death has played. */
    @Test fun infernoMonstersKeepTheirPlacesAttackAndLeaveWhenDead() {
        KernelInfernoGoldenTest()
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        platform.rl.PlayArea.forced = emptyList()
        LockstepTest.lockstep {
            val names = listOf("rlinf1")
            k.tool("env_reset", "player" to names.first(), "task" to "inferno", "wave" to 1, "seed" to 0L)
            val seat = listOf(31, 18, 0, 99, -1, 1)
            fun tiles(jad: Int) = listOf(seat, listOf(30, 34, 0, jad, 0, 1), listOf(28, 40, 0, 90, 0, 1), listOf(34, 40, 0, 90, 0, 1), listOf(28, 51, 0, 1200, 0, 1))
            val first = mapOf("a" to listOf(seat), "n" to mapOf("0" to listOf(-1, 99)))
            val come = mapOf("a" to tiles(350), "n" to mapOf("1" to listOf(9013, 350, 1), "2" to listOf(9010, 90, 1), "3" to listOf(9010, 90, 1), "4" to listOf(9015, 1200, 1)))
            val frames = listOf(first, come) + List(6) { mapOf("a" to tiles(350)) } +
                (mapOf("a" to tiles(350), "e" to listOf(listOf("s", 1, 0, 2, -1, 0, -1), listOf("s", 4, 0, 2, -1, 0, -1)))) + List(40) { mapOf("a" to tiles(0)) }
            var stray: core.game.node.entity.npc.NPC? = null
            try {
                k.tool("env_playback", "record" to mapOf("task" to "zuk", "frames" to frames), "players" to names)
                // one of the world's own in the arena: its death is the world's to end, its place then the next one's
                stray = core.game.node.entity.npc.NPC(9010, k.p(names.first()).location.transform(2, 2, 0)).also { it.init() }
                k.tool("env_playback", "ticks" to 8)
                val view = platform.rl.Playback.view(names)!!
                fun npcs() = view.visible.keys.filterIsInstance<core.game.node.entity.npc.NPC>()
                assertEquals(listOf(9013, 9010, 9010, 9015), npcs().map { it.id })
                assertEquals(false, stray in npcs(), "a record's monsters are made for it")
                assertEquals(4, npcs().filter { it.isActive }.map { it.index }.toSet().size, "each its own place in the world")
                assertEquals(content.minigame.inferno.Inferno.seq(7592), view.casts[npcs().first()], "Jad's magic attack")
                val zuk = npcs().last()
                assertEquals(content.minigame.inferno.Inferno.seq(7566), view.casts[zuk], "Zuk's blast")
                assertEquals(null, view.aimed[zuk] ?: zuk.properties.combatPulse.getVictim(), "Zuk faces south whatever he strikes")
                k.tool("env_playback", "ticks" to 40)
                assertEquals(listOf(9010, 9010, 9015), npcs().map { it.id }, "the dead Jad gone")
            } finally {
                stray?.clear()
                k.tool("env_playback", "end" to true, "players" to names)
                k.tool("env_logout", "players" to names)
            }
        }
    }

    /** A Zuk record as the site gets it: Zuk rises, Jad's rock falls on the player 3 ticks after he slams and his fireball is
     *  three parts, a healer's lava flies and bursts where the record says, and a Jal-Xil's spines leave both shoulders. */
    @Test fun infernoReplayKeepsTheRockTheFireballAndTheLava(@org.junit.jupiter.api.io.TempDir tmp: File) {
        KernelInfernoGoldenTest()
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        platform.rl.PlayArea.forced = emptyList()
        val replays = platform.live.LeagueReplays
        val old = replays.root
        replays.root = tmp
        try {
            LockstepTest.lockstep {
                val names = listOf("rlinf2")
                k.tool("env_reset", "player" to names.first(), "task" to "inferno", "wave" to 1, "seed" to 0L)
                val seat = listOf(31, 40, 0, 99, -1, 1)
                val frame = mapOf("a" to listOf(seat, listOf(30, 30, 0, 350, 0, 1), listOf(28, 51, 0, 1200, 0, 1), listOf(22, 51, 0, 75, 0, 1), listOf(36, 38, 0, 125, 0, 1)))
                val frames = MutableList<Map<String, Any>>(20) { frame }
                frames[0] = mapOf("a" to listOf(seat), "n" to mapOf("0" to listOf(-1, 99)), "s" to mapOf("wave" to 69))
                frames[1] = frame + ("n" to mapOf("1" to listOf(9013, 350, 1), "2" to listOf(9015, 1200, 1), "3" to listOf(9017, 75, 1), "4" to listOf(9011, 125, 1)))
                fun s(by: Int, style: Int) = listOf("s", by, 0, style, -1, 0, -1)
                frames[3] = frame + ("e" to listOf(s(1, 1)))
                frames[7] = frame + ("e" to listOf(listOf("h", 0, 0, 1), s(3, 2), listOf("l", 3, 31, 44)))
                frames[11] = frame + ("e" to listOf(s(1, 2), s(4, 1)))
                val id = k.tool("league_bench", "start" to true, "tape" to true, "task" to "zuk", "players" to names, "bot" to "test")["id"]!!
                try {
                    play(mapOf("task" to "zuk", "frames" to frames), names)
                    k.tool("league_bench", "finish" to id, "expected_frames" to frames.size)
                    val stored = JSONValue.parse(GZIPInputStream(replays.file(id.toString())!!.inputStream()).reader().readText()) as Map<*, *>
                    val out = stored["frames"] as List<Map<String, Any?>>
                    fun npc(i: Int, npc: Long) = (out[i]["n"] as List<Map<*, *>>).single { it["id"] == npc }
                    fun gfx(i: Int) = (out[i]["e"] as List<Map<*, *>>).single()["gfx"]
                    fun shots(i: Int) = (out[i]["p"] as? List<Map<*, *>>).orEmpty()
                    assertEquals(content.minigame.inferno.Inferno.seq(7563).toLong(), npc(1, 9015)["anim"], "Zuk's rise")
                    assertEquals(content.minigame.inferno.Inferno.seq(2864).toLong(), npc(1, 9017)["anim"], "a healer's")
                    assertEquals(content.minigame.inferno.Inferno.seq(7593).toLong(), npc(3, 9013)["anim"], "Jad's slam")
                    assertEquals(listOf(null, null, 2520L, null), (4..7).map { gfx(it) }, "his rock, 3 ticks on")
                    assertEquals(listOf(2522L), shots(7).map { it["id"] })
                    val burst = (out[7]["g"] as List<Map<*, *>>).single()
                    assertEquals(listOf(2521L, 2271L, 5356L, 90L), listOf("id", "x", "y", "delay").map { burst[it] }, "the lava's burst")
                    assertEquals(2516L, npc(11, 9013)["gfx"], "Jad's fire as he spits it")
                    assertEquals(listOf(2517L, 2518L, 2519L), shots(11).map { it["id"] }.filter { it != 2502L })
                    assertEquals(setOf(listOf(0L, -1L), listOf(0L, 1L)), shots(11).filter { it["id"] == 2502L }.map { it["aside"] }.toSet(), "a spine a shoulder")
                    assertEquals(true, shots(11).all { (it["speed"] as Long) > (it["delay"] as Long) && it["delay"] == 90L + 4 * maxOf(0, (it["id"] as Long).toInt() - 2517).coerceAtMost(2) || it["id"] == 2502L }, "each leaves 3 ticks on and is seen to fly")
                } finally {
                    k.tool("env_playback", "end" to true, "players" to names)
                    k.tool("env_logout", "players" to names)
                }
            }
        } finally {
            replays.root = old
            replays.reload()
        }
    }

    @Test fun playbackExportHasEveryFrameOnceEvenWhenTheWorldRunsAhead(@org.junit.jupiter.api.io.TempDir tmp: File) {
        KernelEpisodeGoldenTest().setup()
        val replays = platform.live.LeagueReplays
        val old = replays.root
        replays.root = tmp
        try {
            LockstepTest.lockstep {
                val names = listOf("rlframe")
                k.tool("env_reset", "players" to names, "task" to "boss_seat_hour", "general" to "graardor", "one_trip" to true, "seed" to 0L, "familiar" to "none")
                val rec = record("tape_graardor.json.gz")
                val slice = (rec["frames"] as List<*>).take(10)
                val id = k.tool("league_bench", "start" to true, "tape" to true, "task" to "graardor", "players" to names, "bot" to "test")["id"]!!
                try {
                    k.tool("env_playback", "record" to (rec + ("frames" to slice)), "players" to names)
                    platform.rl.Lockstep.step(5)
                    k.tool("env_playback", "ticks" to 9, "players" to names)
                    platform.rl.Lockstep.step(7)
                    val staged = k.tool("league_bench", "finish" to id, "expected_frames" to 10, "stage" to true)
                    assertEquals(null, replays.file(id.toString()))
                    val bytes = java.util.Base64.getDecoder().decode(staged["gzip"] as String)
                    k.tool("league_bench", "accept" to id)
                    org.junit.jupiter.api.Assertions.assertArrayEquals(bytes, replays.file(id.toString())!!.readBytes())
                    val stored = JSONValue.parse(GZIPInputStream(replays.file(id.toString())!!.inputStream()).reader().readText()) as Map<*, *>
                    val frames = stored["frames"] as List<Map<String, Any?>>
                    assertEquals(10 + replays.FALL, frames.size)
                    assertEquals(frames.indices.toList(), frames.map { (it["t"] as Number).toInt() })
                    for ((index, frame) in frames.take(10).withIndex()) {
                        val player = (frame["e"] as List<Map<*, *>>).single()
                        val raw = ((slice[index] as Map<*, *>)["a"] as List<List<*>>).first()
                        assertEquals(raw.take(4), listOf("x", "y", "z", "hp").map { player[it] })
                    }
                } finally {
                    k.tool("env_playback", "end" to true, "players" to names)
                    k.tool("env_logout", "players" to names)
                }
            }
        } finally {
            replays.root = old
            replays.reload()
        }
    }

    @Test fun stealingCreationUsesTheRecordedRiftsAndSpawns(@org.junit.jupiter.api.io.TempDir tmp: File) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        val layout = content.minigame.stealingcreation.StealingCreationLayout
        val plan = layout.plan(12).flatMap { row -> row.map { it.first * 8 + it.second } }
        val replays = platform.live.LeagueReplays
        val old = replays.root
        replays.root = tmp
        try {
            LockstepTest.lockstep {
                val names = (0 until 40).map { "rlplan$it" }
                k.tool("env_reset", "players" to names, "task" to platform.rl.Sc.SPACE, "seed" to 11L, "sc_plan" to plan, "sc_ticks" to 2000)
                val spawns = List(40) { i -> if (i < 20) listOf(2, 1, 0, 99, -1, 1) else listOf(92, 94, 0, 99, -1, 1) }
                val frame = mapOf("a" to spawns)
                val state = mapOf("plan" to plan, "score" to listOf(0, 0))
                val first = frame + mapOf("n" to names.indices.associate { it.toString() to listOf(-1, 99) }, "s" to state)
                val rec = mapOf("task" to "stealing-creation", "relative" to true, "frames" to listOf(first, frame))
                val scene = replays.record(names, mapOf("task" to "stealing-creation", "bot" to "test", "tape" to true))
                try {
                    play(rec, names)
                    val chunks = scene.chunks!!.sortedWith(compareBy({ it[0] }, { it[1] }))
                    assertEquals(plan, chunks.map { (it[3] - 1920) + (it[4] - 5696) / 8 })
                    val firstSeat = platform.rl.Playback.view(names)!!.visible.getValue(k.p(names.first()))
                    assertEquals(listOf(2, 1), listOf(firstSeat.x - chunks.first()[0], firstSeat.y - chunks.first()[1]))
                } finally {
                    replays.discard(scene.id)
                    k.tool("env_playback", "end" to true, "players" to names)
                    k.tool("env_logout", "players" to names)
                }
            }
        } finally {
            replays.root = old
            replays.reload()
        }
    }

    @Test fun recordedArenaKeepsEveryTemplatePieceInOrder() {
        val layout = content.minigame.stealingcreation.StealingCreationLayout
        for (size in 8..12) {
            val map = layout.plan(size)
            val ids = map.flatMap { row -> row.map { it.first * 8 + it.second } }
            assertEquals(map.map { it.toList() }, layout.recorded(size, ids).map { it.toList() })
            for (bad in listOf(ids.drop(1), listOf(4) + ids.drop(1), ids.map { if (it == 4) 99 else it })) {
                org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException::class.java) { layout.recorded(size, bad) }
            }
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
    @Test fun jadUsesTheTwoRecordedTelegraphsInsteadOfMelee(@org.junit.jupiter.api.io.TempDir tmp: File) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        core.game.activity.ActivityManager.register(content.area.tzhaar.TzhaarFightCavesPlugin())
        platform.rl.PlayArea.forced = emptyList()
        val replays = platform.live.LeagueReplays
        val old = replays.root
        replays.root = tmp
        try {
            LockstepTest.lockstep {
                val names = listOf("rljadx")
                k.tool("env_reset", "players" to names, "task" to platform.rl.Caves.RUN_TASK, "seed" to 7L, "wave" to 1)
                // The two attack styles eight ticks apart from practice frames 4613 and 4621.
                val frame = mapOf("a" to listOf(listOf(20, 25, 0, 92, 1, 1), listOf(8, 12, 0, 250, 0, 1)))
                val frames = MutableList<Map<String, Any>>(13) { frame }
                frames[0] = frame + mapOf("n" to mapOf("0" to listOf(-1, 93), "1" to listOf(2745, 250, 1)), "s" to mapOf("wave" to 63))
                for ((i, style) in listOf(4 to 1, 12 to 2))
                    frames[i] = frame + ("e" to listOf(listOf("s", 1, 0, style, -1, 0, -1)))
                frames[2] = frame + ("b" to mapOf("0" to listOf(43, 99, 65)))
                // Jad also takes damage on the magic tick. A block must not replace the tell.
                frames[12] = frame + ("e" to listOf(listOf("s", 1, 0, 2, -1, 0, -1), listOf("h", 1, 1, 0)))
                val id = k.tool("league_bench", "start" to true, "tape" to true, "task" to "jad", "players" to names, "bot" to "test")["id"]!!
                try {
                    play(mapOf("task" to "jad", "frames" to frames), names)
                    k.tool("league_bench", "finish" to id, "expected_frames" to frames.size)
                    val stored = JSONValue.parse(GZIPInputStream(replays.file(id.toString())!!.inputStream()).reader().readText()) as Map<*, *>
                    val output = stored["frames"] as List<Map<String, Any?>>
                    assertEquals(63L, output[0]["w"])
                    fun kit(i: Int) = (output[i]["k"] as Map<String, Map<String, Any?>>).getValue(names.first())
                    assertEquals(listOf(92L, 93L), kit(0)["hp"])
                    assertEquals(93L, (output[0]["e"] as List<Map<*, *>>).single()["maxHp"])
                    assertEquals(null, kit(0)["spec"])
                    assertEquals(null, (kit(0)["prayer"] as Map<*, *>)["points"])
                    assertEquals(65L, kit(2)["spec"])
                    assertEquals(43L, (kit(2)["prayer"] as Map<*, *>)["points"])
                    assertEquals(451L, (output[7]["e"] as List<Map<*, *>>).single()["gfx"], "his rock, the tick before it lands")
                    for ((i, animation) in listOf(4 to 9276L, 12 to 9300L)) {
                        val jad = (output[i]["n"] as List<Map<*, *>>).single()
                        assertEquals(2745L, jad["id"])
                        assertEquals(animation, jad["anim"], "frame $i")
                    }
                } finally {
                    k.tool("env_playback", "end" to true, "players" to names)
                    k.tool("env_logout", "players" to names)
                }
            }
        } finally {
            replays.root = old
            replays.reload()
        }
    }
}

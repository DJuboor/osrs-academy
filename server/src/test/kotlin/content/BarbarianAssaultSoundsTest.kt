package content

import MockSession
import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Music
import org.rs09.consts.Sounds
import platform.bots.minigames.barbassault.BarbAssaultBots

/** What Barbarian Assault sounds like: each creature's own sounds, the arena's machines, eggs and horns, and its music. */
class BarbarianAssaultSoundsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker())) ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear()
        BALobby.inRooms.clear()
        BarbAssaultBots.clear()
    }

    /**
     * The sound effects sent to [p] since the last call, by id. AudioPacket writes them raw: its own (opcode 172, the id),
     * or one at a place (its chunk, then opcode 97, the tile in it and the id).
     */
    private fun sounds(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        fun id(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)
        val out = session.receivedPackets.map { it.payload }.mapNotNull { b ->
            when {
                b.size == 6 && (b[0].toInt() and 0xff) == 172 -> id(b, 1)
                b.size in 8..12 && b[b.size - 6].toInt() == 97 -> id(b, b.size - 4)
                else -> null
            }
        }
        session.receivedPackets.clear()
        return out
    }

    /** [p] alone in [wave] in [role], stood still where the arena's sounds reach, no bot or Penance about. */
    private fun alone(p: Player, role: Role, wave: Int = 1): BASession {
        BarbAssault.setTutorial(p, 2)
        setAttribute(p, "tutorial:complete", true)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.inventory.clear()
        val s = BASession(wave)
        s.start(linkedMapOf(p to role))
        if (wave < 10) for (k in Kind.values()) s.spawned[k] = 99 // nobody comes out by themselves
        if (wave < 10) s.stunnedUntil[s.spawn(Kind.RUNNER)] = Int.MAX_VALUE // one left at its cave, so the wave goes on
        TestUtils.advanceTicks(2, false) // down the ladder
        assertEquals(s.region.id, p.location.regionId)
        sounds(p)
        return s
    }

    /** Puts [e] at [to] as the world does, so that those about it hear it. */
    private fun put(e: Entity, to: Location) { e.properties.teleportLocation = to; TestUtils.advanceTicks(1, false) }

    @Test
    fun every_penance_that_the_game_has_sounds_for_makes_them() {
        fun audio(id: Int) = (0..2).map { NPC(id).getAudio(it)?.id ?: 0 }
        for (id in BarbAssault.FIGHTERS) assertEquals(listOf(Sounds.PENANCE_FIGHTER_ATTACK_670, Sounds.PENANCE_FIGHTER_HIT_672, Sounds.PENANCE_FIGHTER_DEATH_671), audio(id), "fighter $id")
        for (id in BarbAssault.RANGERS) assertEquals(listOf(Sounds.PENANCE_RANGER_ATTACK_680, Sounds.PENANCE_RANGER_HIT_682, Sounds.PENANCE_RANGER_DEATH_681), audio(id), "ranger $id")
        for (id in BarbAssault.HEALERS) assertEquals(listOf(Sounds.PENANCE_HEALER_POISON_674, 0, 0), audio(id), "healer $id")
        assertEquals(listOf(Sounds.PENANCE_QUEEN_ATTACK_675, Sounds.PENANCE_QUEEN_HIT_677, Sounds.PENANCE_QUEEN_DEATH_676), audio(BarbAssault.QUEEN))
        assertEquals(listOf(Sounds.PENANCE_SPAWN_ATTACK_3311, Sounds.PENANCE_SPAWN_HIT_685, Sounds.PENANCE_SPAWN_DEATH_683), audio(BarbAssault.QUEEN_SPAWN))
    }

    @Test
    fun a_fighter_is_heard_attacking_and_dying() {
        TestUtils.getMockPlayer("basnd-fight").use { p ->
            val s = alone(p, Role.ATTACKER)
            val f = s.spawn(Kind.FIGHTER)
            put(f, p.location.transform(1, 0, 0))
            p.properties.isRetaliating = false // it dies when the test says so, not by the player's own blows
            f.attack(p)
            val heard = ArrayList<Int>()
            repeat(12) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
            assertTrue(Sounds.PENANCE_FIGHTER_ATTACK_670 in heard, "$heard")
            f.impactHandler.manualHit(p, 99, HitsplatType.NORMAL)
            TestUtils.advanceTicks(1, false)
            assertTrue(Sounds.PENANCE_FIGHTER_DEATH_671 in sounds(p))
        }
    }

    @Test
    fun a_rangers_shot_is_heard_once_where_it_lands() {
        TestUtils.getMockPlayer("basnd-range").use { p ->
            val s = alone(p, Role.DEFENDER)
            val r = s.spawn(Kind.RANGER)
            put(r, p.location.transform(3, 0, 0))
            r.attack(p)
            val heard = ArrayList<Int>()
            repeat(20) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
            val shots = heard.count { it == Sounds.PENANCE_RANGER_ATTACK_680 }
            val landed = heard.count { it == Sounds.PENANCE_RANGER_RANGE_HIT_679 }
            assertTrue(shots > 0, "$heard")
            assertTrue(landed in shots - 1..shots, "$shots shots, $landed landed: $heard") // the last may be in the air
        }
    }

    @Test
    fun calls_eggs_and_the_launcher_are_heard() {
        TestUtils.getMockPlayer("basnd-eggs").use { p ->
            val s = alone(p, Role.COLLECTOR)
            s.call(p, Channel.STYLE, 0)
            assertEquals(listOf(Sounds.BARBASSAULT_HORN_3302), sounds(p))
            val right = s.correct[Channel.EGG.ordinal]
            s.takeEgg(p, s.dropEgg(BarbAssault.EGGS[(right + 1) % 3], p.location))
            assertTrue(Sounds.BARBASSAULT_EGG_EXPLODE_1044 in sounds(p), "the wrong egg explodes")
            assertEquals(4, BASession.EGG_SOUNDS.distinct().size)
            put(p, s.at(21, 33))
            for (egg in 0..2) {
                s.stock[egg] = 0
                p.inventory.clear()
                addItem(p, BarbAssault.EGGS[egg])
                s.load(p, BarbAssault.EGGS[egg])
                assertEquals(listOf(Sounds.BARBASSAULT_LOAD_EGG_3304), sounds(p))
                val f = s.spawn(Kind.FIGHTER)
                put(f, p.location.transform(3, 0, 0))
                sounds(p)
                assertTrue(s.fire(p, egg, Kind.FIGHTER))
                assertEquals(listOf(Sounds.BARBASSAULT_FIRE_EGG_3301), sounds(p))
                val heard = ArrayList<Int>()
                repeat(8) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
                assertTrue(BASession.EGG_SOUNDS[egg] in heard, "egg $egg: $heard")
                f.clear(); s.penance.remove(f)
            }
        }
    }

    @Test
    fun the_queen_is_heard_rising_shooting_and_hit_by_an_omega_egg() {
        TestUtils.getMockPlayer("basnd-queen").use { p ->
            val s = alone(p, Role.COLLECTOR, 10)
            assertTrue(s.region.musicZones.any { it.musicId == Music.PIRATES_OF_PENANCE_211 })
            val heard = ArrayList<Int>()
            for (k in Kind.values()) s.spawned[k] = 99 // her Penance are done with: she comes
            put(p, s.at(30, 26))
            heard += sounds(p)
            repeat(14) { TestUtils.advanceTicks(1, false); p.skills.lifepoints = 99; heard += sounds(p) }
            assertTrue(s.queenOut)
            for (id in listOf(Sounds.BARBASSAULT_TRAPDOOR_1047, Sounds.PENANCE_QUEEN_RANGE_678, Sounds.PENANCE_QUEEN_RANGE_IMPACT_669, Sounds.BARBASSAULT_LAY_EGG_3303))
                assertTrue(id in heard, "$id of $heard")
            heard.clear()
            s.stock[3] = 1
            put(p, s.at(21, 33))
            assertTrue(s.fire(p, 3, null))
            repeat(8) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
            assertTrue(Sounds.BARBASSAULT_ATOMIC_3296 in heard && Sounds.PENANCE_QUEEN_HIT_677 in heard, "$heard")
        }
    }

    @Test
    fun a_trapped_runner_sets_the_trap_off() {
        TestUtils.getMockPlayer("basnd-trap").use { p ->
            val s = alone(p, Role.DEFENDER)
            put(p, s.at(44, 31))
            val r = s.spawn(Kind.RUNNER)
            put(r, s.at(45, 35))
            s.dropBait(p, BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]], s.at(45, 35))
            s.runners.getValue(r).target = s.baits.last()
            sounds(p)
            repeat(3) { s.tick(); TestUtils.advanceTicks(1, false) }
            assertTrue(Sounds.BARBASSAULT_TRAP_1046 in sounds(p))
        }
    }

    @Test
    fun each_wave_plays_its_track_and_a_win_its_jingle() {
        TestUtils.getMockPlayer("basnd-music").use { p ->
            val s = alone(p, Role.ATTACKER)
            assertTrue(s.region.musicZones.any { it.musicId == Music.ASSAULT_AND_BATTERY_604 })
            TestUtils.advanceTicks(8, false)
            assertEquals(Music.ASSAULT_AND_BATTERY_604, p.musicPlayer.currentMusicId, "in the arena")
            s.end(true)
            TestUtils.advanceTicks(8, false)
            assertEquals(Music.LEGION_66, p.musicPlayer.currentMusicId, "back in the wave room")
        }
    }

    @Test
    fun cains_tune_plays_while_he_teaches_and_the_lobbys_comes_back() {
        TestUtils.getMockPlayer("basnd-cain").use { p ->
            put(p, BarbAssault.LOBBY)
            TestUtils.advanceTicks(8, false)
            assertEquals(Music.LEGION_66, p.musicPlayer.currentMusicId)
            BAInterfaces.tutorial(p)
            assertEquals(212, p.musicPlayer.currentMusicId)
            TestUtils.advanceTicks(8, false)
            assertEquals(212, p.musicPlayer.currentMusicId, "it lasts as long as the topics are open")
            closeInterface(p)
            TestUtils.advanceTicks(8, false)
            assertEquals(Music.LEGION_66, p.musicPlayer.currentMusicId)
        }
    }
}

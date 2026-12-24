package content

import MockSession
import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The egg launcher and its hopper: the cannon, the reload, each egg's effect and how the hopper looks (OSRS wiki, Egg launcher). */
class BarbarianAssaultLauncherTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker())) ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() { for (s in BASessions.running.toList()) s.end(false) }

    private fun put(e: core.game.node.entity.Entity, to: Location) {
        e.properties.teleportLocation = to
        TestUtils.advanceTicks(1, false)
    }

    /** [p] alone at the western launcher, no Penance but one runner held at its cave, which keeps the wave going. */
    private fun alone(p: Player, role: Role = Role.COLLECTOR, wave: Int = 1): BASession {
        BarbAssault.setTutorial(p, 2)
        for (i in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(i, 99); p.skills.setLevel(i, 99) }
        p.inventory.clear()
        val s = BASession(wave)
        s.start(linkedMapOf(p to role))
        for (k in Kind.values()) s.spawned[k] = 99
        if (wave < 10) s.stunnedUntil[s.spawn(Kind.RUNNER)] = Int.MAX_VALUE
        TestUtils.advanceTicks(2, false)
        put(p, s.at(21, 33))
        return s
    }

    private fun near(s: BASession, k: Kind, p: Player, dx: Int = 0, dy: Int = 6): NPC {
        val n = s.spawn(k)
        n.isWalks = false; n.isAggressive = false
        s.healers.remove(n); s.runners.remove(n)
        put(n, p.location.transform(dx, dy, 0))
        return n
    }

    private fun hopper(p: Player) = getVarbit(p, BarbAssault.HOPPER_VARBIT)

    @Test
    fun each_launcher_has_its_cannon_until_the_wave_ends() {
        TestUtils.getMockPlayer("bal-cannon").use { p ->
            val s = alone(p)
            assertEquals(setOf(s.at(21, 34), s.at(40, 34)), s.cannons.keys)
            val all = s.cannons.values.toList()
            assertTrue(all.all { it.id == 5028 && it.isActive })
            TestUtils.advanceTicks(20, false)
            assertEquals(setOf(s.at(21, 34), s.at(40, 34)), all.map { it.location }.toSet(), "a cannon walked off")
            s.end(false)
            assertTrue(all.none { it.isActive })
        }
        TestUtils.getMockPlayer("bal-cannon10").use { p -> assertEquals(1, alone(p, wave = 10).cannons.size) }
    }

    @Test
    fun the_hopper_looks_empty_half_full_and_full() {
        TestUtils.getMockPlayer("bal-hopper").use { p ->
            val s = alone(p)
            assertEquals(0, hopper(p))
            addItem(p, BarbAssault.RED_EGG, 2)
            s.load(p, BarbAssault.RED_EGG)
            assertEquals(1, hopper(p))
            addItem(p, BarbAssault.RED_EGG, 4)
            s.load(p, BarbAssault.RED_EGG)
            assertEquals(5, s.stock[0]); assertEquals(1, amountInInventory(p, BarbAssault.RED_EGG))
            assertEquals(2, hopper(p))
            near(s, Kind.FIGHTER, p)
            assertTrue(s.fire(p, 0, Kind.FIGHTER))
            assertEquals(1, hopper(p))
            // When the next wave starts, Then its hopper is empty again
            s.end(false)
            alone(p)
            assertEquals(0, hopper(p))
        }
    }

    @Test
    fun the_launchers_screen_stays_shut_with_nothing_loaded() {
        TestUtils.getMockPlayer("bal-screen").use { p ->
            val s = alone(p)
            BAInterfaces.launcher(p, s)
            assertFalse(BAInterfaces.isOpen(p, BAInterfaces.LAUNCHER))
            s.stock[1] = 1
            BAInterfaces.launcher(p, s)
            assertTrue(BAInterfaces.isOpen(p, BAInterfaces.LAUNCHER))
        }
    }

    /** What the launcher's screen was last told each of its texts reads, since the last call, by component (StringPacket). */
    private fun texts(p: Player): Map<Int, String> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        val out = HashMap<Int, String>()
        for (b in session.receivedPackets.map { it.payload }) for (at in 0 until b.size - 6) {
            // the component as an "IntB" (bytes 2, 1, 4, 3 of it), then its text up to a zero
            if ((b[at].toInt() and 0xff) != (495 and 0xff) || b[at + 1].toInt() != 495 shr 8 || b[at + 3].toInt() != 0) continue
            out[b[at + 2].toInt()] = String(b, at + 4, b.size - at - 4, Charsets.ISO_8859_1).substringBefore('\u0000')
        }
        session.receivedPackets.clear()
        return out
    }

    /** [red], [green], [blue] and [omega] eggs left, on every one of the screen's thirteen counts. */
    private fun counts(red: Int, green: Int, blue: Int, omega: Int) =
        (57..69).associateWith { if (it == 69) "$omega" else "${intArrayOf(green, red, blue)[(it - 57) % 3]}" }

    @Test
    fun an_open_screen_shows_the_eggs_left_whoever_fires_or_loads() {
        TestUtils.getMockPlayer("bal-counts").use { p -> TestUtils.getMockPlayer("bal-counts2").use { other ->
            // Given two at the launcher, one with its screen open
            BarbAssault.setTutorial(p, 2); BarbAssault.setTutorial(other, 2)
            val s = BASession(1)
            s.start(linkedMapOf(p to Role.COLLECTOR, other to Role.ATTACKER))
            for (k in Kind.values()) s.spawned[k] = 99
            s.stunnedUntil[s.spawn(Kind.RUNNER)] = Int.MAX_VALUE
            TestUtils.advanceTicks(2, false)
            put(p, s.at(21, 33)); put(other, s.at(20, 33))
            near(s, Kind.FIGHTER, p)
            for (i in 0..2) s.stock[i] = 3
            texts(p)
            BAInterfaces.launcher(p, s)
            assertEquals(counts(3, 3, 3, 0), texts(p).filterKeys { it in 57..69 })
            // When the other fires, Then the open screen counts one less
            assertTrue(s.fire(other, 0, Kind.FIGHTER))
            assertEquals(counts(2, 3, 3, 0), texts(p).filterKeys { it in 57..69 })
            // When they load some, Then it counts those too
            addItem(p, BarbAssault.GREEN_EGG, 2)
            s.load(p, BarbAssault.GREEN_EGG)
            assertEquals(counts(2, 5, 3, 0), texts(p).filterKeys { it in 57..69 })
            // and someone without the screen open is sent nothing
            assertEquals(emptyMap<Int, String>(), texts(other).filterKeys { it in 57..69 })
        } }
    }

    @Test
    fun every_button_of_the_screen_fires_its_egg_at_its_target() {
        // the buttons as the cache names them: "Poison egg -> Healer" and so on
        for ((k, first) in listOf(Kind.HEALER to 11, Kind.RUNNER to 24, Kind.FIGHTER to 37, Kind.RANGER to 50)) for ((i, egg) in listOf(1, 0, 2).withIndex()) {
            TestUtils.getMockPlayer("bal-b${first + i}").use { p ->
                val s = alone(p)
                val all = Kind.values().associateWith { near(s, it, p, dx = it.ordinal * 4) }
                val hp = all.mapValues { it.value.skills.lifepoints }
                for (e in 0..2) s.stock[e] = 5
                BAInterfaces.launcher(p, s)
                core.game.interaction.InterfaceListeners.run(p, p.interfaceManager.opened, 155, first + i, -1, -1)
                assertEquals(List(3) { if (it == egg) 4 else 5 }, s.stock.take(3), "button ${first + i}")
                TestUtils.advanceTicks(7, false)
                val hit = all.filter { (kind, n) -> n.skills.lifepoints < hp.getValue(kind) || s.stunned(n) }.keys
                assertEquals(setOf(k), hit, "button ${first + i}")
                assertEquals(egg == 2, s.stunned(all.getValue(k)))
                assertEquals(egg == 1, all.getValue(k) in s.eggPoison)
                s.end(false)
            }
        }
    }

    @Test
    fun one_egg_at_a_time_and_only_from_the_launcher() {
        TestUtils.getMockPlayer("bal-reload").use { p ->
            val s = alone(p)
            s.stock[0] = 5
            val f = near(s, Kind.FIGHTER, p)
            val hp = f.skills.lifepoints
            assertTrue(s.fire(p, 0, Kind.FIGHTER))
            assertFalse(s.fire(p, 0, Kind.FIGHTER), "a second egg while the first is in the air")
            assertEquals(4, s.stock[0])
            TestUtils.advanceTicks(4, false)
            assertEquals(hp, f.skills.lifepoints, "it landed too soon")
            TestUtils.advanceTicks(3, false)
            assertEquals(hp - 3, f.skills.lifepoints)
            assertTrue(s.fire(p, 0, Kind.FIGHTER))
            TestUtils.advanceTicks(8, false)
            put(p, s.at(30, 20))
            assertFalse(s.fire(p, 0, Kind.FIGHTER), "fired from afar")
            assertEquals(3, s.stock[0])
        }
    }

    @Test
    fun a_red_eggs_explosion_stands_a_moment_and_its_splash_never_grows() {
        TestUtils.getMockPlayer("bal-red").use { p ->
            val s = alone(p)
            s.stock[0] = 1
            val f = near(s, Kind.FIGHTER, p)
            val about = (0..3).map { near(s, Kind.RANGER, p, 1, 7) }
            val hp = about.map { it.skills.lifepoints }
            assertTrue(s.fire(p, 0, Kind.FIGHTER))
            var seen = false
            repeat(12) { TestUtils.advanceTicks(1, false); if (RegionManager.getObject(f.location.transform(-1, -1, 0))?.id == BarbAssault.EGG_BLAST) seen = true }
            assertTrue(seen, "no explosion")
            assertNotEquals(BarbAssault.EGG_BLAST, RegionManager.getObject(f.location.transform(-1, -1, 0))?.id)
            val hits = about.mapIndexed { i, n -> hp[i] - n.skills.lifepoints }
            assertTrue(hits.all { it in 0..1 } && hits == hits.sortedDescending(), "$hits")
        }
    }

    @Test
    fun a_green_eggs_poison_bites_a_fighter_every_3_seconds_and_a_healer_every_18() {
        TestUtils.getMockPlayer("bal-green").use { p ->
            val s = alone(p)
            fun bites(k: Kind, ticks: Int): Int {
                s.stock[1] = 1
                val n = near(s, k, p)
                val hp = n.skills.lifepoints
                assertTrue(s.fire(p, 1, k))
                TestUtils.advanceTicks(6, false)
                n.skills.lifepoints = hp // the egg's own 1
                var lost = 0
                repeat(ticks) { val was = n.skills.lifepoints; TestUtils.advanceTicks(1, false); lost += (was - n.skills.lifepoints).coerceAtLeast(0) }
                n.clear(); s.penance.remove(n)
                return lost
            }
            assertEquals(5, bites(Kind.FIGHTER, 40))
            assertEquals(1, bites(Kind.HEALER, 40))
        }
    }

    @Test
    fun a_blue_egg_holds_its_target_untouchable_for_6_seconds() {
        TestUtils.getMockPlayer("bal-blue").use { p ->
            val s = alone(p, Role.ATTACKER)
            s.stock[2] = 1; s.stock[0] = 1
            val f = near(s, Kind.FIGHTER, p)
            assertTrue(s.fire(p, 2, Kind.FIGHTER))
            while (!s.stunned(f)) TestUtils.advanceTicks(1, false)
            val from = GameWorld.ticks
            f.isWalks = true; f.isAggressive = true
            val at = f.location
            val behavior = BAPenanceBehavior()
            assertFalse(behavior.canBeAttackedBy(f, p, CombatStyle.MELEE, false))
            assertFalse(s.fire(p, 0, Kind.FIGHTER), "the launcher aimed at a stunned one")
            f.attack(p)
            while (s.stunned(f)) { assertEquals(at, f.location); TestUtils.advanceTicks(1, false) }
            assertTrue(GameWorld.ticks - from in 9..10, "${GameWorld.ticks - from}")
            assertTrue(behavior.canBeAttackedBy(f, p, CombatStyle.MELEE, false))
            assertFalse(f.locks.isMovementLocked)
        }
    }

    @Test
    fun a_stunned_healer_takes_no_food_and_keeps_it_in_your_pack() {
        TestUtils.getMockPlayer("bal-food").use { p ->
            val s = alone(p, Role.HEALER)
            val h = near(s, Kind.HEALER, p, 0, 1)
            val food = BarbAssault.POISON_FOOD[s.correct[Channel.POISON.ordinal]]
            addItem(p, food)
            s.stunnedUntil[h] = GameWorld.ticks + 10
            assertFalse(s.poisonHealer(p, h, food))
            assertTrue(inInventory(p, food)); assertEquals(0, s.wrongPoison)
        }
    }

    @Test
    fun about_eight_omega_eggs_kill_the_queen_with_no_wait_between() {
        TestUtils.getMockPlayer("bal-omega").use { p ->
            val s = alone(p, wave = 10)
            repeat(20) { if (!s.queenOut) TestUtils.advanceTicks(1, false) }
            val q = s.queen!!
            assertEquals(250, q.skills.lifepoints)
            s.stock[3] = 2
            put(p, s.at(21, 33))
            assertTrue(s.fire(p, 3, null)); assertTrue(s.fire(p, 3, null))
            repeat(8) { p.skills.lifepoints = 99; TestUtils.advanceTicks(1, false) }
            assertTrue(q.skills.lifepoints in 250 - 78..250 - 60, "${q.skills.lifepoints}")
        }
    }

    @Test
    fun a_queens_shot_on_its_way_never_hits_someone_who_has_left_the_wave() {
        TestUtils.getMockPlayer("bal-left").use { p ->
            repeat(8) {
                val s = alone(p, wave = 10)
                p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setLevel(Skills.DEFENCE, 1)
                var ticks = 0
                while (s.queen?.animator?.animation?.id != 5413 && ticks++ < 30) TestUtils.advanceTicks(1, false)
                assertEquals(5413, s.queen?.animator?.animation?.id, "she never shot")
                s.leave(p, true)
                p.skills.lifepoints = 20
                TestUtils.advanceTicks(4, false)
                assertEquals(20, p.skills.lifepoints, "her shot followed them out")
            }
        }
    }

    @Test
    fun an_egg_lands_on_one_that_walks_and_a_rangers_shot_leaves_the_players_fight_alone() {
        TestUtils.getMockPlayer("bal-later").use { p ->
            val s = alone(p, Role.ATTACKER)
            s.stock[0] = 1
            val f = near(s, Kind.FIGHTER, p)
            val hp = f.skills.lifepoints
            assertTrue(s.fire(p, 0, Kind.FIGHTER))
            repeat(8) { runTask(f, 1) {}; TestUtils.advanceTicks(1, false) } // busy with this and that
            assertEquals(hp - 3, f.skills.lifepoints)
            p.attack(f)
            TestUtils.advanceTicks(1, false)
            assertTrue(p.properties.combatPulse.isRunning)
            val r = near(s, Kind.RANGER, p, 3, 0)
            p.attack(f)
            BAPenanceBehavior().beforeAttackFinalized(r, p, core.game.node.entity.combat.BattleState(r, p))
            assertTrue(p.properties.combatPulse.isRunning, "the shot stopped the fight")
        }
    }

    @Test
    fun the_eggs_wear_their_own_colours() {
        // the 2009 cache's recolours: 977 and 867 green, 978 and 868 red, 979 and 869 blue
        assertArrayEquals(intArrayOf(978, 977, 979, 980), BASession.EGG_FLIGHTS)
        assertArrayEquals(intArrayOf(868, 867, 869), BASession.HAND_BURSTS)
        assertArrayEquals(intArrayOf(BarbAssault.RED_EGG, BarbAssault.GREEN_EGG, BarbAssault.BLUE_EGG), BarbAssault.EGGS)
    }
}

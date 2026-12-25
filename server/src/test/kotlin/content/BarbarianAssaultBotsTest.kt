package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.barbassault.BarbAssaultBots

/** Barbarian Assault's barbarians as a team round one person: the waves and the queen won, the calls, the lures. */
class BarbarianAssaultBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(c)
        }
    }

    @AfterEach
    fun tidy() {
        for (s in BASessions.running.toList()) s.end(false)
        BALobby.teams.clear()
        BALobby.inRooms.clear()
        BarbAssaultBots.clear()
    }

    private fun settle(ticks: Int = 1, vararg ps: Player) = repeat(ticks) {
        TestUtils.advanceTicks(1, false)
        for (p in ps) p.properties.teleportLocation?.let { p.walkingQueue.reset(); p.location = it; p.properties.teleportLocation = null }
    }

    private fun start(p: Player, role: Role, wave: Int, level: Int = 60): BASession {
        BarbAssault.setTutorial(p, 2); BarbAssault.setWave(p, wave)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }
        p.skills.updateCombatLevel()
        p.inventory.clear()
        BALobby.start(wave, linkedMapOf(p to role), null)
        return BASessions.of(p)!!
    }

    @Test
    fun a_team_that_wins_a_wave_waits_together_in_the_next_waves_room() {
        TestUtils.getMockPlayer("bab-next").use { p ->
            val s = start(p, Role.ATTACKER, 1)
            val mates = s.members.keys.filter { it !== p }
            settle(2, p)
            // Given a wave won, its end on the wave's own tick
            for (k in Kind.values()) s.spawned[k] = 99
            s.penance.clear()
            settle(5, p)
            // Then the person and the same barbarians are a team in room 2, and go down together
            val team = requireNotNull(BALobby.teamOf(p)) { "the team broke up as the wave ended" }
            assertEquals(2, team.wave)
            assertEquals((mates + p).toSet(), team.roles.keys.toSet())
            team.countdown = 1
            settle(2, p)
            assertEquals(2, BASessions.of(p)?.wave)
        }
    }

    @Test
    fun a_runner_that_eats_good_bait_on_any_tile_beside_the_trap_dies() {
        TestUtils.getMockPlayer("bab-trap").use { p ->
            val s = start(p, Role.DEFENDER, 1)
            for (k in Kind.values()) s.spawned[k] = 99
            // Given good bait on the tile north of the east trap, When a runner comes to it from the north
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(45, 36)
            s.dropBait(p, BarbAssault.BAIT[s.correct[Channel.BAIT.ordinal]], s.at(45, 35))
            s.runners.getValue(runner).target = s.baits.last()
            repeat(6) { tick(p) }
            // Then it dies on the trap
            assertEquals(1, s.trapCharges[1])
        }
    }

    @Test
    fun an_omega_egg_hurts_the_queen_once_the_normal_penance_are_dead() {
        TestUtils.getMockPlayer("bab-queen").use { p ->
            val s = start(p, Role.COLLECTOR, 10)
            for (k in Kind.values()) s.spawned[k] = 99
            for (n in s.penance.toList()) n.clear()
            s.penance.clear()
            settle(2, p)
            val queen = requireNotNull(s.queen) { "no queen once her Penance are dead" }
            // Given one normal Penance still up, Then she can't be shot; dead, Then she can
            val last = s.spawn(Kind.FIGHTER)
            s.stock[3] = 2
            assertFalse(s.fire(p, 3, null))
            s.penance.remove(last); last.clear()
            p.location = s.at(21, 33)
            assertTrue(s.fire(p, 3, null))
            settle(8, p)
            assertTrue(queen.skills.lifepoints in 211..220, "${queen.skills.lifepoints}")
        }
    }

    /** [p] plays its own role as an able player would, for a wave of at most [limit] ticks; whether it was won. */
    private fun play(p: Player, s: BASession, limit: Int): Boolean {
        val me = MinigameBot(p, BotProfile("person", emptyMap(), 0, 0.5, Competence.SKILLED))
        var t = 0
        while (!s.over && t++ < limit) { BarbAssaultBots.think(me); core.game.world.map.RegionManager.forId(p.location.regionId).flagActive(); settle(1, p) }
        return s.over && (s.queenDead || s.wave < 10 && BarbAssault.wave(p) == s.wave + 1)
    }

    @Test
    fun one_person_and_barbarians_win_the_first_waves_as_one_team() {
        TestUtils.getMockPlayer("bab-waves").use { p ->
            start(p, Role.DEFENDER, 1, 50)
            for (wave in 1..3) {
                val s = requireNotNull(BASessions.of(p)) { "no wave $wave" }
                assertEquals(5, s.members.size)
                assertTrue(play(p, s, 900), "wave $wave was not won: ${Kind.values().associateWith { s.alive(it).size }}")
                settle(2, p)
                val team = requireNotNull(BALobby.teamOf(p)) { "the team broke up after wave $wave" }
                team.countdown = 1
                settle(3, p)
            }
        }
    }

    @Test
    fun one_person_and_barbarians_kill_the_queen() {
        TestUtils.getMockPlayer("bab-queen-kill").use { p ->
            // a team may fall to her and go again, as people do: one win in three is asked
            val won = (1..3).any {
                p.fullRestore()
                val s = start(p, Role.DEFENDER, 10, 75)
                Gear.dress(p, Levels.tierFor(75, 75), helm = true, food = 0, runes = false)
                play(p, s, 2000).also { settle(3, p); BASessions.of(p)?.end(false); BALobby.teams.clear(); BALobby.inRooms.clear() }
            }
            assertTrue(won, "three teams fell to the queen")
        }
    }

    /** Wave 10 for [p] with none of the queen's Penance but her: she comes up at once. */
    private fun queenAlone(p: Player, role: Role): BASession {
        val s = start(p, role, 10, 75)
        for (k in Kind.values()) s.spawned[k] = 99
        settle(4, p)
        assertTrue(s.queenOut, "no queen")
        return s
    }

    private fun tick(p: Player) { core.game.world.map.RegionManager.forId(p.location.regionId).flagActive(); p.fullRestore(); settle(1, p) }

    @Test
    fun the_omega_eggs_reach_the_queen_without_delay() {
        TestUtils.getMockPlayer("bab-eggs").use { p ->
            // Given the queen alone and a person who plays their part, When the team makes and fires her eggs, five times over
            val took = List(5) {
                val s = queenAlone(p, Role.values()[it % 4])
                val me = MinigameBot(p, BotProfile("person", emptyMap(), 0, 0.5, Competence.SKILLED))
                var t = 0
                while (!s.over && t++ < 600) { BarbAssaultBots.think(me); tick(p) }
                assertTrue(s.queenDead, "she lived through 600 ticks: ${s.members.keys.map { m -> m.inventory.toArray().filterNotNull().map { i -> i.id } }}")
                settle(3, p); BASessions.of(p)?.end(false); BALobby.teams.clear(); BALobby.inRooms.clear()
                t
            }
            // Then she is down some two minutes after she came up: she lays an egg every ten ticks and takes about eight
            assertTrue(took.sorted()[2] <= 210, "$took")
        }
    }

    @Test
    fun an_attacker_who_sits_on_the_eggs_does_not_save_the_queen() {
        TestUtils.getMockPlayer("bab-idle").use { p ->
            val s = queenAlone(p, Role.ATTACKER)
            var t = 0
            while (!s.over && t++ < 900) tick(p)
            assertTrue(s.queenDead, "the eggs all went to a person who does nothing with them")
        }
    }

    @Test
    fun a_loaded_launcher_is_manned_and_fires_the_moment_her_last_penance_is_gone() {
        TestUtils.getMockPlayer("bab-window").use { p ->
            // Given the queen up, five omega eggs loaded, and one runner still about
            val s = queenAlone(p, Role.HEALER)
            val runner = s.spawn(Kind.RUNNER)
            s.stock[3] = 5
            repeat(60) { runner.location = s.at(30, 40); runner.skills.lifepoints = 5; tick(p) }
            assertEquals(5, s.stock[3])
            // When it is gone, Then all five are on their way before another could take its place
            s.penance.remove(runner); s.runners.remove(runner); runner.clear()
            repeat(6) { tick(p) }
            assertEquals(0, s.stock[3])
        }
    }

    @Test
    fun an_egg_handed_to_the_wrong_barbarian_still_reaches_the_launcher() {
        TestUtils.getMockPlayer("bab-wrong").use { p ->
            // Given one egg of each kind in the hands of a barbarian whose work it isn't, and none from the queen
            val s = queenAlone(p, Role.HEALER)
            val fired = { s.queen!!.skills.lifepoints }
            for ((role, egg) in listOf(Role.COLLECTOR to BarbAssault.POISONED_EGG, Role.ATTACKER to BarbAssault.OMEGA_EGG, Role.DEFENDER to BarbAssault.POISONED_EGG)) {
                val before = fired()
                s.player(role)!!.inventory.add(core.game.node.item.Item(egg))
                var t = 0
                while (fired() == before && t++ < 90) {
                    for (e in s.eggs.toList()) core.game.node.item.GroundItemManager.destroy(e)
                    s.eggs.clear()
                    tick(p)
                }
                assertTrue(fired() < before, "a $egg given to the ${role.title} got nowhere")
            }
        }
    }

    @Test
    fun a_person_with_a_full_pack_gets_the_egg_once_they_have_room() {
        TestUtils.getMockPlayer("bab-full").use { p ->
            val s = queenAlone(p, Role.DEFENDER)
            while (p.inventory.freeSlots() > 0) p.inventory.add(core.game.node.item.Item(BarbAssault.TOFU))
            s.player(Role.ATTACKER)!!.inventory.add(core.game.node.item.Item(BarbAssault.SPIKED_EGG))
            repeat(30) { tick(p) }
            assertFalse(core.api.inInventory(p, BarbAssault.SPIKED_EGG))
            p.inventory.remove(core.game.node.item.Item(BarbAssault.TOFU, 10))
            var t = 0
            while (!core.api.inInventory(p, BarbAssault.SPIKED_EGG) && t++ < 30) tick(p)
            assertTrue(core.api.inInventory(p, BarbAssault.SPIKED_EGG), "the attacker kept the egg")
        }
    }

    @Test
    fun the_collector_fills_the_hopper_before_anybody_shoots() {
        TestUtils.getMockPlayer("bab-hopper").use { p ->
            // Given six eggs of every colour lying about, a foe to shoot at that never dies, and more Penance to come
            val s = start(p, Role.HEALER, 5)
            settle(3, p)
            for (k in Kind.values()) for (n in s.alive(k)) { s.penance.remove(n); n.clear() }
            s.runners.clear(); s.healers.clear()
            for (k in Kind.values()) s.spawned[k] = if (k == Kind.HEALER) 0 else 99
            val foe = s.spawn(Kind.FIGHTER)
            for (e in BarbAssault.EGGS) repeat(6) { s.dropEgg(e, s.at(24, 30)) }
            // When the team is left to it, Then nothing is shot until five of one colour are in, and they go in together
            var t = 0
            var before = 0
            val loads = ArrayList<Int>()
            while (maxOf(s.stock[0], s.stock[1]) < 5 && t++ < 400) {
                foe.skills.lifepoints = foe.skills.maximumLifepoints
                s.spawned[Kind.HEALER] = 1
                for (h in s.alive(Kind.HEALER)) h.skills.lifepoints = h.skills.maximumLifepoints
                tick(p)
                val now = s.stock.sum()
                assertTrue(now >= before, "shot with ${s.stock.toList()} left, before it was full")
                if (now > before) loads += now - before
                before = now
            }
            assertTrue(maxOf(s.stock[0], s.stock[1]) == 5, "the hopper holds ${s.stock.toList()} after $t ticks")
            assertTrue(loads.maxOrNull()!! >= 3, "loaded $loads")
        }
    }

    @Test
    fun packs_are_full_of_bait_and_food_until_the_queens_eggs_need_the_room() {
        TestUtils.getMockPlayer("bab-room").use { p ->
            // Given a wave, the defender's bait and the healer's food go by the packful
            val s = start(p, Role.COLLECTOR, 9)
            val full = HashSet<Role>()
            repeat(100) { tick(p); for ((b, r) in s.members) if (b !== p && b.inventory.freeSlots() <= 2) full += r } // (the three kinds share the room alike)
            assertEquals(setOf(Role.DEFENDER, Role.HEALER), full)
            s.end(false); settle(3, p); BALobby.teams.clear(); BALobby.inRooms.clear()
            // Given the queen out, one of her healers alive and packs full of food and bait
            val q = queenAlone(p, Role.COLLECTOR)
            q.spawn(Kind.HEALER)
            for ((role, id) in listOf(Role.DEFENDER to BarbAssault.TOFU, Role.HEALER to BarbAssault.POISON_TOFU)) q.player(role)!!.inventory.let { i -> while (i.freeSlots() > 0) i.add(core.game.node.item.Item(id)) }
            repeat(15) { tick(p) }
            // Then there is room for the eggs that are handed on
            for (role in listOf(Role.DEFENDER, Role.HEALER)) assertTrue(q.player(role)!!.inventory.freeSlots() >= 4, "the ${role.title} has ${q.player(role)!!.inventory.freeSlots()} slots free")
        }
    }

    @Test
    fun an_attacker_given_the_launchers_eggs_hands_them_to_the_collector() {
        TestUtils.getMockPlayer("bab-stray").use { p ->
            val s = start(p, Role.HEALER, 5)
            settle(3, p)
            val attacker = s.player(Role.ATTACKER)!!
            attacker.inventory.add(core.game.node.item.Item(BarbAssault.RED_EGG))
            attacker.inventory.add(core.game.node.item.Item(BarbAssault.SPIKES))
            var t = 0
            while (core.api.inInventory(attacker, BarbAssault.RED_EGG) && t++ < 100) tick(p)
            assertFalse(core.api.inInventory(attacker, BarbAssault.RED_EGG), "it kept the egg")
            assertTrue(core.api.inInventory(attacker, BarbAssault.SPIKES), "its own spikes went too")
        }
    }

    @Test
    fun now_and_then_a_barbarian_is_a_little_better_at_its_role_than_the_person() {
        TestUtils.getMockPlayer("bab-veteran").use { p ->
            val levels = ArrayList<Int>()
            repeat(60) {
                val s = start(p, Role.COLLECTOR, 1)
                val team = s.members.filter { it.key !== p }
                levels += team.map { (b, r) -> BarbAssault.level(b, r) }
                s.end(false); settle(2, p); BALobby.teams.clear(); BALobby.inRooms.clear(); BarbAssaultBots.clear()
            }
            // most are the person's level 1, some 2, a few 3, never more
            assertTrue(levels.all { it in 1..3 }, "$levels")
            assertTrue(levels.count { it > 1 } in levels.size / 12..levels.size / 3, "${levels.groupingBy { it }.eachCount()}")
        }
    }

    @Test
    fun the_defender_lays_the_whole_trail_and_few_runners_get_away() {
        TestUtils.getMockPlayer("bab-trail").use { p ->
            // Given the runners of the ninth wave and of the queen's, none of the others, and a person who heals and does nothing
            val escaped = ArrayList<Int>()
            val laid = HashMap<Int, HashSet<Pair<Int, Int>>>()
            for (wave in listOf(9, 10, 9, 10, 9, 9, 9)) {
                val s = start(p, Role.HEALER, wave, 75)
                for (k in Kind.values()) s.spawned[k] = if (k == Kind.RUNNER) 0 else 99
                var t = 0
                while (!s.over && !s.allDead(Kind.RUNNER) && t++ < 700) {
                    s.called[BarbAssault.Channel.BAIT.ordinal] = s.correct[BarbAssault.Channel.BAIT.ordinal]
                    tick(p)
                    for (b in s.baits) laid.getOrPut(wave) { HashSet() } += s.rel(b.item.location)
                }
                if (wave == 9) escaped += s.runnersEscaped
                if (!s.over) s.end(false)
                settle(3, p); BALobby.teams.clear(); BALobby.inRooms.clear()
            }
            // Then it doesn't get stuck on the way to one of its spots: bait has lain on every one
            for (spot in listOf(45 to 35, 38 to 41, 43 to 25, 37 to 25)) assertTrue(spot in laid[9]!!, "none at $spot, only ${laid[9]}")
            for (spot in listOf(44 to 34, 39 to 42, 40 to 29, 30 to 46)) assertTrue(spot in laid[10]!!, "none at $spot, only ${laid[10]}")
            // and most of them die in the trap: before, some six of the nine got away
            assertTrue(escaped.average() <= 3.5, "$escaped got away")
        }
    }

    @Test
    fun the_defender_holds_the_runners_at_the_trap_and_they_die_together() {
        TestUtils.getMockPlayer("bab-stack").use { p ->
            // Given three runners on their way to the bait by the eastern trap, five times over, and the bait called
            var together = 0
            repeat(5) {
                val s = start(p, Role.HEALER, 5, 75)
                for (k in Kind.values()) s.spawned[k] = 99
                for (n in s.penance.toList()) n.clear()
                s.penance.clear(); s.runners.clear()
                fun called() { s.called[Channel.BAIT.ordinal] = s.correct[Channel.BAIT.ordinal] }
                // (it has laid its bait and is back at the trap: runners are to come, but none does yet)
                val defender = s.player(Role.DEFENDER)!!
                var wait = 0
                do {
                    s.spawned[Kind.RUNNER] = 0
                    called(); tick(p)
                    for (r in s.alive(Kind.RUNNER)) { s.penance.remove(r); s.runners.remove(r); r.clear() }
                } while (wait++ < 150 && (s.baits.size < 12 || s.rel(defender.location) != (45 to 35)))
                s.spawned[Kind.RUNNER] = 99
                for (x in 43..45) s.spawn(Kind.RUNNER).location = s.at(x, 39)
                val left = arrayListOf(3)
                while (!s.over && left.last() > 0 && left.size < 200) { called(); tick(p); left += s.alive(Kind.RUNNER).size }
                // Then at least two of them fall within the few ticks one charge of the trap lasts, and none gets away
                if (s.runnersEscaped == 0 && left.indices.any { left[maxOf(0, it - 2)] - left[it] >= 2 }) together++
                if (!s.over) s.end(false)
                settle(3, p); BALobby.teams.clear(); BALobby.inRooms.clear()
            }
            assertTrue(together >= 2, "runners died together in $together of 5 waves")
        }
    }

    @Test
    fun once_the_queen_is_out_the_collector_leaves_red_green_and_blue_eggs_alone() {
        TestUtils.getMockPlayer("bab-focus").use { p ->
            // Given the queen up with a fighter of hers still alive, an empty hopper, and eggs for it lying all about
            val s = queenAlone(p, Role.ATTACKER)
            val foe = s.spawn(Kind.FIGHTER)
            val collector = s.player(Role.COLLECTOR)!!
            for (e in BarbAssault.EGGS) repeat(6) { s.dropEgg(e, s.at(24, 30)) }
            // When two hundred ticks go by, Then it has not picked up one of them, and has seen to hers
            var omega = 0
            repeat(200) {
                foe.skills.lifepoints = foe.skills.maximumLifepoints
                tick(p)
                // (the person's part: an egg handed to them goes on with its spike in)
                if (p.inventory.remove(core.game.node.item.Item(BarbAssault.POISONED_EGG))) s.player(Role.DEFENDER)!!.inventory.add(core.game.node.item.Item(BarbAssault.SPIKED_EGG))
                for (e in BarbAssault.EGGS) assertFalse(core.api.inInventory(collector, e), "it picked up a $e")
                assertEquals(0, s.stock[0] + s.stock[1] + s.stock[2])
                omega = maxOf(omega, s.stock[3])
            }
            assertTrue(omega >= 3, "only $omega omega eggs were loaded")
        }
    }

    @Test
    fun nobody_gathers_or_loads_blue_eggs() {
        TestUtils.getMockPlayer("bab-blue").use { p ->
            // Given blue eggs called and only blue ones lying about
            val s = start(p, Role.ATTACKER, 5)
            settle(3, p)
            for (k in Kind.values()) for (n in s.alive(k)) { s.penance.remove(n); n.clear() }
            s.runners.clear(); s.healers.clear()
            for (k in Kind.values()) s.spawned[k] = 99
            val foe = s.spawn(Kind.FIGHTER)
            repeat(6) { s.dropEgg(BarbAssault.EGGS[2], s.at(24, 30)) }
            repeat(120) {
                foe.skills.lifepoints = foe.skills.maximumLifepoints
                s.correct[Role.COLLECTOR.hears.ordinal] = 2; s.called[Role.COLLECTOR.hears.ordinal] = 2
                tick(p)
                assertEquals(0, s.stock[2])
                assertFalse(core.api.inInventory(s.player(Role.COLLECTOR)!!, BarbAssault.EGGS[2]))
            }
        }
    }

    @Test
    fun barbarians_call_within_a_few_ticks_of_each_change() {
        TestUtils.getMockPlayer("bab-call").use { p ->
            // Given two minutes of a wave, with a call from each of the four to its partner every thirty seconds
            val s = start(p, Role.ATTACKER, 9, 75)
            val calls = s.members.filter { it.key !== p }.values.map { it.calls.ordinal }.toSet()
            var silent = 0
            repeat(200) { tick(p); silent += calls.count { s.called[it] < 0 } }
            // Then the partners were without one for less than a tenth of it
            assertTrue(silent <= 200 * calls.size / 10, "no call for $silent of ${200 * calls.size}")
        }
    }

    @Test
    fun a_barbarian_whose_partner_never_calls_guesses_after_a_while() {
        TestUtils.getMockPlayer("bab-silent").use { p ->
            // Given a person as healer who never tells the defender which bait
            val s = start(p, Role.HEALER, 1)
            val defender = s.player(Role.DEFENDER)!!
            var laid = 0
            for (t in 0 until 200) { settle(1, p); laid = maxOf(laid, s.baits.size + s.runnersKilled); if (laid > 0) break }
            assertEquals(-1, s.heard(defender))
            assertTrue(laid > 0, "the defender stood waiting for a call that never came")
        }
    }

    @Test
    fun barbarians_are_near_the_persons_level_and_never_too_weak_for_the_wave() {
        TestUtils.getMockPlayer("bab-fit").use { p ->
            for ((level, wave) in listOf(70 to 1, 20 to 9)) {
                val s = start(p, Role.COLLECTOR, wave, level)
                val levels = s.members.keys.filter { it !== p }.map { it.properties.currentCombatLevel }
                val mine = p.properties.currentCombatLevel
                if (level == 70) assertTrue(levels.all { it in mine - 25..mine + 25 }, "a person of $mine has $levels")
                else assertTrue(levels.all { it >= 60 }, "wave $wave has $levels")
                s.end(false); settle(3, p); BALobby.teams.clear(); BALobby.inRooms.clear()
            }
        }
    }

    @Test
    fun a_runner_beside_the_lure_caves_mouth_gets_away() {
        TestUtils.getMockPlayer("bab-escape").use { p ->
            // Given a runner that came down the west side, on the corner tile by the cave
            val s = start(p, Role.DEFENDER, 1)
            val runner = s.spawn(Kind.RUNNER)
            runner.location = s.at(28, 14)
            s.tick()
            // Then it is out, and the wave isn't left waiting for it
            assertEquals(1, s.runnersEscaped)
            assertFalse(runner in s.penance)
        }
    }
}

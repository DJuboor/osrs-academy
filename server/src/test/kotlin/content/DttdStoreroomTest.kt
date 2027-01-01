package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.deathtothedorgeshuun.*
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_GUARD_DEAD
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SUN
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.vb
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The H.A.M. store rooms played through as a player does: the five takedowns, each way of being caught, and the sky scene. */
class DttdStoreroomTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DeathToTheDorgeshuun())
            QuestRepository.register(content.quest.thelosttribe.LostTribe())
            DttdListeners().defineListeners()
        }
    }

    private class Run(val p: Player) {
        val s get() = DttdStoreroom.state(p)!!
        fun at(x: Int, y: Int) = DttdStoreroom.local(s, Location.create(x, y, 0))
        fun where(l: Location = p.location) = DttdStoreroom.global(s, l).let { it.x to it.y }
        fun tick(n: Int = 1) = repeat(n) {
            TestUtils.advanceTicks(1, false)
        }
        fun dead(i: Int) = vb(p, VB_GUARD_DEAD[i]) == 1
        fun close() { p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox() }
        fun walk(x: Int, y: Int, ticks: Int = 40) {
            close()
            val to = at(x, y)
            val path = Pathfinder.find(p, to)
            assertFalse(path.isMoveNear, "no way from ${where()} to $x,$y")
            path.walk(p)
            var t = 0
            while (DttdStoreroom.state(p) != null && p.location != to && !p.locks.isMovementLocked && t++ < ticks) tick()
        }
        fun untilFree() { var t = 0; while (!p.locks.isMovementLocked && t++ < 15) tick(); t = 0; do tick() while (p.locks.isMovementLocked && t++ < 40); assertTrue(t < 40, "never let go") }
        fun crack(y: Int) {
            val c = getScenery(at(2569, y))!!
            core.game.interaction.InteractionListeners.run(c.id, core.game.interaction.IntType.SCENERY, "squeeze-through", p, c)
            tick(2); while (p.locks.isMovementLocked) tick()
        }
        fun patrol() = s.guards[2]!!
        fun untilPatrol(east: Boolean, x: IntRange) { var t = 0; while (!(s.patrolEast == east && where(patrol().location).first in x)) { tick(); assertTrue(t++ < 60) } }
        fun zanik() = DttdZanik.current(p)!!
    }

    private fun run(name: String, dead: Int = 0, act: Run.() -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.setAttribute("tutorial:complete", true)
        p.skills.setStaticLevel(16, 30); p.skills.setLevel(16, 30)
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN), DeathToTheDorgeshuun.STOREROOM)
        for (i in 0 until dead) setVarbit(p, VB_GUARD_DEAD[i], 1)
        DttdStoreroom.enter(p)
        val r = Run(p)
        r.tick(4)
        r.act()
        DttdStoreroom.cleanup(p)
    }

    @Test fun the_five_guards_in_order_as_the_guide_tells_it() = run("dttd-all") {
        // 1: he warns you, then you walk past him
        walk(2572, 5188); tick()
        assertEquals(1, vb(p, 2274), "no warning")
        close(); tick(2)
        walk(2568, 5189); untilFree()
        assertTrue(dead(0), "guard 1")
        // 2: through the crack while the patrol's back is turned, and round behind him
        walk(2569, 5189); crack(5190)
        assertEquals(2569 to 5190, where())
        walk(2569, 5194)
        untilPatrol(true, 2570..2572)
        crack(5194)
        assertEquals(2569 to 5195, where(), "guard 3 saw: ${where(patrol().location)}")
        walk(2566, 5193)
        DttdStoreroom.talk(p, s.guards[1]!!)
        untilFree()
        assertTrue(dead(1), "guard 2")
        assertEquals(2566 to 5189, where(zanik().location), "Zanik shoots him from behind")
        // 3: "Now!" with his back to her
        close(); untilPatrol(true, 2568..2576)
        DttdStoreroom.now(p); untilFree()
        assertTrue(dead(2), "guard 3")
        // 4: she waits at the corridor's end, you run on south
        walk(2576, 5195); tick(3)
        zanik().waiting = true
        walk(2577, 5191); untilFree()
        assertTrue(dead(3), "guard 4")
        // 5: she waits round the corner, you come from the other end
        walk(2577, 5200); tick(3)
        zanik().waiting = true
        zanik().properties.teleportLocation = at(2577, 5200); tick()
        walk(2566, 5195); walk(2566, 5201); untilFree()
        assertTrue(dead(4), "guard 5")
        tick(4)
        assertTrue(s.guards.all { it == null })
        // and the double doors
        walk(2571, 5203); DttdStoreroom.listen(p); tick(3)
        assertEquals(2572 to 5203, where(zanik().location))
    }

    /** Someone who does just what the quest helper shows, [slow] ticks after it shows it, coming in with the patrol [late] ticks on. */
    private fun follows(slow: Int, late: Int) = run("dttd-h$slow-$late") {
        tick(late)
        val told = ArrayList<String>()
        var t = 0
        while (!dead(4)) {
            assertTrue(t++ < 300, "stuck: ${told.takeLast(3)}")
            close()
            val m = DttdStoreroom.guideMove(p) ?: fail("caught at $told")
            if (told.lastOrNull() != m["text"]) told.add(m["text"].toString())
            val action = m["action"] as Map<*, *>
            if (action["wait"] == true) { tick(); continue }
            tick(slow)
            if (DttdStoreroom.state(p) == null || p.locks.isMovementLocked) { tick(); continue }
            val to = (m["target"] as Map<*, *>).let { where(Location.create(it["x"] as Int, it["y"] as Int, 0)) }
            when {
                action["travel"] == true -> walk(to.first, to.second)
                action["option"] == "Squeeze-through" -> { walk(2569, if (to.second == 5190) 5189 else 5194); crack(to.second); if (to.second == 5194) walk(2566, 5193) } // "without stopping"
                (m["target"] as Map<*, *>)["name"] == "Guard" -> { walk(2566, 5193); DttdStoreroom.talk(p, s.guards[1]!!) }
                else -> when ((m["dialogue"] as List<*>).single()) {
                    "Now!" -> DttdStoreroom.now(p)
                    "Wait here." -> zanik().waiting = true
                    "Follow me!" -> zanik().waiting = false
                }
            }
            tick()
        }
        assertTrue((1..5).all { n -> told.any { it.contains("uard $n") } }, "$told")
    }
    @Test fun the_quest_helper_brings_you_through_whenever_you_come() { for (late in 0..24 step 3) follows(2, late) }
    @Test fun the_quest_helper_brings_the_slow_through_too() { for (late in 0..24 step 4) follows(4, late) }

    @Test fun the_patrol_walks_a_tile_a_tick_and_rests_at_each_end() = run("dttd-patrol") {
        untilPatrol(true, 2568..2568)
        val seen = ArrayList<Int>()
        repeat(30) { tick(); seen.add(where(patrol().location).first); assertEquals(5195, where(patrol().location).second) }
        assertTrue(seen.zipWithNext().all { (a, b) -> Math.abs(a - b) <= 1 }, "he jumped: $seen")
        assertEquals(2567, seen.minOrNull()); assertEquals(2576, seen.maxOrNull())
        val moving = seen.zipWithNext().count { (a, b) -> a != b }
        assertTrue(moving >= 20, "he dawdles: $seen")
    }

    /** Round by the west, out of guard 4's sight. */
    private fun Run.west() { walk(2566, 5189); walk(2566, 5195) }

    private fun Run.jailed() {
        tick(8)
        assertNull(DttdStoreroom.state(p), "still in the store rooms at ${p.location}")
        assertEquals(DttdStoreroom.JAIL, p.location)
        tick(3)
        for (i in 0..4) assertFalse(dead(i), "guard ${i + 1} is not back")
        close(); tick(14)
        assertTrue(p.location.x <= 3182, "Zanik did not let the player out: ${p.location}")
        assertFalse(p.locks.isMovementLocked); assertFalse(zanik().waiting)
    }

    @Test fun guard_2_sees_you_from_the_south() = run("dttd-c2", 1) { walk(2566, 5190); jailed() }
    @Test fun guard_3_sees_you_in_front_of_him() = run("dttd-c3", 2) {
        walk(2569, 5189); crack(5190); walk(2569, 5194); untilPatrol(false, 2574..2575); crack(5194); jailed()
    }
    @Test fun guard_3_turns_on_a_shot_called_too_soon() = run("dttd-c3b", 2) { untilPatrol(false, 2570..2575); DttdStoreroom.now(p); jailed() }
    @Test fun guard_4_catches_you_with_no_zanik_by() = run("dttd-c4", 3) { walk(2577, 5190); jailed() }
    @Test fun guard_4_catches_you_standing_still() = run("dttd-c4b", 3) {
        west(); walk(2576, 5195); tick(3); walk(2577, 5195); tick(4); jailed()
    }
    @Test fun guard_4_follows_you_past_zanik_at_your_heels() = run("dttd-g4", 3) {
        west(); walk(2576, 5195); tick(3); assertFalse(zanik().waiting); walk(2577, 5192); untilFree(); assertTrue(dead(3))
    }
    @Test fun guard_4_from_the_south_with_zanik_set() = run("dttd-g4s", 3) {
        west(); walk(2576, 5195); tick(3); zanik().waiting = true; walk(2566, 5195); walk(2566, 5189); walk(2576, 5189); walk(2577, 5191); untilFree(); assertTrue(dead(3))
    }
    @Test fun guard_5_catches_you_with_no_zanik_by() = run("dttd-c5", 4) { west(); walk(2566, 5201); jailed() }
    @Test fun guard_5_falls_from_the_west_too() = run("dttd-g5w", 4) {
        zanik().waiting = true; zanik().properties.teleportLocation = at(2566, 5200); walk(2577, 5195); walk(2577, 5201); untilFree(); assertTrue(dead(4))
    }

    @Test fun zanik_keeps_out_of_the_first_two_guards_sight() = run("dttd-hide") {
        walk(2572, 5188); close(); tick(4)
        assertEquals(2573 to 5188, where(zanik().location))
        setVarbit(p, VB_GUARD_DEAD[0], 1); s.guards[0]!!.clear(); s.guards[0] = null
        walk(2569, 5189); crack(5190); tick(8)
        assertEquals(2568 to 5189, where(zanik().location))
    }

    /** The sounds sent since [hush]: this player's own (172 in the packet) and those of a place (26, with the tile first). */
    private fun Player.sounds(): Set<Int> = (session as MockSession).receivedPackets.mapNotNull { k ->
        val d = k.payload.map { it.toInt() and 0xFF }
        when { k.opcode == -1 && d.firstOrNull() == 172 -> d[1] shl 8 or d[2]; k.opcode == 26 && d.getOrNull(3) == 98 || k.opcode == 26 && d.getOrNull(2) == 97 -> d[4] shl 8 or d[5]; else -> null }
    }.toSet()
    private fun Player.jingles(): Set<Int> = (session as MockSession).receivedPackets.filter { it.opcode == 208 }.map { k -> k.payload.map { it.toInt() and 0xFF }.let { it[4] shl 8 or it[3] } }.toSet()
    private fun Player.hush() = (session as MockSession).receivedPackets.clear()

    /** Plays [p]'s cutscene to its end, a line a tick. */
    private fun watch(p: Player, limit: Int = 150) {
        var t = 0; var idle = 0
        while (t++ < limit && idle < 6) {
            if (p.getCutscene() == null) idle++ else idle = 0
            if (p.getCutscene() != null) p.dialogueInterpreter.actions.toList().firstOrNull()?.let { p.dialogueInterpreter.actions.clear(); it.handle(p, 0) }
            TestUtils.advanceTicks(1, false)
        }
        assertNull(p.getCutscene(), "the scene never ended")
    }

    private fun at(name: String, stage: Int, l: Location, act: (Player) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.setAttribute("tutorial:complete", true)
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN), stage)
        p.location = l
        TestUtils.advanceTicks(3, false)
        p.hush()
        act(p)
    }

    @Test fun a_takedown_is_heard() = run("dttd-snd") {
        walk(2572, 5188); tick(); close(); p.hush()
        walk(2568, 5189); untilFree()
        assertTrue(p.sounds().containsAll(listOf(1081, 512)), "crossbow and death: ${p.sounds()}")
        close(); p.hush(); walk(2569, 5189); crack(5190)
        assertTrue(2491 in p.sounds(), "the crack: ${p.sounds()}")
    }

    @Test fun juna_s_revival_and_the_plot_are_played_and_heard() = at("dttd-rev", DeathToTheDorgeshuun.TEARS, Location.create(3251, 9516, 2)) { p ->
        DttdCutscenes.revival(p); watch(p)
        assertEquals(DeathToTheDorgeshuun.REVIVED, DeathToTheDorgeshuun.stage(p))
        assertTrue(1095 in p.sounds(), "${p.sounds()}")
        assertEquals(setOf(DttdCutscenes.ZANIK_LIVES_AGAIN, DttdCutscenes.SIGMUNDS_PLAN), p.jingles())
    }

    @Test fun zanik_s_story_is_heard() = at("dttd-story", DeathToTheDorgeshuun.TOUR, Location.create(3220, 3219, 0)) { p ->
        setVarbit(p, VB_SUN, 1)
        DttdZanik.summon(p, DttdZanik.FOLLOWER)
        DttdCutscenes.story(p); watch(p)
        assertTrue(p.sounds().containsAll(listOf(1085, 1089)), "${p.sounds()}")
        assertEquals(setOf(DttdCutscenes.ZANIKS_THEME), p.jingles())
    }

    @Test fun zanik_gets_into_the_crate_and_the_machine_breaks() = at("dttd-mill", DeathToTheDorgeshuun.MILL, Location.create(3228, 3282, 0)) { p ->
        DttdZanik.summon(p, DttdZanik.FOLLOWER); TestUtils.advanceTicks(2, false)
        DttdObjectTalk.intoCrate(p); TestUtils.advanceTicks(2, false)
        assertEquals(1, CRATES.count { getScenery(it)!!.id == 15705 }, "one crate stands open for her")
        TestUtils.advanceTicks(14, false)
        assertTrue(inEquipment(p, DeathToTheDorgeshuun.ZANIK_CRATE)); assertFalse(p.locks.isMovementLocked)
        assertTrue(CRATES.all { getScenery(it)!!.id == DttdListeners.EMPTY_CRATE }, "the crate was not put back")
        assertTrue(1094 in p.sounds(), "${p.sounds()}")
        DttdMill.enter(p); TestUtils.advanceTicks(6, false)
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox(); p.hush()
        val s = DttdMill.state(p)!!
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN), DeathToTheDorgeshuun.MACHINE)
        val machine = DttdMill.local(s, DttdMill.MACHINE_SPOT)
        DttdMill.smash(p, getScenery(machine)!!); TestUtils.advanceTicks(4, false)
        assertEquals(DttdMill.MACHINE_BREAKING, getScenery(machine)!!.id); assertTrue(1093 in p.sounds(), "${p.sounds()}")
        TestUtils.advanceTicks(6, false)
        assertEquals(DttdMill.MACHINE_BROKEN, getScenery(machine)!!.id)
        DttdMill.cleanup(p)
    }
    private val CRATES = listOf(3227 to 3280, 3228 to 3280, 3228 to 3279, 3229 to 3279).map { Location.create(it.first, it.second, 0) }

    @Test fun the_sky_scene_plays_in_the_castle_courtyard_and_again_if_cut_short() = TestUtils.getMockPlayer("dttd-sky").use { p ->
        p.setAttribute("tutorial:complete", true)
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN), DeathToTheDorgeshuun.TOUR)
        fun go(x: Int, y: Int) { p.location = Location.create(x, y, 0); DttdZanik.summon(p, DttdZanik.FOLLOWER, Location.create(x, y, 0)); TestUtils.advanceTicks(4, false) }
        go(3214, 3219)
        assertNull(p.getCutscene(), "under the keep's roof")
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        go(3217, 3219)
        assertNotNull(p.getCutscene(), "no scene in the courtyard")
        assertEquals(0, vb(p, VB_SUN), "seen before it is over")
        // cut short by a log-out
        p.logoutListeners["cutscene"]!!.invoke(p); TestUtils.advanceTicks(24, false) // its fade runs out (a new login has none)
        DttdZanik.dismiss(p)
        assertEquals(0, vb(p, VB_SUN))
        p.hush()
        go(3217, 3219)
        assertNotNull(p.getCutscene(), "it does not play again")
        watch(p)
        TestUtils.advanceTicks(6, false)
        assertEquals(setOf(DttdCutscenes.FIRST_SUNSHINE), p.jingles())
        assertEquals(1, vb(p, VB_SUN)); assertNull(p.getCutscene())
        assertEquals(Location.create(3217, 3219, 0), p.location)
        assertFalse(DttdZanik.isWaiting(p)); assertEquals(0, vb(p, DeathToTheDorgeshuun.VB_EDGE_WARNED), "she thought you had left Lumbridge")
        assertTrue(DttdZanik.current(p)!!.location.withinDistance(p.location, 3))
    }

    @Test fun one_who_found_the_cellar_empty_meets_sigmund_on_the_next_way_down() = at("dttd-empty", DeathToTheDorgeshuun.SIGMUND, Location.create(3230, 3287, 0)) { p ->
        DttdMill.enter(p); TestUtils.advanceTicks(4, false)
        val s = DttdMill.state(p)!!
        assertEquals(DttdZanik.FOLLOWER_SHOWDOWN, DttdZanik.current(p)?.id)
        assertTrue(s.sigmund!!.isActive); assertEquals(3, s.guards.count { it.isActive }); assertFalse(s.returning)
        DttdMill.cleanup(p)
    }

    /** The mill's cellar as walked: nobody by the ladder, Sigmund and his guards in the west room, the fight, the machine, the way out. */
    @Test fun sigmund_and_his_guards_are_met_in_the_west_room() = at("dttd-cellar", DeathToTheDorgeshuun.MILL, Location.create(3230, 3287, 0)) { p ->
        fun npcs() = core.game.world.map.RegionManager.getLocalNPCs(p.location, 15).filter { it.isActive }.map { it.getShownNPC(p).id }
        fun walk(x: Int, y: Int) {
            val to = DttdMill.local(DttdMill.state(p)!!, Location.create(x, y, 0))
            Pathfinder.find(p, to).walk(p)
            var t = 0; var last = p.location
            while (p.location != to && t++ < 60) { TestUtils.advanceTicks(1, false); if (p.location == last && t > 3) break; last = p.location }
        }
        p.skills.setStaticLevel(3, 99); p.skills.setLevel(3, 99); p.skills.lifepoints = 99
        DttdMill.enter(p); TestUtils.advanceTicks(20, false); p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        val s = DttdMill.state(p)!!
        assertEquals(0, vb(p, DeathToTheDorgeshuun.VB_MILL_GUARDS)); assertTrue(s.guards.all { it.skills.lifepoints == 30 }, "Zanik shoots through the rock")
        walk(2005, 5088)
        assertTrue(s.confronted, "Sigmund says nothing at ${p.location}")
        assertTrue(npcs().containsAll(listOf(DttdMill.SIGMUND_WAITING, DttdMill.GUARD)), "${npcs()}")
        assertEquals(3, npcs().count { it == DttdMill.GUARD })
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        DttdMill.unleash(p)
        var t = 0; while (p.skills.lifepoints == 99 && t++ < 30) TestUtils.advanceTicks(1, false)
        assertTrue(p.skills.lifepoints < 99, "no guard reaches you: ${s.guards.map { it.location }} against ${p.location}")
        p.skills.setStaticLevel(3, 5000); p.skills.lifepoints = 5000
        t = 0; while (vb(p, DeathToTheDorgeshuun.VB_MILL_GUARDS) < 3 && t++ < 40) { s.guards.firstOrNull { it.isActive && it.skills.lifepoints > 0 }?.let { core.api.impact(it, 31) }; TestUtils.advanceTicks(2, false) }
        assertTrue(s.sigmund!!.fighting, "Sigmund stands by")
        t = 0; while (s.sigmund!!.id != DttdMill.SIGMUND_VS_ZANIK && t++ < 30) TestUtils.advanceTicks(1, false)
        assertEquals(DttdMill.SIGMUND_VS_ZANIK, s.sigmund!!.id, "Zanik does not shoot him")
        assertTrue(1081 in p.sounds(), "her crossbow: ${p.sounds()}")
        core.api.impact(s.sigmund!!, 60); TestUtils.advanceTicks(12, false)
        assertEquals(DeathToTheDorgeshuun.MACHINE, DeathToTheDorgeshuun.stage(p))
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        walk(2000, 5087); DttdMill.smash(p, getScenery(DttdMill.local(s, DttdMill.MACHINE_SPOT))!!); TestUtils.advanceTicks(10, false)
        assertEquals(DeathToTheDorgeshuun.TUNNEL, DeathToTheDorgeshuun.stage(p))
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        walk(2016, 5072); walk(2022, 5057); TestUtils.advanceTicks(3, false)
        assertNull(DttdMill.state(p), "not in the tunnel: ${p.location}")
        assertEquals(DttdMill.CORRIDOR, p.location)
    }

    /** Into the cellar and up to Sigmund, his say over: the fight is on. */
    private fun fight(name: String, x: Int = 2005, y: Int = 5088, act: (Player, DttdMill.State) -> Unit) = at(name, DeathToTheDorgeshuun.MILL, Location.create(3230, 3287, 0)) { p ->
        p.skills.setStaticLevel(3, 5000); p.skills.setLevel(3, 5000); p.skills.lifepoints = 5000
        p.skills.setStaticLevel(0, 99); p.skills.setLevel(0, 99); p.skills.setStaticLevel(2, 99); p.skills.setLevel(2, 99)
        DttdMill.enter(p); TestUtils.advanceTicks(8, false); p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        val s = DttdMill.state(p)!!
        Pathfinder.find(p, DttdMill.local(s, Location.create(x, y, 0))).walk(p)
        var t = 0; while (!s.confronted && t++ < 60) TestUtils.advanceTicks(1, false)
        TestUtils.advanceTicks(4, false)
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        DttdMill.unleash(p)
        act(p, s)
        DttdMill.cleanup(p)
    }

    @Test fun sigmund_and_his_guards_attack_at_once_and_zanik_shoots_from_a_distance() = fight("dttd-multi") { p, s ->
        val zanik = DttdZanik.current(p)!!
        val fought = HashSet<Any>(); val log = ArrayList<String>(); var shots = 0; var near = 0; var turned = false
        assertTrue(p.properties.isMultiZone, "single combat")
        for (i in 0 until 60) {
            val before = s.nextShot
            if (i == 30) { assertTrue(s.foes().all { it.properties.combatPulse.getVictim() != null }, "one gave up:\n" + log.last()); p.properties.teleportLocation = DttdMill.local(s, Location.create(2003, 5086, 0)) }
            TestUtils.advanceTicks(1, false)
            val foes = s.foes()
            for (f in foes) if (f.location.withinDistance(p.location, 1) && f.properties.combatPulse.getVictim() === p) fought.add(f)
            log += "$i z=${millTile(s, zanik.location)} p=${millTile(s, p.location)} " + foes.joinToString { "${it.id}@${millTile(s, it.location)}>${it.properties.combatPulse.getVictim()?.name}" }
            assertTrue(foes.none { it.location == zanik.location }, "on top of her target:\n" + log.takeLast(4).joinToString("\n"))
            assertEquals(foes.size, foes.map { it.location }.toSet().size, "one on top of another:\n" + log.takeLast(4).joinToString("\n"))
            if (foes.any { it is MillGuard && it.properties.combatPulse.getVictim() === zanik }) turned = true
            if (s.nextShot != before) { shots++; if (foes.any { it.location.withinDistance(zanik.location, 1) && it.properties.combatPulse.getVictim() !== zanik && it == s.guards.firstOrNull { g -> g in foes } }) near++ }
        }
        assertTrue(shots >= 6, "$shots shots:\n" + log.joinToString("\n"))
        assertTrue(near == 0, "$near shots from arm's reach:\n" + log.joinToString("\n"))
        assertTrue(turned, "no guard turns on her"); assertTrue(zanik.skills.lifepoints in 1..40)
        assertTrue(fought.size >= 3, "only ${fought.size} of them fight:\n" + log.joinToString("\n"))
        assertTrue(p.sounds().containsAll(listOf(1081, 2500, 2498, 513)), "${p.sounds()}")
    }

    @Test fun sigmund_is_struck_with_his_guards_up_cries_out_and_vanishes_with_them() = fight("dttd-sigmund") { p, s ->
        val sig = s.sigmund!!
        assertEquals(listOf(390, 388, 4), listOf(sig.properties.attackAnimation.id, sig.properties.defenceAnimation.id, sig.properties.attackSpeed))
        assertEquals(listOf(45, 45, 24, 60), listOf(0, 2, 1, 3).map { sig.skills.getStaticLevel(it) })
        val lost = { 60 - sig.skills.lifepoints }
        p.attack(sig)
        var t = 0
        while (sig.id == DttdMill.SIGMUND_MELEE && lost() == 0 && t++ < 20) TestUtils.advanceTicks(1, false)
        assertEquals(0, lost(), "melee hurts him through his prayer"); assertTrue(s.guards.any { it.isActive })
        assertTrue(p.properties.combatPulse.getVictim() === sig, "the guards keep you off him, or her shots break your attack off")
        while (!sig.isInvisible && t++ < 80) { if (t > 24) core.api.impact(sig, 20); TestUtils.advanceTicks(1, false) }
        assertTrue(200 in p.sounds(), "no teleport: ${p.sounds()}"); assertFalse(512 in p.sounds(), "he dies")
        TestUtils.advanceTicks(10, false)
        assertEquals(DeathToTheDorgeshuun.MACHINE, DeathToTheDorgeshuun.stage(p))
        assertTrue(s.guards.none { it.isActive }, "his guards stay"); assertNull(s.sigmund)
        // nobody left to shoot: she follows again
        p.dialogueInterpreter.close(); p.interfaceManager.closeChatbox()
        Pathfinder.find(p, DttdMill.local(s, Location.create(2016, 5080, 0))).walk(p); TestUtils.advanceTicks(25, false)
        assertTrue(DttdZanik.current(p)!!.location.withinDistance(p.location, 2), "she does not follow")
    }

    @Test fun zaniks_bolt_makes_sigmund_cry_out_and_pray_against_missiles() = fight("dttd-bolt") { p, s ->
        s.guards.forEach { core.api.impact(it, 30) }
        val sig = s.sigmund!!; var t = 0
        while (sig.id != DttdMill.SIGMUND_VS_ZANIK && t++ < 30) TestUtils.advanceTicks(1, false)
        TestUtils.advanceTicks(10, false)
        assertEquals(DttdMill.SIGMUND_VS_ZANIK, sig.id); assertEquals(3, vb(p, DeathToTheDorgeshuun.VB_MILL_GUARDS))
        val lp = sig.skills.lifepoints
        p.attack(sig); t = 0
        while (sig.skills.lifepoints == lp && t++ < 60) TestUtils.advanceTicks(1, false)
        assertTrue(sig.skills.lifepoints < lp, "your blade does nothing to him"); assertTrue(513 in p.sounds(), "he makes no sound: ${p.sounds()}")
        // leave, and all of them stand there again
        DttdMill.cleanup(p); DttdMill.enter(p); TestUtils.advanceTicks(4, false)
        assertEquals(3, DttdMill.state(p)!!.guards.size); assertEquals(0, vb(p, DeathToTheDorgeshuun.VB_MILL_GUARDS)); assertEquals(60, DttdMill.state(p)!!.sigmund!!.skills.lifepoints)
    }

    private fun millTile(s: DttdMill.State, l: Location) = "${l.x - s.base.x + 1984},${l.y - s.base.y + 5056}"
}

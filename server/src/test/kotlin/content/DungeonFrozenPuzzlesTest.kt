package content

import TestUtils
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.daemonheim.DaemonheimBots
import content.minigame.dungeoneering.*
import core.api.inInventory
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * The rest of Frozen's puzzle rooms (wave 1 a): each one's door on stays shut until it is solved, and its solve path
 * (as the wiki has it, with our choices; README) opens it.
 */
class DungeonFrozenPuzzlesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    /**
     * A large complexity 6 floor (several puzzle rooms each) with a [puzzle] room that has an open room beyond, the
     * player in it, every skill 99 (boosted to 120, past any room's level), the floor's tools in hand; the door on is
     * tried, and must stay shut, before [body].
     */
    private fun withPuzzle(puzzle: Puzzle, companions: List<Player> = emptyList(), body: (Player, Dungeon, Int, PuzzleRoom) -> Unit) {
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-fz-${puzzle.name}-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                // their guards keep to a strong party's floors
                if (puzzle == Puzzle.RAMOKEE_FAMILIARS || puzzle == Puzzle.MERCENARY_LEADER) { for (s in 0 until 7) p.skills.setStaticLevel(s, 99); p.skills.updateCombatLevel() }
                val d = Dungeon(DungeonSettings(1, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                TestUtils.advanceTicks(2, false)
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == puzzle && d.layout.rooms.any { c -> open(d, it, c) } }
                    ?: continue
                for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 120) }
                p.skills.lifepoints = 990
                p.inventory.clear()
                for (tool in listOf("Novite pickaxe", "Novite hatchet", "Hammer", "Knife", "Fly fishing rod")) p.inventory.add(Item(Supplies.byName.getValue(tool)))
                companions.forEach(d::join)
                d.open(room)
                p.location = d.map.tile(room, 7, 2); TestUtils.advanceTicks(1, false)
                val (side, beyond) = onward(d, room)
                tryDoor(p, d, room, side)
                assertFalse(beyond in d.map.opened, "the door on opened before the puzzle was solved")
                val pz = d.puzzles.getValue(room)
                assertFalse(pz.solved)
                body(p, d, room, pz)
                assertTrue(pz.solved, "not solved")
                tryDoor(p, d, room, side)
                assertTrue(beyond in d.map.opened, "the door on stayed shut once solved")
                return
            } finally { companions.filter { dungeon?.players?.contains(it) == true }.forEach { dungeon?.leave(it, false) }; dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 put a ${puzzle.name} room with a room beyond it")
    }

    private fun open(d: Dungeon, room: Int, child: Int) = d.layout.parent[child] == room && d.layout.doors[child] == Door.Open

    private fun onward(d: Dungeon, room: Int): Pair<Side, Int> {
        val side = Side.values().first { val n = d.layout.neighbour(room, it); n >= 0 && n in d.layout.rooms && open(d, room, n) }
        return side to d.layout.neighbour(room, side)
    }

    private fun tryDoor(p: Player, d: Dungeon, room: Int, side: Side) {
        val door = core.api.getScenery(d.doorAt(room, side)) ?: fail("no door on room $room's $side")
        d.use(p, room, side, door)
    }

    /** The room's locs [id] (601's, or 634's). */
    private fun all(pz: PuzzleRoom, id: Int): List<Scenery> = pz.locs(id)
    private fun one(pz: PuzzleRoom, vararg ids: Int): Scenery = pz.locs(*ids).firstOrNull() ?: fail("no loc ${ids.toList()} in the room")
    private fun obj634(p: Player, id: Int) = inInventory(p, Dg.obj634(id))
    /** The tile before [s]'s south or west end, along its long side. */
    private fun before(s: Scenery) = if (s.sizeX >= s.sizeY) s.location.transform(-1, 0, 0) else s.location.transform(0, -1, 0)

    @Test fun monolith_kept_clear_of_shades_charges_and_solves() = withPuzzle(Puzzle.MONOLITH) { p, _, _, pz ->
        val m = pz as Monolith
        m.activate(p)
        assertTrue(m.charging)
        // an idle shade drains it
        var shadeSeen = false
        repeat(Monolith.FULL + 30) {
            if (m.solved) return@repeat
            if (m.monsters.any { m.alive(it) }) shadeSeen = true
            m.monsters.forEach { it.clear() }
            TestUtils.advanceTicks(1, false)
        }
        assertTrue(shadeSeen, "no shade came")
    }

    @Test fun collapsing_room_struts_mended_and_rocks_mined_clear_it() = withPuzzle(Puzzle.COLLAPSING_ROOM) { p, _, _, pz ->
        val r = pz as CollapsingRoom
        // a small rock mined with its struts down falls back
        val first = r.small.first()
        r.use(p, first, "destroy")
        TestUtils.advanceTicks(CollapsingRoom.FALL + 2, false)
        assertNotNull(RegionManager.getObject(first.location.x, first.location.y, first.location.z, first.id), "the rock didn't fall back")
        all(r, CollapsingRoom.STRUT).forEach { r.use(p, it, "repair") }
        assertTrue(all(r, CollapsingRoom.STRUT).isEmpty())
        for (s in r.locs(*(CollapsingRoom.SMALL + CollapsingRoom.LARGE).toIntArray())) r.use(p, s, "destroy")
        TestUtils.advanceTicks(CollapsingRoom.FALL + 2, false)
        assertTrue(r.locs(*CollapsingRoom.SMALL.toIntArray()).isEmpty(), "a held rock fell")
    }

    @Test fun ghosts_only_the_possessed_one_dies_and_all_three_solve_it() = withPuzzle(Puzzle.GHOSTS) { p, _, _, pz ->
        val g = pz as GhostsPuzzle
        assertEquals(3 + 1, g.monsters.size) // three and one a member
        // an agent reads which ghost the spirit is in, as a player sees its glow
        assertEquals(listOf(g.spirit!!.location.x, g.spirit!!.location.y), g.seen()!!["possessed"])
        while (!g.solved) {
            val s = g.spirit!!
            s.finalizeDeath(p)
            TestUtils.advanceTicks(1, false)
            if (!g.solved) assertNotEquals(s, g.spirit, "the spirit stayed with a dead ghost")
        }
    }

    @Test fun three_statues_carve_the_missing_weapon_and_arm_the_statue() = withPuzzle(Puzzle.THREE_STATUE_WEAPON) { p, _, _, pz ->
        val r = pz as ThreeStatueWeapon
        assertEquals(3, r.statues.size)
        p.inventory.add(Item(Dg.obj(StoneWeapons.CHISEL)))
        r.use(p, one(r, StoneWeapons.WALL), "mine")
        assertTrue(inInventory(p, Dg.obj(StoneWeapons.BLOCK)))
        StoneWeapons.carve(p, r.unarmed)
        assertTrue(inInventory(p, Dg.obj(StoneWeapons.WEAPONS[r.unarmed])))
        r.arm(p, r.statues[r.unarmed])
    }

    @Test fun ten_statues_armed_to_beat_their_foes_hold_and_the_wrong_lose_theirs() = withPuzzle(Puzzle.TEN_STATUE_WEAPON) { p, _, _, pz ->
        val r = pz as TenStatueWeapon
        assertEquals(5, r.armed.size); assertEquals(5, r.unarmed.size)
        for (c in 0 until 4) { p.inventory.add(Item(Dg.obj(StoneWeapons.WEAPONS[StoneWeapons.beats(r.weapons[c])]))); r.arm(p, c, StoneWeapons.beats(r.weapons[c])) }
        val wrong = (StoneWeapons.beats(r.weapons[4]) + 1) % 3
        p.inventory.add(Item(Dg.obj(StoneWeapons.WEAPONS[wrong]))); r.arm(p, 4, wrong)
        assertFalse(r.solved)
        assertEquals(-1, r.given[4])
        assertTrue((0 until 4).all { r.given[it] >= 0 })
        p.inventory.add(Item(Dg.obj(StoneWeapons.WEAPONS[StoneWeapons.beats(r.weapons[4])]))); r.arm(p, 4, StoneWeapons.beats(r.weapons[4]))
    }

    @Test fun companionsWaitForAPersonThenTakeDistinctPadsAndCopyVisibleEmotes() {
        val party = (1..2).map { TestUtils.getMockPlayer("dg-copy-$it", isBot = true) }
        try {
            withPuzzle(Puzzle.FOLLOW_THE_LEADER, party) { p, _, _, puzzle ->
                val r = puzzle as FollowTheLeader
                val bots = party.map { MinigameBot(it, BotProfile("DG", emptyMap(), 0, 0.5, Competence.NOVICE)) }
                party.forEach { it.location = p.location }
                assertNull(r.companionPad(party.first()))
                p.location = r.tile(6, 7)
                party.forEach { it.location = p.location }
                r.tick()
                assertNull(r.asked, "three players on one pad")
                val pads = party.map { requireNotNull(r.companionPad(it)) }
                assertEquals(2, pads.distinct().size)
                assertFalse(p.location in pads)
                party.forEachIndexed { i, bot -> bot.location = pads[i] }
                repeat(60) {
                    if (!r.solved) {
                        TestUtils.advanceTicks(1, false)
                        bots.forEach { assertTrue(DaemonheimBots.copyStatue(it, r)) }
                        r.prompt(p)?.let { r.emoted(p, it) }
                    }
                }
                assertTrue(r.solved)
            }
        } finally { party.forEach { it.close() } }
    }

    @Test fun follow_the_leader_three_copied_emotes_solve_it_and_a_wrong_one_hurts() = withPuzzle(Puzzle.FOLLOW_THE_LEADER) { p, _, _, pz ->
        val r = pz as FollowTheLeader
        assertEquals(1, r.active)
        p.location = r.tile(FollowTheLeader.PADS[0].first, FollowTheLeader.PADS[0].second)
        TestUtils.advanceTicks(2, false)
        val asked = r.asked ?: fail("the statue made no emote")
        val life = p.skills.lifepoints
        r.emoted(p, FollowTheLeader.EMOTES.first { it != asked })
        TestUtils.advanceTicks(2, false)
        assertTrue(p.skills.lifepoints < life)
        assertEquals(0, r.streak)
        repeat(FollowTheLeader.ROUNDS) {
            TestUtils.advanceTicks(2, false)
            r.emoted(p, r.asked ?: fail("no emote asked"))
        }
    }

    @Test fun lodestone_carried_over_the_gaps_past_the_sphere_unlocks() = withPuzzle(Puzzle.LODESTONE_POWER) { p, d, room, pz ->
        val r = pz as LodestonePower
        p.inventory.add(Item(Dg.obj(LodestonePower.CRYSTAL)))
        p.location = r.tile(4, 3); TestUtils.advanceTicks(1, false)
        fun gap(x: Int, y: Int) = RegionManager.getObject(r.tile(x, y).x, r.tile(x, y).y, r.tile(x, y).z, Dg.loc(LodestonePower.GAP)) ?: fail("no gap at ($x, $y)")
        // north, east, east, north: the jumper's own sphere comes on the far row, then steps one diagonal
        // toward them at each jump (wiki: it "moves only diagonally"); the next jump north lands where it comes, and
        // the jumper is blasted back to the start
        var was: Pair<Int, Int>? = null
        for ((gx, gy, to) in listOf(Triple(4, 4, 4 to 5), Triple(5, 5, 6 to 5), Triple(7, 5, 8 to 5), Triple(8, 6, 8 to 7))) {
            r.jump(p, gap(gx, gy))
            TestUtils.advanceTicks(5, false)
            assertEquals(r.tile(to.first, to.second), p.location, "jumped over ($gx, $gy)")
            val now = r.spheres.getValue(p.name).at
            assertNotEquals(to, now)
            was?.let { assertEquals(1, kotlin.math.abs(now.first - it.first)); assertEquals(1, kotlin.math.abs(now.second - it.second)) }
            was = now
        }
        assertNotNull(r.sphere)
        r.jump(p, gap(8, 8))
        TestUtils.advanceTicks(5, false)
        assertEquals(8 to 9, r.spheres.getValue(p.name).at)
        assertEquals(r.tile(LodestonePower.CRYSTAL_AT.first, LodestonePower.CRYSTAL_AT.second), p.location, "caught, back to the start")
        p.location = r.tile(7, 10)
        r.use(p, one(r, LodestonePower.LODESTONE), "unlock")
        one(r, LodestonePower.LIT)
    }

    @Test fun agility_maze_every_trap_passed_solves_it_and_opens_its_door() = withPuzzle(Puzzle.AGILITY_MAZE) { p, _, _, pz ->
        val r = pz as AgilityMaze
        // into the wires and the pendulum from outside them: a roll, passed at this level, and over to their far side and back
        for (t in AgilityMaze.TRAPS.take(2)) { val s = one(r, t); val l = s.location
            for ((a, b, c) in listOf(Triple(l.transform(0, -1, 0), l, l.transform(0, s.sizeY, 0)), Triple(l.transform(-1, 0, 0), l, l.transform(s.sizeX, 0, 0)))) {
                p.location = a; TestUtils.advanceTicks(1, false)
                assertFalse(r.step(p, a, b), "its tiles are fenced off: one is carried over")
                TestUtils.advanceTicks(5, false)
                assertTrue(p.location.getDistance(c) <= s.sizeX, "over ${s.name} from $a to $c, not ${p.location}")
            } }
        assertTrue(r.pass(p, AgilityMaze.TRAPS[2]))
        assertFalse(r.solved)
        r.use(p, one(r, AgilityMaze.GROOVES), "step-onto")
        assertTrue(r.solved)
        val door = one(r, AgilityMaze.DOOR)
        r.use(p, door, "open")
        assertTrue(r.locs(AgilityMaze.DOOR).isEmpty())
    }

    @Test fun hunter_ferret_trap_made_and_laid_and_the_ferret_caught() = withPuzzle(Puzzle.HUNTER_FERRET) { p, _, _, pz ->
        val r = pz as HunterFerret
        r.use(p, one(r, HunterFerret.BRANCHES), "chop")
        assertTrue(inInventory(p, Dg.obj(HunterFerret.LOGS)))
        r.makeTrap(p)
        p.location = r.tile(6, 6); TestUtils.advanceTicks(1, false)
        r.lay(p)
        one(r, HunterFerret.TRAP)
        // by hand: a third of tries
        var tries = 0
        while (!r.solved) { assertTrue(++tries < 60); p.skills.lifepoints = 990; r.catch(p) }
    }

    @Test fun magical_construct_carved_imbued_fitted_and_charged_clears_the_doors() = withPuzzle(Puzzle.MAGICAL_CONSTRUCT) { p, _, _, pz ->
        val r = pz as MagicalConstruct
        assertTrue(r.locs(MagicalConstruct.DOOR).isNotEmpty())
        p.inventory.add(Item(Dg.obj(StoneWeapons.CHISEL)))
        r.use(p, one(r, MagicalConstruct.CRATE), "take")
        r.carve(p, r.part)
        r.imbue(p, r.part)
        assertTrue(inInventory(p, Dg.obj(MagicalConstruct.IMBUED[r.part])))
        r.repair(p)
        assertTrue(r.repaired)
        r.charge(p)
        assertTrue(r.locs(MagicalConstruct.DOOR).isEmpty())
    }

    /** The climbing hook made from the room's heads (or crate) and stash: [heads] and [stash] are the locs that give them. */
    private fun hook(p: Player, r: HookRoom, heads: IntArray, stash: Int) {
        r.use(p, one(r, *heads), "take")
        r.use(p, one(r, stash), "take")
        assertTrue(obj634(p, HookRoom.BROKEN_HEAD) && obj634(p, HookRoom.MEATCORN))
        r.use(p, one(r, HookRoom.ANVIL), "smith")
        r.spin(p)
        assertTrue(obj634(p, HookRoom.HEAD) && obj634(p, HookRoom.ROPE))
        core.api.removeItem(p, Dg.obj634(HookRoom.HEAD)); core.api.removeItem(p, Dg.obj634(HookRoom.ROPE)); core.api.addItem(p, Dg.obj634(HookRoom.HOOK))
    }

    @Test fun grapple_tightrope_hook_made_and_thrown_lays_the_rope() = withPuzzle(Puzzle.GRAPPLE_TIGHTROPE) { p, _, _, pz ->
        val r = pz as GrappleTightrope
        hook(p, r, intArrayOf(HookRoom.HEADS), HookRoom.STASH)
        val chasm = one(r, GrappleTightrope.CHASM)
        r.use(p, chasm, "grapple")
        assertTrue(r.solved)
        val rope = one(r, GrappleTightrope.ROPE_LOC)
        // across it, end to end
        p.location = before(rope)
        val to = Crossing.across(p, rope)
        r.use(p, rope, "walk-the")
        TestUtils.advanceTicks(6, false)
        assertEquals(to, p.location)
    }

    @Test fun winch_bridge_hooked_and_wound_down() = withPuzzle(Puzzle.WINCH_BRIDGE) { p, _, _, pz ->
        val r = pz as WinchBridge
        hook(p, r, intArrayOf(HookRoom.CRATE, HookRoom.CRATE2), HookRoom.STASH_WINCH)
        r.use(p, one(r, WinchBridge.WINCH), "operate")
        assertFalse(r.solved)
        r.use(p, one(r, WinchBridge.BRIDGE), "grapple")
        r.use(p, one(r, WinchBridge.WINCH), "operate")
        one(r, WinchBridge.LOWERED)
    }

    @Test fun pondskaters_the_one_with_the_key_caught_solves_it() = withPuzzle(Puzzle.PONDSKATERS) { p, _, _, pz ->
        val r = pz as Pondskaters
        assertEquals(4, r.skaters.size)
        val life = p.skills.lifepoints
        p.location = r.skaters[1].location.transform(1, 0, 0) // caught from two tiles at most
        r.catch(p, r.skaters[1])
        assertFalse(r.solved)
        TestUtils.advanceTicks(2, false)
        assertTrue(p.skills.lifepoints < life)
        p.location = r.skaters[0].location.transform(1, 0, 0)
        r.catch(p, r.skaters[0])
        assertTrue(r.solved)
    }

    @Test fun unhappy_ghost_ring_returned_pot_and_pillar_mended_and_remains_blessed() = withPuzzle(Puzzle.UNHAPPY_GHOST) { p, _, _, pz ->
        val r = pz as UnhappyGhost
        core.api.addItem(p, Dg.obj634(UnhappyGhost.RING))
        r.use(p, one(r, UnhappyGhost.BOX), "fill")
        r.use(p, one(r, UnhappyGhost.POT), "repair")
        r.use(p, one(r, UnhappyGhost.PILLAR), "repair")
        r.use(p, one(r, UnhappyGhost.COFFIN), "unlock")
        assertFalse(r.solved)
        r.use(p, one(r, UnhappyGhost.COFFIN_OPEN), "bless-remains")
        assertEquals(UnhappyGhost.TASKS, r.done)
    }

    @Test fun plank_bridge_jumped_and_mended_with_planks() = withPuzzle(Puzzle.PLANK_BRIDGE) { p, _, _, pz ->
        val r = pz as PlankBridge
        val bridge = one(r, PlankBridge.BRIDGE)
        p.location = before(bridge)
        val to = Crossing.across(p, bridge)
        r.use(p, bridge, "jump")
        TestUtils.advanceTicks(4, false)
        assertEquals(to, p.location)
        r.use(p, one(r, PlankBridge.CRATE), "raid")
        assertEquals(PlankBridge.PLANKS, p.inventory.getAmount(Dg.obj634(PlankBridge.PLANK)))
        r.use(p, bridge, "repair")
        one(r, PlankBridge.REPAIRED)
    }

    @Test fun statue_bridge_statue_mended_and_pushed_onto_the_plate() = withPuzzle(Puzzle.STATUE_BRIDGE) { p, _, _, pz ->
        val r = pz as StatueBridge
        r.use(p, one(r, StatueBridge.ROCK), "mine")
        val broken = one(r, StatueBridge.BROKEN)
        r.use(p, broken, "repair")
        val statue = r.statue ?: fail("no statue")
        val plate = one(r, StatueBridge.PLATE).location
        val dx = plate.x - statue.location.x; val dy = plate.y - statue.location.y
        assertEquals(1, kotlin.math.abs(dx) + kotlin.math.abs(dy), "the plate isn't beside the statue")
        p.location = statue.location.transform(-dx, -dy, 0); TestUtils.advanceTicks(1, false)
        val bridge = one(r, StatueBridge.BRIDGE)
        r.push(p, statue)
        TestUtils.advanceTicks(2, false)
        assertEquals(plate, statue.location)
        assertEquals(0, RegionManager.getClippingFlag(bridge.location) and 0x100)
    }

    @Test fun return_the_flow_pillars_mended_and_rubble_mined_fill_the_fountain() = withPuzzle(Puzzle.RETURN_THE_FLOW) { p, _, _, pz ->
        val r = pz as ReturnTheFlow
        assertEquals(4, r.flows.size)
        var n = 0
        while (!r.solved) {
            assertTrue(++n < 20, "tasks left: ${r.tasks}")
            val s = r.locs(ReturnTheFlow.PILLAR_BROKEN, ReturnTheFlow.RUBBLE, ReturnTheFlow.RUBBLE_FLOW).first()
            r.use(p, s, "fix")
        }
        one(r, ReturnTheFlow.PEDESTAL_FLOW)
    }

    @Test fun mercenary_leader_killed_sends_his_men_away() = withPuzzle(Puzzle.MERCENARY_LEADER) { p, _, _, pz ->
        val r = pz as MercenaryLeader
        r.leader.finalizeDeath(p)
        TestUtils.advanceTicks(1, false)
        assertTrue(r.monsters.none { r.alive(it) })
    }

    @Test fun ramokee_familiars_all_four_killed_solve_it() = withPuzzle(Puzzle.RAMOKEE_FAMILIARS) { p, _, _, pz ->
        val r = pz as RamokeeFamiliars
        assertEquals(4, r.monsters.size)
        for (m in r.monsters.toList()) { assertFalse(r.solved); m.finalizeDeath(p); TestUtils.advanceTicks(1, false) }
    }

    @Test fun coloured_ferrets_flee_players_and_each_on_its_plate_solves_it() = withPuzzle(Puzzle.COLOURED_FERRETS) { p, _, _, pz ->
        val r = pz as ColouredFerrets
        assertEquals(5, r.ferrets.size)
        assertTrue(r.plates.none { it == (0 to 0) })
        // a ferret runs from a player beside it, where it has room
        val k = (0 until 5).firstOrNull { val (x, y) = r.at[it]; r.free(x - 1 to y) && r.free(x - 2 to y) && (x - 1 to y) !in r.at && (x - 2 to y) !in r.at }
        if (k != null) {
            val (x, y) = r.at[k]
            p.location = r.tile(x + 1, y)
            repeat(ColouredFerrets.WAIT + 1) { r.tick() } // it waits two ticks first
            assertEquals(x - 2 to y, r.at[k])
            p.location = r.tile(7, 2)
        }
        for (j in 0 until 5) r.go(j, r.plates[j])
        assertTrue(r.home.all { it })
    }

    // square 6 (cache 465's locs): each room's things are reached on foot from the way in

    /** [p] can walk to [n] (beside it, for a loc or an npc). */
    private fun reaches(p: Player, n: core.game.node.Node) = Pathfinder.find(p, n, false, Pathfinder.SMART).isSuccessful

    @Test fun keystone_bridge_rock_mined_carved_and_set() = withPuzzle(Puzzle.KEYSTONE_BRIDGE) { p, _, _, pz ->
        val r = pz as KeystoneBridge
        val rock = one(r, KeystoneBridge.ROCK)
        val bridge = one(r, KeystoneBridge.BRIDGE)
        assertTrue(reaches(p, rock), "the mining rock can't be reached")
        assertTrue(reaches(p, bridge), "the bridge can't be reached")
        r.use(p, bridge, "repair")
        assertEquals(bridge.id, core.api.getScenery(bridge.location)?.id, "the bridge mended without a keystone")
        r.use(p, rock, "mine")
        assertTrue(obj634(p, KeystoneBridge.ROCK_OBJ))
        r.carve(p)
        assertTrue(obj634(p, KeystoneBridge.KEYSTONE))
        r.use(p, bridge, "repair")
        one(r, KeystoneBridge.REPAIRED)
        assertEquals(0, RegionManager.getClippingFlag(bridge.location) and 0x200100, "the mended bridge can't be walked")
    }

    @Test fun poltergeist_herb_picked_consecrated_burnt_and_sarcophagus_opened() = withPuzzle(Puzzle.POLTERGEIST) { p, _, _, pz ->
        val r = pz as Poltergeist
        p.inventory.add(Item(Supplies.byName.getValue("Tinderbox")))
        assertTrue(reaches(p, one(r, Poltergeist.PATCH)), "the herb patch can't be reached")
        assertTrue(reaches(p, one(r, Poltergeist.SARCOPHAGUS)), "the sarcophagus can't be reached")
        val wrong = Poltergeist.Herb.values().first { it != r.herb }
        val life = p.skills.lifepoints
        r.take(p, wrong)
        assertTrue(p.skills.lifepoints < life, "a wrong herb didn't hurt")
        assertFalse(obj634(p, wrong.obj))
        // the patch asks which of its six herbs, in chatbox menus of five lines at most
        repeat(Poltergeist.HERBS_IN_PATCH) {
            val i = r.herb.ordinal
            r.use(p, one(r, Poltergeist.PATCH), "harvest")
            assertNotNull(p.dialogueInterpreter.dialogue, "the patch asked nothing")
            if (i >= 4) p.dialogueInterpreter.handle(232, 6) // More...
            p.dialogueInterpreter.handle(if (i >= 4) 228 else 234, i % 4 + 2)
        }
        assertEquals(Poltergeist.HERBS_IN_PATCH, p.inventory.getAmount(Dg.obj634(r.herb.obj)))
        repeat(Poltergeist.HERBS_IN_PATCH) { r.consecrate(p, Dg.obj634(r.herb.obj)) }
        r.use(p, one(r, Poltergeist.SARCOPHAGUS), "open")
        assertFalse(r.solved, "opened before the censers burnt")
        assertEquals(4, all(r, Poltergeist.CENSER).size)
        for (c in all(r, Poltergeist.CENSER)) r.fill(p, c)
        for (c in all(r, Poltergeist.CENSER_FULL)) r.use(p, c, "light")
        assertEquals(4, r.lit)
        assertFalse(r.ghost.isActive, "the poltergeist stayed")
        r.use(p, one(r, Poltergeist.SARCOPHAGUS), "open")
    }

    @Test fun flower_roots_flowers_of_the_big_ones_colour_chopped_to_reach_it() = withPuzzle(Puzzle.FLOWER_ROOTS) { p, _, _, pz ->
        val r = pz as FlowerRoots
        val small = r.plants.filter { it.kind != 0 }
        assertTrue(small.isNotEmpty(), "no small flowers")
        val off = small.firstOrNull { it.colour != r.big.colour }
        if (off != null) {
            val life = p.skills.lifepoints
            r.use(p, core.api.getScenery(off.at)!!, "chop")
            assertTrue(p.skills.lifepoints < life, "a flower of another colour didn't hurt")
        }
        for (pl in small) {
            var waited = 0
            while (pl.colour != r.big.colour) { TestUtils.advanceTicks(1, false); assertTrue(++waited < 200, "the colours never met") }
            r.use(p, core.api.getScenery(pl.at)!!, "chop")
            assertFalse(pl in r.plants, "not chopped")
        }
        val big = core.api.getScenery(r.big.at)!!
        assertTrue(reaches(p, big), "the big flower can't be reached with the small ones gone")
        r.use(p, big, "uproot")
        assertTrue(r.locs(*FlowerRoots.LEAVES).isEmpty(), "the leaves stayed")
    }

    @Test fun hoardstalker_shown_the_riddle_item_from_the_side_rooms() = withPuzzle(Puzzle.HOARDSTALKER) { p, _, _, pz ->
        val r = pz as Hoardstalker
        assertTrue(reaches(p, r.stalker), "the hoardstalker can't be reached")
        val points = p.skills.getLevel(Skills.SUMMONING)
        r.ask(p)
        assertEquals(points - Hoardstalker.POINTS, p.skills.getLevel(Skills.SUMMONING))
        val wrong = Hoardstalker.ANSWERS.first { a -> r.riddle.objs.none { Dg.obj(it) == a } }
        p.inventory.add(Item(wrong))
        val life = p.skills.lifepoints
        repeat(20) { if (p.skills.lifepoints == life) r.show(p, wrong) }
        assertTrue(p.skills.lifepoints < life, "a wrong item didn't hurt")
        assertFalse(r.solved)
        val doors = all(r, Hoardstalker.LOCKED_DOOR)
        assertEquals(3, doors.size)
        for (d in doors) { assertTrue(reaches(p, d), "a locked door can't be reached"); r.use(p, d, "open") }
        assertEquals(3, all(r, Hoardstalker.OPEN_DOOR).size)
        val item = Dg.obj(r.riddle.objs[0])
        p.inventory.remove(Item(item, p.inventory.getAmount(item)))
        when (r.riddle.where) {
            Hoardstalker.Where.TABLE, Hoardstalker.Where.FLOOR -> {
                val (x, y) = if (r.riddle.where == Hoardstalker.Where.TABLE) Hoardstalker.TABLE_AT else Hoardstalker.FLOOR_AT
                val g = core.game.node.item.GroundItemManager.get(item, r.tile(x, y), null) ?: fail("the item isn't on its tile")
                assertTrue(reaches(p, g), "the item can't be reached")
                p.inventory.add(Item(item))
            }
            Hoardstalker.Where.CHEST -> {
                val chest = one(r, Hoardstalker.CHEST)
                assertTrue(reaches(p, chest), "the chest can't be reached")
                r.use(p, chest, "search")
            }
            Hoardstalker.Where.BARREL -> {
                val barrels = all(r, Hoardstalker.FOOD_BARREL)
                barrels.forEach { assertTrue(reaches(p, it), "a food barrel can't be reached") }
                barrels.forEach { r.use(p, it, "search") }
            }
        }
        assertTrue(inInventory(p, item), "the riddle's item wasn't found")
        r.show(p, item)
    }
}

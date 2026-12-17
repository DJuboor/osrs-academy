package content

import TestUtils
import content.data.Quests
import content.quest.eyesofglouphrie.*
import core.api.inInventory
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Eyes of Glouphrie: the start, the glue, the repair, the disc puzzle and its answer, the spies, the crystal saw. */
class EyesOfGlouphrieTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(EyesOfGlouphrie())
            EyesListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_EYES_OF_GLOUPHRIE), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun use(p: Player, a: Int, b: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(a)), p.inventory.getItem(Item(b)), IntType.ITEM, p)
    }

    @Test
    fun brimstail_starts_the_quest_at_the_helpers_first_stage() {
        TestUtils.getMockPlayer("eyes-start").use { p ->
            // Brimstail asks for The Grand Tree, 5 Construction and 46 Magic
            done(p, Quests.THE_GRAND_TREE)
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 5); p.skills.setStaticLevel(Skills.MAGIC, 46)
            startQuest(p, Quests.THE_EYES_OF_GLOUPHRIE)
            assertEquals(EyesOfGlouphrie.STARTED, EyesOfGlouphrie.stage(p))
        }
    }

    @Test
    fun ground_mud_rune_and_sap_make_magic_glue() {
        TestUtils.getMockPlayer("eyes-glue").use { p ->
            p.inventory.add(Item(EyesOfGlouphrie.GROUND_MUD), Item(Items.BUCKET_OF_SAP_4687))
            use(p, EyesOfGlouphrie.GROUND_MUD, Items.BUCKET_OF_SAP_4687)
            assertTrue(inInventory(p, EyesOfGlouphrie.MAGIC_GLUE))
            assertFalse(inInventory(p, Items.BUCKET_OF_SAP_4687))
        }
    }

    @Test
    fun the_damage_seen_then_glue_logs_and_tools_repair_the_machine() {
        TestUtils.getMockPlayer("eyes-repair").use { p ->
            stage(p, EyesOfGlouphrie.ASSESS_DAMAGE)
            assertTrue(EyesListeners.repair(p))
            assertEquals(EyesOfGlouphrie.INSPECTED, EyesOfGlouphrie.stage(p))
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 5)
            p.inventory.add(Item(EyesOfGlouphrie.MAGIC_GLUE), Item(Items.OAK_LOGS_1521), Item(Items.MAPLE_LOGS_1517),
                Item(Items.SAW_8794), Item(Items.HAMMER_2347))
            EyesListeners.repair(p)
            TestUtils.advanceTicks(5, false)
            assertEquals(EyesOfGlouphrie.REPAIRED, EyesOfGlouphrie.stage(p))
            assertFalse(inInventory(p, EyesOfGlouphrie.MAGIC_GLUE))
        }
    }

    @Test
    fun a_disc_is_worth_its_colour_times_its_sides() {
        assertEquals(1, OaknockMachine.value(Items.RED_CIRCLE_9597))
        assertEquals(35, OaknockMachine.value(EyesOfGlouphrie.VIOLET_PENTAGON))
        assertEquals(4, OaknockMachine.value(EyesOfGlouphrie.RED_SQUARE))
        assertEquals(9, OaknockMachine.value(EyesOfGlouphrie.YELLOW_TRIANGLE))
        assertTrue(OaknockMachine.BRIMSTAIL_DISCS.none { OaknockMachine.value(it) == 1 || (it - OaknockMachine.FIRST_DISC) / 4 == 0 })
    }

    @Test
    fun the_answer_the_server_gives_opens_the_lock_and_starts_the_machine() {
        TestUtils.getMockPlayer("eyes-puzzle").use { p ->
            stage(p, EyesOfGlouphrie.GOT_DISCS)
            val t = OaknockMachine.targets(p)
            p.inventory.add(Item(OaknockMachine.discsOfValue(t[0]).first()))
            val clicks = OaknockMachine.puzzleClicks(p)
            assertNotNull(clicks)
            OaknockMachine.select(p, p.inventory.toArray().indexOfFirst { it != null && OaknockMachine.isDisc(it.id) })
            OaknockMachine.lockInsert(p)
            OaknockMachine.lockUnlock(p)
            assertEquals(EyesOfGlouphrie.UNLOCKED, EyesOfGlouphrie.stage(p))

            // give exactly a solution's discs, then play the clicks the helper lists
            p.inventory.clear()
            val single = OaknockMachine.SINGLE_VALUES
            fun split(sum: Int, n: Int): List<Int>? {
                if (n == 1) return if (sum in single) listOf(sum) else null
                for (v in single) if (v < sum) split(sum - v, n - 1)?.let { return listOf(v) + it }
                return null
            }
            val want = listOf(split(t[1], 1)!!, split(t[2], 2)!!, split(t[3], 3)!!).flatten()
            want.forEach { p.inventory.add(Item(OaknockMachine.discsOfValue(it).first())) }
            val plan = OaknockMachine.assignment(want.map { OaknockMachine.discsOfValue(it).first() }, t, IntArray(6) { -1 })
            assertNotNull(plan)
            for (g in 0 until 3) for (d in plan!![g]) {
                OaknockMachine.select(p, p.inventory.toArray().indexOfFirst { it != null && it.id == d })
                OaknockMachine.opInsert(p, g)
            }
            assertTrue(OaknockMachine.solved(p))
        }
    }

    @Test
    fun brimstail_owes_more_discs_to_a_player_whose_discs_cannot_cover_the_machine() {
        TestUtils.getMockPlayer("eyes-short").use { p ->
            stage(p, EyesOfGlouphrie.UNLOCKED)
            p.inventory.clear()
            core.api.setAttribute(p, EyesOfGlouphrie.ATTR_TARGETS, "15,30,7,35")
            core.api.setAttribute(p, EyesOfGlouphrie.ATTR_EXTRA_DISCS, true) // his one set is given
            for (v in listOf(30, 35)) p.inventory.add(Item(OaknockMachine.discsOfValue(v).first()))
            assertTrue(EyesOfGlouphrie.owedDiscs(p), "65 of the 72 the machine asks")
            assertEquals("Brimstail", OaknockMachine.puzzleClicks(p)!!.last()["npc"])
            p.inventory.add(Item(OaknockMachine.discsOfValue(7).first()))
            assertFalse(EyesOfGlouphrie.owedDiscs(p), "72 is enough: the exchanger does the rest")
        }
    }

    @Test
    fun following_the_exchangers_advice_fills_the_machine_in_a_few_swaps() {
        val values = OaknockMachine.SINGLE_VALUES
        repeat(60) {
            val t = intArrayOf(0, values.random(), generateSequence { values.random() + values.random() }.first { it <= 63 },
                generateSequence { values.random() + values.random() + values.random() }.first { it <= 63 })
            var have = List(6) { OaknockMachine.BRIMSTAIL_DISCS.random() }
            while (have.sumOf { OaknockMachine.value(it) } < t.sum()) have = have + OaknockMachine.BRIMSTAIL_DISCS.random()
            var swaps = 0
            while (null in OaknockMachine.groups(have, t) && swaps < 200) {
                val give = OaknockMachine.give(have, t)
                val into = give.map { have[it] }
                have = have.filterIndexed { i, _ -> i !in give } + OaknockMachine.offer(into.sumOf { OaknockMachine.value(it) }, into)
                swaps++
            }
            assertTrue(swaps < 200, "never filled: ${t.toList()} from ${have.map { OaknockMachine.value(it) }}")
        }
    }

    @Test
    fun without_the_locks_value_the_answer_feeds_the_exchanger_discs_that_sum_to_it() {
        // round 4 stopped at the lock: the player's discs held no value of the lock's, and the answer was only a note
        TestUtils.getMockPlayer("eyes-exchange").use { p ->
            stage(p, EyesOfGlouphrie.GOT_DISCS)
            p.inventory.clear()
            core.api.setAttribute(p, EyesOfGlouphrie.ATTR_TARGETS, "15,15,30,45") // the run's lock: 15
            val t = OaknockMachine.targets(p)
            val values = OaknockMachine.SINGLE_VALUES
            val (a, b) = values.flatMap { x -> values.map { y -> x to y } }.first { (x, y) -> x + y == t[0] && x != t[0] && y != t[0] && x != y }
            p.inventory.add(Item(OaknockMachine.discsOfValue(a).first()))
            p.inventory.add(Item(OaknockMachine.discsOfValue(b).first()))
            val clicks = OaknockMachine.puzzleClicks(p)!!
            assertTrue(clicks.any { it["object"] == "Oaknock's exchanger" && it["option"] == "Use" }, "$clicks")
            assertEquals(2, clicks.count { it["interface"] == OaknockMachine.EXCHANGER && it["component"] == OaknockMachine.EX_INSERT[0] }, "$clicks")
            assertEquals(setOf(0, 1), clicks.filter { it["interface"] == OaknockMachine.SIDE }.map { it["slot"] }.toSet(), "$clicks")
            assertEquals(OaknockMachine.EX_OPERATE, clicks.last()["component"], "$clicks")
        }
    }

    @Test
    fun without_the_machines_sums_the_answer_feeds_the_exchanger_for_a_missing_disc() {
        // the post-ship run stopped at Operate: one disc worth 12, two worth 44, three worth 38, and only a note
        TestUtils.getMockPlayer("eyes-operate").use { p ->
            stage(p, EyesOfGlouphrie.UNLOCKED)
            p.inventory.clear()
            core.api.setAttribute(p, EyesOfGlouphrie.ATTR_TARGETS, "15,12,44,38")
            // two discs, neither worth 12, that the exchanger can turn into one worth 12, and the two other groups filled
            for (d in listOf(35, 9, 35, 2, 1)) p.inventory.add(Item(OaknockMachine.discsOfValue(d).first()))
            val v = OaknockMachine.SINGLE_VALUES.filter { it != 12 }
            val (a, b) = v.flatMap { x -> v.map { y -> x to y } }.first { (x, y) -> x != y && x + y == 12 }
            listOf(a, b).forEach { p.inventory.add(Item(OaknockMachine.discsOfValue(it).first())) }
            val clicks = OaknockMachine.puzzleClicks(p)!!
            assertTrue(clicks.any { it["object"] == "Oaknock's exchanger" && it["option"] == "Use" }, "$clicks")
            assertEquals(OaknockMachine.EX_OPERATE, clicks.last()["component"], "$clicks")
        }
    }

    @Test
    fun every_spy_stands_where_a_sword_reaches_it() {
        for (t in EyesOfGlouphrie.CREATURE_TILES) {
            core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(t.regionId))
            val beside = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).map { (dx, dy) -> t.transform(dx, dy, 0) }
            assertTrue(beside.any { core.game.world.map.RegionManager.isTeleportPermitted(it) }, "a tile to stand on beside $t")
        }
    }

    @Test
    fun a_spy_can_be_attacked_once_it_shows_its_true_form() {
        // the spawned NPC only stands for its two forms, and has no options of its own: the form the player sees says
        TestUtils.getMockPlayer("eyes-attack").use { p ->
            val spy = NPC.create(EyesOfGlouphrie.CREATURES[0], EyesOfGlouphrie.CREATURE_TILES[0])
            try {
                spy.init()
                stage(p, EyesOfGlouphrie.STARTED); EyesOfGlouphrie.refresh(p)
                assertFalse(spy.isAttackable(p, CombatStyle.MELEE, false), "a cute creature")
                stage(p, EyesOfGlouphrie.TOLD_KING); EyesOfGlouphrie.refresh(p)
                assertTrue(spy.isAttackable(p, CombatStyle.MELEE, false), "an evil creature")
            } finally { spy.clear() }
        }
    }

    @Test
    fun six_spies_dead_send_the_player_to_the_king() {
        TestUtils.getMockPlayer("eyes-spies").use { p ->
            stage(p, EyesOfGlouphrie.TOLD_KING)
            for (i in 0 until 5) EyesOfGlouphrie.creatureKilled(p, i)
            assertEquals(5, EyesOfGlouphrie.killedCount(p))
            assertEquals(EyesOfGlouphrie.TOLD_KING, EyesOfGlouphrie.stage(p))
            EyesOfGlouphrie.creatureKilled(p, 5)
            assertEquals(EyesOfGlouphrie.ALL_KILLED, EyesOfGlouphrie.stage(p))
        }
    }

    @Test
    fun the_crystal_saw_adds_three_levels_only_for_saw_builds() {
        TestUtils.getMockPlayer("eyes-saw").use { p ->
            p.inventory.add(Item(EyesOfGlouphrie.CRYSTAL_SAW))
            core.api.setAttribute(p, EyesOfGlouphrie.ATTR_SAW, CrystalSaw.CHARGES)
            assertEquals(3, CrystalSaw.bonus(p, intArrayOf(Items.HAMMER_2347, Items.SAW_8794)))
            assertEquals(0, CrystalSaw.bonus(p, intArrayOf(Items.WATERING_CAN8_5340)))
            assertTrue(CrystalSaw.stands(p, Items.SAW_8794))
        }
    }

    @Test
    fun the_quest_is_built() {
        assertFalse(content.quest.UnbuiltQuests.START.containsKey(Quests.THE_EYES_OF_GLOUPHRIE))
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("eyesofglouph-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.eyesofglouphrie.BrimstailDialogue() }, "illusion" to "whoknows"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.eyesofglouphrie.HazelmereEyesDialogue() }, "again" to "spell"))
        }
    }

    /** The singing bowl sits in a pit the map gives no way into: the bowl is used from the pit's rim, which the cave's floor reaches. */
    @Test
    fun the_singing_bowl_is_used_from_the_rim_of_its_pit() {
        TestUtils.getMockPlayer("eyes-bowl").use { p ->
            p.location = EyesOfGlouphrie.INSIDE
            val bowl = core.game.world.map.RegionManager.getObject(core.game.world.map.Location.create(2388, 9813, 0))!!
            assertEquals(EyesOfGlouphrie.BOWL, bowl.id)
            val rim = InteractionListeners.getOverride(IntType.SCENERY.ordinal, bowl.id)?.invoke(p, bowl)
            assertNotNull(rim)
            assertTrue(core.game.world.map.path.Pathfinder.find(p, rim!!).let { it.isSuccessful && !it.isMoveNear })
        }
    }
}

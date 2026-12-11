package content

import TestUtils
import content.data.Quests
import content.quest.slugmenace.FragmentPuzzle
import content.quest.slugmenace.SlugMenace
import content.quest.slugmenace.SlugMenaceListeners
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Slug Menace: its varbit, the false wall, the Mayor's desk, the torn page and the proselyte gate. */
class SlugMenaceTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SlugMenace())
            SlugMenaceListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_SLUG_MENACE), stage)

    /** The option's handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun click(p: Player, scenery: Scenery, option: String) {
        InteractionListeners.get(scenery.id, IntType.SCENERY.ordinal, option)!!.invoke(p, scenery)
    }

    @Test
    fun the_shrine_sides_wall_is_pushed_from_the_tile_the_wall_lets_you_in_on() {
        // round 4: from inside the shrine the wall at 2320,5104 answered "I can't reach that" from every tile
        SlugMenaceListeners().defineDestinationOverrides()
        TestUtils.getMockPlayer("slug-shrine-wall").use { p ->
            val wall = Scenery(SlugMenaceListeners.WALL_PUSH, Location(2320, 5104, 0))
            val dest = InteractionListeners.getOverride(IntType.SCENERY.ordinal, wall.id, "push")?.invoke(p, wall)
            assertEquals(SlugMenaceListeners.INTO_SHRINE, dest)
        }
    }

    @Test
    fun the_quest_varbit_carries_the_stage_and_fourteen_when_done() {
        TestUtils.getMockPlayer("slug-varbit").use { p ->
            for (q in arrayOf(Quests.WANTED, Quests.SEA_SLUG)) p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
            for (skill in intArrayOf(Skills.CRAFTING, Skills.RUNECRAFTING, Skills.SLAYER, Skills.THIEVING)) p.skills.setStaticLevel(skill, 30)
            startQuest(p, Quests.THE_SLUG_MENACE)
            assertEquals(SlugMenace.STARTED, getVarbit(p, SlugMenace.VARBIT))
            finishQuest(p, Quests.THE_SLUG_MENACE)
            assertEquals(SlugMenace.VARBIT_COMPLETE, getVarbit(p, SlugMenace.VARBIT))
        }
    }

    @Test
    fun the_false_wall_opens_only_once_the_shrine_is_to_be_searched() {
        TestUtils.getMockPlayer("slug-wall").use { p ->
            val wall = Scenery(SlugMenaceListeners.FALSE_WALL, Location(2701, 9688, 0))
            stage(p, SlugMenace.MET_ONIALL)
            click(p, wall, "push")
            assertEquals(0, getVarbit(p, SlugMenace.VB_DOORBIT))
            stage(p, SlugMenace.SEARCH_SHRINE)
            click(p, wall, "push")
            assertEquals(1, getVarbit(p, SlugMenace.VB_DOORBIT))
        }
    }

    @Test
    fun the_mayors_desk_gives_page_one_once() {
        TestUtils.getMockPlayer("slug-desk").use { p ->
            val desk = Scenery(SlugMenaceListeners.MAYORS_DESK, Location(2708, 3294, 0))
            stage(p, SlugMenace.FIND_PAGES)
            click(p, desk, "search")
            click(p, desk, "search")
            assertEquals(1, p.inventory.getAmount(SlugMenace.PAGE_1))
        }
    }

    @Test
    fun following_the_puzzle_hint_mends_the_page() {
        TestUtils.getMockPlayer("slug-puzzle").use { p ->
            stage(p, SlugMenace.HAVE_GLUE)
            for (f in SlugMenace.FRAGMENTS) p.inventory.add(Item(f))
            p.inventory.add(Item(SlugMenace.SLUG_GLUE))
            var presses = 0
            while (getVarbit(p, SlugMenace.VB_FIXED_PAGE) == 0 && presses++ < 200) {
                val button = FragmentPuzzle.puzzleClicks(p)!!.first()["component"] as Int
                FragmentPuzzle.click(p, button)
            }
            assertEquals(1, getVarbit(p, SlugMenace.VB_FIXED_PAGE))
            assertTrue(inInventory(p, SlugMenace.PAGE_3))
            assertFalse(inInventory(p, SlugMenace.SLUG_GLUE))
        }
    }

    @Test
    fun proselyte_armour_needs_the_quest() {
        TestUtils.getMockPlayer("slug-new").use { p ->
            assertFalse(SlugMenace.proselyteAllowed(p))
            finishQuest(p, Quests.THE_SLUG_MENACE)
            assertTrue(SlugMenace.proselyteAllowed(p))
        }
    }

    /** Jorral's Talk-to belongs to Making History's listener: with the door scanned it is Slug Menace's talk he gives. */
    @Test
    fun jorral_reads_the_door_transcription_without_making_history() {
        // round 4: he answered "you're not experienced enough to help me!" to an account without Priest in Peril
        content.quest.makinghistory.MakingHistoryListeners().defineListeners()
        TestUtils.getMockPlayer("slug-jorral").use { p ->
            stage(p, SlugMenace.DOOR_SCANNED)
            core.api.setVarbit(p, SlugMenace.VB_HAVESLUG, 1)
            val jorral = core.game.node.entity.npc.NPC(SlugMenace.JORRAL, Location(2437, 3347, 0))
            InteractionListeners.get(SlugMenace.JORRAL, IntType.NPC.ordinal, "talk-to")!!.invoke(p, jorral)
            val file = p.dialogueInterpreter.dialogue?.file
            assertTrue(file is content.quest.slugmenace.JorralSlugDialogue, "$file")
        }
    }

    /** The dead sea slug lies where the shrine's path reaches: on its old tile "I can't reach that" stopped the quest. */
    @Test
    fun theDeadSeaSlugCanBeReachedFromTheShrine() {
        val spawns = org.json.simple.parser.JSONParser().parse(java.io.FileReader(java.io.File(core.ServerConstants.CONFIG_PATH, "ground_spawns.json"))) as org.json.simple.JSONArray
        val (x, y) = spawns.map { it as org.json.simple.JSONObject }.first { it["item_id"].toString() == SlugMenace.DEAD_SLUG.toString() }["loc_data"]
            .toString().trim('{', '}', '-').split(",").let { it[1].toInt() to it[2].toInt() }
        TestUtils.getMockPlayer("slug-dead-slug").use { p ->
            p.location = SlugMenaceListeners.INTO_SHRINE
            assertTrue(core.game.world.map.path.Pathfinder.find(p, Location(x, y, 0)).let { it.isSuccessful && !it.isMoveNear }, "$x,$y")
        }
    }
}

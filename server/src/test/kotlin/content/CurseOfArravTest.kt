package content

import TestUtils
import content.data.Quests
import content.quest.curseofarrav.*
import content.quest.curseofarrav.ArravIds as I
import content.quest.curseofarrav.CurseOfArrav.Companion as Q
import core.api.getAttribute
import core.api.getVarbit
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Curse of Arrav played from Ali's first talk to the quest's end: the fight to three quarters, the tapestry, the
 * plans, Senliten's jar and its filling, Hartwin's base door, the sewers, the pipe past the patrol, the chest, tables and
 * keypad, the grapple over the fire rays and the heart, and Ali's last talk. The squares' locs stand where the code
 * looks for them.
 */
class CurseOfArravTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(CurseOfArrav())
            ArravListeners().defineListeners()
        }
    }

    private fun stage(p: Player, s: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_CURSE_OF_ARRAV), s)

    /** Clicks through whatever dialogue is open, taking the first option of any menu. */
    private fun through(p: Player) {
        repeat(80) {
            if (p.dialogueInterpreter.dialogue == null) return
            p.dialogueInterpreter.handle(0, 1)
            TestUtils.advanceTicks(1, false)
        }
    }

    private fun scenery(p: Player, id: Int, option: String, at: Location) {
        // the handler itself, as on arrival: the walk there is the pathfinder's, and the loc test holds the tiles
        p.setAttribute("interact:option", option.lowercase())
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, at))
        TestUtils.advanceTicks(5, false)
        through(p)
    }

    @Test
    fun ali_ends_the_quest_for_a_player_who_walked_off_after_handing_him_the_heart() {
        TestUtils.getMockPlayer("arrav-heart").use { p ->
            stage(p, CurseOfArrav.HEART)
            p.inventory.add(core.game.node.item.Item(I.HEART_JAR))
            val ali = core.game.node.entity.npc.NPC(I.ALI_NARDAH)
            assertTrue(ArravTalk.answer(p, ali))
            repeat(60) { if (p.inventory.containsAtLeastOneItem(I.HEART_JAR) && p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 2) }
            assertFalse(p.inventory.containsAtLeastOneItem(I.HEART_JAR))
            p.dialogueInterpreter.close()
            assertTrue(ArravTalk.answer(p, ali))
            through(p)
            assertEquals(100, p.questRepository.getStage(Quests.THE_CURSE_OF_ARRAV))
        }
    }

    private fun useOn(p: Player, used: Int, with: Int) {
        InteractionListeners.run(Item(used), p.inventory[p.inventory.getSlot(Item(with))], IntType.ITEM, p)
        TestUtils.advanceTicks(1, false)
    }

    @Test
    fun every_section_the_quest_names_is_in_the_transcript() {
        val src = java.io.File("src/main/content/quest/curseofarrav").listFiles()!!.joinToString("\n") { it.readText() }
        val keys = Regex("\"((?:Confronting Arrav|Talking to|Returning to Nardah|Devising a Plan|Navigating the base|Mission complete)[^\"\$]*)\"")
            .findAll(src).map { it.groupValues[1] }.toSet()
        val missing = keys.filter { ArravTalk.BOOK[it] == null }
        assertTrue(missing.isEmpty(), "sections not in the transcript: $missing")
        for (t in listOf("Stone tablet", "Granite tablet", "Slate tablet", "Shale tablet", "Notes (a-j)", "Notes (k-z)")) {
            assertTrue(MahjarratBooks.TEXT[t].orEmpty().isNotEmpty(), t)
        }
    }

    @Test
    fun the_squares_locs_stand_where_the_quest_looks_for_them() {
        val at = mapOf(
            I.TUNNEL_EXIT to Location.create(2755, 10258, 0), I.TUNNEL_STAIRS to Location.create(2812, 10263, 0),
            I.NOTES_BOOKCASE to Location.create(2810, 10259, 0), I.FORT_STAIRS_DOWN to Location.create(2839, 3855, 0),
            I.TAPESTRY to Location.create(2836, 3849, 0), I.KITCHEN_PIPE to Location.create(3289, 10038, 0),
            I.CORRIDOR_PIPE to Location.create(3286, 10019, 0), I.KEYPAD to Location.create(3292, 10024, 0),
            I.CHEST to Location.create(3289, 10005, 0), I.STRIPS_TABLE to Location.create(3290, 10007, 0),
            I.NOTES_TABLE to Location.create(3287, 10007, 0), I.PIPE_WEST to Location.create(3295, 10022, 0),
            I.PIPE_EAST to Location.create(3301, 10022, 0), I.HEART_PEDESTAL to Location.create(3303, 10022, 0),
            I.SEWER_IN_PIPE to Location.create(3357, 10033, 0), I.SEWER_END_PIPE to Location.create(3357, 10013, 0),
            I.CAGE to Location.create(3350, 10017, 0), I.EXIT_DOOR to Location.create(3269, 10008, 0),
        )
        val wrong = at.filter { (id, l) -> RegionManager.getObject(l)?.id != id }.map { (id, l) -> "$id at $l: ${RegionManager.getObject(l)?.id}" }
        assertTrue(wrong.isEmpty(), "$wrong")
    }

    @Test
    fun the_quest_from_ali_to_the_heart() {
        TestUtils.getMockPlayer("coa-run").use { p ->
            for (s in intArrayOf(Skills.THIEVING, Skills.AGILITY, Skills.RANGE, Skills.STRENGTH, Skills.MINING)) p.skills.setStaticLevel(s, 70)
            p.questRepository.getQuest(Quests.THE_CURSE_OF_ARRAV).start(p)
            assertEquals(Q.STARTED, Q.stage(p))

            // Arrav fights until three quarters of his life are gone, speaks and is called away
            val arrav = NPC.create(I.ARRAV_TALK, I.ARRAV_SPOT).also { it.init() }
            p.location = I.FORT_ARRIVAL
            ArravFight.begin(p, arrav)
            assertEquals(I.ARRAV_FIGHT, arrav.id)
            arrav.skills.lifepoints = arrav.skills.maximumLifepoints * 3 / 4
            ArravFight.stop(arrav, p)
            through(p)
            assertEquals(Q.ARRAV_FREED, Q.stage(p))
            assertEquals(I.ARRAV_TALK, arrav.id)

            p.location = Location.create(2837, 3849, 0) // in the tapestry's room: the hall's door (2841,3851) is shut
            scenery(p, I.TAPESTRY, "search", Location.create(2836, 3849, 0))
            assertTrue(p.inventory.contains(I.BASE_PLANS, 1) && p.inventory.contains(I.BASE_KEY, 1))
            assertEquals(Q.PLANS, Q.stage(p))

            // Ali reads the plans (the cutscene's end), then Senliten gives the jar
            ArravTalk.afterPlans(p, null)
            through(p)
            assertEquals(Q.SHOWN_PLANS, Q.stage(p))
            assertTrue(ArravTalk.answer(p, NPC(I.SENLITEN_MIN)))
            through(p)
            assertTrue(p.inventory.contains(I.EMPTY_JAR, 1))
            assertEquals(Q.JAR, Q.stage(p))

            p.inventory.add(Item(I.SACRED_OIL[0]), Item(I.DWELLBERRIES, 3), Item(I.RING_OF_LIFE))
            useOn(p, I.SACRED_OIL[0], I.EMPTY_JAR)
            useOn(p, I.DWELLBERRIES, I.OIL_JAR)
            useOn(p, I.RING_OF_LIFE, I.OIL_BERRIES_JAR)
            assertTrue(p.inventory.contains(I.FULL_JAR, 1))
            assertTrue(p.inventory.contains(I.SACRED_OIL[1], 1))
            assertTrue(ArravTalk.answer(p, NPC(I.ALI_NARDAH)))
            through(p)
            assertEquals(Q.PLAN, Q.stage(p))

            // the base: Defender of Varrock's door with the key, the sewers in insulated boots
            assertTrue(ArravTalk.baseDoor(p))
            TestUtils.advanceTicks(2, false)
            assertEquals(I.INNER_ENTRY, p.location)
            Heist.throughPipe(p)
            TestUtils.advanceTicks(2, false)
            assertTrue(Heist.inWindow(p))

            scenery(p, I.CHEST, "pick-lock", Location.create(3289, 10005, 0))
            scenery(p, I.STRIPS_TABLE, "search", Location.create(3290, 10007, 0))
            scenery(p, I.NOTES_TABLE, "search", Location.create(3287, 10007, 0))
            assertTrue(p.inventory.contains(I.CODE_KEY, 1) && p.inventory.contains(I.DECODER_STRIPS, 1) && p.inventory.contains(I.NOTES_KZ, 1))

            // the code the strips give for the key's letters opens the vault
            val digits = Heist.letters(p).mapIndexed { n, c -> Heist.digit(p, n, c) }.joinToString("")
            Heist.keypad(p)
            getAttribute<((Any) -> Any?)?>(p, "runscript", null)!!.invoke(digits.toInt())
            assertTrue(getAttribute(p, Heist.OPEN, false))

            p.location = I.GRAPPLE_WEST
            p.equipment.replace(Item(I.MITH_GRAPPLE), 13)
            p.equipment.replace(Item(9185), 3)
            Heist.grapple(p, I.GRAPPLE_EAST)
            TestUtils.advanceTicks(5, false)
            assertEquals(I.GRAPPLE_EAST, p.location)

            Heist.pedestal(p)
            through(p)
            assertTrue(p.inventory.contains(I.HEART_JAR, 1))
            assertEquals(1, getVarbit(p, I.VB_HEART))
            assertEquals(Q.HEART, Q.stage(p))

            assertTrue(ArravTalk.answer(p, NPC(I.ALI_NARDAH)))
            through(p)
            assertEquals(Q.COMPLETE, Q.stage(p))
            assertFalse(p.inventory.contains(I.HEART_JAR, 1))
            assertTrue(p.skills.getExperience(Skills.MINING) >= 30000.0)
        }
    }

    @Test
    fun three_wrong_codes_sound_the_alarm() {
        TestUtils.getMockPlayer("coa-alarm").use { p ->
            stage(p, Q.PLAN)
            p.location = I.VAULT_OUTSIDE
            setAttribute(p, "coa:window", Int.MAX_VALUE)
            val wrong = (Heist.code(p) + 1) % 10000
            repeat(3) {
                Heist.keypad(p)
                getAttribute<((Any) -> Any?)?>(p, "runscript", null)!!.invoke(wrong)
            }
            TestUtils.advanceTicks(6, false)
            assertEquals(I.BASE_ENTRANCE, p.location)
            assertFalse(getAttribute(p, Heist.OPEN, false))
        }
    }

    @Test
    fun the_sewers_shock_without_insulated_boots() {
        TestUtils.getMockPlayer("coa-sewer").use { p ->
            stage(p, Q.PLAN)
            // a quester's hitpoints: the shock's 15 would kill a fresh account, and dying drops the knock-back
            p.skills.setStaticLevel(Skills.HITPOINTS, 70)
            p.skills.lifepoints = 70
            p.location = Location.create(3357, 10025, 0)
            ArravListeners.BaseZone.locationUpdate(p, I.SEWER_START)
            TestUtils.advanceTicks(3, false)
            assertTrue(p.skills.lifepoints < 70, "the shock hit")
            assertEquals(I.SEWER_START, p.location)
        }
    }
}

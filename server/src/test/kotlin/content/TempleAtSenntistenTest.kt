package content

import TestUtils
import content.data.Quests
import content.quest.templeatsenntisten.*
import content.quest.templeatsenntisten.TempleAtSenntisten.Companion as Q
import content.quest.templeatsenntisten.TempleIds as I
import content.quest.whileguthixsleeps.WgsDialogue
import content.quest.whileguthixsleeps.WgsItem
import content.skill.construction.BuildHotspot
import content.skill.construction.Decoration
import content.skill.construction.ZarosianAltar
import content.skill.prayer.AncientCurses
import core.api.getAttribute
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
 * The Temple at Senntisten played from its start to the Ancient Curses: Nabanik, Terry's certificate, the temple, both
 * missions, the backpack and letter, the Barrows chest, the Frostenhorn, the assassin's relic, the communion and the
 * reward; Ghorrock's globe puzzle by the walkthrough's steps; the house altar's menu either side of the quest.
 */
class TempleAtSenntistenTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TempleAtSenntisten())
            TempleListeners().defineListeners()
            GhorrockListeners().defineListeners()
        }
    }

    /** The labels of the menu the open transcript dialogue shows, or empty. */
    @Suppress("UNCHECKED_CAST")
    private fun shown(p: Player): List<String> {
        val d = p.dialogueInterpreter.dialogue?.file as? WgsDialogue ?: return emptyList()
        val shown = WgsDialogue::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(d) as List<Int>
        val items = WgsDialogue::class.java.getDeclaredField("items").apply { isAccessible = true }.get(d) as List<WgsItem>
        return shown.map { items[it].b }
    }

    /**
     * Clicks through whatever dialogue is open: at a menu the next of [picks] when it is offered, else a "Never mind."
     * when there is one, else the first option.
     */
    private fun through(p: Player, vararg picks: String) {
        val left = ArrayDeque(picks.toList())
        repeat(400) {
            if (p.dialogueInterpreter.dialogue == null) return
            val menu = shown(p)
            val button = when {
                menu.isEmpty() -> 0
                left.isNotEmpty() && menu.any { it.startsWith(left.first()) } -> {
                    val pick = left.removeFirst()
                    menu.indexOfFirst { it.startsWith(pick) } + 1
                }
                menu.any { it == "Never mind." } -> menu.indexOf("Never mind.") + 1
                else -> 1
            }
            p.dialogueInterpreter.handle(0, button + 1) // the interpreter hands the file buttonId - 1: option n is n + 1
            TestUtils.advanceTicks(1, false)
        }
        p.dialogueInterpreter.close()
    }

    private fun talk(p: Player, npc: Int, vararg picks: String) {
        assertTrue(TempleTalk.answer(p, NPC(npc)), "$npc has something to say")
        through(p, *picks)
    }

    private fun scenery(p: Player, id: Int, option: String, at: Location) {
        // the handler itself, as on arrival: the walk there is the pathfinder's, and the loc test holds the tiles
        p.setAttribute("interact:option", option.lowercase())
        InteractionListeners.get(id, IntType.SCENERY.ordinal, option)!!.invoke(p, Scenery(id, at))
        TestUtils.advanceTicks(5, false)
        through(p)
    }

    private fun item(p: Player, id: Int, option: String) {
        InteractionListeners.run(id, IntType.ITEM, option, p, p.inventory[p.inventory.getSlot(Item(id))])
        TestUtils.advanceTicks(1, false)
        through(p)
    }

    @Test
    fun every_section_the_quest_plays_is_in_the_transcript() {
        val keys = listOf(
            "${TempleTalk.ALI}/Before accepting the quest", "${TempleTalk.ALI}/After accepting the quest",
            "${TempleTalk.NABANIK}/Before asking why he's at the Varrock Dig Site", "${TempleTalk.NABANIK}/After asking why he's at the Varrock Dig Site",
            "${TempleTalk.NABANIK}/After asking what he wants", "${TempleTalk.NABANIK}/After receiving the restoration certificate",
            "${TempleTalk.TERRY}/Before receiving the restoration certificate", "${TempleTalk.TERRY}/After receiving the restoration certificate",
            TempleTalk.WORKMAN, "${TempleTalk.AZZANADRA}/Before agreeing to help further", "${TempleTalk.AZZANADRA}/After agreeing to help further",
            "${TempleTalk.AZZANADRA}/After asking about both missions", TempleTalk.LETTER,
            "${TempleTalk.OLD_MAN}/Before getting the Barrows icon", "${TempleTalk.OLD_MAN}/After getting the Barrows icon",
            "${TempleTalk.OLD_MAN}/If you lose the Barrows icon", TempleTalk.FINAL, "${TempleTalk.FINAL}/Talking to Azzanadra without the final relic",
            "${TempleTalk.ASSASSIN}/Before obtaining the relic", "${TempleTalk.ASSASSIN}/After obtaining the relic", TempleTalk.PRIEST,
            TempleTalk.WITH_RELIC, TempleTalk.COMMUNION, TempleTalk.REWARD, TempleTalk.POST, "Opening the ruined backpack",
            "Retrieving the Barrows icon", "Operating the winch to Senntisten Temple", "Praying at the Altar of Zaros",
            "Strange Old Man: Standard dialogue/Without a spade in backpack", "Strange Old Man: Standard dialogue/Conversation 3",
        )
        val missing = keys.filter { TempleTalk.BOOK[it].isNullOrEmpty() }
        assertTrue(missing.isEmpty(), "sections not in the transcript: $missing")
    }

    @Test
    fun the_temples_locs_and_ghorrocks_stand_where_the_quest_looks_for_them() {
        val at = listOf(
            I.ALTAR to I.ALTAR_AT, I.ENTRANCE_ICE to I.ENTRANCE_ICE_AT, I.TRAPDOOR_NW to Location.create(2893, 10353, 1),
            I.DUNGEON_STAIRS to Location.create(2908, 10354, 1), I.PIPE to I.PIPE_AT, I.CRATE to I.RUNE_CRATE_AT,
            I.CRATE to I.HAMMER_CRATE_AT, I.HORN_TABLE to Location.create(2913, 3941, 0),
        )
        val wrong = at.filter { (id, l) -> RegionManager.getObject(l)?.id != id }.map { (id, l) -> "$id at $l: ${RegionManager.getObject(l)?.id}" }
        assertTrue(wrong.isEmpty(), "$wrong")
        val pedestals = Ghorrock.PEDESTALS.withIndex().filter { (i, l) -> RegionManager.getObject(l)?.id !in setOf(I.PEDESTAL_MIN + i, I.RADIANT_MIN + i) }
        assertTrue(pedestals.isEmpty(), "pedestals: $pedestals")
    }

    @Test
    fun the_quest_from_nabanik_to_the_curses() {
        TestUtils.getMockPlayer("tas-run").use { p ->
            p.skills.setStaticLevel(Skills.PRAYER, 70)
            p.skills.setStaticLevel(Skills.AGILITY, 80)
            p.questRepository.getQuest(Quests.THE_TEMPLE_AT_SENNTISTEN).start(p)
            assertEquals(Q.STARTED, Q.stage(p))

            talk(p, I.NABANIK, "Why are you here, away from the pyramid?", "Just tell me what you want.")
            assertEquals(Q.ASKED, Q.stage(p))

            talk(p, I.TERRY, "I'm here about a close friend of mine: Dr Nabanik.", "He was in the pyramid for a very long time.",
                "I've seen those beetles and they're huge.", "He studies pyramids, particularly their interiors.", "He has an aged benefactor.")
            assertTrue(p.inventory.contains(I.CERTIFICATE, 1))
            assertEquals(Q.CERTIFICATE, Q.stage(p))

            talk(p, I.NABANIK)
            assertFalse(p.inventory.contains(I.CERTIFICATE, 1))
            assertTrue(p.inventory.contains(I.ROPE, 1))
            assertEquals(Q.TEMPLE, Q.stage(p))

            // the temple: both missions, the backpack
            talk(p, I.AZZANADRA, "Okay, what do I need to do?", "Tell me about the mission in Morytania.",
                "Tell me about the mission in the north.")
            assertEquals(Q.MISSIONS, Q.stage(p))
            assertTrue(TempleTalk.flag(p, TempleTalk.ASKED_MORYTANIA) && TempleTalk.flag(p, TempleTalk.ASKED_NORTH))
            assertEquals(1, core.api.getVarbit(p, I.VB_ENTRANCE))
            item(p, I.RUINED_BACKPACK, "open")
            assertTrue(p.inventory.contains(I.LETTER, 1) && p.inventory.contains(I.HEAT_GLOBE, 1))
            item(p, I.LETTER, "read")
            talk(p, I.AZZANADRA, "About the letter from the ruined backpack...", "I've read the letter from the ruined backpack.",
                "It's easy to run out of runes, like he did, I suppose.", "Tell me about this place.")
            assertTrue(TempleTalk.flag(p, TempleTalk.LETTER_TALKED))

            // the Barrows chest with every brother beaten, the Frostenhorn from the ice demon
            p.savedData.activityData.barrowBrothers.fill(true)
            TempleListeners.barrowsChest(p)
            through(p)
            assertTrue(p.inventory.contains(I.BARROWS_ICON, 1))
            val demon = IceDemonNPC(p, I.ICE_DEMON_AT)
            IceDemonBehavior().onDeathFinished(demon, p)
            assertTrue(TempleTalk.flag(p, TempleTalk.DEMON_KILLED))
            p.inventory.add(Item(I.FROSTENHORN))

            talk(p, I.AZZANADRA, "I have something here for you.")
            assertTrue(TempleTalk.flag(p, TempleTalk.ICON_GIVEN) && TempleTalk.flag(p, TempleTalk.HORN_GIVEN))
            assertEquals(Q.ARTEFACTS, Q.stage(p))

            talk(p, I.ASSASSIN)
            assertTrue(p.inventory.contains(I.RELIC, 1))
            assertEquals(Q.RELIC, Q.stage(p))

            // the relic, the communion, the reward
            p.location = I.ALTAR_FRONT
            talk(p, I.AZZANADRA, "Anyway, what now?")
            TestUtils.advanceTicks(20, false)
            through(p)
            assertFalse(p.inventory.contains(I.RELIC, 1))
            assertEquals(Q.COMPLETE, Q.stage(p))
            assertTrue(p.inventory.contains(I.HYMNAL, 1) && p.inventory.contains(I.XP_LAMP, 1))
            assertEquals(2, p.inventory.getAmount(I.COMBAT_LAMP))

            assertFalse(AncientCurses.canCurse(p))
            item(p, I.HYMNAL, "read")
            assertTrue(AncientCurses.canCurse(p))
            scenery(p, I.ALTAR, "pray", I.ALTAR_AT)
            assertTrue(AncientCurses.isCursing(p))
        }
    }

    @Test
    fun azzanadra_goes_on_to_the_relic_for_a_player_who_walked_off_with_both_artefacts_given() {
        TestUtils.getMockPlayer("tas-both").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_TEMPLE_AT_SENNTISTEN), Q.MISSIONS)
            for (given in listOf(TempleTalk.ICON_GIVEN, TempleTalk.HORN_GIVEN)) TempleTalk.set(p, given)
            assertTrue(TempleTalk.answer(p, NPC(I.AZZANADRA)))
            through(p)
            assertEquals(Q.ARTEFACTS, Q.stage(p))
        }
    }

    @Test
    fun ghorrocks_globes_by_the_walkthrough() {
        TestUtils.getMockPlayer("tas-ghorrock").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 60)
            Ghorrock.reset()
            val frozen = { i: Int -> RegionManager.getObject(Ghorrock.ICE[i].at)?.id == Ghorrock.ICE[i].id }

            // the east room's globe to the middle room: the way west melts, its waterfiend comes out
            assertTrue(Ghorrock.take(p, 8))
            assertTrue(Ghorrock.place(p, 7))
            assertFalse(frozen(0))
            // telegrabbed back from the west room, then on its pedestal: the trapdoor thaws
            p.inventory.add(Item(I.LAW, 2), Item(I.AIR, 2))
            assertTrue(Ghorrock.telegrabRunes(p))
            assertTrue(Ghorrock.take(p, 7))
            assertTrue(frozen(0))
            assertFalse(Ghorrock.trapdoorThawed())
            assertTrue(Ghorrock.place(p, 5))
            assertTrue(Ghorrock.trapdoorThawed())

            // the lower floor: the loose globe on the north-west pedestal opens the way east; the imperfect globe
            scenery(p, I.FLOOR_GLOBE, "take", I.FLOOR_GLOBE_AT)
            assertTrue(p.inventory.contains(I.HEAT_GLOBE, 1))
            assertTrue(Ghorrock.place(p, 4))
            assertFalse(frozen(1))
            assertTrue(Ghorrock.take(p, 3))
            assertTrue(p.inventory.contains(I.IMPERFECT_GLOBE, 1))

            // the courtyard's globe-holder: in, pushed, into the pit: the long corridor melts
            scenery(p, I.GLOBE_HOLDER, "insert-globe", Location.create(2919, 3941, 1))
            scenery(p, I.GLOBE_HOLDER, "push", Location.create(2919, 3941, 1))
            TestUtils.advanceTicks(5, false)
            assertFalse(frozen(2))

            // the south-west globe through the pipe with a hammer: the south rooms melt
            assertTrue(Ghorrock.take(p, 2))
            p.inventory.add(Item(I.HAMMER))
            assertTrue(Ghorrock.placeInPipe(p))
            assertTrue(Ghorrock.whack(p))
            assertEquals(I.HEAT_GLOBE, Ghorrock.holding(1))
            assertFalse(frozen(3))

            Ghorrock.reset()
            assertTrue(frozen(0) && frozen(1) && frozen(2) && frozen(3))
        }
    }

    @Test
    fun the_house_altar_space_offers_the_zarosian_altar_after_the_quest() {
        TestUtils.getMockPlayer("tas-altar").use { p ->
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 80)
            val all = BuildHotspot.ALTAR.decorations
            val before = ZarosianAltar.menu(p, all)
            assertEquals(Decoration.OAK_ALTAR, before.first())
            assertEquals(Decoration.GILDED_ALTAR, before.last())
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_TEMPLE_AT_SENNTISTEN), Q.COMPLETE)
            val after = ZarosianAltar.menu(p, all)
            assertEquals(Decoration.TEAK_ALTAR, after.first())
            assertEquals(Decoration.ZAROSIAN_ALTAR, after.last())
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 49)
            assertEquals(Decoration.OAK_ALTAR, ZarosianAltar.menu(p, all).first())
        }
    }
}

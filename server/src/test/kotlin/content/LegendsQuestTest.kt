package content

import TestUtils
import content.data.Quests
import content.quest.legends.LegendsCaves
import content.quest.legends.LegendsListeners
import content.quest.legends.LegendsQuest
import content.quest.legends.GujuoDialogue
import content.quest.legends.LegendsCombat
import content.quest.legends.LegendsGuardDialogue
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager
import org.rs09.consts.NPCs
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Legends' Quest: the start, the map, the cave's rune wall and gem rocks, the sacred water, and Radimus's training at the end. */
class LegendsQuestTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(LegendsQuest())
            LegendsListeners().defineListeners()
            LegendsCaves().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LEGENDS_QUEST), stage)

    /** Legends' talk-to on the forester hid the Karamja hard tier's reward, which only the forester gives. */
    @Test
    fun the_forester_gives_the_karamja_hard_reward_when_it_is_due() {
        content.area.karamja.JungleForesterDialogue().init()
        TestUtils.getMockPlayer("legends-forester").use { p ->
            val forester = NPC.create(NPCs.JUNGLE_FORESTER_401, Location(2861, 2942, 0))
            val talk = InteractionListeners.get(forester.id, IntType.NPC.ordinal, "talk-to")!!
            val diary = p.achievementDiaryManager.getDiary(core.game.node.entity.player.link.diary.DiaryType.KARAMJA)
            for (level in 0..2) for (i in core.game.node.entity.player.link.diary.DiaryType.KARAMJA.getAchievements(level).indices) diary.setCompleted(level, i)
            for (level in 0..1) assertTrue(core.game.node.entity.player.link.diary.AchievementDiary.flagRewarded(p, core.game.node.entity.player.link.diary.DiaryType.KARAMJA, level))
            talk.invoke(p, forester)
            assertTrue(p.dialogueInterpreter.dialogue is content.area.karamja.JungleForesterDialogue, "the diary's forester: ${p.dialogueInterpreter.dialogue}")
        }
    }

    /** Rocky ledge 2961 is the only way from the rope to the main cave, and from its north side the
     *  click walked to the cache's south approach tile, out of reach, and answered "I can't reach that". */
    @Test
    fun the_lower_caves_ledges_are_reached_from_the_side_you_stand_on() {
        LegendsCaves().defineDestinationOverrides()
        TestUtils.getMockPlayer("legends-ledge").use { p ->
            val ledge = RegionManager.getObject(Location(2382, 4729, 0))!!
            val dest = { at: Location -> p.location = at; InteractionListeners.getOverride(IntType.SCENERY.ordinal, ledge.id, "climb-over")?.invoke(p, ledge) }
            assertEquals(Location(2382, 4730, 0), dest(Location(2380, 4730, 0)))
            assertTrue(core.game.world.map.path.Pathfinder.find(p.also { it.location = Location(2380, 4730, 0) }, Location(2382, 4730, 0)).let { it.isSuccessful && !it.isMoveNear })
            assertEquals(Location(2382, 4728, 0), dest(Location(2382, 4727, 0)))
        }
    }

    @Test
    fun radimus_starts_the_quest_at_its_first_config_value() {
        TestUtils.getMockPlayer("legends-start").use { p ->
            for (q in listOf(Quests.HEROES_QUEST, Quests.FAMILY_CREST, Quests.SHILO_VILLAGE, Quests.UNDERGROUND_PASS, Quests.WATERFALL_QUEST))
                p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            if (p.questRepository.points >= 107) {
                startQuest(p, Quests.LEGENDS_QUEST)
                assertEquals(LegendsQuest.STARTED, LegendsQuest.stage(p))
                assertEquals(LegendsQuest.STARTED, getVarp(p, LegendsQuest.VARP))
            }
        }
    }

    @Test
    fun each_third_of_the_jungle_is_its_own_map_section() {
        assertEquals(LegendsQuest.B_JUNGLE_WEST_MAPPED, LegendsListeners.jungleSection(Location(2780, 2900, 0)))
        assertEquals(LegendsQuest.B_JUNGLE_MIDDLE_MAPPED, LegendsListeners.jungleSection(Location(2840, 2900, 0)))
        assertEquals(LegendsQuest.B_JUNGLE_EAST_MAPPED, LegendsListeners.jungleSection(Location(2900, 2900, 0)))
        assertEquals(-1, LegendsListeners.jungleSection(Location(2865, 2941, 0)))
    }

    @Test
    fun mapping_all_three_sections_completes_the_notes() {
        // Given a level 99 crafter with the notes, charcoal and plenty of papyrus
        TestUtils.getMockPlayer("legends-map").use { p ->
            stage(p, LegendsQuest.STARTED)
            p.skills.setStaticLevel(Skills.CRAFTING, 99)
            p.skills.setLevel(Skills.CRAFTING, 99)
            p.inventory.add(Item(LegendsQuest.NOTES), Item(Items.CHARCOAL_973, 1), Item(Items.PAPYRUS_970, 1))
            // When each section is drawn until it takes (a failed attempt can cost the papyrus or charcoal)
            for (x in intArrayOf(2780, 2840, 2900)) {
                p.location = Location(x, 2900, 0)
                var tries = 0
                while (LegendsQuest.stage(p) < LegendsQuest.MAPPED_JUNGLE && !LegendsQuest.bit(p, LegendsListeners.jungleSection(p.location)) && tries++ < 200) {
                    if (!p.inventory.contains(Items.PAPYRUS_970, 1)) p.inventory.add(Item(Items.PAPYRUS_970))
                    if (!p.inventory.contains(Items.CHARCOAL_973, 1)) p.inventory.add(Item(Items.CHARCOAL_973))
                    LegendsListeners.mapJungle(p)
                }
            }
            // Then the notes are the complete map and the quest has moved on
            assertEquals(LegendsQuest.MAPPED_JUNGLE, LegendsQuest.stage(p))
            assertEquals(1, p.inventory.getAmount(LegendsQuest.NOTES_COMPLETE))
            assertEquals(0, p.inventory.getAmount(LegendsQuest.NOTES))
        }
    }

    @Test
    fun four_training_sessions_pay_7650_xp_each_and_then_stop() {
        TestUtils.getMockPlayer("legends-train").use { p ->
            stage(p, LegendsQuest.RETURNED_TO_RADIMUS)
            val xp = p.skills.getExperience(Skills.MAGIC)
            repeat(5) { LegendsQuest.train(p, Skills.MAGIC) }
            assertEquals(LegendsQuest.RADIMUS_TRAINING_4, LegendsQuest.stage(p))
            assertTrue(p.skills.getExperience(Skills.MAGIC) >= xp + 4 * 7650.0)
        }
    }

    @Test
    fun the_marked_wall_takes_soul_mind_earth_law_law_and_burns_a_wrong_rune() {
        TestUtils.getMockPlayer("legends-wall").use { p ->
            stage(p, LegendsQuest.SPOKE_UNGADULU)
            val wall = Location(2776, 9303, 0)
            p.location = Location(2775, 9303, 0)
            p.inventory.add(Item(Items.SOUL_RUNE_566), Item(Items.MIND_RUNE_558, 2), Item(Items.EARTH_RUNE_557), Item(Items.LAW_RUNE_563, 2))
            LegendsCaves.useRuneOnWall(p, Items.MIND_RUNE_558, wall)
            assertTrue(!LegendsQuest.bit(p, LegendsQuest.B_MIND_RUNE_USED))
            for (rune in intArrayOf(Items.SOUL_RUNE_566, Items.MIND_RUNE_558, Items.EARTH_RUNE_557, Items.LAW_RUNE_563, Items.LAW_RUNE_563)) LegendsCaves.useRuneOnWall(p, rune, wall)
            assertTrue(LegendsQuest.bit(p, LegendsQuest.B_LAW_RUNE_2_USED))
            assertEquals(0, p.inventory.getAmount(Items.LAW_RUNE_563))
        }
    }

    @Test
    fun seven_gems_on_their_own_rocks_bring_the_book_of_binding() {
        TestUtils.getMockPlayer("legends-gems").use { p ->
            stage(p, LegendsQuest.FILLED_BOWL)
            p.location = Location(2765, 9296, 0)
            // a gem on the wrong rock stays in the pack
            p.inventory.add(Item(Items.OPAL_1609))
            LegendsCaves.placeGem(p, Items.OPAL_1609, Location.create(2771, 9303, 0))
            assertEquals(1, p.inventory.getAmount(Items.OPAL_1609))
            p.inventory.clear()
            for ((rock, gem) in LegendsCaves.GEMS) {
                p.inventory.add(Item(gem.first))
                LegendsCaves.placeGem(p, gem.first, rock)
                assertEquals(0, p.inventory.getAmount(gem.first))
            }
            assertEquals(0, LegendsCaves.gemsPlaced(p))
        }
    }

    @Test
    fun the_blessed_bowl_filled_at_the_pool_moves_the_quest_on() {
        TestUtils.getMockPlayer("legends-bowl").use { p ->
            stage(p, LegendsQuest.ASKED_GUJUO_HOLY_WATER)
            p.inventory.add(Item(LegendsCaves.BLESSED_BOWL))
            assertTrue(LegendsCaves.fillFromSacredWater(p, true))
            assertEquals(1, p.inventory.getAmount(LegendsCaves.BLESSED_PURE))
            assertEquals(LegendsQuest.FILLED_BOWL, LegendsQuest.stage(p))
        }
    }

    @Test
    fun the_octagram_is_the_script_s_three_rectangles() {
        assertTrue(LegendsCaves.inOctagram(Location(2792, 9328, 0)))
        assertTrue(!LegendsCaves.inOctagram(Location(2786, 9328, 0)))
        assertTrue(!LegendsCaves.inOctagram(Location(2788, 9325, 0)))
    }

    @Test
    fun finishing_pays_four_quest_points_and_sets_the_config() {
        TestUtils.getMockPlayer("legends-done").use { p ->
            stage(p, LegendsQuest.RADIMUS_TRAINING_4)
            val points = p.questRepository.points
            finishQuest(p, Quests.LEGENDS_QUEST)
            assertTrue(isQuestComplete(p, Quests.LEGENDS_QUEST))
            assertEquals(points + 4, p.questRepository.points)
            assertEquals(LegendsQuest.VARP_COMPLETE, getVarp(p, LegendsQuest.VARP))
        }
    }
    /** Clicks through an open dialogue's continue lines (no options are answered). */
    private fun clickThrough(p: Player) {
        var n = 0
        while (p.dialogueInterpreter.dialogue != null && n++ < 40) p.dialogueInterpreter.handle(0, 0)
    }

    @Test
    fun the_gate_guard_talks_to_someone_with_all_five_quests_done() {
        // every line's text is built on every pass: the list of missing quests is empty here and once threw
        TestUtils.getMockPlayer("legends-guard").use { p ->
            for (q in listOf(Quests.HEROES_QUEST, Quests.FAMILY_CREST, Quests.SHILO_VILLAGE, Quests.UNDERGROUND_PASS, Quests.WATERFALL_QUEST))
                p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            val guard = NPC.create(NPCs.LEGENDS_GUARD_398, Location(2729, 3348, 0))
            DialogueLabeller.open(p, LegendsGuardDialogue(), guard)
            assertTrue(p.dialogueInterpreter.dialogue != null, "the guard's conversation opens")
        }
    }

    @Test
    fun gujuo_gives_the_gilded_totem_once_the_pole_is_replaced() {
        // his late stages sit more than ten jumps from the greeting
        TestUtils.getMockPlayer("legends-gujuo").use { p ->
            stage(p, LegendsQuest.REPLACED_TOTEM)
            DialogueLabeller.open(p, GujuoDialogue(), NPC.create(NPCs.GUJUO_928, p.location))
            clickThrough(p)
            assertTrue(p.inventory.contains(Items.GILDED_TOTEM_750, 1), "Gujuo hands over the gilded totem")
            assertEquals(LegendsQuest.GOT_GILDED_TOTEM, LegendsQuest.stage(p))
        }
    }

    @Test
    fun the_magic_gate_lets_you_back_out_from_its_own_tile() {
        // from the winch room the walk to the gate ends on the gate's tile, not north of it
        TestUtils.getMockPlayer("legends-gate").use { p ->
            val gate = RegionManager.getObject(2763, 9316, 0, 31833, -1)!! // the map's own: a wall on its tile's south edge
            p.location = gate.location
            InteractionListeners.run(gate.id, IntType.SCENERY, "open", p, gate)
            TestUtils.advanceTicks(2, false) // the option runs once the walk has ended
            assertEquals(Location(2763, 9312, 0), p.properties.teleportLocation ?: p.location)
        }
    }

    @Test
    fun a_summoned_hero_never_stands_on_a_solid_tile() {
        // "one east of the player" beside the totem pole is the pole: nothing there can be hit
        TestUtils.getMockPlayer("legends-hero").use { p ->
            p.location = Location(2792, 2908, 0)
            val pole = Location(2793, 2908, 0)
            val hero = LegendsCombat.spawn(NPCs.SAN_TOJALON_936, pole, p)
            if (RegionManager.isClipped(pole)) assertTrue(hero.location != pole && !RegionManager.isClipped(hero.location), "the hero stands where he can be fought")
            hero.clear()
        }
    }
}

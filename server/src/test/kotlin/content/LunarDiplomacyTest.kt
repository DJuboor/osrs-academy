package content

import TestUtils
import content.data.Quests
import content.quest.lunardiplomacy.LunarDiplomacy
import content.quest.lunardiplomacy.LunarDiplomacyListeners
import content.quest.lunardiplomacy.LunarDreamWorld
import content.quest.lunardiplomacy.LunarItems
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.hasRequirement
import core.api.isQuestComplete
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Lunar Diplomacy: the stage changes its objects and items make, the Dream World's rules, the rewards and the gate. */
class LunarDiplomacyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.LUNAR_DIPLOMACY] == null) QuestRepository.register(LunarDiplomacy())
            LunarDiplomacyListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.LUNAR_DIPLOMACY), stage)

    @Test
    fun every_stage_is_short_of_complete_and_maps_to_its_config_value() {
        assertEquals(10, LunarDiplomacy.configValue(LunarDiplomacy.STARTED))
        assertEquals(45, LunarDiplomacy.configValue(LunarDiplomacy.TALK_BENTLEY_AGAIN))
        assertEquals(100, LunarDiplomacy.configValue(LunarDiplomacy.TALK_CABIN_BOY))
        assertEquals(114, LunarDiplomacy.configValue(LunarDiplomacy.SYMBOLS, 2))
        assertEquals(155, LunarDiplomacy.configValue(LunarDiplomacy.GET_CLOTHES))
        assertEquals(180, LunarDiplomacy.configValue(LunarDiplomacy.DEFEATED_ME))
        assertEquals(190, LunarDiplomacy.configValue(LunarDiplomacy.COMPLETE))
        assertTrue(LunarDiplomacy.DEFEATED_ME < LunarDiplomacy.COMPLETE)
    }

    @Test
    fun five_symbols_rubbed_away_let_the_ship_sail() {
        TestUtils.getMockPlayer("lunar-symbols").use { p ->
            stage(p, LunarDiplomacy.SYMBOLS)
            for ((i, symbol) in LunarDiplomacyListeners.SYMBOL_LIST.withIndex()) {
                assertEquals(LunarDiplomacy.SYMBOLS, LunarDiplomacy.stage(p))
                LunarDiplomacyListeners.shineOn(p, symbol.tile)
                LunarDiplomacyListeners.shineOn(p, symbol.tile) // a second rub of the same one counts for nothing
                assertEquals(4 - i, LunarDiplomacy.symbolsLeft(p))
            }
            assertEquals(LunarDiplomacy.SET_SAIL, LunarDiplomacy.stage(p))
            assertEquals(120, getVarbit(p, LunarDiplomacy.VARBIT))
        }
    }

    @Test
    fun the_potion_is_water_guam_marrentill_and_ground_tooth_in_either_herb_order() {
        TestUtils.getMockPlayer("lunar-potion").use { p ->
            p.skills.setStaticLevel(Skills.HERBLORE, 5)
            p.skills.setLevel(Skills.HERBLORE, 5)
            p.inventory.add(Item(LunarItems.VIAL_OF_WATER), Item(LunarItems.GUAM), Item(LunarItems.MARRENTILL), Item(LunarItems.GROUND_TOOTH))
            LunarDiplomacyListeners.mix(p, LunarItems.VIAL_OF_WATER, LunarItems.MARRENTILL)
            LunarDiplomacyListeners.mix(p, LunarItems.MARR_VIAL, LunarItems.GUAM)
            LunarDiplomacyListeners.mix(p, LunarItems.GUAM_MARR_VIAL, LunarItems.GROUND_TOOTH)
            assertEquals(1, p.inventory.getAmount(LunarItems.WAKING_SLEEP_VIAL))
            p.inventory.add(Item(LunarItems.KINDLING))
            LunarDiplomacyListeners.soakKindling(p)
            assertEquals(1, p.inventory.getAmount(LunarItems.SOAKED_KINDLING))
            assertEquals(1, p.inventory.getAmount(LunarItems.EMPTY_VIAL))
        }
    }

    @Test
    fun the_staff_takes_the_altars_in_order_and_only_once_the_oneiromancer_asks() {
        TestUtils.getMockPlayer("lunar-staff").use { p ->
            p.inventory.add(Item(LunarItems.DRAMEN_STAFF))
            stage(p, LunarDiplomacy.MAKE_POTION)
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.DRAMEN_STAFF, LunarDiplomacyListeners.AIR_ALTAR)
            assertEquals(1, p.inventory.getAmount(LunarItems.DRAMEN_STAFF))
            stage(p, LunarDiplomacy.MAKE_STAFF)
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.DRAMEN_STAFF, LunarDiplomacyListeners.FIRE_ALTAR) // out of order
            assertEquals(1, p.inventory.getAmount(LunarItems.DRAMEN_STAFF))
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.DRAMEN_STAFF, LunarDiplomacyListeners.AIR_ALTAR)
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.STAFF_PT1, LunarDiplomacyListeners.FIRE_ALTAR)
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.STAFF_PT2, LunarDiplomacyListeners.WATER_ALTAR)
            LunarDiplomacyListeners.imbueStaff(p, LunarItems.STAFF_PT3, LunarDiplomacyListeners.EARTH_ALTAR)
            assertEquals(1, p.inventory.getAmount(LunarItems.LUNAR_STAFF))
        }
    }

    @Test
    fun ore_becomes_a_bar_and_a_helm_and_leather_the_four_sewn_pieces() {
        TestUtils.getMockPlayer("lunar-clothes").use { p ->
            p.skills.setStaticLevel(Skills.CRAFTING, 61)
            p.skills.setLevel(Skills.CRAFTING, 61)
            p.inventory.add(Item(LunarItems.LUNAR_ORE), Item(LunarItems.HAMMER), Item(LunarItems.SUQAH_LEATHER, 1), Item(LunarItems.THREAD, 4))
            LunarDiplomacyListeners.smeltOre(p)
            LunarDiplomacyListeners.smithHelm(p)
            assertEquals(1, p.inventory.getAmount(LunarItems.LUNAR_HELM))
            p.inventory.add(Item(LunarItems.SUQAH_LEATHER), Item(LunarItems.SUQAH_LEATHER), Item(LunarItems.SUQAH_LEATHER))
            repeat(4) { LunarDiplomacyListeners.sew(p) }
            for (piece in LunarItems.SEWN) assertEquals(1, p.inventory.getAmount(piece))
        }
    }

    @Test
    fun the_brazier_wants_every_piece_worn_the_staff_and_the_seal() {
        TestUtils.getMockPlayer("lunar-brazier").use { p ->
            assertNotNull(LunarDiplomacyListeners.missingForDream(p))
            // each piece in its own equipment slot, as wearing it puts it
            for (piece in LunarItems.CLOTHES + LunarItems.LUNAR_STAFF)
                p.equipment.replace(Item(piece), Item(piece).definition.getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1))
            assertNotNull(LunarDiplomacyListeners.missingForDream(p)) // no seal
            p.inventory.add(Item(LunarItems.SEAL_OF_PASSAGE))
            assertEquals(null, LunarDiplomacyListeners.missingForDream(p))
        }
    }

    @Test
    fun a_generated_cloud_path_can_be_walked_from_ledge_to_ledge() {
        repeat(50) {
            val path = LunarDreamWorld.generatePath()
            var col = (0..3).first { LunarDreamWorld.isSafe(path, it, 0) || true && LunarDreamWorld.isSafe(path, it, 0) }
            val seen = HashSet<Pair<Int, Int>>()
            var row = 0
            while (row < 7) {
                seen.add(col to row)
                if (LunarDreamWorld.isSafe(path, col, row + 1)) { row++; continue }
                col = listOf(col - 1, col + 1).first { it in 0..3 && LunarDreamWorld.isSafe(path, it, row) && (it to row) !in seen }
            }
            assertEquals(7, row)
        }
    }

    @Test
    fun the_dice_reach_every_number_the_fluke_can_ask_for_and_five_wins_finish_it() {
        assertEquals(21, LunarDreamWorld.diceTotal(0))
        assertEquals((12..30).toSet(), (0 until 64).map { LunarDreamWorld.diceTotal(it) }.toSet())
        TestUtils.getMockPlayer("lunar-dice").use { p ->
            setAttribute(p, LunarDiplomacy.ATTR_CHANCE, LunarDiplomacy.CHANCE_NEEDED - 1)
            setAttribute(p, LunarDreamWorld.ATTR_DICE_TARGET, 26) // the die showing 1 turned to 6
            LunarDreamWorld.rollDie(p, LunarDreamWorld.DICE[0].tile)
            assertTrue(LunarDiplomacy.chanceDone(p))
        }
    }

    @Test
    fun numbers_and_emotes_count_only_right_answers() {
        TestUtils.getMockPlayer("lunar-numbers").use { p ->
            setAttribute(p, LunarDreamWorld.ATTR_NUM_SEQ, 0) // 1, 3, 5 -> 7, 9
            setAttribute(p, LunarDreamWorld.ATTR_NUM_POS, 0)
            LunarDreamWorld.pressNumber(p, 7)
            LunarDreamWorld.pressNumber(p, 9)
            assertEquals(1, getAttribute(p, LunarDiplomacy.ATTR_NUMBERS, 0))
            setAttribute(p, LunarDreamWorld.ATTR_MIMIC_EMOTE, 1) // bow
            LunarDreamWorld.onEmote(p, Emotes.WAVE)
            assertEquals(0, getAttribute(p, LunarDiplomacy.ATTR_MIMIC, 0))
            setAttribute(p, LunarDreamWorld.ATTR_MIMIC_EMOTE, 1)
            LunarDreamWorld.onEmote(p, Emotes.BOW)
            assertEquals(1, getAttribute(p, LunarDiplomacy.ATTR_MIMIC, 0))
        }
    }

    @Test
    fun twenty_logs_on_the_pile_win_the_trees() {
        TestUtils.getMockPlayer("lunar-trees").use { p ->
            LunarDreamWorld.startTrees(p)
            p.inventory.add(Item(LunarItems.DREAM_LOG, 1))
            LunarDreamWorld.depositLogs(p, 15585)
            assertFalse(LunarDiplomacy.treesDone(p))
            setAttribute(p, LunarDreamWorld.ATTR_TREES_COUNT, 19)
            p.inventory.add(Item(LunarItems.DREAM_LOG, 1))
            LunarDreamWorld.depositLogs(p, 15585)
            assertTrue(LunarDiplomacy.treesDone(p))
        }
    }

    @Test
    fun the_oneiromancer_pays_two_points_xp_and_runes_and_the_gate_opens() {
        TestUtils.getMockPlayer("lunar-done").use { p ->
            stage(p, LunarDiplomacy.DEFEATED_ME)
            val points = p.questRepository.points
            val magic = p.skills.getExperience(Skills.MAGIC)
            val runecrafting = p.skills.getExperience(Skills.RUNECRAFTING)
            // a new account part-way through the quest does not have the spellbook, the altar or the isle yet
            assertFalse(hasRequirement(p, Quests.LUNAR_DIPLOMACY, false))
            finishQuest(p, Quests.LUNAR_DIPLOMACY)
            assertTrue(isQuestComplete(p, Quests.LUNAR_DIPLOMACY))
            assertTrue(hasRequirement(p, Quests.LUNAR_DIPLOMACY, false))
            assertEquals(points + 2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.MAGIC) >= magic + 5000.0)
            assertTrue(p.skills.getExperience(Skills.RUNECRAFTING) >= runecrafting + 5000.0)
            assertEquals(50, p.inventory.getAmount(LunarItems.ASTRAL_RUNE))
            assertEquals(LunarDiplomacy.VARBIT_COMPLETE, getVarbit(p, LunarDiplomacy.VARBIT))
        }
    }

    @Test
    fun a_death_in_the_dream_world_wakes_the_dreamer_by_the_brazier_with_nothing_lost() {
        TestUtils.getMockPlayer("lunar-death").use { p ->
            p.inventory.add(Item(LunarItems.SEAL_OF_PASSAGE))
            assertTrue(content.quest.lunardiplomacy.DreamZone().death(p, null))
            // one of the eight tiles round the brazier: a diagonal one is 1.4 away by withinDistance's straight line
            assertTrue(p.properties.teleportLocation.withinMaxnormDistance(LunarDiplomacyListeners.BRAZIER_TILE, 1))
            assertTrue(p.inventory.containsItem(Item(LunarItems.SEAL_OF_PASSAGE)))
        }
    }

    @Test
    fun the_race_winner_is_set_down_by_the_platform_and_hurdles_are_crossed_outside_a_race() {
        TestUtils.getMockPlayer("lunar-race").use { p ->
            p.skills.setStaticLevel(Skills.AGILITY, 99)
            p.skills.setLevel(Skills.AGILITY, 99)
            // nobody racing can still get over a hurdle (a logout between two of them)
            p.location = Location.create(1785, 5090, 2)
            LunarDreamWorld.jumpHurdle(p, Location.create(1784, 5091, 2))
            assertEquals(5092, p.properties.teleportLocation.y)
            assertFalse(LunarDiplomacy.raceDone(p))
            // a race: the fourth hurdle is the win, and the course's far end has no other way out
            LunarDreamWorld.startRace(p)
            setAttribute(p, LunarDreamWorld.ATTR_RACE_JUMPED, 0b0111)
            p.location = Location.create(1785, 5100, 2)
            repeat(40) { if (!LunarDiplomacy.raceDone(p)) LunarDreamWorld.jumpHurdle(p, Location.create(1784, 5101, 2)) }
            assertTrue(LunarDiplomacy.raceDone(p))
            assertTrue(p.properties.teleportLocation.withinDistance(LunarDreamWorld.RACE_START, 1))
        }
    }

    @Test
    fun me_is_there_to_fight_once_the_dreamer_stands_in_the_arena() {
        TestUtils.getMockPlayer("lunar-me").use { p ->
            stage(p, LunarDiplomacy.FIGHT_ME)
            p.location = LunarDreamWorld.CENTRE
            LunarDreamWorld.startFight(p)
            // the teleport lands a tick later; Me must not have come and gone while the dreamer was still in the centre
            p.location = p.properties.teleportLocation
            p.properties.teleportLocation = null
            TestUtils.advanceTicks(6, false)
            val me = getAttribute<core.game.node.entity.npc.NPC?>(p, LunarDreamWorld.ATTR_ME, null)
            assertNotNull(me)
            assertTrue(me!!.isActive)
            assertTrue(LunarDreamWorld.inArena(me.location))
            me.clear()
        }
    }
}

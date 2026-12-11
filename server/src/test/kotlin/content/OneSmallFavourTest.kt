package content

import TestUtils
import content.data.Quests
import content.quest.onesmallfavour.FavourListeners
import content.quest.onesmallfavour.OneSmallFavour
import core.api.finishQuest
import core.api.getVarbit
import core.api.getVarp
import core.api.isQuestComplete
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** One Small Favour: who the quest speaks through at each stage, the lights, the vane, the tea, the rewards and the gates. */
class OneSmallFavourTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.ONE_SMALL_FAVOUR] == null) QuestRepository.register(OneSmallFavour())
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ONE_SMALL_FAVOUR), stage)

    @Test
    fun every_stage_has_someone_or_something_that_moves_it_on() {
        TestUtils.getMockPlayer("favour-chain").use { p ->
            // Given the giver the journal names at each stage, the quest has a conversation with them
            val chain = mapOf(
                0 to FavourListeners.YANNI, OneSmallFavour.STARTED to 401, OneSmallFavour.SEE_AGGIE to FavourListeners.AGGIE,
                OneSmallFavour.FIND_JIMMY to FavourListeners.JOHANHUS, OneSmallFavour.SEE_FRED to FavourListeners.FRED,
                OneSmallFavour.SEE_SETH to FavourListeners.SETH, OneSmallFavour.SEE_HORVIK to FavourListeners.HORVIK,
                OneSmallFavour.SEE_APOTHECARY to FavourListeners.APOTHECARY, OneSmallFavour.SEE_TASSIE to FavourListeners.TASSIE,
                OneSmallFavour.SEE_HAMMERSPIKE to FavourListeners.HAMMERSPIKE, OneSmallFavour.SEE_SANFEW to FavourListeners.SANFEW,
                OneSmallFavour.MAKE_TEA to FavourListeners.BLEEMADGE, OneSmallFavour.ASK_TEA to FavourListeners.BLEEMADGE,
                OneSmallFavour.SEE_ARHEIN to FavourListeners.ARHEIN, OneSmallFavour.SEE_PHANTUWTI to FavourListeners.PHANTUWTI,
                OneSmallFavour.SEE_CROMPERTY to FavourListeners.CROMPERTY, OneSmallFavour.SEE_TINDEL to FavourListeners.TINDEL,
                OneSmallFavour.SEE_RANTZ to FavourListeners.RANTZ, OneSmallFavour.SEE_GNORMADIUM to FavourListeners.GNORMADIUM,
                OneSmallFavour.LIGHTS_FIXED to FavourListeners.GNORMADIUM, OneSmallFavour.RETURN_RANTZ to FavourListeners.RANTZ,
                OneSmallFavour.PETRA_FREED to FavourListeners.PHANTUWTI, OneSmallFavour.VANE_FIXED to FavourListeners.PHANTUWTI,
                OneSmallFavour.RETURN_BLEEMADGE to FavourListeners.BLEEMADGE, OneSmallFavour.RETURN_SANFEW to FavourListeners.SANFEW,
                OneSmallFavour.RETURN_HAMMERSPIKE to FavourListeners.HAMMERSPIKE, OneSmallFavour.GANG_DEAD to FavourListeners.HAMMERSPIKE,
                OneSmallFavour.RETURN_TASSIE to FavourListeners.TASSIE, OneSmallFavour.MAKE_POT to FavourListeners.APOTHECARY,
                OneSmallFavour.RETURN_HORVIK to FavourListeners.HORVIK, OneSmallFavour.PIGEON_CAGES to FavourListeners.HORVIK,
                OneSmallFavour.RETURN_SETH to FavourListeners.SETH, OneSmallFavour.RETURN_JOHANHUS to FavourListeners.JOHANHUS,
                OneSmallFavour.RETURN_AGGIE to FavourListeners.AGGIE, OneSmallFavour.RETURN_BRIAN to FavourListeners.BRIAN,
            )
            for ((at, npc) in chain) {
                stage(p, at)
                assertTrue(FavourListeners.topic(p, npc) != null, "stage $at has nothing to say through NPC $npc")
            }
            // And people the quest is finished with go back to their own conversation
            stage(p, 100)
            assertNull(FavourListeners.topic(p, FavourListeners.AGGIE))
            assertNull(FavourListeners.topic(p, 401))
        }
    }

    @Test
    fun eight_gems_taken_cut_and_put_back_light_the_strip() {
        TestUtils.getMockPlayer("favour-lights").use { p ->
            stage(p, OneSmallFavour.FIX_LIGHTS)
            for (light in 0 until 8) {
                FavourListeners.searchLight(p, light)
                assertTrue(p.inventory.remove(Item(FavourListeners.LIGHT_UNCUT[light % 4])))
                // the wrong gem is refused
                p.inventory.add(Item(FavourListeners.LIGHT_CUT[(light + 1) % 4]))
                assertFalse(FavourListeners.fitGem(p, FavourListeners.LIGHT_CUT[(light + 1) % 4], light))
                assertEquals(0, getVarbit(p, OneSmallFavour.VB_LIGHT_FIXED + light))
                p.inventory.clear()
                p.inventory.add(Item(FavourListeners.LIGHT_CUT[light % 4]))
                // only the eighth gem says the strip is ready (the listener then plays the scene, which lights it)
                assertEquals(light == 7, FavourListeners.fitGem(p, FavourListeners.LIGHT_CUT[light % 4], light))
                assertEquals(1, getVarbit(p, OneSmallFavour.VB_LIGHT_FIXED + light))
            }
            // a player who logged out before the scene finished still gets Gnormadium's thanks
            assertEquals("gnormadium_fixed", FavourListeners.topic(p, FavourListeners.GNORMADIUM))
            FavourListeners.lightsDone(p)
            assertEquals(OneSmallFavour.LIGHTS_FIXED, OneSmallFavour.stage(p))
            assertEquals(1, getVarbit(p, OneSmallFavour.VB_LIGHTS_FLASH))
        }
    }

    @Test
    fun the_vane_is_knocked_loose_mended_and_put_back() {
        TestUtils.getMockPlayer("favour-vane").use { p ->
            p.skills.setStaticLevel(Skills.SMITHING, 30)
            p.skills.setLevel(Skills.SMITHING, 30)
            stage(p, OneSmallFavour.SEARCH_VANE)
            FavourListeners.searchVane(p)
            FavourListeners.hammerVane(p)
            FavourListeners.searchVane(p)
            assertEquals(OneSmallFavour.MEND_VANE, OneSmallFavour.stage(p))
            p.inventory.add(Item(FavourListeners.HAMMER), Item(FavourListeners.BRONZE_BAR), Item(FavourListeners.STEEL_BAR), Item(FavourListeners.IRON_BAR))
            for (part in FavourListeners.VANE_PARTS) {
                FavourListeners.mendPart(p, part.broken)
                assertEquals(1, p.inventory.getAmount(part.mended))
                assertEquals(part == FavourListeners.VANE_PARTS.last(), FavourListeners.fitPart(p, part.mended))
            }
            FavourListeners.vaneDone(p)
            assertEquals(OneSmallFavour.VANE_FIXED, OneSmallFavour.stage(p))
            assertEquals(1, getVarbit(p, OneSmallFavour.VB_VANE_FIXED))
        }
    }

    @Test
    fun two_guams_a_marrentill_and_a_harralander_make_guthix_rest_and_a_fifth_herb_ruins_it() {
        var cup = FavourListeners.HOT_CUP
        for (herb in intArrayOf(FavourListeners.HARRALANDER, FavourListeners.GUAM, FavourListeners.MARRENTILL)) {
            cup = FavourListeners.steep(cup, herb)
            assertTrue(cup in FavourListeners.CUPS)
        }
        assertEquals(FavourListeners.RUINED_TEA, FavourListeners.steep(cup, FavourListeners.MARRENTILL))
        assertEquals(4419, FavourListeners.steep(cup, FavourListeners.GUAM))
    }

    @Test
    fun a_key_on_the_carried_ring_opens_what_the_key_opens() {
        TestUtils.getMockPlayer("favour-ring").use { p ->
            val dusty = 1590
            assertFalse(content.quest.KeyRing.hasKey(p, dusty))
            content.quest.KeyRing.add(p, dusty)
            // the ring has to be carried
            assertFalse(content.quest.KeyRing.hasKey(p, dusty))
            assertTrue(content.quest.KeyRing.ownsKey(p, dusty))
            p.inventory.add(Item(FavourListeners.KEY_RING))
            assertTrue(content.quest.KeyRing.hasKey(p, dusty))
            content.quest.KeyRing.remove(p, dusty)
            assertFalse(content.quest.KeyRing.hasKey(p, dusty))
            assertEquals(13, content.quest.KeyRing.KEYS.size)
        }
    }

    @Test
    fun tindel_cleans_a_rusty_sword_into_bronze_to_rune_or_breaks_it() {
        assertNull(FavourListeners.cleaned(686, 0, 50))
        assertEquals(FavourListeners.SWORDS.first(), FavourListeners.cleaned(686, 99, 0))
        assertEquals(FavourListeners.SWORDS.last(), FavourListeners.cleaned(686, 99, 99))
        // a rusty scimitar is never better than mithril
        assertEquals(1329, FavourListeners.cleaned(FavourListeners.RUSTY_SCIMITAR, 99, 99))
    }

    @Test
    fun the_dwarf_gang_can_only_be_fought_while_hammerspike_has_set_them_on_you() {
        TestUtils.getMockPlayer("favour-gang").use { p ->
            val gang = content.quest.onesmallfavour.DwarfGangBehavior()
            val member = core.game.node.entity.npc.NPC(1795)
            stage(p, OneSmallFavour.RETURN_HAMMERSPIKE)
            assertFalse(gang.canBeAttackedBy(member, p, core.game.node.entity.combat.CombatStyle.MELEE, false))
            stage(p, OneSmallFavour.KILL_GANG)
            assertTrue(gang.canBeAttackedBy(member, p, core.game.node.entity.combat.CombatStyle.MELEE, false))
            repeat(3) { gang.onDeathFinished(member, p) }
            assertEquals(OneSmallFavour.GANG_DEAD, OneSmallFavour.stage(p))
        }
    }

    @Test
    fun yanni_pays_two_points_two_lamps_and_a_key_ring() {
        TestUtils.getMockPlayer("favour-done").use { p ->
            stage(p, OneSmallFavour.RETURN_YANNI)
            val points = p.questRepository.points
            assertFalse(isQuestComplete(p, Quests.ONE_SMALL_FAVOUR))
            finishQuest(p, Quests.ONE_SMALL_FAVOUR)
            assertTrue(isQuestComplete(p, Quests.ONE_SMALL_FAVOUR))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(2, p.inventory.getAmount(FavourListeners.LAMP))
            assertEquals(1, p.inventory.getAmount(FavourListeners.KEY_RING))
            assertEquals(OneSmallFavour.VARP_COMPLETE, getVarp(p, OneSmallFavour.VARP))
        }
    }

    @Test
    fun the_feldip_strip_and_pot_lids_open_with_the_quest() {
        TestUtils.getMockPlayer("favour-new").use { p ->
            assertFalse(OneSmallFavour.unlocked(p))
            assertFalse(FavourListeners.canMakeLids(p))
            stage(p, OneSmallFavour.MAKE_POT)
            assertTrue(FavourListeners.canMakeLids(p))
            stage(p, 100)
            assertTrue(OneSmallFavour.unlocked(p))
        }
    }
}

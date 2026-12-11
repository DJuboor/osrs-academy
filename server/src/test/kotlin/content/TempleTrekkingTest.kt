package content

import TestUtils
import content.data.Quests
import content.minigame.templetrekking.TempleTrekking
import content.minigame.templetrekking.TrekLogin
import content.minigame.templetrekking.TrekScripts
import content.minigame.templetrekking.TrekTomes
import core.api.getVarbit
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Temple Trekking and the Burgh de Rott Ramble: who may start, the follower's pack, tokens, tomes and the scripts. */
class TempleTrekkingTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun the_trek_needs_in_aid_of_the_myreque_and_the_ramble_darkness_of_hallowvale() {
        TestUtils.getMockPlayer("trek-start").use { p ->
            val fyiona = TempleTrekking.follower(3634)!!
            val mage = TempleTrekking.follower(1520)!!
            assertFalse(TempleTrekking.canStart(p, fyiona))
            done(p, Quests.IN_AID_OF_THE_MYREQUE)
            assertTrue(TempleTrekking.canStart(p, fyiona))
            assertFalse(TempleTrekking.canStart(p, mage))
            done(p, Quests.DARKNESS_OF_HALLOWVALE)
            assertTrue(TempleTrekking.canStart(p, mage))
        }
    }

    @Test
    fun the_refugees_and_mercenaries_show_by_their_varbits_after_the_quests() {
        TestUtils.getMockPlayer("trek-varbits").use { p ->
            TrekLogin().login(p)
            assertEquals(0, getVarbit(p, TempleTrekking.VB_TREK_NPCS))
            done(p, Quests.IN_AID_OF_THE_MYREQUE)
            done(p, Quests.DARKNESS_OF_HALLOWVALE)
            TrekLogin().login(p)
            assertEquals(1, getVarbit(p, TempleTrekking.VB_TREK_NPCS))
            assertEquals(1, getVarbit(p, TempleTrekking.VB_RAMBLE_NPCS))
        }
    }

    @Test
    fun the_pack_is_shared_between_followers_and_saved() {
        TestUtils.getMockPlayer("trek-pack").use { p ->
            TempleTrekking.savePack(p, List(15) { Items.LOBSTER_379 })
            assertEquals(15, TempleTrekking.pack(p).size)
            assertEquals(12, TempleTrekking.PACK_FOOD[Items.LOBSTER_379])
            assertFalse(TempleTrekking.PACK_FOOD.containsKey(Items.SHARK_385))
        }
    }

    @Test
    fun a_token_pays_by_its_treks_rating_and_one_with_none_pays_four_percent() {
        TestUtils.getMockPlayer("trek-token").use { p ->
            setAttribute(p, TempleTrekking.ATTR_TOKENS, "${Items.REWARD_TOKEN_7776}:50")
            p.inventory.add(Item(Items.REWARD_TOKEN_7776))
            TempleTrekking.claim(p, Items.REWARD_TOKEN_7776, TempleTrekking.Reward.ESSENCE)
            assertEquals(333, p.inventory.getAmount(Items.PURE_ESSENCE_7937))
            assertFalse(p.inventory.containsItem(Item(Items.REWARD_TOKEN_7776)))
            p.inventory.add(Item(Items.REWARD_TOKEN_7775))
            TempleTrekking.claim(p, Items.REWARD_TOKEN_7775, TempleTrekking.Reward.LOBSTERS)
            assertEquals(3, p.inventory.getAmount(Items.RAW_LOBSTER_378))
        }
    }

    @Test
    fun a_tome_gives_its_skill_experience_in_its_levels_range_and_is_used_up() {
        TestUtils.getMockPlayer("trek-tome").use { p ->
            p.inventory.add(Item(7797))
            val before = p.skills.getExperience(Skills.WOODCUTTING)
            TrekTomes.read(p, Item(7797))
            val gained = p.skills.getExperience(Skills.WOODCUTTING) - before
            assertTrue(gained > 0)
            assertFalse(p.inventory.containsItem(Item(7797)))
        }
    }

    @Test
    fun every_follower_has_a_script_with_an_offer_and_a_thank_you() {
        for (f in TempleTrekking.FOLLOWERS) {
            val s = TrekScripts.BY_NPC[f.id]!!
            assertTrue(s.options.any { it.label.startsWith("I can take you") }, f.name)
            assertTrue(s.finish.isNotBlank(), f.name)
            assertTrue(s.chatter.isNotEmpty(), f.name)
            assertTrue(TrekScripts.BY_NPC[f.wrapper] === s, f.name)
        }
    }
}

package tests

import TestUtils
import content.data.Quests
import content.interfaces.BankedXp
import content.skill.prayer.Bones
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.scaling.XpRate

class BankedXpTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun Player.uses(slot: Int, id: Int) =
        BankedXp.items(BankedXp.ask(this, Skills.SKILL_NAME[slot])).associateBy { it.id }.getValue(id).uses
    private fun answer(p: Player, skill: String) = BankedXp.answer(BankedXp.ask(p, skill))

    @Test fun eachSkillReadsItsOwnTablesAtThePlayersRate() = TestUtils.getMockPlayer("bankedxp").use { p ->
        for (s in BankedXp.SKILLS) p.skills.setStaticLevel(s, 99)
        p.skills.experienceMultiplier = 2.0
        for (id in listOf(Items.IRON_ORE_440, Items.RAW_SHARK_383, Items.GRIMY_RANARR_207, Items.DRAGON_BONES_536, Items.UNCUT_RUBY_1619, Items.MAGIC_LOGS_1513)) p.bank.add(Item(id, 10))
        // ore into a bar, and the bar into what bars make
        val smelt = p.uses(Skills.SMITHING, Items.IRON_ORE_440).first { it.makes!!.id == Items.IRON_BAR_2351 }
        assertEquals(12.5 * XpRate.of(p, Skills.SMITHING), smelt.xp, 1e-6)
        val body = p.uses(Skills.SMITHING, Items.IRON_BAR_2351).first { it.makes!!.id == Items.IRON_PLATEBODY_1115 }
        assertEquals(5 to 125 * XpRate.of(p, Skills.SMITHING), body.take to body.xp)
        assertEquals(Items.STEEL_BAR_2353, p.uses(Skills.SMITHING, Items.IRON_ORE_440).first().makes!!.id)
        // a use of the most XP comes first: ranarr is a prayer potion, its vial and snape grass beside it
        val unf = p.uses(Skills.HERBLORE, content.skill.herblore.Herbs.RANARR.product.id).first()
        assertEquals(listOf(Items.VIAL_OF_WATER_227), unf.with.map { it.id })
        assertEquals(Items.SNAPE_GRASS_231, p.uses(Skills.HERBLORE, unf.makes!!.id).first().with.single().id)
        assertEquals(210 * XpRate.of(p, Skills.COOKING), p.uses(Skills.COOKING, Items.RAW_SHARK_383).single().xp, 1e-6)
        assertEquals(Items.RUBY_1603, p.uses(Skills.CRAFTING, Items.UNCUT_RUBY_1619).single().makes!!.id)
        assertEquals(Items.MAGIC_LONGBOW_U_70, p.uses(Skills.FLETCHING, Items.MAGIC_LOGS_1513).first().makes!!.id)
        val bury = Bones.DRAGON_BONES.experience * XpRate.of(p, Skills.PRAYER)
        assertEquals(listOf(bury, bury * 3.5, bury * 4), p.uses(Skills.PRAYER, Items.DRAGON_BONES_536).map { it.xp })
    }

    @Test fun aUseAboveTheLevelComesLast() = TestUtils.getMockPlayer("bankedlow").use { p ->
        p.skills.setStaticLevel(Skills.FLETCHING, 10)
        p.bank.add(Item(Items.LOGS_1511, 5))
        val uses = p.uses(Skills.FLETCHING, Items.LOGS_1511)
        assertEquals(uses.sortedByDescending { it.level <= 10 }, uses)
        assertEquals(Items.LONGBOW_U_48, uses.first().makes!!.id)
    }

    @Test fun theAnswerIsTheBanksAndAsksForDruidicRitual() = TestUtils.getMockPlayer("bankedjson").use { p ->
        p.bank.add(Item(Items.UNICORN_HORN_237, 3))
        p.bank.add(Item(Items.IRIT_POTIONUNF_101, 1))
        p.bank.add(Item(Items.MARRENTILL_POTIONUNF_93, 4))
        assertTrue("Druidic Ritual" in answer(p, "Herblore")["error"].toString())
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DRUIDIC_RITUAL), 100)
        val answer = JSONValue.parse(JSONValue.toJSONString(answer(p, "Herblore"))) as Map<*, *>
        // whole horns count for the dust they grind into
        assertEquals(3L, (answer["banked"] as Map<*, *>)[Items.UNICORN_HORN_DUST_235.toString()])
        val item = (answer["items"] as List<*>).map { it as Map<*, *> }.single { it["id"] == Items.MARRENTILL_POTIONUNF_93.toLong() }
        assertEquals(4L, item["amount"])
        for (s in listOf("Prayer", "Cooking", "Smithing", "Crafting", "Fletching")) assertEquals(emptyList<Any>(), answer(p, s)["items"], s)
    }
}

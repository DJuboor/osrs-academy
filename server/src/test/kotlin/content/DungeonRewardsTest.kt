package content

import TestUtils
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.Rewards
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Rewards trader's shop: tokens for items at their levels, experience one for one, and its interface's clicks. */
class DungeonRewardsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val made = ArrayList<Player>()

    private fun buyer(name: String, level: Int, tokens: Int) = TestUtils.getMockPlayer("dgr-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.inventory.clear()
        it.skills.setStaticLevel(Skills.DUNGEONEERING, level); it.skills.setLevel(Skills.DUNGEONEERING, level)
        Dungeoneering.addTokens(it, tokens)
    }

    @AfterEach fun after() { made.forEach { (it as AutoCloseable).close() } }

    private fun reward(id: Int) = Rewards.STOCK.first { it.id == id }

    @Test fun an_item_costs_its_tokens_at_its_level() {
        val rapier = reward(19749) // the chaotic rapier: 200,000 at 80
        val low = buyer("low", 79, 250_000)
        assertNotNull(Rewards.buy(low, rapier))
        assertEquals(250_000, Dungeoneering.tokens(low))
        val p = buyer("rich", 80, 250_000)
        assertNull(Rewards.buy(p, rapier))
        assertEquals(content.minigame.dungeoneering.RewardItems.FULL / 5, p.inventory.toArray().first { it?.id == 19749 }!!.charge)
        assertEquals(50_000, Dungeoneering.tokens(p))
        assertNotNull(Rewards.buy(p, rapier)) // 50,000 left
    }

    @Test fun experience_is_a_token_a_point() {
        val p = buyer("xp", 1, 1_000)
        val before = p.skills.getExperience(Skills.DUNGEONEERING)
        Rewards.buyXp(p, 400)
        assertEquals(before + 400, p.skills.getExperience(Skills.DUNGEONEERING), 1e-6)
        assertEquals(600, Dungeoneering.tokens(p))
        assertNotNull(Rewards.buyXp(p, 601))
    }

    @Test fun the_interface_selects_and_buys_through_its_confirm() {
        val p = buyer("iface", 30, 7_000)
        Rewards.open(p)
        assertTrue(p.interfaceManager.hasMainComponent(Rewards.IFACE))
        Rewards.click(p, Rewards.item(Rewards.STOCK.indexOf(reward(19733)))) // the arcane pulse necklace: 6,500 at 30
        Rewards.click(p, 64) // Buy
        Rewards.click(p, 48) // Confirm
        assertTrue(p.inventory.containsItem(Item(19733)))
        assertEquals(500, Dungeoneering.tokens(p))
    }

    @Test fun the_stock_fits_the_list_and_leaves_out_the_four() {
        assertTrue(Rewards.STOCK.size <= Rewards.CELLS)
        val names = Rewards.STOCK.map { core.api.itemDefinition(it.id).name.lowercase() }
        assertTrue(names.none { it in setOf("bonecrusher", "gem bag", "coal bag", "charming imp") })
        assertEquals(Rewards.STOCK.size, Rewards.STOCK.map { it.id }.toSet().size)
    }

    @Test fun the_sneakerpeeper_spawn_hatches_into_its_pet() {
        val p = buyer("pet", 80, 85_000)
        p.skills.setStaticLevel(Skills.SUMMONING, 80)
        assertNull(Rewards.buy(p, reward(20313)))
        p.familiarManager.summon(Item(20313), true, true) // what dropping it does (DropListener)
        assertEquals("Sneakerpeeper spawn", p.familiarManager.familiar.name)
        assertFalse(p.inventory.containsItem(Item(20313)))
    }
}

package core.bots

import TestUtils
import core.game.bots.AIPlayer
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** A bot dies as a person does, drops only what a shop or smith supplies and only to a person, and comes back with its kit. */
class BotDeathTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A bot at [at] in a whip and a rune platebody, carrying lobsters and death runes, skulled so nothing is kept. */
    private fun kittedBot(at: Location): AIPlayer = AIPlayer(at).also {
        it.equipment.replace(Item(Items.ABYSSAL_WHIP_4151), EquipmentContainer.SLOT_WEAPON)
        it.equipment.replace(Item(Items.RUNE_PLATEBODY_1127), EquipmentContainer.SLOT_CHEST)
        it.inventory.add(Item(Items.LOBSTER_379, 3), Item(Items.DEATH_RUNE_560, 50))
        it.skullManager.isSkulled = true
    }

    private fun groundAt(at: Location): List<Int> = GroundItemManager.getItems().filter { it.location == at }.map { it.id }

    private fun assertKitBack(bot: AIPlayer) {
        assertEquals(Items.ABYSSAL_WHIP_4151, bot.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id)
        assertEquals(Items.RUNE_PLATEBODY_1127, bot.equipment.get(EquipmentContainer.SLOT_CHEST)?.id)
        assertEquals(3, bot.inventory.getAmount(Items.LOBSTER_379))
        assertEquals(50, bot.inventory.getAmount(Items.DEATH_RUNE_560))
        assertEquals(bot.skills.maximumLifepoints, bot.skills.lifepoints)
        assertFalse(bot.skullManager.isSkulled)
    }

    @Test
    fun a_bot_killed_by_a_person_drops_what_a_shop_supplies_and_gets_its_kit_back() {
        val at = Location(3222, 3220, 0)
        val bot = kittedBot(at)
        TestUtils.getMockPlayer("botdeath-killer").use { killer ->
            try {
                val lying = GroundItemManager.create(Item(Items.IRON_DAGGER_1203), at, killer) // a person's drop, there before
                bot.skills.lifepoints = 0
                bot.finalizeDeath(killer)
                val ground = groundAt(at)
                for (id in listOf(Items.BONES_526, Items.RUNE_PLATEBODY_1127, Items.LOBSTER_379, Items.DEATH_RUNE_560)) assertTrue(id in ground, "$id on the ground: $ground")
                assertFalse(Items.ABYSSAL_WHIP_4151 in ground, "a whip it only wore for the look")
                // and what its death left is a bot's drop, all another bot may pick up; what lay there before is not
                val left = GroundItemManager.getItems().filter { it.location == at && it !== lying }
                assertTrue(left.size >= 4 && left.all { it in platform.bots.minigames.BotLoot.botDrops }, "the bot's drops marked: ${left.map { it.id }}")
                assertFalse(lying in platform.bots.minigames.BotLoot.botDrops, "a person's drop on the same tile taken for the bot's")
                assertKitBack(bot)
            } finally { AIPlayer.deregister(bot.uid) }
        }
    }

    @Test
    fun a_bot_killed_by_a_monster_drops_only_its_bones_and_gets_its_kit_back() {
        val at = Location(3222, 3224, 0)
        val bot = kittedBot(at)
        try {
            bot.finalizeDeath(NPC(NPCs.GOBLIN_101, at))
            assertEquals(listOf(Items.BONES_526), groundAt(at))
            assertKitBack(bot)
        } finally { AIPlayer.deregister(bot.uid) }
    }
}

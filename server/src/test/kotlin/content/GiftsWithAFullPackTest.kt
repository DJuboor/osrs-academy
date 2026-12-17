package content

import MockPlayer
import TestUtils
import content.area.feldip.GutanothChestInteractionHandler
import content.area.nardah.AliTheCarter
import content.area.pollniv.SnakeCharmerBasket
import content.quest.fishingcontest.DwarfDialogue
import core.game.dialogue.DialoguePlugin
import core.game.node.entity.npc.NPC
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** What someone gives a player whose pack is full lies at his feet, his to see and take, and nobody else's yet. */
class GiftsWithAFullPackTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val at = Location.create(3222, 3260, 0)

    /** Who of the one given them and a bystander has each of [ids] to take from the ground, after [give]. */
    private fun given(name: String, vararg ids: Int, give: (MockPlayer) -> Unit) =
        TestUtils.getMockPlayer("gift-$name").use { p -> TestUtils.getMockPlayer("gift-$name-by").use { other ->
            for (q in listOf(p, other)) { q.location = at; q.inventory.clear() }
            p.inventory.add(Item(Items.COINS_995, 5000))
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
            give(p)
            for (id in ids) assertEquals(listOf(true, false), listOf(p, other).map { GroundItemManager.get(id, at, it) != null }, "$name: item $id, for him and for a bystander")
            GroundItemManager.getItems().filter { it.location == at }.forEach { GroundItemManager.destroy(it) }
        } }

    private fun say(d: DialoguePlugin, stage: Int) {
        DialoguePlugin::class.java.getDeclaredField("npc").apply { isAccessible = true }.set(d, NPC(1, at))
        d.stage = stage
        d.handle(0, 1)
    }

    @Test fun the_dwarfs_fishing_pass() = given("pass", 27) { say(DwarfDialogue(it), 57) }

    @Test fun the_snake_charmers_flute_and_basket() =
        given("charm", Items.SNAKE_CHARM_4605, 4606) { say(SnakeCharmerBasket().AliTheSnakeCharmer(it), 7) }

    @Test fun the_carters_waterskin() = given("water", Items.WATERSKIN4_1823) { say(AliTheCarter(it), 6) }

    @Test fun the_gutanoth_chests_finds() =
        given("chest", Items.ROTTEN_APPLE_1984, Items.BONES_2530, Items.EMERALD_1605) { p ->
            val chest = GutanothChestInteractionHandler.ChestPulse(p, true, Scenery(2827, at))
            repeat(100) { chest.lootChest(p) }
            core.game.world.map.RegionManager.getLocalNPCs(at, 1).filter { it.id in listOf(119, 47, 1477, 1004) }.forEach { it.clear() }
        }
}

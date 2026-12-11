package content

import TestUtils
import content.minigame.troublebrewing.*
import content.minigame.troublebrewing.TroubleBrewing.Team
import core.api.inEquipment
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A short Trouble Brewing game: signing on, the still from ingredients to a packed bottle, sabotage and repair, the pay. */
class TroubleBrewingTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (content in listOf(TroubleBrewingListeners(), TroubleBrewingHooks(), TroubleBrewingArea())) ClassScanner.loadContentInterface(content)
        }
    }

    @BeforeEach
    fun shortGame() {
        TroubleBrewing.gameTicks = 400
        TroubleBrewing.intervalTicks = 0
        TroubleBrewing.halfwayTicks = 200
        TroubleBrewing.brewTicks = 5
        TroubleBrewing.cooldownTicks = 5
        TroubleBrewing.boilerBurnTicks = 10_000
        if (TroubleBrewing.running) TroubleBrewing.end()
        TroubleBrewing.waiting.values.forEach { it.clear() }
        TroubleBrewing.lastEnd = -100000
    }

    private fun cook(p: Player) { p.skills.setStaticLevel(Skills.COOKING, 40); p.skills.setLevel(Skills.COOKING, 40); p.location = TroubleBrewing.LOBBY }

    private fun settle(p: Player) {
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun startGame(red: Player, blue: Player) {
        assertTrue(TroubleBrewing.join(red, Team.RED))
        assertTrue(TroubleBrewing.join(blue, Team.BLUE))
        settle(red); settle(blue)
        TestUtils.advanceTicks(15, false)
        settle(red); settle(blue)
        assertTrue(TroubleBrewing.running, "both rooms hold someone: the game starts")
    }

    /** People first: bots waiting on a side don't close it to a person; people do. */
    @Test
    fun a_side_full_of_bots_still_takes_a_person() {
        TestUtils.getMockPlayer("tb-first").use { p ->
            cook(p)
            val bots = listOf("tb-bot-a", "tb-bot-b").map { TestUtils.getMockPlayer(it, isBot = true) }
            try {
                TroubleBrewing.waiting.getValue(Team.RED).addAll(bots)
                assertNull(TroubleBrewing.refusal(p, Team.RED), "two bots waiting kept a person off the side")
                TestUtils.getMockPlayer("tb-first-b").use { other ->
                    TroubleBrewing.waiting.getValue(Team.RED).add(other)
                    assertEquals(TroubleBrewing.Refusal.FULL, TroubleBrewing.refusal(p, Team.RED), "a person more on that side")
                }
            } finally { TroubleBrewing.waiting.values.forEach { it.clear() }; bots.forEach { (it as AutoCloseable).close() } }
        }
    }

    @Test
    fun the_recruiters_turn_away_a_hat_a_full_pack_and_a_poor_cook() {
        TestUtils.getMockPlayer("tb-refused").use { p ->
            p.location = TroubleBrewing.LOBBY
            assertEquals(TroubleBrewing.Refusal.COOKING, TroubleBrewing.refusal(p, Team.RED))
            cook(p)
            p.inventory.add(Item(995, 10))
            assertEquals(TroubleBrewing.Refusal.ITEMS, TroubleBrewing.refusal(p, Team.RED))
            p.inventory.clear()
            p.equipment.replace(Item(1153), core.game.container.impl.EquipmentContainer.SLOT_HAT)
            assertEquals(TroubleBrewing.Refusal.HAT, TroubleBrewing.refusal(p, Team.RED))
            p.equipment.clear()
            assertNull(TroubleBrewing.refusal(p, Team.RED))
            assertTrue(TroubleBrewing.join(p, Team.RED))
            settle(p)
            assertTrue(Team.RED.room.insideBorder(p.location), "Fancy Dan's room, got ${p.location}")
            assertTrue(inEquipment(p, Team.RED.hat), "in the crew's hat")
            TroubleBrewing.leave(p)
            assertFalse(inEquipment(p, Team.RED.hat), "the hat comes off on the way out")
        }
    }

    @Test
    fun a_bottle_brews_from_the_five_ingredients_is_packed_and_paid_for() {
        TestUtils.getMockPlayer("tb-red").use { red ->
            TestUtils.getMockPlayer("tb-blue").use { blue ->
                cook(red); cook(blue)
                startGame(red, blue)
                assertEquals(Team.RED, TroubleBrewing.teamOf(red))
                assertTrue(Team.RED.base.insideBorder(red.location), "at the north still, got ${red.location}")

                // Given lit boilers with three logs each
                for (b in Team.RED.boilers) {
                    repeat(3) { red.inventory.add(Item(TroubleBrewing.LOGS)); TroubleBrewing.useOnBoiler(red, TroubleBrewing.LOGS, Scenery(15903, b)) }
                    red.inventory.add(Item(TroubleBrewing.TINDERBOX))
                    TroubleBrewing.useOnBoiler(red, TroubleBrewing.TINDERBOX, Scenery(15903, b))
                    red.inventory.clear()
                }
                // When one of each ingredient (five buckets, three bowls of red water) goes in its hopper
                fun add(item: Int, n: Int, ing: TroubleBrewing.Ingredient) {
                    red.inventory.add(Item(item, n))
                    val hopper = Team.RED.hoppers.entries.first { it.value == ing }.key
                    assertTrue(TroubleBrewing.useOnHopper(red, item, Scenery(TroubleBrewing.HOPPER_RED, hopper)))
                }
                add(TroubleBrewing.BITTERNUT, 1, TroubleBrewing.Ingredient.BITTERNUT)
                add(TroubleBrewing.SWEETGRUBS, 1, TroubleBrewing.Ingredient.SWEETGRUBS)
                add(TroubleBrewing.SCRAPEY_BARK, 1, TroubleBrewing.Ingredient.BARK)
                add(TroubleBrewing.BUCKET_OF_WATER, 5, TroubleBrewing.Ingredient.WATER)
                add(TroubleBrewing.BOWL_RED_WATER, 3, TroubleBrewing.Ingredient.COLOUR)
                assertEquals(5, red.inventory.getAmount(TroubleBrewing.BUCKET), "the empty buckets come back")
                red.inventory.clear()
                assertTrue(TroubleBrewing.canBrew(Team.RED))

                // Then a bottle rolls onto the belt, the brewer takes it and packs it
                TestUtils.advanceTicks(TroubleBrewing.brewTicks + 2, false)
                assertTrue(TroubleBrewing.stills.getValue(Team.RED).bottle > 0, "a bottle on the belt")
                red.location = Location(3820, 3002, 0)
                TroubleBrewing.takeRum(red)
                assertTrue(red.inventory.contains(TroubleBrewing.RUM_RED, 1))
                TroubleBrewing.packRum(red, TroubleBrewing.RUM_RED, Scenery(TroubleBrewing.CRATE_RED, Team.RED.crates[0]))
                assertEquals(1, TroubleBrewing.stills.getValue(Team.RED).score)

                // And at the end: ten pieces of eight for the bottle plus one per thing put in, the crew's items gone
                val contribution = TroubleBrewing.crews.getValue(red).contribution
                TestUtils.advanceTicks(TroubleBrewing.gameTicks + 1, false)
                settle(red)
                assertFalse(TroubleBrewing.running)
                assertEquals(10 + minOf(100, contribution), red.inventory.getAmount(TroubleBrewing.PIECES_OF_EIGHT) + red.bank.getAmount(TroubleBrewing.PIECES_OF_EIGHT))
                assertFalse(inEquipment(red, Team.RED.hat))
                assertNull(TroubleBrewing.teamOf(red))
            }
        }
    }

    @Test
    fun a_torch_sets_the_other_still_alight_and_a_bucket_and_lumber_put_it_right() {
        TestUtils.getMockPlayer("tb-arson").use { red ->
            TestUtils.getMockPlayer("tb-fixer").use { blue ->
                cook(red); cook(blue)
                startGame(red, blue)
                red.skills.setStaticLevel(Skills.FIREMAKING, 99); red.skills.setLevel(Skills.FIREMAKING, 99)
                val hopper = Team.BLUE.hoppers.keys.first()
                val f = TroubleBrewing.facility(TroubleBrewing.HOPPER_BLUE, hopper)!!
                var tries = 0
                while (f.fire == 0 && tries++ < 200) {
                    if (!red.inventory.contains(TroubleBrewing.LIT_TORCH, 1)) red.inventory.add(Item(TroubleBrewing.LIT_TORCH))
                    TroubleBrewing.useOnFacility(red, TroubleBrewing.LIT_TORCH, Scenery(TroubleBrewing.HOPPER_BLUE, hopper))
                }
                assertTrue(f.fire > 0, "the hopper burns")
                assertFalse(TroubleBrewing.canBrew(Team.BLUE), "a burning hopper stops the still")

                // a torch on your own still does nothing
                TroubleBrewing.useOnFacility(blue, TroubleBrewing.LIT_TORCH, Scenery(TroubleBrewing.HOPPER_BLUE, hopper))
                blue.inventory.add(Item(TroubleBrewing.BUCKET_OF_WATER))
                TroubleBrewing.useOnHopper(blue, TroubleBrewing.BUCKET_OF_WATER, Scenery(TroubleBrewing.HOPPER_BLUE + 1, hopper))
                assertEquals(0, f.fire)
                assertTrue(f.damage > 0, "doused, it still needs patching")
                repeat(f.damage) {
                    blue.inventory.add(Item(TroubleBrewing.LUMBER_PATCH))
                    TroubleBrewing.useOnHopper(blue, TroubleBrewing.LUMBER_PATCH, Scenery(TroubleBrewing.HOPPER_BLUE + 4, hopper))
                }
                assertFalse(f.broken, "repaired")
            }
        }
    }

    @Test
    fun a_burnt_bridge_cannot_be_crossed_and_dying_is_safe() {
        val bridge = TroubleBrewing.BRIDGES[0]
        val f = TroubleBrewing.facility(TroubleBrewing.BRIDGE_RED, bridge[0])!!
        f.fire = 1
        assertTrue(TroubleBrewing.bridgeBlocked(bridge[1]))
        f.fire = 0; f.damage = 0
        assertFalse(TroubleBrewing.bridgeBlocked(bridge[1]))
        assertEquals(TroubleBrewing.Team.RED, TroubleBrewing.sideOf(bridge[0]))
        assertEquals(TroubleBrewing.Team.BLUE, TroubleBrewing.sideOf(TroubleBrewing.BRIDGES[3][0]))
        assertTrue(TroubleBrewing.burnChance(1) < 0.06 && TroubleBrewing.burnChance(99) > 0.43)
        assertEquals(6000, TroubleBrewing.price(8971))
        assertEquals(500, TroubleBrewing.price(8959))
    }
}

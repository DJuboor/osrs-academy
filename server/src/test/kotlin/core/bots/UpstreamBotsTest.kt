package core.bots

import TestUtils
import content.bots.CannonballSmelter
import content.bots.CowKiller
import content.bots.DraynorFisher
import content.bots.GreenDragonKiller
import content.item.AmmoMouldOnFurnace
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import content.area.varrock.GrandExchangeShortcut
import core.game.bots.AIPlayer
import core.game.bots.CombatBotAssembler
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.bots.SkillingBotAssembler
import core.game.node.entity.combat.CombatStyle
import core.game.node.item.Item
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Upstream's area scripts get where they are going, as a watched world showed they did not. */
class UpstreamBotsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin(), content.skill.smithing.FurnaceOptionPlugin())
            ClassScanner.loadContentInterface(GrandExchangeShortcut())
            ClassScanner.loadContentInterface(AmmoMouldOnFurnace())
        }
    }

    private val running = ArrayList<Script>()

    @AfterEach
    fun tidy() {
        for (s in running) { s.running = false; s.bot.pulseManager.clear(); AIPlayer.deregister((s.bot as AIPlayer).uid) }
        running.clear()
    }

    private fun <S : Script> start(script: S, bot: AIPlayer): S { GeneralBotCreator(script, bot); running.add(script); return script }

    /** Ticks until [cond] holds, at most [max]; the number of ticks it took. */
    private fun until(max: Int, what: String, cond: () -> Boolean): Int {
        // the world's GBCTick resets the cap of 75 bot scripts a tick; no tick listeners run here
        for (i in 0 until max) { if (cond()) return i; GeneralBotCreator.botPulsesTriggeredThisTick = 0; TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what")
        return max
    }

    private fun dragonKiller(at: Location) = start(GreenDragonKiller(CombatStyle.MELEE), CombatBotAssembler().assembleMeleeDragonBot(CombatBotAssembler.Tier.MED, at))

    /** A ranged bot held Integer.MAX_VALUE bolts or arrows: 2.15B gp on the richest board, at the stack's limit; and asking for a crossbow gave a bow. */
    @Test
    fun a_crossbow_bots_bolts_are_an_ordinary_stack() {
        for (crossbow in listOf(true, false)) {
            val bot = CombatBotAssembler().assembleRangedBot(CombatBotAssembler.Tier.MED, Location(3222, 3218, 0), crossbow = crossbow)
            try {
                val ammo = bot.equipment.get(core.game.container.impl.EquipmentContainer.SLOT_ARROWS)
                assertEquals(if (crossbow) org.rs09.consts.Items.BRONZE_BOLTS_877 else org.rs09.consts.Items.BRONZE_ARROW_882, ammo?.id, "crossbow=$crossbow")
                assertTrue(ammo!!.amount <= 100_000, "ammo: ${ammo.amount}")
            } finally { AIPlayer.deregister(bot.uid) }
        }
    }

    @Test
    fun a_dragon_killer_on_its_way_to_the_exchange_goes_through_the_underwall_tunnel() {
        // where all six of the dev world's dragon killers stood for good, a tile short of a tile nobody can stand on
        val s = dragonKiller(Location(3135, 3516, 0))
        s.state = GreenDragonKiller.State.TO_GE
        until(400, "through the tunnel to the exchange side, at ${s.bot.location}") { s.bot.location.x >= 3143 }
    }

    @Test
    fun a_dragon_killer_back_at_its_post_after_a_death_goes_back_to_the_dragons() {
        val s = dragonKiller(Location(3093, 3491, 0)) // its spawn, where a death puts it
        s.bot.inventory.add(Item(s.food, 10))
        s.state = GreenDragonKiller.State.KILLING
        s.tick()
        assertEquals(GreenDragonKiller.State.TO_DRAGONS, s.state, "it stays to attack dragons that are not there")
    }

    @Test
    fun a_dragon_killer_chased_off_by_a_person_keeps_playing() {
        val s = dragonKiller(Location(3165, 3482, 0))
        s.state = GreenDragonKiller.State.REFRESHING
        until(100, "selling up, state ${s.state}") { s.state != GreenDragonKiller.State.REFRESHING }
        assertTrue(s.running, "its script still runs")
        assertEquals(GreenDragonKiller.State.TO_GE, s.state)
    }

    @Test
    fun a_cow_killer_climbs_to_the_bank_from_where_the_castle_stairs_set_it_down() {
        val up = start(CowKiller(), CombatBotAssembler().produce(CombatBotAssembler.Type.MELEE, CombatBotAssembler.Tier.LOW, Location(3207, 3227, 1))!!)
        up.state = CowKiller.State.TO_BANK
        until(400, "up to the bank, at ${up.bot.location}") { up.bot.location.z == 2 }
        val down = start(CowKiller(), CombatBotAssembler().produce(CombatBotAssembler.Type.MELEE, CombatBotAssembler.Tier.LOW, Location(3206, 3228, 2))!!)
        down.state = CowKiller.State.BACK_TO_COWS
        until(600, "down to the ground floor, at ${down.bot.location}") { down.bot.location.z == 0 }
    }

    @Test
    fun a_draynor_fisher_walks_out_of_the_bank_to_the_fishing_spots() {
        val s = start(DraynorFisher(), SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.POOR, Location(3094, 3245, 0)))
        until(400, "out to the spots, at ${s.bot.location}") { s.fishingZone.insideBorder(s.bot) }
    }

    @Test
    fun a_seers_flax_spinner_left_at_the_exchange_goes_back_to_seers() {
        // One stood at the exchange's counter heading for the flax, its path 435 tiles past the pathfinder's
        // reach, logging "Pathfinding distance exceeds server max" for hours
        val s = start(content.bots.SeersFlax(), SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.POOR, Location(3165, 3487, 0)))
        assertTrue(s.bot.inventory.freeSlots() > 0, "the empty-handed resident should return to the field")
        // a bot idles 20-50 ticks on a one-in-ten roll each tick (GeneralBotCreator): room for a few rolls before its teleport
        until(200, "back at Seers', at ${s.bot.location}") { s.bot.location.withinDistance(Location(2730, 3460, 0), 60) }
    }

    @Test
    fun a_cannonball_smelter_with_its_ore_makes_cannonballs() {
        val s = start(CannonballSmelter(), SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.POOR, Location(2973, 3372, 0)))
        s.bot.inventory.add(Item(Items.IRON_ORE_440, 9), Item(Items.COAL_453, 18))
        s.state = CannonballSmelter.State.TO_FURNACE
        s.tick()
        TestUtils.advanceTicks(60, false)
        assertTrue(s.bot.inventory.getAmount(Items.STEEL_BAR_2353) > 0, "no bars after its own tick: pulse ${s.bot.pulseManager.current}, ores ${s.bot.inventory.getAmount(Items.IRON_ORE_440)}")
        until(1500, "cannonballs made, state ${s.state} at ${s.bot.location}, held ${s.bot.inventory.toArray().filterNotNull()}") { s.bot.inventory.getAmount(Items.CANNONBALL_2) > 0 }
    }

    @Test
    fun a_bot_that_logs_out_leaves_nothing_of_itself_in_the_bots_drop_list() {
        val bot = SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.POOR, Location(3222, 3218, 0))
        core.game.bots.AIRepository.addItem(core.game.node.item.GroundItemManager.create(Item(Items.BONES_526), bot.location, bot))
        assertNotNull(core.game.bots.AIRepository.getItems(bot))
        AIPlayer.deregister(bot.uid)
        assertFalse(core.game.bots.AIRepository.groundItems.containsKey(bot), "a logged-out bot is not kept by its drops")
    }

    @Test
    fun people_board_a_pest_control_lander_before_its_bots() {
        val lander = content.minigame.pestcontrol.PestControlActivityPlugin()
        val bots = List(30) { TestUtils.getMockPlayer("pcbot$it", isBot = true) }
        lander.waitingPlayers.addAll(bots.take(15))
        val person = TestUtils.getMockPlayer("pcperson")
        lander.waitingPlayers.add(person)
        lander.waitingPlayers.addAll(bots.drop(15))
        assertSame(person, lander.waitingPlayers.poll(), "the person is first of the 25 seats")
        (bots + person).forEach { it.close() }
    }
}

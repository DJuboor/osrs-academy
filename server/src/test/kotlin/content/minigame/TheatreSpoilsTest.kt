package content.minigame

import TestUtils
import content.minigame.theatreofblood.*
import content.minigame.theatreofblood.Theatre.Mode
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinderWindow
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** What the Theatre of Blood gives besides its fights: the supply chests, the bandages, the Dawnbringer and the vault. */
class TheatreSpoilsTest {
    private fun go(n: Int) = TheatreRig.go(n)

    /** [place]'s boss beaten by [p]. */
    private fun beaten(name: String, place: Theatre.Place, mode: Mode, block: (Player, Theatre.Room) -> Unit) = TheatreRig.fighting<Theatre.Room>(name, place, mode) { p, r ->
        p.inventory.clear()
        p.skills.lifepoints = 20; p.skills.prayerPoints = 1.0; p.settings.specialEnergy = 0
        r.raid.helped += p
        r.boss!!.impactHandler.manualHit(p, 99999, HitsplatType.NORMAL)
        go(1)
        assertTrue(r.over)
        block(p, r)
    }

    @Test fun aWonRoomRestoresTheTeamAndItsChestSellsForPoints() = beaten("spoil-chest", Bloat.PLACE, Mode.NORMAL) { p, r ->
        assertEquals(99, p.skills.lifepoints); assertEquals(99.0, p.skills.prayerPoints); assertEquals(100, p.settings.specialEnergy)
        p.location = r.local(12, 31)
        val chest = getScenery(r.local(5, 33))!!
        assertEquals(Supplies.CHEST, chest.id)
        assertTrue(Pathfinder.find(p, chest).let { it.isSuccessful && !it.isMoveNear }, TheatreRig.map(r, 1..20, 24..40))
        assertEquals(13, r.raid.points[p])
        r.chest!!.open(p)
        val shop = p.getAttribute<core.game.shops.Shop>("shop")!!
        fun slot(id: Int) = Supplies.STOCK.indexOfFirst { it.id == id }
        assertEquals("3 points", shop.getBuyPrice(p, slot(Items.SARADOMIN_BREW4_6685)).let { "${it.amount} ${it.name}" })
        shop.buy(p, slot(Items.SARADOMIN_BREW4_6685), 5) // as many as the points pay for
        assertEquals(4, amountInInventory(p, Items.SARADOMIN_BREW4_6685)); assertEquals(1, r.raid.points[p])
        platform.agent.Economy.shopView(p).let { assertEquals("Supplies", it["shop"]); assertEquals(1, it["points"], "an agent sees what is left") }
        r.raid.points[p] = 5
        repeat(2) { shop.buy(p, slot(Items.SUPER_ENERGY4_3016), 1) }
        assertEquals(1, amountInInventory(p, Items.SUPER_ENERGY4_3016)); assertEquals(4, r.raid.points[p])
        assertEquals(-1, shop.getSellPrice(p, 0).second.amount)
        assertNotNull(p.getAttribute<Any>("hinticon"), "an arrow over the way on")
    }

    @Test fun entryModesChestHoldsBandagesThatHealAndStayInTheTheatre() = beaten("spoil-aid", Sotetseg.PLACE, Mode.ENTRY) { p, r ->
        p.location = r.local(15, 12)
        assertTrue(Pathfinder.find(p, getScenery(r.local(17, 5))!!).let { it.isSuccessful && !it.isMoveNear }, TheatreRig.map(r, 5..26, 1..20))
        r.chest!!.open(p); r.chest!!.open(p)
        assertEquals(Supplies.FULL_CHEST, amountInInventory(p, Supplies.BANDAGES))
        p.skills.lifepoints = 50; p.skills.prayerPoints = 10.0
        content.data.consumables.Consumables.getConsumableById(Supplies.BANDAGES).consumable.consume(p.inventory.get(0), p)
        assertEquals(70, p.skills.lifepoints); assertEquals(41.0, p.skills.prayerPoints)
        assertEquals(99 + 18, p.skills.getLevel(Skills.ATTACK)); assertEquals(103, p.skills.getLevel(Skills.MAGIC))
        assertEquals(9, amountInInventory(p, Supplies.BANDAGES))
        assertEquals(mapOf("x" to r.local(15, 5).x, "y" to r.local(15, 5).y), r.observe(p)["wayOn"])
        r.raid.out(p)
        assertEquals(0, amountInInventory(p, Supplies.BANDAGES))
    }

    @Test fun theWayOnIsNamedFromWhereThePlayerStands() {
        val door = Location(159, 36)
        for ((x, y, way) in listOf(Triple(156, 27, "north"), Triple(161, 27, "north"), Triple(150, 27, "north-east"), Triple(170, 36, "west"), Triple(159, 50, "south")))
            assertEquals(way, Theatre.way(Location(x, y), door), "from $x $y")
    }

    /** A passage is a box nobody sees: all but clear (253), since clients keep what is wholly clear (255) from the mouse. */
    @Test fun aPassageCanBeClicked() {
        val def = core.cache.def.impl.SceneryDefinition.forId(Theatre.PASSAGE)
        assertEquals(listOf("Enter", "Quick-Enter"), def.options.take(2))
        val model = core.cache.Cache.getIndexes()[7].getFileData(def.modelIds.single(), 0).toList()
        assertTrue(model.windowed(12).any { faces -> faces.all { it == 253.toByte() } }, "its twelve faces")
    }

    @Test fun theSkeletonHoldsOneDawnbringerAndTheDoorLeadsOn() = beaten("spoil-staff", Xarpus.PLACE, Mode.ENTRY) { p, r ->
        p.location = r.local(34, 40)
        for ((x, y) in listOf(35 to 45, 33 to 48)) assertTrue(Pathfinder.find(p, getScenery(r.local(x, y))!!).let { it.isSuccessful && !it.isMoveNear }, "$x $y\n" + TheatreRig.map(r, 20..48, 24..52))
        Dawnbringer.take(p); Dawnbringer.take(p)
        assertEquals(1, amountInInventory(p, Dawnbringer.ID))
        assertEquals("won: walk to wayOn and Enter the Door to go on", r.observe(p)["fight"])
        r.goOn(p); TheatreRig.land(p)
        assertTrue(Theatre.room(p) is Verzik.Fight)
        Theatre.room(p)!!.raid.out(p)
        assertFalse(Dawnbringer.has(p))
    }

    @Test fun theVaultHasAChestForEachAndKeepsWhatIsntTaken() = TheatreRig.inRoom<Theatre.Room>("spoil-vault", Verzik.PLACE, Mode.NORMAL) { p, r ->
        r.raid.helped += p
        r.raid.go(p, Vault.PLACE); TheatreRig.land(p); go(1)
        val v = Theatre.room(p) as Vault.Room
        assertTrue(Vault.owed(p).size in 1..3)
        for ((x, y) in listOf(33 to 42, 37 to 17, 46 to 27)) assertTrue(Pathfinder.find(p, getScenery(v.local(x, y))!!).let { it.isSuccessful && !it.isMoveNear }, "$x $y\n" + TheatreRig.map(v, 14..52, 10..48))
        val chest = getScenery(v.local(33, 42))!!
        assertEquals(Vault.SHUT, chest.id)
        while (freeSlots(p) > 0) addItem(p, Items.SPADE_952)
        val owed = Vault.owed(p).map { it.id to it.amount }
        v.open(p, chest)
        assertEquals(owed, Vault.owed(p).map { it.id to it.amount })
        assertEquals(Vault.OPEN, getScenery(v.local(33, 42))?.id)
        p.inventory.clear()
        v.out(p)
        Vault.claim(p)
        for ((id, n) in owed) assertEquals(n, amountInInventory(p, id))
        assertTrue(Vault.owed(p).isEmpty()); assertNull(Theatre.room(p))
    }

    @Test fun theNoticeBoardListsTheTheatresParties() {
        Lobby().defineListeners()
        TestUtils.getMockPlayer("spoil-board").use { p ->
            p.location = Lobby.OUTSIDE.transform(0, -1, 0)
            assertTrue(InteractionListeners.run(Lobby.BOARD, IntType.SCENERY, "read", p, Scenery(Lobby.BOARD, Lobby.OUTSIDE)))
            go(2)
            assertTrue(GroupFinderWindow.isOpen(p))
            assertEquals("tob", GroupFinderWindow.state(p).let { Activities.tab(it.tab)[it.sel[it.tab]].key })
        }
    }

    @Test fun burghDeRottsBoatAndTheDrainLeadToTheTheatre() {
        go(1) // the rig's world
        core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.darknessofhallowvale.DarknessOfHallowvale())
        content.quest.darknessofhallowvale.HallowvaleListeners().let { it.defineListeners(); it.defineDestinationOverrides() }; Lobby().defineListeners()
        TestUtils.getMockPlayer("spoil-boat").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.DARKNESS_OF_HALLOWVALE), 100)
            fun click(id: Int, at: Location, option: String) {
                val s = getScenery(at)!!
                assertEquals(id, s.id)
                if (at.x > 3560) assertTrue(Pathfinder.find(p, s).let { it.isSuccessful && !it.isMoveNear }, "$at")
                assertTrue(InteractionListeners.run(id, IntType.SCENERY, option, p, s))
            }
            p.location = Location.create(3525, 3170, 0) // beside the boat
            InteractionListeners.run(17955, IntType.SCENERY, "board", p, Scenery(17955, Location.create(3522, 3169, 0)))
            go(5)
            p.dialogueInterpreter.actions.last().handle(p, 3)
            go(8); TheatreRig.land(p)
            assertEquals(Lobby.OUTSIDE, p.location, "in the courtyard, by the way in")
            p.location = Location.create(3662, 3210, 0); click(45056, Location.create(3662, 3211, 0), "squeeze-through"); go(5); TheatreRig.land(p)
            assertEquals(Location.create(3662, 3215, 0), p.location)
            click(45056, Location.create(3662, 3215, 0), "squeeze-through"); go(5); TheatreRig.land(p)
            assertEquals(Location.create(3662, 3210, 0), p.location)
            assertEquals(Lobby.LANDING, InteractionListeners.getOverride(IntType.SCENERY.ordinal, 17955, "board")!!(p, getScenery(3659, 3173, 0)!!))
            p.location = Lobby.LANDING; click(17955, Location.create(3659, 3173, 0), "board"); go(12); TheatreRig.land(p)
            assertEquals(Location.create(3527, 3174, 0), p.location)
        }
    }

    @Test fun oneWhoNeverStruckABlowHasACabbage() = assertEquals(listOf(Items.CABBAGE_1965), Vault.roll(Mode.NORMAL, false).map { it.id })
}

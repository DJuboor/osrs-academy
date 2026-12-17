package tests

import ClientView
import MockPlayer
import TestUtils
import com.moandjiezana.toml.Toml
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.ResourceListeners
import core.game.component.Component
import core.game.component.ComponentDefinition
import core.game.component.InterfaceType
import core.game.global.action.PickupHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.combat.graves.GraveType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.SceneryBuilder
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import org.rs09.consts.Components
import org.rs09.consts.Items
import platform.scaling.Preset
import platform.scaling.Scaling

/** What each player's client shows is what the server holds for him ([ClientView]), through real play. */
class ClientViewTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); ResourceListeners().defineListeners() } }

    private val out = java.io.File("target/clientview-play.txt")
    private val made = ArrayList<MockPlayer>()
    private val field = Location.create(3222, 3260, 0)

    private fun tick(n: Int = 1) = TestUtils.advanceTicks(n, false)

    /** A player standing at [at], his client followed. */
    private fun watched(name: String, at: Location = field): Pair<MockPlayer, ClientView> {
        val p = TestUtils.getMockPlayer("cv-$name", rights = Rights.REGULAR_PLAYER).also { made += it }
        p.location = at
        tick()
        return p to ClientView.watch(p).also { tick(2) }
    }

    private fun to(p: MockPlayer, l: Location) { p.properties.teleportLocation = l; tick() }

    @AfterEach fun after() { made.forEach { it.close() }; made.clear(); tick(2) }

    /** The view itself: a packet kept from the client is a difference, named. */
    @Test fun a_thing_the_client_was_never_told_of_is_named() {
        val (p, view) = watched("untold")
        assertTrue(view.differences().isEmpty(), "${view.differences()}")
        val spot = field.transform(2, 0, 0)
        spot.chunk.items.add(GroundItem(Item(Items.ABYSSAL_WHIP_4151), spot, 1000, p))
        tick(2)
        assertEquals(listOf("item ${Items.ABYSSAL_WHIP_4151} at $spot not shown (1 there)"), view.differences().map { it.toString() })
        assertTrue(view.found.values.single().contains("item ${Items.ABYSSAL_WHIP_4151}"))
        spot.chunk.items.clear()
    }

    /** [block] on a world whose waits are stretched, as on a faster tick. */
    private fun stretched(block: () -> Unit) =
        try { Preset.apply(Toml().read("[world]\nwait_scale = 1.5")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    /** A drop is its owner's alone, then everyone's, then gone: each is told as it happens, once. */
    @Test fun a_drop_is_published_to_the_others_and_decays_for_all() = stretched {
        val (a, mine) = watched("owner"); val (_, others) = watched("other", field.transform(1, 0, 0))
        val coal = GroundItemManager.create(Item(Items.COAL_453, 5), field.transform(2, 0, 0), a)
        tick(2)
        assertEquals(listOf(0, 0), listOf(mine, others).map { it.differences().size }, "while it is the owner's")
        tick(Scaling.waits(200) - 2)
        assertTrue(!coal.isActive, "gone by now")
        tick(2)
        listOf(mine, others).forEach { it.assertTold("a drop's life") }
    }

    /** One whose time or privacy is set after it lies there is told of by what it is then. */
    @Test fun an_item_changed_after_it_landed_is_told_of_as_it_is() {
        val (a, mine) = watched("changer"); val (_, others) = watched("watcher")
        GroundItemManager.create(Item(Items.COAL_453), field, a).decayTime = 60
        GroundItemManager.create(Item(Items.IRON_ORE_440), field, null).forceVisible = true
        GroundItemManager.create(Item(Items.COPPER_ORE_436), field, a).isRemainPrivate = true
        val later = GroundItemManager.create(Item(Items.TIN_ORE_438), field, a)
        tick(3)
        later.decayTime = 60
        GroundItemManager.increase(Item(Items.COPPER_ORE_436, 3), field, a)
        tick(3)
        listOf(mine, others).forEach { it.assertTold("set after landing") }
        tick(80)
        listOf(mine, others).forEach { it.assertTold("decayed") }
    }

    /** Nobody's item is everyone's, not a thing no player can see until its last minute. */
    @Test fun an_item_of_nobodys_is_everyones_at_once() {
        val (_, view) = watched("finder")
        GroundItemManager.create(Item(Items.COAL_453), field)
        tick(3)
        view.assertTold("nobody's item")
    }

    /** What lands as its owner arrives or leaves is drawn once, where it lies, and is gone from his sight once it goes while he is far off. */
    @Test fun a_drop_made_on_the_move_is_drawn_once_where_it_lies() {
        val (p, view) = watched("mover")
        val far = field.transform(40, 0, 0)
        GroundItemManager.create(Item(Items.COAL_453), far.transform(20, 0, 0), p)
        to(p, far)
        GroundItemManager.create(Item(Items.COPPER_ORE_436), far, p)
        p.properties.teleportLocation = Location.create(3093, 3493, 0)
        tick(3)
        view.assertTold("dropped and gone")
        GroundItemManager.create(Item(Items.TIN_ORE_438), field, p)
        to(p, field)
        tick(2)
        val lies = GroundItemManager.create(Item(Items.IRON_ORE_440), field, p)
        to(p, field.transform(24, 0, 0))
        GroundItemManager.destroy(lies)
        to(p, field)
        tick(2)
        view.assertTold("back again")
    }

    /** A grave's life: raised, read of time, blessed, fallen. */
    @Test fun a_graves_items_are_its_owners_to_see_until_they_are_anyones() {
        val (p, view) = watched("dead"); val (_, other) = watched("mourner")
        val grave = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        grave.initialize(p, field, arrayOf(Item(Items.RUNE_SCIMITAR_1333), Item(Items.COAL_453, 3)))
        tick(3)
        grave.addTime(100)
        tick(3)
        grave.collapse()
        tick(Scaling.waits(300) + 4)
        listOf(view, other).forEach { it.assertTold("a grave") }
        val second = GraveController.produceGrave(GraveType.MEM_PLAQUE)
        second.initialize(p, field, arrayOf(Item(Items.RUNE_SCIMITAR_1333)))
        tick(3)
        val moved = GraveController.move(second, field.transform(3, 3, 0))
        tick(3)
        moved.demolish()
        tick(90)
        listOf(view, other).forEach { it.assertTold("a moved grave, demolished") }
    }

    /** A tree cut and grown again, scenery put up and taken down, and the same seen by one who comes back to it. */
    @Test fun scenery_changes_and_comes_back() {
        val (_, stays) = watched("stays"); val (p, leaves) = watched("leaves")
        val trees = (-12..12).flatMap { x -> (-12..12).mapNotNull { y -> field.transform(x, y, 0).let { RegionManager.getObject(it) } } }.filter { it.name == "Tree" }.distinct().take(3)
        assertTrue(trees.size == 3, "trees by the field")
        trees.forEach { SceneryBuilder.replace(it, it.transform(1342), 12) }
        val stall = SceneryBuilder.add(core.game.node.scenery.Scenery(2561, field.transform(0, 2, 0)))
        tick(3)
        to(p, Location.create(3093, 3493, 0)); tick(2)
        SceneryBuilder.remove(stall)
        tick(12)
        to(p, field); tick(3)
        listOf(stays, leaves).forEach { it.assertTold("trees and a stall") }
    }

    /** The first to come in sight of a sleeping region sees what its load puts up over the cache's map: the bank chest in Stealing Creation's camp. */
    @Test fun the_first_to_see_a_region_sees_its_overrides() {
        val (p, view) = watched("first")
        val chest = Location.create(3138, 3628, 0)
        val camp = RegionManager.forId(chest.regionId)
        assertTrue(!camp.isLoaded, "nobody has seen it")
        to(p, chest.transform(-40, 0, 0))
        tick(3)
        assertTrue(camp.isLoaded && camp.id != p.location.regionId, "in sight from the next region")
        assertEquals(4483, RegionManager.getObject(chest)?.id)
        view.assertTold("the camp come in sight")
    }

    /** Two players in a busy place: all about them killed and looted, some left to come back, the one gone and returned, the other there throughout. */
    private fun raid(place: String, at: Location) {
        val (a, mine) = watched("$place-a", at); val (b, theirs) = watched("$place-b", at.transform(1, 0, 0))
        for (p in listOf(a, b)) { p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.inventory.clear() }
        val killed = ArrayList<NPC>()
        repeat(12) { i ->
            val n = RegionManager.getLocalNPCs(at, 14).firstOrNull { it.isActive && !it.isInvisible && it.definition.hasAction("attack") && it !in killed } ?: return@repeat
            killed += n
            n.impactHandler.disabledTicks = 0
            n.impactHandler.manualHit(if (i % 2 == 0) a else b, n.skills.lifepoints, HitsplatType.NORMAL)
            tick(if (i % 3 == 0) 1 else 8)
            listOf(a, b).forEach { it.skills.lifepoints = 990 }
            for (g in GroundItemManager.getItems().filter { it.location.withinDistance(at, 14) && i % 2 == 0 }) PickupHandler.take(if (g.droppedBy(a)) a else b, g)
        }
        assertTrue(killed.isNotEmpty(), "nothing to fight at $place")
        to(a, at.transform(0, 45, 0)); tick(4)
        to(a, at)
        repeat(40) { tick(); listOf(a, b).forEach { it.skills.lifepoints = 990 } }
        listOf(mine, theirs).forEach { it.assertTold(place) }
    }

    @Test fun graardors_room() = raid("bandos", Location.create(2870, 5358, 2))
    @Test fun the_slayer_tower() = raid("tower", Location.create(3420, 3550, 0))

    /** The screen: a window, an overlay and its text, one given way to one that stands elsewhere, the chatbox, a tab and a hint arrow, each opened and gone. */
    @Test fun what_is_open_on_the_screen_is_what_the_server_has_open() {
        val (p, view) = watched("screen")
        val m = p.interfaceManager
        val at = listOf(InterfaceType.OVERLAY, InterfaceType.OVERLAY_B).map { t -> ComponentDefinition.getDefinitions().entries.first { it.value.type == t && it.value.isWalkable && it.key != 170 }.key }
        m.openOverlay(Component(at[0])); tick(2)
        m.openOverlay(Component(at[1])); tick(2)
        m.closeOverlay(); tick(2)
        m.openComponent(Components.BANK_V2_MAIN_762); tick(2)
        m.open(Component(Components.SKILL_GUIDE_V2_499)); tick(2)
        m.close(); tick(2)
        // in the fixed frame an overlay of the second kind has the main window's place
        m.openOverlay(Component(at[1]))
        p.packetDispatch.sendString("Level: 12", at[1], 1); p.packetDispatch.sendInterfaceConfig(at[1], 2, true); tick(2)
        m.openComponent(Components.BANK_V2_MAIN_762); tick(2)
        m.close(); tick(2)
        m.openComponent(Components.BANK_V2_MAIN_762); p.packetDispatch.sendString("Level: 13", at[1], 1); tick(2)
        m.close(); tick(2)
        m.openComponent(Components.BANK_V2_MAIN_762); tick(2)
        m.closeOverlay(); tick(2)
        m.openOverlay(Component(at[1])); m.close(); tick(2)
        m.openComponent(Components.BANK_V2_MAIN_762); m.close(); tick(2)
        m.closeOverlay(); tick(2)
        m.openChatbox(Components.OBJDIALOG_389); tick(2)
        m.closeChatbox(); tick(2)
        m.openSingleTab(Component(Components.BANK_V2_SIDE_763)); tick(2)
        m.closeSingleTab(); tick(2)
        m.removeTabs(7, 12); tick(2)
        m.restoreTabs(); tick(2)
        val arrows = (1..4).map { HintIconManager.registerHintIcon(p, field.transform(it, 0, 0)) }; tick(2)
        arrows.forEach { HintIconManager.removeHintIcon(p, it) }; tick(2)
        view.assertTold("windows opened and closed")
    }

    private fun floor(name: String, s: DungeonSettings, size: Int, seed: Long) {
        val play = PartyFloor("cv-$name", s, size, seed) { out.appendText("  $name seed $seed: $it\n") }
        val began = System.nanoTime()
        try { play.play() } finally {
            out.appendText("$name seed $seed ${(System.nanoTime() - began) / 1_000_000} ms\n")
            play.views.forEach { v -> v.found.values.take(60).forEach { out.appendText("$name seed $seed ${v.player.name} $it\n") } }
        }
        play.views.forEach { it.assertTold("$name, seed $seed") }
    }

    /** The other busy places, with -Dclient.places. */
    @EnabledIfSystemProperty(named = "client.places", matches = ".*")
    @Test fun every_busy_place() {
        val places = mapOf("kree" to Location.create(2832, 5302, 2), "zilyana" to Location.create(2899, 5266, 0), "kril" to Location.create(2925, 5325, 2),
            "gwd" to Location.create(2882, 5310, 2), "kbd" to Location.create(2271, 4698, 0), "corp" to Location.create(2990, 4383, 2), "dks" to Location.create(2912, 4446, 0),
            "barrows" to Location.create(3551, 9694, 0), "kq" to Location.create(3485, 9510, 2), "tzhaar" to Location.create(2440, 5170, 0), "chaos" to Location.create(3280, 3910, 0),
            "taverley" to Location.create(2880, 9800, 0), "edgeville" to Location.create(3097, 9868, 0), "lumbridge" to field)
        val differ = places.mapNotNull { (name, at) -> try { raid(name, at); null } catch (e: AssertionError) { e.message } finally { after() } }
        out.appendText(differ.joinToString("\n", postfix = "\n"))
        assertTrue(differ.isEmpty(), differ.joinToString("\n"))
    }

    @Test fun a_floor_alone() = floor("solo", DungeonSettings(1, 6, DungeonSize.SMALL, 1), 1, 1)
    @Test fun a_floor_of_two() = floor("two", DungeonSettings(1, 1, DungeonSize.SMALL, 2), 2, 2)
}

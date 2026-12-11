package content

import TestUtils
import content.minigame.dungeoneering.Crafts
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Hunting
import content.minigame.dungeoneering.Mastyx
import core.api.findLocalNPCs
import core.game.node.entity.npc.NPC
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Resource
import content.minigame.dungeoneering.ResourceListeners
import content.minigame.dungeoneering.RoomRole
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** A floor's resources: the start room's stations by complexity, what normal rooms grow, and gathering them until spent. */
class DungeonResourcesTest {
    companion object { init { TestUtils.preTestSetup(); ResourceListeners().defineListeners() } }

    private fun withFloor(tag: String, complexity: Int, seed: Long = 1, body: (Player, Dungeon) -> Unit) {
        val p = TestUtils.getMockPlayer("dg-res-$tag-$seed")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(1, complexity, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
            TestUtils.advanceTicks(2, false)
            p.inventory.clear(); p.equipment.clear() // the kit wields its tools
            for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            body(p, d)
            d.leave(p, false)
        } finally { p.pulseManager.clear(); p.scripts.reset(); p.close() }
    }

    /** Every loc of the 601 id [id601] standing in [room]. */
    private fun locs(d: Dungeon, room: Int, id601: Int): List<Scenery> {
        val b = d.map.roomBase(room)
        return (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.x + x, b.y + y, 0, Dg.loc(id601)) } }
    }

    @Test fun the_start_room_grows_its_stations_with_the_complexity() {
        // furnace, anvil, Runecrafting altar, spinning wheel, Summoning obelisk, water trough
        val stations = listOf(50191, 50195, 50035, 49934, 50205, 49937)
        val from = listOf(3, 3, 3, 4, 5, 5)
        for (c in 1..6) withFloor("start", c) { _, d ->
            for ((i, id) in stations.withIndex()) {
                assertEquals(c >= from[i], locs(d, d.layout.start, id).isNotEmpty(), "complexity $c, station $id")
            }
        }
    }

    @Test fun rooms_grow_each_kind_from_its_complexity() {
        fun kinds(c: Int): Set<Resource> {
            val seen = HashSet<Resource>()
            for (seed in 1L..12L) withFloor("rooms", c, seed) { _, d ->
                for (room in d.layout.rooms) {
                    d.open(room)
                    if (d.layout.role[room] != RoomRole.NORMAL) continue
                    val b = d.map.roomBase(room)
                    for (x in 0 until 16) for (y in 0 until 16) {
                        // every loc of the tile: a tree stands in a wall's
                        val l = b.transform(x, y, 0)
                        RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).filterNotNull().forEach { o -> Resource.of(o.id)?.let { seen += it.first } }
                    }
                }
            }
            return seen
        }
        assertEquals(emptySet<Resource>(), kinds(1))
        assertEquals(setOf(Resource.TREE, Resource.FISH), kinds(2))
        assertEquals(Resource.values().toSet(), kinds(5))
    }

    /** A free floor tile of the start room with a free tile west of it, where the player stands. */
    private fun spot(d: Dungeon): Location {
        val b = d.map.roomBase(d.layout.start)
        for (x in 4..11) for (y in 3..12) {
            val l = b.transform(x, y, 0); val w = l.transform(-1, 0, 0)
            if (listOf(l, w).all { RegionManager.getClippingFlag(it) == 0 && RegionManager.getObject(it) == null }) return l
        }
        error("no free tile in the start room")
    }

    /** Puts [kind]'s tier-0 loc beside [p] and works it with [option] until it is spent or [ticks] pass; the loc's id at the end. */
    private fun work(p: Player, d: Dungeon, kind: Resource, option: String, ticks: Int = 400, setup: (Location) -> Unit = {}): Int? {
        val at = spot(d)
        SceneryBuilder.add(Scenery(kind.loc(0), at, 10, 0))
        setup(at)
        p.properties.teleportLocation = at.transform(-1, 0, 0); TestUtils.advanceTicks(1, false)
        val s = RegionManager.getObject(at)!!
        InteractionListeners.run(s.id, IntType.SCENERY, option, p, s)
        for (i in 0 until ticks) {
            TestUtils.advanceTicks(1, false)
            if (RegionManager.getObject(at)?.id != kind.loc(0)) break
            // keep room in the pack (a tree can outlast it: 1 in 8 a branch)
            val n = p.inventory.getAmount(kind.product(0))
            if (p.inventory.freeSlots() < 3 && n > 1) p.inventory.remove(Item(kind.product(0), n - 1))
        }
        TestUtils.advanceTicks(50, false) // nothing grows back
        return RegionManager.getObject(at)?.id
    }

    @Test fun a_rock_gives_ore_until_it_is_spent_and_never_comes_back() = withFloor("ore", 3) { p, d ->
        p.inventory.add(Item(Dg.obj(16295)))
        val xp = p.skills.getExperience(Skills.MINING)
        assertEquals(Resource.ORE.spent(0), work(p, d, Resource.ORE, "mine"))
        assertTrue(p.inventory.getAmount(Resource.ORE.product(0)) >= 1)
        assertTrue(p.skills.getExperience(Skills.MINING) > xp)
    }

    @Test fun a_rock_needs_a_pickaxe_the_player_can_use() = withFloor("pick", 3) { p, d ->
        // a Bathus pickaxe needs Mining 10
        p.skills.setStaticLevel(Skills.MINING, 5); p.skills.setLevel(Skills.MINING, 5)
        p.inventory.add(Item(Dg.obj(16297)))
        assertEquals(Resource.ORE.loc(0), work(p, d, Resource.ORE, "mine", ticks = 20))
        assertEquals(0, p.inventory.getAmount(Resource.ORE.product(0)))
    }

    @Test fun a_tree_gives_branches_until_it_falls() = withFloor("tree", 2) { p, d ->
        p.inventory.add(Item(Dg.obj(16361)))
        assertEquals(Resource.TREE.spent(0), work(p, d, Resource.TREE, "chop"))
        assertTrue(p.inventory.getAmount(Resource.TREE.product(0)) >= 1)
    }

    @Test fun a_fishing_spot_gives_its_catches_a_feather_each_then_is_water() = withFloor("fish", 2) { p, d ->
        p.inventory.add(Item(Dg.obj(17794))); p.inventory.add(Item(Dg.obj(17796), 20))
        assertEquals(Resource.FISH.spent(0), work(p, d, Resource.FISH, "fish") { d.resources.left[it] = 12 })
        assertEquals(12, p.inventory.getAmount(Resource.FISH.product(0)))
        assertEquals(8, p.inventory.getAmount(Dg.obj(17796)))
    }

    @Test fun a_textile_gives_its_picks_then_is_spent() = withFloor("textile", 4) { p, d ->
        assertEquals(Resource.TEXTILE.spent(0), work(p, d, Resource.TEXTILE, "pick") { d.resources.left[it] = 4 })
        assertEquals(4, p.inventory.getAmount(Resource.TEXTILE.product(0)))
    }

    @Test fun a_chest_opens_at_its_thieving_level_once() = withFloor("chest", 5) { p, d ->
        val at = spot(d)
        SceneryBuilder.add(Scenery(Resource.CHEST.loc(0), at, 10, 0))
        d.resources.tiers[at] = 3
        p.properties.teleportLocation = at.transform(-1, 0, 0); TestUtils.advanceTicks(1, false)
        val listener = ResourceListeners()
        p.skills.setStaticLevel(Skills.THIEVING, 29); p.skills.setLevel(Skills.THIEVING, 29)
        listener.openChest(p, RegionManager.getObject(at)!!)
        assertEquals(Resource.CHEST.loc(0), RegionManager.getObject(at)?.id)
        p.skills.setStaticLevel(Skills.THIEVING, 30); p.skills.setLevel(Skills.THIEVING, 30)
        val xp = p.skills.getExperience(Skills.THIEVING)
        listener.openChest(p, RegionManager.getObject(at)!!)
        assertEquals(Dg.loc(Resource.OPEN_CHEST), RegionManager.getObject(at)?.id)
        assertTrue(p.skills.getExperience(Skills.THIEVING) > xp)
        assertTrue(p.inventory.getAmount(Dg.obj(18201)) >= 1)
    }

    @Test fun a_higher_tier_trap_catches_better() {
        assertEquals(0.5, Hunting.catchChance(3, 3), 1e-9)
        assertTrue(Hunting.catchChance(5, 3) > Hunting.catchChance(3, 3))
        assertTrue(Hunting.catchChance(0, 9) > 0)
    }

    @Test fun a_laid_trap_catches_a_mastyx_whose_corpse_is_skinned() = withFloor("hunt", 4) { p, d ->
        val at = spot(d)
        p.properties.teleportLocation = at; TestUtils.advanceTicks(1, false)
        p.inventory.add(Item(Dg.obj(Hunting.TRAP_ITEM + 18))); p.inventory.add(Item(Dg.obj(Crafts.KNIFE)))
        assertTrue(Hunting.lay(p, 9))
        p.properties.teleportLocation = at.transform(-1, 0, 0)
        Mastyx(Dg.npc(Hunting.MASTYX), at.transform(1, 0, 0)).init()
        var corpse: NPC? = null
        for (i in 0 until 200) { TestUtils.advanceTicks(1, false); corpse = findLocalNPCs(at, 2).firstOrNull { it.id == Dg.npc(Hunting.CORPSE) && it.isActive }; if (corpse != null) break }
        assertNotNull(corpse, "caught")
        val xp = p.skills.getExperience(Skills.HUNTER)
        assertTrue(Hunting.skin(p, corpse!!))
        assertTrue(p.inventory.getAmount(Dg.obj(Hunting.HIDE)) >= 2)
        assertEquals(1, p.inventory.getAmount(Dg.obj(Hunting.BIG_BONES)))
        assertTrue(p.skills.getExperience(Skills.HUNTER) > xp)
    }
}

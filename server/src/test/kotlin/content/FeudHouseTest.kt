package content

import MockSession
import TestUtils
import content.area.desert.DesertZone
import content.data.Quests
import content.quest.thefeud.FeudListeners
import content.quest.thefeud.TheFeud
import content.quest.thetouristrap.TouristTrapPlugin
import core.api.getVarbit
import core.api.inInventory
import core.api.setVarbit
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.game.world.update.flag.chunk.ObjectUpdateFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Feud: the mayor's house in Pollnivneach, its front door, stairs, curtains, searches and the heat, against OSRS. */
class FeudHouseTest {
    companion object {
        private const val CURTAIN_SOUND = 59
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TheFeud())
            FeudListeners().defineListeners()
        }
        private val FLAGS = RegionChunk::class.java.getDeclaredField("updateFlags").apply { isAccessible = true }
        private val OBJECT = ObjectUpdateFlag::class.java.getDeclaredField("object").apply { isAccessible = true }
        private val REMOVE = ObjectUpdateFlag::class.java.getDeclaredField("remove").apply { isAccessible = true }
        private val SOUTH_LEAF = Location.create(3370, 2970, 0)
        private val NORTH_LEAF = Location.create(3370, 2971, 0)
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FEUD), stage)
    private fun scenery(at: Location) = RegionManager.getObject(at)!!

    /** The scenery every player nearby is shown while [block] runs, as "id rotation x,y", and what is taken away with a minus. */
    private fun shown(block: () -> Unit): List<String> {
        val out = ArrayList<String>()
        val before = RegionChunk.dirtyListener
        RegionChunk.dirtyListener = core.game.world.update.ChunkDirtyListener { chunk ->
            val last = (FLAGS.get(chunk) as List<*>).last()
            if (last is ObjectUpdateFlag) (OBJECT.get(last) as Scenery).let { o ->
                out += if (REMOVE.get(last) as Boolean) "-${o.id}" else "${o.id} r${o.rotation} ${o.location.x},${o.location.y}"
            }
            before.onFlagged(chunk)
        }
        try { block() } finally { RegionChunk.dirtyListener = before }
        return out
    }

    private fun sounds(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        fun id(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)
        val out = session.receivedPackets.mapNotNull { packet ->
            val b = packet.payload
            when {
                b.size == 6 && (b[0].toInt() and 0xff) == 172 -> id(b, 1)
                b.size in 8..12 && b[b.size - 6].toInt() == 97 -> id(b, b.size - 4)
                else -> null
            }
        }
        session.receivedPackets.clear()
        return out
    }

    private fun open(p: Player, leaf: Location) = InteractionListeners.run(scenery(leaf).id, IntType.SCENERY, "open", p, scenery(leaf))
    private fun useKeys(p: Player, leaf: Location) = InteractionListeners.run(Item(TheFeud.KEYS), scenery(leaf), IntType.SCENERY, p)

    private val opened = setOf("6239 r1 3371,2971", "6241 r3 3371,2970")
    private val shut = setOf("6238 r2 3370,2971", "6240 r2 3370,2970")

    @Test
    fun only_the_two_leaves_of_the_front_door_swing_and_they_shut_again() {
        assertEquals(6238, scenery(NORTH_LEAF).id); assertEquals(6240, scenery(SOUTH_LEAF).id)
        for (leaf in listOf(NORTH_LEAF, SOUTH_LEAF)) for (inside in listOf(false, true)) TestUtils.getMockPlayer("feud-door").use { p ->
            stage(p, TheFeud.COAST_CLEAR); setVarbit(p, TheFeud.VB_MAYORS_DOOR, 1)
            p.location = if (inside) leaf.transform(1, 0, 0) else leaf
            sounds(p)
            val seen = shown { open(p, leaf); TestUtils.advanceTicks(5, false) }
            assertEquals(listOf("-6238", "-6240"), seen.filter { it.startsWith("-") }.take(2).sorted(), "$leaf, inside $inside: $seen")
            val drawn = seen.filter { !it.startsWith("-") }
            assertEquals(opened, drawn.take(2).toSet(), "$leaf, inside $inside")
            assertEquals(shut, drawn.drop(2).toSet(), "$leaf, inside $inside")
            assertEquals(if (inside) leaf else leaf.transform(1, 0, 0), p.location, "through the door")
            assertEquals(listOf(62), sounds(p).filter { it == 62 || it == 60 }, "heard to open once, never to shut")
        }
    }

    @Test
    fun the_front_door_is_locked_from_the_street_alone() {
        TestUtils.getMockPlayer("feud-locked").use { p ->
            stage(p, TheFeud.COAST_CLEAR)
            p.location = SOUTH_LEAF
            assertTrue(shown { open(p, SOUTH_LEAF); TestUtils.advanceTicks(4, false) }.isEmpty())
            assertEquals(SOUTH_LEAF, p.location)
            p.location = SOUTH_LEAF.transform(1, 0, 0)
            open(p, SOUTH_LEAF); TestUtils.advanceTicks(5, false)
            assertEquals(SOUTH_LEAF, p.location, "whoever is inside can leave")
        }
    }

    @Test
    fun the_keys_wait_for_the_stake_out_then_unlock_and_open() {
        TestUtils.getMockPlayer("feud-keys").use { p ->
            p.inventory.add(Item(TheFeud.KEYS))
            stage(p, TheFeud.COAST_CLEAR - 1)
            p.location = NORTH_LEAF
            useKeys(p, NORTH_LEAF); TestUtils.advanceTicks(4, false)
            assertEquals(0, getVarbit(p, TheFeud.VB_MAYORS_DOOR)); assertEquals(NORTH_LEAF, p.location)
            p.dialogueInterpreter.close()
            stage(p, TheFeud.COAST_CLEAR)
            useKeys(p, NORTH_LEAF); TestUtils.advanceTicks(5, false)
            assertEquals(1, getVarbit(p, TheFeud.VB_MAYORS_DOOR))
            assertEquals(NORTH_LEAF.transform(1, 0, 0), p.location, "the keys open it in one go")
            assertFalse(p.locks.isMovementLocked)
            useKeys(p, NORTH_LEAF); TestUtils.advanceTicks(5, false)
            assertEquals(NORTH_LEAF, p.location, "and on the unlocked door just open it")
        }
    }

    @Test
    fun the_stairs_lead_where_osrs_leads() {
        TestUtils.getMockPlayer("feud-stairs").use { p ->
            p.location = Location.create(3373, 2977, 0)
            ClimbActionHandler.climbLadder(p, scenery(Location.create(3373, 2978, 0)), "climb-up"); TestUtils.advanceTicks(4, false)
            assertEquals(Location.create(3374, 2979, 1), p.location)
            ClimbActionHandler.climbLadder(p, scenery(Location.create(3373, 2978, 1)), "climb-down"); TestUtils.advanceTicks(4, false)
            assertEquals(Location.create(3373, 2977, 0), p.location)
        }
    }

    @Test
    fun a_note_is_found_once_and_again_when_lost() {
        for ((at, note) in listOf(6275 to TheFeud.NOTE_NUMBERS, 6274 to TheFeud.NOTE_FIB)) TestUtils.getMockPlayer("feud-search").use { p ->
            stage(p, TheFeud.COAST_CLEAR)
            p.location = Location.create(3374, 2975, 1)
            val node = Scenery(at, p.location)
            fun search() { InteractionListeners.run(at, IntType.SCENERY, "search", p, node); repeat(3) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 0) else p.dialogueInterpreter.close(); TestUtils.advanceTicks(1, false) } }
            search(); assertEquals(1, p.inventory.getAmount(note), "$at")
            search(); assertEquals(1, p.inventory.getAmount(note), "$at searched with the note in hand")
            p.inventory.remove(Item(note)); search(); assertTrue(inInventory(p, note), "$at searched once it is lost")
        }
    }

    @Test
    fun a_curtain_is_heard_and_goes_back_by_itself() {
        val at = (3328..3391).flatMap { x -> (2944..3007).map { y -> Location.create(x, y, 0) } }.first { RegionManager.getObject(it.x, it.y, 0, 1528) != null }
        fun now() = RegionManager.getObject(at.x, at.y, 0, 1528) ?: RegionManager.getObject(at.x, at.y, 0, 1529)!!
        TestUtils.getMockPlayer("feud-curtain").use { p ->
            p.location = at
            val plugin = TouristTrapPlugin()
            sounds(p)
            plugin.handle(p, now(), "open"); assertEquals(1529, now().id); assertEquals(listOf(CURTAIN_SOUND), sounds(p))
            plugin.handle(p, now(), "close"); assertEquals(1528, now().id); assertEquals(listOf(CURTAIN_SOUND), sounds(p))
            plugin.handle(p, now(), "open"); assertEquals(1529, now().id)
            TestUtils.advanceTicks(498, false); assertEquals(1529, now().id)
            TestUtils.advanceTicks(4, false); assertEquals(1528, now().id)
        }
    }

    @Test
    fun nobody_is_thirsty_in_pollnivneach_or_in_the_house() {
        DesertZone().newInstance(null)
        fun hot(x: Int, y: Int) = RegionManager.forId((x shr 6 shl 8) or (y shr 6)).regionZones.any { it.zone.name == "Desert Zone" && it.borders.insideBorder(x, y, 0) }
        for (x in 3365..3377) for (y in 2964..2980) assertFalse(hot(x, y), "the house, $x, $y")
        for ((x, y) in listOf(3358 to 2970, 3360 to 2970, 3350 to 2950, 3340 to 3000, 3330 to 2946)) assertFalse(hot(x, y), "the town, $x, $y")
        for ((x, y) in listOf(3372 to 2946, 3320 to 2970, 3350 to 2935, 3350 to 3015, 3385 to 2950)) assertTrue(hot(x, y), "the desert, $x, $y")
    }

    @Test
    fun the_mayor_stands_before_the_house() {
        val spawns = java.io.File("data/configs/npc_spawns.json").readText()
        val mayor = Regex("\"npc_id\":\\s*\"1869\",\\s*\"loc_data\":\\s*\"\\{(\\d+),(\\d+)").findAll(spawns).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
        assertEquals(listOf(3360 to 2970), mayor)
        assertTrue(RegionManager.isTeleportPermitted(Location.create(3360, 2970, 0)))
    }
}

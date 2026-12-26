package content

import MockSession
import TestUtils
import content.minigame.pestcontrol.PCObjectHandler
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlSession
import content.minigame.pestcontrol.VoidSealPlugin
import core.api.getVarbit
import core.game.activity.ActivityManager
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Sounds

/** What Pest Control sounds and looks like: its pests, its portals and their shields, repairs, the seal and a game's end. */
class PestControlSoundsTest {
    companion object {
        private val activity: PestControlActivityPlugin
        init {
            TestUtils.preTestSetup()
            activity = PestControlActivityPlugin().also { ActivityManager.register(it) }
        }
    }

    /** The sound effects sent to [p] since the last call, by id (as BarbarianAssaultSoundsTest), a jingle as its id plus 100,000. */
    private fun sounds(p: Player): List<Int> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.session as MockSession
        fun id(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)
        val out = session.receivedPackets.mapNotNull { packet ->
            val b = packet.payload
            when {
                b.size == 6 && (b[0].toInt() and 0xff) == 172 -> id(b, 1)
                b.size in 8..12 && b[b.size - 6].toInt() == 97 -> id(b, b.size - 4)
                packet.opcode == 208 && b.size == 5 -> 100_000 + (((b[4].toInt() and 0xff) shl 8) or (b[3].toInt() and 0xff))
                else -> null
            }
        }
        session.receivedPackets.clear()
        return out
    }

    /** Puts [p] at [to] as the world does. A mock player's teleport counts them twice in the chunk: once, as a real one's. */
    private fun put(p: Player, to: Location) { p.properties.teleportLocation = to; TestUtils.advanceTicks(1, false); once(p) }

    private fun once(p: Player) { val there = p.location.chunk.players; while (there.count { it === p } > 1) there.remove(p) }

    /** [p] in a game of their own, just begun. */
    private fun game(p: Player): PestControlSession {
        p.skills.setStaticLevel(Skills.HITPOINTS, 99)
        p.skills.lifepoints = 99
        activity.waitingPlayers.add(p)
        activity.start()
        TestUtils.advanceTicks(1, false)
        TestUtils.advanceTicks(1, false)
        val s = p.getExtension<PestControlSession>(PestControlSession::class.java)!!
        assertEquals(s.region.id, p.location.regionId)
        once(p)
        p.properties.isRetaliating = false
        sounds(p)
        return s
    }

    private fun audio(id: Int) = (0..2).map { NPC(id).getAudio(it)?.id ?: 0 }

    @Test
    fun every_pest_and_portal_has_its_own_sounds() {
        val pests = mapOf(
            3727..3731 to listOf(Sounds.SPLATTER_ATTACK_809, Sounds.SPLATTER_HIT_811, Sounds.SPLATTER_DEATH_810),
            3732..3741 to listOf(Sounds.SHIFTER_ATTACK_766, Sounds.SHIFTER_HIT_768, Sounds.SHIFTER_DEATH_767),
            3742..3746 to listOf(Sounds.RAVAGER_ATTACK_714, Sounds.RAVAGER_HIT_716, Sounds.RAVAGER_DEATH_715),
            3747..3751 to listOf(Sounds.SPINNER_ATTACK_805, Sounds.SPINNER_HIT_807, Sounds.SPINNER_DEATH_806),
            3752..3761 to listOf(Sounds.TORCHER_ATTACK_845, Sounds.TORCHER_HIT_848, Sounds.TORCHER_DEATH_846),
            3762..3771 to listOf(Sounds.DEFILER_ATTACK_392, Sounds.DEFILER_HIT_394, Sounds.DEFILER_DEATH_393),
            3772..3776 to listOf(Sounds.BRAWLER_ATTACK_323, Sounds.BRAWLER_HIT_326, Sounds.BRAWLER_DEATH_325),
        )
        for ((ids, sounds) in pests) for (id in ids) assertEquals(sounds, audio(id), "$id")
        for (id in listOf(6142..6145, 6150..6153, 7551..7554).flatten())
            assertEquals(listOf(0, Sounds.PEST_PORTAL_HIT_1727, Sounds.PEST_PORTAL_SHRINK_1729), audio(id), "portal $id")
    }

    @Test
    fun a_shield_is_seen_falling_and_its_portal_shrinks_and_dies_aloud() {
        TestUtils.getMockPlayer("pcsnd-portal").use { p ->
            val s = game(p)
            assertEquals(1, getVarbit(p, 3844), "the novice lander's banners")
            while (s.ticks < 45) TestUtils.advanceTicks(1, false)
            val falling = s.portals.single { it.animator.animation?.id in 6884..6886 }
            val index = s.portals.indexOf(falling)
            assertEquals(6146 + index, falling.id, "still shielded while it falls")
            assertEquals(listOf(6885, 6886, 6884, 6884)[index], falling.animator.animation.id)
            assertTrue(s.aportals.isEmpty())
            while (s.ticks < 50) TestUtils.advanceTicks(1, false)
            assertEquals(6142 + index, falling.id)
            assertEquals(listOf<NPC>(falling), s.aportals)
            assertEquals(200, falling.skills.lifepoints)

            put(p, falling.location.transform(1, -2, 0))
            sounds(p)
            falling.impactHandler.manualHit(p, 500, HitsplatType.NORMAL)
            TestUtils.advanceTicks(1, false)
            assertTrue(Sounds.PEST_PORTAL_SHRINK_1729 in sounds(p))
            assertEquals(listOf(3935, 3938, 3930, 3930)[index], falling.animator.animation.id)
            TestUtils.advanceTicks(8, false)
            assertFalse(falling.isActive)
            activity.end(s, true)
            assertTrue(100_145 in sounds(p), "the jingle of a won game")
        }
    }

    @Test
    fun a_lost_game_has_its_jingle() {
        TestUtils.getMockPlayer("pcsnd-lost").use { p ->
            val s = game(p)
            activity.end(s, false)
            assertTrue(100_144 in sounds(p))
        }
    }

    @Test
    fun a_splatter_bursting_by_itself_is_heard_and_seen_out() {
        TestUtils.getMockPlayer("pcsnd-splat").use { p ->
            val s = game(p)
            val fence = s.barricades.first { it.id in 14227..14229 || it.id in 14224..14226 }
            val at = fence.location.transform(1, 0, 0)
            put(p, at.transform(0, 5, 0))
            sounds(p)
            val splatter = s.addNPC(NPC.create(3727, at))
            splatter.isWalks = false // it would wander off now and then
            var ticks = 0
            val heard = ArrayList<Int>()
            while (splatter.isActive && ticks++ < 10) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
            assertEquals(1, heard.count { it == Sounds.SPLATTER_DEATH_810 }, "$heard")
            assertTrue(ticks in 3..5, "its burst lasts $ticks ticks")
            assertFalse(fence in s.barricades, "the barricade is damaged")
            activity.end(s, false)
        }
    }

    @Test
    fun a_spinner_spins_and_bursts_when_its_portal_falls() {
        TestUtils.getMockPlayer("pcsnd-spin").use { p ->
            val s = game(p)
            val spinner = s.addNPC(NPC.create(3747, p.location.transform(1, 0, 0))) as content.minigame.pestcontrol.PCSpinnerNPC
            spinner.isWalks = false // it would step out of reach now and then
            TestUtils.advanceTicks(1, false)
            sounds(p)
            val lp = p.skills.lifepoints
            spinner.explode()
            assertEquals(6876, spinner.animator.animation.id)
            val heard = ArrayList<Int>()
            heard += sounds(p)
            repeat(12) { TestUtils.advanceTicks(1, false); heard += sounds(p) }
            assertEquals(1, heard.count { it == Sounds.SPINNER_SPIN_808 }, "$heard")
            assertEquals(1, heard.count { it == Sounds.SPINNER_DEATH_806 }, "$heard")
            assertFalse(spinner.isActive)
            assertTrue(p.skills.lifepoints < lp)
            activity.end(s, false)
        }
    }

    @Test
    fun shots_are_heard_where_they_land() {
        TestUtils.getMockPlayer("pcsnd-shots").use { p ->
            val s = game(p)
            for ((id, landing) in listOf(3762 to Sounds.DEFILER_SPIKE_395, 3752 to Sounds.TORCHER_FIRE_847)) {
                val pest = s.addNPC(NPC.create(id, p.location.transform(0, -3, 0))) // south, on the island: north of the landing is water
                pest.attack(p)
                val heard = ArrayList<Int>()
                repeat(14) { p.fullRestore(); TestUtils.advanceTicks(1, false); heard += sounds(p) }
                assertTrue(landing in heard, "$id: $heard")
                pest.clear()
            }
            val defiler = NPC(3762).definition.combatGraphics
            assertEquals(listOf(655, 656), listOf(defiler[0].id, defiler[1].id))
            activity.end(s, false)
        }
    }

    @Test
    fun repairs_and_gates_are_heard() {
        TestUtils.getMockPlayer("pcsnd-repair").use { p ->
            val s = game(p)
            val handler = PCObjectHandler()
            val fence = s.barricades.first { it.id in 14224..14226 }
            val broken = fence.transform(fence.id + 3)
            s.barricades.remove(fence); s.barricades.add(broken)
            core.game.node.scenery.SceneryBuilder.replace(fence, broken)
            p.inventory.add(Item(2347), Item(1511))
            sounds(p)
            handler.handle(p, broken, "repair")
            assertEquals(3931, p.animator.animation.id)
            assertTrue(Sounds.PEST_HAMMER_1728 in sounds(p))
            val gate = s.barricades.first { it.id == 14233 || it.id == 14235 }
            handler.handle(p, gate, "open")
            assertTrue(Sounds.GATE_OPEN_67 in sounds(p))
            activity.end(s, false)
        }
    }

    @Test
    fun the_void_seal_works_in_a_game_and_nowhere_else() {
        TestUtils.getMockPlayer("pcsnd-seal").use { p ->
            val seal = VoidSealPlugin()
            p.inventory.add(Item(11666))
            seal.handle(p, p.inventory.get(0), "rub")
            assertEquals(11666, p.inventory.get(0).id)
            val s = game(p)
            val pest = s.addNPC(NPC.create(3772, p.location.transform(1, 0, 0)))
            val lp = pest.skills.lifepoints
            seal.handle(p, p.inventory.get(0), "rub")
            assertEquals(11667, p.inventory.get(0).id)
            TestUtils.advanceTicks(2, false)
            assertTrue(pest.skills.lifepoints < lp)
            // and worn
            val worn = Item(11673)
            p.equipment.replace(worn, 2)
            seal.handle(p, p.equipment.get(2), "operate")
            assertNull(p.equipment.get(2))
            activity.end(s, false)
        }
    }
}

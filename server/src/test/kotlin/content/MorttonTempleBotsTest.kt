package content

import TestUtils
import content.minigame.shadesofmortton.LoarShadeNPCBehavior
import content.minigame.shadesofmortton.MorttonTemple
import core.api.getScenery
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.shadesofmortton.MorttonTempleBots
import platform.bots.minigames.shadesofmortton.TempleRole

/** The Flamtaer temple's helpers: there for a person, building and fighting beside them. */
class MorttonTempleBotsTest {
    companion object {
        private val TEMPLE = Location(3503, 3312, 0)
        private val AWAY = Location(3222, 3218, 0)

        init {
            TestUtils.preTestSetup()
            for (c in listOf(MorttonTemple(), LoarShadeNPCBehavior(), MinigameBotsTicker())) ClassScanner.loadContentInterface(c)
        }
    }

    private val bots get() = MorttonTempleBots.bots
    private val shades = ArrayList<NPC>()

    private fun only(n: Int) {
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["temple"] = n
    }

    @AfterEach fun off() {
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        MorttonTempleBots.clear()
        shades.forEach { it.clear() }
        MorttonTemple.build = 0; MorttonTemple.aggro = 0
        repeat(MorttonTemple.SECTIONS * 10) { MorttonTemple.shadeAttack() } // the walls flat and the altar broken again
    }

    private fun shade(at: Location) = NPC(NPCs.LOAR_SHADOW_1240, at).also { it.init(); shades.add(it) }

    private fun tick() {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive() }
        TestUtils.advanceTicks(1, false)
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        repeat(max) { if (cond()) return; tick() }
        fail<Unit>("not within $max ticks: $what\nbuild ${MorttonTemple.build}, walls ${MorttonTempleBots.sections().map { MorttonTemple.level(it) }}\n" +
            bots.joinToString("\n") { "${it.name} ${it.profile.role} ${it.player.location} hp ${it.hp} ${it.task} retiring ${it.retiring}" })
    }

    @Test
    fun they_come_for_a_person_fewer_for_more_and_go_when_the_last_leaves() {
        only(5)
        TestUtils.getMockPlayer("temple-one").use { p -> TestUtils.getMockPlayer("temple-two").use { q ->
            p.location = AWAY; q.location = AWAY
            repeat(30) { tick() }
            assertEquals(0, bots.size, "helpers with nobody there")
            p.location = TEMPLE
            until(60, "five helpers") { bots.count { !it.retiring } == 5 }
            assertEquals(3, bots.count { MorttonTempleBots.role(it) == TempleRole.BUILDER })
            q.location = TEMPLE
            until(60, "one makes room") { bots.count { !it.retiring } == 4 }
            p.location = AWAY; q.location = AWAY
            until(100, "the helpers gone") { bots.isEmpty() }
        } }
    }

    @Test
    fun they_raise_the_temple_and_kill_its_shades_until_the_altar_can_be_lit() {
        only(5)
        TestUtils.getMockPlayer("temple-builds").use { p ->
            p.location = TEMPLE
            for (at in listOf(Location(3499, 3320, 0), Location(3498, 3315, 0), Location(3513, 3320, 0))) shade(at)
            var killed = false
            until(4000, "the altar mended") {
                killed = killed || shades.any { it.skills.lifepoints <= 0 }
                getScenery(MorttonTemple.ALTAR)?.id == MorttonTemple.ALTAR_UNLIT
            }
            assertEquals(MorttonTemple.SECTIONS, MorttonTempleBots.sections().count { MorttonTemple.level(it) == 10 })
            assertTrue(killed, "no shade was killed")
            assertEquals(0, MorttonTemple.sanctity(p), "sanctity comes from a player's own work")
        }
    }

    @Test
    fun a_shade_a_person_is_fighting_is_left_to_them() {
        only(5)
        TestUtils.getMockPlayer("temple-fights").use { p ->
            p.location = TEMPLE
            val shade = shade(Location(3503, 3313, 0))
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99)
            shade.attack(p)
            fun fighting() { p.fullRestore(); p.properties.combatPulse.setVictim(shade) }
            until(60, "five helpers") { fighting(); bots.size == 5 }
            repeat(60) {
                fighting()
                tick()
                assertTrue(bots.none { it.player.properties.combatPulse.getVictim() === shade }, "a helper took the person's shade")
            }
        }
    }
}

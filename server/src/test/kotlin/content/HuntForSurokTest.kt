package content

import TestUtils
import content.quest.huntforsurok.HuntForSurok
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Hunt for Surok: the portals it unlocks, Bork's first fight being the miniquest's, and finishing it. */
class HuntForSurokTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test
    fun the_hunts_portal_pairs_open_when_it_is_done() {
        TestUtils.getMockPlayer("hfs-portals").use { p ->
            val shortcut = Location.create(3196, 5512, 0)
            val ordinary = Location.create(3158, 5561, 0)
            assertFalse(HuntForSurok.shortcutOpen(p, shortcut))
            assertTrue(HuntForSurok.shortcutOpen(p, ordinary))
            HuntForSurok.setStage(p, HuntForSurok.COMPLETE)
            assertTrue(HuntForSurok.shortcutOpen(p, shortcut))
        }
    }

    @Test
    fun the_tunnel_of_chaos_portal_leads_into_the_chaos_tunnels() {
        TestUtils.getMockPlayer("hfs-tunnel").use { p ->
            content.quest.huntforsurok.HuntForSurokListeners().defineListeners()
            val portal = core.game.node.scenery.Scenery(HuntForSurok.TUNNEL_PORTAL_SHOWN, Location.create(3159, 5208, 0))
            p.location = Location.create(3159, 5209, 0)
            assertTrue(core.game.interaction.InteractionListeners.run(HuntForSurok.TUNNEL_PORTAL_SHOWN, core.game.interaction.IntType.SCENERY, "use", p, portal))
            TestUtils.advanceTicks(3, false)
            assertEquals(HuntForSurok.TUNNELS_ARRIVAL, p.location)
        }
    }

    @Test
    fun while_guthix_sleeps_has_its_player_wear_the_robes_without_the_hunt() {
        TestUtils.getMockPlayer("hfs-robes").use { p ->
            content.quest.huntforsurok.HuntForSurokListeners().defineListeners()
            core.game.node.entity.player.link.quest.QuestRepository.register(content.quest.whileguthixsleeps.WhileGuthixSleeps())
            val quest = p.questRepository.getQuest(content.data.Quests.WHILE_GUTHIX_SLEEPS)
            fun puton(robe: Int) = core.game.interaction.InteractionListeners.run(robe, p, core.game.node.item.Item(robe), true)
            assertEquals(HuntForSurok.NOT_STARTED, HuntForSurok.stage(p))
            for (robe in HuntForSurok.DAGONHAI) assertFalse(puton(robe), "$robe is refused to a player on neither quest")
            p.questRepository.setStageNonmonotonic(quest, content.quest.whileguthixsleeps.WhileGuthixSleeps.SQUALL_DISGUISE)
            for (robe in HuntForSurok.DAGONHAI) assertTrue(puton(robe), "$robe goes on for the quest that needs it")
        }
    }

    @Test
    fun bork_is_the_miniquests_fight_until_he_falls_once() {
        TestUtils.getMockPlayer("hfs-bork").use { p ->
            HuntForSurok.setStage(p, HuntForSurok.FOOTSTEPS)
            assertTrue(HuntForSurok.questFight(p))
            HuntForSurok.complete(p)
            assertEquals(HuntForSurok.COMPLETE, HuntForSurok.stage(p))
            assertFalse(HuntForSurok.questFight(p))
            assertFalse(HuntForSurok.safeDeath(p)) // the daily fight after it is an ordinary one
        }
    }

    /** The 2009 wiki's 25: the melee formula over his configured strength and strength bonus. */
    @Test
    fun bork_hits_up_to_25() {
        val npcs = org.json.simple.parser.JSONParser().parse(java.io.FileReader(java.io.File(core.ServerConstants.CONFIG_PATH, "npc_configs.json"))) as org.json.simple.JSONArray
        val bork = npcs.map { it as org.json.simple.JSONObject }.first { it["id"] == "7133" }
        TestUtils.preTestSetup()
        val npc = core.game.node.entity.npc.NPC(7133)
        npc.skills.setStaticLevel(core.game.node.entity.skill.Skills.STRENGTH, bork["strength_level"].toString().toInt())
        npc.skills.setLevel(core.game.node.entity.skill.Skills.STRENGTH, bork["strength_level"].toString().toInt())
        npc.properties.bonuses = bork["bonuses"].toString().split(",").map { it.toInt() }.toIntArray()
        assertEquals(25, core.game.node.entity.combat.CombatStyle.MELEE.swingHandler.calculateHit(npc, null, 1.0))
    }

    @Test
    fun bork_portal_needs_what_lies_below() {
        TestUtils.getMockPlayer("hfs-wlb").use { p ->
            HuntForSurok.setStage(p, HuntForSurok.FOOTSTEPS)
            assertFalse(HuntForSurok.borkPortal(p))
        }
    }

    @Test
    fun only_the_route_portals_start_surok_meetings() {
        TestUtils.getMockPlayer("hfs-route").use { p ->
            HuntForSurok.setStage(p, HuntForSurok.SAW_PORTAL)
            HuntForSurok.arrived(p, Location.create(3158, 5561, 0))
            TestUtils.advanceTicks(4, false)
            assertEquals(HuntForSurok.SAW_PORTAL, HuntForSurok.stage(p))
        }
    }
}

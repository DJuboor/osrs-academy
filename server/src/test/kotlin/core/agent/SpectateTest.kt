package core.agent

import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Spectate

/** The AI Spectator's data: what a player's AI does on their character while they watch (platform.agent.Spectate). */
class SpectateTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun running(p: core.game.node.entity.player.Player) {
        Copilot.command(p, "chop willows")
        Copilot.attach(Copilot.session(p.username)!!.id)
    }

    /** Each packet the agent layer sends while the session runs is a labelled click with its tile (and the NPC's
     *  index); the owner's own click is not, nor anything while paused; the view carries the newest few. */
    @Test fun theAisClicksAreLabelledWithWhereTheyLanded() {
        TestUtils.getMockPlayer("spclicks").use { p ->
            p.location = Location.create(3200, 3200, 0)
            val man = NPC(1, Location.create(3203, 3201, 0)).also { it.isWalks = false; it.init() }
            try {
                Copilot.mark(Packet.WorldspaceWalk(p, 3205, 3206, false))
                assertNull(Spectate.of("spclicks"), "no session: nobody to watch")
                running(p)
                Copilot.mark(Packet.WorldspaceWalk(p, 3205, 3206, false))
                val talk = man.interaction.options.indexOfFirst { it != null && it.name == "Talk-to" }
                Copilot.mark(Packet.NpcAction(p, talk, man.index))
                Copilot.seen(Packet.WorldspaceWalk(p, 3199, 3199, false)) // the owner's click: pauses, is no click of the AI's
                Copilot.mark(Packet.WorldspaceWalk(p, 3190, 3190, false))
                val clicks = Spectate.of("spclicks")!!.actions()
                assertEquals(listOf("Walk here", "Talk-to ${man.name}"), clicks.map { it.label })
                assertEquals(listOf(3205, 3206, 0), clicks[0].let { listOf(it.x, it.y, it.z) })
                assertEquals(listOf(3203, 3201, man.index, "npc"), clicks[1].let { listOf(it.x, it.y, it.npc, it.kind) })
                Copilot.command(p, "resume")
                repeat(Spectate.ACTIONS + 3) { Copilot.mark(Packet.WorldspaceWalk(p, 3200 + it, 3200, false)) }
                assertEquals(Spectate.ACTIONS, Spectate.of("spclicks")!!.actions().size)
                assertEquals(Spectate.ACTIONS + 5, Spectate.of("spclicks")!!.clicks)
            } finally { man.clear(); Copilot.command(p, "stop") }
        }
    }

    /** XP, levels and kills count while the AI has the controls, not while its owner plays (paused); the time played
     *  is the running time; the items are what is held against the watch's start. A watch is its player's own. */
    @Test fun theSessionsCountsAreTheAisAndItsPlayersOwn() {
        TestUtils.getMockPlayer("spcounts").use { p ->
            TestUtils.getMockPlayer("spother").use { other ->
                p.inventory.clear(); p.bank.clear()
                p.inventory.add(Item(1511, 2)) // logs
                running(p)
                Copilot.tick() // the watch starts: what is held now is its start
                val w = Spectate.of("spcounts")!!
                Spectate.read("spcounts", System.currentTimeMillis())
                val wc = Skills.WOODCUTTING
                val level = p.skills.getStaticLevel(wc)
                p.skills.addExperience(wc, p.skills.getExperienceByLevel(level + 2) - p.skills.getExperience(wc) + 1)
                val earned = w.xp[wc]
                assertTrue(earned > 0)
                assertEquals(2, w.levels)
                Agents.get("spcounts")!!.tick() // the live agent hooks its player's kills
                val goblin = NPC(100, Location.create(3200, 3200, 0))
                p.dispatch(core.game.event.NPCKillEvent(goblin))
                assertEquals(mapOf(goblin.name to 1), w.kills.toMap())
                Copilot.command(p, "pause") // the owner plays
                p.skills.addExperience(wc, 500.0)
                p.dispatch(core.game.event.NPCKillEvent(goblin))
                assertEquals(earned, w.xp[wc], 0.001)
                assertEquals(1, w.kills[goblin.name])
                // the time played runs only while the AI has the controls
                val t = System.currentTimeMillis() + 60_000
                Spectate.tick(listOf(Copilot.session("spcounts")!!), t)
                Copilot.command(p, "resume")
                val played = w.playedMs
                Spectate.tick(listOf(Copilot.session("spcounts")!!), t + 30_000)
                assertEquals(played + 30_000, w.playedMs)
                p.inventory.add(Item(1519, 5)); p.inventory.remove(Item(1511, 2)); p.bank.add(Item(1521, 1))
                repeat(Spectate.HELD_EVERY) { Copilot.tick() }
                val view = Spectate.read("spcounts", System.currentTimeMillis() + 1_000)!!
                assertEquals(true, view["active"]); assertEquals("running", view["state"]); assertEquals("chop willows", view["goal"])
                assertEquals(mapOf("1519" to 5L, "1511" to -2L, "1521" to 1L), view["items"])
                assertEquals(Math.round(earned), (view["xp"] as Map<*, *>)["Woodcutting"])
                assertEquals(mapOf(goblin.name to 1), view["kills"])
                // another player has no watch of their own to read, and a read again at once is too fast
                assertEquals(mapOf("active" to false), Spectate.read("spother"))
                assertNull(Spectate.read("spcounts", System.currentTimeMillis() + 1_100))
                Copilot.command(p, "stop")
                Copilot.tick()
                assertEquals(false, Spectate.read("spcounts", System.currentTimeMillis() + 5_000)!!["active"], "stopped: the plugin hides")
                assertTrue(other.isActive)
            }
        }
    }

    /** A walk's queued steps are the route while no trip runs, sent as its corners from the player, to its last step. */
    @Test fun aWalksRouteIsItsCorners() {
        val l = { x: Int, y: Int -> Location.create(x, y, 0) }
        assertEquals(listOf(l(0, 0), l(3, 3), l(3, 6)), Spectate.corners(listOf(l(0, 0), l(1, 1), l(2, 2), l(3, 3), l(3, 4), l(3, 5), l(3, 6))))
        assertEquals(listOf(l(0, 0), l(1, 0)), Spectate.corners(listOf(l(0, 0), l(1, 0))))
        TestUtils.getMockPlayer("sproute").use { p ->
            p.location = l(3222, 3218)
            p.walkingQueue.reset()
            assertNull(Spectate.route(p), "standing still")
            for (x in 3223..3226) p.walkingQueue.addPath(x, 3218)
            for (y in 3219..3221) p.walkingQueue.addPath(3226, y)
            val r = Spectate.route(p)!!
            assertEquals(listOf(3226, 3221, 0), r["dest"])
            assertEquals(listOf(listOf(3222, 3218, 0, 1), listOf(3226, 3218, 0, 0), listOf(3226, 3221, 0, 0)), r["path"])
            p.walkingQueue.reset()
        }
    }

    /** A trip's leg under way is the steps the engine queued for its span (the tiles the character really walks: here
     *  diagonal first), then the planner's tiles past the span's end; the plan behind the character is gone. */
    @Test fun aTripsLineFollowsTheEnginesStepsThenThePlan() {
        val l = { x: Int, y: Int -> Location.create(x, y, 0) }
        val plan = listOf(l(0, 0), l(1, 0), l(2, 0), l(3, 0), l(3, 1), l(3, 2), l(3, 3), l(3, 4), l(3, 5))
        val queued = listOf(l(2, 1), l(3, 2), l(3, 3))
        assertEquals(listOf(l(1, 0)) + queued + listOf(l(3, 4), l(3, 5)), Spectate.ahead(l(1, 0), queued, plan))
        assertEquals(listOf(l(3, 1), l(3, 2), l(3, 3), l(3, 4), l(3, 5)), Spectate.ahead(l(3, 1), emptyList(), plan), "between spans: the plan from the character's tile")
        assertEquals(listOf(l(0, 0)) + queued, Spectate.ahead(l(0, 0), queued, emptyList()))
    }
}

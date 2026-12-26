package core.agent

import MockPlayer
import TestUtils
import content.skill.firemaking.FiremakingListener
import content.skill.fishing.FishingListener
import content.skill.fletching.CraftItemWithLogScript
import content.skill.fletching.LogCraftInfo
import content.skill.mining.MiningListener
import content.skill.woodcutting.WoodcuttingListener
import core.api.queueScript
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Tools
import java.util.concurrent.Executors

/**
 * An agent is told it is idle when its action has ended, and not before: the live world answered `interact` with "idle"
 * two ticks into a tree that went on giving logs for half a minute, and the "idle" event a wait was for never came.
 */
@Suppress("UNCHECKED_CAST")
class AgentBusyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            WoodcuttingListener().defineListeners()
            MiningListener().defineListeners()
            FishingListener().defineListeners()
            FiremakingListener().defineListeners()
        }
        private val pool = Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
        val FIELD: Location = Location.create(2972, 3530, 0) // open field
        const val AFTER = 12 // ticks watched once a call has said idle: more than any step of these takes
    }

    private fun at(name: String, vararg items: Item, run: (MockPlayer) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        Agents.online[name] = Agent(name, live = true)
        p.interfaceManager.openDefaultTabs()
        p.location = FIELD.transform(0, -1, 0)
        p.inventory.add(*items)
        try { tick(3); run(p) } finally { p.pulseManager.clear(); p.scripts.reset(); Agents.online.remove(name) }
    }

    private var watched: Player? = null
    private var worked = false // whether a tick of the agent's watch found it at work: one that ends in the tick it began is none
    private fun tick(n: Int) = repeat(n) {
        Agents.tick()
        watched?.let { if (Tools.busy(it).isNotEmpty()) worked = true }
        TestUtils.advanceTicks(1, false)
    }

    /** Calls a tool as the MCP does, off the game thread, while this thread runs the world's ticks. */
    private fun call(p: Player, tool: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
        val f = pool.submit<Any?> { Tools.all.first { it.name == tool }.run(mapOf("player" to p.username, *args)) }
        while (!f.isDone) { tick(1); Thread.sleep(2) }
        return f.get() as Map<String, Any?>
    }

    /** A boss's special lands two or three ticks after its shout: a step asked of walk_to is taken on the first tick the call reaches,
     *  and once the character stands there the answer waits for nothing more. */
    @Test fun aStepIsTakenAtOnce() = at("busystep") { p ->
        val from = p.location
        val f = pool.submit<Any?> { Tools.all.first { it.name == "walk_to" }.run(mapOf("player" to p.username, "x" to from.x + 1, "y" to from.y)) }
        var ticks = 0; var moved = 0
        while (!f.isDone) { Thread.sleep(20); tick(1); ticks++; if (moved == 0 && p.location != from) moved = ticks }
        assertEquals(1, moved, "the tick its step was taken on")
        assertEquals("idle", (f.get() as Map<String, Any?>)["result"])
        assertTrue(ticks <= 5, "answered after $ticks ticks")
    }

    private fun idles(p: Player) = Agents.get(p.username)!!.log.since(0, setOf("idle")).size
    private fun xp(p: Player) = Skills.SKILL_NAME.indices.sumOf { p.skills.getExperience(it) }

    /** [act] answers [how] with something gained by then, one idle event tells the end, and nothing is gained after. */
    private fun endsOnce(p: Player, how: String = "idle", act: () -> Map<String, Any?>) {
        val had = xp(p); val told = idles(p)
        watched = p; worked = false
        val r = act()
        assertEquals(how, r["result"] ?: if (r["reason"] == "condition") "idle" else r["reason"])
        val got = xp(p)
        assertTrue(got > had, "idle came before anything was gained: ${r["messages"]}")
        assertEquals(emptyList<String>(), Tools.busy(p))
        tick(AFTER)
        assertEquals(got, xp(p), "it went on after idle")
        assertEquals(told + (if (worked) 1 else 0), idles(p), "one idle event an action")
    }

    private fun scenery(id: Int, run: (Scenery) -> Unit) {
        val o = Scenery(id, FIELD); SceneryBuilder.add(o)
        try { run(o) } finally { core.game.world.map.RegionManager.getObject(FIELD)?.let { SceneryBuilder.remove(it) } }
    }

    @Test fun aTreeIsChoppedToItsEnd() = repeat(4) { n ->
        scenery(1276) { at("busychop$n", Item(Items.BRONZE_AXE_1351)) { p ->
            endsOnce(p) { call(p, "interact", "target" to "Tree", "option" to "Chop down", "maxTicks" to 300) }
        } }
    }

    @Test fun aRockIsMinedToItsEnd() = repeat(4) { n ->
        scenery(2090) { at("busymine$n", Item(Items.BRONZE_PICKAXE_1265)) { p ->
            endsOnce(p) { call(p, "interact", "target" to "Rocks", "option" to "Mine", "maxTicks" to 300) }
        } }
    }

    @Test fun aSpotIsFishedUntilThePackIsFull() {
        val spot = NPC.create(330, FIELD).also { it.isWalks = false; it.init() }
        try { at("busyfish", Item(Items.SMALL_FISHING_NET_303)) { p ->
            p.skills.setStaticLevel(Skills.FISHING, 60); p.skills.setLevel(Skills.FISHING, 60)
            while (p.inventory.freeSlots() > 3) p.inventory.add(Item(Items.BRONZE_SWORD_1277))
            endsOnce(p, "dialogue") { call(p, "interact", "target" to "Fishing spot", // "You don't have enough space"
                "option" to "Net", "maxTicks" to 300) }
            assertEquals(0, p.inventory.freeSlots())
        } } finally { spot.clear() }
    }

    @Test fun aBatchIsMadeToItsLast() = at("busymake", Item(Items.LOGS_1511, 1), Item(Items.LOGS_1511, 1), Item(Items.LOGS_1511, 1), Item(Items.KNIFE_946)) { p ->
        endsOnce(p) {
            CraftItemWithLogScript(p, LogCraftInfo.ARROW_SHAFT, 3).invoke()
            call(p, "wait_event", "kinds" to listOf("died"), "until" to mapOf("idle" to true), "maxTicks" to 100)
        }
        assertEquals(0, p.inventory.getAmount(Items.LOGS_1511))
    }

    @Test fun aFireIsLitByTheAnswer() = at("busyfire", Item(Items.TINDERBOX_590), Item(Items.LOGS_1511)) { p ->
        p.location = (1..8).map { FIELD.transform(it, -4, 0) }.first { core.game.world.map.RegionManager.getObject(it) == null }
        endsOnce(p) { call(p, "use_item", "item" to "Tinderbox", "target" to "Logs") }
    }

    @Test fun anInterruptedActionEndsAtOnce() = scenery(1276) { tree -> at("busystop", Item(Items.BRONZE_AXE_1351)) { p ->
        val told = idles(p)
        call(p, "interact", "target" to "Tree", "option" to "Chop down", "maxTicks" to 1)
        if (core.game.world.map.RegionManager.getObject(FIELD)?.id == tree.id) assertEquals(listOf("acting"), Tools.busy(p), "chopping")
        val r = call(p, "walk_to", "x" to p.location.x - 3, "y" to p.location.y)
        assertEquals("idle", r["result"])
        val had = xp(p)
        tick(AFTER)
        assertEquals(had, xp(p), "the walk ended it")
        assertTrue(Tools.busy(p).isEmpty() && idles(p) > told)
    } }

    @Test fun whatTheWorldDoesLaterIsNoActionOfTheirs() = at("busylater") { p ->
        queueScript(p, 400) { stopExecuting(p) }             // a plant looked at in some minutes
        queueScript(p, 5, QueueStrength.SOFT) { stopExecuting(p) } // a move still to land
        assertFalse(p.scripts.working())
        queueScript(p, 3) { stopExecuting(p) }
        assertTrue(p.scripts.working())
        tick(5)
        assertFalse(p.scripts.working(), "a script that has run is over")
    }
}

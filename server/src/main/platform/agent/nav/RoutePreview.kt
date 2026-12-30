package platform.agent.nav

import content.skill.magic.SpellUtils
import core.api.Commands
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.skill.Skills
import core.game.system.command.PlayerCommands
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone
import platform.agent.Spectate

/** Map and clue route requests only display advice. Nothing here starts a trip or casts a spell. */
class RoutePreview : Commands {
    override fun defineCommands() {
        PlayerCommands.register("route", "/route x y plane [wild], /route off", "Shift-click the map or use /route clue. Add wild to allow Wilderness paths.") { p, args ->
            if (args.singleOrNull() == "off") { off(p); return@register }
            val x = args.getOrNull(0)?.toIntOrNull()
            val y = args.getOrNull(1)?.toIntOrNull()
            val z = args.getOrNull(2)?.toIntOrNull()
            val wild = args.size == 4 && args.last() == "wild"
            when {
                x == null || y == null || z == null || x !in 1..16383 || y !in 1..16383 || z !in 0..3 || (args.size != 3 && !wild) ->
                    p.sendMessage("Shift-click the map or use /route clue. Hold Alt with Shift to include the Wilderness.")
                !wild && Danger.zone(x, y) == Danger.WILDERNESS ->
                    p.sendMessage("That destination is in the Wilderness. Alt-Shift-click to include it.")
                GameWorld.ticks < p.getAttribute("route:next", 0) -> p.sendMessage("Please wait a moment between route requests.")
                Nav.planner == null -> p.sendMessage("The route planner is unavailable on this world.")
                else -> show(p, Location(x, y, z), wild)
            }
        }
    }

    private fun show(p: Player, goal: Location, wild: Boolean) {
        val now = GameWorld.ticks
        p.setAttribute("route:next", now + 10)
        val missing = mutableListOf<String>()
        val spells = spells(p, goal, missing)
        val view = PlayerView.of(p)
        val future = Nav.preview(p, goal, spells, !wild, view)
        GameWorld.Pulser.submit(object : Pulse(1, p) {
            override fun pulse(): Boolean {
                if (!p.isActive || p.getAttribute("route:next", 0) != now + 10) return true
                if (!future.isDone && GameWorld.ticks - now < 30) return false
                if (!future.isDone || future.isCompletedExceptionally) {
                    p.sendMessage("The route planner is busy. Try again shortly.")
                    return true
                }
                val (ground, best) = future.join()
                val chosen = if (best.found && (!ground.found || best.cost < ground.cost)) best else ground
                p.sendMessage("Route to ${goal.x}, ${goal.y} " + if (wild) "(Wilderness allowed)." else "(avoiding Wilderness).")
                p.sendMessage("On foot and crossings " + summary(ground, view))
                if (chosen !== ground) {
                    val via = crossings(chosen).firstOrNull()?.name ?: "Travel"
                    p.sendMessage("$via " + summary(chosen, view))
                } else if (ground.found) p.sendMessage("No faster available teleport found.")
                missing.firstOrNull()?.let { p.sendMessage(it) }
                val next = crossings(chosen).firstOrNull { it.kind != EdgeKind.TELEPORT }
                if (next != null) {
                    val c = next.click
                    p.sendMessage("Next crossing - ${c.option} ${next.name} at ${c.x}, ${c.y}.")
                    mark(p, Location(c.x, c.y, c.z))
                } else if (chosen.found) mark(p, goal)
                draw(p, chosen, goal)
                return true
            }
        })
    }

    private fun crossings(plan: Plan) = plan.legs.orEmpty().filterIsInstance<Leg.Cross>().map { it.edge }

    /** Quote a paid alternative only if the player cannot take the free crossing. */
    internal fun fare(requirements: List<Req>, view: PlayerView): Long {
        fun price(req: Req): Long = when (req) {
            is Req.Coins -> req.amount.toLong()
            is Req.Any -> req.of.filter { it.met(view) }.minOfOrNull { price(it) } ?: 0L
            else -> 0L
        }
        return requirements.sumOf { price(it) }
    }

    private fun summary(plan: Plan, view: PlayerView): String {
        if (!plan.found) return "unavailable (${plan.reason})."
        val steps = plan.legs.orEmpty().filterIsInstance<Leg.Walk>().sumOf { it.tiles.size - 1 }
        val fare = fare(crossings(plan).flatMap { it.reqs }, view)
        if (fare > view.coins) return "$steps steps, $fare coins. Bring ${fare - view.coins} more for all crossings."
        return "$steps steps" + if (fare > 0) ", $fare coins." else "."
    }

    /** The route, the arrow over its next crossing or end, and one still being planned are all gone. */
    internal fun off(p: Player) {
        val next = p.getAttribute("route:next", 0)
        if (next > GameWorld.ticks) p.setAttribute("route:next", next + 1) // the pulse waiting for the plan sees it is no longer asked for
        unmark(p)
        draw(p, null, p.location)
    }

    private fun unmark(p: Player) {
        val manager = p.hintIconManager
        val previous = p.getAttribute("route:slot", -1)
        if (previous >= 0 && manager.getIcon(previous) === p.getAttribute<Any?>("route:mark", null) && manager.getIcon(previous) != null)
            HintIconManager.removeHintIcon(p, previous)
    }

    internal fun mark(p: Player, tile: Location) {
        val manager = p.hintIconManager
        unmark(p)
        val slot = manager.freeSlot()
        if (slot < 0) return
        HintIconManager.registerHintIcon(p, tile, 1, -1, slot, 40, 3)
        val marker = manager.getIcon(slot) ?: return
        p.setAttribute("route:slot", slot)
        p.setAttribute("route:mark", marker)
        GameWorld.Pulser.submit(object : Pulse(100, p) {
            override fun pulse(): Boolean {
                if (manager.getIcon(slot) === marker) HintIconManager.removeHintIcon(p, slot)
                if (p.getAttribute<Any?>("route:mark", null) === marker) {
                    p.removeAttribute("route:mark")
                    p.removeAttribute("route:slot")
                }
                return true
            }
        })
    }

    private fun spells(p: Player, goal: Location, missing: MutableList<String>): List<Teleport> {
        if (p.isTeleBlocked || WildernessZone.getWilderness(p) > 20) return emptyList()
        val out = mutableListOf<Teleport>()
        for (t in BookTeleports.of(p)) {
            if (!t.learnt || p.skills.getLevel(Skills.MAGIC) < t.level) continue
            val need = SpellUtils.missingRune(p, t.runes)
            if (need == null) out += Teleport("${t.name} Teleport", t.to, 12, { false })
            else if (t.to.getDistance(goal) < 70 && t.to.getDistance(goal) < p.location.getDistance(goal))
                missing += "${t.name} Teleport needs ${need.name}. Check your runes."
        }
        return out
    }

    companion object {
        /** Counts the routes drawn for a player, so the client knows to ask for a new one (/api/route); 0 for none. */
        const val VARP = 3988
        /** The corners a drawn route holds at most: the longest walks have a few hundred. */
        private const val POINTS = 1500
        private const val DRAWN = "route:drawn"

        /** The route on show for [p], as the client's Route Planner draws it. On the game thread. */
        fun drawn(p: Player): Map<String, Any?> = p.getAttribute<Map<String, Any?>?>(DRAWN, null) ?: emptyMap()

        private fun draw(p: Player, plan: Plan?, goal: Location) {
            if (plan?.legs == null) { p.removeAttribute(DRAWN); setVarp(p, VARP, 0); return }
            val pieces = ArrayList<List<Location>>()
            val stops = ArrayList<Pair<Location, String?>>()
            for (leg in plan.legs) when (leg) {
                is Leg.Walk -> { pieces += leg.tiles.map { keyLoc(it) }; stops += keyLoc(leg.tiles.last()) to null }
                is Leg.Cross -> leg.edge.let { e -> stops += (if (e.teleport != null) keyLoc(e.from) else Location(e.click.x, e.click.y, e.click.z)) to (e.teleport?.name ?: "${e.click.option} ${e.name}") }
            }
            p.setAttribute(DRAWN, Spectate.drawn(goal, pieces, stops, POINTS))
            setVarp(p, VARP, getVarp(p, VARP) + 1)
        }
    }
}

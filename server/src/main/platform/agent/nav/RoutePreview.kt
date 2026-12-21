package platform.agent.nav

import content.skill.magic.SpellUtils
import core.api.Commands
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.command.PlayerCommands
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone

/** Map and clue route requests only display advice. Nothing here starts a trip or casts a spell. */
class RoutePreview : Commands {
    override fun defineCommands() {
        PlayerCommands.register("route", "/route x y plane [wild]", "Shift-click the map or use /route clue. Add wild to allow Wilderness paths.") { p, args ->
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

    private fun mark(p: Player, tile: Location) {
        val manager = p.hintIconManager
        val previous = p.getAttribute("route:slot", -1)
        if (previous >= 0 && manager.getIcon(previous) === p.getAttribute<Any?>("route:mark", null) && manager.getIcon(previous) != null)
            HintIconManager.removeHintIcon(p, previous)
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
        if (p.spellBookManager.spellBook != 192 || p.isTeleBlocked || WildernessZone.getWilderness(p) > 20) return emptyList()
        val out = mutableListOf<Teleport>()
        val seers = p.achievementDiaryManager.getDiary(DiaryType.SEERS_VILLAGE).level == 2 && p.equipment.get(0)?.id == 14631
        val varrock = if (p.getAttribute("diaries:varrock:alttele", false)) Location(3165, 3472, 0) else Location(3213, 3424, 0)
        fun add(name: String, level: Int, to: Location, vararg runes: Item) {
            if (p.skills.getLevel(Skills.MAGIC) < level) return
            val need = SpellUtils.missingRune(p, arrayOf(Item(563), *runes))
            if (need == null) out += Teleport("$name Teleport", to, 12, { false })
            else if (to.getDistance(goal) < 70 && to.getDistance(goal) < p.location.getDistance(goal))
                missing += "$name Teleport needs ${need.name}. Check your runes."
        }
        add("Varrock", 25, varrock, Item(556, 3), Item(554))
        add("Lumbridge", 31, Location(3221, 3219, 0), Item(556, 3), Item(557))
        add("Falador", 37, Location(2965, 3378, 0), Item(556, 3), Item(555))
        add("Camelot", 45, if (seers) Location(2725, 3485, 0) else Location(2758, 3478, 0), Item(556, 5))
        return out
    }
}

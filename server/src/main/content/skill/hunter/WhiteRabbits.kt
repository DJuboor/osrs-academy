package content.skill.hunter

import content.data.Quests
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * White rabbits, in the warren south of the Piscatoris hunting ground (the OSRS wiki's White rabbit; the 2009 wiki's Hunter):
 * from level 27, after Eagles' Peak, a ferret sent down one hole drives a rabbit out of it towards another, and a rabbit
 * snare on its way catches it. The ferret comes back 81 times in 100 at level 27, always at 99. A rabbit runs straight, and
 * a snare it passes over or beside takes it; how often the snare holds is ours.
 */
object WhiteRabbits {
    const val HOLE = 19337
    const val EMPTY_HOLE = 19338
    const val SNARE = 19333
    const val RABBIT = 1192
    const val LEVEL = 27

    /** The percentage of flushes the ferret comes back from. */
    fun ferretReturns(level: Int) = (80.9 + (level - LEVEL) * 19.1 / 72).coerceAtMost(100.0)

    /** The percentage of rabbits a snare holds. */
    fun holds(level: Int) = (50 + (level - LEVEL) * 45 / 72).coerceIn(50, 95)

    fun holes(near: Location): List<Scenery> = (-24..24).flatMap { x -> (-24..24).mapNotNull { y -> RegionManager.getObject(near.transform(x, y, 0))?.takeIf { it.id == HOLE } } }

    /** The tiles of a straight run. */
    fun run(from: Location, to: Location): List<Location> {
        val out = ArrayList<Location>(); var l = from
        while (l != to) { l = l.transform(Integer.signum(to.x - l.x), Integer.signum(to.y - l.y), 0); out += l }
        return out
    }

    fun flush(p: Player, hole: Scenery) {
        if (!isQuestComplete(p, Quests.EAGLES_PEAK)) { sendMessage(p, "You need to have completed the Eagles' Peak quest to hunt with a ferret."); return }
        val level = getStatLevel(p, Skills.HUNTER)
        if (level < LEVEL) { sendMessage(p, "You need a Hunter level of at least $LEVEL to catch a white rabbit."); return }
        if (!inInventory(p, Items.FERRET_10092)) { sendMessage(p, "You need a ferret to flush out the rabbit."); return }
        val to = holes(hole.location).filter { it.location != hole.location }.randomOrNull() ?: return
        sendMessage(p, "Your ferret scurries down the hole.")
        if (RandomFunction.random(1000) >= ferretReturns(level) * 10) { removeItem(p, Items.FERRET_10092); sendMessage(p, "It does not come back.") }
        replaceScenery(hole, EMPTY_HOLE, 10)
        val rabbit = NPC.create(RABBIT, hole.location).also { it.isRespawn = false; it.isNeverWalks = true; it.init() }
        val path = run(hole.location, to.location)
        GameWorld.Pulser.submit(object : Pulse(1, p) {
            var at = 0
            override fun pulse(): Boolean {
                if (at >= path.size) { rabbit.clear(); return true }
                val step = path.subList(at, minOf(at + 2, path.size)); at += step.size
                step.forEach { rabbit.walkingQueue.addPath(it.x, it.y, true) }
                val snare = HunterManager.getInstance(p)?.traps?.firstOrNull { t -> t.type == Traps.RABBIT_SNARE && !t.isCaught && !t.isFailed && t.getObject().id == SNARE && step.any { it.getDistance(t.getObject().location) < 1.5 } } ?: return false
                if (RandomFunction.random(100) >= holds(level)) return false
                rabbit.clear()
                snare.setObject(snare.type.nodes[0].transformId)
                snare.reward = snare.type.nodes[0]
                sendMessage(p, "A white rabbit is caught in your snare.")
                return true
            }
        })
    }
}

class WhiteRabbitListeners : InteractionListener {
    override fun defineListeners() {
        on(WhiteRabbits.HOLE, IntType.SCENERY, "flush") { player, node -> WhiteRabbits.flush(player, node as Scenery); return@on true }
        onUseWith(IntType.SCENERY, Items.FERRET_10092, WhiteRabbits.HOLE) { player, _, with -> WhiteRabbits.flush(player, with as Scenery); return@onUseWith true }
        onUseWith(IntType.ITEM, Items.BALL_OF_WOOL_1759, Items.RABBIT_FOOT_10134) { player, wool, foot ->
            if (getDynLevel(player, Skills.CRAFTING) < 37) { sendMessage(player, "You need a Crafting level of 37 to string that."); return@onUseWith true }
            if (removeItem(player, wool) && removeItem(player, foot)) { addItem(player, Items.STRUNG_RABBIT_FOOT_10132); rewardXP(player, Skills.CRAFTING, 4.0) }
            return@onUseWith true
        }
    }
}

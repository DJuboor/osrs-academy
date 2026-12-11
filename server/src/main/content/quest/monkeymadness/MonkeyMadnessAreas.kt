package content.quest.monkeymadness

import content.quest.monkeymadness.MonkeyMadness.Companion.BOAT
import content.quest.monkeymadness.MonkeyMadness.Companion.COMPLETE
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The places on Ape Atoll (and in the Ardougne zoo) that act on a step: where Zooknock's greegree spell reaches, the
 * approach to Marim's gate where the archers knock a human out, the jail's corridor with its two gorillas, the banana
 * garden the Monkey's Aunt watches, and the storeroom's light floor the sleeping monkey wakes to. Everything here sends
 * humans to the jail cell (MonkeyMadnessListeners.knockOut).
 */

/** Ape Atoll, its dungeon and the zoo: the monkey form comes and goes with the wielded greegree. */
class GreegreeArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = MonkeyMadnessListeners.GREEGREE_REGIONS.map { getRegionBorders(it) }.toTypedArray()
    override fun areaEnter(entity: Entity) { if (entity is Player) MonkeyMadnessListeners.refreshForm(entity) }
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player && !logout && MonkeyMadnessListeners.isMonkey(entity) && entity.location.regionId !in MonkeyMadnessListeners.GREEGREE_REGIONS) {
            entity.appearance.transformNPC(-1)
            entity.interfaceManager.restoreTabs()
            sendMessage(entity, "Zooknock's spell can't reach you here, and you return to your own shape.")
        }
    }
}

/** The clearing before the bamboo gate: a volley of poisoned arrows for any human on the quest who comes towards it. */
class MarimGateArea : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2715, 2757, 2727, 2765, 0, true))
    override fun areaEnter(entity: Entity) { if (entity.location.y < 2765) shoot(entity) }   // not when stepping out through the gate
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) { if (location.y > lastLocation.y) shoot(entity) }
    private fun shoot(entity: Entity) {
        val player = entity as? Player ?: return
        if (MonkeyMadnessListeners.isMonkey(player) || MonkeyMadness.stage(player) !in BOAT until COMPLETE) return
        MonkeyMadnessListeners.knockOut(player, Items.IRON_ARROWP_885, "You have been hit by poisoned arrows and knocked out!")
    }
}

/** The jail's corridor: Trefaji or Aberab within arm's reach puts a human back in the cell. */
class JailCorridorArea : MapArea {
    override fun defineAreaBorders() = arrayOf(BORDERS)
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (MonkeyMadnessListeners.isMonkey(player) || MonkeyMadness.stage(player) >= COMPLETE) return
        if (findLocalNPCs(player, GUARDS, 1).isNotEmpty())
            MonkeyMadnessListeners.knockOut(player, Items.STEEL_SCIMITAR_1325, "You are knocked unconscious by a blow to the head!")
    }

    companion object {
        val BORDERS = ZoneBorders(2771, 2792, 2773, 2803, 0, true)
        /** Trefaji and Aberab */
        val GUARDS = intArrayOf(1431, 1432)
    }
}

/** The banana garden: the Monkey's Aunt calls the guards on any human she comes upon (within three tiles as you move). */
class BananaGardenArea : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2739, 2791, 2748, 2800, 0, true))
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (MonkeyMadnessListeners.isMonkey(player) || MonkeyMadness.stage(player) !in BOAT until COMPLETE) return
        val aunt = findLocalNPCs(player, intArrayOf(NPCs.THE_MONKEYS_AUNT_1454), 3).firstOrNull() ?: return   // she has to come upon you
        sendChat(aunt, "How dare you come near my farmhouse! Guards! Guards! Remove this human!")
        MonkeyMadnessListeners.knockOut(player, Items.STEEL_SCIMITAR_1325, "You are knocked unconscious by a blow to the head!")
    }
}

/**
 * The storeroom (the U-shaped building with the dentures crate): a human who steps off the dark floor along its walls
 * onto the light square in the middle, or talks to the sleeping monkey, wakes him and he calls his comrades. One or two
 * of the level-149 ninja monkeys come in by the north opening after you; one that reaches you sends you to the jail.
 * Karam slips in and kills one of them, leaving its bones for anyone. Sources: the 2009 wiki's Monkey Madness guide,
 * its Karam page and its small ninja greegree page, the RS and OSRS guides; the sleeping monkey's spot from the OSRS
 * spawns; the light square from the cache's floor (overlay 101 against the walls' dark 14). A disguised monkey is let be.
 */
class StoreroomArea : MapArea {
    override fun defineAreaBorders() = arrayOf(Storeroom.LIGHT_FLOOR)
    override fun areaEnter(entity: Entity) { (entity as? Player)?.let { if (!MonkeyMadnessListeners.isMonkey(it)) Storeroom.wake(it) } }
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) = areaEnter(entity)
}

object Storeroom {
    val LIGHT_FLOOR = ZoneBorders(2762, 2767, 2767, 2772, 0, true)
    const val SLEEPING_MONKEY = 1451
    /** Duke, Oipuis, Uyoro, Ouhai and Uodai: the level-149 ninja monkeys, spawned nowhere else */
    val COMRADES = intArrayOf(1442, 1443, 1444, 1445, 1446)
    const val KARAM = 1421                      // the camouflaged Karam with no options (the one on the demon's ledge)
    val COME_IN = Location(2764, 2774, 0)       // the north opening
    const val BONES = Items.MONKEY_BONES_3180   // as Padulah's: the medium ninja greegree's
    const val KARAM_AFTER = 8                   // ticks before Karam strikes
    const val GIVE_UP = 100                     // ticks before the comrades leave
    const val ATTR_ALARM = "mm:storeroom-alarm"

    /** The sleeping monkey wakes and calls his comrades, unless they are already after [player]. */
    fun wake(player: Player) {
        val chasing = getAttribute<List<NPC>?>(player, ATTR_ALARM, null)
        if (chasing != null && chasing.any { it.isActive }) return
        sendMessage(player, "The sleeping monkey wakes up and calls for the guards!")
        findLocalNPC(player, SLEEPING_MONKEY)?.face(player)
        val comrades = (1..RandomFunction.random(1, 3)).map { i ->
            NPC.create(COMRADES[RandomFunction.random(COMRADES.size)], COME_IN.transform(i - 1, 0, 0)).also { it.isRespawn = false; it.isWalks = false; it.init() }
        }
        setAttribute(player, ATTR_ALARM, comrades)
        var ticks = 0
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                ticks++
                val left = comrades.filter { it.isActive }
                if (left.isEmpty()) return done()
                if (!player.isActive || ticks >= GIVE_UP || player.location.getDistance(COME_IN) > 20) { left.forEach { it.clear() }; return done() }
                if (ticks == KARAM_AFTER) karam(left.first())
                if (MonkeyMadnessListeners.isMonkey(player)) return false  // they don't arrest a monkey
                for (c in left) {
                    if (c.getAttribute("mm:dying", false)) continue
                    if (c.location.getDistance(player.location) <= 1.5) {
                        comrades.forEach { if (it.isActive) it.clear() }
                        MonkeyMadnessListeners.knockOut(player, Items.STEEL_SCIMITAR_1325, "You are knocked unconscious by a blow to the head!")
                        return done()
                    }
                    if (!c.walkingQueue.isMoving) forceWalk(c, player.location, "SMART")
                }
                return false
            }
            private fun done(): Boolean { removeAttribute(player, ATTR_ALARM); return true }
        })
    }

    /** Karam steps out of the shadows beside [monkey] and kills it; its bones are anyone's. */
    private fun karam(monkey: NPC) {
        val karam = NPC.create(KARAM, monkey.location.transform(-1, 0, 0)).also { it.isRespawn = false; it.isWalks = false; it.init() }
        karam.face(monkey)
        monkey.setAttribute("mm:dying", true)
        stopWalk(monkey)
        animate(monkey, 1384)   // the ninja monkeys' death
        runTask(karam, 2) {
            GroundItemManager.create(Item(BONES), monkey.location)
            monkey.clear()
            karam.clear()
        }
    }
}

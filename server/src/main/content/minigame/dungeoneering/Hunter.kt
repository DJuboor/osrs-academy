package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import kotlin.random.Random

/**
 * Hunter in a floor (Hunter page, 2010-04): from complexity 4 a room may hold a mastyx, docile, pacing about. A trap
 * fletched from branches is laid where the hunter stands (601 makes it an npc, named for the mastyx of its tier); a
 * mastyx near it is drawn in and caught at a chance of ours (half when trap and beast are one tier, a tenth more each
 * tier the trap is above it: the page says only that a higher-tier trap catches better), leaving its corpse, which a
 * knife skins at the mastyx's Hunter level for its XP, big bones and hides ("hunting gives several": ours two to four).
 * Killed instead, it drops one hide and its bones. All ids are 601's.
 */
object Hunting {
    const val TRAP_ITEM = 17756; const val TRAP_NPC = 11076; const val MASTYX = 11086; const val CORPSE = 11096
    const val HIDE = 17424; const val BIG_BONES = 17674
    const val LAY_ANIM = 5208; const val SKIN_ANIM = 6606
    val XP = listOf(55.0, 94.5, 164.0, 247.0, 330.0, 435.5, 519.0, 599.5, 673.0, 745.5)
    fun level(t: Int) = maxOf(1, 10 * t)

    /** A mastyx's chance in a trap: half at one tier, a tenth more a tier above, at least a twentieth, at most 95%. */
    fun catchChance(trap: Int, beast: Int) = (0.5 + 0.1 * (trap - beast)).coerceIn(0.05, 0.95)

    fun tierOfNpc(id: Int, first601: Int): Int? = (id - Dg.npc(first601)).takeIf { it in 0..9 }

    /** Lays [p]'s trap of tier [t] where they stand. */
    fun lay(p: Player, t: Int): Boolean {
        when {
            getDynLevel(p, Skills.HUNTER) < level(t) -> sendMessage(p, "You need a hunter level of ${level(t)} to lay this trap.")
            findLocalNPCs(p.location, 0).any { tierOfNpc(it.id, TRAP_NPC) != null } -> sendMessage(p, "There is already a trap here.")
            !removeItem(p, Dg.obj(TRAP_ITEM + 2 * t)) -> {}
            else -> {
                animate(p, LAY_ANIM)
                MastyxTrap(Dg.npc(TRAP_NPC + t), p.location, p.username).init()
                sendMessage(p, "You lay the trap.")
                DaemonheimTasks.laid(p, t)
                return true
            }
        }
        return false
    }

    /** Skins the mastyx corpse [npc] with a knife. */
    fun skin(p: Player, npc: NPC): Boolean {
        val k = tierOfNpc(npc.id, CORPSE) ?: return false
        when {
            !Dg.hasTool(p, Crafts.KNIFE) -> sendMessage(p, "You need a knife to skin this.")
            getDynLevel(p, Skills.HUNTER) < level(k) -> sendMessage(p, "You need a hunter level of ${level(k)} to skin this.")
            else -> {
                animate(p, SKIN_ANIM)
                npc.clear()
                addItemOrDrop(p, Dg.obj(BIG_BONES))
                addItemOrDrop(p, Dg.obj(HIDE + 2 * k), Random.nextInt(2, 5))
                SharedXp.reward(p, Skills.HUNTER, XP[k], level(k))
                sendMessage(p, "You skin the carcass.")
                return true
            }
        }
        return false
    }
}

/** A laid trap: every few ticks it draws in a mastyx within its room's reach and rolls to catch it. */
class MastyxTrap(id: Int, location: Location?, val owner: String = "") : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = MastyxTrap(id, location)
    override fun getIds(): IntArray = intArrayOf()
    private var wait = 0

    override fun init() { super.init(); isRespawn = false; isWalks = false }

    override fun handleTickActions() {
        if (++wait < 5) return
        wait = 0
        val trap = Hunting.tierOfNpc(id, Hunting.TRAP_NPC) ?: return
        val beast = findLocalNPCs(location, 7).firstOrNull { Hunting.tierOfNpc(it.id, Hunting.MASTYX) != null && it.isActive && it.skills.lifepoints > 0 } ?: return
        if (beast.location.getDistance(location) > 1.5) { beast.pulseManager.clear(); forceWalk(beast, location, "smart"); return }
        if (Random.nextDouble() >= Hunting.catchChance(trap, Hunting.tierOfNpc(beast.id, Hunting.MASTYX)!!)) return
        val k = Hunting.tierOfNpc(beast.id, Hunting.MASTYX)!!
        beast.clear(); clear()
        Mastyx(Dg.npc(Hunting.CORPSE + k), location).also { it.corpse = true }.init()
    }
}

/** A mastyx, pacing about its room, or its corpse once trapped. */
class Mastyx(id: Int, location: Location?) : AbstractNPC(id, location) {
    var corpse = false
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = Mastyx(id, location)
    override fun getIds(): IntArray = intArrayOf()

    override fun init() {
        super.init(); isRespawn = false; setAggressive(false)
        isWalks = !corpse; setWalkRadius(4)
    }

    override fun finalizeDeath(killer: Entity?) {
        val k = Hunting.tierOfNpc(id, Hunting.MASTYX)
        if (k != null) {
            val p = killer as? Player
            val at = DungeonDrops.spot(location, killer)
            GroundItemManager.create(Item(Dg.obj(Hunting.HIDE + 2 * k)), at, p)
            GroundItemManager.create(Item(Dg.obj(Hunting.BIG_BONES)), at, p)
        }
        super.finalizeDeath(killer)
    }
}

class HunterListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        on((0..9).map { Dg.obj(Hunting.TRAP_ITEM + 2 * it) }.toIntArray(), IntType.ITEM, "lay") { p, node ->
            Hunting.lay(p, Crafts.tierOfItem(node.id, Hunting.TRAP_ITEM)!!); true
        }
        on((0..9).map { Dg.npc(Hunting.TRAP_NPC + it) }.toIntArray(), IntType.NPC, "take") { p, node ->
            val t = Hunting.tierOfNpc(node.id, Hunting.TRAP_NPC) ?: return@on true
            if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return@on true }
            (node as NPC).clear()
            addItem(p, Dg.obj(Hunting.TRAP_ITEM + 2 * t))
            true
        }
        on((0..9).map { Dg.npc(Hunting.CORPSE + it) }.toIntArray(), IntType.NPC, "skin") { p, node -> Hunting.skin(p, node as NPC); true }
    }
}

package content.quest.monkeymadness

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The creatures of Ape Atoll and the quest's fights: the monkeys, guards and jungle beasts that ignore a greegree'd
 * player (and can't be attacked by one), the bones each kind of monkey leaves for Zooknock's greegrees, the jail
 * guards' patrol, and the jungle demon with the 10th squad's volleys. Their talk is in MonkeyMadnessAtollDialogues.
 */

/** Everything on the atoll and in its dungeon that would attack a human. */
private val APE_ATOLL_IDS = intArrayOf(NPCs.MONKEY_GUARD_1455, NPCs.MONKEY_ARCHER_1456, NPCs.MONKEY_ARCHER_1457, NPCs.MONKEY_ARCHER_1458,
            NPCs.MONKEY_GUARD_1459, NPCs.MONKEY_GUARD_1460, NPCs.ELDER_GUARD_1461, NPCs.ELDER_GUARD_1462,
            NPCs.MONKEY_ZOMBIE_1465, NPCs.MONKEY_ZOMBIE_1466, NPCs.MONKEY_ZOMBIE_1467, NPCs.SKELETON_1471,
            1473, 1474, 1477, 1478, 1479, NPCs.PADULAH_1447, NPCs.KRUK_1441, 1442, 1443, 1444, 1445, 1446, 1431, 1432)

/** Everything on the atoll and in its dungeon that would attack a human: a monkey walks past them all. */
class ApeAtollBehavior : NPCBehavior(*APE_ATOLL_IDS) {
    companion object {
        /** The remains each kind of monkey leaves: the key to Zooknock's greegrees (MonkeyMadnessListeners.GREEGREE_BONES). */
        val BONES = mapOf(
            NPCs.MONKEY_ARCHER_1456 to Items.MONKEY_BONES_3179, NPCs.MONKEY_ARCHER_1457 to Items.MONKEY_BONES_3179, NPCs.MONKEY_ARCHER_1458 to Items.MONKEY_BONES_3179,
            NPCs.MONKEY_GUARD_1455 to Items.MONKEY_BONES_3180, NPCs.PADULAH_1447 to Items.MONKEY_BONES_3180,
            1442 to Items.MONKEY_BONES_3180, 1443 to Items.MONKEY_BONES_3180, 1444 to Items.MONKEY_BONES_3180, 1445 to Items.MONKEY_BONES_3180, 1446 to Items.MONKEY_BONES_3180, // the storeroom's ninja monkeys, level 149 as Padulah (2009)
            NPCs.MONKEY_GUARD_1459 to Items.MONKEY_BONES_3181, NPCs.MONKEY_GUARD_1460 to Items.MONKEY_BONES_3182,
            NPCs.MONKEY_ZOMBIE_1467 to Items.MONKEY_BONES_3185, NPCs.MONKEY_ZOMBIE_1465 to Items.MONKEY_BONES_3186, NPCs.MONKEY_ZOMBIE_1466 to Items.MONKEY_BONES_3186)
    }

    override fun canSelectTarget(self: NPC, target: Entity) = !(target is Player && MonkeyMadnessListeners.isMonkey(target))

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && MonkeyMadnessListeners.isMonkey(attacker)) {
            if (shouldSendMessage) sendMessage(attacker, "You can't attack whilst disguised as a monkey.")
            return false
        }
        return super.canBeAttackedBy(self, attacker, style, shouldSendMessage)
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        BONES[self.id]?.let { bones -> if (drops.none { it.id == bones }) drops.add(Item(bones)) }
    }
}

/**
 * Trefaji and Aberab pace the jail's corridor one at a time: the one on duty walks its length twice, there and back,
 * then goes to the guardroom north-west of it, and only once he is there does the other come out. The changeover is
 * the prisoner's way out (the RS guide: "as soon as he is in the guard room to the north-west, run out").
 */
class JailGuardBehavior : NPCBehavior(1431, 1432) {
    /** A steady beat: pause three ticks at an end of the corridor, then pace to the other, so a prisoner can time the dash. */
    override fun tick(self: NPC): Boolean {
        self.properties.isNPCWalkable = true // the corridor is a tile wide: they pass each other, or both stand there for good (NPC.isBlockedAt)
        if (self.walkingQueue.isMoving || self.inCombat()) return true
        if (onDuty != self.id) {
            val post = GUARDROOM.getValue(self.id)
            if (self.location != post) { forceWalk(self, post, "smart"); return true }
            // back in the guardroom from a shift: the other takes over
            if (self.getAttribute("mm:relieved", false)) { self.removeAttribute("mm:relieved"); onDuty = GUARDROOM.keys.first { it != self.id } }
            return true
        }
        val pause = self.getAttribute("mm:patrol-pause", 0)
        if (pause < 3) { self.setAttribute("mm:patrol-pause", pause + 1); return true }
        self.setAttribute("mm:patrol-pause", 0)
        val legs = self.getAttribute("mm:patrol-legs", 0)
        if (legs >= SHIFT_LEGS) {
            self.setAttribute("mm:patrol-legs", 0)
            self.setAttribute("mm:patrol", -1)
            self.setAttribute("mm:relieved", true)
            onDuty = 0 // nobody on the corridor until he is back in the guardroom
            return true
        }
        self.setAttribute("mm:patrol-legs", legs + 1)
        val route = MonkeyMadnessListeners.JAIL_PATROL
        val next = (self.getAttribute("mm:patrol", -1) + 1) % route.size
        self.setAttribute("mm:patrol", next)
        forceWalk(self, route[next], "smart")
        return true
    }

    companion object {
        /** Where each waits off duty: the guardroom north-west of the corridor (their OSRS spawns). */
        val GUARDROOM = mapOf(1431 to Location(2768, 2803, 0), 1432 to Location(2764, 2803, 0))
        /** A shift: the corridor's length twice, there and back (the guides: "patrol the area twice ... then leave"). */
        private const val SHIFT_LEGS = 4
        /** The guard on the corridor now: Trefaji first; 0 while one walks back to the guardroom. */
        private var onDuty = 1431
    }
}

/** Glough's 'pet' on the ledge: the squad peppers it from the bridges, and its death moves the quest on. */
class JungleDemonBehavior : NPCBehavior(NPCs.JUNGLE_DEMON_1472) {
    override fun tick(self: NPC): Boolean {
        val owner = self.getAttribute<Player?>(MonkeyMadnessListeners.ATTR_OWNER, null) ?: return true
        if (!owner.isActive || owner.location.getDistance(self.location) > 40) { MonkeyMadnessListeners.clearLedge(owner); return true }
        // The squad does much of the work from the bridges (the 2009 article: let the gnomes take it low): a volley
        // about every other tick for 3-9, on the demon only, never the player.
        if (self.inCombat() && RandomFunction.random(2) == 0) {
            val squad = findLocalNPCs(self, MonkeyMadnessListeners.SQUAD_ON_LEDGE, 20).filter { it.getAttribute<Player?>(MonkeyMadnessListeners.ATTR_OWNER, null) == owner }
            squad.randomOrNull()?.let { gnome ->
                face(gnome, self)
                spawnProjectile(gnome, self, MonkeyMadnessListeners.SQUAD_PROJECTILE)
                self.impactHandler.manualHit(gnome, RandomFunction.random(3, 10), ImpactHandler.HitsplatType.NORMAL, 2)
            }
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = self.getAttribute<Player?>(MonkeyMadnessListeners.ATTR_OWNER, null)
        if (attacker is Player && owner != null && owner != attacker) {
            if (shouldSendMessage) sendMessage(attacker, "That demon is somebody else's fight.")
            return false
        }
        return super.canBeAttackedBy(self, attacker, style, shouldSendMessage)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = self.getAttribute<Player?>(MonkeyMadnessListeners.ATTR_OWNER, null) ?: return
        if (MonkeyMadness.stage(owner) == MonkeyMadness.SIGIL) MonkeyMadness.setStage(owner, MonkeyMadness.DEMON_DEAD)
        sendMessage(owner, "The jungle demon falls. The 10th squad lowers its weapons.")
    }
}

/** The squad on the ledge can't be fought. */
class SquadBehavior : NPCBehavior(*MonkeyMadnessListeners.SQUAD_ON_LEDGE) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "The gnome is on your side.")
        return false
    }
}

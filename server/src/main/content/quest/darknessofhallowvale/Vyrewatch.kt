package content.quest.darknessofhallowvale

import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ARRIVED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_CART
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_IN_MINE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.DAEYALT_ORE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.GOT_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNOCKED_OUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.VANSTROM
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.done
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction

/**
 * The vyrewatch of Meiyerditch. They patrol the city and now and then take an interest in a player there: a blood
 * tithe (about a tenth of the player's hitpoints, the 2009 walkthrough), a fight they cannot lose (no weapon hurts
 * them; poison and recoil still do), a distraction that works more often for a better thief, or, once the player has
 * met the Myreque, a spell in the daeyalt mine: fifteen ores in the cart and the guards let you out in the north-east
 * of the city. A vyrewatch is not aggressive otherwise. A player who says nothing for half a minute pays the tithe.
 */
object Vyrewatch {
    const val ATTR_CHALLENGER = "hallowvale:challenger"
    const val ATTR_NOTICED = "hallowvale:noticed"
    const val ATTR_FED = "hallowvale:fed"
    private const val ANIM_BITE = 7435
    private const val ANIM_PICK = 625

    /** Wearing all three pieces of Trader Sven's vyrewatch clothes makes a vyrewatch's interest rarer (2009 snapshot). */
    private val DISGUISE = intArrayOf(9634, 9636, 9638)

    fun minesOpen(player: Player) = stage(player) >= GOT_MESSAGE || done(player)
    fun hasPickaxe(player: Player) = HallowvaleListeners.PICKAXES.any { inInventory(player, it) || inEquipment(player, it) }

    /** Takes an interest in [player]: walks over, says so, and asks its question. */
    fun notice(player: Player, npc: NPC) {
        sendMessage(player, "A vyrewatch takes an interest in you.")
        setAttribute(player, ATTR_NOTICED, GameWorld.ticks)
        setAttribute(npc, ATTR_FED, GameWorld.ticks + 50)
        npc.walkingQueue.reset()
        npc.pulseManager.clear()
        face(npc, player)
        player.walkingQueue.reset()
        DialogueLabeller.open(player, VyrewatchNoticeDialogue(), npc)
    }

    fun tithe(player: Player, npc: NPC) {
        closeDialogue(player)
        removeAttribute(player, ATTR_NOTICED)
        face(npc, player)
        animate(npc, ANIM_BITE)
        lock(player, 2)
        val damage = maxOf(1, player.skills.maximumLifepoints / 10)
        runTask(player, 1) { impact(player, minOf(damage, player.skills.lifepoints - 1).coerceAtLeast(0)) }
        setAttribute(npc, ATTR_FED, GameWorld.ticks + 25)
    }

    fun challenge(player: Player, npc: NPC) {
        closeDialogue(player)
        removeAttribute(player, ATTR_NOTICED)
        setAttribute(player, ATTR_CHALLENGER, npc)
        npc.attack(player)
    }

    fun distracted(player: Player): Boolean {
        val chance = (0.3 + getStatLevel(player, core.game.node.entity.skill.Skills.THIEVING) / 150.0).coerceAtMost(0.9)
        return RandomFunction.random(1000) < (chance * 1000).toInt()
    }

    fun sneakAway(player: Player, npc: NPC) {
        removeAttribute(player, ATTR_NOTICED)
        setAttribute(npc, ATTR_FED, GameWorld.ticks + 25)
        val dx = Integer.signum(player.location.x - npc.location.x).let { if (it == 0) 1 else it }
        val dy = Integer.signum(player.location.y - npc.location.y)
        forceWalk(player, player.location.transform(dx * 5, dy * 5, 0), "smart")
    }

    fun sendToMines(player: Player, npc: NPC) {
        closeDialogue(player)
        removeAttribute(player, ATTR_NOTICED)
        face(npc, player)
        lock(player, 5)
        player.interfaceManager.openOverlay(core.game.component.Component(115))
        queueScript(player, 3, core.game.interaction.QueueStrength.SOFT) {
            setAttribute(player, ATTR_IN_MINE, true)
            teleport(player, DarknessOfHallowvale.MINE)
            player.interfaceManager.closeOverlay()
            sendMessage(player, "You are taken to the daeyalt mine.")
            return@queueScript stopExecuting(player)
        }
    }

    fun mine(player: Player) {
        if (!hasPickaxe(player)) { sendMessage(player, "You need a pickaxe to mine this rock."); return }
        if (freeSlots(player) == 0) { sendDialogue(player, "Your inventory is too full to hold any more ore."); return }
        sendMessage(player, "You swing your pick at the rock.")
        lock(player, 4)
        animate(player, ANIM_PICK)
        queueScript(player, 3, core.game.interaction.QueueStrength.SOFT) {
            if (addItem(player, DAEYALT_ORE)) sendMessage(player, "You manage to mine some daeyalt.")
            animate(player, -1)
            return@queueScript stopExecuting(player)
        }
    }

    fun fillCart(player: Player) {
        val cart = getAttribute(player, ATTR_CART, 0)
        val room = 15 - cart
        val ore = amountInInventory(player, DAEYALT_ORE)
        when {
            room <= 0 -> sendDialogue(player, "The cart is now full.")
            ore == 0 -> sendDialogue(player, "The cart can hold $room more ore${if (room == 1) "" else "s"}.")
            else -> {
                val put = minOf(ore, room)
                removeItem(player, core.game.node.item.Item(DAEYALT_ORE, put))
                setAttribute(player, ATTR_CART, cart + put)
                setVarbit(player, DarknessOfHallowvale.VB_CART, cart + put)
                val left = room - put
                sendDialogue(player, if (left == 0) "You deposit $put ore${if (put == 1) "" else "s"} into the cart. The cart is now full."
                    else "You deposit $put ore${if (put == 1) "" else "s"} into the cart. The cart can hold $left more ore${if (left == 1) "" else "s"}.")
            }
        }
    }

    fun leaveMines(player: Player) {
        closeDialogue(player)
        setAttribute(player, ATTR_CART, 0)
        setVarbit(player, DarknessOfHallowvale.VB_CART, 0)
        removeAttribute(player, ATTR_IN_MINE)
        lock(player, 4)
        queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) {
            teleport(player, DarknessOfHallowvale.MINE_EXIT)
            sendMessage(player, "The guards let you out of the mine.")
            return@queueScript stopExecuting(player)
        }
    }

    /** One look round for a vyrewatch that might take an interest in [player]; false once the player has left. */
    fun watch(player: Player): Boolean {
        if (!player.isActive || !MeiyerditchArea.inside(player.location)) return false
        val s = stage(player)
        if (s < ARRIVED && !done(player)) return true
        if (s == VANSTROM || s == KNOCKED_OUT) return true
        val noticed = getAttribute(player, ATTR_NOTICED, -1)
        if (noticed >= 0) {
            // no answer after half a minute: the vyrewatch takes its bite
            if (GameWorld.ticks - noticed > 75) {
                val npc = findLocalNPCs(player, DarknessOfHallowvale.VYREWATCH, 12).firstOrNull()
                removeAttribute(player, ATTR_NOTICED)
                if (npc != null && player.dialogueInterpreter.dialogue != null) { sendPlayerDialogue(player, "Okay, have a bite."); tithe(player, npc) }
            }
            return true
        }
        if (player.locks.isMovementLocked || player.dialogueInterpreter.dialogue != null || player.inCombat() || getAttribute(player, "cutscene", null as Any?) != null) return true
        val odds = if (DISGUISE.all { inEquipment(player, it) }) 40 else 12
        if (RandomFunction.random(odds) != 0) return true
        val npc = findLocalNPCs(player, DarknessOfHallowvale.VYREWATCH, 10)
            .filter { !it.properties.combatPulse.isAttacking && getAttribute(it, ATTR_FED, 0) < GameWorld.ticks }
            .minByOrNull { it.location.getDistance(player.location) } ?: return true
        notice(player, npc)
        return true
    }
}

/** Meiyerditch and the walls of Castle Drakan: where the vyrewatch watch. The hideout and the mine are elsewhere. */
class MeiyerditchArea : MapArea {
    companion object {
        val BORDERS = arrayOf(ZoneBorders(3584, 3136, 3647, 3330), ZoneBorders(3515, 3320, 3610, 3400))
        fun inside(l: Location) = BORDERS.any { it.insideBorder(l) }
    }

    override fun defineAreaBorders() = BORDERS

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (getAttribute(player, "hallowvale:watched", false)) return
        setAttribute(player, "hallowvale:watched", true)
        GameWorld.Pulser.submit(object : Pulse(10, player) {
            override fun pulse(): Boolean {
                val keep = Vyrewatch.watch(player)
                if (!keep) removeAttribute(player, "hallowvale:watched")
                return !keep
            }
        })
    }
}

/** The vyrewatch: no weapon of this world hurts them, and they fight only a player who chose to fight. */
class VyrewatchBehavior : NPCBehavior(*DarknessOfHallowvale.VYREWATCH) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        target is Player && getAttribute(target, Vyrewatch.ATTR_CHALLENGER, null as NPC?) === self

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (content.quest.legacyofseergaze.SeergazeCombat.flailBlow(self, attacker, state)) return // Legacy of Seergaze: the Ivandis flail hurts them
        state.estimatedHit = 0
        if (state.secondaryHit > 0) state.secondaryHit = 0
    }

    /** Legacy of Seergaze: only the flail's kill leaves a corpse. */
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<core.game.node.item.Item>) =
        content.quest.legacyofseergaze.SeergazeCombat.flailKill(killer, drops)

    override fun tick(self: NPC): Boolean {
        // a challenger who left the city or died is forgotten
        val victim = self.properties.combatPulse.getVictim() as? Player
        if (victim != null && (!victim.isActive || !MeiyerditchArea.inside(victim.location))) {
            self.properties.combatPulse.stop()
            removeAttribute(victim, Vyrewatch.ATTR_CHALLENGER)
        }
        return true
    }
}

/** Vanstrom Klause on the south wall: nothing hurts him, and five of his blows put the player down without killing. */
class VanstromBehavior : NPCBehavior(DarknessOfHallowvale.VANSTROM_ATTACK) {
    override fun canSelectTarget(self: NPC, target: Entity) = target === getAttribute(self, "hallowvale:owner", null as Player?)

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        state.estimatedHit = 0
        if (state.secondaryHit > 0) state.secondaryHit = 0
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        val hits = getAttribute(self, "hallowvale:hits", 0) + 1
        setAttribute(self, "hallowvale:hits", hits)
        val protected = player.prayer.get(core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE)
        val raw = if (protected) 0 else RandomFunction.random(player.skills.maximumLifepoints / 8 + 1)
        state.estimatedHit = minOf(raw, player.skills.lifepoints - 1).coerceAtLeast(0)
        if (hits >= 5) runTask(player, 2) { HallowvaleCutscenes.knockedOut(player, self) }
    }

    override fun tick(self: NPC): Boolean {
        val owner = getAttribute(self, "hallowvale:owner", null as Player?)
        if (owner == null || !owner.isActive || owner.location.getDistance(self.location) > 15) { self.clear(); return false }
        return true
    }
}

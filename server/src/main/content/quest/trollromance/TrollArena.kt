package content.quest.trollromance

import content.quest.trollromance.TrollRomance.Companion.ARRG_DEFEATED
import content.quest.trollromance.TrollRomance.Companion.FIGHT_ARRG
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import org.rs09.consts.NPCs

/**
 * The troll arena west of Trollheim, where the player takes Arrg "outside". Arrg (1556, the attackable one) is the
 * player's own: he appears when a player who owes the fight is in the arena and goes when they leave it, so a player
 * who dies can come back and fight him again (the quest page). On a return he waits for the player to strike first.
 */
object TrollArena {
    const val ARRG = NPCs.ARRG_1556
    private const val ATTR_ARRG = "troll-romance:arrg"
    private const val ATTR_CHALLENGED = "troll-romance:challenged"
    val PLAYER_SPOT: Location = Location.create(2905, 3618, 0)
    val ARRG_SPOT: Location = Location.create(2915, 3616, 0)
    /** Inside the arena's fence; the gates are at 2897,3618-3619. */
    val BORDERS = ZoneBorders(2898, 3604, 2925, 3627, 0)

    fun challenge(player: Player) {
        setAttribute(player, ATTR_CHALLENGED, true)
        teleport(player, PLAYER_SPOT)
    }

    fun entered(entity: Entity) {
        val player = entity as? Player ?: return
        if (TrollRomance.stage(player) != FIGHT_ARRG) return
        val attack = getAttribute(player, ATTR_CHALLENGED, false)
        removeAttribute(player, ATTR_CHALLENGED)
        val existing = getAttribute<NPC?>(player, ATTR_ARRG, null)
        if (existing != null && existing.isActive) return
        val arrg = NPC(ARRG, ARRG_SPOT)
        arrg.isRespawn = false
        setAttribute(arrg, "target", player)
        setAttribute(player, ATTR_ARRG, arrg)
        arrg.init()
        face(arrg, player)
        if (attack) arrg.attack(player)
    }


    fun clear(player: Player) {
        val arrg = getAttribute<NPC?>(player, ATTR_ARRG, null) ?: return
        removeAttribute(player, ATTR_ARRG)
        if (arrg.isActive && !DeathTask.isDead(arrg)) poofClear(arrg)
    }

    fun defeated(player: Player) {
        removeAttribute(player, ATTR_ARRG)
        if (TrollRomance.stage(player) == FIGHT_ARRG) TrollRomance.setStage(player, ARRG_DEFEATED)
    }
}

/** The arena as an area: Arrg comes and goes with the player who owes the fight. */
class TrollArenaArea : MapArea {
    override fun defineAreaBorders() = arrayOf(TrollArena.BORDERS)
    override fun areaEnter(entity: Entity) = TrollArena.entered(entity)
    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        TrollArena.clear(player)
    }
}

/**
 * Arrg in the arena: melee (slash, troll swing 1158 as Dad's) and a thrown rock (1142, projectile 276 as the thrower
 * trolls'), switching without warning; only the player who challenged him can fight him. "Arrg!" as he falls.
 */
class ArrgBehavior : NPCBehavior(NPCs.ARRG_1556) {
    private val melee = SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(1158, Priority.HIGH))
    private val ranged = SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(1142, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, 276, 40, 36, 41, 46, 5, 255))
    private val handler = MultiSwingHandler(true, melee, ranged)

    private fun owner(self: NPC) = getAttribute<Player?>(self, "target", null)

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && attacker != owner(self)) {
            if (shouldSendMessage) sendMessage(attacker, "Arrg is busy with someone else.")
            return false
        }
        return true
    }

    override fun canSelectTarget(self: NPC, target: Entity) = target == owner(self)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = handler

    override fun tick(self: NPC): Boolean {
        val owner = owner(self)
        if (owner == null || !owner.isActive || owner.location.z != self.location.z || owner.location.getDistance(self.location) > 30) {
            poofClear(self)
        }
        return true
    }

    override fun onDeathStarted(self: NPC, killer: Entity) {
        sendChat(self, "Arrg!")
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: (killer as? Player) ?: return
        TrollArena.defeated(player)
    }

}

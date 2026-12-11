package content.quest.curseofarrav

import content.quest.curseofarrav.ArravIds as I
import content.quest.curseofarrav.CurseOfArrav.Companion as Q
import core.api.*
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player

/**
 * Zemouregal's fort: the undead Arrav fights the one player who spoke to him (his level 180 combat form, [I.ARRAV_FIGHT])
 * and, once three quarters of his life are left, stops, speaks and is called away by his master.
 */
object ArravFight {
    const val OWNER = "coa:arrav-owner"
    private const val HITS = "coa:arrav-hits"

    fun begin(p: Player, talk: NPC?) {
        val arrav = talk?.takeIf { it.isActive && it.id == I.ARRAV_TALK } ?: return
        setAttribute(arrav, OWNER, p.username)
        arrav.transform(I.ARRAV_FIGHT)
        arrav.skills.lifepoints = arrav.skills.maximumLifepoints
        runTask(arrav, 1) { if (arrav.isActive && p.isActive) arrav.attack(p) }
        // the fight is dropped if the player dies, leaves or wanders away
        val start = p.location
        queueScript(p, 2, QueueStrength.SOFT) { _ ->
            val over = arrav.id != I.ARRAV_FIGHT || getAttribute(arrav, OWNER, "") != p.username
            when {
                over -> stopExecuting(p)
                !p.isActive || DeathTask.isDead(p) || !p.location.withinDistance(start, 20) -> { reset(arrav); stopExecuting(p) }
                else -> keepRunning(p)
            }
        }
    }

    fun reset(arrav: NPC) {
        removeAttribute(arrav, OWNER)
        removeAttribute(arrav, HITS)
        arrav.properties.combatPulse.stop()
        arrav.reTransform()
        arrav.skills.lifepoints = arrav.skills.maximumLifepoints
    }

    /** At three quarters: Arrav stops, speaks through his master's hold, and is called away. */
    fun stop(arrav: NPC, p: Player) {
        p.properties.combatPulse.stop()
        reset(arrav)
        Q.setStage(p, Q.ARRAV_FREED)
        ArravTalk.play(p, "Confronting Arrav/Once Arrav's health is down to 75%", arrav)
    }

    /** "Arrav teleports away": gone for a minute, then back at his post. */
    fun release(p: Player) {
        val arrav = findLocalNPC(p, I.ARRAV_TALK) ?: return
        val at = arrav.location
        arrav.setInvisible(true)
        arrav.walkingQueue.reset()
        runWorldTask(100) { arrav.setInvisible(false); arrav.properties.teleportLocation = at }
    }

    fun hit(arrav: NPC, p: Player) {
        val hits = getAttribute(arrav, HITS, 0) + 1
        setAttribute(arrav, HITS, hits)
        if (hits % 3 == 0) sendChat(arrav, ArravTalk.lines("Confronting Arrav/After hitting Arrav a few times").firstOrNull { it.kind == 'L' }?.b ?: return)
    }
}

class ArravBehavior : NPCBehavior(I.ARRAV_FIGHT) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && getAttribute(self, ArravFight.OWNER, "") == attacker.username) return true
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "Arrav is fighting somebody else.")
        return false
    }

    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (attacker !is Player || getAttribute(self, ArravFight.OWNER, "") != attacker.username) return
        if (self.skills.lifepoints <= self.skills.maximumLifepoints * 3 / 4) ArravFight.stop(self, attacker)
        else ArravFight.hit(self, attacker)
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        // he is never killed here: a blow past three quarters stops at three quarters
        val floor = self.skills.maximumLifepoints * 3 / 4
        val room = self.skills.lifepoints - floor
        if (state.estimatedHit > room) state.estimatedHit = maxOf(room, 0)
    }
}

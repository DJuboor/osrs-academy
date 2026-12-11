package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics

/**
 * The quest's fights. Each spawns its foes for the one player (no respawn, "wgs:owner" names whose fight it is),
 * watches them, and moves the quest on when the last falls; leaving or dying ends the fight and it can be started
 * again from the same NPC or place.
 */
object WgsFights {
    const val OWNER = "wgs:owner"

    fun spawn(player: Player, id: Int, at: Location, attack: Boolean = true): NPC {
        val npc = NPC.create(id, at)
        npc.isRespawn = false
        npc.isWalks = true
        setAttribute(npc, OWNER, player.username)
        npc.init()
        if (attack) runTask(npc, 2) { if (npc.isActive && player.isActive) npc.attack(player) }
        return npc
    }

    fun ownedBy(npc: NPC, player: Player) = getAttribute(npc, OWNER, "") == player.username

    /** Watches [foes]; [won] runs once all are dead, the fight is dropped when the player dies, leaves or wanders off. */
    fun watch(player: Player, foes: List<NPC>, range: Int = 32, won: () -> Unit) {
        val start = player.location
        queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) { _ ->
            val gone = foes.all { !it.isActive || DeathTask.isDead(it) }
            when {
                gone -> { won(); return@queueScript stopExecuting(player) }
                !player.isActive || DeathTask.isDead(player) || !player.location.withinDistance(start, range) -> {
                    foes.forEach { if (it.isActive) it.clear() }
                    return@queueScript stopExecuting(player)
                }
                else -> return@queueScript keepRunning(player)
            }
        }
    }

    /** Taverley, upstairs: two assassins come up the stairs. */
    fun assassins(player: Player) {
        if (Q.stage(player) != Q.ASSASSINS || getAttribute(player, "wgs:fighting", false)) return
        setAttribute(player, "wgs:fighting", true)
        val foes = listOf(spawn(player, W.ASSASSIN, Location.create(2913, 3450, 1)), spawn(player, W.ASSASSIN, Location.create(2912, 3448, 1)))
        watch(player, foes) {
            removeAttribute(player, "wgs:fighting")
            Q.setStage(player, Q.FIND_MOVARIO)
            WgsTalk.play(player, "The Crux Eqal/Talking to Thaerisk after killing the assassins", W.THAERISK)
        }
        runWorldTask(60) { removeAttribute(player, "wgs:fighting") }
    }

    /** McGrubor's Wood: two mercenary axemen and a mercenary mage on Idria and the Guardians. */
    fun mercenaries(player: Player) {
        if (Q.stage(player) != Q.MERCENARIES || getAttribute(player, "wgs:fighting", false)) return
        setAttribute(player, "wgs:fighting", true)
        val base = W.MCGRUBORS
        val foes = listOf(
            spawn(player, W.MERC_AXEMAN, base.transform(-2, 1, 0)), spawn(player, W.MERC_AXEMAN, base.transform(2, 1, 0)),
            spawn(player, W.MERC_MAGE, base.transform(0, 3, 0)),
        )
        watch(player, foes) {
            removeAttribute(player, "wgs:fighting")
            Q.setStage(player, Q.MEET_IDRIA)
            sendMessage(player, "The last of the mercenaries falls. Idria wants a word.")
        }
        runWorldTask(100) { removeAttribute(player, "wgs:fighting") }
    }

    /** The Dark Squall's room: Surok Magis, hurt only by magic and not through a powered staff. */
    fun surok(player: Player) {
        if (Q.stage(player) != Q.CATACOMBS || getAttribute(player, "wgs:fighting", false)) return
        setAttribute(player, "wgs:fighting", true)
        val surok = spawn(player, W.SUROK_FIGHT, W.SQUALL_SPOT)
        watch(player, listOf(surok)) {
            removeAttribute(player, "wgs:fighting")
            Q.setFlag(player, "surok-beaten")
            val caught = spawn(player, W.SUROK_CAUGHT, W.SQUALL_SPOT, attack = false)
            caught.isWalks = false
            runWorldTask(300) { if (caught.isActive) caught.clear() }
            sendMessage(player, "Surok Magis collapses. Now is the time to plant the teleorb.")
        }
        runWorldTask(200) { removeAttribute(player, "wgs:fighting") }
    }

    /** Before the mysterious stone: the Balance Elemental, which turns melee, ranged and magic in turn. */
    fun balance(player: Player, at: Location) {
        if (Q.stage(player) != Q.BALANCE || getAttribute(player, "wgs:fighting", false)) return
        setAttribute(player, "wgs:fighting", true)
        val e = spawn(player, W.BALANCE_ELEMENTAL[0], at)
        watch(player, listOf(e)) {
            removeAttribute(player, "wgs:fighting")
            Q.setFlag(player, "balance-beaten")
            WgsTalk.play(player, "RS:The mysterious stone/Battling the Balance Elemental/Upon dying", W.BALANCE_ELEMENTAL[0])
        }
        runWorldTask(300) { removeAttribute(player, "wgs:fighting") }
    }

    /** Lucien's parting gift: two tormented demons, with Idria and the Guardians beside the player. */
    fun demons(player: Player, at: Location) {
        if (Q.stage(player) != Q.DEMONS || getAttribute(player, "wgs:fighting", false)) return
        setAttribute(player, "wgs:fighting", true)
        val foes = listOf(spawn(player, W.TORMENTED_DEMON, at.transform(-2, 2, 0)), spawn(player, W.TORMENTED_DEMON, at.transform(2, 2, 0)))
        val idria = spawn(player, W.IDRIA, at.transform(-1, -1, 0), attack = false)
        val guards = listOf(spawn(player, W.GUARDIAN_FIGHTER, at.transform(1, -1, 0), attack = false), spawn(player, W.GUARDIAN_FIGHTER, at.transform(0, -2, 0), attack = false))
        runTask(player, 3) { guards.zip(foes).forEach { (g, d) -> if (g.isActive && d.isActive) g.attack(d) } }
        watch(player, foes) {
            removeAttribute(player, "wgs:fighting")
            Q.setFlag(player, "demons-beaten")
            sendMessage(player, "The tormented demons fall. Idria is waiting.")
            runWorldTask(200) { (guards + idria).forEach { if (it.isActive) it.clear() } }
        }
        runWorldTask(400) { removeAttribute(player, "wgs:fighting") }
    }
}

/** Surok in the Dark Squall's room: only spells hurt him, and not those cast through a powered staff. */
class SurokFightBehavior : NPCBehavior(W.SUROK_FIGHT) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && !WgsFights.ownedBy(self, attacker)) return false
        if (style != CombatStyle.MAGIC) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "Surok's dark magic turns your blow aside. Only magic will hurt him.")
            return false
        }
        return true
    }

    override fun tick(self: NPC): Boolean {
        val t = getAttribute(self, "wgs:t", 0) + 1
        setAttribute(self, "wgs:t", t)
        val target = self.properties.combatPulse.getVictim()
        if (t % 25 == 0 && target is Player) {
            // the lit explosive: thrown at the player's feet, three ticks to step away
            val at = target.location
            sendChat(self, "Take this!")
            runTask(self, 3) { if (target.location.withinDistance(at, 1)) impact(target, 15 + core.tools.RandomFunction.random(10)) }
        }
        return true
    }
}

/**
 * The Balance Elemental's three forms (melee, ranged, magic: 8281-8283) change every so often, and at two thirds and
 * one third of its life it speaks (the transcript's lines) and weakens the player's stats.
 */
class BalanceElementalBehavior : NPCBehavior(*W.BALANCE_ELEMENTAL) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        attacker !is Player || WgsFights.ownedBy(self, attacker)

    override fun tick(self: NPC): Boolean {
        val t = getAttribute(self, "wgs:t", 0) + 1
        setAttribute(self, "wgs:t", t)
        if (t % 20 == 0) {
            val next = W.BALANCE_ELEMENTAL[(W.BALANCE_ELEMENTAL.indexOf(self.id) + 1) % 3]
            self.transform(next)
        }
        val left = self.skills.lifepoints.toDouble() / self.skills.maximumLifepoints
        val victim = self.properties.combatPulse.getVictim() as? Player
        if (victim != null) {
            if (left <= 2.0 / 3 && getAttribute(self, "wgs:two", false) == false) {
                setAttribute(self, "wgs:two", true)
                drain(victim)
                WgsTalk.play(victim, "RS:The mysterious stone/Battling the Balance Elemental/Upon reaching 2/3 health", self.id)
            } else if (left <= 1.0 / 3 && getAttribute(self, "wgs:one", false) == false) {
                setAttribute(self, "wgs:one", true)
                drain(victim)
                WgsTalk.play(victim, "RS:The mysterious stone/Battling the Balance Elemental/Upon reaching 1/3 health", self.id)
            }
        }
        return true
    }

    private fun drain(p: Player) {
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)) {
            val now = p.skills.getLevel(skill)
            p.skills.setLevel(skill, (now - now / 10).coerceAtLeast(1))
        }
        p.graphics(Graphics(110))
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {}
}

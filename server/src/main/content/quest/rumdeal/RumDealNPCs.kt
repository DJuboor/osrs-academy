package content.quest.rumdeal

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.timer.impl.Disease
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Rum Deal's fighters: the zombie swabs who leave an intimidated player alone, the evil spirit smitten out of the
 * brewing controls (one per player, sucked back in if the fight drags on), and the fever spiders, whose bite without
 * slayer gloves hurts and diseases and whose body is the last ingredient.
 */
object RumDealNPCs {
    const val ATTR_SPIRIT = "rumdeal:spirit"
    const val ATTR_OWNER = "rumdeal:owner"
    /** How long a spirit stays out before the controls draw it back (none of the sources gives a figure). */
    const val SPIRIT_TICKS = 300

    fun isIntimidated(player: Player, swabId: Int) =
        getVarbit(player, RumDeal.VARBIT_SWAB_FIRST + ZombieSwabIntimidateDialogue.index(swabId)) == 1

    /** The swab is cowed for good; one that wandered off during the insult is scared off just the same. */
    fun intimidated(player: Player, swab: NPC) {
        setVarbit(player, RumDeal.VARBIT_SWAB_FIRST + ZombieSwabIntimidateDialogue.index(swab.id), 1, true)
        if (!swab.location.withinDistance(player.location, 15)) sendMessage(player, "He seems to have vanished... you must have scared him off.")
        if (swab.properties.combatPulse.getVictim() == player) swab.properties.combatPulse.stop()
    }

    fun spiritOf(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_SPIRIT, null)?.takeIf { it.isActive }

    /** "The Evil Spirit is forced from the controls!": a level 150 spirit for this player alone. */
    fun summonSpirit(player: Player, controls: Location) {
        val spirit = NPC(NPCs.EVIL_SPIRIT_2849, controls.transform(0, -1, 0))
        spirit.isRespawn = false
        spirit.isWalks = true
        setAttribute(spirit, ATTR_OWNER, player)
        spirit.init()
        setAttribute(player, ATTR_SPIRIT, spirit)
        spirit.attack(player)
        runWorldTask(SPIRIT_TICKS) {
            if (spirit.isActive && spirit.skills.lifepoints > 0) {
                spirit.clear()
                if (getAttribute<NPC?>(player, ATTR_SPIRIT, null) == spirit) removeAttribute(player, ATTR_SPIRIT)
            }
        }
    }
}

class ZombieSwabBehavior : NPCBehavior(*RumDealListeners.SWABS) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        !(target is Player && RumDealNPCs.isIntimidated(target, self.id))
}

class EvilSpiritBehavior : NPCBehavior(NPCs.EVIL_SPIRIT_2849) {
    private fun owner(self: NPC): Player? = getAttribute<Player?>(self, RumDealNPCs.ATTR_OWNER, null)

    override fun canSelectTarget(self: NPC, target: Entity) = target == owner(self)

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        return attacker == owner
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: return
        removeAttribute(player, RumDealNPCs.ATTR_SPIRIT)
        if (RumDeal.stage(player) != RumDeal.FIGHT_SPIRIT) return
        sendMessage(player, "You have banished the Evil Spirit!")
        setVarbit(player, RumDeal.VARBIT_CONTROLS, 0, true)
        RumDeal.setStage(player, RumDeal.SPIRIT_BANISHED)
    }
}

class FeverSpiderBehavior : NPCBehavior(NPCs.FEVER_SPIDER_2850) {
    /** Without slayer gloves a bite takes an eighth of your Hitpoints and gives you the fever (disease 8). */
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim !is Player || RumDeal.wearingSlayerGloves(victim)) return
        val max = (getStatLevel(victim, Skills.HITPOINTS) / 8).coerceAtLeast(1)
        state.estimatedHit = maxOf(state.estimatedHit, RandomFunction.random(1, max + 1))
        val disease = getOrStartTimer<Disease>(victim, 8)
        disease.hitsLeft = 8
    }

    /** The body drops only while the captain wants one, and only to a player without one. */
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (RumDeal.stage(player) != RumDeal.FETCH_SPIDER || hasAnItem(player, Items.FEVER_SPIDER_BODY_6718).exists()) return
        produceGroundItem(player, Items.FEVER_SPIDER_BODY_6718, 1, self.location)
    }
}

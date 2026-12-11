package content.quest.missingmymummy

import content.quest.missingmymummy.MissingMyMummy.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/** The mastaba's fighters: the golem guard, the skeleton looters, Tumeken's shadows and the bandit looters outside. */
object MummyCombat {
    const val ATTR_OWNER = "mummy:owner"
    const val ATTR_SKELETON = "mummy:skeleton"
    const val ATTR_RUMMAGED = "/save:mummy:rummaged"

    fun owner(npc: NPC): Player? = getAttribute<Player?>(npc, ATTR_OWNER, null)

    /** What each skeleton's looter leaves, in [MummyIds.SKELETONS] order: the four finds Leela needs, and plunder. */
    val SKELETON_FINDS: Map<Int, Int> = mapOf(0 to MummyIds.PYRAMID_JOURNAL, 1 to MummyIds.CANOPIC_JARS[0], 3 to MummyIds.SCROLL_OF_THE_DEAD, 5 to MummyIds.MUMMY_HAND)
    private val PLUNDER = listOf(Item(Items.DESERT_SHIRT_1833), Item(Items.WATERSKIN0_1831), Item(Items.KNIFE_946), Item(Items.HAMMER_2347),
        Item(Items.SAW_8794), Item(Items.FIRE_RUNE_554, 10), Item(Items.COINS_995, 25))

    /** Rummaging wakes the looter; a find already in hand (or put back in the tomb) is not left again. */
    fun rummage(player: Player, skeleton: Int): NPC? {
        val i = MummyIds.SKELETONS.indexOf(skeleton)
        if (i < 0) return null
        val done = getAttribute(player, ATTR_RUMMAGED, 0) and (1 shl i) != 0
        val find = SKELETON_FINDS[i]
        if (done && (find == null || stillHas(player, find))) { sendMessage(player, "You find nothing of interest."); return null }
        lock(player, 2)
        animate(player, 832)
        sendMessage(player, "The skeleton rises up to defend its loot!")
        val npc = NPC.create(MummyIds.SKELETON_LOOTERS[i], MummyIds.SKELETON_AT[i])
        npc.isRespawn = false
        npc.isWalks = true
        npc.init()
        setAttribute(npc, ATTR_OWNER, player)
        setAttribute(npc, ATTR_SKELETON, i)
        npc.attack(player)
        runWorldTask(200) { if (npc.isActive && !npc.inCombat()) npc.clear() }
        return npc
    }

    private fun stillHas(player: Player, find: Int): Boolean = when (find) {
        MummyIds.MUMMY_HAND -> Q.has(player, Q.HAND) || hasAnItem(player, find).exists() || hasAnItem(player, MummyIds.SENLITENS_MUMMY).exists()
        MummyIds.CANOPIC_JARS[0] -> Q.has(player, Q.JAR) || hasAnItem(player, find).exists()
        else -> hasAnItem(player, find).exists()
    }

    fun looterFell(player: Player, npc: NPC) {
        val i = getAttribute(npc, ATTR_SKELETON, -1)
        if (i < 0) return
        setAttribute(player, ATTR_RUMMAGED, getAttribute(player, ATTR_RUMMAGED, 0) or (1 shl i))
        GroundItemManager.create(Item(Items.BONES_526), npc.location, player)
        val find = SKELETON_FINDS[i]
        GroundItemManager.create(if (find != null) Item(find) else PLUNDER[i % PLUNDER.size], npc.location, player)
    }
}

/** Robbers with blunt weapons broke the last one: the guard takes damage from crushing blows only. */
class GolemGuardBehavior : NPCBehavior(MummyIds.GOLEM_GUARD) {
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val player = attacker as? Player ?: return
        val crush = state.style == CombatStyle.MELEE && player.properties.attackStyle?.bonusType == WeaponInterface.BONUS_CRUSH
        if (!crush) { state.estimatedHit = 0; state.secondaryHit = -1 }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        setAttribute(player, MissingMyMummy.ATTR_GOLEM, true)
    }
}

class SkeletonLooterBehavior : NPCBehavior(*MummyIds.SKELETON_LOOTERS) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        MummyCombat.owner(self).let { it == null || it == attacker }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = MummyCombat.owner(self) ?: killer as? Player ?: return
        MummyCombat.looterFell(player, self)
    }
}

class TumekensShadowBehavior : NPCBehavior(*MummyIds.SHADOWS) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        MummyCombat.owner(self).let { it == null || it == attacker }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = MummyCombat.owner(self) ?: killer as? Player ?: return
        MummyTomb.shadowFell(player, self)
    }
}

/** The bandit looters outside carry the tools Leela's errand needs now and then. */
class BanditLooterBehavior : NPCBehavior(*MummyIds.BANDIT_LOOTERS) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        GroundItemManager.create(Item(Items.BONES_526), self.location, player)
        val roll = RandomFunction.random(8)
        val drop = when (roll) { 0 -> Item(Items.KNIFE_946); 1 -> Item(Items.HAMMER_2347); 2 -> Item(Items.SAW_8794); 3, 4 -> Item(Items.FIRE_RUNE_554, 10); else -> null }
        if (drop != null) GroundItemManager.create(drop, self.location, player)
    }
}

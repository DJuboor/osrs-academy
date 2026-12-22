package content.skill.slayer

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import kotlin.math.max

/**
 * Zanaris's fungi (2009): picking one at 57 Slayer wakes the zygomite inside, which then fights. A zygomite can't be
 * beaten down past its last hit point; at 8 or fewer the fungicide spray finishes it, one charge a spray (ten to a
 * spray; fungicide refills it), or the 'Shroom sprayer unlock sprays it as a blow would kill it. It settles back
 * into a fungus when it dies or is left alone.
 */
class Zygomites : NPCBehavior(*FUNGI, *ZYGOMITES), InteractionListener {

    override fun defineListeners() {
        on(FUNGI, IntType.NPC, "pick") { player, node ->
            wake(player, node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, SPRAYS, *ZYGOMITES, handler = ::spray)
        onUseWith(IntType.ITEM, Items.FUNGICIDE_7432, *SPRAYS.filter { it != FULL }.toIntArray()) { player, used, with ->
            if (!removeItem(player, used.id)) return@onUseWith false
            if (!removeItem(player, with.id)) { addItem(player, used.id); return@onUseWith false }
            addItem(player, FULL)
            sendMessage(player, "You refill the fungicide spray.")
            return@onUseWith true
        }
    }

    private fun wake(player: Player, fungi: NPC) {
        if (fungi.id !in FUNGI) return
        if (getStatLevel(player, Skills.SLAYER) < 57) {
            sendMessage(player, "Zygomites are creatures that need a Slayer level of 57 to fight.")
            return
        }
        lock(player, 2)
        face(player, fungi)
        player.animate(Animation(PICK_ANIM))
        fungi.transform(ZYGOMITES[FUNGI.indexOf(fungi.id)])
        fungi.animate(Animation(LEAP_ANIM))
        setAttribute(fungi, ATTR_WOKE, getWorldTicks())
        fungi.attack(player)
    }

    private fun spray(player: Player, used: Node, with: Node): Boolean {
        val zygomite = with as? NPC ?: return false
        if (used.id == EMPTY) {
            sendMessage(player, "Your fungicide spray is empty.")
            return true
        }
        if (zygomite.skills.lifepoints > 8) {
            sendMessage(player, "The zygomite isn't weak enough to be affected by the fungicide.")
            return true
        }
        if (inInventory(player, used.id)) { // from the Slayer belt there is no can to empty
            removeItem(player, used.id)
            addItem(player, afterUse(used.id))
        }
        player.animate(Animation(SPRAY_ANIM))
        sendMessage(player, "The zygomite is covered in fungicide. It bubbles away to nothing!")
        zygomite.impactHandler.manualHit(player, zygomite.skills.lifepoints, ImpactHandler.HitsplatType.NORMAL)
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val lifepoints = self.skills.lifepoints
        if (state.estimatedHit + max(state.secondaryHit, 0) > lifepoints - 1 && autoSpray(attacker as? Player)) return
        if (state.estimatedHit + max(state.secondaryHit, 0) > lifepoints - 1) {
            state.estimatedHit = lifepoints - 1
            state.secondaryHit = -1
        }
    }

    /** 'Shroom sprayer: a carried spray with a charge (one used) or the Slayer belt's finishes the zygomite. */
    private fun autoSpray(player: Player?): Boolean {
        if (player == null) return false
        val spray = SPRAYS.firstOrNull { it != EMPTY && inInventory(player, it) } ?: FULL
        if (!Capability.finish(player, Capability.SHROOM_SPRAYER, spray, false, "The zygomite is covered in fungicide. It bubbles away to nothing!")) return false
        if (inInventory(player, spray) && removeItem(player, spray)) addItem(player, afterUse(spray))
        return true
    }

    override fun tick(self: NPC): Boolean {
        if (self.id in ZYGOMITES && !self.inCombat() && getWorldTicks() - getAttribute(self, ATTR_WOKE, 0) > 50) {
            self.reTransform()
            self.fullRestore()
        }
        return true
    }

    // A fungus again only at respawn: the kill event follows onDeathFinished and a Slayer task counts by the dead npc's id.
    override fun onRespawn(self: NPC) {
        self.reTransform()
    }

    companion object {
        val FUNGI = intArrayOf(NPCs.FUNGI_3344, NPCs.FUNGI_3345)
        val ZYGOMITES = intArrayOf(NPCs.ZYGOMITE_3346, NPCs.ZYGOMITE_3347)
        const val FULL = Items.FUNGICIDE_SPRAY_10_7421
        const val EMPTY = Items.FUNGICIDE_SPRAY_0_7431
        /** Spray 10 down to spray 0: each use steps to the next id. */
        val SPRAYS = (FULL..EMPTY).toList().toIntArray()
        private const val ATTR_WOKE = "academy:zygomite-woke"
        private const val SPRAY_ANIM = 3331
        private const val PICK_ANIM = 3335
        private const val LEAP_ANIM = 3330

        /** The spray left after one use of [id]: one charge fewer, never below empty. */
        fun afterUse(id: Int): Int = if (id >= EMPTY) EMPTY else id + 1
    }
}

package content.skill.summoning

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The phoenix familiar (72 Summoning, 30 minutes; the pouch is In Pyre Need's reward). 2009: a magic fighter with few
 * hitpoints whose scroll, Rise from the Ashes, is used on ashes lying on the ground: she rises from them with her
 * health back and burns what stands within a tile of them, harder the more hurt she was (30 at full health, up to
 * 50). Her right-click Ash-blast throws ashes at whatever she is fighting, and they lie where it stands a moment later.
 * The special move's point cost and the blast's cooldown are not in any local source: 6 points and 10 ticks here.
 */
@Initializable
class PhoenixNPC @JvmOverloads constructor(owner: Player? = null, id: Int = NPCs.PHOENIX_8575) :
    Familiar(owner, id, 3000, Items.PHOENIX_POUCH_14623, 6, WeaponInterface.STYLE_CAST) {

    companion object {
        const val RISE_MIN = 30
        const val RISE_MAX = 50
        const val ANIM_RISE = 11087
        const val GFX_FLAMES = 1978
        const val BLAST_DELAY = 10

        /** How hard the rising burns: the more hurt she was, the harder. */
        fun riseHit(lifepoints: Int, maximum: Int) = RISE_MIN + ((RISE_MAX - RISE_MIN) * (1.0 - lifepoints.toDouble() / maxOf(1, maximum))).toInt()
    }

    override fun construct(owner: Player, id: Int): Familiar = PhoenixNPC(owner, id)

    override fun getIds() = intArrayOf(NPCs.PHOENIX_8575, NPCs.PHOENIX_8576)

    override fun specialMove(special: FamiliarSpecial): Boolean {
        val owner = owner ?: return false
        // the ashes the scroll was used on, or the nearest she can reach
        val ashes = (special.node as? GroundItem)?.takeIf { it.id == Items.ASHES_592 && it.isActive }
            ?: GroundItemManager.getItems().filter {
                it.id == Items.ASHES_592 && it.isActive && it.location.z == location.z && it.location.withinDistance(location, 8) && (!it.isPrivate || it.droppedBy(owner))
            }.minByOrNull { it.location.getDistance(location) }
        if (ashes == null) {
            sendMessage(owner, "Your phoenix needs some ashes on the ground nearby to rise from.")
            return false
        }
        val place = ashes.location
        val hit = riseHit(skills.lifepoints, skills.maximumLifepoints)
        GroundItemManager.destroy(ashes)
        properties.teleportLocation = place
        skills.heal(skills.maximumLifepoints)
        visualize(this, ANIM_RISE, GFX_FLAMES)
        val near = RegionManager.getLocalNPCs(place, 2).filter { it !== this && it !is Familiar && it.skills.lifepoints > 0 && canAttack(it, false) }
        // outside multi-combat only what she is already fighting is burned
        val victim = properties.combatPulse.getVictim() ?: owner.properties.combatPulse.getVictim()
        for (target in if (properties.isMultiZone) near else near.filter { it === victim }) sendFamiliarHit(target, hit)
        return true
    }
}

class PhoenixFamiliarListeners : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(NPCs.PHOENIX_8575, NPCs.PHOENIX_8576), IntType.NPC, "ash-blast") { player, node ->
            val phoenix = player.familiarManager.familiar
            if (phoenix == null || phoenix !== node) { sendMessage(player, "This isn't your familiar."); return@on true }
            val target = phoenix.properties.combatPulse.getVictim() ?: player.properties.combatPulse.getVictim()
            if (target == null || !phoenix.canAttack(target, false)) { sendMessage(player, "Your phoenix has nothing to blast."); return@on true }
            if (getAttribute(phoenix, "ash-blast", 0) > getWorldTicks()) { sendMessage(player, "Your phoenix is still gathering ash."); return@on true }
            setAttribute(phoenix, "ash-blast", getWorldTicks() + PhoenixNPC.BLAST_DELAY)
            phoenix.faceTemporary(target, 2)
            animate(phoenix as NPC, 11084)
            Projectile.create(phoenix, target, 1982, 40, 30, 50, 100, 14, 255).send()
            val place = target.location
            runTask(player, 3) {
                target.graphics(Graphics(1984))
                GroundItemManager.create(Item(Items.ASHES_592), place, player)
            }
            return@on true
        }
    }
}

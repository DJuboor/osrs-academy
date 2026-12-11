package content.boss.nex

import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.equipment.BoltEffect
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.system.config.ItemConfigParser
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import content.boss.nex.NexIds.ANCIENT_GODSWORD
import content.boss.nex.NexIds.ANCIENT_HILT
import content.boss.nex.NexIds.FROZEN_KEY
import content.boss.nex.NexIds.LETTER
import content.boss.nex.NexIds.PIECES
import content.boss.nex.NexIds.ZARYTE_CROSSBOW

/**
 * Nex's items on the server: OSRS's stats, requirements and tradeability (torva, virtus, the zaryte crossbow and
 * vambraces, the ancient hilt and godsword are earned gear, rule E2: the bots never sell them), the key pieces'
 * Assemble, the important letter, the ancient godsword's hilt and its Blood Sacrifice, the zaryte crossbow's Evoke.
 */
object NexItems {
    const val GODSWORD_BLADE = 11690

    /** Each worn piece and the item whose handlers it takes beside its own data (item_configs.json's). */
    private val TEMPLATES = mapOf(NexIds.TORVA_HELM to 1163, NexIds.TORVA_BODY to 11724, NexIds.TORVA_LEGS to 11726, NexIds.VIRTUS_MASK to 4708,
        NexIds.VIRTUS_TOP to 4712, NexIds.VIRTUS_BOTTOM to 4714, NexIds.ZARYTE_VAMBRACES to 2491, ZARYTE_CROSSBOW to 9185, ANCIENT_GODSWORD to 11694,
        ANCIENT_HILT to 11702)

    /**
     * The server's half of the items (server/tools/cache Edits.kt is the client's): their stats, requirements and
     * tradeability are item_configs.json's; each piece takes its template's other handlers. The zaryte crossbow fires
     * what a rune crossbow fires, as fast: its entry in ranged_weapon_configs.json.
     */
    fun configure() {
        for ((id, template) in TEMPLATES) for ((k, v) in ItemDefinition.forId(template).handlers) if (k !in ItemConfigParser.DATA) ItemDefinition.forId(id).handlers[k] = v
    }

    private val LETTER_TEXT = arrayOf(
        ScrollLine("I recently acquired some information that I found to be", 2),
        ScrollLine("quite exciting. I have been a great admirer of your work", 3),
        ScrollLine("for some time now, so I wanted to share it with you.", 4),
        ScrollLine("Deep beneath Trollheim, there is an ancient dungeon where", 6),
        ScrollLine("four armies are locked in endless battle. Within this", 7),
        ScrollLine("dungeon, there is a frozen door, behind which lies a", 8),
        ScrollLine("treasure unlike any other. However, the door was sealed long", 9),
        ScrollLine("ago by the leaders of the four armies. I believe the", 10),
        ScrollLine("treasure will be of great appeal to you. If so, seek out", 11),
        ScrollLine("the leaders of the four armies. Each of them should have a", 12),
        ScrollLine("piece of the key. Assemble the key, and you will have", 13),
        ScrollLine("everything you need.   All the best, Your admirer", 14),
    )

    fun readLetter(player: Player) {
        ScrollInterface.scrollSetup(player, 220, arrayOf(ScrollLine("Dear ${player.username},", 1)) + LETTER_TEXT)
        if (getAttribute(player, NexIds.ATTR_LETTER, 0) < 2) {
            setAttribute(player, NexIds.ATTR_LETTER, 2)
            sendMessage(player, "You have started The Frozen Door: kill the four generals of the God Wars Dungeon for the key's pieces.")
        }
    }

    /** Assemble: all four pieces carried snap into the key (The Frozen Door's transcript). */
    fun assemble(player: Player) {
        if (PIECES.any { !inInventory(player, it) }) {
            sendDialogue(player, "You don't have enough pieces to assemble the key. It looks like you'll need four separate pieces in total.")
            return
        }
        PIECES.forEach { removeItem(player, it) }
        addItem(player, FROZEN_KEY)
        sendItemDialogue(player, FROZEN_KEY, "You line up all four pieces of the key and they magically snap together.")
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            configure()
            on(PIECES, IntType.ITEM, "assemble") { player, _ -> assemble(player); return@on true }
            on(LETTER, IntType.ITEM, "read") { player, _ -> readLetter(player); return@on true }
            on(LETTER, IntType.ITEM, "destroy") { player, node ->
                if (removeItem(player, node.asItem())) {
                    if (getAttribute(player, NexIds.ATTR_LETTER, 0) < 2) {
                        // unread: the messenger comes back with another (FrozenDoor.messenger)
                        setAttribute(player, NexIds.ATTR_LETTER, 0)
                        setAttribute(player, NexIds.ATTR_DESTROYED, getAttribute(player, NexIds.ATTR_DESTROYED, 0) + 1)
                    }
                    sendMessage(player, "You destroy the letter.")
                }
                return@on true
            }
            on(intArrayOf(FROZEN_KEY, *PIECES), IntType.ITEM, "destroy") { player, node ->
                if (removeItem(player, node.asItem())) sendMessage(player, "The ${node.name.lowercase()} shatters.")
                return@on true
            }
            onUseWith(IntType.ITEM, ANCIENT_HILT, GODSWORD_BLADE) { player, used, with ->
                if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                    addItem(player, ANCIENT_GODSWORD)
                    sendMessage(player, "You attach the hilt to the blade and make an Ancient godsword.")
                }
                return@onUseWith true
            }
            on(ANCIENT_GODSWORD, IntType.ITEM, "dismantle") { player, node ->
                if (freeSlots(player) < 1) { sendMessage(player, "You need a free inventory space to dismantle the godsword."); return@on true }
                if (removeItem(player, node.asItem())) {
                    addItem(player, ANCIENT_HILT)
                    addItem(player, GODSWORD_BLADE)
                    sendMessage(player, "You detach the hilt from the blade.")
                }
                return@on true
            }
        }
    }
}

/**
 * The ancient godsword's special, Blood Sacrifice (OSRS): half the bar, twice the accuracy and a tenth more damage; a
 * hit marks the target, and 8 ticks later, if the wielder is within 5 tiles, the mark bursts for 25 and heals the
 * wielder as much.
 */
@Initializable
class AncientGodswordSpecial : MeleeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.MELEE.swingHandler.register(ANCIENT_GODSWORD, this)
        return this
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any = Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        if (!player.settings.drainSpecial(50)) return -1
        state.style = CombatStyle.MELEE
        state.weapon = Weapon(player.equipment[EquipmentContainer.SLOT_WEAPON])
        var hit = 0
        if (isAccurateImpact(entity, victim, CombatStyle.MELEE, 2.0, 1.0)) {
            hit = RandomFunction.random(calculateHit(entity, victim, 1.1) + 1)
            if (hit > 0) mark(player, victim)
        }
        state.estimatedHit = hit
        return 1
    }

    private fun mark(player: Player, victim: Entity) {
        victim.graphics(Graphics(NexIds.BLOOD_HIT))
        GameWorld.Pulser.submit(object : Pulse(8) {
            override fun pulse(): Boolean {
                if (!victim.isActive || !player.isActive) return true
                if (victim.location.withinDistance(player.location, 5)) {
                    victim.impactHandler.manualHit(player, 25, HitsplatType.NORMAL)
                    player.skills.heal(25)
                    victim.graphics(Graphics(NexIds.BLOOD_HIT))
                }
                return true
            }
        })
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(Animation(7074, Priority.HIGH), Graphics(1222))
    }
}

/**
 * The zaryte crossbow's special, Evoke (OSRS): three quarters of the bar, a bolt with twice the accuracy whose enchanted
 * effect, if it hits, is certain (where the effect can work at all: BoltEffect.allows). Its bolt effects are a tenth
 * stronger on every shot (BoltEffect.power).
 */
@Initializable
class ZaryteCrossbowSpecial : RangeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.RANGE.swingHandler.register(ZARYTE_CROSSBOW, this)
        return this
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any = Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        configureRangeData(player, state)
        if (state.weapon == null || !hasAmmo(player, state)) {
            player.properties.combatPulse.stop()
            player.settings.toggleSpecialBar()
            return -1
        }
        if (!player.settings.drainSpecial(75)) return -1
        state.style = CombatStyle.RANGE
        val effect = state.ammunition?.effect
        if (isAccurateImpact(player, victim, CombatStyle.RANGE, 2.0, 1.0)) {
            val pierce = effect == BoltEffect.DIAMOND && effect.allows(state) // diamond's armour piercing, before the hit
            if (pierce) effect!!.impact(state)
            state.maximumHit = (calculateHit(player, victim, 1.0) * if (pierce) 1.15 * BoltEffect.power(state) else 1.0).toInt()
            state.estimatedHit = RandomFunction.random(state.maximumHit + 1)
        } else {
            state.maximumHit = -1 // missed: no effect
            state.estimatedHit = 0
        }
        useAmmo(player, state, victim.location)
        return 1 + Math.ceil(player.location.getDistance(victim.location) * 0.3).toInt()
    }

    /** The bolt's effect on a hit that landed, certain where it can work; then the hit. */
    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
        val effect = state!!.ammunition?.effect
        if (effect != null && effect != BoltEffect.DIAMOND && state.maximumHit >= 0 && effect.allows(state)) effect.impact(state)
        victim!!.impactHandler.handleImpact(entity, state.estimatedHit, CombatStyle.RANGE, state)
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.animate(Animation(4230, Priority.HIGH))
        if (victim != null) Projectile.create(entity, victim, 27, 38, 36, 41, 46, 5, 11).send()
    }
}

package content.area.polypore

import content.area.polypore.Polypore.FUNGAL_FLAKE
import content.area.polypore.Polypore.GANODERMIC_FLAKE
import content.area.polypore.Polypore.GRIFOLIC_FLAKE
import content.area.polypore.Polypore.NEEM_DRUPE
import content.area.polypore.Polypore.SPORE
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The dungeon's seven creatures, each with its neem-oiled twin (the next npc id), as January 2012's wiki has them: none
 * aggressive, all immune to poison, strong against melee and ranged and weak to magic (npc_configs.json). Max hits are
 * the wiki's / 10. The rodent, mage, runts and beasts cast; the grifolaroos and grifolapines cast and shoot; the axe
 * swings. The slayer levels (82 grifolaroos, 88 grifolapines, 95 runts and beasts) are their tasks' (Tasks.java).
 *
 * Infestation: a creature in combat with someone beside it hits them quickly for a little, now and then draining a
 * prayer point (the wiki: 2-3 of 2011's life points from fungal ones, 11-21 from ganodermic: ours 1, and 1-2).
 *
 * Neem oil ([oil]): for 20 seconds the creature becomes its weakened twin (a lower defence and a slower swing in its
 * config), stands still and does not infest; its magic gone, a runt or beast swings, a grifolaroo or grifolapine shoots
 * and a rodent or mage casts at the slower rate; now and then it sheds one or two things. Grifolic and ganodermic flakes come off only for someone with the Slayer level to hurt it.
 */
class PolyporeCreatures : NPCBehavior(*ALL) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val kind = kind(self.id) ?: return original
        self.properties.combatPulse.getVictim() ?: return original
        // the oil takes away their magic: an oiled runt or beast swings (699 keeps their melee seqs), a grifolaroo or
        // grifolapine shoots, a rodent or mage still casts at its twin's slower rate; else none melee but the axe
        if (oiled(self)) return kind.melee ?: kind.attacks.getOrNull(1) ?: kind.attacks.first()
        return kind.attacks.randomOrNull() ?: kind.melee ?: original
    }

    override fun tick(self: NPC): Boolean {
        val kind = kind(self.id) ?: return true
        if (oiled(self)) { self.walkingQueue.reset(); return true }
        val victim = self.properties.combatPulse.getVictim() as? Player ?: return true
        if (getWorldTicks() % INFEST_TICKS != 0 || !victim.isActive) return true
        if (!victim.location.withinMaxnormDistance(self.location, self.size()) || victim.location.z != self.location.z) return true
        if (!self.properties.combatPulse.isAttacking && !self.inCombat()) return true
        victim.graphics(Graphics(INFEST_GFX))
        victim.impactHandler.manualHit(self, RandomFunction.random(kind.infestMin, kind.infestMax + 1), ImpactHandler.HitsplatType.NORMAL)
        if (RandomFunction.random(3) == 0) victim.skills.decrementPrayerPoints(1.0)
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (oiled(self)) self.reTransform()
    }

    /** One of the dungeon's creatures: its swing (if any), its spells and shots, its infestation and its flake. */
    class Kind(val id: Int, val melee: CombatSwingHandler?, val attacks: List<CombatSwingHandler>, val infestMin: Int, val infestMax: Int,
               val flake: Int, val slayer: Int)

    companion object {
        const val INFEST_TICKS = 2
        const val INFEST_GFX = 2904
        const val OIL_TICKS = 33
        const val OIL_RANGE = 6
        /** 699 seq 15520, ported (Polypore699.kt): the player shaking out the jug (15462, used before, is a creature's). */
        const val SPRINKLE = 12773

        private fun melee(anim: Int, max: Int) =
            MultiSwingHandler(false, SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(anim, Animator.Priority.HIGH)).setMaximumHit(max))
        private fun shot(gfx: Int) = Projectile.create(null as Entity?, null, gfx, 41, 31, 41, 46, 16, 11)
        private fun spell(anim: Int, projectile: Int?, impact: Int, max: Int) = MultiSwingHandler(false,
            SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(anim, Animator.Priority.HIGH), null, Graphics(impact, 80), projectile?.let(::shot)).setMaximumHit(max))
        private fun ranged(anim: Int, projectile: Int, max: Int) = MultiSwingHandler(false,
            SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(anim, Animator.Priority.HIGH), null, null, shot(projectile)).setMaximumHit(max))

        /** The 699 seqs and spotanims each uses (Polypore699.kt), its max hit (the wiki's / 10) and its slayer level. */
        val KINDS: List<Kind> = listOf(
            Kind(Polypore.FUNGAL_RODENT, null, listOf(spell(12769, null, 2920, 3)), 1, 1, FUNGAL_FLAKE, 1),
            Kind(Polypore.INFESTED_AXE, melee(12755, 5), emptyList(), 1, 1, FUNGAL_FLAKE, 1),
            Kind(Polypore.FUNGAL_MAGE, null, listOf(spell(12762, null, 2919, 11)), 1, 1, FUNGAL_FLAKE, 1),
            Kind(Polypore.GRIFOLAROO, null, listOf(spell(12748, 2917, 2918, 21), ranged(12750, 2914, 21)), 1, 1, GRIFOLIC_FLAKE, 82),
            Kind(Polypore.GRIFOLAPINE, null, listOf(spell(12739, 2916, 2918, 23), ranged(12740, 2913, 23)), 1, 1, GRIFOLIC_FLAKE, 88),
            Kind(Polypore.GANODERMIC_RUNT, melee(12730, 14), listOf(spell(12732, 2906, 2907, 14)), 1, 2, GANODERMIC_FLAKE, 95),
            Kind(Polypore.GANODERMIC_BEAST, melee(12719, 26), listOf(spell(12723, 2911, 2912, 26)), 1, 2, GANODERMIC_FLAKE, 95),
        )
        val ALL: IntArray = KINDS.flatMap { listOf(it.id, it.id + 1) }.toIntArray()

        fun kind(id: Int): Kind? = KINDS.firstOrNull { id == it.id || id == it.id + 1 }
        fun oiled(npc: NPC) = kind(npc.id)?.let { npc.id == it.id + 1 } ?: false

        /** Neem oil on [npc] from [player]: its weakened twin for [OIL_TICKS], and what it sheds. */
        fun oil(player: Player, npc: NPC) {
            val kind = kind(npc.id) ?: return
            npc.transformWithHpCarryover(kind.id + 1)
            npc.walkingQueue.reset()
            npc.graphics(Graphics(INFEST_GFX))
            if (RandomFunction.random(2) == 0) repeat(RandomFunction.random(1, 3)) { shed(player, npc, kind) }
            submitWorldPulse(object : Pulse(OIL_TICKS) {
                override fun pulse(): Boolean {
                    if (npc.isActive && npc.id == kind.id + 1) npc.transformWithHpCarryover(kind.id)
                    return true
                }
            })
        }

        /** Herbs, seeds and secondaries as the wiki's neem oil page lists them, the creature's flake and spores. */
        private val SHED = intArrayOf(NEEM_DRUPE, 221, 1939, 227, 199, 201, 207, 209, 215, 213, 211, 2485, 217, 5300)

        private fun shed(player: Player, npc: NPC, kind: Kind) {
            val canHurt = getStatLevel(player, Skills.SLAYER) >= kind.slayer
            val item = when (RandomFunction.random(4)) {
                0 -> if (kind.flake == FUNGAL_FLAKE || canHurt) Item(kind.flake, RandomFunction.random(1, 11)) else Item(SPORE, RandomFunction.random(1, 11))
                1 -> Item(SPORE, RandomFunction.random(1, 11))
                else -> Item(SHED[RandomFunction.random(SHED.size)])
            }
            GroundItemManager.create(item, npc.location, player)
        }

        /** Sprinkle: the nearest creature within [OIL_RANGE] not already weakened, the one fought first. */
        fun sprinkle(player: Player, jug: Item) {
            val fought = player.properties.combatPulse.getVictim() as? NPC
            val target = fought?.takeIf { kind(it.id) != null && !oiled(it) && it.location.withinDistance(player.location, OIL_RANGE) }
                ?: findLocalNPCs(player, ALL, OIL_RANGE).filter { !oiled(it) && !it.isInvisible && it.location.z == player.location.z }
                    .minByOrNull { it.location.getDistance(player.location) }
            if (target == null) { sendMessage(player, "There is nothing nearby to sprinkle the oil on."); return }
            val doses = PolyporeItems.doses(jug)
            if (doses <= 1) replaceSlot(player, jug.slot, Item(Polypore.JUG)) else replaceSlot(player, jug.slot, Item(Polypore.NEEM_OIL, 1, doses - 1))
            face(player, target)
            animate(player, Animation(SPRINKLE))
            rewardXP(player, Skills.HERBLORE, PolyporeItems.SPRINKLE_XP)
            oil(player, target)
        }
    }
}

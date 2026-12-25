package content.minigame.dungeoneering

import content.item.DragonfireSwingHandler
import core.api.playGlobalAudio
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Sounds

/**
 * Daemonheim's dragons (frost, green, iron, red and black), as their 2011 pages have them: "Dragons will use all melee,
 * magic and dragonfire attacks while in melee range, but will only use ranged dragonfire and magic attack while the
 * player is out of melee range." Their animations and flames are 601's own (the cache tool's DRAGON_SEQS). The shield,
 * the cure potion and Protect from Magic guard from the fire as from any dragon's (calculateDragonfireMaxHit).
 */
object DungeonDragons {
    val NAMES = setOf("Frost dragon", "Green dragon", "Iron dragon", "Red dragon", "Black dragon")

    /** The fire's most, unguarded: "up to 600" life points (Dragonfire page, 2011-10). */
    const val FIRE_MAX = 60

    /** The seqs of one dragon skeleton, 601's ids. The bite is the npc config's. */
    private class Moves(breathSeq: Int, throwSeq: Int) {
        val bite = SwitchAttack(CombatStyle.MELEE.swingHandler, null).setUseHandler(true)
        val breath: SwitchAttack = DragonfireSwingHandler.get(true, FIRE_MAX, Bosses.anim(breathSeq), Bosses.gfx(2465), null, null)
        val fireball: SwitchAttack = DragonfireSwingHandler.get(false, FIRE_MAX, Bosses.anim(throwSeq), null, null, shot(Dg.spot(2464)))
        // "looks similar to a Water Blast" (the frost dragon's page); no page tells the others', which cast the same here
        val spell = SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(throwSeq), null, Graphics(137, 96), shot(136))

        /** From the mouth, as it throws its head forward (a metal dragon's shot on the surface). */
        private fun shot(spot: Int) = Projectile.create(null as Entity?, null, spot, 40, 36, 41, 46, 20, 255)
    }
    private val shared by lazy { Moves(13152, 13155) }
    private val iron by lazy { Moves(13164, 13160) }

    fun isDragon(name: String?) = name?.trim() in NAMES

    /** The swings of the dragon named [name]: a new one each swing, so that a shot still in the air lands as itself. */
    fun handler(name: String): MultiSwingHandler = Swings(if (name.trim() == "Iron dragon") iron else shared)

    private class Swings(private val moves: Moves) : MultiSwingHandler(true, moves.bite, moves.breath, moves.spell, moves.fireball) {
        /** What it does where its victim stands; as often one as another (ours: no page gives a rate). */
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val beside = CombatStyle.MELEE.swingHandler.canSwing(entity!!, victim!!) == InteractionType.STILL_INTERACT
            val moves = if (beside) listOf(moves.bite, moves.breath, moves.spell) else listOf(moves.fireball, moves.spell)
            next = moves[RandomFunction.random(moves.size)]
            return super.swing(entity, victim, state)
        }

        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            // a magic swing adds none of the monster's sounds (MonsterSounds.attack): the fire is a surface dragon's, the spell the blast's
            when (current) {
                moves.breath, moves.fireball -> playGlobalAudio(entity.location, Sounds.DRAGON_ATTACK_408)
                moves.spell -> playGlobalAudio(entity.location, Sounds.WATERBLAST_CAST_AND_FIRE_207)
            }
        }
    }
}

package content.area.livingrock

import content.data.consumables.effects.SkillEffect
import core.game.consumable.ConsumableEffect
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.tools.RandomFunction

/** Rocktail (2009): heals 23, up to 10 past a person's life points. */
class RocktailHeal : ConsumableEffect() {
    override fun activate(p: Player) {
        val skills = p.skills
        val room = skills.maximumLifepoints + OVERHEAL - skills.lifepoints
        if (room > 0) skills.healNoRestrictions(minOf(HEAL, room))
    }

    override fun getHealthEffectValue(player: Player): Int = HEAL

    companion object {
        const val HEAL = 23
        const val OVERHEAL = 10
    }
}

/** Cavefish (2009): 2 levels on one of Attack, Strength, Defence, Ranged or Magic, at random. */
class CavefishBoost : ConsumableEffect() {
    override fun activate(p: Player) = SkillEffect(SKILLS[RandomFunction.random(SKILLS.size)], 2.0, 0.0).activate(p)

    companion object {
        val SKILLS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
    }
}

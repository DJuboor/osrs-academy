package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.item.Item

/**
 * What a field of many fighters adds to a plain fight ([Pvp]): which of the foes are worth choosing between, and the
 * ammunition for one fight after another. It reads only what a player sees: who stands where, and health bars.
 */
object Tactics {
    /** air, water, earth, fire, chaos, death and blood */
    private val RUNES = setOf(556, 555, 557, 554, 562, 560, 565)

    /**
     * Those of [foes] the bot chooses between ([Pvp.choose]): the [called] target alone, when its side has one. The skilled
     * with a blade and nobody beside them leave a foe with another at its elbow, who would join in; those with ancient
     * spells go for a knot one barrage catches. The nearly dead are always worth it, and a novice looks at none of this.
     */
    fun picks(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList(), called: Player? = null): Collection<Player> {
        if (bot.profile.competence == Competence.NOVICE) return foes
        if (called != null && called in foes) return listOf(called)
        if (bot.profile.competence < Competence.SKILLED) return foes
        fun paired(o: Player) = foes.any { it !== o && Pvp.gap(it.location, o.location) <= 1 }
        fun dying(o: Player) = o.skills.lifepoints * 4 < o.skills.maximumLifepoints
        val style = Pvp.kit(bot)
        return when {
            style == Pvp.Style.MAGIC && bot.player.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId -> foes.filter { paired(it) || dying(it) }
            style == Pvp.Style.MELEE && allies.isEmpty() -> foes.filter { !paired(it) || dying(it) }
            else -> foes
        }.ifEmpty { foes }
    }

    /** Arrows and runes for the next fight, between fights: a regular who stays for many runs out of neither. */
    fun refill(bot: MinigameBot) {
        val p = bot.player
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 100) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
        for (rune in p.inventory.toArray().filterNotNull()) if (rune.id in RUNES && rune.amount < 1000) p.inventory.add(Item(rune.id, 1000))
        Gear.restock(bot)
    }
}

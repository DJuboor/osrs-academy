package content.minigame.templetrekking

import content.minigame.Minigames
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * The tomes of experience from a trek's token: the skill is the tome's own, the colour (blue, yellow, red) its level,
 * and reading one gives a random amount in that level's 2009 range and uses it up.
 */
object TrekTomes {
    /** Per skill: the level one, two and three tomes. */
    val TOMES = listOf(
        intArrayOf(7779, 7780, 7781), intArrayOf(7782, 7783, 7784), intArrayOf(7785, 7786, 7787), intArrayOf(7788, 7789, 7790),
        intArrayOf(7791, 7792, 7793), intArrayOf(7794, 7795, 7796), intArrayOf(7797, 7798, 7799),
    )
    private val SKILLS = intArrayOf(Skills.FISHING, Skills.AGILITY, Skills.THIEVING, Skills.SLAYER, Skills.MINING, Skills.FIREMAKING, Skills.WOODCUTTING)
    private val RANGES = arrayOf(550..1100, 990..2035, 990..4015)
    val ALL = TOMES.flatMap { it.toList() }.toIntArray()

    fun read(player: Player, item: Item) {
        val s = TOMES.indexOfFirst { item.id in it }
        if (s < 0) return
        val level = TOMES[s].indexOf(item.id)
        if (!removeItem(player, item.id)) return
        val range = RANGES[level]
        val xp = RandomFunction.random(range.first, range.last + 1)
        animate(player, 1350)
        Minigames.paying(player) { rewardXP(player, SKILLS[s], xp.toDouble()) }
        sendMessage(player, "You read the tome and gain some ${Skills.SKILL_NAME[SKILLS[s]]} experience.")
    }
}

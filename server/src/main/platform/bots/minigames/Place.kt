package platform.bots.minigames

import core.game.node.entity.player.Player

/** The place a bot holds among those built around a crowd's visitors ([Levels.matched]), and the combat levels they had. */
class Place(val n: Int, val around: List<Int>) {
    /** Still built around [people]: none of them is far from every level it was made for. */
    fun suits(people: Collection<Player>) = people.all { p -> around.any { Math.abs(it - p.properties.currentCombatLevel) <= FIT } }

    companion object {
        /** combat levels two people may be apart and be met by the same bots */
        private const val FIT = 10
        private const val KEY = "place"

        fun of(bot: MinigameBot) = bot.memory[KEY] as? Place

        fun give(bot: MinigameBot, place: Place?) { if (place == null) bot.memory.remove(KEY) else bot.memory[KEY] = place }

        /** The first place none of [bots] holds: a maxed player who leaves is followed by another. */
        fun next(bots: Collection<MinigameBot>, people: Collection<Player>): Place {
            val held = bots.mapNotNull { of(it)?.n }.toSet()
            return Place(generateSequence(0) { it + 1 }.first { it !in held }, people.map { it.properties.currentCombatLevel })
        }
    }
}

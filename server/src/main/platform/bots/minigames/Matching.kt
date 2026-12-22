package platform.bots.minigames

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * Who stands where on the two sides of a team game built around its people. A side is a row of places, and each place has a
 * combat level ([Levels.matched]), a role ([RoleMix.at]) and a skill ([Competence.at]) that are the same on both sides. A
 * person stands in the place made for them, a bot in one that is free, so the sides come out even whoever the people are.
 */
object Matching {
    private const val PLACE = "match:place"
    private const val STYLE = "match:style"

    /** How [bot] fights when its place on a side says so; null for a bot of the lobby's own mix. */
    fun style(bot: MinigameBot) = bot.memory[STYLE] as? Pvp.Style

    /**
     * Fits [bot] to a side of [size] in a game with [people] in it (none: it stays as it is): finds it a [place], gives it the
     * style [styles] deals there and has [profile] build the player for that place and combat level. [own] and [mates] as in
     * [place]. True if the bot was refitted: what the game put on it since it came in has to go back on.
     */
    fun fit(bot: MinigameBot, controller: PopulationController, size: Int, own: Collection<Player>, people: Collection<Player>, mates: Collection<MinigameBot>,
            styles: RoleMix<Pvp.Style>, profile: (place: Int, combat: Int, style: Pvp.Style) -> BotProfile): Boolean {
        if (people.isEmpty()) return false
        val place = place(bot, size, own, people, mates)
        // dealt out of step with the roles, so no role is all of one style
        val style = styles.at(place / 13 * 13 + place % 13 * 5 % 13)
        bot.memory[STYLE] = style
        controller.refit(bot, profile(place, Levels.matched(people, place)!!, style))
        return true
    }

    /** The levels a fighter of [style] stands out in. */
    fun lean(style: Pvp.Style): Map<Int, Int> = when (style) {
        Pvp.Style.MELEE -> emptyMap()
        Pvp.Style.RANGED -> mapOf(Skills.RANGE to 10)
        Pvp.Style.MAGIC -> mapOf(Skills.MAGIC to 10)
    }

    /** The gear tier [levels] allow a fighter of [style]. */
    fun tier(levels: Map<Int, Int>, style: Pvp.Style) =
        Levels.tierFor(levels.getValue(when (style) { Pvp.Style.MELEE -> Skills.ATTACK; Pvp.Style.RANGED -> Skills.RANGE; Pvp.Style.MAGIC -> Skills.MAGIC }), levels.getValue(Skills.DEFENCE))

    /**
     * A place for [bot] on a side of [size]: one that none of the side's own people ([own]) and none of its other bots
     * ([mates]) stands in, the maxed player's before any other, so a full side is never without one. [people] are all the
     * people in the game, on either side.
     */
    fun place(bot: MinigameBot, size: Int, own: Collection<Player>, people: Collection<Player>, mates: Collection<MinigameBot>): Int {
        val levels = people.sortedBy { it.properties.currentCombatLevel }
        // the places before the first maxed one are the people's own, lowest first (Levels.matched deals them that way)
        val theirs = generateSequence(0) { it + 1 }.filter { !Levels.maxed(it) }.take(levels.size).toList()
        val taken = own.map { theirs.getOrNull(levels.indexOf(it)) }.toSet() + mates.filter { it !== bot }.map { it.memory[PLACE] as? Int }
        val free = generateSequence(0) { it + 1 }.filter { it !in taken }
        return ((0 until size).firstOrNull { Levels.maxed(it) && it !in taken } ?: free.first()).also { bot.memory[PLACE] = it }
    }
}

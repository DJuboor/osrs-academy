package platform.bots.minigames.castlewars

import content.minigame.castlewars.CastleWarsGame
import content.minigame.castlewars.CastleWarsTeam
import content.minigame.castlewars.FlagState
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Tactics
import kotlin.random.Random

/** The ways a runner goes for the enemy's standard. */
enum class CwWay {
    /** over the bridges and in by the large doors */
    FRONT,
    /** round by the river's stepping stones and in by the side door, its lock picked */
    STONES,
    /** down its own castle's trapdoor, through the rocks and up inside the enemy's */
    TUNNEL,
}

/**
 * What one team knows and has settled in the game under way: the enemies its players see (each player's own view, the rest
 * by their calls), who is doing which job now, and how the ways to the enemy's standard have gone. A bot acts on this and on
 * nothing its team could not know: an enemy nobody sees is where he was last seen, or where he must be heading.
 */
class CwPlan private constructor(val team: CastleWarsTeam, private val match: String) {
    private class Sighting(val at: Location, val tick: Int)
    private val seen = HashMap<Player, Sighting>()
    private var refreshed = -1
    private var settledAt = GameWorld.ticks
    private val jobs = HashMap<MinigameBot, CwRole>()
    /** Lives spent on each way since it last got someone to the standard. */
    private val spent = HashMap<CwWay, Int>()
    /** The last tick an enemy was seen inside the castle. */
    private var troubled = GameWorld.ticks

    /** When both standards were first out together; 0 while they are not. */
    private var bothOutSince = 0
    /** Both standards have been out for a while: the one who took ours stands at home with it, his team about him. */
    val stalemate: Boolean get() { refresh(); return bothOutSince != 0 && refreshed - bothOutSince > STALEMATE }

    private fun mates() = CastleWarsGame.playing.getValue(team).filter { it.isActive && it.skills.lifepoints > 0 }

    private fun refresh() {
        val now = GameWorld.ticks
        if (refreshed == now) return
        refreshed = now
        if (CastleWarsGame.flagState.values.any { it != FlagState.TAKEN }) bothOutSince = 0 else if (bothOutSince == 0) bothOutSince = now
        val eyes = mates().map { it.location }
        for (foe in CastleWarsGame.playing.getValue(team.other)) {
            val at = foe.location
            if (foe.isActive && !team.other.respawnRoom.insideBorder(at) && eyes.any { it.z == at.z && it.withinDistance(at, VIEW) }) {
                seen[foe] = Sighting(Location(at.x, at.y, at.z), now)
                if (team.castle.insideBorder(at.x, at.y)) troubled = now
            }
        }
        if (now - settledAt >= SETTLE_EVERY) { settledAt = now; settle(CastleWarsBots.bots.filter { it.player.isActive && CastleWarsGame.teamOf(it.player) == team }) }
    }

    /** Whether someone of the team sees [foe] now. */
    fun sees(foe: Player): Boolean { refresh(); return seen[foe]?.tick == refreshed }

    /** Where the team last saw [foe], while that is still worth something. */
    fun lastSeen(foe: Player): Location? { refresh(); return seen[foe]?.takeIf { refreshed - it.tick <= MEMORY }?.at }

    /** The job [bot] is doing now: its own, or the one its team needs more. */
    fun job(bot: MinigameBot): CwRole { refresh(); return doing(bot) }
    private fun doing(bot: MinigameBot) = jobs[bot] ?: CastleWarsBots.role(bot)

    private fun give(bot: MinigameBot, job: CwRole, line: String) {
        if (job == CastleWarsBots.role(bot)) jobs.remove(bot) else jobs[bot] = job
        for (k in listOf("post", "postUntil", "phase", "patrol", "way")) bot.memory.remove(k)
        CwCalls.say(bot, line)
    }

    /**
     * One change of job at a time, as a team sorts itself out by talking: guards go forward when nobody has come for a
     * while or the team is losing, fighters drop back to guard a lead near the end, and a person already on guard takes a
     * guard's place. Novices keep the job they came with.
     */
    internal fun settle(bots: List<MinigameBot>) {
        jobs.keys.retainAll(bots.toSet())
        val guards = bots.filter { doing(it) == CwRole.DEFENDER }
        val people = mates().count { !it.isArtificial && it.location.z >= 2 && it.location.withinDistance(team.standLocation, 8) }
        val want = guardsWanted(bots.count { CastleWarsBots.role(it) == CwRole.DEFENDER })
        val have = guards.size + people
        val free = { b: MinigameBot -> Tactics.knows(b, Competence.AVERAGE) && CastleWarsGame.carrying(b.player) == null }
        if (have > want && guards.size > 1) guards.filter(free).maxByOrNull { it.profile.competence }?.let { b ->
            give(b, CastleWarsBots.role(b).takeIf { it != CwRole.DEFENDER } ?: CwRole.RUNNER, listOf("I'll attack", "going attack", "no one's coming, attacking").random())
        } else if (have < want) bots.filter { b -> free(b) && (doing(b) == CwRole.PKER || doing(b) != CwRole.DEFENDER && CastleWarsBots.role(b) == CwRole.DEFENDER) }
            .minByOrNull { it.player.location.getDistance(team.standLocation) }?.let { give(it, CwRole.DEFENDER, listOf("I'll def", "going def", "coming back to def").random()) }
    }

    /** Guards for the state of the game, of a team that began with [base]. */
    private fun guardsWanted(base: Int): Int {
        val lead = CastleWarsGame.score.getValue(team) - CastleWarsGame.score.getValue(team.other)
        val late = CastleWarsGame.ticksLeft < CastleWarsGame.gameTicks / 4
        val few = minOf(base, 2)
        return when {
            late && lead > 0 -> base + 2
            late && lead < 0 || lead <= -2 -> few
            GameWorld.ticks - troubled > QUIET -> maxOf(few, base - 2)
            else -> base
        }
    }

    /**
     * The way [bot] takes on this life. A novice knows the front; the better the player, the likelier it goes round, and it
     * leaves a way that keeps failing. One runner at a time to each way round, so the front never lacks its push.
     */
    fun choose(bot: MinigameBot): CwWay {
        val taken = CastleWarsBots.bots.filter { it !== bot && it.player.isActive && CastleWarsGame.teamOf(it.player) == team }.mapNotNull { it.memory["way"] as? CwWay }
        val round = CwWay.values().filter { it != CwWay.FRONT && it !in taken }
        val rounds = when (bot.profile.competence) { Competence.NOVICE -> return CwWay.FRONT; Competence.AVERAGE -> 35; Competence.SKILLED -> 65; Competence.ELITE -> 75 }
        if (round.isEmpty() || Random.nextInt(100) >= rounds + 5 * (spent[CwWay.FRONT] ?: 0)) return CwWay.FRONT
        return round.minByOrNull { (spent[it] ?: 0) + Random.nextDouble() }!!
    }

    fun died(way: CwWay) { spent.merge(way, 1, Int::plus) }
    fun reached(way: CwWay) { spent.remove(way) }

    companion object {
        /** Tiles a player sees about them. */
        const val VIEW = 15
        /** Ticks a called-out sighting is acted on. */
        const val MEMORY = 12
        private const val SETTLE_EVERY = 15
        private const val QUIET = 120
        private const val STALEMATE = 40

        private val plans = HashMap<CastleWarsTeam, CwPlan>()
        /** [team]'s plan for the game under way: a new game starts with a blank one. */
        fun of(team: CastleWarsTeam): CwPlan =
            plans[team]?.takeIf { it.match == CastleWarsGame.matchId } ?: CwPlan(team, CastleWarsGame.matchId).also { plans[team] = it }
        /** For the tests: every plan forgotten. */
        internal fun reset() = plans.clear()
    }
}

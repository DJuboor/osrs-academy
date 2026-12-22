package platform.bots.minigames.soulwars

import content.minigame.soulwars.Graveyard
import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsTeam
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Tactics
import platform.bots.minigames.castlewars.CwCalls

/** What a Soul Wars bot is about for now; [SwRole] is what it leans to. */
enum class SwJob {
    /** the enemy avatar: those with the Slayer for it on it, the rest on whoever defends it */
    PUSH,
    /** takes and holds the obelisk */
    OBELISK,
    /** creatures for fragments, offered at the obelisk */
    HUNT,
    /** takes a graveyard the side does not hold */
    GRAVE,
    /** home about its own avatar */
    GUARD,
    /** bones, buried to raise its own avatar */
    BURY,
}

/**
 * One side's reading of the game and who does what about it, settled again every few seconds as players call it out. It goes
 * by what a player has: the enemies teammates see, and the score panel (who holds the obelisk and the graveyards, the
 * avatars' Slayer levels and health).
 */
class SwPlan private constructor(val team: SoulWarsTeam, private val match: String) {
    private val seen = HashMap<Player, Int>()
    private var refreshed = -1
    private var settledAt = -1
    private val jobs = HashMap<MinigameBot, SwJob>()
    /** The side is going for the enemy avatar, since this tick; 0 when it isn't. */
    var pushSince = 0
        private set
    private var lastRaid = GameWorld.ticks

    private fun mates() = SoulWarsGame.playing.getValue(team).filter { alive(it) }

    private fun refresh() {
        val now = GameWorld.ticks
        if (refreshed == now) return
        refreshed = now
        val eyes = mates().map { it.location }
        for (foe in SoulWarsGame.playing.getValue(team.other)) if (alive(foe) && !shut(foe.location) && eyes.any { it.withinDistance(foe.location, VIEW) }) {
            seen[foe] = now
            if (team.base.insideBorder(foe.location)) lastRaid = now
        }
        if (now - settledAt >= SETTLE_EVERY) { settledAt = now; settle(SoulWarsBots.bots.filter { it.player.isActive && SoulWarsGame.teamOf(it.player) == team }) }
    }

    /** The enemies someone of the side sees now. */
    fun enemies(): List<Player> { refresh(); return seen.filter { it.value == refreshed && alive(it.key) }.keys.toList() }

    /** Those of them in the side's base. */
    fun raiders(): List<Player> = enemies().filter { team.base.insideBorder(it.location) }

    fun job(bot: MinigameBot): SwJob { refresh(); return jobs[bot] ?: base(SoulWarsBots.role(bot)) }

    private fun base(role: SwRole) = when (role) { SwRole.FIGHTER -> SwJob.OBELISK; SwRole.SLAYER -> SwJob.HUNT; SwRole.BURIER -> SwJob.BURY; SwRole.DEFENDER -> SwJob.GUARD }

    /**
     * Jobs for the state of the game. A third of the side keeps hunting for fragments. Raiders in the base are met by about their number, the nearest first; once
     * enough of the side have the Slayer for the enemy avatar they go for it together with the fighters; a graveyard that
     * isn't theirs draws two; a guard whose base stays quiet joins the fight for the obelisk. Novices keep to their role,
     * the raid on their own base apart.
     */
    internal fun settle(bots: List<MinigameBot>) {
        val was = HashMap(jobs)
        jobs.clear()
        val free = bots.filter { alive(it.player) }.toMutableList()
        fun take(n: Int, job: SwJob, near: Location, who: (MinigameBot) -> Boolean = { true }) =
            free.filter(who).sortedBy { it.player.location.getDistance(near) - if (was[it] == job) 15 else 0 }.take(n).forEach { jobs[it] = job; free.remove(it) }
        val willing = { b: MinigameBot -> Tactics.knows(b, Competence.AVERAGE) }

        val able = mates().count { able(it) }
        // the push starts with [PUSHERS] able to hurt the avatar and goes on while two are, or it is nearly down
        val hurt = SoulWarsGame.avatars[team.other]?.let { it.skills.lifepoints < it.skills.maximumLifepoints / 2 } == true
        val going = able >= PUSHERS || able >= 2 && (pushSince != 0 || hurt)
        // all in once the avatar is under half its health, or its level so low that nearly all of the side can hurt it and
        // more fragments change nothing
        val allIn = going && hurt || SoulWarsGame.avatarLevel.getValue(team.other) <= SoulWars.START_SLAYER_LEVEL / 2 && able >= mates().size * 3 / 4
        // a third of the side hunts whatever else goes on: every fragment offered is a level off the enemy avatar. The
        // best Slayers do it, who can kill jellies, until a push is on: then those who can't hurt the avatar yet
        if (!allIn) free.filter { it.level(Skills.SLAYER) >= 30 && (SoulWarsBots.role(it) == SwRole.SLAYER || SoulWarsBots.role(it) == SwRole.FIGHTER && willing(it)) }
            .sortedBy { (if (going && able(it.player)) 200 else 0) + (if (going && SoulWarsBots.role(it) != SwRole.SLAYER) 100 else 0) - it.level(Skills.SLAYER) - (if (was[it] == SwJob.HUNT) 5 else 0) }
            .take((bots.size + 2) / 3).forEach { jobs[it] = SwJob.HUNT; free.remove(it) }

        val raid = raiders()
        if (raid.isNotEmpty()) take(raid.size * 3 / 4 + 1, SwJob.GUARD, team.avatarSpawn) { SoulWarsBots.role(it) == SwRole.DEFENDER || it.player.location.withinDistance(team.avatarSpawn, 60) }

        if (!going) pushSince = 0 else if (pushSince == 0) { pushSince = GameWorld.ticks; bots.filter { able(it.player) }.randomOrNull()?.let { CwCalls.say(it, listOf("Avatar time, all in!", "Everyone on their avatar!", "Push avatar!").random()) } }
        if (going) {
            take(if (allIn) bots.size * 3 / 4 else bots.size / 2, SwJob.PUSH, team.other.avatarSpawn) { able(it.player) && it.player.inventory.getAmount(SoulWars.SOUL_FRAGMENT) < 5 }
            take(3, SwJob.PUSH, team.other.avatarSpawn) { SoulWarsBots.role(it) == SwRole.FIGHTER && willing(it) }
        }

        // the graveyard on its own side of the field first; the enemy's for a push (its dead rise there, and the enemy's
        // don't) and once the obelisk is theirs to lose
        val mine = home(team)
        if (SoulWarsGame.owner(mine) != team) take(2, SwJob.GRAVE, centre(mine), willing)
        else if ((going || SoulWarsGame.obeliskOwner == team) && SoulWarsGame.owner(home(team.other)) != team) take(3, SwJob.GRAVE, centre(home(team.other))) { willing(it) && SoulWarsBots.role(it) != SwRole.BURIER }

        val quiet = GameWorld.ticks - lastRaid > QUIET
        val guards = free.filter { SoulWarsBots.role(it) == SwRole.DEFENDER }
        if (quiet) guards.filter(willing).drop(if (guards.all(willing)) 1 else 0).forEach { jobs[it] = SwJob.OBELISK; free.remove(it) }
        // one who has turned back from the obelisk with it held and nobody about hunts instead of standing there
        val about = enemies().count { SoulWars.OBELISK_AREA.insideBorder(it.location) }
        val holders = bots.filter { (jobs[it] ?: base(SoulWarsBots.role(it))) == SwJob.OBELISK && alive(it.player) }
        val need = if (SoulWarsGame.obeliskOwner == team) about + 2 else maxOf(4, about + 2)
        holders.filter { willing(it) && it.level(Skills.SLAYER) >= 30 }.sortedBy { if (was[it] == SwJob.HUNT) 0 else 1 }.take((holders.size - need).coerceAtLeast(0)).forEach { jobs[it] = SwJob.HUNT }
    }

    /** Whether [p] has the Slayer to hurt the enemy avatar now. */
    fun able(p: Player) = p.skills.getStaticLevel(Skills.SLAYER) >= SoulWarsGame.avatarLevel.getValue(team.other)

    companion object {
        private const val VIEW = 15
        private const val SETTLE_EVERY = 15
        /** Ticks without a raider before a guard goes forward. */
        private const val QUIET = 60
        /** Players able to hurt the avatar that make a push worth starting. */
        private const val PUSHERS = 3

        fun alive(p: Player) = p.isActive && p.skills.lifepoints > 0 && !SoulWarsGame.isGhost(p)
        /** A spawn room or a graveyard's pen, where nobody can be got at. */
        fun shut(l: Location) = SoulWarsTeam.values().any { it.spawnRoom.insideBorder(l) } || Graveyard.values().any { it.pen.insideBorder(l) }
        /** The graveyard on [team]'s side of the field. */
        fun home(team: SoulWarsTeam) = if (team == SoulWarsTeam.BLUE) Graveyard.WEST else Graveyard.EAST
        /** Where to stand at [g]: before its pen, which only the risen come out of. */
        fun centre(g: Graveyard) = g.barrier

        private val plans = HashMap<SoulWarsTeam, SwPlan>()
        /** [team]'s plan for the game under way: a new game starts with a blank one. */
        fun of(team: SoulWarsTeam): SwPlan =
            plans[team]?.takeIf { it.match == SoulWarsGame.matchId } ?: SwPlan(team, SoulWarsGame.matchId).also { plans[team] = it }
        /** For the tests: every plan forgotten. */
        internal fun reset() = plans.clear()
    }
}

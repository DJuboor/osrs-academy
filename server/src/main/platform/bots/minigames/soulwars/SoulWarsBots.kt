package platform.bots.minigames.soulwars

import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsListeners
import content.minigame.soulwars.SoulWarsTeam
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.Matching
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.pick
import kotlin.random.Random

/** The Soul Wars roles, as the 2010 wiki's guide splits a team. */
enum class SwRole {
    /** goes for the enemy players and, once its Slayer is enough, the enemy avatar */
    FIGHTER,
    /** kills jellies and pyrefiends, holds the obelisk and offers the fragments */
    SLAYER,
    /** holds a graveyard, picks up bones and buries them there (the wiki's job for the low levels) */
    BURIER,
    /** stays home about its own avatar and fights whoever of the enemy comes into the base for it */
    DEFENDER,
}

/**
 * Soul Wars bots (Castle Wars' pattern): while a person is near the camp they wait in both rooms, [perSide] to each (or
 * as many as the bigger human side), so the rooms are full before anyone joins; the rest stand about the camp. A game
 * starts only with a person waiting, and in it each bot plays its role ([SwBrains]) on a side built around the people
 * ([Matching]).
 */
object SoulWarsBots : PopulationController("sw") {
    override val spawnArea = ZoneBorders(1888, 3176, 1894, 3178)
    private val CAMP = ZoneBorders(1866, 3150, 1912, 3190)

    val ROLES = RoleMix(listOf(SwRole.FIGHTER to 35, SwRole.SLAYER to 30, SwRole.BURIER to 15, SwRole.DEFENDER to 20))
    /** combat-level bands: centre and share (the wiki: from level 3 to the top, most about the middle) */
    val BANDS = listOf(30 to 20, 55 to 35, 80 to 30, 95 to 15)

    /** None until the island is in the cache. */
    override fun population() = if (SoulWars.ported()) super.population() else 0

    override fun peopleAround() = people().any { CAMP.insideBorder(it) || SoulWarsGame.teamOf(it) != null || SoulWarsGame.waitingTeamOf(it) != null }

    override fun newProfile(): BotProfile = profile(ROLES.next(bots.map { role(it) }))

    fun profile(role: SwRole): BotProfile {
        val centre = pick(BANDS) { it.second }.first - if (role == SwRole.BURIER) 20 else 0
        val levels = HashMap(Levels.combat(centre.coerceAtLeast(10), 12))
        levels[Skills.SLAYER] = Levels.around(centre + if (role == SwRole.SLAYER) 15 else 0, 20)
        val tier = Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE))
        return BotProfile(role.name, levels, tier.coerceIn(1, 6), AGGRESSION.getValue(role), Competence.roll())
    }

    private val AGGRESSION = mapOf(SwRole.FIGHTER to 0.9, SwRole.DEFENDER to 0.8, SwRole.SLAYER to 0.5, SwRole.BURIER to 0.3)
    /** The styles of a side built around people. */
    private val STYLES = RoleMix(listOf(Pvp.Style.MELEE to 60, Pvp.Style.RANGED to 25, Pvp.Style.MAGIC to 15))

    /** The player for [place] on either side of a game built around people, of combat level [combat]: a burier's a few lower. */
    fun matched(place: Int, combat: Int, style: Pvp.Style): BotProfile {
        val role = ROLES.at(place)
        val maxed = Levels.maxed(place)
        val levels = HashMap(Levels.build(if (maxed) combat else maxOf(3, combat + if (role == SwRole.FIGHTER) 3 else if (role == SwRole.BURIER) -6 else 0), Matching.lean(style)))
        val slayer = Levels.around(Levels.centreFor(combat) + if (role == SwRole.SLAYER) 15 else 0, 10)
        // a slayer hunts at least the pyrefiends (30), or its team never has a fragment
        levels[Skills.SLAYER] = if (maxed) 99 else if (role == SwRole.SLAYER) maxOf(slayer, 30) else slayer
        return BotProfile(role.name, levels, Matching.tier(levels, style), AGGRESSION.getValue(role), Competence.at(place, combat))
    }

    /** [bot] as it goes into the game on [team], in its spawn room: refitted for the people in it (Castle Wars' pattern). */
    private fun match(bot: MinigameBot, team: SoulWarsTeam) {
        val side = SoulWarsGame.playing.getValue(team)
        val people = SoulWarsGame.playing.values.flatten().filter { isPerson(it) }
        if (Matching.fit(bot, this, side.size, side.filter { isPerson(it) }, people, bots.filter { it.player in side }, STYLES, ::matched)) SoulWarsGame.wearCape(bot.player, team)
    }

    fun role(bot: MinigameBot) = SwRole.valueOf(bot.profile.role)

    /** No capes and no food over the barriers (the wiki): the kit is armour and a weapon only. */
    override fun dress(bot: MinigameBot) {
        Gear.dress(bot.player, bot.profile.gearTier, food = 0,
            ranged = Matching.style(bot)?.let { it == Pvp.Style.RANGED } ?: (Random.nextInt(4) == 0), mage = Matching.style(bot)?.let { it == Pvp.Style.MAGIC } ?: (Random.nextInt(6) == 0))
        if (!platform.rl.Seats.rl(bot, key)) Gear.swaps(bot)
        bot.player.inventory.removeAll(intArrayOf(3144)) // its karambwans are food
        bot.player.equipment.replace(null, EquipmentContainer.SLOT_CAPE)
    }

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        if (SoulWarsGame.teamOf(p) != null) return true
        return SoulWarsGame.waitingTeamOf(p) != null && bot.side != null
    }

    override fun inGame(bot: MinigameBot) = SoulWarsGame.teamOf(bot.player) != null

    private fun waitingPeople() = SoulWarsGame.waiting.values.flatten().filter { isPerson(it) }

    /** Bots per side in the rooms: two fifths of the population each, so a few stay in the camp. */
    fun perSide() = (MinigameBots.count(key) * 2 + 4) / 5

    override fun organise() {
        for (b in bots) {
            val team = SoulWarsGame.teamOf(b.player)
            val inGame = team != null
            if (team != null && b.memory["inGame"] != true) match(b, team)
            if (b.memory["inGame"] == true && !inGame) {
                b.gamesPlayed++
                Pvp.forget(b)
                b.memory.clear()
                if (Random.nextInt(3) == 0) b.say(listOf("gg", "gg wp", "ggs", "zeal pls", "again?").random())
                refit(b, profile(role(b))) // one of the camp's mixed crowd again
            }
            b.memory["inGame"] = inGame
        }
        if (SoulWarsGame.running && waitingPeople().isEmpty()) {
            // a game with uneven sides: bots from the camp go to the short side's room, and the game takes them in
            val sizes = SoulWarsTeam.values().associateWith { SoulWarsGame.playing.getValue(it).size }
            val short = SoulWarsTeam.values().minByOrNull { sizes.getValue(it) }!!
            val gap = if (SoulWarsGame.running) sizes.getValue(short.other) - sizes.getValue(short) else 0
            val free = bots.filter { SoulWarsGame.teamOf(it.player) == null }
            val going = free.filter { it.side == short }.take(gap)
            free.forEach { if (it !in going) it.side = null }
            free.filter { it.side == null && !it.retiring }.take(gap - going.size).forEach { it.side = short }
            return
        }
        val people = SoulWarsTeam.values().associateWith { t -> SoulWarsGame.waiting.getValue(t).count { isPerson(it) } }
        for ((team, n) in botsWanted(people, perSide(), 50)) {
            val mine = bots.filter { it.side == team && SoulWarsGame.teamOf(it.player) == null }
            if (mine.size < n) {
                bots.filter { it.side == null && !it.retiring && SoulWarsGame.teamOf(it.player) == null }.take(n - mine.size).forEach { it.side = team }
            } else if (mine.size > n) {
                mine.sortedBy { if (SoulWarsGame.waitingTeamOf(it.player) == null) 0 else 1 }.take(mine.size - n).forEach { it.side = null }
            }
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val team = SoulWarsGame.teamOf(p)
        if (team != null) { if (SoulWarsGame.running && bot.ready()) { play(bot, team); bot.acted() }; return }
        if (!bot.ready() || bot.busy()) return
        val waitingIn = SoulWarsGame.waitingTeamOf(p)
        val want = bot.side as? SoulWarsTeam
        when {
            waitingIn != null && waitingIn != want -> { bot.task = "leaving the waiting room"; SoulWarsListeners.passLobbyBarrier(p, waitingIn) }
            waitingIn == null && want != null -> {
                bot.task = "joining ${want.teamName}"
                if (bot.near(want.lobbyOut, 1)) SoulWarsListeners.passLobbyBarrier(p, want) else bot.walkTo(want.lobbyOut)
            }
            waitingIn != null -> { bot.task = "waiting for the game"; bot.idleAround(p.location, 3) }
            bot.retiring -> {}
            else -> { bot.task = "in the camp"; bot.idleAround(spawnArea.randomWalkableLoc, 3) }
        }
        bot.acted()
    }

    /** One decision in the game: [SwBrains]. */
    fun play(bot: MinigameBot, team: SoulWarsTeam) = SwBrains.play(bot, team)

    /** Leaves no bot in the game when it retires (the logout listener takes it out of the game and room). */
    override fun leaving(bot: MinigameBot) = SoulWarsGame.leave(bot.player)
}

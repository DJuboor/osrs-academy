package platform.bots.minigames.soulwars

import content.minigame.soulwars.Graveyard
import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsListeners
import content.minigame.soulwars.SoulWarsTeam
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.RegionManager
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
 * starts only with a person waiting, and in it each bot plays its role.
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
        bot.player.equipment.replace(null, core.game.container.impl.EquipmentContainer.SLOT_CAPE)
    }

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        if (SoulWarsGame.teamOf(p) != null) return true
        return SoulWarsGame.waitingTeamOf(p) != null && bot.side != null
    }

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
        if (team != null) { if (SoulWarsGame.running && bot.ready() && !bot.busy()) { play(bot, team); bot.acted() }; return }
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

    // ---- the game -------------------------------------------------------------------------------------------------

    fun play(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (SoulWarsGame.isGhost(p)) { bot.task = "a ghost"; return }
        rearm(p)
        // out of a spawn room or a graveyard pen first
        if (team.spawnRoom.insideBorder(p.location)) { SoulWarsListeners.passBaseBarrier(p, team); return }
        Graveyard.values().firstOrNull { it.pen.insideBorder(p.location) }?.let { SoulWarsListeners.passGraveBarrier(p, it); return }
        if (p.skills.lifepoints < p.skills.maximumLifepoints / 3 && p.inventory.contains(SoulWars.BANDAGES, 1)) {
            if (SoulWarsListeners.bandage(p, p)) p.inventory.remove(Item(SoulWars.BANDAGES, 1))
            return
        }
        if (p.properties.combatPulse.isAttacking) return
        // A quiet base can leave a low-Slayer defender with nothing it can hit. Help the nearest
        // wounded ally and contest the enemy's advance instead of repeatedly walking to a secure obelisk.
        if (SoulWarsGame.activity(p) < SoulWarsGame.ACTIVITY_MAX / 3 && reinforce(bot, team)) return
        // a defender meets the enemy in its base before anything else, its activity bar included
        if (role(bot) == SwRole.DEFENDER && defend(bot, team)) return
        // the activity bar: a bot whose role has had nothing to do (no enemy at the obelisk, no bones about), or that is
        // being hit without striking back, keeps it up as a player does: on a creature, else an enemy, else off to where
        // the creatures roam (idle holders were put out and left the teams short)
        if (SoulWarsGame.activity(p) < SoulWarsGame.ACTIVITY_MAX / 2) { if (prey(bot) != null || !strike(bot, team)) hunt(bot); return }
        if (bot.fighting()) return
        when (role(bot)) {
            SwRole.FIGHTER -> fight(bot, team)
            SwRole.SLAYER -> slay(bot, team)
            SwRole.BURIER -> bury(bot, team)
            SwRole.DEFENDER -> hold(bot, team.avatarPen)
        }
    }

    private fun reinforce(bot: MinigameBot, team: SoulWarsTeam): Boolean {
        val p = bot.player
        val nearby = RegionManager.getLocalPlayers(p.location, 20)
        if (p.inventory.contains(SoulWars.BANDAGES, 1)) {
            val ally = nearby.firstOrNull { it !== p && SoulWarsGame.teamOf(it) == team && !SoulWarsGame.isGhost(it) &&
                bot.near(it.location, 1) && it.skills.lifepoints in 1 until it.skills.maximumLifepoints }
            if (ally != null && SoulWarsListeners.bandage(p, ally)) {
                p.inventory.remove(Item(SoulWars.BANDAGES, 1))
                bot.task = "bandaging ${ally.username}"
                return true
            }
        }
        val enemy = nearby.filter { SoulWarsGame.teamOf(it) == team.other && !SoulWarsGame.isGhost(it) &&
            !team.other.spawnRoom.insideBorder(it.location) && bot.canAttack(it) }.minByOrNull { it.location.getDistance(p.location) }
        if (enemy != null) {
            if (bot.near(enemy.location, 10)) bot.attack(enemy) else bot.walkTo(enemy.location)
            bot.task = "intercepting ${enemy.username}"
            return true
        }
        if (prey(bot) != null) return false
        // Players can see graveyard ownership on the score panel even beyond their view distance.
        val open = Graveyard.values().filter { SoulWarsGame.owner(it) != team }
        if (open.isEmpty()) return false
        val destination = open[bot.player.index % open.size]
        hold(bot, destination.area)
        bot.task = "contesting a graveyard"
        return true
    }

    /** The enemy in its own base, the one nearest its avatar first: true when there is one to fight. */
    private fun defend(bot: MinigameBot, team: SoulWarsTeam): Boolean {
        val avatar = SoulWarsGame.avatars[team]?.location ?: team.avatarSpawn
        val enemy = RegionManager.getLocalPlayers(avatar, 24).filter {
            SoulWarsGame.teamOf(it) == team.other && team.base.insideBorder(it.location) && !SoulWarsGame.isGhost(it) && bot.canAttack(it)
        }.minByOrNull { it.location.getDistance(avatar) }
            ?: return false
        bot.task = "defending the ${team.avatarName}"
        bot.attack(enemy)
        return true
    }

    /**
     * The next stack from the pack when the quiver runs low, as an archer carried spares (Clan Wars' bots get theirs
     * after a war): one shot dry stood swinging an empty bow at a pyrefiend until the game put it out for inactivity.
     */
    private fun rearm(p: Player) {
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 20) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
    }

    /** The enemy avatar when it can be hurt, else the nearest enemy, else the obelisk. */
    private fun fight(bot: MinigameBot, team: SoulWarsTeam) {
        if (!strike(bot, team)) hold(bot, SoulWars.OBELISK_AREA)
    }

    /** At the enemy avatar when it can be hurt, else the nearest enemy; false when there is neither. */
    private fun strike(bot: MinigameBot, team: SoulWarsTeam): Boolean {
        val p = bot.player
        val avatar = SoulWarsGame.avatars[team.other]
        if (avatar != null && avatar.isActive && p.skills.getLevel(Skills.SLAYER) >= SoulWarsGame.avatarLevel.getValue(team.other)) {
            bot.task = "attacking the ${team.other.avatarName}"
            if (bot.near(avatar.location, 8)) bot.attack(avatar) else bot.walkTo(avatar.location)
            return true
        }
        val enemy = RegionManager.getLocalPlayers(p.location, 10).firstOrNull { SoulWarsGame.teamOf(it) == team.other && bot.canAttack(it) } ?: return false
        bot.attack(enemy)
        return true
    }

    /** Creatures for fragments; with fragments in hand and the obelisk theirs, offer them. */
    private fun slay(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (p.inventory.getAmount(SoulWars.SOUL_FRAGMENT) > 0) {
            if (SoulWarsGame.obeliskOwner == team) {
                bot.task = "offering fragments"
                if (bot.near(SoulWars.OBELISK_TILE, 2)) SoulWarsGame.offerFragments(p) else bot.walkTo(SoulWars.OBELISK_TILE)
            } else hold(bot, SoulWars.OBELISK_AREA)
            return
        }
        if (pickUp(bot, SoulWars.SOUL_FRAGMENT)) return
        hunt(bot)
    }

    /**
     * The nearest jelly or pyrefiend that may be attacked, however far; with every one taken by others, the obelisk,
     * where the enemy comes (a bot sent between creature places with each one's creatures already fought
     * wandered there until the game put it out).
     */
    private fun hunt(bot: MinigameBot) {
        prey(bot, 64)?.let {
            bot.task = "hunting ${it.name.lowercase()}s"
            if (bot.near(it.location, 14)) bot.attack(it) else bot.walkTo(it.location)
            return
        }
        hold(bot, SoulWars.OBELISK_AREA)
    }

    /** The nearest jelly or pyrefiend about. */
    private fun prey(bot: MinigameBot, within: Int = 14): NPC? = RegionManager.getLocalNPCs(bot.player.location, within).filter {
        (it.id == SoulWars.JELLY || it.id == SoulWars.PYREFIEND) && bot.canAttack(it)
    }.minByOrNull { it.location.getDistance(bot.player.location) }

    /** Bones from the field, buried in a graveyard the team holds or in its base. */
    private fun bury(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (p.inventory.contains(SoulWars.BONES, 1)) {
            val held = Graveyard.values().firstOrNull { SoulWarsGame.owner(it) == team }
            val area = held?.area ?: team.base
            if (area.insideBorder(p.location)) { bot.task = "burying bones"; SoulWarsGame.buryBones(p, Item(SoulWars.BONES)) }
            else { bot.task = "taking bones home"; bot.walkTo(area.randomWalkableLoc) }
            return
        }
        if (pickUp(bot, SoulWars.BONES)) return
        hold(bot, Graveyard.values().minByOrNull { it.area.getRandomLoc().getDistance(team.spawnRoom.getRandomLoc()) }!!.area)
    }

    /** A ground item of [id] in sight that the bot may take. */
    private fun pickUp(bot: MinigameBot, id: Int): Boolean {
        val p = bot.player
        val item = GroundItemManager.getItems().firstOrNull {
            it.id == id && it.isActive && it.location.withinDistance(p.location, 8) && (!it.isPrivate || it.droppedBy(p))
        } ?: return false
        bot.task = "picking up ${item.name.lowercase()}"
        bot.pickUp(item)
        return true
    }

    /** Stands in a place to take or keep it. */
    private fun hold(bot: MinigameBot, area: ZoneBorders) {
        bot.task = "holding ground"
        if (area.insideBorder(bot.player.location)) bot.idleAround(bot.player.location, 2) else bot.walkTo(area.randomWalkableLoc)
    }

    /** Leaves no bot in the game when it retires (the logout listener takes it out of the game and room). */
    override fun leaving(bot: MinigameBot) = SoulWarsGame.leave(bot.player)

}

package platform.bots.minigames.bountyhunter

import content.minigame.bountyhunter.BountyEntry
import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotLoot
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Crowd
import platform.bots.minigames.Footwork
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.Route
import platform.bots.minigames.Scan
import kotlin.random.Random

/** Bounty Hunter roles. */
enum class BhRole {
    /** hunts the target the crater gives it, and nobody else */
    HUNTER,
    /** takes any fight it likes the look of, target or not, and lives with the pick-up penalty */
    ROGUE,
    /** high strength, low defence, little food: hits hard and dies fast */
    PURE,
    /** heavy armour and plenty of food: hard to kill, slow to kill */
    TANK,
    /** skulled with what it carries: attacks anyone near, the hurt first, and loots what falls */
    PKER,
    /** walks the crater for what others drop and fights only when it must */
    PICKER,
    /** never enters: the crowd at the entrances (see [Crowd]) */
    CROWD,
}

/**
 * Bounty Hunter bots, for all three craters, all the time: bots of each crater's combat band enter through the same crater entrance (Enter,
 * then the warning's Continue), hunt or rogue inside, and walk out through an exit portal after a few minutes. Their
 * kit was handed to them, so it does not drop as a person's would: a kill pays the rating, the leftover food and, to a
 * person, loot by the bot's gear tier from the world's loot budget ([BotLoot]). Inside, hunters chase their targets
 * while rogues, pures and skulled PKers fight whoever is near them and fair game ([fair]), and pickers-up walk the
 * crater for the food other bots drop (never anything a person dropped or lost). Outside, a crowd ([Crowd], `minigame_bots_bh_crowd`) stands about the
 * entrances, runs to the banker and back, chats, advertises and trades.
 */
object BountyHunterBots : PopulationController("bh") {
    override val spawnArea = ZoneBorders(3148, 3665, 3166, 3678)
    private val ENTRANCES = ZoneBorders(3140, 3655, 3175, 3695)
    private val CRATERS = listOf(CraterType.LOW_LEVEL, CraterType.MID_LEVEL, CraterType.HIGH_LEVEL)
    private val ENTRANCE_IDS = mapOf(CraterType.LOW_LEVEL to 28119, CraterType.MID_LEVEL to 28120, CraterType.HIGH_LEVEL to 28121)
    private const val EXIT_PORTAL = 28122
    private const val WAITING_EXIT = 28110
    private const val WARNING = 657
    private const val CONTINUE = 18

    val ROLES = RoleMix(listOf(BhRole.HUNTER to 35, BhRole.ROGUE to 20, BhRole.PURE to 12, BhRole.TANK to 10, BhRole.PKER to 13, BhRole.PICKER to 10))
    private const val COINS = 995
    private val BANKER = Location(3188, 3690, 0)

    /** the entrances' crowd: by each crater's entrance, by the banker, and about the slope between */
    val crowd = Crowd(Location(3160, 3680, 0), {
        listOf(Location(3153, 3670, 0), Location(3158, 3678, 0), Location(3164, 3683, 0), Location(3185, 3689, 0), Location(3172, 3684, 0)) +
            scoreboards() + scoreboards() + List(4) { spawnArea.randomWalkableLoc }
    }, BANKER, chat = listOf("low or mid?", "anyone in mid?", "mid is dead lol", "low crater is packed", "my target logged again",
        "got a rogue kill", "pick up penalty again ffs", "who has me as target", "anyone want to 1v1?", "gl hunting", "brb food",
        "lost my rune again", "nice skull", "this place is so fun", "bh > edgeville pking", "need a new target", "lol",
        "pure here lvl 43", "just got smited", "my rogue rating is going up", "imagine dying with an ags",
        "hes skulled lol", "anyone seen a dragon skull?", "go mid", "low has more people"),
        // (no buying or selling: a crowd bot can't trade, and a bot says nothing it can't do: rule A4)
        adverts = listOf("Pure clan recruiting! join cc", "Mid crater team, need 2 more", "Low crater team forming, come", "Anyone for a 1v1 in mid?",
            "High crater anyone? 100+ only", "Rogues going in low, who's coming", "Need a hunting partner for mid", "Who has me as target? come fight",
            "Going in low in 1 min", "Pures to the low crater!"))

    override fun population() = MinigameBots.count(key) + Crowd.size("bh_crowd", 30)

    /** The hunters' and rogues' scoreboards (28115, 28116), wherever the map has them about the entrances: people stood reading them. */
    private var boards: List<Location>? = null
    private fun scoreboards(): List<Location> = boards ?: Scan.objects(3130, 3645, 3200, 3710, 0) { it.id == 28115 || it.id == 28116 }
        .map { it.location.transform(Random.nextInt(-1, 2), -2, 0) }.also { boards = it }
    /** the crater the next bot is made for */
    private var nextCrater = CraterType.LOW_LEVEL

    fun crater(p: Player): CraterType? = CRATERS.firstOrNull { it.zone.insideBorder(p.location) }

    override fun peopleAround() = people().any { ENTRANCES.insideBorder(it) || crater(it) != null }

    override fun newProfile(): BotProfile {
        if (bots.count { !it.retiring && role(it) != BhRole.CROWD } >= MinigameBots.count(key)) {
            val levels = HashMap(Levels.combat(Random.nextInt(15, 95), 12))
            return BotProfile(BhRole.CROWD.name + ":" + nextCrater.name, levels, Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.0, Competence.roll())
        }
        val role = ROLES.roll()
        // a combat level inside the crater's band: every other bot near the people it is for, the rest anywhere in the band;
        // and one in ten of the high crater maxed
        val place = bots.count { !it.retiring && role(it) != BhRole.CROWD && craterOf(it) == nextCrater }
        val want = if (place % 2 == 0) matched(nextCrater, place / 2) else null
        if (nextCrater == CraterType.HIGH_LEVEL && (want == Levels.MAXED || place % 10 == 9)) return BotProfile(role.name + ":" + nextCrater.name, Levels.maxed(), 7, 0.8, Competence.roll())
        val centre = want?.let { Levels.centreFor(it) }
            ?: when (nextCrater) { CraterType.LOW_LEVEL -> Random.nextInt(18, 42); CraterType.MID_LEVEL -> Random.nextInt(55, 78); else -> Random.nextInt(86, 99) }
        val levels = HashMap(Levels.combat(centre, if (want == null) 8 else 4))
        when (role) {
            BhRole.PURE -> { levels[Skills.DEFENCE] = Random.nextInt(1, 11); levels[Skills.STRENGTH] = Levels.around(centre + 15, 8) }
            BhRole.TANK -> levels[Skills.DEFENCE] = Levels.around(centre + 12, 6)
            else -> {}
        }
        val tier = Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)).coerceAtMost(when (nextCrater) { CraterType.LOW_LEVEL -> 3; CraterType.MID_LEVEL -> 5; else -> 7 })
        val aggression = when (role) { BhRole.PKER -> 1.0; BhRole.ROGUE -> 0.9; BhRole.PURE -> 0.8; BhRole.HUNTER -> 0.6; BhRole.TANK -> 0.4; else -> 0.2 }
        return BotProfile(role.name + ":" + nextCrater.name, levels, tier, aggression, Competence.roll())
    }

    /** The combat level each crater's bots keep to: what its entrance lets in. */
    private val BANDS = mapOf(CraterType.LOW_LEVEL to 3..55, CraterType.MID_LEVEL to 50..100, CraterType.HIGH_LEVEL to 95..Levels.MAXED)

    /** The people [crater] is for now: in it, or at the entrances with its levels. */
    private fun peopleFor(crater: CraterType) = people().filter { (ENTRANCES.insideBorder(it) || crater(it) != null) && band(it) == crater }
    private fun band(p: Player) = crater(p) ?: p.properties.currentCombatLevel.let { if (it >= 95) CraterType.HIGH_LEVEL else if (it > 55) CraterType.MID_LEVEL else CraterType.LOW_LEVEL }

    /** [Levels.matched] for the people of [crater], turned back at its band's ends; null with nobody there, or for a maxed place where none may enter. */
    private fun matched(crater: CraterType, place: Int): Int? {
        val band = BANDS.getValue(crater)
        val want = Levels.matched(peopleFor(crater), place) ?: return null
        return if (want in band) want else if (Levels.maxed(place)) null else if (want > band.last) band.last - (want - band.last) / 2 else band.first + (band.first - want) / 2
    }

    fun role(bot: MinigameBot) = BhRole.valueOf(bot.profile.role.substringBefore(':'))
    fun craterOf(bot: MinigameBot) = CraterType.valueOf(bot.profile.role.substringAfter(':'))

    override fun dress(bot: MinigameBot) {
        val food = when (role(bot)) { BhRole.TANK -> 10; BhRole.PURE -> 3; BhRole.CROWD -> 0; else -> 6 }
        // one in five a mage, one in four a ranger (and anyone whose Ranged leads), the rest melee
        val roll = Random.nextInt(100)
        val mage = roll < 20 && role(bot) != BhRole.TANK
        Gear.dress(bot.player, bot.profile.gearTier, ranged = !mage && (roll < 45 || bot.level(Skills.RANGE) > bot.level(Skills.ATTACK) + 5), helm = role(bot) != BhRole.PURE, food = food, mage = mage)
        if (role(bot) != BhRole.CROWD && role(bot) != BhRole.PICKER) Gear.swaps(bot)
        // a PKer's stack, never dropped, so the crater's wealth skull shows over it
        if (role(bot) == BhRole.PKER) bot.player.inventory.add(Item(COINS, Random.nextInt(120, 1500) * 1000))
    }

    override fun committed(bot: MinigameBot) = crater(bot.player) != null || bot.player.getExtension<BountyHunterActivity>(BountyHunterActivity::class.java) != null

    override fun organise() {
        // every crater keeps its share, so each is busy whenever someone walks in; the next bot is for the emptiest, and a
        // crater a person is in (or can enter, standing at the entrances) counts as emptier than it is, so it fills first
        val ps = people().filter { ENTRANCES.insideBorder(it) || crater(it) != null }
        nextCrater = CRATERS.minByOrNull { c -> bots.count { craterOf(it) == c && role(it) != BhRole.CROWD } - ps.count { band(it) == c } * 4 }!!
        for (b in bots) {
            val inside = crater(b.player) != null
            if (b.memory["inside"] == true && !inside) b.gamesPlayed++
            b.memory["inside"] = inside
            // died out there (respawned far away) or walked out: done
            if (!inside && !b.player.location.withinDistance(spawnArea.randomLoc, 60)) b.retiring = true
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        if (role(bot) == BhRole.CROWD) return crowd.think(bot, this, bots.filter { role(it) == BhRole.CROWD })
        if (Footwork.isAway(bot) && crater(p) != null) { Pvp.pray(bot, Pvp.target(bot)); return } // off to eat; it goes back in healed
        if (!bot.ready()) return
        if (Pvp.sustain(bot, *Gear.FOOD)) { bot.acted(); return }
        val activity = p.getExtension<BountyHunterActivity>(BountyHunterActivity::class.java)
        val inside = crater(p)
        if (inside == null) {
            if (bot.busy()) return
            // the warning screen: Continue
            if (p.interfaceManager.isOpened && p.interfaceManager.opened?.id == WARNING) { bot.clickButton(WARNING, CONTINUE); bot.acted(); return }
            if (activity != null) {
                // the waiting room: the crater lets the next arrival straight in, so a lone waiter steps out and tries again
                val since = bot.memory.getOrPut("waiting") { bot.now } as Int
                if (bot.now - since > 150) { Scan.nearest(p.location, 12, WAITING_EXIT)?.let { bot.interact(it, "exit") }; bot.memory.remove("waiting") }
                bot.acted(); return
            }
            if (bot.retiring) { bot.acted(); return }
            val type = craterOf(bot)
            val entrance = objectNear(p.location, 20, ENTRANCE_IDS.getValue(type))
            bot.task = "entering the ${type.name.lowercase().replace('_', ' ')} crater"
            if (entrance != null) bot.interact(entrance, "enter") else bot.walkTo(type.exitLocation)
            bot.acted()
            return
        }
        hunt(bot, activity, inside)
        bot.acted()
    }

    private fun hunt(bot: MinigameBot, activity: BountyHunterActivity?, crater: CraterType) {
        val p = bot.player
        val stay = bot.memory.getOrPut("leaveAt") { bot.now + Random.nextInt(300, 900) } as Int
        val food = Gear.FOOD.sumOf { p.inventory.getAmount(it) }
        if (((bot.now > stay || (food == 0 && bot.hp < bot.maxHp / 3)) && !bot.fighting()) || Pvp.beaten(bot, *Gear.FOOD)) {
            // out through the nearest exit
            val exit = objectNear(p.location, 15, EXIT_PORTAL)
            bot.task = "leaving the crater"
            if (exit != null) { bot.interact(exit, "exit"); return }
        }
        if (bot.busy() && !Route.travelling(bot) && !bot.fighting()) return
        if (bot.fumble()) return
        if (!bot.fighting() && (role(bot) == BhRole.PICKER || (role(bot) == BhRole.PKER && Random.nextInt(3) == 0))) {
            loot(p, crater)?.let { bot.pickUp(it); return }
        }
        val target = entry(activity, p)?.target?.takeIf { it.isActive && crater.zone.insideBorder(it.location) }
        val rogue = role(bot) == BhRole.ROGUE || role(bot) == BhRole.PKER || (role(bot) !in setOf(BhRole.HUNTER, BhRole.PICKER) && Random.nextDouble() < bot.profile.aggression / 3)
        // a PKer looks further and goes for the hurt; the rest take the nearest
        val near = RegionManager.getLocalPlayers(p.location, if (role(bot) == BhRole.PKER) 12 else 8).filter { it !== p && bot.canAttack(it) && fair(bot, it, target) }
        val nearby = if (rogue || target == null) (if (role(bot) == BhRole.PKER) near.minByOrNull { it.skills.lifepoints * 2 + it.location.getDistance(p.location) } else Pvp.choose(bot, near)) else null
        val victim = when {
            target != null && target.location.withinDistance(p.location, 10) && bot.canAttack(target) -> target
            nearby != null && (rogue || p.inCombat()) -> nearby
            else -> null
        }
        // prayers against whoever is on it (the crater is single combat: one at a time), by its skill
        Pvp.pray(bot, Pvp.attackers(bot, near).firstOrNull() ?: victim?.takeIf { it.properties.combatPulse.getVictim() === p })
        if (victim != null) {
            Pvp.engage(bot, victim)
            // from whoever is on it, not from a target it only chases
            if (victim.properties.combatPulse.getVictim() === p) Footwork.breakOff(bot, victim, *Gear.FOOD)
            return
        }
        if (bot.fighting()) return
        if (target != null) { bot.task = "hunting ${target.username}"; return Route.go(bot, target.location, 3) }
        bot.task = "roaming the crater"
        val z = crater.zone
        Route.go(bot, Location(Random.nextInt(z.southWestX + 30, z.northEastX - 30), Random.nextInt(z.southWestY + 30, z.northEastY - 30), 0), 4)
    }

    /** The crater's entry for [p]: who it hunts. The activity keeps them in a package-private map, read as it is. */
    @Suppress("UNCHECKED_CAST")
    private fun entry(activity: BountyHunterActivity?, p: Player): BountyEntry? {
        activity ?: return null
        val f = PLAYERS ?: return null
        return (f.get(activity) as? Map<Player, BountyEntry>)?.get(p)
    }
    private val PLAYERS = try { BountyHunterActivity::class.java.getDeclaredField("players").apply { isAccessible = true } } catch (e: Exception) { null }

    /** people within this many combat levels of a bot are fair game to it whoever they are */
    const val FAIR_LEVELS = 10

    /**
     * Whether [bot] may pick a fight with [other] (rule A2: no maxed bot farming a low level). Another bot always; a
     * person only if they are its assigned [target], have attacked it, or are within [FAIR_LEVELS] combat levels of it.
     * A skull says nothing here: the crater gives everyone one.
     */
    fun fair(bot: MinigameBot, other: Player, target: Player?): Boolean {
        if (other.isArtificial || other === target) return true
        val p = bot.player
        if (other.properties.combatPulse.getVictim() === p || p.impactHandler.playerImpactLog.containsKey(other.details.uid)) return true
        return Math.abs(other.properties.currentCombatLevel - p.properties.currentCombatLevel) <= FAIR_LEVELS
    }

    /** Something worth taking on the crater floor near [p]: what a dead bot left (not the bones), never a person's drop. */
    private fun loot(p: Player, crater: CraterType): GroundItem? = GroundItemManager.getItems().filter {
        it.isActive && it in BotLoot.botDrops && (!it.isPrivate || it.droppedBy(p)) && !it.definition.hasAction("bury") && crater.zone.insideBorder(it.location) && it.location.withinDistance(p.location, 10)
    }.minByOrNull { it.location.getDistance(p.location) }

    private fun objectNear(at: Location, r: Int, id: Int): Scenery? = Scan.nearest(at, r, id)
}

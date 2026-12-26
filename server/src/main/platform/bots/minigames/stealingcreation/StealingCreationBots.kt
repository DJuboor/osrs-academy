package platform.bots.minigames.stealingcreation

import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationLobby
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import core.tools.ticksPerMinute
import org.json.simple.JSONObject
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.Scan
import platform.bots.minigames.pick
import platform.relay.Passage
import platform.rl.Sc
import platform.rl.Seats
import kotlin.random.Random

/** The Stealing Creation roles: what a bot does with its twenty minutes. */
enum class ScRole {
    /** gathers the best clay its skills allow, shapes it into the items its skills make best, deposits */
    SKILLER,
    /** shapes clay into barriers, rings the good deposits its team works, and fights off raiders there */
    BARRIER,
    /** keeps the team's tables stocked: tools first, then weapons, armour and food, deposited one by one */
    SUPPLIER,
    /** the slow PKer: arms and armours itself fully (from the tables or the kiln), takes food, then hunts */
    COLLECTOR,
    /** the 1-item PKer: one weapon and a little food, then straight at the other team's gatherers */
    BLITZER,
    /** steals clay from the other team's gatherers out in the field, and carries the takings home */
    PICKPOCKET,
}

/**
 * Stealing Creation bots ([ScBrains] plays them, [ScCombat] fights for them). The camp: bots log in around the Head
 * mystic while a person is at the camp and keep both pens full (half the configured count each), so a game always
 * starts full; a person stepping up to a stile or into a pen takes a bot's place, and that bot climbs back out. The
 * pens' countdown is held while only bots wait. After a game the bots come out together, mill about the camp a while
 * (chat, emotes, the Rewards mystic) and climb back in.
 */
object StealingCreationBots : PopulationController("sc") {
    /** the yard between the pens' fences (x 3131 and 3139 are inside them: a bot logged in there walked into a pen unclimbed, gear and all) */
    override val spawnArea = ZoneBorders(3133, 3613, 3137, 3631)
    /** the camp, pens included: a person here is "around" */
    private val CAMP = ZoneBorders(3115, 3605, 3155, 3645)

    /** Role weights: a team of ten is about three skillers, two suppliers, a builder, a pickpocket and three PKers. */
    val ROLES = RoleMix(listOf(ScRole.SKILLER to 28, ScRole.SUPPLIER to 16, ScRole.BARRIER to 14, ScRole.COLLECTOR to 14, ScRole.BLITZER to 16, ScRole.PICKPOCKET to 12))

    /** The roles a team is filled with, first to last; the two teams differ in their fifth and sixth so a five-a-side game has every role. */
    private val ORDER = mapOf(
        StealingCreationGame.Team.BLUE to listOf(ScRole.SKILLER, ScRole.SUPPLIER, ScRole.BLITZER, ScRole.BARRIER, ScRole.COLLECTOR, ScRole.PICKPOCKET, ScRole.SKILLER, ScRole.BLITZER, ScRole.SUPPLIER, ScRole.SKILLER),
        StealingCreationGame.Team.RED to listOf(ScRole.SKILLER, ScRole.SUPPLIER, ScRole.COLLECTOR, ScRole.BARRIER, ScRole.PICKPOCKET, ScRole.BLITZER, ScRole.SKILLER, ScRole.BLITZER, ScRole.SUPPLIER, ScRole.SKILLER))

    /** Skill bands: the centre of a bot's levels, by share of the population: most players in 2009's games were high-levelled. */
    val BANDS = listOf(35 to 12, 55 to 23, 75 to 33, 92 to 32)

    /** Combat styles, by share: melee, ranged, and magic (ancients for most mages who can cast them). */
    val STYLES = RoleMix(listOf(ScStyle.MELEE to 45, ScStyle.RANGED to 25, ScStyle.MAGIC to 30))

    private val GATHER = intArrayOf(Skills.MINING, Skills.WOODCUTTING, Skills.FISHING, Skills.HUNTER)
    private val MAKE = intArrayOf(Skills.SMITHING, Skills.CRAFTING, Skills.FLETCHING, Skills.COOKING, Skills.RUNECRAFTING, Skills.HERBLORE)

    /**
     * The pens' worth, and a crowd of a third as many again who mill about the camp, chat, trade and take a free place.
     * While a person waits in a pen the bots away in a game don't count, so a second game fills as the first did.
     */
    override fun population() = MinigameBots.count(key).let { it + it / 3 } +
        if (penPeople.isNotEmpty()) bots.count { StealingCreationGame.of(it.player) != null } else 0

    override fun peopleAround() = people().any { CAMP.insideBorder(it) || StealingCreationGame.of(it) != null }

    override fun newProfile(): BotProfile = profile(ROLES.next(bots.map { role(it) }), STYLES.next(bots.map { ScCombat.style(it) }))

    fun profile(role: ScRole, style: ScStyle = STYLES.roll()): BotProfile = profile(role, style, pick(BANDS) { it.second }.first.let { Triple(it, it, it) })

    /** A [role]'s bot of [style], its gathering, making and fighting skills about the three [centres]. */
    private fun profile(role: ScRole, style: ScStyle, centres: Triple<Int, Int, Int>): BotProfile {
        val (gather, make, fight) = centres
        val levels = HashMap<Int, Int>()
        val (gatherBoost, makeBoost, combatBoost) = when (role) {
            ScRole.SKILLER -> Triple(10, 5, -8)
            ScRole.SUPPLIER -> Triple(0, 12, -5)
            ScRole.BARRIER -> Triple(0, 0, 5)
            ScRole.COLLECTOR -> Triple(-5, 5, 12)
            ScRole.BLITZER -> Triple(-15, -10, 12)
            ScRole.PICKPOCKET -> Triple(0, -5, 0)
        }
        for (s in GATHER) levels[s] = Levels.around(gather + gatherBoost, 15)
        for (s in MAKE) levels[s] = Levels.around(make + makeBoost, 15)
        levels[Skills.CONSTRUCTION] = Levels.around(make + if (role == ScRole.BARRIER) 15 else -5, 15)
        levels[Skills.THIEVING] = Levels.around(gather + if (role == ScRole.PICKPOCKET) 25 else -5, 12)
        levels[Skills.SUMMONING] = Levels.around(make - 10, 15)
        levels.putAll(Levels.combat(fight + combatBoost, 10))
        // the style's own skills lead and the others trail, as accounts were built
        fun shift(s: Int, by: Int) { levels[s] = (levels.getValue(s) + by).coerceIn(1, 99) }
        when (style) {
            ScStyle.MELEE -> { shift(Skills.ATTACK, 8); shift(Skills.STRENGTH, 10); shift(Skills.RANGE, -20); shift(Skills.MAGIC, -15) }
            ScStyle.RANGED -> { shift(Skills.RANGE, 14); shift(Skills.ATTACK, -20); shift(Skills.STRENGTH, -20); shift(Skills.MAGIC, -15) }
            ScStyle.MAGIC -> { shift(Skills.MAGIC, 14); shift(Skills.ATTACK, -20); shift(Skills.STRENGTH, -20); shift(Skills.RANGE, -20) }
        }
        val aggression = when (role) { ScRole.BLITZER -> 0.9; ScRole.COLLECTOR -> 0.8; ScRole.BARRIER -> 0.55; ScRole.SUPPLIER -> 0.3; ScRole.SKILLER -> 0.2; ScRole.PICKPOCKET -> 0.15 }
        return BotProfile(role.name, levels, 0, (aggression + Random.nextDouble(-0.1, 0.1)).coerceIn(0.0, 1.0), Competence.roll())
    }

    // ---- the level of the people in the game --------------------------------------------------------------------------

    /**
     * As a game with people in it begins, its bots become the match of those people ([Levels.matched]): the first of a role
     * on each team is built around the same person at the same combat level and plays as well, and so on down the roles, so
     * neither team is the stronger (paired by their order in teams of nine and ten, a maxed fighter met a maxed pickpocket); and their gathering and making skills are about that person's own, so the clay a team
     * works and the kit it makes are of the classes that person can use. A full team has one maxed player, on both sides
     * alike, a gatherer, who works the best clay there is. It happens as the teams land in their bases. A game of bots alone keeps
     * its own mix.
     */
    private fun fit(game: StealingCreationGame) {
        val people = game.teams.keys.filter { isPerson(it) }.sortedBy { it.properties.currentCombatLevel }
        if (people.isEmpty()) return
        // each team's bots by role and which of that role they are; the pairs stand first, so both teams run down the same places
        val teams = StealingCreationGame.Team.values().map { team ->
            bots.filter { game.teamOf(it.player) == team && !member(it) }.groupBy { role(it) }.flatMap { (r, of) -> of.mapIndexed { i, b -> (r to i) to b } }.toMap()
        }
        val places = teams.flatMap { it.keys }.distinct().sortedWith(compareBy({ k -> teams.any { k !in it } }, { it.first }, { it.second }))
        val top = if (teams.minOf { it.size } < FULL) -1 else places.indexOfLast { k -> k.first == ScRole.SKILLER && teams.all { k in it } }
        val able = HashMap<Int, Competence>()
        for (mine in teams) for ((place, key) in places.withIndex()) {
            val b = mine[key] ?: continue
            val person = people[place % people.size]
            fun about(skills: IntArray) = skills.map { person.skills.getStaticLevel(it) }.let { (it.average() + it.maxOrNull()!!) / 2 }.toInt()
            val combat = if (place == top) Levels.MAXED else Levels.matched(people, if (Levels.maxed(place)) place + 1 else place)!!
            val style = ScCombat.style(b)
            val made = if (place == top) maxed(role(b), style)
                else profile(role(b), style, Triple(about(GATHER), about(MAKE), Levels.centreFor(combat))).let { it.copy(levels = Levels.tuned(it.levels, combat - it.levels.getValue(Skills.SUMMONING) / 8)) }
            b.profile = made.copy(competence = able.getOrPut(place) { Competence.roll(place == top) })
            b.applyLevels()
            bookOf(b)
            b.memory["fitted"] = true
        }
    }

    /** bots a team has when it is full enough for a maxed player among them */
    private const val FULL = 9

    /** 99 in everything, but for the hair that makes an archer or a mage of it ([ScCombat.style]). */
    private fun maxed(role: ScRole, style: ScStyle): BotProfile = profile(role, style).let { p ->
        p.copy(levels = p.levels.mapValues { (s, _) -> if (style != ScStyle.MELEE && s in setOf(Skills.ATTACK, Skills.STRENGTH) || style == ScStyle.MAGIC && s == Skills.RANGE) 98 else 99 })
    }

    fun role(bot: MinigameBot) = ScRole.valueOf(bot.profile.role)

    /** A mage who can cast the ancients has learnt them (most had, by 2009); the book is the bot's for its whole stay. */
    override fun dress(bot: MinigameBot) {
        bookOf(bot)
        wearOwnGear(bot)
    }

    private fun bookOf(bot: MinigameBot) = bot.player.spellBookManager.setSpellBook(
        if (ScCombat.style(bot) == ScStyle.MAGIC && bot.level(Skills.MAGIC) >= 58 && Random.nextInt(10) < 7) SpellBookManager.SpellBook.ANCIENT else SpellBookManager.SpellBook.MODERN)

    /** About the camp a bot wears its account's own gear (it goes in the deposit box before the stile, as the arena asks). */
    private fun wearOwnGear(bot: MinigameBot) {
        val def = bot.level(Skills.DEFENCE)
        when (ScCombat.style(bot)) {
            ScStyle.MELEE -> Gear.dress(bot.player, Levels.tierFor(bot.level(Skills.ATTACK), def))
            ScStyle.RANGED -> Gear.dress(bot.player, Levels.tierFor(bot.level(Skills.RANGE), def), ranged = true)
            ScStyle.MAGIC -> Gear.dress(bot.player, Levels.tierFor(bot.level(Skills.MAGIC), def), mage = true, runes = false)
        }
    }

    // ---- the camp ---------------------------------------------------------------------------------------------------

    private val penPeople get() = (StealingCreationLobby.blue + StealingCreationLobby.red).filter { isPerson(it) }

    private fun inPen(bot: MinigameBot) = bot.player in StealingCreationLobby.blue || bot.player in StealingCreationLobby.red

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        if (StealingCreationGame.of(p) != null) return true
        // a Group Finder group's member keeps its place while the group lasts: retired after its games, it left the
        // group between two of them (r41-sc-live's first run)
        if (grouped(bot)) return true
        if ((bot.memory["campUntil"] as? Int ?: 0) > now) return true
        return inPen(bot) && penPeople.isNotEmpty()
    }

    override fun inGame(bot: MinigameBot) = StealingCreationGame.of(bot.player) != null

    /** A bot leaving for good climbs out of its pen first, as a person would. */
    override fun readyToLeave(bot: MinigameBot) = !inPen(bot)

    override fun organise() {
        for (game in bots.filter { it.memory["inGame"] != true }.mapNotNull { StealingCreationGame.of(it.player) }.toSet()) if (game.active) fit(game)
        for (b in bots) {
            val game = StealingCreationGame.of(b.player)
            if (game != null) {
                val team = game.teamOf(b.player)
                if (team != null) b.memory["lead"] = game.teamScore(team) - game.teamScore(ScBrains.other(team))
            } else if (b.memory["inGame"] == true) afterGame(b)
            b.memory["inGame"] = game != null
        }
        // a Group Finder group plays as one team: its bots go to the pen its people wait in, ahead of the crowd
        val pinned = bots.filter { !it.retiring && StealingCreationGame.of(it.player) == null }.mapNotNull { b -> groupSide(b)?.let { b to it } }.toMap()
        for ((b, t) in pinned) b.side = t
        // who goes into which pen: the pens are kept full while anyone is about, people first
        val wanted = if (bots.isEmpty()) emptyMap() else botsWanted(peopleBySide(), ((MinigameBots.count(key) + 1) / 2).coerceAtMost(StealingCreation.MAX_TEAM - 1), StealingCreation.MAX_TEAM) // a place always free: a person never meets "That team is full"
        for ((team, n) in wanted) {
            val pen = if (team == StealingCreationGame.Team.BLUE) StealingCreationLobby.blue else StealingCreationLobby.red
            val mine = bots.filter { it.side == team && StealingCreationGame.of(it.player) == null }
            val order = ORDER.getValue(team)
            val roles = (0 until n).map { order[it % order.size] }
            // a group's bot waits for its people's pen: never drafted by the crowd's fill
            fun free() = bots.filter { it.side == null && !it.retiring && StealingCreationGame.of(it.player) == null && (it.memory["campUntil"] as? Int ?: 0) <= now && !grouped(it) }
            if (mine.size < n) {
                for (i in mine.size until n) {
                    val free = free()
                    val b = free.firstOrNull { role(it) == roles[i] } ?: free.firstOrNull() ?: break
                    b.side = team
                }
            } else if (mine.size > n) {
                // a role the team has more of than its order calls for steps out first (a person taking a place sent out
                // its fighter, and the gatherers left met two PKers all game); then the newest arrivals: those still on
                // their way, then the last into the pen
                val spare = surplus(mine, roles)
                val newest = (mine.filter { it.player !in pen } + mine.filter { it.player in pen }.reversed()).filter { it !in pinned }
                newest.sortedBy { it !in spare }.take(mine.size - n).forEach { it.side = null }
            } else {
                // pens filled by whoever came first put the gatherers on one side and the fighters on the other (in twelve
                // games of twelve blue had no collector or builder, red every fighter): a role its order calls for that it
                // lacks takes the place of one it has too many of, from the bots free about the camp
                val spare = surplus(mine, roles).filter { it !in pinned }.toMutableList()
                for (want in roles.groupingBy { it }.eachCount().flatMap { (r, k) -> List((k - mine.count { role(it) == r }).coerceAtLeast(0)) { r } }) {
                    val b = free().firstOrNull { role(it) == want } ?: continue
                    val out = spare.removeFirstOrNull() ?: break
                    out.side = null; b.side = team
                }
            }
        }
        // only bots waiting: the countdown is held, so they never start a game among themselves
        if (penPeople.isEmpty() && StealingCreationLobby.countdown > 0) StealingCreationLobby.countdown = StealingCreation.WAIT_MINUTES * ticksPerMinute
        // and a game never starts short: while bots given a side are still on their way over the stiles, the last ten
        // seconds of the countdown wait for them
        val hold = 10 * core.tools.ticksPerSecond
        if (StealingCreationLobby.countdown in 1 until hold && bots.any { it.side != null && !inPen(it) && StealingCreationGame.of(it.player) == null }) StealingCreationLobby.countdown = hold
    }

    /** The bots of a team beyond what [roles] calls for of their role. */
    private fun surplus(team: List<MinigameBot>, roles: List<ScRole>): List<MinigameBot> =
        team.groupBy { role(it) }.flatMap { (r, of) -> of.drop(roles.count { it == r }) }

    // ---- the Group Finder's members ---------------------------------------------------------------------------------

    private fun grouped(bot: MinigameBot) = content.system.groupfinder.GroupFinder.groupOf(bot.player) != null

    /** The team a group's bot plays for: the pen its group's people wait in; null out of a group or while none waits. */
    private fun groupSide(bot: MinigameBot): StealingCreationGame.Team? {
        val people = content.system.groupfinder.GroupFinder.groupOf(bot.player)?.members?.mapNotNull { it.player }?.filter { isPerson(it) } ?: return null
        return when {
            people.any { it in StealingCreationLobby.blue } -> StealingCreationGame.Team.BLUE
            people.any { it in StealingCreationLobby.red } -> StealingCreationGame.Team.RED
            else -> null
        }
    }

    /** Whether [bot] holds an RL place in a Group Finder group: it plays the whole game by its policy (Seats.play). */
    fun member(bot: MinigameBot) = content.system.groupfinder.GroupFinder.groupOf(bot.player)?.member(bot.player)?.kind == content.system.groupfinder.GroupFinder.Kind.RL

    /** An RL member's role (platform.rl.Sc.ROLES' index), from its own: a skiller the gatherer of its best gathering skill,
     *  a supplier the crafter, a barrier builder the builder, both PKers the fighter, a pickpocket the thief. */
    fun rlRole(bot: MinigameBot): Int = Sc.ROLES.index(when (role(bot)) {
        ScRole.SKILLER -> listOf("miner", "woodcutter", "fisher", "hunter")[GATHER.indices.maxByOrNull { bot.profile.levels[GATHER[it]] ?: 1 }!!]
        ScRole.SUPPLIER -> "crafter"
        ScRole.BARRIER -> "builder"
        ScRole.COLLECTOR, ScRole.BLITZER -> "fighter"
        ScRole.PICKPOCKET -> "thief"
    })

    /** An RL member kitted as the game kits a player in its role (Sc.ROLES): nothing carried in (the stile and the game
     *  take it all), its levels its role's; its own come back after the game. */
    fun kit(bot: MinigameBot) {
        val p = bot.player
        for ((name, lv) in Sc.ROLES.roles[rlRole(bot)].kit.stats) {
            val s = Skills.SKILL_NAME.indexOf(name).takeIf { it >= 0 } ?: continue
            p.skills.setStaticLevel(s, lv); p.skills.setLevel(s, lv)
        }
        p.skills.updateCombatLevel()
        p.appearance.sync()
    }

    /** A game's end (StealingCreationGame.end, its teams still standing): each RL member's tally, its team's score and the
     *  other's to the seats' live check (Seats.result: data/logs/rl-seats.jsonl, the live log's end). */
    fun ended(game: StealingCreationGame) {
        for (b in bots) {
            if (b.memory["rl"] != true) continue
            val team = game.teamOf(b.player) ?: continue
            val t = game.tally[b.player] ?: IntArray(4)
            val mine = game.teamScore(team); val theirs = game.teamScore(ScBrains.other(team))
            Seats.result(key, b, Sc.SPACE, linkedMapOf("sc_game" to game.id, "role" to Sc.ROLES.roles[rlRole(b)].name, "team" to team.label,
                "gathered" to t[0], "deposited" to t[1], "made" to t[2], "kills" to t[3], "score" to game.score(b.player),
                "team_score" to mine, "other_score" to theirs, "won" to (mine > theirs), "team_players" to game.teams.count { it.value == team },
                "other_players" to game.teams.count { it.value != team }, "ticks" to game.length - game.ticksLeft))
        }
    }

    /** People in each pen, and a person standing at a stile counts for its side: a bot makes room before they climb. */
    private fun peopleBySide(): Map<StealingCreationGame.Team, Int> {
        val out = HashMap<StealingCreationGame.Team, Int>()
        for (team in StealingCreationGame.Team.values()) {
            val pen = if (team == StealingCreationGame.Team.BLUE) StealingCreationLobby.blue else StealingCreationLobby.red
            val stiles = stiles().filter { (it.id in StealingCreation.WEST_STILES) == (team == StealingCreationGame.Team.BLUE) }
            val atStile = people().count { p -> p !in StealingCreationLobby.blue && p !in StealingCreationLobby.red && stiles.any { s -> p.location.withinDistance(approach(s, inward = true), 2) } }
            out[team] = pen.count { isPerson(it) } + atStile
        }
        return out
    }

    /** Its own kit back on, as it was before the stile (one that came in bare dresses as a new arrival does). */
    private fun ownKit(b: MinigameBot) { if (!StealingCreation.restoreOwnKit(b.player) && b.player.equipment.isEmpty) wearOwnGear(b) }

    /** At an update the kit held for it goes along. */
    override fun remember(bot: MinigameBot, o: JSONObject) {
        o["kit"] = bot.player.getAttribute<Pair<List<Item?>, List<Item?>>>(StealingCreation.OWN_KIT, null)?.toList()?.map { items -> items.map { Passage.text(it) } }
    }
    @Suppress("UNCHECKED_CAST")
    override fun recall(bot: MinigameBot, o: JSONObject) {
        val kit = (o["kit"] as? List<List<String?>>)?.map { items -> items.map { t -> t?.let { Passage.value(it) } as Item? } }
        if (kit == null) bot.player.removeAttribute(StealingCreation.OWN_KIT) else bot.player.setAttribute(StealingCreation.OWN_KIT, kit[0] to kit[1])
    }

    /** Back from a game: a word, an emote, then a while about the camp before queueing again (or logging out). */
    private fun afterGame(b: MinigameBot) {
        b.gamesPlayed++
        Pvp.forget(b)
        val lead = b.memory["lead"] as? Int ?: 0
        if (b.memory["rl"] == true) b.applyLevels() // an RL member's own levels back after its role's
        // the kit it stored is for the levels it had before it was fitted to the game's people
        if (b.memory["fitted"] == true) { b.player.removeAttribute(StealingCreation.OWN_KIT); b.player.equipment.clear(); b.player.inventory.clear() }
        b.memory.clear()
        b.side = null
        ownKit(b)
        b.memory["campUntil"] = now + Random.nextInt(20, 90)
        b.memory["won"] = lead > 0
        b.acted(Random.nextInt(1, 8))
        when (Random.nextInt(6)) {
            0, 1 -> b.memory["say"] = (if (lead > 0) WON else LOST).random()
            2 -> b.memory["say"] = listOf("gg", "gg wp", "ggs", "gf").random()
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val game = StealingCreationGame.of(p)
        if (game != null) { if (game.active) ScBrains.play(bot, game); return }
        // the camp's crowd trades as every crowd does (A-5); a bot given a side stores its pack in the chest at the stile
        if (bot.side == null && p !in StealingCreationLobby.blue && p !in StealingCreationLobby.red) {
            platform.bots.BotTrade.enlist(bot)
            if (platform.bots.BotTrade.think(bot)) { bot.acted(); return }
        }
        if (!bot.ready() || bot.busy()) return
        bot.closeInterfaces()
        (bot.memory.remove("say") as? String)?.let { bot.say(it); bot.acted(); return }
        val inBlue = p in StealingCreationLobby.blue; val inRed = p in StealingCreationLobby.red
        val wantBlue = bot.side == StealingCreationGame.Team.BLUE; val wantRed = bot.side == StealingCreationGame.Team.RED
        when {
            (inBlue && !wantBlue) || (inRed && !wantRed) -> { bot.task = "leaving the pen"; climb(bot, inBlue, inward = false) }
            (wantBlue && !inBlue) || (wantRed && !inRed) -> {
                StealingCreation.stripArenaItems(p) // (nothing of the last game's comes back to the stile with it)
                StealingCreation.storeOwnItems(p) // its kit into the chest, as the stile asks; back on after the game
                bot.task = "joining ${if (wantBlue) "blue" else "red"}"
                climb(bot, wantBlue, inward = true)
            }
            inBlue || inRed -> { bot.task = "waiting in the ${if (inBlue) "blue" else "red"} pen"; if (!socialise(bot, PEN_LINES)) wander(bot, listOf(penArea(p.location))) }
            bot.retiring -> { ownKit(bot); bot.task = "heading off"; bot.idleAround(StealingCreation.CAMP_EXIT.transform(0, 6, 0), 4) }
            else -> camp(bot)
        }
        bot.acted()
    }

    /**
     * About the camp, as its 2009 crowd was: walking between the chest, the mystics, the portal, the pens' fences and
     * the lanes round the huts, a cheer or a groan after a game, a word, an emote, a trade with someone nearby, a trip
     * to the chest or to the Rewards mystic.
     */
    private fun camp(bot: MinigameBot) {
        val p = bot.player
        bot.task = "about the camp"
        ownKit(bot) // out of a pen without a game: its kit back on
        val won = bot.memory.remove("won") as? Boolean
        if (won != null && Random.nextInt(3) == 0) { (if (won) WIN_EMOTES else LOSS_EMOTES).random().play(p); return }
        p.settings.isRunToggled = false
        (bot.memory["errand"] as? String)?.let { if (errand(bot, it)) return }
        if (socialise(bot, CAMP_LINES)) return
        // an errand or a trade now and then (a minute or two apart): one every few decisions walks the crowd to and fro
        when (Random.nextInt(60)) {
            0 -> { bot.memory["errand"] = "chest"; return }
            1 -> { bot.memory["errand"] = "rewards"; return }
            2, 3, 4 -> if (trade(bot)) return
        }
        wander(bot, CAMP_SPOTS)
    }

    /** One step of an errand: to the bank chest (a look in it) or the Rewards mystic (a look at what points buy). True while it lasts. */
    private fun errand(bot: MinigameBot, what: String): Boolean {
        val p = bot.player
        val (at, face) = when (what) {
            "chest" -> CHEST.transform(-1, Random.nextInt(-1, 2), 0) to CHEST
            else -> (core.game.world.map.RegionManager.getLocalNPCs(p.location, 24).firstOrNull { it.id == StealingCreation.REWARDS_MYSTIC }?.location ?: run { bot.memory.remove("errand"); return false })
                .let { it.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0) to it }
        }
        if (!bot.near(face, 2)) { bot.task = "going to the ${if (what == "chest") "bank chest" else "Rewards mystic"}"; bot.walkTo(at); return true }
        bot.memory.remove("errand")
        p.faceLocation(face)
        if (what == "chest") { bot.task = "at the bank chest"; p.animate(core.game.world.update.flag.context.Animation(832)) }
        else { bot.task = "looking at the rewards"; if (Random.nextBoolean()) bot.say(REWARD_LINES.random()) }
        bot.acted(Random.nextInt(4, 12))
        return true
    }

    /** A trade with another of the crowd close by: up to them, a word each, the pair facing a while. False if no one is near. */
    private fun trade(bot: MinigameBot): Boolean {
        val p = bot.player
        val other = bots.firstOrNull { it !== bot && it.side == null && StealingCreationGame.of(it.player) == null && !inPen(it) && it.player.location.withinDistance(p.location, 8) } ?: return false
        bot.task = "trading with ${other.name}"
        bot.walkTo(other.player.location.transform(Random.nextInt(-1, 2), Random.nextInt(-1, 2), 0))
        p.face(other.player); other.player.face(p)
        bot.say(TRADE_ASKS.random())
        other.memory["say"] = TRADE_REPLIES.random()
        other.acted(Random.nextInt(2, 5))
        bot.acted(Random.nextInt(6, 14))
        return true
    }

    /** Walks to a spot in one of [areas] and stands about it a while (a minute or so) before picking the next one, so a
     *  crowd spreads over them and stands as a crowd does. */
    private fun wander(bot: MinigameBot, areas: List<ZoneBorders>) {
        val spot = (bot.memory["spot"] as? Location)?.takeIf { s -> areas.any { it.insideBorder(s) } }
        if (spot == null || (bot.near(spot, 1) && Random.nextInt(30) == 0)) { bot.memory["spot"] = areas.random().randomWalkableLoc; return }
        if (!bot.near(spot, 1)) bot.walkTo(spot)
    }

    /** The part of a pen the bot stands in: the west pen is split in two by a fence (a stile each), the east pen is one. */
    private fun penArea(at: Location): ZoneBorders = when {
        StealingCreation.EAST_PEN.insideBorder(at) -> StealingCreation.EAST_PEN
        at.y < 3624 -> ZoneBorders(3125, 3618, 3130, 3623)
        else -> ZoneBorders(3125, 3625, 3130, 3630)
    }

    /** Now and then a line or an emote, as people pass the time; true if it did one. */
    private fun socialise(bot: MinigameBot, lines: List<String>): Boolean {
        when (Random.nextInt(24)) {
            0 -> bot.say(lines.random())
            1 -> IDLE_EMOTES.random().play(bot.player)
            else -> return false
        }
        return true
    }

    /**
     * Climbs the west (blue) or east (red) stile, into the pen or out of it: walks up to the tile beside it (running
     * only while far off), stands, and climbs once it has stopped, never mid-stride.
     */
    private fun climb(bot: MinigameBot, west: Boolean, inward: Boolean) {
        val p = bot.player
        val ids = if (west) StealingCreation.WEST_STILES else StealingCreation.EAST_STILES
        // inward a bot keeps to a stile of its own picking (both are used); outward it takes the one its part of the pen has
        val mine = stiles().filter { it.id in ids }
        val stile = (if (inward) mine.firstOrNull { it.location == bot.memory["stile"] } ?: mine.randomOrNull()?.also { bot.memory["stile"] = it.location }
            else mine.minByOrNull { it.location.getDistance(p.location) }) ?: return
        val spot = approach(stile, inward)
        // up to the stile from wherever it stands (running only while far off), then the climb: the click walks the last
        // steps itself. Nobody waits for the step to be free: players stand on one tile, and a bot that waited for an empty
        // one never got in while the yard's crowd stood about it.
        if (!bot.near(spot, 4)) {
            p.settings.isRunToggled = !bot.near(spot, 8)
            bot.walkTo(spot.transform(0, Random.nextInt(-1, 2), 0))
            return
        }
        // a moment's pause there, so a team files over the stile and doesn't cross as one
        if (Random.nextInt(3) != 0) { p.faceLocation(stile.location); return }
        bot.memory.remove("stile"); bot.memory.remove("spot")
        bot.interact(stile, "climb-over")
    }

    /** The tile beside [stile] a climb starts from: outside the pen to climb in, inside it to climb out (the stile is two tiles wide). */
    private fun approach(stile: Scenery, inward: Boolean): Location {
        val west = stile.id in StealingCreation.WEST_STILES
        val inside = if (west) stile.location.x - 1 else stile.location.x + 2
        val outside = if (west) stile.location.x + 2 else stile.location.x - 1
        return Location(if (inward) outside else inside, stile.location.y, 0)
    }

    private var stileCache: List<Scenery>? = null
    private fun stiles(): List<Scenery> = stileCache ?: Scan.objects(3120, 3612, 3150, 3636, 0) { it.id in StealingCreation.WEST_STILES || it.id in StealingCreation.EAST_STILES }
        .also { if (it.isNotEmpty()) stileCache = it }

    /** the camp's bank chest (object_overrides.json), in the east pen's fence line by the stile */
    private val CHEST = Location(3138, 3628, 0)
    /** where the crowd stands about, inside the camp's outer fence: the yard between the pens (the chest, the Head mystic,
     *  the portal) twice over, the strip south of the pens, the lanes either side, the strip by the west hut, the north lane */
    private val CAMP_SPOTS = listOf(
        ZoneBorders(3133, 3613, 3137, 3631), ZoneBorders(3133, 3613, 3137, 3631), ZoneBorders(3133, 3632, 3137, 3640),
        ZoneBorders(3120, 3613, 3148, 3615), ZoneBorders(3120, 3616, 3122, 3639), ZoneBorders(3148, 3616, 3148, 3639),
        ZoneBorders(3120, 3632, 3132, 3633), ZoneBorders(3120, 3640, 3148, 3640))
    private val TRADE_ASKS = listOf("trade?", "wanna team next game?", "trade me", "swap teams?", "same team again?", "u going blue?")
    private val TRADE_REPLIES = listOf("sure", "no ty", "ok", "how much", "lol no", "1 sec", "k", "maybe")
    private val REWARD_LINES = listOf("need 4 more points", "proto tool time", "is the morphic armour any good", "saving for the volatile tool", "how many points for the staff")

    private val WON = listOf("gg ez", "gg", "too easy", "gg wp", "ty all", "nice team", "gg blues and reds lol")
    private val LOST = listOf("gg", "rip", "close one", "unlucky", "they had more mages", "ffs", "gg next one")
    private val PEN_LINES = listOf("come on start", "gl all", "gl", "lets go", "need more", "anyone want to team", "who's maging", "pk the skillers", "dont let them get class 5", "brb", "lol", "how long", "ancients pls", "wc lvl?", "ty")
    private val CAMP_LINES = listOf("again?", "one more", "how many points u get", "nearly got the proto tool", "lol", "who was that mage", "brb food", "ok", "same teams?", "go again")
    private val WIN_EMOTES = listOf(Emotes.CHEER, Emotes.JUMP_FOR_JOY, Emotes.DANCE, Emotes.LAUGH)
    private val LOSS_EMOTES = listOf(Emotes.ANGRY, Emotes.NO, Emotes.SHRUG, Emotes.YAWN)
    private val IDLE_EMOTES = listOf(Emotes.WAVE, Emotes.DANCE, Emotes.THINK, Emotes.YAWN, Emotes.SHRUG, Emotes.BECKON, Emotes.LAUGH, Emotes.CHEER)
}

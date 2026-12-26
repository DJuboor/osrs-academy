package platform.bots.minigames.duel

import content.minigame.duel.DuelArenaActivity
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.ChatMessage
import platform.bots.minigames.Arms
import platform.bots.minigames.BotBudget
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.RoleMix
import platform.bots.minigames.Route
import platform.bots.minigames.pick
import kotlin.random.Random

/** Duel Arena styles. */
enum class DuelRole {
    /** an ordinary main: matched attack, strength and defence */
    MAIN,
    /** one defence, big strength */
    PURE,
    /** defence first, lots of food */
    TANK,
    /** a bow and arrows */
    RANGER,
    /** a staff and runes: the RL environment's scripted opponents only ([platform.rl.Scripted]); the crowd draws none ([DuelArenaBots.ROLES]) */
    MAGE,
}

/**
 * The Duel Arena crowd of a busy 2009 world. While a person is at the arena or in Al Kharid, a few dozen bots log in
 * (some at the Al Kharid bank, walking over): they stand about the lobby, advertise stakes, boxing and trades in public
 * chat, run to the bank to top up their coins and food, watch fights from the walkways between the arenas, and challenge
 * each other at close combat levels, friendly or staked, under a rule set both can fight with. They accept a person's
 * challenge, friendly or staked (matching the person's stake with their own coins), and now and then challenge a person
 * near their level. The duel itself is [DuelFight]. A bot logs out after a few duels or a spell of standing about, and
 * the whole crowd logs out a few minutes after the last person leaves. Half the crowd is of the levels of the people who
 * are there, a bell curve about them with a maxed duellist in it ([Levels.matched]); the rest are the arena's own mix.
 *
 * Money (rule E9: staking is real, and it is not a fountain). A bot's purse is [purseFor]: 5k to 2M by combat level.
 * The crowd's first fill arrives with its purses; after that every coin a bot is given, a newcomer's purse or a top-up
 * at the bank, is drawn from [BotBudget.DUEL] (10M an hour for all of them together), and a bot that logs out hands
 * its coins back to it. With the hour's budget spent a bot stakes what it has left, or says it is broke. A bot that
 * has lost [STREAK] stakes running to one person will not stake against them for [SULK_MINUTES] minutes.
 */
object DuelArenaBots : PopulationController("duel") {
    /** where people stand about between duels (the arena's respawn ground) */
    private val LOBBY = ZoneBorders(3357, 3264, 3376, 3278)
    /** in front of the Al Kharid bank's booths */
    private val BANK = ZoneBorders(3269, 3164, 3271, 3170)
    /** the activity's own area: lobby, arenas and the walkways between */
    private val ARENA = ZoneBorders(3325, 3201, 3396, 3280)
    /** where a person counts as near enough to want a crowd: the arena and Al Kharid */
    private val NEAR = ZoneBorders(3260, 3140, 3400, 3290)
    /** the crowd size when `minigame_bots_duel` is not set */
    const val CROWD = 36
    /** bot duels running at once, at most: the rest of the crowd stays in the lobby */
    private const val MAX_BOT_DUELS = 7

    // a fresh bot logs in at the lobby, or (once there is a crowd) now and then at the bank and walks over
    override val spawnArea: ZoneBorders get() = if (bots.size >= 8 && Random.nextInt(5) == 0) BANK else LOBBY

    val ROLES = RoleMix(listOf(DuelRole.MAIN to 45, DuelRole.PURE to 20, DuelRole.TANK to 15, DuelRole.RANGER to 20))
    val BANDS = listOf(30 to 20, 55 to 30, 75 to 30, 95 to 20)

    /** ticks between bots leaving to make room for one of a person's level */
    private const val MAKE_ROOM = 20

    private var nextBotDuel = 0
    private var nextPersonChallenge = 600
    private var nextChat = 0
    private val personCooldown = HashMap<String, Int>()

    override fun peopleAround() = people().any { NEAR.insideBorder(it) }

    override fun population(): Int = MinigameBots.countOverride[key]
        ?: ServerConfigParser.tomlData?.getLong("world.minigame_bots_duel", CROWD.toLong())?.toInt() ?: CROWD

    // the staged live check (Seats.staged): the competences drawn evenly, so each meets its own often enough to read
    override fun newProfile(): BotProfile {
        val c = if (platform.rl.Seats.staged(key)) Competence.values().random() else null
        nextPlace = open()
        val want = nextPlace?.let { Levels.matched(near(), it) } ?: return profile(ROLES.roll(), c)
        return matched(want, c)
    }

    // ---- levels: duellists for the people who are here ----------------------------------------------------------

    private fun near() = people().filter { NEAR.insideBorder(it) }
    /** the place the next bot takes among those built around the people here ([Levels.matched]), if one is open */
    private var nextPlace: Int? = null
    /** half the crowd is built around the people who are here, one of them maxed; the rest keep the arena's own mix */
    private fun places() = wanted / 2

    /** How far a duellist may be off the combat level its place asks and still hold it. */
    private const val PLACE_SLACK = 6

    /** Whether [b] holds its place: it was built for a level that place still asks. */
    private fun holds(b: MinigameBot, people: List<Player>): Boolean {
        val want = Levels.matched(people, b.memory["place"] as? Int ?: return false) ?: return false
        return Math.abs(cb(b.player) - want) <= PLACE_SLACK
    }

    /** The place to fill next, the maxed one before the rest, or null with nobody here to build around or every place held. */
    private fun open(): Int? {
        val people = near().ifEmpty { return null }
        val held = bots.filter { !it.retiring && holds(it, people) }.mapTo(HashSet()) { it.memory["place"] as Int }
        return (0 until places()).filter { it !in held }.minByOrNull { if (Levels.maxed(it)) -1 else it }
    }

    /** With a place open and the crowd full, one idle bot that holds none logs out, and the next to log in takes the place. */
    private fun makeRoom() {
        if (open() == null || bots.any { it.retiring } || bots.size < wanted) return
        val people = near()
        bots.filter { idle(it) && !holds(it, people) }.randomOrNull()?.let { it.gamesPlayed = it.gamesToPlay }
    }

    /** A dueller whose combat level comes out about [combat], of a role that can: a maxed one has every level at 99. */
    private fun matched(combat: Int, competence: Competence?): BotProfile {
        if (combat >= Levels.MAXED) return BotProfile(DuelRole.MAIN.name, Levels.maxed(), 7, 0.6, competence ?: Competence.roll())
        return (1..60).map { profile(ROLES.roll(), competence, Levels.centreFor(combat) + Random.nextInt(-8, 9)) }.minByOrNull { Math.abs(Levels.combatOf(it.levels) - combat) }!!
    }

    /** A dueller of [role]: its levels about [around] (one of the [BANDS]), the gear tier those levels wear, a competence. */
    fun profile(role: DuelRole, competence: Competence? = null, around: Int? = null): BotProfile {
        val centre = around?.coerceIn(1, 99) ?: pick(BANDS) { it.second }.first
        val levels = HashMap(Levels.combat(centre, 10))
        when (role) {
            DuelRole.PURE -> { levels[Skills.DEFENCE] = 1; levels[Skills.STRENGTH] = Levels.around(centre + 15, 6) }
            DuelRole.TANK -> levels[Skills.DEFENCE] = Levels.around(centre + 12, 5)
            DuelRole.RANGER -> levels[Skills.RANGE] = Levels.around(centre + 15, 6)
            DuelRole.MAGE -> levels[Skills.MAGIC] = Levels.around(centre + 15, 6)
            else -> {}
        }
        val tier = when (role) {
            DuelRole.RANGER -> Levels.tierFor(levels.getValue(Skills.RANGE), levels.getValue(Skills.RANGE))
            DuelRole.MAGE -> Levels.tierFor(levels.getValue(Skills.MAGIC), levels.getValue(Skills.MAGIC))
            else -> Levels.tierFor(levels.getValue(Skills.ATTACK), maxOf(levels.getValue(Skills.DEFENCE), if (role == DuelRole.PURE) 99 else 0))
        }
        return BotProfile(role.name, levels, tier, if (role == DuelRole.PURE) 0.9 else 0.6, competence ?: Competence.roll())
    }

    fun role(bot: MinigameBot) = DuelRole.valueOf(bot.profile.role)
    private fun ranger(bot: MinigameBot) = role(bot) == DuelRole.RANGER
    private fun cb(p: Player) = p.properties.currentCombatLevel
    private fun coins(p: Player) = p.inventory.getAmount(DuelFight.COINS)

    /** The purse bands: the least combat level, and the fewest and most coins a bot of that level brings. */
    val PURSES = listOf(Triple(100, 300_000, 2_000_000), Triple(80, 100_000, 1_000_000), Triple(60, 20_000, 300_000), Triple(0, 5_000, 50_000))
    /** stakes lost running to one person before a bot stops staking against them, and for how long */
    const val STREAK = 3
    const val SULK_MINUTES = 10

    /** Coins a bot of this combat level brings to the arena: most bring the low end of their band, a few the top. */
    fun purseFor(cb: Int): Int {
        val (_, lo, hi) = PURSES.first { cb >= it.first }
        val r = Random.nextDouble()
        return (lo + (hi - lo) * r * r).toInt() / 1000 * 1000
    }

    /** purses handed out free: the crowd's first fill, one per place */
    private var seeded = 0

    /** Coins for a bot, out of the hour's budget: what it was granted (nothing once the budget is spent). */
    private fun fund(p: Player, amount: Int) {
        val granted = BotBudget.DUEL.draw(amount.toLong()).toInt()
        if (granted > 0) p.inventory.add(Item(DuelFight.COINS, granted))
    }

    /** A bot logging out takes its coins out of the world: they go back to the budget they came from. */
    override fun leaving(bot: MinigameBot) = BotBudget.DUEL.refund(coins(bot.player).toLong())

    /** Whether [bot] has had enough of staking against [person] for now (it lost [STREAK] running to them). */
    fun sulking(bot: MinigameBot, person: Player) = now < (bot.memory["sulk:${person.username}"] as? Int ?: 0)

    override fun dress(bot: MinigameBot) {
        outfit(bot.player, role(bot), bot.profile.gearTier)
        val p = bot.player
        if (!platform.rl.Seats.rl(bot, key)) Gear.swaps(bot) // a policy fights with what it was trained in
        nextPlace?.let { bot.memory["place"] = it }
        val purse = purseFor(cb(p))
        if (seeded < population()) { seeded++; p.inventory.add(Item(DuelFight.COINS, purse)) } else fund(p, purse)
        val m = bot.memory
        m["purse"] = purse
        m["favourite"] = favouriteFor(bot)
        m["voice"] = DuelTalk.voice(bot, coins(p), cb(p), m["favourite"] as Preset)
        // a third of the crowd advertise; the rest talk now and then
        m["advertiser"] = Random.nextInt(3) == 0
        m["fx"] = DuelTalk.effects()
        m["nextLine"] = now + Random.nextInt(10, 120)
        m["leaveAt"] = now + Random.nextInt(3000, 9000)
    }

    /** A dueller's gear and food for its [role] and [tier]: its tier's kit in its style, a pure bare-chested, a tank with the most food. */
    fun outfit(p: Player, role: DuelRole, tier: Int) {
        val food = when (role) { DuelRole.TANK -> 10; DuelRole.PURE -> 3; else -> 6 }
        Gear.dress(p, tier, ranged = role == DuelRole.RANGER, helm = role != DuelRole.PURE, food = food, mage = role == DuelRole.MAGE)
        if (role == DuelRole.PURE) p.equipment.replace(null, core.game.container.impl.EquipmentContainer.SLOT_CHEST)
    }

    private fun favouriteFor(bot: MinigameBot): Preset =
        if (ranger(bot)) listOf(Preset.RANGE, Preset.NORMAL, Preset.BOXING).random()
        else pick(listOf(Preset.MELEE to 35, Preset.BOXING to 15, Preset.NFNP to 15, Preset.NO_FORFEIT to 10, Preset.NO_ARM to 10, Preset.NORMAL to 15)) { it.second }.first

    private fun session(p: Player): DuelSession? = p.getExtension(DuelSession::class.java)

    override fun committed(bot: MinigameBot) = session(bot.player) != null

    /** Public chat as the client sends it: the bot's own colour and effect, the bot icon from the chat flag. */
    fun talk(bot: MinigameBot, text: String, fx: Int = 0) {
        bot.player.updateMasks.register(EntityFlag.Chat, ChatMessage(bot.player, text, fx, text.length))
    }

    // ---- the crowd ---------------------------------------------------------------------------------------------

    override fun organise() {
        for (b in bots) {
            val dueling = session(b.player) != null
            if (b.memory["dueling"] == true && !dueling) finished(b)
            b.memory["dueling"] = dueling
            if (!dueling && now > (b.memory["leaveAt"] as? Int ?: Int.MAX_VALUE)) b.gamesPlayed = b.gamesToPlay
        }
        if (now % MAKE_ROOM == 0) makeRoom()
        if (platform.rl.Seats.staged(key)) stageDuels()
        else if (now >= nextBotDuel) { nextBotDuel = now + Random.nextInt(25, 90); pairBots() }
        if (now >= nextPersonChallenge) { nextPersonChallenge = now + Random.nextInt(300, 800); challengePerson() }
    }

    private fun finished(b: MinigameBot) {
        b.gamesPlayed++
        val won = b.memory.remove("won") == true || b.player.interfaceManager.opened?.id == DuelFight.WON
        // a stake lost to a person: three running and the bot will not stake against them for a while
        val foe = b.memory["foe"] as? Player
        if (foe != null && b.memory["fightFrom"] != null) platform.rl.Seats.record("duel", b, foe, won) // the live check, with the dial on
        if (foe != null && !foe.isArtificial && b.memory["fightFrom"] != null && (b.memory["staked"] as? Int ?: 0) > 0) {
            val key = "streak:${foe.username}"
            val streak = if (won) 0 else (b.memory[key] as? Int ?: 0) + 1
            b.memory[key] = streak
            if (streak >= STREAK) { b.memory[key] = 0; b.memory["sulk:${foe.username}"] = now + SULK_MINUTES * core.tools.ticksPerMinute }
        }
        b.player.fullRestore()
        DuelFight.afterwards(b)
        restock(b)
        b.memory["act"] = "lounge"; b.memory["actUntil"] = now + Random.nextInt(30, 150)
        if (Random.nextInt(3) > 0) talk(b, (if (won) DuelTalk.WIN else DuelTalk.LOSE).random())
    }

    private fun restock(b: MinigameBot) {
        val food = Gear.foodFor(b.profile.gearTier)
        val want = if (role(b) == DuelRole.TANK) 10 else 6
        val have = b.player.inventory.getAmount(food)
        if (have < want && b.player.inventory.freeSlots() > 0) b.player.inventory.add(Item(food, minOf(want - have, b.player.inventory.freeSlots())))
        Gear.restock(b)
    }

    private fun idle(b: MinigameBot) = !b.retiring && session(b.player) == null && b.memory["plan"] == null &&
        b.memory["act"] in setOf(null, "lounge", "advertise") && !b.player.interfaceManager.isOpened && LOBBY.insideBorder(b.player.location)

    private fun busyDuels() = bots.count { session(it.player)?.fightState == 1 } / 2

    /** Two idle bots of close combat levels: one challenges the other under rules both can fight with. */
    private fun pairBots() {
        if (busyDuels() >= MAX_BOT_DUELS || platform.relay.Crossing.leaving) return // none under way as the next server takes them
        val idle = bots.filter { idle(it) }
        if (idle.size < 4) return
        val a = idle.random()
        val ca = cb(a.player)
        val b = idle.filter { it !== a && close(ca, it) }.randomOrNull() ?: return
        plan(a, b)
    }

    private fun close(ca: Int, b: MinigameBot) = Math.abs(cb(b.player) - ca) <= maxOf(4, ca / 12)

    /**
     * The staged live check (Seats.staged): every idle RL bot challenges an idle scripted bot of its own competence and a
     * close combat level, as many pairs at once as there are, with no cap on the duels running (the Duel Arena's six arenas
     * hold them as they hold people's); the rules and stake as [pairBots] chooses them, the duel itself as any.
     */
    private fun stageDuels() {
        val idle = bots.filter { idle(it) }
        val asked = bots.mapNotNullTo(HashSet()) { (it.memory["plan"] as? Plan)?.partner }
        for (a in idle.filter { platform.rl.Seats.rl(it, key) }.shuffled()) {
            val ca = cb(a.player)
            val b = idle.filter { it.player !in asked && it !== a && !platform.rl.Seats.rl(it, key) && it.profile.competence == a.profile.competence && close(ca, it) }
                .randomOrNull() ?: continue
            if (plan(a, b)) { asked.add(b.player); asked.add(a.player) }
        }
    }

    /** [a]'s challenge to [b] planned under a preset both can fight with (true), or none (false). */
    private fun plan(a: MinigameBot, b: MinigameBot): Boolean {
        val presets = listOf(a.memory["favourite"] as Preset) + Preset.values().toList().shuffled()
        val preset = presets.firstOrNull { DuelFight.objection(a, ranger(a), it.rules, it) == null && DuelFight.objection(b, ranger(b), it.rules, b.memory["favourite"] as? Preset) == null } ?: return false
        val purse = minOf(coins(a.player), coins(b.player))
        val staked = purse >= 5_000 && Random.nextInt(10) < 7
        a.memory["plan"] = Plan(b.player, staked, preset, if (staked) DuelTalk.stakeFor(purse) else 0)
        return true
    }

    /** Now and then a bot near a person's level asks them for a duel. */
    private fun challengePerson() {
        val person = people().filter { LOBBY.insideBorder(it) && session(it) == null && !it.interfaceManager.isOpened && now >= (personCooldown[it.username] ?: 0) }.randomOrNull() ?: return
        val c = cb(person)
        val bot = bots.filter { idle(it) && it.player.location.withinDistance(person.location, 12) && Math.abs(cb(it.player) - c) <= maxOf(6, c / 8) }.randomOrNull() ?: return
        personCooldown[person.username] = now + Random.nextInt(1000, 2500)
        val preset = bot.memory["favourite"] as Preset
        val staked = coins(bot.player) >= 5_000 && !sulking(bot, person) && Random.nextInt(10) < 6
        val plan = Plan(person, staked, preset, if (staked) DuelTalk.stakeFor(coins(bot.player)) else 0)
        bot.memory["plan"] = plan
        val word = preset.words.random()
        talk(bot, if (staked) listOf("${person.username} stake ${DuelTalk.gp(plan.coins)} $word?", "u wanna stake ${DuelTalk.gp(plan.coins)}? $word", "${person.username} $word ${DuelTalk.gp(plan.coins)}?").random()
            else listOf("${person.username} fight? $word", "wanna box ${person.username}?", "friendly ${person.username}? $word").random())
    }

    // ---- one bot's decisions -----------------------------------------------------------------------------------

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val s = session(p)
        if (s != null) return DuelFight.think(bot, s, ranger(bot))
        // the crowd trades as every crowd does (A-5), its stake money its purse (no free coins: rule E9)
        platform.bots.BotTrade.enlist(bot, purse = false)
        if (platform.bots.BotTrade.think(bot)) { bot.acted(); return }
        if (!bot.ready()) return
        if (answerChallenge(bot) || followPlan(bot)) return
        if (bot.busy() && !Route.travelling(bot)) return
        if (p.interfaceManager.isOpened) { bot.closeInterfaces(); bot.acted(); return }
        chat(bot)
        // a trip that never arrives (no way found) ends: back to the lobby, the way a player rubs a ring of duelling
        if (bot.memory["act"] in setOf("bank", "home") && now > (bot.memory["actUntil"] as? Int ?: 0) + 700) {
            if (!ARENA.insideBorder(p)) p.teleport(LOBBY.randomWalkableLoc)
            bot.memory["act"] = "lounge"; bot.memory["actUntil"] = now + 50; bot.memory.remove("goal"); bot.memory.remove("banked")
        }
        if (now >= (bot.memory["actUntil"] as? Int ?: 0) && bot.memory["act"] !in setOf("bank", "home", "watch")) nextActivity(bot)
        when (bot.memory["act"]) {
            "bank" -> bank(bot)
            "home" -> home(bot)
            "watch" -> watch(bot)
            else -> lounge(bot)
        }
        bot.acted()
    }

    /** A challenge sent to us is accepted by challenging back, as a player accepts. */
    private fun answerChallenge(bot: MinigameBot): Boolean {
        val p = bot.player
        val challenger = people().plus(bots.map { it.player })
            .firstOrNull { it !== p && it.requestManager.target === p && it.getAttribute<Player?>("duel:partner", null) === p } ?: return false
        if (bot.memory["answered"] !== challenger) {
            bot.memory["answered"] = challenger
            (bot.memory["plan"] as? Plan)?.let { if (it.partner !== challenger) bot.memory.remove("plan") }
            if (Random.nextInt(3) > 0) talk(bot, DuelTalk.ACCEPT.random())
        }
        bot.task = "accepting ${challenger.username}'s duel"
        bot.closeInterfaces()
        bot.interact(challenger, "Challenge")
        bot.acted(Random.nextInt(0, 3))
        return true
    }

    /** Our own challenge: Challenge, the type screen (Friendly or Stake), Send; given up if nobody answers. */
    private fun followPlan(bot: MinigameBot): Boolean {
        val p = bot.player
        val plan = bot.memory["plan"] as? Plan ?: return false
        val mark = plan.partner
        if (!mark.isActive || session(mark) != null || !ARENA.insideBorder(mark) || now - plan.made > (if (plan.sent >= 0) 180 else 60)) {
            bot.memory.remove("plan")
            if (p.interfaceManager.opened?.id == TYPE_SELECT) bot.closeInterfaces()
            return false
        }
        if (plan.sent >= 0) {
            // sent: wait for the answer, near them
            bot.task = "waiting on ${mark.username}"
            if (!bot.busy() && !bot.near(mark.location, 4)) bot.walkTo(mark.location)
            bot.acted(); return true
        }
        bot.task = "challenging ${mark.username}"
        if (p.interfaceManager.opened?.id == TYPE_SELECT) {
            bot.clickButton(TYPE_SELECT, if (plan.staked) STAKE else FRIENDLY)
            bot.clickButton(TYPE_SELECT, SEND)
            plan.sent = now
        } else bot.interact(mark, "Challenge")
        bot.acted()
        return true
    }

    private fun nextActivity(bot: MinigameBot) {
        val m = bot.memory
        val p = bot.player
        val poor = (coins(p) < (m["purse"] as? Int ?: 0) / 4 && now >= (m["topUpAfter"] as? Int ?: 0)) || Gear.FOOD.none { p.inventory.containsItem(Item(it)) } || p.inventory.freeSlots() < (if (Arms.of(p).isEmpty()) 6 else 2)
        val watchable = duelToWatch(bot)
        m["act"] = when {
            !ARENA.insideBorder(p) -> "home"
            poor || Random.nextInt(12) == 0 -> "bank"
            watchable != null && Random.nextInt(3) == 0 -> { m["watch"] = watchable; "watch" }
            m["advertiser"] == true && Random.nextInt(3) > 0 -> "advertise"
            else -> "lounge"
        }
        m["actUntil"] = now + Random.nextInt(40, 250)
        m.remove("goal")
    }

    /** Standing about the lobby: a step now and then, a dither, a turn to look at a fight. */
    private fun lounge(bot: MinigameBot) {
        val p = bot.player
        bot.task = if (bot.memory["act"] == "advertise") "advertising" else "standing about"
        if (!LOBBY.insideBorder(p)) { bot.memory["act"] = "home"; return }
        if (bot.fumble()) return
        if (Random.nextInt(if (bot.memory["act"] == "advertise") 12 else 5) == 0) bot.idleAround(p.location, 3)
    }

    /** Off to the Al Kharid bank: a short stand at the booths tops up coins and food and clears winnings, then back. */
    private fun bank(bot: MinigameBot) {
        val p = bot.player
        bot.task = "running to the bank"
        val goal = bot.memory.getOrPut("goal") { BANK.randomWalkableLoc } as Location
        if (!bot.near(goal, 3)) { Route.go(bot, goal, 2); return }
        if (bot.memory["banked"] == null) { bot.memory["banked"] = now + Random.nextInt(5, 20); return }
        if (now < bot.memory["banked"] as Int) return
        bot.memory.remove("banked")
        val keep = Gear.FOOD.toSet() + setOf(DuelFight.COINS, p.getAttribute(Gear.SPEC, 0), p.getAttribute(Gear.MAIN, 0)) + Arms.items(p)
        for (i in 0 until p.inventory.capacity()) p.inventory.get(i)?.let { if (it.id !in keep) p.inventory.replace(null, i) }
        // a top-up back to the purse it came with, out of the hour's budget for all the arena's bots
        val purse = bot.memory["purse"] as? Int ?: 0
        if (coins(p) < purse / 4) {
            fund(p, purse - coins(p))
            // the hour's budget is spent: it makes do with what it has, and tries the bank again in a while
            if (coins(p) < purse / 4) bot.memory["topUpAfter"] = now + 10 * core.tools.ticksPerMinute
        }
        restock(bot)
        bot.memory["act"] = "home"; bot.memory.remove("goal")
    }

    /** Back to the lobby from wherever the bot is. */
    private fun home(bot: MinigameBot) {
        bot.task = "walking to the arena"
        val goal = bot.memory.getOrPut("goal") { LOBBY.randomWalkableLoc } as Location
        if (LOBBY.insideBorder(bot.player) && bot.near(goal, 4)) {
            bot.memory["act"] = "lounge"; bot.memory["actUntil"] = now + Random.nextInt(30, 200); bot.memory.remove("goal"); return
        }
        Route.go(bot, goal, 2)
    }

    /** A fight going on in the arenas that a spectator could walk up to. */
    private fun duelToWatch(bot: MinigameBot): Player? =
        (people() + bots.map { it.player }).filter { it !== bot.player && session(it)?.fightState == 1 }.randomOrNull()

    /** On the walkway beside a fight, watching until it ends; a comment now and then. */
    private fun watch(bot: MinigameBot) {
        val m = bot.memory
        val fighter = m["watch"] as? Player
        if (fighter == null || session(fighter) == null || now - (m["actUntil"] as Int) > 400) {
            m["act"] = "home"; m.remove("goal"); m.remove("watch"); return
        }
        bot.task = "watching ${fighter.username}"
        val goal = m.getOrPut("goal") { standFor(fighter.location) } as Location
        if (!bot.near(goal, 2)) { Route.go(bot, goal, 1); return }
        bot.player.faceLocation(fighter.location)
        if (Random.nextInt(60) == 0) talk(bot, DuelTalk.WATCH.random())
    }

    /** A spot to watch an arena from: the walkway between the west and east arenas, or the lobby's edge above the top two. */
    private fun standFor(at: Location): Location {
        val arena = DuelArenaActivity.DUEL_AREAS.firstOrNull { it.border.insideBorder(at) } ?: return LOBBY.randomWalkableLoc
        val b = arena.border
        val spots = mutableListOf(ZoneBorders(3359, b.southWestY, 3362, b.northEastY))
        if (b.northEastY >= 3258) spots += ZoneBorders(b.southWestX + 2, 3260, b.northEastX - 2, 3262)
        return spots.random().randomWalkableLoc
    }

    /** The bot's own lines on its own clock, with the whole crowd kept to a line every few ticks. */
    private fun chat(bot: MinigameBot) {
        val m = bot.memory
        if (now < (m["nextLine"] as? Int ?: 0) || now < nextChat || !ARENA.insideBorder(bot.player)) return
        val advertiser = m["advertiser"] == true
        m["nextLine"] = now + if (advertiser) Random.nextInt(18, 70) else Random.nextInt(150, 700)
        if (!advertiser && Random.nextBoolean()) return
        @Suppress("UNCHECKED_CAST")
        val lines = m["voice"] as? List<String> ?: return
        val line = lines.filter { it != m["lastLine"] }.randomOrNull() ?: lines.first()
        m["lastLine"] = line
        nextChat = now + Random.nextInt(1, 4)
        talk(bot, line, if (advertiser) m["fx"] as Int else 0)
    }

    private const val TYPE_SELECT = 640
    private const val FRIENDLY = 18
    private const val STAKE = 19
    private const val SEND = 20
}

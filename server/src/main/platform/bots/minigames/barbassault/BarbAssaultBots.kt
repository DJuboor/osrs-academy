package platform.bots.minigames.barbassault

import content.minigame.barbassault.BALobby
import content.minigame.barbassault.BASession
import content.minigame.barbassault.BASessions
import content.minigame.barbassault.BarbAssault
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import content.minigame.barbassault.Kind
import content.system.groupfinder.GroupFinder
import core.api.getScenery
import core.api.inInventory
import core.api.teleport
import core.game.interaction.MovementPulse
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import kotlin.random.Random

/**
 * Barbarian Assault's barbarians: bots who wait in the ten wave rooms, most where people are, where a leader's scroll recruits them, and
 * fill every role a team leaves empty, so one person can play a whole wave (a person always takes the role first, the bot
 * gets what is left; a Group Finder group's own bots first, in the roles the group gave them). Each plays its role
 * through the same clicks a player makes (horn options, machines, bait dropped by hand, food used on a healer, the
 * launcher), acting on what its partner CALLED it: a person who never calls leaves their bot partner guessing, as in
 * the real game: it waits for the call a while, then tries one and, when it sees that one fail, another ([heard]). A
 * sharper bot calls sooner, mistakes a call less often and waits less ([Competence]). Their levels are the team's people's, or what
 * the wave asks where that is more ([fit]).
 *
 * How each role plays, step by step, is the OSRS wiki's guide (Barbarian Assault/Strategies, "the guide" below). Where
 * 2009 has no such thing it is left out (the egg converter, the attacker's special arrows: these are plain bronze to
 * mithril, and a good blade does more), and barbarians fetch no logs ([BASession.canBuild]).
 */
object BarbAssaultBots : PopulationController("ba") {
    override val spawnArea = ZoneBorders(2590, 5261, 2596, 5265)
    private val LOBBY_CENTRE = Location(2593, 5263, 0)
    private const val DRAFTED = "ba:drafted"
    private const val GUESS = "ba:guess"

    override fun peopleAround(): Boolean = people().any { BASessions.of(it) != null || it.location.regionId == 10322 }

    // the lobby's crowd is a bell curve about the people in it, one in a full crowd maxed
    override fun newProfile(): BotProfile {
        val around = people().filter { it.location.regionId == LOBBY_CENTRE.regionId }
        return profile(Levels.matched(around, bots.size)?.let { Levels.centreFor(it) } ?: Random.nextInt(60, 90), Competence.roll(true)) // (they know the game: no beginner waits here)
    }

    private fun profile(centre: Int, competence: Competence): BotProfile {
        val levels = Levels.combat(centre, 10)
        return BotProfile("barbarian", levels, Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.5, competence)
    }

    /** What a wave asks of the barbarian fighting it, as the centre of its combat skills (ours): 40 on the first, 65 on the tenth. */
    private fun floor(wave: Int) = 37 + (wave * 2.8).toInt()

    /**
     * [team]'s barbarians for [wave], out of sight before it starts: each a level near the people's, never one too weak
     * for the wave; one already strong enough for it and near them keeps what it has. Their role levels
     * are the people's, now and then a little better ([veteran]).
     */
    fun fit(team: Map<Player, Role>, wave: Int) {
        val people = team.keys.filter { !it.isArtificial }
        for ((n, bot) in bots.filter { it.player in team }.withIndex()) {
            val centre = maxOf(floor(wave), Levels.centreFor(Levels.matched(people, n) ?: continue))
            val now = Levels.centreFor(bot.player.properties.currentCombatLevel)
            if (bot.memory[FITTED] != true || now < floor(wave) - 5) refit(bot, profile(centre, bot.profile.competence))
            bot.memory[FITTED] = true
            val role = team.getValue(bot.player)
            BarbAssault.setLevel(bot.player, role, people.maxOf { p -> Role.values().maxOf { BarbAssault.level(p, it) } } + veteran(bot))
        }
    }
    private const val FITTED = "ba:fitted"

    /** Levels [bot] has over the people's in its role, for as long as it is with a team: one in five has one, or seldom two. */
    private fun veteran(bot: MinigameBot): Int =
        bot.memory.getOrPut(VETERAN) { if (Random.nextInt(5) > 0) 0 else if (Random.nextInt(4) > 0) 1 else 2 } as Int
    private const val VETERAN = "ba:veteran"

    // melee kit, nothing else: food, runes and arrows aren't allowed down, and the arena hands out its own; veterans of
    // every wave, so any room's door lets them in and any leader may recruit them
    override fun dress(bot: MinigameBot) {
        Gear.dress(bot.player, bot.profile.gearTier, helm = true, food = 0, runes = false)
        // no special weapon either: a switch in the arena swings in another style than the called one
        bot.player.removeAttribute(Gear.SPEC)
        bot.player.inventory.clear()
        // nobody but the attacker can hurt the Penance, and the attacker picks its own fights
        bot.player.properties.isRetaliating = false
        BarbAssault.setTutorial(bot.player, 2)
        BarbAssault.setWave(bot.player, 10)
        for (r in Role.values()) BarbAssault.setLevel(bot.player, r, 1 + veteran(bot)) // as a leader who recruits it sees
    }

    override fun committed(bot: MinigameBot): Boolean =
        BASessions.of(bot.player) != null || BALobby.teamOf(bot.player) != null || bot.memory[DRAFTED] == true

    override fun recall(bot: MinigameBot, o: org.json.simple.JSONObject) = dress(bot) // what of it is no item: the waves it has seen, and that it hits nobody back

    /** A bot for [role]: an idle one from the lobby, or a fresh one logged in at [near]. Works with the world's bots off. */
    fun draft(role: Role, near: Location): Player? {
        val room = BarbAssault.roomAt(near)
        val bot = bots.filter { !it.retiring && !committed(it) && groupOf(it.player) == null }.minByOrNull { if (BarbAssault.roomAt(it.player.location) == room) 0 else 1 } ?: spawn(near)
        draft(bot.player, role)
        return bot.player
    }

    /** [p], one of these bots, drafted for [role]. */
    fun draft(p: Player, role: Role) {
        val bot = bots.firstOrNull { it.player === p } ?: return
        bot.memory[DRAFTED] = true
        bot.side = role
        bot.task = "drafted as ${role.title.lowercase()}"
    }

    /** Whether [p], one of these bots, is already in a wave, in a team or drafted for one. */
    fun taken(p: Player): Boolean = bots.firstOrNull { it.player === p }?.let { it.retiring || committed(it) } == true

    private fun groupOf(p: Player) = GroupFinder.groupOf(p)?.takeIf { it.activity.key == "ba" }

    /** The scripted bots of [people]'s Group Finder group, by the role the group gave each. */
    fun groupBots(people: Collection<Player>): Map<Role, List<Player>> {
        val g = people.firstNotNullOfOrNull { if (it.isArtificial) null else groupOf(it) } ?: return emptyMap()
        return g.members.filter { it.bot && it.player?.let { p -> p.isActive && bots.any { b -> b.player === p } } == true }
            .groupBy({ m -> Role.values().firstOrNull { it.title == m.role } ?: Role.ATTACKER }, { it.player!! })
    }

    /** The rooms people are in or, about the lobby, may go to next: each keeps enough barbarians for a team. */
    private fun wanted(): Set<Int> = people().filter { it.location.regionId == LOBBY_CENTRE.regionId && BASessions.of(it) == null }
        .flatMap { listOf(BarbAssault.roomAt(it.location), BarbAssault.wave(it)) }.filter { it > 0 }.toSet()

    private fun home(bot: MinigameBot) = bot.memory[HOME] as? Int ?: 0
    private fun waiting(room: Int) = bots.count { home(it) == room && !it.retiring && !committed(it) }

    /** A newcomer is one already waiting in the emptiest room, unless somebody is there to see it appear. */
    override fun spawnLoc(): Location {
        val seen = people().map { BarbAssault.roomAt(it.location) }
        val room = (1..10).filter { it !in seen }.shuffled().minByOrNull { waiting(it) } ?: return super.spawnLoc()
        return BarbAssault.roomSpot(room).transform(-(1..4).random(), (1..3).random(), 0)
    }

    /** Every idle barbarian has a wave room it waits in, spread over the ten, the wanted ones filled from the others. */
    override fun organise() {
        for (b in bots) if (home(b) == 0) b.memory[HOME] = BarbAssault.roomAt(b.player.location).takeIf { it > 0 } ?: (1..10).minByOrNull { waiting(it) }!!
        val wanted = wanted()
        for (room in wanted) while (waiting(room) < TEAM) {
            val spare = bots.filter { !it.retiring && !committed(it) && groupOf(it.player) == null && home(it) !in wanted }.maxByOrNull { waiting(home(it)) } ?: break
            spare.memory[HOME] = room
        }
    }
    private const val HOME = "ba:home"
    private const val TEAM = 4

    /** The wave room an idle bot waits in: its Group Finder group's person's, else its own. */
    private fun roomFor(bot: MinigameBot): Int =
        groupOf(bot.player)?.members?.firstNotNullOfOrNull { m -> m.player?.takeIf { !it.isArtificial && it.isActive }?.let { BarbAssault.roomAt(it.location) }?.takeIf { it > 0 } } ?: home(bot)

    /** Into [room] by its door (out of any other room first), then milling about in it to be recruited. */
    private fun waitIn(bot: MinigameBot, room: Int) {
        val p = bot.player
        val at = BarbAssault.roomAt(p.location)
        if (at == room) { bot.task = "waiting in wave room $room"; bot.idleAround(BarbAssault.roomSpot(room).transform(-3, 1, 0), 2); return }
        val door = BarbAssault.ROOM_DOOR_TILES[(if (at > 0) at else room) - 1]
        val scenery = getScenery(door)
        bot.task = if (at > 0) "leaving wave room $at" else "going to wave room $room"
        if (scenery == null || !bot.near(door, 2)) bot.walkTo(if (at > 0) door else door.transform(0, 1, 0)) else bot.interact(scenery, "pass")
    }

    /** The team is done with [p]: back to the lobby to wait for the next team. */
    fun release(p: Player) {
        val bot = bots.firstOrNull { it.player === p } ?: return
        bot.memory.remove(DRAFTED)
        bot.memory.remove(FITTED)
        bot.memory.remove(VETERAN)
        for (r in Role.values()) BarbAssault.setLevel(bot.player, r, 1 + veteran(bot))
        bot.side = null
        bot.gamesPlayed++
        bot.task = "idle"
        if (BASessions.of(p) == null) teleport(p, spawnArea.randomWalkableLoc)
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val s = BASessions.of(p)
        if (s == null) {
            if (BALobby.teamOf(p) != null || bot.memory[DRAFTED] == true) return // waiting with its team for the next wave
            if (!bot.ready() || bot.busy()) return
            val room = roomFor(bot)
            if (room > 0 || BarbAssault.roomAt(p.location) > 0) { waitIn(bot, if (room > 0) room else BarbAssault.roomAt(p.location)); bot.acted(Random.nextInt(3, 8)) }
            else { bot.task = "in the lobby"; bot.idleAround(LOBBY_CENTRE, 3); bot.acted(Random.nextInt(4, 12)) }
            return
        }
        bot.memory.remove(DRAFTED)
        val role = s.role(p) ?: return
        // its legs give out with its run energy, which turns running off for good: on again once it has some back
        if (!p.settings.isRunToggled && p.settings.runEnergy >= 20) p.settings.isRunToggled = true
        val open = open(s)
        if (!open) call(bot, s, role) // before all else and whatever its hands do; nothing is left to call about once only the queen stands
        if (!bot.ready()) return
        tidy(bot, s, role)
        if (bot.hp < bot.maxHp * 0.35 && !(open && s.player(Role.HEALER)?.isArtificial != false) && !s.medicUntil.containsKey(p) && bot.now >= (bot.memory["medicAt"] as? Int ?: 0)) {
            bot.memory["medicAt"] = bot.now + 10
            horn(bot, "medic")
            if (s.queenOut) bot.nextAct = bot.now + 1 else bot.acted()
            return
        }
        // the queen's eggs come before all else, whatever else there is to do
        if (s.queenOut && eggs(bot, s, role)) return
        if (strays(bot, s, role)) return
        if (open || s.queenOut && ownDead(s, role)) { queenDuty(bot, s, role); return }
        when (role) {
            Role.ATTACKER -> attacker(bot, s)
            Role.COLLECTOR -> collector(bot, s)
            Role.DEFENDER -> defender(bot, s)
            Role.HEALER -> healer(bot, s)
        }
        // the last of her Penance keep her safe: even a novice is wide awake then
        if (s.queenOut) bot.nextAct = minOf(bot.nextAct, bot.now + 1)
    }

    // ---- calling -----------------------------------------------------------------------------------------------------

    private val OPTIONS = mapOf(
        Role.ATTACKER to arrayOf("tell-red", "tell-green", "tell-blue"),
        Role.COLLECTOR to arrayOf("tell-style1", "tell-style2", "tell-style3", "tell-style4"),
        Role.HEALER to arrayOf("tell-tofu", "tell-worms", "tell-crackers"),
        Role.DEFENDER to arrayOf("tell-tofu", "tell-worms", "tell-meat"))

    /**
     * Calls to its partner a moment after each change ("calling quickly is the most important part", the guide), without
     * letting go of what it is at: a click on the horn stops nothing. Now and then it calls wrong and corrects itself.
     */
    private fun call(bot: MinigameBot, s: BASession, role: Role) {
        val ch = role.calls.ordinal
        if (s.called[ch] == s.correct[ch]) return
        if (bot.memory[CALL_CYCLE] != s.nextCycle) { bot.memory[CALL_CYCLE] = s.nextCycle; bot.memory[CALL_AT] = bot.now + bot.profile.competence.reaction.random() }
        if (bot.now < bot.memory[CALL_AT] as Int) return
        val opts = OPTIONS.getValue(role)
        // Correct a bad call before a partner acts on another wrong instruction.
        val correction = s.called[ch] >= 0
        val choice = if (!correction && Random.nextDouble() < bot.profile.competence.mistakeRate) Random.nextInt(opts.size) else s.correct[ch]
        bot.memory[CALL_AT] = bot.now + 3
        horn(bot, opts[choice])
    }
    private const val CALL_CYCLE = "ba:call-cycle"
    private const val CALL_AT = "ba:call-at"

    private fun horn(bot: MinigameBot, option: String) {
        val id = BarbAssault.hornOf(bot.player) ?: return
        val slot = bot.player.inventory.getSlot(Item(id))
        if (slot >= 0) bot.interact(bot.player.inventory.get(slot), option)
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------

    private fun item(p: Player, id: Int): Item? = p.inventory.getSlot(Item(id)).takeIf { it >= 0 }?.let { p.inventory.get(it) }

    /**
     * Makes room in [bot]'s pack where there are eggs to come, by putting away some of what it has most of.
     */
    private fun tidy(bot: MinigameBot, s: BASession, role: Role) {
        val p = bot.player
        // bait and food go best by the packful, until the queen's eggs come from hand to hand
        val room = if (s.queenOut) QUEEN_ROOM else if (role == Role.COLLECTOR) ROOM else return
        val stock = when (role) { Role.DEFENDER -> BarbAssault.BAIT; Role.HEALER -> BarbAssault.POISON_FOOD; Role.COLLECTOR -> BarbAssault.EGGS; Role.ATTACKER -> intArrayOf(BarbAssault.SPIKES) }
        while (p.inventory.freeSlots() < room) {
            val most = stock.maxByOrNull { held(p, it) }!!
            if (held(p, most) <= 1) break
            p.inventory.remove(Item(most))
        }
    }

    /** The launcher's eggs or the attacker's spikes in the hands of a bot they are of no use to: on to whose they are, or away with them. */
    private fun strays(bot: MinigameBot, s: BASession, role: Role): Boolean {
        for (i in BarbAssault.EGGS + BarbAssault.SPIKES) {
            val owner = if (i == BarbAssault.SPIKES) Role.ATTACKER else Role.COLLECTOR
            if (owner == role || held(bot.player, i) == 0) continue
            if (pass(bot, s, i, owner)) return true
            bot.player.inventory.remove(Item(i, held(bot.player, i)))
        }
        return false
    }
    /** Slots the collector keeps free for the next egg, and every bot once the queen is out. */
    private const val ROOM = 2
    private const val QUEEN_ROOM = 6

    /** Takes a machine's three kinds anew at [machine], what is left of them put back first: as many of each as fit. */
    private fun restock(bot: MinigameBot, machine: Scenery?, kinds: IntArray, what: String) {
        machine ?: return
        bot.task = what
        if (bot.near(machine.location, 2)) for (i in kinds) held(bot.player, i).let { if (it > 0) bot.player.inventory.remove(Item(i, it)) }
        else { bot.walkTo(machine.location.transform(0, 1, 0)); bot.acted(); return }
        bot.interact(machine, "stock-up"); bot.nextAct = bot.now + 1
    }

    private fun obj(s: BASession, rx: Int, ry: Int): Scenery? = getScenery(s.at(rx, ry))

    private fun nearestObj(bot: MinigameBot, s: BASession, tiles: List<Pair<Int, Int>>): Scenery? =
        tiles.mapNotNull { obj(s, it.first, it.second) }.minByOrNull { it.location.getDistance(bot.player.location) }

    private fun use(bot: MinigameBot, itemId: Int, target: core.game.node.Node): Boolean {
        val ok = bot.useItemOn(itemId, target)
        bot.acted()
        return ok
    }

    /** Fires the launcher at [kind] (or the queen) with [egg], walking up to it first, as clicking interface 495 does. */
    private fun fire(bot: MinigameBot, s: BASession, egg: Int, kind: Kind?): Boolean {
        val l = nearestObj(bot, s, LAUNCHERS) ?: return false
        if (!bot.near(l.location, 2)) { bot.walkTo(l.location.transform(0, -1, 0)); bot.acted(); return true }
        s.fire(bot.player, egg, kind)
        bot.acted(1)
        return true
    }

    // ---- the queen's eggs ----------------------------------------------------------------------------------------------

    /*
     * The queen's yellow egg goes collector, healer (poison crater), attacker (spikes), defender (lava crater), collector
     * (launcher). A bot in the chain acts every tick, as a player clicking through it does: whatever it holds that is its
     * own work first, then what it made handed on. The healer, attacker and defender stand together at the craters in the
     * south-west ([STATIONS]), where a poison crater, a mushroom and a lava crater are all within three tiles, half way
     * between the queen and the foot of the launcher's ramp (it is climbed from the south only).
     */

    /** The egg each role works on, handed to it by the one before: its owner. */
    private val WORKS_ON = mapOf(Role.HEALER to BarbAssault.YELLOW_EGG, Role.ATTACKER to BarbAssault.POISONED_EGG,
        Role.DEFENDER to BarbAssault.SPIKED_EGG, Role.COLLECTOR to BarbAssault.OMEGA_EGG)
    private val EGG_CHAIN = intArrayOf(BarbAssault.YELLOW_EGG, BarbAssault.POISONED_EGG, BarbAssault.SPIKED_EGG, BarbAssault.OMEGA_EGG)
    private const val DOING = "ba:doing"
    private const val NAGGED = "ba:nagged"

    /** Whether the queen is up with none of her Penance left: only then does an omega egg hurt her. */
    private fun open(s: BASession) = s.queenOut && Kind.values().none { s.alive(it).isNotEmpty() }

    /** Whether every Penance that is [role]'s own work has come out and died. */
    private fun ownDead(s: BASession, role: Role) = when (role) {
        Role.ATTACKER -> s.allDead(Kind.FIGHTER) && s.allDead(Kind.RANGER)
        Role.HEALER -> s.allDead(Kind.HEALER)
        Role.DEFENDER -> s.allDead(Kind.RUNNER)
        Role.COLLECTOR -> true // it has none, and from the queen's first yellow egg on it is hers it sees to
    }

    private fun held(p: Player, id: Int) = p.inventory.getAmount(Item(id))
    private fun chainEggs(p: Player) = EGG_CHAIN.sumOf { held(p, it) }

    /** Omega eggs that still have to hit her, at the least each does. */
    private fun needed(s: BASession) = ((s.queen?.skills?.lifepoints ?: 0) + BASession.OMEGA_DAMAGE.first - 1) / BASession.OMEGA_DAMAGE.first

    /** Whether she takes more eggs than are on their way to her. A person's don't count: they may be sitting on them. */
    private fun wantsEggs(s: BASession) = s.stock[3] + s.members.keys.sumOf { if (it.isArtificial) chainEggs(it) else 0 } < needed(s)

    /** The nearest yellow egg on the floor for [bot], while she needs more and it has room. */
    private fun yellow(bot: MinigameBot, s: BASession) = if (bot.player.inventory.freeSlots() == 0 || !wantsEggs(s)) null
        else s.eggs.filter { it.isActive && !it.isRemoved && it.id == BarbAssault.YELLOW_EGG }.minByOrNull { it.location.getDistance(bot.player.location) }

    /** Clicks [act] and is ready again next tick; the same click still walking there is left to arrive. */
    private fun click(bot: MinigameBot, what: String, act: () -> Unit) {
        val arriving = bot.memory[DOING] == what && bot.player.pulseManager.current is MovementPulse && bot.player.pulseManager.hasPulseRunning() && bot.busy()
        if (!arriving) { bot.memory[DOING] = what; bot.task = what; act() }
        bot.nextAct = bot.now + 1
    }

    /** On its way to within [d] of [spot]: false once there. */
    private fun going(bot: MinigameBot, spot: Location, d: Int, what: String): Boolean {
        bot.nextAct = bot.now + 1
        bot.task = what
        if (bot.near(spot, d)) return false
        if (bot.memory[DOING] != what || !bot.player.walkingQueue.isMoving) { bot.memory[DOING] = what; bot.walkTo(spot) }
        return true
    }

    /** Hands [egg] to whoever holds [role], a person before a barbarian; false when nobody there can take it now. */
    private fun pass(bot: MinigameBot, s: BASession, egg: Int, role: Role): Boolean {
        val all = s.members.filter { it.value == role && it.key !== bot.player && !DeathTask.isDead(it.key) }.keys
        // one who sits on the last is passed over for a barbarian in the same role, as is the one busy with the queen
        val to = all.filter { it.inventory.hasSpaceFor(Item(egg)) }
            .minByOrNull { m -> (if (m.isArtificial) 1 else 0) + (if (bots.any { it.player === m && holds(it, s) }) 2 else 0) + chainEggs(m) }
        if (to == null) {
            if (open(s) && all.any { !it.isArtificial } && bot.now >= (bot.memory[NAGGED] as? Int ?: 0)) { bot.memory[NAGGED] = bot.now + 20; bot.say("Make some room, I have an egg for you!") }
            return false
        }
        click(bot, "passing an egg to ${to.username}") { bot.useItemOn(egg, to) }
        return true
    }

    /** What [bot] has to do for the queen's eggs now, before anything else; false when there is nothing. */
    private fun eggs(bot: MinigameBot, s: BASession, role: Role): Boolean {
        val p = bot.player
        val open = open(s)
        if (role == Role.HEALER && mend(bot, s)) return true
        // at a loaded launcher: every egg in it, one after the other
        if (open && s.stock[3] > 0 && atLauncher(bot, s)) { fireAtQueen(bot, s); return true }
        // an attacker with its own Penance to fight, and nobody else fighting them, fights: she is safe while they live
        if (role == Role.ATTACKER && !free(bot, s)) return false
        val mine = WORKS_ON.getValue(role)
        if (role == Role.COLLECTOR && handedMore(bot, s)) { bot.task = "taking the omega eggs"; bot.nextAct = bot.now + 1; if (!bot.busy()) return true }
        if (held(p, mine) > 0) when (role) {
            // (a healer of hers alive is food's work, not the crater's)
            Role.HEALER -> if (s.alive(Kind.HEALER).isEmpty()) workplace(bot, s, POISON, role)?.let { click(bot, "poisoning an egg") { bot.useItemOn(mine, it) }; return true }
            Role.ATTACKER -> {
                val egg = item(p, mine)!!
                if (inInventory(p, BarbAssault.SPIKES)) click(bot, "spiking an egg") { bot.useItemOn(BarbAssault.SPIKES, egg) } else gather(bot, s)
                return true
            }
            Role.DEFENDER -> workplace(bot, s, LAVA, role)?.let { click(bot, "dunking an egg in the lava") { bot.useItemOn(mine, it) }; return true }
            Role.COLLECTOR -> if (s.stock[3] < 5 && fullLoad(bot, s)) nearestObj(bot, s, LAUNCHERS)?.let { click(bot, "loading the launcher") { bot.useItemOn(mine, it) }; return true }
        }
        // (with eggs in hand, only one that lies nearer than the healer: a new one laid behind it would turn it round for ever)
        if (role == Role.COLLECTOR) {
            val toHealer = if (held(p, BarbAssault.YELLOW_EGG) == 0) Double.MAX_VALUE else s.player(Role.HEALER)?.location?.getDistance(p.location) ?: Double.MAX_VALUE
            yellow(bot, s)?.takeIf { it.location.getDistance(p.location) < toHealer }?.let { fetch(bot, it); return true }
        }
        // the furthest made first; one that isn't its work, however it came by it, goes to whose work it is
        for (egg in EGG_CHAIN.reversed()) {
            if (egg == mine || held(p, egg) == 0) continue
            val owner = WORKS_ON.entries.first { it.value == egg }.key
            if (egg == BarbAssault.YELLOW_EGG && s.alive(Kind.HEALER).isNotEmpty()) continue // they keep the healer busy
            // a barbarian collector is by with the next eggs before long: no running after it, away from the craters
            if (egg == BarbAssault.OMEGA_EGG && open && s.player(owner)?.let { it.isArtificial && !bot.near(it.location, 8) } == true) continue
            if (pass(bot, s, egg, owner)) return true
        }
        // loaded, with the last of her Penance still about: at the launcher, for the moment they are gone. A runner that gets
        // away is a few ticks in coming back, and she can be hit for as long
        if (role == Role.COLLECTOR && !open && s.stock[3] > 0) {
            if (!atLauncher(bot, s) || !launcher(bot, s)) fireAtQueen(bot, s)
            return true
        }
        return false
    }

    /** The one of [tiles] least out of the way between [bot] and where its [role] stands with the others. */
    private fun workplace(bot: MinigameBot, s: BASession, tiles: List<Pair<Int, Int>>, role: Role): Scenery? {
        val post = STATIONS.getValue(role).let { s.at(it.first, it.second) }
        return tiles.mapNotNull { obj(s, it.first, it.second) }.minByOrNull { it.location.getDistance(bot.player.location) + it.location.getDistance(post) }
    }

    /**
     * Whether a defender beside the collector [bot] has more omega eggs for it: it stands still for the rest. A barbarian's
     * are all but made; a person's only while they keep coming.
     */
    private fun handedMore(bot: MinigameBot, s: BASession): Boolean {
        val p = bot.player
        val omegas = held(p, BarbAssault.OMEGA_EGG)
        if (omegas > (bot.memory[HANDED] as? Int ?: 0)) bot.memory[HANDED_AT] = bot.now
        bot.memory[HANDED] = omegas
        if (p.inventory.freeSlots() == 0) return false
        return s.members.any { (d, r) -> r == Role.DEFENDER && d !== p && !DeathTask.isDead(d) && held(d, BarbAssault.OMEGA_EGG).let { made ->
            if (d.isArtificial) bot.near(d.location, 6) && made + held(d, BarbAssault.SPIKED_EGG) > 0
            else bot.near(d.location, 3) && made > 0 && bot.now - (bot.memory[HANDED_AT] as? Int ?: -HAND_WAIT) < HAND_WAIT } }
    }
    private const val HANDED = "ba:handed"
    private const val HANDED_AT = "ba:handed-at"
    /** Ticks the collector gives a person to hand over the next egg. */
    private const val HAND_WAIT = 6

    /**
     * Whether the collector [bot] goes up with the omega eggs it has: once they fill the hopper or are all she takes, or when
     * no more have come for a while. Fewer are not worth the climb; it gathers her next eggs meanwhile.
     */
    private fun fullLoad(bot: MinigameBot, s: BASession): Boolean {
        val n = held(bot.player, BarbAssault.OMEGA_EGG)
        return n + s.stock[3] >= minOf(5, needed(s)) || atLauncher(bot, s) || bot.now - (bot.memory[HANDED_AT] as? Int ?: 0) > OMEGA_WAIT
    }
    /** Ticks the collector waits for another omega egg to load with those it has. */
    private const val OMEGA_WAIT = 30

    private fun atLauncher(bot: MinigameBot, s: BASession) = nearestObj(bot, s, LAUNCHERS)?.let { bot.near(it.location, 2) } == true

    /** To the foot of the launcher, and an omega egg at the queen as soon as she can be hurt. */
    private fun fireAtQueen(bot: MinigameBot, s: BASession) {
        val l = nearestObj(bot, s, LAUNCHERS) ?: return
        if (!going(bot, l.location.transform(0, -1, 0), 1, "firing at the queen") && open(s)) s.fire(bot.player, 3, null)
    }

    /** Whether [bot] is the one to go and fire what is loaded: not while a barbarian who loads is at it, else the nearest with no egg in hand. */
    private fun fires(bot: MinigameBot, s: BASession): Boolean {
        val l = nearestObj(bot, s, LAUNCHERS)?.location ?: return false
        if (s.player(Role.COLLECTOR)?.let { it.isArtificial && !DeathTask.isDead(it) && it.location.withinDistance(l, 4) } == true) return false
        return bots.filter { it.player in s.members && !DeathTask.isDead(it.player) && chainEggs(it.player) == 0 && !holds(it, s) }
            .minByOrNull { it.player.location.getDistance(l) }.let { it == null || it === bot }
    }

    private fun fetch(bot: MinigameBot, egg: GroundItem) = click(bot, "fetching the egg at ${egg.location.x},${egg.location.y}") { bot.interact(egg, "take") }

    private fun gather(bot: MinigameBot, s: BASession) { workplace(bot, s, MUSHROOMS, Role.ATTACKER)?.let { click(bot, "gathering spikes") { bot.interact(it, "get-spikes") } } }

    /** Whether an attacker can leave its own Penance be: none are left, or the other attacker has them in hand. */
    private fun free(bot: MinigameBot, s: BASession): Boolean {
        val foes = s.alive(Kind.RANGER) + s.alive(Kind.FIGHTER)
        return foes.isEmpty() || s.members.any { (m, r) -> m !== bot.player && r == Role.ATTACKER && m.properties.combatPulse.isAttacking && m.properties.combatPulse.getVictim().let { v -> foes.any { it === v } } }
    }

    /** Only the queen is left, or none of [bot]'s own Penance at least, and it has no egg to see to: ready for the next one. */
    private fun queenDuty(bot: MinigameBot, s: BASession, role: Role) {
        val p = bot.player
        // what is of no more use makes room for eggs
        if (role == Role.COLLECTOR && lastLoad(bot, s)) return
        for (i in BarbAssault.BAIT + BarbAssault.POISON_FOOD + BarbAssault.EGGS) held(p, i).let { if (it > 0) p.inventory.remove(Item(i, it)) }
        if (!open(s) && launcher(bot, s)) return
        // full, and she is still protected: everyone with nothing to do stands by, for the few ticks a runner's escape leaves
        val standBy = s.stock[3] >= 5 && !open(s) && !holds(bot, s)
        if (s.stock[3] > 0 && (standBy || fires(bot, s))) { fireAtQueen(bot, s); return }
        when (role) {
            Role.HEALER -> {
                val vial = BarbAssault.VIALS.firstOrNull { inInventory(p, it) }
                val coming = s.members.keys.any { held(it, BarbAssault.YELLOW_EGG) > 0 }
                if (vial == null) { obj(s, 35, 14)?.let { click(bot, "taking a vial") { bot.interact(it, "take-vial") } }; return }
                if (vial == BarbAssault.VIALS[0] || !coming && vial != BarbAssault.VIALS[4]) { fill(bot, s); return }
                // a person who collects and leaves an egg lying: anyone may pick up a yellow one
                if (s.player(Role.COLLECTOR)?.let { !it.isArtificial && held(it, BarbAssault.YELLOW_EGG) == 0 } == true) yellow(bot, s)?.takeIf { bot.now - it.ticks >= LEFT_LYING }
                    ?.let { fetch(bot, it); return }
            }
            Role.ATTACKER -> {
                if (holds(bot, s)) {
                    s.queen?.let { going(bot, it.location.transform(0, -1, 0), 1, "holding the queen") }
                    return
                }
                val made = s.stock[3] + s.members.keys.sumOf { held(it, BarbAssault.SPIKED_EGG) + held(it, BarbAssault.OMEGA_EGG) }
                if (held(p, BarbAssault.SPIKES) < needed(s) - made && p.inventory.freeSlots() > 5) { gather(bot, s); return }
            }
            // nothing on its way: by the queen for the next egg she lays, out of reach of her claws
            Role.COLLECTOR -> if (s.stock[3] == 0 && s.members.keys.none { chainEggs(it) > 0 }) { s.queen?.let { going(bot, it.location.transform(-3, -3, 0), 1, "waiting for an egg") }; return }
            Role.DEFENDER -> {}
        }
        val spots = STATIONS.getValue(role)
        going(bot, s.at(spots.first, spots.second), 0, "at the craters")
    }

    /**
     * The red and green eggs the collector still had as the queen came up go in the hopper, once and only if it is out of
     * them while the last of her Penance live: two reds kill a runner. It picks up no more of them.
     */
    private fun lastLoad(bot: MinigameBot, s: BASession): Boolean {
        if (open(s) || s.stock[0] + s.stock[1] > 0 || chainEggs(bot.player) > 0 || SHOT.none { carried(bot.player, it) > 0 }) return false
        load(bot, s, nearestObj(bot, s, LAUNCHERS) ?: return false)
        return true
    }

    /** Ticks a yellow egg lies before a barbarian healer fetches it for a person. */
    private const val LEFT_LYING = 30
    private val STATIONS = mapOf(Role.HEALER to Pair(16, 22), Role.ATTACKER to Pair(17, 22), Role.DEFENDER to Pair(16, 24), Role.COLLECTOR to Pair(18, 24))

    /** The last barbarian of two attackers: it keeps the queen busy at arm's length, where she claws at one rather than shooting at all. */
    private fun holds(bot: MinigameBot, s: BASession) = s.role(bot.player) == Role.ATTACKER && bot.player.isArtificial &&
        s.members.count { it.value == Role.ATTACKER } > 1 && s.members.entries.last { it.value == Role.ATTACKER && it.key.isArtificial }.key === bot.player

    /** What a bot makes of one call: what it goes by, what it has seen fail, and when it last tried it. */
    private class Guess(val cycle: Int) { var value = -1; val wrong = HashSet<Int>(); var tried = -1; var bait: content.minigame.barbassault.Bait? = null }

    /** Ticks a bot waits for a call before it tries one of its own. */
    private fun patience(bot: MinigameBot) = when (bot.profile.competence) { Competence.NOVICE -> 28; Competence.AVERAGE -> 20; Competence.SKILLED -> 15; Competence.ELITE -> 11 }

    private fun guess(bot: MinigameBot, s: BASession) =
        (bot.memory[GUESS] as? Guess)?.takeIf { it.cycle == s.nextCycle } ?: Guess(s.nextCycle).also { bot.memory[GUESS] = it }

    /**
     * What the bot goes by until the next change: its partner's call; without one, after some patience, a guess. A call or
     * a guess it has seen fail (the wrong style, the exploding egg, the food refused, the bait spat out) it drops for
     * another. -1 while it has nothing to go by.
     */
    private fun heard(bot: MinigameBot, s: BASession, role: Role): Int {
        val truth = s.correct[role.hears.ordinal]
        val g = guess(bot, s)
        val seen = if (role == Role.DEFENDER) g.bait?.let { it !in s.baits } == true else g.tried >= 0 && bot.now - g.tried >= (if (role == Role.ATTACKER) 6 else 2)
        if (seen) { if (g.value != truth) g.wrong += g.value; g.tried = -1; g.bait = null }
        val told = s.heard(bot.player)
        if (told >= 0 && told !in g.wrong) { if (g.value != told) { g.value = told; g.tried = -1; g.bait = null }; return told }
        if (bot.now - (s.nextCycle - BASession.CYCLE) < patience(bot)) return -1
        if (g.value < 0 || g.value in g.wrong) g.value = role.hears.labels.indices.filter { it !in g.wrong }.random()
        return g.value
    }

    /** The bot has just acted on its call: what comes of it, it will see. */
    private fun tried(bot: MinigameBot, s: BASession) { guess(bot, s).let { if (it.tried < 0) it.tried = bot.now } }

    private fun Kind.role() = when (this) { Kind.RUNNER -> Role.DEFENDER; Kind.HEALER -> Role.HEALER; else -> Role.ATTACKER }

    /**
     * The launcher, for whoever has nothing of its own left to do: red eggs, then green, at the runners until they are
     * dead, then at the healers; the fighters and rangers have so many hitpoints that they come last (the guide,
     * "Cannoning"). A person's Penance are left to the person for the wave's first minutes, but for a runner about to escape.
     */
    private fun launcher(bot: MinigameBot, s: BASession): Boolean {
        if (!salvo(s)) return false
        val late = bot.now - s.startedAt > LEAVE_TO_PEOPLE
        val kinds = listOf(Kind.RUNNER, Kind.HEALER, Kind.RANGER, Kind.FIGHTER).filter { k ->
            val alive = s.alive(k)
            alive.isNotEmpty() && (late || s.player(k.role())?.isArtificial != false || k == Kind.RUNNER && alive.any { s.rel(it.location).second < 24 })
        }
        val egg = SHOT.firstOrNull { s.stock[it] > 0 } ?: return false
        return fire(bot, s, egg, kinds.firstOrNull() ?: return false)
    }
    private const val LEAVE_TO_PEOPLE = 250
    /** The colours that are shot, best first: a blue egg only holds a creature up, and nobody can hurt it meanwhile ("should never be fired"). */
    private val SHOT = intArrayOf(0, 1)

    /** The waves whose hopper is being shot empty. */
    private val salvos: MutableSet<BASession> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    /**
     * Whether barbarians may shoot: the hopper is left to fill until it has five of a colour, and is then shot empty. With no
     * more Penance to come there is nothing to save for, and a runner about to get away won't wait.
     */
    private fun salvo(s: BASession): Boolean {
        if (s.stock[0] >= 5 || s.stock[1] >= 5) salvos += s else if (s.stock[0] + s.stock[1] == 0) salvos -= s
        return s in salvos || s.queenOut || Kind.values().none { toCome(s, it) > 0 } || leaving(s)
    }
    private fun toCome(s: BASession, k: Kind) = Kind.initial(k, s.wave) + Kind.reserve(k, s.wave) - (s.spawned[k] ?: 0)
    /** Whether a runner is past [row] on its way out of the south. */
    private fun leaving(s: BASession, row: Int = 24) = s.alive(Kind.RUNNER).any { s.rel(it.location).second < row }

    // ---- attacker ----------------------------------------------------------------------------------------------------

    /** The north-east of the arena, where runners and healers come out: the attacker and the collector keep out of it (the guide's route picture). */
    private fun northEast(s: BASession, l: Location) = s.rel(l).let { (x, y) -> x >= 27 && y >= 30 }

    /** The way to the fight at the start of a wave: up the west side of the western launcher's hill (the guide's route picture). */
    private fun wayWest(bot: MinigameBot, s: BASession): Boolean {
        if (bot.memory[ROUTED] === s) return false
        val turn = s.at(16, 30)
        if (s.rel(bot.player.location).second >= 28) { bot.memory[ROUTED] = s; return false }
        bot.task = "going up the west side"
        if (!bot.player.walkingQueue.isMoving) bot.walkTo(turn)
        bot.nextAct = bot.now + 1
        return true
    }
    private const val ROUTED = "ba:routed"

    /**
     * The west first, a creature each where there are two attackers. One with less than the guide's recommended Hitpoints
     * and Defence kills the rangers first, who hit from afar; a stronger one takes fighters and rangers in turn, so that
     * the reserves of both come out.
     */
    private fun foe(bot: MinigameBot, s: BASession, foes: List<NPC>): NPC? {
        val p = bot.player
        val taken = s.members.entries.filter { it.key !== p && it.value == Role.ATTACKER }.mapNotNull { it.key.properties.combatPulse.getVictim() }
        val weak = p.skills.getStaticLevel(Skills.HITPOINTS) < 60 || p.skills.getStaticLevel(Skills.DEFENCE) < 40
        val next = if (weak || bot.memory[LAST_KIND] == Kind.FIGHTER) Kind.RANGER else Kind.FIGHTER
        return foes.minByOrNull { it.location.getDistance(p.location) + (if (it in taken && foes.size > 1) 20 else 0) +
            (if (northEast(s, it.location)) 12 else 0) + (if (Kind.of(it.id) == next) 0 else if (weak) 8 else 3) }
    }
    private const val LAST_KIND = "ba:last-kind"

    private fun attacker(bot: MinigameBot, s: BASession) {
        val p = bot.player
        val foes = s.alive(Kind.RANGER) + s.alive(Kind.FIGHTER)
        // wave 10 with a moment to spare: the spikes her eggs will want
        if (s.wave == 10 && foes.isEmpty() && !holds(bot, s) && held(p, BarbAssault.SPIKES) < BASession.QUEEN_HP / BASession.OMEGA_DAMAGE.first) { gather(bot, s); return }
        // a sharp attacker lets go just before the calls change
        val changing = s.nextCycle - bot.now <= 1 && bot.profile.competence.ordinal >= Competence.SKILLED.ordinal
        val heard = heard(bot, s, Role.ATTACKER)
        if (heard < 0 || changing) {
            // nothing to go by: a sensible attacker stops rather than hitting in the wrong style
            if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
            else if (foes.isEmpty()) launcher(bot, s) || wayWest(bot, s)
            return
        }
        val want = intArrayOf(WeaponInterface.STYLE_CONTROLLED, WeaponInterface.STYLE_ACCURATE, WeaponInterface.STYLE_AGGRESSIVE, WeaponInterface.STYLE_DEFENSIVE)[heard]
        val current = p.properties.attackStyle
        if (current == null || current.style != want) {
            p.properties.combatPulse.stop()
            // as clicking the style button: the weapon's bonus type stays
            p.properties.attackStyle = WeaponInterface.AttackStyle(want, current?.bonusType ?: WeaponInterface.BONUS_SLASH)
            bot.nextAct = bot.now + 1
            return
        }
        val on = p.properties.combatPulse.getVictim() as? NPC
        if (p.properties.combatPulse.isAttacking && on != null) { if (on in foes) { tried(bot, s); return } else p.properties.combatPulse.stop() }
        if (wayWest(bot, s)) return
        val target = foe(bot, s, foes)
        if (target != null) { bot.memory[LAST_KIND] = Kind.of(target.id); bot.attack(target); bot.nextAct = bot.now + 1; return }
        if (launcher(bot, s)) return
        // the next of them come out of the north-west caves
        if (!bot.busy()) { val post = s.at(21, 40); if (!bot.near(post, 4)) { bot.walkTo(post); bot.task = "waiting at the caves" } }
        bot.acted()
    }

    // ---- collector ---------------------------------------------------------------------------------------------------

    /**
     * Red and green eggs are gathered in the west, from under the fighters and rangers, in the bag and the pack, until
     * there are enough to fill the hopper with a colour or none of the called one lie about; then all there is room for is
     * loaded in one go. Only a full hopper is shot ([salvo]). Blue eggs are left: nobody shoots them ([SHOT]). The
     * north-east is left alone until its healers and runners are dead: it would lure the first and get in the defender's way.
     */
    private fun collector(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (bot.busy()) return
        val l = nearestObj(bot, s, LAUNCHERS)
        // a runner about to get away is worth a red egg before the next pick-up
        if (l != null && bot.near(l.location, 8) && leaving(s, 20) && !s.reloading(p) && s.stock[0] > 0) { fire(bot, s, 0, Kind.RUNNER); return }
        val load = SHOT.sumOf { minOf(carried(p, it), 5 - s.stock[it]) }
        val room = SHOT.sumOf { 5 - s.stock[it] }
        val heard = heard(bot, s, Role.COLLECTOR)
        val quiet = s.allDead(Kind.HEALER) && s.allDead(Kind.RUNNER)
        // a hopper's worth more than there is room for now, for the next load
        val egg = if (heard !in SHOT || carried(p, heard) >= 5 - s.stock[heard] + SPARE) null
            else s.eggs.filter { it.isActive && !it.isRemoved && it.id == BarbAssault.EGGS[heard] && (quiet || !northEast(s, it.location)) }.minByOrNull { it.location.getDistance(p.location) }
        if (load == 0) bot.memory.remove(LOADING)
        else if (load >= minOf(room, BATCH) || egg == null && s !in salvos) bot.memory[LOADING] = true
        if (bot.memory[LOADING] == true && l != null) { load(bot, s, l); return }
        if (wayWest(bot, s)) return
        if (egg != null) { tried(bot, s); bot.task = "collecting eggs"; bot.interact(egg, "take"); bot.nextAct = bot.now + 1; return }
        if (launcher(bot, s)) return
        // on the trapdoor's edge for the queen's first egg, once there are no more to come from the fight; before that near
        // it, where the next eggs fall, and out of it
        if (s.wave == 10 && s.allDead(Kind.FIGHTER) && s.allDead(Kind.RANGER)) { if (!bot.near(s.at(27, 28), 1)) bot.walkTo(s.at(27, 28)) }
        else s.player(Role.ATTACKER)?.let { if (!bot.near(it.location, 7) && !northEast(s, it.location)) bot.walkTo(it.location.transform(Random.nextInt(-3, 3), Random.nextInt(-5, -1), 0)) }
        bot.task = "waiting for eggs"
        bot.acted()
    }
    private const val LOADING = "ba:loading"
    /** Eggs that are worth the walk to the hopper while more lie about: all it holds of one colour. */
    private const val BATCH = 5
    /** Eggs of a colour the collector gathers beyond what the hopper has room for. */
    private const val SPARE = 5

    /** Eggs of [colour] (0 red, 1 green, 2 blue) in the collector's pack and bag. */
    private fun carried(p: Player, colour: Int) = BarbAssault.EGGS[colour].let { held(p, it) + core.api.getAttribute(p, BASessions.BAG + ":" + it, 0) }

    /** All the hopper has room for, from the bag too, colour after colour. */
    private fun load(bot: MinigameBot, s: BASession, l: Scenery) {
        val p = bot.player
        bot.task = "filling the hopper"
        val foot = l.location.transform(0, -1, 0) // it is climbed from the south only
        if (!bot.near(foot, 0)) { bot.walkTo(foot); bot.nextAct = bot.now + 1; return }
        val egg = SHOT.firstOrNull { s.stock[it] < 5 && held(p, BarbAssault.EGGS[it]) > 0 }
        if (core.api.getAttribute(p, BASessions.BAG, 0) > 0 && p.inventory.freeSlots() > 0) BarbAssault.COLLECTION_BAGS.toList().firstNotNullOfOrNull { item(p, it) }?.let { bot.interact(it, "empty") }
        else if (egg != null) bot.useItemOn(BarbAssault.EGGS[egg], l)
        bot.nextAct = bot.now + 1
    }

    // ---- defender ----------------------------------------------------------------------------------------------------

    /** A pile of bait the defender keeps up: where, how many, and whether it is the called bait or bad bait. */
    private class Pile(val x: Int, val y: Int, val bait: Int, val good: Boolean = true)

    /**
     * Where the defender's bait goes, the trap's own pile first. With the queen it is the guide's own picture: good bait by
     * the eastern trap and at the caves, bad bait to the west of them. In the arena of waves 1 to 9 the exact picture let
     * twice as many runners by in simulated waves, so of the guide's piles there are the one by the trap, the one below the
     * caves two tiles further south-east and the bad one between, and two more good ones catch who slips past.
     */
    private val PILES = listOf(Pile(45, 35, 4), Pile(38, 41, 3), Pile(39, 39, 1, false), Pile(43, 25, 2), Pile(37, 25, 2))
    private val QUEEN_PILES = listOf(Pile(44, 34, 4), Pile(39, 42, 4), Pile(40, 29, 1, false), Pile(30, 46, 1, false))
    /** Ticks the defender holds the first runners at the trap for the others that live, and at the very most. */
    private const val GATHER = 20
    private const val HOLD = 30
    /** Ticks it leaves the runners to eat, once it is off the bait. */
    private const val EATING = 12
    /** South of this a runner is all but away. */
    private const val LAST_CHANCE = 24

    /** A defender's wave so far: when it began to hold the runners at the trap, and when it let them at the bait. */
    private class Defence(val s: BASession) { var since = -1; var steppedAt = -1 }
    private fun defence(bot: MinigameBot, s: BASession) = (bot.memory[DEFENCE] as? Defence)?.takeIf { it.s === s } ?: Defence(s).also { bot.memory[DEFENCE] = it }
    private const val DEFENCE = "ba:defence"

    /** Of a kind of bait or food: too few to go into the next fight with. */
    private const val FEW = 3

    /**
     * Bait on every pile, then the guide's "Multi-killing": on the pile by the eastern trap it stands in the runners' way.
     * They crowd round it while it mends the trap and drops bait for each; as they next look about it steps off, and they
     * all eat and die on one charge. A runner that slips past is led back or, far south, turned round with bad bait.
     */
    private fun defender(bot: MinigameBot, s: BASession) {
        val p = bot.player
        val runners = s.alive(Kind.RUNNER)
        val toCome = toCome(s, Kind.RUNNER)
        if (runners.isEmpty() && toCome <= 0) { if (!bot.busy() && !launcher(bot, s)) bot.acted(2); return }
        val d = defence(bot, s)
        val plan = if (s.wave == 10) QUEEN_PILES else PILES
        val pile = s.at(plan[0].x, plan[0].y)
        fun lying(l: Location, good: Boolean) = s.baits.count { it.good == good && it.item.isActive && !it.item.isRemoved && it.item.location == l }
        val east = s.at(45, 34)
        val gathered = runners.filter { it.location.withinMaxnormDistance(pile, 2) }
        // off the pile: still until the runners at it have eaten
        if (d.steppedAt >= 0) {
            bot.nextAct = bot.now + 1
            if (bot.now - d.steppedAt < 3 || bot.now - d.steppedAt < EATING && gathered.isNotEmpty() && lying(pile, true) > 0 && s.trapCharges[1] > 0) return
            d.steppedAt = -1; d.since = -1
        }
        // (standing on the pile is no walk that got stuck, which [MinigameBot.busy] would end with a step aside)
        if (if (d.since >= 0 && bot.near(pile, 0)) p.pulseManager.hasPulseRunning() || p.walkingQueue.isMoving else bot.busy()) return
        bot.nextAct = bot.now + 1
        val heard = heard(bot, s, Role.DEFENDER)
        val held = BarbAssault.BAIT.map { held(p, it) }
        // on their way to the pile or round it already: held there, until the rest have come, and all let at it at once
        val coming = runners.filter { r -> r in gathered || s.runners[r]?.target?.item?.location == pile }
        if (coming.isNotEmpty() && (d.since >= 0 || bot.near(pile, 5) && held.any { it > 0 })) {
            if (d.since < 0) d.since = bot.now
            if (!bot.near(pile, 0)) { bot.walkTo(pile); return }
            bot.task = "holding the runners at the trap"
            if (s.trapCharges[1] < 2) { getScenery(east)?.let { bot.interact(it, "fix") }; return }
            if (heard >= 0 && held[heard] > 0 && lying(pile, true) < coming.size + 1) { lay(bot, s, BarbAssault.BAIT[heard]); return }
            val enough = coming.all { it in gathered } && (coming.size == runners.size || bot.now - d.since >= GATHER)
            if ((enough || bot.now - d.since >= HOLD) && (bot.now - s.startedAt) % BASession.BEAT == 0) {
                bot.task = "letting the runners at the bait"
                bot.walkTo(pile.transform(0, -1, 0))
                d.steppedAt = bot.now
            }
            return
        }
        d.since = -1
        // none of the called bait left, or in a lull little of any: all three taken anew
        val machine = obj(s, 34, 14)
        val by = machine != null && bot.near(machine.location, 3)
        if (heard >= 0 && held[heard] == 0 || held.all { it == 0 } || (by || runners.isEmpty()) && held.any { it < FEW }) {
            restock(bot, machine, BarbAssault.BAIT, "stocking up on bait"); return
        }
        val piles = plan.map { Triple(s.at(it.x, it.y), minOf(it.bait, runners.size + toCome), it.good) }
        val bare = piles.filter { lying(it.first, it.third) == 0 }
        // the trap mended when it is broken, and before that when it is at hand or every pile has bait
        if (s.trapCharges[1] == 0 || s.trapCharges[1] == 1 && (bot.near(east, 3) || bare.isEmpty())) {
            bot.task = "mending the trap"
            getScenery(east)?.let { bot.interact(it, "fix") }; return
        }
        if (heard < 0) { if (!bot.near(pile, 2)) bot.walkTo(pile); return } // no call: dropping now would be a guess
        val bad = BarbAssault.BAIT.indices.filter { it != heard }.maxByOrNull { held[it] }!!
        // all that belongs on the pile it stands at, then the nearest pile with nothing on it, then the rest
        val short = piles.filter { (at, n, good) -> lying(at, good) < n }
        val next = short.firstOrNull { bot.near(it.first, 0) } ?: bare.ifEmpty { short }.minByOrNull { it.first.getDistance(p.location) }
        if (next != null) {
            bot.task = "laying bait"
            if (!bot.near(next.first, 0)) { bot.walkTo(next.first); return }
            lay(bot, s, BarbAssault.BAIT[if (next.third || held[bad] == 0) heard else bad])
            return
        }
        // all laid out: a runner that slipped past gets bait of its own, toward the trap. Not before: kept up, the piles stop
        // more than running after one does
        val stray = runners.filter { loose(s, it) }.minByOrNull { it.location.y }
        if (stray != null) {
            // so far south that it is all but away: bad bait in its way, which turns it round to the north
            if (s.rel(stray.location).second < LAST_CHANCE && held[bad] > 0) {
                val before = s.runners[stray]?.heading?.takeIf { s.rel(it).second > 16 } ?: stray.location
                bot.task = "turning a runner back"
                if (!bot.near(before, 1)) { bot.walkTo(before); return }
                lay(bot, s, BarbAssault.BAIT[bad])
                return
            }
            val side = Integer.signum(east.x - 1 - stray.location.x)
            val at = if (stray.walkingQueue.isMoving) stray.location.transform(side, 0, 0) else stray.location.transform(2 * side, 2, 0)
            bot.task = "leading a runner to the trap"
            if (!bot.near(at, 1)) { bot.walkTo(at); return }
            lay(bot, s, BarbAssault.BAIT[heard])
            return
        }
        // nothing more to lay: on the pile, for the next of them
        if (!bot.near(pile, 0)) { bot.task = "back to the trap"; bot.walkTo(pile) }
    }

    /** Whether no bait has [runner]'s eye nor lies where it would smell it when it next looks. */
    private fun loose(s: BASession, runner: NPC): Boolean {
        val range = BarbAssault.lureRange(s.player(Role.DEFENDER)?.let { BarbAssault.level(it, Role.DEFENDER) } ?: 1)
        return s.runners[runner]?.target == null && !s.stunned(runner) && s.rel(runner.location).second in 15..40 &&
            s.baits.none { it.item.isActive && !it.item.isRemoved && it.item.location.withinDistance(runner.location, range) }
    }

    private fun lay(bot: MinigameBot, s: BASession, bait: Int) {
        item(bot.player, bait)?.let { bot.interact(it, "drop") }
        val g = guess(bot, s)
        if (g.bait == null && g.value >= 0 && bait == BarbAssault.BAIT[g.value]) g.bait = s.baits.lastOrNull()
        bot.nextAct = bot.now + 1 // several in a row, a click each
    }

    // ---- healer ------------------------------------------------------------------------------------------------------

    private fun fill(bot: MinigameBot, s: BASession) { obj(s, 26, 14)?.let { click(bot, "filling the vial") { bot.interact(it, "take-from") } } }

    /**
     * A teammate who called for a medic, or is badly hurt, comes first, a person before a barbarian. Under the queen's fire
     * a barbarian who falls is up again at once, so only people are healed: sooner, and before two of her shots could kill.
     */
    private fun mend(bot: MinigameBot, s: BASession): Boolean {
        val p = bot.player
        val vial = BarbAssault.VIALS.firstOrNull { inInventory(p, it) } ?: return false
        val low = if (!s.queenOut) 0.5 else if (chainEggs(p) > 0) 0.35 else 0.7
        val hurt = s.members.keys.filter { it !== p && !DeathTask.isDead(it) && !(s.queenOut && it.isArtificial) &&
                (s.medicUntil.containsKey(it) || it.skills.lifepoints < (it.skills.maximumLifepoints * if (it.isArtificial) minOf(low, 0.35) else low).coerceAtLeast(if (s.queenOut) 27.0 else 0.0)) }
            .minByOrNull { it.skills.lifepoints + if (it.isArtificial) 200 else 0 } ?: return false
        if (vial == BarbAssault.VIALS[0]) fill(bot, s)
        else click(bot, "healing ${hurt.username}") { bot.useItemOn(vial, hurt) }
        return true
    }

    /** What a Penance healer's poison bites for next: 4 at first, less with every other bite. */
    private fun bite(s: BASession, npc: NPC) = ((s.poison[npc] ?: 0) + 1) / 2

    /**
     * Who gets the next food ("Efficient poisoning", the guide): every one of them poisoned first, then whoever bites for
     * less than 4. All of them at 4: the weakest, over and over, while its death lets another out; with none left to come,
     * the one with the most hitpoints. One that has followed somebody into the west is left until the others are dead.
     */
    private fun patient(bot: MinigameBot, s: BASession, foes: List<NPC>): NPC? {
        val here = foes.filter { !s.stunned(it) }.let { all -> all.filter { northEast(s, it.location) || bot.near(it.location, 6) }.ifEmpty { all } }
        fun off(n: NPC) = n.location.getDistance(bot.player.location)
        return here.filter { bite(s, it) < 4 }.minByOrNull { bite(s, it) * 10 + off(it) }
            ?: if (toCome(s, Kind.HEALER) > 0) here.minByOrNull { it.skills.lifepoints + off(it) } else here.maxByOrNull { it.skills.lifepoints - off(it) }
    }

    private fun healer(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (mend(bot, s)) return
        val vial = BarbAssault.VIALS.firstOrNull { inInventory(p, it) }
        val machine = obj(s, 35, 14)
        val foes = s.alive(Kind.HEALER)
        val heard = heard(bot, s, Role.HEALER)
        val fed = heard >= 0 && held(p, BarbAssault.POISON_FOOD[heard]) > 0
        val target = if (fed) patient(bot, s, foes) else null
        if (bot.busy() && target == null) return
        // the vial comes with the first food; filled at once where the team will want it, by the guide from wave 7 on
        if (vial == null) { restock(bot, machine, BarbAssault.POISON_FOOD, "stocking up on poisoned food"); return }
        if (vial == BarbAssault.VIALS[0] && s.wave >= 7 && foes.isEmpty()) { fill(bot, s); return }
        if (foes.isEmpty()) {
            // a lull: the vial filled for the next hurt, then the launcher
            if (toCome(s, Kind.HEALER) > 0) {
                if (BarbAssault.POISON_FOOD.any { held(p, it) < FEW }) { restock(bot, machine, BarbAssault.POISON_FOOD, "stocking up on poisoned food"); return }
                if (!bot.near(s.at(38, 42), 3)) { bot.task = "waiting at the caves"; bot.walkTo(s.at(38, 42)); bot.nextAct = bot.now + 1 }
                return
            }
            if (vial != BarbAssault.VIALS[4]) { fill(bot, s); return }
            if (!launcher(bot, s)) bot.acted(1)
            return
        }
        // a drink at the spring on the way to more food, when it is out of breath
        if (p.settings.runEnergy < 25 && s.rel(p.location).second < 20) { obj(s, 26, 14)?.let { click(bot, "drinking from the spring") { bot.interact(it, "drink-from") } }; return }
        if (heard < 0) { if (BarbAssault.POISON_FOOD.any { held(p, it) < FEW }) restock(bot, machine, BarbAssault.POISON_FOOD, "stocking up on poisoned food"); return }
        if (target == null) { if (held(p, BarbAssault.POISON_FOOD[heard]) == 0) restock(bot, machine, BarbAssault.POISON_FOOD, "stocking up on poisoned food"); return }
        tried(bot, s)
        click(bot, "poisoning a healer ${target.clientIndex}") { bot.useItemOn(BarbAssault.POISON_FOOD[heard], target) }
    }

    // the arena's fixed objects, relative to its region's south-west corner (dump.json placements)
    private val LAUNCHERS = listOf(Pair(21, 34), Pair(40, 34))
    private val MUSHROOMS = listOf(Pair(13, 29), Pair(13, 34), Pair(14, 37), Pair(17, 21), Pair(18, 41), Pair(20, 19), Pair(23, 17),
        Pair(36, 17), Pair(40, 20), Pair(43, 25), Pair(44, 21), Pair(46, 28), Pair(47, 39), Pair(49, 32))
    private val LAVA = listOf(Pair(12, 35), Pair(15, 25), Pair(16, 19), Pair(16, 43), Pair(45, 43), Pair(49, 27), Pair(50, 34),
        Pair(11, 27), Pair(14, 39), Pair(38, 17), Pair(45, 40), Pair(50, 30))
    private val POISON = listOf(Pair(10, 30), Pair(12, 25), Pair(12, 38), Pair(18, 18), Pair(41, 17), Pair(44, 24), Pair(45, 38),
        Pair(51, 32), Pair(10, 32), Pair(14, 22), Pair(46, 25), Pair(48, 36))
}

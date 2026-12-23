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
 * sharper bot calls sooner, fumbles less and waits less ([Competence]). Their levels are the team's people's, or what
 * the wave asks where that is more ([fit]).
 */
object BarbAssaultBots : PopulationController("ba") {
    override val spawnArea = ZoneBorders(2590, 5261, 2596, 5265)
    private val LOBBY_CENTRE = Location(2593, 5263, 0)
    private const val DRAFTED = "ba:drafted"
    private const val CALLED_AT = "ba:called-at"
    private const val GUESS = "ba:guess"

    override fun peopleAround(): Boolean = people().any { BASessions.of(it) != null || it.location.regionId == 10322 }

    // the lobby's crowd is a bell curve about the people in it, one in a full crowd maxed
    override fun newProfile(): BotProfile {
        val around = people().filter { it.location.regionId == LOBBY_CENTRE.regionId }
        return profile(Levels.matched(around, bots.size)?.let { Levels.centreFor(it) } ?: Random.nextInt(60, 90), Competence.roll())
    }

    private fun profile(centre: Int, competence: Competence): BotProfile {
        val levels = Levels.combat(centre, 10)
        return BotProfile("barbarian", levels, Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.5, competence)
    }

    /** What a wave asks of the barbarian fighting it, as the centre of its combat skills (ours): 40 on the first, 65 on the tenth. */
    private fun floor(wave: Int) = 37 + (wave * 2.8).toInt()

    /**
     * [team]'s barbarians for [wave], out of sight before it starts: each a level near the people's, never one too weak
     * for the wave; one already strong enough for it and near them keeps what it has. Their role levels are the people's.
     */
    fun fit(team: Map<Player, Role>, wave: Int) {
        val people = team.keys.filter { !it.isArtificial }
        for ((n, bot) in bots.filter { it.player in team }.withIndex()) {
            val centre = maxOf(floor(wave), Levels.centreFor(Levels.matched(people, n) ?: continue))
            val now = Levels.centreFor(bot.player.properties.currentCombatLevel)
            if (bot.memory[FITTED] != true || now < floor(wave) - 5) refit(bot, profile(centre, bot.profile.competence))
            bot.memory[FITTED] = true
            val role = team.getValue(bot.player)
            BarbAssault.setLevel(bot.player, role, people.maxOf { p -> Role.values().maxOf { BarbAssault.level(p, it) } })
        }
    }
    private const val FITTED = "ba:fitted"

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
    }

    override fun committed(bot: MinigameBot): Boolean =
        BASessions.of(bot.player) != null || BALobby.teamOf(bot.player) != null || bot.memory[DRAFTED] == true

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
        if (!bot.ready()) return
        val open = open(s)
        if (!open && call(bot, s, role)) return // nothing is left to call about once only the queen stands
        if (bot.hp < bot.maxHp * 0.35 && !(open && s.player(Role.HEALER)?.isArtificial != false) && !s.medicUntil.containsKey(p) && bot.now >= (bot.memory["medicAt"] as? Int ?: 0)) {
            bot.memory["medicAt"] = bot.now + 10
            horn(bot, "medic")
            if (s.queenOut) bot.nextAct = bot.now + 1 else bot.acted()
            return
        }
        // the queen's eggs come before all else, and nobody dithers over them
        if (s.queenOut && eggs(bot, s, role)) return
        if (open || s.queenOut && ownDead(s, role)) { queenDuty(bot, s, role); return }
        if (!s.queenOut && bot.fumble()) return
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

    /** Calls to its partner once the new call is up, after its reaction time; now and then calls wrong and corrects. */
    private fun call(bot: MinigameBot, s: BASession, role: Role): Boolean {
        val ch = role.calls.ordinal
        if (s.called[ch] == s.correct[ch]) return false
        val last = bot.memory[CALLED_AT] as? Int ?: 0
        if (bot.now - last < 3) return false
        val opts = OPTIONS.getValue(role)
        // Correct a bad call before a partner acts on another wrong instruction.
        val correction = s.called[ch] >= 0
        val choice = if (!correction && Random.nextDouble() < bot.profile.competence.mistakeRate) Random.nextInt(opts.size) else s.correct[ch]
        bot.memory[CALLED_AT] = bot.now
        horn(bot, opts[choice])
        bot.acted()
        return true
    }

    private fun horn(bot: MinigameBot, option: String) {
        val id = BarbAssault.hornOf(bot.player) ?: return
        val slot = bot.player.inventory.getSlot(Item(id))
        if (slot >= 0) bot.interact(bot.player.inventory.get(slot), option)
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------

    private fun item(p: Player, id: Int): Item? = p.inventory.getSlot(Item(id)).takeIf { it >= 0 }?.let { p.inventory.get(it) }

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
        Role.COLLECTOR -> false // the launcher's red and green eggs are for them all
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
            Role.COLLECTOR -> if (s.stock[3] < 5) nearestObj(bot, s, LAUNCHERS)?.let { click(bot, "loading the launcher") { bot.useItemOn(mine, it) }; return true }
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
        if (role == Role.COLLECTOR && !open && s.stock[3] > 0 && (s.stock[0] > 0 || !redToFetch(bot, s))) {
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

    /** Whether the collector has red eggs to load, or to fetch as called: two of them kill a runner. */
    private fun redToFetch(bot: MinigameBot, s: BASession) = held(bot.player, BarbAssault.RED_EGG) > 0 ||
        bot.player.inventory.freeSlots() > 1 && heard(bot, s, Role.COLLECTOR) == 0 && s.eggs.any { it.isActive && it.id == BarbAssault.RED_EGG }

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
     * The launcher, for whoever has nothing of its own left to do: at a runner about to escape first, then the bots' own
     * Penance; a person's are left to the person for the wave's first minutes.
     */
    private fun launcher(bot: MinigameBot, s: BASession): Boolean {
        val late = bot.now - s.startedAt > LEAVE_TO_PEOPLE
        val kinds = listOf(Kind.RUNNER, Kind.HEALER, Kind.RANGER, Kind.FIGHTER).filter { k ->
            val alive = s.alive(k)
            alive.isNotEmpty() && (late || s.player(k.role())?.isArtificial != false || k == Kind.RUNNER && alive.any { s.rel(it.location).second < 24 })
        }
        for (k in kinds) {
            // poison is wasted on a runner (its healers mend it) and on one already poisoned
            if (k == Kind.HEALER && s.stock[1] > 0 && s.alive(k).any { it !in s.eggPoison }) return fire(bot, s, 1, k)
            if (s.stock[0] > 0) return fire(bot, s, 0, k)
            if (s.stock[1] > 0) return fire(bot, s, 1, k)
        }
        return false
    }
    private const val LEAVE_TO_PEOPLE = 250

    // ---- attacker ----------------------------------------------------------------------------------------------------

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
            else if (foes.isEmpty()) launcher(bot, s)
            return
        }
        val want = intArrayOf(WeaponInterface.STYLE_CONTROLLED, WeaponInterface.STYLE_ACCURATE, WeaponInterface.STYLE_AGGRESSIVE, WeaponInterface.STYLE_DEFENSIVE)[heard]
        val current = p.properties.attackStyle
        if (current == null || current.style != want) {
            p.properties.combatPulse.stop()
            // as clicking the style button: the weapon's bonus type stays
            p.properties.attackStyle = WeaponInterface.AttackStyle(want, current?.bonusType ?: WeaponInterface.BONUS_SLASH)
            bot.acted()
            return
        }
        val on = p.properties.combatPulse.getVictim() as? NPC
        if (p.properties.combatPulse.isAttacking && on != null) { if (on in foes) { tried(bot, s); return } else p.properties.combatPulse.stop() }
        // two attackers take a creature each
        val taken = s.members.entries.filter { it.key !== p && it.value == Role.ATTACKER }.mapNotNull { it.key.properties.combatPulse.getVictim() }
        val target = foes.minByOrNull { it.location.getDistance(p.location) + if (it in taken && foes.size > 1) 20 else 0 }
        if (target != null) { bot.attack(target); bot.acted(); return }
        if (launcher(bot, s)) return
        // the next of them come out of the north-west caves
        if (!bot.busy()) { val post = s.at(21, 40); if (!bot.near(post, 4)) { bot.walkTo(post); bot.task = "waiting at the caves" } }
        bot.acted()
    }

    // ---- collector ---------------------------------------------------------------------------------------------------

    private fun collector(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (bot.busy()) return
        if (inInventory(p, BarbAssault.BLUE_EGG)) { p.inventory.remove(Item(BarbAssault.BLUE_EGG)); bot.acted(); return } // blue eggs are binned, never fired
        // the launcher short of a colour in the pack: load it, sooner when it is at hand
        val at = nearestObj(bot, s, LAUNCHERS)?.let { bot.near(it.location, 8) } == true
        for (e in intArrayOf(BarbAssault.RED_EGG, BarbAssault.GREEN_EGG)) {
            val stock = s.stock[if (e == BarbAssault.RED_EGG) 0 else 1]
            val held = p.inventory.getAmount(Item(e))
            if (held > 0 && stock < 5 && (at || held >= 3 && stock <= 2)) { load(bot, s, e); return }
        }
        // a runner about to get away is worth an egg before the next pick-up
        if (s.stock[0] > 0 && s.alive(Kind.RUNNER).any { s.rel(it.location).second < 26 } && at) { fire(bot, s, 0, Kind.RUNNER); return }
        val heard = heard(bot, s, Role.COLLECTOR)
        if (heard >= 0 && p.inventory.freeSlots() > 1) {
            val egg = s.eggs.filter { it.isActive && it.id == BarbAssault.EGGS[heard] }.minByOrNull { it.location.getDistance(p.location) }
            if (egg != null) { tried(bot, s); bot.task = "collecting eggs"; bot.interact(egg, "take"); bot.acted(); return }
        }
        if (launcher(bot, s)) return
        // the bag's eggs, for the launcher or the pack's room
        val bagged = core.api.getAttribute(p, BASessions.BAG, 0)
        if (bagged > 0 && p.inventory.freeSlots() > bagged) { BarbAssault.COLLECTION_BAGS.toList().firstNotNullOfOrNull { item(p, it) }?.let { bot.interact(it, "empty"); bot.acted(); return } }
        for (e in intArrayOf(BarbAssault.RED_EGG, BarbAssault.GREEN_EGG)) if (inInventory(p, e) && s.stock[if (e == BarbAssault.RED_EGG) 0 else 1] < 5) { load(bot, s, e); return }
        // near the fight, where the next eggs fall, and out of it
        s.player(Role.ATTACKER)?.let { if (!bot.near(it.location, 7)) bot.walkTo(it.location.transform(Random.nextInt(2, 6), Random.nextInt(-5, -1), 0)) }
        bot.acted(2)
    }

    private fun load(bot: MinigameBot, s: BASession, egg: Int) {
        val l = nearestObj(bot, s, LAUNCHERS) ?: return
        bot.task = "loading the launcher"
        use(bot, egg, l)
    }

    // ---- defender ----------------------------------------------------------------------------------------------------

    /**
     * Where good bait goes to walk a runner from either north-east cave on to the east trap: beside the trap first, then
     * back up the way they come, each pile in smelling range of where the last one leaves them, the last by the west cave.
     * A novice only knows the trap.
     */
    private val TRAIL = listOf(Pair(44, 34), Pair(41, 37), Pair(40, 39), Pair(37, 45))

    private fun defender(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (bot.busy()) return
        val runners = s.alive(Kind.RUNNER)
        val toCome = Kind.initial(Kind.RUNNER, s.wave) + Kind.reserve(Kind.RUNNER, s.wave) - (s.spawned[Kind.RUNNER] ?: 0)
        if (runners.isEmpty() && toCome <= 0) { if (!launcher(bot, s)) bot.acted(2); return }
        val heard = heard(bot, s, Role.DEFENDER)
        val held = BarbAssault.BAIT.map { p.inventory.getAmount(Item(it)) }
        if (held.any { it == 0 } && (heard < 0 || held[heard] == 0)) {
            val m = obj(s, 34, 14) ?: return
            bot.task = "stocking up on bait"
            // room for all three: what is left of the others goes back
            if (p.inventory.freeSlots() < 3) held.indices.maxByOrNull { held[it] }?.let { p.inventory.remove(Item(BarbAssault.BAIT[it], held[it])) }
            bot.interact(m, "stock-up"); bot.acted(); return
        }
        // the runner furthest down its way out, past the trail: turned back with bad bait, or coaxed on with good
        val sharp = s.queenOut || bot.profile.competence.ordinal >= Competence.AVERAGE.ordinal
        val stray = runners.filter { s.rel(it.location).second in 15..33 }.minByOrNull { it.location.y }
        // the trap mended when it is broken, and by the sharp before it breaks, while no runner is at it
        val east = s.at(45, 34)
        val atTrap = runners.any { it.location.withinDistance(east, 6) }
        if (s.trapCharges[1] == 0 || s.trapCharges[1] == 1 && sharp && !atTrap && stray == null) {
            bot.task = "mending the trap"
            getScenery(east)?.let { bot.interact(it, "fix") }; bot.acted(); return
        }
        if (heard < 0) { if (!bot.near(s.at(42, 35), 4)) bot.walkTo(s.at(42, 35)); return } // no call: dropping now would be a guess
        val want = minOf(if (sharp) 2 else 1, runners.size + toCome)
        // the trap last as well as first: of what it smells a runner goes for the newest
        for ((n, at) in (if (sharp) TRAIL + TRAIL[0] else TRAIL.take(1)).withIndex()) {
            val spot = s.at(at.first, at.second)
            if (s.baits.count { it.good && it.item.isActive && it.item.location.withinMaxnormDistance(spot, 1) } >= want + (if (n == TRAIL.size || !sharp) 1 else 0)) continue
            if (n > 0 && stray != null) break
            if (!bot.near(spot, 0)) { bot.task = "laying bait"; bot.walkTo(spot); bot.acted(); return }
            lay(bot, s, BarbAssault.BAIT[heard])
            return
        }
        if (stray != null) {
            val bad = BarbAssault.BAIT.indices.firstOrNull { it != heard && held[it] > 0 }
            if (s.baits.any { it.item.isActive && it.item.location.withinDistance(stray.location, 4) }) { bot.acted(1); return }
            // almost out: bad bait below it turns it back; else good bait a few tiles on toward the nearer trap, and again from there
            // (not with the queen up: its escape costs nothing on wave 10, and turned back it would only go on protecting her)
            val back = sharp && bad != null && s.rel(stray.location).second < 22 && !s.queenOut
            val at = if (back) stray.location.transform(0, -3, 0) else towardTrap(s, stray.location)
            bot.task = if (back) "heading a runner off" else "leading a runner to a trap"
            if (!bot.near(at, 1)) { bot.walkTo(at); bot.acted(); return }
            lay(bot, s, BarbAssault.BAIT[if (back) bad!! else heard])
            return
        }
        if (launcher(bot, s)) return
        bot.acted(1)
    }

    /** Where a runner at [from] smells the next bait on its way to the nearer trap that works: beside the trap once that is in range. */
    private fun towardTrap(s: BASession, from: Location): Location {
        val trap = s.traps.indices.filter { s.trapCharges[it] > 0 }.map { s.traps[it] }.minByOrNull { it.getDistance(from) } ?: s.traps[1]
        val beside = trap.transform(Integer.signum(from.x - trap.x), if (from.x == trap.x) Integer.signum(from.y - trap.y) else 0, 0)
        if (beside.withinDistance(from, 4)) return beside
        return from.transform((beside.x - from.x).coerceIn(-3, 3), (beside.y - from.y).coerceIn(-2, 2), 0)
    }

    private fun lay(bot: MinigameBot, s: BASession, bait: Int) {
        item(bot.player, bait)?.let { bot.interact(it, "drop") }
        val g = guess(bot, s)
        if (g.bait == null && g.value >= 0 && bait == BarbAssault.BAIT[g.value]) g.bait = s.baits.lastOrNull()
        bot.acted()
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
                (s.medicUntil.containsKey(it) || it.skills.lifepoints < (it.skills.maximumLifepoints * low).coerceAtLeast(if (s.queenOut) 27.0 else 0.0)) }
            .minByOrNull { it.skills.lifepoints + if (it.isArtificial) 200 else 0 } ?: return false
        if (vial == BarbAssault.VIALS[0]) fill(bot, s)
        else if (s.queenOut) click(bot, "healing ${hurt.username}") { bot.useItemOn(vial, hurt) }
        else { bot.task = "healing ${hurt.username}"; use(bot, vial, hurt) }
        return true
    }

    private fun healer(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (mend(bot, s)) return
        val vial = BarbAssault.VIALS.firstOrNull { inInventory(p, it) }
        if (bot.busy()) return
        val machine = obj(s, 35, 14)
        if (vial == null) { machine?.let { bot.interact(it, "take-vial") }; bot.acted(); return }
        val foes = s.alive(Kind.HEALER)
        if (foes.isEmpty()) {
            // a lull: the vial filled for the next hurt, then the launcher
            if (vial == BarbAssault.VIALS[0] || s.wave == 10 && vial != BarbAssault.VIALS[4]) { fill(bot, s); return }
            if (!launcher(bot, s)) bot.acted(1)
            return
        }
        val heard = heard(bot, s, Role.HEALER)
        if (heard < 0) { if (BarbAssault.POISON_FOOD.any { !inInventory(p, it) }) { machine?.let { bot.interact(it, "stock-up") }; bot.acted() }; return }
        val food = BarbAssault.POISON_FOOD[heard]
        if (!inInventory(p, food)) {
            bot.task = "stocking up on poisoned food"
            if (p.inventory.freeSlots() < 3) for (f in BarbAssault.POISON_FOOD) p.inventory.remove(Item(f, p.inventory.getAmount(Item(f))))
            machine?.let { bot.interact(it, "stock-up") }; bot.acted(); return
        }
        // keep every Penance healer poisoned, the least poisoned first
        val target: NPC = foes.minByOrNull { (s.poison[it] ?: 0) * 10 + it.location.getDistance(p.location) }!!
        tried(bot, s)
        bot.task = "poisoning a healer"
        use(bot, food, target)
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

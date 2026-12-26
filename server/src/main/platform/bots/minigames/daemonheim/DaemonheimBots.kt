package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.FightRoom
import content.minigame.dungeoneering.FollowTheLeader
import content.minigame.dungeoneering.GhostsPuzzle
import content.minigame.dungeoneering.MercenaryLeader
import content.minigame.dungeoneering.Monsters
import core.game.node.entity.player.link.emote.Emotes
import content.minigame.dungeoneering.Binds
import content.minigame.dungeoneering.Bosses
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.DgSpellbook
import content.minigame.dungeoneering.Supplies
import core.api.EquipmentSlot
import core.api.equipSlot
import core.cache.def.impl.ItemDefinition
import content.minigame.dungeoneering.Dungeon
import core.game.node.item.GroundItemManager
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.DungeonMonster
import content.minigame.dungeoneering.Necrolord
import content.minigame.dungeoneering.TrioMember
import core.game.node.entity.combat.CombatStyle
import content.minigame.dungeoneering.Parties
import content.minigame.dungeoneering.Provisions
import content.minigame.dungeoneering.RuneboundBehemoth
import content.minigame.dungeoneering.WarpedGulega
import content.minigame.dungeoneering.WorldGorger
import content.minigame.dungeoneering.FamishedEye
import content.minigame.dungeoneering.YkLagor
import content.minigame.dungeoneering.SeekerSentinel
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.SleepingGuards
import content.minigame.dungeoneering.WaitingRooms
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinder
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import content.skill.magic.homeTeleport
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import kotlin.math.abs
import kotlin.random.Random

/**
 * Daemonheim's regulars: scripted bots in the castle hall and its waiting rooms, so the lobby has people in it and a
 * party can be joined there. Each carries the ring of kinship alone, has its own Dungeoneering level near that of the
 * people there, and has bound what a delver of that level would have ([binds]). Some wait in
 * the waiting room their level opens ([WaitingRooms]); once a person has waited a few seconds in one, others walk in by its
 * barrier one after another until the team is full ([organise]). The rest stand in the hall in Dungeoneering parties listed
 * in the Group Finder (people and bots welcome), which a person joins from Open groups: he is made leader, the bots stand
 * by him and go into a waiting room with him, and the party climbs down with him. A
 * party of bots alone never goes down: after a while waiting it walks to the entrance and is gone, as a party going
 * down is, and new faces come in. On a floor with a person, a bot arms itself from the start room's tables, leaving the
 * best to him, then plays the floor as he does: it looks into rooms, clears them, fetches keys and opens doors, works what
 * puzzles it can ([DungeonExplorer]), never far from him, one of them always near. It comes when he stands at the boss's
 * door or his fight goes badly ([rally]), fights what he fights and the boss, by that boss's own ways ([BossSense]), eats the
 * floor's food and picks up more, and at the end climbs the
 * boss's ladder once he has, leaving with him; a floor with no person left, it leaves.
 */
object DaemonheimBots : PopulationController("dg") {
    /** The castle hall, inside its doors: where a bot logs in. */
    override val spawnArea = ZoneBorders(3443, 3728, 3456, 3736)
    private val HALL_SPOT = Location(3449, 3732, 0)
    // some of the hall's free tiles are walled in: a bot logging in there would never get anywhere
    override fun spawnLoc(): Location = (0 until 10).map { spawnArea.randomWalkableLoc }.firstOrNull { l -> Pathfinder.find(l, HALL_SPOT).let { it.isSuccessful && !it.isMoveNear } } ?: HALL_SPOT
    /** Ticks a party of bots alone waits in the hall before going down (ours). */
    private val PARTY_WAIT = 300..900
    /** The empty room it is on its way to wait in. */
    private const val ROOM = "dg:room"
    private const val WAIT_UNTIL = "dg:wait-until"
    private const val FLOOR = "dg:floor"

    // a bell curve about the people at the castle, in combat and in Dungeoneering: a companion of a far lower Dungeoneering
    // level would keep them off their own floors
    override fun newProfile(): BotProfile {
        fitting?.let { team ->
            // for a team short of a companion: no level of it holds them back or makes the floor's monsters too much for them
            val levels = Levels.combat(Levels.centreFor(team.minOf { it.properties.currentCombatLevel } + Random.nextInt(-5, 11)), 4).toMutableMap()
            levels += trades(team.maxOf { it.skills.getStaticLevel(Skills.DUNGEONEERING) })
            levels[Skills.SLAYER] = team.maxOf { it.skills.getStaticLevel(Skills.SLAYER) }
            levels[Skills.DUNGEONEERING] = (team.maxOf { it.skills.getStaticLevel(Skills.DUNGEONEERING) } + Random.nextInt(0, 11)).coerceAtMost(120)
            return BotProfile("delver", levels, 0, 0.5, Competence.roll())
        }
        val around = people().filter { Parties.PENINSULA.insideBorder(it.location) }
        val place = bots.size
        val dg = if (around.isEmpty()) Random.nextInt(20, 121)
            else if (Levels.maxed(place)) 120
            else (around[place % around.size].skills.getStaticLevel(Skills.DUNGEONEERING) + Random.nextInt(-4, 16)).coerceIn(20, 120)
        val centre = Levels.matched(around, place)?.let { Levels.centreFor(it).coerceAtLeast(35) } ?: (40 + dg / 2).coerceAtMost(99)
        val levels = Levels.combat(centre, 8).toMutableMap()
        levels += trades(dg)
        // the Slayer creatures of a floor come by the Slayer level of the person it is made for: a companion can fight them too
        levels[Skills.SLAYER] = if (around.isEmpty()) Levels.around(dg.coerceAtMost(90), 12) else around[place % around.size].skills.getStaticLevel(Skills.SLAYER)
        levels[Skills.DUNGEONEERING] = dg
        return BotProfile("delver", levels, 0, 0.5, Competence.roll())
    }

    /** The trades a floor's doors and puzzles ask for, about the Dungeoneering level [dg] of one who has done them there (ours). */
    private fun trades(dg: Int): Map<Int, Int> = TRADES.associateWith { Levels.around(dg.coerceAtMost(90), 12) }
    private val TRADES = intArrayOf(Skills.COOKING, Skills.WOODCUTTING, Skills.FLETCHING, Skills.FISHING, Skills.FIREMAKING, Skills.CRAFTING, Skills.SMITHING, Skills.MINING,
        Skills.HERBLORE, Skills.AGILITY, Skills.THIEVING, Skills.FARMING, Skills.RUNECRAFTING, Skills.HUNTER, Skills.CONSTRUCTION).toList()

    // the ring of kinship alone: everything else is the floor's (Dungeon.canEnter)
    override fun dress(bot: MinigameBot) {
        bot.player.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        setAttribute(bot.player, "/save:dg:unlocked", Floors.deepest(bot.level(Skills.DUNGEONEERING)))
        setAttribute(bot.player, "/save:dg:complexity", 6)
        val archer = bots.count { Binds.ammo(it.player).isNotEmpty() } * 3 <= bots.size - 1 // one in three, so most parties have one
        val tier = minOf(bot.level(if (archer) Skills.RANGE else Skills.ATTACK) / 10, bot.level(Skills.DEFENCE) / 10, 1 + bot.level(Skills.DUNGEONEERING) / 13).coerceIn(0, 8)
        Binds.keep(bot.player, binds(bot, archer, tier), if (archer) bound("${Supplies.METALS[tier]} arrows") else null)
    }

    private fun bound(name: String): Int? = Supplies.byName[name]?.let { Binds.boundOf[it] }

    /** What the bot has bound: a weapon (one in three a bow, with a blade in the pack for when the arrows are gone), then armour, as many as its Dungeoneering level takes in, of a tier it can use (ours). */
    private fun binds(bot: MinigameBot, archer: Boolean, tier: Int): List<Int> {
        val kit = if (archer) listOf("${Supplies.METALS[tier]} longsword", "${Supplies.WOODS[tier]} shortbow") + listOf("body", "chaps", "coif", "vambraces").map { "${Supplies.LEATHERS[tier]} $it" }
            else (listOf(listOf("longsword", "battleaxe", "warhammer", "rapier").random()) + listOf("platebody", "platelegs", "full helm", "kiteshield")).map { "${Supplies.METALS[tier]} $it" }
        return kit.mapNotNull(::bound).take(Binds.active(bot.player))
    }

    private fun quiver(p: Player): Int = p.equipment[EquipmentSlot.AMMO.ordinal]?.amount ?: 0

    /** Whether it fights from a distance: a bow in hand. */
    internal fun archer(p: Player): Boolean = p.equipment[EquipmentSlot.WEAPON.ordinal]?.name?.contains("bow") == true

    override fun committed(bot: MinigameBot): Boolean = Dungeon.of(bot.player) != null || Parties.group(bot.player)?.let { g -> Parties.members(g).any { !it.isArtificial } } == true

    /** One in a party goes with it, and sits in it there (GroupFinder.arrived). */
    override fun inGame(bot: MinigameBot): Boolean = Dungeon.of(bot.player) != null

    override fun remember(bot: MinigameBot, o: org.json.simple.JSONObject) { for (k in listOf(TO, ROOM)) o[k] = (bot.memory[k] as? WaitingRooms.Room)?.group }
    override fun recall(bot: MinigameBot, o: org.json.simple.JSONObject) { for (k in listOf(TO, ROOM)) (o[k] as? String)?.let { bot.memory[k] = WaitingRooms.of(it) } }

    /** The people a bot is being made for ([organise]), while it is. */
    private var fitting: List<Player>? = null
    /** When the next bot may set out for each waiting room. */
    private val nextOut = HashMap<WaitingRooms.Room, Int>()

    /** Companions for the people in the waiting rooms: one at a time from the hall, a few ticks apart; a newcomer of their level in the place of one who is not, when nobody in the hall suits. */
    override fun organise() {
        if (wanted == 0) return
        for (room in WaitingRooms.ROOMS) {
            val (team, places) = WaitingRooms.wanting(room) ?: continue
            if (now < (nextOut[room] ?: 0) || bots.count { it.memory[TO] === room && WaitingRooms.roomAt(it.player.location) !== room } >= places) continue
            nextOut[room] = now + OUT_EVERY.random()
            val people = team.filter { !it.isArtificial }
            val free = bots.filter { b -> !b.retiring && !committed(b) && b.memory[TO] == null && WaitingRooms.roomAt(b.player.location).let { it == null || WaitingRooms.wanting(it) == null } }
            val bot = free.filter { WaitingRooms.fits(it.player, people, room) }.randomOrNull() ?: newcomer(people, free) ?: continue
            bot.memory[TO] = room
            bot.nextAct = now
        }
    }
    private const val TO = "dg:to"

    /** One of [people]'s level, in the place of one of the [free]; null when the castle is full of bots that are not. */
    private fun newcomer(people: List<Player>, free: List<MinigameBot>): MinigameBot? {
        if (people.isEmpty()) return null
        val out = free.randomOrNull()
        if (out == null && bots.size >= wanted) return null
        out?.retiring = true
        fitting = people
        return try { spawn() } finally { fitting = null }
    }

    /** One who keeps the group from none of its floors, or a newcomer who does. */
    override fun companion(free: List<Player>, team: List<Player>): Player? = free.firstOrNull { WaitingRooms.suits(it, team) }
        ?: newcomer(team.filter { !it.isArtificial }, bots.filter { !it.retiring && !committed(it) && it.memory[TO] == null })?.player
    /** Ticks between two bots setting out for a waiting room (ours). */
    private val OUT_EVERY = 1..3

    /** Through [room]'s barrier as anyone goes: walked up to, then passed; out of another room first. */
    private fun goInto(bot: MinigameBot, room: WaitingRooms.Room) {
        val p = bot.player
        bot.task = "going into the ${room.group} room"
        val here = WaitingRooms.roomAt(p.location)
        if (here != null) WaitingRooms.pass(p, here.group)
        else if (bot.near(room.outside, 1)) WaitingRooms.pass(p, room.group)
        else bot.walkTo(room.outside)
    }

    override fun leaving(bot: MinigameBot) { Parties.group(bot.player)?.let { Parties.leave(bot.player) } }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        Dungeon.of(p)?.let { inFloor(bot, it); return }
        if (!bot.ready() || bot.busy()) return
        bot.acted()
        val room = WaitingRooms.roomAt(p.location)
        val g = Parties.group(p)
        // a person in the party leads it: the bots stand by him until he climbs down (Dungeoneering.climbDown takes them)
        val person = g?.let { Parties.members(it).firstOrNull { m -> !m.isArtificial } }
        if (person != null) {
            bot.memory.remove(TO)
            if (g.leader == p.name) Parties.promote(p, person.name)
            // into a waiting room with him, and out again; one who may not leaves the place to others
            val his = Parties.members(g).filter { !it.isArtificial }.firstNotNullOfOrNull { WaitingRooms.roomAt(it.location) }
            if (his != null && his !== room) { if (WaitingRooms.why(p, his) != null) Parties.leave(p) else goInto(bot, his); return }
            if (his == null && room != null) { WaitingRooms.pass(p, room.group); return }
            bot.task = "waiting for ${person.username}"
            bot.idleAround(person.location, 3)
            return
        }
        (bot.memory[TO] as? WaitingRooms.Room)?.let { to ->
            if (to !== room && WaitingRooms.wanting(to) != null) {
                if (g != null) Parties.leave(p) // a party of bots alone: the rest of it forms another
                goInto(bot, to); return
            }
            bot.memory.remove(TO)
        }
        if (room != null) { wait(bot, room); return }
        if (g == null) { chooseWhere(bot); return }
        val until = bot.memory[WAIT_UNTIL] as? Int ?: (now + PARTY_WAIT.random()).also { bot.memory[WAIT_UNTIL] = it }
        if (now >= until) { goDown(bot); return }
        bot.task = "waiting in a party"
        bot.idleAround(HALL_SPOT, 5)
    }

    /** A free bot: into a waiting room it may use (half of them), else a party in the hall that takes it, or its own. */
    private fun chooseWhere(bot: MinigameBot) {
        val p = bot.player
        // Keep a joinable party in the hall unless a person is waiting for this bot in a waiting room.
        val waiting = WaitingRooms.people()
        val rooms = WaitingRooms.ROOMS.filter { WaitingRooms.why(p, it) == null }
        val recruiting = GroupFinder.groups.values.any { it.activity.key == Parties.ACTIVITY &&
            it.state == GroupFinder.FORMING && it.members.size < it.size }
        val waitsIn = bot.memory[ROOM] as? WaitingRooms.Room
        if (waitsIn != null && waitsIn in rooms) { goInto(bot, waitsIn); return }
        // where people wait, bots come as the room calls them ([organise])
        if (recruiting && Random.nextBoolean()) {
            val room = rooms.filter { waiting[it] == 0 }.randomOrNull()
            if (room != null) { bot.memory[ROOM] = room; goInto(bot, room); return }
        }
        val a = Activities.get(Parties.ACTIVITY) ?: return
        val open = GroupFinder.groups.values.firstOrNull { it.activity === a && it.state == GroupFinder.FORMING && it.members.size < it.size &&
            it.members.all { m -> m.player?.isArtificial == true } && GroupFinder.join(p, it) == null }
        if (open != null) { bot.task = "joined a party"; return }
        GroupFinder.create(p, a, size = Floors.MAX_PARTY, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit, first = -1)
        bot.task = "leading a party"
    }

    /** In a waiting room: standing about until the room teams it up with a person; with none for a while, out again. */
    private fun wait(bot: MinigameBot, room: WaitingRooms.Room) {
        val until = bot.memory[WAIT_UNTIL] as? Int ?: (now + PARTY_WAIT.random()).also { bot.memory[WAIT_UNTIL] = it }
        if (now >= until && WaitingRooms.people()[room] == 0) { bot.memory.remove(WAIT_UNTIL); bot.gamesPlayed++; WaitingRooms.pass(bot.player, room.group); return }
        bot.memory.remove(ROOM)
        bot.task = "waiting for the ${room.group} floors"
        bot.idleAround(room.inside, 2)
    }

    /** A party of bots alone goes down: to the entrance, then gone (retired), as a party climbing down leaves the hall. */
    private fun goDown(bot: MinigameBot) {
        val entrance = RegionManager.getObject(Location(3444, 3730, 0))
        if (entrance != null && !bot.near(entrance.location, 1)) { bot.walkTo(entrance.location); bot.task = "going down"; return }
        Parties.leave(bot.player)
        bot.memory.remove(WAIT_UNTIL)
        bot.gamesPlayed = bot.gamesToPlay
        bot.retiring = true
    }

    /** On a floor: fight in the room it is in, come when it is needed, else its own work ([DungeonExplorer]) or beside the person; eat, and leave with him at the end. */
    private fun inFloor(bot: MinigameBot, d: Dungeon) {
        val p = bot.player
        val person = d.players.firstOrNull { !it.isArtificial && Parties.isLeader(it) } ?: d.players.firstOrNull { !it.isArtificial }
        if (person == null) { Parties.leave(p); bot.gamesPlayed++; return }
        if (bot.memory[FLOOR] !== d) { bot.memory[FLOOR] = d; for (k in listOf(TAKEN, LEFT, FISH, TRIES, WORN, CUT_AT, HOMEWARD, STALL, BEYOND)) bot.memory.remove(k) }
        if (FloorEnd.ended(d)) { FloorEnd.choice(d, person.name)?.let { FloorEnd.choose(p, it) }; return }
        val sense = BossSense.of(bot, d)
        if (sense != null) sense.pray() else BossSense.rest(bot)
        tiptoe(bot, d)
        if (hide(bot, d) || sidestep(bot, d) || dodge(bot, d) || sense?.clear() == true) return
        if (eat(bot)) return
        if (!bot.ready()) return
        // out through a gap in some room's wall: there is no way back but the book's home teleport
        val mine = d.map.roomAt(p.location) ?: run { if (!bot.busy()) { bot.task = "teleporting to the start room"; homeTeleport(p, d.home); bot.acted(HOME_TICKS) }; return }
        val his = d.map.roomAt(person.location) ?: mine
        if (d.cleared && mine == d.layout.boss && FloorEnd.ready(d, person.name)) { climb(bot, d); return }
        if (mine == his) bot.memory.remove(HOMEWARD)
        val help = d.helpFor(p)
        // needed elsewhere: it goes, and what is left in this room stays in it
        val rally = if (help != null) null else rally(d, bot, person, his)
        val left = rally != null && rally != mine
        if (left) DungeonExplorer.drop(bot)
        if (!left && (sense?.work() == true || crystal(bot, d, mine))) return
        // an empty quiver first: there is no fighting without it
        if (!left && archer(p) && quiver(p) == 0 && !bot.busy()) {
            if (arm(bot, d, person, mine)) return
            p.inventory.toArray().firstOrNull { it != null && it.name.contains("longsword") }?.let { bot.task = "drawing its sword"; if (bot.wield(it.id)) { bot.acted(); return } }
        }
        // beside the person his fight is the party's; in another room the fight is the companion's who has been here longest
        val lead = if (his == mine) person else d.players.first { it.isArtificial && d.map.roomAt(it.location) == mine }
        // a boss may be out of all reach for a while: its own ways say what to do then
        val target = if (left) null else foe(d, mine, p, lead, archer(p), sense)?.takeIf { mine == d.layout.boss || gettingAt(bot, it) }
        if (target != null) {
            // together on one monster; what fell while the rest of the room stands is left for later
            val on = p.properties.combatPulse.getVictim()
            // an eye of World-gorger's to shut comes before him, and whatever else the boss's ways ask for first
            val first = on !== target && ((target as? DungeonMonster)?.fight is FamishedEye || target === sense?.pick())
            if (first || !p.properties.combatPulse.isAttacking || on == null || on !is NPC || !on.isActive || on.skills.lifepoints <= 0 || !hurtable(d, mine, on)) { bot.attack(target); bot.acted() }
            return
        }
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        if (bot.busy()) return
        if (left) { bot.acted(); bot.task = "coming to ${person.username}"; follow(bot, d, mine, rally!!, his); return }
        if (arm(bot, d, person, mine)) return
        bot.acted()
        if (help != null) {
            if (mine != help.destination) { follow(bot, d, mine, help.destination, his); return }
            val item = help.key
            val tool = help.tool
            if (tool != null && !help.collected) {
                bot.task = "collecting a tool from the start room"
                if (bot.near(tool.location, 1)) d.collectTool(p, help) else bot.walkTo(tool.location)
            } else if (item != null) {
                bot.task = "fetching a party key"
                if (DungeonWays.there(bot, d, mine, item.location, 1)) bot.pickUp(item) else DungeonWays.go(bot, d, mine, item.location)
            } else {
                val side = Side.values().first { d.layout.neighbour(mine, it) == help.beyond }
                val tile = d.front(mine, side)
                bot.task = "helping with a locked door"
                if (DungeonWays.there(bot, d, mine, tile, 1)) d.tryObstacle(p, help) else DungeonWays.go(bot, d, mine, tile)
            }
            return
        }
        val puzzle = d.puzzleAt(p.location) as? FollowTheLeader
        if (puzzle != null && copyStatue(bot, puzzle)) return
        val spot = regroupTile(d, person, p)
        if (spot != null) {
            bot.task = "regrouping at the boss door"
            if (p.location != spot) bot.walkTo(spot)
            return
        }
        // wanted in this very room, back on its way to the person by the portal, or hurt with nothing to eat: that before anything else but this room's puzzle
        if (rally == null && bot.memory[HOMEWARD] != true && (!spent(p, 7) || mine == his && !spent(p, 4)) && DungeonExplorer.act(bot, d, mine, his, spent(p, 7)) { to -> follow(bot, d, mine, to, his) }) return
        if (mine != his) { bot.task = "going to ${person.username}"; follow(bot, d, mine, his, his); return }
        // behind the stone wall, out of the sentinel's sight, till someone is past it
        if (d.puzzles[mine] is SeekerSentinel && d.puzzles[mine]?.solved == false) { bot.task = "keeping out of sight"; return }
        bot.task = "with ${person.username}"
        bot.idleAround(person.location, 4)
    }

    /**
     * The room [bot] is needed in, or null while it may play on: the boss's, once the person has climbed its ladder; the person's, when he is in the boss's room or at its door,
     * when his fight goes badly, and when the bot itself is hurt with nothing to eat (or alone with the boss); a companion's
     * who is, for the two nearest.
     */
    private fun rally(d: Dungeon, bot: MinigameBot, person: Player, his: Int): Int? {
        val p = bot.player
        val mine = d.map.roomAt(p.location) ?: return null
        val boss = d.layout.boss
        if (d.cleared && FloorEnd.ready(d, person.name)) return boss
        if (his == boss || mine == boss || atBossDoor(d, person)) return his
        if (person.inCombat() && person.skills.lifepoints * 10 < person.skills.maximumLifepoints * 6) return his
        if (spent(p, 4)) return his
        val hurt = d.players.firstOrNull { it.isArtificial && it.inCombat() && spent(it, 4) } ?: return null
        val at = d.map.roomAt(hurt.location) ?: return null
        return at.takeIf { p in d.players.filter { it.isArtificial && !spent(it, 7) }.sortedBy { DungeonExplorer.hops(d, d.map.roomAt(it.location) ?: at, at) }.take(2) }
    }

    /** Whether [q] is under [tenths] tenths of their hitpoints with nothing to eat. */
    private fun spent(q: Player, tenths: Int) = q.skills.lifepoints * 10 < q.skills.maximumLifepoints * tenths && q.inventory.toArray().none { it != null && edible(it.id) }

    /** Whether [leader] stands at the boss's door, seen but not yet opened, with the way to it free. */
    private fun atBossDoor(d: Dungeon, leader: Player): Boolean {
        val room = d.layout.parent[d.layout.boss]
        if (room !in d.map.opened || d.layout.boss in d.map.opened || d.puzzles[room]?.solved == false || d.map.roomAt(leader.location) != room) return false
        return leader.location.withinMaxnormDistance(d.front(room, Side.values().first { d.layout.neighbour(room, it) == d.layout.boss }), 3)
    }

    /** False for a while once its blows have taken nothing off [target] for long: something between them is not to be crossed. */
    private fun gettingAt(bot: MinigameBot, target: NPC): Boolean {
        if ((bot.memory[BEYOND] as? Int ?: 0) > now) return false
        val was = bot.memory[STALL] as? Triple<*, *, *>
        val hp = target.skills.lifepoints
        if (was == null || was.first !== target || was.second != hp) { bot.memory[STALL] = Triple(target, hp, now); return true }
        if (now - was.third as Int <= STALLED) return true
        bot.memory.remove(STALL)
        bot.memory[BEYOND] = now + 2 * STALLED
        return false
    }
    private const val STALL = "dg:stall"
    private const val BEYOND = "dg:beyond"
    /** Ticks a fight may take nothing off its target before it is given up (ours). */
    private const val STALLED = 50

    /** Start only after a person stands on a pad. Use the normal emote checks and room hook. */
    internal fun copyStatue(bot: MinigameBot, puzzle: FollowTheLeader): Boolean {
        val p = bot.player
        val pad = puzzle.companionPad(p) ?: return false
        if (p.location != pad) {
            bot.task = "walking to a free statue pad"
            bot.walkTo(pad)
        } else {
            bot.task = "following the statue"
            puzzle.prompt(p)?.let { Emotes.handle(p, it.buttonId) }
        }
        return true
    }

    /** Join the leader at the visible boss door. Only the player decides when to go in. */
    internal fun regroupTile(d: Dungeon, leader: Player, companion: Player): Location? {
        val room = d.layout.parent[d.layout.boss]
        if (!atBossDoor(d, leader) || d.map.roomAt(companion.location) != room) return null
        val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.boss }
        val front = d.front(room, side)
        val index = d.players.filter { it.isArtificial }.indexOf(companion)
        if (index < 0) return null
        val spots = ArrayList<Location>()
        for (back in 1..3) for (across in listOf(-1, 1, 0, -2, 2)) {
            val at = front.transform(side.dy * across - side.dx * back, -side.dx * across - side.dy * back, 0)
            if (d.players.none { !it.isArtificial && it.location == at } &&
                core.game.world.map.RegionManager.isTeleportPermitted(at)) spots += at
        }
        return spots.getOrNull(index)
    }

    /**
     * What a companion picks up on its way: on the start room's tables the arms it lacks, two pieces and no more, and in a
     * cleared room its own arrows and a fish when it is short of them. The best piece of a kind the person lacks stays for them, and so does
     * anything they are standing by.
     */
    private fun arm(bot: MinigameBot, d: Dungeon, person: Player, room: Int): Boolean {
        val p = bot.player
        val needed = d.needed() // a puzzle's shield or fish is not for wearing or eating
        val carried = p.inventory.toArray().filterNotNull().filter { it.id !in needed }
        // on with what it took
        val worn = bot.memory.getOrPut(WORN) { HashSet<Int>() } as HashSet<Int> // one try at each: some it may not wear after all
        carried.firstOrNull { lacks(p, it.id) && worn.add(it.id) }?.let { bot.task = "putting on ${it.name}"; if (bot.wield(it.id)) return true }
        val short = archer(p) && quiver(p) < 100
        val shooting = p.equipment[EquipmentSlot.AMMO.ordinal]?.id
        fun arrows(id: Int) = if (shooting != null) id == shooting else ItemDefinition.forId(id).name.contains("arrows")
        if (short) carried.firstOrNull { arrows(it.id) }?.let { bot.task = "filling its quiver"; if (bot.wield(it.id)) return true }
        val lying = GroundItemManager.getItems().filter { it.isActive && !it.isRemoved && it.id !in needed && it.location.z == p.location.z && d.map.roomAt(it.location) == room &&
            !person.location.withinMaxnormDistance(it.location, 1) }
        val skip = bot.memory.getOrPut(LEFT) { HashSet<Location>() } as HashSet<Location>
        val taken = bot.memory[TAKEN] as? Int ?: 0
        val gear = if (room == d.layout.start && taken < 2) lying.filter { lacks(p, it.id) && it.id !in worn && it.location !in skip }
            .filter { g -> person.equipment[equipSlot(g.id)!!.ordinal] != null || lying.any { o -> equipSlot(o.id) == equipSlot(g.id) && (Supplies.tier(o.id) ?: 0) > (Supplies.tier(g.id) ?: 0) } }
            .maxByOrNull { (if (equipSlot(it.id) == EquipmentSlot.WEAPON) 100 else 0) + (Supplies.tier(it.id) ?: 0) } else null
        // food it has little of, or little as good; of the start room's fish no more than its share
        val fish = bot.memory[FISH] as? Int ?: 0
        val food = if (p.inventory.freeSlots() > 0 && (room != d.layout.start || fish < maxOf(1, 7 / d.players.size))) lying
            .filter { f -> edible(f.id) && f.location !in skip && carried.filter { heals(it.id) >= heals(f.id) }.sumOf { it.amount } < 3 }
            .minByOrNull { it.location.getDistance(p.location) - 2 * heals(it.id) } else null
        val shot = if (short && p.inventory.freeSlots() > 0) lying.filter { arrows(it.id) && it.location !in skip }
            .minByOrNull { it.location.getDistance(p.location) } else null
        val want = gear ?: shot ?: food ?: return false
        if (bot.near(want.location, 1)) {
            // one try at it: something it can't reach or is refused is left alone; arrows fall on one tile again and again
            val tries = (bot.memory[TRIES] as? Int ?: 0) + 1
            bot.memory[TRIES] = if (tries > 8) 0 else tries
            if (want !== shot || tries > 8) skip += want.location
            if (want === gear) bot.memory[TAKEN] = taken + 1
            if (want === food && room == d.layout.start) bot.memory[FISH] = fish + 1
            bot.pickUp(want)
        } else {
            val tries = (bot.memory[TRIES] as? Int ?: 0) + 1
            if (tries > 4) { skip += want.location; bot.memory[TRIES] = 0 } else bot.memory[TRIES] = tries
            bot.task = "fetching ${want.name}"; bot.walkTo(want.location)
        }
        return true
    }
    private const val CLICKS = "dg:clicks"
    private const val BITE = "dg:bite"
    private const val TAKEN = "dg:taken"
    private const val LEFT = "dg:left"
    private const val WORN = "dg:worn"
    private const val FISH = "dg:fish"
    private const val TRIES = "dg:tries"

    private fun heals(id: Int) = Provisions.HEALS[id] ?: 0
    private fun edible(id: Int) = ItemDefinition.forId(id).options?.any { it.equals("eat", true) } == true

    /** Whether [id] is a metal weapon or piece of armour the bot can use and has nothing in the place of. */
    private fun lacks(p: Player, id: Int): Boolean {
        val tier = Supplies.tier(id) ?: return false
        val slot = equipSlot(id) ?: return false
        val name = ItemDefinition.forId(id).name
        if (name.contains("arrows") || Supplies.METALS.none { name.startsWith(it) } || name.contains("hatchet") || name.contains("pickaxe")) return false
        if (p.equipment[slot.ordinal] != null || slot == EquipmentSlot.SHIELD && archer(p)) return false
        return p.skills.getStaticLevel(if (slot == EquipmentSlot.WEAPON) Skills.ATTACK else Skills.DEFENCE) >= (tier - 1) * 10
    }

    /** The monsters of [room]'s puzzle, fought through as a room's are: of the ghosts only the one that can be hurt, of the mercenaries their leader. */
    private fun fought(d: Dungeon, room: Int): List<NPC> = when (val z = d.puzzles[room]) {
        is GhostsPuzzle -> listOfNotNull(z.spirit)
        is MercenaryLeader -> listOf(z.leader)
        is FightRoom -> z.monsters
        is SleepingGuards -> if (z.awake) z.guards.map { it.npc } else emptyList()
        else -> emptyList()
    }

    /** Whether hitting [n] in [room] does anything: a ghost the spirit has left is let be. */
    private fun hurtable(d: Dungeon, room: Int, n: NPC) = (d.puzzles[room] as? GhostsPuzzle)?.let { it.spirit === n } ?: true

    /** The monster for [me] to fight in [room], of those its Slayer level lets it hurt: the one [person] fights or that fights them, then the party's, then the most hurt and nearest. */
    private fun foe(d: Dungeon, room: Int, me: Player, person: Player, archer: Boolean, sense: BossSense?): NPC? {
        val boss = d.bossMonster?.takeIf { it.room == room }
        // the Necrolord stands behind a barrier: only a bow reaches him, not past the dead he raises, and a blade has those
        val lord = boss?.fight as? Necrolord
        val trio = (boss?.fight as? TrioMember)?.trio.orEmpty()
        // nothing touches Yk'Lagor while his mages hold him: they are the ones to fight
        val yk = (boss?.fight as? YkLagor)?.takeIf { it.channelling }
        val here = (d.guards[room].orEmpty() + (trio.ifEmpty { listOfNotNull(boss?.takeIf { yk == null && sense?.spared() != true && (lord == null || archer && !lord.shielded(person)) }) }) + lord?.minions.orEmpty() + yk?.mages.orEmpty() + fought(d, room)).filter { it.isActive && it.skills.lifepoints > 0 && me.skills.getLevel(Skills.SLAYER) >= Monsters.slayerLevel(it.id) }
        sense?.pick()?.let { return it }
        if (here.isEmpty()) return null
        (boss?.fight as? WorldGorger)?.let { g ->
            // an eye the person is at, or, while no eye is shut, the one a companion of another style than his can shut: his own style's is his to keep open
            val at = person.properties.combatPulse.getVictim()
            g.eyes.firstOrNull { it === at && (it.fight as? FamishedEye)?.closed == false }?.let { return it }
            if (g.shut() == 0 && archer != archer(person)) g.eye(if (archer) CombatStyle.RANGE else CombatStyle.MELEE)?.let { return it.npc }
        }
        return here.minByOrNull { n ->
            val at = n.properties.combatPulse.getVictim()
            val rank = if (person.properties.combatPulse.getVictim() === n) 0 else if (at === person) 1 else if (at is Player && at in d.players) 2 else 3
            // of a trio, one whose prayer isn't up against its own style
            val shut = (n as? DungeonMonster)?.fight.let { it is TrioMember && it.protects() == if (archer) CombatStyle.RANGE else CombatStyle.MELEE }
            (if (shut) 5000 else 0) + rank * 1000 + n.skills.lifepoints * 100 / n.skills.maximumLifepoints.coerceAtLeast(1) + n.location.getDistance(person.location)
        }
    }

    /** Yk'Lagor has cried out: behind the nearest pillar till it is over. */
    private fun hide(bot: MinigameBot, d: Dungeon): Boolean {
        val p = bot.player
        val fight = d.bossMonster?.takeIf { it.isActive && d.map.roomAt(p.location) == it.room }?.fight as? YkLagor ?: return false
        if (!fight.warning || p in fight.held) return false
        val to = fight.hides.minByOrNull { it.getDistance(p.location) } ?: return false
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        if (p.location == to) return true
        bot.task = "hiding behind a pillar"
        if (!p.walkingQueue.isMoving) { p.settings.isRunToggled = true; bot.walkTo(to) }
        return true
    }

    /** The Warped Gulega's tentacles close in on a spot: off it, and not back on it till they are done. */
    private fun sidestep(bot: MinigameBot, d: Dungeon): Boolean {
        val p = bot.player
        val fight = d.bossMonster?.takeIf { it.isActive && d.map.roomAt(p.location) == it.room }?.fight as? WarpedGulega ?: return false
        val trap = fight.trap ?: return false
        if (maxOf(abs(p.location.x - trap.x), abs(p.location.y - trap.y)) > 1) return false
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        if (p.location != trap) return true
        bot.task = "stepping clear of the tentacles"
        val to = fight.corners(trap, 1).filter { Bosses.gap(fight.npc, it) > 0 }.minByOrNull { it.getDistance(fight.npc.centerLocation) } ?: return false
        if (!p.walkingQueue.isMoving) bot.walkTo(to)
        return true
    }

    /** A ball of one of World-gorger's eyes is coming down: out from under it. */
    private fun dodge(bot: MinigameBot, d: Dungeon): Boolean {
        val p = bot.player
        val fight = d.bossMonster?.takeIf { it.isActive && d.map.roomAt(p.location) == it.room }?.fight as? WorldGorger ?: return false
        fun under(l: Location) = fight.eyes.mapNotNull { (it.fight as? FamishedEye)?.falls }.any { maxOf(abs(l.x - it.x), abs(l.y - it.y)) <= 1 }
        if (!under(p.location)) return false
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        bot.task = "stepping clear of an eye's ball"
        // already on its way out; any other walk, after its monster, may lead back under
        (bot.memory[CLEAR] as? Location)?.let { if (p.walkingQueue.isMoving && !under(it)) return true }
        p.walkingQueue.reset()
        val to = (-3..3).flatMap { x -> (-3..3).map { y -> p.location.transform(x, y, 0) } }
            .filter { d.map.roomAt(it) == d.layout.boss && !under(it) && !Bosses.blocked(it) && Bosses.gap(fight.npc, it) > 0 }
            .minByOrNull { it.getDistance(p.location) } ?: return false
        bot.memory[CLEAR] = to
        p.settings.isRunToggled = true
        bot.walkTo(to)
        return true
    }
    private const val CLEAR = "dg:clear"

    /** The runebound behemoth prays against the bot's own style: its crystal is put out, by the nearest companion who fights so. */
    private fun crystal(bot: MinigameBot, d: Dungeon, room: Int): Boolean {
        val p = bot.player
        val fight = d.bossMonster?.takeIf { it.room == room && it.isActive }?.fight as? RuneboundBehemoth ?: return false
        val style = if (archer(p)) 1 else 0
        if (fight.spent(style)) { bot.memory.remove(CLICKS); return false }
        val ids = Dg.locs(listOf(RuneboundBehemoth.CRYSTALS[style]))
        val at = d.map.roomBase(room).let { b -> (0 until 16).flatMap { x -> (0 until 16).map { y -> b.transform(x, y, 0) } } }
            .firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id in ids } } ?: return false
        val mates = d.players.filter { it.isArtificial && d.map.roomAt(it.location) == room && archer(it) == archer(p) && it.skills.lifepoints > 0 }
        if (mates.minByOrNull { it.location.getDistance(at.location) } !== p) return false
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        // a dozen clicks with nothing to show for it: no way to it from here, so on with the fight a while
        val tries = (bot.memory[CLICKS] as? Int ?: 0) + 1
        bot.memory[CLICKS] = if (tries > 60) 0 else tries
        if (tries > 12) return false
        bot.task = "putting out a crystal"
        bot.interact(at, "deactivate")
        bot.acted()
        return true
    }

    /** A walk, not a run, over the bottles by the sleeping guards. */
    private fun tiptoe(bot: MinigameBot, d: Dungeon) {
        val quiet = (d.puzzleAt(bot.player.location) as? SleepingGuards)?.let { !it.awake && !it.solved } == true
        if (quiet) { if (bot.player.settings.isRunToggled) { bot.player.settings.isRunToggled = false; bot.memory[QUIET] = true } }
        else if (bot.memory.remove(QUIET) != null) bot.player.settings.isRunToggled = true
    }
    private const val QUIET = "dg:quiet"

    /** The room after [from] on the way to [to] along the floor's tree. */
    private fun step(d: Dungeon, from: Int, to: Int): Int = d.layout.pathTo(to).let { if (from in it) it[it.indexOf(from) + 1] else d.layout.parent[from] }

    /** One room along the floor's tree toward [to]: to the door on that side, then through it. False when there is no way there, and the person, in [his], is not that way either. */
    private fun follow(bot: MinigameBot, d: Dungeon, from: Int, to: Int, his: Int): Boolean {
        val next = step(d, from, to)
        if (next < 0 || next !in d.map.opened) return false
        val side = Side.values().firstOrNull { d.layout.neighbour(from, it) == next } ?: return false
        val door = d.door(from, side) ?: return false
        val front = d.front(from, side)
        // the same room after a good many tries: something between is not to be crossed (a gap it has not the Agility for), so back to him by the book's home teleport and the start room's portal
        val key = from to next
        if (bot.memory[CUT_AT] != key) { bot.memory[CUT_AT] = key; bot.memory[CUT] = 0 }
        val tries = bot.memory[CUT] as Int
        // an errand to the start room has the same teleport
        if (tries > CUT_TRIES && to == d.layout.start && to != his) { bot.memory.remove(CUT_AT); homeTeleport(bot.player, d.home); bot.acted(HOME_TICKS); return true }
        if (tries > CUT_TRIES || bot.memory[HOMEWARD] == true && from == d.layout.start) {
            if (from == his || step(d, from, his) != next) { bot.memory.remove(CUT_AT); bot.memory.remove(HOMEWARD); return false }
            rejoin(bot, d, from); return true
        }
        if (!DungeonWays.there(bot, d, from, front, 1)) {
            // a room of crossings takes many: they count for little
            val steps = (bot.memory[STEPS] as? Int ?: 0) + 1
            bot.memory[STEPS] = steps
            if (DungeonWays.go(bot, d, from, front) != DungeonWays.Going.CROSSING || steps % 10 == 0) bot.memory[CUT] = tries + 1
            return true
        }
        bot.memory[CUT] = tries + 1
        val option = door.definition.options.firstOrNull { it != null }?.lowercase() ?: return false
        bot.interact(door, option)
        return true
    }

    /** Back to the leader when there is no way on foot: home to the start room, and through its group gatestone portal. */
    private fun rejoin(bot: MinigameBot, d: Dungeon, from: Int) {
        val p = bot.player
        if (from != d.layout.start) { bot.task = "teleporting to the start room"; bot.memory[HOMEWARD] = true; homeTeleport(p, d.home); bot.acted(HOME_TICKS); return }
        bot.task = "through the group gatestone portal"
        DgSpellbook.portal(p)
        bot.memory.remove(CUT_AT)
        bot.memory.remove(HOMEWARD)
        bot.acted(3)
    }
    /** The home teleport's channel: a step or a click before it is over ends it. */
    private const val HOME_TICKS = 20
    private const val CUT = "dg:cut"
    private const val STEPS = "dg:steps"
    private const val HOMEWARD = "dg:homeward"
    private const val CUT_AT = "dg:cutAt"
    /** Decisions spent on one doorway before it is given up: a long room's walk takes a handful. */
    private const val CUT_TRIES = 14

    /** The boss is dead and the person has climbed: to the ladder and up, as he did. */
    private fun climb(bot: MinigameBot, d: Dungeon) {
        val ladder = d.map.roomBase(d.layout.boss).let { b -> (0 until 16).flatMap { x -> (0 until 16).map { y -> b.transform(x, y, 0) } } }
            .firstNotNullOfOrNull { l -> RegionManager.getObject(l.x, l.y, l.z, Dg.loc(Dungeon.LADDER, d.theme)) } ?: return // by its id: the room's Strange wall stands on the same tile
        if (!bot.near(ladder.location, 1)) { bot.walkTo(ladder.location); return }
        d.ladder(bot.player, ladder.location)
    }

    private fun eat(bot: MinigameBot): Boolean {
        if (bot.hp >= bot.maxHp * bot.profile.competence.eatAt) return false
        // the most a bite can do for it, and nothing better than it needs
        val needed = Dungeon.of(bot.player)?.needed().orEmpty()
        val food = bot.player.inventory.toArray().filter { it != null && edible(it.id) && it.id !in needed }.maxByOrNull { minOf(heals(it.id), bot.maxHp - bot.hp) * 100 - heals(it.id) } ?: return false
        // one bite, then on with it: a fish takes three ticks to go down
        if (now - (bot.memory[BITE] as? Int ?: -9) < 3) return false
        bot.memory[BITE] = now
        return bot.interact(food, "eat")
    }
}

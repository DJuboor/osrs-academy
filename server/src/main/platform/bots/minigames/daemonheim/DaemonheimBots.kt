package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.FollowTheLeader
import core.game.node.entity.player.link.emote.Emotes
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.Door
import core.game.node.item.GroundItemManager
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.Parties
import content.minigame.dungeoneering.Side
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
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import kotlin.random.Random

/**
 * Daemonheim's regulars: scripted bots in the castle hall and its waiting rooms, so the lobby has people in it and a
 * party can be joined there. Each carries the ring of kinship alone and has its own Dungeoneering level. Some wait in
 * the waiting room their level opens ([WaitingRooms]), where the room teams them up with a person who waits there;
 * the rest stand in the hall in Dungeoneering parties listed in the Group Finder (people and bots welcome), which a
 * person joins from Open groups or the hall's barriers: he is made leader, and the party climbs down with him. A
 * party of bots alone never goes down: after a while waiting it walks to the entrance and is gone, as a party going
 * down is, and new faces come in. On a floor with a person, a bot follows him room to room through the doors he has
 * opened, fights the monsters of the room it is in and the boss, eats the floor's food, and at the end climbs the
 * boss's ladder once he has, leaving with him; a floor with no person left, it leaves.
 */
object DaemonheimBots : PopulationController("dg") {
    /** The castle hall, inside its doors: where a bot logs in. */
    override val spawnArea = ZoneBorders(3443, 3728, 3456, 3736)
    private val HALL_SPOT = Location(3449, 3732, 0)
    /** Ticks a party of bots alone waits in the hall before going down (ours). */
    private val PARTY_WAIT = 300..900
    private const val WAIT_UNTIL = "dg:wait-until"

    override fun peopleAround(): Boolean = people().any { Parties.PENINSULA.insideBorder(it.location) || Dungeon.of(it) != null }

    override fun newProfile(): BotProfile {
        val dg = Random.nextInt(20, 121)
        val levels = Levels.combat((40 + dg / 2).coerceAtMost(99), 8).toMutableMap()
        levels[Skills.DUNGEONEERING] = dg
        return BotProfile("delver", levels, 0, 0.5, Competence.roll())
    }

    // the ring of kinship alone: everything else is the floor's (Dungeon.canEnter)
    override fun dress(bot: MinigameBot) {
        bot.player.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        setAttribute(bot.player, "/save:dg:unlocked", Floors.deepest(bot.level(Skills.DUNGEONEERING)))
        setAttribute(bot.player, "/save:dg:complexity", 6)
    }

    override fun committed(bot: MinigameBot): Boolean = Dungeon.of(bot.player) != null || Parties.group(bot.player)?.let { g -> Parties.members(g).any { !it.isArtificial } } == true

    override fun leaving(bot: MinigameBot) { Parties.group(bot.player)?.let { Parties.leave(bot.player) } }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        Dungeon.of(p)?.let { inFloor(bot, it); return }
        if (!bot.ready() || bot.busy()) return
        bot.acted()
        val room = WaitingRooms.roomAt(p.location)
        if (room != null) { wait(bot, room); return }
        val g = Parties.group(p)
        if (g == null) { chooseWhere(bot); return }
        // a person in the party leads it: the bots stand by him until he climbs down (Dungeoneering.climbDown takes them)
        val person = Parties.members(g).firstOrNull { !it.isArtificial }
        if (person != null) {
            if (g.leader == p.name) Parties.promote(p, person.name)
            bot.task = "waiting for ${person.username}"
            bot.idleAround(person.location, 3)
            return
        }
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
        if (rooms.any { (waiting[it] ?: 0) > 0 } || (recruiting && Random.nextBoolean())) {
            val room = rooms.maxByOrNull { r -> (waiting[r] ?: 0) * 10 + Random.nextInt(10) }
            if (room != null) { WaitingRooms.pass(p, room.group); bot.task = "waiting for the ${room.group} floors"; return }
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

    /** On a floor: follow the person, fight in the room it is in, eat, and leave with him at the end. */
    private fun inFloor(bot: MinigameBot, d: Dungeon) {
        val p = bot.player
        val person = d.players.firstOrNull { !it.isArtificial && Parties.isLeader(it) } ?: d.players.firstOrNull { !it.isArtificial }
        if (person == null) { Parties.leave(p); bot.gamesPlayed++; return }
        if (FloorEnd.ended(d)) { FloorEnd.choice(d, person.name)?.let { FloorEnd.choose(p, it) }; return }
        if (eat(bot)) return
        if (!bot.ready()) return
        val mine = d.map.roomAt(p.location) ?: return
        val his = d.map.roomAt(person.location) ?: mine
        if (d.cleared && FloorEnd.ready(d, person.name)) { climb(bot, d); return }
        val target = foe(d, mine, person)
        if (target != null) { if (!bot.fighting() || p.properties.combatPulse.getVictim() == null) { bot.attack(target); bot.acted() }; return }
        if (bot.busy()) return
        bot.acted()
        val help = d.helpFor(p)
        if (help != null) {
            if (mine != help.destination) { follow(bot, d, mine, help.destination); return }
            val item = help.key
            val tool = help.tool
            if (tool != null && !help.collected) {
                bot.task = "collecting a tool from the start room"
                if (bot.near(tool.location, 1)) d.collectTool(p, help) else bot.walkTo(tool.location)
            } else if (item != null) {
                bot.task = "fetching a party key"
                if (bot.near(item.location, 1)) bot.pickUp(item) else bot.walkTo(item.location)
            } else {
                val side = Side.values().first { d.layout.neighbour(mine, it) == help.beyond }
                val tile = d.front(mine, side)
                bot.task = "helping with a locked door"
                if (bot.near(tile, 1)) d.tryObstacle(p, help) else bot.walkTo(tile)
            }
            return
        }
        if (mine != his) { follow(bot, d, mine, his); return }
        val puzzle = d.puzzleAt(p.location) as? FollowTheLeader
        if (puzzle != null && copyStatue(bot, puzzle)) return
        val rally = regroupTile(d, person, p)
        if (rally != null) {
            bot.task = "regrouping at the boss door"
            if (p.location != rally) bot.walkTo(rally)
            return
        }
        // Only look at keys actually on the ground in our shared room. Let the closest
        // companion walk up before Take, which sends a key directly to the party bag.
        val companions = d.players.filter { it.isArtificial && d.map.roomAt(it.location) == mine }
        val keys = d.layout.doors.values.filterIsInstance<Door.Key>().filter { it.keyRoom == mine }
        for ((n, key) in keys.withIndex()) {
            val tile = d.keyTile(mine, n)
            if (!bot.near(tile, 12) || person.location.withinDistance(tile, 1)) continue
            val item = GroundItemManager.get(key.obj, tile, p) ?: continue
            if (companions.minByOrNull { it.location.getDistance(tile) } !== p) continue
            if (bot.near(tile, 1)) bot.pickUp(item)
            else { bot.task = "collecting a party key"; bot.walkTo(tile) }
            return
        }
        bot.task = "with ${person.username}"
        bot.idleAround(person.location, 2)
    }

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

    /** The monster to fight in [room]: one fighting [person] or a bot of the party first, else the nearest alive. */
    /** Join the leader at the visible boss door. Only the player decides when to go in. */
    internal fun regroupTile(d: Dungeon, leader: Player, companion: Player): Location? {
        val room = d.layout.parent[d.layout.boss]
        if (room !in d.map.opened || d.layout.boss in d.map.opened || d.puzzles[room]?.solved == false ||
            d.map.roomAt(leader.location) != room || d.map.roomAt(companion.location) != room) return null
        val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.boss }
        val front = d.front(room, side)
        if (!leader.location.withinMaxnormDistance(front, 3)) return null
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

    private fun foe(d: Dungeon, room: Int, person: Player): NPC? {
        val here = (d.guards[room].orEmpty() + listOfNotNull(d.bossMonster?.takeIf { it.room == room })).filter { it.isActive && it.skills.lifepoints > 0 }
        if (here.isEmpty()) return null
        return here.firstOrNull { n -> (n.properties.combatPulse.getVictim() as? Player)?.let { it === person || it in d.players } == true }
            ?: here.minByOrNull { it.location.getDistance(person.location) }
    }

    /** One room along the floor's tree toward [to]: to the door on that side, then through it. */
    private fun follow(bot: MinigameBot, d: Dungeon, from: Int, to: Int) {
        val path = d.layout.pathTo(to)
        val next = if (from in path) path[path.indexOf(from) + 1] else d.layout.parent[from]
        if (next < 0 || next !in d.map.opened) return
        val side = Side.values().firstOrNull { d.layout.neighbour(from, it) == next } ?: return
        val door = d.door(from, side) ?: return
        val front = d.front(from, side)
        bot.task = "following through a door"
        if (!bot.near(front, 1)) { bot.walkTo(front); return }
        val option = door.definition.options.firstOrNull { it != null }?.lowercase() ?: return
        bot.interact(door, option)
    }

    /** The boss is dead and the person has climbed: to the ladder and up, as he did. */
    private fun climb(bot: MinigameBot, d: Dungeon) {
        val ladder = d.map.roomBase(d.layout.boss).let { b -> (0 until 16).flatMap { x -> (0 until 16).map { y -> b.transform(x, y, 0) } } }
            .firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id == Dg.loc(Dungeon.LADDER, d.theme) } } ?: return
        if (!bot.near(ladder.location, 1)) { bot.walkTo(ladder.location); return }
        d.ladder(bot.player, ladder.location)
    }

    private fun eat(bot: MinigameBot): Boolean {
        if (bot.hp >= bot.maxHp * bot.profile.competence.eatAt) return false
        val food = bot.player.inventory.toArray().firstOrNull { it != null && it.definition.options?.any { o -> o.equals("eat", true) } == true } ?: return false
        return bot.interact(food, "eat")
    }
}

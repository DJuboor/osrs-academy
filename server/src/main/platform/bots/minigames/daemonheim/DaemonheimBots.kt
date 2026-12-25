package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.FollowTheLeader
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
import content.minigame.dungeoneering.Door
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
 * the waiting room their level opens ([WaitingRooms]), where the room teams them up with a person who waits there;
 * the rest stand in the hall in Dungeoneering parties listed in the Group Finder (people and bots welcome), which a
 * person joins from Open groups or the hall's barriers: he is made leader, and the party climbs down with him. A
 * party of bots alone never goes down: after a while waiting it walks to the entrance and is gone, as a party going
 * down is, and new faces come in. On a floor with a person, a bot arms itself from the start room's tables, leaving the
 * best to him, follows him room to room through the doors he has opened, fights what he fights and the boss, by
 * that boss's own ways ([BossSense]), eats the floor's food and picks up more, and at the end climbs the boss's ladder once
 * he has, leaving with him; a floor with no person left, it leaves.
 */
object DaemonheimBots : PopulationController("dg") {
    /** The castle hall, inside its doors: where a bot logs in. */
    override val spawnArea = ZoneBorders(3443, 3728, 3456, 3736)
    private val HALL_SPOT = Location(3449, 3732, 0)
    /** Ticks a party of bots alone waits in the hall before going down (ours). */
    private val PARTY_WAIT = 300..900
    private const val WAIT_UNTIL = "dg:wait-until"
    private const val FLOOR = "dg:floor"

    override fun peopleAround(): Boolean = people().any { Parties.PENINSULA.insideBorder(it.location) || Dungeon.of(it) != null }

    // a bell curve about the people at the castle, in combat and in Dungeoneering: a companion of a far lower Dungeoneering
    // level would keep them off their own floors
    override fun newProfile(): BotProfile {
        val around = people().filter { Parties.PENINSULA.insideBorder(it.location) }
        val place = bots.size
        val dg = if (around.isEmpty()) Random.nextInt(20, 121)
            else if (Levels.maxed(place)) 120
            else (around[place % around.size].skills.getStaticLevel(Skills.DUNGEONEERING) + Random.nextInt(-4, 16)).coerceIn(20, 120)
        val centre = Levels.matched(around, place)?.let { Levels.centreFor(it).coerceAtLeast(35) } ?: (40 + dg / 2).coerceAtMost(99)
        val levels = Levels.combat(centre, 8).toMutableMap()
        levels[Skills.DUNGEONEERING] = dg
        return BotProfile("delver", levels, 0, 0.5, Competence.roll())
    }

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
            val room = rooms.filter { suits(p, it) }.maxByOrNull { r -> (waiting[r] ?: 0) * 10 + Random.nextInt(10) }
            if (room != null) { WaitingRooms.pass(p, room.group); bot.task = "waiting for the ${room.group} floors"; return }
        }
        val a = Activities.get(Parties.ACTIVITY) ?: return
        val open = GroupFinder.groups.values.firstOrNull { it.activity === a && it.state == GroupFinder.FORMING && it.members.size < it.size &&
            it.members.all { m -> m.player?.isArtificial == true } && GroupFinder.join(p, it) == null }
        if (open != null) { bot.task = "joined a party"; return }
        GroupFinder.create(p, a, size = Floors.MAX_PARTY, kinds = GroupFinder.Kind.PEOPLE.bit or GroupFinder.Kind.BOT.bit, first = -1)
        bot.task = "leading a party"
    }

    /** A floor's monsters are as strong as its party's best fighter: one far above the people waiting in [room] leaves it to others. */
    private fun suits(p: Player, room: WaitingRooms.Room): Boolean =
        WaitingRooms.waiting(room).filter { !it.isArtificial }.all { p.properties.currentCombatLevel <= it.properties.currentCombatLevel + 25 }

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
        if (bot.memory[FLOOR] !== d) { bot.memory[FLOOR] = d; bot.memory.remove(TAKEN); bot.memory.remove(LEFT); bot.memory.remove(FISH); bot.memory.remove(TRIES); bot.memory.remove(CUT_AT); bot.memory.remove(HOMEWARD) }
        if (FloorEnd.ended(d)) { FloorEnd.choice(d, person.name)?.let { FloorEnd.choose(p, it) }; return }
        val sense = BossSense.of(bot, d)
        if (sense != null) sense.pray() else BossSense.rest(bot)
        if (hide(bot, d) || sidestep(bot, d) || dodge(bot, d) || sense?.clear() == true) return
        if (eat(bot)) return
        if (!bot.ready()) return
        val mine = d.map.roomAt(p.location) ?: return
        val his = d.map.roomAt(person.location) ?: mine
        if (d.cleared && FloorEnd.ready(d, person.name)) { climb(bot, d); return }
        // he has gone on: after him, and what is left in this room stays in it
        val left = mine != his && d.helpFor(p) == null
        if (!left && (sense?.work() == true || crystal(bot, d, mine))) return
        // an empty quiver first: there is no fighting without it
        if (!left && archer(p) && quiver(p) == 0 && !bot.busy()) {
            if (arm(bot, d, person, mine)) return
            p.inventory.toArray().firstOrNull { it != null && it.name.contains("longsword") }?.let { bot.task = "drawing its sword"; if (bot.wield(it.id)) { bot.acted(); return } }
        }
        val target = if (left) null else foe(d, mine, person, archer(p), sense)
        if (target != null) {
            // together on one monster; what fell while the rest of the room stands is left for later
            val on = p.properties.combatPulse.getVictim()
            // an eye of World-gorger's to shut comes before him, and whatever else the boss's ways ask for first
            val first = on !== target && ((target as? DungeonMonster)?.fight is FamishedEye || target === sense?.pick())
            if (first || !p.properties.combatPulse.isAttacking || on == null || on !is NPC || !on.isActive || on.skills.lifepoints <= 0) { bot.attack(target); bot.acted() }
            return
        }
        if (left && p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        if (bot.busy()) return
        if (arm(bot, d, person, mine)) return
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

    /**
     * What a companion picks up on its way: on the start room's tables the arms it lacks, two pieces and no more, and in a
     * cleared room its own arrows and a fish when it is short of them. The best piece of a kind the person lacks stays for them, and so does
     * anything they are standing by.
     */
    private fun arm(bot: MinigameBot, d: Dungeon, person: Player, room: Int): Boolean {
        val p = bot.player
        val carried = p.inventory.toArray().filterNotNull()
        // on with what it took
        carried.firstOrNull { lacks(p, it.id) }?.let { bot.task = "putting on ${it.name}"; if (bot.wield(it.id)) return true }
        val short = archer(p) && quiver(p) < 100
        val shooting = p.equipment[EquipmentSlot.AMMO.ordinal]?.id
        fun arrows(id: Int) = if (shooting != null) id == shooting else ItemDefinition.forId(id).name.contains("arrows")
        if (short) carried.firstOrNull { arrows(it.id) }?.let { bot.task = "filling its quiver"; if (bot.wield(it.id)) return true }
        val lying = GroundItemManager.getItems().filter { it.isActive && !it.isRemoved && it.location.z == p.location.z && d.map.roomAt(it.location) == room &&
            !person.location.withinMaxnormDistance(it.location, 1) }
        val skip = bot.memory.getOrPut(LEFT) { HashSet<Location>() } as HashSet<Location>
        val taken = bot.memory[TAKEN] as? Int ?: 0
        val gear = if (room == d.layout.start && taken < 2) lying.filter { lacks(p, it.id) && it.location !in skip }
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

    /** The monster to fight in [room]: the one [person] fights or that fights them, then the party's, then the most hurt and nearest. */
    private fun foe(d: Dungeon, room: Int, person: Player, archer: Boolean, sense: BossSense?): NPC? {
        val boss = d.bossMonster?.takeIf { it.room == room }
        // the Necrolord stands behind a barrier: only a bow reaches him, not past the dead he raises, and a blade has those
        val lord = boss?.fight as? Necrolord
        val trio = (boss?.fight as? TrioMember)?.trio.orEmpty()
        // nothing touches Yk'Lagor while his mages hold him: they are the ones to fight
        val yk = (boss?.fight as? YkLagor)?.takeIf { it.channelling }
        val here = (d.guards[room].orEmpty() + (trio.ifEmpty { listOfNotNull(boss?.takeIf { yk == null && sense?.spared() != true && (lord == null || archer && !lord.shielded(person)) }) }) + lord?.minions.orEmpty() + yk?.mages.orEmpty()).filter { it.isActive && it.skills.lifepoints > 0 }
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

    /** One room along the floor's tree toward [to]: to the door on that side, then through it. */
    private fun follow(bot: MinigameBot, d: Dungeon, from: Int, to: Int) {
        val path = d.layout.pathTo(to)
        val next = if (from in path) path[path.indexOf(from) + 1] else d.layout.parent[from]
        if (next < 0 || next !in d.map.opened) return
        val side = Side.values().firstOrNull { d.layout.neighbour(from, it) == next } ?: return
        val door = d.door(from, side) ?: return
        val front = d.front(from, side)
        bot.task = "following through a door"
        // the same room after a good many tries: something between is not to be crossed (a gap he has jumped, a wall of
        // rock), so back to him by the book's home teleport and the start room's portal
        val key = from to next
        if (bot.memory[CUT_AT] != key) { bot.memory[CUT_AT] = key; bot.memory[CUT] = 0 }
        val tries = (bot.memory[CUT] as Int) + 1
        bot.memory[CUT] = tries
        if (tries > CUT_TRIES || bot.memory[HOMEWARD] == true && from == d.layout.start) { rejoin(bot, d, from); return }
        if (!bot.near(front, 1)) { bot.walkTo(front); return }
        val option = door.definition.options.firstOrNull { it != null }?.lowercase() ?: return
        bot.interact(door, option)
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
    private const val HOMEWARD = "dg:homeward"
    private const val CUT_AT = "dg:cutAt"
    /** Decisions spent on one doorway before it is given up: a long room's walk takes a handful. */
    private const val CUT_TRIES = 14

    /** The boss is dead and the person has climbed: to the ladder and up, as he did. */
    private fun climb(bot: MinigameBot, d: Dungeon) {
        val ladder = d.map.roomBase(d.layout.boss).let { b -> (0 until 16).flatMap { x -> (0 until 16).map { y -> b.transform(x, y, 0) } } }
            .firstNotNullOfOrNull { l -> RegionManager.getObject(l)?.takeIf { it.id == Dg.loc(Dungeon.LADDER, d.theme) } } ?: return
        if (!bot.near(ladder.location, 1)) { bot.walkTo(ladder.location); return }
        d.ladder(bot.player, ladder.location)
    }

    private fun eat(bot: MinigameBot): Boolean {
        if (bot.hp >= bot.maxHp * bot.profile.competence.eatAt) return false
        // the most a bite can do for it, and nothing better than it needs
        val food = bot.player.inventory.toArray().filter { it != null && edible(it.id) }.maxByOrNull { minOf(heals(it.id), bot.maxHp - bot.hp) * 100 - heals(it.id) } ?: return false
        // one bite, then on with it: a fish takes three ticks to go down
        if (now - (bot.memory[BITE] as? Int ?: -9) < 3) return false
        bot.memory[BITE] = now
        return bot.interact(food, "eat")
    }
}

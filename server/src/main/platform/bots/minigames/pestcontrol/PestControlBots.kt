package platform.bots.minigames.pestcontrol

import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlActivityPlugin.BoatType
import content.minigame.pestcontrol.PestControlSession
import core.game.activity.ActivityManager
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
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
import kotlin.random.Random

/** What a bot does on the island, as a team split itself: most go for the portals, some guard the knight, a few repair. */
enum class PcRole {
    /** out through the gate to a portal: its pests while the shield is up, the portal (spinners first) once it drops */
    PORTALS,
    /** stays by the Void Knight and kills the pests that reach it */
    DEFENDER,
    /** brings a hammer and logs and mends the barricades and gates the ravagers break; a guard once the logs run out */
    REPAIRER,
}

/**
 * A lander: its boat type, the combat levels its regulars have (from its requirement up: the novice lander was full of
 * players well past 40, who took it for the quicker games), its gangplank and its exit ladder.
 */
enum class Lander(val type: BoatType, val levels: IntRange, val plank: Int, val ladder: Int) {
    NOVICE(BoatType.NOVICE, 40..100, 14315, 14314),
    INTERMEDIATE(BoatType.INTERMEDIATE, 70..115, 25631, 25629),
    VETERAN(BoatType.VETERAN, 100..126, 25632, 25630);

    /** The lander's activity; null where Pest Control is not loaded (a test of another game). */
    val activity: PestControlActivityPlugin? get() = ActivityManager.getActivity("pest control " + type.name.lowercase()) as? PestControlActivityPlugin
}

/**
 * Pest Control bots (Soul Wars' pattern, for the three landers): they stand about the outpost's jetty, each by the
 * lander it is a regular of; while a person is at a lander's plank or aboard it, that lander's bots board until it
 * holds [perLander] with the people, and the game leaves on its own timer. On the island each plays its [PcRole] through
 * the clicks a player makes (the gate's Open, a barricade's Repair, an attack), eats and falls back to the knight when
 * low, and is put back on the jetty by the game's end like anyone, to board again for the next round. They never sail
 * without a person: on a lander whose people have gone they climb back out before it leaves. A bot is paid nothing
 * (the game's reward skips bots), and a person's points are their own zeal's, as on a team of people.
 */
object PestControlBots : PopulationController("pc") {
    /** the jetty in front of the three landers */
    override val spawnArea = ZoneBorders(2645, 2648, 2656, 2658)
    private val OUTPOST = ZoneBorders(2624, 2624, 2687, 2687)

    val ROLES = RoleMix(listOf(PcRole.PORTALS to 45, PcRole.DEFENDER to 40, PcRole.REPAIRER to 15))
    /** The veteran knight fell to the pests' ranged and magic in a few minutes with the others' mix: more guards there. */
    val VETERAN_ROLES = RoleMix(listOf(PcRole.PORTALS to 35, PcRole.DEFENDER to 55, PcRole.REPAIRER to 10))

    /** Ticks before a departure from which bots leave a lander no person has boarded (its last 30 seconds): they never sail alone. */
    const val LAST_CALL = 50

    private const val HAMMER = 2347
    private const val LOGS = 1511
    private val PESTS = 3727..3776
    /** a barricade or gate the ravagers have broken: the ones with a Repair option */
    private val BROKEN = (14227..14232) + (14237..14248)
    /** a gate shut and whole enough to open */
    private val SHUT = setOf(14233, 14235, 14237, 14239)
    /** each portal's gate, as tiles of the island (west, east, south-east and south-west portals) */
    private val GATES = listOf(listOf(19 to 32, 19 to 33), listOf(46 to 32, 46 to 33), listOf(32 to 25, 33 to 25), listOf(32 to 25, 33 to 25))

    /** None where Pest Control isn't loaded. */
    override fun population() = if (Lander.NOVICE.activity != null) super.population() else 0

    /** Bots and people a lander is filled to for a person: a third of the population each. */
    fun perLander() = MinigameBots.count(key) / 3

    override fun peopleAround() = people().any { OUTPOST.insideBorder(it) || session(it) != null }

    fun session(p: Player): PestControlSession? = p.getExtension<PestControlSession>(PestControlSession::class.java)

    /** A bot's profile role is "<role>:<lander>" (Bounty Hunter's way): the bands overlap, so the lander is the profile's, not its level's. */
    fun role(bot: MinigameBot) = PcRole.valueOf(bot.profile.role.substringBefore(':'))

    fun lander(bot: MinigameBot): Lander? = Lander.values().firstOrNull { it.name == bot.profile.role.substringAfter(':') }

    /**
     * A bot for the lander with the fewest, its levels rolled until its combat level is in that lander's band: a bell curve
     * about the people at the outpost who may board it (what the curve has under the lander's least is as far over it), and on every full boat a maxed player, whichever lander it is (a
     * lander asks for a level at least, not at most).
     */
    override fun newProfile(): BotProfile {
        val lander = Lander.values().minByOrNull { l -> bots.count { lander(it) == l } }!!
        val place = bots.count { lander(it) == lander }
        val around = people().filter { OUTPOST.insideBorder(it) && it.properties.currentCombatLevel >= lander.levels.first }
        val band = if (Levels.maxed(place)) Levels.MAXED..Levels.MAXED
            else Levels.matched(around, place)?.let { (if (it < lander.levels.first) 2 * lander.levels.first - it else it).coerceIn(lander.levels) }?.let { maxOf(it - 4, lander.levels.first)..minOf(it + 4, lander.levels.last) } ?: lander.levels
        val role = (if (lander == Lander.VETERAN) VETERAN_ROLES else ROLES).next(bots.filter { lander(it) == lander }.map { role(it) })
        // combat level is about 1.23 times an even build's level
        val lo = (((band.first - 0.75) / 1.233).toInt() + 1).coerceAtMost(99)
        val hi = ((minOf(band.last, 126) - 0.75) / 1.233).toInt().coerceIn(lo, 99)
        var levels = Levels.combat(Random.nextInt(lo, hi + 1), 6)
        repeat(50) { if (combatOf(levels) !in band) levels = Levels.combat(Random.nextInt(lo, hi + 1), 6) }
        if (Levels.maxed(place)) levels = levels.keys.associateWith { 99 }
        val tier = Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE))
        return BotProfile("${role.name}:${lander.name}", levels, tier, if (role == PcRole.PORTALS) 0.8 else 0.5, Competence.roll())
    }

    /** The combat level [levels] give (Skills.calculateCombatLevel's). */
    fun combatOf(levels: Map<Int, Int>): Int {
        fun l(s: Int) = levels[s] ?: if (s == Skills.HITPOINTS) 10 else 1
        val base = 0.25 * (l(Skills.DEFENCE) + l(Skills.HITPOINTS) + l(Skills.PRAYER) / 2)
        val melee = 0.325 * (l(Skills.ATTACK) + l(Skills.STRENGTH))
        val range = 0.325 * (l(Skills.RANGE) / 2 * 3)
        val magic = 0.325 * (l(Skills.MAGIC) / 2 * 3)
        return (base + maxOf(melee, range, magic)).toInt()
    }

    /** Their kit and food; a repairer has its hammer and logs as well. */
    override fun dress(bot: MinigameBot) {
        val repairer = role(bot) == PcRole.REPAIRER
        // half the guards with a bow, which reaches the torchers and defilers shooting the knight over the walls
        val archers = if (role(bot) == PcRole.DEFENDER) 2 else 3
        Gear.dress(bot.player, bot.profile.gearTier, ranged = !repairer && Random.nextInt(archers) == 0, food = if (repairer) 4 else 6)
        if (repairer) { bot.player.inventory.add(Item(HAMMER)); bot.player.inventory.add(Item(LOGS, 10)) }
    }

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        return session(p) != null || (bot.side != null && Lander.values().any { it.activity?.waitingPlayers?.contains(p) == true })
    }

    override fun inGame(bot: MinigameBot) = session(bot.player) != null

    /** A person stands at [a]'s plank (on the jetty in front of it). */
    private fun personAt(a: PestControlActivityPlugin) = people().any { it.location.withinDistance(a.leaveLocation, 6) }

    override fun organise() {
        for (b in bots) {
            val inGame = session(b.player) != null
            if (inGame != (b.memory["inGame"] == true)) {
                b.closeInterfaces() // the knight's words as the game starts, or the squire's as it ends
                if (!inGame) {
                    b.gamesPlayed++
                    b.memory.clear()
                    if (Random.nextInt(4) == 0) b.say(listOf("gg", "ty all", "easy", "gg, again?", "nice one").random())
                }
            }
            b.memory["inGame"] = inGame
        }
        for (l in Lander.values()) {
            val a = l.activity ?: continue
            val aboard = a.waitingPlayers
            val people = aboard.count { isPerson(it) }
            // a seat kept for the person at the plank: they board into a lander of the count, not one over it
            val wanted = if (people > 0 || (personAt(a) && a.ticksToDeparture() > LAST_CALL)) (perLander() - maxOf(people, 1)).coerceAtLeast(0) else 0
            val mine = bots.filter { it.side == l && session(it.player) == null }
            if (mine.size < wanted) {
                bots.filter { it.side == null && !it.retiring && lander(it) == l && session(it.player) == null }.take(wanted - mine.size).forEach { it.side = l }
            } else if (mine.size > wanted && !(platform.relay.Crossing.coming && a.ticksToDeparture() > LAST_CALL)) { // whom they wait with may still be on their way here
                mine.sortedBy { if (it.player in aboard) 1 else 0 }.take(mine.size - wanted).forEach { it.side = null }
            }
        }
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val s = session(p)
        if (s != null) {
            if (!s.isActive || !bot.ready()) return
            if (Pvp.sustain(bot, *Gear.FOOD)) { bot.acted(); return }
            // a fight is a pulse too, but not one that keeps the bot from deciding: a portal bot drops a pest for its portal
            if (bot.busy() && !p.properties.combatPulse.isAttacking) return
            play(bot, s)
            bot.acted()
            return
        }
        if (!bot.ready() || bot.busy()) return
        val l = lander(bot) ?: return
        val a = l.activity ?: return
        val aboard = p in a.waitingPlayers
        when {
            aboard && bot.side != l -> { bot.task = "leaving the lander"; Scan.nearest(p.location, 8, l.ladder)?.let { climb(bot, it) } }
            aboard -> bot.task = "waiting to sail"
            bot.side == l -> {
                bot.task = "boarding the ${l.name.lowercase()} lander"
                val plank = Scan.nearest(a.leaveLocation, 8, l.plank)
                if (plank != null) bot.interact(plank, "cross") else bot.walkTo(a.leaveLocation)
            }
            bot.retiring -> {}
            else -> { bot.task = "on the jetty"; bot.idleAround(a.leaveLocation.transform(0, 4, 0), 4) }
        }
        bot.acted()
    }

    /** The exit ladder: its option is the lander zone's to handle, whatever the option is called. */
    private fun climb(bot: MinigameBot, ladder: Scenery) {
        val opt = ladder.interaction.options.firstOrNull { it != null } ?: return
        ladder.interaction.handle(bot.player, opt)
    }

    // ---- the island ----------------------------------------------------------------------------------------------

    private fun play(bot: MinigameBot, s: PestControlSession) {
        val p = bot.player
        rearm(p)
        // out of food and nearly dead: back to the knight, and guard it from there
        if (Pvp.beaten(bot, *Gear.FOOD)) bot.memory["fellBack"] = true
        else if (p.skills.lifepoints * 2 >= p.skills.maximumLifepoints) bot.memory.remove("fellBack")
        if (bot.memory["fellBack"] == true && !bot.near(s.squire.location, 6)) { bot.flee(s.squire.location); return }
        val role = if (bot.memory["fellBack"] == true) PcRole.DEFENDER else role(bot)
        // Send a few guards forward while the knight is healthy. Keep the same detachment
        // until the knight needs it back, so guards never shuffle as they move.
        if (role == PcRole.DEFENDER && bot.memory["fellBack"] != true &&
            s.squire.skills.lifepoints * 4 >= s.squire.skills.maximumLifepoints * 3 &&
            s.aportals.any { it.isActive }) {
            val guards = bots.filter { session(it.player) === s && role(it) == PcRole.DEFENDER }
            if (bot in guards.take(guards.size / 3)) return portals(bot, s)
        }
        // Recall just the closest portal fighter under pressure. Keep the others on exposed portals.
        if (role == PcRole.PORTALS && bot.near(s.squire.location, 18) &&
            s.squire.skills.lifepoints * 2 < s.squire.skills.maximumLifepoints &&
            pests(bot, s.squire.location, 14).any { it.properties.combatPulse.getVictim() === s.squire }) {
            val relief = bots.filter { session(it.player) === s && role(it) == PcRole.PORTALS && it.player.isActive }
                .minByOrNull { it.player.location.getDistance(s.squire.location) }
            if (relief === bot) return defend(bot, s)
        }
        // Let a repairer break off a fight to close an exposed gate.
        if (role == PcRole.REPAIRER && p.properties.combatPulse.isAttacking &&
            !(exposed(s) && p.inventory.contains(LOGS, 1) && p.inventory.contains(HAMMER, 1) &&
                s.barricades.any { it.isActive && it.id in 14241..14248 })) return
        if (bot.fumble()) return
        when (role) {
            PcRole.PORTALS -> portals(bot, s)
            PcRole.DEFENDER -> defend(bot, s)
            PcRole.REPAIRER -> repair(bot, s)
        }
    }

    /**
     * The portal the team is on (the first whose shield dropped and still stands: a team took them one at a time, and
     * the knight got its 50 back from each before the next), else the one it picked to wait at: out through that
     * portal's gate (opening it if shut), sending nearby fighters after any spinner healing it; while the shield is up, the pests
     * about it.
     */
    private fun portals(bot: MinigameBot, s: PestControlSession) {
        val p = bot.player
        val open = s.aportals.firstOrNull { it.isActive }
        val portal = open ?: waitAt(bot, s) ?: run { defend(bot, s); return }
        val index = s.portals.indexOf(portal)
        if (insideWalls(s, p.location)) shutGate(s, index)?.let { bot.task = "opening the gate"; bot.interact(it, "open"); return }
        if (!bot.near(portal.location, 9)) {
            // no nearer than at its last decision: a brawler stands in the way (they block a path, as in the real game), or
            // other pests do; it fights through them, the nearest first
            val here = p.location
            if (bot.memory["at"] == here) pests(bot, here, 3).minByOrNull { (if (it.name == "Brawler") 0 else 10) + it.location.getDistance(here) }?.let { bot.attack(it); return }
            bot.memory["at"] = here
            bot.task = "heading for the ${COLOURS[index]} portal"
            walkFar(bot, approach(s, portal))
            return
        }
        val fighting = p.properties.combatPulse.getVictim()
        if (portal === open) {
            // Keep damage on the portal even when spinners keep spawning. The closest fighters
            // peel off to stop the healing, keeping two on the portal when possible.
            val spinner = pests(bot, portal.centerLocation, 6).firstOrNull { it.name.equals("spinner", true) }
            val intercept = spinner != null && bots.asSequence()
                .filter { it.player.isActive && role(it) == PcRole.PORTALS && session(it.player) === s &&
                    it.memory["fellBack"] != true && it.near(portal.location, 9) }
                .sortedBy { it.player.location.getDistance(spinner.location) }
                .toList().dropLast(2).contains(bot)
            val want = if (intercept && spinner != null) spinner else portal.takeIf { bot.canAttack(it) } ?: return
            if (fighting !== want) bot.attack(want)
            return
        }
        if (fighting != null) return
        pests(bot, p.location, 7).minByOrNull { it.location.getDistance(p.location) }?.let { bot.attack(it) } ?: bot.idleAround(portal.location, 3)
    }

    /**
     * A tile in front of [portal], three steps toward the knight (where its pests come out): the portal stands on its
     * own platform, and a walk to its tile found no way there when the portal was near.
     */
    private fun approach(s: PestControlSession, portal: NPC): Location {
        val k = s.squire.location; val l = portal.location
        return l.transform(Integer.signum(k.x - l.x) * 3, Integer.signum(k.y - l.y) * 3, 0)
    }

    /** The standing portal the bot means to wait at for its shield, picked once. */
    private fun waitAt(bot: MinigameBot, s: PestControlSession): NPC? {
        val picked = (bot.memory["portal"] as? Int)?.let { s.portals[it] }
        if (picked != null && picked.isActive) return picked
        val standing = s.portals.filter { it.isActive }
        if (standing.isEmpty()) return null
        return standing.random().also { bot.memory["portal"] = s.portals.indexOf(it) }
    }

    /** By the knight: the pests that come for it, else stand guard. */
    private fun defend(bot: MinigameBot, s: PestControlSession) {
        val knight = s.squire
        val p = bot.player
        // what is hitting the knight comes first, wherever it stands (torchers and defilers do it from over the walls)
        val onKnight = pests(bot, knight.location, 20).filter { it.properties.combatPulse.getVictim() === knight }
        val fighting = p.properties.combatPulse.getVictim()
        if (fighting != null && (fighting in onKnight || onKnight.isEmpty()) && bot.near(knight.location, 15)) return
        val pest = onKnight.minByOrNull { it.location.getDistance(p.location) }
            ?: pests(bot, knight.location, 9).minByOrNull { it.location.getDistance(p.location) }
        when {
            pest != null -> bot.attack(pest)
            !bot.near(knight.location, 5) -> { bot.task = "back to the knight"; walkFar(bot, knight.location.transform(Random.nextInt(-3, 4), Random.nextInt(-3, 4), 0)) }
            else -> { bot.task = "guarding the knight"; bot.idleAround(knight.location, 4) }
        }
    }

    private fun exposed(s: PestControlSession) = s.squire.skills.lifepoints * 4 < s.squire.skills.maximumLifepoints * 3

    /** A gate beyond 14240 cannot be opened or closed until someone mends it. */
    internal fun repairTarget(options: List<Scenery>, from: Location, exposed: Boolean): Scenery? =
        options.filter { it.id in BROKEN }.minWithOrNull(compareBy<Scenery> {
            if (exposed && it.id in 14241..14248) 0 else 1
        }.thenBy { it.location.getDistance(from) })

    private fun repair(bot: MinigameBot, s: PestControlSession) {
        val p = bot.player
        if (!p.inventory.contains(HAMMER, 1) || !p.inventory.contains(LOGS, 1)) { defend(bot, s); return }
        @Suppress("UNCHECKED_CAST")
        val retry = bot.memory.getOrPut("repairRetry") { HashMap<Location, Int>() } as HashMap<Location, Int>
        val options = s.barricades.filter { it.isActive && (retry[it.location] ?: 0) <= bot.now &&
            it.location.withinDistance(s.squire.location, 25) }
        val broken = repairTarget(options, p.location, exposed(s)) ?: run { defend(bot, s); return }
        // Each successful repair transforms the object. A second stage on the same tile starts fresh.
        val tries = if (bot.memory["mending"] === broken) (bot.memory["tries"] as Int) + 1 else 1
        bot.memory["mending"] = broken
        bot.memory["tries"] = tries
        if (tries > 3) {
            retry[broken.location] = bot.now + 30
            bot.memory.remove("mending")
            defend(bot, s)
            return
        }
        bot.task = "repairing"
        bot.interact(broken, "repair")
    }

    /**
     * Across the island by the pathfinder's own route, through whichever gate is open (a portal's own gate broken shut
     * left its bots walking into it), else straight at it as a map click.
     */
    private fun walkFar(bot: MinigameBot, to: Location) {
        val p = bot.player
        val path = Pathfinder.find(p, to, true, Pathfinder.SMART)
        if (path.isSuccessful && !path.isMoveNear && path.points.isNotEmpty()) { p.pulseManager.clear(); path.walk(p) } else bot.walkTo(to)
    }

    /** Pests about [at] the bot may attack. */
    private fun pests(bot: MinigameBot, at: Location, within: Int): List<NPC> =
        RegionManager.getLocalNPCs(at, within).filter { it.id in PESTS && it.isActive && bot.canAttack(it) }

    /** Within the island's walls: the knight's side of the west, east and south gates. */
    private fun insideWalls(s: PestControlSession, l: Location): Boolean {
        val x = l.x - s.region.baseLocation.x; val y = l.y - s.region.baseLocation.y
        return x in 20..45 && y >= 26
    }

    /** [portal]'s gate when it is shut. */
    private fun shutGate(s: PestControlSession, portal: Int): Scenery? {
        val base = s.region.baseLocation
        val tiles = GATES[portal].map { (x, y) -> base.transform(x, y, 0) }
        return s.barricades.firstOrNull { it.isActive && it.id in SHUT && tiles.any { t -> t.x == it.location.x && t.y == it.location.y } }
    }

    /** The next stack of arrows from the pack when the quiver runs low, as Soul Wars' archers do. */
    private fun rearm(p: Player) {
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 20) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
    }

    private val COLOURS = listOf("purple", "blue", "yellow", "red")
}

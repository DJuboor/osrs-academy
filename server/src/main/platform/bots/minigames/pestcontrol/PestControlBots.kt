package platform.bots.minigames.pestcontrol

import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlActivityPlugin.BoatType
import content.minigame.pestcontrol.PestControlSession
import core.game.activity.ActivityManager
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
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
import java.util.WeakHashMap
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
 *
 * They play as regulars do, no beginners among them: they run again once rested, fight in their weapon's best style, pray for the portals and
 * the knight, take the portal with the fewest pests about it, two to a spinner that heals it, and go out in force while the
 * knight is safe. On a portal each uses the better of its two weapons at most ([PortalArms]). Of 20 to a lander before this the veterans lost most of their games; now they win more than four in five.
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

    /** Of a hundred guards, how many carry a bow, which reaches the torchers and defilers shooting the knight over the walls. */
    private const val ARCHERS = 70
    /** Of a hundred who go for the portals, how many are archers (the purple portal is weak to them) and how many mages (the blue one). */
    private const val PORTAL_ARCHERS = 30
    private const val PORTAL_MAGES = 20
    /** Of a hundred guards, how many stay home while the knight is well: more on the veteran lander, whose pests hit hardest. */
    private const val HOME = 40
    private const val VETERAN_HOME = 75
    /** Shares of the knight's hitpoints, in a hundred: from the one guards go out to the portals, under the other they come back. */
    private const val WELL = 75
    private const val HURT = 50
    /** Ticks into a game from which the portals want everyone the knight can spare: the pests about them only grow in number. */
    private const val LATE = 350
    /** Guards who stay with the knight even then. */
    private const val LAST_GUARDS = 2
    /** Fighters to each spinner healing the portal. */
    private const val TO_A_SPINNER = 2
    /** How many more pests a portal has about it than another before the team leaves it for that one. */
    private const val CROWDED = 6
    /** Ticks without a swing after which a fighter at a portal clears what stands in its way: longer than any weapon's rest. */
    private const val BLOCKED = 7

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
        return BotProfile("${role.name}:${lander.name}", levels, tier, if (role == PcRole.PORTALS) 0.8 else 0.5,
            maxOf(Competence.roll(), if (lander == Lander.VETERAN) Competence.SKILLED else Competence.AVERAGE))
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

    /** Their kit and food, and at most one more weapon ([PortalArms.pack]); a repairer has its hammer and logs as well. */
    override fun dress(bot: MinigameBot) {
        val repairer = role(bot) == PcRole.REPAIRER
        val style = when (role(bot)) {
            PcRole.DEFENDER -> if (Random.nextInt(100) < ARCHERS) Pvp.Style.RANGED else Pvp.Style.MELEE
            PcRole.PORTALS -> Random.nextInt(100).let { if (it < PORTAL_ARCHERS) Pvp.Style.RANGED else if (it < PORTAL_ARCHERS + PORTAL_MAGES) Pvp.Style.MAGIC else Pvp.Style.MELEE }
            PcRole.REPAIRER -> Pvp.Style.MELEE
        }
        Gear.dress(bot.player, bot.profile.gearTier, ranged = style == Pvp.Style.RANGED, mage = style == Pvp.Style.MAGIC, food = 12)
        PortalArms.pack(bot)
        if (repairer) { bot.player.inventory.add(Item(HAMMER)); bot.player.inventory.add(Item(LOGS, 10)) }
    }

    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        return session(p) != null || (bot.side != null && Lander.values().any { it.activity?.waitingPlayers?.contains(p) == true })
    }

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
            } else if (mine.size > wanted) {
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
        // out of energy the run goes off by itself, and a bot walked for the rest of its games
        if (!p.settings.isRunToggled && p.settings.runEnergy >= 20) p.settings.isRunToggled = true
        boost(bot, s)
        // out of food and nearly dead: back to the knight, and guard it from there
        if (Pvp.beaten(bot, *Gear.FOOD)) bot.memory["fellBack"] = true
        else if (p.skills.lifepoints * 2 >= p.skills.maximumLifepoints) bot.memory.remove("fellBack")
        if (bot.memory["fellBack"] == true && !bot.near(s.squire.location, 6)) { bot.flee(s.squire.location); return }
        val role = if (bot.memory["fellBack"] == true) PcRole.DEFENDER else role(bot)
        if (role == PcRole.DEFENDER && bot.memory["fellBack"] != true && goesOut(bot, s)) return portals(bot, s)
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
     * Whether a guard leaves the knight for the portals: some do while it is well, the same ones each time, and stay out until
     * it is hurt, so guards never shuffle as they move. With one portal left, or late in a game, all but [LAST_GUARDS] go
     * while next to nothing is on the knight, however hurt it is: pests kept coming to a portal few were at, until nobody
     * could get near it.
     */
    private fun goesOut(bot: MinigameBot, s: PestControlSession): Boolean {
        if (s.aportals.none { it.isActive }) return false
        val guards = bots.filter { session(it.player) === s && role(it) == PcRole.DEFENDER }
        val place = guards.indexOf(bot)
        if (place >= LAST_GUARDS && (s.ticks > LATE || s.portals.count { it.isActive } == 1)) {
            val threats = pests(bot, s.squire.location, 14).count { it.properties.combatPulse.getVictim() === s.squire }
            if (threats <= if (bot.memory["push"] == true) 4 else 2) { bot.memory["push"] = true; return true }
            bot.memory.remove("push")
        }
        val health = s.squire.skills.lifepoints * 100 / s.squire.skills.maximumLifepoints
        if (health < HURT) { bot.memory.remove("out"); return false }
        val home = if (lander(bot) == Lander.VETERAN) VETERAN_HOME else HOME
        if (bot.memory["out"] != true && (health < WELL || place * 100 < guards.size * home)) return false
        bot.memory["out"] = true
        return true
    }

    /** The portal each game's team is on. */
    private val goals = WeakHashMap<PestControlSession, NPC>()

    /** The unshielded portal the team is on or turns to, if any stands ([softest]). */
    private fun goal(s: PestControlSession): NPC? {
        val crowds = s.aportals.filter { it.isActive }.associateWith { o -> RegionManager.getLocalNPCs(o.centerLocation, 8).count { it.id in PESTS && it.isActive } }
        return softest(goals[s], crowds)?.also { goals[s] = it }
    }

    /**
     * Of the open portals, with the pests about each, the one with the fewest. The team stays on [now] once it is half dead,
     * or until it is [CROWDED] beside another: a team took them one at a time, and the knight got its 50 back from each.
     */
    internal fun softest(now: NPC?, crowds: Map<NPC, Int>): NPC? {
        val best = crowds.minByOrNull { it.value } ?: return null
        val here = crowds[now] ?: return best.key
        return if (now!!.skills.lifepoints * 2 < now.skills.maximumLifepoints || here < best.value + CROWDED) now else best.key
    }

    /**
     * Who of [crew] goes for which of [spinners]: up to [TO_A_SPINNER] each, whoever is on one already and then the nearest,
     * every spinner getting its first before any its second. One of the crew is always left for the portal.
     */
    internal fun prey(spinners: List<NPC>, crew: List<Player>): Map<Player, NPC> {
        val out = HashMap<Player, NPC>()
        val free = crew.toMutableList()
        for (sp in spinners) for (p in free.filter { it.properties.combatPulse.getVictim() === sp }.take(TO_A_SPINNER)) if (free.size > 1) { out[p] = sp; free.remove(p) }
        for (n in 1..TO_A_SPINNER) for (sp in spinners) {
            if (free.size <= 1 || out.values.count { it === sp } >= n) continue
            val p = free.minByOrNull { it.location.getDistance(sp.location) }!!
            out[p] = sp; free.remove(p)
        }
        return out
    }

    /**
     * The portal the team is on ([goal]), else the one it picked to wait at: out through that
     * portal's gate (opening it if shut), sending two fighters after each spinner healing it; while the shield is up, the pests
     * about it.
     */
    private fun portals(bot: MinigameBot, s: PestControlSession) {
        val p = bot.player
        val open = goal(s)
        val portal = open ?: waitAt(bot, s) ?: run { defend(bot, s); return }
        val index = s.portals.indexOf(portal)
        if (insideWalls(s, p.location)) shutGate(s, index)?.let { bot.task = "opening the gate"; bot.interact(it, "open"); return }
        if (!bot.near(portal.location, 9)) {
            // no nearer than at its last decision: a brawler stands in the way (they block a path, as in the real game), or
            // other pests do; it fights through them, the nearest first
            val here = p.location
            if (bot.memory["at"] == here) pests(bot, here, 3).minByOrNull { (if (it.name == "Brawler") 0 else 10) + it.location.getDistance(here) }?.let { strike(bot, it); return }
            bot.memory["at"] = here
            bot.task = "heading for the ${COLOURS[index]} portal"
            walkFar(bot, approach(s, portal))
            return
        }
        val fighting = p.properties.combatPulse.getVictim()
        if (portal === open) {
            if (clearing(bot)) return
            // a spinner gives a portal back a tenth of its hitpoints at a time: they die first, and the rest stay on the portal
            val spinners = pests(bot, portal.centerLocation, 7).filter { it.name.equals("spinner", true) }
            val crew = bots.filter { it.player.isActive && session(it.player) === s && it.memory["fellBack"] != true && it.near(portal.location, 9) }.map { it.player }
            val want = prey(spinners, crew)[p] ?: portal.takeIf { bot.canAttack(it) } ?: return
            // a mage clicks its spell each time
            if (fighting !== want || Pvp.kit(bot) == Pvp.Style.MAGIC) strike(bot, want)
            return
        }
        if (fighting != null) return
        pests(bot, p.location, 7).minByOrNull { it.location.getDistance(p.location) }?.let { strike(bot, it) } ?: bot.idleAround(portal.location, 3)
    }

    /**
     * Pests crowd about a portal until nobody can reach it or its spinners: a fighter that has not swung for [BLOCKED] ticks
     * kills what stands beside it (an archer, what is near), a spinner first and then a brawler, which blocks the most. True while it is at it.
     */
    private fun clearing(bot: MinigameBot): Boolean {
        val p = bot.player
        val m = bot.memory
        val fighting = p.properties.combatPulse.getVictim()
        val swing = p.properties.combatPulse.getNextAttack()
        if (m["swing"] != swing) { m["swing"] = swing; m["swungAt"] = bot.now }
        if (fighting != null && bot.now - (m["swungAt"] as Int) > BLOCKED) {
            val block = pests(bot, p.location, if (Pvp.kit(bot) == Pvp.Style.RANGED) 6 else 1).minByOrNull { when (it.name) { "Spinner" -> 0; "Brawler" -> 1; else -> 2 } }
            if (block != null) {
                m["clearing"] = block
                m["swungAt"] = bot.now
                if (fighting !== block) strike(bot, block)
                return true
            }
        }
        val block = m["clearing"] as? NPC ?: return false
        if (block === fighting && block.isActive && block.skills.lifepoints > 0) return true
        m.remove("clearing")
        return false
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
        // a blade takes those within the walls before a walk out through a gate, a bow those outside before what the blades can reach
        val archer = Pvp.kit(bot) == Pvp.Style.RANGED
        val pest = onKnight.minByOrNull { it.location.getDistance(p.location) + if (insideWalls(s, it.location) == archer) (if (archer) 4 else 15) else 0 }
            ?: pests(bot, knight.location, 9).minByOrNull { it.location.getDistance(p.location) }
        when {
            pest != null -> strike(bot, pest)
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

    /** The attack click on [target], with the weapon it has for it and in the style that hurts it most; a mage casts. */
    private fun strike(bot: MinigameBot, target: NPC) {
        PortalArms.take(bot, target, target.name == "Portal")
        if (Pvp.kit(bot) == Pvp.Style.MAGIC && Pvp.cast(bot, target)) { bot.task = "casting at ${target.name}"; return }
        stance(bot.player, target)
        bot.attack(target)
    }

    /** Rapid with a bow; with a blade the style whose bonus is best against [target]'s defence to it, aggressive before the others. */
    private fun stance(p: Player, target: NPC) {
        val tab = p.getExtension<WeaponInterface>(WeaponInterface::class.java) ?: return
        val styles = tab.weaponInterface?.attackStyles ?: return
        val mine = p.properties.bonuses; val its = target.properties.bonuses
        fun worth(st: WeaponInterface.AttackStyle) = when {
            st.style == WeaponInterface.STYLE_RAPID -> 1000.0
            st.bonusType > WeaponInterface.BONUS_CRUSH -> 0.0
            else -> (mine[st.bonusType] + 64.0) / (its[st.bonusType + 5] + 64.0) + when (st.style) { WeaponInterface.STYLE_AGGRESSIVE -> 0.1; WeaponInterface.STYLE_DEFENSIVE -> -0.1; else -> 0.0 }
        }
        val best = styles.indices.maxByOrNull { worth(styles[it]) } ?: return
        if (p.properties.attackStyle !== styles[best]) tab.restoreAttackStyle(best)
    }

    /** The prayers that help a style, best first. */
    private val BOOSTS = mapOf(
        Pvp.Style.MELEE to listOf(listOf(PrayerType.PIETY), listOf(PrayerType.CHIVALRY), listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES), listOf(PrayerType.SUPERHUMAN_STRENGTH, PrayerType.IMPROVED_REFLEXES)),
        Pvp.Style.RANGED to listOf(listOf(PrayerType.EAGLE_EYE), listOf(PrayerType.HAWK_EYE), listOf(PrayerType.SHARP_EYE)),
        Pvp.Style.MAGIC to listOf(listOf(PrayerType.MYSTIC_MIGHT), listOf(PrayerType.MYSTIC_LORE), listOf(PrayerType.MYSTIC_WILL)))

    /** The best of [BOOSTS] its levels allow, up only while the bot is on a portal, a spinner or a pest that is on the knight. */
    private fun boost(bot: MinigameBot, s: PestControlSession) {
        val p = bot.player
        val foe = p.properties.combatPulse.getVictim() as? NPC
        val worth = foe != null && (foe in s.portals || foe.name.equals("spinner", true) || foe.properties.combatPulse.getVictim() === s.squire)
        if (!worth || !Pvp.prays(bot) || p.skills.prayerPoints <= 0) {
            if (bot.memory.remove("boost") != null) p.prayer.reset()
            return
        }
        val prayer = p.skills.getStaticLevel(Skills.PRAYER); val defence = p.skills.getStaticLevel(Skills.DEFENCE)
        val want = BOOSTS[Pvp.kit(bot)]?.firstOrNull { set -> set.all { prayer >= it.level && defence >= when (it) { PrayerType.PIETY -> 70; PrayerType.CHIVALRY -> 65; else -> 1 } } } ?: return
        for (t in want) if (!p.prayer.get(t)) { p.prayer.toggle(t); bot.memory["boost"] = true }
    }

    /** The next stack of arrows from the pack when the quiver runs low, as Soul Wars' archers do. */
    private fun rearm(p: Player) {
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 20) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
    }

    private val COLOURS = listOf("purple", "blue", "yellow", "red")
}

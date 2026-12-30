package content.system.groupfinder

import content.system.groupfinder.Activities.Activity
import content.system.groupfinder.GroupFinder.Group
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.repository.Repository
import platform.agent.Agents
import platform.rl.Boss
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * RL agents in the Group Finder's groups. Which activity an RL agent may fill a place of, and with what, is the
 * per-target table the fight server serves (GET <rl_fight_url>/targets: research/rl/league/fight.json's `targets`, re-read every
 * [REFRESH_MS]): an activity's entry names its best policy, the boss kit tier it fights in, its verdict and a note. Every
 * boss with a policy fills, checked or not (even a member under its own gate helps a
 * player), the window telling which ([label]: checked, untested, or the entry's note); a minigame fills only with a
 * `checked` verdict (a team with it did better than with the place empty), and nothing that underperforms ([why]).
 *
 * A boss's member is a character of the world's own, `rl_gf<n>`, logged in through the agent layer with the RL
 * environment's password (an RL agent's name icon), kitted in the boss's kit at the table's tier (Boss.KITS)
 * with a teleport tab for the policy's leave head, and taken into the group as any member is (its
 * clan channel, so LootShare and CoinShare count it). It takes the group's teleport and the fight server's /fight
 * walks it to the boss (the planner's crossings), into the room and fights it with the table's policy (env_seat, one
 * step a tick) until its trip ends; then, while the group lasts, it restocks at once and goes back (a death respawns
 * first). A fight that fails (the fight server down or refusing) is tried again at the door, never a reason to leave:
 * a member leaves only when its group ends, a person takes its place, or nobody of its people comes to the door in
 * [WAIT_MS]. Its leaving logs it out. It says each step in the group's channel ([say]) with its role:
 * every boss member fights the boss with the same policy, so its role is "fighting <boss>" ([role]).
 *
 * Around the policy's fight, a scripted step once a tick ([tend]): a member never stands on another
 * player's tile (a tile of its own by the door, [doorTile]; a step off a shared one in the room to a tile its attack still
 * reaches from, [unstack]), and between kills (its boss down) it takes from the floor its own drops
 * (LootShare's land for their looter) and food or potions nobody owns, never another player's item ([tidy]).
 *
 * God Wars' doors ([prepare]): a door opens to a player holding its god's killcount and takes the count (GodwarsMapzone);
 * a member arrives holding the count its door asks (Scaling.count(40, 5)), credited once a trip, since its policy fights
 * bosses, not the stronghold's minions; with the way in a player has made once (the rope tied at the hole, the knight
 * met: varbits 3932 and 3936; at Zilyana the ropes tied at her rocks, 3933 and 3934) and a hammer for the Bandos stronghold's big door. Everything else is the engine's own:
 * the hole's Agility, the big door's Strength, the room's own need.
 *
 * A minigame's member ([minigameBot]) is one of the game's scripted bots that plays the whole game by its policy once in
 * the group (platform.rl.Seats.play, the game's dial `rl_bots_<game>`; Stealing Creation's: its rows in the game's own
 * space, every act its policy's, in a role's kit), the window saying its policy's label (checked).
 */
object RlMembers {
    const val REFRESH_MS = 60_000L
    /** The longest /fight is waited for: a 3,000-tick trip at 600 ms, and the way in. */
    const val FIGHT_TIMEOUT_MS = 40 * 60_000L
    /** The wait before a failed fight is tried again, doubling with each failure in a row up to [RETRY_MAX_MS]. */
    const val RETRY_MS = 5_000L
    const val RETRY_MAX_MS = 60_000L
    /** How near a person stands to the door for a waiting member to go in with them, in tiles. */
    const val NEAR = 4
    /** The members a waiting member goes in with: people, co-pilots and residents, a character of its own (the owner's call:
     *  a resident is a player of the world, as the stand-in leader of the end-to-end check is); never RL or bots. */
    val PLAYERS = setOf(GroupFinder.Kind.PEOPLE, GroupFinder.Kind.COPILOT, GroupFinder.Kind.RESIDENT)
    /** How long a member waits at the door for a person: the group's teleport wait or ten minutes, the lesser. */
    val WAIT_MS = minOf(GroupFinder.TELEPORT_WAIT_MS, 10 * 60_000L)
    /** A minigame teleport's animation and landing, before the walk in. */
    const val LANDS_MS = 4_000L
    private const val HAMMER = 2347
    private const val VARROCK_TAB = 8007
    /** The quests the way into a boss's lair asks of a member (the Corporeal Beast's passage), beside a team fight's own. */
    private val WAY_IN = mapOf("corp" to mapOf(content.data.Quests.SUMMERS_END.questName to 100))
    /** A God Wars boss's faction, as its killcount attribute names it (`gwd:<faction>kc`). */
    val FACTIONS = mapOf("graardor" to "bandos", "zilyana" to "saradomin", "kril" to "zamorak", "kreearra" to "armadyl")
    /** A minigame's game name in Seats' dial (`rl_bots_<game>`), where it is not its activity's key. */
    private val GAMES = mapOf("cw" to "castlewars")

    /** An entry of the table: the policy (fight.json's name), the boss kit tier, the verdict, and what the window says of
     *  its member in place of checked or untested (Corp's "weak alone, better in a full party"). */
    class Target(val key: String, val policy: String, val verdict: String, val kit: String = "bis", val note: String = "")

    /** What the window says of [t]'s member beside "RL agent". */
    fun label(t: Target) = t.note.ifEmpty { if (t.verdict == "checked") "checked" else "untested" }

    /** Tests set these; null reads the world's config (`rl_fight_url`, `rl_fight_world`: this world's MCP URL as the fight server reaches it). */
    @Volatile var urlOverride: String? = null
    @Volatile var targetsOverride: Map<String, Target>? = null
    private val configured by lazy { ServerConfigParser.tomlData?.getString("world.rl_fight_url", "")?.takeIf { it.isNotBlank() } }
    private val worldConfigured by lazy { ServerConfigParser.tomlData?.getString("world.rl_fight_world", "")?.takeIf { it.isNotBlank() } }
    val url: String? get() = urlOverride ?: configured

    @Volatile private var fetched: Map<String, Target> = emptyMap()
    @Volatile private var fetchedAt = 0L
    private val client: HttpClient by lazy { HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build() }

    /** The table, as last read (a read every [REFRESH_MS] goes on its own thread: the tick never waits on it). */
    fun targets(): Map<String, Target> {
        targetsOverride?.let { return it }
        val to = url ?: return emptyMap()
        val now = platform.clock.GameClock.millis()
        if (now - fetchedAt > REFRESH_MS) {
            fetchedAt = now
            Thread({
                try {
                    val r = client.send(HttpRequest.newBuilder(URI.create(to.trimEnd('/') + "/targets")).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString())
                    if (r.statusCode() == 200) fetched = parse(r.body())
                } catch (_: Exception) {} // the last table stands until the server answers
            }, "rl-members-targets").apply { isDaemon = true }.start()
        }
        return fetched
    }

    /** /targets' JSON: {key: {policy, verdict, kit, note}}. */
    fun parse(json: String): Map<String, Target> {
        val m = org.json.simple.JSONValue.parse(json) as? Map<*, *> ?: return emptyMap()
        return m.entries.mapNotNull { (k, v) ->
            val e = v as? Map<*, *> ?: return@mapNotNull null
            val policy = e["policy"]?.toString() ?: return@mapNotNull null
            k.toString() to Target(k.toString(), policy, e["verdict"]?.toString() ?: "not checked", e["kit"]?.toString() ?: "bis", e["note"]?.toString() ?: "")
        }.toMap()
    }

    /** Why an RL agent cannot take a place of [a] here ("" when it can): no fight server, no policy, or its group did worse
     *  with it; a boss fills checked or not, a minigame only once checked and with the game's RL bots on (Seats). */
    fun why(a: Activity): String {
        if (url == null && targetsOverride == null) return "off"
        val t = targets()[a.key] ?: return "not trained"
        if (t.verdict == "underperforms") return "underperforms"
        if (a.tab == Activities.BOSSES) return if (a.at == null || Boss.general(a.key) == null) "no way in" else ""
        if (t.verdict != "checked") return "not checked"
        return if (platform.rl.Seats.on(game(a))) "" else "off"
    }

    fun game(a: Activity) = GAMES[a.key] ?: a.key

    // ---- a minigame's member: one of its RL-driven bots ----

    /** An idle bot of [a] that may play by RL, with what the window says of it: its game's policy's label (checked: one
     *  policy plays every competence of a minigame, so its competence's wall tier would name a policy it does not play);
     *  null when none. */
    fun minigameBot(a: Activity, idle: List<Player>): Pair<Player, String>? {
        val bots = a.bots?.invoke()?.bots ?: return null
        val tier = targets()[a.key]?.let { label(it) } ?: "checked"
        for (p in idle) {
            val b = bots.firstOrNull { it.player === p } ?: continue
            if (platform.rl.Seats.rl(b, game(a))) return p to tier
        }
        return null
    }

    // ---- a boss's member: a character of the world's own ----

    class Run(val group: Group, val name: String) {
        @Volatile var player: Player? = null
        var errors = 0
        var trips = 0
        /** The lines it said in its group's channel, the last [SAID]. */
        val said = ArrayDeque<String>()
        /** Its own tile at the door ([doorTile]), and the tile a step off a shared one goes to ([unstack]): no other member takes either. */
        @Volatile var spot: Location? = null
        @Volatile var stepTo: Location? = null
        /** The tick of its last take from the floor ([tidy]) and the foe a step off a shared tile broke its attack on ([unstack]). */
        var taking = -100
        var foe: NPC? = null
        var took = 0
    }

    private const val SAID = 20

    /** What a member does after a trip: fights on in the room (cut at max_ticks), restocks and goes back, or tries again. */
    enum class Next { ROOM, RESTOCK, RETRY }

    /** After /fight's [answer] (any thread): a failure is tried again ([Next.RETRY]) after [backoff], never a leave. */
    fun next(run: Run, answer: Map<String, Any?>): Next {
        val failed = answer["result"]?.toString()?.startsWith("error") == true
        run.errors = if (failed) run.errors + 1 else 0
        return when {
            failed -> Next.RETRY
            answer["ended"] == "max_ticks" -> Next.ROOM
            else -> Next.RESTOCK
        }
    }

    fun backoff(errors: Int): Long = minOf(RETRY_MS shl (errors - 1).coerceIn(0, 10), RETRY_MAX_MS)

    /** A boss member's role, as its group's channel hears it: every one fights the boss with the same policy (no tank or
     *  minion killer yet). */
    fun role(a: Activity) = "fighting ${a.name}"

    /** [name]'s line in its group's channel (game thread), said as a player says one there. */
    fun say(name: String, line: String) {
        val run = runs[name] ?: return
        val p = run.player ?: return
        run.said.addLast(line)
        if (run.said.size > SAID) run.said.removeFirst()
        if (p.communication.clan === run.group.clan) run.group.clan.message(p, line)
    }

    /** Its line after a trip, before it restocks (game thread): what the trip left it with. */
    fun restockLine(p: Player, answer: Map<String, Any?>): String = when {
        answer["ended"] == "death" -> "Died, restocking, back soon."
        p.inventory.toArray().none { it != null && it.definition.hasAction("eat") } -> "Out of food, restocking, back soon."
        else -> "Restocking, back soon."
    }

    val runs = LinkedHashMap<String, Run>()
    private var next = 1

    /** Starts a member for [g] (game thread): its place is held while it logs in; false when it cannot. Tests set it. */
    var spawn: (Group) -> Boolean = { g -> start(g) }

    private fun start(g: Group): Boolean {
        val t = targets()[g.activity.key] ?: return false
        Boss.kits(g.activity.key)?.get(t.kit) ?: return false
        var name: String
        do { name = "rl_gf${next++}" } while (Repository.getPlayerByName(name) != null || runs.containsKey(name))
        val run = Run(g, name)
        runs[name] = run
        g.invited[name] = GroupFinder.now() + GroupFinder.INVITE_MS
        Thread({ live(run, t) }, "rl-member-$name").apply { isDaemon = true }.start()
        return true
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(30, java.util.concurrent.TimeUnit.SECONDS)

    private fun log(msg: String) = core.api.log(this::class.java, core.tools.Log.INFO, "rl member: $msg")

    /** A member's life (its own thread): in, kitted, into the group, then trips until the group ends or it fails. */
    private fun live(run: Run, t: Target) {
        val g = run.group
        try {
            platform.rl.Env.account(run.name) // made, or moved to the host's own password
            platform.agent.Tools.all.first { it.name == "login" }.run(mapOf("username" to run.name, "password" to platform.rl.Env.PASSWORD))
            val joined: String? = game {
                val p = Agents.get(run.name)?.player ?: return@game "it did not log in"
                run.player = p
                p.setAttribute(platform.rl.Duel.ARENA, true) // plays as the RL arena's characters do: a bot's fights, quiet, its kit's levels no milestones
                prepare(p, g.activity, t)
                GroupFinder.join(p, g)?.let { return@game it }
                tend(run, g.activity)
                g.member(p)?.let { m -> m.tier = label(t); GroupFinder.ready(g, m, true) } // the window's "RL agent, untested"
                say(run.name, "${platform.agent.AiPlay.shown("RL agent").replaceFirstChar { it.uppercase() }}, ${role(g.activity)}: on my way.")
                if (go(p, g.activity)) null else "its teleport did not go"
            }
            if (joined != null) { log("${run.name} not in ${g.name}: $joined"); return }
            Thread.sleep(LANDS_MS)
            while (inGroup(run)) {
                // to the room's door, and in only with the group's people
                if (!approach(run, g, t)) break
                val answer = fight(run, g.activity)
                run.trips++
                record(run, g, answer)
                if (!inGroup(run)) break
                when (next(run, answer)) {
                    Next.ROOM -> continue
                    Next.RETRY -> {
                        // the fight server down or refusing: tried again from the door (no reason to leave)
                        log("${run.name}'s fight in ${g.name} failed (${run.errors} in a row): ${answer["result"]}")
                        if (run.errors == 1) game { say(run.name, "My fight did not start, trying again.") }
                        Thread.sleep(backoff(run.errors))
                        if (game { run.player?.let { DeathTask.isDead(it) } } != true) continue
                    }
                    Next.RESTOCK -> {}
                }
                // back for the next trip: a death respawns first (a leave with no kill answers "timeout" too: it restocks like any)
                val deadline = platform.clock.GameClock.millis() + 60_000
                while (game { run.player?.let { DeathTask.isDead(it) } == true } && platform.clock.GameClock.millis() < deadline) Thread.sleep(600)
                Thread.sleep(1_200) // the leave's teleport lands
                game { run.player?.let { p -> if (inGroup(run)) { say(run.name, restockLine(p, answer)); prepare(p, g.activity, t); go(p, g.activity) } } }
                Thread.sleep(LANDS_MS)
            }
        } catch (e: Exception) {
            log("${run.name} in ${g.name}: ${e.message}")
        } finally {
            g.invited.remove(run.name)
            try { game { leave(run) } } catch (_: Exception) {}
        }
    }

    /**
     * A member's way to its room (its own thread): walked to the room's last door (God Wars: the killcount door; a lair:
     * where its fight starts) and held there, idle (it prays and eats only when attacked), until a person of the group is
     * within [NEAR] tiles of the door or in the room; or at once, when it is in the room already. False when no person
     * comes within [WAIT_MS] (it says so in the clan channel and leaves the group) or the group is gone.
     */
    private fun approach(run: Run, g: Group, t: Target): Boolean {
        val a = g.activity
        val (door, room) = game { door(a) to Boss.general(a.key)?.floor }
        // a team's fight (the Kalphite King, Rise of the Six): an instance its people go down into, the member after them
        val stage = game { Boss.general(a.key)?.stage }
        // a private instance its people are in (content.boss.instances): in to them, from wherever it stands
        if (stage == null && game { followInstance(run, g) }) { Thread.sleep(1_200); return true }
        if (game { run.player?.let { p -> if (stage != null) stage.instance(p) != null else Boss.inChamber(p, Boss.general(a.key)!!) } } == true) return true
        val travel = platform.agent.Tools.all.first { it.name == "travel_to" }
        var arrived = false
        for (i in 0 until 40) {
            if (!inGroup(run)) return false
            val r = try { travel.run(mapOf("player" to run.name, "x" to door.x, "y" to door.y, "z" to door.z)) as? Map<*, *> } catch (e: Exception) { mapOf("result" to "error", "reason" to e.message) }
            game { run.player?.let { p -> Agents.get(run.name)?.let { guard(p, it) } } }
            if (r?.get("result") == "arrived") { arrived = true; break }
            // in danger on the way (Zilyana's followers killed a member walking in: r41-bosses-e2e), or no way: the fallback
            if (r?.get("result") != "in_progress") { log("${run.name}'s way to ${a.name}'s door: ${r?.get("result")} ${r?.get("reason")}"); break }
        }
        // a way it cannot walk (Zilyana's rocks, Kree'arra's grapple, K'ril's stronghold, the Queen's tunnel): put at the door
        if (!arrived) putAtDoor(run, a, t)
        // on a tile of its own by the door, never another member's or a person's
        else game { run.player?.let { p -> doorTile(run, a).takeIf { it != p.location }?.let { s -> Agents.get(run.name)?.send(core.net.packet.`in`.Packet.WorldspaceWalk(p, s.x, s.y, false)) } } }
        val until = platform.clock.GameClock.millis() + WAIT_MS
        var waited = false
        while (platform.clock.GameClock.millis() < until) {
            if (!inGroup(run)) return false
            // dead while it waited (a door's minions): back to the door, kitted again, once it has respawned
            if (game { run.player?.let { p -> !DeathTask.isDead(p) && !p.location.withinDistance(door, 16) } } == true) putAtDoor(run, a, t)
            var followed = false
            if (game { run.player?.let { p -> Agents.get(run.name)?.let { guard(p, it) } }; if (stage != null) follow(run, g, stage) else (followInstance(run, g).also { followed = it } || mayEnter(g, door, room)) }) {
                if (followed) Thread.sleep(1_200) // the way in lands
                game { run.spot = null; run.player?.let { p -> killcount(p, a) } } // the door takes the count on every way in, so each trip has its own
                if (run.errors == 0 || waited) game { say(run.name, "Going in.") } // a fight tried again at once goes in quietly
                // what the wait cost it restocked (a lair's member waits inside: the Kings ate its food before its people came)
                if (waited) game { run.player?.let { p -> if (!DeathTask.isDead(p)) prepare(p, a, t) } }
                return true
            }
            if (!waited && run.errors == 0) game { say(run.name, if (run.trips == 0) "At the door, waiting for you." else "Back at the door.") }
            waited = true
            Thread.sleep(600)
        }
        game { say(run.name, "Nobody came to the door in ${WAIT_MS / 60_000} minutes: leaving.") }
        return false
    }

    /** A team fight's way in (game thread): once a player of [g] ([PLAYERS]) is in an instance of it, the member goes into
     *  that same one as the content joins a team's player (no totem, never an instance of its own); false until then. */
    fun follow(run: Run, g: Group, stage: platform.rl.Team.Stage): Boolean {
        val p = run.player ?: return false
        val with = g.members.firstNotNullOfOrNull { m -> m.player?.takeIf { q -> m.kind in PLAYERS && q.isActive && stage.instance(q) != null } } ?: return false
        return !DeathTask.isDead(p) && stage.follow(p, with)
    }

    /** The door a member waits at for [a] (game thread): a God Wars chamber's killcount door, else where its fight starts
     *  (a team fight's: outside, where its people go down). */
    fun door(a: Activity): core.game.world.map.Location {
        val g = Boss.general(a.key)!!
        g.stage?.let { return it.outside }
        return (-12..12).asSequence().flatMap { dx -> (-12..12).asSequence().map { dy -> core.game.world.map.RegionManager.getObject(g.start.transform(dx, dy, 0)) } }
            .firstOrNull { it != null && it.id in 26425..26428 }?.location ?: g.start
    }

    /** [run]'s member put at [a]'s door (its own tile by [waitAt]: [doorTile]) in its kit again (any thread): what the way cost it (food eaten, a
     *  death's lost pack) restocked, so its fight has its supplies and its teleport out. */
    private fun putAtDoor(run: Run, a: Activity, t: Target) {
        val deadline = platform.clock.GameClock.millis() + 60_000
        while (game { run.player?.let { DeathTask.isDead(it) } == true } && platform.clock.GameClock.millis() < deadline) Thread.sleep(600)
        game { run.player?.let { p -> prepare(p, a, t); core.api.teleport(p, doorTile(run, a)) } }
        Thread.sleep(1_200)
    }

    /** Where a member that could not walk to [a]'s door is put (the way-in fallback): outside a God Wars chamber's door
     *  (GodwarsMapzone's tile, its killcount still asked there), else where a lair's fight starts. */
    fun waitAt(a: Activity): core.game.world.map.Location {
        val g = Boss.general(a.key)!!
        g.stage?.let { return it.outside }
        return content.area.trollheim.GodwarsMapzone.outsideChamber(g.centre) ?: g.start
    }

    /**
     * Whether a member may go in (game thread): a player of [g] ([PLAYERS]) is in the [room] (a person, not
     * a member, calls the way in, so standing at the door is not yet going in); with no room known, one within [NEAR] of [door].
     */
    fun mayEnter(g: Group, door: core.game.world.map.Location, room: core.game.world.map.zone.ZoneBorders?): Boolean = g.members.any { m ->
        val q = m.player
        m.kind in PLAYERS && q != null && q.isActive &&
            (if (room != null) room.insideBorder(q.location) else q.location.z == door.z && q.location.withinDistance(door, NEAR))
    }

    /** The private instance of [g]'s boss room a player of [g] ([PLAYERS]) stands in (content.boss.instances), or null. */
    fun groupInstance(g: Group): content.boss.instances.BossInstances.Instance? = g.members.firstNotNullOfOrNull { m ->
        m.player?.takeIf { m.kind in PLAYERS && it.isActive }?.let { content.boss.instances.BossInstances.of(it) }?.takeIf { it.room.key == g.activity.key }
    }

    /** A boss member into its people's private instance (game thread), as a team-mate joins one, never paying: true when it
     *  stands in it or was just put in; false when none of its people is in one. */
    fun followInstance(run: Run, g: Group): Boolean {
        val p = run.player ?: return false
        val inst = groupInstance(g) ?: return false
        if (content.boss.instances.BossInstances.of(p) === inst) return true
        if (DeathTask.isDead(p)) return false
        return content.boss.instances.BossInstances.join(p, inst)
    }

    /** A God Wars member's killcount for [a]'s door (game thread): what the door asks (GodwarsMapzone), which it takes on the way in. */
    fun killcount(p: Player, a: Activity) {
        val faction = FACTIONS[a.key] ?: return
        val need = platform.scaling.Scaling.count(40, 5)
        if (p.getAttribute("gwd:${faction}kc", 0) < need) p.setAttribute("/save:gwd:${faction}kc", need)
    }

    /** Idle at a door (game thread): attacked, it prays Protect from Melee and eats under 60%; else no prayer drains. */
    private fun guard(p: Player, a: platform.agent.Agent) {
        val melee = core.game.node.entity.player.link.prayer.PrayerType.PROTECT_FROM_MELEE
        if (p.inCombat()) {
            if (!p.prayer.get(melee) && p.skills.prayerPoints > 0) p.prayer.toggle(melee)
            if (p.skills.lifepoints < 0.6 * p.skills.maximumLifepoints && platform.rl.Duel.canEat(p)) platform.rl.Duel.click(a, p, listOf(385, 3144), "Eat")
        } else if (p.prayer.get(melee)) p.prayer.toggle(melee)
    }

    // ---- its own tile and its own items, around the policy's fight ----

    /** How many one-tile steps from its waiting spot a member looks for a tile of its own. */
    const val SPREAD = 4
    /** The ticks a take from the floor is given before the next is tried. */
    const val TAKE_TICKS = 8
    private const val VIAL = 229

    private fun key(l: Location) = (l.z shl 28) or (l.x shl 14) or l.y

    /** The tiles of the players near [p] but [p] (people, members, anyone: a member never stands on one) and the door
     *  tiles and steps' tiles the other members hold. */
    fun busy(p: Player): Set<Int> = RegionManager.getLocalPlayers(p.location, SPREAD + 2).filter { it !== p && it.isActive }.map { key(it.location) }.toSet() +
        runs.values.filter { it.player !== p }.flatMap { listOfNotNull(it.spot?.let(::key), it.stepTo?.let(::key)) }

    /** A tile a player can stand on: no object, no blocked floor (the size-1 checks' tile bits, Terrain's masks less their walls). */
    fun standable(l: Location) = RegionManager.getClippingFlag(l.z, l.x, l.y) and 0x12c0100 == 0

    /** The nearest free tile to [from]: from the standable tile nearest it (a God Wars waiting spot stands in the wall's
     *  blocked tiles), by open one-tile steps (Terrain.open) up to [SPREAD] tiles off [from], none [busy] or in [room]; null when none. */
    fun freeTile(from: Location, busy: Set<Int>, room: ZoneBorders? = null): Location? {
        fun ok(l: Location) = room == null || !room.insideBorder(l)
        fun near(l: Location) = maxOf(kotlin.math.abs(l.x - from.x), kotlin.math.abs(l.y - from.y)) <= SPREAD
        val start = (0..SPREAD).asSequence().flatMap { r -> (-r..r).asSequence().flatMap { dx -> (-r..r).asSequence().filter { dy -> maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) == r }.map { dy -> from.transform(dx, dy, 0) } } }
            .firstOrNull { standable(it) && ok(it) } ?: return null
        val seen = hashSetOf(key(start))
        var ring = listOf(start)
        while (ring.isNotEmpty()) {
            ring.filter { key(it) !in busy }.minByOrNull { it.getDistance(from) }?.let { return it }
            ring = ring.flatMap { t -> platform.rl.Terrain.COMPASS.filter { (dx, dy) -> platform.rl.Terrain.open(t, dx, dy) }.map { (dx, dy) -> t.transform(dx, dy, 0) } }
                .filter { near(it) && ok(it) && seen.add(key(it)) }
        }
        return null
    }

    /** [run]'s own tile at [a]'s door (game thread): the nearest free one to its waiting spot ([waitAt]), outside a God Wars
     *  chamber, held for it ([Run.spot]) so two members never pick one tile (no death-dot at the door). */
    fun doorTile(run: Run, a: Activity): Location {
        val p = run.player!!
        val base = waitAt(a)
        val room = if (a.key in FACTIONS) Boss.general(a.key)!!.floor else null
        return (run.spot?.takeIf { key(it) !in busy(p) } ?: freeTile(base, busy(p), room) ?: base).also { run.spot = it }
    }

    /** One step off a tile [p] shares with another player (game thread), to the nearest free tile beside it, one its
     *  attack still reaches its foe from when there is one (so the fight goes on from there): the tile it steps to, or null. A
     *  scripted step around the policy's fight, never inside it (no death-dot in the room). */
    fun unstack(run: Run, p: Player): Location? {
        val taken = busy(p)
        if (key(p.location) !in taken || p.walkingQueue.isMoving) return null
        val foe = (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { it.isActive && !DeathTask.isDead(it) }
        val view = foe?.let { f ->
            val off = maxOf(0, f.location.x - p.location.x, p.location.x - (f.location.x + f.size() - 1), f.location.y - p.location.y, p.location.y - (f.location.y + f.size() - 1))
            platform.rl.Terrain.view(p.location, f.location to f.size(), if (off > 1) 7 else 0)
        }
        val bits = platform.rl.Terrain.BITS.size
        val to = (1..8).filter { k -> platform.rl.Terrain.tile(p.location, k)?.let { key(it) !in taken } == true }
            .sortedBy { k -> (if (view != null && view[k * bits + 4] > 0) 0 else 2) + (if (k % 2 == 1) 0 else 1) } // its foe still reached, then a straight step
            .firstOrNull()?.let { platform.rl.Terrain.tile(p.location, it) } ?: return null
        // the attack stopped for the step (its chase would walk it back onto the shared tile) and taken up again from there
        if (foe != null) p.properties.combatPulse.stop()
        p.walkingQueue.reset()
        p.walkingQueue.addPath(to.x, to.y)
        run.foe = foe; run.stepTo = to
        return to
    }

    /** Whether [g]'s boss is down (game thread): none of the NPCs whose deaths make the kill (its forms, the kings) stands
     *  in the room. Its bodyguards may: at God Wars they respawn faster than the room ever clears, so a member waiting for a
     *  clear room would never take anything. */
    fun lull(g: Boss.General, npcs: List<core.game.node.entity.npc.NPC> = RegionManager.getLocalNPCs(g.centre, 32), floor: ZoneBorders = g.floor): Boolean = npcs.none { n ->
        n.id in g.killIds && floor.insideBorder(n.location) && n.isActive && !DeathTask.isDead(n) && n.respawnTick <= GameWorld.ticks && n.skills.lifepoints > 0
    }

    /** [g]'s floor where [p] fights it: the real room's, or its private instance's copy (content.boss.instances). */
    fun floorOf(p: Player, g: Boss.General): ZoneBorders = Boss.instanceOf(p, g)?.let { i ->
        ZoneBorders(g.floor.southWestX + i.dx, g.floor.southWestY + i.dy, g.floor.northEastX + i.dx, g.floor.northEastY + i.dy, g.start.z, true)
    } ?: g.floor

    /** What [p] may take from [g]'s floor: its own drops (a LootShare or CoinShare drop lands for its looter: 4f0d3c11a) but
     *  empty vials, and food or potions nobody owns; never another player's item, private or not. */
    fun takeable(g: Boss.General, p: Player): List<core.game.node.item.GroundItem> {
        val c = floorOf(p, g); val z = g.start.z; val out = ArrayList<core.game.node.item.GroundItem>()
        for (cx in (c.southWestX shr 3)..(c.northEastX shr 3)) for (cy in (c.southWestY shr 3)..(c.northEastY shr 3))
            for (gi in RegionManager.getRegionChunk(Location.create(cx shl 3, cy shl 3, z)).items) {
                if (gi.isRemoved || GameWorld.ticks >= gi.decayTime || gi.location.z != z || !c.insideBorder(gi.location) || gi.id == VIAL) continue
                val supply = gi.definition.hasAction("eat") || gi.definition.hasAction("drink")
                if (gi.droppedBy(p) || (gi.dropperUid == -1 && supply)) out.add(gi)
            }
        return out
    }

    /** [looter]'s [drop] from a kill, as it lands: a member's own valuable one (Drops.VALUABLE; coins by their number) stays
     *  the member's until it is gone. */
    @JvmStatic fun keeps(drop: core.game.node.item.GroundItem?, looter: Player?) {
        if (drop == null || looter == null || runs[looter.name]?.player !== looter) return
        val worth = if (drop.id == org.rs09.consts.Items.COINS_995) drop.amount.toLong() else platform.scaling.Drops.worth(drop)
        if (worth >= platform.scaling.Drops.VALUABLE) drop.isRemainPrivate = true
    }

    /** One take from the floor (game thread), while [p] stands alive and idle in [a]'s room between kills (its boss down,
     *  [lull]), with a free slot: food and potions first, the nearest, then its own loot by value; true
     *  when it went for one. A scripted step between kills, around the policy's fight. */
    fun tidy(run: Run, p: Player, a: Activity): Boolean {
        val g = Boss.general(a.key) ?: return false
        val floor = floorOf(p, g)
        if (!floor.insideBorder(p.location) || DeathTask.isDead(p) || p.walkingQueue.isMoving || p.inventory.freeSlots() == 0) return false
        if (GameWorld.ticks - run.taking < TAKE_TICKS || !lull(g, RegionManager.getLocalNPCs(p.location, 32), floor)) return false
        val items = takeable(g, p)
        val gi = items.filter { it.definition.hasAction("eat") || it.definition.hasAction("drink") }.minByOrNull { it.location.getDistance(p.location) }
            ?: items.maxByOrNull { it.value } ?: return false
        val opt = gi.interaction.options.indexOfFirst { it?.name.equals("Take", true) }.takeIf { it >= 0 } ?: return false
        val agent = Agents.get(run.name) ?: return false
        agent.send(core.net.packet.`in`.Packet.GroundItemAction(p, opt, gi.id, gi.location.x, gi.location.y))
        run.taking = GameWorld.ticks; run.took++
        return true
    }

    /** [run]'s step around its fight, once a tick while it lives (game thread): off a shared tile, its attack on again
     *  where the step broke it, and a take from the floor between kills. */
    private fun tend(run: Run, a: Activity) {
        GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1) {
            override fun pulse(): Boolean {
                if (!runs.containsKey(run.name)) return true
                val p = run.player?.takeIf { it.isActive } ?: return false
                if (DeathTask.isDead(p)) return false
                if (!p.walkingQueue.isMoving) run.stepTo = null
                run.foe?.let { f -> if (!p.walkingQueue.isMoving) { run.foe = null; if (f.isActive && !DeathTask.isDead(f) && !p.properties.combatPulse.isAttacking) p.attack(f) } }
                if (unstack(run, p) == null) tidy(run, p, a)
                return false
            }
        })
    }

    private fun inGroup(run: Run): Boolean = run.player?.let { p -> GroupFinder.groups.containsKey(run.group.id) && run.group.member(p) != null && p.isActive } == true

    /** Out of its group and the world (game thread). */
    private fun leave(run: Run) {
        runs.remove(run.name)
        val p = run.player ?: Agents.get(run.name)?.player
        if (p != null) run.group.member(p)?.let { m -> if (GroupFinder.groups.containsKey(run.group.id)) GroupFinder.leave(run.group, m) }
        Agents.get(run.name)?.let { Agents.logout(it) }
    }

    /** The group or a member's leaving: a member of the world's own goes with it (game thread), saying [why] first. */
    fun gone(name: String, why: String? = null) {
        if (!runs.containsKey(name)) return
        why?.let { say(name, "$it: leaving.") }
        Agents.get(name)?.let { Agents.logout(it) }
    }

    /**
     * [p] kitted for [a] (game thread): the boss's kit at [t]'s tier, its skills at the room's needs, a teleport tab for the
     * leave head; at God Wars the door's killcount, the way in made once and a hammer. The pack keeps 28 slots: a shark
     * gives way for each item it adds.
     */
    fun prepare(p: Player, a: Activity, t: Target) {
        val k = Boss.kits(a.key)?.get(t.kit) ?: Boss.general(a.key)!!.kit
        // what a player there has done (Rise of the Six: Priest in Peril, or Morytania sends the member back; the Corporeal
        // Beast's passage: Summer's End, or the member is put in the lair rather than walking there)
        val quests = (k.fixture["quests"] as? Map<*, *> ?: emptyMap<Any, Any>()) + (Boss.general(a.key)?.stage?.quests ?: emptyMap()) + (WAY_IN[a.key] ?: emptyMap())
        val f = k.fixture + (quests.takeIf { it.isNotEmpty() }?.let { mapOf("quests" to it) } ?: emptyMap())
        @Suppress("UNCHECKED_CAST")
        val pack = (f["inventory"] as List<Map<String, Any?>>).map { it.toMutableMap() }.toMutableList()
        val extra = listOfNotNull(VARROCK_TAB, if (a.key in FACTIONS) HAMMER else null)
        fun slots() = pack.sumOf { e -> val n = (e["count"] as? Int) ?: 1; if (Item(e["id"] as Int).definition.isStackable) 1 else n } + extra.size
        while (slots() > 28) {
            val food = pack.filter { !Item(it["id"] as Int).definition.isStackable && ((it["count"] as? Int) ?: 1) > 1 }.maxByOrNull { (it["count"] as Int) } ?: break
            food["count"] = (food["count"] as Int) - 1
        }
        val stats = k.stats + mapOf("Agility" to 70) + a.needs.filter { it.skill >= 0 }.associate { core.game.node.entity.skill.Skills.SKILL_NAME[it.skill] to maxOf(it.level, k.stats[core.game.node.entity.skill.Skills.SKILL_NAME[it.skill]] ?: 1) }
        p.equipment.clear()
        p.fullRestore()
        platform.agent.Fixtures.setup(p, f + mapOf("stats" to stats, "inventory" to pack + extra.map { mapOf("id" to it) }), member = true)
        p.skills.lifepoints = p.skills.maximumLifepoints
        FACTIONS[a.key]?.let { faction ->
            killcount(p, a)
            core.api.setVarbit(p, 3932, 1, true)
            core.api.setVarbit(p, 3936, 1, true)
            if (a.key == "zilyana") { core.api.setVarbit(p, 3933, 1, true); core.api.setVarbit(p, 3934, 1, true) } // the ropes tied at the Saradomin side's rocks
        }
    }

    /** To the activity (game thread): the group's teleport, the member's own wait aside (the world's character restocks at once). */
    fun go(p: Player, a: Activity): Boolean {
        val at = a.at ?: return false
        Boss.general(a.key)?.stage?.leave(p) // out of a team fight it still stands in (won, or left alive): the next one is its people's
        p.setAttribute(GroupFinder.TELEPORTED, GroupFinder.now())
        return core.api.teleport(p, at, TeleportManager.TeleportType.MINIGAME)
    }

    /** One trip through the fight server: walked in, seated, stepped by the table's policy until it ends. */
    private fun fight(run: Run, a: Activity): Map<String, Any?> = request(run.name, a.name, 3000)

    /** One /fight for [player] at [target] (a member's trip, or a player's AI's `fight`: PlayerMcp): its answer, or {result: "error: ..."}. */
    fun request(player: String, target: String, maxTicks: Int): Map<String, Any?> = requestAsync(player, target, maxTicks).join()

    /** [request] with no thread held while the trip runs (a player's AI's `fight` session: platform.agent.Fights). */
    fun requestAsync(player: String, target: String, maxTicks: Int): java.util.concurrent.CompletableFuture<Map<String, Any?>> {
        val to = url ?: return java.util.concurrent.CompletableFuture.completedFuture(mapOf("result" to "error: no fight server"))
        val world = worldConfigured ?: "http://127.0.0.1:${System.getenv("AGENT_HTTP_PORT") ?: (7790 + (core.game.world.GameWorld.settings?.worldId ?: 0))}/mcp"
        // a LAN world takes an agent tool's character from its login key (AgentKeys.bind): the player's own, for the fight server's calls
        val key = platform.agent.AgentKeys.forLogin(player)
        val body = org.json.simple.JSONValue.toJSONString(mapOf("world" to world, "player" to player, "key" to key, "target" to target, "max_ticks" to maxTicks))
        val req = HttpRequest.newBuilder(URI.create(to.trimEnd('/') + "/fight")).timeout(Duration.ofMillis(FIGHT_TIMEOUT_MS))
            .header("Content-Type", "application/json").header(platform.live.Access.TOKEN_HEADER, platform.live.Access.research() ?: "").header("X-Lab-Token", platform.live.Access.research() ?: "") // the fight server acts only for a holder of this world's research token, the one it holds; an older published one reads it as X-Lab-Token
            .POST(HttpRequest.BodyPublishers.ofString(body)).build()
        return client.sendAsync(req, HttpResponse.BodyHandlers.ofString()).handle { r, e ->
            @Suppress("UNCHECKED_CAST")
            if (e != null) mapOf("result" to "error: ${(e.cause ?: e).message?.take(200)}")
            else (try { org.json.simple.JSONValue.parse(r.body()) as? Map<String, Any?> } catch (_: Exception) { null }) ?: mapOf("result" to "error: HTTP ${r.statusCode()}")
        }
    }

    private val results = java.io.File("data/logs/rl-members.jsonl")
    /** A member's trip, for the live read of whether members help: one JSON line in data/logs/rl-members.jsonl, kept under 16 MB. */
    private fun record(run: Run, g: Group, answer: Map<String, Any?>) {
        val line = org.json.simple.JSONValue.toJSONString(linkedMapOf("time" to platform.clock.GameClock.wallMillis(), "group" to g.id, "activity" to g.activity.key,
            "member" to run.name, "trip" to run.trips, "people" to g.members.count { it.kind == GroupFinder.Kind.PEOPLE || it.kind == GroupFinder.Kind.COPILOT },
            "size" to g.members.size, "group_kills" to g.kills, "took" to run.took) + answer.filterKeys { it in listOf("result", "kills", "damage_dealt", "damage_taken", "ticks", "ended", "policy", "entered") })
        try {
            results.parentFile.mkdirs()
            if (results.length() > 16L shl 20) results.renameTo(java.io.File(results.parentFile, "rl-members.1.jsonl"))
            results.appendText(line + "\n")
        } catch (_: Exception) {}
    }

    /** Tests: the table and the server unset, no member. */
    fun clear() { runs.clear(); targetsOverride = null; urlOverride = null; spawn = { g -> start(g) } }
}

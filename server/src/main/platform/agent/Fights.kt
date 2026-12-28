package platform.agent

import content.data.BossKillCounter
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import org.json.simple.JSONObject
import org.json.simple.JSONValue
import core.game.world.GameWorld
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A player's AI hands a fight off (everything it is trained on, discoverable, with how good
 * it is at each; and ordinary monsters such as cows). A fight is a session, one a character, running
 * until its stop condition (until stopped, N kills, out of food, a level), its progress on the AI's every tool result
 * (PlayerMcp). Two ways to play it:
 * - a boss the hosted fight service seats ([BOSSES]: rs_rl.fight, the `rlfight` container, which plays the released one
 *   model, [MODEL]): trip after trip of its /fight (content.system.groupfinder.RlMembers.request), each walked in and
 *   stepped once a tick by the policy until a death or the trip's budget. The service runs on CPU, so a world runs at
 *   most [max] such sessions at once (world.rl_fight_max) and answers busy past it;
 * - a Duel Arena duel, or a game of Stealing Creation, Fist of Guthix, Castle Wars, the Fight Pit, Bounty Hunter or a
 *   Wilderness fight ([GAMES]): seated each tick through the seat server as the game's RL bots are
 *   (platform.rl.Seats.seatPerson, playPerson: rs_rl.seats, the same model, each game in its own space through its Live),
 *   from its start to its end; the AI sets the game up (the challenge and rules, the lobby, the way in). A game is handed
 *   over only where the world's seat server serves its space (Seats.serves);
 * - any other NPC (cows): not one of the model's tasks, so not the policy: the session attacks the next one of that name
 *   in range once the last is dead, eats below half its hitpoints, and ends when none is left in range or it is low with
 *   no food. Looting and banking stay the AI's.
 * [TASKS] is every task the model was trained on with its measured score, the weak ones said so (`fight_tasks`).
 * The account's own record per boss, by policy and by hand, is `fight_stats`.
 */
object Fights {
    const val MODEL = "r39-v22-s1-u00168"
    const val SOURCE = "research/rl/experiments.jsonl r39-v22-u00168-result: the Academy League Bench (research/rl/league/bench), each task's rating against its panel of scripted bots (95% intervals) and its games against the panel's baseline bot (won-lost-drawn)"

    /** A task the model plays: what it is, its score and measure, the sample, how a player's AI hands it off here. */
    class Task(val id: String, val what: String, val score: String, val measure: String, val sample: String, val handOff: String, val weak: Boolean = false) {
        fun view() = mapOf("task" to id, "what" to what, "score" to score, "measure" to measure, "sample" to sample, "hand_off" to handOff) + (if (weak) mapOf("weak" to true) else emptyMap())
    }

    private const val HERE = "fight {target} where it stands"
    private const val NOT_HERE = "not handed off from a player's AI on this world yet"
    /** A minigame's live seat (platform.rl's Live over its space): what the hand-off says of it. Its score is the
     *  kernel's: no live game of a person's character has been measured. */
    private const val SEATED = "the seat server's policy plays every act in your own gear, where this world's seat server serves the game (else fight says so). Live play of a person's character: unmeasured"
    private const val DUEL = "fight {target: \"duel\"} before or during a Duel Arena duel you set up (player_option Challenge, then the rules and stake screens): the seat server's policy fights it"
    private const val BENCH = "the Academy League Bench, in the kernel; live: unmeasured"
    val TASKS = listOf(
        Task("boss_seat", "bosses in your own kit: General Graardor, Kree'arra, K'ril Tsutsaroth, the Kalphite Queen", "rated 1,586 [1,426, 1,628] at General Graardor with a pack yak; a score of 11.2 a trip (its kills plus the share of the standing boss taken) to the baseline bot's 4.7 (63-1)",
            "the Bench's Graardor trip, in the kernel; live: unmeasured", "the Bench's public practice seeds", "$HERE: in the boss's chamber (or at its door)"),
        Task("zilyana", "Commander Zilyana", "rated 1,312 [1,233, 1,415] with a pack yak; a score of 3.1 a trip (its kills plus the share of the standing boss taken) to the baseline bot's 1.8 (56-8)", BENCH, "the Bench's public practice seeds", "$HERE: in her chamber"),
        Task("boss_seat_hour", "the hour bosses: Dagannoth Kings, King Black Dragon, Giant Mole, Chaos Elemental", "no score of their own in the release", "-", "-", "$HERE: in the boss's lair"),
        Task("corp", "Corporeal Beast", "rated 1,673 [1,428, 1,673] in a team of four; ahead of the baseline bot's team (16-0, 12.8 to 9.2 a seed)", BENCH, "the Bench's public practice seeds", "$HERE: best in a full Group Finder party"),
        Task("caves", "the Fight Cave from wave 1", "rated 1,068 [1,019, 1,120]; kills Jad more often than the baseline bot (a mean score of 2.72 to 1.99, a kill 2 or more), the baseline faster (54-74)",
            "the Bench's jad: wave 1 to TzTok-Jad in the 2009 ranged kit, in the kernel; live: unmeasured", "the Bench's public practice seeds", "fight {target: \"Fight Cave\"} at its entrance"),
        Task("jad", "TzTok-Jad from wave 55 on short supplies", "no score of its own: the Fight Cave's", "-", "-", "part of a Fight Cave session"),
        Task("kalphite_king", "the Kalphite King, a team fight", "rated 1,150 [1,034, 1,260] in a team of four; ahead of the baseline bot's team (23-9, 27.2 to 25.7 a seed)", BENCH, "the Bench's public practice seeds", "$HERE: inside your group's lair"),
        Task("rise_of_the_six", "Rise of the Six, a team fight", "rated 1,056 [974, 1,166] in a team of four; ahead of the baseline bot's team (21-11, 12.7 to 10.5 a seed)", BENCH, "the Bench's public practice seeds", "$HERE: inside your group's arena"),
        Task("zuk", "TzKal-Zuk", "rated 1,591 [1,476, 1,619]; 125-1-2 against the baseline bot (the waves cleared, a mean score of 0.63 to 0.43)", "the Bench's zuk: the whole Inferno, in the kernel", "the Bench's public practice seeds", NOT_HERE),
        Task("duel_macro_mixed", "duels in mixed kits (pure, tribrid, NH, main)", "rated 1,413 [1,353, 1,486]; 116-7-5 against the baseline bot",
            "the Bench's duel-kits, both sides in one kit of the Duel Arena's kit table, in the kernel; live: unmeasured", "the Bench's public practice seeds", DUEL),
        Task("free", "duels with no forced engagement", "no score of its own in the release", "-", "-", "$DUEL (a Duel Arena duel is unengaged)"),
        Task("gear", "any gear (held-out kits)", "no score of its own in the release", "-", "-", "what every boss session plays in: your own kit"),
        Task("wild", "Wilderness fights", "rated 1,094 [1,068, 1,125]; 96-7-25 against the baseline bot", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Wilderness\"} in the Wilderness, against whoever attacks you or you attacked: $SEATED. It never logs out, and what you carry is at risk as in any Wilderness fight"),
        Task("bounty", "Bounty Hunter", "rated 1,105 [1,070, 1,145]; 103-25 against the baseline bot", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Bounty Hunter\"} inside a crater, against whoever attacks you, else your target: $SEATED. What you carry is at risk as in any crater"),
        Task("fog", "Fist of Guthix", "rated 1,248 [1,175, 1,325]; 89-7 against the baseline bot", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Fist of Guthix\"} in its waiting room or match: $SEATED"),
        Task("pit", "the Fight Pit", "rated 1,067 [1,058, 1,080]; 682-278 against the baseline bot", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Fight Pit\"} in the pit's lobby or round: $SEATED"),
        Task("castlewars", "Castle Wars", "rated 1,024 [916, 1,163] as a team of twenty; 6-10 against the baseline bot's team", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Castle Wars\"} in a waiting room or the game: $SEATED", weak = true),
        Task("stealingcreation", "Stealing Creation", "rated 1,486 [1,336, 1,613] as a team of twenty; 15-1 against the baseline bot's team", BENCH, "the Bench's public practice seeds",
            "fight {target: \"Stealing Creation\"} in its lobby or game: the seat server's policy plays every act of the game"),
        Task("npc", "any other monster (cows, goblins, guards)", "not trained: the session attacks, waits for the kill and eats; no prayer, no kiting", "-", "-", "fight {target: the NPC's name} near them"),
    )

    /** The bosses the fight service seats a player at, by the names it takes, with their kill counter where the game keeps one. */
    val BOSSES: Map<String, BossKillCounter?> = linkedMapOf(
        "General Graardor" to BossKillCounter.BANDOS, "Commander Zilyana" to BossKillCounter.SARADOMIN, "Kree'arra" to BossKillCounter.ARMADYL,
        "K'ril Tsutsaroth" to BossKillCounter.ZAMORAK, "Kalphite Queen" to BossKillCounter.KALPHITE_QUEEN, "Dagannoth Kings" to null,
        "King Black Dragon" to BossKillCounter.KING_BLACK_DRAGON, "Giant Mole" to BossKillCounter.GIANT_MOLE, "Chaos Elemental" to BossKillCounter.CHAOS_ELEMENTAL,
        "Corporeal Beast" to BossKillCounter.CORPOREAL_BEAST, "Kalphite King" to null, "Rise of the Six" to null, "Fight Cave" to BossKillCounter.JAD,
    )
    fun boss(target: String): String? = BOSSES.keys.firstOrNull { it.equals(target.trim(), true) || it.replace("'", "").equals(target.trim().replace("'", ""), true) }
        ?: if (target.trim().equals("TzTok-Jad", true) || target.trim().equals("Jad", true)) "Fight Cave" else null

    /** Refuses a [target] that is no NPC's name, with the nearest that can be fought. On the game thread. */
    fun named(target: String) {
        if (boss(target) != null || game(target) != null) return
        val npcs = core.cache.def.impl.NPCDefinition.getDefinitions().values.filter { it.name != null }
        if (npcs.none { it.name.equals(target, true) }) throw ToolError("no NPC named \"$target\"" + Names.near(target, npcs.filter { it.hasAction("Attack") }.map { it.name } + BOSSES.keys + GAMES.values))
    }

    const val MAX_DEFAULT = 40
    /** Policy sessions at once on this world (world.rl_fight_max): tests set it. */
    @Volatile var max: () -> Int = { ServerConfigParser.tomlData?.getLong("world.rl_fight_max", MAX_DEFAULT.toLong())?.toInt() ?: MAX_DEFAULT }
    /** The fight service's answer to one /fight trip, waited for with no thread held (tests set it). */
    @Volatile var service: (String, String) -> CompletableFuture<Map<String, Any?>> = { player, target -> content.system.groupfinder.RlMembers.requestAsync(player, target, 3000) }
    private val policies = AtomicInteger()
    fun running(): Int = policies.get()

    /** When a session ends. */
    class Until(val kills: Int?, val skill: Int?, val level: Int?, val food: Boolean) {
        fun view() = listOfNotNull(kills?.let { "$it kills" }, skill?.let { "${Skills.SKILL_NAME[it]} $level" }, if (food) "out of food" else null).ifEmpty { listOf("stopped") }.joinToString(" or ")
    }

    class Session(val account: String, val target: String, val boss: String?, val until: Until, val game: String? = null, val loot: List<String> = emptyList()) {
        @Volatile var kills = 0; @Volatile var trips = 0; @Volatile var deaths = 0; @Volatile var ticks = 0
        @Volatile var dealt = 0; @Volatile var taken = 0; @Volatile var food = 0; @Volatile var doses = 0
        /** the event log's last number when the running policy trip began: its kills and damage so far are read from there ([live]) */
        @Volatile var tripFrom: Long? = null
        /** a game's: won or lost, the foe or the teams' scores, the ticks the policy's act was played */
        @Volatile var result: String? = null; @Volatile var foe: String? = null; @Volatile var score: Map<String, Int>? = null; @Volatile var stepped = 0
        val policy: Boolean get() = boss != null || game != null
        @Volatile var ended: String? = null
        @Volatile var stop = false
        /** why a stop from the world's side ended it ([dropped]), told in place of "stopped" */
        @Volatile var reason: String? = null
        @Volatile var told = false // its end was shown on a tool result
        /** Rare drops, and those of [loot], on the floor it picks up before it fights on ([fetch]), and whether it is at it this tick. */
        val rare = java.util.concurrent.ConcurrentLinkedQueue<GroundItem>()
        @Volatile var fetching = false
        var ending = false
        @Volatile var started = System.currentTimeMillis()
        /** Started again after the world's restart, from where it was ([resume]). */
        @Volatile var resumed = false
        /** Done once it has ended and its record is written. */
        val done = CompletableFuture<Unit>()
        fun view(): Map<String, Any?> = if (game != null) linkedMapOf("target" to target, "by" to "the policy $MODEL through the seat server",
            "state" to (if (ended == null) (if (ticks > 0) "playing" else "waiting for the game to start") else "ended"), "ended" to ended, "result" to result,
            "foe" to foe, "score" to score, "seconds" to (System.currentTimeMillis() - started) / 1000, "ticks" to ticks, "policy_ticks" to stepped)
        else linkedMapOf("target" to target, "by" to (if (boss != null) "the policy $MODEL" else "the session's attack loop (not the policy)"),
            "state" to (if (ended == null) "running" else "ended"), "ended" to ended, "until" to until.view(), "kills" to kills + live().first, "deaths" to deaths,
            "seconds" to (System.currentTimeMillis() - started) / 1000, "damage_dealt" to dealt + live().second, "damage_taken" to taken,
            "supplies_used" to mapOf("food" to food, "potion_doses" to doses)) + (if (boss != null) mapOf("trips" to trips, "ticks" to ticks) else emptyMap()) +
            (if (resumed) mapOf("note" to "carried on after the world's restart for an update") else emptyMap()) +
            // what the boss dropped for this character and the policy left lying (it fights, it does not loot): where it is
            (if (boss != null && ended == null) floor().takeIf { it.isNotEmpty() }?.let { mapOf("loot_on_floor" to it) } ?: emptyMap() else emptyMap()) +
            // while seated: the teleport the policy's leave would take, or none (it fights on)
            (if (boss != null && ended == null) platform.rl.Env.episode(account)?.takeIf { it.seat }?.let { platform.rl.Boss.wayOut(it) }?.let { mapOf("way_out" to it) } ?: emptyMap() else emptyMap())
        /** The running policy trip's kills of [target] and damage dealt so far, from the character's event log: the fight
         *  service tells a trip's own counts only once it ends, and one trip can last many kills. */
        fun live(): Pair<Int, Int> {
            val from = tripFrom ?: return 0 to 0
            val events = Agents.get(account)?.log?.since(from, setOf("kill", "damage_dealt")) ?: return 0 to 0
            return events.count { it.kind == "kill" && it.data["npc"].toString().equals(target, true) } to
                events.filter { it.kind == "damage_dealt" }.sumOf { (it.data["damage"] as? Number)?.toInt() ?: 0 }
        }
        /** Drops of this character's worth 10,000 coins or more lying within 20 tiles: "name xN at x,y". */
        fun floor(): List<String> {
            val p = Agents.get(account)?.player ?: Repository.getPlayerByName(account) ?: return emptyList()
            return lying(p).filter { it.location.z == p.location.z && it.location.withinDistance(p.location, 20) }.map { "${it.name} x${it.amount} at ${it.location.x},${it.location.y}" }
        }
        /** Waits up to [ms] for it to be [done]. */
        fun join(ms: Long) { try { done.get(ms, TimeUnit.MILLISECONDS) } catch (_: Exception) {} }
    }

    private fun worth(i: core.game.node.item.Item): Long =
        maxOf(try { core.game.ge.PriceIndex.getValue(i.id) } catch (_: RuntimeException) { 0 }, i.definition.value).toLong() * i.amount // (a world without its exchange)

    /** [p]'s drops worth 10,000 coins or more on any floor. */
    fun lying(p: Player): List<GroundItem> =
        // read off the game thread too, which changes the list as items fall and go: a read caught mid-change says nothing this time
        try { GroundItemManager.getItems().toTypedArray().filter { g -> g != null && g.isActive && g.droppedBy(p) && worth(g) >= 10_000 }.take(10) }
        catch (_: RuntimeException) { emptyList() }

    private fun minutes(g: GroundItem) = core.tools.ticksToSeconds(g.decayTime - GameWorld.ticks) / 60 + 1

    /** What [account]'s character leaves on the floor as its session ends, said with the end: "" when nothing. */
    private fun left(account: String): String {
        val p = Repository.getPlayerByName(account) ?: return ""
        return lying(p).joinToString("") { "; your ${it.name} x${it.amount} lies at ${it.location.x}, ${it.location.y} for about ${minutes(it)} minutes" +
            if (content.boss.instances.BossInstances.of(it.location) != null) ", in your private instance, which closes ${content.boss.instances.BossInstances.closes()} seconds after the last player leaves it" else "" }
    }

    /** Each character's running or last session. */
    val sessions = ConcurrentHashMap<String, Session>()

    /**
     * Starts [account]'s session at [target] until [until] (its earlier one stopped first). The character is in the world.
     * No session holds a thread: a policy's trips are the fight service's answers, waited for by the HTTP client; the
     * attack loop is a step on the game thread once a tick (Waits).
     */
    /** Whether [account]'s character is in a fight session now: the fight service walks it in at a boss door. */
    fun running(account: String): Boolean = sessions[account]?.let { it.ended == null } == true

    // one session a character: two fight calls at once (PlayerMcp allows several a character) start one, not an orphan
    @Synchronized fun start(account: String, target: String, until: Until, loot: List<String> = emptyList()): Session {
        val boss = boss(target)
        val game = if (boss == null) game(target) else null
        if (game != null && game != "duel" && !platform.rl.Seats.serves(game)) throw ToolError("this world's seat server does not play ${GAMES.getValue(game)}: play it by hand", "not_here")
        sessions[account]?.takeIf { it.ended == null }?.let { stop(account); it.join(15_000); if (it.ended == null) throw ToolError("your last fight is still ending; try again in a few seconds", "busy") }
        // a stopped boss session's trip still answering: the fight service takes one fight a player
        val deadline = System.currentTimeMillis() + 15_000
        while (halted.containsKey(account) && System.currentTimeMillis() < deadline) Thread.sleep(100)
        if (halted.containsKey(account)) throw ToolError("your last fight is still ending; try again in a few seconds", "busy")
        if ((boss != null || game != null) && policies.incrementAndGet() > max()) { policies.decrementAndGet(); throw ToolError("the fight service is busy with ${max()} policy fights on this world; try again in a minute, or fight by hand", "busy") }
        val s = Session(account, boss ?: game?.let { GAMES.getValue(it) } ?: target.trim(), boss, until, game, loot)
        sessions[account] = s
        if (boss != null) trip(s) else if (game != null) seated(s) else attacks(s)
        return s
    }

    /** The games a person's character is seated in through the seat server (rs_rl.seats: the duel's `--policy default=model`,
     *  a minigame's `--game <space>=model`), by the key a session keeps (a minigame's: its space), with the name it shows. */
    val GAMES = linkedMapOf("duel" to "Duel Arena", "stealingcreation" to "Stealing Creation", "fog" to "Fist of Guthix", "castlewars" to "Castle Wars",
        "pit" to "Fight Pit", "bounty" to "Bounty Hunter", "wild" to "Wilderness")
    fun game(target: String): String? = when (target.trim().lowercase().replace(Regex("[^a-z]"), "")) {
        "duel", "duelarena", "duels" -> "duel"
        "stealingcreation", "sc" -> "stealingcreation"
        "fistofguthix", "fog" -> "fog"
        "castlewars", "cw" -> "castlewars"
        "fightpit", "fightpits", "thefightpit", "tzhaarfightpit", "pit" -> "pit"
        "bountyhunter", "bh" -> "bounty"
        "wilderness", "thewilderness", "wild" -> "wild"
        else -> null
    }

    /** [s] ends ([why] unless it has a reason already): its policy seat freed, its record written on the game thread. */
    private fun end(s: Session, why: String) {
        synchronized(s) { if (s.ending) return; s.ending = true; if (s.ended == null) s.ended = s.reason ?: (why + left(s.account)) }
        if (s.policy) policies.decrementAndGet()
        Waits.game { Repository.getPlayerByName(s.account)?.let { record(it, s) }; Unit }.whenComplete { _, _ -> s.done.complete(Unit) }
    }

    /** The characters whose boss session was stopped while its trip was under way: until the fight service answers that
     *  trip, its calls for them (the walk in, the door, the seat) are refused ([refused]), so a stop ends the walk too. */
    val halted = ConcurrentHashMap<String, Session>()

    /** Why a call of the agent layer's for [account] is refused (its stopped fight's walk in), or null; a player's own AI's
     *  calls (PlayerMcp) never are. */
    fun refused(account: String): String? =
        if (halted.containsKey(account) && !Agents.byPlayer()) "the fight was stopped: its walk in goes no further" else null

    /**
     * Stops [account]'s session: the loop ends at its next step; a boss session ends at once, its seat with it, and its
     * walk to the boss where the character stands (the fight service's trip under way answers once its next call is refused).
     */
    fun stop(account: String): Session? {
        val s = sessions[account]?.takeIf { it.ended == null } ?: return null
        if (s.boss != null) halted[account] = s // before the stop: a trip starting now sees it and lets it go
        s.stop = true
        if (s.boss != null) {
            try { Tools.all.first { it.name == "env_seat" }.run(mapOf("player" to account, "end" to true)) } catch (_: Exception) {}
            Waits.game { Repository.getPlayerByName(account)?.let { platform.agent.nav.Nav.halt(it, "your fight was stopped") }; Unit }
            end(s, "stopped")
        }
        return s
    }

    /**
     * A drop [g] landed on the floor for [p] (game thread): a rare one (the game's rare-drop flag, the drops the world
     * announces) is picked up before their session fights on ([fetch]), since it goes with the room, or decays, if fought
     * past. A pack with no room and nothing to spare for it ([spare]) stops the session there and says so, so it lies where
     * they stand, theirs to make room for. A common drop does neither: a full pack of food meets a boss's bones and hides
     * on every kill. One the session was told to [Session.loot] is picked up while the pack has room, and let go otherwise.
     */
    fun dropped(p: Player, g: GroundItem) {
        val s = sessions[platform.live.Live.key(p)]?.takeIf { it.ended == null && !it.stop } ?: return
        if (!rare(g) && (s.game != null || !p.inventory.hasSpaceFor(g) || s.loot.none { Tools.nameKey(it) == Tools.nameKey(g.name) })) return
        if (s.game != null && p.inventory.hasSpaceFor(g)) return
        if (!p.inventory.hasSpaceFor(g) && (s.game != null || spare(p) == null)) return stopFor(p, s, g, "your pack has no room for it")
        s.rare += g
        if (s.rare.size == 1) fetch(s)
    }

    private fun rare(i: core.game.node.item.Item) = i.definition.getConfiguration(core.game.system.config.ItemConfigParser.RARE_ITEM, false)

    private fun stopFor(p: Player, s: Session, g: GroundItem, what: String) {
        val why = "a ${g.name} dropped and $what: it lies at ${g.location.x}, ${g.location.y} for about ${minutes(g)} minutes; make room and pick it up"
        s.reason = why; s.stop = true; s.fetching = false
        core.api.sendMessage(p, "<col=ff0000>Your fight stops: ${why.replaceFirstChar { it.uppercase() }}.</col>")
        // off the game thread: a seat's end waits for it
        java.util.concurrent.ForkJoinPool.commonPool().execute { stop(s.account) }
    }

    /** The most a thing dropped to make room may be worth, in coins. */
    const val SMALL = 1_000L
    /** Ticks a session tries for one rare drop before it stops beside it. */
    const val FETCH_TICKS = 60

    /**
     * The pack's slot a player would give up for a rare drop, and how: the cheapest thing of no use in the fight, worth
     * at most [SMALL], dropped (an empty vial, bones: nothing worn, drunk, broken for a teleport, stacked as runes and
     * ammunition are, or untradeable), else the cheapest food, eaten. Null: nothing to spare.
     */
    private fun spare(p: Player): Pair<Int, String>? {
        val pack = (0 until p.inventory.capacity()).mapNotNull { i -> p.inventory[i]?.let { i to it } }
        fun options(i: core.game.node.item.Item) = i.interaction.options.filterNotNull().map { it.name.lowercase() }
        val junk = pack.filter { (_, i) -> !i.definition.isStackable && i.definition.isTradeable && !rare(i) && worth(i) in 1..SMALL &&
            options(i).let { "drop" in it && (it - setOf("drop", "use", "examine", "bury")).isEmpty() } }.minByOrNull { worth(it.second) }
        if (junk != null) return junk.first to "Drop"
        return pack.filter { "eat" in options(it.second) }.minByOrNull { worth(it.second) }?.let { it.first to "Eat" }
    }

    /** Whether [account]'s session is picking a rare drop up this tick: its policy seat's click waits (Env). */
    fun fetching(account: String): Boolean = sessions[account]?.fetching == true

    /** [s]'s rare drops, picked up one after another as a person would, a step a tick: room made ([spare]), then Take. Below
     *  half its hitpoints the fight has the character back, to eat and stand its ground. One it cannot get in
     *  [FETCH_TICKS] stops the session beside it. */
    private fun fetch(s: Session) {
        val a = Agents.get(s.account) ?: return
        var began = GameWorld.ticks; var next = 0
        s.fetching = true
        Waits.park(Long.MAX_VALUE) { _ ->
            val p = Repository.getPlayerByName(s.account)
            var g = s.rare.peek()
            // taken, or a common one that no longer fits or is out of reach
            while (g != null && (g !in GroundItemManager.getItems() || !rare(g) && (p?.inventory?.hasSpaceFor(g) == false || GameWorld.ticks - began > FETCH_TICKS))) { s.rare.poll(); g = s.rare.peek(); began = GameWorld.ticks; next = 0 }
            if (g == null || p == null || !p.isActive || p.skills.lifepoints <= 0 || s.stop || s.ended != null || Tools.pausedNow(a)) {
                s.fetching = false; s.rare.clear(); return@park "done"
            }
            if (GameWorld.ticks - began > FETCH_TICKS) { s.rare.clear(); stopFor(p, s, g, "it could not be picked up"); return@park "stopped" }
            s.fetching = p.skills.lifepoints * 2 >= p.skills.maximumLifepoints
            if (!s.fetching || GameWorld.ticks < next) return@park null
            if (p.inventory.hasSpaceFor(g)) {
                Tools.closeTalk(a, p)
                a.send(core.net.packet.`in`.Packet.GroundItemAction(p, g.interaction.options.indexOfFirst { it != null && it.name.equals("Take", true) }, g.id, g.location.x, g.location.y))
                next = GameWorld.ticks + 5
            } else {
                val (slot, how) = spare(p) ?: run { s.rare.clear(); stopFor(p, s, g, "your pack has no room for it"); return@park "stopped" }
                val i = p.inventory[slot]!!
                a.send(core.net.packet.`in`.Packet.ItemAction(p, i.interaction.options.indexOfFirst { it != null && it.name.equals(how, true) }, i.id, slot, 149, 0))
                next = GameWorld.ticks + 2
            }
            null
        }
    }

    /** Why [s] ends now by its own condition, or null. On the game thread. */
    private fun reached(p: Player, s: Session): String? {
        s.until.kills?.let { if (s.kills >= it) return "$it kills" }
        s.until.skill?.let { if (p.skills.getStaticLevel(it) >= (s.until.level ?: 99)) return "${Skills.SKILL_NAME[it]} ${s.until.level}" }
        if (s.until.food && food(p) == null) return "out of food"
        return null
    }

    /** What a session eats by: food's option, and bandages'. */
    private val FEEDS = setOf("eat", "heal")
    private fun food(p: Player, skip: Set<Int> = emptySet()): Int? = (0 until p.inventory.capacity()).firstOrNull { i ->
        p.inventory[i]?.takeIf { it.id !in skip }?.interaction?.options?.any { it != null && it.name.lowercase() in FEEDS } == true }

    /** A trip that ended in the fight service's error leaves no one fighting on alone: a character still in combat or in a
     *  boss's room takes its first way out (its own teleport: a spell, jewellery, a cape, a tab), as the policy's leave would. */
    private fun escape(s: Session) {
        Waits.game {
            val p = Repository.getPlayerByName(s.account) ?: return@game Unit
            if (!p.inCombat() && content.boss.instances.BossInstances.of(p) == null) return@game Unit
            val way = platform.rl.WayOut.of(p, HashSet())
            if (way != null && platform.rl.WayOut.take(p, way)) core.api.sendMessage(p, "The fight service stopped answering: you take your ${way.what} out.")
            else core.api.sendMessage(p, "The fight service stopped answering, and you have no teleport out: get clear yourself.")
            Unit
        }
    }

    /** One trip of the fight service's /fight, then the next, until the session ends. */
    private fun trip(s: Session) {
        if (s.stop) { halted.remove(s.account, s); return end(s, "stopped") }
        s.tripFrom = Agents.get(s.account)?.log?.last
        service(s.account, s.boss!!).whenComplete { got, e ->
            halted.remove(s.account, s)
            if (s.ending) return@whenComplete // stopped while it ran: ended then
            val r = got ?: mapOf("result" to "error: ${(e?.cause ?: e)?.message}")
            val res = r["result"]?.toString() ?: "error: no answer"
            if (res.startsWith("error")) { escape(s); return@whenComplete end(s, "the fight service: ${res.removePrefix("error: ")}") }
            s.trips++; s.kills += n(r["kills"]); s.ticks += n(r["ticks"]); s.dealt += n(r["damage_dealt"]); s.taken += n(r["damage_taken"])
            s.food += n(r["food_used"]); s.doses += n(r["doses_used"])
            s.tripFrom = null // the trip's own counts are in now
            if (res == "died") { s.deaths++; return@whenComplete end(s, "you died") }
            // the policy's leave: its own teleport took the character out (to restock), so the session ends there
            r["ended"]?.toString()?.takeIf { it.startsWith("left") }?.let { return@whenComplete end(s, "the policy $it") }
            if (s.stop) return@whenComplete end(s, "stopped")
            Waits.game { Repository.getPlayerByName(s.account)?.let { p -> reached(p, s) ?: "" } ?: "logged out" }.whenComplete { why, _ ->
                when {
                    why == null -> end(s, "stopped")
                    why != "" -> end(s, why.toString())
                    n(r["kills"]) == 0 -> end(s, "a trip with no kill (${r["ended"] ?: res}): the policy stops here")
                    else -> trip(s)
                }
            }
        }
    }

    /** Looks two ticks apart at a place where every target is another's fight, before the session ends: a minute. */
    private const val WAIT_FREE = 50

    /** Every [target] with an Attack option within an attack's range, nearest first. */
    private fun targets(p: Player, target: String) = core.game.world.map.RegionManager.getLocalNPCs(p.location, 15).filter { n ->
        n.isActive && n.skills.lifepoints > 0 && n.getShownNPC(p).let { it.name.equals(target, true) && it.interaction.options.any { o -> o != null && o.name.equals("Attack", true) } }
    }.sortedBy { it.location.getDistance(p.location) }

    /** The nearest [target] the game lets [p] fight (none that is another's where it allows one fight at a time), those not
     *  in [tried] first: fifteen clicks on the nearest, already another's or behind a wall, ended the session. */
    private fun open(p: Player, target: String, tried: MutableSet<Int>): core.game.node.entity.npc.NPC? {
        val free = targets(p, target).filter { core.game.world.map.zone.MapZone.checkMulti(p, it, false) }
        return free.firstOrNull { it.index !in tried } ?: free.firstOrNull()?.also { tried.clear() }
    }

    private fun taken(p: Player, target: String) = targets(p, target).isNotEmpty()

    /** Attack the next [Session.target] in range once the last is dead, eat below half hitpoints: a step once a tick on
     *  the game thread, as a person clicks (Tools.click's Attack, the pack's Eat). Where the game allows one fight at a
     *  time, what is already on the character is fought first, whatever it is: the game refuses an attack on another
     *  ("You're already under attack!"), and each refusal was a try without a kill. */
    private fun attacks(s: Session) {
        val a = Agents.get(s.account) ?: return end(s, "your character is not in the world")
        var read = a.log.last // the events counted so far: kills and damage, each once
        var missed = 0
        var idle = 0
        var waitUntil = 0 // the tick before which nothing new is clicked: an attack or a bite under way
        var attacked = false
        var before = 0
        // the NPCs it attacked, by index: a kill counts by the one fought, as some change form and name as they die
        // (the Loar Shade falls as a Loar Shadow)
        val fought = HashSet<Int>()
        var other = false // the one clicked last is no [Session.target], but what was on the character
        // food that a bite did not use up twice (a rock cake stays in the pack) is never eaten again this session, and
        // every such bite counts toward the fifteen-try bound, so the loop can't spin on it. A bite is told by the pack,
        // not by hitpoints: a bad kebab hurts, and a heavy hitter's next hit outweighs a lobster
        val inedible = HashSet<Int>()
        val stuck = HashMap<Int, Int>()
        val tried = HashSet<Int>() // clicked since the last kill, by index: one out of reach is not clicked again before the rest
        var waited = 0
        var ate: Int? = null
        var held = 0
        Waits.park(Long.MAX_VALUE) { _ ->
            val p = Repository.getPlayerByName(s.account)
            val why = when {
                s.stop -> "stopped"
                p == null || !p.isActive -> "logged out"
                Tools.pausedNow(a) -> "paused by your player"
                // its next Attack click would close the scene's dialogue, which the scene waits on
                p != null && p.getAttribute<Any?>("cutscene", null) != null && p.locks.isInteractionLocked -> "a cutscene is playing"
                else -> null
            }
            if (why != null) return@park why
            p!!
            if (s.fetching) { attacked = false; return@park null } // a rare drop first
            for (e in a.log.since(read, setOf("kill", "damage_dealt", "under_attack"))) {
                read = maxOf(read, e.seq)
                when (e.kind) {
                    "kill" -> if (e.data["npc"].toString().equals(s.target, true) || e.data["index"].let { it is Int && it in fought }) s.kills++
                    "damage_dealt" -> s.dealt += n(e.data["damage"])
                    else -> s.taken += n(e.data["damage"])
                }
            }
            if (attacked && !other) (p.properties.combatPulse.getVictim() as? core.game.node.entity.npc.NPC)?.let { fought += it.index }
            if (p.skills.lifepoints <= 0) { s.deaths++; return@park "you died" }
            reached(p, s)?.let { return@park it }
            val now = GameWorld.ticks
            if (now < waitUntil) return@park null
            val eaten = ate
            if (eaten != null) {
                ate = null
                if (p.inventory.getAmount(eaten) < held) { s.food++; stuck.remove(eaten) }
                else {
                    if (stuck.merge(eaten, 1, Int::plus)!! >= 2) inedible += eaten
                    if (++missed >= 15) return@park "no ${s.target} killed in 15 tries: none in range, or none it can attack"
                }
            }
            if (p.skills.lifepoints * 2 < p.skills.maximumLifepoints) {
                val slot = food(p, inedible) ?: return@park "low on hitpoints with no food"
                val it = p.inventory[slot]!!
                a.send(core.net.packet.`in`.Packet.ItemAction(p, it.interaction.options.indexOfFirst { o -> o != null && o.name.lowercase() in FEEDS }, it.id, slot, 149, 0))
                ate = it.id; held = p.inventory.getAmount(it.id); waitUntil = now + 3
                return@park null
            }
            // an attack's end: two ticks idle, then whether it killed (fifteen without a kill end the session, not spin)
            if (attacked) {
                idle = if (Tools.busy(p).isEmpty()) idle + 1 else 0
                if (idle < 2) return@park null
                attacked = false; idle = 0
                if (s.kills > before) { missed = 0; tried.clear() } else if (!other && ++missed >= 15) return@park "no ${s.target} killed in 15 tries: none in range, or none it can attack"
            }
            before = s.kills
            val on = p.getAttribute<core.game.node.entity.Entity?>("combat-attacker", null).let { it as? core.game.node.entity.npc.NPC }
                ?.takeIf { !p.properties.isMultiZone && it.isActive && it.skills.lifepoints > 0 && it.properties.combatPulse.getVictim() === p }
            other = on != null && !on.getShownNPC(p).name.equals(s.target, true)
            val at = on ?: open(p, s.target, tried)
            // every one near is another's fight: a person waits for one, or walks on after a while
            if (at == null && taken(p, s.target)) {
                waitUntil = now + 2
                if (++waited >= WAIT_FREE) return@park "every ${s.target} in range is someone else's fight"
                return@park null
            }
            waited = 0
            at?.let { tried += it.index }
            try { Tools.closeTalk(a, p); Tools.click(a, p, s.target, "Attack", null, null, 15, at?.index); attacked = true }
            catch (e: ToolError) { waitUntil = now + 2; if (++missed >= 15) return@park "no ${s.target} killed in 15 tries: none in range, or none it can attack" }
            null
        }.future.whenComplete { why, e -> end(s, why?.toString() ?: "error: ${(e?.cause ?: e)?.message?.take(200)}") }
    }

    /** Ticks a game's session waits for its game to start (the duel's fight, a Stealing Creation game) before it ends;
     *  ticks in a game's own waiting room (Fist of Guthix's, Castle Wars', the Fight Pit's) are not counted. */
    const val GAME_WAIT_TICKS = 1500
    @Volatile var gameWait = GAME_WAIT_TICKS // tests set it
    /** Seated ticks with every row answered by nothing before a game's session ends: the server has no policy for it. */
    const val UNPLAYED_TICKS = 20

    /**
     * A game's session: once a tick on the game thread, while its game is on, the character is seated through the
     * seat server as the game's RL bots are (platform.rl.Seats.seatPerson: a Duel Arena duel in duel_macro's space, its
     * rules closing what they forbid; playPerson with the game's Live: Stealing Creation and Castle Wars
     * with no role, as the model learns them, a Fist of Guthix match, a Fight Pit round
     * from "FIGHT!", a Bounty Hunter crater and the Wilderness while it is in them, each in its own space). The AI sets
     * the game up itself (the challenge, rules and stake screens; the lobby or the way in); the session ends with the
     * game (won or lost; in a crater or the Wilderness, a death or the way out), a stop, the player's click, a server
     * that plays no policy for the game, or no game begun in time.
     */
    private fun seated(s: Session) {
        val a = Agents.get(s.account) ?: return end(s, "your character is not in the world")
        var waited = 0
        var over = 0 // ticks since the duel's fight ended, looking for its victory screen
        var match: content.minigame.fistofguthix.FogMatch? = null
        var died = false // its hitpoints reached 0 while it was seated
        Waits.park(Long.MAX_VALUE) { _ ->
            val p = Repository.getPlayerByName(s.account)
            val why = when {
                s.stop -> "stopped"
                p == null || !p.isActive -> "logged out"
                Tools.pausedNow(a) -> "paused by your player"
                else -> null
            }
            if (why != null) return@park why
            p!!
            fun on() { s.ticks++; if (platform.rl.Seats.did(p).let { it == "policy" || it == "start" }) s.stepped++; if (p.skills.lifepoints <= 0) died = true }
            val down = "the seat server is not set up on this world, or is down: play it by hand"
            // a server that answers every row with nothing has no policy for this game (its model cleared): the seat would stand idle
            if (s.ticks >= UNPLAYED_TICKS && s.stepped == 0 && platform.rl.Seats.did(p) == "null") return@park "the seat server plays no policy for ${s.target} on this world: play it by hand"
            if (s.game == "duel") {
                val d = p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java)
                val foe = d?.getOpposite(p)
                if (d != null && foe != null && d.fightState == 1) {
                    if (!platform.rl.Seats.seatPerson(p, foe, "duel", d.rules.filterNotNull())) return@park down
                    s.foe = foe.username; on(); return@park null
                }
                if (s.ticks > 0) {
                    // the fight is over: the victory screen says it was won
                    if (p.interfaceManager.opened?.id.let { it == 633 || it == 634 }) { s.result = "won"; return@park "the duel is over: won" }
                    if (++over > 5) { s.result = "lost"; return@park "the duel is over: lost" }
                    return@park null
                }
            } else if (s.game == "fog") {
                val m = content.minigame.fistofguthix.FogMatch.of(p)
                if (m != null && m.phase != content.minigame.fistofguthix.FogMatch.Phase.OVER) {
                    if (!platform.rl.Seats.playPerson(p, "fog") { platform.rl.Fog.Live(p, m) }) return@park down
                    match = m; s.foe = m.opponent(p).username
                    s.score = mapOf("yours" to m.charges(p), "theirs" to m.charges(m.opponent(p)))
                    on(); return@park null
                }
                match?.let { was ->
                    s.score = mapOf("yours" to was.charges(p), "theirs" to was.charges(was.opponent(p)))
                    s.result = was.result?.let { if (it.winner === p) "won" else if (it.winner == null) "tied" else "lost" } ?: "lost"
                    return@park "the match is over: ${s.result}"
                }
            } else if (s.game == "castlewars") {
                val team = content.minigame.castlewars.CastleWarsGame.teamOf(p)
                if (content.minigame.castlewars.CastleWarsGame.running && team != null) {
                    if (!platform.rl.Seats.playPerson(p, "castlewars") { platform.rl.Castle.Live(p) }) return@park down
                    s.score = mapOf("your_team" to content.minigame.castlewars.CastleWarsGame.score.getValue(team), "other_team" to content.minigame.castlewars.CastleWarsGame.score.getValue(team.other))
                    on(); return@park null
                }
                if (s.ticks > 0) {
                    val mine = s.score?.get("your_team") ?: 0; val theirs = s.score?.get("other_team") ?: 0
                    s.result = if (mine > theirs) "won" else if (mine < theirs) "lost" else "drawn"
                    return@park "the game is over: ${s.result}"
                }
            } else if (s.game == "pit") {
                if (platform.rl.Pit.inRound(p) && content.area.tzhaar.TzhaarFightPitsPlugin.fighting()) {
                    if (!platform.rl.Seats.playPerson(p, "pit") { platform.rl.Pit.Live(p) }) return@park down
                    s.score = mapOf("others_left" to content.area.tzhaar.TzhaarFightPitsPlugin.battle().size - 1)
                    on(); return@park null
                }
                if (s.ticks > 0) {
                    // the last one standing is still in the pit, its champion; anyone else is out of it
                    s.result = if (platform.rl.Pit.inRound(p)) "won" else "lost"
                    if (s.result == "lost") s.deaths++
                    return@park "the round is over: ${s.result}"
                }
            } else if (s.game == "bounty" || s.game == "wild") {
                val bounty = s.game == "bounty"
                val there = if (bounty) p.getExtension<content.minigame.bountyhunter.BountyHunterActivity>(content.minigame.bountyhunter.BountyHunterActivity::class.java)?.entry(p) != null
                    else platform.rl.Wild.inWild(p)
                if (there) {
                    if (!platform.rl.Seats.playPerson(p, if (bounty) "bounty" else "wild") { if (bounty) platform.rl.Bounty.Live(p) else platform.rl.Wild.Live(p) }) return@park down
                    when (val play = platform.rl.Seats.playOf(p)) {
                        is platform.rl.Bounty.Live -> { s.foe = play.foe?.username ?: s.foe; s.kills = play.kills }
                        is platform.rl.Wild.Live -> { s.foe = play.foe?.username ?: s.foe; s.kills = play.kills }
                    }
                    s.score = mapOf("kills" to s.kills)
                    on(); return@park null
                }
                if (s.ticks > 0) {
                    if (died) { s.deaths++; s.result = "lost"; return@park "you died" }
                    return@park if (bounty) "you left the crater" else "you are out of the Wilderness"
                }
            } else {
                val g = content.minigame.stealingcreation.StealingCreationGame.of(p)
                val team = g?.teamOf(p)
                if (g != null && team != null) {
                    if (!platform.rl.Seats.playPerson(p, "stealingcreation") { platform.rl.Sc.Live(p, g, -1) }) return@park down
                    val other = if (team == content.minigame.stealingcreation.StealingCreationGame.Team.BLUE) content.minigame.stealingcreation.StealingCreationGame.Team.RED
                        else content.minigame.stealingcreation.StealingCreationGame.Team.BLUE
                    s.score = mapOf("yours" to g.score(p), "your_team" to g.teamScore(team), "other_team" to g.teamScore(other))
                    on(); return@park null
                }
                if (s.ticks > 0) {
                    s.result = if ((s.score?.get("your_team") ?: 0) > (s.score?.get("other_team") ?: 0)) "won" else "lost"
                    return@park "the game is over: ${s.result}"
                }
            }
            // in the game's own waiting room its clock brings the game (Castle Wars' next can be a whole game away): no limit there
            val queued = when (s.game) {
                "fog" -> p in content.minigame.fistofguthix.FogLobby.waiting
                "castlewars" -> content.minigame.castlewars.CastleWarsGame.waitingTeamOf(p) != null
                "pit" -> content.area.tzhaar.TzhaarFightPitsPlugin.waiting(p)
                else -> false
            }
            if (!queued && ++waited > gameWait) "no ${s.target} game began within ${gameWait * Tools.tickMs() / 60_000} minutes" else null
        }.future.whenComplete { why, e -> end(s, why?.toString() ?: "error: ${(e?.cause ?: e)?.message?.take(200)}") }
    }

    // ---- a restart (Restart): a running session is kept, and starts again from where it was once its character is back ----

    /** The sessions running at a restart's stop, as it keeps them: the target, the stop condition, the progress so far,
     *  and whether the character stood in a copy of a region (a boss's instanced room), which goes with the old world. */
    internal fun kept(): List<Map<String, Any?>> = sessions.values.filter { it.ended == null && !it.stop }.map { s ->
        mapOf("account" to s.account, "target" to s.target, "kills" to s.until.kills, "skill" to s.until.skill, "level" to s.until.level, "food" to s.until.food, "loot" to s.loot,
            "done" to mapOf("kills" to s.kills, "trips" to s.trips, "deaths" to s.deaths, "ticks" to s.ticks, "dealt" to s.dealt, "taken" to s.taken,
                "food" to s.food, "doses" to s.doses, "stepped" to s.stepped, "started" to s.started),
            "copy" to (Repository.getPlayerByName(s.account)?.location?.region is core.game.world.map.build.DynamicRegion))
    }

    /**
     * After a restart, on the game thread, once [v]'s character is back in the world ([p], its agent [a]): its session
     * starts again with the same target and stop condition, its kills, deaths and supplies counted on. Where it cannot
     * go on, it ends saying why, which the AI's next result shows: a minigame's game (the Wilderness is a place, not a
     * game) and a boss's instanced room went with the old world. Null [p]: the character did not come back.
     */
    @Suppress("UNCHECKED_CAST")
    internal fun resume(v: Map<String, Any?>, a: Agent?, p: Player?) {
        val account = v["account"].toString()
        if (running(account)) return // its AI started another already
        halted.remove(account) // a stopped trip went with the old world
        val target = v["target"].toString()
        val until = Until((v["kills"] as? Number)?.toInt(), (v["skill"] as? Number)?.toInt(), (v["level"] as? Number)?.toInt(), v["food"] == true)
        val loot = (v["loot"] as? List<*>).orEmpty().map { it.toString() }
        val game = if (boss(target) != null) null else game(target)
        val done = (v["done"] as? Map<String, Any?>).orEmpty()
        fun counted(s: Session) = s.also {
            it.kills = n(done["kills"]); it.trips = n(done["trips"]); it.deaths = n(done["deaths"]); it.ticks = n(done["ticks"])
            it.dealt = n(done["dealt"]); it.taken = n(done["taken"]); it.food = n(done["food"]); it.doses = n(done["doses"]); it.stepped = n(done["stepped"])
            (done["started"] as? Number)?.let { t -> it.started = t.toLong() }
            it.resumed = true
        }
        val why = when {
            p == null || a == null -> "your character was not back in the world after its restart for an update"
            game != null && game != "wild" -> "the $target game ended with the world's restart for an update"
            v["copy"] == true -> "$target's instanced room went with the world's restart for an update: you are back outside it"
            Tools.pausedNow(a) -> "paused by your player"
            else -> null
        }
        if (why == null) try { counted(start(account, target, until, loot)); return }
            catch (e: ToolError) { return stopped(counted(Session(account, target, boss(target), until, game)), "${e.message}", p) }
        stopped(counted(Session(account, target, boss(target), until, game)), why, p)
    }

    /** [s], kept over a restart, ends at once for [why]: shown on the AI's next result, and added to [p]'s record. */
    private fun stopped(s: Session, why: String, p: Player?) {
        s.ending = true; s.ended = "stopped: $why; call fight again to start a new session"
        sessions[s.account] = s
        p?.let { record(it, s) }
        s.done.complete(Unit)
    }

    private fun n(v: Any?): Int = (v as? Number)?.toInt() ?: v?.toString()?.toIntOrNull() ?: 0

    // ---- the account's record ----

    private const val RECORD = "/save:academy:fight-record"

    /** The character's record: target to {trips, kills, deaths, ticks, seconds}, each session added. */
    @Suppress("UNCHECKED_CAST")
    fun record(p: Player): MutableMap<String, MutableMap<String, Long>> =
        ((JSONValue.parse(p.getAttribute(RECORD, "{}")) as? Map<String, Map<String, Number>>) ?: emptyMap())
            .mapValues { (_, v) -> v.mapValues { it.value.toLong() }.toMutableMap() }.toMutableMap()

    private fun record(p: Player, s: Session) {
        val all = record(p)
        val r = all.getOrPut(s.target) { mutableMapOf() }
        fun add(k: String, v: Number) { r[k] = (r[k] ?: 0L) + v.toLong() }
        add("sessions", 1); add("seconds", (System.currentTimeMillis() - s.started) / 1000)
        if (s.game != null) { s.result?.let { add(it, 1) }; add("ticks", s.ticks) } else { add("kills", s.kills); add("deaths", s.deaths) }
        if (s.boss != null) { add("trips", s.trips); add("ticks", s.ticks) }
        p.setAttribute(RECORD, JSONObject.toJSONString(all))
    }

    /** `fight_stats`: per target, the sessions' record, and at a boss the game counts, the kills by hand (its count less the policy's). */
    fun stats(p: Player): List<Map<String, Any?>> {
        val rec = record(p)
        val names = (rec.keys + BOSSES.filterValues { it != null && p.savedData.globalData.bossCounters[it.ordinal] > 0 }.keys).distinct()
        return names.map { t ->
            val r = rec[t] ?: emptyMap<String, Long>()
            val counter = BOSSES[t]
            val mode = if (t in BOSSES || t in GAMES.values) "policy" else "session"
            val hours = (r["seconds"] ?: 0L) / 3600.0
            linkedMapOf<String, Any?>("target" to t, mode to (r + (if (hours > 0 && t !in GAMES.values) mapOf("kills_an_hour" to Math.round((r["kills"] ?: 0L) / hours * 10) / 10.0) else emptyMap())))
                .also { m -> counter?.let { m["by_hand_kills"] = maxOf(0L, p.savedData.globalData.bossCounters[it.ordinal].toLong() - (r["kills"] ?: 0L)) } }
        }
    }
}

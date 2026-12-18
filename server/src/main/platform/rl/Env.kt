package platform.rl

import core.ServerConstants
import core.game.world.GameWorld
import core.game.world.repository.Repository
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import platform.agent.Tools
import java.util.concurrent.ConcurrentHashMap

/**
 * The environment's calls on the agent layer's port: env_step applies an action, steps a lockstep world and returns the
 * observation in one request; env_info says what kind of world this is. An action is one of the layer's own tools by
 * name and arguments, so there is one vocabulary for agents in real time and for an environment.
 */
object Env {
    /** A lobby champion's attribute: the task it stands for (duel_pure, duel_tribrid, duel_nh). */
    const val CHAMPION = "rl:champion"
    /** A champion's place in its kit's stretch of the gallery's row (0 the weakest; Gallery.spot). */
    const val SPOT = "rl:spot"
    /** A champion's rating's source, "<run>:<entrant>" on the arena's ladder (Gallery.label). */
    const val LADDER = "rl:ladder"
    /** A champion's difficulty tier on the wall (Novice, Adept, Expert, Champion: rs_rl.arena), leading its label. */
    const val TIER = "rl:tier"

    /** The styles a build's duel allows, as its challengers are told. */
    fun styles(b: Duel.Build): String =
        if (content.minigame.duel.DuelRule.NO_MAGIC in b.arenaRules && content.minigame.duel.DuelRule.NO_RANGE in b.arenaRules) "melee only"
        else "melee, ranged and magic"

    /** The last event number each player's step returned: the next step's events start after it. */
    private val seen = ConcurrentHashMap<String, Long>()

    private fun int(args: Map<String, Any?>, k: String): Int? = (args[k] as? Number)?.toInt() ?: args[k]?.toString()?.toIntOrNull()

    val tools: List<Tool> = listOf(
        Tool("env_step", "Lockstep worlds only (world.lockstep = true): apply an action, advance the world, observe, in one call. `action` is {name, arguments}: any tool of this layer, as tools/call takes it, for `player`; it is applied before the first of `ticks` ticks, and a tool that waits (interact until idle, travel_to, wait_event) waits inside those ticks: if they run out first its part of the result is in_progress, what it started goes on, and later steps (with no action) carry it further. `delay` ticks pass before the action lands, to stand for the time an agent took to choose it; the world advances delay + ticks. With no player the world just advances. Returns tick, ticks (advanced by this call), action (the tool's own result, or error), events (everything this player's log gained since its last step, xp and damage_dealt included) and observation: observe's result, or with observe false the short status block; observe may also be observe's own arguments ({radius, kinds, name, all}). With `act` (one integer per action head of env_contract) instead of `action`, the step is an environment's: the click lands after `delay` ticks, `ticks` more pass, and it returns obs, mask, privileged, reward, terminated, truncated and info for the player's env_reset episode; this form also runs in a real-time world, where the ticks are waited for. With `players` and `acts` (one per player, as env_reset's `players` started them) it is a shared world's batched step: every click lands, in that order, after `delay` ticks, the world advances `ticks` once, and `agents` holds each player's result in order; an act of null starts that player's episode over in place (its result is the new episode's first observation, reward 0, info.reset).",
            mapOf("player" to mapOf("type" to "string", "description" to "the player the action and the observation are for (optional)"),
                "action" to mapOf("type" to "object", "description" to "{name, arguments}: a tool call for this player (optional)"),
                "ticks" to mapOf("type" to "integer", "description" to "ticks to advance after the action lands, default 1"),
                "delay" to mapOf("type" to "integer", "description" to "ticks to advance before the action lands, default 0"),
                "observe" to mapOf("description" to "true (default), false for the status block only, or observe's arguments"),
                "act" to mapOf("type" to "array", "items" to mapOf("type" to "integer"), "description" to "an environment's action: one integer per head (env_contract)"),
                "players" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "a shared world's agents (env_reset's players), for a batched step"),
                "acts" to mapOf("type" to "array", "description" to "one act per player, null to start its episode over")), emptyList()) { args -> step(args) },
        Tool("env_logout", "Logs out the environment's own characters named in `players` (those env_reset started; any other name is refused): what a vector env does at close, on a world where other tools want each character's login key. The logouts land in the next ticks (a lockstep world's next env_step).",
            mapOf("players" to mapOf("type" to "array", "items" to mapOf("type" to "string"))), listOf("players")) { args ->
            val names = (args["players"] as? List<*>)?.map { it.toString().lowercase().replace(' ', '_') } ?: throw ToolError("players: a list of names")
            val strangers = names.filter { !episodes.containsKey(it) || episodes[it]?.seat == true } // a seat's player is the world's, not ours
            if (strangers.isNotEmpty()) throw ToolError("not the environment's characters: ${strangers.joinToString()}")
            game { release(names) }
            mapOf("logged_out" to names)
        },
        Tool("env_seat", "A boss fight for a player of the world, as they stand (a resident handing a fight to a trained policy): the player, online through this layer, stands in a boss's chamber in their own gear and supplies; it starts a boss task's episode for them with nothing reset (no fixture, no chamber reset, no save touched), in a kit read from what they wear and carry (Boss.own), and env_step's act steps it, on a real-time world once a tick (the click goes in on the tick after the observation it was chosen on). Their death is the game's own. The episode ends with the fight (a trip: at a death or the trip's budget, or a leave once its teleport lands outside: info.fight.left_by); `end` ends it early and returns the fight so far. A task with a leave head (boss_seat, boss_seat_hour) leaves by the player's own teleport (Boss's WayOut: a standard spellbook teleport they can cast, runes in a carried pouch counted; teleport jewellery or a cape; a tablet), cast as their click would; with none the head is shut. A Fight Cave task (pvm_survival's caves, jad, caves_late) seats a player fighting in a cave of their own instead, its run as it stands, until Jad dies, they die (the cave's own death: out, their kit kept) or leave. Returns the first observation, mask and privileged block, and info (general, kit, trip, way_out: what the leave head would take, or none; a cave's wave). A duel_macro task (duel_macro_mixed) with `opponent` seats a duel instead: the player, or a bot of the world online through this layer, fights `opponent` where both stand, each in their own gear as it stands (Duel.read; no kit, no fixture), under the place's own rules (a Duel Arena session, a minigame); the episode ends at either's death or `end`; info.kit is the loadout as the macro heads read it.",
            mapOf("player" to mapOf("type" to "string"), "task" to mapOf("type" to "string", "description" to "a boss task (default boss_pvm1, boss-pvm-1's), or a Fight Cave task (caves)"),
                "general" to mapOf("type" to "string", "description" to "the boss meant, by key or name (optional: the chamber the player stands in decides; a different one is refused)"),
                "trip" to mapOf("type" to "boolean", "description" to "fights back to back until a death or the trip's budget (default true); false: one fight"),
                "opponent" to mapOf("type" to "string", "description" to "a duel seat's opponent (a duel_macro task): the player it fights, online"),
                "end" to mapOf("type" to "boolean", "description" to "end this player's seat now: its fight so far (info.fight's terms) comes back"),
                "where" to mapOf("type" to "string", "description" to "seat nothing: the named boss's chamber tile (x, y, z), its door when one opens it (name, option, tile), whether the player stands in that chamber now, and the teleport a leave would take as they stand (way_out; none, with what they have); \"Fight Cave\": its entrance and whether they fight in a cave of their own")), listOf("player")) { args -> seat(args) },
        Tool("env_info", "What kind of world this is, for an environment: mode (lockstep or realtime), tick (ticks since the world started), tick_ms (a tick's nominal length: what one tick stands for in a real-time world), players (the agents online) and lean (whether the world was started with the lean profile), log_live (rl_log_live: fight() keeps its seats' play for training). `ticks`: the game thread's profile since it was last cleared (`profile` \"reset\" clears it after reading): the ticks, the wall seconds, and µs a tick by part (tick: a whole tick; env_jobs: the agent layer's work between ticks; packets, pulses, npcs, player_tick, render and the tick's other named parts), with the NPCs and pulses the world holds.",
            mapOf("profile" to mapOf("type" to "string", "description" to "\"reset\": clear the profile after reading it")), emptyList()) { args ->
            mapOf("ticks" to platform.live.TickTimes.totals(args["profile"] == "reset") + mapOf("npcs" to Repository.renderableNpcs.size, "pulses" to GameWorld.Pulser.currentPulses.groupingBy { it.javaClass.name }.eachCount().entries.sortedByDescending { it.value }.associate { it.key to it.value },
                "listeners" to GameWorld.tickListeners.map { it.javaClass.simpleName }),
                "mode" to if (Lockstep.on) "lockstep" else "realtime", "tick" to GameWorld.ticks, "tick_ms" to ServerConstants.TICK_MS, "log_live" to Seats.logging,
                "players" to Agents.online.keys.sorted(), "lean" to Lean.on, "seed" to Seed.last, "clock" to platform.clock.GameClock.millis())
        },
        Tool("env_contract", "The environment's contract: named observation entries with their shapes and id columns, the privileged block for critics, the action heads and the verbs that use them, the action masks, and the tasks. research/rl/contract.json is a copy.",
            emptyMap(), emptyList()) { _ -> Space.contract() },
        Tool("env_reset", "Fixture worlds only. Starts an episode of `task` for `player`: the character starts over (its save is removed and it logs in new), the task's area of the world is put back as the world loaded it, and in a lockstep world the game clock, the tick counter and every generator are set from `seed`, so two episodes from one seed and one action list end alike. Returns tick, obs, mask, privileged and info (task, seed, reset_ms). `guide` (a quest guide's JSON) adds potential-based shaping to a quest task's reward and is never observed; `gamma` its discount (default 0.99); `level` the woodcutting task's target level. With `players` (and `task`, or `tasks` one per player) it starts a shared world's set: every character starts over, the world is reset once from `seed` (its clock, ticks, generators and every task's area), the characters log in in that order and each stands at its task's start; it returns tick and `agents`, one result each in order. env_step's batched form then steps them together, and starts one over without moving the others' world.",
            mapOf("player" to mapOf("type" to "string"), "task" to mapOf("type" to "string"), "seed" to mapOf("type" to "integer"), "epoch" to mapOf("type" to "integer", "description" to "the game clock's start in a lockstep world (default 2009-02-01)"),
                "guide" to mapOf("type" to "object"), "gamma" to mapOf("type" to "number"), "level" to mapOf("type" to "integer"),
                "boss" to mapOf("type" to "object", "description" to "a boss task's start for a curriculum, kept over the set's restarts: boss_hp (0-1] of the boss's hitpoints, " +
                    "sergeants (three booleans, Strongstack, Steelwill, Grimspike, or how many from Strongstack on; a general's melee, magic and ranged bodyguard) in the chamber, hit_scale [0-1] of each hit at the player. Default: the real fight"),
                "trip" to mapOf("type" to "boolean", "description" to "a boss task's trip, kept over the set's restarts: after a kill the next fight starts in the same chamber on what is left (hitpoints, prayer, drains, boosts, the pack); the episode ends at a death or the trip's budget (Boss.TRIP ticks) and pays each kill. Default: one fight"),
                "general" to mapOf("type" to "string", "description" to "boss_gwd: the general every fight is against (graardor, zilyana, kreearra, kril), kept over the set's restarts. Default: drawn each episode"),
                "familiar" to mapOf("type" to "string", "description" to "boss_trip: the trip's familiar (yak, unicorn, or none; or weights drawn by, e.g. none=0.7,yak=0.15,unicorn=0.15), kept over the set's restarts. Default: drawn each episode"),
                "drill" to mapOf("type" to "string", "description" to "the wild task's drill, kept over the set's restarts: catch (side 1 a runner on 40% of its hitpoints), escape (side 1 a PvMer, its hunter on the standard book where its kit casts Teleblock), each at level 21 or deeper with side 1 just attacked. Default: match, the game's own start"),
                "walk_back" to mapOf("type" to "boolean", "description" to "a boss room's member that died or left stands outside, every head shut (info.benched), for its legs back (a death's way or the way out, the bank, the way in) before it comes in again, kept over the set's restarts. Default: back at its restart"),
                "carry" to mapOf("type" to "boolean", "description" to "a team fight won goes on into the next on what each standing player has left (hitpoints, prayer, special energy, boosts, the pack), kept over the set's restarts. Default: each starts it in a new kit"),
                "one_trip" to mapOf("type" to "boolean", "description" to "a boss hour task's one trip: the episode ends at its leave or death, no restock, its budget a trip's (Boss.TRIP ticks), kept over the set's restarts. Default: the whole hour"),
                "room" to mapOf("type" to "integer", "description" to "a boss task's players a chamber (a group at one boss), kept over the set's restarts: agents 0..room-1 share the first chamber's copy, the next room the next; an agent's restart rejoins its room's fight as it stands (no chamber reset), and each fight's info.fight carries dealt_own, the boss's damage this agent dealt. Default 1"),
                "boss_kit" to mapOf("type" to "string", "description" to "a boss task's kit tier, kept over the set's restarts: budget, mid, bis or max (the tier-90 gear), each boss's own kit at that tier (Boss.KITS: worn gear, levels and supplies), for every boss an episode fights. Default: the task's own kit"),
                "tiles" to mapOf("type" to "boolean", "description" to "the seat's and the Fight Cave's tile head open (a one-tile step toward a compass point), kept over the set's restarts. Default: shut (the head is there, every option but none closed), so a net trained before it plays as it did"),
                "switch" to mapOf("type" to "boolean", "description" to "the seat's set head open (keep, the kit's main set, its second set: the Kalphite Queen's tier kits' rune crossbow, packed in two sharks' place), kept over the set's restarts. Default: shut and the second set not packed, so a net trained before it plays as it did"),
                "account" to mapOf("type" to "object", "description" to "a boss task's character, kept over the set's restarts: stats (levels over the kit's 99s, e.g. {\"Attack\": 75}; prayer points follow Prayer), gear (kit, or rune: a mid-level account's armour, cape, amulet and ring), supplies (0-1] of the kit's food and potions; or worn and inventory ({id, count} items: the character's own gear and pack), or draw true (a seat-like character drawn each episode: levels, gear, supplies, the food and potion kinds); with worn, inventory or draw the fight reads its kit as a seat does (Boss.own). Default: the kit's"),
                "six_day" to mapOf("type" to "integer", "description" to "the Six's game day (days since 1970, TimeGates.day): which three brothers rise west of the rift in the set's fights, kept over the set's restarts. Default: the world's day"),
                "legs" to mapOf("type" to "object", "description" to "boss_hour: the game ticks charged outside the fight (inbound: the bank to inside the boss door; out: the room to the bank; bank: a kit withdrawn; death: a death's way back to a bank) and kits (the bank's), kept over the set's restarts. Default: Boss.LEGS, as rs_rl.route timed them"),
                "players" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "a shared world's agents, instead of player"),
                "tasks" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "one task per player (default: task for every one)"),
                "world" to mapOf("type" to "boolean", "description" to "false: leave the world as it is (its clock, generators and the tasks' areas); only the characters start over. Default true"),
                "champion" to mapOf("type" to "boolean", "description" to "one duel player that waits in the Duel Tournament lobby under the Duel Arena and takes any player's Challenge at once (friendly, melee); its steps (env_step act) are waiting until then. label: what it says it is"),
                "label" to mapOf("type" to "string"),
                "gallery" to mapOf("type" to "integer", "description" to "a champion's place in its kit's row of the gallery across the tournament lobby (0 the weakest); with no player or players, the world names it: a first name from its list, the same for the same task and label, the next free one when that is taken or refused (returned as info.player)"),
                "ladder" to mapOf("type" to "string", "description" to "a champion's rating's source, <run>:<entrant> on its arena's ladder: it says \"<Kit> · <rating>\" over its head"),
                "tier" to mapOf("type" to "string", "description" to "a champion's difficulty tier in the gallery (Novice, Adept, Expert, Champion), leading what it says: \"<Tier> <Kit> · <rating>\""),
                "kit" to mapOf("type" to "string", "description" to "a mixed-build task's champion or duel pair fixed to one build (pure, tribrid, nh, main: Duel.kit), not drawn, over its restarts too: a champion stands in that kit's stretch of the gallery and is named, labelled and fought in it. With `tasks`, a pair's two sides may be in different spaces when both fight in this kit: a mixed-build task's side (duel_macro_mixed) against the kit's own task (duel_pure), each side seeing and acting in its own task's space, the pair side by side as the click space's start"),
                "xp" to mapOf("type" to "number", "description" to "the Fight Cave's and the Inferno's loadouts' share of the world's XP rate. Default 0: a run's levels are the loadout's to its end"),
                "close_in" to mapOf("type" to "boolean", "description" to "the Fight Cave's and the Inferno's: a monster attacked that is on its way to the player and stands three ticks on one tile, stuck behind another, is walked to, as in a world that runs by itself. Default: it is waited for, as their recorded fights have it"),
                "kits" to mapOf("type" to "array", "description" to "one per player, null or a build (pure, tribrid, nh, main, or one of Duel.MORE): that mixed-build side fixed to it over its restarts, as kit fixes all; kit fills the nulls. A boss task's player (the Corporeal Beast's too) takes a loadout's text (stats=...;sets=...;...;familiar=yak): it fights in that gear, at those levels, held there, with that familiar. A Fight Cave or Inferno task's player: null (the task's own kit) or a loadout's text (Duel.loadout), its loadout heads then open"),
                "roles" to mapOf("type" to "array", "description" to "one per player, null or a role of its task's table (Roles: castlewars' runner, freezer, ranger, defender, tunneler, catapult, support; stealingcreation's miner, woodcutter, fisher, hunter, crafter, runner, fighter, thief, builder): its row's role token, and the role's kit where kits names none"),
                "rearm" to mapOf("type" to "boolean", "description" to "duellists already online in an episode are kitted again where they stand, not logged out and made anew (falls back to a full reset otherwise)"),
                "labels" to mapOf("type" to "array", "items" to mapOf("type" to "string"), "description" to "what each player says at the start (who plays it)"),
                "duel_arena" to mapOf("type" to "boolean", "description" to "a duel task's pairs fight real friendly duels at the Duel Arena (melee only), not in the RL fight zone. On a world without fixtures (the live world, with world.rl_arena) the only reset allowed: players named rl_..., world false"),
                "scripted" to mapOf("type" to "array", "description" to "one per player (a duel set in the fight zone): null for a player env_step's acts play, or true or {competence, role, maxed} for one the server plays as a Duel Arena bot " +
                    "(Scripted): kitted each episode from the Duel Arena crowd's roles, levels and gear under the task's rules, competence and role drawn unless given (novice, average, skilled, elite; " +
                    "main, pure, tank, ranger, mage; maxed: 99 in every combat stat and the top tier's gear, as the live world's residents duel); its acts are ignored, its row comes back as any player's, with info.scripted saying what it drew. At most one of a pair"),
                "engage" to mapOf("type" to "boolean", "description" to "a duel set in the fight zone: forced engagement (Duel.masks). While both sides are alive in the zone and a side's next attack " +
                    "is due, its attack 0 and move 1 and 4 are closed and attack 1 is open; its steps stay inside the zone. Kept over the set's restarts. Default false: the masks as before"),
                "venge" to mapOf("type" to "boolean", "description" to "a duel_macro set in the fight zone: the venge head opens where Vengeance can be cast (the Lunar book, 94 Magic, its " +
                    "runes, 30 seconds since the last, not on already). Kept over the set's restarts. Default false: the head stays shut, so a net trained without it plays as before"),
                "tank" to mapOf("type" to "boolean", "description" to "a duel_macro set: attack 4 open, the tank (the build's defensive set on, no attack). Kept over the set's restarts. Default false: shut, the masks as before"),
                "stack" to mapOf("type" to "boolean", "description" to "a duel_macro set: attack 5 open (the ranged set's special: the dark bow's, kit nh_dbow) and melee 6 (the granite maul's special twice in one tick). Kept over the set's restarts. Default false: shut"),
                "arms" to mapOf("type" to "boolean", "description" to "a duel_macro set (any gear): melee 7-13 (the specials of the dragon longsword, Bandos and Saradomin godswords, dragon dagger, dragon mace, dragon scimitar, whip) and 14-29 (the special of a gear set's own weapon or of an item's, every one the engine has), mage 3-15 (ice and blood blitz, burst, rush; strike, bolt, blast, wave; bind, snare, entangle) and attack 5 (the ranged set's special: the dark bow's, the magic shortbow's) open. Kept over the set's restarts. Default false: shut, the masks as before"),
                "clicks" to mapOf("description" to "a duel_macro set's or champion's click budget: an int, the clicks each side may make a tick, or [lo, hi], " +
                    "drawn for each fight and side from the world's generator (a pair's own with rolls). Each wield, prayer toggle, food, potion, karambwan, special " +
                    "bar click, Vengeance, walk and cast or attack is one, in the order a step applies them; the rest go in at the next ticks (DuelMacro.act). " +
                    "The budget is per tick as given: a world's tick length is the caller's to scale. Steps of one tick, no delay. Kept over the set's restarts. Default: no budget"),
                "rolls" to mapOf("type" to "integer", "description" to "a duel set in the fight zone: each pair's fight draws from generators of its own (Rolls), seeded from this and the pair's place, " +
                    "so a pair's fights replay from the seed whatever the rest of the world draws; a boss, cave or Inferno set's each room (its players and the NPCs of its " +
                    "chamber, cave or arena) likewise; kept until the next env_reset. Default: the world's generators"),
                "attack_speed" to mapOf("type" to "number", "description" to "a duel, boss, cave or Inferno set's attack speed in place of the world's player_attack_speed dial (1: 2009's; 2: Express's, " +
                    "where the champions fight people), kept over the set's restarts. Default: the world's dial"),
                "bolt_effects" to mapOf("type" to "number", "description" to "a cave or Inferno set's bolt_effects in place of the world's dial (an enchanted bolt's effect " +
                    "against a monster as if rolled this many times; 1: 2009's, 2: Express's), kept over the set's restarts. Default: the world's dial"),
                "rune_saving" to mapOf("type" to "number", "description" to "a duel, boss, cave or Inferno set's rune_saving in place of the world's dial (the share of the player's casts " +
                    "that use no runes; 0.9: Express's), kept over the set's restarts. Default: the world's dial")), emptyList()) { args -> reset(args) },
    )

    /** [e]'s rune_saving on its player (env_reset rune_saving), or the world's dial. */
    fun runes(p: core.game.node.entity.player.Player, e: Episodes.Episode) {
        if (e.runeSaving > 0.0) p.setAttribute(platform.scaling.Scaling.RUNE_SAVING, e.runeSaving) else p.removeAttribute(platform.scaling.Scaling.RUNE_SAVING)
    }

    /** Puts the set's own bolt effects (env_reset bolt_effects) on [p], or the world's dial back. */
    fun bolts(p: core.game.node.entity.player.Player, e: Episodes.Episode) {
        if (e.boltEffects > 0.0) p.setAttribute(platform.scaling.Scaling.BOLT_EFFECTS, e.boltEffects) else p.removeAttribute(platform.scaling.Scaling.BOLT_EFFECTS)
    }

    /** The episode each player is in (env_reset), for env_step's act. */
    private val episodes = ConcurrentHashMap<String, Episodes.Episode>()
    /** The characters env_logout let go whose logouts have not landed (a lockstep world's land in its next tick). */
    private val leaving = ConcurrentHashMap.newKeySet<String>()
    /** Each boss set's rooms, by its first player: the set's [i]th player's room is the key first + i / room (a chamber's
     *  copy, a staged fight's instance), so two sets at once never share a chamber and one's reset leaves the other's be. */
    private val chambers = ConcurrentHashMap<String, IntRange>()
    /** Each duel set's copies of the fight zone in a play-area world, by its first player: its [i]th player's pair fights
     *  in copy first + i / 2, so two sets at once never share one. */
    private val zones = ConcurrentHashMap<String, IntRange>()
    /** The sets in [of] other than [names]'s still in an episode, by their first player. */
    private fun live(of: Map<String, IntRange>, names: List<String>) = of.filter { (lead, _) -> lead !in names && episodes.containsKey(lead) }
    /** The boss sets other than [names]'s still in an episode, by their first player. */
    private fun otherSets(names: List<String>) = live(chambers, names)
    /** The lowest key from which [n] keys lie clear of every range in [taken]. */
    private fun free(taken: Collection<IntRange>, n: Int) = generateSequence(0) { it + 1 }.first { b -> taken.none { r -> b <= r.last && r.first < b + n } }
    /** When each of the environment's characters was last reset or stepped (wall clock, ms). */
    private val touched = ConcurrentHashMap<String, Long>()
    /** How long a set's players may go unstepped before it counts as a stopped run (a crashed process that never sent
     *  env_logout): far above a slow model's turn, as a stopped run holds its place and the world's clock until then. */
    @Volatile @JvmField var staleMs = 15 * 60_000L
    private fun touch(names: Collection<String>) { val now = System.currentTimeMillis(); for (n in names) touched[n] = now }

    /** [names]' episodes ended and their characters logged out (game thread), as env_logout does. */
    private fun release(names: Collection<String>) { for (n in names) {
        episodes.remove(n)?.let { e -> Agents.get(n)?.player?.let { p -> if (e.side != null) Duel.clear(p); if (e.fight != null) Boss.clear(p) } }
        Agents.get(n)?.let { a -> if (a.player != null) { Agents.logout(a); leaving += n } }
        touched.remove(n)
    } }

    /** The environment's characters other than [names] that no one has reset or stepped for [staleMs] (a run that
     *  stopped), but a seat's player (the world's) and a champion waiting for a challenge: released, their sets freed.
     *  A fixtures world's only: the live world's arena duellists stand between matches as long as they like. */
    private fun reap(names: List<String>) {
        if (!platform.agent.Fixtures.enabled) return
        val now = System.currentTimeMillis()
        val stale = episodes.filter { (n, e) -> n !in names && !e.seat && !e.champion && now - (touched[n] ?: now) > staleMs }.keys
        if (stale.isNotEmpty()) game { release(stale) }
    }

    /** The places of the game's own where every pair of a set fights (Fist of Guthix's arena, Bounty Hunter's craters,
     *  the Wilderness, Stealing Creation's and a clan war's grounds): one a world, so one set at once. */
    private val PLACES: List<Pair<String, (Episodes.Task) -> Boolean>> = listOf("Fist of Guthix" to Fog::owns, "Bounty Hunter" to Bounty::owns,
        "the Wilderness" to Wild::owns, "Stealing Creation" to Sc::owns, "Clan Wars" to ClanWarsRl::owns)

    /** What the environment's characters logged in with before [PASSWORD]: every copy of the source has it. */
    const val OLD_PASSWORD = "rl-env-character"

    /**
     * The password the environment's own characters (rl_ names: env_reset's, the Group Finder's RL members) log in with:
     * the host's own, made from its operator token, so nobody who has read this file can log in to one from a game client
     * (their kits are real items on the worlds that seat them). A world that runs open, with no token, keeps the old one.
     */
    val PASSWORD: String by lazy { password(platform.live.Access.token()) }

    fun password(token: String?): String = if (token == null) OLD_PASSWORD else
        "rl" + java.security.MessageDigest.getInstance("SHA-256").digest("$token:$OLD_PASSWORD".toByteArray()).joinToString("") { "%02x".format(it) }.take(30)

    /** [name]'s account check with [PASSWORD] (a first use makes the account); one that still has the old password is moved to it. */
    fun account(name: String, password: String = PASSWORD): Pair<core.auth.AuthResponse, core.auth.UserAccountInfo?> {
        val r = platform.agent.Agents.credentials(name, password)
        if (r.first != core.auth.AuthResponse.InvalidCredentials || password == OLD_PASSWORD) return r
        if (platform.agent.Agents.credentials(name, OLD_PASSWORD).first == core.auth.AuthResponse.InvalidCredentials) return r
        GameWorld.authenticator.updatePassword(name.lowercase().replace(' ', '_'), password)
        return platform.agent.Agents.credentials(name, password)
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(30, java.util.concurrent.TimeUnit.SECONDS)
    private fun <T> tickEnd(block: () -> T): T = Agents.atTickEnd(block).get(30, java.util.concurrent.TimeUnit.SECONDS)

    /** [n] ticks pass: stepped in lockstep, waited for in real time. */
    private fun advance(n: Int) {
        if (n <= 0) return
        if (Lockstep.on) return Lockstep.step(n)
        val until = GameWorld.ticks + n
        while (GameWorld.ticks < until) Thread.sleep(2)
    }

    /** Whether [t] is a fight against monsters: a boss, cave or Inferno task. */
    private fun pve(t: Episodes.Task) = Boss.owns(t) || Caves.owns(t) || InfernoRl.owns(t)
    /** A task whose loadout text is a boss's (Boss.LOADOUT, held levels, a familiar): the caves' and the Inferno's own are LoadoutHeads'. */
    private fun bossKit(t: Episodes.Task) = pve(t) && !Caves.takesKits(t) && !InfernoRl.owns(t)

    private fun until(max: Int, done: () -> Boolean): Boolean {
        repeat(max) { if (game(done)) return true; advance(1) }
        return game(done)
    }

    private fun reset(args: Map<String, Any?>): Map<String, Any?> {
        // off a fixtures world (the live world), only the RL arena's own duellists: checked below
        if (!platform.agent.Fixtures.enabled && !platform.agent.Fixtures.arena) platform.agent.Fixtures.check()
        val place = int(args, "gallery")?.also { if (it !in 0 until Gallery.PER_KIT) throw ToolError("gallery: a place 0-${Gallery.PER_KIT - 1}") }
        // kit: a mixed-build task's side fixed to one build (a wall champion in that kit's stretch, a live match in it)
        val kit = args["kit"]?.toString()?.let { Duel.kit(it) ?: throw ToolError("kit: one of ${Duel.KITS.joinToString { b -> b.name }}") }
        if (args["players"] is List<*> || place == null || args["player"] != null || args["champion"] != true) return reset(args, place, kit)
        // a gallery champion with no name yet: the world names it from Gallery's list, the name claimed (galleryName)
        // until its episode stands or the reset fails
        val name = galleryName(Gallery.stretch(args["task"]?.toString() ?: throw ToolError("env_reset needs a task"), kit?.name), args["label"]?.toString() ?: throw ToolError("a gallery champion needs its label"), place)
        try { return reset(args + ("players" to listOf(name)), place, kit) } finally { claimed.remove(name) }
    }

    private fun reset(args: Map<String, Any?>, place: Int?, kit: Duel.Build?): Map<String, Any?> {
        val arenaOnly = !platform.agent.Fixtures.enabled
        val many = args["players"] as? List<*>
        val names = (many ?: listOf(args["player"] ?: throw ToolError("env_reset needs a player or players"))).map { it.toString().lowercase().replace(' ', '_') }
        if (names.isEmpty() || names.toSet().size != names.size) throw ToolError("players: one or more distinct names")
        reap(names)
        touch(names)
        val tasks = (args["tasks"] as? List<*>)?.map { Episodes.task(it.toString()) }?.also { if (it.size != names.size) throw ToolError("tasks: one per player") }
            ?: List(names.size) { Episodes.task(args["task"]?.toString() ?: throw ToolError("env_reset needs a task or tasks")) }
        // kits: one per player (null: drawn as ever), that mixed-build side fixed to the build over its restarts (a trainer's
        // slice of pure learners against maxed mains: rs_rl.duel --maxed-pure); kit, when given, fills the nulls
        val kits = (args["kits"] as? List<*>)?.map { k -> k?.toString()?.let { Duel.kit(it) ?: throw ToolError("kits: each null or one of ${Duel.KITS.joinToString { b -> b.name }}") } }
            ?.also { ks -> if (ks.size != names.size || ks.indices.any { ks[it] != null && !tasks[it].mixed && !(pve(tasks[it]) && ks[it]!!.name == "drawn") }) throw ToolError("kits: one per player, a build only for a mixed-build task's, a loadout's text for a boss, cave or Inferno task's too") }
        // roles: one per player (null: none), a role of its task's table (Roles): the role's token in its rows, and
        // its kit where kits names none
        val roles = (args["roles"] as? List<*>)?.map { it?.toString() }?.also { rs -> if (rs.size != names.size || rs.indices.any { rs[it] != null && (Roles.table(tasks[it])?.index(rs[it]) ?: -1) < 0 })
            throw ToolError("roles: one per player, each null or a role of its task's table (${Roles.TABLES.joinToString { t -> "${t.space}: ${t.roles.joinToString { r -> r.name }}" }})") }
        fun kitOf(i: Int) = kits?.getOrNull(i) ?: roles?.getOrNull(i)?.let { r -> Roles.table(tasks[i])!!.roles.first { it.name == r }.kit } ?: kit
        val seed =(args["seed"] as? Number)?.toLong() ?: java.util.concurrent.ThreadLocalRandom.current().nextLong(1L shl 40)
        val epoch = (args["epoch"] as? Number)?.toLong() ?: platform.clock.GameClock.LOCKSTEP_EPOCH
        @Suppress("UNCHECKED_CAST")
        val guide = (args["guide"] as? Map<String, Any?>)?.let { org.json.simple.JSONObject(it) }
        val gamma = (args["gamma"] as? Number)?.toDouble() ?: 0.99
        val params = listOfNotNull((args["level"] as? Number)?.let { "level" to it.toInt() },
            (args["wave"] as? Number)?.let { "wave" to it.toInt().also { w -> if (tasks.all { t -> InfernoRl.owns(t) }) { if (w !in 1..69) throw ToolError("wave: 1 to 69, an Inferno task's start") }
                else if (w !in 1..63 || tasks.any { t -> !Caves.owns(t) || t.name == Caves.CORP_TASK }) throw ToolError("wave: 1 to 63, a Fight Cave task's start (1 to 69 an Inferno task's)") } },
            (args["tiles"] == true).takeIf { it }?.let { "tiles" to true }, // the tile head open (Terrain)
            (args["close_in"] == true).takeIf { it }?.let { "close_in" to true }, // a cave's monster stuck on its way walked to (LoadoutHeads.CLOSE_IN)
            (args["xp"] as? Number)?.let { "xp" to it.toDouble() }, // a loadout's share of the world's XP rate (LoadoutHeads.begin)
            (args["switch"] == true).takeIf { it }?.let { "switch" to true }, // the set head open, the second set packed
            (args["trip"] == true).takeIf { it }?.let { "trip" to true }, // a boss task's trip: fights back to back on one inventory (Boss.TRIP)
            (args["boss"] as? Map<*, *>)?.let { "boss" to try { Boss.Start.of(it) } catch (x: IllegalArgumentException) { throw ToolError("boss: ${x.message}") } },
            args["general"]?.toString()?.let { k -> "general" to k.also { if (tasks.any { t -> Boss.owns(t) && Boss.generals(t).none { g -> g.key == k } }) throw ToolError("general: one of ${Boss.BOSSES.joinToString { g -> g.key }}, a general of the task") } },
            (args["legs"] as? Map<*, *>)?.let { "legs" to it },
            (args["six_day"] as? Number)?.toLong()?.let { d -> "six_day" to d.also { if (tasks.any { t -> t.name != Team.SIX.task }) throw ToolError("six_day: the Six's task") } },
            (args["sc_ticks"] as? Number)?.let { "sc_ticks" to it.toInt() }, // a Stealing Creation game's clock (Sc), the game's own 20 minutes without
            (args["cw_ticks"] as? Number)?.let { "cw_ticks" to it.toInt() }, // a Castle Wars game's clock (Castle.start), the world's 20 minutes without
            roles?.let { "roles" to it }, // each seat's role (Roles), its row's token
            args["familiar"]?.toString()?.let { k -> "familiar" to k.also {
                if ('=' in k) try { Boss.familiarWeights(k) } catch (x: IllegalArgumentException) { throw ToolError(x.message ?: "familiar") }
                else if (k != "none" && Boss.SUMMONS.none { s -> s.key == k }) throw ToolError("familiar: none or one of ${Boss.SUMMONS.joinToString { s -> s.key }}") } },
            (args["account"] as? Map<*, *>)?.let { "account" to try { Boss.Account.of(it) } catch (x: IllegalArgumentException) { throw ToolError("account: ${x.message}") } },
            // a party's member that died or left walks its legs back before it comes in again; a team fight won goes on into the
            // next on what each standing player has left
            (args["walk_back"] == true).takeIf { it }?.let { "walk_back" to true.also { if (tasks.any { t -> !Boss.owns(t) || Boss.generals(t).any { it.stage != null } }) throw ToolError("walk_back: a boss task's room (a team fight's is its legs)") } },
            (args["carry"] == true).takeIf { it }?.let { "carry" to true.also { if (tasks.any { t -> !Boss.owns(t) || Boss.generals(t).any { it.stage == null } }) throw ToolError("carry: a team fight's") } },
            (args["one_trip"] == true).takeIf { it }?.let { "one_trip" to true.also { if (tasks.any { t -> !Boss.owns(t) || !Boss.layout(t.space).hour }) throw ToolError("one_trip: a boss hour task's") } },
            (args["room"] as? Number)?.toInt()?.takeIf { it > 1 }?.let { r -> "room" to r.also { if (tasks.any { t -> !Boss.owns(t) } || names.size % r != 0) throw ToolError("room: a boss task's, dividing its players") } },
            args["boss_kit"]?.toString()?.let { k -> "boss_kit" to k.also { if (k !in Boss.TIERS || tasks.any { t -> !Boss.owns(t) }) throw ToolError("boss_kit: one of ${Boss.TIERS.joinToString()}, a boss task's") } },
            args["drill"]?.toString()?.let { k -> "drill" to k.also { if (k !in Wild.DRILLS || tasks.any { t -> !Wild.owns(t) }) throw ToolError("drill: one of ${Wild.DRILLS.joinToString()}, the wild task's") } }).toMap()
        val room = (params["room"] as? Int) ?: 1 // a boss set's players a chamber
        // a boss, cave or Inferno player's own params: the set's, with its loadout (Boss.LOADOUT) and the familiar its text names
        val own = List(names.size) { i -> kits?.get(i)?.takeIf { bossKit(tasks[i]) }?.let { b ->
            val familiar = (args["kits"] as List<*>)[i].toString().split(';').firstOrNull { it.startsWith("familiar=") }?.substringAfter('=')?.ifEmpty { null }
            if (familiar != null && Boss.SUMMONS.none { it.key == familiar }) throw ToolError("kits: familiar is one of ${Boss.SUMMONS.joinToString { it.key }}")
            if (b.sets[0].none { Duel.slot(it) == 3 }) throw ToolError("kits: a loadout there wears a weapon")
            params + mapOf(Boss.LOADOUT to b, "familiar" to (familiar ?: "none"))
        } ?: params }
        // world false: only the characters start over (a world others play in, such as a duel shown on the dev world)
        val resetWorld = args["world"] != false
        // duel_arena: each pair fights a real friendly duel at the Duel Arena (spectators there watch it), not in Duel.Arena
        val duelArena = args["duel_arena"] == true
        // champion: one duellist that waits in the Duel Tournament lobby and takes any player's challenge (Env.challenged)
        val champion = args["champion"] == true
        if (champion && (names.size != 1 || tasks[0].build == null || resetWorld)) throw ToolError("a champion is one player of a duel task, with world false")
        // kit: each side a mixed-build task's (fixed to it) or that kit's own task's (a cross-space pair's handover)
        if (kit != null && tasks.any { it.build == null || (!it.mixed && it.build.name != kit.name) }) throw ToolError("kit: duel tasks that are mixed-build or the kit's own")
        val stretch = Gallery.stretch(tasks[0].name, kit?.name)
        if (arenaOnly && (resetWorld || !(duelArena || champion) || tasks.any { it.build == null } || names.any { !Duel.arenaName(it) }))
            throw ToolError("this world kits only the RL arena's duellists: players named rl_... or from the gallery's list, a duel task, world false and duel_arena or champion")
        val pit = tasks.any { Pit.owns(it) || Castle.owns(it) || ClanWarsRl.owns(it) }
        if (tasks.any { Pit.owns(it) } && (champion || duelArena || tasks.any { !Pit.owns(it) } || tasks.size !in 2..Pit.MAX))
            throw ToolError("a Fight Pit round is 2 to ${Pit.MAX} players of the pit task, with no other task in the set")
        // the pit has one round, and a set's round lets the last one's players go (Pit.start): a round others fight is refused, never ended under them
        if (tasks.any { Pit.owns(it) }) game { Pit.others(names) { n -> episodes[n]?.let { Pit.owns(it.task) } == true } }.takeIf { it.isNotEmpty() }?.let {
            throw ToolError("Fight Pit: the pit's one round is ${it.size} other players' (${it.take(3).joinToString()}${if (it.size > 3) ", ..." else ""}); start the set once it ends") }
        if (tasks.any { Castle.owns(it) } && (champion || duelArena || tasks.any { !Castle.owns(it) } || tasks.size !in 2..Castle.MAX || tasks.size % 2 != 0))
            throw ToolError("a Castle Wars game is 2 to ${Castle.MAX} players of the castlewars task (an even number: seats alternate teams), with no other task in the set")
        // the world has one Castle Wars game, and a set's start resets it (Castle.start): a game others play or wait for is refused, never reset under them
        if (tasks.any { Castle.owns(it) }) game { Castle.others(names) { n -> episodes[n]?.let { Castle.owns(it.task) } == true } }.takeIf { it.isNotEmpty() }?.let {
            throw ToolError("Castle Wars: this world's one game is ${it.size} other players' (${it.take(3).joinToString()}${if (it.size > 3) ", ..." else ""}); start the set once it ends") }
        if (tasks.any { ClanWarsRl.owns(it) } && (champion || duelArena || tasks.any { !ClanWarsRl.owns(it) } || tasks.size !in 2..ClanWarsRl.MAX || tasks.size % 2 != 0))
            throw ToolError("a clan war is 2 to ${ClanWarsRl.MAX} players of the clanwars task (an even number: seats alternate clans), with no other task in the set")
        // a game's own place holds one set's fight (its start resets it): a place another set fights in is refused, never reset under it
        for ((place, owns) in PLACES) if (tasks.any(owns)) episodes.filter { (n, e) -> n !in names && !e.seat && owns(e.task) }.keys.toList().takeIf { it.isNotEmpty() }?.let {
            throw ToolError("$place: this world's one place for it is ${it.size} other players' (${it.take(3).joinToString()}${if (it.size > 3) ", ..." else ""}); start the set once it ends") }
        // a chamber with no copies (a world without its play area) holds one set's fight: one another set fights in is refused
        val boss = tasks.any { Boss.owns(it) }
        if (boss) otherSets(names).keys.mapNotNull { episodes[it]?.task }.flatMap { Boss.generals(it) }.toSet().let { held ->
            tasks.filter { Boss.owns(it) }.flatMap { Boss.generals(it) }.firstOrNull { it in held && !Boss.copies(it) }?.let { g ->
                throw ToolError("${g.title}: this world's one chamber is another set's; start the set once it ends") } }
        val sc = tasks.any { Sc.owns(it) }
        if (sc && (champion || duelArena || tasks.any { !Sc.owns(it) } || tasks.size !in 2..Sc.MAX || tasks.size % 2 != 0))
            throw ToolError("a Stealing Creation game is 2 to ${Sc.MAX} players (an even number, the first half blue) of the stealingcreation task, with no other task in the set")
        if (!champion && !pit && !sc && tasks.any { it.build != null }) {
            if (tasks.size % 2 != 0 || tasks.indices.step(2).any { tasks[it] !== tasks[it + 1] && kit == null } || tasks.any { it.build == null })
                throw ToolError("a duel's players come in pairs of one duel task (0-1, 2-3, ...), or with kit two tasks in that kit, with no other task in the set")
            Duel.zone()
        }
        val scripted = (args["scripted"] as? List<*>)?.let { l ->
            if (l.size != names.size) throw ToolError("scripted: one per player")
            l.mapIndexed { i, v -> if (v == null || v == false) null else {
                if (tasks[i].build == null || champion || duelArena || pit || sc) throw ToolError("scripted: a duel task's players in the fight zone only (no champion, no duel_arena, no pit)")
                Scripted.spec(v, tasks[i])
            } }.also { s -> if (s.indices.step(2).any { s[it] != null && s[it + 1] != null }) throw ToolError("scripted: at most one of a pair") }
        }
        // one chamber a room: a world without copies of it holds one room (corp's whole team at the real lair), of the general asked for
        if (names.size > room) tasks.filter { Boss.owns(it) }.distinct().forEach { t -> Boss.generals(t).filter { g -> params["general"].let { it == null || it == g.key } }.firstOrNull { !Boss.copies(it) }?.let { g ->
            throw ToolError("${t.name}: one player a world, or a play-area world holding ${g.area} (a copy of the chamber each); this world holds ${PlayArea.names.ifEmpty { listOf("no play area") }.joinToString()}") } }
        // a staged team fight (Team) is its instance's, and ends with its kill
        if (params["trip"] == true) tasks.firstOrNull { t -> Boss.owns(t) && Boss.generals(t).any { it.stage != null } }?.let { throw ToolError("${it.name}: no trips (the fight ends with its instance)") }
        val engage = args["engage"] == true
        if (engage && (champion || duelArena || tasks.any { it.build == null })) throw ToolError("engage: a duel set in the fight zone only (no champion, no duel_arena)")
        val venge = args["venge"] == true
        if (venge && (champion || duelArena || tasks.any { it.build == null })) throw ToolError("venge: a duel set in the fight zone only (no champion, no duel_arena)")
        val tank = args["tank"] == true; val stack = args["stack"] == true; val arms = args["arms"] == true
        if ((tank || stack || arms) && (champion || duelArena || tasks.any { it.build == null })) throw ToolError("tank, stack, arms: a duel set in the fight zone only (no champion, no duel_arena)")
        val (clicks, bad) = DuelMacro.Budget.of(args["clicks"])
        if (bad != null) throw ToolError(bad)
        if (clicks != null && tasks.any { !it.macro || Fog.owns(it) || Bounty.owns(it) || Wild.owns(it) || Pit.owns(it) || Castle.owns(it) || ClanWarsRl.owns(it) || Sc.owns(it) }) throw ToolError("clicks: a duel_macro set (duel_macro, duel_macro_mixed, duel_step...) or champion")
        val rolls = (args["rolls"] as? Number)?.toLong()
        val pve = tasks.all(::pve)
        if (rolls != null && (champion || duelArena || tasks.any { it.build == null } && !pve)) throw ToolError("rolls: a duel set in the fight zone or a boss, cave or Inferno set (no champion, no duel_arena)")
        val attackSpeed = (args["attack_speed"] as? Number)?.toDouble() ?: 0.0
        if (attackSpeed != 0.0 && (attackSpeed < 1.0 || champion || tasks.any { it.build == null && !Boss.owns(it) && !Caves.owns(it) && !InfernoRl.owns(it) })) throw ToolError("attack_speed: 1 or more, a duel, boss, cave or Inferno set's (no champion)")
        val boltEffects = (args["bolt_effects"] as? Number)?.toDouble() ?: 0.0
        if (boltEffects != 0.0 && (boltEffects < 1.0 || tasks.any { !pve(it) })) throw ToolError("bolt_effects: 1 or more, a boss, cave or Inferno set's")
        val runeSaving = (args["rune_saving"] as? Number)?.toDouble() ?: 0.0
        if (runeSaving != 0.0 && (runeSaving !in 0.0..1.0 || champion || tasks.any { it.build == null && !Boss.owns(it) && !Caves.owns(it) && !InfernoRl.owns(it) })) throw ToolError("rune_saving: a share up to 1, a duel, boss, cave or Inferno set's (no champion)")
        val body = {
            val start = System.nanoTime()
            val phases = linkedMapOf<String, Double>()
            var mark = start
            fun phase(n: String) { val now = System.nanoTime(); phases[n] = (now - mark) / 1_000_000.0; mark = now }
            // an arena world's names must be the environment's own accounts (new, or with its password) before any save goes
            // off the game thread, as a network login's: a BCrypt hash a name held the live world's tick for up to a second
            if (arenaOnly) for (name in names) {
                val r = account(name).first
                if (r != core.auth.AuthResponse.Success && r != core.auth.AuthResponse.AlreadyOnline) throw ToolError("$name is not the environment's account ($r)")
            }
            // whoever a standing duellist fought (a person against a champion too) falls to the end of their death before
            // the session ends: ending it first set the loser's respawn back to home, and a person who died to a champion
            // woke in Lumbridge, not at the Duel Arena
            val fought = game { names.mapNotNull { n -> Agents.get(n)?.player?.let { p -> listOfNotNull(p,
                p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java)?.getOpposite(p)) } }.flatten() }
            until(30) { fought.none { core.game.node.entity.combat.DeathTask.isDead(it) } }
            // rearm: duellists already standing (a duel task's, online, in an episode) are kitted again where they are,
            // with no logout and no new character, so whoever watches them keeps them in view between fights
            val rearm = args["rearm"] == true && tasks.all { it.build != null } &&
                names.all { n -> episodes.containsKey(n) && Agents.get(n)?.player?.isActive == true }
            // a Duel Arena match whose pair is still in its ring (the last one ended there: Duel.ringOut) starts again there
            var inRing = false
            if (rearm) {
                until(30) { names.none { core.game.node.entity.combat.DeathTask.isDead(Agents.get(it)!!.player!!) } } // a loser's fall ends first
                game {
                    inRing = duelArena && names.all { Agents.get(it)!!.player!!.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java) != null }
                    names.mapNotNull { Agents.get(it)!!.player!!.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java) }.distinct().forEach { it.end() }
                    for (n in names) Agents.get(n)!!.player!!.let { p ->
                        episodes.remove(n); Duel.clear(p)
                        p.removeExtension(content.minigame.duel.DuelSession::class.java)
                    }
                }
            }
            // the characters start over: out, saved, their saves removed, and in again as new characters
            if (!rearm) for (name in names) {
                val old = episodes.remove(name)
                Agents.get(name)?.let { a -> if (a.player != null) game { if (old?.side != null) Duel.clear(a.player!!); if (old?.fight != null) Boss.clear(a.player!!); Agents.logout(a) } }
            }
            if (!rearm) for (name in names) if (!until(300) { Repository.getPlayerByName(name) == null }) throw ToolError("$name did not log out")
            // an earlier set's characters out too, before the seed: a logout landing in the episode's first tick moved its draws
            if (!until(300) { leaving.all { Repository.getPlayerByName(it) == null } }) throw ToolError("${leaving.joinToString()} did not log out")
            leaving.clear()
            // in real time the logout's save is written off the game thread, in wall time (a lockstep world's lands in its tick)
            val saved = System.currentTimeMillis() + 10_000
            if (!rearm) for (name in names) {
                while (name in Repository.disconnectionQueue.pendingSaves && System.currentTimeMillis() < saved) Thread.sleep(1)
                if (name in Repository.disconnectionQueue.pendingSaves) throw ToolError("$name's logout save did not land")
                java.io.File("${ServerConstants.PLAYER_SAVE_PATH}$name.json").delete()
            }
            // the world: clock, ticks and generators from the seed (lockstep only: a real-time world keeps its own), then the tasks' areas
            // the accounts exist before the seed is set: making one on a first login draws from the generators
            phase("logout")
            if (!rearm) for (name in names) account(name)
            phase("account")
            // the set's rooms and its pairs' copies of the fight zone: the lowest keys no other live set holds (a set alone: from 0)
            val others = otherSets(names)
            val otherZones = live(zones, names)
            val rooms = names.size / room
            val first = if (!boss) 0 else free(others.values, rooms)
            if (boss) chambers[names[0]] = first until first + rooms else chambers.remove(names[0])
            fun team(i: Int) = first + i / room
            val keep = others.values.flatMapTo(HashSet()) { it }
            val zoned = !champion && !duelArena && Duel.PLAY_AREA in PlayArea.names && tasks.any { zoned(it) }
            val pairs = if (zoned) free(otherZones.values, names.size / 2) else 0
            if (zoned) zones[names[0]] = pairs until pairs + names.size / 2 else zones.remove(names[0])
            if (resetWorld) game {
                // a duel set's copies of the play area exist before the seed: making one makes its NPCs, which draws
                if (!champion && !duelArena) for (i in tasks.indices step 2) anchor(tasks[i], if (Boss.owns(tasks[i])) team(i) else i, pairs)
                for (i in tasks.indices) if (Boss.owns(tasks[i])) Boss.anchors(tasks[i], team(i)) // a boss fight's copies of its chambers likewise (a room's one)
                // another set's fight goes on: the world keeps its clock and generators (that set's ticks and budgets
                // are the clock's; this set's fight draws from its own rolls)
                if (Lockstep.on && others.isEmpty() && otherZones.isEmpty()) { platform.clock.GameClock.reset(epoch); GameWorld.ticks = 0; Seed.seed(seed) }
                // the bodyguards the last bosses made are no spawns: resetArea leaves them; another set's rooms stand
                if (boss) Boss.clearChamber(tasks.filter { Boss.owns(it) }.flatMap { Boss.generals(it) }.distinct(), keep,
                    episodes.filterValues { Boss.owns(it.task) && it.team in keep }.keys)
                Episodes.resetArea(tasks, Boss.held(keep) + PlayArea.regions(Duel.PLAY_AREA, otherZones.values.flatten()))
            }
            if (PlayArea.on) game { PlayArea.ready() }
            phase("world")
            val login = Tools.all.first { it.name == "login" }
            val agents = if (rearm) names.map { Agents.get(it)!! } else names.map { name ->
                val loginArgs = mapOf("username" to name, "password" to PASSWORD)
                if (Lockstep.on) Lockstep.upTo(300) { login.run(loginArgs) } else login.run(loginArgs)
                Agents.get(name) ?: throw ToolError("$name did not log in")
            }
            phase("login")
            game { for (a in agents) if (tasks[0].build != null) a.player!!.setAttribute(Duel.ARENA, true) } // before the kit: its levels are no news
            // each player's build: its task's, or duel_mixed's draw; each boss fight's general: the task's, or boss_gwd's
            // draw; both from the seed alone (Seed.draws: the logins just stepped the world a wall time's ticks)
            val draws = Seed.draws(seed)
            val builds = arrayOfNulls<Duel.Build>(agents.size)
            if (boss) game { Boss.rested(names) }
            val generals = arrayOfNulls<Boss.General>(agents.size)
            // a Duel Arena match kits its pair in the lobby, side by side (the duel takes them into an arena from there)
            // rolls: each pair's own generators (Rolls), which its draws below and its fight take from
            if (pit || sc) game { Rolls.group(agents.map { it.player!! }, rolls, 0) } // a round's own generators, as a pair's
            else if (!champion && !duelArena && tasks[0].build != null) game { for (i in agents.indices step 2) Rolls.pair(agents[i].player!!, agents[i + 1].player!!, rolls, i / 2) }
            else if (pve) game { agents.chunked(room).forEachIndexed { r, team -> Rolls.group(team.map { it.player!! }, rolls, r) } } // a room's own, as a round's
            game { for ((i, a) in agents.withIndex()) Rolls.with(a.player) { val b = (kitOf(i)?.takeIf { tasks[i].mixed } ?: if (rolls != null) drawn(tasks[i]) else drawn(tasks[i], draws)).let { if (Castle.owns(tasks[i])) it?.let(Castle::kit) else it }.also { builds[i] = it }
                val g = if (Boss.owns(tasks[i])) Boss.draw(tasks[i], params, draws).also { generals[i] = it; bossChamber(it, team(i)) } else null
                // its chamber's NPCs draw from the room's rolls from the tick the player comes in (none: the world's again)
                if (g != null && g.stage == null) Rolls.area(Boss.chamberAt(g, Boss.anchor(team(i), g)).getRegionIds(), a.player, each = true)
                platform.agent.Fixtures.setup(a.player!!, when {
                g != null -> Boss.fixture(g, Boss.anchor(team(i), g), params["account"] as? Boss.Account, own[i])
                champion -> b!!.fixture(Gallery.spot(stretch, place ?: 0))
                duelArena && inRing -> b!!.fixture(a.player!!.location)
                duelArena -> b!!.fixture(LOBBY.transform(i % 2, 2, 0))
                else -> InfernoRl.fixture(tasks[i], Caves.fixture(tasks[i], fixture(tasks[i], b, i, tasks.getOrElse(i xor 1) { tasks[i] }, anchor(tasks[i], i, pairs)), own[i], kitOf(i)), own[i], kitOf(i))
            }, arenaCharacter = arenaOnly); if (bossKit(tasks[i])) Duel.holdLevels(a.player!!, own[i][Boss.LOADOUT] != null) } }
            advance(2) // the fixtures' teleports and their equips land
            // lockstep: each login steps the world a wall time's ticks (its account load runs off the game thread, and a new
            // character's restore timer starts in the tick its login lands), so the restore clocks would vary from run to run:
            // set here as logins two ticks apart leave them, agent a of n at 2(n-a) ticks, the clocks the kernel gives its agents
            if (Lockstep.on && !rearm) game { for ((i, a) in agents.withIndex()) (a.player?.timers?.getTimer("skillrestore") as? core.game.system.timer.impl.SkillRestore)?.let { t ->
                for (k in t.ticksSinceLastRestore.indices) if (k != core.game.node.entity.skill.Skills.PRAYER && k != core.game.node.entity.skill.Skills.SUMMONING) t.ticksSinceLastRestore[k] = 2 * (agents.size - i) } }
            for (a in agents) seen[a.name] = a.log.last
            phase("fixture")
            val out = game {
                val eps = agents.mapIndexed { i, a -> Episodes.Episode(a.name, tasks[i], seed, gamma, guide, own[i]).also { episodes[a.name] = it; it.champion = champion; it.duelArena = duelArena; it.build = builds[i]; it.engage = engage; it.venge = venge; it.tank = tank; it.stack = stack; it.arms = arms; it.clicks = builds[i]?.clicks?.takeIf { c -> c > 0 }?.let { c -> DuelMacro.Budget(c, c, false) } ?: clicks; it.attackSpeed = attackSpeed; it.boltEffects = boltEffects; it.runeSaving = runeSaving; it.kit = if (tasks[i].mixed || Caves.owns(tasks[i]) || InfernoRl.owns(tasks[i])) kitOf(i) else null
                    if (!champion && !duelArena) it.anchor = generals[i]?.let { g -> Boss.anchor(team(i), g) } ?: anchor(tasks[i], i, pairs)
                    it.general = generals[i]; it.team = team(i); if (boss && room > 1) it.room = names.chunked(room)[i / room]
                    scripted?.get(i)?.let { sp -> it.scripted = sp; it.fighter = Rolls.with(a.player) { Scripted.kit(a.player!!, sp, builds[i]!!) } } } }
                if (champion) {
                    // the lobby's standing champion for its task: the scoreboard and duel_standings name it (Leaders)
                    val c = agents[0].player!!
                    c.setAttribute(CHAMPION, stretch) // a mixed-build run's champion stands for its kit
                    c.setAttribute(SPOT, place ?: 0)
                    args["ladder"]?.toString()?.let { c.setAttribute(LADDER, it) } ?: c.removeAttribute(LADDER)
                    args["tier"]?.toString()?.let { c.setAttribute(TIER, it) } ?: c.removeAttribute(TIER)
                    // a kit champion plays as "<label>@<kit>": its live rating is its play in that kit, apart from its other kits'
                    (args["label"]?.toString())?.let { c.setAttribute(platform.live.Fights.PLAYS, it + (kit?.let { k -> "@${k.name}" } ?: "")) }
                    say(c)
                }
                else pair(agents, eps)
                if (duelArena) for (i in agents.indices step 2)
                    content.minigame.duel.DuelSession.academyStart(agents[i].player!!, agents[i + 1].player!!, !inRing, *(kit ?: tasks[i].build!!).arenaRules)
                // labels: who plays each duellist this fight, said aloud (a checkpoint's name), over their heads
                (args["labels"] as? List<*>)?.forEachIndexed { i, l -> agents.getOrNull(i)?.player?.let { it.setAttribute(platform.live.Fights.PLAYS, "$l"); it.sendChat("$l".substringAfter('/')) } }
                agents.mapIndexed { i, a -> begin(eps[i], a) }
            }
            val info = { i: Int -> mapOf("player" to agents[i].name, "task" to tasks[i].name, "seed" to seed, "budget" to tasks[i].budget, "reset_ms" to (System.nanoTime() - start) / 1_000_000.0, "reset_phases_ms" to phases) +
                (episodes[agents[i].name]?.fighter?.let { mapOf("scripted" to it.info()) } ?: emptyMap()) +
                (if (tasks[i].mixed) mapOf("build" to builds[i]!!.info()) else emptyMap()) +
                (if (rolls != null) mapOf("rolls" to game { Rolls.counters(agents[i].player!!) }) else emptyMap()) }
            if (many == null) out[0] + mapOf("info" to info(0))
            else linkedMapOf("tick" to GameWorld.ticks, "agents" to out.mapIndexed { i, o -> o + mapOf("info" to info(i)) })
        }
        return if (Lockstep.on) Lockstep.exclusive(body) else body()
    }

    /** The fixture of [task] in [build] for the set's [i]th player, whose partner plays [partner]: a duel's pair stands
     *  side by side, the first on the anchor; a macro pair's sides where DuelMacro.start draws them. A cross-space pair
     *  stands as the click space's does, which the macro space's draw also holds: the only start a click policy knows. */
    private fun fixture(task: Episodes.Task, build: Duel.Build?, i: Int, partner: Episodes.Task, at: core.game.world.map.Location = anchor(task, i)) = if (Fog.owns(task)) Fog.fixture(build!!, i) else if (Sc.owns(task)) Sc.fixture(build!!, i) else if (Pit.owns(task)) Pit.fixture(build!!, i) else if (Castle.owns(task)) Castle.fixture(build!!, i) else if (ClanWarsRl.owns(task)) ClanWarsRl.fixture(build!!, i) else if (Bounty.owns(task)) Bounty.fixture(build!!, i) else if (Wild.owns(task)) Wild.fixture(build!!, i) else at.let { at -> build?.fixture(if (task.macro && partner.macro) DuelMacro.start(at, i) else at.transform(i % 2, 0, 0))
        ?: (task.fixture + mapOf("x" to at.x, "y" to at.y, "z" to at.z)) }

    /** Whether [task] is a duel fought in the fight zone, not in a minigame's or the open world's own place (Fist of
     *  Guthix's arena, Bounty Hunter's craters: the game's own, every pair in them). */
    private fun zoned(task: Episodes.Task) = task.build != null &&
        !(Fog.owns(task) || Bounty.owns(task) || Wild.owns(task) || Pit.owns(task) || Castle.owns(task) || ClanWarsRl.owns(task) || Sc.owns(task))

    /** Where the set's [i]th player's task is anchored: in a world started with the duel's play area, a duel pair fights
     *  in its own copy of the fight zone, the set's [pairs] + i / 2 (PlayArea.copy, made on first use; game thread); a
     *  boss fight in its own copy of the chamber (Boss.anchor: its general's, Graardor's unless drawn); else the task's anchor. */
    private fun anchor(task: Episodes.Task, i: Int, pairs: Int = 0): core.game.world.map.Location =
        if (task.build != null && !zoned(task)) task.anchor
        else if (task.build != null && Duel.PLAY_AREA in PlayArea.names) PlayArea.copy(Duel.PLAY_AREA, pairs + i / 2).at(task.anchor).also { Duel.zone(it) }
        else if (Boss.owns(task)) Boss.anchor(i, Boss.generals(task)[0])
        else task.anchor

    /** A drawn general's real chamber made again in a full world (one fight a world), where the reset's area did not:
     *  Graardor's is the boss tasks' anchor, the others' stand cleared (Boss.clearChamber). Copies are made by the reset. */
    private fun bossChamber(g: Boss.General, i: Int) { if (g !== Boss.GRAARDOR && !Boss.copies(g)) Boss.resetChamber(Boss.anchor(i, g), g) }

    /** The build a new episode of [task] fights in: the task's, or duel_mixed's draw (on the game thread, from [rng]: a
     *  reset's Seed.draws, a restart's the world's generator). */
    private fun drawn(task: Episodes.Task, rng: java.util.Random = core.tools.RandomFunction.RANDOM): Duel.Build? = if (task.mixed) Duel.draw(rng) else task.build

    /** [e]'s side of its fight with [op] ([o]'s player): its own build; the opponent's counted by that same build, but in duel_mixed by the opponent's own. */
    private fun side(p: core.game.node.entity.player.Player, op: core.game.node.entity.player.Player, e: Episodes.Episode, o: Episodes.Episode): Duel.Side {
        val own = e.fighter?.build ?: e.build!!
        if (e.attackSpeed > 0.0) p.setAttribute(platform.scaling.Scaling.ATTACK_SPEED, e.attackSpeed) else p.removeAttribute(platform.scaling.Scaling.ATTACK_SPEED)
        runes(p, e)
        Duel.fresh(p)
        return Duel.begin(p, op, own, if (e.task.mixed) o.fighter?.build ?: o.build!! else own, e.anchor).also { it.engage = e.engage; it.venge = e.venge; it.tank = e.tank; it.stack = e.stack; it.arms = e.arms; it.clicks = budget(p, e) }
    }

    /** [e]'s click budget for [p]'s new fight (0: none), a range's draw from its pair's rolls when it has them. */
    private fun budget(p: core.game.node.entity.player.Player, e: Episodes.Episode): Int = e.clicks?.let { c -> Rolls.with(p) { c.draw() } } ?: 0

    /** Starts the fights of a set's duel pairs (0-1, 2-3, ...), on the game thread. */
    private fun pair(agents: List<platform.agent.Agent>, eps: List<Episodes.Episode>) {
        if (eps.any { Pit.owns(it.task) || Castle.owns(it.task) || ClanWarsRl.owns(it.task) }) { round(agents.map { it.player!! }, eps); return }
        if (eps.any { Sc.owns(it.task) }) { scGame(agents.map { it.player!! }, eps); return }
        for (i in agents.indices) {
            if (eps[i].build == null) continue
            eps[i].side = side(agents[i].player!!, agents[i xor 1].player!!, eps[i], eps[i xor 1])
        }
        for (i in agents.indices step 2) if (Fog.owns(eps[i].task)) Fog.start(agents[i].player!!, agents[i + 1].player!!, eps[i], eps[i + 1])
        for (i in agents.indices step 2) if (Bounty.owns(eps[i].task)) Bounty.start(agents[i].player!!, agents[i + 1].player!!, eps[i], eps[i + 1])
        for (i in agents.indices step 2) if (Wild.owns(eps[i].task)) Wild.start(agents[i].player!!, agents[i + 1].player!!, eps[i], eps[i + 1], eps[i].side!!.build, eps[i + 1].side!!.build)
    }

    /** Starts a Fight Pit round of a set's players (game thread): each side made with its first focus, then the round. */
    private fun round(players: List<core.game.node.entity.player.Player>, eps: List<Episodes.Episode>) {
        val n = players.size
        for (i in players.indices) eps[i].side = side(players[i], players[Pit.first(i, n)], eps[i], eps[Pit.first(i, n)])
        if (Castle.owns(eps[0].task)) Castle.start(players, eps) else if (ClanWarsRl.owns(eps[0].task)) ClanWarsRl.start(players, eps) else Pit.start(players, eps)
    }

    /** Starts a Stealing Creation game of a set's players (game thread): each side made with its first focus, then the game. */
    private fun scGame(players: List<core.game.node.entity.player.Player>, eps: List<Episodes.Episode>) {
        val n = players.size
        for (i in players.indices) eps[i].side = side(players[i], players[Sc.first(i, n)], eps[i], eps[Sc.first(i, n)])
        Sc.start(players, eps, (eps[0].params["sc_ticks"] as? Int) ?: 0)
    }

    /** A person each champion has promised its next fight to, and until which tick. */
    private val nextFor = ConcurrentHashMap<String, Pair<core.game.node.entity.player.Player, Int>>()

    /** Where a champion waits: the Duel Arena's lobby, by the arenas' doors. */
    private val LOBBY = core.game.world.map.Location.create(3366, 3266, 0)

    /** What a champion says over its head: "[<Tier> ]<Kit> · <rating>" (Gallery.label). */
    fun label(champ: core.game.node.entity.player.Player): String =
        Gallery.label(champ.getAttribute<String?>(CHAMPION, null) ?: "", champ.getAttribute<String?>(LADDER, null), champ.getAttribute<String?>(TIER, null))

    private const val SAID = "rl:said"
    private fun say(champ: core.game.node.entity.player.Player) { champ.setAttribute(SAID, GameWorld.ticks); champ.sendChat(label(champ)) }

    /**
     * A name for the gallery's champion of [task] playing [label] at [place]: the first of Gallery.names(task, label)
     * that is free. One online already as this very champion (an arena that restarted) keeps its name; one online as
     * anyone else, or held by another episode, is taken; one whose account is not the environment's (a person's, of
     * that name: its password differs) is refused. Checked with the environment's password, which also makes the
     * account of a new name. The name returned is claimed in [claimed], which the caller releases: two resets in flight
     * at once (three arenas share the live wall) never pick one name, which kitted one character as two champions.
     */
    private fun galleryName(task: String, label: String, place: Int): String {
        for (n in Gallery.names(task, label)) {
            if (n in claimed) continue
            val on = Repository.getPlayerByName(n)
            if (on != null) {
                if (on.getAttribute<String?>(CHAMPION, null) == task && on.getAttribute<String?>(platform.live.Fights.PLAYS, null)?.substringBefore('@') == label && on.getAttribute(SPOT, -1) == place
                    && claimed.add(n)) return n
                continue
            }
            if (episodes.containsKey(n) || !claimed.add(n)) continue
            var free = false
            try {
                // a name still saving after its logout (an arena that restarted a moment ago) is still this champion's: its
                // save is waited for, or every quick restart renamed the champions (the gallery's names are stable by design)
                until(50) { n !in Repository.disconnectionQueue.pendingSaves }
                free = n !in Repository.disconnectionQueue.pendingSaves && account(n).first == core.auth.AuthResponse.Success
            } finally { if (!free) claimed.remove(n) }
            if (free) return n
        }
        throw ToolError("every gallery name is taken")
    }

    /** The gallery names a reset has picked and not yet stood (galleryName), each held from its pick to its reset's end. */
    private val claimed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * A player used Challenge on [champ] (a person who asked while it fought comes before anyone else): if it is the arena's champion and waiting, the duel starts at once under its
     * terms (friendly, under its build's arenaRules) and its episode's fight begins; true when handled. On the game thread.
     */
    @JvmStatic fun challenged(champ: core.game.node.entity.player.Player, challenger: core.game.node.entity.player.Player): Boolean {
        val e = episodes[champ.username.lowercase().replace(' ', '_')]?.takeIf { it.champion } ?: return false
        // the Duel Arena's bots may fight it, so it is never idle for long; a person who asked while it fought goes first
        // (held by the champion's name: its episode is made anew between fights)
        val key = e.player
        val held = nextFor[key]?.takeIf { (p, until) -> p.isActive && GameWorld.ticks < until }?.first
        if (held == null) nextFor.remove(key)
        if (e.side != null || e.done) {
            if (!challenger.isArtificial) {
                nextFor[key] = challenger to GameWorld.ticks + 250 // about a minute and a half at 400 ms
                challenger.sendMessage("${champ.username} is fighting; you are next. Challenge it again when it is back in the lobby.")
            }
            return true
        }
        if (held != null && held !== challenger) { if (!challenger.isArtificial) challenger.sendMessage("${champ.username} has promised its next fight to ${held.username}."); return true }
        nextFor.remove(key)
        if (challenger.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null || challenger.interfaceManager.isOpened) {
            challenger.sendMessage("Finish what you are doing first."); return true
        }
        // a person chooses whose kit: the champion's build, the task the ladder rates, or their own; it keeps its
        // next fight for them while they choose. A bot, a resident or a co-pilot fights in its own, as before.
        if (platform.live.Actor.of(challenger) == platform.live.Actor.PERSON) {
            nextFor[key] = challenger to GameWorld.ticks + CHOOSING
            val d = challenger.dialogueInterpreter
            d.actions.clear()
            d.sendOptions("Fight ${champ.username} (${label(champ)}) in which kit?", "Its kit: the task's stats, gear and supplies", "My own stats and gear")
            d.addAction { p, button -> chose(key, p, button == 2) }
            return true
        }
        fight(champ, challenger, e, kit = false)
        return true
    }

    /** How long a champion waits for a person's choice of kit, in ticks. */
    private const val CHOOSING = 50

    /** The champions waiting in the lobby or fighting (the Group Finder's matchmaking: content.system.groupfinder.Match). */
    fun champions(): List<core.game.node.entity.player.Player> =
        episodes.values.filter { it.champion }.mapNotNull { Agents.get(it.player)?.player?.takeIf { p -> p.isActive } }

    /** Whether [champ] is a champion free to fight [person] now: in the lobby, its next fight promised to nobody else. */
    fun freeFor(champ: core.game.node.entity.player.Player, person: core.game.node.entity.player.Player): Boolean {
        val e = episodes[champ.username.lowercase().replace(' ', '_')]?.takeIf { it.champion } ?: return false
        if (e.side != null || e.done) return false
        val held = nextFor[e.player]?.takeIf { (p, until) -> p.isActive && GameWorld.ticks < until }?.first
        return held == null || held === person
    }

    /** The Group Finder found [person] this champion: its next fight is theirs for [ticks] while they look at the match. */
    fun hold(champ: core.game.node.entity.player.Player, person: core.game.node.entity.player.Player, ticks: Int) {
        if (freeFor(champ, person)) nextFor[champ.username.lowercase().replace(' ', '_')] = person to GameWorld.ticks + ticks
    }

    /** Fight on a Group Finder match: the kit duel starts at once, as a challenge answered "Its kit" does (no duel window). */
    fun matched(champ: core.game.node.entity.player.Player, person: core.game.node.entity.player.Player): Boolean {
        val key = champ.username.lowercase().replace(' ', '_')
        val e = episodes[key]?.takeIf { it.champion } ?: return false
        if (!freeFor(champ, person)) { person.sendMessage("${champ.username} is no longer free: Find match again."); return false }
        if (person.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null || person.interfaceManager.isOpened) {
            person.sendMessage("Finish what you are doing first."); return false
        }
        nextFor.remove(key)
        fight(champ, person, e, kit = true)
        return true
    }

    /** Whether [champ] is a champion waiting in the lobby, its next fight promised to nobody: free to take a
     *  tournament's seat (platform.live.Tournaments). */
    fun idle(champ: core.game.node.entity.player.Player): Boolean {
        val e = episodes[champ.username.lowercase().replace(' ', '_')]?.takeIf { it.champion } ?: return false
        return e.side == null && !e.done && nextFor[e.player]?.takeIf { (p, until) -> p.isActive && GameWorld.ticks < until } == null
    }

    /** The kit [champ]'s challengers fight it in (its build; a wall tier's, the kit itself), null for no champion. */
    fun kitOf(champ: core.game.node.entity.player.Player): Duel.Build? =
        episodes[champ.username.lowercase().replace(' ', '_')]?.takeIf { it.champion }?.build?.let { b -> b.tierOf?.let { Duel.kit(it) } ?: b }

    /** A tournament's match of [champ] against [foe] (platform.live.Ladder's bracket match): the kit duel starts at once,
     *  as a challenge answered "Its kit" does; [record] false keeps [foe]'s side out of [People] (the scripted anchor's
     *  is no person's play); false when the champion is not [idle]. On the game thread. */
    fun house(champ: core.game.node.entity.player.Player, foe: core.game.node.entity.player.Player, record: Boolean = true): Boolean {
        if (!idle(champ)) return false
        val e = episodes[champ.username.lowercase().replace(' ', '_')]!!
        fight(champ, foe, e, kit = true, record = record)
        return true
    }

    /** A tournament's match of two champions (platform.live.Ladder's bracket match): the duel starts at once, each in its
     *  own kit and played by its own policy, as two challenges at once; false when either is not [idle]. On the game thread. */
    fun houses(a: core.game.node.entity.player.Player, b: core.game.node.entity.player.Player): Boolean {
        if (!idle(a) || !idle(b)) return false
        val ea = episodes[a.username.lowercase().replace(' ', '_')]!!; val eb = episodes[b.username.lowercase().replace(' ', '_')]!!
        val ka = ea.build!!; val kb = eb.build!!
        content.minigame.duel.DuelSession.academyStart(b, a, *ka.arenaRules)
        ea.side = Duel.begin(a, b, ka, kb).also { it.clicks = budget(a, ea) }
        eb.side = Duel.begin(b, a, kb, ka).also { it.clicks = budget(b, eb) }
        return true
    }

    /** A person answered the choice of kit: the duel starts if the champion named [key] is still free for them. */
    private fun chose(key: String, person: core.game.node.entity.player.Player, kit: Boolean) {
        val e = episodes[key]?.takeIf { it.champion }
        val champ = Agents.get(key)?.player
        val held = nextFor[key]?.takeIf { (p, until) -> p.isActive && GameWorld.ticks < until }?.first
        if (e == null || champ == null || e.side != null || e.done || (held != null && held !== person)) {
            person.sendMessage("The champion is no longer free: challenge it again when it is back in the lobby."); return
        }
        nextFor.remove(key)
        if (person.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null || person.interfaceManager.isOpened) {
            person.sendMessage("Finish what you are doing first."); return
        }
        fight(champ, person, e, kit)
    }

    /** The champion's duel with [challenger] starts at once, under its build's arenaRules; [kit]: the challenger fights in that build ([Seat]). */
    private fun fight(champ: core.game.node.entity.player.Player, challenger: core.game.node.entity.player.Player, e: Episodes.Episode, kit: Boolean, record: Boolean = true) {
        val b = e.build!!
        val theirs = b.tierOf?.let { Duel.kit(it) } ?: b // a wall tier's challenger takes the kit itself, not the tier's
        if (kit) { Seat.take(challenger, theirs); challenger.lock(2) } // locked as the game's own accept does, until the duel takes them in
        try { content.minigame.duel.DuelSession.academyStart(challenger, champ, *b.arenaRules) }
        catch (t: Throwable) { Seat.leave(challenger); throw t } // no duel: the kit never leaves the lobby
        e.side = Duel.begin(champ, challenger, b, if (kit) theirs else Duel.own(b)).also { it.clicks = budget(champ, e) } // in its own gear the challenger is none of the builds
        Duel.challenger(challenger, champ)
        // a person in its kit has their own side recorded every tick in the macro space, for RL (People)
        if (kit && record) People.start(challenger, champ, b, e.task, mapOf("plays" to champ.getAttribute<String?>(platform.live.Fights.PLAYS, null),
            "ladder" to champ.getAttribute<String?>(LADDER, null)))
        challenger.sendMessage("${champ.username} accepts: a friendly duel, ${styles(b)}, no stakes" + if (kit) ", in its kit: yours comes back when the duel ends." else ".")
    }

    /** env_seat: a boss episode for a player of the world where they stand, in their own kit; or `end`, its fight so far. */
    private fun seat(args: Map<String, Any?>): Map<String, Any?> {
        val name = args["player"]?.toString()?.lowercase()?.replace(' ', '_') ?: throw ToolError("env_seat needs a player")
        val a = Agents.get(name)?.takeIf { it.player != null } ?: throw ToolError("$name is not online")
        val now = episodes[name]
        if (args["end"] != true) platform.agent.Fights.refused(name)?.let { throw ToolError(it) }
        args["where"]?.toString()?.trim()?.lowercase()?.let { w ->
            if (Caves.named(w)) return game { Caves.where(a.player) } // the Fight Cave: its entrance in the TzHaar city
            val all = Boss.generals(Episodes.task(args["task"]?.toString() ?: Boss.PVM1_TASK))
            val g = all.firstOrNull { w == it.key || it.title.lowercase().contains(w) || w.contains(it.key) }
                ?: throw ToolError("env_seat where: one of ${all.joinToString { it.title }}")
            // a team's fight is an instance its players go down into together: no walk in, inside once the player is in one
            // the leave head's way out as the character stands, before the walk in (the chamber's own teleport rule is asked at the seat)
            fun way(): Map<String, Any?> = a.player?.let { p -> WayOut.all(p).firstOrNull()?.let { mapOf("way_out" to it.what) } ?: mapOf("way_out" to WayOut.NONE, "has" to WayOut.has(p)) } ?: emptyMap()
            g.stage?.let { st -> return game { st.outside.let { o -> mapOf("general" to g.key, "x" to o.x, "y" to o.y, "z" to o.z, "inside" to (a.player?.let { st.instance(it) != null } == true), "door" to null) + way() } } }
            return game {
                // a God Wars chamber's door (its god's killcount opens it; the planner has no crossing for it): the one near the start
                val door = (-12..12).asSequence().flatMap { dx -> (-12..12).asSequence().map { dy -> core.game.world.map.RegionManager.getObject(g.start.transform(dx, dy, 0)) } }
                    .firstOrNull { it != null && it.id in 26425..26428 }
                mapOf("general" to g.key, "x" to g.start.x, "y" to g.start.y, "z" to g.start.z, "inside" to (a.player?.let { Boss.inChamber(it, g) } == true),
                    "door" to door?.let { d -> mapOf("name" to d.name, "option" to d.definition.options.firstOrNull { it != null }, "x" to d.location.x, "y" to d.location.y, "z" to d.location.z) }) + way()
            }
        }
        if (args["end"] == true) {
            val e = now?.takeIf { it.seat } ?: throw ToolError("$name is not seated")
            return game { val p = a.player; val fight = summary(e, p); unseat(e, p); mapOf("ended" to true, "fight" to fight) }
        }
        if (now != null && !now.done) throw ToolError("$name is in an episode already" + if (now.seat) " (a seat: end it first)" else "")
        val task = Episodes.task(args["task"]?.toString() ?: Boss.PVM1_TASK)
        if (Caves.owns(task)) return caveSeat(name, a, task)
        if (task.build != null) return duelSeat(name, a, task, args["opponent"]?.toString())
        if (!Boss.owns(task)) throw ToolError("env_seat: a boss task (${Boss.PVM1_TASK}, ${Boss.PVM_TASK}, ${Boss.GWD_TASK}, ...)")
        val want = args["general"]?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val (r, err) = game<Pair<Map<String, Any?>?, String?>> {
            val p = a.player ?: return@game null to "$name went offline"
            val g = Boss.chamberOf(p, task) ?: return@game null to (if (Boss.generals(task).any { it.stage != null }) "go into the fight with your team first (${Boss.generals(task).joinToString { it.title }})"
                else "stand in a boss's chamber first (${Boss.generals(task).joinToString { it.title }})")
            if (want != null && want != g.key && !g.title.lowercase().contains(want) && !want.contains(g.key)) return@game null to "you stand in ${g.title}'s chamber, not $want's"
            val kit = Boss.own(p)
            Boss.unsafe(p, kit)?.let { return@game null to "not seated: $it" }
            // boss_trip's policy fights without a familiar; a team's fight has no trips: it ends with its kill
            val e = Episodes.Episode(name, task, 0L, 0.99, null, if (args["trip"] == false || g.stage != null) emptyMap() else mapOf("trip" to true, "familiar" to "none"))
            e.seat = true; e.general = g; e.anchor = Boss.anchorOf(p, g); e.bossKit = kit
            Boss.seat(p)
            episodes[name] = e
            val first = begin(e, a)
            // the leave head's way out, as the character stands (Boss.wayOut): what it would take, or none (the head shut)
            val way = Boss.wayOut(e)?.let { mapOf("way_out" to it) } ?: emptyMap()
            Pair(first + mapOf("info" to mapOf("seat" to true, "general" to g.key, "kit" to e.bossKit!!.text, "trip" to Boss.trip(e)) + way), null)
        }
        return r ?: throw ToolError(err!!)
    }

    /**
     * A duel seat: a player of the world or a bot, online through this layer, fighting [opponent] where both stand,
     * each in their own gear as it stands (Duel.read: no kit, no fixture, nothing reset), in a duel_macro task's space, so a
     * policy trained on the wide gear draw drives them as they are (the seat server's bots). Stepped as a boss seat is:
     * once a tick on a real-time world ([paced]), the click on the tick after the observation it was chosen on. The
     * place's own rules hold (a Duel Arena session, a minigame's fight); a death is the game's own and ends the episode.
     */
    private fun duelSeat(name: String, a: platform.agent.Agent, task: Episodes.Task, opponent: String?): Map<String, Any?> {
        if (!task.macro || task.space != "duel_macro") throw ToolError("env_seat: a duel seat plays a duel_macro task (duel_macro_mixed), not ${task.name}")
        val them = opponent?.lowercase()?.replace(' ', '_') ?: throw ToolError("env_seat: a duel seat needs its opponent")
        val (r, err) = game<Pair<Map<String, Any?>?, String?>> {
            val p = a.player ?: return@game null to "$name went offline"
            val o = Repository.getPlayerByName(them)?.takeIf { it.isActive && it !== p } ?: return@game null to "$them is not online"
            val b = Duel.read(p)
            val e = Episodes.Episode(name, task, 0L, 0.99, null)
            e.seat = true; e.build = b; e.anchor = p.location; e.arms = true
            // a seat roams (Duel.ROAM): its fight zone is about where it stands now, not where it began; its arms open
            e.side = Duel.begin(p, o, b, Duel.read(o), p.location, roam = true).also { it.arms = true }
            episodes[name] = e
            Pair(begin(e, a) + mapOf("info" to mapOf("seat" to true, "opponent" to o.username, "kit" to DuelMacro.kit(b))), null)
        }
        return r ?: throw ToolError(err!!)
    }

    /**
     * A Fight Cave seat: a player of the world fighting in a cave of their own, its run as it stands (the wave they
     * are on, their own kit, nothing reset), stepped by a pvm_survival policy as a boss seat is: once a tick on a real-time
     * world ([paced]). Their death is the game's own (the cave puts them out, keeping their kit; Caves.intercept leaves
     * a seat's alone); the episode ends with it, with Jad's death, with their leaving the cave or at the task's budget.
     */
    private fun caveSeat(name: String, a: platform.agent.Agent, task: Episodes.Task): Map<String, Any?> {
        val (r, err) = game<Pair<Map<String, Any?>?, String?>> {
            val p = a.player ?: return@game null to "$name went offline"
            Caves.refusal(p, task)?.let { return@game null to "not seated: $it" }
            val e = Episodes.Episode(name, task, 0L, 0.99, null, emptyMap())
            e.seat = true; e.anchor = task.anchor
            episodes[name] = e
            val first = begin(e, a)
            Pair(first + mapOf("info" to mapOf("seat" to true, "general" to "fight_cave", "wave" to p.getAttribute("fc_wave", 0) + 1)), null)
        }
        return r ?: throw ToolError(err!!)
    }

    /** A seat's fight so far, in its settle's info.fight terms. */
    private fun summary(e: Episodes.Episode, p: core.game.node.entity.player.Player?): Map<String, Any?> = e.side?.let { s -> mapOf("steps" to e.steps, "dealt" to s.dealtTotal, "taken" to s.takenTotal,
        "won" to (p != null && Duel.partner(p)?.let { Duel.dead(it) } == true), "died" to (p != null && Duel.dead(p))) } ?: if (Caves.owns(e.task)) Caves.summary(e, p) else if (InfernoRl.owns(e.task)) InfernoRl.summary(e, p) else Boss.summary(e, p)

    /** A seat's end (game thread): its fight attributes off the player, its episode gone; nothing else of theirs is touched. */
    private fun unseat(e: Episodes.Episode, p: core.game.node.entity.player.Player?) {
        if (e.side != null) p?.let { me -> Duel.partner(me)?.takeIf { episodes[it.username.lowercase().replace(' ', '_')]?.seat != true }?.let { Duel.release(it) }; Duel.release(me) }
        else p?.let { Boss.release(it) }
        episodes.remove(e.player, e)
    }

    /** An episode's first observation, its counters taken from where the player stands now; on the game thread. */
    private fun begin(e: Episodes.Episode, a: platform.agent.Agent, stepTicks: Int = 0): Map<String, Any?> {
        val p = a.player!!
        if (e.task.build != null && e.side == null) return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + waiting(e.task)
        e.seen = a.log.last
        e.carried = p.inventory.toArray().sumOf { it?.amount ?: 0 }
        e.potential = Episodes.potential(p, e)
        if (Boss.owns(e.task)) return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Boss.begin(e, p, stepTicks)
        if (Caves.owns(e.task) || InfernoRl.owns(e.task)) {
            // the set's own dials (env_reset attack_speed, bolt_effects), as a boss fight's attack speed (Boss.begin)
            if (e.attackSpeed > 0.0) p.setAttribute(platform.scaling.Scaling.ATTACK_SPEED, e.attackSpeed) else p.removeAttribute(platform.scaling.Scaling.ATTACK_SPEED)
            bolts(p, e)
            return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + if (Caves.owns(e.task)) Caves.begin(e, p, stepTicks) else InfernoRl.begin(e, p, stepTicks)
        }
        if (Fog.owns(e.task)) return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Fog.begin(e, p)
        if (Bounty.owns(e.task)) e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Bounty.begin(e, p, s) }
        if (Pit.owns(e.task)) e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Pit.begin(e, p, s) }
        if (Castle.owns(e.task)) e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Castle.begin(e, p, s) }
        if (ClanWarsRl.owns(e.task)) e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + ClanWarsRl.begin(e, p, s) }
        if (Sc.owns(e.task)) e.side?.let { return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Sc.begin(e, p) }
        if (Wild.owns(e.task)) e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + Wild.begin(e, p, s) }
        e.side?.let { s -> return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + duelArrays(e, p, s, stepTicks) }
        e.tables = Space.tables(p)
        return linkedMapOf("tick" to GameWorld.ticks, "obs" to Space.observe(p, e, e.tables, DoubleArray(6), stepTicks), "mask" to Space.masks(p, e.tables),
            "privileged" to Space.privileged(p, e, e.tables))
    }

    /**
     * A shared world's reset of one agent (a batched step's null act): its character starts its task over in the world as
     * it is, in place, on the game thread and with no tick of its own. What it was doing stops, its skills go back to a new
     * character's with the task's fixture on top, its items to the fixture's, and it is put at the task's start, which
     * lands in the step's ticks. Nothing else moves: the clock, the tick counter, the generators, the other agents and the
     * task's area (a tree it felled stays felled, a cow it hurt stays hurt) go on as they are, so one agent's reset never
     * moves another's world. The set's seed stays the episode's seed: one world has one generator.
     */
    private fun restart(a: platform.agent.Agent, p: core.game.node.entity.player.Player, old: Episodes.Episode, i: Int, partner: Episodes.Task): Episodes.Episode =
        Rolls.with(p) { restart0(a, p, old, i, partner) } // its draws (build, start tile, a scripted side's kit) from its pair's own rolls, when it has them

    private fun restart0(a: platform.agent.Agent, p: core.game.node.entity.player.Player, old: Episodes.Episode, i: Int, partner: Episodes.Task): Episodes.Episode {
        if (Fog.owns(old.task)) Fog.clear(p) // a match not yet over ends before the next starts
        if (Pit.owns(old.task)) Pit.clear(p)
        if (Castle.owns(old.task)) Castle.clear(p)
        if (ClanWarsRl.owns(old.task)) ClanWarsRl.clear(p)
        if (Sc.owns(old.task)) Sc.clear(p)
        if (old.task.build != null) Duel.clear(p)
        // a boss fight's next general (boss_gwd draws one), whose chamber (its copy's) starts over with it
        val g = if (Boss.owns(old.task)) Boss.draw(old.task, old.params) else null
        val room = (old.params["room"] as? Int) ?: 1 // a room's agent rejoins its fight as it stands: the chamber is the room's, not its own
        val at = g?.let { Boss.anchor(old.team, it) }
        // a team fight won goes on into the next on what the standing player has left: out of the one, nothing refilled
        if (old.params["carry"] == true && old.fight?.won == true) {
            Team.clear(p)
            p.properties.combatPulse.stop(); p.pulseManager.clear(); p.walkingQueue.reset(); p.impactHandler.impactQueue.clear()
            return Episodes.Episode(a.name, old.task, old.seed, old.gamma, old.guide, old.params).also { e ->
                e.attackSpeed = old.attackSpeed; e.boltEffects = old.boltEffects; e.runeSaving = old.runeSaving; e.anchor = at!!; e.general = g; e.team = old.team; e.room = old.room; e.wonFight = old.fight }
        }
        if (g != null) { Boss.clear(p); if (room == 1) Boss.resetChamber(at!!, g) }
        p.pulseManager.clear()
        p.walkingQueue.reset()
        p.properties.combatPulse.stop()
        p.impactHandler.impactQueue.clear()
        if (Caves.owns(old.task) || InfernoRl.owns(old.task)) p.setAttribute(Caves.RESTART, GameWorld.ticks)
        p.interfaceManager.closeChatbox(); p.dialogueInterpreter.close(); p.interfaceManager.close()
        for (i in core.game.node.entity.skill.Skills.SKILL_NAME.indices) p.skills.setStaticLevel(i, if (i == core.game.node.entity.skill.Skills.HITPOINTS) 10 else 1)
        p.fullRestore()
        p.settings.setRunToggled(false)
        val b = (old.kit.takeIf { old.task.mixed } ?: drawn(old.task)).let { if (Castle.owns(old.task)) it?.let(Castle::kit) else it }
        platform.agent.Fixtures.setup(p, if (g != null) Boss.fixture(g, Boss.place(p, at!!), old.params["account"] as? Boss.Account, old.params) else InfernoRl.fixture(old.task, Caves.fixture(old.task, fixture(old.task, b, i, partner, if (old.champion || old.duelArena) anchor(old.task, i) else old.anchor), old.params, old.kit), old.params, old.kit), arenaCharacter = !platform.agent.Fixtures.enabled)
        p.removeAttribute(PlayArea.LEFT)
        return Episodes.Episode(a.name, old.task, old.seed, old.gamma, old.guide, old.params).also { e ->
            e.build = b; e.engage = old.engage; e.venge = old.venge; e.tank = old.tank; e.stack = old.stack; e.arms = old.arms; e.clicks = old.clicks; e.attackSpeed = old.attackSpeed; e.boltEffects = old.boltEffects; e.runeSaving = old.runeSaving; e.anchor = at ?: old.anchor; e.kit = old.kit; e.general = g; e.team = old.team; e.room = old.room
            old.scripted?.let { sp -> e.scripted = sp; e.fighter = Scripted.kit(p, sp, b!!) } // a new draw each episode
        }
    }

    private val SKILL = core.game.node.entity.skill.Skills.SKILL_NAME.withIndex().associate { (i, n) -> n to i }

    /** env_step with `act`: the policy's click, the step's ticks, and what they paid. Lockstep or real time alike. */
    private fun act(name: String, act: List<Int>, ticks: Int, delay: Int): Map<String, Any?> {
        val e = episodes[name] ?: throw ToolError("$name has no episode: env_reset first")
        if (e.done) throw ToolError("$name's episode has ended: env_reset")
        if (e.task.build != null && !e.champion && !e.seat) throw ToolError("$name is in a duel: its pair steps together (env_step's players and acts)")
        val a = Agents.get(name)?.takeIf { it.player != null } ?: throw ToolError("$name is not online: env_reset")
        if (!Lockstep.on && (e.champion && e.side != null || e.seat)) return paced(e, a, act)
        if (e.clicks != null && (ticks != 1 || delay != 0)) throw ToolError("clicks: steps of one tick and no delay (a budget is a tick's)")
        val body = {
            advance(delay)
            val did = game { a.player?.let { p -> if (Caves.owns(e.task)) Caves.act(a, p, e, act) else if (InfernoRl.owns(e.task)) InfernoRl.act(a, p, e, act) else if (Boss.owns(e.task)) e.fight?.let { Boss.act(a, p, it, act, Boss.layout(e.task.space)) } ?: "no fight" else if (e.task.build != null) e.side?.let { duelAct(e, a, p, it, act) } ?: "waiting" else Space.act(a, p, e.tables, act) } ?: "offline" }
            advance(ticks)
            game { a.player?.let { p -> e.side?.let { Duel.stepEnd(p, it) } }; settle(e, a, delay + ticks, did) }
        }
        return if (Lockstep.on) Lockstep.exclusive(body) else body()
    }

    /**
     * A champion's step in a fight on a real-time world, in one game-thread job: the end of its last step ([Duel.stepEnd],
     * a tick after that click went in), what the step paid and the fight as it stands ([settle]), then this click. The
     * policy answers within the tick, so it steps every tick and its click goes in on the tick after the observation it
     * was chosen on: one tick of reaction, as a run trains at delay 1 (rs_rl.latency; info.paced tells the arena not to
     * add its own). The lockstep form (a job for the click, a tick, a job for the observation) left a champion on the live
     * world (400 ms) stepping on 54% of the ticks, its clicks two to three ticks after what it saw. The job
     * runs at the tick's end (Agents.atTickEnd), where a lockstep step reads and clicks, so the observation is the one
     * training saw: the agent layer's mid-tick slot read every swing a tick early. The duel champion's and
     * the boss seat's steps (env_seat, fight()) both come here.
     */
    internal fun paced(e: Episodes.Episode, a: platform.agent.Agent, act: List<Int>): Map<String, Any?> {
        // late: the step came after the tick end it was meant for (the policy's answer outran the rest of the tick). Waiting
        // for the next tick end landed its click a tick late and skipped a tick's observation: 3% of a 100 ms seat's steps,
        // which cost u477 0.06 of its Jad kills in lockstep with the same misses. At the next tick's start,
        // before its packets and pulses, the world is as that tick end left it: the same observation, the click in time.
        val late = !Lockstep.on && e.pacedAt != 0 && GameWorld.ticks > e.pacedAt
        val step = { pacedStep(e, a, act, late) }
        return if (late) platform.agent.Agents.atTickStart(step).get(30, java.util.concurrent.TimeUnit.SECONDS) else tickEnd(step)
    }

    private fun pacedStep(e: Episodes.Episode, a: platform.agent.Agent, act: List<Int>, late: Boolean): Map<String, Any?> {
        val p = a.player; val s = e.side
        // a seat hands the character back the moment its person takes it: a co-pilot session paused by their click or
        // move, or the character gone (a logout)
        val taken = if (!e.seat) null else if (p == null) "logged out"
            else if (platform.agent.Copilot.session(e.player)?.state == "paused") "the player took control" else null
        if (taken != null) {
            val fight = summary(e, p) + ("ended" to taken)
            unseat(e, p); e.done = true
            return linkedMapOf<String, Any?>("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false,
                "info" to mapOf("did" to "nothing", "fight" to fight, "success" to ((fight["kills"] as? Int ?: 0) > 0)))
        }
        if (p != null && s != null) Duel.stepEnd(p, s)
        val r = settle(e, a, if (e.pacedAt == 0) 1 else maxOf(1, GameWorld.ticks - e.pacedAt), e.pacedDid)
        @Suppress("UNCHECKED_CAST") (r["info"] as? MutableMap<String, Any?>)?.let { it["paced"] = true; if (late) it["late"] = true }
        e.pacedAt = GameWorld.ticks
        val f = e.fight
        e.pacedDid = if (e.done || p == null) "the fight is over" else if (e.seat && platform.agent.Fights.fetching(e.player)) "picking up a rare drop" else if (s != null) duelAct(e, a, p, s, act)
            else if (Caves.owns(e.task)) Caves.act(a, p, e, act)
            else if (InfernoRl.owns(e.task)) InfernoRl.act(a, p, e, act)
            else if (f != null) Boss.act(a, p, f, act, Boss.layout(e.task.space)) else "the fight is over"
        return r
    }

    /**
     * A batched step for a shared world's agents (env_reset's `players`): every agent's click lands in one game-thread
     * pass, in [names]' order, after `delay` ticks; the world advances `ticks` once; every agent's result comes back, in
     * the same order. A null act starts that agent's episode over in place ([restart]); its result is its new episode's
     * first observation after the step's ticks (reward 0, info.reset): the vector env's next-step autoreset.
     */
    private fun acts(names: List<String>, acts: List<List<Int>?>, ticks: Int, delay: Int): List<Map<String, Any?>> {
        if (names.size != acts.size) throw ToolError("acts: one per player (null starts that player's episode over)")
        if (names.toSet().size != names.size) throw ToolError("players: distinct names")
        val agents = names.map { n -> Agents.get(n)?.takeIf { it.player != null } ?: throw ToolError("$n is not online: env_reset") }
        val eps = names.mapIndexed { i, n ->
            val e = episodes[n] ?: throw ToolError("$n has no episode: env_reset first")
            if (e.done && acts[i] != null) throw ToolError("$n's episode has ended: its act null starts it over")
            e
        }
        if (eps.map { it.task.build != null }.toSet().size > 1) throw ToolError("a batched step's players are all duellists or none")
        if (eps.any { it.clicks != null } && (ticks != 1 || delay != 0)) throw ToolError("clicks: steps of one tick and no delay (a budget is a tick's)")
        val sc = eps.any { Sc.owns(it.task) }
        val pit = sc || eps.any { Pit.owns(it.task) || Castle.owns(it.task) || ClanWarsRl.owns(it.task) } // a group's sides start over together, as a Fight Pit round's
        if (pit && acts.any { it == null } && acts.any { it != null }) throw ToolError("a Fight Pit round, a Castle Wars or a Stealing Creation game starts over together: every act null, or none")
        for (i in names.indices) if (!pit && eps[i].side != null && (i xor 1 >= names.size || (acts[i] == null) != (acts[i xor 1] == null)))
            throw ToolError("a duel's pair starts over together: ${names[i]} and its partner both null, or neither")
        if (!Lockstep.on && eps.all { it.duelArena } && acts.none { it == null } && ticks == 1 && delay == 0) return pacedPairs(agents, eps, acts.map { it!! })
        // a set's sides (its duels, rounds and team games) step paced too; their starting over together stays the batched form's
        if (!Lockstep.on && eps.all { !it.duelArena && it.fighter == null && (it.side != null || it.task.build == null) } &&
            (acts.none { it == null } || eps.all { it.side == null } && !pit) && ticks == 1 && delay == 0) return pacedFights(names, agents, eps, acts)
        val body = {
            advance(delay)
            val did = game {
                val out = names.indices.map { i ->
                    val a = agents[i]; val p = a.player ?: return@map "offline"
                    val v = acts[i]
                    if (v == null) { episodes[names[i]] = restart(a, p, eps[i], i, eps.getOrElse(i xor 1) { eps[i] }.task); "reset" }
                    else eps[i].fighter?.let { f -> Duel.partner(p)?.let { Rolls.with(p) { Scripted.act(f, it) } } ?: "no opponent" } // its act is ignored
                        ?: eps[i].side?.let { duelAct(eps[i], a, p, it, v) } ?: eps[i].fight?.let { Boss.act(a, p, it, v, Boss.layout(eps[i].task.space)) } ?: Caves.fight(eps[i])?.let { Caves.act(a, p, eps[i], v) } ?: InfernoRl.fight(eps[i])?.let { InfernoRl.act(a, p, eps[i], v) } ?: Space.act(a, p, eps[i].tables, v)
                }
                // a restarted round's or pair's new fight, once every fixture is on
                if (pit && acts.all { it == null }) (if (sc) ::scGame else ::round)(agents.map { it.player!! }, names.map { episodes[it]!! })
                for (i in names.indices) {
                    if (pit || eps[i].task.build == null || acts[i] != null) continue
                    val p = agents[i].player ?: continue; val o = agents[i xor 1].player ?: continue
                    episodes[names[i]]!!.let { it.side = side(p, o, it, episodes[names[i xor 1]]!!) }
                    if (Fog.owns(eps[i].task) && i % 2 == 0) Fog.start(p, o, episodes[names[i]]!!, episodes[names[i + 1]]!!)
                    if (Bounty.owns(eps[i].task) && i % 2 == 0) Bounty.start(p, o, episodes[names[i]]!!, episodes[names[i + 1]]!!)
                    if (Wild.owns(eps[i].task) && i % 2 == 1) episodes[names[i - 1]]!!.let { ea -> episodes[names[i]]!!.let { eb -> Wild.start(o, p, ea, eb, ea.side!!.build, eb.side!!.build) } }
                }
                out
            }
            advance(ticks)
            game {
                // every side's step end before any side's outcome: a kill there ends both sides of its pair on this step
                for (i in names.indices) if (acts[i] != null) agents[i].player?.let { p -> eps[i].side?.let { Duel.stepEnd(p, it) } }
                names.indices.map { i ->
                    val a = agents[i]
                    if (acts[i] != null || a.player == null) settle(eps[i], a, delay + ticks, did[i])
                    else begin(episodes[names[i]]!!, a, delay + ticks) + mapOf("reward" to 0.0, "terminated" to false, "truncated" to false,
                        "info" to mapOf("did" to "reset", "reset" to true, "success" to false, "steps" to 0, "ticks" to 0, "return" to 0.0, "events" to emptyList<String>()))
                }
            }
        }
        return if (Lockstep.on) Lockstep.exclusive(body) else body()
    }

    /**
     * A Duel Arena pair's batched step on a real-time world (the arena's matches: env_reset duel_arena), paced as a
     * champion's ([paced]) in one tick-end job: every side's step end, then what the step paid each side and the fight as
     * it stands, then every side's click, which goes in on the next tick. The arena answers within the tick, so a match
     * steps every tick with one tick of reaction, as its checkpoints trained (info.paced tells the arena not to add its
     * own). The two-job form (a job for the clicks, a tick waited, a job for the observations) left the live world's
     * matches stepping on 54% of the ticks (21 matches, 1.85 ticks a step), each click two to three ticks
     * after what it was chosen on, the observations read in the agent layer's mid-tick slot.
     */
    internal fun pacedPairs(agents: List<platform.agent.Agent>, eps: List<Episodes.Episode>, acts: List<List<Int>>): List<Map<String, Any?>> = tickEnd {
        for (i in eps.indices) agents[i].player?.let { p -> eps[i].side?.let { Duel.stepEnd(p, it) } }
        val out = eps.indices.map { i ->
            val e = eps[i]
            settle(e, agents[i], if (e.pacedAt == 0) 1 else maxOf(1, GameWorld.ticks - e.pacedAt), e.pacedDid).also {
                @Suppress("UNCHECKED_CAST") (it["info"] as? MutableMap<String, Any?>)?.put("paced", true)
            }
        }
        for (i in eps.indices) {
            val e = eps[i]; val p = agents[i].player; val s = e.side
            e.pacedAt = GameWorld.ticks
            e.pacedDid = if (e.done || p == null || s == null) "the fight is over" else duelAct(e, agents[i], p, s, acts[i])
        }
        out
    }

    /**
     * A real-time world's batched step for a set's fights (the bosses, the caves, Zuk; the duels, rounds and team games, each
     * side's step ended as a duel's is, Duel.stepEnd: a Bench bot's run on the engine, rs_rl.confirm), stepped as a lockstep
     * world steps them: every click goes in at a tick's start, before its packets and
     * pulses, where the world stands as the last tick's end left it (the observation the click was chosen on), and the
     * step's result is read at that same tick's end. A caller that answers between two ticks steps every tick with no tick
     * of reaction, as the Bench's kernel and a lockstep world play the fight; a step that comes after a tick has started
     * goes in at the next, its info's ticks counting both. A null act starts that agent's episode over at the tick's start
     * (a team's fallen seat coming back in), its result its new episode's first observation. The two-job form (a job for the clicks, a tick waited, a job for
     * the results) stepped a Bench bot every second tick on the 100 ms dev world, each click a tick or two after the
     * observation it answered: Zuk's glyph moved two tiles a step and every Claude bot died to his first blasts.
     */
    internal fun pacedFights(names: List<String>, agents: List<platform.agent.Agent>, eps: List<Episodes.Episode>, acts: List<List<Int>?>): List<Map<String, Any?>> =
        platform.agent.Agents.atTickStart {
            val did = eps.indices.map { i ->
                val e = eps[i]; val a = agents[i]; val p = a.player ?: return@map "offline"; val v = acts[i]
                if (v == null) { episodes[names[i]] = restart(a, p, e, i, e.task); return@map "reset" } // a team's fallen seat comes back in
                e.side?.let { duelAct(e, a, p, it, v) } ?: e.fight?.let { Boss.act(a, p, it, v, Boss.layout(e.task.space)) } ?: Caves.fight(e)?.let { Caves.act(a, p, e, v) }
                    ?: InfernoRl.fight(e)?.let { InfernoRl.act(a, p, e, v) } ?: Space.act(a, p, e.tables, v)
            }
            platform.agent.Agents.atTickEnd {
                for (i in eps.indices) if (acts[i] != null) agents[i].player?.let { p -> eps[i].side?.let { Duel.stepEnd(p, it) } }
                eps.indices.map { i ->
                    val e = if (acts[i] == null) episodes[names[i]] ?: eps[i] else eps[i]
                    (if (acts[i] == null && agents[i].player != null) begin(e, agents[i], 1) + mapOf("reward" to 0.0, "terminated" to false, "truncated" to false,
                        "info" to mutableMapOf<String, Any?>("did" to "reset", "reset" to true, "success" to false, "steps" to 0, "ticks" to 0, "return" to 0.0, "events" to emptyList<String>()))
                    else settle(e, agents[i], if (e.pacedAt == 0) 1 else maxOf(1, GameWorld.ticks - e.pacedAt), did[i])).also {
                        e.pacedAt = GameWorld.ticks
                        @Suppress("UNCHECKED_CAST") (it["info"] as? MutableMap<String, Any?>)?.put("paced", true)
                    }
                }
            }
        }.get(30, java.util.concurrent.TimeUnit.SECONDS).get(30, java.util.concurrent.TimeUnit.SECONDS)

    private fun settle(e: Episodes.Episode, a: platform.agent.Agent, stepTicks: Int, did: String): Map<String, Any?> {
        val p = a.player
        val events = a.log.since(e.seen); e.seen = a.log.last
        val xp = DoubleArray(core.game.node.entity.skill.Skills.SKILL_NAME.size)
        var dealt = 0; var taken = 0; var died = false
        val kills = ArrayList<String>()
        for (ev in events) when (ev.kind) {
            "xp" -> SKILL[ev.data["skill"]]?.let { xp[it] += (ev.data["gained"] as Number).toDouble() }
            "damage_dealt" -> dealt += (ev.data["damage"] as Number).toInt()
            "under_attack" -> taken += (ev.data["damage"] as Number).toInt()
            "kill" -> kills.add(ev.data["npc"].toString())
            "died" -> died = true
        }
        if (Fog.owns(e.task)) return Fog.settle(e, p, stepTicks, did, dealt, taken, events.map { it.kind })
        if (Bounty.owns(e.task)) return Bounty.settle(e, p, e.side, stepTicks, did, dealt, taken, events.map { it.kind })
        if (Pit.owns(e.task)) return Pit.settle(e, p, e.side, stepTicks, did, dealt, taken, events.map { it.kind })
        if (Castle.owns(e.task)) return Castle.settle(e, p, e.side, stepTicks, did, dealt, taken, events.map { it.kind })
        if (ClanWarsRl.owns(e.task)) return ClanWarsRl.settle(e, p, e.side, stepTicks, did, dealt, taken, events.map { it.kind })
        if (Sc.owns(e.task)) return Sc.settle(e, p, stepTicks, did, dealt, taken, events.map { it.kind })
        if (Wild.owns(e.task)) return Wild.settle(e, p, e.side, stepTicks, did, dealt, taken, events.map { it.kind })
        e.side?.let { s -> return settleDuel(e, s, p, stepTicks, did, dealt, taken, events.map { it.kind }) }
        if (Boss.owns(e.task)) return Boss.settle(e, p, stepTicks, did, taken, events.map { it.kind }).also { if (e.done && e.seat) unseat(e, p) }
        if (Caves.owns(e.task)) return Caves.settle(e, p, stepTicks, did, taken, events.map { it.kind }).also { if (e.done && e.seat) unseat(e, p) }
        if (InfernoRl.owns(e.task)) return InfernoRl.settle(e, p, stepTicks, did, taken, events.map { it.kind })
        if (e.task.build != null && e.champion && p != null && GameWorld.ticks - p.getAttribute(SAID, 0) >= 7) say(p) // its label stays over its head while it waits
        if (e.task.build != null) return linkedMapOf<String, Any?>("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to false, "truncated" to false,
            "info" to mapOf("did" to did, "waiting" to true, "steps" to e.steps, "ticks" to 0, "return" to e.returned, "success" to false)) + waiting(e.task)
        val carried = p?.inventory?.toArray()?.sumOf { it?.amount ?: 0 } ?: e.carried
        val d = Episodes.Delta(xp, dealt, taken, kills, died)
        e.steps++; e.ticks += stepTicks
        val won = p != null && Episodes.won(p, e, d)
        val left = p != null && PlayArea.on && PlayArea.left(p) // out of its play area by a way the fence does not stop
        val terminated = won || e.task.failure(d) || p == null || left
        var r = e.task.reward(d, e, won)
        if (e.guide != null && p != null) { val next = if (terminated) 0.0 else Episodes.potential(p, e); r += e.gamma * next - e.potential; e.potential = next }
        val truncated = !terminated && e.ticks >= e.task.budget
        e.done = terminated || truncated
        e.returned += r
        val ev = doubleArrayOf(xp.sum() / 100.0, dealt / 10.0, taken / 10.0, kills.size.toDouble(), if (died) 1.0 else 0.0, (carried - e.carried).toDouble())
        e.carried = carried
        val info = linkedMapOf<String, Any?>("did" to did, "success" to won, "steps" to e.steps, "ticks" to e.ticks, "return" to e.returned, "events" to events.map { it.kind })
        if (left) info["left_area"] = true
        if (p == null) return linkedMapOf("tick" to GameWorld.ticks, "reward" to r, "terminated" to true, "truncated" to false, "info" to info + ("offline" to true))
        e.tables = Space.tables(p)
        return linkedMapOf("tick" to GameWorld.ticks, "obs" to Space.observe(p, e, e.tables, ev, stepTicks), "mask" to Space.masks(p, e.tables),
            "privileged" to Space.privileged(p, e, e.tables), "reward" to r, "terminated" to terminated, "truncated" to truncated, "info" to info)
    }

    /** A duel step's result: the fight's outcome for this side (Duel.outcome), its observation of the fight. */
    private fun settleDuel(e: Episodes.Episode, s: Duel.Side, p: core.game.node.entity.player.Player?, stepTicks: Int, did: String, dealt: Int, taken: Int, kinds: List<String>): Map<String, Any?> {
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "dealt" to dealt, "taken" to taken, "events" to kinds,
            "opponent" to p?.let { Duel.partner(it)?.username })
        if (p == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        if (e.seat) for (x in listOfNotNull(p, Duel.partner(p))) if (core.game.node.entity.combat.DeathTask.isDead(x) || x.skills.lifepoints <= 0) Duel.fell(x) // the game's own death, wherever the seat stands
        Duel.watch(p, s, dealt, taken)
        info["hits"] = Duel.hits(p) // what this side took, hit by hit (0: a miss), for traces
        val (dead, r, won) = Duel.outcome(p, s)
        // a champion's duel that ended with nobody dead (a forfeit): its fight is over, no kill, not left standing in an
        // emptied ring for its whole budget
        val terminated = dead || (e.champion && p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java) == null)
        val truncated = !terminated && e.ticks >= e.task.budget
        e.done = terminated || truncated
        e.returned += r
        info["success"] = won; info["return"] = e.returned
        e.fighter?.let { info["scripted"] = it.info() }
        if (e.done && e.task.mixed) info["build"] = e.build!!.info() // which builds met, for a draw's results by build
        if (e.done) { info["left"] = Duel.left(p, s); info["food_left"] = Duel.foodLeft(p, s); info["died"] = Duel.dead(p) }
        // the challenger is nobody's partner after; a champion that fought another ([houses]) keeps its partner until its own end
        if (e.done && e.champion) Duel.partner(p)?.takeIf { o -> episodes[o.username.lowercase().replace(' ', '_')]?.let { it.champion && it.side != null && !it.done } != true }?.let { Duel.release(it) }
        if (e.task.macro) info["shape"] = DuelMacro.shape(p, s) // the signals of Naton1's reward terms, for a trainer's own weights
        val arrays = duelArrays(e, p, s, stepTicks)
        if (e.done && e.seat) { info["fight"] = summary(e, p); unseat(e, p) }
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays + linkedMapOf("reward" to r, "terminated" to terminated, "truncated" to truncated, "info" to info)
    }

    /** A duel step's observation, masks and privileged block, in its task's space (Duel's, or DuelMacro's). */
    private fun duelArrays(e: Episodes.Episode, p: core.game.node.entity.player.Player, s: Duel.Side, stepTicks: Int): Map<String, Any?> =
        if (e.task.macro) linkedMapOf("obs" to DuelMacro.observe(p, s, e, stepTicks), "mask" to DuelMacro.masks(p, s, e.task.space == DuelMacro.STEP_SPACE), "privileged" to Duel.privileged(p, s))
        else linkedMapOf("obs" to Duel.observe(p, s, e, stepTicks), "mask" to Duel.masks(p, s), "privileged" to Duel.privileged(p, s))

    private fun duelAct(e: Episodes.Episode, a: platform.agent.Agent, p: core.game.node.entity.player.Player, s: Duel.Side, act: List<Int>) =
        if (Fog.owns(e.task)) Fog.act(a, p, e, act) else if (Pit.owns(e.task)) Pit.act(a, p, s, e, act) else if (Castle.owns(e.task)) Castle.act(a, p, s, e, act) else if (ClanWarsRl.owns(e.task)) ClanWarsRl.act(a, p, s, e, act) else if (Sc.owns(e.task)) Sc.act(a, p, s, e, act) else if (Bounty.owns(e.task)) Bounty.act(a, p, s, e, act) else if (Wild.owns(e.task)) Wild.act(a, p, s, e, act) else if (e.task.macro) DuelMacro.act(a, p, s, act, e.task.space == DuelMacro.STEP_SPACE) else Duel.act(a, p, s, act)

    private fun waiting(task: Episodes.Task) = if (Fog.owns(task)) Fog.waiting() else if (Pit.owns(task)) Pit.waiting() else if (Castle.owns(task)) Castle.waiting() else if (ClanWarsRl.owns(task)) ClanWarsRl.waiting() else if (Sc.owns(task)) Sc.waiting() else if (Bounty.owns(task)) Bounty.waiting() else if (Wild.owns(task)) Wild.waiting() else if (task.macro) DuelMacro.waiting(task.space == DuelMacro.STEP_SPACE) else Duel.waiting()

    internal fun episode(player: String): Episodes.Episode? = episodes[player]
    /** A forked episode in [player]'s place (Fork.restore). */
    internal fun install(player: String, e: Episodes.Episode) { episodes[player] = e }

    /**
     * env_step's environment form without JSON-RPC (POST /env/step, the operator token as /mcp): the body is env_step's
     * arguments as JSON ({player, act, ticks, delay}), the reply binary, little-endian: a u32 length and that much JSON
     * (tick, reward, terminated, truncated, info), then, unless the player went offline, the observation's entries in the
     * contract's order as float32, the privileged block as float32, and the masks in the contract's order as int8. An
     * error is a 400 with its message as text. The JSON twice over (the result as a string inside the RPC's) cost more
     * than the step's ticks. A batched step ({players, acts, ticks, delay}) replies in [packAll]'s layout.
     */
    fun serve(ex: com.sun.net.httpserver.HttpExchange) {
        val (status, bytes) = try {
            @Suppress("UNCHECKED_CAST")
            val args = org.json.simple.JSONValue.parse(String(ex.requestBody.readAllBytes())) as Map<String, Any?>
            val many = batch(args)
            if (many != null) 200 to packAll(many, (args["players"] as List<*>).map { episodes[it.toString().lowercase().replace(' ', '_')]?.task?.space ?: "click" }) else {
                val player = args["player"]?.toString()?.lowercase()?.replace(' ', '_') ?: throw ToolError("act needs a player")
                val v = (args["act"] as? List<*>)?.map { (it as Number).toInt() } ?: throw ToolError("act needs one integer per head")
                200 to pack(act(player, v, (int(args, "ticks") ?: 1).coerceIn(0, 1_000_000), (int(args, "delay") ?: 0).coerceIn(0, 1_000_000)))
            }
        } catch (e: Exception) {
            (e.cause ?: e).takeIf { it !is ToolError }?.let { core.api.log(Env::class.java, core.tools.Log.ERR, "env_step: ${it.stackTraceToString().take(4000)}") } // a fault, not a refusal: where it threw
            400 to ((e.cause ?: e).let { if (it is ToolError) it.message else "${it::class.java.simpleName}: ${it.message}" } ?: "error").toByteArray()
        }
        ex.responseHeaders.add("Content-Type", if (status == 200) "application/octet-stream" else "text/plain")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    /** env_step's batched form, when its arguments name `players`: their results in order, or null for the single form. */
    private fun batch(args: Map<String, Any?>): List<Map<String, Any?>>? {
        val players = args["players"] as? List<*> ?: return null
        val acts = args["acts"] as? List<*> ?: throw ToolError("players needs acts: one per player, null to start its episode over")
        return acts(players.map { it.toString().lowercase().replace(' ', '_') }, acts.map { v -> (v as? List<*>)?.map { (it as Number).toInt() } },
            (int(args, "ticks") ?: 1).coerceIn(0, 1_000_000), (int(args, "delay") ?: 0).coerceIn(0, 1_000_000))
    }

    /** An act step's result in [serve]'s binary layout. */
    @Suppress("UNCHECKED_CAST")
    internal fun pack(r: Map<String, Any?>): ByteArray {
        val meta = org.json.simple.JSONValue.toJSONString(r.filterKeys { it != "obs" && it != "mask" && it != "privileged" }).toByteArray()
        val obs = (r["obs"] as? Map<String, List<Double>>)?.values ?: emptyList()
        val priv = (r["privileged"] as? List<Double>) ?: emptyList()
        val mask = (r["mask"] as? Map<String, List<Int>>)?.values ?: emptyList()
        val b = java.nio.ByteBuffer.allocate(4 + meta.size + 4 * (obs.sumOf { it.size } + priv.size) + mask.sumOf { it.size }).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.putInt(meta.size).put(meta)
        for (e in obs) for (x in e) b.putFloat(x.toFloat())
        for (x in priv) b.putFloat(x.toFloat())
        for (m in mask) for (x in m) b.put(x.toByte())
        return b.array()
    }

    /** How many float32 values (observation and privileged block) and int8 masks one agent's step carries: the contract's. */
    @Suppress("UNCHECKED_CAST")
    private val clickSizes: Pair<Int, Int> by lazy {
        val c = Space.contract()
        fun n(k: String) = (c[k] as List<Map<String, Any?>>).sumOf { (it["shape"] as List<Int>).reduce(Int::times) }
        (n("observation") + n("privileged")) to n("masks")
    }

    /**
     * A batched step's results in one binary reply, little-endian, so a vector env reads each array once for all agents:
     * a u32 count N, a u32 length and that much JSON (the N results without their arrays, as a list), then N rows of
     * float32 (each agent's observation entries in the contract's order, then its privileged block), then N rows of int8
     * (its masks in the contract's order). An agent that went offline has rows of zeros. Each row is as wide as its
     * agent's space ([spaces], one an agent, the click space's by default): a cross-space duel pair's two rows differ.
     */
    @Suppress("UNCHECKED_CAST")
    internal fun packAll(rs: List<Map<String, Any?>>, spaces: List<String> = emptyList()): ByteArray {
        val sizes = rs.indices.map { when (spaces.getOrNull(it)) { "duel" -> Duel.sizes; "duel_macro" -> DuelMacro.sizes; DuelMacro.STEP_SPACE -> DuelMacro.stepSizes; Boss.SPACE -> Boss.sizes; Boss.GWD_SPACE -> Boss.GWD_LAYOUT.sizes; Boss.PVM_SPACE -> Boss.PVM_LAYOUT.sizes; Boss.PVM1_SPACE -> Boss.PVM1_LAYOUT.sizes; Boss.TRIP_SPACE -> Boss.TRIP_LAYOUT.sizes; Boss.HOUR_SPACE -> Boss.HOUR_LAYOUT.sizes; Boss.SEAT_SPACE -> Boss.SEAT_LAYOUT.sizes; Boss.SEAT_HOUR_SPACE -> Boss.SEAT_HOUR_LAYOUT.sizes; Team.SPACE -> Team.LAYOUT.sizes; Caves.SPACE -> Caves.sizes; InfernoRl.SPACE -> InfernoRl.sizes; Fog.SPACE -> Fog.sizes; Bounty.SPACE -> Bounty.sizes; Pit.SPACE -> Pit.sizes; Sc.SPACE -> Sc.sizes; Castle.SPACE -> Castle.sizes; ClanWarsRl.SPACE -> ClanWarsRl.sizes; Wild.SPACE -> Wild.sizes; else -> clickSizes } }
        val meta = org.json.simple.JSONValue.toJSONString(rs.map { r -> r.filterKeys { it != "obs" && it != "mask" && it != "privileged" } }).toByteArray()
        val b = java.nio.ByteBuffer.allocate(8 + meta.size + sizes.sumOf { (f, m) -> 4 * f + m }).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.putInt(rs.size).putInt(meta.size).put(meta)
        for ((r, size) in rs.zip(sizes)) {
            val at = b.position()
            (r["obs"] as? Map<String, List<Double>>)?.values?.forEach { e -> for (x in e) b.putFloat(x.toFloat()) }
            (r["privileged"] as? List<Double>)?.forEach { b.putFloat(it.toFloat()) }
            b.position(at + 4 * size.first)
        }
        for ((r, size) in rs.zip(sizes)) {
            val at = b.position()
            (r["mask"] as? Map<String, List<Int>>)?.values?.forEach { m -> for (x in m) b.put(x.toByte()) }
            b.position(at + size.second)
        }
        return b.array()
    }

    /** The state hash of [player]'s episode, for replay and reset checks: its player and its task's area. */
    fun state(player: String): String = game { val e = episodes[player]!!; Episodes.state(Agents.get(player)!!.player!!, e.task) }

    /** A tool call in a lockstep world that came by tools/call, not env_step: it runs with no ticks to spend, so what it
     *  clicks is queued for the next step and a wait ends it as in progress. */
    fun call(tool: Tool, args: Map<String, Any?>): Any? {
        if (tool.name.startsWith("env_")) return tool.run(args)
        return Lockstep.exclusive { outcome(Lockstep.within(0) { tool.run(args) }) }
    }

    private fun outcome(r: Pair<Any?, Throwable?>): Any? {
        val e = r.second ?: return r.first
        if (e is Lockstep.StillWaiting) return mapOf("result" to "in_progress", "reason" to "applied; this lockstep world's ticks ran out before it settled: step on with env_step")
        throw e
    }

    private fun step(args: Map<String, Any?>): Map<String, Any?> {
        touch((args["players"] as? List<*>)?.map { it.toString().lowercase().replace(' ', '_') } ?: listOfNotNull(args["player"]?.toString()?.lowercase()?.replace(' ', '_')))
        val ticks = (int(args, "ticks") ?: 1).coerceIn(0, 1_000_000)
        val delay = (int(args, "delay") ?: 0).coerceIn(0, 1_000_000)
        batch(args)?.let { return linkedMapOf("tick" to GameWorld.ticks, "agents" to it) }
        val player = args["player"]?.toString()?.takeIf { it.isNotBlank() }
        // the environment's step: a click from the action heads, in lockstep or in real time
        (args["act"] as? List<*>)?.let { v -> return act(player?.lowercase()?.replace(' ', '_') ?: throw ToolError("act needs a player"), v.map { (it as Number).toInt() }, ticks, delay) }
        if (!Lockstep.on) throw ToolError("this world runs in real time; env_step needs a lockstep world (lockstep = true under [world]), or an act from env_reset's episode")
        @Suppress("UNCHECKED_CAST")
        val action = args["action"] as? Map<String, Any?>
        val tool = action?.let { a -> Tools.all.find { it.name == a["name"]?.toString() && !it.name.startsWith("env_") } ?: throw ToolError("no tool named ${a["name"]} to use as an action") }
        return Lockstep.exclusive {
            val from = GameWorld.ticks
            Lockstep.step(delay)
            val acted: Any? = if (tool == null) { Lockstep.step(ticks); null } else {
                @Suppress("UNCHECKED_CAST")
                val given = (action["arguments"] as? Map<String, Any?>) ?: emptyMap()
                val toolArgs = if (player != null && "player" in tool.properties) given + ("player" to player) else given
                try { outcome(Lockstep.within(ticks) { tool.run(toolArgs) }) }
                catch (e: Exception) { mapOf("error" to ((e.cause ?: e).let { if (it is ToolError) it.message else "${it::class.java.simpleName}: ${it.message}" })) }
            }
            val out = linkedMapOf<String, Any?>("tick" to GameWorld.ticks, "ticks" to GameWorld.ticks - from)
            if (tool != null) out["action"] = acted
            val a = player?.let { Agents.get(it) }
            if (player != null && a?.player == null) out["observation"] = mapOf("online" to false)
            else if (a != null) {
                val since = seen[a.name] ?: 0L
                out["events"] = a.log.since(since).map { mapOf("seq" to it.seq, "tick" to it.tick, "kind" to it.kind) + it.data }
                @Suppress("UNCHECKED_CAST")
                val how = args["observe"]
                out["observation"] = if (how == false) Agents.onGame { Tools.status(a, a.player!!, since) }.get()
                    else Tools.all.first { it.name == "observe" }.run(((how as? Map<String, Any?>) ?: emptyMap()) + mapOf("player" to a.name, "since" to since))
                seen[a.name] = a.log.last
            }
            out
        }
    }

    /** Players the agent layer knows by name, for a test that wants a clean slate. */
    internal fun forget() = seen.clear()

    @Suppress("unused") private val keepImports = listOf(Repository::class)
}

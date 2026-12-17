package platform.rl

import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.net.packet.`in`.Packet
import org.rs09.consts.Items
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * duel_macro: the duel in a macro action space after Naton1's PvP agents (NhEnvironment), which
 * fight far better than ours with about a dozen heads of whole decisions where ours has 21 heads of single clicks.
 *
 * One choice of the attack head attacks with a style: it puts on that style's whole set (the build's gear set whose
 * weapon is a staff, a ranged weapon or a melee weapon that is no special's: [styleSet]; a special: the melee set with
 * its weapon swapped for the special's, its shield off for a two-handed one) and its offensive prayer, and attacks in
 * the same tick. The executed tick is our duel's clicks in the order the game applies them (Duel.act's):
 * the set's wields, food, potion, karambwan, the overhead, the style's prayer, the special bar, a step, then the cast or
 * the attack, so a switch and the attack behind it swing in one tick, as a person's two clicks do; a special's bar goes on
 * at the step's end, after the wield that would put it off ([Duel.Side.respec]), and the attack after it ([Duel.Side.reattack]).
 *
 * Heads depend on earlier ones as Naton1's do (the contract's `dependencies`: melee and mage name the attack's kind only
 * when the attack head chose melee or magic, farcast the distance only when the move head chose a farcast tile); the
 * server's masks are each head's own, and a trainer applies the dependencies head by head as it samples. An act that
 * breaks them is read safely: melee or magic with no kind is the whip or ice barrage, a kind with no attack is ignored.
 * The observation is the duel's (self, opponent, events) and a `fight` entry of Naton1's features this engine can
 * compute honestly (opponent modelling, each set's expected hit against the opponent now, pending damage, freeze
 * immunity, ...) and a `kit` entry: what this side's build carries for each choice and what each side is. The
 * privileged block is the duel's.
 *
 * One space for every build. duel_macro_mixed draws each side's build per episode as duel_mixed
 * does (pure, tribrid, NH, main; levels, tier and food varied); the masks close what the kit cannot do (no magic or
 * range for the pure, the specials of the weapons carried only), and the kit entry says what each side is.
 */
object DuelMacro {
    /** How far from the fight zone's middle each side's start is drawn, either way. */
    const val SPREAD = 5

    /** attack (none, magic, ranged, melee, tank, the ranged set's special); melee (none, the build's melee set, a
     *  special with the godsword, the claws, the granite maul, the dragon dagger, the granite maul's twice in one
     *  tick); mage (none, ice barrage, blood barrage); potion (none, Saradomin brew, super
     *  restore, super attack, super strength, ranging, prayer); food; karambwan; move (none, next to the opponent, under
     *  it, a farcast tile, diagonal to it); farcast (none, 2 to 7 tiles away); prayer (the overhead: none, magic,
     *  missiles, melee, Smite); venge (none, cast Vengeance; shut unless env_reset's `venge` opens it). Append-only,
     *  as Duel.HEADS: the arms appended melee 7-13 ([MORE_SPECS]) and mage 3-15 ([CASTS]), then melee 14-17 ([SETS]: each
     *  gear set's own weapon's special) and 18-29 ([ITEMS]: each item's), shut unless env_reset's `arms` opens them. [BASE]: the heads before venge (duel_step's tile step goes after them, so a duel_step net keeps
     *  its places). */
    private val BASE: Map<String, Int> = linkedMapOf("attack" to 6, "melee" to 30, "mage" to 16, "potion" to 7, "food" to 2, "karambwan" to 2,
        "move" to 5, "farcast" to 7, "prayer" to 5)
    val HEADS: Map<String, Int> = BASE + ("venge" to 2)

    /** duel_step: duel_macro's space with a tile-step head appended. The
     *  move head's five targets are relative to the opponent, each the nearest such tile, at most 7 tiles off, and closed
     *  while the attack is due (at attack speed 2 every other tick): no side could be picked, no barrage outrun, no step
     *  taken at any tick, where in 2009 a click on a tile goes in at any tick at the cost of the attack. step: none;
     *  1-8 one tile, 9-16 two tiles, toward the opponent and then turning anticlockwise by 45 degrees (toward and left,
     *  left, away and left, away, away and right, right, toward and right); open whenever this player is not frozen and
     *  the tile is inside the fight zone, the attack due or not. Every other head is duel_macro's, so a duel_macro net
     *  plays here with step 0 (venge after it). */
    const val STEP_SPACE = "duel_step"
    val STEP_HEADS: Map<String, Int> = BASE + ("step" to 17) + ("venge" to 2)
    /** The compass anticlockwise from east: step direction k turns k places from the one toward the opponent. */
    private val COMPASS = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)

    /** The melee head's specials from option 2 on, by weapon. */
    val SPECS = listOf(Items.ARMADYL_GODSWORD_11694, Items.DRAGON_CLAWS_14484, Items.GRANITE_MAUL_4153, Items.DRAGON_DAGGERP_PLUS_PLUS_5698)
    /** The arms: the melee head's specials from option 7 on: the dragon longsword, the Bandos and Saradomin godswords,
     *  the plain dragon dagger, the dragon mace, the dragon scimitar, the whip. */
    val MORE_SPECS = listOf(Items.DRAGON_LONGSWORD_1305, Items.BANDOS_GODSWORD_11696, Items.SARADOMIN_GODSWORD_11698, Items.DRAGON_DAGGER_1215,
        Items.DRAGON_MACE_1434, Items.DRAGON_SCIMITAR_4587, Items.ABYSSAL_WHIP_4151)
    const val MORE = 7
    /** The arms' every special: melee 14-17 the special of gear set k's own weapon (the set put on as it stands), 18-29
     *  item k's (swapped into the melee set as the fixed specials' weapons are), whatever special it is. */
    const val SETS = 14
    const val ITEMS = 18
    /** The weapon melee option [k] (2-13, 18-29) puts on into the melee set; null for an item that is no weapon. */
    private fun specWeapon(b: Duel.Build, k: Int): Int? = when (k) {
        in 2..5 -> SPECS[k - 2]
        DOUBLE_MAUL -> Items.GRANITE_MAUL_4153
        in ITEMS..ITEMS + 11 -> b.items.getOrNull(k - ITEMS)?.takeIf { Duel.slot(it) == 3 }
        else -> MORE_SPECS[k - MORE]
    }
    /** The arms: the mage head's options from 3 on, each its book's spells the cast goes out with, the first that
     *  would go out: ice and blood blitz, burst, rush (the Ancient book); strike, bolt, blast, wave (the standard book,
     *  fire, earth, water, air: the strongest first); bind, snare, entangle. God spells are left out: no loadout carries
     *  a god staff. */
    private val ANCIENT = SpellBookManager.SpellBook.ANCIENT
    private val MODERN = SpellBookManager.SpellBook.MODERN
    val CASTS: List<Pair<SpellBookManager.SpellBook, List<Int>>> = listOf(ANCIENT to listOf(1), ANCIENT to listOf(5), ANCIENT to listOf(2), ANCIENT to listOf(6),
        ANCIENT to listOf(0), ANCIENT to listOf(4), MODERN to listOf(8, 6, 4, 1), MODERN to listOf(20, 17, 14, 10), MODERN to listOf(38, 33, 27, 24),
        MODERN to listOf(55, 52, 48, 45), MODERN to listOf(12), MODERN to listOf(30), MODERN to listOf(56))
    /** The spell mage option [m] (3-15) casts now on [o], or null: the first of its [CASTS] that would go out. */
    private fun castOf(p: Player, o: Player, m: Int): Int? = CASTS[m - 3].let { (book, ids) -> ids.firstOrNull { Duel.castableSpell(p, o, book, it) } }

    /** [mask] (a step's, by head) as a run recorded without the arms saw it: melee's first 7 options, mage's first 3. */
    fun narrow(mask: Map<String, List<Int>>): Map<String, List<Int>> =
        mask.mapValues { (h, m) -> when (h) { "melee" -> m.take(7); "mage" -> m.take(3); else -> m } }

    /** The tank and stack options, appended (attack 4 and 5, melee 6): shut unless env_reset asks (`tank`, `stack`); a run without
     *  them has the masks it had, and a golden file recorded without them hashes its masks without these ([legacy]). */
    const val TANK = 4
    const val RANGED_SPECIAL = 5
    const val DOUBLE_MAUL = 6

    /** [mask] (a step's, by head) as a run recorded without those options saw it: attack's first 4 options, melee's first 6. */
    fun legacy(mask: Map<String, List<Int>>): Map<String, List<Int>> =
        mask.mapValues { (h, m) -> when (h) { "attack" -> m.take(4); "melee" -> m.take(6); else -> m } }

    /** The potion head's options 1-6 as the build's potion kinds (Build.potions' index): brew, restore, super attack, super
     *  strength, ranging, prayer. */
    private val POTIONS = listOf(4, 5, 0, 1, 3, 2)

    /** Naton1's dependency config: for a head, for each option, the (head, option) pairs it requires all of or none of. */
    val DEPENDENCIES: Map<String, Map<Int, Map<String, List<Pair<String, Int>>>>> =
        linkedMapOf("melee" to dep("attack", 3, 30), "mage" to dep("attack", 1, 16), "farcast" to dep("move", 3, 7))
    private fun dep(head: String, option: Int, n: Int) =
        (0 until n).associateWith { k -> mapOf((if (k == 0) "require_none" else "require_all") to listOf(head to option)) }

    /** The ones in the last hits that the recent columns count over (Naton1's RECENT_THRESHOLD). */
    private const val RECENT = 5

    private val STYLES = listOf("melee", "ranged", "magic")
    private val FIGHT_COLS = listOf("opp_hit_confidence") + STYLES.map { "opp_hit_$it" } + STYLES.map { "my_hit_$it" } + "opp_hit_off_prayer" +
        "opp_pray_confidence" + STYLES.map { "opp_pray_$it" } + STYLES.map { "my_pray_$it" } + "opp_pray_correct" +
        STYLES.map { "recent_opp_hit_$it" } + STYLES.map { "recent_my_hit_$it" } + "recent_opp_hit_off_prayer" +
        STYLES.map { "recent_opp_pray_$it" } + STYLES.map { "recent_my_pray_$it" } + "recent_opp_pray_correct" +
        STYLES.flatMap { listOf("my_${it}_hit_chance", "my_${it}_max_hit") } + STYLES.flatMap { listOf("opp_${it}_hit_chance", "opp_${it}_max_hit") } +
        listOf("pending_on_opponent", "ticks_to_my_hit", "freeze_immunity", "opp_freeze_immunity", "damage_ratio", "prayed_right", "opp_prayed_right",
            "in_melee_range", "moving", "opp_moving", "destination_distance") +
        listOf("attack", "strength", "defence", "ranged", "magic").map { "${it}_relative" } + listOf("can_ice", "can_blood")

    internal val FIGHT = Duel.Entry("fight", FIGHT_COLS.size, "Naton1's features this engine computes honestly. Opponent modelling over the fight " +
        "(a swing counts as it goes out, with the protect prayer its victim had on then, which is what the engine applies): of the opponent's swings at this " +
        "player, min(count / 20, 1), the share by style (melee, ranged, magic) and the share that came while this player had no protection from its style; " +
        "of this player's swings, min(count / 20, 1), its own share by style; the share of this player's swings the opponent met with each protect prayer " +
        "and the share of the opponent's this player met with each, and the share the opponent prayed right; then the same over the last 5 of each " +
        "(counts / 5). Each own set (melee: gear set 2, ranged: set 4, magic: set 1 with ice barrage) against the opponent now: its hit chance and max hit / 99 " +
        "with this player's levels, the set's bonuses as it would wear them and the style's prayer on (2009scape's rolls, without stance and set effects; " +
        "magic's max is the spell's); the opponent's set in each style as its last swing in it showed: that swing's hit chance against what this player wears " +
        "now and its max hit / 99 (0: not seen). The damage of this player's hits on their way / the opponent's max hitpoints (its XP drop shows it), " +
        "ticks until the next of them lands / 8, each side's ticks of freeze immunity left / 32, (damage dealt + 1) / (taken + 1) held in 0.5-2, / 2; " +
        "this step: this player had the right protection for a swing at it, the opponent for one of this player's; adjacent (not diagonal) to it, " +
        "moving, the opponent moving, tiles to the step's destination / 7; attack, strength, defence, ranged, magic now / (static + a super potion's " +
        "most); ice and blood barrage castable now", FIGHT_COLS)

    /** The builds the kit entry names (duel_mixed's draws), and the melee head's specials by name. */
    private val BUILDS = listOf("pure", "tribrid", "nh", "main")
    private val SPEC_NAMES = listOf("godsword", "claws", "maul", "dragon_dagger")
    private val KIT_COLS = BUILDS.map { "build_$it" } + "tier_down" + listOf("magic", "ranged", "melee").map { "has_${it}_set" } +
        SPEC_NAMES.map { "has_$it" } + listOf("has_ice_barrage", "has_blood_barrage", "has_piety", "has_eagle_eye", "has_mystic_might", "has_smite") +
        BUILDS.map { "opp_build_$it" } + "opp_tier_down"

    internal val KIT = Duel.Entry("kit", KIT_COLS.size, "What this side's build is and carries for each macro choice, and what the opponent is " +
        "(its levels and worn gear show it). This side's build (one-hot 4: pure, tribrid, NH, main; 0 for none of them), its kit a tier down; " +
        "whether it carries a whole set for attack 1 (magic: a staff's set), 2 (ranged) and 3 (melee); whether it carries the weapon of each melee " +
        "special (2-5: Armadyl godsword, dragon claws, granite maul, dragon dagger); whether it can cast ice and blood barrage at all (the Ancient " +
        "spellbook, the static level, runes left); whether its attack 3 puts on Piety (or Turmoil), its attack 2 Eagle Eye, its attack 1 Mystic Might (on the curses Leech Ranged, Leech Magic); " +
        "Smite (on the curses Soul Split) open to it; then the opponent's build (one-hot 4; 0 for none of them, a minigame bot) and its kit a tier down", KIT_COLS)

    /** Lunar's Vengeance (VengeanceSpell: the Lunar book's button 14, 94 Magic, these runes a cast, 50 ticks between
     *  casts) and the ring of recoil, as the venge head and entry read them. */
    private const val VENGE_BUTTON = 14
    private val VENGE_COST = listOf(Items.ASTRAL_RUNE_9075 to 4, Items.DEATH_RUNE_560 to 2, Items.EARTH_RUNE_557 to 10)
    private const val VENGE_DELAY = 50
    private val VENGE_COLS = listOf("venged", "venge_wait", "venge_ready", "opp_venged", "recoil", "opp_recoil")
    internal val VENGE = Duel.Entry("venge", VENGE_COLS.size, "Vengeance and the ring of recoil (R31): this player's Vengeance on; ticks until it can " +
        "be cast again / $VENGE_DELAY; a cast would go out now (the Lunar book, 94 Magic, its runes, the wait over; whether or not the run opens the " +
        "venge head); the opponent's Vengeance on as this player saw it cast (a cast on a tick the caster's own swing went out is hidden under the " +
        "swing); this player's ring of recoil's charges / 40 (0: none worn); the opponent wears one", VENGE_COLS)

    /** The click budget (env_reset `clicks`) as the side sees it. */
    private val CLICKS_COLS = listOf("tick_share", "carried")
    internal val CLICKS = Duel.Entry("clicks", CLICKS_COLS.size, "The click budget (R33): 1 / the clicks this side may make a tick (0: no budget); " +
        "the clicks of its last choice still to go / 8 (they go in at the next ticks in the game's order, unless a choice with clicks of its own replaces them)", CLICKS_COLS)

    /** What a loadout no kit names carries and faces (the wide gear draw: research/rl/kernel duel::gear), as the side sees it. */
    private val GEAR_COLS = listOf("food_heal", "combo_heal", "ammo") + listOf("stab", "slash", "crush", "magic", "ranged").map { "defence_$it" } +
        listOf("opp_weapon_hit_chance", "opp_weapon_max_hit")
    internal val GEAR = Duel.Entry("gear", GEAR_COLS.size, "What this side's loadout carries and faces, whatever kit it is: what its food and " +
        "its karambwan heal / 30 (0: none carried at the fight's start); its ammunition worn / 200; its worn defence bonuses (stab, slash, crush, magic, " +
        "ranged) / 300; the opponent's weapon now against it: the hit chance of a swing in that weapon's style (melee: its attack style's bonus type) with " +
        "the opponent's levels, prayers and worn bonuses against this player's defence as it stands, and its max hit / 99 (magic: the barrage's on the " +
        "Ancient book, 0 on another; 2009scape's rolls without stance and set effects)", GEAR_COLS)

    internal val BUILD = Duel.Entry(BuildView.ENTRY, BuildView.COLUMNS.size, BuildView.DOC, BuildView.COLUMNS)

    private val OBS get() = observation() + VENGE + CLICKS + GEAR + BUILD
    /** The macro rows a minigame's space starts with ([observe0]); its own entries and [BUILD] follow. */
    internal fun observation(): List<Duel.Entry> = Duel.OBS + FIGHT + KIT
    /** [entries] as a space's contract lists them. */
    internal fun rows(entries: List<Duel.Entry>) = entries.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) }

    fun contract(step: Boolean = false): Map<String, Any?> = (if (step) STEP_HEADS else HEADS).let { heads -> linkedMapOf(
        "observation" to rows(OBS),
        "privileged" to listOf(linkedMapOf("name" to Duel.PRIVILEGED.name, "shape" to listOf(Duel.PRIVILEGED.n), "doc" to Duel.PRIVILEGED.doc)),
        "actions" to linkedMapOf("heads" to heads.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "dependencies" to DEPENDENCIES.mapValues { (_, opts) -> opts.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
            "doc" to "act is one integer per head, applied in the order: the attack's set, food, potion, karambwan, the overhead, the attack's prayer and " +
                "special bar, a move, the cast or attack. attack 1-3 (magic, ranged, melee): put on the build's set for that style (the task's kit names " +
                "each; a special: the melee set with the special's weapon, its shield off for a two-handed one), its offensive prayer (Mystic Might, " +
                "Eagle Eye, the build's melee boosts, where the build has them; on the curses Leech Magic, Leech Ranged, Turmoil or its leeches) and attack the opponent this tick (each open only when the kit has that " +
                "style's set: no magic or range for a pure; magic: cast mage 1 ice barrage or 2 blood barrage, open while the cast would go out; melee: " +
                "melee 1 the set's weapon, 2-5 the special of the godsword, the dragon claws, the granite maul, the dragon dagger with the bar on, open " +
                "with the energy and the weapon in the kit; an ordinary attack puts the bar off). A switch keeps the swing's timer, and the attack goes out behind its wields in the same tick (a special's the tick after, once its bar is on). With a move the set and prayer go " +
                "on but no attack goes out: the step breaks it off. potion 1-6: a dose of Saradomin brew, super restore, super attack, super strength, ranging, " +
                "prayer (open when it would raise something: hitpoints or defence for a brew, a drained stat or prayer for a restore, a level below the potion's " +
                "most). food 1, karambwan 1: open below max hitpoints. move 1: the nearest tile next to the opponent (not diagonal), 2: under it (open while it is " +
                "frozen), 3: the nearest tile farcast 2 to 7 tiles from it (farcast 1-6), 4: the nearest tile diagonal to it; every move is closed while this " +
                "player's attack is ready and while frozen, and held inside the fight zone ($RING_DESC). prayer 1-4: protect from magic, missiles, melee, Smite " +
                "(on the Ancient Curses, the kit's curses=1: Deflect Magic, Missiles, Melee, Soul Split; the one chosen is kept or put on; 0 is open only when none of them is: the overhead is always chosen; melee needs melee range to be possible, " +
                "Smite the attack ready). Dependencies (Naton1's): melee is 0 unless attack is 3, then not 0; mage likewise with attack 1; farcast likewise with " +
                "move 3. With env_reset's engage, attack 0 is closed while this player's attack is due and another option is open. " +
                "R30 (d), each shut unless env_reset asks: attack 4 (tank): put on the build's defensive set (for each slot but the weapon's and the " +
                "ammunition's, the piece of its kit with the most defence), no attack, no prayer; open while a piece of it is held and not worn; " +
                "attack 5 (stack): the ranged set with its weapon's special bar on (the dark bow's Descent of Darkness), open with the energy; " +
                "melee 6 (stack): the granite maul's special twice in one tick, open with 100 energy. " +
                "12-02's arms, each shut unless env_reset asks (`arms`; a duel seat's are open): melee 7-13 the special of the dragon " +
                "longsword, the Bandos godsword, the Saradomin godsword, the dragon dagger, the dragon mace, the dragon scimitar, the whip (the " +
                "melee set with that weapon, bar on; open with the energy and the weapon in the kit); mage 3-15: ice blitz, blood blitz, ice " +
                "burst, blood burst, ice rush, blood rush (the Ancient book), strike, bolt, blast, wave (the standard book: the strongest " +
                "element that would go out, fire, earth, water, air), bind, snare, entangle (open while the cast would go out: the book, the " +
                "level, the runes or the staff, a binding spell's wait); attack 5 open with them (the ranged set's special: the dark bow's, " +
                "the magic shortbow's); melee 14-17: the special of gear set 1-4's own weapon (that set put on as it stands, bar on), " +
                "18-29: the special of item 1-12 (the melee set with that item as its weapon, its shield off for a two-handed one, bar on), " +
                "each open with the weapon's special (any the engine holds; one that needs no target, Rampage, Sanctuary, Power of Light, " +
                "goes off as the bar is clicked) and its energy and every piece in the kit. A seat's fight zone (env_seat's duel) is the square of ${Duel.RING} tiles about where it stands " +
                "now, so its moves and steps are relative to it." +
                (if (step) " step (duel_step) 1-8: a walk one tile, 9-16: two tiles, toward the opponent (north while under it), then turning " +
                    "anticlockwise by 45 degrees (toward and left, left, away and left, away, away and right, right, toward and right); open whenever " +
                    "this player is not frozen and the tile is inside the fight zone, its attack due or not; like a move it breaks the attack off " +
                    "(the set and prayer go on, nothing goes out). A move chosen with it goes first." else "") +
                " venge 1 (R31): cast Vengeance (VengeanceSpell: the next hit on this player over 0 deals three quarters of it back to the " +
                "opponent), clicked after the special bar and before a move or the attack; open only when env_reset's venge asks, the cast " +
                "would go out (the Lunar book, 94 Magic, 4 astral, 2 death and 10 earth runes, $VENGE_DELAY ticks since the last) and it is " +
                "not on already. With env_reset's clicks (R33) a side makes at most that many clicks a tick (each wield, prayer toggle, food, " +
                "potion, karambwan, special bar click, Vengeance, walk and the cast or attack is one, in this order); the rest go in at the next " +
                "ticks in order (an attack waits for its set's wields), unless a choice with clicks of its own replaces them."),
        "masks" to heads.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) },
    ) }
    private const val RING_DESC = "${Duel.RING} tiles from its middle either way"

    /** The floats and mask bytes one duel_macro step carries. */
    val sizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to HEADS.values.sum()
    val stepSizes: Pair<Int, Int> get() = (OBS.sumOf { it.n } + Duel.PRIVILEGED.n) to STEP_HEADS.values.sum()

    /** A champion's step while it waits: zeros, and only each head's "nothing" open. */
    fun waiting(step: Boolean = false): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(Duel.PRIVILEGED.n) { 0.0 },
        "mask" to (if (step) STEP_HEADS else HEADS).mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    /** Where [i]'s side of a pair starts: within [SPREAD] of [anchor], drawn from the world's generator (a lockstep reset
     *  seeds it), the second of a pair never on the first's tile. On the game thread, the pair in order. */
    private var first: Location? = null
    fun start(anchor: Location, i: Int): Location {
        val rng = core.tools.RandomFunction.RANDOM
        while (true) {
            val at = anchor.transform(rng.nextInt(2 * SPREAD + 1) - SPREAD, rng.nextInt(2 * SPREAD + 1) - SPREAD, 0)
            if (i % 2 == 0) { first = at; return at }
            if (at != first) return at
        }
    }

    // ---- what each choice does ----

    private fun has(p: Player, id: Int) = p.equipment.containsItem(Item(id)) || p.inventory.containsItem(Item(id))
    /** Whether [p] has every piece of [set] to wear, a ring of recoil aside: it shatters on its last charge, and the set
     *  attacks on without it. */
    internal fun holds(p: Player, set: List<Int>) = set.all { it == Items.RING_OF_RECOIL_2550 || has(p, it) }

    /** Whether Vengeance would go out from [p] now (MagicSpell.castSpell, VengeanceSpell.cast): the Lunar book, the
     *  magic delay over, the 50 ticks since the last cast, 94 Magic, the runes. */
    fun vengeReady(p: Player): Boolean = p.spellBookManager.spellBook == SpellBookManager.SpellBook.LUNAR.interfaceId &&
        p.getAttribute("magic-delay", 0) <= GameWorld.ticks && p.getAttribute("vengeance_delay", -1) <= GameWorld.ticks &&
        p.skills.getLevel(Skills.MAGIC) >= 94 && VENGE_COST.all { (id, n) -> p.inventory.getAmount(id) >= n }
    private fun venged(p: Player) = p.getAttribute("vengeance", false)
    private const val VENGE_HIDDEN = "rl:venge-hidden" // the tick of a Vengeance cast its caster's own swing hid
    /** [e]'s swing goes out (Duel.swing): on the tick it cast Vengeance, the swing's animation hides the cast. */
    internal fun swung(e: Player) {
        if (venged(e) && e.getAttribute("vengeance_delay", -1) - VENGE_DELAY == GameWorld.ticks) e.setAttribute(VENGE_HIDDEN, GameWorld.ticks)
    }
    /** Whether [o]'s Vengeance is on and was seen cast. */
    private fun vengeSeen(o: Player) = venged(o) && o.getAttribute(VENGE_HIDDEN, -1) != o.getAttribute("vengeance_delay", -1) - VENGE_DELAY
    private fun twoHanded(id: Int) = Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false) == true

    /** The build's gear set for style [attack] (1 magic, 2 ranged, 3 melee): the first whose weapon is a staff, a ranged
     *  weapon, a melee weapon that is no special's of [SPECS] (the pure's set 1, the whip; the tribrid's, NH's and main's
     *  sets 1, 4 and 2); with no such melee set, the first melee set whatever its weapon (a bot's godsword in
     *  hand); null when the kit has none (the pure's magic and range). */
    fun styleSet(b: Duel.Build, attack: Int): List<Int>? = b.sets.firstOrNull { set ->
        val w = set.firstOrNull { Duel.slot(it) == 3 } ?: return@firstOrNull false
        when (attack) { 1 -> Duel.itemStyle(w) == 2; 2 -> Duel.itemStyle(w) == 1; 3 -> Duel.itemStyle(w) == 0 && w !in SPECS; else -> false }
    } ?: if (attack == 3) b.sets.firstOrNull { set -> set.firstOrNull { Duel.slot(it) == 3 }?.let { Duel.itemStyle(it) == 0 } == true } else null

    /** The items attack [attack] (1 magic, 2 ranged, 3 melee) with melee option [melee] wears, or null for none: a special
     *  is the melee set with its weapon, without the shield a two-handed one takes off (the main's dragonfire shield). */
    fun loadout(b: Duel.Build, attack: Int, melee: Int = 1): List<Int>? {
        if (attack == TANK) return tankSet(b).ifEmpty { null }
        if (attack == 3 && melee in SETS until ITEMS) return b.sets.getOrNull(melee - SETS)
        val set = styleSet(b, if (attack == RANGED_SPECIAL) 2 else attack) ?: return null
        if (attack != 3 || melee <= 1) return set
        val w = specWeapon(b, melee) ?: return null
        return set.mapNotNull { when { Duel.slot(it) == 3 -> w; Duel.slot(it) == 5 && twoHanded(w) -> null; else -> it } }
    }

    /** The tank option: the build's defensive set, for each worn slot but the weapon's and the ammunition's the piece of its
     *  kit (its sets, then its item heads' items) with the most defence (the sum of its five defence bonuses; the first
     *  among equals), where that is above 0; in slot order. What attack 4 puts on, with no attack and no prayer: the
     *  weapon in hand stays, unless a shield takes a two-handed one off. */
    fun tankSet(b: Duel.Build): List<Int> {
        val best = java.util.TreeMap<Int, Pair<Int, Int>>()
        for (id in (b.sets.flatten() + b.items).distinct()) {
            val sl = Duel.slot(id); if (sl < 0 || sl == 3 || sl == 13) continue
            val d = Duel.bonuses(id).slice(5..9).sum()
            if (d > 0 && d > (best[sl]?.second ?: 0)) best[sl] = id to d
        }
        return best.values.map { it.first }
    }

    /** The offensive prayers attack [attack] puts on. */
    fun prayers(b: Duel.Build, attack: Int): List<PrayerType> = when (attack) {
        1 -> b.styleBoosts.filter { it == b.mysticPrayer }
        2, RANGED_SPECIAL -> b.styleBoosts.filter { it == b.eaglePrayer }
        3 -> b.boosts
        else -> emptyList()
    }

    private fun cheb(a: Location, x: Int, y: Int) = max(abs(a.x - x), abs(a.y - y))
    private fun meleeRange(p: Player, o: Player) = abs(p.location.x - o.location.x) + abs(p.location.y - o.location.y) == 1

    /** The nearest of [tiles] to [p] inside the fight zone (ties: nearer the opponent, then the list's order). */
    private fun nearest(p: Player, o: Player, tiles: List<Location>): Location? = tiles.filter { Duel.inRing(it, Duel.anchor(p)) }
        .minWithOrNull(compareBy<Location>({ cheb(p.location, it.x, it.y) }, { cheb(o.location, it.x, it.y) }))
    private fun adjacent(p: Player, o: Player) = nearest(p, o, listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0).map { (x, y) -> o.location.transform(x, y, 0) })
    private fun diagonal(p: Player, o: Player) = nearest(p, o, listOf(1 to 1, 1 to -1, -1 to -1, -1 to 1).map { (x, y) -> o.location.transform(x, y, 0) })
    /** The nearest tile [d] tiles from the opponent (every tile of that square's edge). */
    private fun far(p: Player, o: Player, d: Int) = nearest(p, o, (-d..d).flatMap { x -> (-d..d).filter { y -> max(abs(x), abs(y)) == d }.map { y -> o.location.transform(x, y, 0) } })

    /** Where step option [k] (1-16) walks to: one or two tiles from [p] in the step head's direction; null for none or a
     *  tile outside the fight zone. */
    fun stepTile(p: Player, o: Player, k: Int): Location? {
        if (k !in 1..16) return null
        val toward = (o.location.x - p.location.x).coerceIn(-1, 1) to (o.location.y - p.location.y).coerceIn(-1, 1)
        val (dx, dy) = COMPASS[((COMPASS.indexOf(toward).takeIf { it >= 0 } ?: 2) + (k - 1) % 8) % 8]
        val n = if (k > 8) 2 else 1
        return p.location.transform(dx * n, dy * n, 0).takeIf { Duel.inRing(it, Duel.anchor(p)) }
    }

    /** Where move [move] (with farcast option [farcast]) walks to, or null: no move, or already there. */
    fun destination(p: Player, o: Player, move: Int, farcast: Int): Location? = when (move) {
        1 -> adjacent(p, o)
        2 -> o.location
        3 -> if (farcast in 1..6) far(p, o, farcast + 1) else null
        4 -> diagonal(p, o)
        else -> null
    }?.takeIf { it != p.location }

    private fun meleeOk(p: Player, b: Duel.Build, k: Int): Boolean {
        val set = loadout(b, 3, k) ?: return false
        if (!holds(p, set)) return false
        if (k == 1) return true
        val w = set.firstOrNull { Duel.slot(it) == 3 } ?: return false // the special's, the set's own, the item
        if (p.settings.specialEnergy < (Duel.macroCost(w) ?: Int.MAX_VALUE) * (if (k == DOUBLE_MAUL) 2 else 1)) return false
        return !twoHanded(w) || p.equipment[5] == null || p.inventory.freeSlots() > 0
    }

    /** The potion head's options 1-6: whether a dose would raise something (Naton1's: no re-pot for a level's boost). */
    private fun useful(p: Player): List<Boolean> {
        fun now(s: Int) = p.skills.getLevel(s)
        fun st(s: Int) = p.skills.getStaticLevel(s)
        fun superMost(s: Int) = st(s) + floor(st(s) * 0.15).toInt() + 5
        return listOf(
            p.skills.lifepoints < p.skills.maximumLifepoints || now(Skills.DEFENCE) < st(Skills.DEFENCE) + floor(2 + 0.2 * st(Skills.DEFENCE)).toInt() - 1,
            listOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.RANGE, Skills.MAGIC).any { now(it) < st(it) } || p.skills.prayerPoints < st(Skills.PRAYER),
            now(Skills.ATTACK) + 1 < superMost(Skills.ATTACK),
            now(Skills.STRENGTH) + 1 < superMost(Skills.STRENGTH),
            now(Skills.RANGE) + 1 < st(Skills.RANGE) + floor(st(Skills.RANGE) * 0.1).toInt() + 4,
            p.skills.prayerPoints < st(Skills.PRAYER))
    }

    fun masks(p: Player, s: Duel.Side, step: Boolean = false): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val o = Duel.partner(p); val b = s.build
        val alive = !Duel.dead(p) && o != null && !Duel.dead(o)
        val due = p.properties.combatPulse.getNextAttack() <= GameWorld.ticks
        val free = Duel.frozen(p) == 0
        val reach = alive && (free || meleeRange(p, o!!))
        // the arms (env_reset's `arms`, a duel seat's): melee 7-29 and mage 3-15, shut without it
        val melee = listOf(1) + (1..5).map { i(reach && meleeOk(p, b, it)) } + i(s.stack && reach && meleeOk(p, b, DOUBLE_MAUL)) +
            (MORE until ITEMS + 12).map { i(s.arms && reach && meleeOk(p, b, it)) }
        val mage = listOf(1) + (0..1).map { i(alive && styleSet(b, 1) != null && Duel.castable(p, o!!, it)) } +
            (3 until 3 + CASTS.size).map { i(s.arms && alive && styleSet(b, 1) != null && castOf(p, o!!, it) != null) }
        val ranged = alive && loadout(b, 2)?.let { holds(p, it) } == true
        // the tank: a piece of the defensive set held and not worn; the ranged special: the ranged set's weapon has one and the energy
        val tank = s.tank && alive && tankSet(b).any { !p.equipment.containsItem(Item(it)) && p.inventory.containsItem(Item(it)) }
        val bow = styleSet(b, 2)?.firstOrNull { Duel.slot(it) == 3 }
        val rangedSpecial = (s.stack || s.arms) && ranged && p.settings.specialEnergy >= (Duel.macroCost(bow) ?: Int.MAX_VALUE)
        val attack = mutableListOf(1, i(mage.drop(1).any { it == 1 }), i(ranged), i(melee.drop(1).filterIndexed { k, _ -> k + 1 != DOUBLE_MAUL }.any { it == 1 }), i(tank), i(rangedSpecial))
        if (s.engage && alive && due && Duel.inRing(p.location, Duel.anchor(p)) && Duel.inRing(o!!.location, Duel.anchor(p)) && attack.drop(1).any { it == 1 }) attack[0] = 0
        val hurt = p.skills.lifepoints < p.skills.maximumLifepoints
        val good = useful(p)
        val potion = listOf(1) + POTIONS.mapIndexed { k, kind -> i(alive && Duel.canDrink(p) && good[k] && (b.potions.getOrNull(kind)?.let { Duel.doses(p, it.first) } ?: 0) > 0) }
        val moving = alive && free && !due // Naton1's: no move while the attack is ready
        val move = listOf(1, i(moving && adjacent(p, o!!)?.let { it != p.location } == true), i(moving && Duel.frozen(o!!) > 0 && !Duel.under(p, o!!)),
            i(moving && (2..7).any { d -> far(p, o!!, d)?.let { it != p.location } == true }), i(moving && diagonal(p, o!!)?.let { it != p.location } == true))
        val farcast = listOf(1) + (2..7).map { d -> i(alive && free && far(p, o!!, d)?.let { it != p.location } == true) }
        val pts = p.skills.prayerPoints > 0; val level = p.skills.getStaticLevel(Skills.PRAYER)
        val meleePossible = alive && (free || Duel.frozen(o!!) == 0 || meleeRange(p, o!!))
        val ov = b.overheads // the build's book's: protect from magic, missiles, melee and Smite, or the Deflects and Soul Split
        val prayer = mutableListOf(0, i(alive && pts && level >= ov[0].level), i(alive && pts && level >= ov[1].level),
            i(meleePossible && pts && level >= ov[2].level), i(alive && pts && b.smite && level >= b.smitePrayer.level && due))
        if (prayer.none { it == 1 }) prayer[0] = 1
        return linkedMapOf("attack" to attack, "melee" to melee, "mage" to mage, "potion" to potion,
            "food" to listOf(1, i(alive && hurt && Duel.count(p, b.food) > 0 && Duel.canEat(p))),
            "karambwan" to listOf(1, i(alive && hurt && Duel.count(p, b.combo) > 0 && Duel.canCombo(p))),
            "move" to move, "farcast" to farcast, "prayer" to prayer) +
            (if (step) mapOf("step" to listOf(1) + (1..16).map { k -> i(alive && free && stepTile(p, o!!, k) != null) }) else emptyMap()) +
            ("venge" to listOf(1, i(alive && s.venge && !venged(p) && vengeReady(p))))
    }

    // ---- a person's clicks ----

    /** One click of a choice, as a person makes it in the client: a wield, food, a potion (its kind), a karambwan, a
     *  prayer's toggle ([boost]: the attack's own prayer), the special bar on ([again]: the granite maul's second click)
     *  or off, Vengeance, a walk to a tile, a cast, the attack on the opponent. */
    sealed class Click {
        data class Wield(val id: Int) : Click()
        object Eat : Click()
        data class Drink(val kind: Int) : Click()
        object Combo : Click()
        data class Pray(val prayer: PrayerType, val boost: Boolean) : Click()
        data class Spec(val again: Boolean) : Click()
        object SpecOff : Click()
        object Venge : Click()
        data class Walk(val x: Int, val y: Int, val what: String) : Click()
        data class Cast(val spell: Int) : Click()
        /** The arms: a spell of the mage head's options from 3 on, by its book and id. */
        data class Spell(val book: SpellBookManager.SpellBook, val id: Int) : Click()
        object Attack : Click()
    }

    /** env_reset's `clicks`: a side's clicks a tick, [lo] every fight, or with [drawn] one of [lo]..[hi] drawn for
     *  each fight and side from the world's generator (a pair's own with `rolls`: Env draws it in the pair's scope). */
    class Budget(val lo: Int, val hi: Int, val drawn: Boolean) {
        fun draw(): Int = if (drawn) lo + core.tools.RandomFunction.RANDOM.nextInt(hi - lo + 1) else lo
        fun info(): Any = if (drawn) listOf(lo, hi) else lo
        companion object {
            /** An int, or [lo, hi]; null for none; null and a message for anything else. */
            fun of(v: Any?): Pair<Budget?, String?> = when {
                v == null -> null to null
                v is Number && v.toInt() >= 1 -> Budget(v.toInt(), v.toInt(), false) to null
                v is List<*> && v.size == 2 && v.all { it is Number } -> (v.map { (it as Number).toInt() }).let { (lo, hi) ->
                    if (lo < 1 || hi < lo) null to "clicks: [lo, hi] with 1 <= lo <= hi" else Budget(lo, hi, true) to null }
                else -> null to "clicks: an int of at least 1, or [lo, hi]"
            }
        }
    }

    /** The clicks [act] makes, in the order the game applies a tick's (Duel.act's): the attack's set (each piece not
     *  worn), food, potion, karambwan, the overhead, the attack's prayers, the special bar, Vengeance, a walk (which
     *  breaks the attack off), then the cast or the attack. Only the clicks that would do something now. */
    internal fun clicks(p: Player, s: Duel.Side, o: Player, act: List<Int>, step: Boolean = false, walk: Location? = null): List<Click> {
        val h = (if (step) STEP_HEADS else HEADS).keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val b = s.build
        val out = ArrayList<Click>()
        val attack = head("attack").takeIf { it in 1..5 } ?: 0
        val melee = if (attack == 3) head("melee").coerceIn(1, ITEMS + 11) else 0
        val spell = if (attack == 1) head("mage").coerceIn(1, 15) else 0
        val fighting = p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
        // the style's whole set, each piece not worn by its Wield or Wear click (Duel.act's gear head)
        loadout(b, attack, melee)?.forEach { id -> if (!p.equipment.containsItem(Item(id)) && p.inventory.containsItem(Item(id))) out.add(Click.Wield(id)) }
        val wields = out.isNotEmpty()
        // food, potion, karambwan: the duel's triple eat's order (a karambwan first would bar the other two this tick)
        if (head("food") == 1 && Duel.count(p, b.food) > 0) out.add(Click.Eat)
        POTIONS.getOrNull(head("potion") - 1)?.let { k -> b.potions.getOrNull(k)?.let { (ids, _) -> if (ids.any { Duel.count(p, it) > 0 }) out.add(Click.Drink(k)) } }
        if (head("karambwan") == 1 && Duel.count(p, b.combo) > 0) out.add(Click.Combo)
        when (val pr = head("prayer")) {
            in 1..3 -> b.overheads[pr - 1].let { if (!p.prayer.get(it)) out.add(Click.Pray(it, false)) }
            4 -> if (b.smite && !p.prayer.get(b.smitePrayer)) out.add(Click.Pray(b.smitePrayer, false))
        }
        if (attack > 0 && attack != TANK && p.skills.prayerPoints > 0) for (pr in prayers(b, attack))
            if (!p.prayer.get(pr) && p.skills.getStaticLevel(Skills.PRAYER) >= pr.level) out.add(Click.Pray(pr, true))
        // the special bar: on for a special (the granite maul's twice for melee 6), off for an ordinary attack
        if (attack > 0 && attack != TANK) {
            val special = melee >= 2 || attack == RANGED_SPECIAL
            if (special && !p.settings.isSpecialToggled) { out.add(Click.Spec(false)); if (melee == DOUBLE_MAUL) out.add(Click.Spec(true)) }
            else if (!special && p.settings.isSpecialToggled) out.add(Click.SpecOff)
        }
        if (head("venge") == 1 && s.venge) out.add(Click.Venge)
        if (walk != null) { out.add(Click.Walk(walk.x, walk.y, "walk")); return out } // a minigame's walk in place of the move (Bounty): its own tile, no fight zone
        val moved = if (Duel.frozen(p) == 0) destination(p, o, head("move"), head("farcast")) else null
        val to = moved ?: if (step && Duel.frozen(p) == 0) stepTile(p, o, head("step")) else null
        if (to != null) {
            val at = Duel.anchor(p)
            out.add(Click.Walk(to.x.coerceIn(at.x - Duel.RING, at.x + Duel.RING), to.y.coerceIn(at.y - Duel.RING, at.y + Duel.RING),
                if (moved == null) "step ${head("step")}" else "move ${head("move")}" + if (head("move") == 3) " farcast ${head("farcast")}" else ""))
            return out // the step breaks an attack off: the set and prayer are on, nothing goes out
        }
        when {
            attack == 1 && spell <= 2 -> if (Duel.castable(p, o, spell - 1)) out.add(Click.Cast(spell - 1))
            attack == 1 -> castOf(p, o, spell)?.let { out.add(Click.Spell(CASTS[spell - 3].first, it)) }
            attack > 1 && attack != TANK && (wields || !fighting) -> out.add(Click.Attack) // the tank's set goes on and nothing goes out
        }
        return out
    }

    /**
     * Applies [act] (one integer per head); on the game thread. Returns what it did.
     *
     * A choice is its clicks ([clicks]). With a budget ([Duel.Side.clicks]) a side makes at most that many a tick
     * and the rest carry to the next tick(s) in their order, so an attack after a switch waits for its wields; a choice
     * with clicks of its own replaces those still carried (a person decides again), one with none lets them go on.
     * Without a budget every click goes in this tick, as before.
     */
    fun act(a: Agent, p: Player, s: Duel.Side, act: List<Int>, step: Boolean = false, walk: Location? = null): String {
        val o = Duel.partner(p) ?: return "no opponent"
        if (Duel.dead(p) || Duel.dead(o)) return "the fight is over"
        val mine = clicks(p, s, o, act, step, walk)
        if (mine.isNotEmpty() || s.clicks == 0) { s.carried.clear(); s.carried.addAll(mine) }
        val b = s.build
        val did = ArrayList<String>()
        val fighting = p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
        var wielded = false
        var n = 0
        while (s.carried.isNotEmpty() && (s.clicks == 0 || n < s.clicks)) {
            n++
            when (val c = s.carried.removeFirst()) {
                is Click.Wield -> if (Duel.click(a, p, listOf(c.id), "Wield", "Wear")) wielded = true
                Click.Eat -> if (Duel.click(a, p, listOf(b.food), "Eat")) did.add("eat")
                is Click.Drink -> b.potions.getOrNull(c.kind)?.let { (ids, _) -> if (Duel.click(a, p, ids.reversed(), "Drink")) did.add("drink ${POTIONS.indexOf(c.kind) + 1}") } // the emptiest first
                Click.Combo -> if (Duel.click(a, p, listOf(b.combo), "Eat")) did.add("karambwan")
                is Click.Pray -> if (!p.prayer.get(c.prayer) && (!c.boost || (p.skills.prayerPoints > 0 && p.skills.getStaticLevel(Skills.PRAYER) >= c.prayer.level))) {
                    p.prayer.toggle(c.prayer) // the book's toggle puts off what it conflicts with
                    did.add("prayer ${c.prayer.name.lowercase()}")
                }
                // the bar on at the step's end when a wield went in this tick (it would put the bar off); a granite maul's goes out on the click
                is Click.Spec -> if (wielded) { if (c.again) s.respec2 = true else s.respec = true }
                    else if (!c.again && !p.settings.isSpecialToggled && p.settings.specialEnergy >= (Duel.macroCost(p.equipment[3]?.id) ?: Int.MAX_VALUE)) {
                        p.settings.toggleSpecialBar(); did.add("special")
                        if (fighting) content.interfaces.CombatTabInterface.instantSpec(p)
                    } else if (c.again && fighting && !p.settings.isSpecialToggled && p.equipment[3]?.id == Items.GRANITE_MAUL_4153 && p.settings.specialEnergy >= 50) {
                        p.settings.toggleSpecialBar(); content.interfaces.CombatTabInterface.instantSpec(p); did.add("special again")
                    }
                Click.SpecOff -> if (p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
                // Vengeance, a click on the Lunar book (MagicTabInterface), processed with the tick's packets before the attack goes out
                Click.Venge -> { a.send(Packet.IfAction(p, 155, 0, SpellBookManager.SpellBook.LUNAR.interfaceId, VENGE_BUTTON, -1)); did.add("venge") }
                is Click.Walk -> { a.send(Packet.WorldspaceWalk(p, c.x, c.y, false)); did.add(c.what) }
                is Click.Cast -> if (Duel.castable(p, o, c.spell)) { a.send(Packet.ComponentPlayerAction(p, o.index, SpellBookManager.SpellBook.ANCIENT.interfaceId, Duel.SPELLS[c.spell])); did.add("cast ${c.spell + 1}") }
                is Click.Spell -> if (Duel.castableSpell(p, o, c.book, c.id)) { a.send(Packet.ComponentPlayerAction(p, o.index, c.book.interfaceId, c.id)); did.add("cast ${c.book.name.lowercase()} ${c.id}") }
                // the last click, behind the wields that clear the attack; a special's waits for its bar at the step's end
                Click.Attack -> { if (s.respec) s.reattack = true else a.send(Packet.PlayerAttack(p, o)); did.add("attack") }
            }
        }
        if (wielded) did.add(0, "wield")
        if (s.clicks > 0) did.add("clicks $n of ${s.clicks}, ${s.carried.size} carried")
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    // ---- what it sees ----

    /** The rows of [observation]: what a minigame's start with. */
    internal fun observe0(p: Player, s: Duel.Side, e: Episodes.Episode, stepTicks: Int): LinkedHashMap<String, List<Double>> =
        LinkedHashMap(Duel.observe(p, s, e, stepTicks)).apply { put(FIGHT.name, fight(p, s)); put(KIT.name, kit(p, s)) }

    fun observe(p: Player, s: Duel.Side, e: Episodes.Episode, stepTicks: Int): Map<String, List<Double>> = observe0(p, s, e, stepTicks).apply {
        put(VENGE.name, venge(p)); put(CLICKS.name, listOf(if (s.clicks > 0) 1.0 / s.clicks else 0.0, s.carried.size / 8.0)); put(GEAR.name, gear(p, s))
        put(BUILD.name, build(p, s, Duel.partner(p)))
    }

    /** [p]'s build entry against [o], its focus (null: none in its view); [heal]: it can heal another player now. */
    internal fun build(p: Player, s: Duel.Side, o: Player?, heal: Boolean = false): List<Double> {
        val (most, freeze) = spells(p, s.build, s.arms)
        return BuildView.of(p, styles(p, o, s.build, most), freeze, heal)
    }
    /** [p]'s own sets against [o] (null: 0 for each) with magic's max hit [most], the strongest spell's it could cast (null: none, and no magic). */
    internal fun styles(p: Player, o: Player?, b: Duel.Build, most: Int?): List<Pair<Double, Int>> {
        val none = 0.0 to 0
        val sets = ownSets(p, o ?: return List(3) { none }, b)
        return sets.take(2) + (most?.let { sets[2].first to it } ?: none)
    }
    /** The max hit of the strongest spell [p] could cast now in [b] (its set for magic, its book, its level, its runes; of the
     *  mage head's options it has: [arms]), null for none, and whether one of them freezes. */
    internal fun spells(p: Player, b: Duel.Build, arms: Boolean): Pair<Int?, Boolean> {
        if (styleSet(b, 1) == null) return null to false
        val open = (0..1).mapNotNull { Duel.payable(p, it) } +
            if (arms) CASTS.flatMap { (book, ids) -> ids.mapNotNull { id -> (book.getSpell(id) as? CombatSpell)?.takeIf { Duel.payable(p, book, it) } } } else emptyList()
        return open.maxOfOrNull { it.getMaximumImpact(p, p, BattleState(p, p)) } to open.any { it is content.skill.magic.IceSpells }
    }
    /** What teammate [o] in [b] can attack in ([PlayerBuilds.mate]): the sets it holds, magic with a spell it could cast; and whether it can freeze. */
    internal fun mate(o: Player, b: Duel.Build): List<Double> {
        val (most, freeze) = spells(o, b, false)
        fun held(attack: Int) = loadout(b, attack)?.let { holds(o, it) } == true
        return PlayerBuilds.mate(o, listOf(held(3), held(2), held(1) && most != null)) + Duel.b(freeze)
    }

    private fun gear(p: Player, s: Duel.Side): List<Double> {
        val b = s.build
        fun heal(id: Int) = (Duel.HEALS[id] ?: 0) / 30.0
        val own = listOf(heal(b.food), if (b.combos > 0) heal(b.combo) else 0.0, (p.equipment[13]?.amount ?: 0) / 200.0) + (5..9).map { p.properties.bonuses[it] / 300.0 }
        val o = Duel.partner(p) ?: return own + listOf(0.0, 0.0)
        val (hit, most) = asWorn(o, p, platform.bots.minigames.Pvp.kit(o).ordinal, if (o.spellBookManager.spellBook == SpellBookManager.SpellBook.ANCIENT.interfaceId) 30 else 0)
        return own + listOf(hit, most / 99.0)
    }

    /** The hit chance and max hit of a swing of [a]'s at [v] with what it wears now, in [style] (0 melee, in its attack style; 1
     *  ranged; 2 magic, its max hit [spell]). */
    internal fun asWorn(a: Player, v: Player, style: Int, spell: Int = 0): Pair<Double, Int> {
        val ab = a.properties.bonuses
        fun level(sk: Int) = a.skills.getLevel(sk)
        fun pray(sk: Int) = a.prayer.getSkillBonus(sk)
        return when (style) {
            1 -> chance(attackRoll(level(Skills.RANGE), pray(Skills.RANGE), ab[4]), defenceRoll(v, 4)) to maxHit(level(Skills.RANGE), pray(Skills.RANGE), ab[14]).toInt()
            2 -> chance(attackRoll(level(Skills.MAGIC), pray(Skills.MAGIC), ab[3]), defenceRoll(v, 3)) to spell
            else -> { val t = a.properties.attackStyle.bonusType.coerceIn(0, 2)
                chance(attackRoll(level(Skills.ATTACK), pray(Skills.ATTACK), ab[t]), defenceRoll(v, t)) to maxHit(level(Skills.STRENGTH), pray(Skills.STRENGTH), ab[11]).toInt() }
        }
    }

    private fun venge(p: Player): List<Double> {
        val o = Duel.partner(p) ?: return List(VENGE.n) { 0.0 }
        fun recoil(x: Player) = x.equipment[12]?.id == Items.RING_OF_RECOIL_2550
        return listOf(Duel.b(venged(p)), max(0, p.getAttribute("vengeance_delay", -1) - GameWorld.ticks) / VENGE_DELAY.toDouble(), Duel.b(vengeReady(p)),
            Duel.b(vengeSeen(o)), if (recoil(p)) p.savedData.globalData.recoilDamage / 40.0 else 0.0, Duel.b(recoil(o)))
    }

    private fun build(b: Duel.Build) = BUILDS.map { Duel.b(it == b.name) } + Duel.b(b.tierDown)
    /** Whether [p] can cast the cast head's spell [k] at all: the book, the static level, runes left. */
    private fun canCast(p: Player, k: Int) = p.spellBookManager.spellBook == SpellBookManager.SpellBook.ANCIENT.interfaceId &&
        p.skills.getStaticLevel(Skills.MAGIC) >= (SpellBookManager.SpellBook.ANCIENT.getSpell(Duel.SPELLS[k])?.level ?: 99) && Duel.casts(p, k) > 0

    private fun kit(p: Player, s: Duel.Side): List<Double> {
        val b = s.build
        return build(b) + (1..3).map { a -> Duel.b(loadout(b, a)?.let { holds(p, it) } == true) } + SPECS.map { Duel.b(has(p, it)) } +
            (0..1).map { Duel.b(canCast(p, it)) } +
            listOf(Duel.b(PrayerType.PIETY in b.boosts || PrayerType.TURMOIL in b.boosts), Duel.b(b.eaglePrayer in b.styleBoosts), Duel.b(b.mysticPrayer in b.styleBoosts), Duel.b(b.smite)) +
            build(s.opp)
    }

    /** A macro task's kit in the macro heads' own terms (the task's `kit`, told to whoever plays or writes for it): each
     *  attack's set, the specials carried, the potion head's numbers. [mixed]: every build it draws from. */
    fun kit(b: Duel.Build, mixed: Boolean = false): String {
        if (mixed) return "Each side's build is drawn each fight from these four, its levels moved by up to 10, a quarter of the time its kit a tier " +
            "down (whip to dragon scimitar, Bandos to dragon, Infinity to mystic, ...), up to 3 food and 1 karambwan fewer, Smite open to every " +
            "build; the kit entry of the " +
            "observation says which build each side is. " + Duel.MIXED.joinToString(" ") { "${it.name.uppercase()}: ${kit(it)}" }
        fun n(id: Int) = core.cache.def.impl.ItemDefinition.forId(id).name
        fun set(a: Int) = loadout(b, a)?.joinToString(", ") { n(it) } ?: "none (closed)"
        val specs = SPECS.withIndex().filter { (_, w) -> w in b.sets.flatten() + b.items }.joinToString(", ") { (k, w) -> "melee ${k + 2}: ${n(w)}" }
        val pots = POTIONS.withIndex().mapNotNull { (k, kind) -> b.potions.getOrNull(kind)?.takeIf { it.second > 0 }?.let { "${k + 1}: ${n(it.first[0])} x${it.second}" } }
        return "attack 1 (magic) wears: ${set(1)}; attack 2 (ranged): ${set(2)}; attack 3 (melee): ${set(3)}; specials: ${specs.ifEmpty { "none" }}" +
            (b.ammo?.let { "; ${it.second} ${n(it.first)} in the ammo slot whatever is worn" } ?: "") +
            ". Potions by the potion head's number: ${pots.joinToString(", ")}. Food: ${b.foods} ${n(b.food)}; karambwan: ${b.combos} ${n(b.combo)}." +
            (if (b.runes.isEmpty()) "" else " Runes: ${b.runes.joinToString(", ") { "${it.second} ${n(it.first)}" }}.") +
            " Prayers${if (b.curses) " (the Ancient Curses)" else ""}: ${(b.boosts + b.styleBoosts).joinToString(", ") { it.name.lowercase().replace('_', ' ') }}${if (b.smite) ", ${b.smitePrayer.name.lowercase().replace('_', ' ')}" else ""}." +
            " Stats: ${b.stats.entries.joinToString(", ") { "${it.key} ${it.value}" }}."
    }

    internal fun boost(prayers: List<PrayerType>, skill: Int) = prayers.sumOf { pr -> pr.bonuses.filter { it.skillId == skill }.sumOf { it.bonus } }
    /** 2009scape's attack roll (MeleeSwingHandler and its kin) without stance and set effects. */
    internal fun attackRoll(level: Int, mult: Double, bonus: Int) = (floor(level + mult * level) + 8) * (bonus + 64)
    internal fun maxHit(level: Int, mult: Double, strength: Int) = floor(0.5 + (floor(level + mult * level) + 8) * (strength + 64) / 640.0)
    /** [v]'s defence roll against attack bonus type [type] (0-2 stab, slash, crush, 3 magic, 4 ranged), as it stands. */
    private fun defenceRoll(v: Player, type: Int): Double {
        val d = v.skills.getLevel(Skills.DEFENCE).toDouble()
        var eff = floor(d + v.prayer.getSkillBonus(Skills.DEFENCE) * d)
        if (type == 3) { val m = v.skills.getLevel(Skills.MAGIC).toDouble(); eff = floor(eff * 0.3 + floor(m + v.prayer.getSkillBonus(Skills.MAGIC) * m) * 0.7 + 8) }
        else eff += 8
        return eff * (v.properties.bonuses[type + 5] + 64)
    }
    internal fun chance(a: Double, d: Double) = if (a > d) 1 - (d + 2) / (2 * (a + 1)) else a / (2 * (d + 1))
    /** The bonuses [p] would have with [set] put on over what it wears. */
    internal fun bonusesWith(p: Player, set: List<Int>): IntArray {
        val w = (0 until 14).mapNotNull { sl -> p.equipment[sl]?.let { sl to it.id } }.toMap().toMutableMap()
        for (id in set) {
            val sl = Duel.slot(id); if (sl < 0) continue
            w[sl] = id
            if (sl == 3 && twoHanded(id)) w.remove(5)
            if (sl == 5 && w[3]?.let { twoHanded(it) } == true) w.remove(3)
        }
        return IntArray(15).also { a -> for (id in w.values) Duel.bonuses(id).forEachIndexed { i, v -> if (i < 15) a[i] += v } }
    }
    /** Each own set's hit chance and max hit against [o] now: melee, ranged, magic (ice barrage's). */
    private fun ownSets(p: Player, o: Player, b: Duel.Build): List<Pair<Double, Int>> = (1..3).map { attack ->
        val set = loadout(b, if (attack == 1) 3 else if (attack == 2) 2 else 1) ?: return@map 0.0 to 0
        val bo = bonusesWith(p, set)
        when (attack) {
            1 -> { val type = (0..2).maxByOrNull { bo[it] }!!
                chance(attackRoll(p.skills.getLevel(Skills.ATTACK), boost(b.boosts, Skills.ATTACK), bo[type]), defenceRoll(o, type)) to
                    maxHit(p.skills.getLevel(Skills.STRENGTH), boost(b.boosts, Skills.STRENGTH), bo[11]).toInt() }
            2 -> { val pr = prayers(b, 2)
                chance(attackRoll(p.skills.getLevel(Skills.RANGE), boost(pr, Skills.RANGE), bo[4]), defenceRoll(o, 4)) to
                    maxHit(p.skills.getLevel(Skills.RANGE), boost(pr, Skills.RANGE), bo[14]).toInt() }
            else -> { val pr = prayers(b, 1)
                val spell = SpellBookManager.SpellBook.ANCIENT.getSpell(Duel.SPELLS[0]) as? CombatSpell
                chance(attackRoll(p.skills.getLevel(Skills.MAGIC), boost(pr, Skills.MAGIC), bo[3]), defenceRoll(o, 3)) to
                    (spell?.getMaximumImpact(p, o, BattleState(p, o)) ?: 0) }
        }
    }

    private fun fight(p: Player, s: Duel.Side): List<Double> {
        val o = Duel.partner(p) ?: return List(FIGHT.n) { 0.0 }
        val mine = Duel.log(p); val theirs = Duel.log(o)
        fun recent(l: List<Duel.Swing>, f: (Duel.Swing) -> Boolean) = l.takeLast(RECENT).count(f).toDouble() / RECENT
        fun model(m: (List<Duel.Swing>, (Duel.Swing) -> Boolean) -> Double) =
            STYLES.indices.map { k -> m(theirs) { it.style == k } } + STYLES.indices.map { k -> m(mine) { it.style == k } } + m(theirs) { it.prayer != it.style }
        fun prayed(m: (List<Duel.Swing>, (Duel.Swing) -> Boolean) -> Double) =
            STYLES.indices.map { k -> m(mine) { it.prayer == k } } + STYLES.indices.map { k -> m(theirs) { it.prayer == k } } + m(mine) { it.prayer == it.style }
        // the fight-long shares from one pass over each log: a pass a column, every step, was a tenth of a duel world's
        // game thread late in long fights. Counts: each style, each prayer, prayer off the style, prayer on it.
        fun tally(l: List<Duel.Swing>) = IntArray(8).also { c -> for (sw in l) {
            if (sw.style in 0..2) c[sw.style]++; if (sw.prayer in 0..2) c[3 + sw.prayer]++; if (sw.prayer != sw.style) c[6]++ else c[7]++ } }
        val tm = tally(mine); val tt = tally(theirs)
        fun share(c: Int, l: List<Duel.Swing>) = if (l.isEmpty()) 0.0 else c.toDouble() / l.size
        val hitModel = STYLES.indices.map { share(tt[it], theirs) } + STYLES.indices.map { share(tm[it], mine) } + share(tt[6], theirs)
        val prayModel = STYLES.indices.map { share(tm[3 + it], mine) } + STYLES.indices.map { share(tt[3 + it], theirs) } + share(tm[7], mine)
        val fightLong = listOf(min(theirs.size / 20.0, 1.0)) + hitModel.take(6) + hitModel[6] + min(mine.size / 20.0, 1.0) + prayModel
        val last = model(::recent) + prayed(::recent)
        val seen = STYLES.indices.flatMap { k ->
            val sw = theirs.lastOrNull { it.style == k } ?: return@flatMap listOf(0.0, 0.0)
            listOf(chance(sw.roll.toDouble(), defenceRoll(p, if (k == 2) 3 else if (k == 1) 4 else sw.bonusType.coerceIn(0, 2))), sw.max / 99.0)
        }
        fun immune(x: Player) = x.timers.getTimer("frozen:immunity")?.let { max(0, it.nextExecution - GameWorld.ticks) } ?: 0
        fun st(sk: Int) = p.skills.getStaticLevel(sk)
        val most = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).map { st(it) + floor(st(it) * 0.15).toInt() + 5 } +
            (st(Skills.RANGE) + floor(st(Skills.RANGE) * 0.1).toInt() + 4) + st(Skills.MAGIC)
        val dest = p.walkingQueue.queue.peekLast()?.let { cheb(p.location, it.x, it.y) } ?: 0
        return fightLong + last + ownSets(p, o, s.build).flatMap { (hit, most) -> listOf(hit, most / 99.0) } + seen +
            listOf(Duel.pending(p).toDouble() / max(1, o.skills.maximumLifepoints), Duel.landing(p) / 8.0, immune(p) / 32.0, immune(o) / 32.0,
                ((s.dealtTotal + 1.0) / (s.takenTotal + 1.0)).coerceIn(0.5, 2.0) / 2.0,
                Duel.b(stepSwings(theirs, s).any { it.prayer == it.style }), Duel.b(stepSwings(mine, s).any { it.prayer == it.style }),
                Duel.b(meleeRange(p, o)), Duel.b(p.walkingQueue.isMoving), Duel.b(o.walkingQueue.isMoving), min(dest, 7) / 7.0) +
            listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC).mapIndexed { k, sk -> p.skills.getLevel(sk).toDouble() / max(1, most[k]) } +
            (0..1).map { Duel.b(Duel.castable(p, o, it)) }
    }

    /** The swings of [l] that went out in the last step (since the one before it ended: [Duel.Side.last]). */
    private fun stepSwings(l: List<Duel.Swing>, s: Duel.Side) = l.filter { it.tick >= s.last }

    // ---- what a trainer's reward terms read (info "shape", Naton1's) ----

    /** This step's signals for Naton1's reward terms: prayer correctness both ways (each swing +-its attack speed / 5),
     *  the freeze each side gained (ticks), and no prayer points left. On the game thread, after [Duel.watch]. */
    fun shape(p: Player, s: Duel.Side): Map<String, Any?> {
        val o = Duel.partner(p) ?: return emptyMap()
        val fm = Duel.frozen(p); val fo = Duel.frozen(o)
        val out = linkedMapOf<String, Any?>(
            "protected" to stepSwings(Duel.log(o), s).sumOf { (if (it.prayer == it.style) 1.0 else -1.0) * it.speed / 5.0 },
            "hit_off" to stepSwings(Duel.log(p), s).sumOf { (if (it.prayer != it.style) 1.0 else -1.0) * it.speed / 5.0 },
            "frozen_me" to max(0, fm - s.frozeMe), "frozen_opp" to max(0, fo - s.frozeOpp),
            "no_prayer" to (p.skills.prayerPoints <= 0))
        s.frozeMe = fm; s.frozeOpp = fo
        return out
    }
}

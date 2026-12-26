package platform.live

import content.minigame.duel.DuelSession
import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.accounts.Characters
import platform.accounts.AccountTables
import platform.accounts.LoginTokens
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import platform.rl.Duel
import platform.rl.Seat
import java.io.File
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The Ladder: a head-to-head benchmark of bots in rated duels at the Duel Arena, on a world with world.ladder (Express
 * and the dev world). Each bot runs on its entrant's own machine and steps its character through the seat API
 * ([STEP]: env_seat and env_step in duel_macro's space); a live model plays through the world's MCP with a player's
 * tools, and a person ([KINDS] player) at the game client. The world never runs an entrant's code or weights.
 *
 * Two duel tasks, each bracket a ladder of its own ([ladders]):
 * - [KITS]: a kit of the kernel's kit table (platform.rl.Duel.KITS), drawn each match, the same on both sides;
 * - [BYOK]: each side's own kit, named when it queues and sealed: the other side sees it once the fight is on. A kit is a
 *   loadout as the kernel writes one (Build::text, platform.rl.Duel.loadout), of any equippable items and the kit
 *   table's supplies ([ALLOWED]), worth at most its bracket's coins at the Grand Exchange's prices
 *   ([BRACKETS]; a cap in coins buys only what the exchange prices and the kit table's own pieces: [budgeted]), fought at
 *   the seven combat levels it names, which add up to at most its bracket's level budget, with every quest the kit table names done.
 * For the match the world dresses both sides and sets the stats (platform.rl.Seat: the character's own gear, stats and
 * quests kept first and put back however the duel ends, the bank never touched); while seated nothing of the kit can be
 * traded, dropped or banked.
 *
 * An entrant is an account's, and what plays is one of its versions ([enter]): frozen, its driver kind, declared model,
 * harness, code (a tag or hash of its prompt or bot) and budget, and its declared spend a game (dollars, tokens,
 * GPU-seconds). Any change to those is a new version, which starts unrated; every version stays listed, each rated on its
 * own, and an entrant plays at most [MAX_VERSIONS] of them on a ladder a season ([mayPlay]). Versions are kept beside the
 * accounts ([TABLE]). The queue ([join]) pairs two entrants of a ladder, or an entrant with an anchor of the season's
 * frozen panel ([ANCHORS]): the Duel Arena bots' fighter at its best, held at 1000, and the released model while the seat
 * server answers (in a [BYOK] bracket both in the bracket's own frozen kit, [anchorKit]). An anchor takes a version's match
 * while fewer than [ANCHOR_SHARE] of its matches on the ladder were an anchor's, and a match it waited [WAIT_TICKS] for.
 * An anchor plays through house characters, its bodies ([Anchor.body], up to [BODIES]), each one match at a time and in
 * the world only for it: logged in when a match wants it and logged out once the match has put its own state back.
 *
 * Each match's result comes from the duel's fight record (platform.live.Fights) by [record] and is kept per ladder for
 * the [SEASON] (data/logs/live/ladder-season-<n>.json: every pair's wins and draws, the live ratings and the latest
 * matches). A version's live rating is Glicko's ([glicko]: a rating and its deviation, moved by each result as it comes
 * in); the season's standing is the Bradley-Terry fit of every result at once, the duel ratings' (Ratings.fitPairs,
 * research/rl/rs_rl/record.py's elo and elo_ci), with 95% intervals. The scripted anchor ([SCRIPTED]) is 1000 in both.
 */
object Ladder {
    const val TABLE = "academy_ladder_entrants"
    /** Entrants an account holds. */
    const val MAX = 10
    /** The season: its tables and its version cap are its own. A ladder whose rules hold from the last season
     *  ([CARRIED]) carries its results into this one. */
    const val SEASON = 2
    /** Versions of one entrant that play on one ladder a season. */
    const val MAX_VERSIONS = 3
    /** An entrant's driver kinds, by the key it registers with. */
    val KINDS = linkedMapOf("bot" to "written bot", "policy" to "trained policy", "model" to "live model", "player" to "player at the client")
    /** The share of a version's matches on a ladder played against the anchor panel, at least while an anchor is free. */
    const val ANCHOR_SHARE = 0.25
    /** Ticks an entrant waits for another before an anchor takes the match. */
    const val WAIT_TICKS = 100
    /** Ticks a match may run, from its start, before it is called off unrated. */
    @Volatile internal var maxTicks = 3000
    /** The seat API's tool: a bot's or a policy's step. */
    const val STEP = "ladder_step"

    /** Whether this world plays the Ladder's matches (world.ladder: Express and the dev world). */
    val on: Boolean get() = ServerConfigParser.tomlData?.getBoolean("world.ladder") == true

    // ---- the duel tasks and their brackets ----

    const val KITS = "duel-kits"
    const val BYOK = "duel-byok"
    /** The ladders whose rules the season left as they were: [KITS] (the own-kit brackets took the Bench's levels). */
    private val CARRIED = setOf(KITS)
    /** A [BYOK] bracket: its tab's name, what a kit is worth at most at the Grand Exchange's prices (null: no cap), and the
     *  most its seven combat levels (Attack, Defence, Strength, Hitpoints, Ranged, Prayer, Magic) may add up to. */
    class Bracket(val tab: String, val gold: Long?, val levels: Int)
    /** [BYOK]'s brackets, a ladder each ("duel-byok/10m"): the Bench's duel-byok brackets, one table for both
     *  (research/rl/rs_rl/byok.py BRACKETS, its LADDER by these keys). */
    val BRACKETS = linkedMapOf("1m" to Bracket("<1M", 1_000_000L, 350), "10m" to Bracket("<10M", 10_000_000L, 450),
        "100m" to Bracket("<100M", 100_000_000L, 560), "max" to Bracket("Max", null, 7 * 99))
    /** A kit's combat levels, in Build::text's order, by name. */
    fun levels(att: Int, def: Int, str: Int, hp: Int, ranged: Int, prayer: Int, magic: Int) =
        linkedMapOf("Attack" to att, "Defence" to def, "Strength" to str, "Hitpoints" to hp, "Ranged" to ranged, "Prayer" to prayer, "Magic" to magic)
    /** Ways to spend each capped bracket's levels, as the kit builder offers them; a kit names any levels its bracket's
     *  budget holds. */
    val SPENDS = linkedMapOf(
        "1m" to linkedMapOf("pure" to levels(70, 1, 85, 80, 61, 52, 1), "zerker" to levels(60, 45, 75, 75, 1, 52, 42), "main" to levels(60, 60, 60, 60, 40, 52, 18)),
        "10m" to linkedMapOf("pure" to levels(75, 1, 99, 99, 99, 52, 25), "zerker" to levels(70, 45, 99, 89, 1, 52, 94), "main" to levels(75, 70, 75, 70, 50, 70, 40)),
        "100m" to linkedMapOf("pure" to levels(99, 1, 99, 99, 99, 70, 93), "zerker" to levels(99, 45, 99, 99, 54, 70, 94), "main" to levels(90, 90, 90, 90, 70, 70, 60)))
    val MAXED = levels(99, 99, 99, 99, 99, 99, 99)
    /** The ways the kit builder offers to spend [ladder]'s levels: its [SPENDS], or every level 99 where the budget holds it. */
    fun spends(ladder: String): Map<String, Map<String, Int>> =
        if (bracket(ladder).levels >= MAXED.values.sum()) linkedMapOf("max" to MAXED) else SPENDS.getValue(ladder.removePrefix("$BYOK/"))
    /** Every ladder a match is played on: [KITS], and a [BYOK] ladder a bracket ("duel-byok/10m"). */
    fun ladders(): List<String> = listOf(KITS) + BRACKETS.keys.map { "$BYOK/$it" }
    fun arenas(): List<String> = ladders()
    fun bracket(ladder: String): Bracket = BRACKETS[ladder.removePrefix("$BYOK/")] ?: throw ToolError("bracket is one of ${BRACKETS.keys.joinToString()}")
    private fun budget(ladder: String) = bracket(ladder).gold
    private fun coins(n: Long) = "%,d".format(n)

    /** A ladder's tab on the tables: Fixed Gear, or a bracket's ("<1M"). */
    fun tab(ladder: String): String = if (ladder == KITS) "Fixed Gear" else bracket(ladder).tab

    /** What a ladder is, in a line. */
    fun about(ladder: String): String = when {
        ladder == KITS -> "Both sides wear the same preset kit, drawn each match: pure, zerker, rune pure, med, void, main, tribrid, NH or F2P."
        else -> bracket(ladder).let { k ->
            if (k.gold == null) "Any Gear, Any Value, Maxed Stats" else "Any Gear under ${short(k.gold)} value, ${k.levels} total combat skill points"
        }
    }

    /** The pieces and supplies a [BYOK] kit is made of: any equippable item (an equipment slot of 0-13) but Stealing
     *  Creation's own and Daemonheim's ([daemonheim]), which no player takes out of their arena or dungeon, and the kit
     *  table's supplies (its runes, every dose of its potions, the foods). */
    val ALLOWED: Set<Int> by lazy {
        core.cache.def.impl.ItemDefinition.getDefinitions().keys.filter {
            Duel.slot(it) in 0..13 && !content.minigame.stealingcreation.StealingCreation.isArenaItem(it) && !daemonheim(it)
        }.toSet() + SUPPLIES
    }
    /** Dungeoneering's own tiers: smithed, woven, tanned, fletched and carved in Daemonheim, none of them taken out of it. */
    private val DAEMONHEIM_TIERS = Regex("(Novite|Bathus|Marmaros|Kratonite|Fractite|Zephyrium|Argonite|Katagon|Gorgonite|Promethium|Primal|Salve|" +
        "Wildercress|Blightleaf|Roseblood|Bryll|Duskweed|Soulbell|Ectocloth|Runic|Spiritbloom|Celestial|Protoleather|Subleather|Paraleather|" +
        "Archleather|Dromoleather|Spinoleather|Gallileather|Stegoleather|Megaleather|Tyrannoleather|Sagittarian|Tangle|Seeping|Utuku|Spinebeam|" +
        "Bovistrangler|Thigat|Corpsethorn|Entgallow|Blood spindle|Grave creeper)\\b(?! amulet).*")
    /** Whether [id] never leaves Daemonheim, so no player outside wears it: a bound piece ("... (b)"), a piece of one of its
     *  tiers, or an untradeable of its block of ids from 17000 to 18800 (its staves, boots, wards and boss drops) but the
     *  ring of kinship. Its rewards (the chaotics, gravite) are worn outside and stay. rs_rl.byok.daemonheim is this one. */
    fun daemonheim(id: Int): Boolean {
        val def = Duel.def(id)
        val name = def.name ?: return false
        return name.endsWith(" (b)") || DAEMONHEIM_TIERS.matches(name) ||
            (id in 17_000..18_800 && !def.getConfiguration(core.game.system.config.ItemConfigParser.TRADEABLE, false) && name != "Ring of kinship")
    }
    /** The kit table's supplies: what [ALLOWED] holds that is not worn. */
    private val SUPPLIES: Set<Int> by lazy {
        (Duel.KITS.flatMap { b -> b.runes.map { it.first } + b.potions.flatMap { it.first } + listOf(b.food, b.combo) } + Duel.HEALS.keys + POTIONS.flatten()).toSet()
    }
    /** Every piece the kit tables wear or carry: the duel kits and their tiers down, and the defenders a party's kits wear
     *  (the best one its levels allow: the seats' gear draw, rs_rl's kernel kits.rs defender). */
    private val TABLE_PIECES: Set<Int> by lazy {
        Duel.KITS.flatMap { listOf(it, down(it)) }.flatMap { it.sets.flatten() + it.items + listOfNotNull(it.ammo?.first) }.toSet() +
            setOf(content.item.Defenders.DRAGON, content.item.Defenders.AVERNIC)
    }
    /** Whether a kit of a budget in coins may hold [id]: the Grand Exchange lists it (PriceIndex's rows) at a market's price
     *  (Values.priced), or the kit table wears it (the fire cape, the Barrows gloves and the defenders among its few
     *  untradeables: the anchor kits need them). A price no one trades at (high alchemy's, a store's) would make the best untradeable gear
     *  nearly free. The corrupt Vesta's longsword, the kit table's too, is out: untradeable, with Vesta's longsword's bonuses
     *  at a seventh of its price. rs_rl.byok's list is this one (kernel-golden/byok_list.txt). */
    fun budgeted(id: Int): Boolean = (id in TABLE_PIECES && id != org.rs09.consts.Items.CORRUPT_VESTAS_LONGSWORD_13923) || (platform.market.Values.onExchange(Duel.def(id)) && id in platform.market.Values.priced)
    /** The quests a [BYOK] kit has done for its match: every one the kit table names, so each of its pieces is worn. */
    private val QUESTS: List<String> by lazy { Duel.KITS.flatMap { it.quests }.distinct() }
    private val SKILLS = linkedMapOf("Attack" to Skills.ATTACK, "Defence" to Skills.DEFENCE, "Strength" to Skills.STRENGTH, "Hitpoints" to Skills.HITPOINTS,
        "Ranged" to Skills.RANGE, "Prayer" to Skills.PRAYER, "Magic" to Skills.MAGIC)
    private val BOOKS = setOf("modern", "ancient", "lunar")

    /** One item's worth in coins: the Grand Exchange's guide price, its high alchemy value for an item the exchange does not
     *  list, for one worth nothing there its [store] value, then its [statPrice] (tests set it). */
    @Volatile internal var price: (Int) -> Long = { id -> core.game.ge.PriceIndex.getValue(id).toLong().takeIf { it > 0 } ?: unlisted(id) }
    /** The price of a piece the exchange does not list (rs_rl.byok's too, through gear_data.txt): its [alch] value, else
     *  its [store] value, else its [statPrice]. */
    fun unlisted(id: Int): Long = alch(id).takeIf { it > 0 } ?: store(id).takeIf { it > 0 } ?: statPrice(id)
    /** A piece's alchemy price in a kit: its config's kit price, else its high alchemy value without the payout cap (a
     *  market's limit on what alchemy pays out, not what the piece is worth). */
    fun alch(id: Int): Long = Duel.def(id).let { d ->
        d.getConfiguration<Int?>(core.game.system.config.ItemConfigParser.KIT_PRICE, null)?.toLong()
            ?: d.getConfiguration(core.game.system.config.ItemConfigParser.HIGH_ALCHEMY, Math.rint(d.cost * 0.6).toInt()).toLong() }
    /** An item's store value: its config's shop price, else its definition's value (what a store asks), else 0. No shop of
     *  this world sells an equippable piece the exchange values at nothing (the diary rewards, the rings of kinship, the
     *  costumes are given), so a store's price is the only one there is. */
    fun store(id: Int): Long = Duel.def(id).getConfiguration<Int?>(core.game.system.config.ItemConfigParser.SHOP_PRICE, null)?.toLong()
        ?: Duel.def(id).value.toLong().coerceAtLeast(0)
    /** A piece with no exchange, alchemy or store price takes a stat-equivalent price, so no piece with combat bonuses is
     *  free in every budget: the guide (item-values.json, platform.market.Values) of the cheapest tradeable item of its slot
     *  whose combat bonuses sum to at least its own, else of the dearest tradeable item of that slot; 0 for a piece with no
     *  combat bonus. The sum is of the attack bonuses, the defence bonuses with Summoning's, melee strength, magic damage and
     *  ranged strength (bonuses 0-11, 13 and 14: not Prayer's). Ties go to the lower id. */
    fun statPrice(id: Int): Long {
        val own = combat(id)
        if (own.all { it == 0 }) return 0
        val slot = Duel.slot(id); val need = own.sum()
        val tradeable = GUIDED.filter { Duel.slot(it) == slot }
        val guide = { it: Int -> platform.market.Values.changed[it] ?: 0 }
        return (tradeable.filter { combat(it).sum() >= need }.minWithOrNull(compareBy({ guide(it) }, { it }))
            ?: tradeable.maxWithOrNull(compareBy<Int>({ guide(it) }).thenByDescending { it }))?.let { guide(it).toLong() } ?: 0
    }
    private fun combat(id: Int): List<Int> = Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.BONUS, IntArray(15))
        .let { b -> ((0..11) + listOf(13, 14)).map { b.getOrElse(it) { 0 } } }
    /** Every tradeable equippable item with a guide: [statPrice]'s candidates. */
    private val GUIDED: List<Int> by lazy {
        platform.market.Values.changed.filter { (id, v) -> v > 0 && Duel.slot(id) in 0..13 && Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.TRADEABLE, false) }.keys.toList()
    }
    /** [price]s asked in the last minute (the exchange's are a database read each): a kit's worth is summed at each click
     *  of the kit builder. */
    private val prices = ConcurrentHashMap<Int, Pair<Long, Long>>()
    @Volatile private var pricesOf: Any? = null
    fun priceOf(id: Int, now: Long = System.currentTimeMillis()): Long {
        if (pricesOf !== price) { prices.clear(); pricesOf = price }
        prices[id]?.let { (v, at) -> if (now - at < 60_000L) return v }
        return price(id).also { prices[id] = it to now }
    }

    /** What [b] is worth: each piece once, and every stack (ammunition, runes, potions, food) whole. */
    fun worth(b: Duel.Build): Long {
        val stacks = listOfNotNull(b.ammo) + b.runes + b.potions.map { it.first[0] to it.second } + listOf(b.food to b.foods, b.combo to b.combos)
        return (b.sets.flatten() + b.items).distinct().sumOf { priceOf(it) } + stacks.filter { it.second > 0 }.sumOf { (id, n) -> priceOf(id) * n }
    }

    /** [b] as a [BYOK] bracket fights it: its own combat levels, the kit table's quests, its steps open. */
    internal fun inBracket(b: Duel.Build, name: String = "byok"): Duel.Build = Duel.Build(name, SKILLS.keys.associateWith { b.stats[it] ?: 1 }, b.sets, b.food, b.foods, b.combo, b.combos,
        b.potions, b.boosts, quests = QUESTS, spellbook = b.spellbook, steps = true, ammo = b.ammo, runes = b.runes, smite = b.smite, styleBoosts = b.styleBoosts,
        items = b.items, attributes = b.attributes, ring = true, curses = b.curses)

    /** The curses a kit's boosts may name: the saps, the leeches and Turmoil (the Deflects and Soul Split are the prayer
     *  head's, and the duel has no use for Protect Item, Berserker, Deflect Summoning or Wrath). */
    private val CURSE_BOOSTS = (PrayerType.SAP_WARRIOR.ordinal..PrayerType.SAP_SPIRIT.ordinal) + (PrayerType.LEECH_ATTACK.ordinal..PrayerType.LEECH_SPECIAL_ATTACK.ordinal) +
        PrayerType.TURMOIL.ordinal

    /** Checks [b] (in its bracket: [inBracket]) for a [BYOK] ladder with [budget] (null: none) and [levels] and returns its
     *  worth; why not: a [ToolError]. Its seven combat levels are 1-99 each (Hitpoints at least 10) and add up to at most
     *  [levels]; every piece and supply is [ALLOWED], and under a budget each piece [budgeted]; each piece is worn in its own slot at the kit's levels,
     *  no set wears two in one slot or a two-handed weapon with a shield; what it carries fits the pack's 28 slots; its book
     *  is one its levels reach (Lunar asks 40 Defence) and its prayers too, all from one prayer book (the curses' boosts
     *  the saps, leeches and Turmoil). */
    fun check(b: Duel.Build, budget: Long?, levels: Int): Long {
        fun name(id: Int) = Duel.def(id).name
        fun lv(s: String) = b.stats.getValue(s)
        SKILLS.keys.firstOrNull { lv(it) !in 1..99 }?.let { throw ToolError("$it ${lv(it)}: a combat level is 1 to 99") }
        if (lv("Hitpoints") < 10) throw ToolError("Hitpoints ${lv("Hitpoints")}: Hitpoints is at least 10")
        SKILLS.keys.sumOf(::lv).let { if (it > levels) throw ToolError("the kit's combat levels add up to $it; the bracket's budget is $levels") }
        val gear = (b.sets.flatten() + b.items).distinct()
        val stacks = listOfNotNull(b.ammo) + b.runes + b.potions.filter { it.second > 0 }.map { it.first[0] to it.second } +
            listOf(b.food to b.foods, b.combo to b.combos).filter { it.second > 0 }
        if (b.sets.isEmpty() || b.sets.size > 4 || b.sets.any { it.size > 12 } || b.items.size > Duel.ITEMS) throw ToolError("a kit has 1-4 sets of at most 12 pieces and at most ${Duel.ITEMS} items")
        (gear + stacks.map { it.first }).firstOrNull { it !in ALLOWED }?.let { throw ToolError("${name(it)} ($it) is neither an equippable item nor one of the kit table's supplies") }
        stacks.firstOrNull { it.second !in 0..10_000 }?.let { throw ToolError("${name(it.first)}: 0 to 10,000") }
        if (b.foods > 0 && b.food !in Duel.HEALS) throw ToolError("food is one of ${Duel.HEALS.keys.joinToString { name(it) }}")
        if (b.combos > 0 && b.combo != org.rs09.consts.Items.COOKED_KARAMBWAN_3144) throw ToolError("the combo food is the cooked karambwan")
        for (id in gear + listOfNotNull(b.ammo?.first)) {
            if (Duel.slot(id) !in 0..13) throw ToolError("${name(id)} is not worn")
            for ((s, i) in SKILLS) Duel.def(id).getRequirement(i).let { if (it > lv(s)) throw ToolError("${name(id)} asks $it $s; the kit has ${lv(s)}") }
            if (budget != null && !budgeted(id)) throw ToolError("${name(id)} ($id) has no price on the Grand Exchange, so no budget in coins buys it: only a bracket with no cap takes it")
        }
        for ((k, set) in b.sets.withIndex()) {
            val slots = set.map { Duel.slot(it) }
            if (slots.size != slots.distinct().size) throw ToolError("gear ${k + 1} wears two pieces in one slot")
            if (5 in slots && set.any { Duel.def(it).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false) }) throw ToolError("gear ${k + 1}: a two-handed weapon and a shield")
        }
        val carried = (b.sets.drop(1).flatten() + b.items).filter { it !in b.sets[0] }.distinct().size + b.potions.sumOf { it.second } + b.runes.size + b.foods + b.combos
        if (carried > 28) throw ToolError("the kit carries $carried slots' worth; the pack has 28")
        if (b.spellbook !in BOOKS) throw ToolError("book is one of ${BOOKS.joinToString()}")
        if (b.spellbook == "lunar" && lv("Defence") < 40) throw ToolError("the Lunar book asks 40 Defence (Lunar Diplomacy)")
        for (pr in b.boosts + b.styleBoosts + listOfNotNull(b.smitePrayer.takeIf { b.smite })) {
            if (pr.isCurse != b.curses) throw ToolError("${pr.displayName()} is not in the ${if (b.curses) "Ancient Curses" else "standard prayer book"} (curses=${if (b.curses) 1 else 0})")
            if (b.curses && pr in b.boosts && pr.ordinal !in CURSE_BOOSTS) throw ToolError("a curses kit's boosts are the saps, the leeches and Turmoil")
            if (pr.level > lv("Prayer") || pr.defenceReq > lv("Defence")) throw ToolError("${pr.displayName()} asks ${pr.level} Prayer${if (pr.defenceReq > 0) " and ${pr.defenceReq} Defence" else ""}")
        }
        val w = worth(b)
        if (budget != null && w > budget) throw ToolError("the kit is worth ${coins(w)} coins at the Grand Exchange's prices; the bracket's budget is ${coins(budget)}")
        return w
    }

    /** A [BYOK] kit from its text (Build::text) for [ladder], checked ([check]): the kit and its worth. */
    fun seal(text: String, ladder: String): Pair<Duel.Build, Long> {
        val b = Duel.loadout(text.trim()) ?: throw ToolError("kit: a loadout as the kernel's Build::text writes it (stats=...;sets=...;items=...;food=IDxN;combo=IDxN;pots=...;boosts=...;eagle=0;mystic=0;smite=0;ammo=IDxN;runes=0;book=modern;quests=, then ;curses=1 for the Ancient Curses)")
        val k = inBracket(b)
        return k to check(k, budget(ladder), bracket(ladder).levels)
    }

    /** [b] a tier down (Duel.TIER_DOWN), pieces and item heads alike. */
    private fun down(b: Duel.Build): Duel.Build {
        fun swap(id: Int) = Duel.TIER_DOWN[id] ?: id
        return Duel.Build(b.name + " (a tier down)", b.stats, b.sets.map { s -> s.map(::swap) }, b.food, b.foods, b.combo, b.combos, b.potions, b.boosts,
            quests = b.quests, spellbook = b.spellbook, ammo = b.ammo, runes = b.runes, smite = b.smite, styleBoosts = b.styleBoosts, items = b.items.map(::swap), attributes = b.attributes,
            curses = b.curses)
    }

    /** The anchors' kit on a [BYOK] ladder and its worth, frozen for the season at its first match there: of the kit
     *  table's kits and each a tier down, at its own levels, the one worth most that passes [check]; null when none does. */
    fun anchorKit(ladder: String): Pair<Duel.Build, Long>? {
        synchronized(anchorCache) { if (ladder in anchorCache) return anchorCache[ladder] }
        val all = Duel.KITS.flatMap { listOf(it, down(it)) }.map { inBracket(it, it.name) }
        val named = synchronized(this) { anchorKits[ladder] }
        val pick = if (named != null) all.firstOrNull { it.name == named }?.let { it to worth(it) }
            else all.mapNotNull { k -> try { k to check(k, budget(ladder), bracket(ladder).levels) } catch (_: ToolError) { null } }.maxByOrNull { it.second }
        synchronized(anchorCache) { anchorCache[ladder] = pick }
        if (named == null && pick != null) { synchronized(this) { anchorKits[ladder] = pick.first.name }; saver.execute { save() } }
        return pick
    }
    private val anchorCache = HashMap<String, Pair<Duel.Build, Long>?>()

    private val NAME = Regex("[a-z0-9][a-z0-9 ._@-]{0,23}")
    private const val FIELD = 80

    // ---- the house's Bench bots ----

    /** The account the house's Bench bots are entered under ([BENCH_TOOL]): no player's (a name has no '@'). A Bench bot
     *  is a model-written bot.py from a Bench session, named by its board row ("claude-opus-5-5@max"); its code runs on our
     *  side as the Bench runs it (rs_rl.ladderbots: its own process, no network, the step clock), never the model live. */
    const val BENCH = "@bench"
    const val BENCH_TOOL = "ladder_bench"
    /** Whether [entrant] (a version's id) is a Bench bot of the house. */
    fun bench(entrant: String?): Boolean = entrant?.startsWith("$BENCH/") == true
    /** Where [benchCharacters] are kept, a name a line, so a restart still knows them. */
    private val benchFile = File("data/logs/live/ladder-bench.txt")
    /** The characters that play the house's Bench bots ([BENCH_TOOL]). */
    internal val benchCharacters: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().also { s ->
        try { if (benchFile.isFile) s.addAll(benchFile.readLines().filter { it.isNotBlank() }) } catch (_: Exception) {}
    }
    /** [character] plays a Bench bot of the house: remembered, in [benchFile] too. */
    internal fun benched(character: String) {
        if (benchCharacters.add(character)) try { benchFile.parentFile?.mkdirs(); benchFile.appendText("$character\n") } catch (_: Exception) {}
    }
    /** A Bench bot's character as a Duel Tournament's house entrant ([Tournaments.house]): the version it plays, and the
     *  ladders it has queued on with the kit it sealed on each (null: duel-kits', handed out). */
    class Benched(val entrant: String, val kits: Map<String, Pair<Duel.Build, Long>?>, @Volatile var at: Long)
    /** What each Bench bot's character last queued for ([BENCH_TOOL]), by character: its version, each ladder's kit. */
    private val benchSeats = ConcurrentHashMap<String, Benched>()
    /** How long a Bench bot counts as played after its last call: rs_rl.ladderbots asks every second while it waits,
     *  so one gone quiet (stopped, retired) gets no tournament seat. */
    const val BENCH_QUIET_MS = 5 * 60_000L
    /** The house's Bench bots a Duel Tournament may seat, each one's character, version and the ladders it plays: those
     *  whose bot answered within [BENCH_QUIET_MS]. */
    fun benchBots(now: Long = System.currentTimeMillis()): Map<String, Benched> = benchSeats.filterValues { now - it.at < BENCH_QUIET_MS }
    /** [character] queued Bench bot [entrant] on [ladder] in [kit]. */
    internal fun benchQueued(character: String, entrant: String, ladder: String, kit: Pair<Duel.Build, Long>?, now: Long = System.currentTimeMillis()) {
        val was = benchSeats[character]?.takeIf { it.entrant == entrant }?.kits.orEmpty()
        benchSeats[character] = Benched(entrant, was + (ladder to kit), now)
    }

    /** Whether [character] is one of the house's: an anchor's body or a Bench bot's. It fights for a Duel Tournament
     *  entrant and is no player: the hiscores rank none of them (Hiscores.build). */
    fun house(character: String): Boolean = Live.key(character).let { c -> c in benchCharacters || ANCHORS.any { a -> (0 until BODIES).any { a.body(it) == c } } }
    /** Whether [character] plays a Bench bot: one of the house's characters for them, or a side of a Bench bot's match
     *  or queue now, or a seat of a Bench confirmation run of a model's bot (LeagueReplays). What it plays never reaches RL training, cloning or a training opponent (platform.rl.People,
     *  Fights' `learn`, the env episodes' logs): a Bench bot is evaluated, never learned from. */
    fun benchPlays(character: String): Boolean = Live.key(character).let { c ->
        c in benchCharacters || bench(matches[c]?.of(c)?.entrant) || bench(queue[c]?.entrant) || LeagueReplays.modelSeat(c)
    }
    /** Whether a match of [entrant]'s may reach RL training: not the scripted anchor's (no person's play) and not a Bench bot's. */
    fun learnable(entrant: String?): Boolean = entrant != SCRIPTED && !bench(entrant)

    /** One anchor of the season's frozen panel: its entrant id, its first characters, the stem its further bodies are
     *  named by ([body]), its name and what drives it. Every body is the anchor, rated as one; a body plays one match at a
     *  time and is in the world only for it ([anchorFor]). */
    class Anchor(val id: String, val characters: List<String>, private val stem: String, val name: String, val kind: String, val model: String, val harness: String) {
        /** Its [n]th body (from 0): its first characters, then the stem numbered on (a name of at most 12 letters). */
        fun body(n: Int): String = characters.getOrNull(n) ?: "$stem${n + 1}"
        /** Its bodies: [BODIES], the model's no more than the fight service seats at once (Fights.max; the seat server
         *  answers every seat of a tick in one batch). */
        fun bodies(): List<String> = (0 until if (id == MODEL) minOf(BODIES, platform.agent.Fights.max()) else BODIES).map(::body)
    }
    /** The bodies an anchor has at most, so a flood of the queue makes no more characters than this. */
    const val BODIES = 32
    const val SCRIPTED = "anchor:scripted"
    const val MODEL = "anchor:model"
    val ANCHORS = listOf(
        Anchor(SCRIPTED, listOf("anchor_bot", "anchor_bot2", "anchor_bot3"), "anchor_bot", "Scripted bots", "scripted bot", "none", "the Duel Arena bots' fighter, elite, in the kit"),
        Anchor(MODEL, listOf("anchor_model"), "anchor_mdl", "Released model", "our RL", platform.agent.Fights.MODEL, "the seat server"),
    )

    /** What a version spends a game, as declared: dollars, tokens, GPU-seconds (null: not said). */
    data class Spend(val dollars: Double?, val tokens: Long?, val gpuSeconds: Double?) {
        fun view(): Map<String, Any?> = linkedMapOf("dollars" to dollars, "tokens" to tokens, "gpu_seconds" to gpuSeconds)
    }

    /** One version of an entrant, frozen: what it is and what it declares. */
    class Entrant(val account: String, val name: String, val version: Int, val kind: String, val model: String, val harness: String, val code: String,
                  val budget: String, val spend: Spend, val created: Long) {
        /** The entrant, whatever the version. */
        val entrant get() = "$account/$name"
        /** This version, as the tables rate it. */
        val id get() = "$entrant@$version"
        fun same(o: Entrant) = kind == o.kind && model == o.model && harness == o.harness && code == o.code && budget == o.budget && spend == o.spend
        fun view(): Map<String, Any?> = linkedMapOf("entrant" to id, "name" to name, "version" to version, "account" to account, "kind" to KINDS[kind],
            "declared" to linkedMapOf("model" to model, "harness" to harness, "code" to code, "budget" to budget), "spend_per_game" to spend.view())
    }

    // ---- entrants and their versions: beside the accounts (the login tokens' database) ----

    private val known = ConcurrentHashMap<String, Pair<Entrant?, Long>>()
    private const val CACHE_MS = 60_000L

    private val db = AccountTables { _, s ->
        s.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (account VARCHAR(12) NOT NULL, name VARCHAR(24) NOT NULL, version INT NOT NULL, kind VARCHAR(8) NOT NULL, model VARCHAR($FIELD) NOT NULL, harness VARCHAR($FIELD) NOT NULL, code VARCHAR($FIELD) NOT NULL, budget VARCHAR($FIELD) NOT NULL, dollars DOUBLE, tokens BIGINT, gpu_seconds DOUBLE, created BIGINT NOT NULL, PRIMARY KEY (account, name, version))")
    }

    private fun row(r: java.sql.ResultSet): Entrant {
        fun <T> maybe(v: T) = if (r.wasNull()) null else v
        return Entrant(r.getString(1), r.getString(2), r.getInt(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getString(8),
            Spend(maybe(r.getDouble(9)), maybe(r.getLong(10)), maybe(r.getDouble(11))), r.getLong(12))
    }
    private const val COLUMNS = "account, name, version, kind, model, harness, code, budget, dollars, tokens, gpu_seconds, created"

    /** [account]'s entrants, every version, oldest first. */
    fun entrants(account: String): List<Entrant> = db { c ->
        c.prepareStatement("SELECT $COLUMNS FROM $TABLE WHERE account = ? ORDER BY name, version").use { s ->
            s.setString(1, Live.key(account)); s.executeQuery().use { r -> generateSequence { if (r.next()) row(r) else null }.toList() }
        }
    } ?: emptyList()

    /** The version [id] ("<account>/<name>@<version>"), or null. */
    fun entrant(id: String, now: Long = System.currentTimeMillis()): Entrant? {
        known[id]?.let { (e, at) -> if (now - at < CACHE_MS) return e }
        val e = id.substringAfterLast('@').toIntOrNull()?.let { v ->
            db { c ->
                c.prepareStatement("SELECT $COLUMNS FROM $TABLE WHERE account = ? AND name = ? AND version = ?").use { s ->
                    s.setString(1, id.substringBefore('/')); s.setString(2, id.substringAfter('/').substringBeforeLast('@')); s.setInt(3, v)
                    s.executeQuery().use { r -> if (r.next()) row(r) else null }
                }
            }
        }
        known[id] = e to now
        return e
    }

    /** Registers [raw] for [account]: its latest version when what it declares is unchanged, else a new version (the
     *  first, or the next), frozen and unrated. Why not: a [ToolError]. */
    fun enter(account: String, raw: String, kind: String, model: String, harness: String, code: String, budget: String, spend: Spend,
              now: Long = System.currentTimeMillis()): Entrant {
        val name = raw.trim().lowercase()
        if (!NAME.matches(name)) throw ToolError("an entrant's name is 1-24 letters, digits, spaces, - and _")
        if (kind !in KINDS) throw ToolError("kind is one of ${KINDS.keys.joinToString()} (${KINDS.entries.joinToString { "${it.key}: ${it.value}" }})")
        for ((k, v) in mapOf("model" to model, "harness" to harness, "code" to code, "budget" to budget)) if (v.length > FIELD) throw ToolError("$k: at most $FIELD characters")
        if (listOfNotNull(spend.dollars, spend.tokens?.toDouble(), spend.gpuSeconds).any { it < 0 || it.isNaN() }) throw ToolError("a spend is a number, 0 or more")
        val acct = Live.key(account)
        val have = entrants(acct)
        val latest = have.filter { it.name == name }.maxByOrNull { it.version }
        if (latest == null && acct != BENCH && have.map { it.name }.distinct().size >= MAX) throw ToolError("an account has at most $MAX entrants")
        val e = Entrant(acct, name, (latest?.version ?: 0) + 1, kind, model.trim(), harness.trim(), code.trim(), budget.trim(), spend, now)
        if (latest != null && latest.same(e)) return latest
        db { c ->
            c.prepareStatement("INSERT INTO $TABLE ($COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").use {
                it.setString(1, acct); it.setString(2, name); it.setInt(3, e.version); it.setString(4, kind); it.setString(5, e.model); it.setString(6, e.harness)
                it.setString(7, e.code); it.setString(8, e.budget)
                if (spend.dollars == null) it.setNull(9, java.sql.Types.DOUBLE) else it.setDouble(9, spend.dollars)
                if (spend.tokens == null) it.setNull(10, java.sql.Types.BIGINT) else it.setLong(10, spend.tokens)
                if (spend.gpuSeconds == null) it.setNull(11, java.sql.Types.DOUBLE) else it.setDouble(11, spend.gpuSeconds)
                it.setLong(12, now)
                it.executeUpdate()
            }
        } ?: throw ToolError("this world keeps no accounts")
        known[e.id] = e to now
        return e
    }

    // ---- the queue and the matches (game thread) ----

    /** A version queued on [ladder] by [character], with its sealed kit and its worth on a [BYOK] ladder. */
    class Entry(val entrant: String, val character: String, val ladder: String, val kit: Duel.Build?, val worth: Long?, val since: Int)
    /** One side of a match: who, which character, the kit it fights in and that kit's worth. */
    class Side(val entrant: String, val character: String, val kit: Duel.Build, val worth: Long?)
    class Match(val id: String, val ladder: String, val a: Side, val b: Side, val start: Int) {
        /** the tick the duel's fight began (its countdown over); 0 before */
        var fightAt = 0
        /** ticks in a row neither side has been in a duel */
        var gone = 0
        /** the scripted anchor's fighter, by its character */
        val fighters = HashMap<String, platform.rl.Scripted.Fighter>()
        /** why the match does not count, when something outside it ended it (the seat server's model gave up) */
        var void: String? = null
        /** the tick its duel ended (0 before), and its winner's entrant: null for none (a timed-out duel) */
        var endedAt = 0
        var winner: String? = null
        /** the winner's character: two sides of one entrant (a tournament's house pair, the scripted anchor on both) told apart */
        var won: String? = null
        /** the duel's latest fight record (platform.live.Fights), for its replay */
        var fight: Map<String, Any?>? = null
        /** why it did not count, once it is over (null: rated) */
        var unrated: String? = null
        /** what is told of its end: a tournament's bracket ([Tournaments]) takes its result */
        var then: ((Match) -> Unit)? = null
        fun sides() = listOf(a, b)
        fun of(character: String) = sides().firstOrNull { it.character == character }
        fun foe(character: String) = sides().firstOrNull { it.character != character }
    }

    private val queue = LinkedHashMap<String, Entry>()
    private val matches = LinkedHashMap<String, Match>()
    /** The last match each character played, as it ended. */
    private val last = HashMap<String, Map<String, Any?>>()
    private var nextId = 0L
    /** Whether the anchors are offered (tests turn them off to pair two entrants). */
    @Volatile internal var anchoring = true

    /** [character]'s account's entrant named [name], at [version] (default its latest), or why not (off the game thread:
     *  the accounts' database). */
    fun mine(character: String, name: String, version: Int? = null): Entrant {
        val all = entrants(Characters.owner(Live.key(character))).filter { it.name == name.trim().lowercase() }
        if (all.isEmpty()) throw ToolError("no entrant ${name.trim()} on your account: ladder_enter registers one")
        return if (version == null) all.maxByOrNull { it.version }!! else all.firstOrNull { it.version == version } ?: throw ToolError("${name.trim()} has versions ${all.joinToString { it.version.toString() }}")
    }

    /** [character] queues for [e] on [ladder], in [kit] (a [BYOK] ladder's, sealed: [seal]) worth [worth]. On the game thread. */
    fun join(character: String, e: Entrant, ladder: String, kit: Duel.Build? = null, worth: Long? = null) {
        val c = Live.key(character)
        if (ladder !in ladders()) throw ToolError("ladder is one of ${ladders().joinToString()}")
        if ((kit != null) != ladder.startsWith(BYOK)) throw ToolError(if (kit == null) "kit: a $BYOK ladder fights in the kit you name" else "kit: $KITS hands out the kit")
        if (c in matches) throw ToolError("you are in a Ladder match already")
        Repository.getPlayerByName(c)?.takeIf { it.isActive } ?: throw ToolError("your character is not in the world: call login", "not_logged_in")
        val played = versionsIn(ladder, e.entrant) - setOfNotNull(queue[c]?.entrant)
        if (e.id !in played && played.size >= MAX_VERSIONS) throw ToolError("${e.name} has played $MAX_VERSIONS versions on $ladder this season (${played.sorted().joinToString { it.substringAfterLast('@') }}): queue one of those")
        queue[c] = Entry(e.id, c, ladder, kit, worth, GameWorld.ticks)
    }

    fun leave(character: String) { queue.remove(Live.key(character)) }

    /** The matches being fought now. On the game thread. */
    internal fun now(): List<Match> = matches.values.distinct()

    /** Where [character] stands on the Ladder: queued, in a match, and its last match. The foe's kit shows once the fight is
     *  on. On the game thread. */
    fun state(character: String): Map<String, Any?> {
        val c = Live.key(character)
        val q = queue[c]?.let { linkedMapOf("entrant" to it.entrant, "ladder" to it.ladder, "kit_worth" to it.worth, "waited_ticks" to GameWorld.ticks - it.since) }
        val m = matches[c]?.let { m ->
            val me = m.of(c)!!; val foe = m.foe(c)!!
            linkedMapOf("match" to m.id, "ladder" to m.ladder, "entrant" to me.entrant, "foe" to foe.character, "foe_entrant" to foe.entrant,
                "state" to if (m.fightAt == 0) "starting: the duel's countdown" else "fighting",
                "kit" to me.kit.kit(), "foe_kit" to (if (m.fightAt == 0) "sealed until the fight" else foe.kit.kit()),
                "how" to "A bot or policy: $STEP each tick. A live model: fight ${foe.character} with your tools (player_option Fight, special, prayer, inventory_option Eat). A player: at the game client.")
        }
        return linkedMapOf("queued" to q, "match" to m, "last" to last[c])
    }

    /** Whether fewer than [ANCHOR_SHARE] of [entrant]'s matches on [ladder] would be an anchor's after this one, were it not one. */
    internal fun anchorDue(entrant: String, ladder: String): Boolean {
        var all = 0; var anchored = 0
        synchronized(this) {
            for ((k, c) in pairs[ladder].orEmpty()) {
                val x = k.substringBefore('\t'); val y = k.substringAfter('\t')
                if (x != entrant && y != entrant) continue
                all += c.sum()
                if ((if (x == entrant) y else x).startsWith("anchor:")) anchored += c.sum()
            }
        }
        return anchored < ANCHOR_SHARE * (all + 1)
    }

    /** Whether [p] can start a match now: in the world, off Tutorial Island (its players are held still), in no duel, not
     *  seated in a kit, alive, no familiar out. */
    internal fun free(p: Player?): Boolean = p != null && p.isActive && platform.agent.Tutorial.done(p) && p.getExtension<DuelSession>(DuelSession::class.java) == null &&
        !Seat.seated(p) && p.skills.lifepoints > 0 && !p.familiarManager.hasFamiliar() &&
        // one on its way out (an anchor's body dismissed after its last match) is still active for a few ticks: a duel it
        // started then would end at its logout with no winner
        p.name !in Repository.disconnectionQueue

    /** Pairs the queue (each tick): an anchor for a version due one, else another entrant of the ladder, else an anchor
     *  once it has waited [WAIT_TICKS]. A version due an anchor whose body is on its way ([anchorFor]: a login, a few
     *  ticks) waits for it, up to [WAIT_TICKS]. */
    internal fun pair() {
        for (e in queue.values.toList()) {
            if (e.character !in queue) continue // paired with one before it this tick
            val p = Repository.getPlayerByName(e.character)
            if (p == null || !p.isActive) { queue.remove(e.character); continue }
            // a tournament's house entrant still in its bracket waits there for its next round
            if (!free(p) || Tournaments.holds(e.character)) continue
            val waited = GameWorld.ticks - e.since
            if (anchorDue(e.entrant, e.ladder)) {
                val a = anchorFor(e)
                if (a != null) { if (takeable(e)) start(e, null, a); continue }
                if (coming(e) && waited < WAIT_TICKS) continue
            }
            val o = queue.values.firstOrNull { o -> o !== e && o.ladder == e.ladder && meet(o.entrant, e.entrant) && free(Repository.getPlayerByName(o.character)) && !Tournaments.holds(o.character) }
            if (o != null) { if (takeable(e) && takeable(o)) start(e, o, null); continue }
            if (waited >= WAIT_TICKS) anchorFor(e)?.let { if (takeable(e)) start(e, null, it) }
        }
    }

    /** Whether [a] and [b] (account/name@version each) may meet: no entrant itself, nor two of one person's; the Bench's models do. */
    private fun meet(a: String, b: String) = a.substringBeforeLast('@') != b.substringBeforeLast('@') && (bench(a) || a.substringBefore('/') != b.substringBefore('/'))

    /** Whether a match may take [p] to the arena from where it stands: only as a teleport spell could (not from deep
     *  Wilderness, a teleblock, a minigame or a dungeon, whose zones refuse and say why). Their kit is dressed where they
     *  stand and their own state put back at the arena, so a match from one of those would carry its items out or save a
     *  death there. */
    internal fun mayTake(p: Player): Boolean = p.zoneMonitor.teleport(0, null)

    /** [x] matched: true if a match may take it ([mayTake]); else it leaves the queue, told why. */
    private fun takeable(x: Entry): Boolean {
        val p = Repository.getPlayerByName(x.character) ?: return false
        if (mayTake(p)) return true
        queue.remove(x.character)
        p.sendMessage("The Ladder can't take you to the arena from here: you leave its queue.")
        return false
    }

    /** Starts [e]'s match against [o] or the anchor [a] (its character), off the queue. On the game thread. */
    private fun start(e: Entry, o: Entry?, a: Pair<Anchor, String>?, drawn: Duel.Build? = if (e.ladder == KITS) draw() else null) {
        queue.remove(e.character); o?.let { queue.remove(it.character) }; a?.let { called.remove(it.second) }
        fun side(x: Entry) = Side(x.entrant, x.character, drawn ?: x.kit!!, x.worth)
        val foe = o?.let(::side) ?: a!!.let { (anchor, ch) -> if (drawn != null) Side(anchor.id, ch, drawn, null) else anchorKit(e.ladder)!!.let { (k, w) -> Side(anchor.id, ch, k, w) } }
        val m = Match("${System.currentTimeMillis()}-${nextId++}", e.ladder, side(e), foe, GameWorld.ticks)
        duel(m)
        matches[m.a.character] = m; matches[m.b.character] = m
    }

    /** [KITS]' kit for a match, from the kit table (tests set it). */
    @Volatile internal var draw: () -> Duel.Build = { Duel.KITS[java.util.Random().nextInt(Duel.KITS.size)] }

    /** A match's duel: both sides into their kits and a friendly duel under its rules, with no rules or stake screens (tests set it). */
    @Volatile internal var duel: (Match) -> Unit = { m -> fight(m) }

    private fun fight(m: Match) {
        val pa = Repository.getPlayerByName(m.a.character)!!; val pb = Repository.getPlayerByName(m.b.character)!!
        for (p in listOf(pa, pb)) { p.interfaceManager.close(); p.dialogueInterpreter.close() }
        val rules = if (m.ladder == KITS) m.a.kit.arenaRules else emptyArray()
        try { Seat.take(pa, m.a.kit); Seat.take(pb, m.b.kit); DuelSession.academyStart(pa, pb, *rules) }
        catch (t: Throwable) { Seat.leave(pa); Seat.leave(pb); throw t } // no duel: neither keeps the kit where they stand
        for ((p, foe) in listOf(pa to m.b, pb to m.a)) p.sendMessage("The Ladder: a ${m.ladder} duel against ${name(foe.entrant)}; your own gear, stats and bank come back when it ends.")
        // the released model plays its side through the seat server, as a person's AI hands a duel over (fight duel); a
        // tournament may seat it on either side
        m.sides().firstOrNull { it.entrant == MODEL }?.let { s -> worker.execute {
            try { platform.agent.Fights.start(s.character, "duel", platform.agent.Fights.Until(null, null, null, false)) }
            catch (e: Exception) { Agents.onGame { m.void = "the seat server did not take the model's side: ${e.message}" } }
        } }
    }

    /** Each tick: the queue paired, the scripted anchor's step, a match nobody is in any more called off, and the anchors'
     *  bodies with nothing to play logged out. */
    fun tick() {
        if (!on) return
        if (queue.isNotEmpty()) { askSeats(); pair() }
        for (m in matches.values.distinct()) {
            val sides = m.sides().map { Repository.getPlayerByName(it.character) }
            val d = sides.firstNotNullOfOrNull { it?.getExtension<DuelSession>(DuelSession::class.java) }
            if (d != null && d.fightState == 1 && m.fightAt == 0) m.fightAt = GameWorld.ticks
            if (m.fightAt != 0 && d?.fightState == 1) m.sides().forEachIndexed { i, s ->
                val p = sides[i] ?: return@forEachIndexed
                val foe = sides[1 - i] ?: return@forEachIndexed
                if (s.entrant == SCRIPTED) platform.rl.Scripted.act(m.fighters.getOrPut(s.character) {
                    platform.rl.Scripted.Fighter(platform.bots.minigames.MinigameBot(p, platform.bots.minigames.duel.DuelArenaBots.profile(platform.bots.minigames.duel.DuelRole.MAIN,
                        platform.bots.minigames.Competence.ELITE)), platform.bots.minigames.duel.DuelRole.MAIN, s.kit)
                }, foe)
                if (s.entrant == MODEL && m.void == null) platform.agent.Fights.sessions[s.character]?.let { fs ->
                    if (fs.ended != null && fs.result == null) m.void = "the seat server stopped playing the model: ${fs.ended}"
                }
            }
            m.gone = if (sides.any { it?.getExtension<DuelSession>(DuelSession::class.java) != null }) 0 else m.gone + 1
            when {
                // its fight's record (Fights, with the replay) comes in within a tick or two of the duel's end
                m.endedAt != 0 && GameWorld.ticks - m.endedAt >= 3 -> close(m, m.void ?: if (m.winner == null) "the duel timed out with no winner" else null)
                m.endedAt == 0 && m.gone > 10 -> close(m, "the duel ended with no result")
                m.endedAt == 0 && GameWorld.ticks - m.start > maxTicks -> close(m, "no result in $maxTicks ticks")
            }
        }
        dismiss()
    }

    /** A Ladder match's duel is over (DuelSession.leave): [winner] beat [loser] (a death, a forfeit, a logout after a hit
     *  landed), or no one won (null: a logout before one). On the game thread. */
    fun duelled(winner: Player?, loser: Player) {
        val m = matches[Live.key(loser)] ?: return
        if (m.endedAt != 0) return
        m.endedAt = GameWorld.ticks
        m.winner = winner?.let { m.of(Live.key(it))?.entrant }
        m.won = winner?.let { Live.key(it) }
    }

    /** A finished fight (Fights.end's record) of a Ladder match's two sides: its replay. On the game thread. */
    fun fought(rec: Map<String, Any?>) {
        if (rec["kind"] != "duel") return
        matches[rec["a"]?.toString()]?.takeIf { it.of(rec["b"]?.toString() ?: "") != null }?.fight = rec
    }

    /** [m] is over: its duel's winner, or [unrated]: why it does not count. */
    private fun close(m: Match, unrated: String?) {
        for (s in m.sides()) matches.remove(s.character, m)
        // a duel still going (no result in [maxTicks]) ends as a timed-out one: both out of the arena, their own back
        m.sides().firstNotNullOfOrNull { s -> Repository.getPlayerByName(s.character)?.let { p -> p.getExtension<DuelSession>(DuelSession::class.java)?.let { p to it } } }
            ?.let { (p, d) -> d.leave(p, 1); p.teleport(if (m.then != null) content.minigame.duel.Tournament.LOBBY_LANDING else core.tools.RandomFunction.getRandomElement(content.minigame.duel.DuelArea.RESPAWN_LOCATIONS)) }
        val ticks = if (m.fightAt == 0) 0 else (if (m.endedAt != 0) m.endedAt else GameWorld.ticks) - m.fightAt
        val kits = m.sides().associate { it.entrant to (it.worth?.let { w -> "${it.kit.name}, worth ${coins(w)}" } ?: it.kit.name) }
        val replay = m.fight?.takeIf { it["replay"] == true }?.get("id")?.toString()
        val winner = m.winner
        // a tournament's house pair (anchor against anchor) fills seats: no rating moves on it
        val house = m.a.entrant.startsWith("anchor:") && m.b.entrant.startsWith("anchor:")
        val rated = unrated == null && !house
        val detail = mapOf("match" to m.id, "kits" to kits, "left" to (m.fight?.get("left") as? Map<*, *>)?.get(m.sides().firstOrNull { it.entrant == winner }?.character),
            "sides" to m.sides().associate { it.character to it.entrant })
        if (rated) record(m.ladder, m.a.entrant, m.b.entrant, winner, ticks, replay, detail = detail)
        // a tournament's every round goes on the League's record, unrated ones too, so its replay plays the whole bracket
        else if (m.then != null) LeagueReplays.ladder(m.ladder, m.a.entrant, m.b.entrant, winner, ticks, replay, System.currentTimeMillis(), detail, null, null)
        val rec = linkedMapOf("match" to m.id, "ladder" to m.ladder, "a" to m.a.entrant, "b" to m.b.entrant, "winner" to winner,
            "outcome" to if (unrated != null) "no contest" else "won by $winner", "rated" to rated,
            "note" to (unrated ?: if (house) "the house's own pair: unrated" else null), "ticks" to ticks, "kits" to kits, "replay" to replay)
        for (s in m.sides()) last[s.character] = rec
        m.unrated = unrated
        for (s in m.sides()) {
            // a side the duel let go of with its kit still on (called off before the duel took it in) has its own back
            Repository.getPlayerByName(s.character)?.takeIf { it.getExtension<DuelSession>(DuelSession::class.java) == null }?.let { Seat.leave(it) }
            // a bot's seat ends with its match (a seat ends itself at a death; a logout or a forfeit leaves it open)
            if (platform.rl.Env.episode(s.character)?.let { it.seat && !it.done } == true)
                worker.execute { try { platform.agent.Tools.all.first { it.name == "env_seat" }.run(mapOf("player" to s.character, "end" to true)) } catch (_: Exception) {} }
        }
        m.then?.invoke(m)
    }

    /** A tournament's match ([Tournaments]): [a] against [b] on [ladder], each side in its kit (duel-kits: the bracket's,
     *  the same on both), started now and rated as any match; [then] is told
     *  how it ended. On the game thread. */
    fun bracketMatch(ladder: String, a: Side, b: Side, then: (Match) -> Unit): Match {
        queue.remove(a.character); queue.remove(b.character); called.remove(a.character); called.remove(b.character)
        val m = Match("${System.currentTimeMillis()}-${nextId++}", ladder, a, b, GameWorld.ticks)
        m.then = then
        duel(m)
        matches[m.a.character] = m; matches[m.b.character] = m
        return m
    }

    /** [character]'s Ladder match now, if any. */
    fun matchOf(character: String): Match? = matches[Live.key(character)]

    /** What an entrant id is called on the tables. */
    internal fun name(id: String): String = ANCHORS.firstOrNull { it.id == id }?.name ?: shown(id)

    /** A version's id ("<account>/<name>@<v>") as the tables say it: its entrant's name, whatever the version (a name may
     *  hold an '@' itself). */
    fun shown(id: String): String = id.substringAfter('/').let { if ('@' in it) it.substringBeforeLast('@') else it }

    /** The entrant a version's id is of ("<account>/<name>"); an anchor's id is its own. */
    private fun entrantOf(id: String): String = if ('/' in id) id.substringBeforeLast('@') else id

    /** A lobby champion's id ("anchor:champion:<name>"): champions are no Ladder entrants, so a season file's results of
     *  one are dropped when it is read ([read]) and a tournament's history of one when Tournaments reads its own. */
    const val CHAMPION = "anchor:champion:"
    fun champion(id: String) = id.startsWith(CHAMPION)

    // ---- the anchors' bodies ----

    /** A body called for a match: who it is held for (a queued character, or a tournament's seat) and the tick that last
     *  asked for it. */
    private class Call(var who: String, var asked: Int)
    /** Bodies called and not yet in their match, by body. */
    private val called = HashMap<String, Call>()
    /** Bodies logging in, off the game thread. */
    private val logging = ConcurrentHashMap.newKeySet<String>()
    internal val bodiesLoggingIn: Boolean get() = logging.isNotEmpty()
    /** The tick an anchor's body last failed to log in, by anchor: none of it is called for [WAIT_TICKS] after. */
    private val failed = ConcurrentHashMap<String, Int>()
    /** Whether the seat server answers ([askSeats]; tests set it). */
    @Volatile internal var modelUp = false
    @Volatile private var askedAt = 0L

    /** The anchor [character] is a body of, if any. */
    fun anchorOf(character: String): Anchor? = ANCHORS.firstOrNull { a -> a.bodies().contains(character) }

    /** The anchors that may play [entrant] on [ladder] now, fewest games against it there first: each where it has a kit
     *  (a [BYOK] ladder's anchor kit), the model while the seat server answers and the fight service seats one more. */
    private fun panel(entrant: String, ladder: String): List<Anchor> = ANCHORS.filter { a ->
        (a.id != MODEL || modelOpen()) &&
            (ladder == KITS || anchorKit(ladder) != null)
    }.sortedBy { a -> synchronized(this) { pairs[ladder]?.get(key(a.id, entrant))?.sum() ?: 0 } }

    /** Whether the released model can take one more match: the seat server answers and the fight service seats one more. */
    internal fun modelOpen(): Boolean = modelUp && platform.agent.Fights.running() + called.keys.count { anchorOf(it)?.id == MODEL } < platform.agent.Fights.max()

    /** Whether body [b] can start a match now: in the world, off Tutorial Island (a new body leaves it), free. */
    private fun ready(b: String): Boolean {
        if (b in matches) return false
        val p = Repository.getPlayerByName(b) ?: return false
        if (!platform.agent.Tutorial.done(p) && !Seat.seated(p)) platform.agent.Tutorial.skip(p)
        return free(p)
    }

    /** Whether body [b] can be logged in for a match: out of the world, its last logout saved, none of its anchor's
     *  logins failing lately. */
    private fun callable(a: Anchor, b: String): Boolean = b !in called && b !in logging && b !in matches && Repository.getPlayerByName(b) == null &&
        b !in Repository.disconnectionQueue && b !in Repository.disconnectionQueue.pendingSaves && failed[a.id]?.let { GameWorld.ticks - it < WAIT_TICKS } != true

    /** An anchor's body for [e] to fight now: the one called for it once it is in the world, else one in the world with
     *  nothing to play. With none, a body is called for it ([call]) and null returned: it comes within a few ticks. */
    private fun anchorFor(e: Entry): Pair<Anchor, String>? {
        if (!anchoring) return null
        val panel = panel(e.entrant, e.ladder)
        called.entries.firstOrNull { it.value.who == e.character }?.let { (b, c) ->
            val a = anchorOf(b)
            if (a != null && a in panel) { c.asked = GameWorld.ticks; return if (ready(b)) a to b else null }
            called.remove(b)
        }
        for (a in panel) a.bodies().firstOrNull { it !in called && ready(it) }?.let { return a to it }
        for (a in panel) a.bodies().firstOrNull { callable(a, it) }?.let { call(a, it, e.character); return null }
        return null
    }

    /** Whether a body is on its way for [e]. */
    private fun coming(e: Entry): Boolean = called.values.any { it.who == e.character }

    /** Whether [b] (an anchor's body) can start [who]'s match now: it is called for it when out of the world, and held
     *  for it until the match starts (a tournament's house seat: Tournaments). On the game thread. */
    fun summon(b: String, who: String): Boolean {
        val a = anchorOf(b) ?: return false
        called[b]?.let { it.who = who; it.asked = GameWorld.ticks }
        if (ready(b)) { called.getOrPut(b) { Call(who, GameWorld.ticks) }; return true }
        if (b !in called && callable(a, b)) call(a, b, who)
        return false
    }

    /** [b] logs in for [who]'s match (the agent layer, with the environment's password: a first login makes its account),
     *  off the game thread. */
    private fun call(a: Anchor, b: String, who: String) {
        called[b] = Call(who, GameWorld.ticks)
        logging.add(b)
        logins.execute {
            try {
                val creds = platform.rl.Env.account(b)
                Agents.onGame { if (Repository.getPlayerByName(b) == null) Agents.login(b, platform.rl.Env.PASSWORD, true, creds); Unit }.get(30, TimeUnit.SECONDS)
            } catch (e: Exception) {
                System.err.println("ladder: $b did not log in: ${e.message}")
                failed[a.id] = GameWorld.ticks
                Agents.onGame { called.remove(b) }
            } finally { logging.remove(b) }
        }
    }

    /** Each tick: a call nobody asked for in [CALL_TICKS] is dropped, and a body in the world with nothing to play (its
     *  match over and its own state back, or a call dropped) logs out. */
    private fun dismiss() {
        called.values.removeIf { GameWorld.ticks - it.asked > CALL_TICKS }
        for (a in ANCHORS) for (b in a.bodies()) {
            if (b in matches || b in called || b in logging) continue
            val p = Repository.getPlayerByName(b) ?: continue
            if (p.getExtension<DuelSession>(DuelSession::class.java) != null || Seat.seated(p) || p.skills.lifepoints <= 0 || platform.agent.Fights.running(b)) continue
            Agents.get(b)?.let { Agents.logout(it) }
        }
    }
    private const val CALL_TICKS = 5

    /** Whether the seat server answers, for the model's bodies: asked once a minute while anyone queues. */
    private fun askSeats() {
        val now = System.currentTimeMillis()
        if (now - askedAt < 60_000L) return
        askedAt = now
        val url = ServerConfigParser.tomlData?.getString("world.rl_seats_url", "")?.takeIf { it.isNotBlank() } ?: run { modelUp = false; return }
        worker.execute {
            modelUp = try {
                (java.net.URI("${url.trimEnd('/')}/status").toURL().openConnection() as java.net.HttpURLConnection).run {
                    connectTimeout = 2000; readTimeout = 2000; responseCode == 200
                }
            } catch (_: Exception) { false }
        }
    }

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ladder-anchors").apply { isDaemon = true } }
    /** The bodies' logins, a few at once (each an account check and a tick's wait). */
    private val logins = Executors.newFixedThreadPool(4) { r -> Thread(r, "ladder-logins").apply { isDaemon = true } }

    // ---- the results and the ratings ----

    @Volatile internal var file = File("data/logs/live/ladder-season-$SEASON.json")
    /** kit -> "x\ty" (x before y) -> [x's wins, y's wins, draws] */
    private val pairs = HashMap<String, HashMap<String, IntArray>>()
    private val past = ArrayList<Map<String, Any?>>()
    private const val KEEP = 500
    private val fits = HashMap<String, Map<String, Any?>>()
    /** kit -> version -> [rating, deviation]: the live ratings (Glicko), each result applied as it comes in */
    private val live = HashMap<String, HashMap<String, DoubleArray>>()
    /** [BYOK] ladder -> the scripted anchor's kit there, by name ([anchorKit]) */
    private val anchorKits = HashMap<String, String>()
    /** kit -> version -> its milestone, a tournament rank */
    private val milestones = HashMap<String, HashMap<String, Int>>()
    /** A new version's rating deviation, and the least any reaches (the scripted anchor's, fixed at 1000). */
    const val START_RD = 350.0
    const val MIN_RD = 30.0
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "ladder").apply { isDaemon = true } }

    internal fun key(x: String, y: String) = if (x < y) "$x\t$y" else "$y\t$x"

    init { load() } // after every field it fills: one declared below is not there yet

    /** Glicko's update of (r, rd) after one game against (rj, rdj) scored [s] (1 a win, 0.5 a draw, 0 a loss). */
    internal fun glicko(r: Double, rd: Double, rj: Double, rdj: Double, s: Double): DoubleArray {
        val q = Math.log(10.0) / 400
        val g = 1 / Math.sqrt(1 + 3 * q * q * rdj * rdj / (Math.PI * Math.PI))
        val e = 1 / (1 + Math.pow(10.0, -g * (r - rj) / 400))
        val inv = 1 / (rd * rd) + q * q * g * g * e * (1 - e)
        return doubleArrayOf(r + q / inv * g * (s - e), maxOf(MIN_RD, Math.sqrt(1 / inv)))
    }

    // ---- tournament rank: the live rating as 2009's Duel Tournaments ranked a player ----

    /** A tournament rank is a live rating plus this: a new version and the scripted anchor (1000) stand at 1500, so
     *  Registrar 1 (a rank of at most 1999) takes everyone up to 500 points over the anchor, which a version beats then
     *  19 times in 20; each registrar after it takes the next 500 ([Tournaments.CAPS]). */
    const val RANK_OFFSET = 500
    /** 2009's milestones: each time a rank rises past a multiple of this it is kept, and a loss never takes the rank
     *  below it (the rework's example: 1045 keeps 1000, so a 50-point loss leaves 1000). */
    const val MILESTONE = 500
    fun rank(rating: Double?): Int = Math.round((rating ?: 1000.0) + RANK_OFFSET).toInt()

    /** [id]'s tournament rank on [kit]'s ladder now (unrated: a new version's). */
    fun rankOf(kit: String, id: String): Int = rank(synchronized(this) { if (id == SCRIPTED) 1000.0 else live[kit]?.get(id)?.get(0) })
    /** [id]'s milestone on [kit]'s ladder, null before its first. */
    fun milestone(kit: String, id: String): Int? = synchronized(this) { milestones[kit]?.get(id) }

    /** [now] (a rating and its deviation, moved from [was]) as [id]'s milestones keep it: a rise past a multiple of
     *  [MILESTONE] keeps that multiple, and a rank under its milestone is set to it. Held by this object's lock. */
    private fun held(kit: String, id: String, was: Double, now: DoubleArray): DoubleArray {
        val m = milestones.getOrPut(kit) { HashMap() }
        val from = rank(was); val to = rank(now[0])
        val passed = Math.floorDiv(to, MILESTONE) * MILESTONE
        if (passed > from) m[id] = maxOf(m[id] ?: 0, passed)
        m[id]?.let { floor -> if (to < floor) now[0] = (floor - RANK_OFFSET).toDouble() }
        return now
    }

    /** The versions of [entrant] ("<account>/<name>") with a result on [kit]'s ladder this season, or queued or playing there. */
    fun versionsIn(kit: String, entrant: String): Set<String> {
        val seen = synchronized(this) { pairs[kit].orEmpty().keys.flatMap { it.split('\t') } } + queue.values.filter { it.ladder == kit }.map { it.entrant } +
            matches.values.filter { it.ladder == kit }.flatMap { m -> m.sides().map { it.entrant } }
        return seen.filter { it.substringBeforeLast('@') == entrant && !it.startsWith("anchor:") }.toSet()
    }

    /** Whether [e] may play on [kit]'s ladder: one of the [MAX_VERSIONS] of its entrant there this season. */
    fun mayPlay(kit: String, e: Entrant): Boolean = versionsIn(kit, e.entrant).let { e.id in it || it.size < MAX_VERSIONS }

    /** Every ladder's live ratings now: ladder -> version -> rating (the scripted anchor's 1000 where it played). */
    fun ratings(): Map<String, Map<String, Double>> = synchronized(this) {
        live.mapValues { (kit, m) -> m.mapValues { it.value[0] } + (if (pairs[kit].orEmpty().keys.any { SCRIPTED in it.split('\t') }) mapOf(SCRIPTED to 1000.0) else emptyMap()) }
    }

    /** A match's result on [kit]'s ladder: [a] against [b] (versions' or anchors' ids), [winner] one of them or null for a
     *  draw, its length in [ticks], its replay's id where one was kept, and what else the match tells ([detail]: its kits). */
    fun record(kit: String, a: String, b: String, winner: String?, ticks: Int, replay: String? = null, now: Long = System.currentTimeMillis(),
               detail: Map<String, Any?> = emptyMap()) {
        require(kit in ladders() && a != b && (winner == null || winner == a || winner == b))
        val before = synchronized(this) { listOf(a, b).map { x -> if (x == SCRIPTED) 1000.0 else live[kit]?.get(x)?.get(0) } }
        val rec = linkedMapOf<String, Any?>("kit" to kit, "a" to a, "b" to b, "winner" to winner,
            "outcome" to if (winner == null) "draw" else "won by $winner", "ticks" to ticks, "replay" to replay, "end" to now) + detail
        synchronized(this) {
            pairs.getOrPut(kit) { HashMap() }.getOrPut(key(a, b)) { IntArray(3) }.let { c -> if (winner == null) c[2]++ else c[if (winner == minOf(a, b)) 0 else 1]++ }
            val m = live.getOrPut(kit) { HashMap() }
            fun of(x: String) = if (x == SCRIPTED) doubleArrayOf(1000.0, MIN_RD) else m[x] ?: doubleArrayOf(1000.0, START_RD)
            val ra = of(a); val rb = of(b); val sa = if (winner == null) 0.5 else if (winner == a) 1.0 else 0.0
            if (a != SCRIPTED) m[a] = held(kit, a, ra[0], glicko(ra[0], ra[1], rb[0], rb[1], sa))
            if (b != SCRIPTED) m[b] = held(kit, b, rb[0], glicko(rb[0], rb[1], ra[0], ra[1], 1 - sa))
            past.add(rec); while (past.size > KEEP) past.removeAt(0)
            fits.remove(kit)
        }
        saver.execute { save() }
        LeagueReplays.ladder(kit, a, b, winner, ticks, replay, now, detail, before[0], before[1])
    }

    /** Everything forgotten (tests). */
    // a save still queued from before would write this state over the next season file a test reads: it runs first
    internal fun clear() { saver.submit {}.get(); queue.clear(); matches.clear(); last.clear(); benchCharacters.clear(); benchSeats.clear(); offers.clear(); called.clear(); failed.clear(); synchronized(this) { pairs.clear(); past.clear(); fits.clear(); live.clear(); anchorKits.clear(); milestones.clear() }; synchronized(anchorCache) { anchorCache.clear() }; known.clear() }

    /** The season's file read at the start; before its first result, the last season's (kept as it is) for the
     *  [CARRIED] ladders. */
    internal fun load() {
        if (file.isFile) read(file) { it in ladders() }
        else File(file.parentFile, file.name.replace("-$SEASON.json", "-${SEASON - 1}.json")).takeIf { it.isFile && it != file }?.let { read(it) { k -> k in CARRIED } }
    }

    @Suppress("UNCHECKED_CAST")
    private fun read(from: File, keep: (String) -> Boolean) {
        try {
            val d = JSONValue.parse(from.readText()) as Map<String, Any?>
            // a lobby champion's results are dropped: champions are no Ladder entrants
            synchronized(this) {
                (d["pairs"] as? Map<String, Map<String, List<Number>>>)?.filterKeys(keep)?.forEach { (kit, m) ->
                    pairs[kit] = HashMap(m.filterKeys { k -> k.split('\t').none(::champion) }.mapValues { (_, v) -> IntArray(3) { v[it].toInt() } })
                }
                (d["matches"] as? List<Map<String, Any?>>)?.let { past.addAll(it.filter { m -> keep(m["kit"].toString()) && !champion(m["a"].toString()) && !champion(m["b"].toString()) }.takeLast(KEEP)) }
                (d["live"] as? Map<String, Map<String, List<Number>>>)?.filterKeys(keep)?.forEach { (kit, m) ->
                    live[kit] = HashMap(m.filterKeys { !champion(it) }.mapValues { (_, v) -> doubleArrayOf(v[0].toDouble(), v[1].toDouble()) })
                }
                (d["anchor_kits"] as? Map<String, String>)?.let { anchorKits.putAll(it.filterKeys(keep)) }
                (d["milestones"] as? Map<String, Map<String, Number>>)?.filterKeys(keep)?.forEach { (kit, m) -> milestones[kit] = HashMap(m.filterKeys { !champion(it) }.mapValues { it.value.toInt() }) }
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun save() {
        try {
            val body = synchronized(this) { JSONValue.toJSONString(mapOf("pairs" to pairs.mapValues { (_, m) -> m.mapValues { (_, c) -> c.toList() } }, "matches" to past.toList(),
                "live" to live.mapValues { (_, m) -> m.mapValues { (_, v) -> v.toList() } }, "anchor_kits" to HashMap(anchorKits),
                "milestones" to milestones.mapValues { HashMap(it.value) })) }
            file.parentFile.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(body)
            tmp.renameTo(file)
        } catch (e: Exception) { e.printStackTrace() }
    }

    /** A ladder's table, best live rating first, one row an entrant: rank, entrant, driver kind, declared model, harness and
     *  budget, the live rating with its deviation, its tournament rank and milestone, the season's Bradley-Terry fit with
     *  its 95% interval, matches and wins, and its latest match's replay where one was kept. Of an entrant's versions the
     *  row is the one with the most rated matches, the latest on a tie: its rating is the best measured, a new version does
     *  not drop the entrant to unrated until it has played more, and no entrant can show its luckiest version. Every
     *  version stays stored and rated on its own. */
    @Suppress("UNCHECKED_CAST")
    fun table(kit: String): List<Map<String, Any?>> {
        val (fit, recent, now) = synchronized(this) {
            val m = pairs[kit].orEmpty()
            Triple(fits.getOrPut(kit) { Ratings.fitPairs(m, SCRIPTED.takeIf { s -> m.keys.any { it.split('\t').contains(s) } }) },
                past.filter { it["kit"] == kit }.reversed(), live[kit].orEmpty().mapValues { it.value.clone() })
        }
        val bt = (fit["entrants"] as List<Map<String, Any?>>).associateBy { it["entrant"].toString() }
        val ids = (bt.keys + recent.flatMap { listOf(it["a"].toString(), it["b"].toString()) }).distinct()
        fun liveOf(id: String) = if (id == SCRIPTED && id in bt) doubleArrayOf(1000.0, MIN_RD) else now[id]
        fun played(id: String) = ((bt[id]?.get("games") as? Number)?.toInt() ?: 0)
        val shown = ids.groupBy(::entrantOf).values.map { vs -> vs.maxWith(compareBy({ played(it) }, { it.substringAfterLast('@').toIntOrNull() ?: 0 })) }
        var n = 0
        return shown.sortedWith(compareBy({ liveOf(it) == null }, { -(liveOf(it)?.get(0) ?: 0.0) })).map { id ->
            val r = bt[id]; val g = liveOf(id)
            val who = ANCHORS.firstOrNull { it.id == id }?.let { a -> linkedMapOf("entrant" to a.id, "name" to a.name, "account" to null, "kind" to a.kind, "anchor" to true,
                "version" to null, "declared" to linkedMapOf("model" to a.model, "harness" to a.harness, "code" to null, "budget" to null), "spend_per_game" to null) }
                ?: entrant(id)?.view() ?: mapOf("entrant" to id, "name" to id)
            who + linkedMapOf("rank" to (if (g == null) null else ++n), "rating" to g?.get(0), "rd" to g?.get(1),
                "tournament_rank" to g?.let { rank(it[0]) }, "milestone" to milestone(kit, id),
                "elo" to r?.get("elo"), "lo" to r?.get("lo"), "hi" to r?.get("hi"), "matches" to (r?.get("games") ?: 0), "wins" to (r?.get("wins") ?: 0),
                "replay" to recent.firstOrNull { m -> listOf(m["a"], m["b"]).any { entrantOf(it.toString()) == entrantOf(id) } && m["replay"] != null }?.get("replay"))
        }
    }

    /** /api/ladder and ladder_standings: every ladder's table, the anchor panel and the latest matches. */
    fun view(): Map<String, Any?> = linkedMapOf("season" to SEASON, "max_versions" to MAX_VERSIONS,
        "arenas" to arenas().map { k -> linkedMapOf("arena" to k, "tab" to tab(k), "about" to about(k), "entrants" to table(k)) },
        "anchors" to ANCHORS.map { mapOf("entrant" to it.id, "name" to it.name, "kind" to it.kind) },
        "anchor_rating" to 1000, "matches" to synchronized(this) { past.takeLast(20).reversed() },
        "tournaments" to Tournaments.view())

    // ---- the screens: a person at the game client (content.minigame.duel.RatedDuel draws them, these are their rules) ----

    /** [character]'s entrant as a person at the client: its account's entrant named for the character, a player at the
     *  client (made the first time; the accounts' database). */
    fun person(character: String): Entrant = Live.key(character).let { c -> enter(Characters.owner(c), c, "player", "", "the game client", "", "", Spend(null, null, null)) }

    /** [character]'s entrant as a person, when it has played or queued (none is made). */
    fun personOf(character: String): Entrant? = Live.key(character).let { c -> entrants(Characters.owner(c)).filter { it.name == c }.maxByOrNull { it.version } }

    /** A kit of the kit table by its name, as the screens show it. */
    fun kitName(name: String): String = when (name) {
        "nh" -> "NH"; "f2p" -> "F2P"; "nh_dbow" -> "NH: dark bow"
        else -> name.split('_').joinToString(" ") { if (it == "bis") "BiS" else it }.replace("runepure", "rune pure").replaceFirstChar { it.uppercase() }
    }

    /** An entrant's standing on [ladder], every version of it: its latest version's live rating, its wins and losses, and in
     *  each kit of the kit table its wins and losses (the season's latest matches). */
    class Standing(val rating: Double?, val won: Int, val lost: Int, val byKit: Map<String, IntArray>)

    fun standing(e: Entrant?, ladder: String = KITS): Standing {
        if (e == null) return Standing(null, 0, 0, emptyMap())
        val by = LinkedHashMap<String, IntArray>()
        var won = 0; var lost = 0
        synchronized(this) {
            for (m in past) {
                if (m["kit"] != ladder) continue
                val mine = listOf(m["a"], m["b"]).map { it.toString() }.firstOrNull { it.substringBeforeLast('@') == e.entrant } ?: continue
                val w = m["winner"]?.toString() ?: continue
                val r = if (w == mine) 0 else 1
                if (r == 0) won++ else lost++
                ((m["kits"] as? Map<*, *>)?.get(mine)?.toString()?.substringBefore(',')?.trim())?.let { by.getOrPut(it) { IntArray(2) }[r]++ }
            }
        }
        val rating = synchronized(this) { live[ladder]?.get(e.id)?.get(0) }
        return Standing(rating, won, lost, by)
    }

    /** A rated challenge two people took up: its ladder, each side's entrant, the kit drawn for it ([KITS]), and who has
     *  accepted the kit ([KITS]) or sealed their own ([BYOK]). */
    class Offer(val ladder: String, val entrants: Map<String, Entrant>, val kit: Duel.Build?) {
        val accepted = HashSet<String>()
        val sealed = HashMap<String, Pair<Duel.Build, Long>>()
        fun foe(character: String) = entrants.keys.first { it != character }
    }

    private val offers = HashMap<String, Offer>()

    fun offer(character: String): Offer? = offers[Live.key(character)]

    /** [a] and [b] take up a rated challenge on [ladder] as [ea] and [eb]: the kit is drawn now on [KITS], so both see it
     *  before they accept. Off the queue. On the game thread. */
    fun challenge(a: String, ea: Entrant, b: String, eb: Entrant, ladder: String): Offer {
        val x = Live.key(a); val y = Live.key(b)
        if (ladder !in ladders()) throw ToolError("ladder is one of ${ladders().joinToString()}")
        if (x in matches || y in matches) throw ToolError("one of you is in a Ladder match already")
        if (ea.entrant == eb.entrant) throw ToolError("an entrant can't play itself")
        for (e in listOf(ea, eb)) if (!mayPlay(ladder, e)) throw ToolError("${e.name} has played $MAX_VERSIONS versions on $ladder this season")
        dropOffer(x); dropOffer(y); leave(x); leave(y)
        return Offer(ladder, linkedMapOf(x to ea, y to eb), if (ladder == KITS) draw() else null).also { offers[x] = it; offers[y] = it }
    }

    /** [character]'s rated challenge called off, for both sides. */
    fun dropOffer(character: String) { offers[Live.key(character)]?.let { o -> o.entrants.keys.forEach { offers.remove(it, o) } } }

    /** [character] accepts its challenge's drawn kit ([KITS]) or seals [kit] for it ([BYOK], [seal]); once both sides
     *  have, the match starts and is returned. On the game thread. */
    fun accept(character: String, kit: Pair<Duel.Build, Long>? = null): Match? {
        val c = Live.key(character)
        val o = offers[c] ?: throw ToolError("no rated challenge to accept")
        if (o.ladder == KITS) o.accepted.add(c) else o.sealed[c] = kit ?: throw ToolError("kit: a $BYOK challenge fights in the kit each side seals")
        val done = o.entrants.keys.all { it in o.accepted || it in o.sealed }
        if (!done) return null
        if (o.entrants.keys.any { !free(Repository.getPlayerByName(it)) }) { dropOffer(c); throw ToolError("the other side is busy: the challenge is off") }
        if (o.entrants.keys.any { !mayTake(Repository.getPlayerByName(it)!!) }) { dropOffer(c); throw ToolError("one of you can't be taken to the arena from where they stand: the challenge is off") }
        dropOffer(c)
        val (x, y) = o.entrants.entries.map { (ch, e) -> Entry(e.id, ch, o.ladder, o.sealed[ch]?.first, o.sealed[ch]?.second, GameWorld.ticks) }
        start(x, y, null, o.kit)
        return matches[x.character]
    }

    /** A kit as the kit builder holds it: what is worn, by equipment slot (id and count: the ammunition's), the pack's
     *  slots in order (id and count: a stack's, one a slot for what does not stack), and its combat levels (null: the
     *  bracket's first way to spend them, [spends]). */
    class Kit(val worn: Map<Int, Pair<Int, Int>> = emptyMap(), val pack: List<Pair<Int, Int>> = emptyList(), val stats: Map<String, Int>? = null) {
        fun text(): String = "worn=" + worn.entries.sortedBy { it.key }.joinToString(",") { (s, v) -> "$s:${v.first}x${v.second}" } +
            ";pack=" + pack.joinToString(",") { "${it.first}x${it.second}" } + (stats?.let { st -> ";stats=" + SKILLS.keys.joinToString(",") { "${st[it]}" } } ?: "")
        fun with(stats: Map<String, Int>?) = Kit(worn, pack, stats)
        fun ids(): List<Int> = worn.values.map { it.first } + pack.map { it.first }
        companion object {
            fun of(text: String?): Kit? = try {
                val f = text!!.split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
                fun pair(v: String) = v.split('x').let { it[0].toInt() to it[1].toInt() }
                Kit(f.getValue("worn").split(',').filter { it.isNotEmpty() }.associate { it.substringBefore(':').toInt() to pair(it.substringAfter(':')) },
                    f.getValue("pack").split(',').filter { it.isNotEmpty() }.map(::pair),
                    f["stats"]?.split(',')?.map { it.toInt() }?.let { v -> SKILLS.keys.zip(v).toMap(LinkedHashMap()) })
            } catch (_: Exception) { null }
        }
    }

    /** The pack's slots. */
    const val PACK = 28
    private val POTIONS: List<List<Int>> by lazy { Duel.KITS.flatMap { b -> b.potions.map { it.first } }.distinct() }
    private fun stacks(id: Int) = Duel.def(id).isStackable

    /** What the item search lists: [ALLOWED] but a potion's lower doses, by name. */
    val LISTED: List<Int> by lazy { (ALLOWED - POTIONS.flatMap { it.drop(1) }.toSet()).sortedBy { Duel.def(it).name } }

    /** The Grand Exchange's way of finding an item: the listed items whose name holds [query] (none for an empty one). */
    fun search(query: String): List<Int> = query.trim().lowercase().let { q -> if (q.isEmpty()) emptyList() else LISTED.filter { q in Duel.def(it).name.lowercase() } }

    /** [k] as a kit of [ladder]'s bracket fights it: its combat levels; what it wears; its ammunition; the pieces it
     *  carries, each a single item; its potions by kind; one food and the karambwans; its runes, and the book they point to
     *  (astral runes the Lunar one, an ancient staff the Ancient one); and the prayers its levels reach. Why not: a [ToolError]. */
    fun build(k: Kit, ladder: String): Duel.Build {
        val stats = k.stats ?: spends(ladder).values.first()
        val carried = k.pack.map { it.first }
        val gear = carried.filter { Duel.slot(it) in 0..13 && it !in Duel.HEALS && POTIONS.none { p -> it in p } }
        gear.firstOrNull { Duel.slot(it) == 13 }?.let { throw ToolError("${Duel.def(it).name} is worn, not carried") }
        val worn = k.worn.filterKeys { it != 13 }.values.map { it.first }
        gear.firstOrNull { g -> g in worn || gear.count { it == g } > 1 }?.let { throw ToolError("a kit has one ${Duel.def(it).name}") }
        val foods = carried.filter { it in Duel.HEALS && it != org.rs09.consts.Items.COOKED_KARAMBWAN_3144 }.distinct()
        if (foods.size > 1) throw ToolError("a kit carries one kind of food (and karambwans)")
        val runes = k.pack.filter { (id, _) -> id in 554..566 || id == org.rs09.consts.Items.ASTRAL_RUNE_9075 }
        val potions = POTIONS.map { ids -> ids to carried.count { it == ids[0] } }.filter { it.second > 0 }
        carried.firstOrNull { id -> POTIONS.any { id in it.drop(1) } }?.let { throw ToolError("${Duel.def(it).name}: a kit's potions are full") }
        val book = when { runes.any { it.first == org.rs09.consts.Items.ASTRAL_RUNE_9075 } -> "lunar"
            (worn + gear).contains(org.rs09.consts.Items.ANCIENT_STAFF_4675) -> "ancient"; else -> "modern" }
        val prayer = stats.getValue("Prayer"); val def = stats.getValue("Defence")
        val piety = prayer >= 70 && def >= 70
        val boosts = when { piety -> listOf(PrayerType.PIETY); prayer >= 34 -> listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES)
            prayer >= 16 -> listOf(PrayerType.SUPERHUMAN_STRENGTH, PrayerType.IMPROVED_REFLEXES); else -> emptyList() }
        return Duel.Build("byok", stats, listOf(worn), foods.firstOrNull() ?: org.rs09.consts.Items.SHARK_385, carried.count { it in foods },
            org.rs09.consts.Items.COOKED_KARAMBWAN_3144, carried.count { it == org.rs09.consts.Items.COOKED_KARAMBWAN_3144 }, potions, boosts,
            quests = QUESTS, spellbook = book, steps = true, ammo = k.worn[13], runes = runes, smite = prayer >= 52,
            styleBoosts = listOfNotNull(PrayerType.EAGLE_EYE.takeIf { prayer >= 44 }, PrayerType.MYSTIC_MIGHT.takeIf { prayer >= 45 }),
            items = gear.distinct(), attributes = if (piety) Duel.MAIN.attributes else emptyMap(), ring = true)
    }

    /** What [k] is worth at the Grand Exchange's prices, whether or not it is a kit yet: each piece, every stack whole. */
    fun worthOf(k: Kit): Long = (k.worn.values + k.pack).sumOf { (id, n) -> priceOf(id) * n }

    /** [k] checked for [ladder] ([build], [check]): its build and its worth. */
    fun checked(k: Kit, ladder: String): Pair<Duel.Build, Long> = build(k, ladder).let { b -> b to check(b, budget(ladder), bracket(ladder).levels) }

    /** [k] with [n] of [id] added for [ladder]: a piece worn when its slot is free (a two-handed weapon and a shield take
     *  each other's place), else carried, as many as the pack, the kit's rules ([check]) and the bracket's budget allow; none: why
     *  ([ToolError]). [n] past what fits is the most that does (Withdraw-All). */
    fun add(k: Kit, id: Int, n: Int, ladder: String): Kit {
        if (id !in LISTED) throw ToolError("${Duel.def(id).name} is not on the Ladder's list")
        val slot = Duel.slot(id)
        val twoHanded = Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false)
        val wearHere = slot in 0..13 && slot !in k.worn && !(slot == 5 && k.worn[3]?.first?.let { Duel.def(it).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false) } == true) &&
            !(slot == 3 && twoHanded && 5 in k.worn)
        fun with(m: Int): Kit = when {
            wearHere -> Kit(k.worn + (slot to (id to if (slot == 13) m else 1)), k.pack, k.stats)
            stacks(id) -> k.pack.indexOfFirst { it.first == id }.let { i ->
                if (i >= 0) Kit(k.worn, k.pack.toMutableList().also { it[i] = id to it[i].second + m }, k.stats) else Kit(k.worn, k.pack + (id to m), k.stats) }
            else -> Kit(k.worn, k.pack + List(m) { id to 1 }, k.stats)
        }
        fun ok(m: Int) = with(m).let { x -> x.pack.size <= PACK && try { checked(x, ladder); true } catch (_: ToolError) { false } }
        val most = if (wearHere && slot != 13) 1 else if (stacks(id) || wearHere) minOf(n, 10_000) else minOf(n, PACK - k.pack.size)
        if (most <= 0 || with(1).pack.size > PACK) throw ToolError("the pack is full")
        if (ok(most)) return with(most)
        if (!ok(1)) { checked(with(1), ladder); throw ToolError("${Duel.def(id).name} does not fit the kit") }
        var lo = 1; var hi = most // ok(lo), !ok(hi)
        while (hi - lo > 1) { val mid = (lo + hi) / 2; if (ok(mid)) lo = mid else hi = mid }
        return with(lo)
    }

    /** [k] without what is worn in [slot]. */
    fun unwear(k: Kit, slot: Int): Kit = Kit(k.worn - slot, k.pack, k.stats)

    /** [k] without [n] of its pack's slot [i] (a stack's count, else the slot). */
    fun drop(k: Kit, i: Int, n: Int): Kit {
        val (id, have) = k.pack.getOrNull(i) ?: return k
        return Kit(k.worn, k.pack.toMutableList().also { if (n >= have) it.removeAt(i) else it[i] = id to have - n }, k.stats)
    }

    /** The kit slots an account keeps for the kit builder, by number. */
    const val SLOTS = 4
    const val KIT_TABLE = "academy_ladder_kits"
    @Volatile private var kitsMade: Any? = null

    private fun <T> kitDb(block: (Connection) -> T): T? = db { c ->
        if (kitsMade !== LoginTokens.connect) {
            c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $KIT_TABLE (account VARCHAR(12) NOT NULL, slot INT NOT NULL, kit TEXT NOT NULL, PRIMARY KEY (account, slot))") }
            kitsMade = LoginTokens.connect
        }
        block(c)
    }

    /** [account]'s saved kits, by slot (1 to [SLOTS]). */
    fun kits(account: String): Map<Int, Kit> = kitDb { c ->
        c.prepareStatement("SELECT slot, kit FROM $KIT_TABLE WHERE account = ?").use { s ->
            s.setString(1, Live.key(account)); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getInt(1) to Kit.of(r.getString(2)) else null }.toList() }
        }
    }.orEmpty().mapNotNull { (s, k) -> k?.let { s to it } }.toMap()

    /** [account]'s kit slot [slot] set to [kit], or emptied (null). */
    fun saveKit(account: String, slot: Int, kit: Kit?) {
        if (slot !in 1..SLOTS) throw ToolError("a kit slot is 1 to $SLOTS")
        kitDb { c ->
            c.prepareStatement("DELETE FROM $KIT_TABLE WHERE account = ? AND slot = ?").use { it.setString(1, Live.key(account)); it.setInt(2, slot); it.executeUpdate() }
            if (kit != null) c.prepareStatement("INSERT INTO $KIT_TABLE (account, slot, kit) VALUES (?, ?, ?)").use {
                it.setString(1, Live.key(account)); it.setInt(2, slot); it.setString(3, kit.text()); it.executeUpdate()
            }
        } ?: throw ToolError("this world keeps no accounts")
    }

    /** A worth in the screens' short form: 950, 9.6k, 38k, 3.1M. */
    fun short(n: Long): String = when {
        n >= 10_000_000 -> "${n / 1_000_000}M"; n >= 1_000_000 -> "%.1fM".format(java.util.Locale.US, n / 1e6).replace(".0M", "M")
        n >= 10_000 -> "${n / 1000}k"; n >= 1000 -> "%.1fk".format(java.util.Locale.US, n / 1e3).replace(".0k", "k"); else -> n.toString()
    }

    /** What [ladder]'s bracket is called on the screens ("<10M, 450 levels"). */
    fun bracketName(ladder: String): String = bracket(ladder).let { "${it.tab}, ${it.levels} levels" }
    fun budgetOf(ladder: String): Long? = budget(ladder)

    // ---- the tools ----

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)
    private fun s(d: String) = mapOf("type" to "string", "description" to d)
    private fun notHere(): Nothing = throw ToolError("the Ladder's matches are played on Express, not on this world")

    /** ladder_enter and ladder_standings are the account's (a player's AI: its token's account; the operator: `player`);
     *  ladder_queue and ladder_step a character's. */
    val ACCOUNT = setOf("ladder_enter", "ladder_standings")

    val tools: List<Tool> = listOf(
        Tool("ladder_enter", "Register an entrant of your account on the Ladder (rated duels at the Duel Arena, a head-to-head benchmark), as a frozen version: its name, its driver kind (bot: a written bot over the seat API; policy: a trained policy over the seat API; model: a live model playing through these tools; player: you at the game client), the model, harness, code (a tag or hash of your prompt or bot) and budget it plays with, and what it spends a game (dollars, tokens, GPU-seconds), all shown on the tables as declared. Called again with the same fields it is the same version; any change makes a new version, which starts unrated (every version stays listed; at most $MAX_VERSIONS of an entrant's play on a ladder a season). Any of your characters plays for it (ladder_queue). Returns your entrants' versions.",
            mapOf("player" to s("the account"), "name" to s("the entrant's name, 1-24 letters, digits, spaces, - and _"), "kind" to s("bot, policy, model or player"),
                "model" to s("the model it plays with, as declared"), "harness" to s("its harness, as declared"), "code" to s("a tag or hash of its prompt or bot code, as declared"),
                "budget" to s("its budget, as declared"), "dollars" to mapOf("type" to "number", "description" to "what a game costs it in dollars, as declared"),
                "tokens" to mapOf("type" to "integer", "description" to "the model tokens a game takes, as declared"), "gpu_seconds" to mapOf("type" to "number", "description" to "the GPU-seconds a game takes, as declared")),
            listOf("player", "name", "kind")) { args ->
            val account = Characters.owner(args["player"].toString())
            fun num(k: String) = args[k]?.let { (it as? Number)?.toDouble() ?: it.toString().toDoubleOrNull() ?: throw ToolError("$k: a number") }
            val e = enter(account, args["name"].toString(), args["kind"].toString().trim().lowercase(), args["model"]?.toString() ?: "", args["harness"]?.toString() ?: "",
                args["code"]?.toString() ?: "", args["budget"]?.toString() ?: "", Spend(num("dollars"), num("tokens")?.toLong(), num("gpu_seconds")))
            mapOf("version" to e.view(), "entrants" to entrants(account).map { it.view() })
        },
        Tool("ladder_standings", "The Ladder's tables for the season, a ladder a bracket (${ladders().joinToString()}): each version's rank, driver kind, declared model, harness, code, budget and spend a game, live rating (Glicko: rating and deviation), tournament rank (the rating + $RANK_OFFSET) and milestone (a rank a loss never takes it below), the season's Bradley-Terry fit with its 95% interval (the scripted anchor at 1000 in both), matches and wins; the anchor panel; the Duel Tournaments (each registrar's next bracket, those running, the latest results); the latest matches; and your account's entrants with every version.",
            mapOf("player" to s("the account")), listOf("player")) { args ->
            view() + ("yours" to entrants(Characters.owner(args["player"].toString())).map { it.view() })
        },
        Tool("ladder_queue", "Queue your character for a Ladder match (Express): `entrant` (one of your account's, ladder_enter; its latest version unless `version` says) on a ladder. $KITS: a kit of the kernel's kit table, drawn each match, the same on both sides. $BYOK: your own `kit`, a loadout as the kernel's Build::text writes it, sealed until the fight, in a `bracket` (${BRACKETS.entries.joinToString("; ") { (k, v) -> "$k: ${v.gold?.let { "worth up to ${coins(it)} coins" } ?: "any worth"}, levels adding up to at most ${v.levels}" }}): its `stats` name its seven combat levels (Attack, Defence, Strength, Hitpoints, Ranged, Prayer and Magic, each 1-99, Hitpoints at least 10), which add up to at most the bracket's level budget (a pure, a zerker and a main are ways to spend it, as ${SPENDS.entries.joinToString("; ") { (k, v) -> "$k ${v.values.joinToString(",")}" }}); any equippable items and the kit table's supplies, each piece worn at the kit's levels, its spellbook and prayer book ones its levels reach, worth at most the bracket's cap at the Grand Exchange's prices (under a cap each piece is one the exchange prices, or one the kit table itself wears, as the fire cape and Barrows gloves). The world dresses your character for the match and puts its own gear, stats and bank back when it ends; nothing of the kit can be traded, dropped, banked or kept. The queue pairs you with another entrant of the ladder or an anchor (the scripted duel fighter, held at 1000, or the released model): at least ${(ANCHOR_SHARE * 100).toInt()}% of a version's matches are an anchor's while one is free, and an entrant plays at most $MAX_VERSIONS versions on a ladder a season. Fight it with $STEP (a bot or policy), your tools (a live model) or the game client (a player). leave: true leaves the queue; with neither, where you stand: queued, your match, its foe and (once the fight is on) the foe's kit, and your last match's result. A Duel Tournament's bracket of these matches: the tournament tool.",
            mapOf("player" to s("your character"), "entrant" to s("your entrant's name"), "version" to mapOf("type" to "integer", "description" to "which version (default its latest)"),
                "ladder" to s("$KITS or $BYOK"), "bracket" to s("$BYOK's bracket: ${BRACKETS.keys.joinToString()}"),
                "kit" to s("$BYOK's kit, as Build::text writes it"), "leave" to mapOf("type" to "boolean", "description" to "leave the queue")),
            listOf("player")) { args ->
            if (!on) notHere()
            val who = args["player"].toString()
            val joining = if (args["leave"] != true && (args["entrant"] != null || args["ladder"] != null)) {
                val e = mine(who, args["entrant"]?.toString() ?: throw ToolError("entrant: one of your account's (ladder_standings lists them)"), (args["version"] as? Number)?.toInt())
                val ladder = when (val l = args["ladder"]?.toString()?.trim()?.lowercase()) {
                    KITS -> KITS
                    BYOK -> "$BYOK/${args["bracket"]?.toString()?.trim()?.lowercase()}".takeIf { it in ladders() }
                        ?: throw ToolError("bracket is one of ${BRACKETS.keys.joinToString()}")
                    else -> l?.takeIf { it in ladders() } ?: throw ToolError("ladder: $KITS or $BYOK")
                }
                val sealed = if (ladder == KITS) null else seal(args["kit"]?.toString() ?: throw ToolError("kit: your kit, as Build::text writes it"), ladder).also { anchorKit(ladder) }
                Triple(e, ladder, sealed)
            } else null
            game {
                if (args["leave"] == true) leave(who)
                joining?.let { (e, ladder, sealed) -> join(who, e, ladder, sealed?.first, sealed?.second) }
                state(who)
            }
        },
        Tool(STEP, "The seat API for a bot or policy in a Ladder match: your character's side in duel_macro's space (research/rl/contract.json; the duel_macro_mixed task). Called with no act once the fight is on, it seats you and returns the first obs, mask and info; then each call with act (one integer per head) plays it and returns the next obs, mask, reward, terminated and info, its click going in on the tick after the observation it was chosen on. Before the duel's countdown is over it says waiting. A call takes a tick at least; your code runs on your machine, the world only takes its acts.",
            mapOf("player" to s("your character"), "act" to mapOf("type" to "array", "items" to mapOf("type" to "integer"), "description" to "one integer per action head; omit for the first observation")),
            listOf("player")) { args ->
            val who = Live.key(args["player"].toString())
            try {
                if (!on) notHere()
                val act = (args["act"] as? List<*>)?.map { (it as? Number)?.toInt() ?: throw ToolError("act: one integer per head") }
                val foe = game {
                    val m = matches[who] ?: throw ToolError("not in a Ladder match: ladder_queue says where you stand")
                    if (m.fightAt == 0) null else m.foe(who)!!.character
                } ?: return@Tool mapOf("waiting" to "the duel's countdown", "tick" to GameWorld.ticks).also { Thread.sleep(core.ServerConstants.TICK_MS) }
                val seated = platform.rl.Env.episode(who)?.let { it.seat && !it.done } == true
                when {
                    !seated && act == null -> platform.agent.Tools.all.first { it.name == "env_seat" }.run(mapOf("player" to who, "task" to "duel_macro_mixed", "opponent" to foe))
                    !seated -> throw ToolError("not seated: call $STEP with no act first (the fight may be over: ladder_queue says)")
                    act == null -> throw ToolError("act: one integer per head")
                    else -> platform.agent.Tools.all.first { it.name == "env_step" }.run(mapOf("player" to who, "act" to act))
                }
            } catch (e: Exception) { Thread.sleep(core.ServerConstants.TICK_MS); throw e } // a call takes a tick at least, a refused one too
        },
        Tool(BENCH_TOOL, "The operator's (rs_rl.ladderbots): a Bench bot of the house on the Ladder. `character` (one of the house's characters for it) comes " +
            "into the world as an anchor's body does, and `bot` (its board row, e.g. claude-opus-5-5@max) is entered under the house's account as a bot, " +
            "with the `model` that wrote it, the `harness` it was written in and its `code` (a tag of its bot files), then queued on `ladder` as ladder_queue " +
            "queues ($BYOK: `bracket`, and `kit`, the bot's own, else the bracket's anchor kit). With no ladder, where it stands. Returns ladder_queue's state, the version " +
            "and the character's `key` for $STEP. What a Bench bot plays never reaches RL training (a bot of the house is evaluated, never learned from).",
            mapOf("character" to s("the house's character for the bot"), "bot" to s("the bot's board row"), "model" to s("the model that wrote it"),
                "harness" to s("what it was written in"), "code" to s("a tag of its bot files"), "ladder" to s("$KITS or $BYOK"),
                "bracket" to s("$BYOK's bracket: ${BRACKETS.keys.joinToString()}"), "kit" to s("$BYOK's kit, as Build::text writes it"),
                "leave" to mapOf("type" to "boolean", "description" to "leave the queue")),
            listOf("character")) { args ->
            if (!on) notHere()
            val c = Live.key(args["character"].toString())
            if (c.length > 12) throw ToolError("character: a name of at most 12 letters")
            benched(c)
            benchSeats[c]?.at = System.currentTimeMillis()
            val p = Repository.getPlayerByName(c)
            if (p == null) {
                val creds = platform.rl.Env.account(c)
                game { if (Repository.getPlayerByName(c) == null) Agents.login(c, platform.rl.Env.PASSWORD, true, creds); Unit }
                return@Tool mapOf("logging_in" to c)
            }
            val e = args["bot"]?.let { enter(BENCH, it.toString(), "bot", args["model"]?.toString() ?: "", args["harness"]?.toString() ?: "", args["code"]?.toString() ?: "", "",
                Spend(0.0, 0L, null)) }
            val ladder = args["ladder"]?.toString()?.trim()?.lowercase()?.let { l ->
                if (l == BYOK) "$BYOK/${args["bracket"]?.toString()?.trim()?.lowercase()}".takeIf { it in ladders() }
                    ?: throw ToolError("bracket is one of ${BRACKETS.keys.joinToString()}")
                else l.takeIf { it in ladders() } ?: throw ToolError("ladder: $KITS or $BYOK")
            }
            if (ladder != null && e == null) throw ToolError("bot: its board row")
            val sealed = if (ladder == null || ladder == KITS) null
                else args["kit"]?.toString()?.takeIf { it.isNotBlank() }?.let { seal(it, ladder) } ?: anchorKit(ladder) ?: throw ToolError("$ladder: no kit of the table passes")
            game {
                if (args["leave"] == true) leave(c)
                // a bot already in a match (a Duel Tournament's round, called while it was free) plays that one first
                if (ladder != null && c !in matches) { join(c, e!!, ladder, sealed?.first, sealed?.second); benchQueued(c, e.id, ladder, sealed) }
                state(c)
            } + linkedMapOf("version" to e?.view(), "key" to platform.agent.AgentKeys.forLogin(c))
        },
    ) + LeagueReplays.tools
}

/** The Ladder's tick: the queue paired, the anchors played, matches nobody is in called off. */
class LadderTicker : TickListener {
    override fun tick() { Ladder.tick() }
}

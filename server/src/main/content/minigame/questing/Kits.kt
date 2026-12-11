package content.minigame.questing

import content.data.Quests
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * What a run starts with: the levels given (every other skill at 1, Hitpoints at 10), the items worn, carried and
 * banked, the quest stages (prerequisites done for the run only), the varps and attributes the quest checks, the start
 * tile, and the trophy times in ticks (null: derived from the first two weeks' records, QuestingStore.derivedTrophies).
 * [questPoints]: quests done for the run until the character has that many (a derived kit's); [derived]: made from the
 * quest's quick guide, where OSRS has no speedrun of it; [length]: OSRS's length of the quest, which the quest list groups by.
 */
class Kit(val quest: Quests, val category: String, val stats: Map<String, Int>, val worn: List<Item>, val inventory: List<Item>,
          val bank: List<Item>, val quests: Map<String, Int>, val varps: Map<Int, Int>, val attributes: Map<String, Any?>,
          val at: Location, val trophies: List<Int>?, val questPoints: Int = 0, val derived: Boolean = false, val length: String = "Medium") {
    /** The kit's value at the season's frozen guide prices (Questing.prices; coins at 1), and its bracket. */
    val value: Long by lazy { platform.market.Prices.worth((worn + inventory + bank).map { it.id to it.amount }, Questing.prices()) }
    val bracket: String get() = Kits.bracket(value)

    /** The quest stages the run starts with: [quests], and for [questPoints] further quests done, in the quest list's order. */
    val runQuests: Map<String, Int> by lazy {
        val all = core.game.node.entity.player.link.quest.QuestRepository.getQuests()
        val out = LinkedHashMap(quests)
        var points = Kits.questPoints(quests)
        for ((q, impl) in all.entries.sortedBy { it.value.index }) {
            if (points >= questPoints) break
            if (q == quest || q.questName in out) continue
            out[q.questName] = 100
            points += impl.questPoints
        }
        out
    }

    /** As a run row stores it: each item's id, count and name, the value and the bracket. */
    fun json(): Map<String, Any?> {
        fun list(items: List<Item>) = items.map { linkedMapOf("id" to it.id, "count" to it.amount, "name" to it.name) }
        return linkedMapOf("worn" to list(worn), "inventory" to list(inventory), "bank" to list(bank), "value" to value, "bracket" to bracket)
    }
}

/**
 * The kits: Standard's from data/questing/kits.json (one row a quest: a new quest is a row), Open's made from Standard's
 * stats, quests and tile with the runner's own worn and carried items, checked against the cache (an item that exists,
 * tradeable, at most 28 carried slots and one item a worn slot, wearable with Standard's levels).
 */
object Kits {
    const val STANDARD = "standard"
    const val OPEN = "open"
    /** Open's brackets by kit value; above the last, "any". */
    val BRACKETS = listOf("100k" to 100_000L, "1m" to 1_000_000L)

    fun bracket(value: Long): String = BRACKETS.firstOrNull { value <= it.second }?.first ?: "any"

    /** A bracket as the windows write it: "<= 100k", "<= 1M", "any". */
    fun label(bracket: String): String = when (bracket) { "100k" -> "<= 100k"; "1m" -> "<= 1M"; else -> "any" }

    private fun file() = File(ServerConstants.DATA_PATH, "questing/kits.json")
    private var cache: Pair<Long, Map<Quests, Kit>>? = null

    /** The quest points of the quests [quests] has done; a miniquest the quest list lacks (Alfred Grimhand's Barcrawl, Enter
     *  the Abyss: Fixtures sets them) has none. */
    fun questPoints(quests: Map<String, Int>): Int {
        val all = core.game.node.entity.player.link.quest.QuestRepository.getQuests()
        return quests.filterValues { it >= 100 }.keys.sumOf { name -> (try { all[quest(name)] } catch (e: IllegalArgumentException) { null })?.questPoints ?: 0 }
    }

    /** A quest by its name as the quest list writes it, or as quest_helper reads one. */
    fun quest(name: String): Quests = Quests.values().firstOrNull { it.questName.equals(name.trim(), true) }
        ?: try { platform.agent.QuestHelper.quest(name) } catch (e: platform.agent.ToolError) { throw IllegalArgumentException("no quest \"$name\"") }

    /**
     * Every quest's Standard kit: its row in kits.json, else one derived from its quick guide as the rows' derived kits
     * were ([derive]: a quest added to the game is listed with no row), each outfitted ([outfit]). A quest whose
     * guide starts nowhere (Dream Mentor, Recipe for Disaster) has none.
     */
    @Synchronized
    fun standard(): Map<Quests, Kit> {
        val f = file()
        cache?.let { (mtime, kits) -> if (mtime == f.lastModified() && (complete || platform.clock.GameClock.wallMillis() - built < RETRY_MS)) return kits }
        val root = f.reader().use { JSONParser().parse(it) as JSONObject }
        val rows = (root["standard"] as List<*>).map { parse(it as Map<*, *>) }.associateBy { it.quest }
        val kits = LinkedHashMap<Quests, Kit>()
        var missing = false
        for (q in Quests.values()) {
            val g = guide(q)
            if (g == null) missing = true
            (rows[q] ?: g?.let { derive(q, it) })?.let { kits[q] = outfit(complete(it, g), g) }
        }
        cache = f.lastModified() to kits
        built = platform.clock.GameClock.wallMillis()
        complete = !missing || warmed
        return kits
    }

    /** Kits made while a guide was not yet read (the wiki's are fetched off the game thread) are made again this often. */
    private const val RETRY_MS = 60_000L
    @Volatile private var built = 0L
    @Volatile private var complete = false
    @Volatile private var warmed = false

    /**
     * Reads every quest's guide from the wiki, waiting on it (off the game thread: QuestingStartup), so the kits made
     * next have them all; the game thread's reads ([guide]) never wait. Quests with no guide stay without one.
     */
    fun warm() {
        for (q in Quests.values()) platform.agent.WikiClient.guide(platform.agent.QuestHelper.slug(q))
        synchronized(this) { warmed = true; cache = null }
    }

    @Suppress("UNCHECKED_CAST")
    private fun guide(q: Quests): Map<String, Any?>? =
        try { platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(q), null) as Map<String, Any?>? } catch (e: Exception) { null }

    @Suppress("UNCHECKED_CAST")
    private fun steps(g: Map<String, Any?>) = (g["steps"] as? List<Map<String, Any?>>).orEmpty()

    /** Whether the guide fights: a step with a `fight`, or one whose action is Attack (Holy Grail's Titan). */
    fun fights(g: Map<String, Any?>?) = g != null && steps(g).any { it.containsKey("fight") || attack(it) }

    private fun attack(step: Map<String, Any?>) = ((step["action"] as? Map<*, *>)?.get("option") as? String).equals("Attack", true)

    /** The combat skills a kit is given. */
    val COMBAT = listOf("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic")

    /** The NPCs' combat levels by name, the lowest where a name has several (read once from the cache). */
    private val levels: Map<String, Int> by lazy {
        val out = HashMap<String, Int>()
        for (id in 0 until core.cache.Cache.getNPCDefinitionsSize()) {
            val d = try { core.cache.def.impl.NPCDefinition.forId(id) } catch (e: Exception) { continue }
            val name = d.name?.lowercase() ?: continue
            if (d.combatLevel > 0) out[name] = minOf(out[name] ?: Int.MAX_VALUE, d.combatLevel)
        }
        out
    }

    /** The combat level of the toughest NPC the guide fights: its `fight` steps' NPCs (by id, else name) and its Attack
     *  steps' targets; 0 where it names none. */
    fun foe(g: Map<String, Any?>?): Int = if (g == null) 0 else steps(g).maxOfOrNull { s ->
        val f = s["fight"] as? Map<*, *>
        val id = (f?.get("id") as? Number)?.toInt()
        val name = f?.get("npc") as? String ?: (s["target"] as? Map<*, *>)?.get("name")?.takeIf { attack(s) } as? String
        when {
            id != null -> core.cache.def.impl.NPCDefinition.forId(id).combatLevel.takeIf { it > 0 } ?: levels[name?.lowercase()] ?: 0
            name != null -> levels[name.lowercase()] ?: 0
            else -> 0
        }
    } ?: 0

    /**
     * The combat skills a kit fights [foe] (a combat level) with, in the melee set and with the food [outfit] gives: 40,
     * or 0.4 of the foe's level up to the next 5 where that is more, at most 75 (Contact!'s level 191 Giant Scarab: 75).
     */
    fun combat(foe: Int) = ((foe * 2 + 24) / 25 * 5).coerceIn(40, 75)

    /** A derived kit's length by its guide's steps (the rows' OSRS lengths run Very Short ~12 steps, Short ~19, Medium ~27, Long ~55). */
    fun length(steps: Int) = when { steps < 13 -> "Very Short"; steps < 22 -> "Short"; steps < 40 -> "Medium"; else -> "Long" }

    /**
     * [q]'s kit from its quick guide [g], by the rows' derived rule (kits.json's about): the guide's skills, combat
     * skills 40 where it fights, Agility 30; its required items (worn where it says worn), two energy potions, five
     * lobsters where it fights; its quests done and its quest points; the tile of its first step at stage 0, else of its
     * first step past the recovery ones. Null where the guide starts nowhere.
     */
    fun derive(q: Quests, g: Map<String, Any?>): Kit? {
        val steps = steps(g)
        val order = (g["order"] as? List<*>)?.mapNotNull { id -> steps.firstOrNull { it["id"] == id } }?.ifEmpty { null } ?: steps
        val first = order.firstOrNull { (it["when"] as? Map<*, *>)?.let { w -> w.size == 1 && (w["stage"] as? Number)?.toInt() == 0 } == true }
            ?: order.firstOrNull { it["kind"] != "recovery" } ?: return null
        val t = first["target"] as? Map<*, *> ?: return null
        val x = (t["x"] as? Number)?.toInt() ?: return null
        val y = (t["y"] as? Number)?.toInt() ?: return null
        val req = g["requirements"] as? Map<*, *>
        val fights = fights(g)
        val stats = LinkedHashMap<String, Int>()
        (req?.get("skills") as? Map<*, *>).orEmpty().forEach { (k, v) -> (v as? Number)?.let { stats[k.toString()] = it.toInt() } }
        if (fights) for (s in listOf("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Prayer", "Magic")) stats[s] = maxOf(stats[s] ?: 1, 40)
        stats["Agility"] = maxOf(stats["Agility"] ?: 1, 30)
        val quests = (req?.get("quests") as? List<*>).orEmpty().mapNotNull { n ->
            try { quest(n.toString()).questName to 100 } catch (e: IllegalArgumentException) { null }
        }.toMap()
        val worn = ArrayList<Item>()
        val inv = ArrayList<Item>()
        for (e in (req?.get("items") as? List<*>).orEmpty()) {
            val m = e as? Map<*, *> ?: continue
            val id = (m["id"] as? Number)?.toInt() ?: continue
            val item = Item(id, (m["count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1)
            if (m["worn"] == true && slot(item) >= 0 && worn.none { slot(it) == slot(item) }) worn.add(item) else inv.add(item)
        }
        inv.add(Item(3008, 2))
        if (fights) inv.add(Item(379, 5))
        return Kit(q, STANDARD, stats, worn, inv, emptyList(), quests, emptyMap(), emptyMap(), Location(x, y, (t["z"] as? Number)?.toInt() ?: 0), null,
            (req?.get("questPoints") as? Number)?.toInt() ?: 0, true, length(steps.size))
    }

    /**
     * [kit] with all its quest asks of the character, whatever its row says: the skills and quest points the game's own
     * requirements give the quest (core.game.requirement.QuestRequirements) and its guide's [g]; the quests both name done,
     * and every prerequisite's own prerequisites with them (Troll Stronghold's Death Plateau: its climbing boots are worn
     * only with it done); where the guide fights, the combat skills for its toughest foe ([combat]). A derived kit also
     * carries what the guide's items and recommended items it lacks (a recommended wearable of a fighting kit is left to
     * [outfit], which wears it).
     */
    fun complete(kit: Kit, g: Map<String, Any?>?): Kit {
        val req = g?.get("requirements") as? Map<*, *>
        val code = core.game.requirement.QuestRequirements.values().firstOrNull { it.quest == kit.quest }?.requirements.orEmpty()
        val stats = LinkedHashMap(kit.stats)
        fun atLeast(skill: String, level: Int) {
            val name = Skills.SKILL_NAME.firstOrNull { it.equals(skill, true) } ?: return
            if ((stats[name] ?: if (name == "Hitpoints") 10 else 1) < level) stats[name] = level
        }
        code.filterIsInstance<core.game.requirement.SkillReq>().forEach { atLeast(Skills.SKILL_NAME[it.skillId], it.level) }
        (req?.get("skills") as? Map<*, *>).orEmpty().forEach { (k, v) -> (v as? Number)?.let { atLeast(k.toString(), it.toInt()) } }
        if (fights(g)) combat(foe(g)).let { l -> COMBAT.forEach { atLeast(it, l) } }

        fun canon(n: String) = try { quest(n).questName } catch (e: IllegalArgumentException) { n }
        fun named(q: Quests): List<String> =
            core.game.requirement.QuestRequirements.values().firstOrNull { it.quest == q }?.requirements.orEmpty()
                .filterIsInstance<core.game.requirement.QuestReq>().map { it.questReq.quest.questName } +
                ((guide(q)?.get("requirements") as? Map<*, *>)?.get("quests") as? List<*>).orEmpty().map { it.toString() }
        val quests = LinkedHashMap<String, Int>()
        kit.quests.forEach { (n, s) -> quests[canon(n)] = s }
        val todo = ArrayDeque(quests.filterValues { it >= 100 }.keys + named(kit.quest))
        val seen = HashSet<String>()
        while (todo.isNotEmpty()) {
            val n = canon(todo.removeFirst())
            if (n == kit.quest.questName || !seen.add(n)) continue
            quests[n] = 100
            Quests.values().firstOrNull { it.questName == n }?.let { todo.addAll(named(it)) }
        }
        val points = maxOf(kit.questPoints, (req?.get("questPoints") as? Number)?.toInt() ?: 0,
            code.filterIsInstance<core.game.requirement.QPReq>().maxOfOrNull { it.amount } ?: 0)

        val inv = ArrayList(kit.inventory)
        if (kit.derived) {
            fun have(id: Int): Int {
                val note = ItemDefinition.forId(id).noteId
                return (kit.worn + inv + kit.bank).filter { it.id == id || (note > 0 && it.id == note) }.sumOf { it.amount }
            }
            fun spec(e: Any?): Item? {
                val m = e as? Map<*, *> ?: return null
                val id = (m["id"] as? Number)?.toInt() ?: return null
                return Item(id, (m["count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1)
            }
            fun alts(e: Any?) = ((e as? Map<*, *>)?.get("alt") as? List<*>).orEmpty().mapNotNull(::spec)
            val wanted = (req?.get("items") as? List<*>).orEmpty().map { it to false } + (req?.get("recommended") as? List<*>).orEmpty().map { it to true }
            for ((e, recommended) in wanted) {
                val item = spec(e) ?: continue
                if (recommended && fights(g) && slot(item) >= 0) continue
                val got = have(item.id) + alts(e).sumOf { have(it.id) }
                if (got < item.amount) inv.add(Item(item.id, item.amount - got))
            }
        }
        if (stats == kit.stats && quests == kit.quests && points == kit.questPoints && inv.size == kit.inventory.size) return kit
        return Kit(kit.quest, kit.category, stats, kit.worn, inv, kit.bank, quests, kit.varps, kit.attributes, kit.at, kit.trophies,
            points, kit.derived, kit.length)
    }

    /** The melee set by the kit's Defence, best first (530's ids): full helm, chainbody (a rune platebody needs Dragon
     *  Slayer done), platelegs, kiteshield; the scimitar by its Attack; and with them an amulet of strength, leather
     *  gloves and boots. */
    private val ARMOUR = listOf(40 to listOf(1163, 1113, 1079, 1201), 30 to listOf(1161, 1111, 1073, 1199), 20 to listOf(1159, 1109, 1071, 1197),
        10 to listOf(1165, 1107, 1077, 1195), 5 to listOf(1157, 1105, 1069, 1193), 1 to listOf(1153, 1101, 1067, 1191))
    private val WEAPON = listOf(40 to 1333, 30 to 1331, 20 to 1329, 10 to 1327, 5 to 1325, 1 to 1323)
    private val EXTRAS = listOf(1725, 1059, 1061)
    const val SLOTS = 28

    private fun slot(i: Item) = i.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1)
    private fun food(i: Item) = i.definition.hasAction("eat")
    /** Waterskins, which the desert drinks (DesertZone) though they have no Drink: never noted (Desert Treasure). */
    private val WATERSKINS = setOf(1823, 1825, 1827, 1829)
    private fun consumed(i: Item) = food(i) || i.definition.hasAction("drink") || i.id in WATERSKINS

    /**
     * [kit] made ready to play. Where its guide [g] fights: what a 2009 player at its levels brings, the guide's
     * recommended gear worn, the melee set at its Defence and Attack in the slots left, and food (the guide's recommended,
     * else ten lobsters) when it carries none. Every kit's pack is fitted to 28 slots ([fit]).
     */
    fun outfit(kit: Kit, g: Map<String, Any?>?): Kit {
        val worn = ArrayList(kit.worn)
        val inv = ArrayList(kit.inventory)
        if (fights(g)) {
            val level = { s: String -> kit.stats[s] ?: if (s == "Hitpoints") 10 else 1 }
            fun wear(i: Item) {
                val needs = i.definition.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS) ?: emptyMap()
                val twoHanded = worn.any { it.definition.getConfiguration(ItemConfigParser.TWO_HANDED, false) }
                if (slot(i) < 0 || worn.any { slot(it) == slot(i) } || (slot(i) == 5 && twoHanded)) return
                if (needs.all { (s, l) -> s !in Skills.SKILL_NAME.indices || level(Skills.SKILL_NAME[s]) >= l }) worn.add(i)
            }
            val recommended = ((g?.get("requirements") as? Map<*, *>)?.get("recommended") as? List<*>).orEmpty().mapNotNull { e ->
                val m = e as? Map<*, *>
                val id = (m?.get("id") as? Number)?.toInt() ?: return@mapNotNull null
                Item(id, (m["count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1)
            }
            recommended.filter { slot(it) >= 0 }.forEach { wear(Item(it.id)) }
            wear(Item(WEAPON.first { level("Attack") >= it.first }.second))
            ARMOUR.first { level("Defence") >= it.first }.second.forEach { wear(Item(it)) }
            EXTRAS.forEach { wear(Item(it)) }
            // ten lobsters, fifteen sharks against a foe of level 100 or more; the guide's recommended food first
            val (meal, need) = if (foe(g) >= 100) 385 to 15 else 379 to 10
            val carried = inv.filter(::food).sumOf { it.amount }
            if (carried < need) {
                val rec = recommended.filter(::food)
                if (rec.isNotEmpty() && carried == 0) inv.addAll(rec) else inv.add(Item(rec.firstOrNull()?.id ?: meal, need - carried))
            }
        }
        val own = ((g?.get("requirements") as? Map<*, *>)?.get("items") as? List<*>).orEmpty().mapNotNull { ((it as? Map<*, *>)?.get("id") as? Number)?.toInt() }.toSet()
        val (pack, banked) = fit(inv, own, if (fights(g)) inv.filter(::food).map { it.id }.toSet() else emptySet())
        if (worn.size == kit.worn.size && banked.isEmpty() && pack.size == kit.inventory.size && pack.zip(kit.inventory).all { (a, b) -> a.id == b.id && a.amount == b.amount }) return kit
        return Kit(kit.quest, kit.category, kit.stats, worn, pack, kit.bank + banked, kit.quests, kit.varps, kit.attributes, kit.at, kit.trophies,
            kit.questPoints, kit.derived, kit.length)
    }

    /** The slots [items] take: a stack one, anything else one each. */
    fun slots(items: List<Item>) = items.sumOf { if (it.definition.isStackable) 1 else it.amount }

    /**
     * [items] fitted to a pack's 28 slots (Desert Treasure's kit asked for 59, and the setup dropped what did not
     * fit, its waterskins among it): first what is neither eaten nor drunk goes noted where it has a note, the biggest
     * first and the quest's [own] items (its guide's) last; then the biggest stack of food or potions gives one to the
     * bank at a time, so each keeps a share, and the quest's own (Death Plateau's ten bread for Tenzing) only once
     * nothing else is left to bank. The food [kept] for a fight counts as the quest's own, and its last five are banked
     * last of all (Recipe for Disaster's sharks beside its 35 ingredients). Returns the pack and what went to the bank.
     */
    fun fit(items: List<Item>, own: Set<Int> = emptySet(), kept: Set<Int> = emptySet()): Pair<List<Item>, List<Item>> {
        val pack = items.map { Item(it.id, it.amount) }.toMutableList()
        val bank = ArrayList<Item>()
        for (i in pack.indices.sortedWith(compareBy({ pack[it].id in own }, { -pack[it].amount }))) {
            if (slots(pack) <= SLOTS) break
            val it = pack[i]
            if (it.amount > 1 && !it.definition.isStackable && !consumed(it) && it.noteChange != it.id) pack[i] = Item(it.noteChange, it.amount)
        }
        while (slots(pack) > SLOTS) {
            val eat = pack.filter { it.id in kept }.sumOf { it.amount }
            fun band(item: Item) = when { item.id in kept -> if (eat > 5) 10_000 else 0; item.id in own -> 10_000; else -> 20_000 }
            val i = pack.indices.filter { !pack[it].definition.isStackable }
                .maxByOrNull { band(pack[it]) + (if (consumed(pack[it])) 1000 else 0) + pack[it].amount } ?: break
            val it = pack[i]
            if (it.amount > 1) pack[i] = Item(it.id, it.amount - 1) else pack.removeAt(i)
            val b = bank.indexOfFirst { x -> x.id == it.id }
            if (b >= 0) bank[b] = Item(it.id, bank[b].amount + 1) else bank.add(Item(it.id, 1))
        }
        return pack to bank
    }

    fun standard(q: Quests): Kit = standard()[q]
        ?: throw IllegalArgumentException("${q.questName} has no Standard kit yet; quests: ${standard().keys.joinToString { it.questName }}")

    private fun parse(m: Map<*, *>): Kit {
        fun items(k: String) = (m[k] as? List<*>).orEmpty().map { e -> e as Map<*, *>; Item((e["id"] as Number).toInt(), (e["count"] as? Number)?.toInt() ?: 1) }
        val at = m["at"] as Map<*, *>
        return Kit(quest(m["quest"].toString()), STANDARD,
            (m["stats"] as? Map<*, *>).orEmpty().map { (k, v) -> k.toString() to (v as Number).toInt() }.toMap(),
            items("worn"), items("inventory"), items("bank"),
            (m["quests"] as? Map<*, *>).orEmpty().map { (k, v) -> k.toString() to (v as Number).toInt() }.toMap(),
            varps(m),
            (m["attributes"] as? Map<*, *>).orEmpty().map { (k, v) -> k.toString() to v }.toMap(),
            Location((at["x"] as Number).toInt(), (at["y"] as Number).toInt(), (at["z"] as? Number)?.toInt() ?: 0),
            (m["trophies"] as? List<*>)?.map { (it as Number).toInt() }, (m["questPoints"] as? Number)?.toInt() ?: 0, m["derived"] == true, m["length"]?.toString() ?: "Medium")
    }

    /** A row's varps, with its varbits ({id: value}: Temple at Senntisten's museum Kudos) set in the varps that hold them. */
    private fun varps(m: Map<*, *>): Map<Int, Int> {
        val out = (m["varps"] as? Map<*, *>).orEmpty().map { (k, v) -> k.toString().toInt() to (v as Number).toInt() }.toMap(LinkedHashMap())
        (m["varbits"] as? Map<*, *>).orEmpty().forEach { (k, v) ->
            val d = core.cache.def.impl.VarbitDefinition.forId(k.toString().toInt())
            out[d.varpId] = (out[d.varpId] ?: 0) or (((v as Number).toInt() and d.mask) shl d.startBit)
        }
        return out
    }

    /** Open: [q]'s Standard kit with the runner's own [worn] and [inventory] ({id, count} each), checked before anything is applied. */
    fun open(q: Quests, worn: List<*>?, inventory: List<*>?): Kit {
        val std = standard(q)
        fun items(list: List<*>?) = list.orEmpty().map { e ->
            val m = e as? Map<*, *> ?: throw IllegalArgumentException("an item is {id, count}")
            val id = (m["id"] as? Number)?.toInt() ?: throw IllegalArgumentException("an item needs its id")
            val def = ItemDefinition.getDefinitions()[id]
            if (def == null || def.name == null || def.name == "null") throw IllegalArgumentException("no item $id in the cache")
            if (!def.isTradeable) throw IllegalArgumentException("${def.name} is untradeable: Open kits are tradeable items (each has a price to bracket by)")
            Item(id, (m["count"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1)
        }
        val w = items(worn); val inv = items(inventory)
        val slots = inv.sumOf { if (it.definition.isStackable) 1 else it.amount }
        if (slots > 28) throw IllegalArgumentException("$slots inventory slots: a kit carries 28")
        val level = { skill: Int -> std.stats.entries.firstOrNull { it.key.equals(Skills.SKILL_NAME[skill], true) }?.value ?: if (skill == Skills.HITPOINTS) 10 else 1 }
        val used = HashSet<Int>()
        for (it in w) {
            val slot = it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1)
            if (slot < 0) throw IllegalArgumentException("${it.name} is not worn")
            if (!used.add(slot)) throw IllegalArgumentException("two worn items for one slot (${it.name})")
            val needs = it.definition.getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS) ?: emptyMap()
            needs.entries.firstOrNull { (s, l) -> s in Skills.SKILL_NAME.indices && level(s) < l }?.let { (s, l) ->
                throw IllegalArgumentException("${it.name} needs ${Skills.SKILL_NAME[s]} $l; ${q.questName}'s kit has ${level(s)}")
            }
        }
        return Kit(q, OPEN, std.stats, w, inv, emptyList(), std.quests, std.varps, std.attributes, std.at, std.trophies, std.questPoints, std.derived, std.length)
    }
}

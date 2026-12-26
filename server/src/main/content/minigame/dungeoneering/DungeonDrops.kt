package content.minigame.dungeoneering

import core.cache.def.impl.NPCDefinition
import kotlin.random.Random

/**
 * What a dungeon monster drops (the 2011 wiki's Daemonheim monster pages, 2011-10 captures, and its Dungeoneering/Slayer
 * page; none gives a rate): its 100% drop (bones of its kind, or ashes), now and then one of its own (a weapon or tool
 * of its kind at the tier of its level, a forgotten one's armour, a Slayer creature's unique), and now and then one of
 * Daemonheim's drops every monster shares (food, the low tiers' daggers, runes, torn bags, ores, branches, textiles,
 * herbs, seeds, charms, coins and a few tools and supplies). Items only a later cache has are left out: the impious and
 * infernal ashes (plain ashes here), the frost dragon bones (dragon bones), the forgotten mage's blastbox.
 *
 * Ours, where the wiki is silent: a monster of level L drops tier L / 13 (1 to 10); its own drop one time in five (a
 * Slayer creature's unique one in eight, an anti-dragon shield from who drops it commonly one in five; a forgotten warrior, ranger or mage two tries at one in two, "typically 2
 * pieces"); a shared drop one time in two, food, runes and coins three times as likely as the rest.
 *
 * A kill's drops are its [Roll]s ([rolls], [bossRolls]): what falls is rolled on them, and the wiki and the client's drop
 * viewer list them ([tables]).
 */
object DungeonDrops {
    /** [amount] of item [id], and one time in two [with] beside it. */
    class Drop(val id: Int, val amount: IntRange = 1..1, val with: Drop? = null)

    /** One roll of a kill: [times] times over, one time in [oneIn] one drop of one of [kinds], each a weight and its drops, all as likely. */
    class Roll(val oneIn: Int, val kinds: List<Pair<Int, List<Drop>>>, val times: Int = 1) {
        val weight = kinds.sumOf { it.first }

        fun fall(rnd: Random): List<Pair<Int, Int>> = (0 until times).flatMap {
            if (rnd.nextInt(oneIn) != 0) return@flatMap emptyList()
            var w = rnd.nextInt(weight)
            val drop = kinds.first { w -= it.first; w < 0 }.second.random(rnd)
            listOfNotNull(drop, drop.with?.takeIf { rnd.nextInt(2) == 0 }).map { it.id to it.amount.random(rnd) }
        }
    }

    private val M = Supplies.METALS; private val L = Supplies.LEATHERS; private val C = Supplies.CLOTHS; private val W = Supplies.WOODS

    /** Each monster's 100% drop, by name (none for those whose page gives none). */
    val ALWAYS: Map<String, String> = listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage", "Giant rat", "Ice warrior", "Ice elemental",
        "Hydra", "Earth warrior", "Hobgoblin", "Zombie", "Skeleton", "Guard dog", "Brute", "Crawling hand", "Seeker",
        "Mysterious mage").associateWith { "Bones" } +
        listOf("Thrower troll", "Ice giant", "Ice troll", "Giant skeleton", "Hill giant").associateWith { "Big bones" } +
        listOf("Frost dragon", "Green dragon", "Iron dragon", "Black dragon").associateWith { "Dragon bones" } +
        mapOf("Ankou" to "Bones", "Reborn mage" to "Ashes") +
        listOf("Bat", "Giant bat").associateWith { "Bat bones" } +
        listOf("Icefiend", "Edimmu", "Pyrefiend", "Nechryael").associateWith { "Ashes" }

    /** A tiered family: the names of tier t (0-9), one of which drops. */
    class Family(val names: (Int) -> List<String>)
    private fun metal(vararg kinds: String) = Family { t -> kinds.map { "${M[t]} $it" } }

    /** Each monster's own drops: a tiered family, or fixed names (a Slayer creature's uniques). */
    val OWN: Map<String, Family> = mapOf(
        "Forgotten warrior" to metal("gauntlets", "boots", "full helm", "kiteshield", "chainbody", "platelegs", "plateskirt", "platebody",
            "2h sword", "battleaxe", "dagger", "longsword", "maul", "rapier", "spear", "warhammer"),
        "Forgotten ranger" to Family { t -> listOf("vambraces", "boots", "coif", "body", "chaps").map { "${L[t]} $it" } + listOf("${W[t]} shortbow", "${W[t]} longbow", "${M[t]} arrows") },
        "Forgotten mage" to Family { t -> listOf("gloves", "shoes", "hood", "robe bottom", "robe top").map { "${C[t]} $it" } + "${W[t]} staff" },
        "Ice warrior" to metal("rapier"), "Animated pickaxe" to metal("pickaxe"), "Brute" to metal("maul"),
        "Icefiend" to Family { listOf("Frostbite dagger", "Hailstorm dagger") },
    )
    val UNIQUES: Map<String, List<String>> = mapOf(
        "Crawling hand" to listOf("Silver precision bracelet", "Golden precision bracelet"), "Cave crawler" to listOf("Sunstriker boots", "Marksman boots"),
        "Cave slime" to listOf("Incantor's boots", "Sorcerer's boots"), "Pyrefiend" to listOf("Flameburst defender"),
        "Night spider" to listOf("Shadow silk hood"), "Jelly" to listOf("Absorption boots", "Grounding boots"),
        "Spiritual guardian" to listOf("Protector's ward", "Guardian's ward"), "Seeker" to listOf("Seeker's charm"),
        "Nechryael" to listOf("Doomcore staff"), "Edimmu" to listOf("Blood necklace"), "Soulgazer" to listOf("Hexhunter bow"),
    )

    /** Who drops an anti-dragon shield commonly (its page, 2011-07), beside the one every monster may ([MISC]). */
    val DRAGON_SHIELD = setOf("Iron dragon", "Night spider")

    val FOOD = listOf("Heim crab", "Red-eye", "Dusk eel", "Giant flatfish", "Short-finned eel", "Web snipper", "Bouldabass", "Salve eel")
    val RUNES = listOf("Air rune", "Mind rune", "Water rune", "Earth rune", "Fire rune", "Body rune", "Cosmic rune", "Chaos rune", "Astral rune",
        "Nature rune", "Law rune", "Death rune", "Blood rune", "Soul rune")
    val SEEDS = listOf("Cave potato seed", "Gissel mushroom spore", "Edicap mushroom spore", "Sagewort seed", "Valerian seed", "Aloe seed",
        "Wormwood seed", "Magebane seed", "Featherfoil seed", "Winter's grip seed", "Lycopus seed", "Buckthorn seed")
    val MISC = listOf("Anti-dragon shield", "Tinderbox", "Hammer", "Bow string", "Vial", "Knife", "Needle", "Thread", "Fly fishing rod", "Feather",
        "Rune essence")

    /**
     * Each boss's drop (its 2011-10 page; Stomp's, which served no capture, the wiki's page of today): one piece of its
     * own kind, "random" among tiers 1 to 11. Ours: one kill in [ANY_TIER] any of the eleven, so every boss can drop
     * its tier 11 (the primal, sagittarian or celestial piece, each "only obtainable" from it: no boss's level reaches
     * 143), else the tier of its level (as a monster's, tier 11 at level 143 on). Sagittare and the skeletal trio also
     * drop 125 arrows of the piece's tier, one time in two ("randomly"; tier 11's the sagittarian). The journals the
     * pages list are Dungeoneering's later lore, not in this cache.
     */
    val BOSS: Map<String, (Int) -> String> = mapOf(
        "Gluttonous behemoth" to { t -> "${M[t]} boots" }, "Astea Frostweb" to { t -> "${C[t]} shoes" },
        "Icy Bones" to { t -> "${L[t]} vambraces" }, "Luminescent icefiend" to { t -> "${M[t]} dagger" },
        "Plane-freezer Lakhrahnaz" to { t -> "${M[t]} gauntlets" }, "To'Kash the Bloodchiller" to { t -> "${C[t]} gloves" },
        "Hobgoblin Geomancer" to { t -> "${L[t]} boots" }, "Bulwark beast" to { t -> "${M[t]} hatchet" },
        "Unholy cursebearer" to { t -> STAVES[t] }, "Bal'lak the Pummeller" to { t -> "${M[t]} warhammer" },
        "Rammernaut" to { t -> "${M[t]} maul" }, "Lexicus Runewright" to { t -> "${C[t]} hood" }, "Stomp" to { t -> "${L[t]} coif" },
        "Night-gazer Khighorahk" to { t -> "${M[t]} plateskirt" }, "Sagittare" to { t -> "${W[t]} longbow" },
        // the skeletal horde's, given as the skinweaver ends it
        "Divine skinweaver" to { t -> "${M[t]} full helm" }, "Shadow-Forger Ihlakhizan" to { t -> "${M[t]} kiteshield" },
        "Har'Lakk the Riftsplitter" to { t -> "${M[t]} rapier" },
        "Gravecreeper" to { t -> "${M[t]} chainbody" }, "Necrolord" to { t -> "${L[t]} chaps" },
        "Runebound behemoth" to { t -> "${C[t]} robe bottom" }, "Flesh-Spoiler Haasghenahk" to { t -> "${M[t]} platelegs" },
        "Yk'Lagor the Thunderous" to { t -> "${M[t]} battleaxe" },
        // the skeletal trio's, given by the last of the three to die
        "Skeletal warrior" to { t -> "${W[t]} shortbow" }, "Skeletal sorcerer" to { t -> "${W[t]} shortbow" },
        "Skeletal archer" to { t -> "${W[t]} shortbow" },
        "Blink" to { t -> "${M[t]} longsword" }, "Warped Gulega" to { t -> "${C[t]} robe top" }, "Dreadnaut" to { t -> "${M[t]} platebody" },
        "Hope devourer" to { t -> "${L[t]} body" }, "World-gorger Shukarhazh" to { t -> "${M[t]} spear" },
        "Kal'Ger the Warmonger" to { t -> "${M[t]} 2h sword" },
    )
    /** The other piece the bulwark beast drops, as likely as its hatchet (the wiki's table of the bosses, 2012-10: "Pickaxes and hatchets"). */
    private val OR: Map<String, (Int) -> String> = mapOf("Bulwark beast" to { t -> "${M[t]} pickaxe" })
    /** The cursebearer's staves, by tier (its page's order). */
    val STAVES = listOf("Air staff", "Empowered air staff", "Water staff", "Empowered water staff", "Earth staff", "Empowered earth staff",
        "Fire staff", "Empowered fire staff", "Catalytic staff", "Empowered catalytic staff", "Celestial catalytic staff")

    const val ANY_TIER = 10
    /** The bosses that drop arrows with their piece (the sagittarian arrows' page). */
    private val ARROWS = setOf("Sagittare", "Skeletal warrior", "Skeletal sorcerer", "Skeletal archer")

    /** What boss [name] of [level] rolls: its piece, the tier of its level or any. */
    fun bossRolls(name: String, level: Int): List<Roll> {
        val piece = BOSS[name.trim()] ?: return emptyList()
        val pieces = (0..10).map { t -> listOfNotNull(piece, OR[name.trim()]).map { piece ->
            Drop(id(piece(t)), with = if (name.trim() in ARROWS) Drop(id(if (t == 10) "Sagittarian arrows" else "${M[t]} arrows"), 125..125) else null)
        } }
        return listOf(Roll(1, listOf(1 to pieces.flatten(), ANY_TIER - 1 to pieces[(level / 13).coerceIn(1, 11) - 1])))
    }

    /** What boss [name] of [level] drops: (our obj, amount). */
    fun boss(name: String, level: Int, rnd: Random = Random): List<Pair<Int, Int>> = bossRolls(name, level).flatMap { it.fall(rnd) }

    /** The tier (0-9) a monster of [level] drops. */
    fun tier(level: Int): Int = (level / 13).coerceIn(1, 10) - 1

    /** The obj of that name; the cache writes the eighth cloth's pieces as one word (Ectoshoes). */
    fun id(name: String): Int = Supplies.byName[name] ?: Supplies.byName[name.replace("Ecto ", "Ecto")] ?: error("no Dungeoneering obj $name")

    /** Puts [n] of [id] on [at] for the whole party: dungeon objs are untradeable, which would keep a drop private to
     *  its dropper, and a monster's has none. It lies until the floor ends. */
    fun place(id: Int, n: Int, at: core.game.world.map.Location): core.game.node.item.GroundItem =
        core.game.node.item.GroundItemManager.create(core.game.node.item.GroundItem(core.game.node.item.Item(id, n), at, 1_000_000, null).also { it.forceVisible = true })

    /**
     * Where a kill's drops fall: where the monster died, or at its killer's feet when the killer, close by, cannot walk
     * to that tile (a monster shot across a pit, or one that stood in a corner of the room nobody can step into).
     */
    fun spot(at: core.game.world.map.Location, killer: core.game.node.entity.Entity?): core.game.world.map.Location {
        val p = killer as? core.game.node.entity.player.Player ?: return at
        if (p.location.z != at.z || !p.location.withinDistance(at, 16)) return at
        val path = core.game.world.map.path.Pathfinder.find(p.location, at)
        return if (path.isSuccessful && !path.isMoveNear) at else core.game.world.map.Location.create(p.location)
    }

    /** What a monster [name] of [level] rolls: its 100% drop, its own, its unique, a shield, and one every monster shares. */
    fun rolls(name: String, level: Int): List<Roll> {
        val n = name.trim(); val t = tier(level)
        val forgotten = n.startsWith("Forgotten")
        if (n == "Mysterious mage") return listOf(Roll(1, listOf(1 to listOf(Drop(id(ALWAYS.getValue(n))))))) // its page, 2011-12: nothing else
        return listOfNotNull(
            ALWAYS[n]?.let { Roll(1, listOf(1 to listOf(Drop(id(it))))) },
            OWN[n]?.let { f -> Roll(if (forgotten) 2 else 5, listOf(1 to f.names(t).map { Drop(id(it), if (it.endsWith(" arrows")) 5..30 else 1..1) }), if (forgotten) 2 else 1) },
            UNIQUES[n]?.let { u -> Roll(8, listOf(1 to u.map { Drop(id(it)) })) },
            if (n in DRAGON_SHIELD) Roll(5, listOf(1 to listOf(Drop(id("Anti-dragon shield"))))) else null,
            Roll(2, shared(t)),
        )
    }

    /** What a monster [name] of [level] drops this kill: (our obj, amount). */
    fun roll(name: String, level: Int, rnd: Random = Random): List<Pair<Int, Int>> = rolls(name, level).flatMap { it.fall(rnd) }

    /** The drops every monster shares, for tier [t]: each kind with its weight. */
    private fun shared(t: Int): List<Pair<Int, List<Drop>>> {
        fun upTo(last: Int, drop: (Int) -> Drop) = (0..last).map(drop)
        return listOf(
            3 to upTo(minOf(t, FOOD.size - 1)) { Drop(id(FOOD[it])) },
            3 to upTo(minOf(4 + t, RUNES.size - 1)) { Drop(id(RUNES[it]), 5..10 + 5 * t) },
            3 to listOf(Drop(Smuggler.COINS, 10..100 + 100 * t)),
            1 to upTo(minOf(t, 4)) { Drop(id("${M[it]} dagger")) },
            1 to upTo(t) { Drop(id("${L[it]} torn bag")) },
            1 to upTo(minOf(t, 4)) { Drop(Resource.ORE.product(it), 1..3) },
            1 to upTo(minOf(t, 4)) { Drop(Resource.TREE.product(it), 1..3) },
            1 to upTo(minOf(t, 4)) { Drop(Resource.TEXTILE.product(it), 1..3) },
            1 to upTo(minOf(t, 8)) { Drop(Dg.obj(ResourceListeners.GRIMY_HERBS + 2 * it)) },
            1 to SEEDS.map { Drop(id(it)) },
            1 to upTo(3) { Drop(Dg.obj(ResourceListeners.CHARMS + it), 1..3) },
            1 to MISC.map { Drop(id(it), if (it == "Feather" || it == "Rune essence") 5..20 else 1..1) },
        )
    }

    /** A line of a monster's drops as the wiki and the drop viewer show it: [amount] "5-10", [rate] "always", "1/24", or "1/32 (2 rolls)". */
    data class Line(val id: Int, val amount: String, val rate: String)

    /** [rolls] as a list, the likeliest first; an item two of them give is one line, its amounts and rates side by side. */
    fun lines(rolls: List<Roll>): List<Line> {
        class Chance(val drop: Drop, val n: Long, val d: Long, val times: Int)
        val all = rolls.flatMap { r ->
            val drops = r.kinds.flatMap { (w, drops) ->
                val d = r.oneIn.toLong() * r.weight * drops.size
                drops.flatMap { listOfNotNull(Triple(it, w.toLong(), d), it.with?.let { b -> Triple(b, w.toLong(), 2 * d) }) }
            }
            drops.groupBy { it.first.id }.values.map { same ->
                val (n, d) = same.map { it.second to it.third }.reduce { (a, b), (c, e) -> a * e + c * b to b * e }
                val by = gcd(n, d)
                Chance(same[0].first, n / by, d / by, r.times)
            }
        }
        return all.groupBy { it.drop.id }.toList().sortedByDescending { (_, c) -> c.sumOf { it.times * it.n.toDouble() / it.d } }.map { (id, c) ->
            Line(id, c.map { it.drop.amount.run { if (first == last) "$first" else "$first-$last" } }.distinct().joinToString(", "),
                c.joinToString(", ") { (if (it.n == it.d) "always" else "${it.n}/${it.d}") + if (it.times > 1) " (${it.times} rolls)" else "" })
        }
    }
    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** What the kill of our npc [id] rolls, as [DungeonMonster] and [Mastyx] have it. */
    fun rollsOf(id: Int): List<Roll> {
        val d = NPCDefinition.forId(id); val name = d.name.trim()
        val mastyx = Hunting.tierOfNpc(id, Hunting.MASTYX)
        return when {
            mastyx != null -> listOf(Hunting.HIDE + 2 * mastyx, Hunting.BIG_BONES).map { Roll(1, listOf(1 to listOf(Drop(Dg.obj(it))))) }
            name.startsWith("Famished ") -> emptyList() // World-gorger's eyes close, and are gone with him
            name in BOSS -> bossRolls(name, d.combatLevel)
            else -> rolls(name, d.combatLevel)
        }
    }

    /** The drops of the monsters [ids], all named [name] and of [levels]. */
    class Table(val name: String, val levels: String, val ids: List<Int>, val drops: List<Line>)

    /** Every monster of Daemonheim with what it drops, one table for those of a name that drop alike, the weakest first. */
    fun tables(): List<Table> {
        fun span(levels: List<Int>) = levels.minOrNull()!!.let { lo -> levels.maxOrNull()!!.let { hi -> if (lo == hi) "$lo" else "$lo-$hi" } }
        // what a player can fight there; the death spawn, the necromancer's summon, is on no floor
        val fought = (Dg.npc(9711)..Dg.npc(11257)).plus(Dg.ported634(0..14000)).mapNotNull { NPCDefinition.forId(it) }
            .filter { it.name != null && it.combatLevel > 0 && it.options?.contains("Attack") == true && it.name != "Death spawn" && DgFamiliars.of(it.id) == null }
        val tables = fought.sortedBy { it.combatLevel }.groupBy { it.name.trim() to lines(rollsOf(it.id)) }
            .map { (k, same) -> Table(k.first, span(same.map { it.combatLevel }), same.map { it.id }, k.second) }
        // the skinweaver has no level and is not fought: what she gives follows her floor's
        val skinweaver = (1..143).groupBy { lines(bossRolls("Divine skinweaver", it)) }.map { (drops, levels) ->
            Table("Divine skinweaver", (if (143 in levels) "143+" else span(levels)) + " (her floor's monsters)", emptyList(), drops)
        }
        return tables + skinweaver
    }
}

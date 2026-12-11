package content.minigame.dungeoneering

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
 * Slayer creature's unique one in eight; a forgotten warrior, ranger or mage two tries at one in two, "typically 2
 * pieces"); a shared drop one time in two, food, runes and coins three times as likely as the rest.
 */
object DungeonDrops {
    private val M = Supplies.METALS; private val L = Supplies.LEATHERS; private val C = Supplies.CLOTHS; private val W = Supplies.WOODS

    /** Each monster's 100% drop, by name (none for those whose page gives none). */
    val ALWAYS: Map<String, String> = listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage", "Giant rat", "Ice warrior", "Ice elemental",
        "Hydra", "Earth warrior", "Hobgoblin", "Zombie", "Skeleton", "Guard dog", "Brute", "Crawling hand", "Seeker").associateWith { "Bones" } +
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
    /** The cursebearer's staves, by tier (its page's order). */
    val STAVES = listOf("Air staff", "Empowered air staff", "Water staff", "Empowered water staff", "Earth staff", "Empowered earth staff",
        "Fire staff", "Empowered fire staff", "Catalytic staff", "Empowered catalytic staff", "Celestial catalytic staff")

    const val ANY_TIER = 10
    /** The bosses that drop arrows with their piece (the sagittarian arrows' page). */
    private val ARROWS = setOf("Sagittare", "Skeletal warrior", "Skeletal sorcerer", "Skeletal archer")

    /** What boss [name] of [level] drops. */
    fun boss(name: String, level: Int, rnd: Random = Random): List<Pair<Int, Int>> {
        val piece = BOSS[name] ?: return emptyList()
        val t = if (rnd.nextInt(ANY_TIER) == 0) rnd.nextInt(11) else (level / 13).coerceIn(1, 11) - 1
        val out = arrayListOf(id(piece(t)) to 1)
        if (name in ARROWS && rnd.nextInt(2) == 0) out += id(if (t == 10) "Sagittarian arrows" else "${M[t]} arrows") to 125
        return out
    }

    /** The tier (0-9) a monster of [level] drops. */
    fun tier(level: Int): Int = (level / 13).coerceIn(1, 10) - 1

    fun id(name: String): Int = Supplies.byName[name] ?: error("no Dungeoneering obj $name")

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

    /** What a monster [name] of [level] drops this kill: (our obj, amount). */
    fun roll(name: String, level: Int, rnd: Random = Random): List<Pair<Int, Int>> {
        val t = tier(level)
        val out = ArrayList<Pair<Int, Int>>()
        ALWAYS[name]?.let { out += id(it) to 1 }
        OWN[name]?.let { f ->
            val forgotten = name.startsWith("Forgotten")
            repeat(if (forgotten) 2 else 1) {
                if (rnd.nextInt(if (forgotten) 2 else 5) != 0) return@repeat
                val n = f.names(t).random(rnd)
                out += id(n) to if (n.endsWith(" arrows")) rnd.nextInt(5, 31) else 1
            }
        }
        UNIQUES[name]?.let { if (rnd.nextInt(8) == 0) out += id(it.random(rnd)) to 1 }
        if (rnd.nextInt(2) == 0) out += shared(t, rnd)
        return out
    }

    /** One of the drops every monster shares, for tier [t]. */
    fun shared(t: Int, rnd: Random): Pair<Int, Int> {
        val kinds = listOf(0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        return when (kinds.random(rnd)) {
            0 -> id(FOOD[rnd.nextInt(minOf(t, FOOD.size - 1) + 1)]) to 1
            1 -> id(RUNES[rnd.nextInt(minOf(4 + t, RUNES.size - 1) + 1)]) to rnd.nextInt(5, 11 + 5 * t)
            2 -> Smuggler.COINS to rnd.nextInt(10, 101 + 100 * t)
            3 -> id("${M[rnd.nextInt(minOf(t, 4) + 1)]} dagger") to 1
            4 -> id("${L[rnd.nextInt(t + 1)]} torn bag") to 1
            5 -> Resource.ORE.product(rnd.nextInt(minOf(t, 4) + 1)) to rnd.nextInt(1, 4)
            6 -> Resource.TREE.product(rnd.nextInt(minOf(t, 4) + 1)) to rnd.nextInt(1, 4)
            7 -> Resource.TEXTILE.product(rnd.nextInt(minOf(t, 4) + 1)) to rnd.nextInt(1, 4)
            8 -> Dg.obj(ResourceListeners.GRIMY_HERBS + 2 * rnd.nextInt(minOf(t, 8) + 1)) to 1
            9 -> id(SEEDS[rnd.nextInt(SEEDS.size)]) to 1
            10 -> Dg.obj(ResourceListeners.CHARMS + rnd.nextInt(4)) to rnd.nextInt(1, 4)
            else -> id(MISC[rnd.nextInt(MISC.size)]).let { it to if (it == id("Feather") || it == id("Rune essence")) rnd.nextInt(5, 21) else 1 }
        }
    }
}

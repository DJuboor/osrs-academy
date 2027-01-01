package content.interfaces

import content.data.consumables.Consumables
import content.item.Toolbelt
import content.skill.cooking.CookableItems
import content.skill.crafting.Gems
import content.skill.farming.Plantable
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import content.skill.herblore.UnfinishedPotion
import content.skill.herblore.Overload
import content.skill.mining.MiningNode
import content.skill.prayer.Bones
import content.skill.runecrafting.CombinationRune
import content.skill.runecrafting.Rune
import content.skill.runecrafting.UltraPouch
import content.skill.skillcapes.MaxCape
import content.skill.slayer.RewardItems
import content.skill.slayer.SuperiorItems
import content.skill.smithing.Bar
import content.skill.summoning.SummoningPouch
import content.skill.summoning.SummoningScroll
import content.skill.woodcutting.WoodcuttingNode
import content.system.CollectorItems
import core.api.EquipmentSlot
import core.cache.def.impl.ItemDefinition
import core.game.consumable.Drink
import core.game.consumable.Food
import core.game.consumable.Potion
import core.game.global.Skillcape
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import org.rs09.consts.Items

/**
 * The bank's Sort button, which the academy client adds to the bar beside Search (the client's AcademyBankWorn; the
 * order answers players' requests). Viewing a tab it sorts that tab; viewing all it
 * sorts each tab and the untabbed items, every item staying in its tab. Sort orders what the tab holds when pressed: an
 * item deposited later goes to its tab's end until the next Sort.
 *
 * The order, one rule set ([Kind], then each kind's own):
 *
 * 1. Coins.
 * 2. Reward containers ([REWARDS]): the rune pouch, the looting bag, the seed box, herb sack, mining bag and satchel, the
 *    essence pouch, the bonecrusher and charm collector, the imbued heart and eternal gem.
 * 3. In a combat tab only (one that holds a weapon, armour or ammunition), its supplies: food, the most healing first;
 *    then potions in the order they are drunk for a fight ([POTIONS]): Saradomin brew, overload, super attack, super
 *    strength, super defence, attack, strength, defence, combat, ranging, magic, prayer, super restore, restore, Sanfew
 *    serum, antipoison, super antipoison, antipoison+, antipoison++, antifire, energy, super energy, summoning, Zamorak
 *    brew; any other potion after them, the highest Herblore level first. A potion's doses sit together, (4) first.
 * 4. Tools, skill by skill ([TOOLS]): axes and the tinderbox; pickaxes and the hammer; nets, rods, harpoon and pots;
 *    knife, chisel, needle, thread, shears, the glassblowing pipe and moulds; saw; pestle and mortar; rake, spade,
 *    dibber, secateurs, trowel and watering cans; hunting gear; Slayer's tools; rope; Runecrafting pouches, small to
 *    giant. Within a family the lowest tier first (bronze axe to dragon axe).
 * 5. Equipment: melee, then ranged, then magic. In each style, first what belongs to no set: capes (a skillcape's hood,
 *    the cape, its trimmed cape: one place, the Max cape's too), amulets, rings. Then armour set by set, a set being the
 *    armour that shares its name's first word (rune, black d'hide, mystic, Ahrim's): the sets from the lowest tier (a
 *    set stands at its weakest piece's combat requirement, then bonuses), each set's pieces together as helmet, body,
 *    legs, shield, gloves, boots. Then weapons, then ammunition: by type, the name less its tier (every spear together,
 *    every shortbow), types by name; in a type the lowest tier first (bronze, rune, dragon spear; shortbow, yew
 *    shortbow, magic shortbow). Ranged's ammunition follows what fires it: bows, then arrows; crossbows
 *    (and Karil's), then bolts and bolt racks; then thrown weapons. Wearables with no combat use follow, by slot.
 * 6. Rune essence and pure essence, then runes by family, each from the lowest Runecrafting level: elemental (air,
 *    water, earth, fire), combination (mist, dust, mud, smoke, steam, lava), utility (body, cosmic, astral, nature,
 *    law), combat (mind, chaos, death, blood, soul). Then magic's weapons (staves and wands), ordered as 5's weapons.
 * 7. Herblore, potion by potion from the lowest Herblore level ([RECIPES]): the potion ((4) first), its unfinished
 *    potion, its herb clean then grimy, its secondary. A part more than one potion is made from (eye of newt, an irit
 *    potion (unf)) stands with the lowest-level of them that the tab holds another part of (the potion, or the other
 *    ingredient), else with the lowest-level one it makes; a part whose potion is not there stands where that potion
 *    would. A potion Herblore has no such recipe for follows the recipes of its level, or all of them. In a combat
 *    tab the potions themselves are its supplies (3) and the parts stay here. Then food, the most healing first.
 * 8. Materials, each from the highest level down (as first asked: rune bar to bronze bar, runite ore to copper): bars,
 *    ores, gems (every cut gem, then every uncut one), logs, seeds, raw food.
 * 9. What no kind above takes, group by group, known by its name ([GROUPS], each in its own order): Summoning's (charms:
 *    gold, green, crimson, blue; spirit shards, pouches, scrolls), bones and ashes, talismans, Crafting's, Fletching's,
 *    Construction's and Farming's materials, Hunter's jars, cooking ingredients, drinks, vessels, burnt food, teleport
 *    tablets, clue items, tokens and tickets, keys, armour sets, the cannon and the parts of rare weapons and shields,
 *    curios (beads, flowers, artefacts to sell, lights), books and papers. Tree seeds follow the other seeds, pyre logs and
 *    firelighters the logs.
 * 10. Everything else by name.
 *
 * A placeholder sorts exactly as its item would: the key is the item's id and what else the tab holds.
 */
object BankSort {
    const val BANK = 762
    const val BUTTON = 155 // after Show worn items' slots (BankWorn.SLOT, 141..154)

    enum class Kind { COINS, REWARD, SUPPLY_FOOD, SUPPLY_POTION, TOOL, MELEE, RANGED, MAGIC, WORN, RUNE, STAFF, HERBLORE, FOOD, BAR, ORE, GEM, LOGS, SEED, RAW,
        SUMMONING, BONES, TALISMAN, CRAFTING, FLETCHING, CONSTRUCTION, FARMING, HUNTER, INGREDIENT, DRINK, VESSEL, BURNT, TELEPORT, CLUE, CURRENCY, KEY, SET, PART,
        CURIO, PAPER, OTHER }

    /** An item's place: its kind, then each field in turn, smaller first. [supply]: its place as a combat tab's supply, if it is one. */
    data class Key(val kind: Kind, val group: Int = 0, val type: String = "", val level: Int = 0, val name: String = "", val sub: Int = 0, val supply: Key? = null)

    private val GEAR = setOf(Kind.MELEE, Kind.RANGED, Kind.MAGIC, Kind.STAFF)

    /** Reward containers, in bank order. */
    val REWARDS: List<Int> = listOf(RewardItems.RUNE_POUCH, RewardItems.ENHANCED_RUNE_POUCH, CollectorItems.LOOTING_BAG, CollectorItems.LOOTING_BAG_OPEN,
        RewardItems.SEED_BOX, RewardItems.HERB_SACK, CollectorItems.MINING_BAG, content.skill.Satchel.ID, content.skill.SkillingGem.ID, content.skill.SkillingRing.GEM, UltraPouch.ID, CollectorItems.BONECRUSHER,
        CollectorItems.CHARM_COLLECTOR, SuperiorItems.IMBUED_HEART, SuperiorItems.ETERNAL_GEM)

    /** Tools, skill by skill: the toolbelt's own lists, hunting traps, rope and the Runecrafting pouches. */
    val TOOLS: List<Int> = (Toolbelt.AXES + Items.TINDERBOX_590 +
        Toolbelt.PICKAXES + Items.HAMMER_2347 +
        Toolbelt.FISHING_TOOLS +
        listOf(Items.KNIFE_946, Items.CHISEL_1755, Items.NEEDLE_1733, Items.THREAD_1734, Items.SHEARS_1735) + Toolbelt.CRAFTING_TOOLS +
        Items.SAW_8794 + Items.PESTLE_AND_MORTAR_233 +
        Toolbelt.FARMING +
        listOf(Items.NOOSE_WAND_10150, Items.BUTTERFLY_NET_10010, Items.BIRD_SNARE_10006, Items.BOX_TRAP_10008, Items.RABBIT_SNARE_10031) +
        Toolbelt.SLAYER + Toolbelt.STOCK +
        listOf(Items.ROPE_954, Items.SMALL_POUCH_5509, Items.MEDIUM_POUCH_5510, Items.MEDIUM_POUCH_5511, Items.LARGE_POUCH_5512, Items.LARGE_POUCH_5513,
            Items.GIANT_POUCH_5514, Items.GIANT_POUCH_5515)).distinct()

    /** Potions in the order they are drunk for a fight; each entry's ids are its doses, (4) first. */
    val POTIONS: List<IntArray> by lazy {
        listOf(Consumables.SARA_BREW.consumable.ids, Overload.IDS) + listOf(Consumables.SUPER_ATTACK, Consumables.SUPER_STRENGTH, Consumables.SUPER_DEFENCE,
            Consumables.ATTACK, Consumables.STRENGTH, Consumables.DEFENCE, Consumables.COMBAT, Consumables.RANGING, Consumables.MAGIC, Consumables.PRAYER,
            Consumables.SUPER_RESTO, Consumables.RESTORE, Consumables.SANFEW, Consumables.ANTIPOISON, Consumables.SUPER_ANTIP, Consumables.ANTIPOISON_,
            Consumables.ANTIPOISON__, Consumables.ANTIFIRE, Consumables.ENERGY, Consumables.SUPER_ENERGY, Consumables.SUMMONING, Consumables.ZAMMY_BREW).map { it.consumable.ids }
    }

    /**
     * A group of the items no kind above takes: those whose name [words] finds, the first group of [GROUPS] to find it. Its
     * order: the names listed in [first], then the rest by name; if it has [tiers], by what the name says after its tier (every
     * arrowtip together), the highest tier first.
     */
    private class Group(val kind: Kind, words: String, val tiers: Map<String, Int> = emptyMap(), val first: List<String> = emptyList()) {
        val words = Regex(words)
    }

    /** The tiers a [Group] may go by, from the lowest. */
    private fun tiers(vararg words: String) = words.withIndex().associate { it.value to it.index + 1 }
    private val METALS = tiers("bronze", "blurite", "iron", "silver", "steel", "black", "mithril", "adamant", "adamantite", "rune", "runite", "dragon")
    private val WOODS = tiers("wooden", "oak", "willow", "teak", "maple", "mahogany", "yew", "magic")
    private val GEMS = tiers("gold", "opal", "jade", "pearl", "topaz", "sapphire", "emerald", "ruby", "diamond", "dragonstone", "dragon", "onyx")
    private val HIDES = tiers("green", "blue", "red", "black")

    private val GROUPS: List<Group> by lazy { listOf(
        Group(Kind.LOGS, "\\bpyre logs?$", WOODS),
        Group(Kind.LOGS, "\\bfirelighter$"),
        Group(Kind.SEED, "^acorn$|^(?!.*(crystal|bird)).* seed$", first = listOf("spirit seed", "magic seed", "yew seed", "calquat tree seed", "palm tree seed", "papaya tree seed",
            "pineapple seed", "maple seed", "curry tree seed", "orange tree seed", "banana tree seed", "willow seed", "apple tree seed", "acorn")),
        Group(Kind.SUMMONING, "^(?!snake).* charm$", first = listOf("gold charm", "green charm", "crimson charm", "blue charm")),
        Group(Kind.SUMMONING, "^(spirit shards|pouch)$", first = listOf("spirit shards", "pouch")),
        Group(Kind.BONES, "\\bbones$"),
        Group(Kind.BONES, "^(loar|phrin|riyl|asyn|fiyr) remains$", first = listOf("fiyr remains", "asyn remains", "riyl remains", "phrin remains", "loar remains")),
        Group(Kind.BONES, "^((accursed |infernal )?ashes|bonemeal)$"),
        Group(Kind.BONES, "^(accursed|infernal) urn\\b"),
        Group(Kind.TALISMAN, "talisman$", first = RUNE_FAMILIES.flatten().map { it.name.lowercase() + " talisman" } + "elemental talisman" + "omni-talisman"),
        Group(Kind.CRAFTING, "(hide|^snake hide|snakeskin)$", HIDES),
        Group(Kind.CRAFTING, "leather$", HIDES),
        Group(Kind.CRAFTING, "\\bfur$"),
        Group(Kind.CRAFTING, "^(flax|bow string|crossbow string|magic string|wool|ball of wool|jute fibre|silk|strip of cloth|fine cloth)$"),
        Group(Kind.CRAFTING, "^(bucket of sand|soda ash|seaweed|molten glass|empty light orb|light orb|unpowered orb|(air|water|earth|fire) orb|lantern lens)$",
            first = listOf("bucket of sand", "seaweed", "soda ash", "molten glass", "unpowered orb", "air orb", "water orb", "earth orb", "fire orb")),
        Group(Kind.CRAFTING, "^(clay|soft clay|unfired .*)$"),
        Group(Kind.CRAFTING, " dye$"),
        Group(Kind.CRAFTING, "^(gold|sapphire|emerald|ruby|diamond|dragonstone|dragon|onyx) (ring|necklace|amulet|ammy)$|^unstrung (symbol|emblem)$", GEMS),
        Group(Kind.FLETCHING, "^(arrow shaft|headless arrow|flighted ogre arrow|ogre arrow shaft|(stripy |red |blue |yellow |orange )?feather)$",
            first = listOf("arrow shaft", "headless arrow", "feather")),
        Group(Kind.FLETCHING, "(arrowtips|arrow ?heads)$", METALS),
        Group(Kind.FLETCHING, "dart tip$", METALS),
        Group(Kind.FLETCHING, "^unfinished .*bolts$|bolts ?\\(unf\\)$", METALS),
        Group(Kind.FLETCHING, "bolt ?tips$", GEMS),
        Group(Kind.FLETCHING, "\\blimbs$", METALS),
        Group(Kind.FLETCHING, "\\bstock$", WOODS),
        Group(Kind.FLETCHING, "c'bow \\(u\\)$", METALS),
        Group(Kind.FLETCHING, "bow ?\\(u\\)$|^unstrung comp bow$", WOODS),
        Group(Kind.CONSTRUCTION, "^(oak |teak |mahogany )?plank$", WOODS),
        Group(Kind.CONSTRUCTION, "^(?!nail).*\\bnails$", METALS),
        Group(Kind.CONSTRUCTION, "^(bolt of cloth|limestone|limestone brick|gold leaf|marble block|magic stone|saw)$",
            first = listOf("magic stone", "marble block", "gold leaf", "limestone brick", "limestone", "bolt of cloth")),
        Group(Kind.CONSTRUCTION, "^bagged |\\bhedge$"),
        Group(Kind.CONSTRUCTION, "\\b(armchair|chair|bed|4-poster|bench|table|bookcase|b'kcase|cape rack|wardrobe|'drobe|clock|dresser|drawers|armour case|" +
            "arm'r case|costume box|cos box|toy box|treasure chest|treas' chest|shaving stand)$"),
        Group(Kind.FARMING, "\\b(sapling|seedling)$"),
        Group(Kind.FARMING, "^(super)?compost$|^plant pot$|^plant cure$", first = listOf("supercompost", "compost")),
        Group(Kind.FARMING, "\\bhops$|^barley( malt)?$"),
        Group(Kind.FARMING, "^(empty sack|basket)$|^(potatoes|onions|cabbages|apples|bananas|oranges|strawberries|tomatoes) ?\\(\\d+\\)$"),
        Group(Kind.HUNTER, "\\b(impling|butterfly) jar$"),
        Group(Kind.INGREDIENT, "\\b(dough|pie shell|pizza base)$"),
        Group(Kind.INGREDIENT, "^(raw|part|incomplete|uncooked|half (baked|made)|unfinished) .*(pie|batta|bowl|gnomebowl|crunchy|crunchies|stew|curry|pizza)$"),
        Group(Kind.RAW, "^raw "),
        Group(Kind.INGREDIENT, "berries$|^(cooking apple|grapes|pineapple|coconut|calquat fruit|lemon|lime)$"),
        Group(Kind.INGREDIENT, "^(egg|garlic|onion|spice|gnome spice|curry leaf|pat of butter|flour|pot of flour|grain|pot of cream|chocolate dust|equa leaves|minced meat|chopped .*|" +
            "ale yeast)$"),
        Group(Kind.VESSEL, "^(empty )?(vial|bucket|jug|bowl|pot|cup|beer glass|pie dish|cake tin)( of .*)?$"),
        Group(Kind.BURNT, "^burnt (?!diary)"),
        Group(Kind.TELEPORT, "( teleport|^teleport to house)$|^teleport crystal|^watchtower t'port$"),
        Group(Kind.TELEPORT, "^enchant (sapphire|emerald|ruby|diamond|dragonstn\\.|onyx)$|^bones to (bananas|peaches)$"),
        Group(Kind.CLUE, "^(clue scroll|scroll box|challenge scroll|reward casket|casket|puzzle box|sextant|watch|chart)\\b", first = listOf("clue scroll", "clue scroll (easy)", "clue scroll (medium)", "clue scroll (hard)", "scroll box (easy)", "scroll box (medium)", "scroll box (hard)", "challenge scroll", "puzzle box", "reward casket", "casket")),
        Group(Kind.CURRENCY, "\\b(tokens?|tickets?|tokkul|trading sticks)$"),
        Group(Kind.KEY, "\\bkeys?\\b(?! notes)", first = listOf("crystal key", "tooth half of a key", "loop half of a key")),
        Group(Kind.SET, "\\bset( \\(\\w+\\))?$"),
        Group(Kind.PART, "^cannon ?(base|stand|barrels|furnace|balls?)$", first = listOf("cannon base", "cannon stand", "cannon barrels", "cannon furnace")),
        Group(Kind.PART, "\\bhilt$|^godsword |^(arcane|divine|elysian|spectral) sigil$|\\bvisage$|^shield (left|right) half$"),
        Group(Kind.CURIO, "^(black|red|white|yellow) bead$"),
        Group(Kind.CURIO, "\\bflowers$|^(marigolds|nasturtiums|rosemary|lavender)$"),
        Group(Kind.CURIO, "^(ivory comb|(pottery|stone|gold|golden) (scarab|statuette|seal))$"),
        Group(Kind.CURIO, "\\b(candles?|torch|lantern|lantern frame|oil lamp)$"),
        Group(Kind.PAPER, "\\b(books?|journal|diary|notes?|letter|scroll|manual|guide|tome|map|pages?|blueprints|newspaper)\\b"))}

    /** How much a sack, a basket or a keg holds: the fullest first. */
    private val CHARGES = Regex("\\(m?(\\d+)\\)$")

    /** The brews of name, whose mature kegs are no [Drink] here; and the vessels a drink leaves, which are none. */
    private val DRINKS = Regex("^[^(]*\\b(ale|respite|mead|dragon bitter|chef's delight|wizard blizzard)( ?\\(m?\\d?\\))?$")
    private val EMPTY = Regex("(empty )?(vial|bucket|jug|bowl|pot|cup|beer glass|cocktail glass|tankard|wine bottle)")

    /** [name]'s place among [GROUPS], or null: it is a thing of its own. */
    private fun grouped(name: String): Key? {
        val i = GROUPS.indexOfFirst { it.words.containsMatchIn(name) }
        val group = GROUPS.getOrNull(i) ?: return null
        if (group.tiers.isNotEmpty()) {
            val tier = group.tiers[name.substringBefore(' ')] ?: 0
            return Key(group.kind, i, if (tier > 0) name.substringAfter(' ') else name, -tier, name)
        }
        val listed = group.first.indexOf(name)
        val charges = CHARGES.find(name)?.groupValues?.get(1)?.toInt() ?: 0
        return Key(group.kind, i, level = if (listed < 0) group.first.size else listed, name = name.replace(CHARGES, "").trim(), sub = -charges)
    }

    /** The slots of wearables with no combat use, in bank order. */
    private val SLOT_ORDER = listOf(EquipmentSlot.HEAD, EquipmentSlot.CAPE, EquipmentSlot.NECK, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
        EquipmentSlot.SHIELD, EquipmentSlot.HANDS, EquipmentSlot.FEET, EquipmentSlot.RING, EquipmentSlot.WEAPON, EquipmentSlot.AMMO)
    /** What belongs to no armour set, first in its style; then a set's pieces in their order; then (a [Key.group] each) weapons and ammunition. */
    private val LOOSE = listOf(EquipmentSlot.CAPE, EquipmentSlot.NECK, EquipmentSlot.RING)
    private val SET = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.SHIELD, EquipmentSlot.HANDS, EquipmentSlot.FEET)
    private const val ARMOUR = 10
    private const val WEAPONS = 20
    private const val AMMUNITION = 30
    private val COMBAT = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)
    private val TOOL_WORDS = Regex("(?i)\\b(pickaxe|hatchet|harpoon|fishing rod|fly fishing rod)\\b")
    private val DOSES = Regex("\\((\\d)\\)$")
    private val POTION_WORDS = Regex("(?i)potion|brew|restore|overload|antifire|antipoison|antidote|\\bmix\\b")
    /** A name's tier: its metal, its wood or its hide's colour, the word a type is named without. */
    private val TIER = Regex("^(bronze|iron|steel|black|white|mithril|mith|adamant|adamantite|rune|runite|dragon|oak|willow|maple|yew|magic|green|blue|red) (?=\\S)")
    /** What a name ends with that is no part of its type: poison, trim, charges, a Barrows piece's wear. */
    private val SUFFIX = Regex("\\s*(\\((p\\+*|kp|t|g|e|i|s|\\d+)\\)|\\s\\d+)$")
    private val RUNE_FAMILIES = listOf(
        listOf(Rune.AIR, Rune.WATER, Rune.EARTH, Rune.FIRE), emptyList(), // the second is every combination rune
        listOf(Rune.BODY, Rune.COSMIC, Rune.ASTRAL, Rune.NATURE, Rune.LAW), listOf(Rune.MIND, Rune.CHAOS, Rune.DEATH, Rune.BLOOD, Rune.SOUL))

    /**
     * A potion Herblore makes from a herb's unfinished potion: [doses] its items from the most doses, [herbs] the clean
     * herb and the grimy one, [secondary] -1 for the overload's (it takes potions). [place]: by level, then as listed.
     */
    class Recipe(val place: Int, val level: Int, val doses: IntArray, val unfinished: Int, val herbs: List<Int>, val secondary: Int) {
        /** The recipe's other parts, for one in [role] (1 the unfinished potion, 2 and 3 the herb, 4 the secondary). */
        fun others(role: Int): List<Int> = doses.toList() + if (role == 4) herbs + unfinished else listOf(secondary)
    }

    val RECIPES: List<Recipe> by lazy {
        val unfinished = UnfinishedPotion.values().associateBy { it.potion.id }
        val grimy = Herbs.values().associate { it.product.id to it.herb.id }
        fun recipe(i: Int, level: Int, doses: IntArray, unf: UnfinishedPotion, secondary: Int) =
            Recipe(level * 100 + i, level, doses, unf.potion.id, listOfNotNull(unf.ingredient.id, grimy[unf.ingredient.id]), secondary)
        FinishedPotion.values().filter { it.unfinished.id in unfinished }.mapIndexed { i, p ->
            val doses = (Consumables.getConsumableById(p.potion.id)?.consumable as? Potion)?.ids ?: intArrayOf(p.potion.id)
            recipe(i, p.level, doses, unfinished.getValue(p.unfinished.id), p.ingredient.id)
        } + recipe(0, Overload.LEVEL, Overload.IDS, UnfinishedPotion.TORSTOL, -1)
    }

    /** An item to the recipes it is a part of, each with its role: 0 the potion (of one recipe only), then as [Recipe.others]. */
    private val parts: Map<Int, List<Pair<Recipe, Int>>> by lazy {
        val m = HashMap<Int, MutableList<Pair<Recipe, Int>>>()
        for (r in RECIPES) r.doses.forEach { m.getOrPut(it) { ArrayList() }.add(r to 0) }
        for (r in RECIPES) (listOf(r.unfinished) + r.herbs + r.secondary).forEachIndexed { i, id ->
            if (id > 0 && m[id]?.any { it.second == 0 } != true) m.getOrPut(id) { ArrayList() }.add(r to if (i == r.herbs.size + 1) 4 else i + 1)
        }
        for (h in Herbs.values()) listOf(h.product.id, h.herb.id).forEachIndexed { i, id -> // a herb no potion here is made from, at its own level
            m.putIfAbsent(id, arrayListOf(Recipe(h.level * 100 + 99, h.level, IntArray(0), -1, emptyList(), -1) to 2 + i))
        }
        m
    }

    /** A potion to its place in a fight's order ([POTIONS]). */
    private val fight: Map<Int, Int> by lazy { POTIONS.flatMapIndexed { i, doses -> doses.map { it to i } }.toMap() }

    /** Each tabled item's key: essence and runes, materials from the skills' own tables, tools, rewards. */
    private val tabled: Map<Int, Key> by lazy {
        val m = HashMap<Int, Key>()
        fun put(id: Int, key: Key) { if (id > 0) m.putIfAbsent(id, key) }
        fun name(id: Int) = ItemDefinition.forId(id).name.orEmpty().lowercase()
        REWARDS.forEachIndexed { i, id -> put(id, Key(Kind.REWARD, i)) }
        TOOLS.forEachIndexed { i, id -> put(id, Key(Kind.TOOL, i)) }
        listOf(Items.RUNE_ESSENCE_1436, Items.PURE_ESSENCE_7936).forEachIndexed { i, id -> put(id, Key(Kind.RUNE, -1, level = i)) }
        RUNE_FAMILIES.forEachIndexed { family, runes -> runes.forEach { put(it.rune.id, Key(Kind.RUNE, family, level = it.level, name = name(it.rune.id))) } }
        CombinationRune.values().forEach { put(it.rune.id, Key(Kind.RUNE, 1, level = it.level, name = name(it.rune.id))) }
        fun material(id: Int, kind: Kind, level: Int, group: Int = 0) = put(id, Key(kind, group, level = -level, name = name(id)))
        Bar.values().forEach { material(it.product.id, Kind.BAR, it.level) }
        Gems.values().forEach { material(it.gem.id, Kind.GEM, it.level); material(it.uncut.id, Kind.GEM, it.level, 1) } // before the gem rocks' ores
        Plantable.values().forEach { material(it.itemID, Kind.SEED, it.requiredLevel) }
        CookableItems.values().forEach { material(it.raw, Kind.RAW, it.level) }
        MiningNode.values().forEach { material(it.reward, Kind.ORE, it.level) }
        WoodcuttingNode.values().forEach { material(it.reward, Kind.LOGS, it.level) }
        SummoningPouch.values().forEach { material(it.pouchId, Kind.SUMMONING, it.levelRequired, GROUPS.size) } // after the charms and shards they are made of
        SummoningScroll.values().forEach { material(it.itemId, Kind.SUMMONING, it.level, GROUPS.size + 1) }
        Bones.values().forEach { material(it.itemId, Kind.BONES, (it.experience * 10).toInt(), -1) }
        m
    }

    /** A hood or a trimmed cape, to the cape whose place it shares and where among the three it sits. */
    private val capes: Map<Int, Pair<Int, Int>> by lazy {
        val m = HashMap<Int, Pair<Int, Int>>()
        Skillcape.SKILLCAPES.forEach { m[it + 1] = it to 1; m[it + 2] = it to -1 } // the trimmed cape and the hood are the cape's next objs; the hood leads
        MaxCape.CAPES.forEach { if (it != MaxCape.CAPE) m[it] = MaxCape.CAPE to 1 }
        MaxCape.HOODS.forEach { m[it] = MaxCape.CAPE to -1 }
        m
    }

    /** A potion's name without its doses, to its Herblore level. */
    private val herblore: Map<String, Int> by lazy {
        FinishedPotion.values().associate { stem(it.potion.name) to it.level }
    }

    private fun stem(name: String) = name.replace(DOSES, "").trim().lowercase()

    /** A piece of equipment's type: its name less its tier and whatever follows the type. */
    fun type(name: String): String {
        var n = name.lowercase().trim()
        while (SUFFIX.containsMatchIn(n)) n = n.replace(SUFFIX, "")
        return n.replace(TIER, "")
    }

    /** What [food] heals [player], or anyone (null): 0 for one that heals by the eater's own level. */
    private fun heals(food: Food, player: Player?) = if (player != null) food.getHealthEffectValue(player) else try { food.getHealthEffectValue(null) } catch (e: NullPointerException) { 0 }

    /** [id]'s place in a tab holding [tab] (its items' ids): what else is there decides which potion a shared ingredient stands with. [player]: whose food it is, null for anyone's. */
    fun key(id: Int, player: Player?, tab: Set<Int> = emptySet()): Key {
        capes[id]?.let { (cape, place) -> return key(cape, player).copy(sub = place) }
        tabled[id]?.let { return it }
        val def = ItemDefinition.forId(id)
        val name = def.name.orEmpty().lowercase()
        if (id == Items.COINS_995) return Key(Kind.COINS)
        parts[id]?.let { of ->
            val (recipe, role) = of.minWith(compareBy<Pair<Recipe, Int>>({ (r, part) -> if (part == 0 || r.others(part).any { it in tab }) 0 else 1 }, { it.first.place }))
            val dose = recipe.doses.indexOf(id)
            val supply = if (role == 0) Key(Kind.SUPPLY_POTION, fight[id] ?: POTIONS.size, level = -recipe.level, name = stem(name), sub = dose) else null
            return Key(Kind.HERBLORE, recipe.place, level = role, sub = dose, supply = supply) // a recipe's place and the part's role say it all: a potion's doses by [sub], (4) first
        }
        val consumable = Consumables.getConsumableById(id)?.consumable
        if (consumable is Food) return Key(Kind.FOOD, level = -heals(consumable, player), name = name).let { it.copy(supply = it.copy(kind = Kind.SUPPLY_FOOD)) }
        val slot = EquipmentSlot.values().getOrNull(def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
        if (slot != null) {
            val required = COMBAT.maxOf { def.getRequirement(it) }
            if (TOOL_WORDS.containsMatchIn(name)) return Key(Kind.TOOL, TOOLS.size, level = required, name = name)
            val style = style(def, slot) ?: return Key(Kind.WORN, SLOT_ORDER.indexOf(slot).let { if (it < 0) SLOT_ORDER.size else it }, name = name)
            val level = required * 1000 + power(def)
            return when {
                slot in LOOSE -> Key(style, LOOSE.indexOf(slot), type(name), level, name)
                slot in SET -> Key(style, ARMOUR, level = level, name = name.substringBefore(' '), sub = SET.indexOf(slot))
                slot == EquipmentSlot.WEAPON && style == Kind.MAGIC -> Key(Kind.STAFF, 0, type(name), level, name)
                style == Kind.RANGED -> Key(style, WEAPONS + 2 * launcher(name) + (if (slot == EquipmentSlot.WEAPON) 0 else 1), type(name), level, name)
                else -> Key(style, if (slot == EquipmentSlot.WEAPON) WEAPONS else AMMUNITION, type(name), level, name)
            }
        }
        val doses = if (consumable is Potion) consumable.ids.size - consumable.ids.indexOf(id) else DOSES.find(name)?.groupValues?.get(1)?.toInt()
        if (doses != null) {
            val level = herblore[stem(name)]
            if (consumable is Potion || level != null || POTION_WORDS.containsMatchIn(name)) {
                return Key(Kind.HERBLORE, (level ?: 999) * 100 + 99, name = stem(name), sub = -doses,
                    supply = Key(Kind.SUPPLY_POTION, fight[id] ?: POTIONS.size, level = -(level ?: 0), name = stem(name), sub = -doses))
            }
        }
        if (DRINKS.containsMatchIn(name) || consumable is Drink && !EMPTY.matches(name)) return Key(Kind.DRINK, name = name.replace(CHARGES, "").trim(), sub = -(CHARGES.find(name)?.groupValues?.get(1)?.toInt() ?: 0))
        return grouped(name) ?: Key(Kind.OTHER, name = name)
    }

    /** A ranged weapon's or ammunition's family, each launcher's ammunition after it: 0 bows and arrows, 1 crossbows and bolts, 2 the rest (thrown weapons). */
    private fun launcher(name: String) = when {
        "crossbow" in name || "bolt" in name -> 1
        "bow" in name || "arrow" in name -> 0
        else -> 2
    }

    /** Melee, ranged or magic: by what it asks for (Magic, then Ranged), else its best attack bonus; null if it has neither. */
    private fun style(def: ItemDefinition, slot: EquipmentSlot): Kind? {
        if (def.getRequirement(Skills.MAGIC) > 0) return Kind.MAGIC
        if (def.getRequirement(Skills.RANGE) > 0 || slot == EquipmentSlot.AMMO) return Kind.RANGED // arrows ask for no level
        if (listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).any { def.getRequirement(it) > 0 }) return Kind.MELEE
        val b = def.getConfiguration<IntArray?>(ItemConfigParser.BONUS, null) ?: return null
        val melee = maxOf(b[0], b[1], b[2], b[11])
        return when {
            b[3] > 0 && b[3] > melee && b[3] >= b[4] -> Kind.MAGIC
            b[4] > 0 && b[4] > melee -> Kind.RANGED
            melee > 0 || b.slice(5..9).any { it > 0 } -> Kind.MELEE
            else -> null
        }
    }

    /** Ties within a requirement: the weaker first (ammunition by its ranged strength). */
    private fun power(def: ItemDefinition): Int {
        val b = def.getConfiguration<IntArray?>(ItemConfigParser.BONUS, null) ?: return 0
        return minOf(999, maxOf(0, b.take(5).maxOrNull() ?: 0) + maxOf(0, b[11]) + maxOf(0, b.getOrElse(14) { 0 }))
    }

    private val ORDER = compareBy<Key>({ it.kind }, { it.group }, { it.type }, { it.level }, { it.name }, { it.sub })

    /**
     * Sorts slots [from] until [to] of [player]'s bank by [key], items of one key keeping their order; empty slots go
     * last. A range holding gear is a combat tab: its food and potions lead (rule 3). An armour set stands where its
     * weakest piece does (rule 5).
     */
    fun sort(player: Player, from: Int, to: Int) {
        val bank = player.bank
        if (to - from < 2) return
        val items = (from until to).map { bank.get(it) }
        val tab = items.mapNotNull { it?.id }.toSet()
        val keys = items.map { it?.let { item -> key(item.id, player, tab) } }
        val combat = keys.any { it != null && it.kind in GEAR }
        fun armour(k: Key) = k.kind in GEAR && k.group == ARMOUR
        val sets = keys.filterNotNull().filter(::armour).groupBy { it.kind to it.name }.mapValues { (_, pieces) -> pieces.minOf { it.level } }
        fun placed(k: Key?) = when {
            k == null -> Key(Kind.OTHER)
            combat && k.supply != null -> k.supply
            armour(k) -> k.copy(level = sets.getValue(k.kind to k.name))
            else -> k
        }
        val sorted = items.indices.sortedWith(compareBy<Int> { items[it] == null }.thenBy(ORDER) { placed(keys[it]) }.thenBy { it }).map { items[it] }
        sorted.forEachIndexed { i, item -> bank.replace(item, from + i, false) }
    }

    /** The button: the tab being viewed, or every tab and the untabbed items while viewing all. */
    @JvmStatic fun click(player: Player) {
        if (!player.interfaceManager.hasMainComponent(BANK)) return
        val bank = player.bank
        bank.tidy()
        val starts = bank.tabStartSlot
        val tab = bank.tabIndex
        val ranges = if (tab in 1 until starts.size - 1) listOf(starts[tab] to starts[tab + 1])
            else (1 until starts.size - 1).map { starts[it] to starts[it + 1] } + listOf(starts[starts.size - 1] to bank.capacity())
        for ((from, to) in ranges) sort(player, from, to)
        bank.refresh()
    }
}

package content.interfaces.banksort

import content.area.livingrock.RocktailHeal
import content.interfaces.BankSort
import content.interfaces.BankSort.Kind
import content.item.ItemFamily
import content.item.Toolbelt
import content.skill.farming.Plantable
import content.skill.herblore.Herbs
import core.api.StartupListener
import core.api.log
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import core.tools.Log
import org.rs09.consts.Items
import java.util.concurrent.ConcurrentHashMap

/**
 * What the plan needs to know of a real item. What it is comes from [BankSort.key], the item's definition and, where those do not say it,
 * from the lists here, which name items as the game does, in lower case and without what follows the name ([plain]): a poisoned, trimmed,
 * charged, worn, broken or corrupt version stands with its working one, the best first.
 *
 * Gear's order is a list by hand for each style, the strongest general gear first: by this world's own bonuses, and by the OSRS and 2009
 * wikis' equipment pages where two are close. In those lists a word with a capital is an armour set, all of it; the rest are single
 * pieces. What no list names follows by the level it asks for.
 */
object BankFacts {
    /** Item [id] with [amount] of it in the bank. */
    fun of(id: Int, amount: Int): Piece = piece(id, amount, true)

    /** All but the amount and the price, which change. */
    private class Facts(val name: String, val kind: String, val set: String, val slot: Int, val level: Int, val order: Double, val melee: Int = 0, val ranged: Int = 0, val magic: Int = 0)

    private val known = ConcurrentHashMap<Int, Facts>()
    private fun facts(id: Int) = known.getOrPut(id) { read(id) }

    private fun piece(id: Int, amount: Int, owned: Boolean) = facts(unnoted(id)).run {
        Piece(id, name, amount, kind, set, slot, level, price(id), order, melee, ranged, magic, owned)
    }

    private fun unnoted(id: Int) = ItemDefinition.forId(id).let { if (it.isUnnoted || it.noteId < 1) id else it.noteId }

    // ---- prices

    @Volatile private var guides: Map<Int, Int> = emptyMap()
    @Volatile private var read = 0L

    /** What the bank's own value takes for [id]: coins 1, else the Grand Exchange's guide price, 0 for what it does not list. */
    fun price(id: Int): Int {
        if (id == Items.COINS_995) return 1
        val now = platform.clock.GameClock.wallMillis()
        if (now - read > 300_000 && GEDB.ready()) { // the exchange opens late in a start
            read = now
            guides = try { PriceIndex.allValues() } catch (e: Exception) { guides }
        }
        return guides[unnoted(id)] ?: 0
    }

    // ---- names

    /** A broken thing leads nothing while anything whole is there. */
    private const val BROKEN = 5000.0
    /** What follows a name that is no part of it, with how far behind the best version it stands. */
    private val AFTER = listOf(
        Regex(" ?\\(p\\+\\+\\)$") to 0.0, Regex(" ?\\(p\\+\\)$") to .01, Regex(" ?\\((p|kp)\\)$") to .02,
        Regex(" ?\\((t|g|or|h\\d)\\)$") to .05, Regex(" ?\\((e|i|charged|ring)\\)$") to 0.0, Regex(" ?\\(b\\)$") to .05,
        Regex(" ?\\((deg|degraded)\\)$") to .2, Regex(" ?\\(uncharged\\)$") to .3, Regex(" ?\\((broken|empty)\\)$") to BROKEN)
    /** Charges, doses and a worn piece's hundredths: the fullest first. */
    private val CHARGES = Regex(" ?\\(t?m?(\\d+)\\)$| (\\d+)(/10)?$")
    private val CORRUPT = Regex("^(corrupt|c\\.) ")
    /** [name] without what follows it, and how far behind its best version it stands. */
    private fun plain(name: String): Pair<String, Double> {
        var n = name.lowercase().trim().replace("statius' ", "statius's ")
        var behind = if ("(p" in n) 0.0 else .03 // a poisoned blade is the better one
        if (CORRUPT.containsMatchIn(n)) { n = n.replace(CORRUPT, ""); behind += .5 }
        while (true) {
            val after = AFTER.firstOrNull { it.first.containsMatchIn(n) }
            val charge = CHARGES.find(n)
            when {
                after != null -> { n = n.replace(after.first, ""); behind += after.second }
                charge != null -> {
                    val left = charge.groupValues[1].ifEmpty { charge.groupValues[2] }.toInt()
                    n = n.replace(CHARGES, "")
                    behind += if (left == 0) BROKEN else .1 + (100 - minOf(left, 100)) / 500.0
                }
                else -> return n.trim() to behind
            }
        }
    }

    private fun String.names() = split('|').map { it.trim() }.filter { it.isNotEmpty() }
    private fun ranks(names: List<String>) = names.withIndex().associate { it.value.lowercase() to it.index.toDouble() }

    // ---- what is not worn

    private val MONEY = ranks("coins|platinum token|tokkul".names())
    private val TELEPORTS = ranks(("teleport to house|varrock teleport|lumbridge teleport|falador teleport|camelot teleport|ardougne teleport|watchtower t'port|watchtower teleport|" +
        "amulet of glory|ring of duelling|games necklace|combat bracelet|skills necklace|digsite pendant|explorer's ring|ring of kinship|castlewar brace|camulet|enchanted lyre|" +
        "pharaoh's sceptre|skull sceptre|ectophial|teleport crystal|elf crystal").names())
    private val POUCHES = BankSort.REWARDS
    /** [BankSort]'s tools, the best axe and pickaxe first; bait and feathers stand with the fishing tools. */
    private val TOOLS = (Toolbelt.AXES.zip(Toolbelt.AXES.reversed()) + Toolbelt.PICKAXES.zip(Toolbelt.PICKAXES.reversed())).toMap().let { turned ->
        BankSort.TOOLS.flatMap { if (it == Items.KNIFE_946) listOf(Items.FEATHER_314, Items.FISHING_BAIT_313, it) else listOf(turned[it] ?: it) }
    }
    private val TOOL_NAMES: Map<String, Double> by lazy { TOOLS.withIndex().reversed().associate { ItemDefinition.forId(it.value).name.orEmpty().lowercase() to it.index.toDouble() } }
    private val POTIONS = ranks(("overload|saradomin brew|super restore|prayer potion|sanfew serum|super attack|super strength|super defence|combat potion|attack potion|strength potion|" +
        "defence potion|ranging potion|magic potion|restore potion|antifire potion|super antipoison|antipoison++|antipoison+|antipoison|super energy|energy potion|summoning potion|" +
        "agility potion|fishing potion|hunter potion|zamorak brew").names())

    /** Secondaries, with the herb each is mixed with first. */
    private val SECONDS = ("eye of newt:Guam|red spiders' eggs:Harralander|chocolate dust:Harralander|snape grass:Ranarr|crushed nest:Toadflax|unicorn horn dust:Irit|" +
        "mort myre fungus:Avantoe|limpwurt root:Kwuarm|dragon scale dust:Kwuarm|vial of water:Snapdragon|white berries:Cadantine|potato cactus:Lantadyme|wine of zamorak:Lantadyme|" +
        "goat horn dust:Harralander|toad's legs:Toadflax|ground kebbit teeth:Avantoe|cobalt:Spirit weed|jangerberries:Torstol|magic roots:Irit|yew roots:Toadflax|cactus spine:Kwuarm|" +
        "nightshade:Cadantine|cave nightshade:Cadantine|poison ivy berries:Cadantine|coconut milk:Toadflax|unicorn horn:Irit|chocolate bar:Harralander|desert goat horn:Harralander|" +
        "blue dragon scale:Kwuarm|kebbit teeth:Avantoe|kebbit teeth dust:Avantoe|bird's nest:Toadflax|garlic powder:Guam|mortar:Guam|herb tea mix:Guam").names().map { it.substringBefore(':') to it.substringAfter(':') }.toMap()
    private val SECOND = ranks(SECONDS.keys.toList())

    private val ORES = ranks(("runite ore|runite bar|adamantite ore|adamantite bar|mithril ore|mithril bar|gold ore|gold bar|coal|steel bar|iron ore|iron bar|silver ore|silver bar|" +
        "copper ore|tin ore|bronze bar|blurite ore|blurite bar|elemental ore|elemental metal|elemental bar|lunar ore|lunar bar|perfect gold ore|perfect gold bar").names())
    private val GEMS = ranks("onyx|dragonstone|diamond|ruby|emerald|sapphire|red topaz|jade|opal".names())
    private val CRAFT = ranks("flax|bow string|leather|green d-leather|blue d-leather|red d-leather|black d-leather|soft clay|clay|molten glass".names())
    private val CLUES = ranks("sextant|watch|chart|clue scroll|clue scroll (easy)|clue scroll (medium)|clue scroll (hard)|scroll box (easy)|scroll box (medium)|scroll box (hard)|challenge scroll|challenge scroll (easy)|challenge scroll (medium)|challenge scroll (hard)|puzzle box|casket|reward casket|reward casket (easy)|reward casket (medium)|reward casket (hard)|treasure scroll".names())
    /** The order its charms and pouches are asked for: the charms, what binds them, and then the pouches by level. */
    private val CHARMS = ranks("gold charm|green charm|crimson charm|blue charm|spirit shards|pouch".names())

    /** What nobody would miss, besides burnt food and empty vessels. */
    private val JUNK = ranks(("leather boots|leather gloves|cabbage|red bead|black bead|white bead|yellow bead|newspaper|gold ring|gold necklace|gold bracelet|gold amulet|ashes|broken arrow|" +
        "broken glass|broken staff|old boot|rusty sword|damaged armour|rotten food|rotten tomato|rotten apple|rotten potato|potato peelings|eggshell|fish scraps|empty fishbowl|banana peel").names())
    private val JUNK_WEAPONS = Regex("^(bronze|iron|steel|black|mithril|adamant) (dagger|sword|longsword|scimitar|mace|battleaxe|warhammer|2h sword|spear|hasta|halberd|claws)$")
    private val METALS = listOf("bronze", "iron", "steel", "black", "mithril", "adamant")
    private val VESSELS = Regex("^(empty )?(bucket|jug|bowl|vial|pot|cup|beer glass|cocktail glass|wine bottle|empty cup|plate|dish)$")

    /** The quest items and rewards whose names no rule below tells from combat gear or from clothes. */
    private val QUEST = ranks(("ghostspeak amulet|crystal key|ice gloves|cooking gauntlets|goldsmith gauntlets|chaos gauntlets|family gauntlets|klank's gauntlets|holy symbol|" +
        "unholy symbol|unblessed symbol|unpowered symbol|anti-dragon shield|gas mask|skavid map|catspeak amulet|m'speak amulet|man speak amulet|ring of charos|" +
        "ring of visibility|beacon ring|zanik ring|jennica's ring|ring of the star sprite|pendant of lucien|armadyl pendant|glarial's amulet|lathas' amulet|gnome amulet|" +
        "beads of the dead|'perfect' necklace|'perfect' ring|hazeel's mark|crystal pendant|10th squad sigil|h.a.m logo|crone-made amulet|seal of passage|cat training medal|" +
        "pre-nature amulet|clean necklace|ice amulet|elemental helmet|elemental shield|mind helmet|mind shield|silver sickle|" +
        "enchanted sickle emerald|silver sickle emerald|rod of ivandis|silvthrill rod|dark dagger|glowing dagger|karamja gloves|varrock armour|falador shield|" +
        "fremennik sea boots|cape of legends|holy water|damaged book|diving apparatus|fishbowl helmet|desert disguise|plague jacket|plague trousers|khazard helmet|khazard armour|" +
        "goblin mail|yin yang amulet|witch cloak|picture|rock pick|cattleprod|gadderhammer|crate with zanik|rat pole|dramen branch|ring of charos(a)|inoculation brace|forinthry brace|carnillean armour|gold helmet|a special tiara|" +
        "shadow sword|enchanted water tiara|brass necklace|gavel|barrister wig|barrister top|torch|bonesack|ram skull helm|bone club|bone spear").names())
    private val QUESTS = Regex("^(blue|orange|red|black|yellow|green|purple|pink|white) goblin mail$|greegree$|^book of |diary|journal|\\bmap\\b|\\bbook\\b")

    // ---- what is worn

    /** Worn with every style. */
    private val EVERY = "blood necklace|amulet of fury|omniring|infernal cape|fire cape|gloves|regen bracelet".names().toSet()

    private val MELEE = ranks(("blood necklace|amulet of fury|amulet of strength|strength amulet|berserker necklace|amulet of accuracy|amulet of defence|" +
        "omniring|berserker ring|ring of vigour|warrior ring|onyx ring|ring of recoil|ring of life|ring of wealth|phoenix necklace|ring of stone|infernal cape|fire cape|obsidian cape|" +
        "gloves|regen bracelet|golden precision bracelet|silver precision bracelet|penance gloves|brawling gloves (melee)|dragon boots|" +
        "Malevolent|Torva|Statius|Vesta|Bandos|fighter torso|berserker helm|serpentine helm|magma helm|tanzanite helm|warrior helm|Dharok|Verac|Guthan|Torag|dwarven helmet|3rd age|Dragon|Granite|" +
        "Proselyte|Rune|Gilded|Saradomin|Guthix|Zamorak|Elite black|Rock-shell|fighter hat|runner hat|runner boots|Initiate|Adamant|Mithril|White|Black|Steel|spiked boots|climbing boots|Iron|Bronze|" +
        "Fremennik|Yak-hide|Sacred clay|Primal|Promethium|Gorgonite|Katagon|Argonite|Zephyrium|Fractite|Kratonite|Marmaros|Bathus|Novite").names())
    private val RANGED = ranks(("seeker's charm|amulet of power|archers ring|ava's accumulator|ava's attractor|zaryte vambraces|mercenary's gloves|brawling gloves (ranged)|ranger boots|" +
        "grounding boots|marksman boots|absorption boots|sunstriker boots|Morrigan|Armadyl|robin hood hat|ranger hat|Karil|penance skirt|3rd age|Saradomin|Guthix|Zamorak|Black d'hide|Red d'hide|Blue d'hide|Spined|Green d'hide|" +
        "Snakeskin|Frog-leather|Studded|Leather|Sagittarian|Tyrannoleather|Megaleather|Stegoleather|Gallileather|Spinoleather|Dromoleather|Archleather|Paraleather|Subleather|Protoleather").names())
    private val MAGIC = ranks(("arcane spirit shield|farseer kiteshield|vengeful kiteshield|mage's book|tome of frost|unholy book|celestial surgebox|magical blastbox|book of balance|holy book|" +
        "arcane stream necklace|arcane blast necklace|arcane pulse necklace|amulet of magic|seers ring|saradomin cape|guthix cape|zamorak cape|brawling gloves (magic)|sorcerer's boots|incantor's boots|" +
        "Virtus|Zuriel|Ganodermic|Ahrim|3rd age|Battle|Grifolic|Infinity|Dagon'hai|Enchanted|Mystic|farseer helm|healer hat|Lunar|Splitbark|Skeletal|Fungal|Druidic mage|Combat robes|Ghostly|Moonclan|" +
        "wizard boots|Wizard|Celestial|Spiritbloom|Runic|Ecto|Soulbell|Duskweed|Bryll|Roseblood|Blightleaf|Wildercress|Salve").names())

    private val MELEE_WEAPONS = ranks(("drygore rapier|drygore longsword|drygore mace|chaotic rapier|vesta's longsword|chaotic longsword|statius's warhammer|abyssal whip|korasi's sword|zamorakian spear|" +
        "saradomin sword|armadyl godsword|bandos godsword|saradomin godsword|zamorak godsword|ancient godsword|chaotic maul|vesta's spear|dragon claws|granite maul|dragon dagger|dragon scimitar|" +
        "gravite rapier|gravite longsword|gravite 2h sword|barrelchest anchor|dragon longsword|dragon mace|dragon battleaxe|dragon 2h sword|dragon halberd|dragon spear|tzhaar-ket-om|toktz-xil-ak|" +
        "toktz-xil-ek|tzhaar-ket-em|brine sabre|enhanced excalibur|rune scimitar").names())
    private val RANGED_WEAPONS = ranks(("zaryte crossbow|chaotic crossbow|toxic blowpipe|rune crossbow|crystal bow|dark bow|magic longbow (sighted)|gravite shortbow|magic shortbow|morrigan's javelin|" +
        "morrigan's throwing axe|toktz-xil-ul|dragon dart|rune knife|rune dart|red chinchompa|chinchompa").names())
    private val MAGIC_WEAPONS = ranks(("polypore staff|trident of the swamp|uncharged toxic trident|chaotic staff|zuriel's staff|staff of light|ancient staff|master wand|toktz-mej-tal|teacher wand|" +
        "gravite staff|apprentice wand|beginner wand|mystic fire staff|mystic water staff|mystic air staff|mystic earth staff|mystic lava staff|mystic mud staff|mystic steam staff|iban's staff|" +
        "saradomin staff|guthix staff|zamorak staff").names())
    /** Shields and what else is held beside a weapon. */
    private val OFFHAND = ranks(("off-hand drygore rapier|off-hand drygore longsword|off-hand drygore mace|avernic defender|malevolent kiteshield|dragonfire shield|dragon defender|divine spirit shield|" +
        "elysian spirit shield|spectral spirit shield|chaotic kiteshield|blessed spirit shield|rune defender|flameburst defender|toktz-ket-xil|merciless kiteshield|eagle-eye kiteshield|spirit shield|" +
        "guardian's ward|protector's ward|adamant defender|mithril defender|black defender|steel defender|iron defender|bronze defender|anti-poison totem|defensive shield|training shield|wooden shield").names())
    private val RANGED_OFFHAND = setOf("merciless kiteshield", "eagle-eye kiteshield")

    /** Slayer's own: what helps on a task, and what a creature asks for. */
    private val SLAYER = ranks(("full slayer helmet|slayer helmet|salve amulet|leaf-bladed sword|leaf-bladed spear|slayer's staff|black mask|hexcrest|focus sight|spiny helmet|mirror shield|" +
        "witchwood icon|nose peg|face mask|earmuffs|masked earmuffs|slayer gloves|insulated boots|lit bug lantern|unlit bug lantern|ring of slaying|slayer ring|enchanted gem").names())
    private val VOID = ranks("void melee helm|void ranger helm|void mage helm|void knight top|void knight robe|void knight gloves|void knight mace|void seal".names())

    /** Worn for a skill. */
    private val WORN_TOOLS = Regex("(pickaxe|hatchet|harpoon|butterfly net|(?<!throwing )\\baxe|secateurs|machete|fungicide spray.*|fletching knife|(?<!war)hammer)( \\(class \\d\\))?$|^(mining helmet|chisel|inferno adze|gardening boots|" +
        "falconer's glove|teasing stick|noose wand|karambwan vessel|gloves of silence|ring of fire|flame gloves|crystal saw|saw|rope|oak satchel|.*satchel|broken (axe|pickaxe)|pickaxe handle|" +
        "(irit|avantoe|kwuarm|cadantine|swordfish|shark|dragon slayer) gloves|brawling gloves \\((?!melee|ranged|magic).*|bracelet of clay|amulet of farming|amulet of nature|ring of forging|strung rabbit foot|blast fusion hammer|" +
        "gatherer's .*|(maple|oak|willow)[- ]blackjack.*|crystal chime)$")
    private val RUNECRAFT = Regex("tiara$|talisman staff$|runecrafting gloves$|^binding necklace$|^runecrafter ")
    private val PRAYER_BONES = "twisted bird skull necklace|split dragontooth necklace|demon horn necklace".names().toSet()

    /** Clothes, costumes, holiday and clue rewards, and what is worn for a skill's look: whatever they defend, no gear. */
    private val OUTFITS = Regex("partyhat|santa|h'ween|bunny ears|reindeer|chicken (head|wings|legs|feet)|cavalier|beret|boater|headband|afro|wig|halo|pirate|bandana$|eyepatch|tricorn|naval shirt|navy slacks|" +
        "mime|zombie (mask|shirt|trousers|gloves|boots)|skeleton (mask|shirt|leggings|gloves|boots)|camo |larupia|kyatt|graahk|rogue |lumberjack|frog mask|prince|lederhosen|jester|elegant|ele' |desert|" +
        "team-\\d|robe of elidinis|menap|villager|tribal mask|(saradomin|guthix|zamorak) (robe|mitre|cloak|stole|crozier)|(monk|druid|shade)'s? robe|priest gown|ham |vyrewatch|citizen|mourner|" +
        "adventurer's|clown|ringmaster|acrobat|builder's|hard hat|banner$|^(black|adamant|rune) cane$|decorative|castlewars|bobble|woolly|scarf|christmas cracker|marionette|snow globe|easter|snowball|sled$|pet rock|toy |yo-yo|broomstick|trophy|fist flag|cutthroat flag|smile flag|shot flag|phasmatys flag|treasure flag|flowers$|apron$|sleeping cap|top hat|boots of lightness|spott(ed|ier) cape|" +
        "fancy boots|fighting boots|flippers|mask$|rubber chicken|gnome (scarf|goggles)|gnomecopter|costume|prison uniform|customs |snelm|antlers|skilling master")

    private val TOYS = Regex("^(christmas cracker|yo-yo|toy (doll|horsey|mouse|soldier|train))|marionette$")
    /** Eaten or drunk, whatever hand holds it; parts of crossbows; what is worn or held by those who made it. */
    private val EATEN = Regex("^(beer|goulash|tin cup|mud pie|karamjan rum|kelda stout|khali brew|spiced wine)$")
    private val PARTS = Regex(" (stock|limbs)$|^(sapphire|emerald|ruby|diamond|onyx|dragon|silver) (necklace|bracelet)$|^granite \\(|^sandstone|^swamp (tar|paste)|^mole (claw|skin)|^bucket of sand|^soda ash|^seaweed|^red mahogany log")
    private val BAGS = ranks("bolt pouch|coal bag|gem bag".names())

    /** What [BankSort] has no kind for, where a player looks for it: lights, jars and the tools of one job; a cannon's parts, last of the ammunition. */
    private val HAND_TOOLS = ranks(("lockpick|bullseye lantern|sapphire lantern|emerald lantern|oil lantern|candle lantern|oil lamp|lit candle|candle|lit black candle|black candle|lit torch|unlit torch|" +
        "butterfly jar|impling jar|magic box|fishing explosive|tiny net|panning tray|trowel|specimen brush|specimen jar|flamtaer hammer|watering can|waterskin|cleaning cloth|" +
        "crunchy tray|batta tin|gnomebowl mould|cocktail shaker").names())
    private val CANNON = ranks("cannon furnace|cannon barrels|cannon stand|cannon base|cannonball".names())
    private val OILS = ranks("serum|olive oil|sacred oil".names()) // Serum 208, its number taken for a charge
    private val SCRAPS = ranks(("crushed gem|sinew|steel studs|bronze wire|rock-shell chunk|rock-shell shard|rock-shell splinter|kebbit spike|long kebbit spike|kebbit claws|" +
        "blamish myre shell|blamish red shell|blamish ochre shell|blamish blue shell|blamish bark shell").names())
    private val FLOWERS = ranks("marigolds|nasturtiums|rosemary|woad leaf|willow branch|weeds".names())

    /** Armour whose names the clothes' words are in, or that no bonus tells. */
    private val GEAR_LIKE_CLOTHES = setOf("virtus mask", "snakeskin bandana", "skeletal boots", "skeletal gloves", "spiky vambraces")

    private val SKILLS = ("Attack|Constitution|Mining|Strength|Agility|Smithing|Defence|Herblore|Fishing|Ranged|Thieving|Cooking|Prayer|Crafting|Firemaking|Magic|Fletching|Woodcutting|Runecrafting|" +
        "Slayer|Farming|Construction|Hunter|Summoning|Dungeoneering|Quest point|Questing|Skilling").names()
    /** A skillcape's or hood's first word, to its skill's name where they differ. */
    private val CAPE_WORDS = mapOf("hitpoints" to "Constitution", "ranging" to "Ranged", "runecraft" to "Runecrafting", "woodcut." to "Woodcutting", "construct." to "Construction",
        "quest point" to "Quest point", "skilling master's" to "Skilling", "dungeoneering master" to "Dungeoneering") + SKILLS.associateBy { it.lowercase() }
    private val CAPES = Regex("^(.+) (hood|cape)$")

    /** Ammunition from the weakest: the best of a bank's stands first where its group says so. */
    private val AMMUNITION = ranks(("bolt rack|training arrows|bronze bolts|opal bolts|blurite bolts|bone bolts|jade bolts|iron bolts|silver bolts|pearl bolts|kebbit bolts|long kebbit bolts|barbed bolts|steel bolts|" +
        "topaz bolts|black bolts|mithril bolts|sapphire bolts|emerald bolts|broad-tipped bolts|adamant bolts|ruby bolts|diamond bolts|runite bolts|rune bolts|dragonstone bolts|onyx bolts|" +
        "opal bolts (e)|jade bolts (e)|pearl bolts (e)|topaz bolts (e)|sapphire bolts (e)|emerald bolts (e)|ruby bolts (e)|diamond bolts (e)|dragonstone bolts (e)|onyx bolts (e)|" +
        "dragon bolts|opal dragon bolts|jade dragon bolts|pearl dragon bolts|topaz dragon bolts|sapphire dragon bolts|emerald dragon bolts|ruby dragon bolts|diamond dragon bolts|" +
        "dragonstone dragon bolts|onyx dragon bolts|opal dragon bolts (e)|jade dragon bolts (e)|pearl dragon bolts (e)|topaz dragon bolts (e)|sapphire dragon bolts (e)|" +
        "emerald dragon bolts (e)|ruby dragon bolts (e)|diamond dragon bolts (e)|dragonstone dragon bolts (e)|onyx dragon bolts (e)|" +
        "ogre arrow|bronze brutal|iron brutal|steel brutal|black brutal|mithril brutal|adamant brutal|rune brutal|bronze arrow|iron arrow|steel arrow|mithril arrow|adamant arrow|" +
        "broad arrow|broad arrows|rune arrow|ice arrows|dragon arrow").names())

    private val SLOTS = setOf(0, 1, 2, 3, 4, 5, 7, 9, 10, 12, 13)
    private val ARMOUR = setOf(0, 4, 5, 7, 9, 10)
    /** A set's pieces in their order. */
    private val IN_SET = listOf(0, 4, 7, 5, 10, 9, 3, 1, 2, 12)

    /** The set a piece of armour belongs to by its name, or null: a single piece. Some sets lack a helm that everyone wears with them. */
    private fun setOf(name: String, kind: String, ranks: Map<String, Double>, level: Int): String? {
        when {
            name == "helm of neitiznot" -> return "Bandos"
            name == "archer helm" -> return "Black d'hide"
            name == "coif" -> return "Studded"
            name == "spiky vambraces" || name == "hardleather body" -> return "Leather"
            "destabiliser" in name -> return null
            name.startsWith("combat ") -> return "Combat robes"
            name.startsWith("druidic mage") -> return "Druidic mage"
            name.startsWith("elite black") -> return "Elite black"
            name.startsWith("3rd age") -> return "3rd age"
            name.startsWith("adam ") -> return "Adamant"
            name.startsWith("sacred clay") -> return "Sacred clay"
            name.startsWith("ecto") -> return "Ecto"
            kind == "ranged" && name.startsWith("d'hide") -> return if (level >= 50) "Blue d'hide" else "Green d'hide"
        }
        HIDES.find(name)?.let { return it.groupValues[1].replaceFirstChar(Char::uppercase) + " d'hide" }
        val word = name.substringBefore(' ').removeSuffix("'s").removeSuffix("'").replaceFirstChar(Char::uppercase)
        return word.takeIf { it.lowercase() in ranks }
    }
    private val HIDES = Regex("^(green|blue|red|black) (d'hide|spiky vambs)")

    /** Ranks past the lists: by the level a thing asks for, the highest first. */
    private fun unlisted(level: Int, strength: Int) = 200 + (99 - level) + (999 - strength.coerceIn(0, 999)) / 1000.0

    private fun title(name: String) = name.replaceFirstChar(Char::uppercase)

    private fun bonus(def: ItemDefinition) = def.getConfiguration<IntArray?>(ItemConfigParser.BONUS, null) ?: IntArray(15)

    private fun level(def: ItemDefinition) = (0..24).maxOf { def.getRequirement(it) }

    /** Wearables by name, for a version that cannot be worn: a broken blade stands with the whole one. */
    private val worn: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        for (def in ItemDefinition.getDefinitions().values) if (slot(def) >= 0 && def.isUnnoted) m.merge(def.name.orEmpty().lowercase(), def.id, ::minOf)
        m
    }

    /** Things by name, for another id of one that nothing else knows (a quest's copy). */
    private val twins: Map<String, Int> by lazy {
        val m = HashMap<String, Int>(worn)
        for (def in ItemDefinition.getDefinitions().values) {
            val n = def.name.orEmpty().lowercase()
            if (def.isUnnoted && n.length > 1 && n !in m && BankSort.key(def.id, null).kind != Kind.OTHER) m[n] = def.id
        }
        m
    }

    /** Reads what the first plan would otherwise wait for: some hundred milliseconds, so not on the game's thread. */
    fun warm() { whole.size; twins.size }

    private fun slot(def: ItemDefinition) = def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1).let { if (it in SLOTS) it else -1 }

    private fun read(id: Int): Facts {
        val def = ItemDefinition.forId(id)
        val name = def.name.orEmpty()
        var (n, behind) = plain(name)
        val root = if (ItemFamily.rank(id) > 0) ItemFamily.of(id) else if (n != name.lowercase()) worn[n] ?: id else id
        if (root != id) { // a Barrows piece's worn states have names of their own (Dharok's axe 75)
            n = plain(ItemDefinition.forId(root).name.orEmpty()).first
            if (ItemFamily.rank(id) > 0 && behind < BROKEN) behind = .1 + ItemFamily.rank(id) * .05
        }
        val slot = if (slot(def) >= 0) slot(def) else slot(ItemDefinition.forId(root))
        val level = maxOf(level(def), if (root != id) level(ItemDefinition.forId(root)) else 0)
        val b = bonus(if (root != id) ItemDefinition.forId(root) else def)
        val full = name.lowercase().trim()

        /** [rank]: a place in a list; ten to each, for a set's slots. What every style wears stands with melee's; loose weapons follow the sets with weapons of their own; the Max cape leads the skills'. */
        fun facts(kind: String, set: String, rank: Double) = Facts(name, kind, set, slot, level,
            Piece.KINDS.indexOf(if (set == "Max") "capes" else if (kind == "every") "melee" else kind) * 100_000 + (rank + (if (set == "weapons") 150 else if (set == "Max") -9 else 0)) * 10 + behind,
            b[11] + maxOf(b[0], b[1], b[2], 0) / 2, b[4] + b[14], b[3] + 4 * b[13])

        cape(n, full)?.let { (kind, set, rank) -> return facts(kind, set, rank) }
        if (n in MONEY) return facts("money", "coins", MONEY.getValue(n))
        if (n in JUNK) return facts("junk", "junk", 300 + JUNK.getValue(n))
        if (JUNK_WEAPONS.matches(n)) return facts("junk", "junk", 200 + level + if (slot == 3) METALS.indexOf(n.substringBefore(' ')) / 10.0 else 0.0)
        if (slot < 0 && VESSELS.matches(n)) return facts("junk", "junk", if ("bucket" in n) 0.0 else if ("jug" in n) 1.0 else if ("bowl" in n) 2.0 else 3.0)
        if (slot < 0 && n in RANGED_WEAPONS) return facts("ranged", "weapons", RANGED_WEAPONS.getValue(n)) // a trapped chinchompa's other id
        TOOL_NAMES[n]?.let { if (slot < 0 || slot == 3) return facts("tools", "tools", it) }
        if (EATEN.matches(n)) return facts("food", if ("pie" in n || n == "goulash") "cooked" else "drinks", 250.0)
        if (PARTS.containsMatchIn(full)) return facts("wood", "craft", 3900.0)
        BAGS[n]?.let { return facts("pouch", "pouches", 50 + it) }
        if (n.endsWith(" rune pack")) return facts("runes", "utility", 700.0)
        if (n in PRAYER_BONES) return facts("bones", "bones", 900.0)
        TELEPORTS[n.replace(Regex(" [123]$"), "")]?.let { return facts("tele", if (it < TELEPORTS.getValue("amulet of glory") || n.endsWith(" crystal")) "tabs" else "jewellery", it) }
        if (n in VOID) return facts("melee", "Void", VOID.getValue(n))
        if (n in SLAYER) return facts("melee", "Slayer", SLAYER.getValue(n))
        if (n in SECONDS) return facts("seconds", SECONDS.getValue(n), SECOND.getValue(n))
        if (n in CLUES) return facts("quest", "clue", CLUES.getValue(n))
        if (slot < 0 && n in QUEST) return facts("quest", "quest", 100 + QUEST.getValue(n))

        val key = BankSort.key(if (slot >= 0) root else id, null)
        if (key.kind == Kind.OTHER || key.kind == Kind.VESSEL && slot < 0) twins[n]?.let { if (it != id) return facts(it).run { Facts(name, kind, set, -1, this.level, order, melee, ranged, magic) } }
        if (slot >= 0 && key.kind !in UNWORN) return worn(n, full, slot, level, b, key.kind, ::facts)
        return material(id, n, full, key, level, ::facts)
    }

    /** A skill's cape or hood, or the Max cape's. */
    private fun cape(n: String, full: String): Triple<String, String, Double>? {
        val (word, what) = CAPES.matchEntire(n)?.destructured ?: return null
        val hood = if (what == "hood") 0 else 1
        if (word == "max" || word == "fire max") return Triple("every", "Max", if (hood == 0) .5 else 0.0)
        val skill = CAPE_WORDS[word] ?: return null
        return Triple("capes", skill, SKILLS.indexOf(skill) * 2.0 + hood + if ("(t)" in full) -.1 else 0.0)
    }

    /** Kinds of [BankSort] that an item is, worn or not. */
    private val UNWORN = setOf(Kind.COINS, Kind.REWARD, Kind.TOOL, Kind.RUNE, Kind.HERBLORE, Kind.FOOD, Kind.BAR, Kind.ORE, Kind.GEM, Kind.LOGS, Kind.SEED, Kind.RAW, Kind.SUMMONING, Kind.BONES)

    private fun worn(n: String, full: String, slot: Int, level: Int, b: IntArray, style: Kind, facts: (String, String, Double) -> Facts): Facts {
        val strength = maxOf(0, b[11]) + maxOf(0, b[14]) + maxOf(0, b[0], b[1], b[2], b[3], b[4]) + b.slice(5..9).sum() / 10
        if (n == "mith grapple") return facts("tools", "tools", 199.0)
        if (slot == 13) return facts("ranged", if ("bolt" in n) "bolts" else "arrows", AMMUNITION[full] ?: AMMUNITION[n] ?: (AMMUNITION[n.replace("fire arrows", "arrow")]?.minus(.5)) ?: (level - 100.0))
        if (n in EVERY && !(n == "gloves" && b[11] < 1 )) return facts("every", "shared", MELEE.getValue(n) + (99 - b[11].coerceAtMost(99)) / 1000.0)
        if (n.startsWith("ring of kinship")) return facts("tele", "jewellery", TELEPORTS.getValue("ring of kinship") + .1)
        if (n.startsWith("slayer ring")) return facts("melee", "Slayer", SLAYER.getValue("slayer ring"))
        if (full in QUEST || n in QUEST || n !in MAGIC && QUESTS.containsMatchIn(n)) return facts("quest", "quest", 100 + (QUEST[n] ?: 90.0))
        if (WORN_TOOLS.containsMatchIn(n)) return facts("tools", "tools", 200 + (99 - level) / 100.0)
        if (RUNECRAFT.containsMatchIn(n)) return facts("runes", "talismans", 900.0)
        if (slot == 5) {
            OFFHAND[n]?.let { return facts(if (n in RANGED_OFFHAND) "ranged" else "melee", "offhand", it) }
            MAGIC[n]?.let { return facts("magic", "shared", it) }
        }
        if (slot == 3) return weapon(n, full, level, strength, style, facts)

        if (n == "gloves" && b.all { it == 0 }) return facts("quest", "cosmetic", 209.0) // Canifis's, which share the name of the Culinaromancer's
        for ((kind, ranks) in listOf("melee" to MELEE, "ranged" to RANGED, "magic" to MAGIC)) ranks[full.takeIf { "brawling" in it } ?: n]?.let { return facts(kind, "shared", it) }
        val dressed = n !in GEAR_LIKE_CLOTHES && OUTFITS.containsMatchIn(n) || n.startsWith("fremennik ") && b.all { it == 0 }
        if (dressed) return facts("quest", "cosmetic", 200 + IN_SET.indexOf(slot) / 100.0)
        val kind = when {
            n.startsWith("yak-hide") -> "melee"
            n in GEAR_LIKE_CLOTHES || n.startsWith("spined") -> if (n == "virtus mask" || n.startsWith("skeletal")) "magic" else "ranged"
            style == Kind.MAGIC || style == Kind.STAFF -> "magic"
            style == Kind.RANGED -> "ranged"
            b[3] > 0 && b[3] >= maxOf(b[4], b[11]) -> "magic"
            b[4] > 0 && b[4] > b[11] -> "ranged"
            else -> "melee"
        }
        val ranks = when (kind) { "melee" -> MELEE; "ranged" -> RANGED; else -> MAGIC }
        if (slot in ARMOUR || slot == 1 || slot == 2 || slot == 12) setOf(n, kind, ranks, level)?.let {
            return facts(kind, it, (ranks[it.lowercase()] ?: unlisted(level, 0)) + IN_SET.indexOf(slot) / 10.0 + if (slot == 4 && "chain" in n || slot == 0 && "med " in n || "skirt" in n && kind == "melee" || "sq shield" in n) .008 else 0.0)
        }
        if (level == 0 && slot != 2 && slot != 12 && slot != 5) return facts("quest", "cosmetic", 300 + IN_SET.indexOf(slot) / 100.0)
        if (style == Kind.WORN && (slot == 2 || slot == 12)) return facts("wood", "craft", 300.0)
        if (style == Kind.WORN) return facts("quest", if (slot == 5) "quest" else "cosmetic", 390.0)
        return facts(kind, if (slot == 5 && kind != "magic") "offhand" else "shared", unlisted(level, strength))
    }

    private fun weapon(n: String, full: String, level: Int, strength: Int, style: Kind, facts: (String, String, Double) -> Facts): Facts {
        val listed = full.takeIf { "(sighted)" in it } ?: n
        if (n == "dramen staff") return facts("magic", "weapons", 400.0)
        for ((kind, ranks) in listOf("melee" to MELEE_WEAPONS, "ranged" to RANGED_WEAPONS, "magic" to MAGIC_WEAPONS)) ranks[listed]?.let { return facts(kind, "weapons", it) }
        BARROWS_WEAPONS[n.substringBefore(' ')]?.let { set -> return facts(if (set == "Ahrim") "magic" else if (set == "Karil") "ranged" else "melee", set, (when (set) { "Ahrim" -> MAGIC; "Karil" -> RANGED; else -> MELEE }).getValue(set.lowercase()) + .3) }
        if (OUTFITS.containsMatchIn(n)) return facts("quest", "cosmetic", 210.0)
        if (Regex("\\bstaff$").containsMatchIn(n)) return facts("magic", "weapons", unlisted(level, strength))
        return when (style) {
            Kind.MAGIC, Kind.STAFF -> facts("magic", "weapons", unlisted(level, strength))
            Kind.RANGED -> facts("ranged", "weapons", unlisted(level, strength))
            Kind.MELEE -> facts("melee", "weapons", unlisted(level, strength))
            else -> facts("quest", "quest", 390.0) // held for a quest, an event or a laugh
        }
    }
    private val BARROWS_WEAPONS = listOf("Ahrim", "Dharok", "Guthan", "Karil", "Torag", "Verac").associateBy { it.lowercase() + "'s" }

    /** What is not worn, by [BankSort]'s kind of it. */
    private fun material(id: Int, n: String, full: String, key: BankSort.Key, level: Int, facts: (String, String, Double) -> Facts): Facts {
        val by = key.group * 100 + key.level / 10.0
        return when (key.kind) {
            Kind.COINS, Kind.CURRENCY -> facts("money", "coins", 10 + by / 1000)
            Kind.REWARD -> facts("pouch", "pouches", POUCHES.indexOf(id).toDouble())
            Kind.TOOL -> facts("tools", "tools", TOOLS.indexOf(id).let { if (it < 0) TOOLS.size + (99 - level) / 100.0 else it.toDouble() })
            Kind.RUNE -> if (key.group < 0) facts("runes", "essence", key.level.toDouble()) else facts("runes", RUNE_SETS[key.group], 10 + key.group * 100.0 + key.level)
            Kind.TALISMAN -> facts("runes", "talismans", 800 + key.level.toDouble())
            Kind.HERBLORE -> herblore(id, n, full, key, facts)
            Kind.FOOD -> facts("food", "cooked", 100.0 + if (n == "rocktail") -RocktailHeal.HEAL else key.level)
            Kind.DRINK -> facts("food", "drinks", 200.0)
            Kind.BAR, Kind.ORE -> ORES[n]?.let { facts("metal", if (n == "coal") "Steel" else title(n.substringBefore(' ')).replace("Adamantite", "Adamant"), it) } ?: facts("wood", "craft", 200 + by)
            Kind.GEM -> n.removePrefix("uncut ").let { gem -> facts("gems", title(gem), (GEMS[gem] ?: 20.0) + if (gem == n) 0.0 else .5) }
            Kind.LOGS -> facts("wood", "logs", if (key.level < 0) 99.0 + key.level else 100 + by)
            Kind.CONSTRUCTION -> if (n.endsWith("plank")) facts("wood", "planks", 1000 + PLANKS.indexOf(n).toDouble()) else facts("wood", "craft", 4000 + by)
            Kind.CRAFTING -> facts("wood", "craft", 2000 + (CRAFT[n] ?: (100 + by)))
            Kind.FLETCHING -> facts("wood", "craft", 3000 + by)
            Kind.SEED -> seed(id, n, facts)
            Kind.FARMING -> facts("seeds", "other", 3000 + (if ("compost" in n) 0.0 else by))
            Kind.RAW -> facts("raw", "raw", 100.0 + key.level.coerceAtLeast(-99))
            Kind.INGREDIENT -> facts("raw", "ingredients", 1000 + by)
            Kind.SUMMONING -> CHARMS[n]?.let { facts("charms", "charms", it) } ?: facts("charms", if ("scroll" in n || "pouch" !in n) "scrolls" else "pouches", (if ("pouch" in n) 200.0 else 400.0) + key.level)
            Kind.BONES -> facts("bones", "bones", if (key.group < 0) 1000.0 + key.level / 10.0 else 1100 + by / 1000)
            Kind.TELEPORT -> facts("tele", "tabs", 60 + by / 1000)
            Kind.CLUE -> facts("quest", "clue", 50.0)
            Kind.KEY, Kind.PAPER -> facts("quest", "quest", 300 + by / 1000)
            Kind.BURNT -> facts("junk", "junk", 100 - id / 1000.0)
            Kind.VESSEL -> if (VESSELS.matches(n)) facts("junk", "junk", 0.0) else facts("raw", "ingredients", 2000.0)
            else -> when {
                n in ORES -> facts("metal", title(n.substringBefore(' ')), ORES.getValue(n))
                TOYS.containsMatchIn(n) -> facts("quest", "cosmetic", 380.0)
                n in HAND_TOOLS -> facts("tools", "tools", 199 + HAND_TOOLS.getValue(n) / 100)
                n in CANNON -> facts("ranged", "arrows", CANNON.getValue(n) - 200)
                n in OILS -> facts("potions", title(n), 400 + OILS.getValue(n))
                n in SCRAPS -> facts("wood", "craft", 3900 + SCRAPS.getValue(n))
                n in FLOWERS -> facts("seeds", "other", 3900 + FLOWERS.getValue(n))
                n == "watermelon" -> facts("food", "cooked", 199.0)
                n == "weapon poison" -> facts("potions", "Weapon poison", 500.0)
                n in CRAFT -> facts("wood", "craft", 2000 + CRAFT.getValue(n))
                VESSELS.matches(n) -> facts("junk", "junk", 0.0)
                else -> facts("other", "other", by)
            }
        }
    }
    private val RUNE_SETS = listOf("elemental", "combination", "utility", "combat")
    private val PLANKS = listOf("mahogany plank", "teak plank", "oak plank", "plank")

    private val HERB_NAMES: Map<Int, String> by lazy { Herbs.values().flatMap { h -> title(ItemDefinition.forId(h.product.id).name.lowercase().removePrefix("clean ")).let { listOf(h.product.id to it, h.herb.id to it) } }.toMap() }
    private val HERB_LEVELS: Map<String, Int> by lazy { Herbs.values().associate { HERB_NAMES.getValue(it.product.id) to it.level } }

    private fun herblore(id: Int, n: String, full: String, key: BankSort.Key, facts: (String, String, Double) -> Facts): Facts {
        HERB_NAMES[id]?.let { return facts("herbs", it, HERB_LEVELS.getValue(it) + if (full.startsWith("grimy")) 0.0 else .5) }
        if (key.supply != null) return facts("potions", title(if (n == "antifire potion") "antifire" else n), POTIONS[n] ?: (100.0 + key.supply.level))
        val herb = BankSort.RECIPES.firstOrNull { r -> id == r.unfinished || id == r.secondary }?.herbs?.firstNotNullOfOrNull { HERB_NAMES[it] } ?: HERB_LEVELS.keys.firstOrNull { it.lowercase() in full }
        return facts("seconds", herb ?: "Guam", 100 + key.level * 10.0 + (HERB_LEVELS[herb] ?: 0) / 10.0)
    }

    private fun seed(id: Int, n: String, facts: (String, String, Double) -> Facts): Facts {
        val level = maxOf(ItemDefinition.forId(id).getRequirement(Skills.FARMING), Plantable.values().firstOrNull { it.itemID == id }?.requiredLevel ?: 0,
            SAPLINGS[if (n == "acorn") "oak" else n.replace(Regex("( tree)? seed$"), "")] ?: 0).toDouble()
        return when {
            HERB_LEVELS.keys.any { n == it.lowercase() + " seed" } -> facts("seeds", "herb", level)
            TREES.containsMatchIn(n) -> facts("seeds", "tree", if (FRUIT.containsMatchIn(n)) 1200 + level else 1000 + level)
            else -> facts("seeds", "other", 2000 + level)
        }
    }
    /** A tree's name to the level its sapling is planted at. */
    private val SAPLINGS: Map<String, Int> by lazy { Plantable.values().associate { ItemDefinition.forId(it.itemID).name.orEmpty().lowercase().replace(Regex("( tree)? sapling$"), "") to it.requiredLevel } }
    private val FRUIT = Regex("^(apple|banana|orange|curry|pineapple|papaya|palm)|calquat")
    private val TREES = Regex("acorn|^(willow|maple|yew|magic|spirit) seed|tree seed|^pineapple seed")

    // ---- what is missing

    /** Each armour set's piece for each slot that a full one is made of: plate over chain, a full helm over a medium one, nothing trimmed or worn down; and each skill's hood and trimmed cape. */
    private val whole: Map<Pair<String, String>, Map<Int, Int>> by lazy {
        val m = HashMap<Pair<String, String>, MutableMap<Int, Int>>()
        for (def in ItemDefinition.getDefinitions().values) {
            if (slot(def) < 0 || !def.isUnnoted || ItemFamily.rank(def.id) > 0) continue
            val (n, behind) = plain(def.name.orEmpty())
            if (behind > .14 || CORRUPT.containsMatchIn(def.name.lowercase()) || "gauntlets" in n || "destabiliser" in n || "spiky" in n || "heraldic" in n) continue
            val f = facts(def.id)
            val part = when (f.kind) {
                in STYLES -> f.set !in SINGLE && (f.set != "Void" || f.slot in ARMOUR) // the mace and the seal are no part of what Void does
                "capes" -> f.set !in OTHER_CAPES
                else -> false
            }
            if (!part) continue
            m.getOrPut(f.kind to f.set) { HashMap() }.merge(f.slot, def.id) { a, c -> if (facts(a).order <= facts(c).order) a else c }
        }
        m
    }
    private val STYLES = setOf("melee", "ranged", "magic")
    private val SINGLE = setOf("shared", "offhand", "weapons", "bolts", "arrows", "Slayer")
    private val OTHER_CAPES = setOf("Questing", "Skilling")

    /** The outlines for a bank holding [owned]: what is lacking from its sets and herbs, and from the skillcapes of who has those of two skills. */
    fun missing(owned: List<Piece>): List<Piece> {
        val out = ArrayList<Piece>()
        for ((set, pieces) in owned.filter { it.owned && it.kind in STYLES && it.set !in SINGLE }.groupBy { it.kind to it.set }) {
            val slots = pieces.map { it.slot }.toSet()
            if (slots.size >= 2) whole[set]?.filterKeys { it !in slots }?.values?.mapTo(out) { piece(it, 0, false) }
        }
        val capes = owned.filter { it.owned && it.kind == "capes" }.map { it.set to it.slot }.toSet()
        if (capes.map { it.first }.toSet().size >= 2) for ((set, pieces) in whole) if (set.first == "capes") pieces.filterKeys { (set.second to it) !in capes }.values.mapTo(out) { piece(it, 0, false) }
        val herbs = owned.filter { it.owned && it.kind == "herbs" }.map { it.id }.toSet()
        for (herb in Herbs.values()) {
            val pair = listOf(herb.herb.id, herb.product.id)
            if (pair.count { it in herbs } == 1) out.add(piece(pair.first { it !in herbs }, 0, false))
        }
        return out
    }
}

/** Reads the facts as the world comes up ([BankFacts.warm]). */
class BankFactsReader : StartupListener {
    override fun startup() {
        Thread({ try { BankFacts.warm() } catch (e: Exception) { log(BankFacts::class.java, Log.WARN, "the bank's facts were not read: $e") } }, "bank-facts").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }
}

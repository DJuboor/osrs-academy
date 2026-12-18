package platform.market

import core.cache.def.impl.ItemDefinition
import core.game.ge.GEItemSet
import core.game.shops.Shop
import core.game.shops.Shops
import core.game.system.config.ItemConfigParser
import org.rs09.consts.Items
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * What kind of thing an item is to the world's bots (rule E2), from what the server already knows of it:
 * - [Kind.COMMODITY]: stock of a coin shop a player can open, anything that can't be worn (raw and processed skilling
 *   goods, food, potions, runes), ammunition, metal gear up to rune ([METAL]) and worn things a skill makes or catches
 *   ([SKILLED]);
 * - [Kind.EARNED]: an item flagged rare in the item configs (the drops' uniques: whip, dark bow, Barrows, God Wars),
 *   [EARNED_NAMES], a worn "Dragon ..." no shop sells, an exchange set holding any earned piece, and every other
 *   tradeable that can be worn (treasure trail, minigame and quest rewards);
 * - [Kind.NEVER]: untradeables whatever shop lists them, coins, a minigame's own items, and a set holding any such
 *   piece. ([BotMarket.cls] adds anything whose guide is over its limit, and a set with such a part.)
 * The first rule that fits decides, in the order of [classify].
 */
object Classes {
    enum class Kind { COMMODITY, EARNED, NEVER }

    /**
     * Shops in shops.json with no NPC and nothing else that opens them: their stock (whips, dragon weapons, every rune,
     * teleport tablets at 1 coin, the fairy's food) is no shop's.
     */
    val UNOPENED_SHOPS = setOf(182, 183, 184, 185, 198, 200, 201)

    private const val AMMO_SLOT = 13
    private const val POISON = """( ?\((p|p\+|p\+\+|kp)\))?"""
    val METAL = Regex("(Bronze|Br'ze|Iron|Steel|Black|Mithril|Mith|Adamant|Adam|Rune|Runite) (dagger|sword|longsword|scimitar|mace|warhammer|" +
        "battleaxe|2h sword|halberd|spear|hasta|claws|pickaxe|axe|med helm|full helm|chainbody|platebody|platelegs|plateskirt|sq shield|" +
        "kiteshield|boots|crossbow|c'bow|knife|dart|javelin|jav'n|thrownaxe)$POISON")
    /** Worn or wielded things a skill makes or catches, by family; a trailing charge count is dropped first, trimmed "(t)" and "(g)" forms don't fit. */
    val SKILLED = Regex("(Green|Blue|Red|Black) d'hide (body|chaps|vamb)|(Green|Blue|Red|Black) spiky vambs|Spiky vambraces|Snakeskin .+|" +
        "Splitbark [a-z]+|Frog-leather .+|Yak-hide armour|.+ (longbow|shortbow)|((Air|Water|Earth|Fire|Lava|Mud|Steam) )?[Bb]attlestaff|" +
        "(.+ )?[Tt]iara|(Sapphire|Emerald|Ruby|Diamond|Dragonstone|Dragon|Onyx|Gold|Opal|Jade|Topaz|Silver) (ring|necklace|amulet|ammy|bracelet)|" +
        "Ring of (recoil|duelling|forging|life|wealth)|(Games|Skills|Binding|Phoenix|Berserker) necklace|(Combat|Regen) bracelet|Bracelet of clay|" +
        "Amulet of (glory|magic|defence|strength|power|fury)|(Castlewar|Inoculation|Forinthry) brace|.+ camo (top|legs)|(Graahk|Kyatt|Larupia) .+|" +
        ".+ salamander|Swamp lizard|(Red )?[Cc]hinchompa|Spott(ed|ier) cape|Gloves of silence|Strung rabbit foot|.+ blackjack(\\([od]\\))?|.+ machete|" +
        // goods the item configs give a wield slot
        "Chisel|Rope|Flowers|Beer glass|Grain|.+ logs|Mud pie|Paintbrush|Pickaxe handle|Oyster pearls?|Thatch spar .+|Smouldering .+|Granite \\(.+\\)|Picture")
    /** Drops and rewards that cannot be worn and carry no rare flag; OSRS's dragon bolts, a drop, and all made from them (content.item.DragonBolts); the strykewyrms' helmet parts (content.skill.slayer.Strykewyrms). */
    val EARNED_NAMES = Regex("""Godsword (blade|shard \d)|Shield left half|(Saradomin|Zamorak|Guthix|Armadyl|Bandos|Ancient) page \d|.+ firelighter|Purple sweets|(Dragon|\w+ dragon) bolts( \((e|unf)\))?|Hexcrest|Focus sight""")
    /** Items of a minigame that the item configs call tradeable: Stealing Creation's class gear, and Fist of Guthix's uncharged "... 0" (a Barrows piece worn to 0 is not one). */
    private val STEALING_CREATION = 14122..14431
    private val UNCHARGED = Regex(""".+ 0""")
    private val BARROWS = Regex("""(Ahrim|Dharok|Guthan|Karil|Torag|Verac)'s .+""")
    private val CHARGES = Regex("""\s?\(\d+\)$""")

    /** Items a coin shop a player can open stocks, each at the cheapest such shop's price (at full stock): its store price. */
    private var shopsFor = -1
    private var shopsCache: Map<Int, Int> = emptyMap()
    val shopPrice: Map<Int, Int> get() {
        // rebuilt when the shops change (they are loaded at startup, after the GE may have asked)
        if (shopsFor == Shops.shopsById.size) return shopsCache
        val out = HashMap<Int, Int>()
        for ((id, shop) in Shops.shopsById) {
            if (shop.currency != Items.COINS_995 || id in UNOPENED_SHOPS) continue
            for (si in shop.stock) {
                val def = ItemDefinition.forId(si.itemId) ?: continue
                val sells = Shop.fixedPriceItems[si.itemId] ?: max(1, Shop.basePrice(def)) // the shop's base price (Shop.getGPCost)
                out[si.itemId] = min(out[si.itemId] ?: sells, sells)
            }
        }
        kinds.clear()
        shopsCache = out
        shopsFor = Shops.shopsById.size
        return out
    }

    /** Item values changed (the remap, a preset's batch): the shops' prices are worked out again when next asked. */
    fun valuesChanged() { shopsFor = -1 }

    fun isShopItem(item: Int) = item in shopPrice

    private val kinds = ConcurrentHashMap<Int, Kind>()

    /** [item]'s kind; a note is its item. */
    fun kind(item: Int): Kind {
        shopPrice // a change of shops clears what was worked out
        kinds[item]?.let { return it }
        return classify(item).also { kinds[item] = it }
    }

    private fun classify(id: Int): Kind {
        val def = ItemDefinition.forId(id) ?: return Kind.NEVER
        if (!def.isUnnoted) return if (def.noteId > -1) kind(def.noteId) else Kind.NEVER
        val name = def.name
        if (id == Items.COINS_995 || !def.isTradeable || name == null) return Kind.NEVER
        if (id in STEALING_CREATION || (UNCHARGED.matches(name) && !BARROWS.matches(name))) return Kind.NEVER
        GEItemSet.forId(id)?.let { set ->
            val parts = set.components.map { kind(it) }
            return if (Kind.NEVER in parts) Kind.NEVER else if (Kind.EARNED in parts) Kind.EARNED else Kind.COMMODITY
        }
        if (isShopItem(id)) return Kind.COMMODITY
        if (def.getConfiguration(ItemConfigParser.RARE_ITEM, false) || EARNED_NAMES.matches(name)) return Kind.EARNED
        val slot = def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1)
        if (slot < 0) return Kind.COMMODITY
        if (SKILLED.matches(name.replace(CHARGES, ""))) return Kind.COMMODITY
        if (name.startsWith("Dragon ")) return Kind.EARNED
        if (slot == AMMO_SLOT || METAL.matches(name)) return Kind.COMMODITY
        return Kind.EARNED
    }
}

package content.minigame.fistofguthix

import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Fist of Guthix (April 2008): a one-on-one game under the Wilderness north of Varrock. Two players are matched in the
 * waiting room and play two rounds; in each one is the hunted, who wields a stone of power and gathers charges, faster
 * nearer the Fist at the arena's centre, and the other the hunter, who must kill them. Whoever stored more charges as
 * the hunted wins tokens and rating. The places and ids are the 530 cache's (regions 6487 and 6743 for the waiting room
 * and lobby, 6488/6489/6744/6745 for the arena); the rules are the 2009 wiki's ([FogRules]).
 */
object FistOfGuthix {
    // the way in
    const val CAVE_ENTRANCE = Scenery.CAVE_ENTRANCE_30204     // north of Varrock, Wilderness level 7
    const val STAIRS = Scenery.STAIRS_30203                   // the lobby's way out
    val SURFACE = Location(3242, 3574, 0)                     // beside the cave entrance (3240, 3575)
    val LOBBY_ARRIVAL = Location(1677, 5599, 0)               // at the foot of the stairs

    // the lobby: Reggie's shop, the banker, the scoreboards, the druids and Fiara by the waiting room's passage
    val LOBBY = ZoneBorders(1674, 5590, 1730, 5610)
    val LOBBY_EXIT = Location(1716, 5599, 0)                  // where you come back to, by Fiara
    const val PASSAGEWAY = Scenery.PASSAGEWAY_30224
    val LOBBY_PASSAGE = Location(1719, 5598, 0)               // east end of the lobby: into the waiting room
    val WAITING_PASSAGE = Location(1654, 5600, 0)             // east end of the waiting room: back to the lobby
    val WAITING_ARRIVAL = Location(1651, 5600, 0)
    const val SCOREBOARD = Scenery.SCOREBOARD_30205

    // the waiting room, west of the lobby
    val WAITING_ROOM = ZoneBorders(1606, 5584, 1653, 5621)

    // the arena: a round cave with the Fist at its centre, four houses and eight stone dispensers on the rim
    val ARENA = ZoneBorders(1616, 5648, 1714, 5740)
    val FIST = Location(1663, 5694, 0)
    const val STONE_DISPENSER = Scenery.STONE_DISPENSER_30143
    const val ENERGY_BARRIER = Scenery.ENERGY_BARRIER_30141
    const val HOUSE_PORTAL = Scenery.PORTAL_30146
    val FORFEIT_TUNNELS = intArrayOf(Scenery.FORFEIT_TUNNEL_30144, Scenery.FORFEIT_TUNNEL_30145)
    /** each house's portal; its four barriers stand two tiles away on each side, its floor is the 3x3 around the portal */
    val HOUSES = listOf(Location(1651, 5703, 0), Location(1667, 5704, 0), Location(1656, 5683, 0), Location(1676, 5688, 0))
    /** the dispensers, in opposite pairs: a round starts the two players at the two ends of one pair */
    val DISPENSERS = listOf(
        Location(1626, 5697, 0) to Location(1700, 5695, 0),   // west, east
        Location(1661, 5660, 0) to Location(1661, 5731, 0),   // south, north
        Location(1634, 5673, 0) to Location(1687, 5715, 0),   // south-west, north-east
        Location(1638, 5721, 0) to Location(1694, 5676, 0),   // north-west, south-east
    )

    // NPCs
    const val FIARA = NPCs.FIARA_7600
    const val REGGIE = NPCs.REGGIE_7601
    const val GETORIX = NPCs.GETORIX_7602
    const val PONTIMER = NPCs.PONTIMER_7603
    const val ALRAN = NPCs.ALRAN_7604

    // items
    const val TOKEN = Items.FIST_OF_GUTHIX_TOKEN_12852
    const val STONE = Items.STONE_OF_POWER_12845
    val STONES = intArrayOf(Items.STONE_OF_POWER_12845, Items.STONE_OF_POWER_12846, Items.STONE_OF_POWER_12847, Items.STONE_OF_POWER_12848, Items.STONE_OF_POWER_12849)
    const val BANDAGES = Items.BANDAGES_12853
    const val TELE_ORB = Items.TELE_ORB_12855
    const val ELEMENTAL_RUNE = Items.ELEMENTAL_RUNE_12850
    const val CATALYTIC_RUNE = Items.CATALYTIC_RUNE_12851
    /** what the game hands out and takes back */
    val GAME_ITEMS = intArrayOf(BANDAGES, TELE_ORB, ELEMENTAL_RUNE, CATALYTIC_RUNE) + STONES

    // interfaces: the arena's overlay (730), as the 530 cache draws it. Top right: "Charge:" over the opponent's name,
    // under "Hunting:" (the hunter's panel) or "Hunted by:" (the hunted's); bottom left: the time left over a bar that
    // shrinks as the round runs (cs2 954, varbit 4564 in thousandths of the round); above it "Please pick up a stone!"
    // (cs2 955 shows it to the hunted, varbit 4540 = 3, while no stone is carried)
    const val ARENA_OVERLAY = 730
    const val ARENA_PICK_STONE = 23
    const val ARENA_PICK_STONE_TEXT = 7
    const val ARENA_CHARGE = 17
    const val ARENA_NAME = 18
    const val ARENA_HUNTING = 19
    const val ARENA_HUNTED_BY = 20
    const val ARENA_TIME = 27
    /** the game's role varbit (varp 1209): 2 the hunter, 3 the hunted. The rune-count script (cs2 19) counts elemental runes while it is 2 or 3, so the spellbook lights up the spells the game's runes pay for */
    const val VARBIT_ROLE = 4540
    const val ROLE_HUNTER = 2
    const val ROLE_HUNTED = 3
    /** the time bar's varbit (varp 1215): how much of the round has passed, 0..1000 */
    const val VARBIT_ROUND_PASSED = 4564
    const val LOBBY_OVERLAY = 731
    const val LOBBY_RATING = 7
    const val LOBBY_TEXT_PANEL = 17
    const val LOBBY_TEXT = 16
    const val LOBBY_BANNED_PANEL = 26
    const val LOBBY_BANNED = 25
    const val SHOP = 732

    // saved state
    const val MET_FIARA = "/save:fog:met-fiara"
    /** a forfeit halves the tokens of the player's next game */
    const val FORFEITED = "/save:fog:forfeited"

    fun enabled() = GameWorld.settings?.enable_fist_of_guthix == true
    fun solo() = GameWorld.settings?.minigames_solo == true

    fun rating(player: Player) = player.savedData.activityData.fogRating

    /** Chebyshev distance from the Fist. */
    fun distance(loc: Location) = maxOf(Math.abs(loc.x - FIST.x), Math.abs(loc.y - FIST.y))

    /** The house whose floor [loc] is on, or null. */
    fun houseAt(loc: Location): Location? = HOUSES.firstOrNull { Math.abs(loc.x - it.x) <= 1 && Math.abs(loc.y - it.y) <= 1 && loc.z == it.z }

    /** A free tile at or near [loc] (searching outward up to [radius]). */
    fun freeNear(loc: Location, radius: Int = 4): Location {
        for (r in 0..radius) for (dx in -r..r) for (dy in -r..r) {
            if (maxOf(Math.abs(dx), Math.abs(dy)) != r) continue
            val l = loc.transform(dx, dy, 0)
            if (houseAt(l) == null && RegionManager.getClippingFlag(l.z, l.x, l.y) == 0) return l
        }
        return loc
    }

    /** Where a round puts a player who starts at the dispenser [d]: two steps toward the Fist. */
    fun startBeside(d: Location): Location = freeNear(d.transform(Integer.signum(FIST.x - d.x) * 2, Integer.signum(FIST.y - d.y) * 2, 0), 3)

    /**
     * What carries or does what the rule bans (rule Q4): the rune pouches (spells cast from them), the imbued heart and
     * the overloads (a Magic or combat boost, as a potion's).
     */
    val BANNED_IDS: IntArray = content.skill.slayer.RewardItems.POUCHES + content.skill.slayer.SuperiorItems.IMBUED_HEART + content.skill.herblore.Overload.IDS

    /** A Max cape with an imbued heart fused into it offers the heart's Invigorate: it stays out until the heart is taken out. */
    fun heartInCape(player: Player, item: core.game.node.item.Item) =
        content.skill.skillcapes.MaxCape.isCape(item.id) && player.getAttribute(content.skill.slayer.SuperiorItems.HEART_SET, false)

    /**
     * Food, potions, runes, essence, talismans and crafting items stay out of the arena, carried, worn or in a beast of
     * burden's pack, and so does anything in [BANNED_IDS]; the first such thing, or null.
     */
    fun banned(player: Player): core.game.node.item.Item? {
        val pack = (player.familiarManager.familiar as? content.skill.summoning.BurdenBeast)?.container?.toArray() ?: emptyArray()
        for (item in player.inventory.toArray() + player.equipment.toArray() + pack) {
            if (item == null || item.id in GAME_ITEMS) continue
            if (item.id in BANNED_IDS || heartInCape(player, item)) return item
            val name = item.name.lowercase()
            val def = item.definition
            val ops = def.inventoryOptions.filterNotNull().map { it.lowercase() }
            if ("eat" in ops || "drink" in ops) return item
            if (name.endsWith(" rune") || name.endsWith(" runes") || name.contains("essence") || name.contains("talisman")) return item
            if (name.contains("potion") || name.contains("brew") || name.contains("restore")) return item
            if (name in CRAFTING) return item
        }
        return null
    }
    private val CRAFTING = setOf("needle", "thread", "chisel", "hammer", "tinderbox", "knife", "saw", "glassblowing pipe", "ring mould", "amulet mould", "necklace mould", "bracelet mould", "tiara mould", "bucket", "pestle and mortar")
}

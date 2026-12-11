package content.clue

import core.api.*
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.global.action.DigAction
import core.game.global.action.DigSpadeHandler
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Plugin
import org.rs09.consts.Items

/**
 * Cryptic and simple clues that send the player to search an object or dig on a tile, and the key clues among them.
 * Each line is a clue scroll page of the RuneScape wiki released by 2009
 * (archive/online/rs/treasure-trails/clue-pages.json): its text, its tile, and the cache's object there that the solution
 * names. A clue keeps the wiki's item id unless another clue here already holds it; then it takes a clue scroll item
 * no other clue uses. The scroll shows on 345 as the talk-to clues' do.
 *  - search: Search (or Open) the object on [Clue.at] with the scroll in the pack;
 *  - dig: dig on [Clue.at] or a tile beside it, as a map clue;
 *  - key: the object stays locked until the player brings [Clue.key], which a [Clue.keyFrom] they kill while holding
 *    the scroll drops (2009's key clues); the key is used up.
 */
class SearchClues(val clue: Clue?) : ClueScrollPlugin(clue?.let { "search-clue-" + it.id }, clue?.id ?: -1, clue?.level, 345, *(clue?.let { arrayOf(it.zone) } ?: emptyArray())) {
    constructor() : this(null)

    class Clue(val id: Int, val level: ClueLevel, val text: String, val at: Location, val dig: Boolean = false, val key: Int = -1, val keyFrom: String? = null) {
        val zone: ZoneBorders get() = ZoneBorders(at.x - 1, at.y - 1, at.x + 1, at.y + 1, at.z)
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        for (c in CLUES) register(SearchClues(c))
        @Suppress("UNCHECKED_CAST")
        return this as Plugin<Any>
    }

    override fun configure() {
        val c = clue ?: return
        if (c.dig) for (dx in -1..1) for (dy in -1..1) DigSpadeHandler.register(c.at.transform(dx, dy, 0), DigAction { player -> dug(player) })
        super.configure()
    }

    override fun read(player: Player) {
        for (i in 1 until 9) player.packetDispatch.sendString("", interfaceId, i)
        super.read(player)
        player.packetDispatch.sendString(clue?.let { TextClues.wrap(it.text) } ?: "", interfaceId, 1)
    }

    override fun interact(e: Entity, target: Node, option: Option): Boolean {
        val c = clue
        if (c == null || c.dig || e !is Player || target !is Scenery || target.location != c.at || !inInventory(e, clueId)
            || !(option.name.equals("search", true) || option.name.equals("open", true)))
            return super.interact(e, target, option)
        if (c.key != -1) {
            if (!removeItem(e, c.key)) {
                sendMessage(e, "This ${target.name.lowercase()} is locked.")
                return true
            }
            sendMessage(e, "You unlock the ${target.name.lowercase()} with the key.")
        }
        solve(e)
        return true
    }

    /** Digging on the clue's spot. */
    fun dug(player: Player) {
        if (!inInventory(player, clueId)) { sendMessage(player, "Nothing interesting happens."); return }
        solve(player)
    }

    private fun solve(player: Player) {
        reward(player)
        sendItemDialogue(player, Items.CASKET_405, "You've found a casket!")
    }

    /** A key clue's key drops from its creature for a player holding the scroll and not the key. */
    object KeyDrops : EventHook<NPCKillEvent> {
        override fun process(entity: Entity, event: NPCKillEvent) {
            val player = entity as? Player ?: return
            val c = CLUES.firstOrNull { it.key != -1 && it.keyFrom.equals(event.npc.name, true) && inInventory(player, it.id) } ?: return
            if (inInventory(player, c.key) || inBank(player, c.key)) return
            produceGroundItem(player, c.key, 1, event.npc.location)
        }
    }

    companion object {
        val CLUES = listOf(
            Clue(3528, ClueLevel.EASY, "Dig near some giant mushrooms, behind the Grand Tree", Location.create(2459, 3505, 0), dig = true),
            Clue(2709, ClueLevel.EASY, "Search the crates near a cart in Varrock", Location.create(3226, 3452, 0)),
            Clue(2847, ClueLevel.EASY, "A crate found in the tower of a church is your next location", Location.create(2612, 3306, 1)),
            Clue(3530, ClueLevel.EASY, "Look in the ground floor crates of houses in Falador", Location.create(3029, 3355, 0)),
            Clue(3532, ClueLevel.EASY, "Search chests found in the upstairs of shops in Port Sarim", Location.create(3016, 3205, 1)),
            Clue(3575, ClueLevel.EASY, "Search for a crate in a building in Hemenster", Location.create(2636, 3453, 0)),
            Clue(3577, ClueLevel.EASY, "Search for a crate on the ground floor of a house in Seers' Village", Location.create(2699, 3470, 0)),
            Clue(3590, ClueLevel.EASY, "Search the boxes in one of the tents in Al Kharid", Location.create(3308, 3206, 0)),
            Clue(3617, ClueLevel.EASY, "Search the boxes in the house near the south entrance of Varrock", Location.create(3203, 3384, 0)),
            Clue(3618, ClueLevel.EASY, "Search the chest in the Duke of Lumbridge's bedroom", Location.create(3209, 3218, 1)),
            Clue(7236, ClueLevel.EASY, "Search the chest in the left-hand tower of Camelot Castle", Location.create(2748, 3495, 2)),
            Clue(7238, ClueLevel.EASY, "Search the crates in Canifis", Location.create(3509, 3497, 0)),
            Clue(7241, ClueLevel.EASY, "Search the chests in Al Kharid palace", Location.create(3301, 3167, 0)),
            Clue(7258, ClueLevel.EASY, "Search the chests in the Dwarven Mine", Location.create(3000, 9798, 0)),
            Clue(7260, ClueLevel.EASY, "Search the crate in the southern tower at the entrance to Lumbridge Castle", Location.create(3228, 3212, 1)),
            Clue(7262, ClueLevel.EASY, "Search the crate near a cart in Port Khazard", Location.create(2660, 3149, 0)),
            Clue(7264, ClueLevel.EASY, "Search the crates in Draynor Manor", Location.create(3106, 3369, 2)),
            Clue(7266, ClueLevel.EASY, "Search the crates in East Ardougne's general store", Location.create(2615, 3291, 0)),
            Clue(7268, ClueLevel.EASY, "Search the crates in Horvik's armoury", Location.create(3228, 3433, 0)),
            Clue(7270, ClueLevel.EASY, "Search the crates in a house in Yanille that has a piano", Location.create(2598, 3105, 0)),
            Clue(7272, ClueLevel.EASY, "Search the crates in the Barbarian Village helmet shop", Location.create(3073, 3430, 0)),
            Clue(7274, ClueLevel.EASY, "Search the crates in the Port Sarim Fishing shop", Location.create(3012, 3222, 0)),
            Clue(7276, ClueLevel.EASY, "Search the crates just outside the armour shop in East Ardougne", Location.create(2654, 3299, 0)),
            Clue(7278, ClueLevel.EASY, "Search the crates of Falador's general store", Location.create(2955, 3390, 0)),
            Clue(7280, ClueLevel.EASY, "Search the drawers above the shops in Varrock", Location.create(3206, 3419, 1)),
            Clue(7282, ClueLevel.EASY, "Search the drawers found upstairs in the Westernmost Inn of East Ardougne", Location.create(2575, 3326, 1)),
            Clue(7284, ClueLevel.EASY, "Search the drawers in Falador's chainmail shop", Location.create(2969, 3311, 0)),
            Clue(7286, ClueLevel.EASY, "Search the drawers in a house in Draynor Village", Location.create(3097, 3277, 0)),
            Clue(7288, ClueLevel.EASY, "Search the drawers in one of Gertrude's bedrooms", Location.create(3156, 3406, 0)),
            Clue(7290, ClueLevel.EASY, "Search the drawers in the ground floor of a shop in Yanille", Location.create(2570, 3085, 0)),
            Clue(7292, ClueLevel.EASY, "Search the drawers on the first floor of a building overlooking Ardougne Market", Location.create(2655, 3323, 1)),
            Clue(7294, ClueLevel.EASY, "Search the drawers upstairs in Falador's shield shop", Location.create(2971, 3386, 1)),
            Clue(7296, ClueLevel.EASY, "Search the drawers upstairs in the bank in the East of Varrock", Location.create(3250, 3420, 1)),
            Clue(7298, ClueLevel.EASY, "Search through chests found in the upstairs of houses in eastern Falador", Location.create(3041, 3364, 1)),
            Clue(7307, ClueLevel.EASY, "Search through some drawers in the upstairs of a house in Rimmington", Location.create(2970, 3214, 1)),
            Clue(7309, ClueLevel.EASY, "Search upstairs in the houses of Seers' Village for some drawers", Location.create(2716, 3471, 1)),
            Clue(7243, ClueLevel.HARD, "And so on, and so on, and so on", Location.create(2592, 3879, 0), dig = true),
            Clue(7245, ClueLevel.HARD, "Covered in shadows", Location.create(3488, 3287, 0), dig = true),
            Clue(10188, ClueLevel.HARD, "46 is my number", Location.create(3170, 3885, 0), dig = true),
            Clue(10192, ClueLevel.HARD, "Aggie I see", Location.create(3083, 3257, 0), dig = true),
            Clue(10194, ClueLevel.HARD, "Come to the evil ledge", Location.create(3089, 3468, 0), dig = true),
            Clue(10198, ClueLevel.HARD, "I am a token of the greatest love", Location.create(3191, 9825, 0), dig = true),
            Clue(10200, ClueLevel.HARD, "I lie lonely and forgotten in mid wilderness", Location.create(3235, 3673, 0), dig = true),
            Clue(10202, ClueLevel.HARD, "Mine was the strangest birth under the sun", Location.create(272, 178, 0), dig = true),
            Clue(10206, ClueLevel.HARD, "My giant guardians below the market streets", Location.create(3161, 9904, 0), dig = true),
            Clue(10212, ClueLevel.HARD, "The beasts to my east snap claws and tails", Location.create(2598, 3267, 0), dig = true),
            Clue(13036, ClueLevel.HARD, "You will need to wash the old ash off your spade when you dig here", Location.create(2134, 5163, 0), dig = true),
            Clue(13038, ClueLevel.HARD, "You don't need to go hopping mad", Location.create(2519, 3594, 0), dig = true),
            Clue(13042, ClueLevel.HARD, "You can cook food on me", Location.create(2969, 2975, 0), dig = true),
            Clue(13044, ClueLevel.HARD, "If you didn't want to be here and in danger", Location.create(3154, 3924, 0), dig = true),
            Clue(13046, ClueLevel.HARD, "As you desert this town", Location.create(3396, 2918, 0), dig = true),
            Clue(7247, ClueLevel.HARD, "This village has a problem with cartloads of the undead", Location.create(2833, 2991, 0)),
            Clue(7248, ClueLevel.HARD, "The cheapest water for miles around", Location.create(3178, 2987, 0)),
            Clue(7250, ClueLevel.HARD, "You have all of the elements available to solve this clue", Location.create(2723, 9891, 0)),
            Clue(7251, ClueLevel.HARD, "It seems to have reached the end of the line", Location.create(3041, 9820, 0)),
            Clue(7253, ClueLevel.HARD, "His head might be hollow", Location.create(3478, 3091, 0)),
            Clue(7255, ClueLevel.HARD, "Try not to let yourself be dazzled when you search these drawers", Location.create(2561, 3323, 0)),
            Clue(10190, ClueLevel.HARD, "A great view", Location.create(2523, 3493, 1)),
            Clue(10196, ClueLevel.HARD, "Four blades I have, yet draw no blood", Location.create(3166, 3309, 2)),
            Clue(10204, ClueLevel.HARD, "Must be full of railings", Location.create(2576, 3464, 0)),
            Clue(10208, ClueLevel.HARD, "My home is grey, and made of stone", Location.create(3213, 3216, 1)),
            Clue(10210, ClueLevel.HARD, "Read 'How to Breed Scorpions' By O.W. Thathurt", Location.create(2702, 3409, 1)),
            Clue(10214, ClueLevel.HARD, "When no weapons are at hand", Location.create(2818, 3351, 0)),
            Clue(10216, ClueLevel.HARD, "You will need to under-cook to solve this one", Location.create(3219, 9617, 0)),
            Clue(13040, ClueLevel.HARD, "Throat mage seeks companionship", Location.create(2668, 3238, 1)),
            Clue(13041, ClueLevel.HARD, "I'm sure they will let ya buy some things here", Location.create(2340, 3187, 0)),
            Clue(13048, ClueLevel.HARD, "Navigating to this crate will be a trial", Location.create(2648, 3662, 0)),
            Clue(13049, ClueLevel.HARD, "In a land of despair", Location.create(2993, 3686, 0)),
            Clue(13051, ClueLevel.MEDIUM, "After trawling for bars", Location.create(2656, 3161, 0), dig = true),
            Clue(13053, ClueLevel.MEDIUM, "The treasure is buried in a small building full of bones", Location.create(3356, 3507, 0), dig = true),
            Clue(13056, ClueLevel.MEDIUM, "Brush off the sand and dig in the quarry", Location.create(3175, 2915, 0), dig = true),
            Clue(13058, ClueLevel.MEDIUM, "Dig here if you are not feeling too well", Location.create(3359, 2971, 0), dig = true),
            Clue(13061, ClueLevel.MEDIUM, "By the town of the dead", Location.create(3644, 3494, 0), dig = true),
            Clue(13063, ClueLevel.MEDIUM, "Don't skip here", Location.create(3000, 3110, 0), dig = true),
            Clue(13065, ClueLevel.MEDIUM, "While a sea view is nice", Location.create(2993, 3178, 0), dig = true),
            Clue(13076, ClueLevel.MEDIUM, "The rock cakes to the south", Location.create(2513, 3041, 0), dig = true),
            Clue(2837, ClueLevel.MEDIUM, "In a town where everyone has perfect vision", Location.create(2709, 3478, 0), key = 2838, keyFrom = "Chicken"),
            Clue(7300, ClueLevel.MEDIUM, "Try not to step on any aquatic nasties while searching this crate", Location.create(2764, 3273, 0)),
            Clue(7303, ClueLevel.MEDIUM, "This crate is mine", Location.create(3289, 3022, 0)),
            Clue(7304, ClueLevel.MEDIUM, "This crate holds a better reward than a broken arrow", Location.create(2671, 3437, 0)),
            Clue(7311, ClueLevel.MEDIUM, "A town with a different sort of night-life is your destination", Location.create(3498, 3507, 0)),
            Clue(7313, ClueLevel.MEDIUM, "Find a crate close to the monks that like to paaarty!", Location.create(2614, 3204, 0)),
            Clue(7315, ClueLevel.MEDIUM, "In a town where the guards are armed with maces", Location.create(2575, 3326, 1), key = 2834, keyFrom = "Guard dog"),
            Clue(7317, ClueLevel.MEDIUM, "In a town where thieves steal from stalls", Location.create(2610, 3324, 1)),
            Clue(10180, ClueLevel.MEDIUM, "In a town where wizards are known to gather", Location.create(2593, 3108, 1), key = 2840, keyFrom = "Man"),
            Clue(10182, ClueLevel.MEDIUM, "In a village made of bamboo", Location.create(2800, 3074, 0)),
            Clue(10184, ClueLevel.MEDIUM, "Search the upstairs drawers of a house", Location.create(2809, 3165, 1), key = 3606, keyFrom = "Pirate"),
            Clue(13050, ClueLevel.MEDIUM, "North of the best monkey restaurant on Karamja", Location.create(2905, 3189, 0)),
            Clue(13055, ClueLevel.MEDIUM, "After a hard day of spraying back the vegetation", Location.create(2399, 4471, 0)),
            Clue(13060, ClueLevel.MEDIUM, "Sophind yourself some treasure by searching these boxes", Location.create(3280, 2787, 0)),
            Clue(13067, ClueLevel.MEDIUM, "Observe", Location.create(2438, 3165, 0)),
            Clue(13068, ClueLevel.MEDIUM, "This crate clearly marks the end of the line for coal", Location.create(2691, 3508, 0)),
            Clue(13070, ClueLevel.MEDIUM, "This cupboard has treasure", Location.create(2811, 3160, 0)),
            Clue(13071, ClueLevel.MEDIUM, "This temple is rather sluggish", Location.create(2698, 9684, 0)),
            Clue(13072, ClueLevel.MEDIUM, "The socks in these drawers are holier than thine", Location.create(3056, 3497, 0), key = 13073, keyFrom = "Monk of zamorak"),
            Clue(13074, ClueLevel.MEDIUM, "Hay", Location.create(2524, 3438, 0)),
            Clue(13075, ClueLevel.MEDIUM, "Being this far north", Location.create(2519, 3259, 0)),
            Clue(13078, ClueLevel.MEDIUM, "The owner of this crate has a hunch", Location.create(2770, 3172, 0)),
            Clue(13079, ClueLevel.MEDIUM, "The gnomes' nearby cart", Location.create(2397, 3355, 0)),
        )
    }
}

/** Every player listens for the key clues' creatures (SearchClues.KeyDrops). */
class SearchClueKeys : LoginListener {
    override fun login(player: Player) { player.hook(Event.NPCKilled, SearchClues.KeyDrops) }
}

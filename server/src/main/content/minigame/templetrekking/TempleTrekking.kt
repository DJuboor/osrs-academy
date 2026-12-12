package content.minigame.templetrekking

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBuilder
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Temple Trekking (Burgh de Rott to Paterdomus) and the Burgh de Rott Ramble (back again), as 2009 had them.
 *
 * A trek is one player's: the follower, every event area and every monster are theirs alone. The route is walked on
 * the trek map (interface 329: the counter model runs each leg's animation, 3748-3802), and at each of a route's ten
 * event spots an event may pull player and follower into a private copy of an event region: the combat regions
 * (8014, 9038, 9294, 9550, 10830: three plots each, between an escape path 13833, a continue path 13832 and, for the
 * evadable ones, evade paths 13831), the puzzle region 10318 (bog, river, bridge, the route-three boat, the signpost
 * start) and Mort'ton's 10574 (the shades). A finished trek gives a reward token whose worth is the trek's rating (the
 * 2009 wiki's table); the token is exchanged where the trek began: Burgh de Rott's bank, or Hiylik Myna at Paterdomus.
 */
object TempleTrekking {
    const val VB_TREK_NPCS = 1954       // the Burgh de Rott refugees show (TEMPLETREK_NPCS_VISIBLE)
    const val VB_RAMBLE_NPCS = 3412     // the Paterdomus mercenaries show
    const val MAP = 329                 // the trek map and route chooser
    const val FOLLOWER_INV = 518
    const val FOLLOWER_GIVE = 517
    const val ATTR_TREK = "trek:run"
    const val ATTR_FOOD = "/save:trek:food"
    const val ATTR_TOKENS = "/save:trek:tokens"
    private const val LOGOUT = "temple-trek"

    enum class Diff(val monsters: Int, val hp: Int, val combat: Int) { EASY(3, 70, 60), MEDIUM(4, 50, 40), HARD(5, 30, 20) }

    class Follower(val wrapper: Int, val id: Int, val name: String, val diff: Diff, val ramble: Boolean)

    val FOLLOWERS = listOf(
        Follower(3633, 3634, "Fyiona Fray", Diff.EASY, false), Follower(3631, 3632, "Dalcian Fang", Diff.EASY, false),
        Follower(3627, 3628, "Jayene Kliyn", Diff.MEDIUM, false), Follower(3629, 3630, "Valantay Eppel", Diff.MEDIUM, false),
        Follower(3625, 3626, "Rolayne Twickit", Diff.HARD, false), Follower(3623, 3624, "Smiddi Ryak", Diff.HARD, false),
        Follower(1520, 1513, "Mage", Diff.EASY, true), Follower(1519, 1512, "Adventurer", Diff.EASY, true),
        Follower(1518, 1511, "Ranger", Diff.MEDIUM, true), Follower(1517, 1510, "Apprentice", Diff.MEDIUM, true),
        Follower(1516, 1509, "Woman-at-arms", Diff.HARD, true), Follower(1515, 1508, "Forester", Diff.HARD, true),
    )
    fun follower(npcId: Int) = FOLLOWERS.firstOrNull { it.id == npcId || it.wrapper == npcId }
    val FOLLOWER_IDS = FOLLOWERS.flatMap { listOf(it.wrapper, it.id) }.toIntArray()

    val BURGH_END: Location = Location.create(3478, 3239, 0)
    val PATERDOMUS_END: Location = Location.create(3438, 3485, 0)
    val BURGH_BANK = intArrayOf(3488, 3204, 3500, 3216)

    /** The tokens: blue route one, yellow route two, red route three; the Ramble's own three. */
    val TREK_TOKENS = intArrayOf(Items.REWARD_TOKEN_7776, Items.REWARD_TOKEN_7774, Items.REWARD_TOKEN_7775)
    val RAMBLE_TOKENS = intArrayOf(Items.REWARD_TOKEN_10936, Items.REWARD_TOKEN_10934, Items.REWARD_TOKEN_10935)

    /** The counter's leg animations per route (legs 1..11) and its resting pose at the start of each leg. */
    private val LEGS = arrayOf(
        intArrayOf(3749, 3750, 3751, 3752, 3753, 3754, 3755, 3756, 3757, 3758, 3759),
        intArrayOf(3749, 3750, 3751, 3760, 3761, 3762, 3763, 3764, 3765, 3766, 3759),
        intArrayOf(3749, 3767, 3768, 3769, 3770, 3771, 3772, 3773, 3774, 3775, 3776),
    )
    const val MAP_COUNTER = 20

    /** Where an escaped trek leaves the player: the OSRS escape pins, grouped by route, Burgh end first. */
    private val ESCAPES = arrayOf(
        listOf(3429 to 3295, 3425 to 3315, 3422 to 3338, 3412 to 3353, 3412 to 3377, 3417 to 3402, 3418 to 3437),
        listOf(3488 to 3269, 3461 to 3350, 3478 to 3368, 3470 to 3384, 3475 to 3394, 3482 to 3426, 3488 to 3442),
        listOf(3499 to 3349, 3500 to 3366, 3488 to 3376, 3492 to 3387, 3509 to 3396, 3438 to 3424, 3453 to 3407),
    )

    /** Food a follower takes into their pack before a trek, and what each heals (the 2009 list). */
    val PACK_FOOD = mapOf(
        Items.THIN_SNAIL_MEAT_3369 to 6, Items.LEAN_SNAIL_MEAT_3371 to 7, Items.FAT_SNAIL_MEAT_3373 to 8, Items.SALMON_329 to 9,
        Items.STEW_2003 to 11, Items.COOKED_SLIMY_EEL_3381 to 8, Items.COOKED_MEAT_2142 to 3, Items.TUNA_361 to 10,
        Items.COOKED_FISHCAKE_7530 to 11, Items.LOBSTER_379 to 12, Items.BASS_365 to 13, Items.REDBERRY_PIE_2325 to 10,
        Items.APPLE_PIE_2323 to 14, Items.GARDEN_PIE_7178 to 12, Items.FISH_PIE_7188 to 12, Items.CAKE_1891 to 12,
        Items.CHOCOLATE_CAKE_1897 to 15, Items.COOKED_SWEETCORN_5988 to 10, Items.POTATO_WITH_BUTTER_6703 to 14,
    )
    const val PACK_SIZE = 15

    // ---- the run ----

    class Trek(val player: Player, val def: Follower, val route: Int) {
        var follower: TrekFollower? = null
        var spot = 0
        var events = 0
        var rating = 0.0
        var bonus = 0.0
        var event: TrekEvents.TrekEvent? = null
        var travelling = false
        val ramble get() = def.ramble
        val diffIndex get() = def.diff.ordinal
        val destination get() = if (ramble) BURGH_END else PATERDOMUS_END
        val origin get() = if (ramble) PATERDOMUS_END else BURGH_END
        val place get() = if (ramble) "Burgh de Rott" else "Paterdomus"
    }

    fun trek(player: Player): Trek? = getAttribute<Trek?>(player, ATTR_TREK, null)

    private var zoneConfigured = false

    /** A private copy of an event region, registered with the trek zone. */
    class Instance(val base: Location, val regionId: Int) {
        fun at(x: Int, y: Int, z: Int = 0): Location = base.transform(x, y, z)
        fun local(loc: Location) = intArrayOf(loc.x - base.x, loc.y - base.y)
    }

    fun instance(regionId: Int, multi: Boolean): Instance {
        if (!zoneConfigured) { ZoneBuilder.configure(TrekZone); zoneConfigured = true }
        val region = DynamicRegion.create(regionId)
        region.setMulticombat(multi)
        TrekZone.registerRegion(region.id)
        return Instance(region.baseLocation, region.id)
    }

    fun canStart(player: Player, def: Follower): Boolean {
        if (!isQuestComplete(player, Quests.IN_AID_OF_THE_MYREQUE)) return false
        if (def.ramble && !isQuestComplete(player, Quests.DARKNESS_OF_HALLOWVALE)) return false
        return true
    }

    fun hasFollower(player: Player) = player.familiarManager.hasFamiliar() || player.familiarManager.hasPet()

    /** "Ok, which route should we take?": the map opens on its route chooser. */
    fun chooseRoute(player: Player, def: Follower) {
        setAttribute(player, "trek:choosing", def.id)
        openInterface(player, MAP)
        for (c in intArrayOf(13, 14, 15, 16, 17, 18, 19, 52, 53, 54, 55, 56, 57, 58, 59)) setComponentVisibility(player, MAP, c, false)
    }

    fun routeChosen(player: Player, route: Int) {
        val id = getAttribute(player, "trek:choosing", -1)
        removeAttribute(player, "trek:choosing")
        val def = FOLLOWERS.firstOrNull { it.id == id } ?: return closeInterface(player)
        closeInterface(player)
        start(player, def, route)
    }

    fun start(player: Player, def: Follower, route: Int) {
        if (trek(player) != null || platform.live.Update.refuse(player, "treks")) return
        val trek = Trek(player, def, route)
        setAttribute(player, ATTR_TREK, trek)
        registerLogoutListener(player, LOGOUT) { p -> abort(p, logout = true) }
        sendMessage(player, if (def.ramble) "You set off from Paterdomus with the ${def.name.lowercase()}." else "You set off from Burgh de Rott with ${def.name}.")
        TrekEvents.startArea(trek)
    }

    /** Onward from the current area: the map runs leg by leg until an event stops it or the trek arrives. */
    fun advance(player: Player) {
        val trek = trek(player) ?: return
        if (trek.travelling) return
        trek.event?.let { ev -> ev.leave(); trek.rating += ev.earned(); if (ev.counts) trek.events++ }
        trek.event = null
        trek.travelling = true
        lock(player, 1000)
        trek.follower?.let { it.isInvisible = true }
        openInterface(player, MAP)
        for (c in intArrayOf(13, 14, 15, 16, 17, 18, 19, 52, 53, 54, 55, 56, 57, 58, 59)) setComponentVisibility(player, MAP, c, true)
        leg(trek)
    }

    private fun leg(trek: Trek) {
        val player = trek.player
        val legs = LEGS[trek.route - 1]
        animateInterface(player, MAP, MAP_COUNTER, legs[trek.spot.coerceIn(0, 10)])
        runTask(player, 5) {
            if (trek(player) !== trek) return@runTask
            trek.spot++
            if (trek.spot > 10) return@runTask arrive(trek)
            val kind = roll(trek)
            if (kind == null) leg(trek) else {
                trek.travelling = false
                unlock(player)
                closeInterface(player)
                trek.follower?.let { it.isInvisible = false }
                TrekEvents.begin(trek, kind)
            }
        }
    }

    /** Whether the spot just reached holds an event, and which. */
    private fun roll(trek: Trek): TrekEvents.Kind? {
        val cap = intArrayOf(9, 4, 5)[trek.route - 1]
        if (trek.events >= cap) return null
        val base = doubleArrayOf(0.30, 0.30, 0.33)[trek.route - 1]
        val forced = trek.route == 3 && trek.spot == 10 && trek.events == 0
        if (!forced && RandomFunction.random(1000) >= ((base + trek.bonus) * 1000).toInt()) return null
        trek.bonus = 0.0
        return TrekEvents.pick(trek)
    }

    private fun arrive(trek: Trek) {
        val player = trek.player
        trek.travelling = false
        closeInterface(player)
        unlock(player)
        trek.follower?.let { it.isInvisible = false; it.settle = core.game.world.GameWorld.ticks + 4 }
        teleport(player, trek.destination)
        val f = trek.follower
        runTask(player, 2) {
            if (f != null && f.isActive) teleport(f, trek.destination.transform(1, 0, 0))
            finish(trek)
        }
    }

    private fun finish(trek: Trek) {
        val player = trek.player
        val script = TrekScripts.BY_NPC[trek.def.id]
        val token = (if (trek.ramble) RAMBLE_TOKENS else TREK_TOKENS)[trek.route - 1]
        if (script != null) sendNPCDialogue(player, trek.def.id, script.finish)
        addItemOrDrop(player, token)
        recordToken(player, token, trek.rating)
        sendMessage(player, "${trek.def.name} gives you a reward token!")
        end(player)
        if (trek.ramble) content.quest.legacyofseergaze.SeergazeScenes.rambleArrived(player)
    }

    /** The escape path, a teleport, a logout or a death: the trek is over without a reward. */
    fun abort(player: Player, logout: Boolean = false, to: Location? = null) {
        val trek = trek(player) ?: return
        val dest = to ?: escapeLocation(trek)
        end(player)
        if (logout) player.location = dest else teleport(player, dest)
    }

    fun escapeLocation(trek: Trek): Location {
        val list = ESCAPES[trek.route - 1]
        val p = (trek.spot.coerceIn(0, 10) / 10.0)
        val i = ((if (trek.ramble) 1 - p else p) * (list.size - 1)).toInt().coerceIn(0, list.size - 1)
        return Location.create(list[i].first, list[i].second, 0)
    }

    fun end(player: Player) {
        val trek = trek(player) ?: return
        removeAttribute(player, ATTR_TREK)
        clearLogoutListener(player, LOGOUT)
        trek.event?.leave()
        trek.event = null
        trek.follower?.let { if (it.isActive) it.clear() }
        trek.follower = null
        if (trek.travelling) { unlock(player); closeInterface(player) }
    }

    // ---- the follower's pack ----

    fun pack(player: Player): MutableList<Int> =
        getAttribute(player, ATTR_FOOD, "").split(',').mapNotNull { it.toIntOrNull() }.toMutableList()

    fun savePack(player: Player, pack: List<Int>) = setAttribute(player, ATTR_FOOD, pack.joinToString(","))

    // ---- tokens and rewards ----

    private fun recordToken(player: Player, token: Int, rating: Double) {
        val list = getAttribute(player, ATTR_TOKENS, "").split(';').filter { it.isNotBlank() }.toMutableList()
        list.add("$token:${rating.toInt()}")
        setAttribute(player, ATTR_TOKENS, list.joinToString(";"))
    }

    /** The rating the oldest unexchanged token of this kind was earned with; 0 when none is on record. */
    fun takeRating(player: Player, token: Int): Int {
        val list = getAttribute(player, ATTR_TOKENS, "").split(';').filter { it.isNotBlank() }.toMutableList()
        val i = list.indexOfFirst { it.startsWith("$token:") }
        if (i < 0) return 0
        val r = list.removeAt(i).substringAfter(':').toIntOrNull() ?: 0
        setAttribute(player, ATTR_TOKENS, list.joinToString(";"))
        return r
    }

    fun routeOf(token: Int): Int {
        val a = TREK_TOKENS.indexOf(token); if (a >= 0) return a + 1
        return RAMBLE_TOKENS.indexOf(token) + 1
    }

    enum class Reward(val label: String) {
        ESSENCE("Pure essence"), BOWSTRING("Bow strings"), SILVER("Silver bars"), HERBS("Herbs"),
        ORE("Coal and iron ore"), SEEDS("Watermelon seeds"), LOBSTERS("Raw lobsters"), TOME("A tome of experience")
    }

    /** The 2009 maxima, scaled by the trek's rating (4% for a trek with none, full at 100). */
    fun claim(player: Player, token: Int, reward: Reward) {
        if (!removeItem(player, token)) return
        val route = routeOf(token)
        val frac = (takeRating(player, token).coerceIn(4, 100)) / 100.0
        fun n(max: Int) = maxOf(1, (max * frac).toInt())
        when (reward) {
            Reward.ESSENCE -> addItemOrDrop(player, Items.PURE_ESSENCE_7937, n(666))
            Reward.BOWSTRING -> addItemOrDrop(player, Items.BOW_STRING_1778, n(242))
            Reward.SILVER -> addItemOrDrop(player, Items.SILVER_BAR_2356, n(153))
            Reward.HERBS -> {
                val main = n(75)
                addItemOrDrop(player, if (RandomFunction.random(2) == 0) Items.GRIMY_HARRALANDER_206 else Items.GRIMY_TARROMIN_204, main)
                addItemOrDrop(player, Items.GRIMY_TOADFLAX_3050, main / 3 + 1)
            }
            Reward.ORE -> { addItemOrDrop(player, Items.COAL_454, n(145)); addItemOrDrop(player, Items.IRON_ORE_441, n(72)) }
            Reward.SEEDS -> addItemOrDrop(player, Items.WATERMELON_SEED_5321, n(26))
            Reward.LOBSTERS -> addItemOrDrop(player, Items.RAW_LOBSTER_378, n(80))
            Reward.TOME -> addItemOrDrop(player, TrekTomes.TOMES.random()[(route - 1).coerceIn(0, 2)])
        }
        sendMessage(player, "You exchange the token for your reward.")
    }

    fun inBurghBank(player: Player): Boolean {
        val l = player.location
        return l.z == 0 && l.x in BURGH_BANK[0]..BURGH_BANK[2] && l.y in BURGH_BANK[1]..BURGH_BANK[3]
    }

    fun nearHiylik(player: Player): Boolean = player.location.withinDistance(Location.create(3432, 3487, 0), 8)

    fun item(id: Int) = Item(id)
}

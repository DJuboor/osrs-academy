package content.minigame.tbwcleanup

import content.data.Quests
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.diary.DiaryLevel
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.game.system.config.GroundSpawnLoader
import core.game.system.timer.RSTimer
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import kotlin.math.max
import kotlin.math.min

/**
 * Tai Bwo Wannai Cleanup (2005): hack the jungle round the village and mend its fence for favour, then cash favour in
 * with the villagers for trading sticks, spent at Gabooty's co-op, on Safta Doc's gem machetes, at Murcaily's hardwood
 * grove and with Rionasta's parcel service.
 *
 * Favour is kept in tenths of a percent (0..1000): light jungle is worth 0.3%, a dense spar on the fence 0.5%. Ten
 * trading sticks buy back one percent. Each villager hands sticks over once, then has none for 15 to 18 minutes of
 * play; a villager with sticks for you holds them (the NPC's varbit, 892..901, shows 1 instead of 2).
 */
object TbwCleanup {
    const val ATTR_FAVOUR = "/save:tbwcu:favour10"
    const val ATTR_STARTED = "/save:tbwcu:started"   // Murcaily explained the cleanup
    const val ATTR_HACKED = "/save:tbwcu:hacked"     // cleared a jungle at least once
    const val ATTR_FENCE = "/save:tbwcu:fence"       // repaired the fence at least once
    const val ATTR_CLAIMED = "/save:tbwcu:claimed"   // the first sticks came from Murcaily
    const val ATTR_GABOOTY = "/save:tbwcu:gabooty"   // asked Gabooty what he does (his shop shortcut)
    const val ATTR_EVENT_COUNTER = "tbwcu:events"    // the jungle event chance, 0..7 out of 101; reset at logout
    private const val ATTR_COOLDOWN = "/save:tbwcu:cd:"

    const val MAX_FAVOUR = 1000
    const val VARBIT_FAVOUR = 907
    const val OVERLAY = 377
    const val TIMER = "tbwcu:villagers"

    /** The village, its jungle and fences, and the jungle spiders to the north. */
    val VILLAGE = ZoneBorders(2752, 3008, 2835, 3135)
    /** Murcaily's hardwood grove, east of the village behind doors 9038/9039. */
    val GROVE = ZoneBorders(2818, 3075, 2829, 3092)

    val MACHETES = intArrayOf(Items.RED_TOPAZ_MACHETE_6317, Items.JADE_MACHETE_6315, Items.OPAL_MACHETE_6313, Items.MACHETE_975)
    val TRIBAL_MASKS = intArrayOf(Items.TRIBAL_MASK_6335, Items.TRIBAL_MASK_6337, Items.TRIBAL_MASK_6339)
    private val VILLAGER_CLOTHES = setOf(
        Items.TRIBAL_TOP_6341, Items.TRIBAL_TOP_6351, Items.TRIBAL_TOP_6361, Items.TRIBAL_TOP_6371,
        Items.VILLAGER_ROBE_6343, Items.VILLAGER_ROBE_6353, Items.VILLAGER_ROBE_6363, Items.VILLAGER_ROBE_6373,
        Items.VILLAGER_HAT_6345, Items.VILLAGER_HAT_6355, Items.VILLAGER_HAT_6365, Items.VILLAGER_HAT_6375,
        Items.VILLAGER_ARMBAND_6347, Items.VILLAGER_ARMBAND_6359, Items.VILLAGER_ARMBAND_6369, Items.VILLAGER_ARMBAND_6379,
        Items.VILLAGER_SANDALS_6349, Items.VILLAGER_SANDALS_6357, Items.VILLAGER_SANDALS_6367, Items.VILLAGER_SANDALS_6377,
    )

    /** The ten villagers who pay trading sticks: the spawned wrapper, the morph holding sticks, the morph without. */
    enum class Villager(val wrapper: Int, val withSticks: Int, val without: Int, val varbit: Int, val title: String) {
        SHARIMIKA(2504, 2505, 2506, 892, "Sharimika"),
        MAMMA_BUFETTA(2507, 2508, 2509, 893, "Mamma Bufetta"),
        LAYLEEN(2510, 2511, 2512, 894, "Layleen"),
        KARADAY(2513, 2514, 2515, 895, "Karaday"),
        SAFTA_DOC(2516, 2517, 2518, 896, "Safta Doc"),
        GABOOTY(2519, 2520, 2521, 897, "Gabooty"),
        FANELLAMAN(2522, 2523, 2524, 898, "Fanellaman"),
        JAGBAKOBA(2525, 2526, 2527, 899, "Jagbakoba"),
        MURCAILY(2528, 2529, 2530, 900, "Murcaily"),
        RIONASTA(2531, 2532, 2533, 901, "Rionasta");

        val ids get() = intArrayOf(withSticks, without)

        companion object {
            fun forNpc(id: Int): Villager? = values().firstOrNull { id == it.wrapper || id == it.withSticks || id == it.without }
        }
    }

    fun started(player: Player): Boolean = getAttribute(player, ATTR_STARTED, false)

    // --- favour ------------------------------------------------------------------------------------------------

    fun favour(player: Player): Int = getAttribute(player, ATTR_FAVOUR, 0)

    fun percent(tenths: Int): String = if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

    /** Adds favour for work done (only once Murcaily has explained the cleanup); 100% earns the medium diary task. */
    fun award(player: Player, tenths: Int) {
        if (tenths <= 0 || !started(player)) return
        val now = min(MAX_FAVOUR, favour(player) + tenths)
        setAttribute(player, ATTR_FAVOUR, now)
        if (now >= MAX_FAVOUR) finishTask(player, DiaryType.KARAMJA, DiaryLevel.MEDIUM, DIARY_FULL_FAVOUR)
        refresh(player)
    }

    fun spend(player: Player, tenths: Int) {
        setAttribute(player, ATTR_FAVOUR, max(0, favour(player) - tenths))
        refresh(player)
    }

    /** My Arm's Big Adventure asks for 60%. */
    fun myArmFavour(player: Player): Int = favour(player) / 10

    fun myArmSpend(player: Player, percent: Int) = spend(player, percent * 10)

    // --- diary (Karamja medium, by index) -----------------------------------------------------------------------

    const val DIARY_FULL_FAVOUR = 4
    const val DIARY_MACHETE_TRADE = 10

    // --- trading sticks --------------------------------------------------------------------------------------------

    fun cooldown(player: Player, v: Villager): Int = getAttribute(player, ATTR_COOLDOWN + v.ordinal, 0)

    private fun setCooldown(player: Player, v: Villager, ticks: Int) {
        if (ticks <= 0) removeAttribute(player, ATTR_COOLDOWN + v.ordinal) else setAttribute(player, ATTR_COOLDOWN + v.ordinal, ticks)
    }

    fun wearingMask(player: Player): Boolean =
        player.equipment[EquipmentContainer.SLOT_HAT]?.let { it.id in TRIBAL_MASKS || it.name.equals("Tribal mask", true) } == true

    private fun clothesWorn(player: Player): Int = player.equipment.toArray().count { it != null && it.id in VILLAGER_CLOTHES }

    /** Mid My Arm's Big Adventure, between asking Murcaily for hardy gout tubers and getting them, nobody pays out. */
    private fun myArmHoldsSticks(player: Player): Boolean {
        val stage = getQuestStage(player, Quests.MY_ARMS_BIG_ADVENTURE)
        return stage in 36 until 42
    }

    /** Why this villager would not pay you now, or null if they would. */
    fun refusal(player: Player, v: Villager): Refusal? = when {
        !started(player) || !getAttribute(player, ATTR_FENCE, false) -> Refusal.NO_FENCE
        v != Villager.MURCAILY && !getAttribute(player, ATTR_CLAIMED, false) -> Refusal.MURCAILY_FIRST
        myArmHoldsSticks(player) -> Refusal.MY_ARM
        cooldown(player, v) > 0 -> Refusal.ALREADY_PAID
        favour(player) <= 0 -> Refusal.NO_FAVOUR
        else -> null
    }

    enum class Refusal { NO_FENCE, MURCAILY_FIRST, MY_ARM, ALREADY_PAID, NO_FAVOUR }

    /** Pays out up to 10% of favour (more in villager clothes) as sticks at ten a percent. Returns the sticks paid. */
    fun claim(player: Player, v: Villager): Int {
        if (refusal(player, v) != null) return 0
        val tenths = min(favour(player), 100 + 20 * clothesWorn(player))
        if (!hasSpaceFor(player, Item(Items.TRADING_STICKS_6306, tenths))) {
            sendMessage(player, "You don't have enough inventory space.")
            return 0
        }
        addItem(player, Items.TRADING_STICKS_6306, tenths)
        if (v == Villager.MURCAILY) setAttribute(player, ATTR_CLAIMED, true)
        setCooldown(player, v, RandomFunction.random(1500, 1801))
        spend(player, tenths)
        if (getTimer(player, TIMER) == null) registerTimer(player, VillagerTimer())
        return tenths
    }

    fun claimMessage(player: Player, sticks: Int): String =
        "You get $sticks trading sticks. You are left with ${percent(favour(player))}% favour."

    /** Shows each villager holding sticks when they would pay, and the favour overlay inside the village. */
    fun refresh(player: Player) {
        if (isQuestComplete(player, Quests.JUNGLE_POTION)) {
            for (v in Villager.values()) {
                val value = if (refusal(player, v) == null) 1 else 2
                if (getVarbit(player, v.varbit) != value) setVarbit(player, v.varbit, value, true)
            }
        }
        if (started(player) && inBorders(player, VILLAGE)) {
            if (player.interfaceManager.overlay?.id != OVERLAY) openOverlay(player, OVERLAY)
            setVarbit(player, VARBIT_FAVOUR, favour(player) / 10)
        }
    }

    /** Counts the villagers' cooldowns down while logged in, then stops. */
    class VillagerTimer : RSTimer(10, TIMER) {
        override fun run(entity: Entity): Boolean {
            val player = entity as? Player ?: return false
            var waiting = false
            for (v in Villager.values()) {
                val left = cooldown(player, v)
                if (left <= 0) continue
                setCooldown(player, v, left - runInterval)
                if (left - runInterval > 0) waiting = true
            }
            refresh(player)
            return waiting
        }
    }

    // --- the grove's axes --------------------------------------------------------------------------------------

    /** Two bronze axes and an iron axe lie in the hardwood grove (OSRS wiki item spawns). */
    val GROVE_AXES = listOf(
        Items.BRONZE_AXE_1351 to Location(2825, 3088, 0),
        Items.BRONZE_AXE_1351 to Location(2826, 3083, 0),
        Items.IRON_AXE_1349 to Location(2821, 3086, 0),
    )

    fun spawnGroveAxes() {
        for ((id, loc) in GROVE_AXES) GroundSpawnLoader.GroundSpawn(50, Item(id), loc).init()
    }
}

/** The favour overlay and the villagers' stick hands follow the player into and out of the village. */
class TbwCleanupArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(TbwCleanup.VILLAGE)

    override fun areaEnter(entity: Entity) {
        if (entity is Player) TbwCleanup.refresh(entity)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player && entity.interfaceManager.overlay?.id == TbwCleanup.OVERLAY) closeOverlay(entity)
    }
}

class TbwCleanupLogin : LoginListener {
    override fun login(player: Player) {
        if (TbwCleanup.Villager.values().any { TbwCleanup.cooldown(player, it) > 0 }) registerTimer(player, TbwCleanup.VillagerTimer())
    }
}

class TbwCleanupStartup : StartupListener {
    override fun startup() = TbwCleanup.spawnGroveAxes()
}

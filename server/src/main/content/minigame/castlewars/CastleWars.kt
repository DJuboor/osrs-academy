package content.minigame.castlewars

import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/** Castle Wars ids and places. The arena is the fixed map at 2368..2431 x 3072..3135 (region 9520); the waiting rooms
 *  and tunnels are under it (regions 9620, 9876). Everything here comes from the cache dump and a walk of world 8. */
object CastleWars {
    // Lobby
    const val joinSaradominTeamPortal: Int = Scenery.SARADOMIN_PORTAL_4387
    const val joinZamorakTeamPortal: Int = Scenery.ZAMORAK_PORTAL_4388
    const val joinGuthixTeamPortal: Int = Scenery.GUTHIX_PORTAL_4408
    const val saradominLeaveLobbyPortal: Int = Scenery.PORTAL_4389
    const val zamorakLeaveLobbyPortal: Int = Scenery.PORTAL_4390
    val lobbyBankArea: ZoneBorders = ZoneBorders(2440, 3086, 2444, 3092, 0, true)

    // Arena scenery
    const val cwCastleClimbingRope: Int = Scenery.CLIMBING_ROPE_36312
    const val castleWaterTap: Int = Scenery.TAP_4482
    const val cwSteppingStones: Int = Scenery.STEPPING_STONE_4411
    const val saradominEnergyBarrier = 4469
    const val zamorakEnergyBarrier = 4470
    const val saradominExitPortal = 4406
    const val zamorakExitPortal = 4407
    const val saradominTrapdoor = 4471
    const val zamorakTrapdoor = 4472
    const val saradominStand = 4902          // Saradomin Standard with its flag ("Capture")
    const val zamorakStand = 4903
    const val saradominEmptyStand = 4377     // the stand while the flag is away
    const val zamorakEmptyStand = 4378
    const val saradominDroppedFlag = 4900    // a flag on the ground ("Take")
    const val zamorakDroppedFlag = 4901
    val largeDoorsClosed = intArrayOf(4423, 4424, 4427, 4428)
    val largeDoorsOpen = intArrayOf(4425, 4426, 4429, 4430)
    const val saradominSideDoor = 4465
    const val zamorakSideDoor = 4467
    val sideDoorsOpen = intArrayOf(4466, 4468)
    const val tunnelRocks = 4437            // collapsed: blocks the passage ("Mine")
    const val tunnelRocksWeakened = 4438
    const val caveWall = 4448               // "Collapse" brings the rocks down again
    // academy: the staircases' locs, for climbing from anywhere on the steps (CastleWarsListeners)
    /** The castles' staircases: each is a "Steps" loc at its foot (Climb-up) and a "Staircase" (4415) at its head (Climb-down),
     *  one tile each, with the stair's body between them. */
    val stairFeet = intArrayOf(36480, 36481, 36484, 36495, 36521, 36523, 36532, 36540)
    const val stairHead = 4415
    val catapults = intArrayOf(4381, 4382)
    val catapultsBurning = intArrayOf(4904, 4905)
    val catapultsBroken = intArrayOf(4385, 4386)
    /** The four tunnel mouths where the rocks (4437) sit; a cave wall's Collapse drops them on the nearest one. */
    val rockSites = listOf(Location(2391, 9501, 0), Location(2401, 9494, 0), Location(2409, 9503, 0), Location(2400, 9512, 0))

    // Map of the item table scenery id to the item id they give
    val cwTableItemRewardMap = mapOf(
        Scenery.TABLE_36573 to Items.TOOLKIT_4051,            // Saradomin Toolkit Table
        Scenery.TABLE_36580 to Items.TOOLKIT_4051,            // Zamorak Toolkit Table
        Scenery.TABLE_36574 to Items.ROCK_4043,               // Saradomin Rock Table
        Scenery.TABLE_36581 to Items.ROCK_4043,               // Zamorak Rock Table
        Scenery.TABLE_36575 to Items.BARRICADE_4053,          // Saradomin Barricade Table
        Scenery.TABLE_36582 to Items.BARRICADE_4053,          // Zamorak Barricade Table
        Scenery.TABLE_36576 to Items.CLIMBING_ROPE_4047,      // Saradomin Climbing Rope Table
        Scenery.TABLE_36583 to Items.CLIMBING_ROPE_4047,      // Zamorak Climbing Rope Table
        Scenery.TABLE_36577 to Items.EXPLOSIVE_POTION_4045,   // Saradomin Explosive Potion Table
        Scenery.TABLE_36584 to Items.EXPLOSIVE_POTION_4045,   // Zamorak Explosive Potion Table
        Scenery.TABLE_36578 to Items.BRONZE_PICKAXE_1265,     // Saradomin Pickaxe Table
        Scenery.TABLE_36585 to Items.BRONZE_PICKAXE_1265,     // Zamorak Pickaxe Table
        Scenery.TABLE_36579 to Items.BANDAGES_4049,           // Saradomin Bandages Table
        Scenery.TABLE_36586 to Items.BANDAGES_4049            // Zamorak Bandages Table
    )

    val cwCastleBattlementsMap = mapOf(
        Scenery.BATTLEMENTS_4446 to Scenery.BATTLEMENTS_36313,
        Scenery.BATTLEMENTS_4447 to Scenery.BATTLEMENTS_36314
    )

    // Items
    const val saradominTeamHoodedCloak: Int = Items.HOODED_CLOAK_4041
    const val zamorakTeamHoodedCloak: Int = Items.HOODED_CLOAK_4042
    const val saradominFlag: Int = Items.SARADOMIN_BANNER_4037
    const val zamorakFlag: Int = Items.ZAMORAK_BANNER_4039
    const val cwRock: Int = Items.ROCK_4043
    const val cwExplosivePotion: Int = Items.EXPLOSIVE_POTION_4045
    const val cwClimbingRope: Int = Items.CLIMBING_ROPE_4047
    const val cwBandages: Int = Items.BANDAGES_4049
    const val cwToolkit: Int = Items.TOOLKIT_4051
    const val cwBarricade: Int = Items.BARRICADE_4053
    const val cwTicket: Int = Items.CASTLE_WARS_TICKET_4067
    val pickaxes = intArrayOf(Items.BRONZE_PICKAXE_1265, Items.IRON_PICKAXE_1267, Items.STEEL_PICKAXE_1269, Items.MITHRIL_PICKAXE_1273, Items.ADAMANT_PICKAXE_1271, Items.RUNE_PICKAXE_1275, content.item.DragonPickaxe.ID) // academy: and OSRS's dragon
    // academy: the hooded cloak's hood in the head slot of the worn equipment (the cloak's own model draws it on the player;
    // core Appearance leaves this one undrawn under it): the ticket shop's Castlewars hoods, Saradomin's and Zamorak's
    const val saradominTeamHood: Int = 4513
    const val zamorakTeamHood: Int = 4515
    val teamHoods = intArrayOf(saradominTeamHood, zamorakTeamHood)
    /** Everything the arena hands out; it all goes when you leave. */
    val arenaItems = intArrayOf(saradominTeamHoodedCloak, zamorakTeamHoodedCloak, saradominFlag, zamorakFlag, cwRock,
        cwExplosivePotion, cwClimbingRope, cwBandages, cwToolkit, cwBarricade, Items.BRONZE_PICKAXE_1265)
    // academy: the respawning tinderboxes and buckets go back on leaving (CastleWarsGame.stripArenaItems)
    /** The tinderbox and the buckets (empty or filled at the tap) respawn on the castles' floors; leaving takes those back. */
    val spawnedTools = listOf(intArrayOf(Items.TINDERBOX_590), intArrayOf(Items.BUCKET_OF_WATER_1929, Items.BUCKET_1925), teamHoods) // academy: and the team hood, which is the ticket shop's Castlewars hood
    /** How many of each [spawnedTools] group a player brought in (saved, so a restart mid-game still knows). */
    val broughtAttributes = listOf("/save:castlewars:brought-tinderboxes", "/save:castlewars:brought-buckets", "/save:castlewars:brought-hoods") // academy: hoods

    // NPCs
    const val sheep = NPCs.SHEEP_1529
    const val imp = NPCs.IMP_1531
    const val rabbit = NPCs.RABBIT_1530
    const val burningBarricade = NPCs.BARRICADE_1533
    val barricades = intArrayOf(NPCs.BARRICADE_1532, NPCs.BARRICADE_1533, NPCs.BARRICADE_1534, NPCs.BARRICADE_1535)

    // Strings
    const val saradominName = "Saradomin"
    const val zamorakName = "Zamorak"
    const val guthixName = "Guthix"
    const val portalAttribute = "castlewars_portal"
    const val invFullMessage = "Your inventory is too full to hold any more "

    // Numbers
    const val gameTimeMinutes = 20
    const val gameCooldownMinutes = 5
    const val ropeAliveTicks = 100
    const val maxBarricades = 10
    const val barricadeBurnTicks = 15
    const val catapultBurnTicks = 30
    const val catapultRange = 30
}

/** A side: its colours, flag, castle and rooms. The arena is point-symmetric about (2399.5, 3103.5). */
enum class CastleWarsTeam(
    val teamName: String,
    val cloak: Int,
    val flag: Int,
    val stand: Int,
    val emptyStand: Int,
    val droppedFlag: Int,
    val standLocation: Location,
    val barricade: Int,
    val overlay: Int,
    val flagVarbit: Int,
    val scoreVarbit: Int,
    /** The first of the overlay's five about its castle (cs2 1367, 1368): the large door's health in per cent, the side door unlocked, each of its two tunnels cleared, the catapult destroyed. */
    val castleVarbit: Int,
    /** The tunnel mouths on its side (places in [CastleWars.rockSites]). */
    val mouths: List<Int>,
    val waitingRoom: ZoneBorders,
    val respawnRoom: ZoneBorders,
    /** The castle on every plane: the inside of the outer walls. */
    val castle: ZoneBorders,
    val catapult: Location
) {
    SARADOMIN("Saradomin", CastleWars.saradominTeamHoodedCloak, CastleWars.saradominFlag, CastleWars.saradominStand,
        CastleWars.saradominEmptyStand, CastleWars.saradominDroppedFlag, Location(2429, 3074, 3), NPCs.BARRICADE_1532,
        Components.CASTLEWARS_STATUS_OVERLAY_SARADOMIN_58, 143, 145, 136, listOf(1, 2),
        ZoneBorders(2369, 9481, 2394, 9497, 0, true), ZoneBorders(2423, 3072, 2430, 3080, 1, true),
        ZoneBorders(2414, 3072, 2431, 3089), Location(2413, 3088, 0)),
    ZAMORAK("Zamorak", CastleWars.zamorakTeamHoodedCloak, CastleWars.zamorakFlag, CastleWars.zamorakStand,
        CastleWars.zamorakEmptyStand, CastleWars.zamorakDroppedFlag, Location(2370, 3133, 3), NPCs.BARRICADE_1534,
        Components.CASTLEWARS_STATUS_OVERLAY_ZAMORAK_59, 153, 155, 146, listOf(0, 3),
        ZoneBorders(2407, 9510, 2432, 9534, 0, true), ZoneBorders(2369, 3127, 2376, 3135, 1, true),
        ZoneBorders(2368, 3118, 2385, 3135), Location(2384, 3117, 0));

    val other: CastleWarsTeam get() = if (this == SARADOMIN) ZAMORAK else SARADOMIN
    val hood: Int get() = if (this == SARADOMIN) CastleWars.saradominTeamHood else CastleWars.zamorakTeamHood // academy: the head slot's half of the colours

    companion object {
        fun forName(name: String?) = values().firstOrNull { it.teamName == name }
    }
}

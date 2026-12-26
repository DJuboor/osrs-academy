package content.minigame.barbassault

import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * Barbarian Assault, as it was in 2009: four roles calling to each other through their horns, ten waves of Penance
 * out of the caves beneath the Barbarian Outpost, the Penance Queen on the tenth, and Commander Connad's honour-point
 * rewards. The game is played in the team's own copy of the arena ([BASession]); the lobby's wave rooms form teams
 * ([BALobby]); bots fill any role nobody took (platform.bots.minigames.barbassault.BarbAssaultBots).
 *
 * Sources: the OSRS wiki's Barbarian Assault, Strategies, Gambles, Penance Runner and Penance Healer pages and the
 * Captain Cain and Commander Connad transcripts (archive/online/osrs/), the 530 cache's own interfaces 256 and 484-497
 * for every screen, and the 2009 wiki snapshot for the torso's terms.
 */
object BarbAssault {
    // ---- the four roles and what they call ---------------------------------------------------------------------

    /** What one role tells its partner through the horn. */
    enum class Channel(val labels: Array<String>) {
        /** the attacker tells the collector which eggs to pick up */
        EGG(arrayOf("Red eggs", "Green eggs", "Blue eggs")),
        /** the collector tells the attacker which style the Penance are weak to */
        STYLE(arrayOf("Controlled/Bronze/Wind", "Accurate/Iron/Water", "Aggressive/Steel/Earth", "Defensive/Mithril/Fire")),
        /** the healer tells the defender which bait the runners want */
        BAIT(arrayOf("Tofu", "Worms", "Crackers")),
        /** the defender tells the healer which poisoned food the Penance healers are weak to */
        POISON(arrayOf("Poison tofu", "Poison worms", "Poison meat"));
    }

    /** [calls]: the channel this role announces; [hears]: the one its partner announces to it. Ordinal = save index. */
    enum class Role(val title: String, val overlay: Int, val calls: Channel, val hears: Channel) {
        ATTACKER("Attacker", 485, Channel.EGG, Channel.STYLE),
        DEFENDER("Defender", 487, Channel.POISON, Channel.BAIT),
        COLLECTOR("Collector", 486, Channel.STYLE, Channel.EGG),
        HEALER("Healer", 488, Channel.BAIT, Channel.POISON);

        val partner: Role get() = when (this) { ATTACKER -> COLLECTOR; COLLECTOR -> ATTACKER; DEFENDER -> HEALER; HEALER -> DEFENDER }
    }

    // ---- items ---------------------------------------------------------------------------------------------------
    const val SCROLL = 10512
    const val CRACKERS = 10513
    const val TOFU = 10514
    const val WORMS = 10515
    val ATTACKER_HORNS = intArrayOf(10516, 10517, 10518, 10519, 10520)
    val COLLECTION_BAGS = intArrayOf(10521, 10522, 10523, 10524, 10525)
    val HEALER_HORNS = intArrayOf(10526, 10527, 10528, 10529, 10530)
    const val GREEN_EGG = 10531
    const val RED_EGG = 10532
    const val BLUE_EGG = 10533
    const val YELLOW_EGG = 10534
    const val POISONED_EGG = 10535
    const val SPIKED_EGG = 10536
    const val OMEGA_EGG = 10537
    const val DEFENDER_HORN = 10538
    const val POISON_TOFU = 10539
    const val POISON_WORMS = 10540
    const val POISON_MEAT = 10541
    val VIALS = intArrayOf(10546, 10545, 10544, 10543, 10542) // empty, (1) .. (4)
    const val COLLECTOR_HORN = 10560
    const val SPIKES = 10561
    const val QUEEN_HELP_BOOK = 10562
    const val LOGS = 1511
    const val HAMMER = 2347
    /** What the defender repairs with. */
    val MATERIALS = intArrayOf(LOGS, HAMMER)

    /** Bait in the order the channel names it: tofu, worms, crackers. */
    val BAIT = intArrayOf(TOFU, WORMS, CRACKERS)
    val POISON_FOOD = intArrayOf(POISON_TOFU, POISON_WORMS, POISON_MEAT)
    /** Eggs in the channel's order: red, green, blue. */
    val EGGS = intArrayOf(RED_EGG, GREEN_EGG, BLUE_EGG)
    /** The attacker item machine's arrows and runes, by style: bronze/wind, iron/water, steel/earth, mithril/fire. */
    val ARROWS = intArrayOf(882, 884, 886, 888)
    val ELEMENT_RUNES = intArrayOf(556, 555, 557, 554)
    val CATALYSTS = intArrayOf(558, 562, 560, 565) // mind, chaos, death, blood
    /** The ordinary things the arena lends: they stay behind, less what a player brought. */
    val SUPPLIES = (MATERIALS + ARROWS + ELEMENT_RUNES + CATALYSTS).toList()

    /** How many of [id] [p] has on them: carried, worn as ammunition or in the rune pouch. */
    fun held(p: Player, id: Int) = amountInInventory(p, id) + (p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.takeIf { it.id == id }?.amount ?: 0) +
        content.skill.slayer.SlayerRewards.of(p).pouch.amount(id)

    /** Everything the arena hands out and takes back when a player leaves it. */
    val GAME_ITEMS: IntArray = (intArrayOf(SCROLL, CRACKERS, TOFU, WORMS, GREEN_EGG, RED_EGG, BLUE_EGG, YELLOW_EGG, POISONED_EGG,
        SPIKED_EGG, OMEGA_EGG, DEFENDER_HORN, POISON_TOFU, POISON_WORMS, POISON_MEAT, COLLECTOR_HORN, SPIKES)
        + ATTACKER_HORNS + COLLECTION_BAGS + HEALER_HORNS + VIALS)

    fun horn(role: Role, level: Int): Int = when (role) {
        Role.ATTACKER -> ATTACKER_HORNS[level - 1]
        Role.HEALER -> HEALER_HORNS[level - 1]
        Role.COLLECTOR -> COLLECTOR_HORN
        Role.DEFENDER -> DEFENDER_HORN
    }

    fun hornOf(player: Player): Int? =
        (ATTACKER_HORNS + HEALER_HORNS + intArrayOf(COLLECTOR_HORN, DEFENDER_HORN)).firstOrNull { inInventory(player, it) }

    // ---- objects and npcs ----------------------------------------------------------------------------------------
    const val EGG_LAUNCHER = 20133
    const val BLACKBOARD = 20134
    val RUNNER_TRAPS = intArrayOf(20135, 20230, 20231) // 2 charges, 1, broken
    const val SCROLL_TABLE = 20149
    const val HEALER_SPRING = 20150
    val STATUES = intArrayOf(20164, 20165, 20166, 20167, 20168)
    const val WAVE_LADDER = 20193
    const val ARENA_LADDER = 20194
    val ROOM_DOORS = (20199..20209).toList().toIntArray()
    const val OUTPOST_LADDER = 20226
    const val LOBBY_LADDER = 20227
    const val INFORMATION_SCROLL = 20229
    val LAVA_CRATERS = intArrayOf(20232, 20234)
    val POISON_CRATERS = intArrayOf(20233, 20235)
    val PENANCE_CAVES = intArrayOf(20237, 20238, 20239) // open, blocked, broken barricade
    const val ATTACKER_MACHINE = 20241
    const val DEFENDER_MACHINE = 20242
    const val HEALER_MACHINE = 20243
    const val HORN_OF_GLORY = 20247
    const val MUSHROOM = 20250
    val EGG_HOPPERS = intArrayOf(20264, 20265, 20266) // empty, half full, full: the arena's 20267 shows one by HOPPER_VARBIT
    const val HOPPER_VARBIT = 3268
    const val EGG_BLAST = 20246 // a red egg's explosion, 3 by 3

    const val EGG_CANNON = 5028 // the launcher's cannon: a creature, so that it can turn
    const val CONNAD = 5029
    const val CAIN = 5030
    val PRIVATES = intArrayOf(5031, 5032, 5033, 5034)
    val FIGHTERS = intArrayOf(5044, 5045, 5213, 5214, 5215, 5216, 5217, 5218, 5219)
    val RUNNERS = intArrayOf(5220, 5221, 5222, 5223, 5224, 5225, 5226, 5227, 5228)
    val RANGERS = intArrayOf(5229, 5230, 5231, 5232, 5233, 5234, 5235, 5236, 5237)
    val HEALERS = intArrayOf(5238, 5239, 5240, 5241, 5242, 5243, 5244, 5245, 5246)
    const val QUEEN = 5247
    const val QUEEN_SPAWN = 5248

    // ---- places ----------------------------------------------------------------------------------------------------
    /** Beside the outpost's ladder down, by Captain Cain. */
    val OUTPOST = Location(2534, 3573, 0)
    /** The foot of the lobby's ladder up. */
    val LOBBY = Location(2593, 5262, 0)
    /** Each wave room's ladder down to the arena, wave 1 first. */
    val ROOM_LADDERS = arrayOf(Location(2582, 5292, 0), Location(2590, 5292, 0), Location(2601, 5292, 0), Location(2609, 5292, 0),
        Location(2582, 5282, 0), Location(2590, 5282, 0), Location(2601, 5282, 0), Location(2609, 5282, 0),
        Location(2582, 5272, 0), Location(2590, 5272, 0))

    /** Each wave room's door, on the north edge of the room's top row (the map's walls), wave 1 first. */
    val ROOM_DOOR_TILES = arrayOf(Location(2579, 5298, 0), Location(2587, 5298, 0), Location(2599, 5298, 0), Location(2607, 5298, 0),
        Location(2579, 5288, 0), Location(2587, 5288, 0), Location(2599, 5288, 0), Location(2607, 5288, 0),
        Location(2579, 5278, 0), Location(2587, 5278, 0))

    /** Where a team waits for its wave: beside its room's ladder. */
    fun roomSpot(wave: Int): Location = ROOM_LADDERS[wave - 1].transform(1, 0, 0)

    /** The wave room [loc] is in, or 0: inside the room's walls, eight tiles square, the door's row its top. */
    fun roomAt(loc: Location): Int {
        for (i in ROOM_LADDERS.indices) {
            val l = ROOM_LADDERS[i]
            if (loc.z == 0 && loc.x in l.x - 6..l.x + 1 && loc.y in l.y - 1..l.y + 6) return i + 1
        }
        return 0
    }

    /** The arrow room, where a team is made for whoever signs up: [lobbyRoom]'s number for it. */
    const val ARROW_ROOM = 11

    /** The room of the lobby [loc] is in: a wave's (1 to 10), the arrow room, or 0 for the corridors and anywhere else. */
    fun lobbyRoom(loc: Location): Int = roomAt(loc).takeIf { it > 0 } ?: if (loc.z == 0 && loc.x in 2595..2610 && loc.y in 5271..5278) ARROW_ROOM else 0

    // ---- the player's record ----------------------------------------------------------------------------------------
    const val POINT_CAP = 5000
    /** Honour points a level costs, to reach level 2, 3, 4, 5. */
    val LEVEL_COST = intArrayOf(0, 0, 200, 300, 400, 500)

    fun points(p: Player, role: Role): Int = getAttribute(p, "/save:ba:pts:${role.ordinal}", 0)
    fun setPoints(p: Player, role: Role, n: Int) = setAttribute(p, "/save:ba:pts:${role.ordinal}", n.coerceIn(0, POINT_CAP))
    fun addPoints(p: Player, role: Role, n: Int) = setPoints(p, role, points(p, role) + n)
    fun level(p: Player, role: Role): Int = getAttribute(p, "/save:ba:lvl:${role.ordinal}", 1)
    fun setLevel(p: Player, role: Role, n: Int) = setAttribute(p, "/save:ba:lvl:${role.ordinal}", n.coerceIn(1, 5))
    /** The wave the player is on: the highest wave room they may enter. */
    fun wave(p: Player): Int = getAttribute(p, "/save:ba:wave", 1)
    fun setWave(p: Player, n: Int) = setAttribute(p, "/save:ba:wave", n.coerceIn(1, 10))
    /** 0 never spoke to Cain, 1 spoke (Connad will talk), 2 tutorial done or skipped. */
    fun tutorial(p: Player): Int = getAttribute(p, "/save:ba:tutorial", 0)
    fun setTutorial(p: Player, n: Int) { if (n > tutorial(p)) setAttribute(p, "/save:ba:tutorial", n) }
    fun queenKills(p: Player): Int = getAttribute(p, "/save:ba:queen", 0)
    fun addQueenKill(p: Player) = setAttribute(p, "/save:ba:queen", queenKills(p) + 1)
    fun gambles(p: Player, tier: Int): Int = getAttribute(p, "/save:ba:gamble:$tier", 0)
    fun addGamble(p: Player, tier: Int) = setAttribute(p, "/save:ba:gamble:$tier", gambles(p, tier) + 1)

    /** Role-level effects (OSRS wiki's table, as the 530 reward screen states them). */
    fun attackBonus(level: Int) = level
    fun bagSize(level: Int) = intArrayOf(0, 2, 4, 6, 7, 8)[level]
    fun lureRange(level: Int) = if (level >= 2) 5 else 4
    fun vialHeal(level: Int) = intArrayOf(0, 10, 15, 20, 25, 35)[level]

    // ---- what may go down -----------------------------------------------------------------------------------------
    /**
     * Captain Cain's rules for what may be taken into the arena, his own words for each; null when the player may go.
     * Food, runes, arrows, logs and a follower stay above: the arena hands out its own.
     */
    fun forbidden(p: Player): String? {
        val inv = p.inventory.toArray().filterNotNull()
        if (inv.any { it.definition.hasAction("eat") || it.definition.hasAction("drink") && !it.name.contains("vial", true) })
            return "You can't enter the game with any food; the Healer will cure you."
        if (inv.any { it.name.endsWith(" rune") }) return "You can't enter the game with any runes - there are free ones in there."
        val ammo = p.equipment.get(EquipmentContainer.SLOT_ARROWS)
        if (inv.any { it.name.contains("arrow", true) && !it.name.contains("shaft", true) } || ammo != null && ammo.name.contains("arrow", true))
            return "You can't take arrows into a game - there are free ones in there."
        if (p.familiarManager.hasFamiliar()) return "The barbarians don't want you to take your follower in."
        if (inv.any { it.name.endsWith("logs", true) || it.name == "Logs" }) return "You can't take your own logs with you - you have to use the ones the barbarians provide."
        if (inv.any { it.name.startsWith("Cannon ") }) return "The barbarians don't want you using artillery down there."
        if (inv.any { it.name.startsWith("Saradomin brew") }) return "The barbarians don't want you using Saradomin brews down there. You will have to restore your health as they intend."
        return null
    }

    /**
     * Takes back what the arena gave: its own items, and of arrows, runes, logs and hammers only as many as it
     * handed this player ([given]), never one the player brought.
     */
    fun strip(p: Player, given: Map<Int, Int>) {
        for (id in GAME_ITEMS) {
            val n = amountInInventory(p, id)
            if (n > 0) removeItem(p, Item(id, n), Container.INVENTORY)
        }
        for ((id, count) in given) {
            var left = count
            val ammo = p.equipment.get(EquipmentContainer.SLOT_ARROWS)
            if (ammo != null && ammo.id == id) {
                val take = minOf(left, ammo.amount)
                p.equipment.remove(Item(id, take)); left -= take
            }
            val held = amountInInventory(p, id)
            if (left > 0 && held > 0) removeItem(p, Item(id, minOf(left, held)), Container.INVENTORY)
        }
    }
}

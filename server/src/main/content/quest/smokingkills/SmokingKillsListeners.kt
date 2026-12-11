package content.quest.smokingkills

import content.data.Quests
import content.skill.slayer.SlayerEquipmentFlags
import content.quest.smokingkills.SmokingKills.Companion.ALI_CAT
import content.quest.smokingkills.SmokingKills.Companion.ATTR_BOSSES
import content.quest.smokingkills.SmokingKills.Companion.ATTR_LEVER_EAST
import content.quest.smokingkills.SmokingKills.Companion.ATTR_LEVER_WEST
import content.quest.smokingkills.SmokingKills.Companion.BANSHEE_VOICE
import content.quest.smokingkills.SmokingKills.Companion.CATSPEAK_AMULET
import content.quest.smokingkills.SmokingKills.Companion.COMPLETE
import content.quest.smokingkills.SmokingKills.Companion.EARMUFFS
import content.quest.smokingkills.SmokingKills.Companion.FACE_MASK
import content.quest.smokingkills.SmokingKills.Companion.FIND_CATOLAX
import content.quest.smokingkills.SmokingKills.Companion.IN_DUNGEON
import content.quest.smokingkills.SmokingKills.Companion.IN_TOMB
import content.quest.smokingkills.SmokingKills.Companion.LEARNED
import content.quest.smokingkills.SmokingKills.Companion.MAGIC_PATH_KEY
import content.quest.smokingkills.SmokingKills.Companion.MASKED_EARMUFFS
import content.quest.smokingkills.SmokingKills.Companion.MISTRESS
import content.quest.smokingkills.SmokingKills.Companion.MISTRESS_DEAD
import content.quest.smokingkills.SmokingKills.Companion.RANGED_PATH_KEY
import content.quest.smokingkills.SmokingKills.Companion.STARTED
import content.quest.smokingkills.SmokingKills.Companion.STEEL_PICKAXE
import content.quest.smokingkills.SmokingKills.Companion.VB_PICKAXE
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/** The four caves of the lower level: the guardian, its Slayer level, the barrier's two sides and where the guardian stands. */
enum class Cave(val boss: Int, val bossName: String, val slayer: Int, val outside: Location, val inside: Location, val lair: Location, val frem: Location) {
    CRAWLER(7798, "monstrous cave crawler", 10, Location(3319, 4370, 0), Location(3319, 4372, 0), Location(3313, 4384, 0), Location(2791, 9997, 0)),
    BASILISK(7799, "basilisk boss", 40, Location(3315, 4335, 0), Location(3315, 4333, 0), Location(3306, 4322, 0), Location(2742, 10010, 0)),
    TUROTH(7800, "mightiest turoth", 55, Location(3275, 4335, 0), Location(3275, 4333, 0), Location(3280, 4322, 0), Location(2723, 10004, 0)),
    KURASK(7797, "kurask overlord", 70, Location(3277, 4371, 0), Location(3277, 4373, 0), Location(3276, 4384, 0), Location(2698, 9999, 0));

    fun dead(player: Player) = getAttribute(player, ATTR_BOSSES, 0) and (1 shl ordinal) != 0

    companion object {
        /** The lower level is in the map twice: the caves 192 tiles west are where the guardians are fought. */
        const val ARENA_DX = -192
        fun nearest(loc: Location): Cave {
            val x = if (loc.x < 3200) loc.x - ARENA_DX else loc.x
            return values().minByOrNull { Location(x, loc.y, 0).getDistance(it.outside) }!!
        }
    }
}

class SmokingKillsListeners : InteractionListener, core.api.StartupListener {

    companion object {
        const val SUMONA = 7780
        const val JESMONA = 7781
        const val CATOLAX = 7782
        const val CATOLAX_DUNGEON = 7783
        const val ALI_CAT_SPOT = 7784
        const val ALI_CAT_NPC = 7785
        const val CUTSCENE_CAT = 7809
        const val MIGHTY_BANSHEE = 7786
        const val MISTRESS_NPC = 7793
        const val ASSASSIN = 7795
        const val ASSASSIN_IDLE = 7796
        const val MUMMY_WEST = 7807
        const val MUMMY_EAST = 7808

        const val WELL = 31359
        const val BUCKET_ROPE = 31316
        const val DARK_STAIRS = 31390
        const val WAVERING_BARRIER = 31314
        const val BARRIER = 31435
        const val BARRIER_LOWER = 31436
        const val STAIRS_DOWN = 31412
        const val STAIRS_UP = 31417
        const val PORTAL = 31363
        const val SEALED_DOOR = 28376
        const val TOMB_EXIT = 31319
        val PICKAXE_TOMB = intArrayOf(31327, 31326, 31325)
        val HOLEY_WALLS = intArrayOf(31331, 31332)
        val BROKEN_DOORS = intArrayOf(31335, 31336, 31337, 31338, 31339)
        const val DOOR = 31340
        val LEVERS = intArrayOf(31357, 31358)
        const val FLOOR = 31350
        const val STICKS = 31306
        const val ODD_MARKINGS = 31351
        const val TRAP_WALL = 31328

        val PICKAXES = intArrayOf(1265, 1267, 1269, 1271, 1273, 1275, 15259)
        val ULLEK_DOOR = Location(3404, 2839, 1)
        val OUTSIDE_TOMB = Location(3405, 2839, 1)
        val INSIDE_TOMB = Location(3487, 9237, 0)
        val WELL_TOP = Location(3358, 2970, 0)
        val WELL_BOTTOM = Location(3359, 9354, 0)
        val SMOKE_DUNGEON = Location(3318, 9355, 0)
        val MISTRESS_TILE = Location(3358, 9435, 0)
        val JESMONA_TILE = Location(3358, 9440, 0)
        val ASSASSIN_TILES = arrayOf(Location(3350, 9434, 0), Location(3350, 9435, 0), Location(3367, 9434, 0), Location(3367, 9435, 0))
        val MISTRESS_ROOM = ZoneBorders(3349, 9429, 3367, 9443)

        const val ATTR_OWNER = "smokingkills:owner"
        const val ATTR_FIGHT = "smokingkills:fight"
        const val ATTR_HOLE = "/save:smokingkills:walls-open"
        const val ATTR_DOOR_HITS = "smokingkills:door-hits"
        const val ATTR_MECHANISM = "smokingkills:mechanism"
        const val ATTR_KILLS_WEST = "smokingkills:kills-west"
        const val ATTR_KILLS_EAST = "smokingkills:kills-east"
        const val ATTR_MUMMY = "smokingkills:mummy"
        const val ATTR_BOSS = "smokingkills:boss"

        /** Full access to what the quest opens: done. */
        fun unlocked(player: Player) = hasRequirement(player, Quests.SMOKING_KILLS, false)

        fun slayerDialogue(player: Player, npc: NPC) {
            closeDialogue(player)
            player.dialogueInterpreter.open(SUMONA, npc)
        }

        private fun cleanup(player: Player, attr: String) {
            getAttribute<List<NPC>?>(player, attr, null)?.forEach { if (it.isActive) it.clear() }
            removeAttribute(player, attr)
        }

        fun spawn(player: Player, id: Int, tile: Location, attack: Boolean, walks: Boolean = attack): NPC {
            val npc = NPC.create(id, tile)
            npc.setRespawn(false)
            npc.setWalks(walks)
            npc.isNeverWalks = !walks
            setAttribute(npc, ATTR_OWNER, player.name)
            npc.init()
            if (attack) npc.attack(player)
            return npc
        }

        /** The Banshee Mistress in the middle, four assassins in the alcoves and "Jesmona" by her tome: one set per player. */
        fun startFight(player: Player) {
            cleanup(player, ATTR_FIGHT)
            val all = ArrayList<NPC>()
            all.add(spawn(player, JESMONA, JESMONA_TILE, false))
            ASSASSIN_TILES.forEach { all.add(spawn(player, ASSASSIN_IDLE, it, false)) }
            val mistress = spawn(player, MISTRESS_NPC, MISTRESS_TILE, true)
            sendChat(mistress, "Eeeeeeeeeeeeaaaaaaaah!")
            all.add(mistress)
            setAttribute(player, ATTR_FIGHT, all)
        }

        fun fightNpcs(player: Player): List<NPC> = getAttribute<List<NPC>?>(player, ATTR_FIGHT, null) ?: emptyList()

        /** The mistress is dead: "Jesmona" burns two of her assassins and her tome, and leaves; Catolax explains. */
        fun victory(player: Player) {
            SmokingKills.setStage(player, MISTRESS_DEAD)
            val jesmona = fightNpcs(player).firstOrNull { it.id == JESMONA && it.isActive } ?: NPC(JESMONA, JESMONA_TILE)
            lock(player, 4)
            DialogueLabeller.open(player, VictoryScene(), jesmona)
        }

        fun endFight(player: Player) = cleanup(player, ATTR_FIGHT)

        /** Across a barrier of the lower level into a guardian's cave: its own copy while the guardian lives. */
        fun enterCave(player: Player, cave: Cave) {
            if (cave.dead(player)) {
                teleport(player, cave.inside)
                sendMessage(player, "You pass through the mystic barrier, which feels odd.")
                return
            }
            if (getStatLevel(player, Skills.SLAYER) < cave.slayer) {
                sendMessage(player, "You need a Slayer level of ${cave.slayer} to face the guardian beyond this barrier.")
                return
            }
            cleanup(player, ATTR_BOSS)
            teleport(player, cave.inside.transform(Cave.ARENA_DX, 0, 0))
            sendMessage(player, "You pass through the mystic barrier, which feels odd.")
            val boss = spawn(player, cave.boss, cave.lair.transform(Cave.ARENA_DX, 0, 0), true)
            setAttribute(player, ATTR_BOSS, arrayListOf(boss))
            sendMessage(player, "The ${cave.bossName} guards these caves!")
        }

        fun leaveArena(player: Player, cave: Cave) {
            cleanup(player, ATTR_BOSS)
            teleport(player, if (cave.dead(player)) cave.inside else cave.outside)
            sendMessage(player, "You pass through the mystic barrier, which feels odd.")
        }

        /** Trap corridors of the tomb. Each is a strip of tiles and the thing that makes it safe. */
        fun wallTrap(to: Location): Int = when {
            to.y in 9243..9244 && to.x in 3475..3476 -> 0
            to.y in 9249..9250 && to.x in 3472..3473 -> 1
            to.y in 9243..9244 && to.x in 3499..3500 -> 2
            to.y in 9249..9250 && to.x in 3502..3503 -> 3
            else -> -1
        }
        /** The middle path: 0 the southern plates and sticks (the west lever), 1 the northern (the east lever), -1 neither. */
        fun floorTrap(to: Location): Int = when {
            to.x !in 3487..3488 || to.z != 0 -> -1
            to.y in 9244..9247 -> 0
            to.y in 9251..9254 -> 1
            else -> -1
        }
        fun floorDisarmed(player: Player, trap: Int) = getAttribute(player, if (trap == 0) ATTR_LEVER_WEST else ATTR_LEVER_EAST, false)
    }

    override fun startup() {
        val smoke = SmokyDungeonZone()
        registerMapZone(smoke, ZoneBorders(3345, 9345, 3382, 9446))
        registerMapZone(smoke, ZoneBorders(3264, 4288, 3327, 4415))
        registerMapZone(smoke, ZoneBorders(3072, 4288, 3135, 4415))
        registerMapZone(CatolaxTombZone(), ZoneBorders(3462, 9230, 3510, 9266))
    }

    override fun defineListeners() {
        // ---- Pollnivneach ----
        on(SUMONA, IntType.NPC, "talk-to") { player, node ->
            val done = SmokingKills.stage(player) >= COMPLETE
            val master = content.skill.slayer.Master.SUMONA.hasRequirements(player)
            when {
                done && master -> DialogueLabeller.open(player, SumonaMasterDialogue(), node as NPC)
                done -> player.dialogueInterpreter.open(SUMONA, node as NPC)
                else -> DialogueLabeller.open(player, SumonaQuestDialogue(), node as NPC)
            }
            return@on true
        }
        on(SUMONA, IntType.NPC, "trade") { player, node ->
            if (SmokingKills.stage(player) >= COMPLETE) openNpcShop(player, SUMONA)
            else sendNPCDialogue(player, SUMONA, "We have matters to discuss before I sell anything to you.")
            return@on true
        }
        on(intArrayOf(ALI_CAT_SPOT, ALI_CAT_NPC), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, AliCatDialogue(), NPC(ALI_CAT_NPC, node.location))
            return@on true
        }
        on(WELL, IntType.SCENERY, "climb-down") { player, _ ->
            val stage = SmokingKills.stage(player)
            when {
                stage == STARTED -> AliCatScene(player).start()
                stage >= IN_DUNGEON -> descend(player)
                stage == LEARNED && SmokingKills.protectedHead(player) -> {
                    SmokingKills.setStage(player, IN_DUNGEON)
                    descend(player)
                }
                stage == LEARNED -> sendMessage(player, "You haven't followed Ali Cat's advice yet. It's best not to court death by entering the well.")
                stage == 0 -> sendMessage(player, "You have no reason to climb down the well. Perhaps someone in town knows more about it.")
                else -> sendMessage(player, "You haven't followed Ali Cat's advice yet. It's best not to court death by entering the well.")
            }
            return@on true
        }
        on(BUCKET_ROPE, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, WELL_TOP)
            sendMessage(player, "You nimbly climb up the bucket rope, emerging into Pollnivneach's bustling square.")
            return@on true
        }

        // ---- masked earmuffs ----
        onUseWith(IntType.ITEM, EARMUFFS, FACE_MASK) { player, used, with ->
            if (SmokingKills.stage(player) < LEARNED) {
                sendMessage(player, "You have no idea how these could be combined.")
                return@onUseWith true
            }
            if (getStatLevel(player, Skills.CRAFTING) < 25) {
                sendMessage(player, "You need a Crafting level of 25 to combine these.")
                return@onUseWith true
            }
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, MASKED_EARMUFFS)
                sendItemDialogue(player, MASKED_EARMUFFS, "You combine the earmuffs and the face mask into masked earmuffs.")
            }
            return@onUseWith true
        }
        on(MASKED_EARMUFFS, IntType.ITEM, "disassemble") { player, node ->
            if (freeSlots(player) < 1) {
                sendMessage(player, "You don't have enough inventory space to do that.")
                return@on true
            }
            if (removeItem(player, node.asItem())) {
                addItem(player, EARMUFFS)
                addItem(player, FACE_MASK)
                sendMessage(player, "You separate the earmuffs from the face mask.")
            }
            return@on true
        }

        // ---- the ruins of Ullek and Catolax's tomb ----
        on(SEALED_DOOR, IntType.SCENERY, "search") { player, node ->
            if (node.location != ULLEK_DOOR || SmokingKills.stage(player) < FIND_CATOLAX) {
                sendMessage(player, "This tomb's seal is of superior quality. You can't open it.")
                return@on true
            }
            SmokingKills.setStage(player, IN_TOMB)
            teleport(player, INSIDE_TOMB)
            sendMessage(player, "You find the secret latch and enter the ancient tomb of which the cat told you.")
            if (!SmokingKills.hasCat(player)) sendDialogue(player, "You hear a mewing from your bag. Your cat seems to be attracting your attention.")
            return@on true
        }
        on(TOMB_EXIT, IntType.SCENERY, "leave through") { player, _ ->
            teleport(player, OUTSIDE_TOMB)
            sendMessage(player, "You leave the tomb and emerge, blinking, into the desert sun.")
            return@on true
        }
        on(PICKAXE_TOMB, IntType.SCENERY, "search") { player, _ ->
            if (getVarbit(player, VB_PICKAXE) == 1 && (inInventory(player, STEEL_PICKAXE) || inEquipment(player, STEEL_PICKAXE))) {
                sendDialogue(player, "You rummage inside the hole in the wall but find nothing remotely interesting.")
            } else if (freeSlots(player) < 1) {
                sendMessage(player, "You don't have enough inventory space to take what is in the tomb.")
            } else {
                setVarbit(player, VB_PICKAXE, 1, true)
                addItem(player, STEEL_PICKAXE)
                sendItemDialogue(player, STEEL_PICKAXE, "You wrench the pickaxe from its position in the tomb, but discover no more loot.")
            }
            return@on true
        }
        on(HOLEY_WALLS, IntType.SCENERY, "search") { player, node ->
            val west = node.location.x < 3487
            if (getAttribute(player, ATTR_HOLE, false)) {
                // the broken wall is this player's alone, so the way through is the search itself
                val inside = player.location.x in 3482..3493
                teleport(player, when {
                    west && inside -> Location(3478, 9238, 0)
                    west -> Location(3482, 9238, 0)
                    inside -> Location(3497, 9239, 0)
                    else -> Location(3493, 9239, 0)
                })
                sendMessage(player, "There's no clue about how your cat opened the door. You step through the broken wall.")
            } else if (!SmokingKills.hasCat(player)) {
                sendDialogue(player, "Although the hole looks interesting, it is far too small for you to open. A cat could fit in there, however.")
            } else {
                openDialogue(player, CatAtTheHole(inEquipment(player, CATSPEAK_AMULET)))
            }
            return@on true
        }
        on(BROKEN_DOORS, IntType.SCENERY, "destroy") { player, node ->
            val door = node as Scenery
            if (door.id == 31339) {
                sendMessage(player, "There is nothing left here but fragments of stone.")
                return@on true
            }
            if (PICKAXES.none { inInventory(player, it) || inEquipment(player, it) }) {
                sendMessage(player, "You need a pickaxe to break down this door.")
                return@on true
            }
            lock(player, 3)
            val hits = door.id - 31335
            animate(player, if (hits < 2) 625 else 423)
            sendMessage(player, when (hits) {
                0 -> "You swing at the damaged door mightily with your pickaxe, removing a chunk."
                1 -> "The already-damaged door is cracked further as you smite it."
                2 -> "You kick the door and break off another chunk."
                else -> "Your swift footwork clears the last of the rubble."
            })
            // each blow shows the next of the cache's four states; the rubble stays open for a while, then the door is whole
            replaceScenery(door, door.id + 1, if (door.id + 1 == 31339) 200 else 100)
            return@on true
        }
        on(DOOR, IntType.SCENERY, "open") { player, node ->
            val loc = node.location
            val key = when {
                loc.x == 3477 && loc.y == 9260 -> RANGED_PATH_KEY
                loc.x == 3498 && loc.y == 9259 -> MAGIC_PATH_KEY
                else -> 0
            }
            if (key != 0 && !inInventory(player, key)) {
                sendMessage(player, "The door is locked.")
                return@on true
            }
            if (key == RANGED_PATH_KEY) sendMessage(player, "The door unlocks as you insert the skull-design key.")
            if (key == MAGIC_PATH_KEY) sendMessage(player, "The door unlocks as you insert the key.")
            handleAutowalkDoor(player, node as Scenery)
            return@on true
        }
        on(LEVERS, IntType.SCENERY, "pull") { player, node ->
            val attr = if (node.location.x < 3487) ATTR_LEVER_WEST else ATTR_LEVER_EAST
            if (getAttribute(player, attr, false)) {
                sendDialogue(player, "This lever has already been pulled.")
                return@on true
            }
            animate(player, 2140)
            animateScenery(node as Scenery, 9386)
            setAttribute(player, attr, true)
            sendDialogue(player, "Hidden mechanisms rumble as you pull the lever.")
            return@on true
        }
        on(FLOOR, IntType.SCENERY, "search") { player, node ->
            val trap = floorTrap(node.location)
            if (trap >= 0 && floorDisarmed(player, trap)) sendDialogue(player, "It would appear that you have disarmed this trap by pulling the lever.")
            else openDialogue(player, TrapSearch("There are small holes in the floor. It's a trap!", "Try to avoid it.",
                "You attempt to evade the trap but it is impossible. It must be controlled elsewhere.", true))
            return@on true
        }
        on(ODD_MARKINGS, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, TrapSearch("There are small holes in the wall. It's a trap!", "Try to disarm it, using your Thieving skill.",
                "You attempt to disable the trap, but it must be controlled from elsewhere.", false))
            return@on true
        }
        on(TRAP_WALL, IntType.SCENERY, "search") { player, node ->
            val loc = node.location
            val trap = when {
                loc.x == 3474 -> 0
                loc.x == 3471 -> 1
                loc.x == 3501 -> 2
                else -> 3
            }
            // the mechanism holds the darts back for a short while: thirty ticks to get past
            setAttribute(player, ATTR_MECHANISM + trap, GameWorld.ticks + 30)
            sendMessage(player, "With a subtle grinding sound, a hidden mechanism operates just ahead of you. You'd best make your move now.")
            return@on true
        }
        on(STICKS, IntType.SCENERY, "pass") { player, node ->
            val trap = floorTrap(node.location)
            if (trap < 0 || !floorDisarmed(player, trap)) {
                sendDialogue(player, "Try as you might, you find no way of disarming this trap from here.")
                return@on true
            }
            val north = player.location.y <= node.location.y
            player.walkingQueue.reset()
            player.walkingQueue.addPath(player.location.x, node.location.y + if (north) 1 else -1)
            sendMessage(player, "It looks like you have disarmed these traps with the lever. Phew!")
            return@on true
        }
        on(intArrayOf(CATOLAX, CATOLAX_DUNGEON), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CatolaxDialogue(), NPC(CATOLAX, node.location))
            return@on true
        }

        // ---- below the well ----
        on(DARK_STAIRS, IntType.SCENERY, "enter") { player, _ ->
            openDialogue(player, DarkStairs())
            return@on true
        }
        on(WAVERING_BARRIER, IntType.SCENERY, "pass") { player, _ ->
            passWavering(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, BANSHEE_VOICE, WAVERING_BARRIER) { player, _, _ ->
            passWavering(player)
            return@onUseWith true
        }
        on(BARRIER, IntType.SCENERY, "pass") { player, node ->
            val loc = node.location
            if (loc.y < 5000) {
                leaveArena(player, Cave.nearest(loc))
                return@on true
            }
            if (!unlocked(player)) {
                sendMessage(player, "The barrier is impervious. Sumona said the way beyond would open once her sister was safe.")
                return@on true
            }
            val west = player.location.x < loc.x
            teleport(player, Location(if (west) loc.x + 1 else loc.x - 1, loc.y + 1, 0))
            sendMessage(player, "You pass through the mystic barrier, which feels odd.")
            return@on true
        }
        on(BARRIER_LOWER, IntType.SCENERY, "pass") { player, node ->
            val cave = Cave.nearest(node.location)
            // inside is the side away from the stairs: north of the two northern barriers, south of the two southern
            val inside = if (cave.inside.y > cave.outside.y) player.location.y > node.location.y else player.location.y < node.location.y
            if (inside) {
                teleport(player, cave.outside)
                sendMessage(player, "You pass through the mystic barrier, which feels odd.")
            } else enterCave(player, cave)
            return@on true
        }
        on(STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, node ->
            val loc = node.location
            teleport(player, when {
                loc.x < 3358 && loc.y < 9400 -> Location(3272, 4342, 0)
                loc.y < 9400 -> Location(3319, 4342, 0)
                loc.x < 3358 -> Location(3278, 4370, 0)
                else -> Location(3318, 4367, 0)
            })
            return@on true
        }
        on(STAIRS_UP, IntType.SCENERY, "climb-up") { player, node ->
            val loc = node.location
            val west = (if (loc.x < 3200) loc.x - Cave.ARENA_DX else loc.x) < 3300
            teleport(player, when {
                west && loc.y < 4350 -> Location(3339, 9367, 0)
                loc.y < 4350 -> Location(3378, 9366, 0)
                west -> Location(3341, 9425, 0)
                else -> Location(3375, 9425, 0)
            })
            return@on true
        }
        on(PORTAL, IntType.SCENERY, "enter") { player, node ->
            val cave = Cave.nearest(node.location)
            cleanup(player, ATTR_BOSS)
            teleport(player, cave.frem)
            sendMessage(player, "The markings pulse and you find yourself in the Fremennik Slayer Dungeon.")
            return@on true
        }
    }

    private fun descend(player: Player) {
        teleport(player, WELL_BOTTOM)
        sendMessage(player, "You descend into the somewhat smoky depths of the well, to the accompaniment of eery wails.")
    }

    private fun passWavering(player: Player) {
        val stage = SmokingKills.stage(player)
        val inside = player.location.y > 9428
        val x = player.location.x.coerceIn(3356, 3361)
        when {
            inside -> {
                endFight(player)
                teleport(player, Location(x, 9427, 0))
                sendMessage(player, "You pass through the mystic barrier, which feels odd.")
            }
            stage >= MISTRESS_DEAD || (stage < IN_DUNGEON && unlocked(player)) -> {
                teleport(player, Location(x, 9429, 0))
                sendMessage(player, "You pass through the mystic barrier, which feels odd.")
            }
            stage == MISTRESS -> {
                teleport(player, Location(x, 9429, 0))
                startFight(player)
            }
            stage == IN_DUNGEON && inInventory(player, BANSHEE_VOICE) -> {
                removeItem(player, Item(BANSHEE_VOICE))
                sendMessage(player, "The banshee's voice erupts in a final cry, then dissipates into nothingness. The barrier loses some of its stability and you can pass through.")
                SmokingKills.setStage(player, MISTRESS)
                teleport(player, Location(x, 9429, 0))
                lock(player, 3)
                val jesmona = NPC(JESMONA, JESMONA_TILE)
                DialogueLabeller.open(player, BarrierScene(), jesmona)
            }
            else -> sendMessage(player, "The barrier fluctuates in time with the banshee's howl, but it is otherwise impervious.")
        }
    }
}

/** Searching a trap: the transcript's two choices. */
private class TrapSearch(val found: String, val attempt: String, val failed: String, val speak: Boolean) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { sendDialogue(player!!, found); stage = 1 }
            1 -> { sendDialogueOptions(player!!, "Select an Option", attempt, "Leave it alone."); stage = 2 }
            2 -> when {
                buttonID == 1 -> { sendDialogue(player!!, failed); stage = 3 }
                speak -> { sendPlayerDialogue(player!!, "I think I'll leave it alone. I might get hurt!"); stage = 3 }
                else -> end()
            }
            else -> end()
        }
    }
}

private class DarkStairs : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { sendDialogueLines(player!!, "This passage looks rocky, dangerous and one-way. It also leads away", "from beneath Pollnivneach, where Sumona's sister is."); stage = 1 }
            1 -> { sendDialogueOptions(player!!, "Do you want to head into the darkness?", "Yes, I feel brave.", "No way!"); stage = 2 }
            else -> {
                end()
                if (buttonID == 1) {
                    teleport(player!!, SmokingKillsListeners.SMOKE_DUNGEON)
                    sendMessage(player!!, "You tumble into the darkness, arriving on a different cave level.")
                } else sendMessage(player!!, "You stay where you are.")
            }
        }
    }
}

/** The cat and the holey wall. With the amulet on, the cat goes in and the walls to both side rooms come down. */
private class CatAtTheHole(val understood: Boolean) : DialogueFile() {
    private val cat get() = player!!.familiarManager.familiar?.id ?: 768
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        if (!understood) {
            when (stage) {
                0 -> { sendNPCDialogue(p, cat, "Meeeeew."); stage = 1 }
                1 -> { sendPlayerDialogue(p, "Ah, yes. I can't understand you without my amulet."); stage = 2 }
                else -> end()
            }
            return
        }
        when (stage) {
            0 -> sendPlayerDialogue(p, "Anything you could offer in the way of advice, my feline friend?")
            1 -> sendNPCDialogue(p, cat, "Well, the obvious path is clearly a trap and that hole over there is very interesting.")
            2 -> sendPlayerDialogue(p, "Interesting enough to go in and have a look?")
            3 -> sendNPCDialogue(p, cat, "I'll look inside and check it for you, on the off chance that there's a nice place to have a nap.")
            4 -> sendPlayerDialogue(p, "No, come back!")
            5 -> sendNPCDialogue(p, cat, "Too late now. I'm off.")
            else -> {
                end()
                setAttribute(p, SmokingKillsListeners.ATTR_HOLE, true)
                sendMessage(p, "The cat goes into the hole and the wall breaks down, revealing rooms on both sides of the tomb.")
                return
            }
        }
        stage++
    }
}

/** At the barrier: "Jesmona", her captors and the mistress's scream. */
class BarrierScene : DialogueLabeller() {
    override fun addConversation() {
        line("Your goal stands before you.")
        player("What's going on here, then?")
        npc(SmokingKillsListeners.JESMONA, "Save me!")
        npc(SmokingKillsListeners.ASSASSIN, "This woman belongs to us now and we shall not free her. No puny adventurer can interfere.")
        player("Free her or face my righteous wrath!")
        exec { player, _ -> SmokingKillsListeners.startFight(player) }
    }
}

/** After the mistress: the transcript's closing scene, played where the player stands. */
class VictoryScene : DialogueLabeller() {
    private fun assassins(player: Player) = SmokingKillsListeners.fightNpcs(player).filter { (it.id == SmokingKillsListeners.ASSASSIN || it.id == SmokingKillsListeners.ASSASSIN_IDLE) && it.isActive }
    private fun burn(player: Player, jesmona: NPC, say: String) {
        val victim = assassins(player).firstOrNull() ?: return
        jesmona.face(victim)
        animate(jesmona, 1162)
        spawnProjectile(jesmona, victim, 156)
        victim.graphics(Graphics(157, 96), 2)
        sendChat(victim, say)
        victim.animate(core.game.world.update.flag.context.Animation(7609), 2)
        GameWorld.Pulser.submit(object : Pulse(5) { override fun pulse(): Boolean { victim.clear(); return true } })
    }

    override fun addConversation() {
        player("Once more, I am victorious and save the day.")
        npc(SmokingKillsListeners.JESMONA, "It is over. Now burn in the hell of your abject failure.")
        exec { player, npc -> burn(player, npc, "No mi-") }
        npc(SmokingKillsListeners.JESMONA, "You too have failed me.")
        exec { player, npc -> burn(player, npc, "Spare me!") }
        npc(SmokingKillsListeners.JESMONA, "My shackles! Now, freedom is mine.")
        exec { player, npc ->
            animate(npc, 1162)
            Graphics.send(Graphics(157, 96), Location(3358, 9442, 0))
            // the tome burns to the ashy pedestal the cache draws from 200 on
            player.questRepository.getQuest(Quests.SMOKING_KILLS).updateVarps(player)
        }
        npc(SmokingKillsListeners.JESMONA, "I am rescued, it seems. My sister will deal with this.")
        exec { player, npc ->
            visualize(npc, 8939, 1576)
            GameWorld.Pulser.submit(object : Pulse(3) { override fun pulse(): Boolean { SmokingKillsListeners.endFight(player); return true } })
        }
        player("Now I really am confused.")
        exec { player, _ -> openOverlay(player, 115) }
        npc(SmokingKillsListeners.CATOLAX, "My heartfelt thanks, adventurer. With the death of the banshee mistress, my soul is freed.")
        player("Can you tell me what just happened, though?")
        npc(SmokingKillsListeners.CATOLAX, "You have thwarted an attempt upon your life by the scourge of the desert lands. Her power will now be lessened once more. Fortunately for you, you have a promise of a reward, so will be safe from her vengeance. As I only answered your direct questions, I too will be able to exist without her torments. Only she loses.")
        player("That's a bit less confusing, but what about the book and the vanishing twin?")
        npc(SmokingKillsListeners.CATOLAX, "The book granted my murderess powers over the creatures here. I am sure that its destruction was simply to deny you its powers. As for the sister: I am sure you have realised that such a twin is far too convenient to actually exist.")
        npc(SmokingKillsListeners.CATOLAX, "Now, my power to contact you through your mind is fading, as the immediacy of your victory passes. Once you have spoken with Sumona, I will await you below the well. Talk with me there if you have more questions.")
        exec { player, _ ->
            SmokingKillsListeners.endFight(player)
            openOverlay(player, 170)
            GameWorld.Pulser.submit(object : Pulse(3) { override fun pulse(): Boolean { closeOverlay(player); return true } })
        }
        afterClose { player -> SmokingKillsListeners.endFight(player); closeOverlay(player) }
    }
}

/**
 * The Ali Cat's ambush at the well, in the town's own region. The transcript's stage directions (the cat at your feet,
 * circling, then at your head) are played as the cat's runs around the player.
 */
class AliCatScene(player: Player) : Cutscene(player) {
    private val heard = inEquipment(player, CATSPEAK_AMULET)
    private val cat get() = getNPC(SmokingKillsListeners.CUTSCENE_CAT)!!

    override fun setup() {
        setExit(SmokingKillsListeners.WELL_TOP)
        loadRegion(13358)
        addNPC(SmokingKillsListeners.CUTSCENE_CAT, 34, 24, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> {
                teleport(player, 30, 26)
                moveCamera(30, 21, 420)
                rotateCamera(30, 26, 100)
                player.musicPlayer.unlock(536, true)
                timedUpdate(2)
            }
            2 -> { fadeFromBlack(); move(cat, 31, 26); timedUpdate(4) }
            3 -> dialogueUpdate("As you approach the well, a stray cat darts out and intercepts you.")
            4 -> { cat.face(player); dialogueUpdate(SmokingKillsListeners.ALI_CAT_NPC, FacialExpression.CHILD_NORMAL, if (heard) "Stop, stop. Silly human." else "Meeeeeow.") }
            5 -> playerDialogueUpdate(FacialExpression.NEUTRAL, if (heard) "Not now puss. I have important work to do." else "Not now puss, I have important work to do.")
            6 -> { dialogueClose(); move(cat, 29, 26); player.face(cat); timedUpdate(3) }
            7 -> { move(cat, 31, 26); player.face(cat); timedUpdate(3) }
            8 -> dialogueUpdate(SmokingKillsListeners.ALI_CAT_NPC, FacialExpression.CHILD_NORMAL, if (heard) "I said stop. Don't you understand?" else "Mew, mew.")
            9 -> { dialogueClose(); move(cat, 30, 27); timedUpdate(2) }
            10 -> { move(cat, 29, 26); player.face(cat); timedUpdate(2) }
            11 -> { move(cat, 30, 25); player.face(cat); timedUpdate(2) }
            12 -> { move(cat, 31, 26); player.face(cat); timedUpdate(2) }
            13 -> playerDialogueUpdate(FacialExpression.ANGRY, "Don't you have an owner or something? Get away!")
            14 -> dialogueUpdate(SmokingKillsListeners.ALI_CAT_NPC, FacialExpression.CHILD_NORMAL, if (heard) "I have no owner, for I am a free cat. Listen to me or die horribly!" else "RAAAREEEEOWEEE!")
            15 -> { dialogueClose(); cat.face(player); animate(player, 424); timedUpdate(4) }
            16 -> if (heard) incrementStage() else playerDialogueUpdate(FacialExpression.AFRAID, "Ow, ow, ow! Okay, I get the hint, you insane thing. I guess I need to talk to you; even a cat would understand the vital nature of my heroic quest.")
            17 -> if (heard) incrementStage() else dialogueUpdate(SmokingKillsListeners.ALI_CAT_NPC, FacialExpression.CHILD_NORMAL, "Mew, mew.")
            18 -> end {
                SmokingKills.setStage(player, ALI_CAT)
                if (heard) DialogueLabeller.open(player, AliCatDialogue(), NPC(SmokingKillsListeners.ALI_CAT_NPC, player.location))
            }
        }
    }
}

/**
 * Everything below the well. The air is smoke: without a face mask (masked earmuffs and slayer helmets count) it
 * chokes for 10 every 12 seconds, though never the last hitpoint. A death in the mistress's chamber while the quest's
 * fight is on costs nothing.
 */
class SmokyDungeonZone : MapZone("Pollnivneach Slayer Dungeon", true) {
    private val players = HashSet<Player>()
    private val pulse = object : Pulse(20) {
        override fun pulse(): Boolean {
            players.removeIf { !it.isActive }
            for (p in players) {
                SlayerEquipmentFlags.updateFlags(p)
                if (SlayerEquipmentFlags.hasFaceMask(p) || p.skills.lifepoints <= 1) continue
                sendMessage(p, "The stagnant, smoky air chokes you.")
                impact(p, minOf(10, p.skills.lifepoints - 1), ImpactHandler.HitsplatType.NORMAL)
            }
            return players.isEmpty()
        }
    }

    override fun enter(e: Entity): Boolean {
        if (e is Player && !e.isArtificial) {
            players.add(e)
            openOverlay(e, 118)
            if (!pulse.isRunning) { pulse.restart(); pulse.start(); GameWorld.Pulser.submit(pulse) }
        }
        return true
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            players.remove(e)
            closeOverlay(e)
            SmokingKillsListeners.endFight(e)
            if (logout) getAttribute<List<NPC>?>(e, SmokingKillsListeners.ATTR_BOSS, null)?.forEach { it.clear() }
        }
        return super.leave(e, logout)
    }

    override fun death(e: Entity, killer: Entity?): Boolean =
        e is Player && SmokingKills.stage(e) == MISTRESS && SmokingKillsListeners.MISTRESS_ROOM.insideBorder(e.location)
}

/** Catolax's tomb: the dart walls of the side passages and the plates and sticks of the middle path. */
class CatolaxTombZone : MapZone("Catolax's tomb", true) {
    override fun move(e: Entity, from: Location, to: Location): Boolean {
        if (e !is Player || e.isArtificial) return true
        val wall = SmokingKillsListeners.wallTrap(to)
        if (wall >= 0 && SmokingKillsListeners.wallTrap(from) != wall) {
            val west = wall < 2
            val safe = getAttribute(e, if (west) ATTR_LEVER_WEST else ATTR_LEVER_EAST, false) ||
                getAttribute(e, SmokingKillsListeners.ATTR_MECHANISM + wall, 0) > GameWorld.ticks
            if (!safe) {
                impact(e, RandomFunction.random(5, 18), ImpactHandler.HitsplatType.NORMAL)
                sendMessage(e, "Darts fly from the holes in the wall!")
                sendChat(e, "Ouch!")
            }
        }
        val floor = SmokingKillsListeners.floorTrap(to)
        if (floor >= 0 && SmokingKillsListeners.floorTrap(from) != floor) {
            if (SmokingKillsListeners.floorDisarmed(e, floor)) {
                sendMessage(e, "It looks like you have disarmed these traps with the lever. Phew!")
            } else {
                sendMessage(e, "You accidentally set off a trap and are poisoned!")
                sendChat(e, "Ouch!")
                impact(e, RandomFunction.random(3, 9), ImpactHandler.HitsplatType.NORMAL)
                applyPoison(e, e, 30)
            }
        }
        return true
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            getAttribute<NPC?>(e, SmokingKillsListeners.ATTR_MUMMY, null)?.let { if (it.isActive) it.clear() }
            removeAttribute(e, SmokingKillsListeners.ATTR_MUMMY)
            removeAttribute(e, SmokingKillsListeners.ATTR_KILLS_WEST)
            removeAttribute(e, SmokingKillsListeners.ATTR_KILLS_EAST)
        }
        return super.leave(e, logout)
    }
}

package content.quest.monkeymadness

import content.travel.GliderPulse
import content.travel.Gliders
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_CAUGHT
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_FOUGHT
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_REINITIALISED
import content.quest.monkeymadness.MonkeyMadness.Companion.BOAT
import content.quest.monkeymadness.MonkeyMadness.Companion.COMPLETE
import content.quest.monkeymadness.MonkeyMadness.Companion.CRASH_ISLAND
import content.quest.monkeymadness.MonkeyMadness.Companion.DISMISSED
import content.quest.monkeymadness.MonkeyMadness.Companion.FLIGHT_CLEARED
import content.quest.monkeymadness.MonkeyMadness.Companion.HANGAR
import content.quest.monkeymadness.MonkeyMadness.Companion.REINITIALISED
import content.quest.monkeymadness.MonkeyMadness.Companion.SIGIL
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.net.packet.PacketRepository
import core.tools.RandomFunction
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Monkey Madness plantation: the trapdoors' and cracks' landing tiles are the walkable tiles beside each (read off
 *   the map); the messages ("You climb down into the banana plantation.", "You squeeze through the crack ...") are
 *   plain stand-ins, no transcript has them. The gorilla statue 4858 has no option in the cache, so nothing handles
 *   it. Bonzara stands at 2415,9910 (the OSRS spawn) in the room behind crack 5793; Zooknock and Bonzara now send
 *   you west of Marim (2700,2785), as the RS transcript says.
 * - Storeroom: the light square is x 2762-2767, y 2767-2772 (overlay 101; the dark floor is 14). One or two of the
 *   level-149 ninja monkeys (1442-1446) come in by the north opening; Karam (1421) kills the first after 8 ticks,
 *   and they leave after 100. The wake message is a stand-in. The cavern's rope now lands on the dark floor
 *   (2768,2766), not on the light square.
 * - Jail: guard 1432 spawned inside the cell (2772,2794) and the patrol's south stop was there too; both are now the
 *   corridor's south end by the cell door (2772,2796).
 * - Clay familiars: combat stats are the infobox's combat levels over 1.15 (attack = strength = defence = hitpoints:
 *   22, 32, 50, 81, 121); attack 10592, block 10591 and death 10597 are guessed from the clay familiar's skeleton
 *   (10591-10597; 10594 stands, 10596 walks). Summoning drains no points (the article says only that the points left
 *   gate making and summoning). No Summoning XP. A slain familiar drops its load for its owner, as any beast of
 *   burden. A class-n clay makes n scrolls, reading "the higher the clay, the more scrolls" literally.
 */

/**
 * Every object and item Monkey Madness touches, and the crossings its dialogues make: Daero's blindfold to the hangar
 * and the hangar's teleporter back, the reinitialisation panel and the crate of spare controls, Waydar's glider and
 * Lumdo's boat, Marim's bamboo gate and the jail door, the storeroom's hole and the cavern's rope, the temple's
 * trapdoor and the wall of flame where the enchanted bar becomes an amulet, the dungeon's ladders, the greegrees and
 * the monkey form they give, the 10th squad sigil and the ledge where the squad meets Glough's demon, the banana
 * plantation's trapdoors and cracks under it and the way in to Bonzara, and the storeroom's sleeping monkey.
 */
class MonkeyMadnessListeners : InteractionListener, LoginListener {

    companion object {
        const val HANGAR_REGION = 9626
        val HANGAR_ARRIVE = Location(2390, 9886, 0)
        val STRONGHOLD = Location(2391, 3482, 0)                // south of the gnomeball field, where the hangar's teleporter lands you
        val CRASH_LANDING = Location(2894, 2726, 0)
        val ATOLL_LANDING = Location(2802, 2707, 0)
        val JAIL_CELL = Location(2773, 2794, 0) // academy: inside the cell: 2769,2794 was outside its wall, a walk away from free
        val JAIL_PATROL = listOf(Location(2772, 2802, 0), Location(2772, 2796, 0)) // the corridor's ends: its north end, and beside the cell door (2771,2795) outside the cell
        val THRONE_IN = Location(2802, 2761, 0)
        val THRONE_OUT = Location(2802, 2756, 0)
        val THRONE_ROOM = ZoneBorders(2797, 2760, 2807, 2769)
        val ZOO_REGION = 10291
        val ZOO_PEN = ZoneBorders(2600, 3275, 2606, 3282)
        val ZOO_IN = Location(2602, 3278, 0)
        val ZOO_OUT = Location(2597, 3277, 0)
        val LEDGE = Location(2717, 9176, 1)
        val LEDGE_EXIT = Location(2700, 2785, 0)                 // west of Marim (the transcript: Zooknock and Bonzara both send you there; 2009: "the northwestern part of Ape Atoll")
        val DUNGEON_DOWN = Location(2764, 9103, 0)
        val DUNGEON_UP = Location(2763, 2704, 0)
        val TEMPLE_DOWN = Location(2807, 9200, 0)
        val TEMPLE_UP = Location(2807, 2786, 0)
        val CAVERN_ROPE_UP = Location(2768, 2766, 0)          // beside the hole's crate, on the storeroom's dark floor (the light square wakes the sleeping monkey)
        /**
         * The banana plantation under the demon's arena: a trapdoor in each corner of the arena drops to the plantation
         * beside the crack in its wall below, and that crack leads back up beside the trapdoor (the cache's NW, NE, SW and
         * SE trapdoors 5799-5802 and cracks 5794-5797); the crack in the gorilla statue's foot (5798) leads in to Bonzara,
         * in his room behind crack 5793. Each value is where you come out, on the walkable side.
         */
        val PLANTATION_TRAPDOORS = mapOf(5799 to Location(2696, 9210, 0), 5800 to Location(2739, 9205, 0), 5801 to Location(2692, 9163, 0), 5802 to Location(2736, 9161, 0))
        val PLANTATION_CRACKS = mapOf(5794 to Location(2695, 9212, 1), 5795 to Location(2742, 9205, 1), 5796 to Location(2690, 9164, 1), 5797 to Location(2735, 9159, 1))
        const val STATUE_CRACK = 5798
        const val BONZARA_CRACK = 5793
        val BONZARA_ROOM = Location(2415, 9908, 0)
        val STATUE_FOOT = Location(2715, 9184, 0)

        const val AWOWOGEI_SCENERY = 4771
        const val PANEL = 4871
        const val CONTROLS_CRATE = 4746
        val TELEPORTERS = intArrayOf(4869, 4870, 34223, 34224)
        val BAMBOO_GATE = intArrayOf(4787, 4788)
        val TOWER_LADDERS_UP = intArrayOf(4774, 4775)           // at 2729,2766 and 2713,2766 on the ground
        val TOWER_LADDERS_TOP = intArrayOf(34216, 34217)        // the same spots on the wall's top
        const val BRIDGE_LADDER_UP = 4743                       // 2803,2734
        const val BRIDGE_LADDER_DOWN = 4744                     // 2803,2734 on the bridge
        const val BRIDGE_END = 4745                             // 2803,2727 on the bridge
        val BRIDGE_FOOT = Location(2803, 2735, 0)
        val BRIDGE_TOP = Location(2803, 2733, 2)
        val BRIDGE_LANDING = Location(2806, 2724, 0)
        const val JAIL_DOOR = 4799
        const val DUNGEON_LADDER_DOWN = 4780
        const val DUNGEON_LADDER_UP = 4781
        const val TEMPLE_TRAPDOOR = 4879
        const val TEMPLE_ROPE = 4881
        const val CAVERN_ROPE = 4728
        val BANANA_TREES = intArrayOf(4749, 4754)
        val WALL_OF_FLAME = intArrayOf(37726)                   // "Fire", the two walls of flame in the temple's vault (2809,9189 and 2809,9208)
        const val ZOOKNOCK_SPELL = 811
        const val LAUGH = 2109
        const val SQUAD_PROJECTILE = 15
        const val TOY_WAIT = 50
        const val CRY = 100
        const val ATTR_OWNER = "mm:owner"

        /** Each greegree and the monkey it makes of you (the Karamjan one the quest needs; the rest come from the bones Zooknock is brought). */
        val FORMS = mapOf(
            Items.MONKEY_GREEGREE_4031 to NPCs.MONKEY_1487, Items.MONKEY_GREEGREE_4024 to 1480, Items.MONKEY_GREEGREE_4025 to 1481,
            Items.MONKEY_GREEGREE_4026 to 1482, Items.MONKEY_GREEGREE_4027 to 1483, Items.MONKEY_GREEGREE_4028 to 1484,
            Items.MONKEY_GREEGREE_4029 to 1485, Items.MONKEY_GREEGREE_4030 to 1486)
        val GREEGREES = FORMS.keys.toIntArray()
        /** The remains Zooknock accepts and the greegree each makes. */
        val GREEGREE_BONES = mapOf(
            Items.MONKEY_BONES_3183 to Items.MONKEY_GREEGREE_4031, Items.MONKEY_CORPSE_3166 to Items.MONKEY_GREEGREE_4031,
            Items.MONKEY_BONES_3179 to Items.MONKEY_GREEGREE_4024, Items.MONKEY_BONES_3180 to Items.MONKEY_GREEGREE_4025,
            Items.MONKEY_BONES_3181 to Items.MONKEY_GREEGREE_4026, Items.MONKEY_BONES_3182 to Items.MONKEY_GREEGREE_4027,
            Items.MONKEY_SKULL_4034 to Items.MONKEY_GREEGREE_4028,
            Items.MONKEY_BONES_3185 to Items.MONKEY_GREEGREE_4029, Items.MONKEY_BONES_3186 to Items.MONKEY_GREEGREE_4030)
        /** Where Zooknock's spell reaches: the atoll, its dungeon, the Ardougne zoo (for the quest), and Recipe for Disaster's pit, nut cave and hot rocks (region 12117). */
        val GREEGREE_REGIONS = setOf(10794, 10795, 10796, 11050, 11051, 11052, 10894, 10895, 11150, 11151, ZOO_REGION, 12117)

        /** The squad as it stands on the ledge, and the demon. */
        val SQUAD_ON_LEDGE = intArrayOf(NPCs.GARKOR_1412, NPCs.ZOOKNOCK_1426, NPCs.LUMO_1414, NPCs.BUNKDO_1416, NPCs.CARADO_1418, NPCs.KARAM_1421, NPCs.BUNKWICKET_1789, NPCs.WAYMOTTIN_1790, NPCs.LUMDO_1788)
        private val LEDGE_SPOTS = listOf(Location(2715, 9178, 1), Location(2719, 9178, 1), Location(2715, 9174, 1), Location(2719, 9174, 1), Location(2713, 9176, 1), Location(2721, 9176, 1), Location(2717, 9180, 1), Location(2717, 9172, 1), Location(2714, 9180, 1))
        private val DEMON_SPOT = Location(2722, 9180, 1)
        private const val ATTR_LEDGE = "mm:ledge-npcs"

        fun isMonkey(player: Player) = player.appearance.isNpc && player.appearance.npcId in FORMS.values
        fun isKaramjanMonkey(player: Player) = player.appearance.isNpc && player.appearance.npcId == NPCs.MONKEY_1487
        fun understandsMonkeys(player: Player) = isMonkey(player) || inEquipment(player, Items.MSPEAK_AMULET_4021)
        fun inThroneRoom(player: Player) = inBorders(player, THRONE_ROOM)
        fun inZooPen(player: Player) = inBorders(player, ZOO_PEN)

        /** The monkey form follows the wielded greegree, where Zooknock's spell reaches. */
        fun refreshForm(player: Player) {
            val form = getItemFromEquipment(player, EquipmentSlot.WEAPON)?.let { FORMS[it.id] }
            if (form != null && player.location.regionId in GREEGREE_REGIONS) {
                if (player.appearance.npcId != form) {
                    player.appearance.transformNPC(form)
                    player.interfaceManager.removeTabs(0, 6)
                    sendMessage(player, "You feel yourself changing shape...")
                }
            } else if (isMonkey(player)) {
                player.appearance.transformNPC(-1)
                player.interfaceManager.restoreTabs()
            }
        }

        /** A fade to black over [ticks], the move, and a fade back. */
        fun fadeTo(player: Player, dest: Location, ticks: Int = 3, then: (() -> Unit)? = null) {
            lock(player, ticks + 3)
            openOverlay(player, Components.FADE_TO_BLACK_120)
            runWorldTask(ticks) {
                teleport(player, dest)
                closeOverlay(player)
                openOverlay(player, Components.FADE_FROM_BLACK_170)
                runWorldTask(2) { closeOverlay(player); then?.invoke() }
            }
        }

        fun toHangar(player: Player, first: Boolean) {
            fadeTo(player, HANGAR_ARRIVE) {
                MonkeyMadness.setStage(player, HANGAR)
                if (first) findLocalNPC(player, NPCs.DAERO_1407)?.let { DialogueLabeller.open(player, HangarArrivalDialogue(), it) }
            }
        }

        fun toStronghold(player: Player) = fadeTo(player, STRONGHOLD) { sendMessage(player, "You find yourself south of the gnomeball field.") }

        fun flyToCrashIsland(player: Player) {
            submitWorldPulse(GliderPulse(1, player, Gliders.CRASH_ISLAND))
            runTask(player, 7) { if (MonkeyMadness.stage(player) == FLIGHT_CLEARED) MonkeyMadness.setStage(player, CRASH_ISLAND) }
        }

        fun sail(player: Player, dest: Location) = fadeTo(player, dest, 4) { sendMessage(player, "Lumdo rows you across in the little boat.") }

        /** Glough's code is broken, by the panel or by his fee. */
        fun reinitialise(player: Player) {
            setAttribute(player, ATTR_REINITIALISED, true)
            MonkeyMadness.setStage(player, REINITIALISED)
            sendMessage(player, "Far below the Grand Tree, the hangar's gliders unfold with a low rumbling sound.")
        }

        fun throneRoom(player: Player, inside: Boolean) = fadeTo(player, if (inside) THRONE_IN else THRONE_OUT, 2)
        fun zooPen(player: Player, inside: Boolean) = fadeTo(player, if (inside) ZOO_IN else ZOO_OUT, 2)

        /** Shot at the gate, caught by the guards, or seen by the Aunt: you wake in the jail's cell. */
        fun knockOut(player: Player, item: Int, text: String) {
            if (getAttribute(player, "mm:knocked", false)) return
            setAttribute(player, "mm:knocked", true)
            lock(player, 8)
            stopWalk(player)
            impact(player, RandomFunction.random(1, maxOf(2, player.skills.lifepoints / 4)))
            openOverlay(player, Components.FADE_TO_BLACK_120)
            runTask(player, 3) {
                teleport(player, JAIL_CELL)
                closeOverlay(player)
                openOverlay(player, Components.FADE_FROM_BLACK_170)
                runTask(player, 2) {
                    closeOverlay(player)
                    removeAttribute(player, "mm:knocked")
                    val caught = getAttribute(player, ATTR_CAUGHT, 0) + 1
                    setAttribute(player, ATTR_CAUGHT, caught)
                    sendItemDialogue(player, item, text)
                    runTask(player, 1) { LumoDialogue.heckle(player, caught) }
                }
            }
        }

        /** The sigil's summons: the squad appears on the ledge around you, and so does Glough's 'pet'. */
        fun summonToLedge(player: Player, withDemon: Boolean = true) {
            clearLedge(player)
            sendMessage(player, "The 10th squad sigil begins to shake violently!")
            fadeTo(player, LEDGE, 3) {
                val npcs = ArrayList<NPC>()
                for ((i, id) in SQUAD_ON_LEDGE.withIndex()) npcs.add(spawn(player, id, LEDGE_SPOTS[i % LEDGE_SPOTS.size]))
                setAttribute(player, ATTR_LEDGE, npcs)
                if (!withDemon) return@fadeTo   // the demon is dead: the sigil only brings you back to Garkor and Zooknock
                val demon = spawn(player, NPCs.JUNGLE_DEMON_1472, DEMON_SPOT)
                npcs.add(demon)
                val again = getAttribute(player, ATTR_FOUGHT, false)
                setAttribute(player, ATTR_FOUGHT, true)
                npcs.first { it.id == NPCs.GARKOR_1412 }.let { sendChat(it, if (again) "Ready yourself, human: the final battle begins... again!" else "Ready yourself, human: the final battle begins!") }
                runTask(player, 2) { if (demon.isActive) demon.attack(player) }
            }
        }

        private fun spawn(player: Player, id: Int, loc: Location): NPC {
            val npc = NPC.create(id, loc)
            npc.isRespawn = false
            npc.isWalks = false
            npc.setAttribute(ATTR_OWNER, player)
            npc.init()
            npc.face(player)
            return npc
        }

        fun clearLedge(player: Player) {
            @Suppress("UNCHECKED_CAST")
            getAttribute<ArrayList<NPC>?>(player, ATTR_LEDGE, null)?.forEach { if (it.isActive) it.clear() }
            removeAttribute(player, ATTR_LEDGE)
        }

        /** Zooknock's spell (or Bonzara's) out of the plantation to the atoll's surface. */
        fun leaveLedge(player: Player) {
            clearLedge(player)
            fadeTo(player, LEDGE_EXIT)
        }
    }

    override fun login(player: Player) = refreshForm(player)

    /** The minder talks across the pen's bars: a player inside stays put, one outside stands beside him. */
    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, intArrayOf(NPCs.MONKEY_MINDER_1469), "talk-to") { entity, _ -> if (entity is Player && inZooPen(entity)) entity.location else ZOO_OUT.transform(-1, 0, 0) }
    }

    override fun defineListeners() {
        // The hangar: its teleporter home, the crate of spare controls, and the red panel (the puzzle is ReinitialisationPanel)
        on(TELEPORTERS, IntType.SCENERY, "operate") { player, _ ->
            sendMessage(player, "You operate the teleportation device...")
            toStronghold(player)
            return@on true
        }
        on(CONTROLS_CRATE, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the crate.")
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(Item(Items.SPARE_CONTROLS_4002), "This crate is full of ... spare controls!")
                    options(DialogueOption("yes", "Yes", skipPlayer = true), DialogueOption("no", "No", skipPlayer = true), title = "Do you wish to take one?")
                    label("yes")
                    exec { p, _ -> addItemOrDrop(p, Items.SPARE_CONTROLS_4002) }
                    label("no")
                }
            }, NPC(NPCs.DAERO_1407, player.location))
            return@on true
        }
        on(Items.SPARE_CONTROLS_4002, IntType.ITEM, "view") { player, _ ->
            ReinitialisationPanel.show(player, ReinitialisationPanel.SOLVED, false)
            return@on true
        }
        on(PANEL, IntType.SCENERY, "operate") { player, _ ->
            when {
                getAttribute(player, ATTR_REINITIALISED, false) -> sendMessage(player, "Reinitialisation is complete. The gliders stand ready.")
                MonkeyMadness.stage(player) < HANGAR -> sendDialogue(player, "You do not know what you are doing.")
                else -> ReinitialisationPanel.open(player)
            }
            return@on true
        }

        // Marim's gate: monkeys walk through, humans wake up in the jail
        on(BAMBOO_GATE, IntType.SCENERY, "open") { player, gate ->
            // the guards only stop you coming in; the gate's own row (y 2766) is the town's side of its wall, the clearing below is outside
            val leaving = player.location.y >= gate.location.y
            when {
                isMonkey(player) || leaving -> DoorActionHandler.handleDoor(player, gate.asScenery())
                MonkeyMadness.stage(player) in BOAT until COMPLETE -> knockOut(player, Items.IRON_ARROWP_885, "You have been hit by poisoned arrows and knocked out!")
                else -> sendMessage(player, "The monkeys on the walls won't let a human through their gate.")
            }
            return@on true
        }
        // The gate's towers: a ladder each side up to the wall's top (Kruk stands by the eastern one); the ladder on the
        // top has no floor above it in this cache, so climbing it brings you back down. The south-eastern bridge: up,
        // along, and a jump into the shallows outside the walls.
        on(TOWER_LADDERS_UP, IntType.SCENERY, "climb-up") { player, ladder ->
            climb(player, if (ladder.location.x == 2729) Location(2731, 2766, 1) else Location(2713, 2768, 1), "You climb up to the top of the wall.")
            return@on true
        }
        on(TOWER_LADDERS_TOP, IntType.SCENERY, "climb-up") { player, ladder ->
            climb(player, if (ladder.location.x == 2729) Location(2730, 2766, 0) else Location(2713, 2767, 0), "The rungs above are gone, so you climb back down to the ground.")
            return@on true
        }
        on(BRIDGE_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> climb(player, BRIDGE_TOP, "You climb up onto the bridge."); return@on true }
        on(BRIDGE_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ -> climb(player, BRIDGE_FOOT, "You climb down from the bridge."); return@on true }
        on(BRIDGE_END, IntType.SCENERY, "jump off") { player, _ ->
            lock(player, 4)
            animate(player, 2586)
            runTask(player, 2) { teleport(player, BRIDGE_LANDING); sendMessage(player, "You jump off the end of the bridge and land in the shallows outside the walls.") }
            return@on true
        }
        on(4800, IntType.SCENERY, "pick-lock") { player, _ -> sendMessage(player, "You can't pick this lock."); return@on true } // the gnomes' cell
        on(JAIL_DOOR, IntType.SCENERY, "pick-lock") { player, door ->
            if (MonkeyMadness.stage(player) < BOAT) { sendMessage(player, "The door is locked."); return@on true }
            sendMessage(player, "You pick the lock on the cell door.")
            DoorActionHandler.handleDoor(player, door.asScenery())
            return@on true
        }

        // The dungeon's ladders, the temple's trapdoor and rope, the cavern's rope back to the storeroom
        on(DUNGEON_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ -> climb(player, DUNGEON_DOWN, "You climb down into the dungeon."); return@on true }
        on(DUNGEON_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> climb(player, DUNGEON_UP, "You climb back up to the jungle."); return@on true }
        on(TEMPLE_TRAPDOOR, IntType.SCENERY, "open") { player, _ -> climb(player, TEMPLE_DOWN, "You open the trapdoor and climb down into the temple's vault."); return@on true }
        on(TEMPLE_ROPE, IntType.SCENERY, "climb") { player, _ -> climb(player, TEMPLE_UP, "You climb the rope back up into the temple."); return@on true }
        on(CAVERN_ROPE, IntType.SCENERY, "climb") { player, _ -> climb(player, CAVERN_ROPE_UP, "You climb the rope back up into the storeroom."); return@on true }

        // The storeroom's sleeping monkey: talking to him wakes him (Storeroom)
        on(Storeroom.SLEEPING_MONKEY, IntType.NPC, "talk-to") { player, _ -> Storeroom.wake(player); return@on true }

        // The arena's trapdoors down to the banana plantation, the cracks back up, and the way in to Bonzara and out
        on(PLANTATION_TRAPDOORS.keys.toIntArray(), IntType.SCENERY, "open") { player, node -> climb(player, PLANTATION_TRAPDOORS[node.id]!!, "You climb down into the banana plantation."); return@on true }
        on(PLANTATION_CRACKS.keys.toIntArray(), IntType.SCENERY, "enter") { player, node -> squeeze(player, PLANTATION_CRACKS[node.id]!!, "You squeeze through the crack and climb back up to the arena."); return@on true }
        on(STATUE_CRACK, IntType.SCENERY, "enter") { player, _ -> squeeze(player, BONZARA_ROOM, "You squeeze through the crack into the gorilla statue."); return@on true }
        on(BONZARA_CRACK, IntType.SCENERY, "enter") { player, _ -> squeeze(player, STATUE_FOOT, "You squeeze back out of the statue into the banana plantation."); return@on true }

        // The monkeyspeak amulet: the enchanted bar in the mould at the wall of flame, then strung
        onUseWith(IntType.SCENERY, Items.ENCHANTED_BAR_4007, *WALL_OF_FLAME) { player, bar, _ ->
            if (!inInventory(player, Items.MAMULET_MOULD_4020)) {
                sendItemDialogue(player, Items.MAMULET_MOULD_4020, "You need the monkey amulet mould to shape the bar.")
                return@onUseWith true
            }
            if (removeItem(player, Item(bar.id, 1))) {
                animate(player, 3243)
                addItem(player, Items.MSPEAK_AMULET_4022)
                sendItemDialogue(player, Items.MSPEAK_AMULET_4022, "You hold the enchanted bar in the flames and pour it into the mould. The monkey spirit stays in the amulet.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.BALL_OF_WOOL_1759, Items.MSPEAK_AMULET_4022) { player, wool, amulet ->
            if (removeItem(player, Item(wool.id, 1)) && removeItem(player, Item(amulet.id, 1))) {
                addItem(player, Items.MSPEAK_AMULET_4021)
                sendMessage(player, "You put some string on your amulet. It makes a slight 'Ook' sound.")
            }
            return@onUseWith true
        }
        on(BANANA_TREES, IntType.SCENERY, "search") { player, _ ->
            if (freeSlots(player) == 0) sendMessage(player, "You don't have room for a banana.")
            else { addItem(player, Items.BANANA_1963); sendMessage(player, "You pick a banana.") }
            return@on true
        }

        // Greegrees: Zooknock's spell takes hold where he can sustain it
        onEquip(GREEGREES) { player, _ ->
            if (player.inCombat()) { sendMessage(player, "You can't wield a greegree while in combat."); return@onEquip false }
            runTask(player, 1) { refreshForm(player) }
            return@onEquip true
        }
        onUnequip(GREEGREES) { player, _ ->
            runTask(player, 1) { refreshForm(player) }
            return@onUnequip true
        }

        // The 10th squad sigil: worn when ready, it answers Glough's summons with the squad
        onEquip(Items.TENTH_SQUAD_SIGIL_4035) { player, _ ->
            val stage = MonkeyMadness.stage(player)
            if (stage in SIGIL..DISMISSED) runTask(player, 1) {
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        options(DialogueOption("yes", "Yes", skipPlayer = true), DialogueOption("no", "No.", skipPlayer = true), title = "Let the sigil teleport you when worn?")
                        label("yes")
                        exec { p, _ -> summonToLedge(p, withDemon = MonkeyMadness.stage(p) == SIGIL) }
                        label("no")
                    }
                }, NPC(NPCs.GARKOR_1411, player.location))
            }
            return@onEquip true
        }
    }

    private fun climb(player: Player, dest: Location, message: String) {
        lock(player, 3)
        animate(player, 828)
        runTask(player, 2) { teleport(player, dest); sendMessage(player, message) }
    }

    private fun squeeze(player: Player, dest: Location, message: String) {
        lock(player, 3)
        runTask(player, 2) { teleport(player, dest); sendMessage(player, message) }
    }
}

/**
 * Glough's reinitialisation code: the 5x5 sliding puzzle on the hangar's red panel (interface 363, the trail puzzle
 * box, with the gnome glider picture). Slide a piece beside the gap into it; the picture in order unfolds the gliders.
 */
class ReinitialisationPanel : InterfaceListener {
    companion object {
        val SOLVED: List<Int> = (3904..3950 step 2).toList() + -1
        private const val ATTR_STATE = "mm:puzzle"
        /** Where the gap has been since the solved picture, with steps straight back cancelled: walked back, it solves the puzzle. */
        private const val ATTR_TRAIL = "mm:puzzle-trail"

        fun open(player: Player) {
            removeAttribute(player, content.clue.PuzzleBox.ATTR_OPEN)
            if (getAttribute<ArrayList<Int>?>(player, ATTR_STATE, null) == null) {
                val trail = arrayListOf(24)
                setAttribute(player, ATTR_STATE, shuffle(trail))
                setAttribute(player, ATTR_TRAIL, trail)
            }
            show(player, getAttribute<ArrayList<Int>?>(player, ATTR_STATE, null)!!, true)
        }

        /** The slots to click, in order, that solve the open puzzle from where it stands (each slides its piece into the gap). */
        fun solution(player: Player): List<Int> = getAttribute<ArrayList<Int>?>(player, ATTR_TRAIL, null)?.let { it.dropLast(1).reversed() } ?: emptyList()

        private fun step(trail: ArrayList<Int>, gap: Int) {
            if (trail.size >= 2 && trail[trail.size - 2] == gap) trail.removeAt(trail.size - 1) else trail.add(gap)
        }

        fun show(player: Player, state: List<Int>, interactive: Boolean) {
            val settings = (if (interactive) IfaceSettingsBuilder().enableAllOptions() else IfaceSettingsBuilder()).build()
            player.packetDispatch.sendIfaceSettings(settings, 6, Components.TRAIL_PUZZLE_363, 0, 25)
            player.interfaceManager.open(Component(Components.TRAIL_PUZZLE_363))
            PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -1, 140, state.map { Item(it) }.toTypedArray(), 25, false))
        }

        /** A solvable shuffle: random legal slides from the solved picture, each kept on [trail]. */
        private fun shuffle(trail: ArrayList<Int>): ArrayList<Int> {
            val state = ArrayList(SOLVED)
            var blank = 24
            repeat(300) {
                val moves = neighbours(blank)
                val from = moves[RandomFunction.random(moves.size)]
                state[blank] = state[from]; state[from] = -1; blank = from
                step(trail, blank)
            }
            return state
        }

        private fun neighbours(slot: Int): List<Int> {
            val x = slot % 5; val y = slot / 5
            return listOfNotNull(if (x > 0) slot - 1 else null, if (x < 4) slot + 1 else null, if (y > 0) slot - 5 else null, if (y < 4) slot + 5 else null)
        }
    }

    override fun defineInterfaceListeners() {
        on(Components.TRAIL_PUZZLE_363) { player, _, _, _, slot, _ ->
            @Suppress("UNCHECKED_CAST")
            // the same window shows a Treasure Trails puzzle box
            if (content.clue.PuzzleBox.isOpen(player)) return@on content.clue.PuzzleBox.click(player, slot)
            val state = getAttribute<ArrayList<Int>?>(player, ATTR_STATE, null) ?: return@on true
            if (getAttribute(player, ATTR_REINITIALISED, false)) return@on true
            val blank = state.indexOf(-1)
            if (slot in 0..24 && slot in neighbours(blank)) {
                state[blank] = state[slot]; state[slot] = -1
                getAttribute<ArrayList<Int>?>(player, ATTR_TRAIL, null)?.let { step(it, slot) }
                PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -1, 140, state.map { Item(it) }.toTypedArray(), 25, false))
                if (state == SOLVED) {
                    removeAttribute(player, ATTR_STATE)
                    removeAttribute(player, ATTR_TRAIL)
                    closeInterface(player)
                    sendDialogue(player, "As you slide the final piece into place you begin to hear a low rumbling sound...")
                    MonkeyMadnessListeners.reinitialise(player)
                }
            }
            return@on true
        }
    }
}

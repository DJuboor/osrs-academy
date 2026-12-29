package content.quest.darknessofhallowvale

import content.data.Quests
import content.minigame.theatreofblood.Lobby
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ARRIVED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_BOAT_PUSHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_DOOR
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_FLOORBOARDS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_LADDER_TOP
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_LATCH
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_PORTRAIT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_PRESSED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_ROALD_TELEPORT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_RUG
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_RUNECASE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_SKETCHES_GIVEN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_TABLE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_TAPESTRY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_WALLS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.BOAT_FIXED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.CHUTE_FIXED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.DOOR_KEY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.FIREPLACE_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.FOLLOW_SYMBOLS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.FOUND_HIDEOUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.GOT_BOOK
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.HAEMALCHEMY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.IN_CITY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.IN_HIDEOUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.IN_LAB
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNIFE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.LADDER_TOP
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.LARGE_ORNATE_KEY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.MESSAGE_SHOWN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.NORTH_SKETCHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.PAPYRUS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.CHARCOAL
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.PLANK
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ROCKS_SEARCHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SARIUS_SPOKE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEARCH_BUSH
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEE_SAFALAAN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SHORTCUT_KEY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SILVER_SICKLE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SILVER_SICKLE_B
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCHING
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_1
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_2
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_3
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.STARTED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.STATUE_KEYED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.VANSTROM
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNOCKED_OUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.WEST_SKETCHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.done
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.stage
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.syncVarbits
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.END_DIALOGUE

/**
 * Darkness of Hallowvale's objects, items and people: Burgh de Rott's boat and chute, the boat to and from the wall,
 * the entry floorboards and rubble, the sickle-symbol course over Meiyerditch's roofs ([HallowvaleCourse]), the
 * hideout's latched wall, decorated wall and rug, the wall route to Castle Drakan (rocky surface and barricade), the
 * sketches, the fireplace and portrait, the laboratory (tapestry, statue, doors, stairs, rune case), the shortcut doors,
 * the bush at Paterdomus and the talk-to options of the quest's people. Box texts are the OSRS transcript's.
 */
class HallowvaleListeners : InteractionListener {

    companion object {
        const val AGILITY_XP = 5.0  // each obstacle on the sickle route (2009 walkthrough)

        private const val ANIM_KICK = 2925
        private const val ANIM_JUMP_START = 2586
        private const val ANIM_JUMP_END = 2588
        private const val ANIM_CRAWL_IN = 2589
        private const val ANIM_CRAWL = 2590
        private const val ANIM_CRAWL_OUT = 2591
        private const val ANIM_PUSH = 2572
        private const val ANIM_BALANCE = 762
        private const val ANIM_CLIMB_DOWN = 827
        private const val ANIM_CLIMB_UP = 828
        private const val ANIM_CLIMB_OVER = 839
        private const val ANIM_FIDDLE = 2577
        private const val ANIM_SLASH = 3747
        private const val ANIM_HAMMER = 898
        const val ANIM_SKETCH = 909

        val PICKAXES = intArrayOf(1265, 1267, 1269, 1273, 1271, 1275, 15259)
        const val BOOK_TILE_X = 3626
        const val BOOK_TILE_Y = 9690

        const val PAINTING_IFACE = 452       // the portrait beside the statue it depicts (MYQ3_STATUE_PAINTING)
        const val BLACKOUT_IFACE = 453       // knocked out (MYQ3_BLACKOUT)
        const val BOAT_MAP_IFACE = 454       // the boat crossing the map (MYQ3_BOAT_MAP)
        const val SKETCH_NORTH_IFACE = 455
        const val SKETCH_SOUTH_IFACE = 456
        const val SKETCH_WEST_IFACE = 457

        /** The boat ride between Burgh de Rott's boathouse and the foot of Meiyerditch's wall, on the cache's boat map. */
        fun sail(player: Player, dest: Location, message: String?) {
            lock(player, 8)
            closeDialogue(player)
            openInterface(player, BOAT_MAP_IFACE)
            queueScript(player, 6, core.game.interaction.QueueStrength.SOFT) {
                teleport(player, dest)
                closeInterface(player)
                if (message != null) sendDialogue(player, message)
                return@queueScript stopExecuting(player)
            }
        }

        fun landInMeiyerditch(player: Player) {
            if (stage(player) in CHUTE_FIXED until ARRIVED) DarknessOfHallowvale.setStage(player, ARRIVED)
            sail(player, DarknessOfHallowvale.WALL_LANDING, "You dock the boat at a portion of wall that looks climbable.")
        }

        /** Vertida's way through the ghetto: to the building west of Trader Sven, by the start of the wall route. */
        fun ledThroughGhetto(player: Player) {
            lock(player, 6)
            player.interfaceManager.openOverlay(core.game.component.Component(115))
            queueScript(player, 3, core.game.interaction.QueueStrength.SOFT) {
                teleport(player, Location.create(3598, 3197, 0))
                player.interfaceManager.closeOverlay()
                sendDialogue(player, "Vertida leads you through the ghetto.")
                return@queueScript stopExecuting(player)
            }
        }

        /** Aeonisig Raispher steps up beside the king for the talk about Morytania (Varrock palace), for a minute. */
        fun summonAeonisig(player: Player, king: NPC) {
            if (findLocalNPCs(king, intArrayOf(DarknessOfHallowvale.AEONISIG), 6).isNotEmpty()) return
            val spot = king.location.transform(Direction.getLogicalDirection(king.location, player.location).let { if (it == Direction.EAST) Direction.NORTH else Direction.EAST }, 1)
            val advisor = NPC.create(DarknessOfHallowvale.AEONISIG, spot)
            advisor.isRespawn = false
            advisor.isWalks = false
            advisor.init()
            face(advisor, player)
            runWorldTask(150) { advisor.clear() }
        }

        /** Aeonisig's teleother: the player arrives in Paterdomus's basement. */
        fun teleother(player: Player) {
            setAttribute(player, ATTR_ROALD_TELEPORT, true)
            closeDialogue(player)
            val advisor = findLocalNPCs(player, intArrayOf(DarknessOfHallowvale.AEONISIG), 8).firstOrNull()
            if (advisor != null) { face(advisor, player); animate(advisor, 1979) }
            lock(player, 5)
            queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) {
                sendGraphics(342, player.location)
                teleport(player, DarknessOfHallowvale.PATERDOMUS_BASEMENT, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL)
                runTask(player, 5) { sendDialogue(player, "Aeonisig teleports you back to Paterdomus.") }
                return@queueScript stopExecuting(player)
            }
        }

        /** Sarius leaves the wall once she has spoken. */
        fun sariusLeaves(player: Player, npc: NPC) {
            setVarbit(player, DarknessOfHallowvale.VB_SARIUS, 0)
            syncVarbits(player)
        }

        /** One obstacle of the route: the animation, the move and the route's agility xp. */
        fun cross(player: Player, c: HallowvaleCourse.Crossing) {
            lock(player, 4)
            face(player, c.to)
            when (c.kind) {
                HallowvaleCourse.Kind.JUMP -> {
                    animate(player, ANIM_JUMP_START)
                    forceMove(player, player.location, c.to, 0, 45, null, ANIM_JUMP_END)
                }
                HallowvaleCourse.Kind.CRAWL -> {
                    animate(player, ANIM_CRAWL_IN)
                    forceMove(player, player.location, c.to, 15, 75, null, ANIM_CRAWL) { animate(player, ANIM_CRAWL_OUT) }
                }
                HallowvaleCourse.Kind.BRIDGE -> forceMove(player, player.location, c.to, 0, 90, null, 819)
                HallowvaleCourse.Kind.WASHING_LINE -> forceMove(player, player.location, c.to, 0, 180, null, ANIM_BALANCE)
                HallowvaleCourse.Kind.TUNNEL -> {
                    animate(player, ANIM_CLIMB_DOWN)
                    queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) {
                        teleport(player, c.to)
                        animate(player, ANIM_CLIMB_UP)
                        return@queueScript stopExecuting(player)
                    }
                }
                HallowvaleCourse.Kind.RUBBLE -> forceMove(player, player.location, c.to, 0, 60, null, ANIM_CLIMB_OVER)
            }
            if (c.kind != HallowvaleCourse.Kind.RUBBLE) rewardXP(player, Skills.AGILITY, AGILITY_XP)
        }

        /** Whether this tile is near one of the three sickle markers on the castle wall. */
        fun nearMarker(player: Player, marker: Location) = player.location.z == marker.z && player.location.withinDistance(marker, 2)

        /** The walled-off corner of the laboratory where the book lies: no walking reaches it, Telekinetic Grab does. */
        @JvmStatic fun isBookTile(l: Location) = l.x == BOOK_TILE_X && l.y == BOOK_TILE_Y && l.z == 0

        /** The book behind the laboratory's damaged door, for a player who still needs it (per player, never public). */
        fun placeBook(player: Player) {
            if (stage(player) !in STATUE_KEYED until GOT_BOOK || DarknessOfHallowvale.ownsItem(player, HAEMALCHEMY)) return
            val tile = Location.create(BOOK_TILE_X, BOOK_TILE_Y, 0)
            if (GroundItemManager.get(HAEMALCHEMY, tile, player) == null) produceGroundItem(player, HAEMALCHEMY, 1, tile)
        }
    }

    private fun scenery(node: core.game.node.Node) = node as Scenery

    override fun defineListeners() {
        // ---------------------------------------------------------------- Burgh de Rott's boathouse
        on(intArrayOf(12944, 17953), IntType.SCENERY, "search") { player, node -> searchBoat(player, node); true }
        on(17954, IntType.SCENERY, "search") { player, _ -> sendDialogue(player, "This boat has been mended."); true }
        on(17954, IntType.SCENERY, "push") { player, node ->
            if (stage(player) < CHUTE_FIXED && !done(player)) {
                sendDialogue(player, "The chute down to the sea looks like it will break the boat if used.")
                return@on true
            }
            lock(player, 4)
            animate(player, ANIM_PUSH)
            queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) {
                setAttribute(player, ATTR_BOAT_PUSHED, true)
                syncVarbits(player)
                sendMessage(player, "The boat slides down the chute and lands in the water with a splash.")
                return@queueScript stopExecuting(player)
            }
            true
        }
        on(intArrayOf(12947, 17956, 17957), IntType.SCENERY, "look-at") { player, _ -> lookAtChute(player); true }
        onUseWith(IntType.SCENERY, PLANK, 12944, 17953) { player, _, _ -> fixBoat(player); true }
        onUseWith(IntType.SCENERY, PLANK, 12947, 17956) { player, _, _ -> fixChute(player); true }
        on(intArrayOf(12945, 17955), IntType.SCENERY, "board") { player, node ->
            if (node.location.x < 3560 && done(player)) {
                sendDialogueOptions(player, "Where to?", "Meiyerditch's wall.", "Ver Sinhaza.")
                addDialogueAction(player) { p, button ->
                    if (button == 2) landInMeiyerditch(p) else sail(p, Lobby.OUTSIDE, "You moor the boat below the castle and climb up to its courtyard.")
                }
            } else if (node.location.x < 3560) landInMeiyerditch(player)
            else sail(player, DarknessOfHallowvale.BURGH_LANDING, null)
            true
        }
        setDest(IntType.SCENERY, intArrayOf(17955, 17958, 17959, 17961), "board", "jump-onto", "climb-up") { entity, node ->
            if (node.location.x < 3560) node.location else if (node.location.x > 3650) Lobby.LANDING else entity.location
        }

        // ---------------------------------------------------------------- the foot of Meiyerditch's wall
        on(intArrayOf(17958, 17961), IntType.SCENERY, "jump-onto") { player, node ->
            if (node.id == 17961) { sail(player, DarknessOfHallowvale.BURGH_LANDING, null); return@on true }
            lock(player, 2); animate(player, ANIM_JUMP_START)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3605, 3163, 1)); animate(player, ANIM_JUMP_END); stopExecuting(player) }
            true
        }
        on(17959, IntType.SCENERY, "climb-up") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_UP)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, DarknessOfHallowvale.WALL_TOP); stopExecuting(player) }
            true
        }
        on(17960, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_DOWN)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3605, 3163, 1)); stopExecuting(player) }
            true
        }
        setDest(IntType.SCENERY, intArrayOf(17960), "climb-down") { _, _ -> DarknessOfHallowvale.WALL_TOP }

        // the weak floorboards on the entry wall, and back up from the passage
        on(intArrayOf(18122, 18033), IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "These floorboards look a little weak near to the wall.")
            addDialogueAction(player) { p, _ -> p.dialogueInterpreter.sendOptions("Kick them?", "Yes.", "No.")
                addDialogueAction(p) { p2, button -> if (button == 2) kickFloorboards(p2) } }
            true
        }
        on(intArrayOf(18122, 18033), IntType.SCENERY, "kick-down") { player, _ -> kickFloorboards(player); true }
        on(intArrayOf(18122, 18034), IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_DOWN)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3588, 3173, 0)); stopExecuting(player) }
            true
        }
        on(intArrayOf(18124, 18036), IntType.SCENERY, "climb-up") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_UP)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3590, 3173, 1)); stopExecuting(player) }
            true
        }
        setDest(IntType.SCENERY, intArrayOf(18122, 18033, 18034), "search", "kick-down", "climb-down") { _, _ -> Location.create(3590, 3173, 1) }

        // ---------------------------------------------------------------- the sickle route ([HallowvaleCourse])
        for ((key, list) in HallowvaleCourse.CROSSINGS.groupBy { it.id to it.option }) {
            on(key.first, IntType.SCENERY, key.second) { player, _ ->
                val c = HallowvaleCourse.find(key.first, key.second, player.location) ?: return@on true
                if (c.kind == HallowvaleCourse.Kind.RUBBLE && c.id == 18037 && stage(player) in ARRIVED until IN_CITY) DarknessOfHallowvale.setStage(player, IN_CITY)
                cross(player, c)
                true
            }
            setDest(IntType.SCENERY, intArrayOf(key.first), key.second) { entity, _ ->
                list.minByOrNull { it.from.getDistance(entity.location) }!!.from
            }
        }
        for (w in HallowvaleCourse.PUSH_WALLS) {
            on(intArrayOf(w.wrapper, w.wall), IntType.SCENERY, "push") { player, _ ->
                lock(player, 3)
                animate(player, ANIM_PUSH)
                setVarbit(player, w.varbit, 1)
                queueScript(player, 2, core.game.interaction.QueueStrength.SOFT) {
                    setAttribute(player, ATTR_WALLS, getAttribute(player, ATTR_WALLS, 0) or (1 shl w.bit))
                    setVarbit(player, w.varbit, 2)
                    // "push the wall and go across the gap": the fallen wall is walked straight away
                    HallowvaleCourse.CROSSINGS.firstOrNull { it.kind == HallowvaleCourse.Kind.BRIDGE && it.from == w.standAt }?.let { cross(player, it) }
                    return@queueScript stopExecuting(player)
                }
                true
            }
            setDest(IntType.SCENERY, intArrayOf(w.wrapper, w.wall), "push") { _, _ -> w.standAt }
        }

        // the first ladder of the route: lost without Ral's directions
        on(17974, IntType.SCENERY, "climb-up") { player, node ->
            if (node.location == Location.create(3595, 3204, 0) && stage(player) < FOLLOW_SYMBOLS && !done(player)) {
                sendDialogue(player, "You're pretty sure you'll get lost if you start exploring like this. Perhaps you should first ask someone where to go.")
            } else ClimbActionHandler.climbLadder(player, scenery(node), "climb-up")
            true
        }
        // shelves climb like ladders, and count as obstacles
        on(intArrayOf(18086, 18095, 18105, 18108), IntType.SCENERY, "climb-up") { player, node ->
            ClimbActionHandler.climbLadder(player, scenery(node), "climb-up"); rewardXP(player, Skills.AGILITY, AGILITY_XP); true
        }
        on(intArrayOf(18087, 18096, 18106, 18107), IntType.SCENERY, "climb-down") { player, node ->
            ClimbActionHandler.climbLadder(player, scenery(node), "climb-down"); rewardXP(player, Skills.AGILITY, AGILITY_XP); true
        }
        on(intArrayOf(17977, 17979), IntType.SCENERY, "climb-up", "climb-down") { player, _ ->
            sendMessage(player, "These stairs appear broken. It would be too dangerous to climb these."); true
        }

        // the trapdoor table north-west of Ral's house
        on(intArrayOf(18083, 18059, 18084, 18062), IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, ATTR_TABLE, 0) == 0) { setAttribute(player, ATTR_TABLE, 1); syncVarbits(player) }
            sendMessage(player, "You search the table and find there is a trapdoor underneath."); true
        }
        on(intArrayOf(18060, 18063), IntType.SCENERY, "open") { player, _ ->
            setAttribute(player, ATTR_TABLE, 2); syncVarbits(player)
            sendMessage(player, "You open the trapdoor."); true
        }
        setDest(IntType.SCENERY, intArrayOf(18083, 18059, 18084, 18062, 18060, 18063), "search", "open") { _, _ -> Location.create(3598, 3215, 0) }

        // the locked door north of Ral's: the key in the pots
        on(18065, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the pots.")
            if (getAttribute(player, ATTR_DOOR, false) || inInventory(player, DOOR_KEY)) sendMessage(player, "You find nothing of interest.")
            else if (addItem(player, DOOR_KEY)) sendItemDialogue(player, DOOR_KEY, "You find a key.")
            true
        }
        on(18091, IntType.SCENERY, "open") { player, node -> lockedDoor(player, scenery(node)); true }
        onUseWith(IntType.SCENERY, DOOR_KEY, 18091) { player, _, with -> lockedDoor(player, with as Scenery); true }

        // the doors with the shortcut key's symbol, in sectors one and two (and by the hideout)
        on(17973, IntType.SCENERY, "open") { player, node ->
            if (content.quest.KeyRing.hasKey(player, SHORTCUT_KEY)) DoorActionHandler.handleAutowalkDoorWithLocation(player, scenery(node), DoorActionHandler.getEndLocation(player, scenery(node)))
            else sendDialogue(player, "This door is locked.")
            true
        }

        // the ladder top: on the wall upstairs, onto the broken ladder below
        on(intArrayOf(18115, 18066, 18067), IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the wall...")
            if (getAttribute(player, ATTR_LADDER_TOP, 0) == 0 && !inInventory(player, LADDER_TOP)) {
                if (addItem(player, LADDER_TOP)) { setAttribute(player, ATTR_LADDER_TOP, 1); syncVarbits(player); sendItemDialogue(player, LADDER_TOP, "You find the topmost part of a ladder.") }
            } else sendMessage(player, "You find nothing of interest.")
            true
        }
        on(intArrayOf(18116, 18068), IntType.SCENERY, "search") { player, _ -> fixLadder(player); true }
        onUseWith(IntType.SCENERY, LADDER_TOP, 18116, 18068) { player, _, _ -> fixLadder(player); true }
        on(18069, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_DOWN)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3630, 3240, 0)); stopExecuting(player) }
            true
        }

        // ---------------------------------------------------------------- the hideout's latched wall, decorated wall and rug
        on(17980, IntType.SCENERY, "search") { player, _ -> latchText(player); true }
        on(17980, IntType.SCENERY, "push") { player, node ->
            if (!getAttribute(player, ATTR_LATCH, false) && !done(player)) { latchText(player); return@on true }
            val inside = player.location.y < node.location.y
            lock(player, 3); animate(player, ANIM_PUSH)
            forceMove(player, player.location, if (inside) Location.create(3640, 3253, 0) else Location.create(3640, 3252, 0), 15, 60, null, 819)
            if (!inside && stage(player) in FOLLOW_SYMBOLS until FOUND_HIDEOUT) DarknessOfHallowvale.setStage(player, FOUND_HIDEOUT)
            true
        }
        onUseWith(IntType.SCENERY, intArrayOf(KNIFE, 5605, SILVER_SICKLE, SILVER_SICKLE_B), 17980) { player, used, _ ->
            val (prep, done) = when (used.id) {
                SILVER_SICKLE -> "You prepare to use your sickle to unhook the latch." to "You use your silver sickle to unhook the latch."
                SILVER_SICKLE_B -> "You prepare to use your blessed sickle to unhook the latch." to "You use your blessed silver sickle to unhook the latch."
                else -> "You prepare to use your knife to unhook the latch." to "You use your knife to unhook the latch."
            }
            sendItemDialogue(player, used.id, prep)
            lock(player, 4)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { stage ->
                if (stage == 0) { closeDialogue(player); animate(player, ANIM_FIDDLE); return@queueScript delayScript(player, 3) }
                setAttribute(player, ATTR_LATCH, true)
                sendItemDialogue(player, used.id, done)
                return@queueScript stopExecuting(player)
            }
            true
        }
        on(intArrayOf(18146, 18144), IntType.SCENERY, "press") { player, _ ->
            animate(player, ANIM_PUSH)
            setAttribute(player, ATTR_PRESSED, true); syncVarbits(player)
            sendMessage(player, "You press the decorated wall and hear a click nearby.")
            true
        }
        on(intArrayOf(18146, 18144, 18145), IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "The wall is decorated with the Myreque's silver sickle."); true
        }
        on(intArrayOf(18120, 17984), IntType.SCENERY, "open") { player, _ ->
            setAttribute(player, ATTR_RUG, true); syncVarbits(player); sendMessage(player, "You pull back the rug to reveal a trapdoor."); true
        }
        on(intArrayOf(18120, 17985), IntType.SCENERY, "close") { player, _ ->
            setAttribute(player, ATTR_RUG, false); syncVarbits(player); true
        }
        on(intArrayOf(18120, 17985), IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_DOWN)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) {
                teleport(player, DarknessOfHallowvale.HIDEOUT_LANDING)
                if (stage(player) in FOLLOW_SYMBOLS until IN_HIDEOUT) DarknessOfHallowvale.setStage(player, IN_HIDEOUT)
                stopExecuting(player)
            }
            true
        }
        on(17986, IntType.SCENERY, "climb-up") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_UP)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3639, 3250, 0)); stopExecuting(player) }
            true
        }
        on(17987, IntType.SCENERY, "search") { player, _ -> sendMessage(player, "You search the boxes but find nothing of interest."); true }

        // ---------------------------------------------------------------- the wall route to Castle Drakan
        on(18056, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) >= SEE_SAFALAAN || done(player)) {
                sendDialogue(player, "You notice that the rocks seem to move. You push them in and hear a mechanical click.")
                setAttribute(player, "/save:hallowvale:rocks", true)
                if (stage(player) == SEE_SAFALAAN) DarknessOfHallowvale.setStage(player, ROCKS_SEARCHED)
            } else sendPlayerDialogue(player, "Interesting... It looks like this section of the wall has been tampered with.")
            true
        }
        on(18056, IntType.SCENERY, "look-at") { player, _ ->
            sendPlayerDialogue(player, "Interesting... It looks like this section of the wall has been tampered with."); true
        }
        on(18054, IntType.SCENERY, "open") { player, node ->
            when {
                getAttribute(player, "/save:hallowvale:rocks", false) || stage(player) >= ROCKS_SEARCHED || done(player) ->
                    forceMove(player, player.location, if (player.location.y < node.location.y) Location.create(3589, 3215, 0) else Location.create(3589, 3214, 0), 15, 60, null, 819)
                stage(player) >= SEE_SAFALAAN -> sendDialogue(player, "You try to open it, but it seems to be stuck fast. You seem to remember Vertida telling you something about nearby rocks?")
                else -> sendDialogue(player, "You try to open it, but it seems to be stuck fast.")
            }
            true
        }

        // ---------------------------------------------------------------- Safalaan's sketches: charcoal on papyrus at a marker
        // the one owner of this pair: While Guthix Sleeps' sketch of the spy is asked first (a second registration is skipped)
        onUseWith(IntType.ITEM, CHARCOAL, PAPYRUS) { player, _, _ ->
            if (content.quest.whileguthixsleeps.WgsCastle.sketching(player)) content.quest.whileguthixsleeps.WgsCastle.sketch(player)
            else sketch(player)
            true
        }

        // ---------------------------------------------------------------- the fireplace and the portrait in sector three
        on(18039, IntType.SCENERY, "look-at") { player, _ ->
            if (inInventory(player, FIREPLACE_MESSAGE) || stage(player) >= MESSAGE_SHOWN)
                sendDialogue(player, "This fireplace looks pretty old. It certainly hasn't been dusted recently. You see a loose tile with an empty compartment behind it.")
            else sendDialogue(player, "This fireplace looks pretty old. It certainly hasn't been dusted recently. You see a loose tile and some scratch marks where a sharp instrument has been used.")
            true
        }
        onUseWith(IntType.SCENERY, intArrayOf(KNIFE, 5605), 18039) { player, _, _ ->
            when {
                inInventory(player, FIREPLACE_MESSAGE) -> sendDialogue(player, "You've already levered the loose tile away. There is nothing else to use a knife on here.")
                stage(player) < SARIUS_SPOKE -> sendMessage(player, "Nothing interesting happens.")
                stage(player) >= MESSAGE_SHOWN && done(player) -> sendDialogue(player, "You've already levered the loose tile away. There is nothing else to use a knife on here.")
                addItem(player, FIREPLACE_MESSAGE) -> { animate(player, ANIM_SLASH); sendItemDialogue(player, FIREPLACE_MESSAGE, "You carefully use your knife on the loose tile and find a message hidden behind it.") }
                else -> sendMessage(player, "You don't have enough inventory space.")
            }
            true
        }
        onUseWith(IntType.SCENERY, intArrayOf(SILVER_SICKLE, SILVER_SICKLE_B), 18039) { player, used, _ ->
            if (inInventory(player, FIREPLACE_MESSAGE)) sendDialogue(player, "You've already levered the loose tile away.")
            else sendItemDialogue(player, used.id, "Your sickle is the wrong shape for this. Maybe you should use something more conventional.")
            true
        }
        on(intArrayOf(18126, 18042, 18043, 18044), IntType.SCENERY, "look-at", "search") { player, _ -> lookAtPortrait(player); true }
        onUseWith(IntType.SCENERY, intArrayOf(KNIFE, 5605), 18126, 18042, 18043, 18044) { player, _, _ ->
            when {
                getAttribute(player, ATTR_PORTRAIT, 0) > 0 -> sendDialogue(player, "The painting has already been slashed.")
                stage(player) < SARIUS_SPOKE -> sendMessage(player, "Nothing interesting happens.")
                else -> {
                    animate(player, ANIM_SLASH)
                    if (addItem(player, LARGE_ORNATE_KEY)) { setAttribute(player, ATTR_PORTRAIT, 2); sendItemDialogue(player, LARGE_ORNATE_KEY, "You slash the painting and find a large ornate key hidden inside.") }
                    else { setAttribute(player, ATTR_PORTRAIT, 1); sendMessage(player, "You slash the painting, but have no room for what is inside.") }
                    syncVarbits(player)
                }
            }
            true
        }
        onUseWith(IntType.SCENERY, intArrayOf(SILVER_SICKLE, SILVER_SICKLE_B), 18126, 18042, 18043, 18044) { player, used, _ ->
            if (getAttribute(player, ATTR_PORTRAIT, 0) > 0) sendDialogue(player, "The painting has already been slashed.")
            else sendItemDialogue(player, used.id, "Your sickle is the wrong shape for this. Maybe you should use something more conventional.")
            true
        }

        // ---------------------------------------------------------------- the laboratory
        onUseWith(IntType.SCENERY, intArrayOf(KNIFE, 5605), 18125, 18040) { player, _, _ ->
            if (stage(player) >= MESSAGE_SHOWN || done(player)) {
                animate(player, ANIM_SLASH)
                setAttribute(player, ATTR_TAPESTRY, true); syncVarbits(player)
                sendItemDialogue(player, KNIFE, "You slash the tapestry down the middle.")
            } else sendDialogue(player, "You see no good reason to destroy this lovely looking tapestry.")
            true
        }
        on(intArrayOf(18125, 18041), IntType.SCENERY, "walk-through") { player, node ->
            if (!getAttribute(player, ATTR_TAPESTRY, false) && !done(player)) return@on true
            val south = player.location.y <= node.location.y
            forceMove(player, player.location, if (south) Location.create(3638, 3305, 0) else Location.create(3638, 3304, 0), 0, 60, null, 819)
            true
        }
        on(intArrayOf(18127, 18045, 18046), IntType.SCENERY, "search") { player, _ ->
            if (stage(player) >= STATUE_KEYED) sendItemDialogue(player, LARGE_ORNATE_KEY, "The statue seems to depict some sort of female vampyre. Her hands are lowered, holding an ornate golden key.")
            else sendDialogue(player, "The statue seems to depict some sort of female vampyre. Her hands are lifted up in the air as if they're holding something invisible. Closer inspection shows that the hands are smoother than other parts of the statue.")
            true
        }
        onUseWith(IntType.SCENERY, LARGE_ORNATE_KEY, 18127, 18045) { player, _, _ ->
            if (removeItem(player, LARGE_ORNATE_KEY)) {
                DarknessOfHallowvale.setStage(player, STATUE_KEYED)
                sendDialogue(player, "You carefully place the large ornate key into the statue's hands. You hear a grinding sound as the hands move downwards, then a mechanical click to the north.")
            }
            true
        }
        on(18047, IntType.SCENERY, "open") { player, node ->
            if (stage(player) >= STATUE_KEYED) DoorActionHandler.handleAutowalkDoorWithLocation(player, scenery(node), DoorActionHandler.getEndLocation(player, scenery(node)))
            else sendDialogue(player, "The door is securely locked.")
            true
        }
        onUseWith(IntType.SCENERY, LARGE_ORNATE_KEY, 18047) { player, _, _ ->
            sendMessage(player, "You insert the key into the lock but it gives you an electric shock.")
            impact(player, 10)
            true
        }
        on(18049, IntType.SCENERY, "climb-down") { player, _ ->
            if (stage(player) < STATUE_KEYED) { sendPlayerDialogue(player, "I don't think I have any reason to go down there."); return@on true }
            lock(player, 2); animate(player, ANIM_CLIMB_DOWN)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) {
                teleport(player, Location.create(3637, 9695, 0))
                if (stage(player) == STATUE_KEYED) DarknessOfHallowvale.setStage(player, IN_LAB)
                placeBook(player)
                stopExecuting(player)
            }
            true
        }
        on(18050, IntType.SCENERY, "climb-up") { player, _ ->
            lock(player, 2); animate(player, ANIM_CLIMB_UP)
            queueScript(player, 1, core.game.interaction.QueueStrength.SOFT) { teleport(player, Location.create(3643, 3306, 0)); stopExecuting(player) }
            true
        }
        on(18052, IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, ATTR_RUNECASE, false)) { sendMessage(player, "You search the rune case, but it appears to be empty."); return@on true }
            setAttribute(player, ATTR_RUNECASE, true); syncVarbits(player)
            addItemOrDrop(player, DarknessOfHallowvale.LAW_RUNE, 1); addItemOrDrop(player, DarknessOfHallowvale.FIRE_RUNE, 3)
            addItemOrDrop(player, DarknessOfHallowvale.AIR_RUNE, 3); addItemOrDrop(player, DarknessOfHallowvale.WATER_RUNE, 1)
            addItemOrDrop(player, DarknessOfHallowvale.MIND_RUNE, 1)
            sendDoubleItemDialogue(player, DarknessOfHallowvale.LAW_RUNE, DarknessOfHallowvale.AIR_RUNE, "You search the rune case and find some runes.")
            true
        }

        // ---------------------------------------------------------------- items
        on(HAEMALCHEMY, IntType.ITEM, "read") { player, _ -> sendItemDialogue(player, HAEMALCHEMY, "This book seems far too complex for you. Maybe Safalaan will know what to do with it."); true }
        on(DarknessOfHallowvale.SEALED_MESSAGE_ITEM, IntType.ITEM, "read") { player, _ ->
            sendItemDialogue(player, DarknessOfHallowvale.SEALED_MESSAGE_ITEM, "The message is sealed and addressed to Veliaf. It would be rude of you to open it."); true
        }
        on(DarknessOfHallowvale.VERTIDA_MESSAGE, IntType.ITEM, "read") { player, _ ->
            sendItemDialogue(player, DarknessOfHallowvale.VERTIDA_MESSAGE, "It's a short message from Vertida to Veliaf. It confirms that the Sanguinesti order of the Myreque is operational, but in need of support."); true
        }
        on(FIREPLACE_MESSAGE, IntType.ITEM, "read") { player, _ -> HallowvaleBooks.readFireplaceMessage(player); true }
        // the cache's own sketch screens: 455 north, 457 west, 456 south
        on(intArrayOf(SKETCH_1, SKETCH_2, SKETCH_3), IntType.ITEM, "look-at") { player, node ->
            openInterface(player, when (node.id) { SKETCH_1 -> SKETCH_NORTH_IFACE; SKETCH_2 -> SKETCH_WEST_IFACE; else -> SKETCH_SOUTH_IFACE }); true
        }
        on(intArrayOf(DarknessOfHallowvale.TOME_3, DarknessOfHallowvale.TOME_2, DarknessOfHallowvale.TOME_1), IntType.ITEM, "read") { player, node ->
            val tome = node.id
            setAttribute(player, "caller") { skill: Int, p: Player -> readTome(p, tome, skill) }
            p_openExperience(player)
            true
        }

        // ---------------------------------------------------------------- Paterdomus: the bush west of the temple steps
        on(intArrayOf(18121, 17989), IntType.SCENERY, "search") { player, _ ->
            if (stage(player) == SEARCH_BUSH) HallowvaleCutscenes.ambush(player)
            else sendMessage(player, "You search the bushes but find nothing.")
            true
        }

        // ---------------------------------------------------------------- the quest's people
        on(DarknessOfHallowvale.CITIZENS, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, CitizenDialogue()); true }
        on(DarknessOfHallowvale.CHILDREN, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, MeiyerditchChildDialogue()); true }
        on(DarknessOfHallowvale.OLD_MAN_RAL, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, OldManRalDialogue()); true }
        on(DarknessOfHallowvale.TRADER_SVEN, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, TraderSvenDialogue()); true }
        on(DarknessOfHallowvale.VERTIDA, IntType.NPC, "talk-to") { player, node -> if (!content.quest.legacyofseergaze.SeergazeHooks.talk(player, node as NPC)) talk(player, node, VertidaDialogue()); true } // Legacy of Seergaze first
        on(intArrayOf(DarknessOfHallowvale.SAFALAAN_WALLS, DarknessOfHallowvale.SAFALAAN_HIDEOUT, DarknessOfHallowvale.SAFALAAN), IntType.NPC, "talk-to") { player, node -> if (!content.quest.legacyofseergaze.SeergazeHooks.talk(player, node as NPC)) talk(player, node, SafalaanDialogue()); true } // Legacy of Seergaze first (4713)
        onUseWith(IntType.NPC, intArrayOf(SKETCH_1, SKETCH_2), DarknessOfHallowvale.SAFALAAN_WALLS, DarknessOfHallowvale.SAFALAAN_HIDEOUT, DarknessOfHallowvale.SAFALAAN) { player, _, _ ->
            if (stage(player) < SARIUS_SPOKE) sendNPCDialogue(player, DarknessOfHallowvale.SAFALAAN, "Sorry, but that item doesn't look genuine. I cannot accept it.")
            else sendMessage(player, "Perhaps you should talk to Safalaan.")
            true
        }
        onUseWith(IntType.NPC, FIREPLACE_MESSAGE, DarknessOfHallowvale.SAFALAAN_WALLS, DarknessOfHallowvale.SAFALAAN_HIDEOUT, DarknessOfHallowvale.SAFALAAN) { player, _, with ->
            if (stage(player) > MESSAGE_SHOWN || stage(player) == MESSAGE_SHOWN) {
                sendItemDialogue(player, FIREPLACE_MESSAGE, "You show the message to Safalaan.")
                addDialogueAction(player) { p, _ -> sendNPCDialogue(p, DarknessOfHallowvale.SAFALAAN, "Yes, you've shown me this before. It's an interesting message and it's really great that you found it. Please keep it so that it will help you to locate the laboratory.") }
            } else talk(player, with as NPC, SafalaanDialogue())
            true
        }
        on(intArrayOf(DarknessOfHallowvale.SARIUS_WRAPPER, DarknessOfHallowvale.SARIUS), IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, SariusDialogue()); true }
        on(DarknessOfHallowvale.VYREWATCH, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (npc.properties.combatPulse.isAttacking) sendMessage(player, "This vyrewatch is attacking you!")
            else if (getAttribute(npc, "hallowvale:fed", 0) > core.game.world.GameWorld.ticks) sendMessage(player, "This vyrewatch looks busy.")
            else talk(player, npc, VyrewatchTalkDialogue())
            true
        }
        on(DarknessOfHallowvale.MINERS, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, MeiyerditchMinerDialogue()); true }
        on(DarknessOfHallowvale.MINE_GUARDS, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, MineGuardDialogue()); true }
        on(DarknessOfHallowvale.JUVENILES + DarknessOfHallowvale.JUVINATES, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, StreetVampyreDialogue()); true }
        on(DarknessOfHallowvale.CATS, IntType.NPC, "talk-to") { player, node ->
            if (inEquipment(player, 4677)) talk(player, node as NPC, MeiyerditchCatDialogue()) else sendChat(node as NPC, "Miaoww!")
            true
        }

        // ---------------------------------------------------------------- the daeyalt mine
        on(17962, IntType.SCENERY, "mine") { player, _ -> Vyrewatch.mine(player); true }
        on(17962, IntType.SCENERY, "prospect") { player, _ -> sendMessage(player, "This rock contains daeyalt."); true }
        on(intArrayOf(18119, 17966, 17967, 17968, 17969), IntType.SCENERY, "search") { player, _ -> Vyrewatch.fillCart(player); true }
        onUseWith(IntType.SCENERY, DarknessOfHallowvale.DAEYALT_ORE, 18119, 17966, 17967, 17968, 17969) { player, _, _ -> Vyrewatch.fillCart(player); true }
    }

    private fun talk(player: Player, npc: NPC, dialogue: DialogueLabeller) = DialogueLabeller.open(player, dialogue, npc)

    private fun p_openExperience(player: Player) {
        player.interfaceManager.open(core.game.component.Component(content.interfaces.ExperienceInterface.COMPONENT_ID))
    }

    /** A tome of experience page: 2,000 XP in any skill of level 30 or more, three pages to a tome. */
    private fun readTome(player: Player, tome: Int, skill: Int) {
        if (getStatLevel(player, skill) < 30) { sendMessage(player, "You need at least level 30 in that skill to gain experience from this tome."); return }
        if (!removeItem(player, tome)) return
        val read = DarknessOfHallowvale.pagesRead(player)
        if (read >= 3) { sendMessage(player, "You have read every page of this tome. It crumbles to dust."); return }
        setAttribute(player, DarknessOfHallowvale.ATTR_TOME_PAGES, read + 1)
        when (tome) {
            DarknessOfHallowvale.TOME_3 -> addItem(player, DarknessOfHallowvale.TOME_2)
            DarknessOfHallowvale.TOME_2 -> addItem(player, DarknessOfHallowvale.TOME_1)
            else -> { setAttribute(player, "/save:hallowvale:tome-used", true); sendMessage(player, "You have read the last page of the tome. It crumbles to dust.") }
        }
        rewardXP(player, skill, 2000.0)
    }

    private fun searchBoat(player: Player, node: core.game.node.Node) {
        if (stage(player) == 0) { sendDialogue(player, "This boat looks pretty broken."); return }
        if (stage(player) >= BOAT_FIXED || done(player)) { sendDialogue(player, "This boat has been mended."); return }
        sendDialogue(player, "This boat looks pretty broken and is in need of a serious overhaul.")
        addDialogueAction(player) { p, _ ->
            p.dialogueInterpreter.sendOptions("Fix the boat?", "Yes.", "No.")
            addDialogueAction(p) { p2, button -> if (button == 2) fixBoat(p2) else closeDialogue(p2) }
        }
    }

    private fun lookAtChute(player: Player) {
        when {
            stage(player) >= CHUTE_FIXED || done(player) -> sendDialogue(player, "The chute has been mended.")
            stage(player) < BOAT_FIXED -> sendDialogue(player, "This chute looks to be in pretty poor condition.")
            else -> {
                sendDialogue(player, "This chute looks to be in pretty poor condition. You don't think you'll get the boat down it in this state.")
                addDialogueAction(player) { p, _ ->
                    p.dialogueInterpreter.sendOptions("Fix the chute?", "Yes.", "No.")
                    addDialogueAction(p) { p2, button -> if (button == 2) fixChute(p2) else closeDialogue(p2) }
                }
            }
        }
    }

    private fun mend(player: Player, what: String): Boolean {
        if (!DarknessOfHallowvale.hasHammer(player) || !inInventory(player, PLANK) || !DarknessOfHallowvale.hasNails(player)) {
            sendDoubleItemDialogue(player, PLANK, 1539, "You do not have the required items to do that. You need a hammer, a plank and 4 nails of any kind.")
            return false
        }
        if (!removeItem(player, PLANK) || !DarknessOfHallowvale.removeNails(player)) return false
        animate(player, ANIM_HAMMER)
        sendDoubleItemDialogue(player, PLANK, 1539, "You use a plank and some nails to fix the $what.")
        return true
    }

    private fun fixBoat(player: Player) {
        if (stage(player) != STARTED) { if (stage(player) >= BOAT_FIXED) sendDialogue(player, "This boat has been mended.") else sendDialogue(player, "This boat looks pretty broken."); return }
        if (mend(player, "boat")) DarknessOfHallowvale.setStage(player, BOAT_FIXED)
    }

    private fun fixChute(player: Player) {
        if (stage(player) != BOAT_FIXED) { lookAtChute(player); return }
        if (mend(player, "chute")) DarknessOfHallowvale.setStage(player, CHUTE_FIXED)
    }

    private fun kickFloorboards(player: Player) {
        closeDialogue(player)
        if (stage(player) < ARRIVED && !done(player)) { sendMessage(player, "Nothing interesting happens."); return }
        animate(player, ANIM_KICK)
        setAttribute(player, ATTR_FLOORBOARDS, true)
        syncVarbits(player)
        sendMessage(player, "You kick in the weak floorboards.")
    }

    private fun lockedDoor(player: Player, door: Scenery) {
        if (getAttribute(player, ATTR_DOOR, false)) {
            DoorActionHandler.handleAutowalkDoorWithLocation(player, door, DoorActionHandler.getEndLocation(player, door))
            return
        }
        if (!removeItem(player, DOOR_KEY)) { sendDialogue(player, "This door is locked."); return }
        setAttribute(player, ATTR_DOOR, true)
        syncVarbits(player)
        sendItemDialogue(player, DOOR_KEY, "You use the key you found to unlock the door. The key seems to be stuck in the lock.")
    }

    private fun fixLadder(player: Player) {
        if (getAttribute(player, ATTR_LADDER_TOP, 0) == 2) return
        if (removeItem(player, LADDER_TOP)) {
            setAttribute(player, ATTR_LADDER_TOP, 2); syncVarbits(player)
            sendItemDialogue(player, LADDER_TOP, "You attach the top of the ladder to the bottom.")
        } else sendDialogue(player, "This ladder looks like it's missing the top part. It looks too dangerous to climb down from here.")
    }

    private fun latchText(player: Player) {
        if (getAttribute(player, ATTR_LATCH, false)) sendMessage(player, "The latch has been unhooked. The wall should push open.")
        else sendDialogue(player, "You push the wall and nothing happens. However, you notice that there is a latch mechanism holding it in place. You think a thin blade might unhook the latch.")
    }

    private fun lookAtPortrait(player: Player) {
        when (getAttribute(player, ATTR_PORTRAIT, 0)) {
            0 -> {
                openInterface(player, PAINTING_IFACE)
                sendDialogue(player, "This painting is a little odd. It seems to depict the statue of a female vampyre holding a key.")
            }
            1 -> if (addItem(player, LARGE_ORNATE_KEY)) {
                setAttribute(player, ATTR_PORTRAIT, 2); syncVarbits(player)
                sendItemDialogue(player, LARGE_ORNATE_KEY, "There's a large ornate key hidden inside the painting. You take it.")
            } else sendMessage(player, "You don't have enough inventory space.")
            else -> if (stage(player) < STATUE_KEYED && !DarknessOfHallowvale.ownsItem(player, LARGE_ORNATE_KEY) && addItem(player, LARGE_ORNATE_KEY))
                sendItemDialogue(player, LARGE_ORNATE_KEY, "There's a large ornate key hidden inside the painting. You take it.")
            else sendDialogue(player, "This painting has been slashed. It looks like something was once hidden inside it. It's empty now though.")
        }
    }

    /** Charcoal on papyrus at one of the three sickle markers, in Safalaan's order: north, west, south. */
    private fun sketch(player: Player) {
        val s = stage(player)
        val given = getAttribute(player, ATTR_SKETCHES_GIVEN, false) || done(player)
        val marker = when {
            nearMarker(player, HallowvaleCourse.NORTH_MARKER) -> 1
            nearMarker(player, HallowvaleCourse.WEST_MARKER) -> 2
            nearMarker(player, HallowvaleCourse.SOUTH_MARKER) -> 3
            else -> 0
        }
        if (marker == 0 || s < SKETCHING || given) { sendMessage(player, "Nothing interesting happens."); return }
        val item = intArrayOf(0, SKETCH_1, SKETCH_2, SKETCH_3)[marker]
        if (inInventory(player, item)) {
            sendItemDialogue(player, item, "You already have a sketch of the castle from this angle; you don't need a second one.")
            return
        }
        when (marker) {
            1 -> drawSketch(player, item, "You make a sketch of the northern approach.") { DarknessOfHallowvale.setStage(player, NORTH_SKETCHED) }
            2 -> when {
                s < NORTH_SKETCHED -> sendPlayerDialogue(player, "Safalaan asked me to sketch the north side first.")
                s == NORTH_SKETCHED -> { sendMessage(player, "You start sketching..."); HallowvaleCutscenes.vampyres(player) }
                else -> drawSketch(player, item, "You make the sketch of the western approach.") {}
            }
            else -> when {
                s < NORTH_SKETCHED -> sendPlayerDialogue(player, "Safalaan asked me to sketch the north side first.")
                s == NORTH_SKETCHED -> sendPlayerDialogue(player, "I need to make a sketch of the western face of the castle.")
                s == WEST_SKETCHED || s == VANSTROM -> { sendMessage(player, "You start sketching..."); HallowvaleCutscenes.vanstrom(player) }
                s == KNOCKED_OUT -> HallowvaleCutscenes.sariusArrives(player)
                else -> drawSketch(player, item, "You make the sketch of the southern approach.") {}
            }
        }
    }

    private fun drawSketch(player: Player, item: Int, message: String, after: () -> Unit) {
        sendMessage(player, "You start sketching...")
        lock(player, 4)
        animate(player, ANIM_SKETCH)
        queueScript(player, 3, core.game.interaction.QueueStrength.SOFT) {
            if (removeItem(player, PAPYRUS) && addItem(player, item)) { sendMessage(player, message); after() }
            return@queueScript stopExecuting(player)
        }
    }
}

/**
 * Veliaf Hurtz is In Search of the Myreque's man, and In Search of the Myreque's listener owns his Talk-to (a second
 * registration would get a listener class refused). That listener calls [talk] first, after Legacy of Seergaze's.
 */
object HallowvaleVeliaf {
    /** Veliaf's Darkness of Hallowvale conversation, from In Aid of the Myreque's completion on. */
    @JvmStatic fun talk(player: Player, npc: NPC): Boolean {
        if (!isQuestComplete(player, Quests.IN_AID_OF_THE_MYREQUE) && stage(player) == 0) return false
        DialogueLabeller.open(player, VeliafHallowvaleDialogue(), npc)
        return true
    }
}

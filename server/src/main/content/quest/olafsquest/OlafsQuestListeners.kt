package content.quest.olafsquest

import content.data.Quests
import content.data.skill.SkillingTool
import content.quest.olafsquest.OlafsQuest.Companion.BARREL
import content.quest.olafsquest.OlafsQuest.Companion.BARREL_GROUND
import content.quest.olafsquest.OlafsQuest.Companion.CARVINGS
import content.quest.olafsquest.OlafsQuest.Companion.COMPLETE
import content.quest.olafsquest.OlafsQuest.Companion.DAMP_PLANKS
import content.quest.olafsquest.OlafsQuest.Companion.DELIVERED
import content.quest.olafsquest.OlafsQuest.Companion.FIRE_LIT
import content.quest.olafsquest.OlafsQuest.Companion.KEYS
import content.quest.olafsquest.OlafsQuest.Companion.MAP
import content.quest.olafsquest.OlafsQuest.Companion.MAP_ITEM
import content.quest.olafsquest.OlafsQuest.Companion.OLAF
import content.quest.olafsquest.OlafsQuest.Companion.PARCHMENT
import content.quest.olafsquest.OlafsQuest.Companion.PLANKS
import content.quest.olafsquest.OlafsQuest.Companion.ROPE_GROUND
import content.quest.olafsquest.OlafsQuest.Companion.STARTED
import content.quest.olafsquest.OlafsQuest.Companion.ULFRIC_SLAIN
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_DISK_BOTTOM
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_DISK_LEFT
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_DISK_RIGHT
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_DISK_TOP
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_FALLS
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_INGRID
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_READ_NOTE
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_TREASURE
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_ULFRIC
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_VOLF
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_WALKWAY_1
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_WALKWAY_2
import content.quest.olafsquest.OlafsQuest.Companion.VARBIT_WALL_OPEN
import content.quest.olafsquest.OlafsQuest.Companion.WINDSWEPT_LOGS
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.net.packet.PacketRepository
import core.net.packet.context.BuildSceneryContext
import core.net.packet.out.ConstructScenery
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Olaf's Quest's objects, items and interfaces: the windswept tree, Olaf's embers, Sven's map and the parchment, the
 * cavern's barrels, rope and keys, the exit boulder, the picture wall and its lever puzzle (interface 253), the walkway's
 * gaps, the gate and its lock (interface 252), and the chest in the wreck.
 */
class OlafsQuestListeners : InteractionListener, InterfaceListener {

    companion object {
        const val WINDSWEPT_TREE = 18137
        const val FIRE = 14172          // varbit 3537: 14169 fire, 14171 embers
        const val EMBERS = 14171
        const val PICTURE_WALL = 23156
        const val GAP_1 = 23213          // the walkway's first gap, 2722,10168
        const val GAP_2 = 23214          // the second, 2724,10168
        const val GATE = 23216
        const val CHEST = 14197
        const val BOULDER = 3708
        const val BOULDER_ROLLED = 3709

        const val LOCK_IFACE = 252
        const val WALL_IFACE = 253
        const val MAP_IFACE = 254
        const val PARCHMENT_IFACE = 255

        // Animations by their frame groups in dump.seq (the cavern's set is 6112-6131): see the report's guessed ids
        const val OLAF_CARVE_ANIM = 6122
        const val SLIP_ANIM = 6124
        const val PUSH_ANIM = 6131
        const val BOULDER_ROLL_ANIM = 6121
        const val SOUND_FALL_INTO_CAVE = 3553
        const val SOUND_ROLL_BOULDER = 3554
        const val SOUND_SPLASH = 3555
        const val SOUND_ULFRIC_RISE = 3556

        val CAVE_LANDING: Location = Location.create(2697, 10119, 0)
        val OUTSIDE_EXIT: Location = Location.create(2729, 3733, 0)
        /** Washed up after a fall from the walkway: on the shore just north of Olaf. */
        val SHORE: Location = Location.create(2727, 3732, 0)
        val WALL_EAST: Location = Location.create(2707, 10147, 0)
        val WALL_WEST: Location = Location.create(2706, 10147, 0)
        val GATE_WEST: Location = Location.create(2725, 10168, 0)
        val GATE_EAST: Location = Location.create(2726, 10168, 0)
        /** Ulfric rises beside his gravestone (2744,10160). */
        val ULFRIC_RISES: Location = Location.create(2745, 10160, 0)
        /** The wreck's coast and the shallow cave behind it: where Ulfric fights (the quest helper's third area). */
        val WRECK_AREA = ZoneBorders(2726, 10154, 2749, 10170)
        const val ATTR_ULFRIC = "olaf:ulfric"

        /** The lock interface's five holes (components 9 to 13) and the key whose handle fits each. */
        val LOCK_BUTTONS = mapOf(9 to 11040, 10 to 11039, 11 to 11041, 12 to 11042, 13 to 11043)

        /** Pulled in the order right, top, left, bottom, these four turn every disk upright (each turns two disks a quarter). */
        val SCRAMBLE = mapOf(VARBIT_DISK_RIGHT to 3, VARBIT_DISK_BOTTOM to 2, VARBIT_DISK_LEFT to 1, VARBIT_DISK_TOP to 2)
        /** Lever component to the two disks it turns: right (L, R), top (T, L), left (L, B), bottom (T, B). */
        val LEVERS = mapOf(
            7 to intArrayOf(VARBIT_DISK_LEFT, VARBIT_DISK_RIGHT),
            8 to intArrayOf(VARBIT_DISK_TOP, VARBIT_DISK_LEFT),
            9 to intArrayOf(VARBIT_DISK_LEFT, VARBIT_DISK_BOTTOM),
            10 to intArrayOf(VARBIT_DISK_TOP, VARBIT_DISK_BOTTOM)
        )
        const val LEVER_CONFIRM = 11
        /** Disk varbit to the component that draws it. */
        val DISK_COMPONENTS = mapOf(VARBIT_DISK_RIGHT to 3, VARBIT_DISK_TOP to 4, VARBIT_DISK_LEFT to 5, VARBIT_DISK_BOTTOM to 6)

        fun stage(player: Player) = OlafsQuest.stage(player)
        fun done(player: Player) = isQuestComplete(player, Quests.OLAFS_QUEST)
        fun keyOf(player: Player): Int? = KEYS.firstOrNull { inInventory(player, it) }
        /** On the gate's west tile, where its lock is turned. */
        fun atGate(player: Player): Boolean = player.location == GATE_WEST

        /** After either gift: both given moves the quest on to Olaf's cold camp. */
        @JvmStatic
        fun checkDelivered(player: Player) {
            if (stage(player) == CARVINGS && getVarbit(player, VARBIT_INGRID) == 1 && getVarbit(player, VARBIT_VOLF) == 1) OlafsQuest.setStage(player, DELIVERED)
        }

        // ---- the cavern's way in (SlayerPlugin's dig spots by the windswept tree) ----

        /** Sven's map shows the spot: dig in once Olaf has given it. */
        @JvmStatic
        fun mayDig(player: Player): Boolean = stage(player) >= MAP

        @JvmStatic
        fun fallIntoCave(player: Player) {
            playAudio(player, SOUND_FALL_INTO_CAVE)
            player.teleport(CAVE_LANDING)
            sendMessage(player, "You dig a hole...")
            sendMessage(player, "...and fall into a dark and slimy pit!")
            stun(player, 4, false)
        }

        // ---- the walkway and its falls ----

        /** Each step on the rotten walkway (Mod Ash, 2020): Agility x 0.86 + 32.47 percent, 2.4 more for every fall so far. */
        fun stepChance(player: Player): Double =
            getStatLevel(player, Skills.AGILITY) * 0.86 + 32.47 + getVarbit(player, VARBIT_FALLS) * 2.4

        fun fall(player: Player, message: String) {
            if (getAttribute(player, "olaf:falling", false)) return
            setAttribute(player, "olaf:falling", true)
            closeInterface(player) // the gate's lock, open as the barrel twisted, is not answered from the shore
            player.walkingQueue.reset()
            lock(player, 5)
            animate(player, SLIP_ANIM)
            playAudio(player, SOUND_SPLASH)
            sendMessage(player, message)
            setVarbit(player, VARBIT_FALLS, minOf(127, getVarbit(player, VARBIT_FALLS) + 1), true)
            queueScript(player, 2, QueueStrength.SOFT) { _ ->
                removeAttribute(player, "olaf:falling")
                teleport(player, SHORE)
                sendDialogue(player, message)
                return@queueScript stopExecuting(player)
            }
        }

        /** The barrels this player has lashed into the gaps, drawn for them alone (the cache's multiloc visuals, loc 23204). */
        fun showRepairs(player: Player) {
            if (getVarbit(player, VARBIT_WALKWAY_1) == 1) PacketRepository.send(ConstructScenery::class.java, BuildSceneryContext(player, Scenery(23204, Location.create(2722, 10168, 0), 22, 0)))
            if (getVarbit(player, VARBIT_WALKWAY_2) == 1) PacketRepository.send(ConstructScenery::class.java, BuildSceneryContext(player, Scenery(23204, Location.create(2724, 10168, 0), 22, 0)))
        }

        // ---- the picture wall ----

        fun disks(player: Player): Map<Int, Int> = SCRAMBLE.keys.associateWith { getVarbit(player, it) }
        fun solved(player: Player) = disks(player).values.all { it == 4 }

        fun openWall(player: Player) {
            if (disks(player).values.any { it == 0 }) SCRAMBLE.forEach { (v, value) -> setVarbit(player, v, value, true) }
            openInterface(player, WALL_IFACE)
            drawDisks(player)
        }

        /** A disk at 4 is upright; each step below is a quarter turn away. */
        fun drawDisks(player: Player) {
            for ((v, comp) in DISK_COMPONENTS) {
                val turns = (4 - getVarbit(player, v)) % 4
                player.packetDispatch.sendAngleOnInterface(WALL_IFACE, comp, 420, 512, turns * 512)
            }
        }

        fun pullLever(player: Player, button: Int) {
            val pair = LEVERS[button] ?: return
            for (v in pair) setVarbit(player, v, getVarbit(player, v) % 4 + 1, true)
            drawDisks(player)
        }

        /** The lever presses still owed for this player's disks, for quest_helper: the right lever first, then whichever of the others still turns a disk that needs it. */
        @JvmStatic
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (stage(player) < MAP || getVarbit(player, VARBIT_WALL_OPEN) == 1 || done(player)) return null
            val d = disks(player).mapValues { if (it.value == 0) SCRAMBLE[it.key]!! else it.value }.toMutableMap()
            val out = ArrayList<Map<String, Any>>()
            fun press(b: Int) { for (v in LEVERS[b]!!) d[v] = d[v]!! % 4 + 1; out.add(linkedMapOf("interface" to WALL_IFACE, "component" to b, "option" to "Pull")) }
            // Solve by search: at most three presses of each lever, the order does not matter
            var best: IntArray? = null
            loop@ for (r in 0..3) for (t in 0..3) for (l in 0..3) for (b in 0..3) {
                val c = d.toMutableMap()
                fun turn(v: Int, n: Int) { c[v] = (c[v]!! - 1 + n) % 4 + 1 }
                turn(VARBIT_DISK_LEFT, r + t + l); turn(VARBIT_DISK_RIGHT, r); turn(VARBIT_DISK_TOP, t + b); turn(VARBIT_DISK_BOTTOM, l + b)
                if (c.values.all { it == 4 }) { best = intArrayOf(r, t, l, b); break@loop }
            }
            val presses = best ?: return null
            repeat(presses[0]) { press(7) }; repeat(presses[1]) { press(8) }; repeat(presses[2]) { press(9) }; repeat(presses[3]) { press(10) }
            out.add(linkedMapOf("interface" to WALL_IFACE, "component" to LEVER_CONFIRM, "option" to "Confirm"))
            return out
        }

        /** The lock hole that fits the key this player carries, for quest_helper. */
        @JvmStatic
        fun lockClicks(player: Player): List<Map<String, Any>>? {
            val key = keyOf(player) ?: return null
            val button = LOCK_BUTTONS.entries.first { it.value == key }.key
            return listOf(linkedMapOf("interface" to LOCK_IFACE, "component" to button, "option" to "Open"))
        }

        /** The salty air of the cavern spoils a Telekinetic Grab at the keys (TelekineticGrabSpell). */
        @JvmStatic
        fun saltyAir(player: Player, item: GroundItem): Boolean {
            if (item.id !in KEYS) return false
            sendMessage(player, "The salty air interferes with your spell.")
            return true
        }

        fun passWall(player: Player, to: Location) {
            lock(player, 2)
            queueScript(player, 1, QueueStrength.SOFT) { _ ->
                teleport(player, to)
                return@queueScript stopExecuting(player)
            }
        }

        // ---- Ulfric ----

        fun ulfricOf(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_ULFRIC, null)?.takeIf { it.isActive }

        fun raiseUlfric(player: Player) {
            if (ulfricOf(player) != null) return
            sendMessage(player, "You open the chest and the vengeful spirit of a Fremennik captain appears!")
            playAudio(player, SOUND_ULFRIC_RISE)
            val rising = NPC.create(3710, ULFRIC_RISES)
            rising.isRespawn = false
            rising.isWalks = false
            rising.init()
            face(rising, player)
            lock(player, 3)
            queueScript(player, 3, QueueStrength.SOFT) { _ ->
                val at = rising.location
                rising.clear()
                val ulfric = NPC.create(3706, at)
                ulfric.isRespawn = false
                ulfric.isWalks = true
                setAttribute(ulfric, ATTR_ULFRIC, player)
                setAttribute(player, ATTR_ULFRIC, ulfric)
                ulfric.init()
                registerHintIcon(player, ulfric)
                sendChat(ulfric, "Slay... Outlander... Intruder!")
                ulfric.attack(player)
                return@queueScript stopExecuting(player)
            }
        }

        fun ulfricSlain(player: Player) {
            clearHintIcon(player)
            removeAttribute(player, ATTR_ULFRIC)
            setVarbit(player, VARBIT_ULFRIC, 1, true)
            OlafsQuest.setStage(player, ULFRIC_SLAIN)
        }

        fun openChest(player: Player) {
            val stage = stage(player)
            when {
                done(player) -> {
                    if (hasAnItem(player, PARCHMENT).container != null || freeSlots(player) < 1) sendMessage(player, "The chest is empty.")
                    else { addItem(player, PARCHMENT); sendMessage(player, "You find a note in the chest.") }
                }
                stage == ULFRIC_SLAIN -> {
                    if (freeSlots(player) < 5) {
                        sendMessage(player, "There are numerous items in the chest.")
                        sendMessage(player, "You will need five free slots in your inventory to carry it all.")
                        return
                    }
                    addItemOrDrop(player, PARCHMENT)
                    sendMessage(player, "You find a note in the chest...")
                    platform.market.CoinFlow.pay(player, "quests", 20000)
                    for (i in 0 until 4) addItemOrDrop(player, Items.RUBY_1603)
                    sendMessage(player, "...and a huge heap of treasure!")
                    setVarbit(player, VARBIT_TREASURE, 1, true)
                    finishQuest(player, Quests.OLAFS_QUEST)
                }
                stage == MAP -> raiseUlfric(player)
                else -> sendMessage(player, "The chest is empty.")
            }
        }
    }

    override fun defineListeners() {
        on(OLAF, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OlafDialogue(), node as NPC)
            return@on true
        }

        // The windswept tree: 50 Woodcutting and any axe, for one load of logs while Olaf wants it
        on(WINDSWEPT_TREE, IntType.SCENERY, "chop down") { player, _ ->
            if (stage(player) != STARTED) {
                sendMessage(player, "Olaf Hradson has all the logs he needs for now.")
                return@on true
            }
            if (inInventory(player, WINDSWEPT_LOGS)) {
                sendMessage(player, "You do not think you will need more logs than you already have.")
                return@on true
            }
            val axe = SkillingTool.getHatchet(player)
            if (axe == null) {
                sendMessage(player, "You do not have an axe which you have the woodcutting level to use.")
                return@on true
            }
            if (getStatLevel(player, Skills.WOODCUTTING) < 50) {
                sendMessage(player, "You need a Woodcutting level of 50 to chop down this tree.")
                return@on true
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "Your inventory is too full to hold any more logs.")
                return@on true
            }
            sendMessage(player, "You swing your hatchet at the tree.")
            animate(player, axe.animation)
            lock(player, 4)
            queueScript(player, 4, QueueStrength.SOFT) { _ ->
                if (!inInventory(player, WINDSWEPT_LOGS) && addItem(player, WINDSWEPT_LOGS)) sendMessage(player, "You get some logs from the windswept tree.")
                animate(player, -1)
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // Olaf's embers: his damp planks and a tinderbox, at 40 Firemaking (no experience for it)
        fun lightFire(player: Player): Boolean {
            if (stage(player) != PLANKS || getVarbit(player, OlafsQuest.VARBIT_FIRE) != 1) {
                sendMessage(player, "Nothing interesting happens.")
                return true
            }
            if (!inInventory(player, DAMP_PLANKS)) {
                sendMessage(player, "I could probably get this going again...") // written: the embers' examine, there being no message recorded
                return true
            }
            if (!inInventory(player, Items.TINDERBOX_590)) {
                sendMessage(player, "You need a tinderbox to light the fire.") // written
                return true
            }
            if (getStatLevel(player, Skills.FIREMAKING) < 40) {
                sendMessage(player, "You need a Firemaking level of 40 to light this fire.") // written
                return true
            }
            lock(player, 3)
            animate(player, 733)
            queueScript(player, 3, QueueStrength.SOFT) { _ ->
                if (removeItem(player, DAMP_PLANKS)) {
                    OlafsQuest.setStage(player, FIRE_LIT)
                    sendDialogue(player, "You managed to get the fire going!")
                }
                return@queueScript stopExecuting(player)
            }
            return true
        }
        on(intArrayOf(FIRE, EMBERS), IntType.SCENERY, "use-driftwood") { player, _ -> lightFire(player) }
        onUseWith(IntType.SCENERY, DAMP_PLANKS, FIRE, EMBERS) { player, _, _ -> lightFire(player) }

        on(MAP_ITEM, IntType.ITEM, "read") { player, _ ->
            openInterface(player, MAP_IFACE)
            return@on true
        }
        on(PARCHMENT, IntType.ITEM, "read") { player, _ ->
            openInterface(player, PARCHMENT_IFACE)
            setInterfaceText(player, "Alas, we are lost. Our ship has been smashed against the rocks and we are floundering. Sven has ordered us to make for the hidden caves, but I do not think we will make it alive. The other ships have already gone down, along with the greater share of that cursed treasure. I commend my soul to the gods. -Ulfric Longbeard", PARCHMENT_IFACE, 3)
            if (getVarbit(player, VARBIT_READ_NOTE) == 0) {
                setVarbit(player, VARBIT_READ_NOTE, 1, true)
                sendMessage(player, "The scroll tells you that there were more ships washed up, further out to sea.")
                sendMessage(player, "Better yet, they were apparently carrying the better part of the treasure!")
            }
            return@on true
        }

        // The cavern's barrels and rope: a carried barrel, and plain rope
        fun takeAs(player: Player, node: core.game.node.Node, give: Int): Boolean {
            val ground = node as? GroundItem ?: return true
            if (!GroundItemManager.getItems().contains(ground)) { sendMessage(player, "Too late!"); return true }
            if (!player.inventory.hasSpaceFor(Item(give))) {
                sendMessage(player, "You don't have enough inventory space to hold that item.")
                return true
            }
            GroundItemManager.destroy(ground)
            addItem(player, give)
            playAudio(player, org.rs09.consts.Sounds.PICK2_2582)
            return true
        }
        on(BARREL_GROUND, IntType.GROUNDITEM, "take") { player, node -> takeAs(player, node, BARREL) }
        on(ROPE_GROUND, IntType.GROUNDITEM, "take") { player, node -> takeAs(player, node, Items.ROPE_954) }
        on(KEYS, IntType.GROUNDITEM, "take") { player, node ->
            if (keyOf(player) != null) {
                sendMessage(player, "You already have one of those keys.")
                return@on true
            }
            core.game.global.action.PickupHandler.take(player, node as GroundItem)
        }

        // The exit: roll the boulder aside and squeeze out on to the shore
        on(BOULDER, IntType.NPC, "roll") { player, node ->
            val boulder = node as NPC
            lock(player, 4)
            animate(player, PUSH_ANIM)
            animate(boulder, BOULDER_ROLL_ANIM)
            playAudio(player, SOUND_ROLL_BOULDER)
            sendMessage(player, "You push the boulder.")
            transformNpc(boulder, BOULDER_ROLLED, 10)
            queueScript(player, 3, QueueStrength.SOFT) { _ ->
                sendMessage(player, "You squeeze through the narrow crack in the cliff face.")
                teleport(player, OUTSIDE_EXIT)
                sendMessage(player, "You exit the cave. From this side you can't even make out how to get into the cave!")
                sendMessage(player, "You'll likely need to dig to get back inside.")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // The picture wall: the lever puzzle once, then it opens on a search
        on(PICTURE_WALL, IntType.SCENERY, "search") { player, _ ->
            val open = getVarbit(player, VARBIT_WALL_OPEN) == 1 || done(player)
            if (player.location.x <= WALL_WEST.x) {
                if (open) passWall(player, WALL_EAST) else openDialogue(player, WallSearch())
                return@on true
            }
            when {
                open -> passWall(player, WALL_WEST)
                else -> openDialogue(player, WallSearch())
            }
            return@on true
        }

        // The walkway's gaps: a rotten barrel lashed in with three ropes fills each
        setDest(IntType.SCENERY, intArrayOf(GAP_1, GAP_2), "use") { _, node -> node.location.transform(-1, 0, 0) }
        onUseWith(IntType.SCENERY, BARREL, GAP_1, GAP_2) { player, _, with ->
            val varbit = if (with.location.x == 2722) VARBIT_WALKWAY_1 else VARBIT_WALKWAY_2
            if (getVarbit(player, varbit) == 1) {
                sendMessage(player, "That part of the walkway has already been repaired.") // written
                return@onUseWith true
            }
            val ropes = amountInInventory(player, Items.ROPE_954) + amountInInventory(player, ROPE_GROUND)
            if (ropes < 3) {
                sendMessage(player, "You will need three ropes to lash the barrel in place.") // written
                return@onUseWith true
            }
            if (!removeItem(player, BARREL)) return@onUseWith true
            var owed = 3
            while (owed > 0 && removeItem(player, Items.ROPE_954)) owed--
            while (owed > 0 && removeItem(player, ROPE_GROUND)) owed--
            animate(player, 832)
            setVarbit(player, varbit, 1, true)
            showRepairs(player)
            sendMessage(player, "You lash the rotten barrel into the gap in the walkway.") // written
            return@onUseWith true
        }

        // The gate: from the west only a matching key opens it; from the east it simply opens
        fun throughGate(player: Player, gate: Scenery, to: Location) {
            DoorActionHandler.handleAutowalkDoorWithLocation(player, gate, to)
        }
        on(GATE, IntType.SCENERY, "open") { player, node ->
            val gate = node as Scenery
            if (player.location.x >= GATE_EAST.x) {
                throughGate(player, gate, GATE_WEST)
                return@on true
            }
            val key = keyOf(player)
            if (key == null) {
                sendDialogue(player, "This gate has several locks, which seem to match with the rusty key's handle.")
                return@on true
            }
            openLock(player, key)
            return@on true
        }
        onUseWith(IntType.SCENERY, KEYS, GATE) { player, used, _ ->
            if (player.location.x >= GATE_EAST.x) return@onUseWith false
            openLock(player, used.id)
            return@onUseWith true
        }

        on(CHEST, IntType.SCENERY, "open") { player, _ ->
            openChest(player)
            return@on true
        }
    }

    private fun openLock(player: Player, key: Int) {
        sendMessage(player, "This gate has several locks, which seem to match with the rusty key's handle.")
        openInterface(player, LOCK_IFACE)
        sendItemOnInterface(player, LOCK_IFACE, 14, key)
    }

    override fun defineInterfaceListeners() {
        on(WALL_IFACE) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                in LEVERS.keys -> pullLever(player, buttonID)
                LEVER_CONFIRM -> {
                    closeInterface(player)
                    if (solved(player)) {
                        setVarbit(player, VARBIT_WALL_OPEN, 1, true)
                        sendMessage(player, "Something in the wall goes 'clink'.")
                        if (player.location.x >= WALL_EAST.x) passWall(player, WALL_WEST)
                    } else {
                        sendMessage(player, "A rock on a stick swings out of the wall and strikes you in the head.")
                        impact(player, RandomFunction.random(1, 4))
                    }
                }
            }
            return@on true
        }
        on(LOCK_IFACE) { player, _, _, buttonID, _, _ ->
            val fits = LOCK_BUTTONS[buttonID] ?: return@on true
            closeInterface(player)
            if (!atGate(player)) return@on true // the lock is turned at the gate, not from wherever the panel was left open
            val key = keyOf(player) ?: return@on true
            if (fits != key) {
                fall(player, "The barrel twists under your feet, sending you into the water!")
                return@on true
            }
            val gate = getScenery(2725, 10168, 0) ?: return@on true
            if (removeItem(player, key)) DoorActionHandler.handleAutowalkDoorWithLocation(player, gate, GATE_EAST)
            return@on true
        }
    }

    /** "Search" on the picture wall: what the player sees, then the puzzle while the quest is at the cavern. */
    class WallSearch : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> playerl(FacialExpression.THINKING, "This 'wall' has some disks set into it showing a picture and some levers. I should try pulling the levers to see what happens.").also { stage++ }
                else -> {
                    end()
                    val p = player ?: return
                    if (stage(p) >= MAP && player!!.location.x >= WALL_EAST.x) openWall(p)
                }
            }
        }
    }
}

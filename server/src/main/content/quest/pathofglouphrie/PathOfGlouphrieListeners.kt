package content.quest.pathofglouphrie

import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_HAD_CHIME
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_KILLS
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_ROOTS
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_TORTOISE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.BATTLE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.CHEST_KEY
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.CHIME
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.COORDINATES
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.CREATURE_DEAD
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ENTER_SEWER
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.FIND_OUTLET
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.IN_STOREROOM
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.KEY_TO_CHEST
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.KILL_CREATURE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.MACHINE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.MACHINE_ON
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.MIND_MELD
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.NOTES
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.RESCUED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ROOM_CLEARED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.SAW
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.SEED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STOREROOM
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STRONGROOM
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STRONGROOM_KEY
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STRONG_KEY
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.TREE_HEALED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.USE_CHIME
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Everything of The Path of Glouphrie that is not talk: Golrie's storeroom (its own instance per visit, as 2007's reset
 * every visit: the five monoliths, the chests, the strongroom door, the singing bowl), Bolrie's diary (interface 617),
 * Yewnock's machine and exchanger, Dumpling, the grapple across the river, Incomitatus, the sewer and its roots, the
 * warped creatures and the final room.
 *
 * Ids are this cache's, confirmed by tile: storeroom region 8022 (1984,5504) laid out exactly as the OSRS helper's
 * storeroom (its regionPoint()s land on the same chests here); the Poison Waste sewer is the OSRS one moved by
 * (+512, -65): exits 26570-26575 at x 1984, the parted roots at 1999,4173, the final room 2019-2032,4247-4267 plane 1,
 * the hatch door 26805 at 2033,4255.
 */
class PathOfGlouphrieListeners : InteractionListener {

    companion object {
        const val STOREROOM_REGION = 8022
        const val ATTR_BASE = "pog:storeroom-base"
        const val ATTR_MONOLITHS = "pog:monoliths"
        const val ATTR_CREATURE = "pog:creature"
        const val ATTR_BOSSES = "pog:bosses"

        val GOLRIE_TUNNEL = Location(2544, 9570, 0)
        val SEWER_IN = Location(1985, 4173, 0)
        val SEWER_OUT = Location(2321, 3098, 0) // tile: 2323,3100 is not a tile to stand on

        const val TUNNEL_IN = 26749
        const val TUNNEL_OUT = 26754
        const val SMALL_CHEST = 26745
        const val CHEST = 26747
        const val MAHOGANY = 26743
        const val BOWL = 26742
        const val STRONG_DOOR = 26787
        const val LECTERN = 26802
        const val MACHINE_LOC = 26791
        const val EXCHANGER = 26792
        const val GRAPPLE_TREE = 26725
        val SEWER_ENTRANCE = intArrayOf(26684, 26685, 26686)
        val SEWER_EXIT = intArrayOf(26570, 26571, 26572, 26573, 26574, 26575)
        const val ROOT_DOOR = 26560
        const val HATCH = 26805
        val TREES = intArrayOf(26723, 26720, 26721)

        const val BIG = 6299
        const val SMALL = 6300
        const val CUTE = 6301
        const val EVIL = 6302

        /** Monoliths at the start of every visit, region-local south-west tiles: south, south-west, north-west, south-east, small. */
        val MONOLITHS = arrayOf(intArrayOf(BIG, 37, 21), intArrayOf(BIG, 35, 29), intArrayOf(BIG, 35, 33), intArrayOf(BIG, 39, 29), intArrayOf(SMALL, 39, 33))
        /** The three disc chests, by region-local tile, and the discs each holds. */
        val DISC_CHESTS = mapOf(
            (39 to 25) to intArrayOf(Items.RED_CIRCLE_9597, 9598, 9603),
            (36 to 38) to intArrayOf(9608, 9609, 9614),
            (41 to 29) to intArrayOf(9619, 9621, 9601),
        )

        private const val SOLID = 0x100

        fun local(l: Location) = (l.x and 63) to (l.y and 63)

        fun spawnEvilCreature(player: Player) {
            val st = PathOfGlouphrie.stage(player)
            if (st < MACHINE_ON || st >= CREATURE_DEAD) return
            PathOfGlouphrie.setStage(player, KILL_CREATURE)
            val old = getAttribute<NPC?>(player, ATTR_CREATURE, null)
            if (old != null && old.isActive) return
            val npc = NPC.create(EVIL, Location(2541, 3170, 0))
            npc.isRespawn = false
            npc.isWalks = false
            npc.setAttribute("pog:owner", player.username)
            npc.init()
            setAttribute(player, ATTR_CREATURE, npc)
            runWorldTask(500) { if (npc.isActive) poofClear(npc) }
        }

        // ---- the storeroom ----

        fun enterStoreroom(player: Player) {
            leaveStoreroom(player, false)
            val region = DynamicRegion.create(STOREROOM_REGION)
            val base = region.baseLocation
            setAttribute(player, ATTR_BASE, base)
            val npcs = MONOLITHS.map { (id, x, y) ->
                val npc = NPC.create(id, base.transform(x, y, 0))
                npc.isWalks = false
                npc.isRespawn = false
                npc.init()
                clip(npc, true)
                npc
            }
            setAttribute(player, ATTR_MONOLITHS, npcs)
            registerLogoutListener(player, "pog-storeroom") { p -> leaveStoreroom(p, false); p.location = GOLRIE_TUNNEL }
            teleport(player, base.transform(37, 18, 0))
            PathOfGlouphrie.setStage(player, IN_STOREROOM)
        }

        fun leaveStoreroom(player: Player, move: Boolean) {
            getAttribute<List<NPC>?>(player, ATTR_MONOLITHS, null)?.forEach { clip(it, false); it.clear() }
            removeAttribute(player, ATTR_MONOLITHS)
            clearLogoutListener(player, "pog-storeroom")
            if (move) {
                teleport(player, GOLRIE_TUNNEL)
                sendMessage(player, "You crawl through a tunnel and end up back in Golrie's cave.")
            }
        }

        private fun tiles(npc: NPC, at: Location = npc.location): List<Location> {
            val s = npc.size()
            return (0 until s).flatMap { dx -> (0 until s).map { dy -> at.transform(dx, dy, 0) } }
        }

        private fun clip(npc: NPC, on: Boolean, at: Location = npc.location) = tiles(npc, at).forEach {
            if (on) RegionManager.addClippingFlag(it, false, SOLID) else RegionManager.removeClippingFlag(it, false, SOLID)
        }

        /** A push moves a monolith one tile directly away from the player, when every tile it would cover is clear. */
        fun push(player: Player, npc: NPC): Boolean {
            val p = player.location
            val m = npc.location
            val s = npc.size()
            val (dx, dy) = when {
                p.x < m.x && p.y in m.y until m.y + s -> 1 to 0
                p.x >= m.x + s && p.y in m.y until m.y + s -> -1 to 0
                p.y < m.y && p.x in m.x until m.x + s -> 0 to 1
                p.y >= m.y + s && p.x in m.x until m.x + s -> 0 to -1
                else -> { sendMessage(player, "You can't push it from here."); return false }
            }
            val dest = m.transform(dx, dy, 0)
            clip(npc, false)
            val blocked = tiles(npc, dest).any { !RegionManager.isTeleportPermitted(it) || it == p }
            if (blocked) {
                clip(npc, true)
                sendMessage(player, "It won't budge any further that way.")
                return false
            }
            animate(player, Animation(3065))
            npc.properties.teleportLocation = dest
            clip(npc, true, dest)
            return true
        }

        /**
         * What opens the storeroom from its starting layout, for quest_helper: two pushes, each from the tile named (pushed
         * the wrong way, the small stone ends up before the singing bowl), and every chest, the strongroom's door and the
         * bowl can be reached.
         */
        fun monolithClicks(player: Player): List<Map<String, Any>>? {
            val st = PathOfGlouphrie.stage(player)
            if (st < IN_STOREROOM || st >= STRONGROOM) return null
            val base = getAttribute<Location?>(player, ATTR_BASE, null) ?: return null
            fun at(x: Int, y: Int) = listOf(base.x + x, base.y + y, 0)
            return listOf(
                mapOf("action" to "push", "npc" to BIG, "tile" to at(35, 29), "direction" to "west", "times" to 1, "from" to at(37, 29)),
                mapOf("action" to "push", "npc" to SMALL, "tile" to at(39, 33), "direction" to "west", "times" to 1, "from" to at(40, 33)),
                mapOf("action" to "open", "object" to SMALL_CHEST, "tile" to at(33, 37)),
                mapOf("action" to "open", "object" to MAHOGANY, "tile" to at(37, 34)),
                mapOf("action" to "open", "object" to CHEST, "tile" to at(39, 25)),
                mapOf("action" to "open", "object" to CHEST, "tile" to at(36, 38)),
                mapOf("action" to "open", "object" to CHEST, "tile" to at(41, 29)),
                mapOf("action" to "open", "object" to STRONG_DOOR, "tile" to at(30, 31)),
            )
        }
    }

    override fun defineDestinationOverrides() {
        // the bowl is used only from its north side (its other sides are blocked); in the storeroom's copy the walk went
        // to its west side and stopped there, "I can't reach that"
        setDest(IntType.SCENERY, intArrayOf(BOWL), "sing-glass", "revert-crystal", "inspect") { _, node -> node.location.transform(0, 1, 0) }
    }

    override fun defineListeners() {
        // ---- Golrie's caves and the storeroom ----
        on(TUNNEL_IN, IntType.SCENERY, "crawl") { player, _ ->
            if (PathOfGlouphrie.stage(player) < STOREROOM && !PathOfGlouphrie.complete(player)) {
                sendMessage(player, "You don't want to start crawling around in tunnels unless you know where you're going!")
                return@on true
            }
            enterStoreroom(player)
            return@on true
        }
        on(TUNNEL_OUT, IntType.SCENERY, "crawl") { player, _ ->
            leaveStoreroom(player, true)
            return@on true
        }
        on(intArrayOf(BIG, SMALL), IntType.NPC, "push") { player, node ->
            push(player, node as NPC)
            return@on true
        }
        on(CHEST, IntType.SCENERY, "open") { player, node ->
            val set = DISC_CHESTS[local(node.location)]
            if (set == null || set.any { inInventory(player, it) } || PathOfGlouphrie.stage(player) >= MACHINE_ON) {
                sendMessage(player, "You search the chest, but it is bare.")
                return@on true
            }
            if (freeSlots(player) < set.size) {
                sendDialogue(player, "You find some crystalline discs but you don't have the space to carry them. Come back when you have some space in your inventory.")
                return@on true
            }
            set.forEach { addItem(player, it) }
            sendDialogue(player, "You find some crystalline discs.")
            return@on true
        }
        on(SMALL_CHEST, IntType.SCENERY, "open") { player, _ ->
            val needKey = !inInventory(player, CHEST_KEY) && !inInventory(player, STRONG_KEY) && PathOfGlouphrie.stage(player) < STRONGROOM
            val needNotes = !inInventory(player, NOTES) && !inBank(player, NOTES)
            when {
                needKey && freeSlots(player) < 1 -> sendDialogue(player, "You find a small key. Sadly you have no space to carry it. Please create some space and search again.")
                needKey -> {
                    addItem(player, CHEST_KEY)
                    sendItemDialogue(player, CHEST_KEY, "You find a small key. Maybe it opens a chest of some sort.")
                    PathOfGlouphrie.setStage(player, KEY_TO_CHEST)
                    if (needNotes) runTask(player, 2) {
                        if (addItem(player, NOTES)) sendItemDialogue(player, NOTES, "You find an old notebook.")
                        else sendDialogue(player, "You find an old notebook. Sadly you have no space to carry it. Please create some space and search again.")
                    }
                }
                needNotes && freeSlots(player) < 1 -> sendDialogue(player, "You find an old notebook. Sadly you have no space to carry it. Please create some space and search again.")
                needNotes -> { addItem(player, NOTES); sendItemDialogue(player, NOTES, "You find an old notebook.") }
                else -> sendMessage(player, "You search the chest, but it is bare.")
            }
            return@on true
        }
        on(MAHOGANY, IntType.SCENERY, "open") { player, _ ->
            if (inInventory(player, STRONG_KEY) || PathOfGlouphrie.stage(player) >= STRONGROOM && !inInventory(player, CHEST_KEY)) {
                sendMessage(player, "You search the chest, but it is bare.")
                return@on true
            }
            if (!inInventory(player, CHEST_KEY)) {
                sendMessage(player, "It's locked. You don't think you can pick it, it's too secure. You'll have to find the key.")
                return@on true
            }
            sendMessage(player, "You use the chest key to open the lock on this chest.")
            if (freeSlots(player) < 1) {
                sendDialogue(player, "There is a key in this chest, but you don't have the space to carry it. Search again when you have.")
                return@on true
            }
            addItem(player, STRONG_KEY)
            sendItemDialogue(player, STRONG_KEY, "You find a big, impressive key. Maybe it opens the strongroom doors.")
            PathOfGlouphrie.setStage(player, STRONGROOM_KEY)
            return@on true
        }
        on(STRONG_DOOR, IntType.SCENERY, "open") { player, node ->
            val (lx, ly) = local(node.location)
            val base = node.location.transform(-lx, -ly, 0)
            if (player.location.x < node.location.x) {
                teleport(player, base.transform(31, 31, 0))
                return@on true
            }
            if (!inInventory(player, STRONG_KEY) && PathOfGlouphrie.stage(player) < STRONGROOM) {
                sendMessage(player, "The strongroom door is locked. Perhaps there is a key around here somewhere.")
                return@on true
            }
            lock(player, 4)
            openOverlay(player, org.rs09.consts.Components.FADE_TO_BLACK_120)
            runTask(player, 3) {
                teleport(player, base.transform(29, 31, 0))
                openOverlay(player, org.rs09.consts.Components.FADE_FROM_BLACK_170)
                sendMessage(player, "You open the strongroom door.")
                PathOfGlouphrie.setStage(player, STRONGROOM)
            }
            return@on true
        }
        on(LECTERN, IntType.SCENERY, "read") { player, _ ->
            openInterface(player, BolrieDiary.DIARY)
            return@on true
        }
        on(NOTES, IntType.ITEM, "read") { player, _ ->
            DialogueLabeller.open(player, YewnockNotes(), NPC(org.rs09.consts.NPCs.GOLRIE_306))
            return@on true
        }

        // ---- the singing bowl ----
        on(BOWL, IntType.SCENERY, "inspect") { player, _ ->
            sendDialogue(player, "This is a beautiful and elegant-looking crystal bowl, much like the one in Brimstail's cave. It is clearly of elven origin, and reminds you of a large, crystal drinking glass. Every now and again you're sure you can hear the bowl resonate with sounds echoing around the cave.")
            return@on true
        }
        on(BOWL, IntType.SCENERY, "sing-glass") { player, _ ->
            animate(player, Animation(4542))
            if (!removeItem(player, SEED)) {
                sendMessage(player, "You need a small crystal seed to grow something. You can make the bowl sing for fun, though.")
                return@on true
            }
            addItem(player, CHIME)
            setAttribute(player, ATTR_HAD_CHIME, true)
            sendMessage(player, "Your seed seems to respond to the singing bowl and grows into a chime!")
            return@on true
        }
        on(BOWL, IntType.SCENERY, "revert-crystal") { player, _ ->
            val item = when { inInventory(player, SAW) -> SAW; inInventory(player, CHIME) -> CHIME; else -> -1 }
            if (item == -1) {
                sendMessage(player, "You have nothing made of crystal that the bowl could revert.")
                return@on true
            }
            animate(player, Animation(4542))
            removeItem(player, item)
            addItem(player, SEED)
            sendMessage(player, "The bowl's loud chant overcharges the crystal, and it reverts to a small crystal seed.")
            return@on true
        }

        // ---- Yewnock's machine and exchanger ----
        on(MACHINE_LOC, IntType.SCENERY, "operate") { player, _ ->
            YewnockMachine.operate(player)
            return@on true
        }
        on(EXCHANGER, IntType.SCENERY, "use") { player, _ ->
            YewnockMachine.useExchanger(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, YewnockMachine.DISCS, MACHINE_LOC) { player, used, _ ->
            YewnockMachine.insert(player, used.id)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, YewnockMachine.DISCS, EXCHANGER) { player, used, _ ->
            YewnockMachine.tray(player, used.id)
            return@onUseWith true
        }

        // ---- the Grand Tree and the river ----
        on(PathOfGlouphrieDialogues.GIANNE_JNR, IntType.NPC, "talk-to") { player, node ->
            val st = PathOfGlouphrie.stage(player)
            if (st >= PathOfGlouphrie.SEE_GIANNE && !PathOfGlouphrie.complete(player)) DialogueLabeller.open(player, GianneJnrDialogue(), node as NPC)
            else openDialogue(player, PathOfGlouphrieDialogues.GIANNE_JNR, node)
            return@on true
        }
        on(GRAPPLE_TREE, IntType.SCENERY, "grapple") { player, node ->
            val st = PathOfGlouphrie.stage(player)
            if (st < COORDINATES && !PathOfGlouphrie.complete(player)) {
                sendMessage(player, "You don't want to start exploring this area without a reason.")
                return@on true
            }
            val weapon = getItemFromEquipment(player, core.api.EquipmentSlot.WEAPON)
            if (weapon == null || !weapon.name.contains("crossbow", true) || !inEquipment(player, Items.MITH_GRAPPLE_9419)) {
                sendMessage(player, "You need a mithril grapple-tipped bolt with a rope to do that.")
                return@on true
            }
            val north = player.location.y < node.location.y + 4
            lock(player, 5)
            face(player, node)
            animate(player, Animation(4230))
            sendMessage(player, "You fire your grapple at the tree branch...")
            runTask(player, 4) {
                teleport(player, if (north) Location(2333, 3087, 0) else Location(2333, 3075, 0))
                sendMessage(player, "...and swing safely to the other side.")
            }
            return@on true
        }
        on(PathOfGlouphrieDialogues.LONGRAMBLE, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, LongrambleDialogue(), node as NPC)
            return@on true
        }

        // ---- Incomitatus ----
        onUseWith(IntType.SCENERY, CHIME, *TREES) { player, _, _ ->
            useChimeOnTree(player)
            return@onUseWith true
        }
        on(CHIME, IntType.ITEM, "ring") { player, _ ->
            val tree = Location(2339, 3111, 0)
            if (player.location.withinDistance(tree, 8)) useChimeOnTree(player)
            else { animate(player, Animation(4542)); sendMessage(player, "The chime rings with a pure, clear note.") }
            return@on true
        }

        // ---- the sewer ----
        on(SEWER_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            if (PathOfGlouphrie.stage(player) < FIND_OUTLET && !PathOfGlouphrie.complete(player)) {
                sendMessage(player, "I don't think you want to go wandering into strange tunnels without some idea of what's in there.")
                return@on true
            }
            teleport(player, SEWER_IN)
            return@on true
        }
        on(SEWER_EXIT, IntType.SCENERY, "exit") { player, _ ->
            teleport(player, SEWER_OUT)
            return@on true
        }
        on(ROOT_DOOR, IntType.SCENERY, "open") { player, node ->
            val l = node.location
            val rootDoor = l.z == 1 && l.y == 4174 && (l.x == 2000 || l.x == 2003)
            if (rootDoor && !PathOfGlouphrie.treeHealed(player)) {
                sendMessage(player, "You try to move the warped-looking roots out of the way. You're not going to be able to move them with force. Which tree's roots are they?")
                if (PathOfGlouphrie.stage(player) >= FIND_OUTLET) setAttribute(player, ATTR_ROOTS, true)
                return@on true
            }
            handleAutowalkDoor(player, node as Scenery)
            return@on true
        }
        on(HATCH, IntType.SCENERY, "peek") { player, _ ->
            val st = PathOfGlouphrie.stage(player)
            when {
                PathOfGlouphrie.complete(player) -> sendMessage(player, "Nothing interesting happens.")
                st < ROOM_CLEARED -> sendMessage(player, "You should clear the room out before investigating this.")
                st < RESCUED -> PathOfGlouphrieCutscenes.finale(player)
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            return@on true
        }

        // ---- the warped creatures ----
        onUseWith(IntType.NPC, CHIME, *WarpedCreatures.ALL) { player, _, with ->
            WarpedCreatures.cleanse(player, with as NPC)
            return@onUseWith true
        }
    }

    private fun useChimeOnTree(player: Player) {
        val st = PathOfGlouphrie.stage(player)
        when {
            st < MIND_MELD -> sendMessage(player, "You should talk to the tree before trying to interfere with it.")
            st < TREE_HEALED -> PathOfGlouphrieCutscenes.heal(player)
            else -> { animate(player, Animation(4542)); sendMessage(player, "The chime rings with a pure, clear note.") }
        }
    }
}

/** Bolrie's diary on the strongroom lectern: each chapter is its cutscene. */
class BolrieDiary : InterfaceListener {
    companion object { const val DIARY = 617 }

    override fun defineInterfaceListeners() {
        on(DIARY) { player, _, _, buttonID, _, _ ->
            val chapter = when (buttonID) { in 8..12 -> 1; in 13..18 -> 2; in 19..23 -> 3; else -> 0 }
            if (chapter != 0) {
                closeInterface(player)
                PathOfGlouphrieCutscenes.diary(player, chapter)
            }
            return@on true
        }
    }
}

/** Yewnock's notes, as the 2009 item page gives them. */
class YewnockNotes : DialogueLabeller() {
    override fun addConversation() {
        line("While creating the new anti-illusion device for the Tree Gnome Village from father's notes, I found some interesting snippets about elven magic.")
        line("The lore that my father has gleaned from the elves if fascinating, and a tribute to his charm and patience -- it is not easy to persuade creatures as long-lived as elves to get to the point!")
        line("Father has shown that small crystal seeds may be grown into more than one enchanted artefact. This is a very different means of crafting magical items than is known to most gnomes.")
        line("It seems to be that, using a static object such as the chanting mechanism (like the singing bowls), can only produce one type of item - the pitch of the bowl's ring defines the nature of the crystal object it forms.")
        line("Since some elves can use their own voices to mould crystal, they can modulate their chanting to create many different items. Father has heard these, and describes them as the most beautiful songs he has ever heard")
        line("- it must be amazing to hear a true chanter sing. I suspect this is an ability the elves keep to themselves. Us mortals must rely on these static crystal-shaping devices to sing for us.")
        line("It also seems clear that if you 'overcharge' a crystal item by producing the same chant, except much louder than normal, you can revert the crystal to seed. This will happen anyway if the magic is drained away.")
        line("My father also seemed to think that different-sized seeds were used by elves to do different things. The larger ones were used for weapons, and the smaller ones for tools.")
        line("Father had one of the small ones that he had turned into a crystal saw; very useful. He seemed to think the same seed could be turned into other similarly-sized devices with the right chant.")
        line("One other point he notes - since the singing bowl is also elf crystal - if you knew how to create the right song, you could use a singing bowl to make another singing bowl.")
        line("One could also craft some other type of artefact or device that could itself chant, a musical instrument for example, though what other uses the chant could have apart from moulding crystal was still unknown to my father,")
        line("though I believe he may have done some experimentation on the matter.")
    }
}

/**
 * Yewnock's machine: its top panel shows discs, its slots below want discs of the same total (a disc is worth its
 * colour, red 1 to violet 7, times its sides, circle 1, triangle 3, square 4, pentagon 5). First two shown, one slot;
 * then one shown, two slots. The exchanger turns the discs in its tray into another set of the same total, a different
 * set each time it runs. The targets are rolled once per player, so the server knows the answer ([clicks]).
 */
object YewnockMachine {
    const val FIRST = 9597
    val DISCS = (9597..9624).toList().toIntArray()
    private val SIDES = intArrayOf(1, 3, 4, 5)
    private val SHAPES = arrayOf("circle", "triangle", "square", "pentagon")
    private val COLOURS = arrayOf("red", "orange", "yellow", "green", "blue", "indigo", "violet")

    const val ATTR_T1 = "/save:pog:machine-top1"     // "a,b"
    const val ATTR_T2 = "/save:pog:machine-top2"     // "c"
    const val ATTR_PHASE = "/save:pog:machine-phase" // 1 or 2
    const val ATTR_SLOTS = "/save:pog:machine-slots"
    const val ATTR_TRAY = "/save:pog:exchanger-tray"
    const val ATTR_TURN = "/save:pog:exchanger-turn"

    fun value(id: Int) = ((id - FIRST) / 4 + 1) * SIDES[(id - FIRST) % 4]
    fun name(id: Int) = "${COLOURS[(id - FIRST) / 4]} ${SHAPES[(id - FIRST) % 4]}"
    private val SINGLES: Map<Int, Int> by lazy { DISCS.reversed().associateBy { value(it) } }

    private fun ints(player: Player, attr: String) = getAttribute(player, attr, "").split(",").filter { it.isNotEmpty() }.map { it.toInt() }
    private fun store(player: Player, attr: String, v: List<Int>) = setAttribute(player, attr, v.joinToString(","))

    private fun roll(player: Player) {
        if (ints(player, ATTR_T1).size == 2) return
        var a: Int; var b: Int
        do { a = DISCS.random(); b = DISCS.random() } while (a == b || SINGLES[value(a) + value(b)] == null || value(a) + value(b) < 4)
        var c: Int
        do { c = DISCS.random() } while (value(c) < 5 || pairFor(value(c)) == null)
        store(player, ATTR_T1, listOf(a, b))
        store(player, ATTR_T2, listOf(c))
        setAttribute(player, ATTR_PHASE, 1)
    }

    private fun pairFor(total: Int): Pair<Int, Int>? {
        for (x in DISCS) for (y in DISCS) if (value(x) + value(y) == total) return x to y
        return null
    }

    fun targets(player: Player): Pair<Int, Int> {
        roll(player)
        return if (getAttribute(player, ATTR_PHASE, 1) == 1) ints(player, ATTR_T1).sumOf { value(it) } to 1
        else ints(player, ATTR_T2).sumOf { value(it) } to 2
    }

    fun operate(player: Player) {
        val st = PathOfGlouphrie.stage(player)
        if (st >= MACHINE_ON) { sendMessage(player, "The machine hums quietly; it is already running."); return }
        if (st < STRONGROOM) return
        PathOfGlouphrie.setStage(player, MACHINE)
        roll(player)
        val slots = ints(player, ATTR_SLOTS)
        val text = if (getAttribute(player, ATTR_PHASE, 1) == 1) {
            val (a, b) = ints(player, ATTR_T1)
            "The top panel of the machine shows a ${name(a)} and a ${name(b)}. There is one empty slot below them."
        } else "The top panel of the machine now shows a ${name(ints(player, ATTR_T2)[0])}. There are two slots below it" +
            (if (slots.isEmpty()) "." else "; one holds a ${name(slots[0])}.")
        sendDialogue(player, text)
    }

    fun insert(player: Player, disc: Int) {
        if (PathOfGlouphrie.stage(player) !in STRONGROOM until MACHINE_ON) return
        roll(player)
        PathOfGlouphrie.setStage(player, MACHINE)
        if (!removeItem(player, disc)) return
        val slots = ints(player, ATTR_SLOTS) + disc
        val (total, needed) = targets(player)
        if (slots.size < needed) {
            store(player, ATTR_SLOTS, slots)
            sendMessage(player, "You place the ${name(disc)} in the machine.")
            return
        }
        store(player, ATTR_SLOTS, emptyList())
        if (slots.sumOf { value(it) } != total) {
            slots.forEach { addItemOrDrop(player, it) }
            sendMessage(player, "The machine whirs and spits the discs back out.")
            return
        }
        if (needed == 1) {
            setAttribute(player, ATTR_PHASE, 2)
            sendMessage(player, "The machine hums, and its top panel changes.")
            operate(player)
            return
        }
        PathOfGlouphrie.setStage(player, PathOfGlouphrie.MACHINE_ON)
        sendMessage(player, "The machine whirs into life.")
        PathOfGlouphrieCutscenes.unmask(player)
    }

    fun tray(player: Player, disc: Int) {
        val tray = ints(player, ATTR_TRAY)
        if (tray.size >= 3) { sendMessage(player, "The exchanger's tray is full."); return }
        if (!removeItem(player, disc)) return
        store(player, ATTR_TRAY, tray + disc)
        setAttribute(player, ATTR_TURN, 0)
        sendMessage(player, "You place the ${name(disc)} in the exchanger's tray.")
    }

    /** Every set of one to three discs worth [total], in a fixed order. */
    private fun sets(total: Int): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        for (i in DISCS.indices) {
            if (value(DISCS[i]) == total) out.add(listOf(DISCS[i]))
            for (j in i until DISCS.size) {
                val two = value(DISCS[i]) + value(DISCS[j])
                if (two == total) out.add(listOf(DISCS[i], DISCS[j]))
                for (k in j until DISCS.size) if (two + value(DISCS[k]) == total) out.add(listOf(DISCS[i], DISCS[j], DISCS[k]))
            }
        }
        return out
    }

    fun exchange(player: Player) {
        val tray = ints(player, ATTR_TRAY)
        if (tray.isEmpty()) return
        val options = sets(tray.sumOf { value(it) }).filter { it.sorted() != tray.sorted() }
        if (options.isEmpty()) { sendMessage(player, "The exchanger whirs, but can find nothing else of the same worth."); return }
        val turn = getAttribute(player, ATTR_TURN, 0)
        val out = options[turn % options.size]
        setAttribute(player, ATTR_TURN, turn + 1)
        store(player, ATTR_TRAY, out)
        sendMessage(player, "The exchanger whirs. Its tray now holds: ${out.joinToString(", ") { name(it) }}.")
    }

    fun takeBack(player: Player) {
        val tray = ints(player, ATTR_TRAY)
        if (freeSlots(player) < tray.size) { sendMessage(player, "You don't have enough space to take the discs."); return }
        tray.forEach { addItem(player, it) }
        store(player, ATTR_TRAY, emptyList())
    }

    fun useExchanger(player: Player) {
        val tray = ints(player, ATTR_TRAY)
        if (tray.isEmpty()) {
            sendDialogue(player, "The exchanger's tray is empty. Use a crystal disc on it to place the disc in the tray.")
            return
        }
        openDialogue(player, ExchangerDialogue())
    }

    /** What quest_helper shows: the next thing to do at the machine, from the player's own targets and discs: the discs it
     * wants if they are held, else the exchanger's tray filled, run and taken back until it has made them. */
    fun clicks(player: Player): List<Map<String, Any>>? {
        val st = PathOfGlouphrie.stage(player)
        if (st !in STRONGROOM until MACHINE_ON) return null
        val (total, needed) = targets(player)
        val slots = ints(player, ATTR_SLOTS); val tray = ints(player, ATTR_TRAY)
        val left = total - slots.sumOf { value(it) }
        val held = player.inventory.toArray().filterNotNull().filter { it.id in DISCS }.map { it.id }
        fun answer(from: List<Int>): List<Int>? = if (needed - slots.size == 1) from.firstOrNull { value(it) == left }?.let { listOf(it) }
            else from.indices.firstNotNullOfOrNull { a -> (a + 1 until from.size).firstOrNull { b -> value(from[a]) + value(from[b]) == left }?.let { listOf(from[a], from[it]) } }
        fun use(disc: Int, on: Int) = mapOf("object" to on, "use" to disc, "name" to name(disc), "note" to "discs worth $left in all")
        fun exchanger(say: String) = mapOf("object" to PathOfGlouphrieListeners.EXCHANGER, "option" to "Use", "say" to say)
        answer(held)?.let { return it.map { d -> use(d, PathOfGlouphrieListeners.MACHINE_LOC) } }
        if (tray.isNotEmpty() && answer(held + tray) != null) return listOf(exchanger("Take the discs back."))
        if (tray.sumOf { value(it) } >= left || tray.size == 3 || held.isEmpty()) return listOf(exchanger("Operate the exchanger."))
        return listOf(use(held.minBy { Math.abs(left - tray.sumOf { d -> value(d) } - value(it)) }, PathOfGlouphrieListeners.EXCHANGER))
    }

    class ExchangerDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> { options("Operate the exchanger.", "Take the discs back.", "Leave it.", title = "The tray holds: " + ints(p, ATTR_TRAY).joinToString(", ") { name(it) }); stage = 1 }
                1 -> {
                    end()
                    when (buttonID) { 1 -> exchange(p); 2 -> takeBack(p) }
                }
            }
        }
    }
}

/**
 * The warped terrorbirds and tortoises of the Poison Waste: immune until a crystal chime cleanses them, which shows as
 * their vulnerable form (6285+k becomes 6322+k, the tortoise 6296 becomes 6297) for a short while; the three in the
 * final room count for the quest.
 */
class WarpedCreatures : NPCBehavior(*ALL) {
    companion object {
        val IMMUNE = (6285..6296).toList().toIntArray()
        val VULNERABLE = ((6322..6332) + 6297).toList().toIntArray()
        val ALL = IMMUNE + VULNERABLE
        val BOSSES = intArrayOf(6293, 6294, 6295, 6330, 6331, 6332)
        const val CLEANSED_TICKS = 50
        private const val ATTR_LEFT = "pog:cleansed-left"

        fun vulnerableOf(id: Int) = if (id == 6296) 6297 else 6322 + (id - 6285)

        fun cleanse(player: Player, npc: NPC) {
            animate(player, Animation(4542))
            if (npc.id in IMMUNE) npc.transform(vulnerableOf(npc.id))
            npc.setAttribute(ATTR_LEFT, CLEANSED_TICKS)
            sendMessage(player, "The chime's pure note washes over the creature. It looks a little more vulnerable now.")
        }
    }

    override fun tick(self: NPC): Boolean {
        if (self.id in VULNERABLE) {
            val left = self.getAttribute(ATTR_LEFT, 0) - 1
            self.setAttribute(ATTR_LEFT, left)
            if (left <= 0) self.reTransform()
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self.id !in IMMUNE) return true
        if (attacker is Player) {
            if (shouldSendMessage) sendMessage(attacker, "This creature is currently immune to your attacks.")
            if (PathOfGlouphrie.stage(attacker) in FIND_OUTLET until TREE_HEALED) setAttribute(attacker, ATTR_TORTOISE, true)
        }
        return false
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (self.id !in BOSSES || killer !is Player) return
        val owner = self.getAttribute("pog:owner", "")
        if (owner != killer.username || PathOfGlouphrie.stage(killer) != BATTLE) return
        val kills = getAttribute(killer, ATTR_KILLS, 0) + 1
        setAttribute(killer, ATTR_KILLS, kills)
        sendMessage(killer, "Killed one!")
        if (kills >= 3) {
            PathOfGlouphrie.setStage(killer, ROOM_CLEARED)
            removeAttribute(killer, PathOfGlouphrieListeners.ATTR_BOSSES)
            sendMessage(killer, "Maybe it's time to have a peek through the hatch door, now.")
        }
    }
}

/** Dumpling unmasked: the evil creature beside King Bolren, one hit point. */
class EvilCreature : NPCBehavior(PathOfGlouphrieListeners.EVIL) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer !is Player) return
        if (PathOfGlouphrie.stage(killer) in MACHINE_ON..KILL_CREATURE) PathOfGlouphrie.setStage(killer, CREATURE_DEAD)
    }
}

/** The final room: no teleporting out; the three level-143 warped terrorbirds wait for each player on the quest. */
class FinalRoom : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2019, 4247, 2032, 4267, 1))
    override fun getRestrictions() = arrayOf(ZoneRestriction.TELEPORT)

    override fun areaEnter(entity: Entity) {
        if (entity !is Player) return
        sendMessage(entity, "As you enter the room, your magical senses tingle – you are pretty sure that you cannot teleport out of this room. Better be careful!")
        val st = PathOfGlouphrie.stage(entity)
        if (st !in ENTER_SEWER..BATTLE) return
        if (getAttribute<List<NPC>?>(entity, PathOfGlouphrieListeners.ATTR_BOSSES, null)?.any { it.isActive } == true) return
        setAttribute(entity, ATTR_KILLS, 0)
        PathOfGlouphrie.setStage(entity, BATTLE)
        val bosses = listOf(6293 to Location(2024, 4255, 1), 6294 to Location(2027, 4259, 1), 6295 to Location(2027, 4251, 1)).map { (id, at) ->
            val npc = NPC.create(id, at)
            npc.isRespawn = false
            npc.setAttribute("pog:owner", entity.username)
            npc.init()
            npc.attack(entity)
            npc
        }
        setAttribute(entity, PathOfGlouphrieListeners.ATTR_BOSSES, bosses)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity !is Player) return
        if (PathOfGlouphrie.stage(entity) != BATTLE) return
        getAttribute<List<NPC>?>(entity, PathOfGlouphrieListeners.ATTR_BOSSES, null)?.forEach { if (it.isActive) it.clear() }
        removeAttribute(entity, PathOfGlouphrieListeners.ATTR_BOSSES)
        setAttribute(entity, ATTR_KILLS, 0)
    }
}

/** Near Incomitatus before it is talked to: the sick tree's voice. */
class IncomitatusCalls : MapArea {
    private val LINES = arrayOf("So alone, my brethren cannot hear me.", "My leaves are withered and twisted.",
        "My branches ache; I am corrupted.", "The earth sucked dry. My roots find no sustenance, only soulless ichor.",
        "Wait! I feel the presence of a tree whisperer.", "Help me please, friend of Guthix.")

    override fun defineAreaBorders() = arrayOf(ZoneBorders(2326, 3098, 2352, 3124, 0))

    override fun areaEnter(entity: Entity) {
        if (entity !is Player || PathOfGlouphrie.stage(entity) != FIND_OUTLET) return
        var i = 0
        runTask(entity, 4, 40) {
            if (PathOfGlouphrie.stage(entity) == FIND_OUTLET && entity.location.withinDistance(Location(2339, 3111, 0), 14)) {
                sendMessage(entity, "You feel very strange, as if someone is calling to you from a dream.")
                sendMessage(entity, LINES[minOf(i++, LINES.size - 1)])
            }
        }
    }
}

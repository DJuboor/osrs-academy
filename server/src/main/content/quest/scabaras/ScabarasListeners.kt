package content.quest.scabaras

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_LECTURE
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_NOTES
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_PRIEST_NOTES
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_ROPE
import content.quest.scabaras.DealingWithScabaras.Companion.ATTR_TIARA_RUNES
import content.quest.scabaras.DealingWithScabaras.Companion.BRONZE
import content.quest.scabaras.DealingWithScabaras.Companion.CORPSE_SEEN
import content.quest.scabaras.DealingWithScabaras.Companion.DUNGEON
import content.quest.scabaras.DealingWithScabaras.Companion.EMPTY_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.ENCHANTED_TIARA
import content.quest.scabaras.DealingWithScabaras.Companion.FIRST_NOTE
import content.quest.scabaras.DealingWithScabaras.Companion.FULL_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.GOLD_ARTEFACTS
import content.quest.scabaras.DealingWithScabaras.Companion.KEY
import content.quest.scabaras.DealingWithScabaras.Companion.LAST_NOTE
import content.quest.scabaras.DealingWithScabaras.Companion.RESEARCH
import content.quest.scabaras.DealingWithScabaras.Companion.RESEARCH_BOOK
import content.quest.scabaras.DealingWithScabaras.Companion.ROPE
import content.quest.scabaras.DealingWithScabaras.Companion.SCAB_KEY
import content.quest.scabaras.DealingWithScabaras.Companion.SENT_EAST
import content.quest.scabaras.DealingWithScabaras.Companion.SMELLY_CRATE
import content.quest.scabaras.DealingWithScabaras.Companion.STARTED
import content.quest.scabaras.DealingWithScabaras.Companion.UGTHANKI_DUNG
import content.quest.scabaras.DealingWithScabaras.Companion.VB_BOX
import content.quest.scabaras.DealingWithScabaras.Companion.WATER_RUNE
import content.quest.scabaras.DealingWithScabaras.Companion.WATER_TIARA
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * Dealing with Scabaras's people, objects and items. The stairs into the storehouses (28481) stay with UllekListeners,
 * which asks [stairs] first; the High Priest of Sophanem, Simon Templeton and the Pyramid Plunder mummy keep their
 * owners' handlers, which ask [ScabarasDialogues] first.
 */
class ScabarasListeners : InteractionListener {
    companion object {
        const val MAISA_WRAPPER = 6793
        const val EMBALMING_LADDER = 20356
        val EMBALMING_TOP: Location = Location.create(3282, 2769, 2)
        val EMBALMING_FOOT: Location = Location.create(3283, 2770, 1)
        const val ROPE_ROCK = 28494
        const val ROPE_ROCK_BOTTOM = 28495
        val ROPE_TOP_STATES = intArrayOf(28494, 28487, 28488)
        val ROPE_BOTTOM_STATES = intArrayOf(28495, 28489, 28490)
        val FURNACE = intArrayOf(28534, 28433, 28434)
        val STORAGE_BOX = intArrayOf(28479, 28475, 28476, 28477, 28478)
        const val DOOR = 28407
        const val PIPE = 28442
        const val PIT_LADDER_DOWN = 28444
        val PIT_LADDERS_UP = intArrayOf(28386, 28388)
        const val MECHANISM = 28439
        const val SCRATCHY = 28480
        const val CHEST = 28503
        const val FLOOR_TRAP = 28525
        const val PRIEST_DOOR = 28409
        val NOTES = (FIRST_NOTE..LAST_NOTE).toList().toIntArray()
        /** The undead and Scabarites that carry the notes (ScabariteNoteDrops). */
        val NOTE_DROPPERS = intArrayOf(6753, 6754, 6755, 6756, 6757, 6758, 6759, 6760, 6761, 6762, 6763, 6764, 6765, 6766, 6767, 6768,
            6773, 6774, 6776, 6777, 6778, 6780, 6781)
        /** Among the dried zombies north of the camp (npc_spawns: 3406-3439, 2837-2857, plane 1). */
        val NOTE_GROUND: core.game.world.map.Location = core.game.world.map.Location.create(3422, 2848, 1)

        /**
         * The quest helper's research (puzzle scab-notes): a carried note not yet in the journal copied, a dropped one
         * picked up, else the nearest undead or Scabarite attacked (one kill in six drops a note), else to the zombies
         * north of the camp. Null once four are copied (the step's own talk to Abigail).
         */
        fun notesMove(player: Player): Map<String, Any>? {
            if (DealingWithScabaras.notes(player) >= 4) return null
            fun at(name: String, l: core.game.world.map.Location) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
            NOTES.firstOrNull { inInventory(player, it) && !copied(player, noteIndex(it)) }?.let {
                return mapOf("action" to mapOf("item" to getItemName(it), "option" to "Copy to log"))
            }
            core.game.node.item.GroundItemManager.getItems().filter { it.id in NOTES && it.location.z == player.location.z &&
                it.location.withinDistance(player.location, 12) && (!it.isPrivate || it.droppedBy(player)) }
                .minByOrNull { it.location.getDistance(player.location) }?.let { return mapOf("action" to mapOf("option" to "Take"), "target" to at(it.name, it.location)) }
            core.game.world.map.RegionManager.getLocalNPCs(player.location, 15)
                .filter { it.id in NOTE_DROPPERS && it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) && it.location.z == player.location.z }
                .minByOrNull { it.location.getDistance(player.location) }?.let {
                    return mapOf("action" to mapOf("option" to "Attack"), "target" to at("${it.name} (${it.id})", it.location))
                }
            return mapOf("action" to mapOf("travel" to true), "target" to at("the zombies north of the camp", NOTE_GROUND))
        }

        /** Up the ladder from the High Priest's temple: the corpse the first time, then Maisa while she is there. */
        fun embalmingLadder(player: Player, node: Scenery): Boolean {
            if (node.location.z != 1 || node.location.y != 2771 || node.location.x !in intArrayOf(3279, 3283)) return false
            val stage = DealingWithScabaras.stage(player)
            when (stage) {
                STARTED -> { player.animate(Animation(828)); CorpseCutscene(player).start() }
                in CORPSE_SEEN..SENT_EAST -> ClimbActionHandler.climb(player, Animation(828), EMBALMING_TOP)
                else -> return false
            }
            return true
        }

        fun leaveEmbalming(player: Player) {
            if (player.location.z == 2 && player.location.x in 3276..3287 && player.location.y in 2764..2777)
                ClimbActionHandler.climb(player, Animation(827), EMBALMING_FOOT)
        }

        /**
         * UllekListeners asks this before the stairs take the player down. A locked door until the key opens it;
         * anyone already through goes down as before.
         */
        @JvmStatic
        fun stairs(player: Player): Boolean {
            if (getAttribute(player, "/save:scab:door-open", false) || DealingWithScabaras.stage(player) >= DUNGEON) return false
            if (inInventory(player, SCAB_KEY)) {
                removeItem(player, SCAB_KEY)
                setAttribute(player, "/save:scab:door-open", true)
                DealingWithScabaras.setStage(player, DUNGEON)
                sendMessage(player, "The key fits deep in the lock and lodges into place.")
                return false
            }
            sendMessage(player, "This door is locked and you have no key. Perhaps an archaeologist could help?")
            return true
        }

        /** The enchanted water tiara drinks for its wearer: three water runes a time. DesertZone asks this first. */
        @JvmStatic
        fun tiaraDrink(player: Player): Boolean {
            if (player.equipment[0]?.id != ENCHANTED_TIARA) return false
            val runes = getAttribute(player, ATTR_TIARA_RUNES, 0)
            if (runes < 3) {
                sendMessage(player, "Your enchanted water tiara has run dry.")
                return false
            }
            setAttribute(player, ATTR_TIARA_RUNES, runes - 3)
            return true
        }

        fun simonStatus(player: Player): String {
            val n = DealingWithScabaras.bronzeCount(player)
            val what = DealingWithScabaras.bronzeName(player)
            val gold = DealingWithScabaras.supplied(player, 1)
            val top = DealingWithScabaras.supplied(player, 2)
            val crate = DealingWithScabaras.supplied(player, 4)
            val goldText = if (gold) (if (top) "You supplied" else "You have supplied") + " the ten gold objects from Pyramid Plunder in Sophanem"
                else "You have not yet supplied the ten gold objects from Pyramid Plunder in Sophanem"
            val topText = if (top) "the golden Agility Pyramid artefact is in my possession" else "the golden Agility Pyramid artefact is still required"
            val crateText = if (crate) "I have the crate of bronze antiquities" else "the crate of $n ancient bronze $what is still missing"
            return (if (top) "Thanks, mate! " else "") + "$goldText, $topText and $crateText."
        }

        fun takeGold(player: Player) {
            var left = 10
            for (id in GOLD_ARTEFACTS) {
                val take = minOf(left, amountInInventory(player, id))
                if (take > 0 && removeItem(player, Item(id, take))) left -= take
                if (left == 0) break
            }
        }

        /** After the mummy's rebuke Simon buys certificates of anything but the gold artefacts, at his own prices. */
        private val NOTED_PRICES = mapOf(9027 to 50, 9033 to 75, 9037 to 100, 9043 to 150, 9031 to 175, 9039 to 200)
        fun sellNotedArtefacts(player: Player) {
            var total = 0
            for ((id, price) in NOTED_PRICES) {
                val n = amountInInventory(player, id)
                if (n > 0 && removeItem(player, Item(id, n))) total += n * price
            }
            if (total > 0) {
                addItemOrDrop(player, 995, total)
                sendMessage(player, "Simon takes your certificates of artefacts and pays you $total coins.")
            }
        }

        fun noteIndex(id: Int) = id - FIRST_NOTE
        fun copied(player: Player, index: Int) = getAttribute(player, ATTR_NOTES, 0) and (1 shl index) != 0

        private fun wrap(text: String, width: Int = 30): List<String> {
            val out = ArrayList<String>()
            var line = StringBuilder()
            for (word in text.split(" ")) {
                if (line.isNotEmpty() && line.length + 1 + word.length > width) { out.add(line.toString()); line = StringBuilder() }
                if (line.isNotEmpty()) line.append(' ')
                line.append(word)
            }
            if (line.isNotEmpty()) out.add(line.toString())
            return out
        }

        private val LEFT_IDS = intArrayOf(97, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79, 80, 81)
        private val RIGHT_IDS = intArrayOf(82, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96)

        fun readBook(player: Player) {
            val entries = ArrayList<String>()
            if (getAttribute(player, ATTR_LECTURE, false)) entries.addAll(ScabarasBook.ARCHAEOLOGISTS)
            ScabarasBook.NOTES.forEachIndexed { i, (_, text) -> if (copied(player, i)) entries.add(text) }
            if (getAttribute(player, ATTR_PRIEST_NOTES, false)) entries.addAll(ScabarasBook.PRIEST)
            if (entries.isEmpty()) entries.add("I have no notes yet.")
            val lines = ArrayList<String>()
            entries.forEach { lines.addAll(wrap(it)); lines.add("") }
            val pages = lines.chunked(15)
            val sets = ArrayList<PageSet>()
            var i = 0
            while (i < pages.size) {
                val left = Page(*pages[i].mapIndexed { j, s -> BookLine(s, LEFT_IDS[j]) }.toTypedArray())
                val right = pages.getOrNull(i + 1)?.let { p -> Page(*p.mapIndexed { j, s -> BookLine(s, RIGHT_IDS[j]) }.toTypedArray()) }
                sets.add(if (right != null) PageSet(left, right) else PageSet(left))
                i += 2
            }
            val contents = sets.toTypedArray()
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_26) { p, _, _ ->
                BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_26, "My Notes", contents)
                true
            }
        }
    }

    override fun defineListeners() {
        registerMapZone(ScabarasDungeonZone.INSTANCE, ZoneBorders(3340, 9216, 3455, 9279))

        // --- Sophanem ----------------------------------------------------------------------------------------
        on(EMBALMING_LADDER, IntType.SCENERY, "climb-up") { player, node ->
            if (!embalmingLadder(player, node as Scenery)) ClimbActionHandler.climbLadder(player, node, "climb-up")
            return@on true
        }
        on(intArrayOf(MAISA_WRAPPER, MAISA), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MaisaDialogue(), node as NPC)
            return@on true
        }

        // --- The cliffs of Ullek -----------------------------------------------------------------------------
        on(ABIGAIL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, AbigailDialogue(), node as NPC)
            return@on true
        }
        on(KERNER, IntType.NPC, "talk-to") { player, node ->
            if (DealingWithScabaras.stage(player) == DealingWithScabaras.TESTED) DialogueLabeller.open(player, KernerDialogue(), node as NPC)
            else DialogueLabeller.open(player, AbigailDialogue(true), node as NPC)
            return@on true
        }
        onUseWith(IntType.SCENERY, ROPE, *ROPE_TOP_STATES) { player, _, _ ->
            if (getAttribute(player, ATTR_ROPE, false)) { sendMessage(player, "There is already a rope tied here."); return@onUseWith true }
            if (!removeItem(player, ROPE)) return@onUseWith true
            setAttribute(player, ATTR_ROPE, true)
            player.questRepository.getQuest(content.data.Quests.DEALING_WITH_SCABARAS).updateVarps(player)
            sendMessage(player, "You tie the rope to the overhanging rock.")
            return@onUseWith true
        }
        on(ROPE_TOP_STATES, IntType.SCENERY, "climb-down") { player, _ ->
            if (!getAttribute(player, ATTR_ROPE, false)) { sendMessage(player, "Maybe it would be handy to attach a rope here."); return@on true }
            ClimbActionHandler.climb(player, Animation(827), Location.create(3381, 2825, 0))
            return@on true
        }
        on(ROPE_BOTTOM_STATES, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), Location.create(3382, 2823, 1))
            return@on true
        }

        // --- The bronze ----------------------------------------------------------------------------------------
        val newBronze = BRONZE.flatten().map { it.first }.toIntArray()
        val oldBronze = BRONZE.flatten().map { it.second }.toIntArray()
        onUseWith(IntType.ITEM, UGTHANKI_DUNG, *newBronze) { player, _, with ->
            if (!player.zoneMonitor.isInZone("Desert Zone")) {
                sendDialogue(player, "You need to be under the hot desert sun to distress these items.")
                return@onUseWith true
            }
            if (getStatLevel(player, Skills.CRAFTING) < 60) {
                sendMessage(player, "You need a Crafting level of 60 to distress bronze.") // not in the transcript
                return@onUseWith true
            }
            val pair = BRONZE.flatten().first { it.first == with.id }
            if (removeItem(player, Item(pair.first, 1))) {
                addItemOrDrop(player, pair.second)
                sendMessage(player, "You distress the item - it smells odd, but looks old.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, oldBronze + newBronze, EMPTY_CRATE) { player, used, _ ->
            val want = DealingWithScabaras.bronze(player)
            val old = used.id == want.second
            if (used.id != want.first && !old) {
                sendMessage(player, "Simon wants ${DealingWithScabaras.bronzeCount(player)} ${DealingWithScabaras.bronzeName(player)}, not these.")
                return@onUseWith true
            }
            val kind = getAttribute(player, "/save:scab:crate-old", -1)
            if (kind != -1 && (kind == 1) != old) {
                sendMessage(player, if (old) "The crate holds new bronze; distressed pieces would give the game away." else "The crate holds distressed bronze; a shiny new piece would give the game away.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(used.id, 1))) return@onUseWith true
            setAttribute(player, "/save:scab:crate-old", if (old) 1 else 0)
            val count = getAttribute(player, ATTR_CRATE, 0) + 1
            setAttribute(player, ATTR_CRATE, count)
            sendMessage(player, "You put the ${used.name.lowercase()} in the crate. ($count of ${DealingWithScabaras.bronzeCount(player)})")
            if (count >= DealingWithScabaras.bronzeCount(player) && removeItem(player, EMPTY_CRATE)) {
                addItemOrDrop(player, if (old) SMELLY_CRATE else FULL_CRATE)
                setAttribute(player, ATTR_CRATE, 0)
                removeAttribute(player, "/save:scab:crate-old")
                sendMessage(player, "The crate is full.")
            }
            return@onUseWith true
        }
        on(FULL_CRATE, IntType.ITEM, "empty") { player, _ ->
            val want = DealingWithScabaras.bronze(player)
            val n = DealingWithScabaras.bronzeCount(player)
            if (freeSlots(player) < n - 1) { sendMessage(player, "You need more room in your backpack to empty the crate."); return@on true }
            if (removeItem(player, FULL_CRATE)) {
                addItemOrDrop(player, EMPTY_CRATE)
                repeat(n) { addItemOrDrop(player, want.first) }
            }
            return@on true
        }

        // --- The research journal ------------------------------------------------------------------------------
        on(RESEARCH_BOOK, IntType.ITEM, "read") { player, _ ->
            readBook(player)
            return@on true
        }
        on(NOTES, IntType.ITEM, "copy to log") { player, node ->
            if (!inInventory(player, RESEARCH_BOOK)) { sendMessage(player, "You need your research journal to copy these notes into."); return@on true }
            val i = noteIndex(node.id)
            if (!removeItem(player, node.asItem())) return@on true
            if (copied(player, i)) { sendMessage(player, "You already have this information in your logbook."); return@on true }
            setAttribute(player, ATTR_NOTES, getAttribute(player, ATTR_NOTES, 0) or (1 shl i))
            sendMessage(player, "You copy the notes into your research journal.")
            return@on true
        }

        // --- The storehouses of Ullek --------------------------------------------------------------------------
        on(GOLEM, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ClayGolemDialogue(), node as NPC)
            return@on true
        }
        on(FURNACE, IntType.SCENERY, "stoke") { player, _ ->
            sendDialogue(player, "There's space to put some logs in here, plus an odd, sooty mechanism.")
            return@on true
        }
        onUseWith(IntType.SCENERY, ScabarasStorehouse.LOGS.keys.toIntArray(), *FURNACE) { player, used, _ ->
            ScabarasStorehouse.addLog(player, used.asItem())
            return@onUseWith true
        }
        on(STORAGE_BOX, IntType.SCENERY, "remove fuel") { player, _ ->
            val taken = getVarbit(player, VB_BOX)
            if (taken >= 3) { sendMessage(player, "The storage box is empty."); return@on true }
            if (freeSlots(player) < 1) { sendMessage(player, "You have no room for the logs."); return@on true }
            val log = ScabarasStorehouse.LOGS.keys.toList()[RandomFunction.random(ScabarasStorehouse.LOGS.size)]
            addItemOrDrop(player, log)
            setVarbit(player, VB_BOX, taken + 1)
            sendDialogue(player, "You pull some ${getItemName(log).lowercase()} out of the storage box.")
            return@on true
        }
        on(DOOR, IntType.SCENERY, "open") { player, node ->
            ScabarasStorehouse.door(player, node as Scenery)
            return@on true
        }
        on(ScabarasStorehouse.LEVERS, IntType.SCENERY, "pull") { player, node ->
            ScabarasStorehouse.lever(player, ScabarasStorehouse.LEVERS.indexOf(node.id))
            return@on true
        }
        on(PIPE, IntType.SCENERY, "cross") { player, node ->
            if (node.location.z != 1) return@on true
            ScabarasStorehouse.crossPipe(player)
            return@on true
        }
        on(PIT_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, node ->
            ClimbActionHandler.climb(player, Animation(827), Location.create(node.location.x, node.location.y + if (node.location.y < 9262) 1 else -1, 0))
            return@on true
        }
        on(PIT_LADDERS_UP, IntType.SCENERY, "climb") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), Location.create(3433, 9258, 1))
            return@on true
        }
        on(MECHANISM, IntType.SCENERY, "investigate") { player, _ ->
            MechanismPuzzle.open(player)
            return@on true
        }
        on(SCRATCHY, IntType.SCENERY, "read") { player, _ ->
            openInterface(player, MechanismPuzzle.SCRATCHY)
            return@on true
        }

        // --- The vault -----------------------------------------------------------------------------------------
        on(FLOOR_TRAP, IntType.SCENERY, "search") { player, node ->
            ScabarasStorehouse.searchTrap(player, node.location)
            return@on true
        }
        on(CHEST, IntType.SCENERY, "search") { player, node ->
            val note = if (node.location.y > 9250) LAST_NOTE - 1 else LAST_NOTE
            val i = noteIndex(note)
            if (copied(player, i) || inInventory(player, note) || DealingWithScabaras.stage(player) < RESEARCH) {
                sendMessage(player, "You search the chest but find nothing.")
            } else {
                addItemOrDrop(player, note)
                sendMessage(player, "You find some papyrus notes in the chest.")
            }
            return@on true
        }
        on(PRIEST_DOOR, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val end = if (player.location.y >= door.location.y + 1) Location.create(door.location.x, door.location.y - 1, 1) else Location.create(door.location.x, door.location.y + 1, 1)
            core.game.global.action.DoorActionHandler.handleAutowalkDoorWithLocation(player, door, end)
            return@on true
        }
        on(SCAB_PRIEST, IntType.NPC, "talk-to") { player, node ->
            if (DealingWithScabaras.stage(player) < DUNGEON && !DealingWithScabaras.done(player)) {
                sendMessage(player, "The High Priest of Scabaras is lost in contemplation.")
                return@on true
            }
            DialogueLabeller.open(player, ScabPriestDialogue(), node as NPC)
            return@on true
        }

        // --- The enchanted water tiara -------------------------------------------------------------------------
        onUseWith(IntType.ITEM, WATER_RUNE, WATER_TIARA) { player, used, _ ->
            if (!DealingWithScabaras.done(player)) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (getStatLevel(player, Skills.MAGIC) < 50 || getStatLevel(player, Skills.RUNECRAFTING) < 50) {
                sendMessage(player, "You need level 50 in both Magic and Runecrafting to enchant a water tiara.")
                return@onUseWith true
            }
            if (inInventory(player, ENCHANTED_TIARA) || inEquipment(player, ENCHANTED_TIARA) || inBank(player, ENCHANTED_TIARA)) {
                sendMessage(player, "You can only have one enchanted water tiara at a time.")
                return@onUseWith true
            }
            val n = amountInInventory(player, used.id)
            if (removeItem(player, Item(used.id, n)) && removeItem(player, WATER_TIARA)) {
                addItemOrDrop(player, ENCHANTED_TIARA)
                setAttribute(player, ATTR_TIARA_RUNES, n)
                sendMessage(player, "You infuse the tiara with $n water runes.")
            }
            return@onUseWith true
        }
        on(ENCHANTED_TIARA, IntType.ITEM, "check-charges") { player, _ ->
            sendMessage(player, "Your enchanted water tiara holds ${getAttribute(player, ATTR_TIARA_RUNES, 0)} water runes.")
            return@on true
        }
        on(ENCHANTED_TIARA, IntType.ITEM, "destroy") { player, node ->
            if (removeItem(player, node.asItem())) {
                val runes = getAttribute(player, ATTR_TIARA_RUNES, 0)
                setAttribute(player, ATTR_TIARA_RUNES, 0)
                produceGroundItem(player, WATER_TIARA, 1, player.location)
                if (runes > 0) produceGroundItem(player, WATER_RUNE, runes, player.location)
                sendMessage(player, "The enchantment fades and the tiara falls apart into its component parts.")
            }
            return@on true
        }
    }
}

/**
 * The undead and Scabarites around the camp and in the vault carry the papyrus notes once the journal has been handed
 * over: a note the player has neither copied nor carries, one kill in six. The two chests hold the last two.
 */
class ScabariteNoteDrops : NPCBehavior(*ScabarasListeners.NOTE_DROPPERS) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player ?: return
        if (DealingWithScabaras.stage(player) < RESEARCH && !DealingWithScabaras.done(player)) return
        if (!inInventory(player, RESEARCH_BOOK) && !inBank(player, RESEARCH_BOOK)) return
        if (!RandomFunction.roll(6)) return
        val open = (0 until 17).filter { !ScabarasListeners.copied(player, it) && !inInventory(player, FIRST_NOTE + it) }
        if (open.isEmpty()) return
        drops.add(Item(FIRST_NOTE + open[RandomFunction.random(open.size)]))
    }
}

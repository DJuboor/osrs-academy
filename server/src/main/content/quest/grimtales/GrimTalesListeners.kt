package content.quest.grimtales

import content.data.skill.SkillingTool
import content.quest.grimtales.GrimTales.Companion.set
import content.quest.grimtales.GrimTales.Companion.stage
import content.quest.grimtales.GrimTales.Companion.vb
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items

/**
 * Grim Tales' objects, items and interfaces. Objects the cache draws from a varbit get their listener on the parent
 * and on each child that carries the option; the witch's piano and gramophone (24721, 24724) already belong to
 * Witch's House's plugin, which hands them here through [playPiano] and [windGramophone].
 */
class GrimTalesListeners : InteractionListener {

    companion object {
        // objects
        const val DRAIN_PIPE = 24723
        const val CRUMBLING_WALL = 24749
        const val TOWER_DOOR = 24759
        const val TRAPDOOR = 15523
        val BEARD_BOTTOM = intArrayOf(24776, 24767)
        val TOWER_WINDOW = intArrayOf(24774, 24771, 24772)
        val GRIMGNASH_LOC = intArrayOf(24840, 24839)
        const val FEATHERS = 24841
        val PIANO = intArrayOf(24881, 24722)
        val MUSIC_STAND = intArrayOf(24883, 24728)
        const val GRAMOPHONE = 24882
        const val GRAMOPHONE_KICK = 24726
        const val GRAMOPHONE_OFF = 24725
        const val NAILS_UP = 24795
        const val NAILS_DOWN = 24796
        val PENDANT = intArrayOf(24886, 24780)
        const val MOUSE_HOLE = 24799
        const val MANHOLE = 24842
        const val MANHOLE_STAIRS = 24687
        const val SIGNPOST = 15522
        val STALK = intArrayOf(24884, 24730, 24731, 24733, 24735, 24738)
        val STALK_CLIMB = intArrayOf(24884, 24733)
        val STALK_CHOP = intArrayOf(24884, 24733, 24735)
        const val CLOUD_STALK = 24819

        val CANS = intArrayOf(Items.WATERING_CAN1_5333, Items.WATERING_CAN2_5334, Items.WATERING_CAN3_5335, Items.WATERING_CAN4_5336,
            Items.WATERING_CAN5_5337, Items.WATERING_CAN6_5338, Items.WATERING_CAN7_5339, Items.WATERING_CAN8_5340)

        // the piano (interface 535): lower keys C..B are components 24..30, upper keys C..B 31..37
        const val PIANO_IFACE = 535
        private val NOTE_NAMES = arrayOf("C", "D", "E", "F", "G", "A", "B")
        /** The witch's tune from the music sheet: upper E F E D C, then lower A E G A. */
        val TUNE = intArrayOf(33, 34, 33, 32, 31, 29, 26, 28, 29)
        /** The note varbit each key of the tune lights (UE UF UD UC LA LE LG). */
        private fun noteVarbit(comp: Int): Int? = when (comp) {
            33 -> 3702; 34 -> 3703; 32 -> 3704; 31 -> 3705; 29 -> 3706; 26 -> 3707; 28 -> 3708; else -> null
        }

        val MOUSE_START = Location.create(2276, 5528, 0)
        val MANHOLE_BOTTOM = Location.create(2900, 9866, 0)
        val MANHOLE_TOP = Location.create(2899, 3468, 0)

        fun talk(player: Player, file: DialogueLabeller, npcId: Int, near: Node? = null) {
            val npc = (near as? NPC) ?: findLocalNPC(player, npcId) ?: NPC(npcId)
            if (npc.isActive) DialogueLabeller.open(player, file, npc) else openDialogue(player, file, npc)
        }

        /** Witch's House's piano (24721): from Miazrqa's hint on, it opens the keyboard. False leaves the old message. */
        @JvmStatic fun playPiano(player: Player): Boolean {
            if (vb(player, GrimTales.VB_DWARFQUEST) < 20 && stage(player) < GrimTales.COMPLETE) return false
            set(player, GrimTales.VB_PIANOTRACK, 0)
            for (v in GrimTales.VB_NOTES) set(player, v, 0)
            openInterface(player, PIANO_IFACE)
            return true
        }

        /**
         * The whole tune for quest_helper and travel to press, or null once it is played. Playing the piano starts the tune
         * over, and the step plays it each time, so the answer is every key (one key a call never got past the first).
         */
        @JvmStatic fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (vb(player, GrimTales.VB_PIANO_USED) == 1) return null
            return TUNE.map { linkedMapOf("interface" to PIANO_IFACE, "component" to it, "option" to if (it >= 31) "Upper" else "Lower") }
        }

        fun pressKey(player: Player, comp: Int) {
            val upper = comp >= 31
            val name = NOTE_NAMES[(comp - 24) % 7]
            animate(player, 3675)
            sendMessage(player, if (upper) "Play an Upper $name" else "Play ${if (name == "A" || name == "E") "an" else "a"} $name")
            if (vb(player, GrimTales.VB_PIANO_USED) == 1) return
            val at = vb(player, GrimTales.VB_PIANOTRACK)
            if (at < TUNE.size && TUNE[at] == comp) {
                noteVarbit(comp)?.let { set(player, it, 1) }
                set(player, GrimTales.VB_PIANOTRACK, at + 1)
                if (at + 1 == TUNE.size && vb(player, GrimTales.VB_DWARFQUEST) >= 20) {
                    closeInterface(player)
                    set(player, GrimTales.VB_PIANO_USED, 1)
                    sendDialogue(player, "A compartment opens in the piano. It looks like you found the right tune.")
                }
            } else {
                set(player, GrimTales.VB_PIANOTRACK, if (comp == TUNE[0]) 1 else 0)
                for (v in GrimTales.VB_NOTES) set(player, v, 0)
                if (comp == TUNE[0]) set(player, 3702, 1)
            }
        }

        /**
         * Witch's House's gramophone (24724): during Grim Tales it plays the witch's record (stuck until kicked, the tune
         * the piano wants). False leaves the old message.
         */
        @JvmStatic fun windGramophone(player: Player, node: Scenery?): Boolean {
            if (vb(player, GrimTales.VB_DWARFQUEST) < 20 && stage(player) < GrimTales.COMPLETE) return false
            animate(player, 6527) // GRIM_PLAYER_GRAMAPHONE_WINDUP
            node?.let { animateScenery(player, it, 6522) }
            set(player, GrimTales.VB_GRAMOPHONE, 1)
            sendMessage(player, "You wind up the gramophone. The needle sticks, playing the same few notes over and over.")
            return true
        }

        fun nearGlyph(player: Player) = player.location.z == 0 && player.location.withinDistance(GrimTales.GLYPH, 3)

        fun shrink(player: Player) {
            lock(player, 5)
            sendDialogue(player, "You drink the potion.")
            sendChat(player, "Nnnngh!")
            animate(player, 6529) // GRIM_PLAYER_SHRINKING
            if (removeItem(player, Items.SHRINK_ME_QUICK_11204)) addItem(player, Items.VIAL_229)
            runTask(player, 3) {
                set(player, GrimTales.VB_SMALL, 1)
                teleport(player, MOUSE_START)
                closeDialogue(player)
            }
        }

        fun grow(player: Player, dest: Location) {
            lock(player, 4)
            animate(player, 6530) // GRIM_PLAYER_GROWING
            runTask(player, 2) {
                set(player, GrimTales.VB_SMALL, 0)
                teleport(player, dest)
            }
        }

        fun hasAxe(player: Player) = SkillingTool.getHatchet(player) != null
    }

    override fun defineListeners() {
        // ---- Sylas ----
        on(GrimTales.SYLAS, IntType.NPC, "talk-to") { player, node -> talk(player, SylasDialogue(), GrimTales.SYLAS, node); true }
        onUseAnyWith(IntType.NPC, GrimTales.SYLAS) { player, _, with -> talk(player, SylasItemDialogue(), GrimTales.SYLAS, with); true }

        // ---- Grimgnash ----
        on(intArrayOf(GrimTales.GRIMGNASH_WRAPPER, GrimTales.GRIMGNASH), IntType.NPC, "talk-to") { player, node ->
            if (vb(player, GrimTales.VB_GRIFFIN_ASLEEP) == 1) sleeping(player)
            else talk(player, GrimgnashDialogue(), GrimTales.GRIMGNASH, node)
            true
        }
        onUseAnyWith(IntType.NPC, GrimTales.GRIMGNASH_WRAPPER, GrimTales.GRIMGNASH) { player, _, with ->
            if (vb(player, GrimTales.VB_GRIFFIN_ASLEEP) == 1) sleeping(player) else talk(player, GrimgnashItemDialogue(), GrimTales.GRIMGNASH, with)
            true
        }
        on(GRIMGNASH_LOC, IntType.SCENERY, "talk-to") { player, _ -> sleeping(player); true }
        on(FEATHERS, IntType.SCENERY, "take") { player, _ ->
            when {
                vb(player, GrimTales.VB_GRIFFIN_ASLEEP) == 0 -> grimgnashLashes(player, findLocalNPC(player, GrimTales.GRIMGNASH_WRAPPER))
                GrimTales.owns(player, Items.GRIFFIN_FEATHER_11196) || vb(player, GrimTales.VB_GIVEN_FEATHER) == 1 ->
                    sendDialogue(player, "You already have a feather from Grimgnash's nest. You don't need another one.")
                stage(player) != GrimTales.STARTED -> sendMessage(player, "Nothing interesting happens.")
                else -> {
                    animate(player, 832)
                    addItemOrDrop(player, Items.GRIFFIN_FEATHER_11196)
                    sendDialogue(player, "You quickly take a feather while Grimgnash is sleeping.")
                }
            }
            true
        }

        // ---- Rupert's tower ----
        on(DRAIN_PIPE, IntType.SCENERY, "talk-into") { player, _ -> talk(player, DrainPipeDialogue(), GrimTales.DRAIN_PIPE_NPC); true }
        on(GrimTales.DRAIN_PIPE_NPC, IntType.NPC, "talk-to") { player, node -> talk(player, DrainPipeDialogue(), GrimTales.DRAIN_PIPE_NPC, node); true }
        on(DRAIN_PIPE, IntType.SCENERY, "climb") { player, _ ->
            sendMessage(player, "The pipe is far too smooth and narrow to climb.")
            true
        }
        on(CRUMBLING_WALL, IntType.SCENERY, "climb-over") { player, node ->
            if (getStatLevel(player, Skills.THIEVING) < 58) {
                talk(player, MiazrqaShoutDialogue(true), GrimTales.MIAZRQA)
                return@on true
            }
            val west = player.location.x >= node.location.x
            lock(player, 3)
            animate(player, 839)
            runTask(player, 2) { teleport(player, node.location.transform(if (west) -1 else 1, 0, 0)) }
            true
        }
        on(TOWER_DOOR, IntType.SCENERY, "open") { player, _ -> talk(player, MiazrqaShoutDialogue(false), GrimTales.MIAZRQA); true }
        on(BEARD_BOTTOM, IntType.SCENERY, "climb up") { player, _ ->
            val beard = vb(player, GrimTales.VB_BEARD)
            when {
                beard !in 2..3 -> sendMessage(player, "Nothing interesting happens.")
                getStatLevel(player, Skills.AGILITY) < 59 -> sendMessage(player, "You need an Agility level of 59 to climb up the beard.")
                else -> {
                    lock(player, 3)
                    animate(player, 828)
                    runTask(player, 2) {
                        teleport(player, GrimTales.TOWER_TOP)
                        set(player, GrimTales.VB_DWARF_VIS_TOWER, 1)
                        sendMessage(player, "You nimbly scale up the beard to the top of the tower.")
                    }
                }
            }
            true
        }
        on(TOWER_WINDOW, IntType.SCENERY, "talk-to") { player, _ -> talk(player, RupertTowerDialogue(), GrimTales.RUPERT_TOWER_TALK); true }
        on(intArrayOf(GrimTales.RUPERT_TOWER, GrimTales.RUPERT_TOWER_TALK), IntType.NPC, "talk-to") { player, node ->
            talk(player, RupertTowerDialogue(), GrimTales.RUPERT_TOWER_TALK, node); true
        }
        on(TOWER_WINDOW, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 3)
            animate(player, 827)
            runTask(player, 2) {
                teleport(player, GrimTales.TOWER_BASE)
                sendMessage(player, "You nimbly scale back down the beard to the floor below.")
            }
            true
        }
        on(TRAPDOOR, IntType.SCENERY, "open") { player, node ->
            if (node.location.withinDistance(GrimTales.TOWER_TOP, 6)) {
                sendDialogue(player, "The trapdoor is locked. You can hear a clinking sound as you pull on it. You figure it must be connected to a mechanism of some sort through the tower.")
                return@on true
            }
            false
        }
        on(GrimTales.MIAZRQA, IntType.NPC, "talk-to") { player, node -> talk(player, MiazrqaDialogue(), GrimTales.MIAZRQA, node); true }
        onUseAnyWith(IntType.NPC, GrimTales.MIAZRQA) { player, _, with -> talk(player, MiazrqaItemDialogue(), GrimTales.MIAZRQA, with); true }
        on(intArrayOf(GrimTales.RUPERT_GROUND, GrimTales.RUPERT_FREE), IntType.NPC, "talk-to") { player, node ->
            if (vb(player, GrimTales.VB_DWARF_VIS) == 0) return@on false
            talk(player, RupertFreeDialogue(), GrimTales.RUPERT_FREE, node); true
        }

        // ---- the witch's house ----
        on(PIANO, IntType.SCENERY, "play") { player, _ ->
            if (!playPiano(player)) sendMessage(player, "You decide to not attract the attention of the witch by playing the piano.")
            true
        }
        on(PIANO, IntType.SCENERY, "search") { player, _ ->
            if (vb(player, GrimTales.VB_PIANO_USED) == 0) {
                sendMessage(player, "You find nothing of interest.")
            } else if (vb(player, GrimTales.VB_HEAD_FOUND) == 0) {
                set(player, GrimTales.VB_HEAD_FOUND, 1)
                addItemOrDrop(player, Items.SHRINKING_RECIPE_11202)
                addItemOrDrop(player, Items.TO_DO_LIST_11203)
                addItemOrDrop(player, Items.SHRUNK_OGLEROOT_11205, 2)
                sendDialogue(player, "You find what appears to be a To-Do list for the day, some sort of odd potion recipe and what can only be described as a shrunken vegetable of some sort.")
            } else {
                if (!GrimTales.owns(player, Items.SHRINKING_RECIPE_11202)) addItemOrDrop(player, Items.SHRINKING_RECIPE_11202)
                sendMessage(player, "There are no more shrunken ogleroots in here. You'll have to find one somewhere else.")
            }
            true
        }
        on(MUSIC_STAND, IntType.SCENERY, "search") { player, _ ->
            if (GrimTales.owns(player, Items.MUSIC_SHEET_11198) || (vb(player, GrimTales.VB_DWARFQUEST) < 20 && stage(player) < GrimTales.COMPLETE)) {
                sendMessage(player, "You find nothing of interest.")
            } else {
                set(player, GrimTales.VB_SHEET_FOUND, 1)
                set(player, GrimTales.VB_SHOW_SHEET, 1)
                addItemOrDrop(player, Items.MUSIC_SHEET_11198)
                sendItemDialogue(player, Items.MUSIC_SHEET_11198, "You find some sheet music on the stand.")
            }
            true
        }
        on(intArrayOf(GRAMOPHONE), IntType.SCENERY, "wind-up") { player, node -> windGramophone(player, node as Scenery); true }
        on(intArrayOf(GRAMOPHONE, GRAMOPHONE_KICK), IntType.SCENERY, "kick") { player, node ->
            animate(player, 6528) // GRIM_PLAYER_KICKING_GRAMAPHONE
            animateScenery(player, node as Scenery, 6522)
            set(player, GrimTales.VB_GRAMOPHONE, 2)
            sendMessage(player, "You give the gramophone a kick. The needle jumps free and the record plays the whole tune.")
            true
        }
        on(intArrayOf(GRAMOPHONE, GRAMOPHONE_OFF), IntType.SCENERY, "turn-off") { player, _ ->
            set(player, GrimTales.VB_GRAMOPHONE, 0)
            sendMessage(player, "You turn off the gramophone.")
            true
        }
        on(Items.MUSIC_SHEET_11198, IntType.ITEM, "read") { player, _ -> openInterface(player, 537); true }
        on(Items.SHRINKING_RECIPE_11202, IntType.ITEM, "read") { player, _ -> openInterface(player, 536); true }
        on(Items.TO_DO_LIST_11203, IntType.ITEM, "read") { player, _ -> openInterface(player, 538); true }
        on(Items.SHRINK_ME_QUICK_11204, IntType.ITEM, "drink") { player, _ ->
            when {
                player.familiarManager.hasFamiliar() ->
                    sendMessage(player, "Being mouse-sized with a cat around may not be such a good idea...")
                !nearGlyph(player) -> sendMessage(player, "You don't think drinking that here would be a good idea.")
                else -> shrink(player)
            }
            true
        }
        on(NAILS_UP, IntType.SCENERY, "climb-up") { player, _ ->
            lock(player, 2); animate(player, 828)
            runTask(player, 1) { teleport(player, player.location.transform(0, 0, 1)) }
            true
        }
        on(NAILS_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2); animate(player, 827)
            runTask(player, 1) { teleport(player, player.location.transform(0, 0, -1)) }
            true
        }
        on(PENDANT, IntType.SCENERY, "take") { player, _ ->
            if (vb(player, GrimTales.VB_HAVE_PENDANT) == 0 || !GrimTales.owns(player, Items.MIAZRQAS_PENDANT_11197) && vb(player, GrimTales.VB_DWARFQUEST) < 25) {
                animate(player, 832)
                set(player, GrimTales.VB_HAVE_PENDANT, 1)
                if (!GrimTales.owns(player, Items.MIAZRQAS_PENDANT_11197)) addItemOrDrop(player, Items.MIAZRQAS_PENDANT_11197)
                sendMessage(player, "You take the pendant. It shrinks in your hand as you touch it.")
            }
            true
        }
        on(MOUSE_HOLE, IntType.SCENERY, "enter") { player, _ -> grow(player, GrimTales.GLYPH); true }
        on(MANHOLE, IntType.SCENERY, "enter") { player, _ ->
            set(player, GrimTales.VB_MANHOLE_OPEN, 1)
            lock(player, 2); animate(player, 827)
            runTask(player, 1) { teleport(player, MANHOLE_BOTTOM) }
            true
        }
        on(MANHOLE_STAIRS, IntType.SCENERY, "climb-up") { player, _ -> teleport(player, MANHOLE_TOP); true }
        on(GrimTales.WINKIN, IntType.NPC, "talk-to") { player, node -> talk(player, WinkinDialogue(), GrimTales.WINKIN, node); true }

        // ---- the beanstalk ----
        on(SIGNPOST, IntType.SCENERY, "read") { player, _ ->
            sendDialogue(player, "There is more writing on the sign. It reads: 'This earth mound has been magically prepared. Please keep off. Farming strictly prohibited. You have been warned!'")
            true
        }
        onUseWith(IntType.SCENERY, Items.MAGIC_BEANS_11211, *STALK) { player, _, _ ->
            when {
                vb(player, GrimTales.VB_STALK) != 0 -> sendMessage(player, "You decide that doing that would not be the most prudent of actions.")
                getStatLevel(player, Skills.FARMING) < 45 -> sendMessage(player, "You need a Farming level of 45 to plant these beans.")
                !inInventory(player, Items.SEED_DIBBER_5343) -> sendMessage(player, "You need a seed dibber to plant seeds.")
                removeItem(player, Items.MAGIC_BEANS_11211) -> {
                    animate(player, 2291)
                    set(player, GrimTales.VB_STALK, 1)
                    sendDialogue(player, "You plant the beans in the dry ground. Perhaps you should give them some water as well.")
                }
            }
            true
        }
        onUseWith(IntType.SCENERY, CANS, *STALK) { player, used, with ->
            when (vb(player, GrimTales.VB_STALK)) {
                0 -> {
                    pourCan(player, used as Item)
                    sendMessage(player, "You succeed in making the ground a little muddy...but not much else.")
                }
                1 -> { pourCan(player, used as Item); BeanstalkCutscene(player, BeanstalkCutscene.Kind.GROW).start() }
                else -> sendMessage(player, "You decide that doing that would not be the most prudent of actions.")
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.SHRINK_ME_QUICK_11204, *STALK) { player, _, _ ->
            if (vb(player, GrimTales.VB_STALK) == 2 && stage(player) == GrimTales.GAVE_GOBLIN && removeItem(player, Items.SHRINK_ME_QUICK_11204)) {
                addItem(player, Items.VIAL_229)
                BeanstalkCutscene(player, BeanstalkCutscene.Kind.SHRINK).start()
            } else sendMessage(player, "You decide that doing that would not be the most prudent of actions.")
            true
        }
        onUseWith(IntType.SCENERY, SkillingTool.values().filter { (it.name.endsWith("_AXE") && !it.name.contains("PICK")) || it.name.contains("HATCHET") || it.name == "INFERNO_ADZE" }.map { it.id }.toIntArray(), *STALK) { player, _, _ ->
            chop(player); true
        }
        onUseAnyWith(IntType.SCENERY, *STALK) { player, _, _ ->
            sendMessage(player, "You decide that doing that would not be the most prudent of actions.")
            true
        }
        on(STALK_CLIMB, IntType.SCENERY, "climb") { player, _ ->
            when {
                vb(player, GrimTales.VB_STALK) != 2 -> return@on false
                stage(player) >= GrimTales.GAVE_GOBLIN ->
                    sendDialogue(player, "You've given the Golden Goblin to Sylas already. You don't think going back up there would be prudent!")
                getStatLevel(player, Skills.AGILITY) < 59 -> sendMessage(player, "You need an Agility level of 59 to climb the beanstalk.")
                player.familiarManager.hasFamiliar() -> sendMessage(player, "You can't climb the beanstalk with a follower.")
                else -> {
                    lock(player, 3)
                    animate(player, 828)
                    runTask(player, 2) { GlodCloud.enter(player) }
                }
            }
            true
        }
        on(STALK_CHOP, IntType.SCENERY, "chop") { player, _ -> chop(player); true }
        on(CLOUD_STALK, IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 3)
            animate(player, 827)
            runTask(player, 2) { GlodCloud.leave(player) }
            true
        }
    }

    private fun sleeping(player: Player) =
        sendDialogue(player, "Grimgnash looks like he's sleeping nicely. It would probably be dangerous to your health to try and wake him up now!")

    private fun pourCan(player: Player, can: Item) {
        animate(player, 2293)
        val next = if (can.id == Items.WATERING_CAN1_5333) Items.WATERING_CAN_5331 else can.id - 1
        val slot = player.inventory.getSlot(can)
        if (slot >= 0) replaceSlot(player, slot, Item(next))
    }

    private fun chop(player: Player) {
        when (vb(player, GrimTales.VB_STALK)) {
            4 -> sendMessage(player, "You have already cut the beanstalk down.")
            2 -> if (!hasAxe(player)) sendMessage(player, "You will need an axe to cut down the beanstalk.")
                 else sendDialogue(player, "The beanstalk is too thick for you to cut through. Perhaps there is a way of making it thinner?")
            3 -> when {
                !hasAxe(player) -> sendMessage(player, "You will need an axe to cut down the beanstalk.")
                getStatLevel(player, Skills.WOODCUTTING) < 71 -> sendMessage(player, "You need a Woodcutting level of 71 to chop down the beanstalk.")
                else -> BeanstalkCutscene(player, BeanstalkCutscene.Kind.CHOP).start()
            }
            else -> sendMessage(player, "You decide that doing that would not be the most prudent of actions.")
        }
    }
}

/** The witch's keyboard: fourteen keys, the tune the music sheet and the gramophone give. */
class GrimTalesPiano : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(GrimTalesListeners.PIANO_IFACE) { player, _, _, buttonID, _, _ ->
            if (buttonID in 24..37) GrimTalesListeners.pressKey(player, buttonID)
            true
        }
    }
}

/** The south room of the witch's house, where the mouse hole is: its glyph wakes for anyone hunting the pendant. */
class GrimTalesGlyphRoom : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(2901, 3465, 2907, 3467, 0))
    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        val dq = vb(player, GrimTales.VB_DWARFQUEST)
        if (dq in 20..24) {
            set(player, GrimTales.VB_SHOW_GLYPH, 1)
            sendMessage(player, "You sense a strange magical aura around you as you enter this room.")
        }
    }
}

/** Inside the walls: whoever leaves it by any way but the mouse hole is full size again. */
class GrimTalesMouseWalls : MapArea {
    companion object { val WALLS = ZoneBorders(2240, 5504, 2303, 5567) }
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(WALLS)
    override fun areaEnter(entity: Entity) {
        (entity as? Player)?.musicPlayer?.unlock(150) // Mouse Trap
    }
    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        // up or down the nails inside the walls is no leaving: the area's leave came then too, and the player, still
        // shrunk in the walls, was full size to the quest (no way out by the mouse hole was offered)
        if (!logout && !WALLS.insideBorder(player.location.x, player.location.y)) set(player, GrimTales.VB_SMALL, 0)
    }
}

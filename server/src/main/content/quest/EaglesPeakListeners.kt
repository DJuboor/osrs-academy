package content.quest

import content.data.Quests
import content.quest.EaglesPeak.Companion.BIRD_BOOK
import content.quest.EaglesPeak.Companion.BIRD_SEED
import content.quest.EaglesPeak.Companion.BOULDER
import content.quest.EaglesPeak.Companion.BRONZE_FEATHER
import content.quest.EaglesPeak.Companion.CHARLIE
import content.quest.EaglesPeak.Companion.DESERT_EAGLE
import content.quest.EaglesPeak.Companion.DESERT_EAGLE_HUB
import content.quest.EaglesPeak.Companion.DOOR_OPEN
import content.quest.EaglesPeak.Companion.EAGLE_FEATHER
import content.quest.EaglesPeak.Companion.EAGLE_GUARD
import content.quest.EaglesPeak.Companion.FEATHERED_JOURNAL
import content.quest.EaglesPeak.Companion.FEEDERS
import content.quest.EaglesPeak.Companion.FERRET
import content.quest.EaglesPeak.Companion.FERRET_NPC
import content.quest.EaglesPeak.Companion.FOUND_FEATHER
import content.quest.EaglesPeak.Companion.GOLD
import content.quest.EaglesPeak.Companion.GOLDEN_FEATHER
import content.quest.EaglesPeak.Companion.HAS_FERRET
import content.quest.EaglesPeak.Companion.JUNGLE_EAGLE
import content.quest.EaglesPeak.Companion.KEBBIT
import content.quest.EaglesPeak.Companion.LEVERS
import content.quest.EaglesPeak.Companion.METAL_FEATHER
import content.quest.EaglesPeak.Companion.MUSIC_WHERE_EAGLES_LAIR
import content.quest.EaglesPeak.Companion.NICK
import content.quest.EaglesPeak.Companion.NICK_CAMP
import content.quest.EaglesPeak.Companion.NICK_DISGUISE
import content.quest.EaglesPeak.Companion.NICK_NEST
import content.quest.EaglesPeak.Companion.NICK_SHOUT
import content.quest.EaglesPeak.Companion.OPENED_PEAK
import content.quest.EaglesPeak.Companion.POLAR_EAGLE
import content.quest.EaglesPeak.Companion.ROPE
import content.quest.EaglesPeak.Companion.SILVER_FEATHER
import content.quest.EaglesPeak.Companion.STARTED
import content.quest.EaglesPeak.Companion.VB_DESERT_UNBLOCKED
import content.quest.EaglesPeak.Companion.VB_DOOR
import content.quest.EaglesPeak.Companion.VB_ENTERED_BRONZE
import content.quest.EaglesPeak.Companion.VB_ENTERED_GOLD
import content.quest.EaglesPeak.Companion.VB_ENTERED_SILVER
import content.quest.EaglesPeak.Companion.VB_GATE
import content.quest.EaglesPeak.Companion.VB_JUNGLE_VINE
import content.quest.EaglesPeak.Companion.VB_NET_TRAP
import content.quest.EaglesPeak.Companion.VB_NICK_CHAT
import content.quest.EaglesPeak.Companion.VB_TRACKING
import content.quest.EaglesPeak.Companion.VB_WINCH
import core.api.*
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import org.rs09.consts.Components

/*
 * Objects, items and NPCs of Eagles' Peak: Nickolaus' camp and the rocky outcrop, the dungeon's tunnels and feather
 * piles, the three feather caves (bronze: the net trap and four winches; silver: the trail and the giant kebbit; gold:
 * the stone eagles, feeders and levers), the stone door, the guard eagle, Nickolaus' ferret lesson and the eagle
 * transport with its three eyries (the Uzer boulder, the Feldip vine, the Rellekka handholds). Messages are the OSRS
 * transcript's; lines it lacks are marked `// written:`. Tiles marked `// tile:` are placed by reading the cache's
 * map dump, not seen in game.
 */
class EaglesPeakListeners : InteractionListener {

    companion object {
        val MAIN_FROM_OUTSIDE = Location(1995, 4981, 3)   // tile: the cave floor by the exit tunnel 33018 at 1992,4982 (1993,4980 is walled in: no walk led on from it)
        val OUTSIDE = Location(2328, 3496, 0)             // tile: north of the rocky outcrop 19790 at 2328,3494 (2329,3496 is not a tile to stand on)
        val BRONZE_ROOM = Location(1974, 4909, 2)         // tile: north of tunnel 19906 at 1974,4907
        val SILVER_ROOM = Location(1947, 4869, 2)         // tile: north of tunnel 19900 at 1947,4867
        val GOLD_ROOM = Location(1956, 4908, 2)           // tile: south-west of tunnel 19894 at 1957,4909 (the room is y 4908 and below)
        val FROM_BRONZE = Location(1987, 4949, 3)         // tile: east of entrance 33018 at 1985,4948
        val FROM_SILVER = Location(1987, 4972, 3)         // tile: east of entrance 33018 at 1985,4971
        val FROM_GOLD = Location(2021, 4980, 3)           // tile: by entrance 33018 at 2023,4981 (2024,4979 is not a tile to stand on)

        /** The eyries: where an eagle from the peak lands, the way in from outside and the way out. */
        class Eyrie(val name: String, val landing: Location, val inside: Location, val outside: Location)
        val DESERT = Eyrie("desert", Location(3424, 9566, 0), Location(3420, 9562, 0), Location(3405, 3158, 0))   // tile: in front of cave 19425
        val JUNGLE = Eyrie("jungle", Location(2520, 9320, 0), Location(2526, 9322, 0), Location(2512, 2930, 0))   // tile: all three
        val POLAR = Eyrie("polar", Location(2728, 10210, 0), Location(2706, 10207, 0), Location(2744, 3830, 1))   // tile: in front of cave 19762
        val HANDHOLDS_WEST = Location(2732, 3832, 1)      // tile: the hunting ground's nearest to the handholds
        val HUB = Location(2022, 4958, 3)                 // tile: among the peak's three transport eagles

        val VINE_ITEMS = intArrayOf(10029, 10030, 6281, 6283, 6285, 4189) // teasing stick, thatch spars, garden cane
        const val VINE_GROW_MS = 40L * 60 * 1000

        fun inNest(entity: Entity) = entity.location.z == 3 && entity.location.x in 2002..2010 && entity.location.y in 4956..4962

        fun nickolaus(player: Player, id: Int): NPC = findLocalNPC(player, id) ?: NPC(id)

        fun enterTunnel(player: Player, dest: Location, varbit: Int = -1) {
            if (varbit > 0) EaglesPeak.setVb(player, varbit, 1)
            sendMessage(player, "You enter the tunnel.")
            teleport(player, dest)
        }

        fun vineState(player: Player): Int {
            val planted = getAttribute(player, EaglesPeak.ATTR_VINE_PLANTED, 0L)
            val state = when {
                planted == 0L -> 0
                platform.clock.GameClock.millis() - planted < VINE_GROW_MS / 2 -> 1 // academy: game clock
                platform.clock.GameClock.millis() - planted < VINE_GROW_MS -> 2 // academy: game clock
                else -> 3
            }
            if (EaglesPeak.vb(player, VB_JUNGLE_VINE) != state) EaglesPeak.setVb(player, VB_JUNGLE_VINE, state)
            return state
        }

        /** Lasso a giant eagle with a rope and hang on while it flies to [dest]. */
        fun fly(player: Player, eagle: Node, dest: Location) {
            if (!EaglesPeak.transportUnlocked(player)) {
                sendDialogue(player, "You must have completed the Eagles' Peak quest before you can try to lasso a giant eagle.")
                return
            }
            if (!removeItem(player, ROPE)) return
            lock(player, 12)
            face(player, eagle)
            animate(player, 5210)                         // SWING_LASSO
            runWorldTask(3) {
                animate(player, 5211)                     // HANG_ON_LASSO
                if (eagle is NPC) animate(eagle, 1773)    // GIANT_EAGLE_FLY
                player.interfaceManager.closeOverlay()
                player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
            }
            runWorldTask(9) {
                teleport(player, dest)
                animate(player, -1, true)
                player.interfaceManager.closeOverlay()
                player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
                unlock(player)
            }
        }
    }

    private fun hasFeather(player: Player, item: Int, bit: Int) = inInventory(player, item) || EaglesPeak.doorFeathers(player) and bit != 0

    override fun defineListeners() {
        // ---- Ardougne Zoo -----------------------------------------------------------------------------------
        on(CHARLIE, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CharlieEaglesDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, FERRET, CHARLIE) { player, _, with ->
            when {
                isQuestComplete(player, Quests.EAGLES_PEAK) -> DialogueLabeller.open(player, CharlieSpareFerretDialogue(), with as NPC)
                EaglesPeak.stage(player) == HAS_FERRET -> DialogueLabeller.open(player, CharlieEaglesDialogue(), with as NPC)
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            return@onUseWith true
        }

        // ---- Nickolaus ----------------------------------------------------------------------------------------
        on(intArrayOf(NICK_NEST, NICK_CAMP, NICK_SHOUT, NICK, NICK_DISGUISE), IntType.NPC, "talk-to", "shout-to") { player, node ->
            if (node.location.z == 3) DialogueLabeller.open(player, NickolausNestDialogue(), node as NPC)
            else DialogueLabeller.open(player, NickolausCampDialogue(), node as NPC)
            return@on true
        }
        // He is across the chasm: shout from its northern edge
        setDest(IntType.NPC, intArrayOf(NICK_NEST, NICK_SHOUT), "shout-to") { _, _ -> Location(2005, 4968, 3) } // tile: the chasm's edge by the feather piles

        // ---- The camp -----------------------------------------------------------------------------------------
        on(19785, IntType.SCENERY, "inspect") { player, _ ->
            sendMessage(player, "A few logs are still burning so it can't have been unattended long.")
            return@on true
        }
        on(19788, IntType.SCENERY, "inspect") { player, _ ->
            sendMessage(player, "Someone's camping equipment lies scattered across the ground.") // written: no transcript line
            return@on true
        }
        on(19787, IntType.SCENERY, "inspect") { player, _ ->
            val st = EaglesPeak.stage(player)
            when {
                st == STARTED && !EaglesPeak.has(player, BIRD_BOOK) && !EaglesPeak.has(player, METAL_FEATHER) -> {
                    sendDialogue(player, "Amongst the scattered books one in particular grabs your attention; there seems to be something poking out from between the pages.")
                    addItemOrDrop(player, BIRD_BOOK)
                }
                st in FOUND_FEATHER..OPENED_PEAK && !EaglesPeak.has(player, METAL_FEATHER) -> {
                    sendDialogue(player, "Amongst the scattered books you find a small metal feather.")
                    addItemOrDrop(player, METAL_FEATHER)
                }
                else -> sendMessage(player, "These books look like they've been kicked over by someone or something.")
            }
            return@on true
        }
        on(intArrayOf(BIRD_BOOK, FEATHERED_JOURNAL), IntType.ITEM, "read") { player, _ ->
            if (EaglesPeak.stage(player) == STARTED && !EaglesPeak.has(player, METAL_FEATHER)) {
                sendDialogue(player, "As you open the book something falls out from between the pages. It appears to be a small metal feather.")
                addItemOrDrop(player, METAL_FEATHER)
                EaglesPeak.setStage(player, FOUND_FEATHER)
            } else sendMessage(player, "The book is full of notes and sketches of birds.") // written: the book's own text is not local
            return@on true
        }

        // ---- The rocky outcrop (19790: 19925 Inspect until 10, 19926 Enter from 15) -------------------------------
        on(19790, IntType.SCENERY, "inspect") { player, _ ->
            sendDialogue(player, "This area of rock doesn't quite seem to match the rest of the cliff face. There appears to be a thin vertical slot in the middle of the rock, with what appears to be a carving of a feather above it.")
            return@on true
        }
        onUseWith(IntType.SCENERY, METAL_FEATHER, 19790) { player, _, _ ->
            val st = EaglesPeak.stage(player)
            if (st >= OPENED_PEAK) {
                sendMessage(player, "The cliff face has already opened to reveal a tunnel heading into the mountain.")
                return@onUseWith true
            }
            if (st < STARTED) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            lock(player, 4)
            sendDialogue(player, "You place the metal feather into the groove in the cliff face. It seems to catch in some sort of mechanism.")
            runTask(player, 3) {
                EaglesPeak.setStage(player, OPENED_PEAK)
                player.musicPlayer.unlock(MUSIC_WHERE_EAGLES_LAIR)
                sendDialogue(player, "Part of the cliff face swings outwards to reveal a tunnel heading into the mountain.")
            }
            return@onUseWith true
        }
        on(19790, IntType.SCENERY, "enter") { player, _ ->
            if (EaglesPeak.stage(player) < OPENED_PEAK) return@on true
            enterTunnel(player, MAIN_FROM_OUTSIDE)
            return@on true
        }

        // ---- The dungeon's openings: one id at four places ------------------------------------------------------
        on(33018, IntType.SCENERY, "enter") { player, node ->
            when (node.location.x to node.location.y) {
                1985 to 4948 -> enterTunnel(player, BRONZE_ROOM, VB_ENTERED_BRONZE)
                1985 to 4971 -> enterTunnel(player, SILVER_ROOM, VB_ENTERED_SILVER)
                2023 to 4981 -> enterTunnel(player, GOLD_ROOM, VB_ENTERED_GOLD)
                else -> enterTunnel(player, OUTSIDE)
            }
            return@on true
        }
        on(19906, IntType.SCENERY, "enter") { player, _ -> enterTunnel(player, FROM_BRONZE); return@on true }
        on(19900, IntType.SCENERY, "enter") { player, _ -> enterTunnel(player, FROM_SILVER); return@on true }
        on(19894, IntType.SCENERY, "enter") { player, _ -> enterTunnel(player, FROM_GOLD); return@on true }

        // ---- Giant feathers: the eagle feathers, and the first meeting with Nickolaus ---------------------------
        on(19922, IntType.SCENERY, "take") { player, _ ->
            if (freeSlots(player) == 0 && !inInventory(player, EAGLE_FEATHER)) {
                sendMessage(player, "You don't have enough inventory space.")
                return@on true
            }
            animate(player, 832)
            addItem(player, EAGLE_FEATHER)
            if (EaglesPeak.stage(player) == OPENED_PEAK && EaglesPeak.vb(player, VB_NICK_CHAT) == 0)
                DialogueLabeller.open(player, NickolausNestDialogue(approach = true), nickolaus(player, NICK_NEST))
            return@on true
        }

        // ---- Bronze feather: the net trap and the four winches -------------------------------------------------
        on(19980, IntType.SCENERY, "take-from") { player, node ->
            when {
                hasFeather(player, BRONZE_FEATHER, 4) -> sendMessage(player, "I already have a bronze feather like that.")
                EaglesPeak.bronzeSolved(player) -> {
                    animate(player, 832)
                    addItemOrDrop(player, BRONZE_FEATHER)
                }
                EaglesPeak.vb(player, VB_NET_TRAP) == 0 -> {
                    EaglesPeak.setVb(player, VB_NET_TRAP, 1)
                    animateScenery(player, node as Scenery, 5296)   // EAGLEPEAK_NET_TRAP_TRIGGER
                    sendMessage(player, "As you reach for the bronze feather, the netting on the ground shoots upwards, snatching the pedestal out of your reach.")
                }
                else -> sendMessage(player, "The pedestal is held out of your reach by the netting.") // written: no transcript line
            }
            return@on true
        }
        on(intArrayOf(19976, 19977, 19978, 19979), IntType.SCENERY, "operate") { player, node ->
            val i = node.id - 19976
            when {
                EaglesPeak.vb(player, VB_WINCH[i]) == 1 -> sendMessage(player, "The winch doesn't seem to turn any further.")
                EaglesPeak.vb(player, VB_NET_TRAP) == 0 -> sendMessage(player, "The winch turns freely; it doesn't seem to be pulling against anything.") // written: the transcript's line is missing
                else -> {
                    lock(player, 3)
                    animate(player, 5299)                               // EAGLEPEAK_WINCH
                    EaglesPeak.setVb(player, VB_WINCH[i], 1)
                    sendMessage(player, "You wind the winch until it won't go any further.")
                    if (EaglesPeak.winchesDone(player)) {
                        EaglesPeak.setVb(player, VB_NET_TRAP, 0)
                        getScenery(1974, 4915, 2)?.let { animateScenery(player, it, 5297) } // EAGLEPEAK_NET_TRAP_DROP
                    }
                }
            }
            return@on true
        }

        // ---- Silver feather: the trail and the giant kebbit --------------------------------------------------
        on(19974, IntType.SCENERY, "inspect") { player, _ ->
            val t = EaglesPeak.vb(player, VB_TRACKING)
            when {
                getDynLevel(player, Skills.HUNTER) < 27 -> sendDialogue(player, "There is a clear patch in the layer of dust covering the top of the pedestal. It looks like something lay here recently, but you don't have a high enough Hunter level to determine where it may have gone.")
                t == 0 -> {
                    EaglesPeak.setVb(player, VB_TRACKING, 1)
                    sendDialogue(player, "There is a clear patch in the layer of dust covering the top of the pedestal. It looks like something lay here recently. Around the base of the pedestal you spy what appear to be faint footprints leading away from the area.")
                }
                else -> sendDialogue(player, "There is a clear patch in the layer of dust covering the top of the pedestal. It looks like something lay here recently, but you can't find any further clues as to where it may have gone.")
            }
            return@on true
        }
        on(intArrayOf(19969, 19970, 19971), IntType.SCENERY, "inspect") { player, node ->
            val t = EaglesPeak.vb(player, VB_TRACKING)
            val wanted = if (node.id == 19969) 1 else if (node.id == 19970) 2 else -1
            when {
                wanted < 0 || t < wanted -> sendMessage(player, "Closer inspection reveals the rocks to be hard, grey and generally just rock-like.")
                t > wanted -> sendMessage(player, "Apart from the unusual tracks you found earlier, there is little else to find amongst these rocks.")
                wanted == 1 -> {
                    EaglesPeak.setVb(player, VB_TRACKING, 2)
                    sendDialogue(player, "These rocks appear to have shifted recently. Further inspection reveals faint tracks among the debris, although they aren't tracks you recognise.")
                }
                else -> {
                    EaglesPeak.setVb(player, VB_TRACKING, 3)
                    sendDialogue(player, "After carefully examining the rocks, you manage to pick up the mysterious trail again. The tracks aren't entirely unfamiliar, but they do seem somewhat larger than any you have seen before.")
                }
            }
            return@on true
        }
        on(36713, IntType.SCENERY, "inspect") { player, _ ->
            val t = EaglesPeak.vb(player, VB_TRACKING)
            when {
                t == 3 || (t == 4 && getAttribute<NPC?>(player, "eaglespeak:kebbit", null)?.isActive != true) -> {
                    sendMessage(player, "You peer down the tunnel for signs of the mysterious creature.")
                    sendChat(player, "Er...")
                    EaglesPeak.setVb(player, VB_TRACKING, 4)
                    val kebbit = NPC(KEBBIT, Location(1971, 4884, 2)) // tile: in front of the opening
                    kebbit.isRespawn = false
                    kebbit.init()
                    setAttribute(player, "eaglespeak:kebbit", kebbit)
                    kebbit.attack(player)
                }
                t == 5 && !inInventory(player, SILVER_FEATHER) && EaglesPeak.doorFeathers(player) and 2 == 0 -> {
                    sendDialogue(player, "Upon closer inspection you find a small silver feather at the entrance to the tunnel.")
                    addItemOrDrop(player, SILVER_FEATHER)
                }
                else -> sendMessage(player, "This tunnel seems to get thinner quite quickly. I doubt a human could fit down it.")
            }
            return@on true
        }

        // ---- Golden feather: bird seed, the stone eagles' feeders and the gates' levers ---------------------------
        on(19919, IntType.SCENERY, "take-from") { player, _ ->
            if (freeSlots(player) == 0 && !inInventory(player, BIRD_SEED)) {
                sendMessage(player, "You don't have enough inventory space.")
                return@on true
            }
            animate(player, 832)
            addItem(player, BIRD_SEED)
            sendMessage(player, "You take a handful of the birdseed-like substance from the holder.")
            return@on true
        }
        onUseWith(IntType.SCENERY, BIRD_SEED, *FEEDERS) { player, _, with ->
            val step = EaglesPeak.goldStep(player)
            val next = GOLD.getOrNull(step)
            if (next == null || next.feeder != with.id || EaglesPeak.leverMask(player) != next.levers) {
                sendMessage(player, "Putting feed into this feeder seems to have no effect.")
                return@onUseWith true
            }
            if (!removeItem(player, BIRD_SEED)) return@onUseWith true
            lock(player, 3)
            animate(player, 5300)                                       // EAGLEPEAK_FEEDER
            EaglesPeak.setGoldStep(player, step + 1)
            sendMessage(player, "With a low grinding, a stone eagle slides along its track towards the feeder.") // written: the transcript has none
            return@onUseWith true
        }
        on(LEVERS, IntType.SCENERY, "pull-down", "push-up") { player, node ->
            val i = LEVERS.indexOf(node.id)
            lock(player, 2)
            animate(player, 2140)
            EaglesPeak.setVb(player, VB_GATE[i], 1 - EaglesPeak.vb(player, VB_GATE[i]))
            sendMessage(player, "As you move the lever you hear a low grinding elsewhere in the caves.")
            return@on true
        }
        on(19945, IntType.SCENERY, "pull") { player, _ ->
            DialogueLabeller.open(player, ResetLeverDialogue(), NPC(NICK))
            return@on true
        }
        on(19950, IntType.SCENERY, "take-from") { player, _ ->
            when {
                hasFeather(player, GOLDEN_FEATHER, 1) -> sendMessage(player, "I already have a golden feather like that.")
                !EaglesPeak.goldSolved(player) -> sendMessage(player, "A stone eagle blocks the way to the pedestal.") // written: in OSRS the eagle blocks the corridor itself
                else -> {
                    animate(player, 832)
                    addItemOrDrop(player, GOLDEN_FEATHER)
                }
            }
            return@on true
        }

        // ---- The stone door to the nest ------------------------------------------------------------------------
        on(intArrayOf(19991, 19843), IntType.SCENERY, "open") { player, node ->
            if (EaglesPeak.doorFeathers(player) != 7 && EaglesPeak.stage(player) < DOOR_OPEN) {
                sendDialogue(player, "The door seems to be locked in place. There is an engraving of an eagle on the door. Three of the feathers illustrated in the engraving seem to be cut deeper than the others. It looks like they may once have contained some sort of decoration.")
                return@on true
            }
            // The door is two leaves on the west edge of x 2003: pass from one side to the other (2003 is the nest's side)
            val y = node.location.y
            teleport(player, if (player.location.x <= 2002) Location(2004, y, 3) else Location(2002, y, 3))
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(METAL_FEATHER, EAGLE_FEATHER, BRONZE_FEATHER, SILVER_FEATHER, GOLDEN_FEATHER), 19991, 19843) { player, used, _ ->
            val door = EaglesPeak.doorFeathers(player)
            val bit = when (used.id) { GOLDEN_FEATHER -> 1; SILVER_FEATHER -> 2; BRONZE_FEATHER -> 4; else -> 0 }
            when {
                door == 7 || EaglesPeak.stage(player) >= DOOR_OPEN -> sendDialogue(player, "The engraving is already complete. There is nowhere left to put this feather.")
                used.id == METAL_FEATHER -> sendDialogue(player, "Unfortunately this metal feather doesn't seem to match any of the indentations in the engraving.")
                used.id == EAGLE_FEATHER -> sendDialogue(player, "There doesn't seem to be any way of attaching this feather to the engraving. The indentations look like they probably contained some sort of decoration rather than real feathers, although there is no sign of their whereabouts now.")
                door and bit != 0 -> sendDialogue(player, "The engraving is already complete. There is nowhere left to put this feather.")
                removeItem(player, used.id) -> {
                    EaglesPeak.setVb(player, VB_DOOR, door or bit)
                    if (bit == 2) EaglesPeak.setVb(player, VB_TRACKING, 6)
                    if (door or bit == 7) {
                        EaglesPeak.setStage(player, DOOR_OPEN)
                        sendDialogue(player, "As you insert the metallic feather into the final indentation you hear a low grinding as if stone blocks were moving against one another.")
                    } else sendDialogue(player, "You insert the metallic feather into one of the feather-shaped indentations in the engravings.")
                }
            }
            return@onUseWith true
        }

        // ---- The guard eagle before the nest -----------------------------------------------------------------
        on(EAGLE_GUARD, IntType.NPC, "walk-past") { player, node ->
            val into = !inNest(player)
            if (!EaglesPeak.disguised(player)) {
                lock(player, 3)
                face(node as NPC, player)
                animate(node, 5281)                                     // GIANT_EAGLE_ATTACK
                animate(player, 5293)                                   // EAGLEPEAK_STUMBLEBACK
                impact(player, (1..10).random())
                sendMessage(player, "The eagle knocks you back from its nest.") // written: no transcript line
                return@on true
            }
            sendMessage(player, "You edge cautiously past the eagle; it doesn't seem to object.")
            teleport(player, if (into) Location(2006, 4958, 3) else Location(2006, 4952, 3)) // tile: either side of the guard at 2007,4954
            return@on true
        }

        // ---- The eagle transport ------------------------------------------------------------------------------
        onUseWith(IntType.NPC, ROPE, DESERT_EAGLE, JUNGLE_EAGLE, POLAR_EAGLE, DESERT_EAGLE_HUB) { player, _, with ->
            val atPeak = with.location.z == 3
            val dest = when {
                !atPeak -> HUB
                with.id == JUNGLE_EAGLE -> JUNGLE.landing
                with.id == POLAR_EAGLE -> POLAR.landing
                else -> DESERT.landing
            }
            fly(player, with, dest)
            return@onUseWith true
        }

        // Uzer: the boulder in the desert eyrie (45 Strength)
        on(BOULDER, IntType.NPC, "push") { player, node ->
            if (getDynLevel(player, Skills.STRENGTH) < 45) {
                sendMessage(player, "You need a Strength level of 45 to move this boulder.") // written: no transcript line
                return@on true
            }
            lock(player, 4)
            face(player, node)
            animate(player, 5311)                                       // EAGLEPEAK_DESERT_BOULDER_PUSH
            animate(node as NPC, 5309)                                  // EAGLEPEAK_DESERT_BOULDER_ROLL
            EaglesPeak.setVb(player, VB_DESERT_UNBLOCKED, 1)
            runTask(player, 3) { teleport(player, if (player.location.y < node.location.y) Location(3420, 9567, 0) else Location(3420, 9562, 0)) } // tile: either side of the boulder
            return@on true
        }
        on(19425, IntType.SCENERY, "enter") { player, _ -> teleport(player, DESERT.inside); return@on true }
        on(intArrayOf(19791, 19792), IntType.SCENERY, "exit") { player, _ -> teleport(player, DESERT.outside); return@on true }

        // Feldip: the vine grows from a stick, spar or cane in about forty minutes
        onUseWith(IntType.SCENERY, VINE_ITEMS, 19966) { player, used, _ ->
            if (vineState(player) != 0) {
                sendMessage(player, "The vine is already supported.") // written: no transcript line
                return@onUseWith true
            }
            if (!removeItem(player, used.id)) return@onUseWith true
            setAttribute(player, EaglesPeak.ATTR_VINE_PLANTED, platform.clock.GameClock.millis()) // academy: game clock
            vineState(player)
            sendMessage(player, "You push it into the ground beside the young vine for the vine to grow up.") // written
            runWorldTask(6000) { // forty minutes at 400 ms; vineState itself reads the clock
                if (vineState(player) == 3) sendMessage(player, "Those vines should be worth checking on now.")
            }
            return@onUseWith true
        }
        on(19966, IntType.SCENERY, "climb") { player, _ ->
            if (vineState(player) < 3) {
                sendMessage(player, "The vine isn't strong enough to hold your weight yet.") // written: no transcript line
                return@on true
            }
            animate(player, 828)
            teleport(player, JUNGLE.inside)
            return@on true
        }
        on(19753, IntType.SCENERY, "enter") { player, _ ->
            if (vineState(player) < 3) sendMessage(player, "The cave mouth is too high up the cliff to reach without something to climb.") // written
            else teleport(player, JUNGLE.inside)
            return@on true
        }
        // Climbing down the vine from inside works before it is fully grown
        on(intArrayOf(19759, 19760), IntType.SCENERY, "exit") { player, _ -> teleport(player, JUNGLE.outside); return@on true }

        // Rellekka: the handholds up to the polar eyrie (35 Agility)
        on(intArrayOf(19846, 19847), IntType.SCENERY, "climb") { player, _ ->
            if (getDynLevel(player, Skills.AGILITY) < 35) {
                sendMessage(player, "You need an Agility level of 35 to climb these handholds.") // written: no transcript line
                return@on true
            }
            animate(player, 740)
            teleport(player, if (player.location.x < 2742) POLAR.outside else HANDHOLDS_WEST)
            return@on true
        }
        // a gap the map leaves unwalkable parts the hunting ground from the handholds' own west end
        setDest(IntType.SCENERY, intArrayOf(19846, 19847), "climb") { mover, _ -> if (mover.location.x < 2742) HANDHOLDS_WEST else POLAR.outside }
        on(19762, IntType.SCENERY, "enter") { player, _ -> teleport(player, POLAR.inside); return@on true }
        on(intArrayOf(19763, 19764), IntType.SCENERY, "exit") { player, _ -> teleport(player, POLAR.outside); return@on true }
    }
}

/** The reset lever outside the golden feather's cave. */
class ResetLeverDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("As you reach for the lever, you notice the word 'reset' engraved into the handle in large angular letters.")
        options(
            core.game.dialogue.DialogueOption("yes", "Yes, pull the reset lever.", skipPlayer = true),
            core.game.dialogue.DialogueOption("no", "On second thoughts, not just yet.", skipPlayer = true),
            title = "Are you sure you wish to pull this lever?"
        )
        label("yes")
            exec { player, _ ->
                if (EaglesPeak.goldStep(player) == 0 && EaglesPeak.leverMask(player) == 0) {
                    sendMessage(player, "You pull the lever, but nothing much seems to happen.")
                } else {
                    EaglesPeak.resetGold(player)
                    sendMessage(player, "As you move the lever you hear a low grinding elsewhere in the caves.")
                }
            }
        label("no")
    }
}

/** The giant kebbit with the silver feather: beating it leaves the feather at the tunnel's mouth. */
class EaglesPeakKebbitBehavior : NPCBehavior(KEBBIT) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player && EaglesPeak.vb(killer, VB_TRACKING) == 4) EaglesPeak.setVb(killer, VB_TRACKING, 5)
    }
}

/** Nickolaus shows how a box trap baited with meat takes a ferret (the transcript's cutscene). */
class FerretLessonCutscene(player: Player) : Cutscene(player) {
    private val trap = intArrayOf(15, 45)   // tile: beside the camp, region 9270 local

    override fun setup() {
        setExit(Location(2318, 3505, 0))      // tile: by the camp
        loadRegion(9270)
        addNPC(NICK, 14, 47, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(6) }
            1 -> {
                teleport(player, 13, 46)
                addScenery(19187, base.transform(trap[0], trap[1], 0))   // a laid box trap
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                moveCamera(18, 40, 600)
                rotateCamera(15, 45)
                playerDialogueUpdate(FacialExpression.ASKING, "Okay, so we've baited the trap with meat, now what?")
            }
            3 -> dialogueUpdate(NICK, FacialExpression.NEUTRAL, "And now...we wait. Quietly!")
            4 -> playerDialogueUpdate(FacialExpression.ASKING, "But what if I don't like waiting for things?")
            5 -> dialogueUpdate(NICK, FacialExpression.NEUTRAL, "Did I mention we wait quietly?")
            6 -> {
                addNPC(FERRET_NPC, 22, 41, Direction.WEST)
                dialogueUpdate(NICK, FacialExpression.NEUTRAL, "Shhh, here comes something.")
            }
            7 -> {
                dialogueClose()
                getNPC(FERRET_NPC)?.let { move(it, trap[0], trap[1] - 1) }
                timedUpdate(6)
            }
            8 -> {
                getNPC(FERRET_NPC)?.clear()
                getObject(trap[0], trap[1])?.let { animateScenery(it, 5175); removeScenery(it) } // BOXTRAP_CATCHING
                addScenery(19189, base.transform(trap[0], trap[1], 0))   // the shaking, full box trap
                timedUpdate(3)
            }
            9 -> dialogueUpdate(NICK, FacialExpression.HAPPY, "Ha ha, there you go! One gift-wrapped ferret ready for delivery.")
            10 -> end {
                addItemOrDrop(player, FERRET)
                EaglesPeak.setStage(player, HAS_FERRET)
                DialogueLabeller.open(player, FerretLessonAfterDialogue(), findLocalNPC(player, NICK_CAMP) ?: NPC(NICK))
            }
        }
    }
}

class FerretLessonAfterDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.NEUTRAL, NICK, "See, it's all just a matter of patience.")
        player("Great, thanks!")
    }
}

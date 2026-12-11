package content.quest.mourningsendpartii

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.skill.agility.AgilityHandler
import content.quest.mourningsendpartii.LightTemple.CRYSTAL
import content.quest.mourningsendpartii.LightTemple.EMPTY
import content.quest.mourningsendpartii.LightTemple.FRACTURED_1
import content.quest.mourningsendpartii.LightTemple.FRACTURED_2
import content.quest.mourningsendpartii.LightTemple.HAND_MIRROR
import content.quest.mourningsendpartii.LightTemple.MIRROR
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.BLACKENED_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.CHARGED_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.CHISEL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.COLOUR_WHEEL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.COMPLETE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.FOUND_TEAM
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.HAS_KEY
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.ITEM_LIST
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.JOURNAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.NEW_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.NEW_KEY
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.ROPE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.SEALED
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.TEMPLE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.TRINKET
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_CHESTS
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_DWARF
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_ENTERED
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_ROPE
import core.api.*
import core.api.utils.PlayerCamera
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/**
 * The Temple of Light and the way to it: the mine door and the dead dig team, the pillars and their mirrors and
 * crystals, the light doors, the crystal collector and the five chests, the stairs, hand-holds, low walls and rope,
 * Thorgel and the dwarves' tunnel, the Death Altar and the safeguard crystal.
 */
class LightTempleListeners : InteractionListener, InterfaceListener, LoginListener {

    companion object {
        const val MINE_DOOR = 8789
        const val DESK = 8799
        const val GUARD_JOURNAL = 9763
        const val GUARD_WHEEL = 9764
        val CORPSES = intArrayOf(9765, 9766, 9767)
        val DARK_CRYSTAL = intArrayOf(9750, 9751, 9752)
        const val DEATH_ALTAR = 2488
        const val LEVER = 9749
        const val COLLECTOR = 9748
        val CHESTS = intArrayOf(9754, 9756, 9760, 9758, 9762)   // in VB_CHESTS' order
        val PILLAR_OBJECTS = (9898..9937).toList().toIntArray() + LightTemple.PILLARS.map { it.obj }.toIntArray()
        const val FIXED_PILLAR = 9973
        val DOOR_OBJECTS = LightTemple.DOORS.map { it.obj }.toIntArray()
        const val OPEN_DOOR = 9775
        const val WALL_SUPPORT = 10033
        const val LOW_WALL = 10035
        const val ROCK = 10036
        val ROPE_UP = intArrayOf(10038, 10040)
        const val TUNNEL = 9977
        val CAVE_STAIRS = intArrayOf(9974, 9975)
        val THORGEL = intArrayOf(2788, 2789)
        const val SHADOW = 2782
        const val MIRROR_INTERFACE = 181
        const val ROTATE_BUTTON = 14
        /** The interface's six hidden layers, one per way the mirror can face (N, E, S, W, up, down). */
        val MIRROR_LAYERS = intArrayOf(10, 11, 12, 9, 7, 8)
        private const val AT_PILLAR = "mep2:pillar"

        private val CRYSTAL_NAME = mapOf(6640 to "red", 6641 to "yellow", 6642 to "green", 6643 to "cyan", 6644 to "blue", 6645 to "magenta")

        /** What the collector owes: everything the chests have given that is neither carried, banked nor standing in a pillar. */
        fun owed(player: Player): Map<Int, Int> {
            val c = VB_CHESTS.map { getVarbit(player, it) }
            val earned = linkedMapOf(
                HAND_MIRROR to 4 + 2 * c[0] + 2 * c[1] + 2 * c[2] + 3 * c[4],
                6641 to 1, 6643 to c[0], FRACTURED_1 to c[2], 6644 to c[3], FRACTURED_2 to c[4],
            )
            return earned.mapValues { (id, n) -> n - amountInInventory(player, id) - player.bank.getAmount(id) - LightTemple.placed(player, id) }.filterValues { it > 0 }
        }

        fun doorAt(loc: Location): LightTemple.Door? = LightTemple.DOORS.firstOrNull { it.z == loc.z && it.x == loc.x && (it.y == loc.y || (it.obj == 9788 && loc.y in 4638..4640)) }

        /** Steps through a light door if this player's light holds it open. */
        fun pass(player: Player, loc: Location): Boolean {
            val door = doorAt(loc) ?: return false
            val dx = loc.x - player.location.x
            val dy = loc.y - player.location.y
            if (Math.abs(dx) + Math.abs(dy) != 1) return true
            if (!LightTemple.doorOpen(player, door)) {
                sendMessage(player, "The door of light is solid. Light of the right colour must fall on it.")
                return true
            }
            teleport(player, loc.transform(dx, dy, 0))
            if (door.obj == 9788 && getVarbit(player, VB_ENTERED) == 0) {
                setVarbit(player, VB_ENTERED, 1, true)
                setVarbit(player, VB_DWARF, 1, true)
                findLocalNPC(player, THORGEL[0])?.let { DialogueLabeller.open(player, ThorgelDialogue(), it) }
            }
            return true
        }

        fun showMirror(player: Player, facing: Int) {
            for ((dir, layer) in MIRROR_LAYERS.withIndex()) setComponentVisibility(player, MIRROR_INTERFACE, layer, dir != facing)
        }

        private fun wrap(text: String, width: Int = 27): List<String> {
            val out = ArrayList<String>()
            var cur = StringBuilder()
            for (word in text.split(' ')) {
                if (cur.isNotEmpty() && cur.length + 1 + word.length > width) { out.add(cur.toString()); cur = StringBuilder() }
                if (cur.isNotEmpty()) cur.append(' ')
                cur.append(word)
            }
            if (cur.isNotEmpty()) out.add(cur.toString())
            return out
        }

        /** Edern's journal, from the 2009 wiki's transcript of the book. */
        private val JOURNAL_ENTRIES = listOf(
            "" to "I start this new journal as I start my new life, I leave behind all that I was as I take a stand for the Elven race.<p>It is my hope that we can at last find peace with our misguided brethren and return home. To stay here is to condemn ourselves to an eternity of chaos. To this end we must each do all that we can, for the greater good.",
            "Year 0 Day 1" to "The Death Guard is an old and honourable society and so I have enrolled, I have 1 more day in the city before I go for training.<p>I was speaking to my brother Iestin, he was telling me of the research he has been doing on the under-city, he thinks he may have found the location of the old Grand Library. It is a shame his research will never amount to anything, no one will ever enter that place - the seals were placed on it over 2000 years ago by Seren herself.<p>He asked how my historical study of the Eastern realms was going. I did not have the heart to tell him, I will wait until tomorrow.",
            "Year 0 Day 2" to "I have put the last of my affairs in order. Iestin begged me not to go, telling me that I should stick with my research. I think my big brother may have had his nose in a book too long, he does not see what is happening to our people, we must regain our heritage if we are to survive on this world. Besides, if I am ever to know anything about the Eastern Realm I should go and see the land myself.<p>This may be the last night I spend in the home of my ancestors.",
            "Year 2 Day 2" to "It seems a shame to have lost 2 years from my Journal but I can understand the need for secrecy. I am told that when the subjects covered in that portion of my journal are no longer an issue of security the pages will be returned to me.<p>At least I finished training, I'm told that my first assignment will be in a human city. I wonder what they look like.<p>I was able to get an hour free in the city before leaving for my first post. I found Iestin in the same library I had left him in 2 years ago. It was good to see him again after such a time, although his research has led him to some absurd conclusions. He thinks that one of the 9 seals to the under-city is broken. Though I am sure there are too many safeguards for such to be true. I wish I had more time for him.<p>This evening I camp on the peaks of Arandar, tomorrow I report for my first day in service to the Death Guard.",
            "Year 2 Day 3" to "The induction to my new post was poor at best, I was not even assigned a bunk. The rest of the day was spent in a watch tower occasionally getting attacked by pigeons. The humans are not so different as I thought they would be, although they live like animals.",
            "Year 2 Day 6" to "I have been kept very busy by guard duty over the last few days and this is the first chance I've had to make an entry in my journal.<p>I have bad feelings about the work I undertake. It seems to me that any task that requires us to treat other beings as poorly as we are treating those humans can only come to ill, but we must each do all that we can, for the greater good.",
            "Year 2 Day 7" to "I have spent my day in the pointless exercise of chasing sheep about with a big wooden device, after wasting all the shots I tried putting vials of dye into it, in the end I only succeeded in breaking the device.<p>I have been told that I will be doing paperwork all day tomorrow, I can not do as much damage in the office I was told.",
            "Year 2 Day 8" to "Today was quite something, I got a promotion. It looks like those years of study paid off after all. I am now in charge of collating all the historical data we are collecting in the excavation site.<p>While filing some papers I could not help noticing lots of fragments from an old page, putting these pieces together revealed a message: 'Seren's light will open the doors, Her crystal is but a filter'. It seems no-one else had spotted that before, I think I have earned the respect of my colleagues today.",
            "Year 2 Day 10" to "For the last 2 days I have worked cataloguing all the findings, then today a messenger turned up with a document requesting that 'all materials from the excavation site should be returned to Prifddinas'. I wish I could join them on that journey. I hope my brother is well.<p>There is a rumour going around of a great human who reopened the well of voyage, and in the process of doing so banished the crazed mage. I wonder if this has anything to do with the prophecies.",
            "Year 2 Day 17" to "One of the slaves escaped and ran off down the south west cavern today, he was found some hours later in a small crevasse rocking back and forth repeating over and over 'No shadows get me'.<p>It looks like I will be the one to get to go look for these shadows, I just got my orders to take a team and investigate the tunnel. I am to be briefed in the morning.",
        )
        private val JOURNAL_PAGES: Array<PageSet> by lazy {
            val lines = ArrayList<String>()
            for ((title, body) in JOURNAL_ENTRIES) {
                while (lines.size % 11 != 0) lines.add("")      // each entry starts a page
                if (title.isNotEmpty()) { lines.add("<col=08088A>$title</col>"); lines.add("") }
                for (para in body.split("<p>")) { lines.addAll(wrap(para)); lines.add("") }
            }
            lines.chunked(22).map { spread ->
                val left = Page(*spread.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray())
                val right = Page(*spread.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray())
                PageSet(left, right)
            }.toTypedArray()
        }
    }

    override fun login(player: Player) {
        if (MourningsEndPartII.stage(player) > 0) LightTemple.refresh(player)
    }

    private fun stairs(player: Player, dest: Location, up: Boolean): Boolean {
        teleport(player, dest)
        return true
    }

    override fun defineListeners() {
        // ---- the mine ----
        on(MINE_DOOR, IntType.SCENERY, "open") { player, node ->
            if (inInventory(player, NEW_KEY)) handleAutowalkDoor(player, node.asScenery())
            else sendMessage(player, "The door is locked.")
            return@on true
        }
        on(DESK, IntType.SCENERY, "search") { player, _ ->
            // the transcript has no text for the desk; Essyllt: "help yourself to one from my desk"
            if (MourningsEndPartII.stage(player) >= HAS_KEY && !hasAnItem(player, NEW_KEY).exists() && freeSlots(player) > 0) {
                addItem(player, NEW_KEY)
                sendItemDialogue(player, NEW_KEY, "You take a newly cut key from the desk.")
            } else sendMessage(player, "You search the desk but find nothing of use.")
            return@on true
        }
        on(GUARD_JOURNAL, IntType.SCENERY, "search") { player, _ ->
            if (hasAnItem(player, JOURNAL).exists() || freeSlots(player) == 0) sendDialogue(player, "The man died with nothing.")
            else { addItem(player, JOURNAL); sendItemDialogue(player, JOURNAL, "You find a journal.") }
            return@on true
        }
        on(GUARD_WHEEL, IntType.SCENERY, "search") { player, _ ->
            when {
                hasAnItem(player, COLOUR_WHEEL).exists() -> sendDialogue(player, "The man died with nothing.")
                freeSlots(player) == 0 -> sendItemDialogue(player, COLOUR_WHEEL, "You find a colour wheel and some notes but you don't have enough room to take them.")
                else -> { addItem(player, COLOUR_WHEEL); sendItemDialogue(player, COLOUR_WHEEL, "You find a colour wheel and some notes.") }
            }
            return@on true
        }
        on(CORPSES, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "The man died with nothing.")
            return@on true
        }
        on(JOURNAL, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "Edern's Journal", JOURNAL_PAGES); true }
            return@on true
        }
        on(ITEM_LIST, IntType.ITEM, "read") { player, _ ->
            val left = ThorgelList.remaining(player)
            openInterface(player, 275)
            setInterfaceText(player, "Thorgel's list", 275, 2)
            for (i in 0 until 100) setInterfaceText(player, left.getOrNull(i)?.let { getItemName(it) } ?: "", 275, 11 + i)
            return@on true
        }

        // ---- the safeguard crystal and the altar ----
        on(DARK_CRYSTAL, IntType.SCENERY, "search") { player, _ ->
            if (getVarbit(player, VB_CRYSTAL) == 1) sendMessage(player, "The crystal shines with a steady light.")
            else sendItemDialogue(player, BLACKENED_CRYSTAL, "There are many blackened crystal shards here. They are firmly attached. You'll need something suitable to chip one off.")
            return@on true
        }
        onUseWith(IntType.SCENERY, CHISEL, *DARK_CRYSTAL) { player, _, _ ->
            when {
                getVarbit(player, VB_CRYSTAL) == 1 -> sendMessage(player, "The crystal shines with a steady light.")
                hasAnItem(player, BLACKENED_CRYSTAL).exists() || freeSlots(player) == 0 -> sendMessage(player, "You have no need of another shard.")
                else -> {
                    animate(player, 4470)
                    addItem(player, BLACKENED_CRYSTAL)
                    sendItemDialogue(player, BLACKENED_CRYSTAL, "You chip off one of the many blackened shards.")
                }
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, NEW_CRYSTAL, DEATH_ALTAR) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                addItem(player, CHARGED_CRYSTAL)
                sendItemDialogue(player, CHARGED_CRYSTAL, "You place the crystal on the altar. It starts to glow with a strange light.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, CHARGED_CRYSTAL, *DARK_CRYSTAL) { player, used, _ ->
            if (MourningsEndPartII.stage(player) >= TEMPLE && removeItem(player, used.asItem())) {
                setVarbit(player, VB_CRYSTAL, 1, true)
                MourningsEndPartII.setStage(player, SEALED)
                sendItemDialogue(player, CHARGED_CRYSTAL, "You place the powered crystal amongst the other shards.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, NEW_CRYSTAL, *DARK_CRYSTAL) { player, _, _ ->
            sendMessage(player, "The new crystal is lifeless. It must be given power before it can join the others.")
            return@onUseWith true
        }

        // ---- stairs and ladders ----
        on(10015, IntType.SCENERY, "climb-up") { player, node ->
            val l = node.location
            stairs(player, when {
                l.z == 0 && l.x == 1902 -> Location.create(1901, 4639, 1)
                l.z == 0 -> Location.create(1890, 4639, 1)
                l.y == 4635 -> Location.create(1891, 4634, 2)
                else -> Location.create(1891, 4644, 2)
            }, true)
        }
        on(10016, IntType.SCENERY, "climb-down") { player, node ->
            val l = node.location
            stairs(player, when {
                l.z == 1 && l.x == 1902 -> Location.create(1905, 4639, 0)
                l.z == 1 -> Location.create(1886, 4639, 0)
                l.y == 4635 -> Location.create(1891, 4638, 1)
                else -> Location.create(1891, 4640, 1)
            }, false)
        }
        on(10017, IntType.SCENERY, "climb-up") { player, node -> stairs(player, Location.create(1892, node.location.y, 2), true) }
        on(10018, IntType.SCENERY, "climb-down") { player, node -> stairs(player, Location.create(1896, node.location.y, 1), false) }
        on(9978, IntType.SCENERY, "climb-up") { player, node ->
            animate(player, 828)
            stairs(player, Location.create(1898, if (node.location.y < 4640) 4612 else 4666, 2), true)
        }
        on(9979, IntType.SCENERY, "climb-down") { player, node ->
            animate(player, 827)
            stairs(player, Location.create(1898, if (node.location.y < 4640) 4612 else 4666, 1), false)
        }

        // ---- the hand-holds, the low walls and the rope ----
        on(WALL_SUPPORT, IntType.SCENERY, "climb") { player, _ ->
            if (getStatLevel(player, Skills.AGILITY) < 60) {
                sendMessage(player, "You need an Agility level of at least 60 to cross the wall supports.")
                return@on true
            }
            val west = player.location.x <= 1905
            val start = Location.create(if (west) 1901 else 1911, 4613, 1)
            val end = Location.create(if (west) 1911 else 1901, 4613, 1)
            // 91 Agility never falls (the level Jagex gave); 60 makes it two times in five
            val level = getDynLevel(player, Skills.AGILITY)
            if (RandomFunction.random(100) >= 40 + (level - 60) * 2) {
                sendMessage(player, "You lose your grip on the wall supports...")
                AgilityHandler.fail(player, 2, Location.create(1906, 4613, 0), Animation.create(764), 5, "...and fall to the floor below.")
            } else {
                AgilityHandler.forceWalk(player, -1, start, end, Animation.create(1118), 10, 0.0, null)
            }
            return@on true
        }
        on(LOW_WALL, IntType.SCENERY, "climb-over") { player, node ->
            val l = node.location
            AgilityHandler.forceWalk(player, -1, player.location, Location.create(if (player.location.x < l.x) l.x + 1 else l.x - 1, l.y, l.z), Animation.create(839), 10, 0.0, null)
            return@on true
        }
        onUseWith(IntType.SCENERY, ROPE, ROCK) { player, used, _ ->
            if (getVarbit(player, VB_ROPE) == 0 && removeItem(player, used.asItem())) {
                setVarbit(player, VB_ROPE, 1, true)
                sendMessage(player, "You tie the rope to the rock.")
            }
            return@onUseWith true
        }
        on(ROCK, IntType.SCENERY, "climb-down") { player, _ ->
            if (getVarbit(player, VB_ROPE) == 0) sendMessage(player, "It is a long drop. You'll need a rope to climb down here.")
            else { animate(player, 827); teleport(player, Location.create(1878, 4620, 0)) }
            return@on true
        }
        on(ROPE_UP, IntType.SCENERY, "climb-up") { player, _ ->
            animate(player, 828)
            teleport(player, Location.create(1880, 4620, 1))
            return@on true
        }

        // ---- the pillars ----
        on(PILLAR_OBJECTS, IntType.SCENERY, "search") { player, node ->
            val pillar = LightTemple.pillarAt(node.location) ?: return@on true
            val holds = LightTemple.get(player, pillar)
            when {
                pillar.fixed >= CRYSTAL -> sendItemDialogue(player, LightTemple.itemOf(pillar.fixed), "There is a ${CRYSTAL_NAME[LightTemple.itemOf(pillar.fixed)]} crystal fused into the pillar.")
                holds == EMPTY -> sendMessage(player, "The pillar is empty. A mirror or a crystal would fit in it.")
                holds in MIRROR..MIRROR + 5 -> {
                    if (pillar.fixed != EMPTY) openMirror(player, pillar)
                    else {
                        sendDialogueOptions(player, "What would you like to do?", "Rotate the mirror.", "Take the mirror.")
                        addDialogueAction(player) { p, button ->
                            if (button == 2) openMirror(p, pillar) else if (button == 3) take(p, pillar)
                        }
                    }
                }
                else -> take(player, pillar)
            }
            return@on true
        }
        on(FIXED_PILLAR, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "A mirror is set into the pillar. It cannot be moved.")
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(HAND_MIRROR, FRACTURED_1, FRACTURED_2) + CRYSTAL_NAME.keys.toIntArray(), *PILLAR_OBJECTS) { player, used, with ->
            val pillar = LightTemple.pillarAt(with.location) ?: return@onUseWith true
            val item = used.id
            when {
                pillar.fixed != EMPTY || LightTemple.get(player, pillar) != EMPTY -> sendMessage(player, "There is already something in this pillar.")
                (item == FRACTURED_1 || item == FRACTURED_2) && !pillar.cross -> sendItemDialogue(player, item, "This fractured crystal doesn't seem to fit right in this pillar.")
                removeItem(player, Item(item, 1)) -> {
                    LightTemple.set(player, pillar, LightTemple.contentOf(item))
                    when (item) {
                        HAND_MIRROR -> { sendMessage(player, "You place the mirror in the pillar."); openMirror(player, pillar) }
                        FRACTURED_1 -> sendItemDialogue(player, item, "The crystal only fits the pillar with the clear side facing north.")
                        FRACTURED_2 -> sendItemDialogue(player, item, "The crystal only fits the pillar with the clear side facing east.")
                        else -> sendItemDialogue(player, item, "You place the ${CRYSTAL_NAME[item]} crystal in the pillar.")
                    }
                }
            }
            return@onUseWith true
        }

        // ---- the light doors ----
        on(DOOR_OBJECTS, IntType.SCENERY, "pass") { player, node -> pass(player, node.location) }
        on(OPEN_DOOR, IntType.SCENERY, "pass-through") { player, node -> pass(player, node.location) }

        // ---- the crystal collector ----
        on(LEVER, IntType.SCENERY, "pull") { player, _ ->
            if (MourningsEndPartII.stage(player) < TEMPLE) {
                sendMessage(player, "You have no idea what this machine is for.")
                return@on true
            }
            // the transcript has no text for the collector; the option labels are the quest helper's
            sendDialogueOptions(player, "Pulling the lever returns everything in the pillars to the collector.", "Pull it.", "Leave it.")
            addDialogueAction(player) { p, button ->
                if (button == 2) {
                    animate(p, 2140)
                    LightTemple.reset(p)
                    sendMessage(p, "You pull the lever. The mirrors and crystals in the temple's pillars drop back into the collector.")
                }
            }
            return@on true
        }
        on(COLLECTOR, IntType.SCENERY, "collect") { player, _ ->
            if (MourningsEndPartII.stage(player) < TEMPLE) {
                sendMessage(player, "You have no idea what this machine is for.")
                return@on true
            }
            val owed = owed(player)
            if (owed.isEmpty()) { sendMessage(player, "The collector is empty."); return@on true }
            sendDialogueOptions(player, "The collector holds " + owed.entries.joinToString(", ") { "${it.value} x ${getItemName(it.key)}" } + ".", "Take everything.", "Leave them.")
            addDialogueAction(player) { p, button ->
                if (button == 2) {
                    for ((id, n) in owed(p)) repeat(n) { if (freeSlots(p) > 0) addItem(p, id) }
                    if (owed(p).isNotEmpty()) sendMessage(p, "You don't have room for everything; the rest stays in the collector.")
                }
            }
            return@on true
        }

        // ---- the five chests ----
        on(CHESTS, IntType.SCENERY, "open") { player, node ->
            val vb = VB_CHESTS[CHESTS.indexOf(node.id)]
            if (getVarbit(player, vb) == 1) { sendMessage(player, "The chest is empty."); return@on true }
            animate(player, 536)
            setVarbit(player, vb, 1, true)
            for ((id, n) in owed(player)) repeat(n) { if (freeSlots(player) > 0) addItem(player, id) }
            sendMessage(player, when (node.id) {
                9754 -> "You find two hand mirrors and a cyan crystal."
                9756 -> "You find two hand mirrors."
                9760 -> "You find two hand mirrors and a fractured crystal."
                9758 -> "You find a blue crystal."
                else -> "You find three hand mirrors and a fractured crystal."
            } + if (owed(player).isNotEmpty()) " What you cannot carry goes to the crystal collector." else "")
            return@on true
        }

        // ---- Thorgel and the dwarves' tunnel ----
        on(THORGEL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ThorgelDialogue(), node as NPC)
            return@on true
        }
        on(TUNNEL, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, Location.create(2311, 9794, 0))
            return@on true
        }
        on(CAVE_STAIRS, IntType.SCENERY, "descend") { player, _ ->
            teleport(player, Location.create(1858, 4639, 0))
            return@on true
        }
    }

    private fun openMirror(player: Player, pillar: LightTemple.Pillar) {
        setAttribute(player, AT_PILLAR, pillar.index)
        openInterface(player, MIRROR_INTERFACE)
        showMirror(player, LightTemple.get(player, pillar) - MIRROR)
    }

    private fun take(player: Player, pillar: LightTemple.Pillar) {
        val item = LightTemple.itemOf(LightTemple.get(player, pillar))
        if (item < 0 || pillar.fixed != EMPTY) return
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have room to take that."); return }
        LightTemple.set(player, pillar, EMPTY)
        addItem(player, item)
        sendItemDialogue(player, item, when (item) {
            HAND_MIRROR -> "You take the mirror from the pillar."
            FRACTURED_1, FRACTURED_2 -> "You take the fractured crystal from the pillar."
            else -> "You take the ${CRYSTAL_NAME[item]} crystal from the pillar."
        })
    }

    override fun defineInterfaceListeners() {
        on(MIRROR_INTERFACE, ROTATE_BUTTON) { player, _, _, _, _, _ ->
            val pillar = LightTemple.PILLARS.getOrNull(getAttribute(player, AT_PILLAR, -1)) ?: return@on true
            // the client is not trusted with where the player stands (rule M2)
            if (player.location.z != pillar.z || player.location.getDistance(pillar.loc) > 2) { closeInterface(player); return@on true }
            val now = LightTemple.get(player, pillar)
            if (now !in MIRROR..MIRROR + 5) { closeInterface(player); return@on true }
            val next = (now - MIRROR + 1) % 6
            LightTemple.set(player, pillar, MIRROR + next)
            showMirror(player, next)
            sendMessage(player, "The mirror now faces ${LightTemple.DIR_NAME[next]}.")
            return@on true
        }
        onClose(MIRROR_INTERFACE) { player, _ ->
            removeAttribute(player, AT_PILLAR)
            return@onClose true
        }
    }
}

/** The temple's shadows leave alone a player who is turning a mirror, unless the fight has already begun (the 2009 walkthrough's tip). */
class ShadowBehavior : NPCBehavior(LightTempleListeners.SHADOW) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        !(target is Player && target.interfaceManager.opened?.id == LightTempleListeners.MIRROR_INTERFACE)
}

/** The temple: each player's own light is drawn on the way in, and once the safeguards are back only the trinket's bearer passes. */
class TempleOfLightArea : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(1853, 4608, 1918, 4673))

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (player.isArtificial) return
        LightTemple.refresh(player)
        // from the mine, with the safeguards restored: "A strange force blocks your path" without the trinket
        if (MourningsEndPartII.stage(player) >= COMPLETE && player.location.x >= 1900 && player.location.z == 0 && !inInventory(player, TRINKET)) {
            sendMessage(player, "A strange force blocks your path.")
            teleport(player, Location.create(1921, 4639, 0))
        }
    }
}

/** The temple's door, where the dig team lies: the first sight of it is a short scene. */
class DigTeamArea : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(1919, 4630, 1930, 4646))

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (player.isArtificial || MourningsEndPartII.stage(player) != HAS_KEY) return
        MourningsEndPartII.setStage(player, FOUND_TEAM)
        lock(player, 6)
        val camera = PlayerCamera(player)
        camera.panTo(1929, 4639, 500, 100)
        camera.rotateTo(1922, 4638, 0, 100)
        queueScript(player, 5) { _ ->
            camera.reset()
            unlock(player)
            sendPlayerDialogue(player, "Well this looks like the dig team, and it seems they managed to find the temple. I'd better let Arianwyn know before the Mourners find out.")
            return@queueScript stopExecuting(player)
        }
    }
}

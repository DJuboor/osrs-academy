package content.quest.meetinghistory

import content.data.Quests
import content.interfaces.ExperienceInterface
import content.quest.makinghistory.EnchantedKey
import content.quest.makinghistory.MakingHistoryScript
import content.quest.meetinghistory.MeetingHistory.Companion.ALL_TOLD
import content.quest.meetinghistory.MeetingHistory.Companion.ATTR_RUBBED
import content.quest.meetinghistory.MeetingHistory.Companion.ATTR_TOME
import content.quest.meetinghistory.MeetingHistory.Companion.BABY_SARAH
import content.quest.meetinghistory.MeetingHistory.Companion.BARRIER_A
import content.quest.meetinghistory.MeetingHistory.Companion.BARRIER_B
import content.quest.meetinghistory.MeetingHistory.Companion.BASKET
import content.quest.meetinghistory.MeetingHistory.Companion.BEDSIDE_TABLE
import content.quest.meetinghistory.MeetingHistory.Companion.BEEHIVE
import content.quest.meetinghistory.MeetingHistory.Companion.BOWL
import content.quest.meetinghistory.MeetingHistory.Companion.BROOCH
import content.quest.meetinghistory.MeetingHistory.Companion.BUCKET
import content.quest.meetinghistory.MeetingHistory.Companion.CHARCOAL
import content.quest.meetinghistory.MeetingHistory.Companion.COMPLETE
import content.quest.meetinghistory.MeetingHistory.Companion.DEAD_TREES
import content.quest.meetinghistory.MeetingHistory.Companion.EMPTY_PATCH
import content.quest.meetinghistory.MeetingHistory.Companion.GRAVE
import content.quest.meetinghistory.MeetingHistory.Companion.GROUND_GUAM
import content.quest.meetinghistory.MeetingHistory.Companion.GUAM
import content.quest.meetinghistory.MeetingHistory.Companion.HALUNED
import content.quest.meetinghistory.MeetingHistory.Companion.HONEY
import content.quest.meetinghistory.MeetingHistory.Companion.IN_THE_PAST
import content.quest.meetinghistory.MeetingHistory.Companion.JACK
import content.quest.meetinghistory.MeetingHistory.Companion.KEY
import content.quest.meetinghistory.MeetingHistory.Companion.KEY_INTERFACE
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_A
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_B
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_BROOCH
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_BURIED
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_DUG
import content.quest.meetinghistory.MeetingHistory.Companion.LIVE_TREES
import content.quest.meetinghistory.MeetingHistory.Companion.MAP
import content.quest.meetinghistory.MeetingHistory.Companion.MAX
import content.quest.meetinghistory.MeetingHistory.Companion.MEDICINE
import content.quest.meetinghistory.MeetingHistory.Companion.MILK
import content.quest.meetinghistory.MeetingHistory.Companion.MILK_HONEY
import content.quest.meetinghistory.MeetingHistory.Companion.NOTES
import content.quest.meetinghistory.MeetingHistory.Companion.NOTES_GIVEN
import content.quest.meetinghistory.MeetingHistory.Companion.PAPYRUS
import content.quest.meetinghistory.MeetingHistory.Companion.PAST_A_REGION
import content.quest.meetinghistory.MeetingHistory.Companion.PAST_B_REGION
import content.quest.meetinghistory.MeetingHistory.Companion.PAST_ITEMS
import content.quest.meetinghistory.MeetingHistory.Companion.Patch
import content.quest.meetinghistory.MeetingHistory.Companion.PATCHES
import content.quest.meetinghistory.MeetingHistory.Companion.PESTLE
import content.quest.meetinghistory.MeetingHistory.Companion.POT
import content.quest.meetinghistory.MeetingHistory.Companion.POTS
import content.quest.meetinghistory.MeetingHistory.Companion.RESEARCHED
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_A
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_B
import content.quest.meetinghistory.MeetingHistory.Companion.SARAH
import content.quest.meetinghistory.MeetingHistory.Companion.SEEDLINGS
import content.quest.meetinghistory.MeetingHistory.Companion.SEEDLING_OBJECTS
import content.quest.meetinghistory.MeetingHistory.Companion.SHORT_SHELVES
import content.quest.meetinghistory.MeetingHistory.Companion.SIDE_TABLE
import content.quest.meetinghistory.MeetingHistory.Companion.SNOWY
import content.quest.meetinghistory.MeetingHistory.Companion.SOIL_MOUND
import content.quest.meetinghistory.MeetingHistory.Companion.SPADE
import content.quest.meetinghistory.MeetingHistory.Companion.SPADE_A
import content.quest.meetinghistory.MeetingHistory.Companion.SPADE_B
import content.quest.meetinghistory.MeetingHistory.Companion.SPOT
import content.quest.meetinghistory.MeetingHistory.Companion.TALL_SHELVES
import content.quest.meetinghistory.MeetingHistory.Companion.TOME
import content.quest.meetinghistory.MeetingHistory.Companion.TREE_NAMES
import content.quest.meetinghistory.MeetingHistory.Companion.era
import content.quest.meetinghistory.MeetingHistory.Companion.landing
import content.quest.meetinghistory.MeetingHistory.Companion.laura
import content.quest.meetinghistory.MeetingHistory.Companion.owns
import content.quest.meetinghistory.MeetingHistory.Companion.ownsKey
import content.quest.meetinghistory.MeetingHistory.Companion.stage
import core.api.*
import core.game.dialogue.FacialExpression.*
import core.game.global.action.DropListener
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.node.entity.player.link.music.MusicEntry
import kotlin.math.abs
import kotlin.math.max

/**
 * Meeting History's people, objects and items. The key's Feel and Rub (with the "Where do you want to rub the key?"
 * screen, interface 774), the past's furniture and its finds, the medicine, the map, the brooch, the seedlings, the
 * barrier and Snowy's grave. Jorral belongs to Making History's listener, which asks [answer] first.
 */
class MeetingHistoryListeners : InteractionListener, InterfaceListener {
    companion object {
        /** Called by Making History's Jorral talk-to: true when this quest had something to say. */
        @JvmStatic
        fun answer(player: Player, npc: NPC): Boolean {
            val st = stage(player)
            if (st == 0 && !player.questRepository.getQuest(Quests.MEETING_HISTORY).hasRequirements(player)) return false
            if (st >= COMPLETE && (ownsKey(player) || MeetingHistoryHunt.dissolved(player))) return false
            openDialogue(player, JorralMeetingDialogue(), npc)
            return true
        }

        val NOT_YET = "It's probably not a good idea to mess with anything just yet."
    }

    override fun defineInterfaceListeners() {
        on(KEY_INTERFACE) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                12 -> KeyTravel.pick(player, 0)
                13 -> KeyTravel.pick(player, 2)
                14 -> KeyTravel.pick(player, 1)
                else -> closeInterface(player)
            }
            return@on true
        }
    }

    override fun defineListeners() {
        // the region music the past plays (and so unlocks): this cache's "Ardougne Ago"
        MusicEntry.getSongs().values.firstOrNull { it.name.equals("Ardougne Ago", true) }?.let { song ->
            for (r in intArrayOf(PAST_A_REGION, PAST_B_REGION)) RegionManager.forId(r).music = song.id
        }

        on(KEY, IntType.ITEM, "rub") { player, _ -> KeyTravel.rub(player); return@on true }
        on(KEY, IntType.ITEM, "feel") { player, _ -> KeyTravel.feel(player); return@on true }
        on(KEY, IntType.ITEM, "destroy") { player, node ->
            if (era(player) != 0) sendDialogue(player, "That wouldn't be wise; I may get stuck in the past.")
            else DropListener.drop(player, node as Item)
            return@on true
        }
        on(NOTES, IntType.ITEM, "read") { player, _ ->
            // academy: the notes' page is an image in every source here; this is the 2009 wiki's account of what they say
            sendDialogue(player, "The notes describe a second purpose of the enchanted key: rubbed in the right place, it can carry its holder through time.")
            return@on true
        }
        on(TOME, IntType.ITEM, "read") { player, _ -> readTome(player); return@on true }
        on(SPADE, IntType.ITEM, "dig") { player, _ ->
            val mound = Location(3366, 5227, 0)
            if (era(player) == 2 && player.location.getDistance(mound) <= 1.5) digMound(player)
            else sendMessage(player, "Nothing interesting happens.")
            return@on true
        }

        // the family
        on(intArrayOf(LAURA_A, LAURA_B), IntType.NPC, "talk-to") { player, node -> talk(player, node, LauraDialogue()) }
        on(JACK, IntType.NPC, "talk-to") { player, node -> talk(player, node, JackDialogue()) }
        on(intArrayOf(ROGER_A, ROGER_B), IntType.NPC, "talk-to") { player, node -> talk(player, node, RogerDialogue()) }
        on(BABY_SARAH, IntType.NPC, "talk-to") { player, node -> talk(player, node, BabySarahDialogue()) }
        on(SARAH, IntType.NPC, "talk-to") { player, node -> talk(player, node, SarahDialogue()) }
        on(MAX, IntType.NPC, "talk-to") { player, node -> talk(player, node, MaxDialogue()) }
        on(SNOWY, IntType.NPC, "interact") { player, node -> talk(player, node, SnowyDialogue()) }

        onUseAnyWith(IntType.NPC, LAURA_A, LAURA_B) { player, used, with ->
            when (used.id) {
                KEY -> sendMessage(player, "I should probably keep that for myself.")
                SPADE -> sendMessage(player, "She's probably not going to be interested in that.")
                BROOCH -> if (with.id == LAURA_B && laura(player) == LAURA_DUG) openDialogue(player, LauraDialogue(), with as NPC)
                    else openDialogue(player, Lines(with.id, listOf(
                        0 to "Look what I have!", 1 to "Is that my brooch? Give it back, you thief!",
                        0 to "What? Ooops. *ahem* Nope, this is mine. Yes, my brooch. Bye!")), with as NPC)
                else -> openDialogue(player, Lines(with.id, listOf(0 to "Look what I have!", 1 to "That's nice, but no thank you.", 0 to "Suit yourself.")), with as NPC)
            }
            return@onUseAnyWith true
        }
        onUseAnyWith(IntType.NPC, JACK) { player, used, _ ->
            if (used.id == KEY) { sendMessage(player, "I should probably keep that to myself."); return@onUseAnyWith true }
            return@onUseAnyWith false
        }
        onUseAnyWith(IntType.NPC, ROGER_A) { player, used, with ->
            when {
                used.id == KEY -> sendMessage(player, "You should probably keep that to yourself.")
                stage(player) < RESEARCHED -> openDialogue(player, Lines(ROGER_A, listOf(0 to "Here!",
                    1 to "Who are you? What do you mean by showing up out of nowhere with random items?")), with as NPC)
                else -> openDialogue(player, Lines(ROGER_A, listOf(0 to "Here!", 1 to "I don't remember asking you for anything else.")), with as NPC)
            }
            return@onUseAnyWith true
        }
        onUseAnyWith(IntType.NPC, BABY_SARAH) { player, used, with -> useOnBaby(player, used, with); return@onUseAnyWith true }
        onUseAnyWith(IntType.SCENERY, BASKET) { player, used, _ ->
            val baby = findLocalNPC(player, BABY_SARAH)
            if (era(player) != 1 || baby == null) return@onUseAnyWith false
            useOnBaby(player, used, baby); return@onUseAnyWith true
        }

        // the house
        on(SIDE_TABLE, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) < RESEARCHED) sendDialogue(player, NOT_YET) else openDialogue(player, SideTable())
            return@on true
        }
        on(TALL_SHELVES, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) < RESEARCHED) sendDialogue(player, NOT_YET) else openDialogue(player, TallShelves())
            return@on true
        }
        on(SHORT_SHELVES, IntType.SCENERY, "search") { player, _ ->
            when {
                stage(player) < RESEARCHED -> sendDialogue(player, NOT_YET)
                inInventory(player, BOWL) -> sendMessage(player, "You already have a bowl.")
                freeSlots(player) == 0 -> sendMessage(player, "You have no free inventory space to carry anything that you might find.")
                else -> { addItem(player, BOWL); sendItemDialogue(player, BOWL, "You find a bowl.") }
            }
            return@on true
        }
        on(BEDSIDE_TABLE, IntType.SCENERY, "search") { player, _ ->
            when {
                stage(player) < RESEARCHED -> sendDialogue(player, NOT_YET)
                inInventory(player, BROOCH) -> sendMessage(player, "There's nothing there.")
                freeSlots(player) == 0 -> sendMessage(player, "You have no free inventory space.")
                else -> { addItem(player, BROOCH); sendItemDialogue(player, BROOCH, "You find a brooch on the table.") }
            }
            return@on true
        }
        on(POTS, IntType.SCENERY, "collect") { player, _ ->
            val held = amountInInventory(player, POT) + SEEDLINGS.sumOf { amountInInventory(player, it) }
            when {
                stage(player) < RESEARCHED -> sendDialogue(player, "It's probably not a good idea to go messing around with anything yet.")
                held >= 6 -> sendDialogue(player, "You already have enough pots.")
                freeSlots(player) == 0 -> sendDialogue(player, "You don't have enough free inventory space to carry more pots.")
                else -> addItem(player, POT, minOf(6 - held, freeSlots(player)))
            }
            return@on true
        }
        onUseAnyWith(IntType.SCENERY, BEEHIVE) { player, used, _ ->
            when {
                inInventory(player, MEDICINE) -> sendDialogue(player, "You already have some medicine; there is no reason to make more.")
                used.id == BOWL -> if (removeItem(player, BOWL)) { addItem(player, HONEY); sendMessage(player, "You steal some honey from the bees.") }
                used.id == HONEY || used.id == MILK_HONEY -> sendMessage(player, "You've already added some honey to the medicine.")
                else -> sendMessage(player, "The bees seem distinctly unimpressed with your idea.")
            }
            return@onUseAnyWith true
        }

        // the medicine, the map, and the rule for every other pair of the past's items
        val pairs = PAST_ITEMS + KEY + NOTES
        onUseWith(IntType.ITEM, pairs, *pairs) { player, used, with -> combine(player, used.id, with.id); return@onUseWith true }

        // the shed's soil mound, in both pasts
        on(SOIL_MOUND, IntType.SCENERY, "inspect") { player, _ ->
            val l = laura(player)
            val text = when {
                era(player) == 1 && l >= LAURA_BURIED -> "The brooch is buried in the soil but you wonder how long it will stay there."
                era(player) == 2 && l == LAURA_BURIED -> "The brooch is probably still buried in the soil - you could make use of it now."
                else -> "Theres some dug-up soil, probably made by the pet dog burying bones."
            }
            sendDialogue(player, text)
            return@on true
        }
        onUseAnyWith(IntType.SCENERY, SOIL_MOUND) { player, used, _ ->
            if (era(player) == 2) {
                if (used.id == SPADE) digMound(player) else sendMessage(player, "You're not sure what to do with the mound.")
            } else if (used.id == BROOCH && laura(player) == LAURA_BROOCH) {
                if (removeItem(player, BROOCH)) {
                    animate(player, BURY_ANIM)
                    MeetingHistory.setLaura(player, LAURA_BURIED)
                    sendMessage(player, "You bury the brooch under the soil, but wonder how long it will stay there.")
                }
            } else sendMessage(player, "There's no reason to do that.")
            return@onUseAnyWith true
        }

        // the fruit trees: seedlings in Past A, the trees they grow into in Past B
        on(SEEDLING_OBJECTS, IntType.SCENERY, "inspect") { player, node ->
            val name = TREE_NAMES[SEEDLING_OBJECTS.indexOf(node.id)]
            sendDialogue(player, "This patch has the first sproutings of ${if (name == "avocado") "an" else "a"} $name tree in it.")
            return@on true
        }
        on(EMPTY_PATCH, IntType.SCENERY, "inspect") { player, _ ->
            // academy: the empty patch's text is not in the transcript (it lists only the six seedlings)
            sendDialogue(player, "This patch is empty.")
            return@on true
        }
        on(LIVE_TREES, IntType.SCENERY, "inspect") { player, node ->
            sendDialogue(player, "The ${TREE_NAMES[LIVE_TREES.indexOf(node.id)]} tree is alive and well.")
            return@on true
        }
        on(DEAD_TREES, IntType.SCENERY, "inspect") { player, node ->
            val name = TREE_NAMES[DEAD_TREES.indexOf(node.id)]
            val joint = if (name == "lemon" || name == "quince") "and" else "or"
            sendDialogue(player, "The $name tree is dead. It doesn't like the patch $joint its location.")
            return@on true
        }
        onUseAnyWith(IntType.SCENERY, *PATCHES.map { it.wrapper }.toIntArray()) { player, used, with ->
            usePatch(player, used.id, PATCHES.first { it.wrapper == with.id }); return@onUseAnyWith true
        }

        on(GRAVE, IntType.SCENERY, "read") { player, _ ->
            openDialogue(player, object : MakingHistoryScript() {
                override fun script() {
                    box("The inscription reads:")
                    box("Our beloved Snowy. Died age 10. A truly kind-hearted dog, so gentle and fun.")
                    me("Oh, poor Snowy.", SAD)
                }
            })
            return@on true
        }
        on(intArrayOf(BARRIER_A, BARRIER_B), IntType.SCENERY, "pass") { player, _ ->
            openDialogue(player, object : MakingHistoryScript() {
                override fun script() {
                    if (stage(player!!) < RESEARCHED) me("That's very strange.", THINKING)
                    else {
                        box("The barrier is impassible")
                        me("I suppose there must be a limit to how far I can explore in the past.", THINKING)
                    }
                }
            })
            return@on true
        }
    }

    private fun talk(player: Player, node: Node, dialogue: MakingHistoryScript): Boolean {
        openDialogue(player, dialogue, node as NPC)
        return true
    }

    private fun useOnBaby(player: Player, used: Node, baby: Node) {
        if (used.id == MEDICINE) { openDialogue(player, FeedBabyDialogue(), baby as NPC); return }
        openDialogue(player, object : MakingHistoryScript() {
            override fun script() {
                me("I wonder what the baby will think of this.")
                by(BABY_SARAH, "Waaa! Waaa!", CHILD_SAD)
                me("Oops.", HALF_GUILTY)
            }
        }, baby as NPC)
    }

    private fun combine(player: Player, a: Int, b: Int) {
        fun pair(x: Int, y: Int) = (a == x && b == y) || (a == y && b == x)
        when {
            a == MEDICINE || b == MEDICINE -> sendMessage(player, "You should probably try giving the medicine to baby Sarah.")
            pair(CHARCOAL, PAPYRUS) -> if (removeItem(player, CHARCOAL) && removeItem(player, PAPYRUS)) {
                addItem(player, MAP); sendMessage(player, "You draw a map of Gielinor.")
            }
            pair(MILK, HONEY) -> if (removeItem(player, MILK) && removeItem(player, HONEY)) {
                addItem(player, MILK_HONEY); addItem(player, BUCKET); sendMessage(player, "You add the milk to the bowl of honey.")
            }
            pair(GUAM, HONEY) -> sendMessage(player, "The medicine needs another ingredient.")
            pair(GUAM, MILK_HONEY) -> sendMessage(player, "The baby might choke. Perhaps the leaf could be ground up first?")
            pair(PESTLE, GUAM) -> if (removeItem(player, GUAM)) {
                animate(player, GRIND_ANIM); addItem(player, GROUND_GUAM); sendMessage(player, "You grind the guam into paste.")
            }
            pair(GROUND_GUAM, MILK_HONEY) -> if (removeItem(player, GROUND_GUAM) && removeItem(player, MILK_HONEY)) {
                addItem(player, MEDICINE)
                sendMessage(player, "You add the guam leaf to the milk and honey.")
                sendMessage(player, "That looks like a worthwhile medicine.")
            }
            else -> sendMessage(player, "Those items do not go together.")
        }
    }

    private fun usePatch(player: Player, item: Int, patch: Patch) {
        val v = getVarbit(player, patch.varbit)
        when {
            stage(player) < RESEARCHED -> sendDialogue(player, "It's probably not a good idea to go messing around with anything yet.")
            (item == POT || item == SPADE) && v != 0 -> when {
                !inInventory(player, SPADE) -> sendMessage(player, "You'll need a spade to work on the patch.")
                // academy: digging up a seedling without a pot to hold it is not in the transcript
                !inInventory(player, POT) -> sendMessage(player, "You'll need a plant pot to put the seedling in.")
                removeItem(player, POT) -> {
                    animate(player, DIG_ANIM)
                    addItem(player, SEEDLINGS[v - 1])
                    setVarbit(player, patch.varbit, 0, true)
                    sendMessage(player, "You move the seedling from the patch to a plant pot.")
                }
            }
            item in SEEDLINGS && v == 0 -> if (removeItem(player, item)) {
                animate(player, DIG_ANIM)
                addItem(player, POT)
                setVarbit(player, patch.varbit, SEEDLINGS.indexOf(item) + 1, true)
                sendMessage(player, "You plant the seedling in the patch.")
            }
            // academy: a seedling on a planted patch is not in the transcript
            item in SEEDLINGS -> sendMessage(player, "There's already a seedling in that patch.")
            else -> sendMessage(player, "Nothing interesting happens.")
        }
    }

    private fun digMound(player: Player) {
        val l = laura(player)
        when {
            l < LAURA_BURIED -> sendMessage(player, "You're not sure what to do with the mound.")
            l == LAURA_BURIED || (l == LAURA_DUG && !owns(player, BROOCH)) -> {
                if (freeSlots(player) == 0) { sendMessage(player, "You have no free inventory space."); return }
                animate(player, DIG_ANIM)
                addItem(player, BROOCH)
                MeetingHistory.setLaura(player, LAURA_DUG)
                sendMessage(player, "You retrieve the brooch; it's a bit dirty, but intact.")
            }
            else -> sendMessage(player, "There's nothing there; you already have the brooch.")
        }
    }

    private fun readTome(player: Player) {
        setAttribute(player, "caller") { skill: Int, p: Player ->
            val n = getAttribute(p, ATTR_TOME, 0)
            when {
                !inInventory(p, TOME) || n >= 3 -> {}
                // academy: the tome's own messages are not in a local source; the rule (level 25, 1,000/1,000/500) is the 2009 wiki's
                getStatLevel(p, skill) < 25 -> sendMessage(p, "You need a level of at least 25 in that skill to study this chapter.")
                else -> {
                    rewardXP(p, skill, if (n < 2) 1000.0 else 500.0)
                    setAttribute(p, ATTR_TOME, n + 1)
                    if (n + 1 >= 3) {
                        removeItem(p, TOME)
                        sendMessage(p, "You finish the last chapter of the old tome, and it falls apart.")
                    } else sendMessage(p, "You study chapter ${n + 1} of the old tome.")
                }
            }
        }
        openInterface(player, ExperienceInterface.COMPONENT_ID)
    }
}

/** A few lines between the player (0) and one NPC (1), for the use-item reactions. */
class Lines(private val head: Int, private val lines: List<Pair<Int, String>>) : MakingHistoryScript() {
    override fun script() {
        for ((who, text) in lines) if (who == 0) me(text) else by(head, text)
    }
}

class SideTable : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        box("It seems there are a few items; what do you wish to take?")
        choose("Select an Option",
            "Pestle and mortar" to { act { take(p, PESTLE, "You already have a pestle and mortar.", "You take the pestle and mortar.") } },
            "Bucket of milk" to { act { take(p, MILK, "You already have a bucket of milk.", "You take the bucket of milk.") } },
            "Guam" to { act { take(p, GUAM, "You already have a guam leaf.", "You take the guam.") } })
    }
}

class TallShelves : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        box("It seems there are a couple of items; what do you wish to take?")
        choose("Select an Option",
            "Papyrus." to { act { take(p, PAPYRUS, "You already have some papyrus.", "You take the papyrus.") } },
            "Charcoal." to { act { take(p, CHARCOAL, "You already have some charcoal.", "You take the charcoal.") } })
    }
}

internal fun take(p: Player, id: Int, have: String, took: String) {
    when {
        inInventory(p, id) -> sendMessage(p, have)
        freeSlots(p) == 0 -> sendMessage(p, "You have no free inventory space.")
        else -> { addItem(p, id); sendMessage(p, took) }
    }
}

// academy: standard animations of this cache for digging (spade), grinding (pestle and mortar) and kneeling to bury
internal const val DIG_ANIM = 830
internal const val GRIND_ANIM = 364
internal const val BURY_ANIM = 827

/**
 * The enchanted key as a way through time. From the present it works only on the spot (within a step), with nothing
 * carried or worn but the key and Jorral's notes and no follower; the notes crumble on the first rub. In the past it
 * works anywhere, and whatever was picked up there stays there. The first trip is the scripted fall into Past A;
 * after Jorral's research each rub opens the key's screen: the loop for the present, the stem for the later past,
 * the teeth for the earlier past (the order of the screen's labels: Present, Past - B, Past - A).
 */
object KeyTravel {
    private const val ATTR_LAST = "meetinghistory:key-last"
    const val ATTR_HERE = "meetinghistory:here"
    private const val ATTR_HALUNED = "meetinghistory:haluned"
    private const val LOGOUT_KEY = "meetinghistory"

    fun steps(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

    fun rub(p: Player) {
        val st = stage(p)
        val era = era(p)
        if (era != 0) {
            if (st < RESEARCHED || st == ALL_TOLD) go(p, 0) else openInterface(p, KEY_INTERFACE)
            return
        }
        if (st == ALL_TOLD) return sendDialogue(p, "You should go to Jorral's Outpost and tell him your news before you do any more travelling.")
        if (st == 0 || p.location.z != 0 || steps(p.location, SPOT) > 1) return sendMessage(p, "The key's not hot enough for this to be the correct spot.")
        if (!canLeave(p)) return
        when {
            st >= RESEARCHED -> openInterface(p, KEY_INTERFACE)
            !getAttribute(p, ATTR_RUBBED, false) -> firstTrip(p)
            else -> go(p, 1)
        }
    }

    /** The key's screen: 0 present, 1 Past A, 2 Past B. */
    fun pick(p: Player, to: Int) {
        closeInterface(p)
        val from = era(p)
        if (to == from) return sendMessage(p, if (to == 0) "You are already in the present." else "You are already in that time period.")
        if (from == 0 && !canLeave(p)) return
        go(p, to)
    }

    private fun canLeave(p: Player): Boolean {
        if (p.familiarManager.hasFamiliar()) { sendDialogue(p, "You cannot travel with a follower."); return false }
        if (carriesOtherThanKey(p)) {
            sendDialogue(p, "You will need your Worn Equipment and Inventory to be empty before you can use the travel option (with the exception of the enchanted key).")
            return false
        }
        return true
    }

    private fun firstTrip(p: Player) {
        setAttribute(p, ATTR_RUBBED, true)
        openDialogue(p, object : MakingHistoryScript() {
            override fun script() {
                me("Here goes nothing.")
                finally {
                    lock(p, 12)
                    sendChat(p, "Predem abducto!")
                    runWorldTask(3) { sendChat(p, "Hmm. Nothing's happening.") }
                    runWorldTask(5) { sendChat(p, "What?") }
                    runWorldTask(7) { sendChat(p, "Arghhhh!") }
                    runWorldTask(8) {
                        arrive(p, 0, 1)
                        MeetingHistory.setStage(p, IN_THE_PAST)
                    }
                    runWorldTask(10) { sendChat(p, "Where am I?") }
                }
            }
        })
    }

    private fun go(p: Player, to: Int) {
        val from = era(p)
        if (from != 0) {
            val past = p.inventory.toArray().filterNotNull().filter { it.id != KEY }
            if (past.isNotEmpty()) {
                past.forEach { p.inventory.remove(it) }
                sendMessage(p, "As you travel, the items from the past return to their original positions.")
            }
        }
        lock(p, 3)
        sendChat(p, "Predem abducto!")
        runTask(p, 2) { arrive(p, from, to) }
    }

    private fun arrive(p: Player, from: Int, to: Int) {
        if (from == 0 && removeItem(p, NOTES)) sendMessage(p, "The notes from Jorral disintegrate. You don't need them any more, anyway.")
        removeAttribute(p, ATTR_HALUNED)
        if (to == 0) {
            removeAttribute(p, ATTR_HERE)
            clearLogoutListener(p, LOGOUT_KEY)
            teleport(p, SPOT)
            return
        }
        setAttribute(p, ATTR_HERE, true)
        registerLogoutListener(p, LOGOUT_KEY) { it.location = SPOT }
        teleport(p, landing(to))
        PastWorld.populate()
        if (stage(p) >= RESEARCHED && !inInventory(p, SPADE)) {
            val at = if (to == 1) SPADE_A else SPADE_B
            if (GroundItemManager.get(SPADE, at, p) == null) produceGroundItem(p, SPADE, 1, at)
        }
    }

    fun feel(p: Player) {
        if (era(p) != 0) return sendDialogue(p, "The key remains hot and isn't responding as normal. Rubbing it should still work.")
        val st = stage(p)
        if (st == ALL_TOLD) return sendDialogue(p, "You should go and tell Jorral your news at the Outpost first.")
        if (st in NOTES_GIVEN until ALL_TOLD) return questFeel(p)
        if (EnchantedKey.currentSite(p) != null || st < COMPLETE) return EnchantedKey.feel(p)
        MeetingHistoryHunt.feel(p)
    }

    /** The transcript's readings toward the spot, compared with the last reading since logging in. */
    private fun questFeel(p: Player) {
        if (p.location.z != 0 || p.location.y >= 4160) return sendMessage(p, "The key doesn't seem to respond in this area.")
        val d = steps(p.location, SPOT)
        if (d <= 1) return sendMessage(p, "The key is steaming! This must be the place.")
        val base = when {
            d > 200 -> "It's freezing"
            d >= 150 -> "It's cold"
            d >= 100 -> "It's warm"
            d >= 30 -> "It's very hot"
            else -> "Ouch! It's burning hot"
        }
        val last = getAttribute(p, ATTR_LAST, -1)
        setAttribute(p, ATTR_LAST, d)
        val cmp = when {
            last < 0 || last == d -> "that's that's the same temperature as last time."
            d < last -> "that's warmer than last time."
            else -> "that's colder than last time."
        }
        sendMessage(p, "$base; $cmp")
    }

    /** The elf Haluned, glimpsed from the garden beyond the barrier, once a trip. */
    fun garden(p: Player) {
        if (getAttribute(p, ATTR_HALUNED, false)) return
        setAttribute(p, ATTR_HALUNED, true)
        val elf = NPC.create(HALUNED, RegionManager.getTeleportLocation(Location(3268, 5283, 0), 1))
        elf.isWalks = false
        elf.isRespawn = false
        elf.init()
        face(elf, p, 4)
        sendChat(elf, HALUNED_LINES.random())
        runWorldTask(3) { visualize(elf, 8939, 1576) }
        runWorldTask(6) { elf.clear() }
    }

    private val HALUNED_LINES = listOf("*Gasp* I've been spotted!", "What are these strange beings?",
        "There are others in this world!", "These must be the humans Guthix spoke of.",
        "We are not alone in these lands; I must report.")
}

/** The family and Max, put in their farm the first time anyone travels there. */
object PastWorld {
    private var populated = false
    private val SPAWNS = listOf(
        Triple(LAURA_A, Location(3303, 5289, 0), false), Triple(JACK, Location(3301, 5280, 0), false),
        Triple(ROGER_A, Location(3295, 5288, 0), false), Triple(SNOWY, Location(3299, 5281, 0), true),
        Triple(LAURA_B, Location(3366, 5222, 0), false), Triple(ROGER_B, Location(3357, 5218, 0), false),
        Triple(SARAH, Location(3347, 5219, 0), false), Triple(JACK, Location(3364, 5210, 0), false),
        Triple(MAX, Location(3370, 5205, 0), false))

    fun populate() {
        if (populated) return
        populated = true
        for ((id, at, walks) in SPAWNS) {
            val npc = NPC.create(id, RegionManager.getTeleportLocation(at, 1))
            npc.isWalks = walks
            if (walks) npc.walkRadius = 4
            npc.init()
        }
        // baby Sarah lies in her basket, on the basket's own tile
        NPC.create(BABY_SARAH, Location(3296, 5287, 0)).also { it.isWalks = false; it.init() }
    }
}

/**
 * The two pasts. Followers and random events stay out. A player found here who did not come by the key (a login after
 * logging out in the past) is put back on the spot, as the quest page says; the garden shows Haluned.
 */
class MeetingHistoryPast : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(3264, 5248, 3327, 5311), ZoneBorders(3328, 5184, 3391, 5247))
    override fun getRestrictions() = arrayOf(ZoneRestriction.FOLLOWERS, ZoneRestriction.RANDOM_EVENTS)

    override fun areaEnter(entity: Entity) {
        val p = entity as? Player ?: return
        if (!getAttribute(p, KeyTravel.ATTR_HERE, false)) {
            teleport(p, SPOT)
            return
        }
        PastWorld.populate()
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val p = entity as? Player ?: return
        if (location.regionId == PAST_A_REGION && location.x in 3279..3287 && location.y in 5273..5294) KeyTravel.garden(p)
    }
}

/**
 * The enchanted key's second treasure hunt, after Meeting History (2009 wiki, "Enchanted key"): eleven sites in a fixed
 * order, their places given as clue coordinates (degrees and minutes from the Observatory, 32 steps a degree), with the
 * loot the page lists; the key dissolves after the last. Readings as the 2009 page: freezing, cold, warm, very hot,
 * burning hot, steaming, each compared with the last.
 */
object MeetingHistoryHunt {
    class Site(val area: String, val location: Location, vararg val loot: Item)

    val SITES = listOf(
        Site("Gnome Ball Field", Location(2406, 3468, 0), Item(995, 510), Item(12158, 3), Item(563, 15), Item(888, 20)),
        Site("Shantay Pass", Location(3303, 3126, 0), Item(995, 530), Item(12158, 3), Item(7937, 10), Item(1624, 3)),
        Site("Brimhaven", Location(2720, 3173, 0), Item(995, 560), Item(12159, 1), Item(564, 5), Item(1622, 2)),
        Site("Chaos Tunnel", Location(3166, 3548, 0), Item(995, 650), Item(12159, 1), Item(7937, 10), Item(1620, 1)),
        Site("Shilo Village", Location(2848, 3035, 0), Item(995, 750), Item(12159, 2), Item(564, 10), Item(888, 30)),
        Site("Feldip Hills", Location(2518, 2923, 0), Item(995, 800), Item(12158, 30), Item(12160, 1), Item(561, 15)),
        Site("Agility Pyramid", Location(3355, 2795, 0), Item(995, 830), Item(12160, 1), Item(560, 5), Item(1620, 2)),
        Site("Bandit Camp", Location(3046, 3732, 0), Item(995, 950), Item(12160, 2), Item(1622, 3), Item(562, 15)),
        Site("Clan Wars", Location(3360, 3675, 0), Item(995, 950), Item(12163, 1), Item(7937, 20), Item(2358, 5)),
        Site("Death Plateau", Location(2872, 3607, 0), Item(995, 1010), Item(12163, 1), Item(7937, 20), Item(565, 10)),
        Site("Scorpion Pit", Location(3240, 3945, 0), Item(995, 1100), Item(12163, 2), Item(2358, 15), Item(560, 10)),
    )

    const val ATTR_FOUND = "/save:meetinghistory:key-found"
    const val ATTR_DISSOLVED = "/save:meetinghistory:key-dissolved"
    private const val ATTR_LAST = "meetinghistory:hunt-last"

    fun found(p: Player) = getAttribute(p, ATTR_FOUND, 0)
    fun dissolved(p: Player) = getAttribute(p, ATTR_DISSOLVED, false)

    fun currentSite(p: Player): Site? {
        if (stage(p) < COMPLETE || dissolved(p) || EnchantedKey.currentSite(p) != null) return null
        return SITES.getOrNull(found(p))
    }

    fun feel(p: Player) {
        val site = currentSite(p) ?: return sendMessage(p, "The key doesn't seem to respond in this area.")
        val d = KeyTravel.steps(p.location, site.location)
        if (d <= 2) return sendMessage(p, "The key is steaming")
        val base = when {
            d <= 30 -> "Ouch! It's burning hot"
            d <= 100 -> "It's very hot"
            d <= 400 -> "It's warm"
            d <= 1000 -> "It's cold"
            else -> "It's freezing"
        }
        val last = getAttribute(p, ATTR_LAST, -1)
        setAttribute(p, ATTR_LAST, d)
        // academy: as Making History's hunt, the page names the comparisons but not the words that join them
        sendMessage(p, base + when {
            last < 0 -> ""
            d > last -> " but colder than last time"
            d < last -> " and warmer than last time"
            else -> " and the same temperature as last time"
        })
    }

    /** Asked by DigSpadeHandler for every dig: true when this hunt's treasure was here. */
    @JvmStatic
    fun dig(p: Player): Boolean {
        if (!inInventory(p, KEY)) return false
        val site = currentSite(p) ?: return false
        if (KeyTravel.steps(p.location, site.location) > 2) return false
        for (item in site.loot) addItemOrDrop(p, item.id, item.amount)
        val n = found(p) + 1
        setAttribute(p, ATTR_FOUND, n)
        removeAttribute(p, ATTR_LAST)
        sendMessage(p, "You've found some treasure.")
        if (n >= SITES.size) {
            removeItem(p, KEY)
            setAttribute(p, ATTR_DISSOLVED, true)
            // academy: the 2009 page says only that the key melts once all the treasure is found
            sendMessage(p, "The enchanted key melts away: there is no more treasure for it to find.")
        }
        return true
    }
}

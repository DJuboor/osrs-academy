package content.area.varrock

import content.activity.effigies.Effigies
import content.data.Quests
import content.quest.templeofikov.TempleOfIkov
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Historian Minas, on the first floor beside the stairs: tell him the story of a finished quest and he puts up its
 * display, for kudos and, for four of them, an antique lamp. The twelve stories the 2006 museum knew live in the
 * museum's own varbits (they also fill the cases); the three added since are saved as attributes.
 */
class Story(val quest: Quests, val key: String, val varbit: Int, val kudos: Int = 5, val lamp: Int = -1, val check: (Player) -> Boolean = { isQuestComplete(it, quest) })

object Stories {
    private val ROBES = intArrayOf(Items.GHOSTLY_HOOD_6109, Items.GHOSTLY_ROBE_6107, Items.GHOSTLY_ROBE_6108, Items.GHOSTLY_GLOVES_6110, Items.GHOSTLY_BOOTS_6106, Items.GHOSTLY_CLOAK_6111)

    val ALL = listOf(
        Story(Quests.DEMON_SLAYER, "Demon Slayer", 3653),
        Story(Quests.SHIELD_OF_ARRAV, "Shield of Arrav", 3656, lamp = Kudos.LAMP_STORY),
        Story(Quests.RUNE_MYSTERIES, "Rune Mysteries", 3661),
        Story(Quests.OBSERVATORY_QUEST, "Observatory Quest", 3652),
        Story(Quests.MERLINS_CRYSTAL, "Merlin's Crystal", 3655, lamp = Kudos.LAMP_STORY),
        Story(Quests.THE_GRAND_TREE, "The Grand Tree", 3658),
        Story(Quests.PRIEST_IN_PERIL, "Priest in Peril", 3651),
        Story(Quests.IN_AID_OF_THE_MYREQUE, "In Aid of the Myreque", -1),
        Story(Quests.A_TAIL_OF_TWO_CATS, "A Tail of Two Cats", 3657),
        Story(Quests.MAKING_HISTORY, "Making History", 3654, lamp = Kudos.LAMP_STORY),
        Story(Quests.TEMPLE_OF_IKOV, "Temple of Ikov", 3650),
        // The ghostly robes miniquest: Minas wants to see the whole set.
        Story(Quests.TEMPLE_OF_IKOV, "Curse of the Empty Lord", -1, kudos = 10, lamp = Kudos.LAMP_CURSE) { p -> ROBES.all { inEquipmentOrInventory(p, it) } },
        Story(Quests.HAZEEL_CULT, "Hazeel Cult", 3659),
        Story(Quests.WHAT_LIES_BELOW, "What Lies Below", 3660),
        Story(Quests.DEFENDER_OF_VARROCK, "Defender of Varrock", -1, lamp = Kudos.LAMP_STORY),
    )

    fun told(player: Player, s: Story) =
        if (s.varbit >= 0) getVarbit(player, s.varbit) == 1 else getAttribute(player, "/save:vm:story:${s.key}", false)

    private fun markTold(player: Player, s: Story) {
        if (s.varbit >= 0) setVarbit(player, s.varbit, 1, true) else setAttribute(player, "/save:vm:story:${s.key}", true)
        Kudos.add(player, s.kudos)
        if (s.lamp != -1) addItemOrDrop(player, s.lamp)
    }

    private fun storyLines(player: Player, s: Story): Pair<List<String>, Boolean> {
        val raw = when (s.key) {
            "Temple of Ikov" -> {
                val lucien = getAttribute(player, TempleOfIkov.attributeChosenEnding, 0) == 2
                MuseumData.STORIES.entries.first { it.key.startsWith("Temple of Ikov|") && it.key.contains("Lucien") == lucien }.value
            }
            "What Lies Below" -> {
                val book = inInventory(player, Items.DAGONHAI_HISTORY_11001)
                MuseumData.STORIES.entries.first { it.key.startsWith("What Lies Below|") && it.key.startsWith("What Lies Below|has") == book }.value
            }
            else -> MuseumData.STORIES[s.key] ?: emptyList()
        }
        // What Lies Below without the book: no display yet.
        val counts = s.key != "What Lies Below" || inInventory(player, Items.DAGONHAI_HISTORY_11001)
        return raw to counts
    }

    fun information(player: Player): List<Step> {
        val out = ArrayList<Step>()
        out += lines(player, NPCs.HISTORIAN_MINAS_5931, listOf("P|I have some information that might be of use in your displays.", "N|That's grand! We're always glad to have more facts. Now, tell me what you know..."))
        var any = false
        for (s in ALL) {
            if (told(player, s) || !s.check(player)) continue
            if (s.key == "Curse of the Empty Lord" && !s.check(player)) continue
            any = true
            val (raw, counts) = storyLines(player, s)
            out += lines(player, NPCs.HISTORIAN_MINAS_5931, raw)
            if (counts) out += Act { p ->
                if (s.key == "What Lies Below") removeItem(p, Items.DAGONHAI_HISTORY_11001)
                markTold(p, s)
            }
        }
        if (!any) out += lines(player, NPCs.HISTORIAN_MINAS_5931, MuseumData.MINAS["nothing"]!!)
        return out
    }

    private fun m(player: Player, key: String) = lines(player, NPCs.HISTORIAN_MINAS_5931, MuseumData.MINAS[key]!!)

    fun sections(player: Player): List<Step> = listOf(Choose("Select an Option", listOf(
        "Natural History exhibit" to { m(player, "nathist") + sections(player) },
        "Dig Site exhibit" to { m(player, "digsite") + sections(player) },
        "Dig Site find cleaning area" to {
            val stage = getQuestStage(player, Quests.THE_DIG_SITE)
            m(player, "cleaning") + m(player, when { isQuestComplete(player, Quests.THE_DIG_SITE) -> "clean_yes"; stage > 0 -> "clean_working"; else -> "clean_no" }) + sections(player)
        },
        "Timeline exhibit" to { m(player, "timeline") + sections(player) },
    )))

    /** Minas's swap for an ancient effigy, as his transcript has it: he takes the first one held. */
    fun effigy(player: Player): List<Step> = lines(player, NPCs.HISTORIAN_MINAS_5931, listOf(
        "P|Is this ancient effigy of use to you?", "N|Ancient effigy?", "P|I found it on my travels, but I don't quite know what it is.",
        "N|Intriguing... I wonder where it came from.", "P|Would it be of interest to the museum?",
        "N|Oh my, yes, we are always interested in relics and oddities.",
        "N|If you would care to donate it to the museum, I'm sure I could find something around here to reward you with.",
        "N|Let me see...ah, yes! Here, I have this antique lamp that you can have.",
        "M|Do you wish to donate the ancient effigy to the museum in return for an antique lamp?",
    )) + Choose("Select an Option", listOf(
        "Yes." to {
            lines(player, NPCs.HISTORIAN_MINAS_5931, listOf("P|That sounds like a good deal to me! Here you go...")) + Act { Effigies.donate(it) } +
                lines(player, NPCs.HISTORIAN_MINAS_5931, listOf("N|The museum thanks you for your donation. We'll have our top men look into this right away!", "P|Who?", "N|Top...men...", "P|Okay..."))
        },
        "No." to { lines(player, NPCs.HISTORIAN_MINAS_5931, listOf("P|Actually, I think I'll hold on to it for a while longer.", "N|Very well. If you change your mind, you know where to find me.")) },
    ))

    fun main(player: Player): List<Step> = m(player, "hello") + Choose("Select an Option", listOfNotNull(
        ("Is this ancient effigy of use to you?" to { effigy(player) }).takeIf { Effigies.firstHeld(player) != null },
        "Tell me about the Museum." to { m(player, "museum") + Choose("Select an Option", listOf(
            "Tell me about the new dig." to { m(player, "newdig") + main(player).drop(2) },
            "I have some information which might be of use in your displays." to { information(player) },
            "Tell me about other sections of the Museum." to { m(player, "sections") + sections(player) },
        )) },
        "I have some information which might be of use in your displays." to { information(player) },
        "Tell me about other sections of the Museum." to { m(player, "sections") + sections(player) },
    ))
}

class HistorianMinasListener : InteractionListener {
    override fun defineListeners() {
        on(NPCs.HISTORIAN_MINAS_5931, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, Script(Stories.main(player)), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Effigies.STAGES, NPCs.HISTORIAN_MINAS_5931) { player, _, with ->
            openDialogue(player, Script(Stories.effigy(player)), with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.DAGONHAI_HISTORY_11001, NPCs.HISTORIAN_MINAS_5931) { player, _, with ->
            openDialogue(player, Script(Stories.information(player)), with as NPC)
            return@onUseWith true
        }
    }
}

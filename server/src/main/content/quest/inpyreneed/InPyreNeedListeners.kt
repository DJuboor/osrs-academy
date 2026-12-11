package content.quest.inpyreneed

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.Scenery as SceneryObj

/**
 * In Pyre Need and the Phoenix Lair: the cave mouth, the entrances between the caves, the five trees, the knife on
 * twigs, the ribbons and the tinderbox on the pyre, the shrine's book, the egg, and the people (the priest at the cave
 * mouth, the reborn phoenix). What each does is in [PhoenixLair]. None of these ids had a listener before.
 */
class InPyreNeedListeners : InteractionListener {

    override fun defineListeners() {
        on(SceneryObj.CAVE_ENTRANCE_41900, IntType.SCENERY, "enter") { player, _ ->
            PhoenixLair.enterFromSurface(player)
            return@on true
        }
        on(SceneryObj.CAVE_ENTRANCE_41901, IntType.SCENERY, "enter") { player, _ -> PhoenixLair.goDeeper(player) }
        on(SceneryObj.CAVE_ENTRANCE_41902, IntType.SCENERY, "look-at") { player, _ ->
            sendMessage(player, "The way back to the surface. Twigs and ribbons will not survive the trip.")
            return@on true
        }
        on(SceneryObj.CAVE_ENTRANCE_41902, IntType.SCENERY, "escape") { player, _ ->
            PhoenixLair.escape(player)
            return@on true
        }
        on(PhoenixLair.TREES, IntType.SCENERY, "harvest-twigs") { player, node -> PhoenixLair.harvest(player, node.id) }

        onUseWith(IntType.ITEM, Items.KNIFE_946, *PhoenixLair.TWIGS) { player, used, with ->
            PhoenixLair.fletch(player, if (used.id == Items.KNIFE_946) with.id else used.id)
        }
        onUseWith(IntType.SCENERY, PhoenixLair.RIBBONS, *PhoenixLair.PYRE) { player, _, _ -> PhoenixLair.weave(player) }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, *PhoenixLair.PYRE) { player, _, _ -> PhoenixLair.light(player) }
        onUseWith(IntType.NPC, Items.TINDERBOX_590, PhoenixLair.WOUNDED_PHOENIX) { _, _, with ->
            sendChat(with as NPC, "(Light the pyre, not me!)")
            return@onUseWith true
        }

        on(SceneryObj.SHRINE_41979, IntType.SCENERY, "read-book") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49, ::displayBook)
            return@on true
        }

        on(PhoenixLair.PRIEST, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, PriestOfGuthixDialogue(), node as NPC)
            return@on true
        }
        on(PhoenixLair.REBORN_PHOENIX, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RebornPhoenixDialogue(player.username), node as NPC)
            return@on true
        }
        on(PhoenixLair.LARGE_EGG, IntType.NPC, "investigate") { player, node ->
            DialogueLabeller.open(player, LargeEggDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(Items.PHOENIX_EGG_14629, Items.CRACKED_PHOENIX_EGG_14630), IntType.ITEM, "attempt-to-hatch") { player, node ->
            PhoenixLair.hatch(player, node as Item)
        }
    }

    companion object {
        const val BOOK_TITLE = "The Phoenix"

        /** Brian Twitcher's book on the shrine, as the 2009 wiki recorded it. */
        val BOOK_TEXT = listOf(
            "<col=08088A>Foreword",
            "I have devoted much of my life to the study of this wondrous creature: the firebird of legend, the phoenix. I placed this book and the shrine it rests on in the phoenix's roost, shortly after it departed on one of its many long absences from its lair. I will no doubt be continuing my research until the phoenix returns for its rebirth. Unfortunately, based on my research, this event will not occur until I am fully five decades older, and will no doubt have become a frail old man, unable to travel and see the event I have waited a lifetime to witness.",
            "I leave these records of my findings inside the phoenix's lair in the fond hope that you, dear reader, will read them, and come to understand and admire the phoenix as I do and will all my life.",
            "Strength through balance,",
            "Brian Twitcher",
            "<col=08088A>The Phoenix",
            "The phoenix is a large avian creature. In terms of physical appearance it is similar to a very large eagle, only with fiery feathers almost all over, and a crest atop its head. The only part of it that is not fiery orange and red is its tail - its long, beautiful tail. The magnificent tail feathers are a burning red towards the base, and the colours grow gradually cooler towards the tips of its feathers, flowing from red to orange to yellow to green to a cool blue. The phoenix is truly a magnificent sight to behold.",
            "My knowledge of the creature is little more than observations of its behaviour. I kept myself concealed during my research, partially to avoid startling or upsetting the phoenix, but mostly out of a human fear of death after witnessing some of its powerful magicks.",
            "The phoenix spends most of its time away from its lair (one of the main reasons I have been able to examine its roost chambers as much as I have!) and seems to return when there is an abnormal occurrence or problem within the lair. I have a theory as to how the phoenix does this, which I shall explain later in this book.",
            "The phoenix's magicks include the incomprehensible ability to revive the dead. Creatures it revives become servants of the phoenix, and spend their days in its lair. These are described in the next section, 'The Reborn'.",
            "The magic it has over life and death, coupled with evidence 'liberated' from the phoenix's roost, leads me to believe that the phoenix is an ancient creature to whom the laws of life and death do not apply.",
            "I discovered several items in the phoenix's roost that looked out of place, and took them to an antiques expert to be appraised. They all turned out to be ancient jewellery. The expert put these items into batches, according to age, and each batch was separated by some 500 years, with the oldest being thousands of years old. The newest set of artefacts was apparently hand-crafted by some legendary jeweller precisely 450 years ago. From the evidence, I postulate that the phoenix returns to its roost every 500 years for a specific purpose, and I believe this purpose is the key to prolonging its life.",
            "Additionally, from the evidence I deduce that this 500-year cycle is set to repeat 50 years from now.",
            "<col=08088A>The Reborn",
            "If you are reading this book, you have no doubt encountered the molten, humanoid creatures roaming the caves of the phoenix's lair. These were once adventurers, much like yourself, no doubt, and much like I once was, only less fortunate. These adventurers are those who died in the phoenix's lair. I imagine the first died in combat with the phoenix itself, and were revived in the flames of the phoenix's power. Subsequent unfortunates, stumbling ill-prepared into the phoenix's lair, will have met their end at the hands of these reborn and ultimately joined them when the phoenix returned.",
            "These reborn, now plentiful in number, serve to protect the lair from those who would desecrate it in the phoenix's absence. I have also witnessed them tending to the eternal trees.",
            "The method through which the phoenix revives these men is unknown to me; I witnessed the event only once, from a difficult vantage point in order to remain concealed. Some poor fellow chanced upon the cave during a storm, and came inside seeking shelter. He made the grave error of trying to cut down one of the eternal trees to build a fire. From my hidden vantage point, I could only watch as the reborn set upon him. The battle was not long; the man was outnumbered and outmatched.",
            "The fallen warrior was taken into the phoenix's roost and placed upon a large stone symbol on the floor. The symbol began to burn, and the phoenix rose up through it, burning the body to ashes. Moments later, the ashes began to glow white-hot and ebbed and flowed before my very eyes. A short time later, the molten ashes had formed the vague shape of a man. The molten ash creature then defied death and rose to its feet. The equipment the adventurer had brought with him was melted down in the cave's natural lava and smithed into a large weapon. This and a set of armour carved from rock was used to arm him. He then set about the same tasks as the other guardians, with a seemingly innate knowledge of exactly what to do.",
            "The magicks behind this completely baffle me. Unfortunately, that is the limit of my knowledge of these reborn. All attempts to make contact with them have thus far proved fruitless; they aggressively defend the phoenix's lair from intruders. I have noticed that, at night, they are more relaxed and passive, requiring more provocation than simply my presence in the cave.",
            "Perhaps their activities are linked to the conscious state of the phoenix itself; they could be a kind of gestalt entity - not several individuals, but parts of a single being? This is just my speculation, but the evidence suggests there is, at the very least, an awareness between the phoenix and its thralls.",
            "<col=08088A>The Eternal Trees",
            "At varying depths inside the barren and harsh phoenix's lair, I was shocked to find small areas suitable for vegetation. In each of these areas was always a tree. During my delvings into the phoenix's lair, I have thus far come across five different species of tree. I have taken samples of the twigs and had them analysed by an expert in herblore. He tells me they are of no alchemical value, and are usually burnt purely to release aromas. He identified my samples as having come from the trees cinnamon, sassafras, ailanthus, cedar and mastic.",
            "You may well wonder why this section is headed 'The ETERNAL Trees' and, dear reader, it is your right to do so. I refer to these trees as eternal due to the fact that, as long as the phoenix lives, these trees will stay inside its lair.",
            "During one of my sojourns into the caves, I came upon a diseased tree. I kept this tree under observation until one of the reborn discovered it. Once it had been discovered, it was but a few days until the phoenix returned to its lair to attend the scene; this further enforces the theory of a joint consciousness between the phoenix and its thralls, as the phoenix had no way of knowing this tree was diseased. What I witnessed next was a true show of this magnificent creature's ingenuity; it burnt the tree to ashes and a fresh sapling was born from the remains.",
            "The effort the phoenix goes through to keep these trees close at hand is nothing short of remarkable, and it would suggest that they are of great import to the phoenix. I have observed some of the guardians with covered hands, pruning twigs from the trees and working them into a ribbon of wood with a knife. I have also discovered some large woven baskets in the phoenix's roost. I believe they play a part in some kind of ritual that the phoenix performs, as I discovered the burnt remains of twigs from the five eternal trees, near what appears to be the base of a funeral pyre in the roost.",
            "Could this ritual be the secret behind the phoenix's seeming immortality? Could it be that the phoenix returns to its roost to burn to death and be reborn? Is its nature cyclic, rather than eternal? Only time will tell. In five decades, I will return to the lair and observe from the shadows whatever it is the phoenix does. In the meantime, I will continue with my research and hope that this book is read and, when that day comes, 50 years from the time of writing, I am still fit and well enough to return to this place and witness the event that occurs once every five centuries.",
        )

        /** The text laid out on the book interface: eleven lines a side (children 55 to 65 and 66 to 76). */
        val BOOK_PAGES: Array<PageSet> by lazy {
            val lines = ArrayList<String>()
            for (paragraph in BOOK_TEXT) { lines.addAll(splitLines(paragraph, 28)); lines.add("") }
            lines.chunked(22).map { spread ->
                PageSet(*spread.chunked(11).mapIndexed { side, page ->
                    Page(*page.mapIndexed { i, text -> BookLine(text, 55 + side * 11 + i) }.toTypedArray())
                }.toTypedArray())
            }.toTypedArray()
        }

        @Suppress("UNUSED_PARAMETER")
        private fun displayBook(player: Player, pageNum: Int, buttonID: Int): Boolean {
            BookInterface.pageSetup(player, BookInterface.FANCY_BOOK_3_49, BOOK_TITLE, BOOK_PAGES)
            return true
        }
    }
}

/*
 * The quest's dialogue is written for this world from the 2009 walkthrough (there is no transcript to hand and no
 * quest helper): what is said and by whom follows it, the wording does not claim to be Jagex's.
 */

/** The Priest of Guthix at the cave mouth, who is Brian Twitcher once the quest is done. */
class PriestOfGuthixDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (InPyreNeed.stage(player)) {
                0 -> "start"
                InPyreNeed.STARTED -> "started"
                InPyreNeed.REBORN -> "reborn"
                InPyreNeed.THANKED -> "finish"
                else -> "brian"
            })
        }

        label("start")
            npc(ChatAnim.SAD, "You there! Adventurer! Thank Guthix someone has come. There is no time to lose: she is dying, and I am too old to go to her!")
            player(ChatAnim.ASKING, "Hold your unicorns! Who is dying?")
            npc("The phoenix. The firebird of legend. This cave is her lair, and she has come home to it wounded, too weak to perform the ritual of her own rebirth.")
            npc("I have studied her for fifty years. Every five centuries she builds a pyre of twigs from five trees that grow in her caves, burns upon it and rises from the ashes. This time she cannot build it herself.")
            options(
                DialogueOption("accept", "I'll help the phoenix."),
                DialogueOption("ritual", "What does the ritual need?"),
                DialogueOption("decline", "I'm sorry, I can't help.")
            )

        label("ritual")
            npc("Twigs cut with secateurs from her five trees: cinnamon, sassafras, ailanthus, cedar and mastic, one in each cave. Fletched into ribbons with a knife, woven onto the pyre in her roost, and set alight.")
            npc("It takes a steady hand: level 55 Firemaking, 53 Fletching and 52 Crafting, by my reckoning.")
            options(
                DialogueOption("accept", "I'll help the phoenix."),
                DialogueOption("decline", "I'm sorry, I can't help.")
            )

        label("accept")
            exec { player, _ -> if (!InPyreNeed.meetsLevels(player)) loadLabel(player, "unskilled") else if (!startQuest(player, Quests.IN_PYRE_NEED)) loadLabel(player, "end") }
            npc(ChatAnim.HAPPY, "Guthix bless you! Go through the five caves, cut twigs from the tree in each, and in the last chamber fletch them into ribbons, weave them onto the pyre and light it.")
            npc("Her thralls, the reborn, will not harm you: they know why you have come. But the twigs wither outside the lair, so do it in one journey.")
            goto("tools")

        label("unskilled")
            npc(ChatAnim.SAD, "Your heart is willing, but the ritual is delicate. You would need level 55 Firemaking, 53 Fletching and 52 Crafting. Please, come back when you can do it.")

        label("decline")
            npc(ChatAnim.SAD, "Then I can only pray someone else comes in time.")

        label("started")
            npc(ChatAnim.ASKING, "Is it done? No... I would have felt it. Please hurry.")
            options(
                DialogueOption("again", "What must I do again?"),
                DialogueOption("tools", "Do you have the tools I need?"),
                DialogueOption("about", "Tell me about the phoenix."),
                DialogueOption("end", "I'll get on with it.")
            )

        label("again")
            npc("Cut twigs with secateurs from the tree in each of the five caves. You cannot pass on to the next cave until you have this one's twigs.")
            npc("In the roost, use a knife on the twigs to make weaving ribbons, use the ribbons on the pyre, then light it with a tinderbox. If you leave the lair, the twigs are lost and you must begin again.")

        label("about")
            npc("She is older than any kingdom. Those she finds dead in her lair she raises as her guardians, the reborn. And once in five hundred years she must burn and be born again, or die for good.")
            npc("I wrote down all I know of her in a book and left it on a shrine in her roost, half a century ago. Read it, if you have a moment there.")

        label("tools")
            exec { player, _ ->
                var given = false
                for (tool in intArrayOf(Items.SECATEURS_5329, Items.KNIFE_946, Items.TINDERBOX_590)) {
                    val has = inInventory(player, tool) || tool == Items.SECATEURS_5329 && PhoenixLair.hasSecateurs(player)
                    if (!has && freeSlots(player) > 0) { addItem(player, tool); given = true }
                }
                loadLabel(player, if (given) "tools_given" else "tools_none")
            }

        label("tools_given")
            npc("Secateurs for the twigs, a knife for the ribbons, a tinderbox for the pyre. Take what you lack from my pack.")

        label("tools_none")
            npc("Secateurs for the twigs, a knife for the ribbons, a tinderbox for the pyre. You seem to have all you can carry of them already.")

        label("reborn")
            npc(ChatAnim.HAPPY, "I felt the heat from here! She burned, and she rose? Then go back in and speak with her: she will want to see who saved her.")

        label("finish")
            player(ChatAnim.HAPPY, "It's done. The phoenix burned on her pyre and was reborn. She thanked me herself.")
            npc(ChatAnim.HAPPY, "Fifty years I have waited to hear those words. I was a young man when I hid in those caves and wrote my book. I never thought I would be too frail to see the day itself.")
            player(ChatAnim.ASKING, "Your book? The one on the shrine is by a Brian Twitcher.")
            npc(ChatAnim.HAPPY, "Brian Twitcher, at your service. Strength through balance, my friend. She will remember you: return, and she may test you as she tests all who enter her lair.")
            exec { player, _ -> finishQuest(player, Quests.IN_PYRE_NEED) }

        label("brian")
            npc(ChatAnim.HAPPY, "Ah, the phoenix's friend! What can old Brian Twitcher do for you?")
            options(
                DialogueOption("lair", "Can I go back into the lair?"),
                DialogueOption("about", "Tell me about the phoenix."),
                DialogueOption("tools", "Do you have any tools to spare?"),
                DialogueOption("end", "Nothing, thanks.")
            )

        label("lair")
            exec { player, _ -> loadLabel(player, if (PhoenixLair.doneToday(player)) "lair_done" else if (PhoenixLair.dailyRefusal(player) != null) "lair_slayer" else "lair_open") }

        label("lair_open")
            npc("Once a day she will have you. But you go as a challenger now: the reborn will fight you, and rise again until you have cut the twigs in their cave. Bring secateurs, a knife and a tinderbox.")
            npc("Weave the pyre and she will come to fight. Beat her, light it, and she is reborn again: she rewards those who can do it. If you fall, the reborn carry you out unharmed.")

        label("lair_done")
            npc("Not today. A rebirth takes it out of her, even now. Come back tomorrow.")

        label("lair_slayer")
            npc("Not yet, I think. She will only face one who knows how to slay such creatures: level 51 Slayer, I would say.")

        label("end")
            player("I'll be going.")
    }
}

/** The phoenix, risen from the pyre. She speaks in thought, in brackets, but for two lines. */
class RebornPhoenixDialogue(private val name: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                InPyreNeed.stage(player) == InPyreNeed.REBORN -> "thanks"
                PhoenixLair.owedReward(player) -> if (PhoenixLair.mayAskForEgg(player)) "choice" else "reward"
                PhoenixLair.owesStory(player) -> "simorgh"
                else -> "rest"
            })
        }

        label("thanks")
            npc("(You have my thanks, little one. I came home too hurt to build my pyre. Without you this would have been my last life.)")
            player(ChatAnim.ASKING, "What could wound a phoenix?")
            npc("(Something old, with a long memory. It is no concern of yours today.)")
            player(ChatAnim.ASKING, "How long have you lived?")
            npc("Well, in the long time I have lived on this world... let us just say that I have been around.")
            npc("(Take five of my quills. A summoner of skill can call a likeness of me with them. And come back, if you are brave: I test those who enter my lair, and reward those who pass.)")
            exec { player, _ -> PhoenixLair.thank(player) }
            npc("Farewell, $name.")

        label("reward")
            npc("(Well fought. You burned me, and I am new again. Take my quills, and what my rebirth can teach you.)")
            exec { player, _ -> PhoenixLair.reward(player, false) }
            npc("(Come again tomorrow, if you dare.)")

        label("choice")
            npc("(Well fought, again. My quills are yours, as before. Or is there something else you would ask of me?)")
            options(
                DialogueOption("reward", "I'll take the quills.", skipPlayer = true),
                DialogueOption("egg", "Might I raise one of your young?"),
            )

        label("egg")
            npc("(Most of my eggs will never hatch. But now and then one stirs. Very well: instead of quills, I will show you where they lie. Be kind to it, or do not: it will become what you make it.)")
            exec { player, _ -> PhoenixLair.reward(player, true) }

        // 2009: once the player has an eggling she speaks of her brother Si'morgh, who died saving her from an
        // exceptionally strong dragon, then asks for privacy and the player is put outside. No transcript survives
        // locally (the 2009 wiki has only that summary), so the words are this world's.
        label("simorgh")
            npc(ChatAnim.SAD, "(You have one of my young with you. I can smell the ash on it. It has been a long time since one of my kind hatched.)")
            player(ChatAnim.ASKING, "Are there no other phoenixes?")
            npc(ChatAnim.SAD, "(There was one. My brother, Si'morgh. We hatched from the same fire, and for an age we shared this sky.)")
            player(ChatAnim.ASKING, "What happened to him?")
            npc(ChatAnim.SAD, "(A dragon. Not one of the beasts your kind hunts for their hides: an old one, stronger than any I have met before or since. It caught me far from my roost, with my pyre unbuilt.)")
            npc(ChatAnim.SAD, "(Si'morgh came between us. He burned himself out against it, all of his fire at once, so that I could flee. There was no pyre for him. There were not even ashes.)")
            player(ChatAnim.SAD, "I'm sorry.")
            npc(ChatAnim.SAD, "(So was I, for a thousand years. Look after the little one. Now go, please. I would be alone with him a while.)")
            exec { player, _ -> PhoenixLair.storyTold(player) }

        label("rest")
            npc("(I must rest now. Leave me.)")
    }
}

/** The shaking egg in the egg chamber. */
class LargeEggDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("One of the eggs is shaking. Something inside wants out.")
        options(
            DialogueOption("clap", "Clap at it.", skipPlayer = true, optionIf = { player, _ -> !PhoenixLair.ownsEggling(player, false) }),
            DialogueOption("kick", "Kick it.", skipPlayer = true, optionIf = { player, _ -> !PhoenixLair.ownsEggling(player, true) }),
            DialogueOption("leave", "Leave it alone.", skipPlayer = true)
        )

        label("clap")
            exec { player, _ -> PhoenixLair.takeEgg(player, false) }

        label("kick")
            exec { player, _ -> PhoenixLair.takeEgg(player, true) }

        label("leave")
            line("You leave the egg be.")
    }
}

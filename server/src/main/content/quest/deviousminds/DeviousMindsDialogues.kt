package content.quest.deviousminds

import content.data.Quests
import content.quest.deviousminds.DeviousMinds.Companion.CUTSCENE
import content.quest.deviousminds.DeviousMinds.Companion.FIND_MONK
import content.quest.deviousminds.DeviousMinds.Companion.FOUND_BODY
import content.quest.deviousminds.DeviousMinds.Companion.GIVEN_SWORD
import content.quest.deviousminds.DeviousMinds.Companion.HAVE_ORB
import content.quest.deviousminds.DeviousMinds.Companion.SEE_TIFFY
import content.quest.deviousminds.DeviousMinds.Companion.STARTED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item
import org.rs09.consts.NPCs

/*
 * Devious Minds' conversations: the monk outside Paterdomus, Doric's whetstone, the High Priest of Entrana and Sir
 * Tiffy Cashien. Every line is the OSRS wiki transcript's (archive/online/osrs/transcripts-quests), word for word.
 */

class DeviousMonkDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (DeviousMinds.stage(player)) {
                0 -> if (getAttribute(player, DeviousMinds.ATTR_MET, false)) "again" else "first"
                STARTED -> if (inInventory(player, DeviousMinds.BOW_SWORD)) "weapon" else "reminder"
                GIVEN_SWORD -> "gift"
                else -> if (DeviousMinds.hasOrb(player)) "hurry" else "lost_orb"
            })
        }

        label("first")
            exec { player, _ -> setAttribute(player, DeviousMinds.ATTR_MET, true) }
            npc("Good day to you, adventurer.")
            player(ChatAnim.ASKING, "And to you. What brings you all the way out here?")
            npc("I am on my return journey from the dark lands of Morytania. It would be remiss of me not to stop and take in the glory of Paterdomus before my return to Entrana.")
            player(ChatAnim.WORRIED, "Morytania? That's quite a dangerous place for a monk.")
            npc("Indeed, but as a faithful servant of Saradomin, it is my duty to confront the taint of Zamorak, wherever it may be found. Violence is to be abhorred, but at times it is an unfortunate necessity.")
            player("I see. Well I'd better leave you to it.")
            npc(ChatAnim.ASKING, "Before you depart, adventurer, I was wondering if you might be interested in helping me with something?")
            goto("warn")

        label("again")
            npc("Good day to you, adventurer.")
            player(ChatAnim.HAPPY, "Hello again.")
            npc(ChatAnim.ASKING, "Did you reconsider my request? I'd be very grateful if you'd be able to help me with something.")
            goto("warn")

        label("warn")
            exec { player, _ -> if (!DeviousMinds.skillsShort(player)) loadLabel(player, "start_options") }
            line("Before starting this quest, be aware that one or more of your skill levels are lower than what is required to fully complete it.")
            goto("start_options")

        label("start_options")
            options(
                DialogueOption("yes", "Yes.", "Of course. What do you need?"),
                DialogueOption("no", "No.", "Sorry, but I'm busy right now."),
                title = "Start the Devious Minds quest?"
            )

        label("yes")
            exec { player, _ -> if (DeviousMinds.stage(player) == 0 && !startQuest(player, Quests.DEVIOUS_MINDS)) loadLabel(player, "lacking") }
            npc("On my travels in Morytania, I encountered an individual from the lands to the far east. He spoke of a weapon from his homeland that I think would be very valuable in our fight against the darkness.")
            npc("If you could help me build one of these weapons, you would be highly rewarded by the Church of Saradomin.")
            player(ChatAnim.HAPPY, "A new weapon? Interesting!")
            npc("Yes, now pay attention. I need you to take a two-handed mithril sword and grind it down to a slender blade. I know of a dwarf living north of Falador whose whetstone is unmatchable. It will be perfect for this task.")
            npc("Once the blade is flexible enough, you should then be able to string it with a normal bow string. That is all you need to do.")
            player("Alright, I'll be back once I have this weapon.")

        // The monk names no requirements in the transcript; a player without the quests or the Abyss is let go.
        label("lacking")
            npc("Ah, well do come and see me if you change your mind.")

        label("no")
            npc("Ah, well do come and see me if you change your mind.")

        label("reminder")
            npc(ChatAnim.ASKING, "Hello again, adventurer. Have you brought the weapon for me?")
            player(ChatAnim.SAD, "Not yet, sorry.")
            npc("Remember, you need to take a two-handed mithril sword and grind it down to a slender blade. There is a dwarf living north of Falador whose whetstone will be perfect for this.")
            npc("Once the blade is flexible enough, you should then be able to string it with a normal bow string. That is all you need to do.")
            player("Alright, I'll be back soon.")

        label("weapon")
            npc(ChatAnim.ASKING, "Hello again, adventurer. Have you brought the weapon for me?")
            player(ChatAnim.HAPPY, "I have it right here for you.")
            exec { player, _ ->
                if (!removeItem(player, DeviousMinds.BOW_SWORD)) { loadLabel(player, "reminder"); return@exec }
                DeviousMinds.setStage(player, GIVEN_SWORD)
            }
            item(Item(DeviousMinds.BOW_SWORD), "You give the bow-sword to the Monk.")
            npc(ChatAnim.HAPPY, "Excellent! Your help won't be forgotten.")
            goto("gift")

        label("gift")
            npc("Now, I think it's high time for me to make my return to Entrana. There is a special ceremony taking place soon, and to miss it would fill me with regret.")
            npc("On that note, there might be something else you can help me with...")
            player(ChatAnim.ASKING, "What is it?")
            npc("I have a special gift I wish to present at the ceremony. It's one that I know my fellow monks will appreciate. As such, it feels only right that a special gift is delivered in a special way.")
            player(ChatAnim.ASKING, "Meaning?")
            npc("I would like my companions to enter the ceremony with no knowledge of the gift. It will then make for a joyous surprise for them. However, to do that, it must be smuggled onto the island.")
            player(ChatAnim.SUSPICIOUS, "Smuggled? Sounds a bit shifty.")
            npc("I confess, to do so would not quite be in keeping with our rules, but for such a wonderful gift, the opportunity can't be disregarded.")
            player(ChatAnim.THINKING, "Hmm... Fair enough. So you want me to sneak this gift onto the island? How do I do that?")
            npc("Our island is home to the Runic Altar of Law. Recently, I have heard whispers of a way to access these altars via another realm.")
            player("You speak of the Abyss. I'm familiar with it.")
            npc(ChatAnim.HAPPY, "Excellent! In that case, please take this orb and journey through this 'Abyss' to the island of Entrana. Please do keep the orb safe though, for it is highly delicate.")
            player(ChatAnim.WORRIED, "The Abyss isn't exactly the safest of places.")
            npc("The same voices that whispered of this 'Abyss' also spoke of pouches used to store runes. I'm sure a large one of those would be suitable.")
            player("Alright, I'll get that done.")
            npc(ChatAnim.HAPPY, "Wonderful! Here is the orb. Once you arrive, just place it on the altar in Entrana's church.")
            exec { player, _ ->
                addItemOrDrop(player, DeviousMinds.ORB)
                DeviousMinds.setStage(player, HAVE_ORB)
            }
            item(Item(DeviousMinds.ORB), "The monk gives you an orb.")

        label("hurry")
            npc("Hello again. You need to hurry or you'll miss the ceremony.")
            player(ChatAnim.ASKING, "How am I meant to get there again?")
            npc("Use this 'Abyss' you spoke of to travel to the Runic Altar of Law. When doing so, make sure to put the orb in a large rune pouch to keep it safe.")
            npc("Once you arrive, just place the orb on the altar in Entrana's church.")

        label("lost_orb")
            npc("Hello again. You need to hurry or you'll miss the ceremony.")
            player(ChatAnim.HALF_GUILTY, "Er... I lost the orb...")
            npc("You're very lucky that I found it. Please be more careful with it this time.")
            exec { player, _ -> addItemOrDrop(player, DeviousMinds.ORB) }
            item(Item(DeviousMinds.ORB), "The monk gives you the orb.")
    }
}

/** Doric's whetstone: the transcript's question, then the grinding (DeviousMindsListeners.grind). An object has no NPC, so a plain file. */
class WhetstoneDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> options("Yes", "No", title = "Grind down the blade of your mithril two-handed sword?").also { stage++ }
            1 -> {
                end()
                if (buttonID == 1) DeviousMindsListeners.grind(player!!)
            }
        }
    }
}

/** The dead monk at Paterdomus (Search). */
class DeadMonkDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (DeviousMinds.stage(player) != FIND_MONK) loadLabel(player, "body") }
        line("The poor guy appears to have been killed by powerful magic!")
        exec { player, _ -> DeviousMinds.setStage(player, FOUND_BODY) }
        player(ChatAnim.WORRIED, "This isn't good. I'd better get back and tell the High Priest.")

        label("body")
            line("The poor guy appears to have been killed by powerful magic!")
    }
}

class HighPriestDeviousDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (DeviousMinds.stage(player)) {
                CUTSCENE -> "surprise"
                FIND_MONK -> "not_yet"
                FOUND_BODY -> "body"
                else -> "tiffy"
            })
        }

        label("surprise")
            npc(ChatAnim.ANGRY, "The relic! This is a disaster!")
            npc(ChatAnim.ASKING, "Adventurer, did you see who put that teleport beacon on the altar?")
            player(ChatAnim.HALF_GUILTY, "Uh... yeah, about that...")
            npc(ChatAnim.ASKING, "What is it?")
            player(ChatAnim.HALF_GUILTY, "I put it there...")
            npc(ChatAnim.ANGRY, "What? Why?")
            player(ChatAnim.SAD, "There was this monk near Paterdomus. He told me it was a gift...")
            npc(ChatAnim.ANGRY, "No worshipper of Saradomin would ever do something like this! Adventurer, you must return to Paterdomus and see if you can find any trace of this 'monk'.")
            exec { player, _ -> DeviousMinds.setStage(player, FIND_MONK) }
            player("I'll go right away.")

        label("not_yet")
            npc(ChatAnim.ASKING, "Adventurer, have you found that 'monk' yet?")
            player(ChatAnim.SAD, "Not yet.")
            npc("Please hurry to Paterdomus and see if you can find any trace of him.")

        label("body")
            npc(ChatAnim.ASKING, "Adventurer, have you found that 'monk' yet?")
            player(ChatAnim.SAD, "I went back to Paterdomus, but all I found was a dead body.")
            npc(ChatAnim.AMAZED, "What?")
            player(ChatAnim.THINKING, "It looked like he'd been killed by magic. The thing is, I'm not convinced he was the person I spoke to before.")
            npc(ChatAnim.WORRIED, "This is not good. That relic wasn't just for show! It was once part of a powerful artefact. You must report this to Sir Tiffy Cashien in Falador Park.")
            exec { player, _ -> DeviousMinds.setStage(player, SEE_TIFFY) }
            player("I'll head there right away.")

        // No transcript line for a second visit after the report: the priest repeats his instruction.
        label("tiffy")
            npc("You must report this to Sir Tiffy Cashien in Falador Park.")
    }
}

class SirTiffyDeviousDialogue : DialogueLabeller() {
    companion object {
        /** "Something else.": the next open goes to Sir Tiffy's own dialogue. */
        const val ATTR_SKIP = "devious:tiffy-skip"
    }

    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Jolly good show on getting into the White Knights, what?")
        exec { player, _ -> if (!player.isMale) loadLabel(player, "girl") }
        npc(ChatAnim.ASKING, "Now how can I help you old boy?")
        goto("menu")
        label("girl")
            npc(ChatAnim.ASKING, "Now how can I help you old girl?")
            goto("menu")

        label("menu")
            options(
                DialogueOption("devious", "Devious Minds.", "I've got some bad news...", ChatAnim.SAD),
                DialogueOption("else", "Something else.", skipPlayer = true)
            )

        label("devious")
            npc(ChatAnim.ASKING, "This wouldn't be about that old relic being stolen from Entrana, would it?")
            player(ChatAnim.AMAZED, "Uh... yeah, how'd you know?")
            npc("Part of the business, old bean. So what do you know about what went on?")
            player("Well there was this monk who needed help...")
            line("You explain everything that happened.")
            player("... and so I was told to come see you.")
            npc("Good, that confirms our own intel. We will get to work at once.")
            player(ChatAnim.ASKING, "Is there anything I can do to help?")
            npc("Not yet, but we'll be in touch if we need you, old bean. For now, you should be on your way, but don't worry, we'll get to the bottom of this!")
            exec { player, _ -> finishQuest(player, Quests.DEVIOUS_MINDS) }

        label("else")
            exec { player, npc ->
                setAttribute(player, ATTR_SKIP, true)
                open(player, NPCs.SIR_TIFFY_CASHIEN_2290, npc)
            }
    }
}

package content.quest.mourningsendpartii

import content.data.Quests
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.BLACKENED_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.CHARGED_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.COMPLETE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.DEATH_TALISMAN
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.ELUNED
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.FOUND_TEAM
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.HAS_KEY
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.ITEM_LIST
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.NEW_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.NEW_KEY
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.SAMPLE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.SEALED
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.STARTED
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.TEMPLE
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.TRINKET
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_CRYSTAL
import content.quest.mourningsendpartii.MourningsEndPartII.Companion.VB_LIST
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/*
 * Mourning's End Part II's conversations, word for word from the OSRS transcript
 * (archive/online/osrs/transcripts-quests/Transcript_Mourning's End Part II.wikitext). The transcript has no text for
 * Essyllt's desk or the crystal collector (both marked missing there); those two are in the listeners, plainly worded.
 */

private fun mep2(player: Player) = MourningsEndPartII.stage(player)
private const val ELUNED_NPC = 1679

/** A line with the player's name in it. */
private fun DialogueLabeller.npcNamed(text: (String) -> String) =
    manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines(text(player.username))) }

class ArianwynTempleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (mep2(player)) {
                0 -> "offer"
                STARTED -> "again"
                HAS_KEY -> "access"
                FOUND_TEAM -> "found"
                SAMPLE -> "sample"
                ELUNED -> "explain"
                TEMPLE -> if (!hasAnItem(player, arrayOf(NEW_CRYSTAL, CHARGED_CRYSTAL)).exists() && getVarbit(player, VB_CRYSTAL) == 0) "another" else "explain"
                SEALED -> "finish"
                else -> "after"
            })
        }

        label("offer")
            exec { player, _ ->
                val quest = player.questRepository.getQuest(Quests.MOURNINGS_END_PART_II)
                if (quest == null || !quest.hasRequirements(player)) loadLabel(player, "not_ready")
            }
            player("Hello Arianwyn. What are we going to do about the Temple of Light?")
            npc("First of all, we need to know how close the Iorwerth elves are to finding it. Return to the Mourner Headquarters and gain access to their mine. Once there, see what you can discover about the temple.")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the Mourning's End Part II quest?"
            )
        label("yes")
            player("I'll head over there right away.")
            exec { player, _ -> startQuest(player, Quests.MOURNINGS_END_PART_II) }
            npc("Thank you friend. Don't forget your disguise.")
        label("no")
            player("I don't have time to do that right now.")
            npc("Well don't take too long. Every second we waste is a big risk.")
        label("not_ready")
            // no transcript line exists for a player who lacks the requirements: the first part's closing line stands
            npc(ChatAnim.HAPPY, "Lletya is open to you, friend. Report regularly to the head mourner, and come to me when they send for you again.")
            line("(You need level 60 Agility to help Arianwyn further.)")

        label("again")
            player("What do I need to do again?")
            npc("Return to the Mourner Headquarters and gain access to their mine. Once there, see what you can discover about the Temple of Light.")
            player("I'm on it.")
            npc("Thank you friend. Don't forget your disguise.")

        label("access")
            npcNamed { "How goes it $it?" }
            player("Good, I have been given access to the mine beneath West Ardougne. I can now begin searching it.")
            npc("Very good, let me know when you discover something.")

        label("found")
            npcNamed { "$it, what is the latest news?" }
            player("I think I have found the entrance to the temple. It looks like one of the dig crews discovered it. They were killed by some strange shadows though, so the other mourners don't know about it yet.")
            npc("This isn't good, it will only be a matter of time before they discover the temple.")
            player("So what do we do?")
            npc("I did some research while you were gone. Apparently, the temple was built with safeguards to prevent all but Seren's chosen from entering.")
            npc("If there are shadows roaming outside the temple, it means those safeguards have long since decayed. I believe we can still restore them though.")
            player("How?")
            npc("The temple guards an ancient altar, one with powers over life and death. I suspect this altar is why Lord Iorwerth is so keen to access the temple.")
            player("You think he means to use it to summon the Dark Lord?")
            npc("Indeed. Now, the altar is also key to the safeguards on the temple. We will need to use it to restore them.")
            npc("First, I need you to return to the temple and find the crystal that is powering the safeguards. As they are no long working, I expect the crystal will be black in colour.")
            npc("Bring me a sample of this crystal. We will then determine our next steps.")
            exec { player, _ ->
                MourningsEndPartII.setStage(player, SAMPLE)
                loadLabel(player, if (inInventory(player, BLACKENED_CRYSTAL)) "show" else "go_find")
            }
        label("go_find")
            player("So go to the temple, find a black crystal and bring you a sample of it. Got it. I'll be back soon.")

        label("sample")
            npcNamed { "$it, do you have that sample yet?" }
            exec { player, _ -> loadLabel(player, if (inInventory(player, BLACKENED_CRYSTAL)) "show" else "not_yet") }
        label("not_yet")
            player("Not yet.")
            npc("Don't take too long. Remember, you need to search the temple for a blackened crystal. Once you find it, bring a sample of it back here.")

        label("show")
            player("Is this it?")
            item(Item(BLACKENED_CRYSTAL), "You show the blackened crystal to Arianwyn.")
            npc("Yes! Good work.")
            player("Thanks, I found it on the top floor of the temple.")
            npc("Well done, with this sample, a good crystal chanter should be able to make a replacement. Just a second, I will summon Eluned.")
            exec { player, npc -> summonEluned(player, npc) }
            npc("Thank you for responding to my summons Eluned.")
            npc(ELUNED_NPC, "Any time Arianwyn, how can I help?")
            npcNamed { "$it here has an old crystal sample, we need you to make a replacement for it." }
            npc(ELUNED_NPC, "Alright, hand it here and I shall take a look.")
            item(Item(BLACKENED_CRYSTAL), "You hand Eluned the blackened crystal.")
            npc(ELUNED_NPC, "Now, let me see... Hmm... Ah, there we go.")
            exec { player, _ ->
                if (removeItem(player, BLACKENED_CRYSTAL)) {
                    addItemOrDrop(player, NEW_CRYSTAL)
                    MourningsEndPartII.setStage(player, ELUNED)
                }
            }
            item(Item(NEW_CRYSTAL), "Eluned gives you a newly formed crystal.")
            player("Thanks.")
            npc(ELUNED_NPC, "No problem, Arianwyn will tell you what you should do with it. Now I had better get going, see you round.")
            goto("explain")

        label("another")
            // a lost crystal: Arianwyn has another (the quest helper's note on the item)
            exec { player, _ -> addItemOrDrop(player, NEW_CRYSTAL) }
            item(Item(NEW_CRYSTAL), "Arianwyn gives you another newly formed crystal.")
            goto("explain")

        label("explain")
            player("I have the new crystal, now what am I meant to do with it?")
            npc("You will need to first take the newly formed crystal to the end of the temple and place it on the altar there. This will imbue the crystal with the power it needs to safeguard the temple.")
            player("This is starting to sound hard.")
            npc("It should be quite simple. Once you have powered up the newly formed crystal, you will need to return to the blackened crystal and place the new shard with others. This should restore the safeguards.")
            player("And that's it?")
            npc("Yes, that is all.")
            exec { player, _ -> MourningsEndPartII.setStage(player, TEMPLE) }
            player("Right then, I'll get to it.")

        label("finish")
            player("Good news Arianwyn, I've repaired the safeguards on the Temple of Light.")
            npcNamed { "This is good news indeed, $it. That should stop anyone from entering for another thousand years." }
            player("Erm... not quite. It seems some dwarves have managed to tunnel through to the back of the temple.")
            npc("Some dwarves?")
            player("Yes. They've set up an outpost in the Underground Pass.")
            npc("This is interesting news. I will send an envoy down to speak with them. We must ensure all access into the temple is secure.")
            npc("Even still, I can't see Lord Iorwerth discovering this tunnel any time soon. For now, he should have no way to summon the Dark Lord.")
            player("So what happens next?")
            npc("This isn't the end by any means. The Iorwerth forces are still at large and we are not strong enough to stop them. However, with the temple secure, the main threat has been dealt with.")
            npc("I will let you know if there are any further developments. For now though, your work is done.")
            npc("I can't offer much of a reward I'm afraid. However, I did have Eluned make this for you. It should allow you to bypass the defences on the temple.")
            exec { player, _ -> finishQuest(player, Quests.MOURNINGS_END_PART_II) }

        label("after")
            exec { player, _ -> if (!hasAnItem(player, TRINKET).exists()) loadLabel(player, "trinket") }
            npc("I will let you know if there are any further developments. For now though, your work is done.")
        label("trinket")
            // the 2009 wiki: "If you lose it, you can obtain another one from Arianwyn"
            exec { player, _ -> addItemOrDrop(player, TRINKET) }
            item(Item(TRINKET), "Arianwyn hands you another crystal trinket.")
    }

    /** Eluned appears beside Arianwyn for the length of the conversation. */
    private fun summonEluned(player: Player, arianwyn: NPC) {
        val at = Location.create(arianwyn.location.x + 1, arianwyn.location.y - 1, 0)
        val eluned = NPC.create(ELUNED_NPC, at)
        eluned.isWalks = false
        eluned.init()
        eluned.graphics(Graphics(110, 100))   // the elves' teleport sparkle
        eluned.face(player)
        GameWorld.Pulser.submit(object : Pulse(50) {
            override fun pulse(): Boolean { eluned.clear(); return true }
        })
    }
}

class EssylltTempleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, when (mep2(player)) { STARTED -> "key"; HAS_KEY -> "again"; else -> "after" }) }

        label("key")
            player("Do you have the key to the excavation site yet?")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "full") }
            npc("The guard has finally returned. Seems it took him so long because he had ten times more cut than we needed.")
            player("That's useful. I'm always losing keys.")
            npc("Well I have plenty now.")
            player("So... You mentioned a task you had for me, something to do with the mines?")
            npc("That's right. One of our dig teams has gone missing while searching for the temple. I need you to find out what happened to them.")
            player("Sounds easy enough.")
            npc("You say that now but the beasts in the mines are deadly, you'll have to be very careful in there.")
            player("I'll be on my guard.")
            npc("Good, you will need this.")
            exec { player, _ -> addItemOrDrop(player, NEW_KEY); MourningsEndPartII.setStage(player, HAS_KEY) }
            item(Item(NEW_KEY), "Essyllt hands you a newly cut key.")
            player("Thanks, I'll get to work.")
            npc("Good luck in there.")
        label("full")
            npc("Try freeing up some space in your inventory, then we can talk about keys.")

        label("again")
            npc("Any news yet on our missing dig team?")
            player("Not yet.")
            exec { player, _ -> if (!hasAnItem(player, NEW_KEY).exists()) loadLabel(player, "lost") }
        label("lost")
            player("I've lost the key to the mine.")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "lost_full") }
            npc("Have a new one then, if you lose it help yourself to one from my desk.")
            exec { player, _ -> addItemOrDrop(player, NEW_KEY) }
            item(Item(NEW_KEY), "Essyllt hands you a newly cut key.")
        label("lost_full")
            npc("Free up some inventory space and get another one from my desk.")

        label("after")
            npc("Any news yet on our missing dig team?")
            player("No, I have looked everywhere but I can't see any sign of them.")
            npc("This is not good news. Did you find anything else down there?")
            player("Nothing other than the beasts you spoke of.")
            npc("I must ask you to return to the search. Do let me know if you see anything elven-made down there as well. Any clues to the location of the temple will be very helpful.")
            player("I'll let you know as soon as I find something.")
            npc("Good, keep at it.")
            exec { player, _ -> if (!hasAnItem(player, NEW_KEY).exists()) loadLabel(player, "lost") }
    }
}

/** Thorgel's fifty things. */
object ThorgelList {
    val FIXED = intArrayOf(534, 1759, 2349, 1139, 1927, 1887, 1985, 1755, 2142, 1944, 4164, 307, 1779, 1635, 2347, 1349, 4820, 1267, 1993, 1971,
        946, 1061, 1059, 301, 1523, 1597, 1733, 1521, 2313, 960, 1933, 3138, 5438, 7936, 1951, 954, 2518, 1735, 964, 952, 1941, 1734, 590, 235,
        227, 1005, 239)
    val TICKETS = intArrayOf(1464, 2996, 4067)      // archery, agility arena, castle wars
    val BOOKS = intArrayOf(4707, 2886, 6073)        // crumbling tome, battered book, Prifddinas' history
    val KEYS = intArrayOf(1591, 1590, 2409)         // jail key, dusty key, door key
    private const val PICK = "/save:mep2:list-pick"
    private const val GOT = "/save:mep2:list-got"

    /** Writes a new list: which ticket, book and key is random each time. */
    fun write(player: Player) {
        setAttribute(player, PICK, RandomFunction.random(3) + 3 * RandomFunction.random(3) + 9 * RandomFunction.random(3))
        setAttribute(player, GOT, "0")
        setVarbit(player, VB_LIST, 1, true)
    }

    fun ticket(player: Player) = TICKETS[getAttribute(player, PICK, 0) % 3]
    fun book(player: Player) = BOOKS[getAttribute(player, PICK, 0) / 3 % 3]
    fun key(player: Player) = KEYS[getAttribute(player, PICK, 0) / 9 % 3]
    fun items(player: Player): IntArray = FIXED + intArrayOf(ticket(player), book(player), key(player))

    fun remaining(player: Player): List<Int> {
        val got = getAttribute(player, GOT, "0").toLong()
        return items(player).filterIndexed { i, _ -> got and (1L shl i) == 0L }
    }

    /** Hands over every listed thing the player carries; true when the list is complete. */
    fun take(player: Player): Boolean {
        var got = getAttribute(player, GOT, "0").toLong()
        for ((i, id) in items(player).withIndex()) {
            if (got and (1L shl i) == 0L && removeItem(player, id)) got = got or (1L shl i)
        }
        setAttribute(player, GOT, got.toString())
        return remaining(player).isEmpty()
    }
}

class ThorgelDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getVarbit(player, VB_LIST) == 0) (if (getAttribute(player, "/save:mep2:met-thorgel", false)) "relist" else "meet") else "items") }

        label("meet")
            npc("'Ere... How'd you get in 'ere?")
            player("Funny, I was just going to ask you the same thing.")
            npc("Well I asked first.")
            player("Well I battled my way through hordes of shadows, whilst trying to solve a huge maze that I had to bounce a light beam around. Now your turn.")
            npc("I came in through this hole in the back.")
            player("You mean there's an easy way?")
            npc("Not easy as such. A few of the boys and me set up an outpost at the other end of the tunnel, at the bottom of a huge cavern. The only way to get there is through caves riddled with traps.")
            player("Hang on, this sounds familiar. Is the name of one of your companions Klank?")
            npc("Yes, how did you know that?")
            player("He's a friend of mine, he made me a great pair of gauntlets.")
            npcNamed { "Wait... You must be $it!" }
            player("That's right. How did you know that?")
            npc("Klank told me about you, told me how you got rid of that Iban fellow. As it's you, I'll make you an offer, I'll trade you a Death Talisman. You'll need it if you want to access this altar.")
            exec { player, _ ->
                setAttribute(player, "/save:mep2:met-thorgel", true)
                loadLabel(player, if (inInventory(player, DEATH_TALISMAN)) "have_one" else "want_one")
            }
        label("have_one")
            player("Thanks, but I have one.")
            npc("Well if you wanna 'nother, just come back and I'll tell you what I need.")
        label("want_one")
            player("Great... Wait, what for?")
            npc("I just need a few things, here I'll make you a list.")
            exec { player, _ -> ThorgelList.write(player); addItemOrDrop(player, ITEM_LIST) }
            item(Item(ITEM_LIST), "The Dwarf writes on a scrap of paper and hands it to you.")
            player("Right I'd better get started, see you soon.")

        label("relist")
            // "if you wanna 'nother, just come back and I'll tell you what I need"
            npc("I just need a few things, here I'll make you a list.")
            exec { player, _ -> ThorgelList.write(player); addItemOrDrop(player, ITEM_LIST) }
            item(Item(ITEM_LIST), "The Dwarf writes on a scrap of paper and hands it to you.")

        label("items")
            npc("Hi again, how're you doing with those items we need?")
            options(
                DialogueOption("some", "I've got some of them with me."),
                DialogueOption("copy", "Do you have another copy of the list?"),
                DialogueOption("why", "What do you need all this stuff for?"),
                DialogueOption("looking", "No, I'd better get looking for them.")
            )
        label("some")
            npc("Great, can I take everything I need?")
            options(
                DialogueOption("sure", "Yeah sure."),
                DialogueOption("rather_not", "I'd rather you didn't.")
            )
        label("sure")
            exec { player, _ -> loadLabel(player, if (ThorgelList.take(player)) "all" else "updated") }
        label("updated")
            npc("Thanks, I've updated your list for you.")
        label("all")
            exec { player, _ ->
                setVarbit(player, VB_LIST, 0, true)
                removeAll(player, ITEM_LIST)
                addItemOrDrop(player, DEATH_TALISMAN)
            }
            npc("Great, thank you so much for getting all that for us! Here take this Death Talisman as a reward. Anytime you want another one of those Talismans come see me and I'll sort you out with another list.")
        label("rather_not")
        label("copy")
            exec { player, _ ->
                loadLabel(player, when {
                    hasAnItem(player, ITEM_LIST).exists() -> "copy_has"
                    freeSlots(player) == 0 -> "copy_full"
                    else -> "copy_give"
                })
            }
        label("copy_has")
            npc("You already have the list! Just bring them to me and I'll take them off your hands.")
        label("copy_give")
            exec { player, _ -> addItem(player, ITEM_LIST) }
            npc("Try not to lose it this time, we need everything on it! Just bring them to me and I'll take them off your hands.")
        label("copy_full")
            npc("Looks like you're carrying enough stuff at the moment.")
        label("why")
            npc("Oh well, we don't get many deliveries down here, so it's supplies mostly...")
            options(
                DialogueOption("ticket", "What about the Agility arena ticket?") { p, _ -> ThorgelList.ticket(p) == 2996 },
                DialogueOption("ticket", "What about the Archery ticket?") { p, _ -> ThorgelList.ticket(p) == 1464 },
                DialogueOption("ticket", "What about the Castle wars ticket?") { p, _ -> ThorgelList.ticket(p) == 4067 },
                DialogueOption("book", "So why do you want the Crumbling tome?") { p, _ -> ThorgelList.book(p) == 4707 },
                DialogueOption("book", "So why do you want the Battered book?") { p, _ -> ThorgelList.book(p) == 2886 },
                DialogueOption("book", "So why do you want Prifddinas' history?") { p, _ -> ThorgelList.book(p) == 6073 },
                DialogueOption("key", "How do you explain the Dusty key?") { p, _ -> ThorgelList.key(p) == 1590 },
                DialogueOption("key", "How do you explain the Jail key?") { p, _ -> ThorgelList.key(p) == 1591 },
                DialogueOption("key", "How do you explain the Door key?") { p, _ -> ThorgelList.key(p) == 2409 },
                DialogueOption("supplies", "Yeah right, all of those are just 'supplies'.")
            )
        label("ticket")
            npc("Well you see.. Umm... We don't really get much chance to.. Er.. Go out or anything... And we'd like some of the prizes some day...")
            player("So why didn't you ask for the prizes then?")
            npc("Oh no, that'd just be sad.")
        label("book")
            npc("Oh just some light reading, it's nice to catch up on current events occasionally.")
            player("Current events? But it's... Oh never mind.")
        label("key")
            npc("Ah... Um... I'm not sure how that got on the list... Can we have it anyway?")
            player("Right, why do I get the feeling I shouldn't?")
            npc("Pretty please with a Blood Talisman on top?!")
            player("A Blood Talisman?!")
            npc("Oops! I meant 'Death Talisman'!")
        label("supplies")
        label("looking")
    }
}

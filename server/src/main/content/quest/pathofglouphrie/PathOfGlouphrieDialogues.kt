package content.quest.pathofglouphrie

import content.data.Quests
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_HAD_CHIME
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_ROOTS
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_TOLD_GOLRIE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ATTR_TORTOISE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.CHIME
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.COMPLETE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.COORDINATES
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.CREATURE_DEAD
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.ENTER_SEWER
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.FIND_OUTLET
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.KILL_CREATURE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.MACHINE_ON
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.MIND_MELD
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.RESCUED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.SEE_GIANNE
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.SENSED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STARTED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.STOREROOM
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.TREE_HEALED
import content.quest.pathofglouphrie.PathOfGlouphrie.Companion.USE_CHIME
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of The Path of Glouphrie, word for word from the transcripts (OSRS's, with the 2007 lines where
 * OSRS rewrote them). The owners of the shared NPCs (King Bolren, Golrie, Hazelmere, the spirit tree) call [answer]
 * first with one `// academy:` line; Gianne jnr. and Longramble are registered in PathOfGlouphrieListeners.
 */
object PathOfGlouphrieDialogues {
    const val INCOMITATUS = 6321
    const val LONGRAMBLE = 6318
    const val GIANNE_JNR = 4572

    /** King Bolren: true when this quest had something to say. */
    fun bolren(player: Player, npc: NPC): Boolean {
        val st = PathOfGlouphrie.stage(player)
        if (st == 0 && !hasRequirement(player)) return false
        DialogueLabeller.open(player, BolrenDialogue(), npc)
        return true
    }

    private fun hasRequirement(player: Player) =
        core.game.node.entity.player.link.quest.QuestRepository.getQuests()[Quests.THE_PATH_OF_GLOUPHRIE]?.hasRequirements(player) == true

    /** Golrie in his cell: from the start of this quest on. */
    fun golrie(player: Player, npc: NPC): Boolean {
        if (PathOfGlouphrie.stage(player) < STARTED) return false
        DialogueLabeller.open(player, GolrieDialogue(), npc)
        return true
    }

    /** Hazelmere at his tower, from the mind meld to the end and after. */
    fun hazelmere(player: Player, npc: NPC): Boolean {
        val st = PathOfGlouphrie.stage(player)
        if (st < MIND_MELD) return false
        DialogueLabeller.open(player, HazelmereDialogue(), npc)
        return true
    }

    /** The sick spirit tree: the quest talks until the tree has thanked the player for its cure. */
    fun tree(player: Player): Boolean {
        val st = PathOfGlouphrie.stage(player)
        if (PathOfGlouphrie.complete(player)) return false
        if (st >= ENTER_SEWER) return false
        if (st < FIND_OUTLET) {
            sendDialogue(player, "It's a tree. It doesn't look very well, or talkative.")
            return true
        }
        openDialogue(player, IncomitatusDialogue(), NPC(INCOMITATUS))
        return true
    }
}

class BolrenDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val st = PathOfGlouphrie.stage(player)
            loadLabel(player, when {
                PathOfGlouphrie.complete(player) -> "after"
                st == 0 -> "start"
                st < STOREROOM -> "caves"
                st < MACHINE_ON -> "working"
                st < CREATURE_DEAD -> "kill"
                st == CREATURE_DEAD -> "longramble"
                st < FIND_OUTLET -> "any_luck"
                else -> "arposandra"
            })
        }

        label("start")
            player("Hello again, Bolren.")
            npc(ChatAnim.HAPPY, "Hello there. It's good to see you again.")
            player("I see you have a new pet.")
            npc(ChatAnim.HAPPY, "Ah, you've met Dumpling.")
            player(ChatAnim.ASKING, "Dumpling? I suppose it looks a little bit like a dumpling...")
            player("An evil six-legged dumpling!")
            npc("Hey! Dumpling isn't evil. She has cute ears and a little bobbly tail!")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start The Path of Glouphrie quest?"
            )
        label("yes")
            exec { player, _ -> startQuest(player, Quests.THE_PATH_OF_GLOUPHRIE) }
            player("Look at it! It's clearly evil. It has six legs!")
            player("And those eyes... those black, black eyes... If you stare into them, you can see into its black soul!")
            player("Ahem, anyway, that's not how I know this creature is evil. I've seen one before, and I'm afraid I have some bad news.")
            npc(ChatAnim.ASKING, "What are you on about?")
            player("I came across some creatures like Dumpling at the Gnome Stronghold. They're evil things created using dark magic.")
            player("If this is anything like the situation at the Gnome Stronghold, then Dumpling was sent by Glouphrie to wheedle itself into your affections and spy on you.")
            npc("You can't be serious!")
            player("I'm afraid so. The creature is shrouded by illusion magic to make it look like a cute pet, but in reality it's this horrible... black spiky thing.")
            player("It's watching you all the time, sending details of all your secret dealings back to Glouphrie.")
            npc("You've been listening to too many gnomish children's stories! Glouphrie hasn't been seen since before I was King. He's almost certainly long-dead by now.")
            player("Well, what if I were to prove it to you? I unmasked the creatures at the Gnome Stronghold using a machine created by Oaknock the Engineer. Maybe I could do it again.")
            npc("It's going to need to be very solid proof for me to just cast Dumpling aside. She's become my constant companion!")
            player("Oh it will be solid. I just need an anti-illusion device... I don't suppose you have one of those around here?")
            npc(ChatAnim.ASKING, "I don't think so. What does one look like?")
            player("A big machine made out of wood and crystal.")
            npc("Crystal? As in elven crystal? I haven't seen any elven crystal around here since...")
            player(ChatAnim.ASKING, "Since?")
            npc(ChatAnim.HAPPY, "Since Yewnock came to visit!")
            player(ChatAnim.ASKING, "Yewnock?")
            npc("Oaknock's son, of course! He visited a long time ago, before I was even King. I remember he brought all sorts of strange things with him, including some elven crystals!")
            player("So perhaps there's a device nearby. When he was here, where did Yewnock spend a lot of his time?")
            npc("He did a lot of work down in the caves. I think he liked how nice and quiet it was down there.")
            player("It sounds like I need to pay Golrie a visit. I'll be back soon.")
        label("no")
            player("Well... if you're sure.")

        label("caves")
            player("Hello again, Bolren.")
            npc(ChatAnim.ASKING, "Did you have a look down in the caves?")
            player("Not yet. I'll head down there now and see if Golrie can give me a hand.")

        label("working")
            player("Hello again, Bolren.")
            npc(ChatAnim.ASKING, "Did you have a look down in the caves?")
            player("I'm still working on it. I'll let you know once I've made some progress.")

        label("kill")
            npc(ChatAnim.SAD, "Well, it sadly seems you were right. Please get rid of the nasty creature. Then we can talk.")
            player("Of course.")
            exec { player, _ -> PathOfGlouphrieListeners.spawnEvilCreature(player) }

        label("longramble")
            npc("Thank you for dealing with that... thing. I apologise for not believing you before.")
            player("It's not a problem.")
            npc("While I am glad the matter has been sorted, I must admit that this situation has me quite concerned. You said that there were many of these creatures posted all around the Gnome Stronghold?")
            player("That's right. There were six.")
            npc(ChatAnim.ASKING, "Why did Glouphrie send so many there, but only one here?")
            player("Maybe he thought it was more important to spy on the Gnome Stronghold and Narnode.")
            npc("That's outrageous! The Gnome Stronghold is not six times more important than our village here! He should have sent at least four watchers, maybe five!")
            player(ChatAnim.ASKING, "So you want more evil watchers?")
            npc("Well, yes. I mean no, of course not. Still, Glouphrie has a lot to answer for! If I ever get my hands on him I'll... er... I'll give him a good talking to!")
            player("Right... Well, maybe we should start by trying to find him.")
            npc("Yes, of course! Still, that won't be an easy feat. It is said that after Glouphrie was driven out of our lands, he founded the hidden city of Arposandra. To find him, we must first find Arposandra!")
            player("And nobody knows where Arposandra is. Not a great start.")
            npc("Indeed. Many a gnome has tried and failed to find the city. Some, like Longramble, are still out there searching for it.")
            player(ChatAnim.ASKING, "Longramble?")
            npc("Yes, one of my citizens. Longramble is a bit of an explorer. He's been out there searching for Arposandra for some time.")
            player(ChatAnim.ASKING, "Did he offer any suggestion of where he thought it might be?")
            npc("He said that he was sure Arposandra was somewhere between here and the edge of the world.")
            player("Okay... that doesn't really help.")
            npc("No, I suppose not. Still, if you want to find Arposandra, finding Longramble might not be a bad place to start.")
            player(ChatAnim.ASKING, "But how would I find him?")
            npc("I'm not sure, but I bet Aluft Gianne jnr. could help. His restaurant can supposedly deliver food to any gnome, no matter where they are.")
            player("Sounds like the best option then. We just have to hope Longramble didn't end up finding the edge of the world and falling off.")
            npc("You'll find Aluft Gianne jnr. in his restaurant at the Grand Tree. Good luck!")
            exec { player, _ -> PathOfGlouphrie.setStage(player, SEE_GIANNE) }
            npc("Oh, and if you find Glouphrie, tell him... tell him... I'm very angry with him!")

        label("any_luck")
            npc(ChatAnim.ASKING, "Hello there. Any luck finding Longramble?")
            player("Not yet.")
            npc("I'm sure Aluft Gianne jnr. can help. You'll find him in his restaurant at the Grand Tree. Good luck!")
            player("Thanks.")

        label("arposandra")
            npc(ChatAnim.ASKING, "Hello there. How goes the quest for Arposandra?")
            player("I think it's going well. I found Longramble, and he was able to point me in the right direction.")
            npc(ChatAnim.HAPPY, "Glad to hear it.")

        label("after")
            npc(ChatAnim.ASKING, "Hello there. Any luck in the quest for Arposandra?")
            player("Sort of. I think I've worked out where Arposandra is, but my attempt to enter didn't go well. There seems to be quite an extensive set of defences.")
            npc("Ah, that is a problem. I wish I could offer more help, but the Khazard Army already poses a major threat to us. We can't afford to split ourselves fighting two different enemies.")
            player(ChatAnim.ASKING, "So we do nothing?")
            npc("For now, I'm afraid so. Glouphrie is a foe that must be dealt with one day, but that day is not today.")
    }
}

class GolrieDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val st = PathOfGlouphrie.stage(player)
            loadLabel(player, when {
                PathOfGlouphrie.complete(player) -> "after"
                st < STOREROOM -> "first"
                st < MACHINE_ON -> "again"
                !getAttribute(player, ATTR_TOLD_GOLRIE, false) -> "found"
                else -> "question"
            })
        }

        label("first")
            player("Hello, Golrie. How's it going?")
            npc("Better now I'm on the right side of these bars.")
            options(
                DialogueOption("device", "I need your help with a device."),
                DialogueOption("leave", "I'll leave you to it.")
            )
        label("device")
            npc(ChatAnim.ASKING, "A device?")
            player("That's right. One made using elven crystal.")
            npc("Ah, well I've got plenty of elven stuff. It's all lying around here somewhere.")
            player(ChatAnim.ASKING, "Why do you have so much? Are you some sort of collector?")
            npc("Not me, my grandfather. At least, he used to be. I'm not sure whether he's still alive or not. He hasn't sent me any souvenirs for a while now.")
            player(ChatAnim.ASKING, "Souvenirs?")
            npc("That's right. He was a funny gnome, old gramps. He got into a bit of... trouble a while back and couldn't really stick around. He ended up travelling the world collecting elven artefacts after that.")
            npc("It used to be a monthly occurence. A terrorbird would turn up with a big parcel and I'd throw it in with the other stuff in the storeroom. It's a bit of a mess now in there.")
            player(ChatAnim.ASKING, "Storeroom? Could I take a look?")
            npc("Oh, certainly. I should really sort through all of his things at some point. There's probably some quite cool stuff in there.")
            exec { player, _ -> PathOfGlouphrie.setStage(player, STOREROOM) }
            npc("Have a look in the other chamber and you'll find a small tunnel into the storeroom.")
            player("Thanks.")
        label("leave")

        label("again")
            player("Hello, Golrie. How's it going?")
            npc("Better now I'm on the right side of these bars.")
            options(
                DialogueOption("device_again", "I need your help with a device."),
                DialogueOption("leave", "I'll leave you to it.")
            )
        label("device_again")
            npc("Did you check the storeroom? You can get to it through the small tunnel in the other chamber.")
            player("I'll take a look. Thanks.")

        label("found")
            player("Hello, Golrie. How's it going?")
            npc("Better now I'm on the right side of these bars.")
            options(
                DialogueOption("found_device", "I managed to find that device."),
                DialogueOption("leave", "I'll leave you to it.")
            )
        label("found_device")
            npc(ChatAnim.HAPPY, "Wonderful! Though you know, I don't think you ever actually mentioned what the device does.")
            player("It counteracts illusion magic in the surrounding area. This one should cover the whole of the Tree Gnome Village. It might be useful for someone to remember that in case it's needed again.")
            exec { player, _ -> setAttribute(player, ATTR_TOLD_GOLRIE, true) }
            npc("Oh, well I'll be sure to keep that in mind.")
            goto("storeroom_options")

        label("question")
            player("Hello, Golrie. How's it going?")
            npc("Better now I'm on the right side of these bars.")
            options(
                DialogueOption("storeroom_options", "I have a question about your storeroom."),
                DialogueOption("leave", "I'll leave you to it.")
            )

        label("storeroom_options")
            options(
                DialogueOption("diary", "I found Bolrie's diary. Do you know anything about it?"),
                DialogueOption("bowl", "Where did that crystal bowl come from?"),
                DialogueOption("warped", "Do you know any elven magic that might cleanse warped things?",
                    optionIf = { player, _ -> PathOfGlouphrie.stage(player) in FIND_OUTLET until TREE_HEALED }),
                DialogueOption("go", "I'd better get going.")
            )
        label("diary")
            npc("Of course! Bolrie is my grandfather... assuming he's still alive, at least.")
            player("Bolrie... Golrie... I should have guessed. You seem to like giving your children similar names, just to be confusing.")
            npc("Certainly, in our family that's true. King Bolren is also Bolrie's younger brother, in case you didn't know.")
            player(ChatAnim.ASKING, "So that means you're King Bolren's grand-nephew, right?")
            npc("That's right.")
            player(ChatAnim.ASKING, "Does that mean that you're in line for the throne?")
            npc("Gnomes don't have a hereditary monarchy. We have a democratic monarchy. We vote for our kings.")
            player(ChatAnim.ASKING, "Oh, that's unusual. So you've never thought about being the King?")
            npc("That might be fun. I wouldn't want to be like gramps though. He liked wars a bit too much. I do sometimes discuss the Khazard War with the hobgobbos, but they don't have a particularly sharp political sense.")
            npc("Personally, I don't think we should fight his troops head- on. We're smarter than that. We should come up with some ingenious method of defeating Khazard, like they did at the Battle of Atarisundri!")
            player("You're very well informed for a gnome in a cave. Most gnomes I've talked to have forgotten most of their own history.")
            npc("Gnomes don't tend to dwell on the past, but I suppose I'm not a typical gnome. I get lots of time to think and read in here.")
            player(ChatAnim.ASKING, "So have you heard from Bolrie recently?")
            npc("No, the parcels stopped arriving a few years ago. I guess he's either found what he was looking for, or has died in the attempt.")
            player(ChatAnim.ASKING, "What was he looking for?")
            npc("I'm not sure. He was definitely obsessed with finding out as much as he could about elven magic. He also seemed to have a bit of a grudge against Glouphrie.")
            player("Maybe he's looking for Glouphrie.")
            npc("Who knows, eh? Who knows?")
            goto("storeroom_options")
        label("bowl")
            npc("A huge battle tortoise arrived a while back carrying a crate with it in. Sent by gramps, of course. It looks pretty, doesn't it? Would probably look great with some plants in it.")
            player("I don't think it's meant to be used as a plant pot.")
            npc(ChatAnim.ASKING, "Well, what's it for then?")
            player("It's a singing bowl. You can use it to shape elven crystal.")
            npc(ChatAnim.HAPPY, "Ohh... How exciting!")
            goto("storeroom_options")
        label("warped")
            npc("Not specifically. But I do know that elven magic works using sound. Elven singing is, quite literally, enchanting.")
            player("Oh yes, of course - the crystal singing bowl works that way. So, if I want to cleanse something, I need to bring something that's elven and might make a sound. Hmmm...")
            goto("storeroom_options")
        label("go")
            npc("See you later.")

        label("after")
            player("Hey Golrie! How are you doing?")
            manual { player, npc -> sendNPCDialogue(player, npc.id, "Hey, ${player.username.replaceFirstChar { it.uppercase() }}! Nice of you to come down for a natter. I'm busy sorting the stuff into alpha-numeri-chronological order. Anything I can do for you?"); null }
            options(
                DialogueOption("leave", "I'll be okay, thanks.")
            )
    }
}

/** Aluft Gianne jnr.'s quest options; his restaurant job stays his own dialogue ([GIANNE_JNR] plugin). */
class GianneJnrDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (PathOfGlouphrie.stage(player) >= COORDINATES) "again" else "first") }

        label("first")
            options(
                DialogueOption("order", "I'm ready to take an order now...", skipPlayer = true),
                DialogueOption("gnome", "I need your help finding a certain gnome.")
            )
        label("gnome")
            npc("Hmm, that's sensitive information you know. Who is this gnome?")
            player("I'm looking for Longramble, the explorer.")
            npc("Ah, well, that might be different. I have a long-standing order for Longramble. Problem is, no one has been able to reach him.")
            player(ChatAnim.ASKING, "So you know where he is?")
            npc(ChatAnim.HAPPY, "Oh yes! I have his coordinates, but I can't find them on my Doogle Maps. Two degrees, seven minutes south. Three degrees, seven minutes west.")
            exec { player, _ -> PathOfGlouphrie.setStage(player, COORDINATES) }
            player(ChatAnim.ASKING, "Doogle Maps?")
            npc("Of course! My maps are all on dried doogle leaves.")
            player("Right, I guess I'd better get hunting. Sounds like I'll be needing a sextant, watch and chart.")
            npc("Oh, if you do find Longramble, I'd appreciate it if you could deliver his order to him. He's requested some tasty tangled toad's legs.")

        label("again")
            options(
                DialogueOption("order", "I'm ready to take an order now...", skipPlayer = true),
                DialogueOption("remind", "Could you remind me of Longramble's coordinates?")
            )
        label("remind")
            npc("Two degrees, seven minutes south. Three degrees, seven minutes west.")
            player("Right, I guess I'd better get hunting. Sounds like I'll be needing a sextant, watch and chart.")
            npc("If you do find Longramble, I'd appreciate it if you could deliver his order to him. He's requested some tasty tangled toad's legs.")

        label("order")
            open(player!!, PathOfGlouphrieDialogues.GIANNE_JNR, npc!!)
    }
}

class LongrambleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            if (removeItem(player, Items.TANGLED_TOADS_LEGS_2187)) {
                addItemOrDrop(player, Items.MINT_CAKE_9475)
                loadLabel(player, "legs")
                return@exec
            }
            loadLabel(player, route(player))
        }

        label("legs")
            item(core.game.node.item.Item(Items.TANGLED_TOADS_LEGS_2187), "You hand over the tangled toads' legs to the very grateful-looking gnome. He stuffs them straight into his mouth and hands you a mint cake in return.")
            exec { player, _ -> loadLabel(player, route(player)) }

        label("intro")
            player(ChatAnim.ASKING, "Mr Longramble, I presume?")
            npc("...")
            player(ChatAnim.ASKING, "Trouble speaking? You're not one of those gnomes like Hazelmere that only speaks in ancient gnomish, are you?")
            npc("No... It's just... It's been so long! All this time with only myself for company!")
            exec { player, _ -> loadLabel(player, "intro_name") }
        label("intro_name")
            manual { player, _ -> sendPlayerDialogue(player, "Well, it looks like you have some new company now. I'm ${player.username.replaceFirstChar { it.uppercase() }}, and I've been looking for you."); null }
            npc(ChatAnim.ASKING, "Why?")
            player("I'm hoping you've found something that I'm also looking for.")
            npc("Do you mean the edge of the world? It's been my life's ambition to find it and be the first gnome to stare over its edge.")
            player(ChatAnim.ASKING, "Edge? Are you sure there's an edge? I've heard it goes on forever.")
            npc("Everything has an edge. Eventually I'll find it. I'll keep heading westwards until I get there.")
            player("If the world is spherical though, you'll never find the edge.")
            npc("Spherical? Don't be silly! The world is clearly flat. If it was ball-shaped, we'd all roll off the side. Silly human.")
            player("Maybe the world is round, but there's some magical force that makes us stick to the ground.")
            npc("Now you're just making fun of me. I don't think you realise the gravity of the situation!")
            player("Right... Anyway, that's not why I'm here. I thought you were looking for the hidden city of Arposandra?")
            npc("That is true, but I'm only doing that as a detour from my journey to the edge of the world. I figured it would be on the way.")
            player(ChatAnim.ASKING, "And have you had any luck?")
            npc("I think so. There's a waste outlet nearby that I believe may be coming from the city of Arposandra!")
            player(ChatAnim.ASKING, "What makes you think that?")
            npc("Well, have a look for yourself. There's a huge swamp of nasty goo out west that definitely isn't natural. It's coming from that outlet.")
            player("That doesn't mean it's coming from Arposandra though.")
            npc("Indeed, but there is one other thing. The outlet appears to be patrolled by a creature that suggests gnomish involvement... A giant tortoise!")
            player("Okay, that sounds a lot more promising.")
            npc("Exactly! The thing is, there seems to be something wrong with it. It seems... unwell.")
            player(ChatAnim.ASKING, "In what way?")
            npc("It has some large tentacles growing from underneath its shell.")
            player("Tentacles? That's more than unwell, that's... warped!")
            npc("Well, whatever you call it, it's not normal. Maybe it's an illness caused by Glouphrie's magic.")
            player("Hmm, I'd better have a look myself.")
            exec { player, _ -> if (PathOfGlouphrie.stage(player) >= COORDINATES) PathOfGlouphrie.setStage(player, FIND_OUTLET) }
            npc("Go for it. The outlet isn't hard to find. It's just to the west.")

        label("outlet")
            player("Hello again. Where did you say that outlet was?")
            npc("It's just to the west of here. Shouldn't be too hard to find.")

        label("tortoise")
            exec { player, _ -> removeAttribute(player, ATTR_TORTOISE) }
            player("Hmm, I see what you mean about that tortoise. I can't harm it. They are not unwell at all, they are super-tortoises!")
            npc("Well, they must have some sort of weakness.")
            player("But what? The creatures seem strangely warped; maybe something that would purify them would work?")
            player("I'll have to think about it.")

        label("roots")
            exec { player, _ -> removeAttribute(player, ATTR_ROOTS) }
            player("I can't get through these roots. Any idea how I might be able to do that?")
            npc("Hmm. What kind of roots are they? Maybe that would help you get to the root of the problem.")
            player("They look like some sort of tree root.")
            npc(ChatAnim.HAPPY, "Trees are not really my area of expertise; maybe you should talk to one. Haha!")
            player("Actually, that's not as silly an idea as it sounds.")

        label("sick_tree")
            player("You know there's quite an ill-looking spirit tree over there, right?")
            npc("Oh yes, I forgot about that. Poor thing isn't looking great, but I'm not sure what can be done. Trees aren't really my area of expertise.")
            player("Hmm...")

        label("healed")
            npc(ChatAnim.ASKING, "Hello there. Any luck with that outlet?")
            player("I ended up getting a bit side-tracked thanks to that spirit tree over there. Where did you say the outlet was?")
            npc("It's just to the west of here. Shouldn't be too hard to find.")

        label("after")
            npc(ChatAnim.ASKING, "Hello there. How goes the hunt for Arposandra?")
            player("I think I've found an entrance to the city, but it's too well defended. There's all these traps, and some talking terrorbird guards!")
            npc("Talking terrorbirds? There must be some strange magic being practised in there. What do you plan to do?")
            player("I don't know. I think I've hit a dead end for now.")
            npc("That's a shame. Still, you've made a big discovery. It will be quite the tale to tell... assuming anyone believes a story about talking terrorbirds, that is.")
    }

    private fun route(player: Player): String {
        val st = PathOfGlouphrie.stage(player)
        return when {
            PathOfGlouphrie.complete(player) -> "after"
            st < FIND_OUTLET -> "intro"
            st >= TREE_HEALED -> "healed"
            st >= MIND_MELD -> "sick_tree"
            getAttribute(player, ATTR_ROOTS, false) -> "roots"
            getAttribute(player, ATTR_TORTOISE, false) -> "tortoise"
            else -> "outlet"
        }
    }
}

/** Incomitatus, with Hazelmere joining through the mind meld. */
class IncomitatusDialogue : DialogueLabeller() {
    private val HAZEL = NPCs.HAZELMERE_669

    override fun addConversation() {
        exec { player, _ ->
            val st = PathOfGlouphrie.stage(player)
            loadLabel(player, when {
                st == FIND_OUTLET -> "meld"
                st < TREE_HEALED -> "again"
                else -> "thanks"
            })
        }

        label("meld")
            player(ChatAnim.ASKING, "Er... hello... Was that you calling me?")
            npc("The tree whisperer has come to my aid. Thank Guthix.")
            player(ChatAnim.ASKING, "Do you have a name?")
            npc("You may call me Incomitatus, for I am alone and friendless. You are not a small person of Guthix. How do you speak with me?")
            player("Er... I don't know. Can't anyone just speak to you?")
            npc("Only those who have opened their minds to the spirits of the earth can talk with spirit trees. You surely must have been trained by a great friend to us, as this is a gift not easily come by.")
            player("Well, it's true that I have spoken to the odd tree in the past...")
            player("Oh, wait a minute, this reminds me of something. Hazelmere did something like this to me a while ago. You know, talking using the mind.")
            npc("The one you call Hazelmere... he is a friend of trees. He would be able to help me.")
            player(ChatAnim.ASKING, "Maybe I could help in some way. What exactly is wrong with you?")
            npc(ChatAnim.SAD, "I have lost my connection to the Anima Mundi. The earth has corrupted my roots and they find only black ichor. My xylem and phloem are tainted. I am alone.")
            player("Hmm... I'm sure there's a way to fix this. What would Hazelmere do?")
            exec { player, _ -> PathOfGlouphrie.setStage(player, MIND_MELD) }
            npc(ChatAnim.NEUTRAL, HAZEL, "What? What do you want? You shouldn't disturb me like that. I was deep in contemplation. Looking into the future is not something you can do on a whim, you know!")
            player(ChatAnim.ASKING, "Hazelmere?")
            npc(ChatAnim.NEUTRAL, HAZEL, "Yes of course! You did call for me, didn't you? And what did I tell you about flapping your lips during a mind meld? Use your brain!")
            player("Right, sorry.")
            npc(ChatAnim.NEUTRAL, HAZEL, "Now, this had best be important. I was in the middle of a dream, a vision of the future. There was something I was meant to see...")
            player("It's good to hear you're still as grumpy as always.")
            npc(ChatAnim.NEUTRAL, HAZEL, "Hmph! How did you manage to perform a mind meld from so far away anyway? Such skills are far beyond a human. Unless...")
            npc(ChatAnim.NEUTRAL, HAZEL, "Of course, a spirit tree. I sense this one to be rather unwell. What happened?")
            player("I was hoping you could tell me.")
            npc(ChatAnim.NEUTRAL, HAZEL, "Alright, let me try to sense the problem.")
            exec { player, _ -> PathOfGlouphrieCutscenes.senseTree(player) }
            player(ChatAnim.ASKING, "What's going on?")
            player(ChatAnim.ASKING, "Hazelmere?")
            player("Help me!")
            exec { player, _ -> openOverlay(player, Components.FADE_FROM_BLACK_170); PathOfGlouphrie.setStage(player, SENSED) }
            npc(ChatAnim.NEUTRAL, HAZEL, "Right, all done. Ah, and it seems you haven't suffered any permanent damage. That's fortunate.")
            player("Fortunate? You didn't warn me of any risk before giving me that nightmare!")
            npc(ChatAnim.NEUTRAL, HAZEL, "You have a strong spirit. I assumed you'd be alright. And, after all, it's the spirit tree that really matters. You'll only live for a handful of decades. The tree should live for centuries.")
            player("I'm not sure I approve of your low regard for my welfare.")
            npc(ChatAnim.NEUTRAL, HAZEL, "The welfare of the tree is our concern right now. Something has poisoned the soil, blocking the tree's connection with the Anima Mundi. This is worrying in itself.")
            player(ChatAnim.ASKING, "Why is that?")
            npc(ChatAnim.NEUTRAL, HAZEL, "Well, no ordinary poison could do this. Only by separating the Anima Mundi from its source...")
            player("I'm sorry, you're confusing me.")
            npc(ChatAnim.NEUTRAL, HAZEL, "I forget I'm dealing with a human. I'll spell it out nice and clearly for you. The Anima Mundi is created by all natural things. It is their soul, and a sort of natural energy.")
            npc(ChatAnim.NEUTRAL, HAZEL, "It is powerful and dangerous, and only by the balance of Guthix does it remain in check. Creatures live, creatures die. The balance is maintained.")
            player(ChatAnim.ASKING, "So how has this caused Incomitatus to become ill?")
            npc(ChatAnim.NEUTRAL, HAZEL, "Powerful magics could be used to separate the Anima Mundi from its source. This would produce a great deal of power, power that could be used in an unbridled way.")
            npc(ChatAnim.NEUTRAL, HAZEL, "However, doing so would unbalance the whole pattern of life. The ichor in the soil appears to be the unnatural waste product of such tinkerings.")
            player("There is a huge evil-smelling swamp of tar just to the west of here. Is that related?")
            npc(ChatAnim.NEUTRAL, HAZEL, "Most likely, but to make enough of this ichor to create a swamp would take an enormous amount of work and would create a dizzying amount of energy.")
            npc(ChatAnim.NEUTRAL, HAZEL, "It would be an abomination, to plunder the earth in such a massive way. Who would need to do this?")
            player(ChatAnim.ASKING, "Glouphrie?")
            npc(ChatAnim.NEUTRAL, HAZEL, "Hmph, maybe. Anyway, our immediate problem is to help our spirit brethren.")
            player(ChatAnim.ASKING, "Is there some sort of antidote I could give to the tree?")
            npc(ChatAnim.NEUTRAL, HAZEL, "If you had been paying attention, you'd remember that I said this is no normal poison. Some sort of spiritual cleansing will be needed in order to return the spirit tree's connection to the Anima Mundi.")
            npc(ChatAnim.NEUTRAL, HAZEL, "I do not have the power to do this kind of thing. This will require the magic of Seren and her elves. A pure note, created by elven crystal, would have a purifying effect on anything nearby.")
            exec { player, _ ->
                PathOfGlouphrie.setStage(player, USE_CHIME)
                loadLabel(player, if (inInventory(player, CHIME)) "carrying" else "encountered")
            }
        label("carrying")
            npc(ChatAnim.NEUTRAL, HAZEL, "Luckily, you seem to already be carrying the answer.")
            player(ChatAnim.ASKING, "How do you know what I'm carrying?")
            player("Oh, mind meld. Of course.")
            npc(ChatAnim.NEUTRAL, HAZEL, "Use your crystal chime to try and cleanse the tree. Let us hope this works.")
            player("Right, I'll give it a go.")
        label("encountered")
            npc(ChatAnim.NEUTRAL, HAZEL, "Luckily, it seems you already encountered the answer below the Tree Gnome Village.")
            player(ChatAnim.ASKING, "How do you know what I've encountered?")
            player("Oh, mind meld. Of course.")
            npc(ChatAnim.NEUTRAL, HAZEL, "Bring a crystal chime here and use it to try and cleanse the tree.")
            player("Right, I'll be back soon.")

        label("again")
            npc(ChatAnim.NEUTRAL, HAZEL, "I sense that you haven't yet managed to cleanse the tree? What is holding you up?")
            player(ChatAnim.ASKING, "How am I meant to do it?")
            exec { player, _ ->
                if (PathOfGlouphrie.stage(player) < USE_CHIME) PathOfGlouphrie.setStage(player, USE_CHIME)
                loadLabel(player, if (inInventory(player, CHIME)) "use_it" else "fetch")
            }
        label("fetch")
            npc(ChatAnim.NEUTRAL, HAZEL, "You'll need to go and fetch a crystal chime.")
            player("Right, I'll be back soon.")
        label("use_it")
            npc(ChatAnim.NEUTRAL, HAZEL, "Just use your crystal chime.")
            player("Right, I'll give it a go.")

        label("thanks")
            npc("Thank you, tree whisperer. My brethren tell me that, in the past, you have had to travel back to our paternal tree before choosing your destination; however, your deeds have enhanced your attunement to the anima mundi and")
            npc("there is no more need for this. You may now travel freely between all of my brethren.")
            exec { player, _ -> PathOfGlouphrie.setStage(player, ENTER_SEWER) }
    }
}

/** Hazelmere at his tower: the meld's reminder, his autumn, the rescue's end, and after the quest. */
class HazelmereDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val st = PathOfGlouphrie.stage(player)
            loadLabel(player, when {
                PathOfGlouphrie.complete(player) -> "after"
                st >= RESCUED -> "rescue"
                st >= TREE_HEALED -> "autumn"
                else -> "back_there"
            })
        }

        label("back_there")
            line("You feel very strange - as if Hazelmere has started poking around in your head.")
            npc("What are you doing here? That spirit tree needs our help. Get back there!")

        label("autumn")
            line("The mage starts to speak but all you hear is:")
            npc("Blah. Blah, blah, blah, blah... blah!")
            line("You feel very strange, as if Hazelmere has started poking around in your head.")
            npc("Oh, hello. You did a good thing helping the tree. It was right of you to think of me. Despite being a human, perhaps you can be a true spirit tree mage. I feel as if my autumn is ending, and only winter remains.")
            player("What? Don't be so negative. You're a survivor. You've lived this long.")
            npc("Maybe, but I've been having visions of the future. I sense that Guthix has decided that my work on Gielinor is almost done. I may have one last hurrah, you never know.")
            player("Visions? You can't trust visions.")
            npc("Maybe not.")

        label("rescue")
            player("Phew, that was a close one! Thanks for saving me.")
            npc("Consider it a thank you for helping that spirit tree. You have shown a great empathy towards the Anima Mundi. Despite being a human, perhaps you could one day be a true spirit tree mage.")
            player(ChatAnim.ASKING, "Hang on... you're properly talking to me, without using a mind meld. I thought you only spoke ancient gnomish?")
            npc("Bah! I've always been able to speak your uncivilised tongue.")
            npc("Normally I wouldn't lower myself to these rudimentary words, but given your recent near-death experience, I felt you would not have the energy for a mind meld.")
            player(ChatAnim.ASKING, "That's unusually kind for you. Not going soft, are you?")
            npc("Perhaps, but it seems I would be wise to ensure your safety. The future is not a place for old wizards like me.")
            npc("My autumn is ending, and only winter remains. Soon, it will fall to individuals like you to protect the Anima Mundi.")
            player(ChatAnim.ASKING, "What are you on about?")
            npc("The Anima Mundi granted me a glimpse into the future. I had one final choice to make, and I made it by saving you. We now walk a path that we cannot stray from, so listen closely...")
            npc("Skilled brothers, numbering eight, will assemble to fight the Mahjarrat deceiver, and they will be heading northwards to confront him.")
            npc("The time after this is... clouded to me, but I see you clearly, dressed in the evil garb of the darkest night.")
            npc("However, while you may dress in the colours of evil, you will not follow that path. You will remain true to Guthix.")
            npc("Of the eight, only two shall return. One represents the path of the slayer and one the path of the warrior.")
            npc("Things might have been different, but I have made my choice, and it is up to you to prove that I made the right one.")
            player("Sounds like you have been having some bad dreams, or you've been reading some terrible stories.")
            npc("Dreams often reveal truths masked by the light of day, but I know the truth of what I have seen in my bones. I have seen my end.")
            player("But you can't die! You're a mighty wizard!")
            npc("All I know is what the trees tell me. It will soon be time for me to pass the guardianship of the spirit trees to someone else. Maybe that person is you.")
            player("Guardianship of the spirit trees? I wouldn't even know where to begin with that!")
            npc("I have faith that you will learn what you need. Anyway, enough moping about the future. You should be on your way.")
            player(ChatAnim.ASKING, "But what about Glouphrie?")
            npc("Considering you nearly died trying to find him, I suggest you leave that problem for another day. Preferably after a better way has been found into Arposandra.")
            npc("Now, I'm sure you have more important matters to attend to than chatting to a cranky old gnome. Take these and be on your way.")
            exec { player, _ -> if (!PathOfGlouphrie.complete(player)) finishQuest(player, Quests.THE_PATH_OF_GLOUPHRIE) }

        label("after")
            line("You feel very strange - as if Hazelmere has started poking around in your head.")
            player("Hello, Hazelmere.")
            npc("You're back. Come to disturb me, have you?")
            player("Ah, good old Hazelmere. Glad to see you're back to your grumpy self.")
            npc("Do you actually want something from me, or are you simply making my life a misery again?")
            player("I just wanted to have a chat. You know, just check how you're doing.")
            npc("Well I'm fine, thank you. Now leave me in peace.")
    }
}

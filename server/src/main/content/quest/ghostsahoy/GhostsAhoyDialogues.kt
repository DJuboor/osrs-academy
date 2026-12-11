package content.quest.ghostsahoy

import content.data.Quests
import content.quest.ghostsahoy.GhostsAhoy.Companion.BOOK
import content.quest.ghostsahoy.GhostsAhoy.Companion.ROBES
import content.quest.ghostsahoy.GhostsAhoy.Companion.MANUAL
import content.quest.ghostsahoy.GhostsAhoy.Companion.PETITION
import content.quest.ghostsahoy.GhostsAhoy.Companion.ECTO_TOKEN
import content.quest.ghostsahoy.GhostsAhoy.Companion.ghostspeak
import content.quest.ghostsahoy.GhostsAhoy.Companion.has
import content.quest.ghostsahoy.GhostsAhoy.Companion.stage
import content.quest.ghostsahoy.GhostsAhoy.Companion.vb
import content.quest.ghostsahoy.GhostsAhoy.Companion.setVb
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.quest.ghostsahoy.GhostsAhoy as G

/*
 * Talk-to dialogues of Ghosts Ahoy. Every line is the OSRS transcript's, word for word
 * (archive/online/osrs/transcripts-quests/Transcript_Ghosts Ahoy.wikitext), except the few the transcript does not
 * have, each marked "not in the transcript" where it is written: the crone's replacement model ship, the Dragontooth
 * captain's way back, and the line for an account short of the quest's requirements.
 */

/** A ghost heard without an amulet of ghostspeak. */
private fun DialogueLabeller.woooo() {
    label("woooo")
        npc("Woooo wooo wooooo woooo")
        line("You cannot understand the ghost.")
}

private fun name(p: Player?) = p?.username?.replace('_', ' ')?.split(' ')?.joinToString(" ") { it.replaceFirstChar(Char::uppercase) } ?: ""

class VelorinaGhostsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                !ghostspeak(player) -> "woooo"
                s == 0 -> "start"
                s == G.STARTED -> "not_yet"
                s == G.NECRO_REFUSED -> "after_necro"
                s == G.FIND_CRONE -> "woman"
                s == G.ENCHANTED && inEquipment(player, G.ENCHANTED_AMULET) -> "enchanted"
                s in G.GATHER..G.ENCHANTED -> "items"
                s == G.COMMANDED -> "finish"
                else -> "post"
            })
        }
        woooo()
        label("start")
            npc("Take pity on me, please - eternity stretches out before me and I am helpless in its grasp.")
            options(
                DialogueOption("matter", "Why, what is the matter?"),
                DialogueOption("scared", "Sorry, I'm scared of ghosts.", "Leave me alone - I'm scared of ghosts!!!"),
            )
        label("scared")
        label("matter")
            npc("Oh, I'm sorry - I was just wailing out loud. I didn't mean to scare you.")
            player("No, that's okay - it takes more than a ghost to scare me. What is wrong?")
            npc("Do you know the history of our town?")
            options(
                DialogueOption("know", "Yes, I do. It is a very sad story."),
                DialogueOption("tell", "No - could you tell me?"),
            )
        label("know")
            npc("Would you help us obtain our release into the next world?")
            goto("ask")
        label("tell")
            npc("Do you know why ghosts exist?")
            player("A ghost is a soul left in limbo, unable to pass over to the next world; they might have something left to do in this world that torments them, or they might just have died in a state of confusion.")
            npc("Yes, that is normally the case. But here in Port Phasmatys, we of this town once chose freely to become ghosts!")
            player("Why on earth would you do such a thing?")
            npc("It is a long story. Many years ago, this was a thriving port, a trading centre to the eastern lands of Gielinor. We became rich on the profits made from the traders that came across the eastern seas.")
            npc("We were very happy... until Lord Drakan noticed us.")
            npc("He sent unholy creatures to demand that a blood-tithe be paid to the Lord Vampyre, as is required from all in the domain of Morytania. We had no choice but to agree to his demands.")
            npc("As the years went by, our numbers dwindled and many spoke of abandoning the town for safer lands. Then, Necrovarus came to us.")
            npc("He came from the eastern lands, but of more than that, little is known. Some say he was once a mage, some say a priest. Either way, he was in possession of knowledge totally unknown to even the most learned among us.")
            npc("Necrovarus told us that he had been brought by a vision he'd had of an underground source of power. He inspired us to delve beneath the town, promising us the power to repel the vampyres.")
            npc("Deep underneath Phasmatys, we found a pool of green slime that Necrovarus called ectoplasm. He showed us how to build the Ectofuntus, which would turn the ectoplasm into the power he had promised us.")
            npc("Indeed, this Ectopower did repel the vampyres; they would not enter Phasmatys once the Ectofuntus began working. But little did we know that we had exchanged one evil for yet another - Ectopower.")
            npc("Little by little, we began to lose any desire for food or water, and our desire for the Ectopower grew until it dominated our thoughts entirely. Our bodies shrivelled and, one by one, we died.")
            npc("The Ectofuntus and the power it emanates keeps us here as ghosts - some, like myself, content to remain in this world; some becoming tortured souls who we do not allow to pass our gates.")
            npc("We would be able to pass over into the next world but Necrovarus has used his power to create a psychic barrier, preventing us.")
            npc("We must remain here for all eternity, even unto the very end of the world.")
            player("That's a very sad story.")
            npc("Would you help us obtain our release into the next world?")
            goto("ask")
        label("ask")
            options(
                DialogueOption("yes", "Yes.", "Yes, of course I will. Tell me what you want me to do."),
                DialogueOption("no", "No.", "I'm sorry, but it isn't really my problem."),
                title = "Start the Ghosts Ahoy quest?",
            )
        label("yes")
            exec { player, _ -> if (!player.questRepository.getQuest(Quests.GHOSTS_AHOY).hasRequirements(player)) loadLabel(player, "lacking") }
            npc("Oh, thank you!")
            exec { player, _ -> if (stage(player) == 0) startQuest(player, Quests.GHOSTS_AHOY) }
            npc("Necrovarus will not listen to those of us who are already dead. He might rethink his position if someone with a mortal soul pleaded our cause.")
            npc("If he declines, there may yet be another way.")
        label("lacking")
            // not in the transcript: the quest's requirements, said where the 2009 game would refuse to start it
            line("You need to have completed Priest in Peril and The Restless Ghost, and have level 25 Agility and level 20 Cooking, before you can help.")
        label("no")
            npc("No, you're right - it's our own fault. If you do change your mind though, please come back and help us. We will be here ... forever.")
        label("not_yet")
            npc("I sense that you have not yet spoken to Necrovarus.")
            player("No, I was just getting to that.")
            npc("Well, I suppose we do have all the time in the world...")
        label("after_necro")
            player("I'm sorry, but Necrovarus will not let you go.")
            npc("I feared as much. His spirit is a thing of fire and wrath.")
            player("You spoke of another way.")
            npc("It is only a small chance. During the building of the Ectofuntus one of Necrovarus's disciples spoke out against him. It is such a long time ago I cannot remember her name, although I knew her as a friend.")
            npc("She fled before the Ectofuntus took control over us, but being a disciple of Necrovarus she would have been privy to many of his darkest secrets. She may know of a way to aid us without Necrovarus.")
            exec { player, _ -> G.setStage(player, G.FIND_CRONE) }
            goto("woman")
        label("woman")
            options(
                DialogueOption("where", "Do you know where this woman can be found?"),
                DialogueOption("dead", "If it was such a long time ago, won't she be dead already?"),
            )
        label("where")
            npc("I have a vision of a small wooden shack, the land it was built on the unholy soil of Morytania. I sense the sea is very close, and that there are looms castles to the west and the east.")
        label("dead")
            npc("She was a friend of mine. Had she died, I would have felt her spirit pass over to the next world, though I may not follow.")
        label("items")
            options(
                DialogueOption("book", "Do you know where I can find the Book of Haricanto?"),
                DialogueOption("robes", "Do you know where I can find the Robes of Necrovarus?"),
                DialogueOption("translate", "I need something to translate the Book of Haricanto."),
            )
        label("book")
            npc("Nobody knows what has happened to the Book. It was stolen when our port was raided by pirates many years ago, and never seen since.")
        label("robes")
            npc("I imagine they are still worn by his mortal body, which now lies in a coffin inside the Temple.")
        label("translate")
            npc("I don't really know. You could try asking some of the traders from the East - they might be able to help you.")
        label("enchanted")
            npc("How is it going?")
            player("I have had the Amulet of Ghostspeak enchanted, which I shall use to command Necrovarus to set you free.")
            npc("Oh, kind adventurer - you are the answer to all our prayers!")
        label("finish")
            npc("You don't need to tell me ${name(player)} - I sensed the removal of Necrovarus's psychic barrier!")
            player("Only happy to help out.")
            npc("Here, take this as a thank you for the service that you have given us.")
            exec { player, _ -> addItemOrDrop(player, Items.ECTOPHIAL_4251) }
            item(Item(Items.ECTOPHIAL_4251), "Velorina gives you a vial of bright green ectoplasm.")
            npc("This is an Ectophial. If you ever want to come back to Port Phasmatys, empty this on the floor beneath your feet, and you will be instantly teleported to the temple - the source of its power.")
            npc("Remember that once the Ectophial has been used you need to refill it from the Ectofuntus.")
            exec { player, _ -> if (stage(player) < G.COMPLETE) finishQuest(player, Quests.GHOSTS_AHOY) }
        label("post")
            options(
                DialogueOption("pass", "I thought you were going to pass over to the next world."),
                DialogueOption("another", "Can I have another Ectophial?"),
            )
        label("pass")
            npc("All in good time, ${name(player)}. We stand forever in your debt, and will certainly put in a good word for you when we pass over.")
        label("another")
            exec { player, _ -> if (!has(player, Items.ECTOPHIAL_4251) && !has(player, Items.ECTOPHIAL_4252)) loadLabel(player, "give") }
            npc("Really? You've already got an Ectophial.")
            options(
                DialogueOption("give", "I know, but can I have another one anyway?"),
                DialogueOption("forget", "Have I? Okay, forget it."),
            )
        label("forget")
        label("give")
            npc("Of course you can, you have helped us more than we could ever have hoped.")
            exec { player, _ -> addItemOrDrop(player, Items.ECTOPHIAL_4252) }
            item(Item(Items.ECTOPHIAL_4252), "Velorina gives you a vial.")
    }
}

class NecrovarusGhostsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val sig = vb(player, G.VB_SIGNATURES)
            val keyed = has(player, G.BONE_KEY) || vb(player, G.VB_DOOR) == 1 || has(player, ROBES) || vb(player, G.VB_GIVEN_ROBES) == 1
            loadLabel(player, when {
                !ghostspeak(player) -> "woooo"
                s == G.STARTED -> "first"
                s < G.GATHER -> "again"
                s == G.ENCHANTED && inEquipment(player, G.ENCHANTED_AMULET) -> "command"
                s >= G.COMMANDED -> "post"
                s > G.GATHER -> "matters_not"
                sig >= G.SIGNATURES_SHOWN -> if (keyed) "matters_not" else "never"
                inInventory(player, PETITION) && sig >= G.SIGNATURES_FULL -> "present"
                inInventory(player, PETITION) -> "activist"
                else -> "again"
            })
        }
        woooo()
        label("first")
            player("I must speak with you on behalf of Velorina.")
            npc("You dare to speak that name in this place?????")
            player("She wants to pass-")
            npc("Silence!! Or I will incinerate the flesh from your bones!!!")
            player("But she-")
            npc("Get out of my sight!! Or I promise you that you will regret your insolence for the rest of eternity!!!")
            exec { player, _ -> G.setStage(player, G.NECRO_REFUSED) }
        label("again")
            player("Please, listen to me-")
            npc("No - listen to me. Go from this place and do not return, or I will remove your head.")
        label("activist")
            player("I must let you know, Necrovarus, that I am collecting signatures from the citizens of Port Phasmatys.")
            npc("Oh, I do admire an activist. Do let me know when you're finished, and I'll give it my fullest consideration.")
        label("present")
            player("Necrovarus, I am presenting you with a petition form that has been signed by 10 citizens of Port Phasmatys.")
            npc("A petition you say? Continue, mortal.")
            player("It says that the citizens of Port Phasmatys should have the right to choose whether they pass over into the next world or not, and not have this decided by the powers that be on their behalf.")
            npc("I see.")
            player("So you will let them pass over if they wish?")
            npc("Oh yes.")
            player("Really?")
            npc("NO!!!!! Get out of my sight before I burn every ounce of flesh from your bones!!!!!")
            exec { player, _ ->
                if (removeItem(player, PETITION)) addItemOrDrop(player, Items.ASHES_592)
                setVb(player, G.VB_SIGNATURES, G.SIGNATURES_SHOWN)
            }
            line("The petition form turns to ashes in your hand.")
            goto("drop_key")
        label("never")
            player("So, have you changed your mind yet?")
            npc("NEVER!!!!!")
            npc("WHICH IS A VERY LONG TIME!!!!!!")
            goto("drop_key")
        label("drop_key")
            exec { player, npc -> GhostsAhoyListeners.dropBoneKey(player, npc) }
            line("In his rage, Necrovarus drops a key on the floor.")
        label("matters_not")
            player("It matters not that you ignore your citizens' wishes, Necrovarus. Wheels have been set in motion, wheels that will set them free.")
            npc("I have almost completely lost patience with you, mortal. Another word, and every threat I have uttered will be made real for you.")
        label("command")
            npc("You dare to face me again - you must be truly insane!!!!")
            player("No, Necrovarus, I am not insane. With this enchanted amulet of ghostspeak I have the power to command you to do my will!")
            options(
                DialogueOption("let", "Let any ghost who so wishes pass on into the next world."),
                DialogueOption("joke", "Tell me a joke."),
                DialogueOption("chicken", "Do a chicken impression."),
                title = "What do you want to command Necrovarus to do?",
            )
        label("let")
            exec { player, npc -> GhostsAhoyListeners.amuletBeam(player, npc) }
            item(Item(G.ENCHANTED_AMULET), "A beam of intense green light radiates out from the amulet of ghostspeak, enveloping Necrovarus in its power. His eyes become softer, and appear to stare into nothingness.")
            npc("I - will - let ...")
            player("Carry on...")
            npc(" ... any ... ")
            player("Yes?")
            npc("... ghost who so wishes ... ")
            player("I think we're almost getting there...")
            npc("... pass into the next world.")
            exec { player, _ -> G.setStage(player, G.COMMANDED) }
        label("joke")
            exec { player, npc -> GhostsAhoyListeners.amuletBeam(player, npc) }
            item(Item(G.ENCHANTED_AMULET), "A beam of intense green light radiates out from the amulet of ghostspeak, enveloping Necrovarus in its power. His eyes become softer, and appear to stare into nothingness.")
            npc("Knock knock")
            player("Who's there?")
            npc("Egbert.")
            player("Egbert who?")
            npc("Egbert no bacon.")
            item(Item(G.ENCHANTED_AMULET), "Luckily the amulet of ghostspeak does not seem to have fully discharged.")
        label("chicken")
            exec { player, npc -> GhostsAhoyListeners.amuletBeam(player, npc) }
            item(Item(G.ENCHANTED_AMULET), "A beam of intense green light radiates out from the amulet of ghostspeak, enveloping Necrovarus in its power. His eyes become softer, and appear to stare into nothingness.")
            npc("Cluck cluck squuuaaaakkkk cluck cluck")
            npc("I think I've laid an egg...")
            item(Item(G.ENCHANTED_AMULET), "Luckily the amulet of ghostspeak does not seem to have fully discharged.")
        label("post")
            player("Told you I'd defeat you, Necrovarus. My advice to you is to pass over to the next world yourself with everybody else.")
            npc("I should fry you for what you have done...")
            player("Quiet, evil priest!! If you try anything I will command you again, but this time it will be to throw yourself into the Endless Void for the rest of eternity.")
            npc("Please no! I will do whatever you say!!")
    }
}

class OldCroneDialogue : DialogueLabeller() {
    /** "Remind me" asks about the amulet again and adds the line about translating. */
    private var reminding = false

    private fun nextGift(player: Player): String = when {
        inInventory(player, BOOK) && vb(player, G.VB_GIVEN_BOOK) == 0 -> "give_book"
        inInventory(player, MANUAL) && vb(player, G.VB_GIVEN_MANUAL) == 0 -> "give_manual"
        inInventory(player, ROBES) && vb(player, G.VB_GIVEN_ROBES) == 0 -> "give_robes"
        vb(player, G.VB_GIVEN_BOOK) == 1 && vb(player, G.VB_GIVEN_MANUAL) == 1 && vb(player, G.VB_GIVEN_ROBES) == 1 -> "all"
        else -> "menu"
    }

    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s < G.FIND_CRONE -> "memory"
                s == G.FIND_CRONE -> "tea"
                s == G.GATHER -> nextGift(player)
                s == G.NEED_AMULET -> if (G.carriesAmulet(player)) "enchant" else "lost_amulet"
                s == G.ENCHANTED -> when {
                    has(player, G.ENCHANTED_AMULET) -> "did_it"
                    G.carriesAmulet(player) -> "enchant"
                    else -> "lost_amulet"
                }
                else -> "worked"
            })
        }
        label("memory")
            npc("I don't remember; I am so old and my memory goes back only so far...")
        label("tea")
            player("Were you once a disciple of Necrovarus in the Temple of Phasmatys, old woman?")
            npc("I don't remember; I am so old and my memory goes back only so far...")
            player("Is there anything that can help to refresh your memory?")
            npc("Yes, I would love a nice hot cup of nettle tea.")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, Items.CUP_OF_TEA_4246) -> "milky"
                    inInventory(player, Items.CUP_OF_TEA_4245) -> "no_milk"
                    inInventory(player, Items.NETTLE_TEA_4239) || inInventory(player, Items.NETTLE_TEA_4240) -> "bowl"
                    else -> "nettles"
                })
            }
        label("bowl")
            player("Here's some tea for you, like you asked.")
            npc("Yes, but it's not in my special cup! I only ever drink from my special cup!!")
            player("I see. Can I have this special cup, then?")
            exec { player, _ ->
                if (!inInventory(player, Items.PORCELAIN_CUP_4244)) addItemOrDrop(player, Items.PORCELAIN_CUP_4244)
                setVb(player, G.VB_TEA, 1)
            }
            item(Item(Items.PORCELAIN_CUP_4244), "The old crone gives you her special cup.")
        label("nettles")
            player("Do you know where I can find nettles around here?")
            npc("I believe they grow wild in the Haunted Forest.")
        label("no_milk")
            player("Here's a lovely cup of tea for you, in your own special cup.")
            npc("Oh no, it hasn't got milk in it. I only drink tea with milk, I'm afraid.")
        label("milky")
            player("Here's a lovely cup of milky tea for you, in your own special cup.")
            exec { player, _ -> removeItem(player, Items.CUP_OF_TEA_4246) }
            line("As the old woman drinks the cup of milky tea, enlightenment glows from within her eyes.")
            npc("Ah, that's better. Now, let me see... Yes, I was once a disciple of Necrovarus.")
            player("I have come from Velorina. She needs your help.")
            npc("Velorina? That name sounds familiar...")
            npc("Yes, Velorina was once a very good friend! It has been many years since we spoke last. How is she?")
            player("She's a ghost, I'm afraid.")
            npc("They are all dead, then. Even Velorina. I should have done something to stop what was happening, instead of running away.")
            player("She and many others want to pass on into the next world, but Necrovarus will not let them. Do you know of any way to help them?")
            npc("There might be one way...")
            exec { player, _ -> G.setStage(player, G.GATHER) }
            goto("amulet_q")
        label("amulet_q")
            npc("Do you have such a thing as a ghostspeak amulet?")
            exec { player, _ ->
                loadLabel(player, when {
                    anyInEquipment(player, G.AMULET, G.ENCHANTED_AMULET) -> "wearing"
                    inInventory(player, G.AMULET) -> "bag"
                    else -> "none"
                })
            }
        label("wearing")
            player("Yes, I'm wearing one right now.")
            npc("Well, that's a stroke of luck.")
            goto("enchantment")
        label("bag")
            player("Yes, I'm carrying one in my bag.")
            npc("Well, that's a stroke of luck.")
            goto("enchantment")
        label("none")
            player("No I don't, I'm afraid.")
            npc("Well, you'll need to find one.")
            goto("enchantment")
        label("enchantment")
            npc("There is an enchantment that I can perform on such an amulet that will give it the power of command over ghosts. It will work only once, but it will enable you to command Necrovarus to let the ghosts pass on.")
            player("What do you need to perform the enchantment?")
            npc("Necrovarus had a magical robe for which he must have no more use. Only these robes hold the power needed to perform the enchantment.")
            npc("All his rituals came from a book written by an ancient sorcerer from the East called Haricanto. Bring me this strange book.")
            exec { player, _ -> if (!reminding) loadLabel(player, "menu") }
            npc("I cannot read the strange letters of the eastern lands. I will need something to help me translate the book.")
            exec { player, _ -> reminding = false; loadLabel(player, "menu") }
        label("menu")
            options(
                DialogueOption("son", "You are doing so much for me - is there anything I can do for you?", optionIf = { p, _ -> vb(p, G.VB_BOAT) == 0 }),
                DialogueOption("lost_boat", "I am afraid I have lost the boat you gave to me.",
                    optionIf = { p, _ -> vb(p, G.VB_BOAT) == 1 && !has(p, G.MODEL_SHIP) && !has(p, G.REPAIRED_SHIP) }),
                DialogueOption("not_found", "I am afraid I have not found your son yet.", optionIf = { p, _ -> vb(p, G.VB_BOAT) == 1 }),
                DialogueOption("found", "Good news! I have found your son!", optionIf = { p, _ -> vb(p, G.VB_BOAT) >= 2 }),
                DialogueOption("remind", "Remind me - what can I do about Necrovarus?"),
                DialogueOption("what", "What did you want me to get for you?"),
                DialogueOption("search", "I'll go and search for those items you wanted.", "I'll go and search for those items you need."),
            )
        label("search")
        label("son")
            npc("I have lived here on my own for many years, but not always. When I left Port Phasmatys, I took my son with me. He grew up to be a fine boy, always in love with the sea.")
            npc("He was about twelve years old when he ran away with some pirates to be a cabin boy. I never saw him again.")
            player("That's the second saddest story I have heard today.")
            npc("If you ever see him, please give him this...and tell him that his mother still loves him.")
            exec { player, _ -> addItemOrDrop(player, G.MODEL_SHIP); setVb(player, G.VB_BOAT, 1) }
            item(Item(G.MODEL_SHIP), "The old woman gives you a toy boat.")
            player("Was this his boat?")
            npc("Yes, he made it himself. It is a model of the very ship in which he sailed away. The paint has peeled off and it has lost its flag, but I could never throw it away.")
            player("If I find him, I will pass it on.")
        label("lost_boat")
            // not in the transcript: the quest helper names the option; her answer is written for it
            npc("Lost it? Oh dear. Then take this one - he made two, you know, and this was the other.")
            exec { player, _ -> addItemOrDrop(player, G.MODEL_SHIP); setAttribute(player, G.ATTR_MODEL, "white,white,white") }
            item(Item(G.MODEL_SHIP), "The old woman gives you a toy boat.")
        label("not_found")
            npc("I never expected that you would find him - although if you do, please let me know.")
            goto("menu")
        label("found")
            npc("Goodness! Where is he?")
            player("He lives on a shipwreck to the east of here. He remembers you and wishes you well.")
            npc("Oh thank you!! I will travel to see him as soon as I am able!!")
        label("remind")
            exec { _, _ -> reminding = true }
            goto("amulet_q")
        label("what")
            npc("Necrovarus had a magical robe for which he must have no more use. Only these robes hold the power needed to perform the enchantment.")
            npc("All his rituals came from a book written by an ancient sorcerer from the East called Haricanto. Bring me this strange book.")
            npc("I cannot read the strange letters of the eastern lands. I will need something to help me translate the book.")
        label("give_book")
            player("I have something for you.")
            exec { player, _ -> if (removeItem(player, BOOK)) setVb(player, G.VB_GIVEN_BOOK, 1) }
            npc("The Book of Haricanto! I have no idea how you came by this, but well done!!")
            exec { player, _ -> loadLabel(player, nextGift(player)) }
        label("give_manual")
            player("I have something for you.")
            exec { player, _ -> if (removeItem(player, MANUAL)) setVb(player, G.VB_GIVEN_MANUAL, 1) }
            npc("A translation manual - yes, this should do the job.")
            exec { player, _ -> loadLabel(player, nextGift(player)) }
        label("give_robes")
            player("I have something for you.")
            exec { player, _ -> if (removeItem(player, ROBES)) setVb(player, G.VB_GIVEN_ROBES, 1) }
            npc("Good - the robes of Necrovarus.")
            exec { player, _ -> loadLabel(player, nextGift(player)) }
        label("all")
            npc("Wonderful; that's everything I need.")
            exec { player, _ ->
                G.setStage(player, G.NEED_AMULET)
                loadLabel(player, if (G.carriesAmulet(player)) "enchant" else "lost_amulet")
            }
        label("enchant")
            npc("I will now perform the ritual of enchantment.")
            exec { player, npc -> GhostsAhoyListeners.enchant(player, npc) }
            item(Item(G.ENCHANTED_AMULET), "The ghostspeak amulet emits a green glow from its gem.")
        label("lost_amulet")
            player("I seem to have lost my ghostspeak amulet.")
            npc("Oh dear, that's unfortunate. You'll have to go and find another one, then.")
        label("did_it")
            npc("Did it work?")
            player("Actually, I haven't tried it yet.")
        label("worked")
            player("Good news - the enchantment worked!")
            npc("So Necrovarus has let the ghosts go free.... You have achieved many wonderful things, my young friend.")
    }
}

class OldManDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val boat = vb(player, G.VB_BOAT)
            loadLabel(player, when {
                boat == 2 && !has(player, G.CHEST_KEY) -> "lost_key"
                boat >= 2 -> "how"
                else -> "menu"
            })
        }
        label("menu")
            options(
                DialogueOption("name", "What is your name?"),
                DialogueOption("key", "Can I have the key to the chest?"),
                DialogueOption("boat", "Is this your toy boat?", optionIf = { p, _ -> inInventory(p, G.MODEL_SHIP) || inInventory(p, G.REPAIRED_SHIP) }),
            )
        label("name")
            npc("I don't remember. Everyone around here just calls me 'boy'.")
            player("You're the cabin boy?!?")
            npc("Yes, and proud of it.")
        label("key")
            npc("Hang on, let me ask the Captain ...")
            line("The old man cocks an ear towards the Pirate Captain's skeleton.")
            npc("The Captain says no.")
        label("boat")
            item(Item(G.REPAIRED_SHIP), "The old man inspects the toy boat.")
            exec { player, _ ->
                loadLabel(player, when {
                    !inInventory(player, G.REPAIRED_SHIP) -> "broken"
                    !G.modelMatches(player) -> "colours"
                    else -> "right"
                })
            }
        label("broken")
            npc("No - I made a toy boat a long while ago, but that one had a flag.")
        label("colours")
            npc("No - I made a toy boat a long while ago, but the colours on the flag were different.")
        label("right")
            npc("My word - so it is!!! I never thought I would see it again!! Where did you get it from?")
            player("Your mother gave it to me to pass on to you.")
            npc("My mother? She still lives?")
            player("Yes, in a shack to the west of here.")
            npc("After all these years ...")
            player("Can I have the key to the chest, then?")
            npc("Hang on, let me ask the Captain ...")
            line("The old man cocks an ear towards the skeleton of the Pirate Captain.")
            npc("The Captain says yes.")
            exec { player, _ ->
                if (removeItem(player, G.REPAIRED_SHIP)) {
                    addItemOrDrop(player, G.CHEST_KEY)
                    setVb(player, G.VB_BOAT, 2)
                }
            }
            item(Item(G.CHEST_KEY), "The old man gives you the chest key.")
        label("lost_key")
            player("I've lost my key to the chest - do you have another one?")
            npc("What? But the chest is only just over there! How on Gielinor did you lose it in that short distance?")
            player("Sorry, I won't do it again...")
            exec { player, _ -> addItemOrDrop(player, G.CHEST_KEY) }
            item(Item(G.CHEST_KEY), "The old man grudgingly gives you another chest key.")
        label("how")
            player("How is it going?")
            npc("Wonderful, wonderful! Mother's coming to get me!")
    }
}

class AkHaranuGhostsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val bow = vb(player, G.VB_BOW)
            loadLabel(player, when {
                bow == 0 -> "intro"
                bow < 8 -> when {
                    inInventory(player, G.SIGNED_BOW) -> "signed"
                    inInventory(player, G.OAK_LONGBOW) -> "getting_on"
                    else -> "no_bow"
                }
                has(player, MANUAL) || vb(player, G.VB_GIVEN_MANUAL) == 1 -> "thanks"
                else -> "lost"
            })
        }
        label("intro")
            player("It's nice to see a human face around here.")
            npc("My name Ak-Haranu. I am trader, come from many far across sea in east.")
            player("You come from the lands of the East? Do you have anything that can help me translate a book that is scribed in your language?")
            npc("Ak-Haranu may help you. A translation manual I have, much good for reading Eastern language.")
            player("How much do you want for it?")
            npc("Ak-Haranu not want money for this book, as is such small thing. But there may be something you could do for me. I am big admirer of Robin, Master Bowman. He staying in village inn.")
            player("What would you like me to do?")
            npc("Please get Master Bowman sign an oak longbow for me, so Ak-Haranu can show family and friends when returning home and become much admired. Then I give you book in exchange.")
            options(
                DialogueOption("ok", "Okay, wait here - I'll get you your bow."),
                DialogueOption("busy", "Sorry, I have too much to do at the moment."),
            )
        label("ok")
            exec { player, _ -> if (vb(player, G.VB_BOW) == 0) setVb(player, G.VB_BOW, 1) }
        label("busy")
        label("no_bow")
            player("Have you got an oak longbow that I can get Robin to sign for you?")
            npc("No, Ak-Haranu afraid that no longbow in supply at moment. You must make one or buy one.")
        label("getting_on")
            npc("How Master ${name(player)} getting on with longbow?")
            player("I'll let you know.")
        label("signed")
            player("I have your signed longbow for you.")
            npc("Ah, can it be true? You have obtained bow from Master Bowman?")
            player("He was more than happy to oblige (cough). Here you are.")
            exec { player, _ ->
                if (removeItem(player, G.SIGNED_BOW)) {
                    addItemOrDrop(player, MANUAL)
                    setVb(player, G.VB_BOW, 8)
                }
            }
            item(Item(MANUAL), "Ak-Haranu gives you a translation manual in return for the signed oak longbow.")
            npc("May honour be bestowed upon you and your family!")
        label("lost")
            player("I'm sorry, I seem to have lost the translation manual you gave me.")
            npc("Ah, no worry, my friend. For the gift of longbow Ak-Haranu would give a thousand books.")
            exec { player, _ -> addItemOrDrop(player, MANUAL) }
            item(Item(MANUAL), "Ak-Haranu gives you another translation manual.")
        label("thanks")
            player("Thank you for the translation manual, Ak-Haranu - it may save many souls before long.")
            npc("And Ak-Haranu thanks you for kind gift of longbow.")
    }
}

/** Robin, Master Bowman. [start] is the label to open at: the end of a game of Rune-Draw ("won", "lost", "sign"). */
class RobinDialogue(private val start: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val bow = vb(player, G.VB_BOW)
            loadLabel(player, start ?: when {
                bow in 1..7 && RuneDraw.owes(player) >= 100 && inInventory(player, G.OAK_LONGBOW) -> "sign"
                bow >= 2 -> "still_here"
                inInventory(player, G.BEDSHEET) -> "sheet"
                else -> "offer"
            })
        }
        label("offer")
            npc("Hey you, why don't you have a game of Runedraw with me? If you've got 25 gold pieces I've got a bag of runes we can use.")
            exec { player, _ -> if (amountInInventory(player, Items.COINS_995) < RuneDraw.STAKE) loadLabel(player, "poor") }
            goto("again")
        label("poor")
            player("I don't have enough money on me for a game of Runedraw at the moment.")  // ends here: no money for a game
        label("again")
            options(
                DialogueOption("play", "Yes, I'll give you a game."),
                DialogueOption("how", "How do you play Runedraw?"),
                DialogueOption("no_fun", "No, that doesn't sound fun.", optionIf = { _, _ -> start == null }),
                DialogueOption("refuse", "No, you didn't pay up the last time you lost.", optionIf = { _, _ -> start != null }),
            )
        label("no_fun")
        label("refuse")
        label("play")
            exec { player, npc ->
                if (amountInInventory(player, Items.COINS_995) < RuneDraw.STAKE) loadLabel(player, "poor")
                else RuneDraw.start(player, npc)
            }
        label("how")
            npc("Two players take turns to draw a rune from a bag, which contains ten runes in total. Each rune has a different value: an air rune is worth one point, up to a Nature rune which is worth nine points.")
            npc("If a player draws the Death rune then the game is over, and they have lost.")
            npc("A player can choose to hold if they wish and not draw any more runes, but this runs the risk of the other player drawing more runes until they have a greater points total and win.")
        label("won")
            player("So are you going to pay up then? You owe me ${player?.let { RuneDraw.owes(it) } ?: 0} gold coins!")
            npc("How about another game? I'll pay you back with the winnings.")
            player("What if you lose again?")
            npc("Er ... we'll deal with that when we come to it.")
            goto("again")
        label("lost")
            player("Well done, you beat me. But you still owe me ${player?.let { RuneDraw.owes(it) } ?: 0} gold pieces.")
            npc("Err ... how about another game? We can settle up after we've finished playing.")
            goto("again")
        label("sign")
            player("I've had enough of you not paying up - you owe me 100 gold coins. I'm going to tell the ghosts what you're doing.")
            npc("Please don't do that!!! They will suck the life from my bones!!!")
            player("How about you signing my longbow then?")
            npc("Yes, anything!!!")
            exec { player, _ ->
                if (removeItem(player, G.OAK_LONGBOW)) {
                    addItemOrDrop(player, G.SIGNED_BOW)
                    setVb(player, G.VB_BOW, 2)
                    removeAttribute(player, G.ATTR_ROBIN_OWES)
                }
            }
            item(Item(G.SIGNED_BOW), "Robin signs the oak longbow for you.")
        label("still_here")
            player("So, still here then?")
            npc("Do you want another game of Runedraw?")
            player("No!")
        label("sheet")
            player("I've brought you a clean bedsheet, Robin.")
            npc("Well it's about time. Run along now, I need some Robin time.")
    }
}

class GravingasGhostsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val sig = vb(player, G.VB_SIGNATURES)
            loadLabel(player, when {
                !ghostspeak(player) -> "woooo"
                stage(player) >= G.COMMANDED -> "post"
                sig == 0 -> "invite"
                sig >= G.SIGNATURES_SHOWN -> "count"
                !inInventory(player, PETITION) -> "lost"
                else -> "count"
            })
        }
        woooo()
        label("invite")
            npc("Will you join with me and protest against the evil desires of Necrovarus and his disciples?")
            options(
                DialogueOption("help", "After hearing Velorina's story I will be happy to help out."),
                DialogueOption("no", "I'm sorry, I don't really think I should get involved."),
            )
        label("no")
        label("help")
            exec { player, _ ->
                when {
                    freeSlots(player) < 1 -> loadLabel(player, "full_bag")
                    addItem(player, PETITION) -> setVb(player, G.VB_SIGNATURES, 1)
                    else -> {}
                }
            }
            npc("Excellent, excellent!! Here - take this petition form, and try and get 10 signatures from the townsfolk.")
        label("full_bag")
            npc("I'd give you a petition form, but you look like you're carrying too much already.")
        label("lost")
            player("I'm sorry, I seem to have lost my petition form.")
            exec { player, _ ->
                when {
                    freeSlots(player) < 1 -> loadLabel(player, "lost_full")
                    addItem(player, PETITION) -> setVb(player, G.VB_SIGNATURES, 1)
                    else -> {}
                }
            }
            npc("Blown away in the sea breeze, hey? Oh well, can't be helped. Here's another one, but you'll have to start from scratch again.")
        label("lost_full")
            npc("Blown away in the sea breeze, hey? Oh well, can't be helped. I'd give you another one, but you look like you're carrying too much already.")
        label("count")
            npc(countLine(player))
        label("post")
            player("Why are you still protesting? I have commanded Necrovarus to let you and your friends do as you like! There's no need for this anymore!")
            npc("There's always a need for a healthy interest in politics.")
            player("Okay, suit yourself then.")
    }

    private fun countLine(player: Player?): String {
        val n = (player?.let { vb(it, G.VB_SIGNATURES) } ?: 1).let { if (it >= G.SIGNATURES_FULL) 10 else (it - 1).coerceAtLeast(0) }
        return when (n) {
            0 -> "Come on - you haven't even started yet! You need 10 more signatures."
            in 1..3 -> "Well, that's a start I suppose You need ${10 - n} more signatures."
            in 4..6 -> "Not doing bad I see! You need ${10 - n} more signatures."
            in 7..8 -> "Are you sure you haven't done this type of thing before? You need ${10 - n} more signatures."
            9 -> "Very nearly there!! Only 1 more signature to go."
            else -> "You've got them all! Now go and present it to Necrovarus!!"
        }
    }
}

/**
 * A ghost villager asked to sign the petition. What this one says is drawn once, when the dialogue opens: four sign,
 * one wants one to three ecto-tokens, four refuse; and the same ghost will not be asked twice in a row.
 */
class GhostVillagerPetitionDialogue : DialogueLabeller() {
    private val outcome = (1..9).random()
    private val bribeLine = arrayOf("It'll cost you...", "I will if you make it worth my while...", "You scratch my back and I'll scratch yours...").random()
    private val bribe = (1..3).random()

    override fun addConversation() {
        exec { player, npc ->
            val sig = vb(player, G.VB_SIGNATURES)
            loadLabel(player, when {
                sig >= G.SIGNATURES_FULL -> "thanks"
                !inEquipment(player, G.SLIMY_BEDSHEET) && inEquipment(player, G.BEDSHEET) -> "not_green"
                !inEquipment(player, G.SLIMY_BEDSHEET) -> "no_sheet"
                getAttribute(player, ATTR_LAST, -1) == npc.index -> "same"
                else -> { setAttribute(player, ATTR_LAST, npc.index); "ask" }
            })
        }
        label("thanks")
            player("Thank you for your kind support.")
        label("no_sheet")
            player("Would you sign this petition form, please?")
            npc("I'm sorry, but it's hard to believe that a mortal could be interested in helping us.")
        label("not_green")
            player("Would you sign this petition form, please?")
            npc("Why are you wearing that bedsheet? If you're trying to pretend to be one of us, you're not fooling anybody - you're not even green!!")
        label("same")
            npc("You only just asked me the same thing! Leave me alone - I've had my say!")
        label("ask")
            player("Would you sign this petition form, please?")
            exec { player, _ -> loadLabel(player, "out$outcome") }
        label("out1")
            npc("Most certainly, I will.")
            goto("sign")
        label("out2")
            npc("I'll do anything that annoys Necrovarus.")
            goto("sign")
        label("out3")
            npc("Yes! It's about time somebody did something about Necrovarus.")
            goto("sign")
        label("out4")
            npc("Yes, of course.")
            goto("sign")
        label("out5")
            npc(bribeLine)
            player("How much?")
            npc("Oh, it'll cost you $bribe ecto-tokens.")
            exec { player, _ -> if (amountInInventory(player, ECTO_TOKEN) < bribe) loadLabel(player, "broke") }
            options(
                DialogueOption("pay", "Okay, if you insist."),
                DialogueOption("corrupt", "There's no way I'm giving in to corruption."),
            )
        label("pay")
            exec { player, _ -> if (!removeItem(player, Item(ECTO_TOKEN, bribe))) loadLabel(player, "broke") }
            goto("sign")
        label("corrupt")
            npc("Suit yourself.")
        label("broke")
            player("I don't have that many on me.")
            npc("No tokens, no signature.")
        label("out6")
            npc("I will have you know that I am a fervent supporter of Necrovarus.")
        label("out7")
            npc("How dare you accost me in the street?")
        label("out8")
            npc("Get lost.")
        label("out9")
            npc("I don't have time for this nonsense.")
        label("sign")
            exec { player, _ -> setVb(player, G.VB_SIGNATURES, (vb(player, G.VB_SIGNATURES) + 1).coerceAtMost(G.SIGNATURES_FULL)) }
            item(Item(PETITION), signedLine(player))
            exec { player, _ -> if (vb(player, G.VB_SIGNATURES) < G.SIGNATURES_FULL) loadLabel(player, "done") }
            item(Item(PETITION), "You have succeeded in obtaining 10 signatures on the petition form!")
        label("done")
    }

    private fun signedLine(player: Player?): String {
        val n = ((player?.let { vb(it, G.VB_SIGNATURES) } ?: 1) - 1).coerceAtLeast(0)
        return "The ghost signs your petition. You have obtained $n signature${if (n == 1) "" else "s"} so far."
    }

    companion object {
        const val ATTR_LAST = "ahoy:last-villager"
    }
}

class GhostInnkeeperGhostsDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello there!")
        npc("Greetings, traveller. Welcome to 'The Green Ghost' Tavern. What can I do you for?")
        options(
            DialogueOption("beer", "Can I buy a beer?"),
            DialogueOption("gossip", "Can I hear some gossip?"),
            DialogueOption("folk", "What happened to the folk of this town?"),
            DialogueOption("jobs", "Do you have any jobs I can do?"),
            DialogueOption("nothing", "Nothing, thanks."),
        )
        label("nothing")
        label("beer")
            npc("Sorry, but our pumps dried up over half a century ago. We of this village do not have much of a thirst these days.")
        label("gossip")
            npc("I suppose, as long as you keep it to yourself...")
            npc("You see Gravingas out there in the marketplace? He speaks for the silent majority of Port Phasmatys, for those of us who would prefer to pass over into the next world.")
        label("folk")
            npc("That's a long story, my friend, but you look like you have the time...")
            npc("Do you know why ghosts exist?")
            player("A ghost is a soul left in limbo, unable to pass over to the next world; they might have something left to do in this world that torments them, or they might just have died in a state of confusion.")
            npc("Yes, that is normally the case. But here in Port Phasmatys, we of this town once chose freely to become ghosts!")
            player("Why on earth would you do such a thing?")
            npc("It is a long story. Many years ago, this was a thriving port, a trading centre to the eastern lands of Gielinor. We became rich on the profits made from the traders that came across the eastern seas.")
            npc("We were very happy... until Lord Drakan noticed us.")
            npc("He sent unholy creatures to demand that a blood-tithe be paid to the Lord Vampyre, as is required from all in the domain of Morytania. We had no choice but to agree to his demands.")
            npc("As the years went by, our numbers dwindled and many spoke of abandoning the town for safer lands. Then, Necrovarus came to us.")
            npc("He came from the eastern lands, but of more than that, little is known. Some say he was once a mage, some say a priest. Either way, he was in possession of knowledge totally unknown to even the most learned among us.")
            npc("Necrovarus told us that he had been brought by a vision he'd had of an underground source of power. He inspired us to delve beneath the town, promising us the power to repel the vampyres.")
            npc("Deep underneath Phasmatys, we found a pool of green slime that Necrovarus called ectoplasm. He showed us how to build the Ectofuntus, which would turn the ectoplasm into the power he had promised us.")
            npc("Indeed, this Ectopower did repel the vampyres; they would not enter Phasmatys once the Ectofuntus began working. But little did we know that we had exchanged one evil for yet another - Ectopower.")
            npc("Little by little, we began to lose any desire for food or water, and our desire for the Ectopower grew until it dominated our thoughts entirely. Our bodies shrivelled and, one by one, we died.")
            npc("The Ectofuntus and the power it emanates keeps us here as ghosts - some, like myself, content to remain in this world; some becoming tortured souls who we do not allow to pass our gates.")
            npc("We would be able to pass over into the next world but Necrovarus has used his power to create a psychic barrier, preventing us.")
            npc("We must remain here for all eternity, even unto the very end of the world.")
        label("jobs")
            exec { player, _ -> if (inInventory(player, G.BEDSHEET)) loadLabel(player, "already") }
            npc("Yes, actually, I do. We have a very famous Master Bowman named Robin staying with us at the moment. Could you take him some clean bed linen for me?")
            options(
                DialogueOption("delighted", "Yes, I'd be delighted."),
                DialogueOption("not_that", "No, I didn't mean a job like that."),
            )
        label("not_that")
        label("delighted")
            npc("Oh, thank you. Be careful with that Robin, though - he's far too full of himself, that one.")
            exec { player, _ -> addItemOrDrop(player, G.BEDSHEET); setVb(player, G.VB_SHEET, 1) }
        label("already")
            npc("Well, you could take that bedsheet through to Robin like I asked.")
    }
}

/** The ghost captain by the rowing boat on Port Phasmatys's docks: the trip to Dragontooth Island. */
class GhostCaptainDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!ghostspeak(player)) loadLabel(player, "woooo") }
        npc("Would you like to visit Dragontooth Island? It is a most pleasant island in the sea between Morytania and the lands of the east. It'll cost you 25 ectotokens for the return trip.")
        options(
            DialogueOption("go", "Okay, let's go.", optionIf = { p, _ -> getAttribute(p, G.ATTR_UNLIMITED, false) }),
            DialogueOption("pay", "Okay, here's ${cost()} ectotokens. Let's go.",
                optionIf = { p, _ -> !getAttribute(p, G.ATTR_UNLIMITED, false) && amountInInventory(p, ECTO_TOKEN) >= cost(p) }),
            DialogueOption("unlimited", "If I pay 500 ectotokens, can I get unlimited trips?", optionIf = { p, _ -> !getAttribute(p, G.ATTR_UNLIMITED, false) }),
            DialogueOption("not_now", "Not now, thanks."),
        )
        woooo()
        label("not_now")
        label("go")
            exec { player, _ -> GhostsAhoyListeners.sail(player, true) }
        label("pay")
            exec { player, _ -> if (removeItem(player, Item(ECTO_TOKEN, cost(player)))) GhostsAhoyListeners.sail(player, true) }
        label("unlimited")
            exec { player, _ -> if (amountInInventory(player, ECTO_TOKEN) < 500) loadLabel(player, "short") }
            npc("Yes, that seems fair. Okay, hand them over and we can set off.")
            exec { player, _ ->
                if (removeItem(player, Item(ECTO_TOKEN, 500))) {
                    setAttribute(player, G.ATTR_UNLIMITED, true)
                    GhostsAhoyListeners.sail(player, true)
                }
            }
        label("short")
            npc("Yes, I'd accept that deal. But as you don't have enough ectotokens for that, would you like to pay ${cost()} ectotokens for a trip now?")
            options(
                DialogueOption("pay", "Okay, here's ${cost()} ectotokens. Let's go.", optionIf = { p, _ -> amountInInventory(p, ECTO_TOKEN) >= cost(p) }),
                DialogueOption("not_now", "Not now, thanks."),
            )
    }

    /** 25 ecto-tokens, 10 wearing a Ring of Charos (a). */
    private fun cost(p: Player? = player): Int = if (p != null && inEquipment(p, Items.RING_OF_CHAROSA_6465)) 10 else 25
}

/** The ghost captain on Dragontooth Island, who rows you back. Not in the transcript: the lines are written for it. */
class DragontoothCaptainDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!ghostspeak(player)) loadLabel(player, "woooo") }
        npc("Are you ready to go back to Port Phasmatys?")
        options(
            DialogueOption("back", "Yes, let's go back."),
            DialogueOption("stay", "Not yet."),
        )
        woooo()
        label("stay")
        label("back")
            exec { player, _ -> GhostsAhoyListeners.sail(player, false) }
    }
}

/** The ghost disciple who keeps people out of Necrovarus's coffin room. */
class DiscipleDoorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("What are you doing going in there?")
        player("Err, I was just curious...")
        npc("Inside that room is a coffin, inside which lie the mortal remains of our most glorious master, Necrovarus. None may enter.")
    }
}

internal val GHOST_DISCIPLE = NPCs.GHOST_DISCIPLE_1686

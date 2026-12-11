package content.quest.shadesofmortton

import content.data.Quests
import content.quest.shadesofmortton.ShadesOfMortton.Companion.CAN_LIGHT_ALTAR
import content.quest.shadesofmortton.ShadesOfMortton.Companion.COMPLETE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.CREATED_PYRE_LOGS
import content.quest.shadesofmortton.ShadesOfMortton.Companion.CREATED_SACRED_OIL
import content.quest.shadesofmortton.ShadesOfMortton.Companion.DIARY
import content.quest.shadesofmortton.ShadesOfMortton.Companion.KILLED_5
import content.quest.shadesofmortton.ShadesOfMortton.Companion.KILL_SHADES
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LIT_PYRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LOAR_REMAINS
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LOGS_ON_PYRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.MADE_SERUM
import content.quest.shadesofmortton.ShadesOfMortton.Companion.REBUILD_TEMPLE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.SHADES_TO_RAZMIRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.SHADES_TO_ULSQUIRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.ULSQUIRE_TEMPLE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.shops.Shops
import core.tools.RandomFunction

/*
 * Talk-to dialogues of Shades of Mort'ton. Lines are the 2004 script's (the afflicted, Razmire Keelgan, Ulsquire
 * Shauncy and the Apothecary), kept word for word, typos included. A dialogue's text is read again at every line,
 * so anything random or dependent on state that changes mid-talk is fixed when the dialogue is made.
 */

private val WORDS = arrayOf("gurghl", "knows'is", "mee's", "nots", "pirsl", "says", "seysyi", "sfriess", "ughugh", "wot's", "zurgle")

/** One to six words of the affliction. */
fun afflictedSpeech(): String = (0..RandomFunction.random(6)).joinToString(" ") { WORDS[RandomFunction.random(WORDS.size)] }

/** Anyone afflicted: Razmire and Ulsquire before the serum, and the townsfolk. */
class AfflictedTalkDialogue(private val notFresh: Boolean = false) : DialogueLabeller() {
    private val speech = afflictedSpeech()
    override fun addConversation() {
        if (notFresh) npc(ChatAnim.HALF_ASKING, "The serum it works...but it's not too fresh, make some yourself and then it might work for longer.")
        npc(ChatAnim.AFRAID, speech)
        line("~ This person doesn't make any sense at all. ~")
    }
}

/** A townsperson a dose of serum has brought round. */
class CuredLocalDialogue(private val thanks: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        if (thanks) npc(ChatAnim.HAPPY, "Oh... thank you, you used the serum on me. Here have something for your trouble.")
        else npc(ChatAnim.HAPPY, "Oh I feel much better for that super serum, I really hate it when I'm afflicted!")
    }
}

private fun killFive(header: Boolean = true) = arrayOf(
    DialogueOption("yes", "Yes, I'll dispatch those dark and evil creatures."),
    DialogueOption("not-now", "Sorry, not right now, I need to do something else first."),
    DialogueOption("questions", "I have another question.", skipPlayer = true)
)

/**
 * Razmire Keelgan, cured. [entry] is "talk", or one of his two trade options ("general", "builders"). [first] is his
 * thanks for the first dose; [already] and [permCoins] are his answers to Serum 208.
 */
class RazmireDialogue(
    private val entry: String,
    private val first: Boolean = false,
    private val already: Boolean = false,
    private val permCoins: Int = 0
) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = ShadesOfMortton.stage(player)
            if (entry != "talk") loadLabel(player, when {
                stage >= SHADES_TO_RAZMIRE -> "open-$entry"
                stage > KILL_SHADES -> "killed-yet"
                else -> "closed-$entry"
            })
        }
        if (permCoins > 0) {
            npc(ChatAnim.HAPPY, "Well done - I feel this serum is really working on me. I think you've cracked it, my friend! I'd like to give you something for your trouble!")
            item(Item(ShadesOfMortton.COINS, permCoins), "Razmire gives you $permCoins gold coins.")
        }
        if (already) npc(ChatAnim.HAPPY, "You've already used the permanent serum on me, you don't need to use that any more.")
        if (first) npc(ChatAnim.HAPPY, "Ah, excellent, you've made your own serum and it seems to work well! Many thanks for using the Serum on me! But beware, I may start to change back soon!")
        else npc(ChatAnim.HAPPY, "Ah, it's you, how's it going?")
        exec { player, _ ->
            val stage = ShadesOfMortton.stage(player)
            loadLabel(player, when {
                stage < KILL_SHADES -> "questions"
                stage < KILLED_5 -> "not-yet"
                stage == KILLED_5 -> if (amountInInventory(player, LOAR_REMAINS) < 5) "no-remains" else "took"
                stage <= ULSQUIRE_TEMPLE -> "hello-again"
                stage == REBUILD_TEMPLE -> "repairing"
                stage < LIT_PYRE -> "store-post-oil"
                !ShadesOfMortton.flag(player, "lair") -> "lair"
                else -> "store-post-oil"
            })
        }

        label("not-yet")
            npc(ChatAnim.HAPPY, "Hey, have you killed the five shades yet?")
            player("No, not yet!")
            npc("Come back then when you have. And remember to bring me the remains, Ulsquire seems to think we might be able to send these poor souls to a better place.")

        label("no-remains")
            npc(ChatAnim.HAPPY, "Hey, have you killed the five shades yet?")
            player("Yes, I have actually!")
            npc(ChatAnim.HAPPY, "Hmm, yes, but you don't have the five shade remains I asked of you! Come back when you have them.")

        label("took")
            npc(ChatAnim.HAPPY, "Hey, have you killed the five shades yet?")
            player("Yes, I have actually!")
            exec { player, _ ->
                if (removeItem(player, Item(LOAR_REMAINS, 2))) ShadesOfMortton.setStage(player, SHADES_TO_RAZMIRE)
                else loadLabel(player, "end")
            }
            item(Item(LOAR_REMAINS), "Razmire takes two Shade remains.")
            npc(ChatAnim.HAPPY, "Great, I'll experiment on these! I think that Ulsquire might be keen to see some shade remains, if you take some over to him, he can possibly give you some extra information about them.")
            npc(ChatAnim.HAPPY, "Now that you've slayed some of those nasty shades, I feel motivated to help you out, I can trade with you now if you like.")
            goto("store-selection")

        label("hello-again")
            npc(ChatAnim.HAPPY, "Hello again...what can I do for you now?")
            goto("store-selection")

        label("repairing")
            player("Hello there, I've started repairing the temple.")
            npc(ChatAnim.HAPPY, "That's great, carry on the good work.")
            goto("questions-post-rebuild")

        label("lair")
            player("Hey, I've laid a Shade to rest, can you tell me where the Shade lair is now?")
            exec { player, _ -> ShadesOfMortton.setFlag(player, "lair") }
            npc("Yeah, great job on putting that Shade to rest. The entrance to the Shade Lair is due North of my shop. Good hunting in the lair my friend!")
            goto("store-post-oil")

        label("questions-post-rebuild")
            options(
                DialogueOption("temple-built", "What should I do when the temple is built?"),
                DialogueOption("knocked-down", "The Shades keep knocking the temple down!"),
                DialogueOption("materials", "I keep running out of building materials!"),
                DialogueOption("store-post-oil", "Can you open a store for me?"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("temple-built")
            npc("Well, you could always have a nice picnic... oh.. but then there's the problem with the Shades... hmmm, not nice... not nice at all! Well, I'll be honest, I don't really know! But I bet Ulsquire will know.")
            goto("questions-post-rebuild")

        label("knocked-down")
            npc("Interesting...perhaps they have something against the temple? Perhaps it represents something bad to them? Hmm, interesting stuff, but you'd best speak to Ulsquire about that sort of thing...")
            npc("do you need any supplies?")
            goto("questions-post-rebuild")

        label("materials")
            npc("Oh really... that's interesting... I have just the thing for you!")
            goto("open-builders")

        label("questions")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("place", "What is this place?"),
                DialogueOption("going-on", "What's going on around here?"),
                DialogueOption("creatures", "What are all these shadow creatures?", "What are all these shadowy creatures?"),
                DialogueOption("worth-doing", "Is there anything worth doing around here?")
            )

        label("who")
            npc("My name is Razmire Keelgan, I run a couple of shops in Mort'ton but don't get much custom these days.")
            player("Which stores do you run?")
            npc("I run a general store with a few useful items, and I have a building supplies store, I'm hoping that when things get better down here, people will want to buy items to repair their buildings.")
            options(
                DialogueOption("closed-general", "Can I see your general store please", skipPlayer = true),
                DialogueOption("closed-builders", "Can I see your build supplies store please", skipPlayer = true),
                DialogueOption("questions", "I have other questions for you.", skipPlayer = true)
            )

        label("place")
            npc("This place is called Mort'ton, it used to be a quiet town with a specialism in death. That is to say that many burial tombs were created here in the naturally formed caves under this very village.")
            goto("questions")

        label("going-on")
            npc("Well, the people of the village, my usual customers... are all affected by the emanations from some place to the North East. Ulsquire can give you the name.")
            npc("Needless to say Herbi was working on a serum to help us and you stumbled across the recipe! I for one am grateful to you, but there's a lot left to do before Mort'ton is returned to it's former glory.")
            goto("questions")

        label("creatures")
            npc(ChatAnim.ANGRY, "Those disgusting entities are the filth that have ruined my life. They're the restless spirits of the dead who jealously guard their burial treasure yet feed on the life force of the living.")
            npc("I've heard that they jealously guard their tomb treasure and that it's worth plundering. I need you to kill five shades and bring me their remains so that I can conduct some experiments. Will you do it?")
            options(*killFive(), title = "Kill five Shades?")

        label("worth-doing")
            npc("Life is a daily struggle with those Shades around here. They attack when you least expect it...it's terrifying! I tell you what, if you kill five of those Shades I'll see if I can help you out! Is it a deal?")
            options(*killFive(), title = "Kill five Shades?")

        label("not-now")
            npc("Ok, fair enough...")

        label("yes")
            exec { player, _ -> if (ShadesOfMortton.stage(player) in MADE_SERUM until KILL_SHADES) ShadesOfMortton.setStage(player, KILL_SHADES) }
            npc(ChatAnim.HAPPY, "Great, that's what I wanted to hear. When you've done it, bring back all the remains, I want to inspect them.")

        label("closed-general")
            npc("Well to be honest, all of my stock is packed away right now seeing as the town is all overrun with these Shades. I tell you what. You put an end to five Shades for me and I'll open the store for you!")
            npc("I have details on that dilapidated temple to the North. These shades have a purpose - they jealously guard their burial treasure! If you can do me some favours, I could help you to locate it!")
            options(*killFive(), title = "Kill five Shades?")

        label("closed-builders")
            npc("Well to be honest, all of my stock is packed away right now seeing as the town is all overrun with these Shades. I tell you what. You put an end to five Shades for me and I'll open the store for you!")
            npc("I have details on that dilapidated temple to the North. These shades have a purpose - they jealously guard their burial treasure! If you can do me some favours, I could help you to locate it!")
            options(
                DialogueOption("yes", "Yes, I'll dispatch those dark and evil creatures."),
                DialogueOption("not-now", "Sorry, not right now, I need to do something else first."),
                title = "Kill five Shades for Razmire?"
            )

        label("killed-yet")
            npc("Have you killed those Shades yet?")
            player("No, sorry, not yet.")
            npc("Well, come back when you have.")

        label("store-selection")
            options(
                DialogueOption("open-general", "Can I see the general store please?", skipPlayer = true),
                DialogueOption("open-builders", "Can I see the building store please?", skipPlayer = true),
                DialogueOption("questions-post-shades", "I have another question.", skipPlayer = true),
                DialogueOption("end", "Ok, thanks.")
            )

        label("store-post-oil")
            player("Can you open a store for me?")
            npc(ChatAnim.HAPPY, "Sure, which store do you wanna see?")
            options(
                DialogueOption("open-general", "Can I see the general store please?", skipPlayer = true),
                DialogueOption("open-builders", "Can I see the building store please?", skipPlayer = true),
                DialogueOption("end", "Ok, thanks.")
            )

        label("questions-post-shades")
            options(
                DialogueOption("shades", "What do you know out about the shades?", "What do you know about the shades?"),
                DialogueOption("temple", "What can you tell me about that temple?", "What can you tell me about the temple?"),
                DialogueOption("serum", "Do you know how I could make this serum permanent?"),
                DialogueOption("store", "Can you open a store for me?"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("shades")
            npc("Ulsqire says they're the incarnation of the dead who were interred in the tombs under Mort'ton. If you can find a way to put these spirits to rest, I'll show you a way into their lair!")
            npc(ChatAnim.HAPPY, "Mind you...there must be thousands of them buried under there! Just imagine all the treasure they must have buried under there!")
            goto("questions-post-shades")

        label("temple")
            npc("It's ancient and has been desecrated since before I was born. I've always felt that it was quite a nice place to sit and have a picnic, quite a nice view out of the swamps of Mort Myre.")
            npc("I told Ulsquire that if he can afford to go half's with me on the building materials, I'd help him to try and fix it up one day. I've always wondered what it looked like back in pagan times.")
            goto("questions-post-shades")

        label("serum")
            npc("I'd say not my friend. That clever Flax chap was always experimentatin', I guess he was a scholarly type.")
            npc("He always dismissed Ulsquires learned speculations about the temple, I'd say that was a bit short sighted myself.")
            player("What's that supposed to mean?")
            npc("Well, you made the serum yourself so I guess you'll experimentate with it. I'd say that the temple might be able to change the serum in some way. Well, yes, I guess it sounds superstitious, but what's to be lost?")
            goto("questions-post-shades")

        label("store")
            npc(ChatAnim.HAPPY, "Sure, which store do you wanna see?")
            goto("store-selection")

        label("open-general")
            exec { player, _ -> Shops.openId(player, ShadesOfMortton.RAZMIRE_GENERAL_STORE) }

        label("open-builders")
            exec { player, _ -> Shops.openId(player, ShadesOfMortton.RAZMIRE_BUILDERS_STORE) }

        label("end")
    }
}

/** Ulsquire Shauncy, cured. [first], [already] and [permCoins] as for Razmire; [oil] is whether he has olive oil to give. */
class UlsquireDialogue(
    private val first: Boolean = false,
    private val already: Boolean = false,
    private val permCoins: Int = 0
) : DialogueLabeller() {
    override fun addConversation() {
        if (permCoins > 0) {
            npc(ChatAnim.HAPPY, "Well done - I feel this serum is really working on me. I think you've cracked it, my friend! I'd like to give you something for your trouble!")
            item(Item(ShadesOfMortton.COINS, permCoins), "Ulsquire gives you $permCoins gold coins.")
        }
        if (already) npc(ChatAnim.HAPPY, "You've already used the permanent serum on me, you don't need to use that any more.")
        if (first) npc(ChatAnim.HAPPY, "Ah, excellent, you've made your own serum and it seems to work well! Many thanks for using the Serum on me! But beware, I may start to change back soon!")
        else npc(ChatAnim.HAPPY, "Ah, hello again, what can I do for you now?")
        exec { player, _ ->
            val stage = ShadesOfMortton.stage(player)
            loadLabel(player, when {
                stage < KILL_SHADES -> "questions"
                stage < SHADES_TO_RAZMIRE -> "slaying"
                stage == SHADES_TO_RAZMIRE -> if (inInventory(player, LOAR_REMAINS)) "show" else "no-remains"
                stage <= ULSQUIRE_TEMPLE -> "questions-post-shades"
                stage <= CAN_LIGHT_ALTAR -> "repairing"
                stage == CREATED_SACRED_OIL -> "sacred-oil"
                stage == CREATED_PYRE_LOGS -> "pyre-logs"
                stage == LOGS_ON_PYRE -> "logs-on-pyre"
                stage == LIT_PYRE -> "finish"
                else -> "complete"
            })
        }

        label("slaying")
            player("How's it going? I talked to Razmire and he's asked me to slay five shades.")
            npc("I can't say that I'm surprised, Razmire hates them, but it would be interesting to see the remains of one and investigate it somehow. I might find something useful!")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("place", "What is this place?"),
                DialogueOption("going-on", "What's going on around here?"),
                DialogueOption("creatures", "What are all these shadow creatures?", "What are all these shadowy creatures?"),
                DialogueOption("end", "Ok, thanks")
            )

        label("no-remains")
            player("Razmire said to come and talk to you.")
            npc(ChatAnim.SAD, "Oh yes, well, that's very nice.")
            player("I just slayed five shades for Razmire. He said that you might be interested in seeing the shade remains. Unfortunately I don't have any with me at the moment...")
            npc(ChatAnim.SAD, "That is a shame, I would have liked to have seen the remains. Razmire was right. I'm keen to study them and perhaps see if I can work out a way to put their spirits to rest.")

        label("show")
            player("Razmire said to come and talk to you.")
            npc(ChatAnim.SAD, "Oh yes, well, that's very nice.")
            player("I just slayed 5 shades for Razmire, he said you might be interested in seeing some shade remains?")
            npc("Oh yes, that would be interesting!")
            exec { player, _ ->
                if (removeItem(player, Item(LOAR_REMAINS))) ShadesOfMortton.setStage(player, SHADES_TO_ULSQUIRE)
                else loadLabel(player, "end")
            }
            item(Item(LOAR_REMAINS), "You show the shade remains to the priest. He wanders off to study the bones.")

        label("repairing")
            player("Hello there, I've started repairing the temple.")
            npc(ChatAnim.HAPPY, "That's great, carry on the good work. I'm sure that the temple is the key to unlocking a better life for all of us in Mort'ton.")
            goto("questions-post-rebuild")

        label("sacred-oil")
            player("Hello there, I used the olive oil on the flame and it gave me sacred oil! What should I do now?")
            npc(ChatAnim.HAPPY, "From what I've learned, the ancients used to use the sacred oil on logs in order to make pyre logs for cremation. You could try that!")

        label("pyre-logs")
            player("Hello there, I used the sacred oil on the logs and I made pyre logs! What should I do now?")
            npc(ChatAnim.HAPPY, "Now you need to place the sacred logs on the pyre, then add the remains of a shade, then set fire to the pyre. This should release the Shade from it's eternal damnation and help it pass on to the other side.")

        label("logs-on-pyre")
            player("I've placed the logs on the pyre. What do I do now?")
            npc(ChatAnim.HAPPY, "You need to place the remains of the shade on top of the logs and then set alight to it.")

        label("finish")
            player("I've put the Shade's spirit to rest!")
            npc(ChatAnim.SAD, "Great! Well done my friend!")
            exec { player, _ -> if (ShadesOfMortton.stage(player) == LIT_PYRE) finishQuest(player, Quests.SHADES_OF_MORTTON) }

        label("complete")
            player("Hello there.")
            npc(ChatAnim.HAPPY, "Hello again! Many thanks for helping us to solve the riddle with the Shades, we can start to work now putting all those Shade spirits to rest and get a little bit of a reward to go along with it!")
            goto("questions") // a label is a stage of its own: the line above does not run on into it

        label("questions")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("place", "What is this place?"),
                DialogueOption("going-on", "What's going on around here?"),
                DialogueOption("creatures", "What are all these shadow creatures?", "What are all these shadowy creatures?"),
                DialogueOption("talk-to", "Is there anything else worth talking to around here?", "Is there anyone else worth talking to around here?")
            )

        label("questions-post-shades")
            options(
                DialogueOption("remains", "What did you find out about the remains?", "What did you find out about the remains."),
                DialogueOption("temple", "What can you tell me about that temple?"),
                DialogueOption("serum", "Do you know how I could make this serum permanent?"),
                DialogueOption("do-now", "What should I do now?"),
                DialogueOption("end", "Ok thanks", "Ok, thanks")
            )

        label("questions-post-rebuild")
            options(
                DialogueOption("temple-built", "What should I do when the temple is built?"),
                DialogueOption("knockdown", "The Shades keep knocking the temple down!"),
                DialogueOption("materials", "I keep running out of building materials!"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("temple-built")
            npc("I've researched this much, it seems that the temple was dedicated to the worship of elemental flame or fire.")
            npc("The sacred flame was said to be very holy and was used somehow to sanctify oil for use in cremations.")
            exec { player, _ -> if (ShadesOfMortton.flag(player, "oil-given") || freeSlots(player) == 0) loadLabel(player, "temple-built-buy") }
            npc("The pagans believed that sacred oil sanctified the cremation ceremony and thus helped the deceased pass onto the next life, and it helped the logs to burn! In case there's any truth in the story, have this!")
            exec { player, _ ->
                ShadesOfMortton.setFlag(player, "oil-given")
                addItemOrDrop(player, ShadesOfMortton.OLIVE_OIL[1])
            }
            item(Item(ShadesOfMortton.OLIVE_OIL[1]), "Ulsquire gives you some olive oil.")
            player("Thanks!")
            goto("questions-post-rebuild")

        label("temple-built-buy")
            npc("The pagans believed that sacred oil sanctified the cremation ceremony and thus helped the deceased pass onto the next life, and it helped the logs to burn! You can buy olive oil from Razmire, it's quite cheap.")
            goto("questions-post-rebuild")

        label("knockdown")
            npc("I'm not surprised. The temple represents holiness. They may feel that it has power over them in some way. My advice is to carry on and finish the temple if you can, and see what happens. You may need help though!")
            player("How do you mean?")
            npc("You may need help building the temple or defending yourself against the Shades. I'm sure if you ask around nicely you would be able to get some help.")
            options(
                DialogueOption("shades-more", "Tell me more about the Shades."),
                DialogueOption("temple-built", "What should I do when the temple is built?"),
                DialogueOption("materials", "I keep running out of building materials!"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("materials")
            npc("I'd go and see Razmire, perhaps he has some items in stock?")
            goto("questions-post-rebuild")

        label("shades-more")
            npc("All undead hate mortal spirituality. It's a symbol of mortal hope in the face of death and the unknown. The temple represents the finality of true death where all ties to the mortal world are lost.")
            npc("The Shades wish to forever possess the value of their tomb treasures and jealously guard them in death as they did in life. They are afraid of true death and so try to destroy anything which reminds them of it.")
            goto("questions-post-rebuild")

        label("remains")
            npc("The shade remains are made of a strange substance which I've not come across before. I believe we should put these tormented spirits to rest.")
            player("How do we do that? You can't even bury the remains!")
            npc("Quite right...I was thinking that a holy cremation would do the trick, but the funeral pyres need specially prepared 'pyre logs' -")
            npc("normal logs that have been treated with 'sacred oil' to give it a nice holy touch.")
            player("How would I make some sacred oil?")
            npc("You won't! It's a pagan secret lost a long time ago. Normally I would try to bless some commonly found vegetable oil, but I'm so weak from this illness that I know I just won't be able to do it.")
            npc(ChatAnim.HAPPY, "Huh! I used to joke with Herbi Flax that if 'Flaemtaer temple' was still standing, we could practice some ancient pagan rituals and incite the sacred flame!")
            npc(ChatAnim.HAPPY, "Huh, I'm not surprised that he never took me seriously!")
            goto("questions-post-shades")

        label("temple")
            npc("Hmm, interesting question. It is an ancient pagan temple referred to as Flaemtaer. I've studied it quite a lot, one day I hope to be able to rebuild it, who knows what ancient power it could unleash?")
            player("How can you rebuild a totally destroyed temple?")
            exec { player, _ -> if (ShadesOfMortton.stage(player) == SHADES_TO_ULSQUIRE) ShadesOfMortton.setStage(player, ULSQUIRE_TEMPLE) }
            npc("I couldn't do it alone, I'd need a few expert artisans to help with the construction. I'd also need a good supply of limestone bricks, swamp paste and timber beams.")
            npc("Thankfully Razmire stocks all these items. (Sigh)")
            goto("questions-post-shades")

        label("serum")
            npc("The serum is a product of science. Herbi was a clever man to have made it, but he didn't integrate anything from the spiritual world into his work - and for all of his hard science there is still something missing.")
            player("So, you don't know then!")
            npc("I'm a man of faith...that's all I know. Sometimes I feel that we should experiment with the sacred and the holy, not just the crude matter we find around us everyday.")
            goto("questions-post-shades")

        label("do-now")
            npc("That's up to you my friend! I once heard someone say that making your own decisions is the only real freedom you have. Exercise your freedom my friend, while you still can.")
            goto("questions-post-shades")

        label("who")
            npc(ChatAnim.SAD, "My name is Ulsquire Shauncy, I'm the local teacher and priest around here. You've really come at a time when Mort'ton is in a terrible state.")
            npc(ChatAnim.SAD, "The emanations from the rest of Morytania affect the people here terribly turning them into mindless creatures. And, as if that wasn't enough, we get picked off by the evil Shades that exist in this area.")
            player("Wow, you guys seem to be really at the bottom of the food chain around here.")
            goto("questions")

        label("place")
            npc(ChatAnim.SAD, "This sad and afflicted little town is called 'Mort'ton'. In it's heyday it was a busy and bustling market town with a speciality for interring the dead.")
            npc(ChatAnim.SAD, "The vile emanations from the Sanguinesti area started to spread and the town hasn't been the same since. The serum you made was the one that Herbi Flax was working on. Unfortunately the serum isn't permanent.")
            player("Do you know how I could make the serum permanent?")
            npc("I remember Herbi Flax talking about the serum. He said it worked on what he called the 'biological' effects of the affliction but that some other secondary effect was at work which he didn't quite understand.")
            npc("He was interested in 'Flaemtaer', the ruined temple to the North. I found this odd. A man of science studying a structure dedicated to faith and the struggle of good verus evil, another concept he didn't understand.")
            goto("questions")

        label("going-on")
            npc(ChatAnim.SAD, "The people are affected by the emanations from the rest of Morytania and the dead from the tombs have manifested into shadow creatures.")
            goto("questions")

        label("creatures")
            npc(ChatAnim.SAD, "They are the disturbed spirits of those interred in the earth beneath Mort'ton. Their eternal spirits have been poisoned by the close vicinity to the evil nature of the inhabitants of the Sanguinesti area.")
            goto("questions")

        label("talk-to")
            npc(ChatAnim.SAD, "Well, there's my good friend Razmire Keelgan. He's a prominent shop owner in Mort'ton, at least he was before he was affected by the area.")
            npc(ChatAnim.SAD, "I know he tried to gather the militia together to fight the shades. He might know something about the temple. Razmire lives in the building to the west just over there, go and talk to him.")

        label("end")
    }
}

/** The Apothecary in Varrock, shown the diary: he reads the recipe out, and later buys the book for a lesson. */
class ApothecaryDiaryDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Item(DIARY), "You show the Serum book to the Apothecary.")
        exec { player, _ ->
            loadLabel(player, when {
                ShadesOfMortton.stage(player) < MADE_SERUM -> "explain"
                !ShadesOfMortton.flag(player, "diary-sold") -> "trade"
                else -> "sold"
            })
        }

        label("explain")
            npc("Hmm, this is an interesting tome... Herbi Flax, yes, I'm familiar with his work... I wondered where he'd gotten to.")
            player("Do you know what the book means? It just looks like random thoughts to me.")
            npc("Hmm, it looks like he's made some sort of serum to counteract the effects of an existing disease. Hmm, it looks like he uses the academic name for ashes, Fyrneght.")
            npc("The writing is a little involved, but it looks like the serum is just a simple combination of tarromin and ashes, in a vial of water of course.")
            player("Oh, ok, thanks!")
            npc("When you've finished with that diary, I'd be happy to take it off your hands and give you some training in herblore in return.")

        label("trade")
            npc("Do you want to trade the diary yet? I'd like to pass the information on to the scientific community in Varrock.")
            options(
                DialogueOption("give", "Yes, I'll trade it for Herblore training."),
                DialogueOption("keep", "No thanks, I want to keep hold if it a bit longer.")
            )

        label("give")
            npc("Great...")
            exec { player, _ ->
                if (!ShadesOfMortton.flag(player, "diary-sold") && removeItem(player, Item(DIARY))) {
                    ShadesOfMortton.setFlag(player, "diary-sold")
                    rewardXP(player, Skills.HERBLORE, 335.0)
                } else loadLabel(player, "end")
            }
            item(Item(DIARY), "The apothecary trains you in Herblore.")
            npc("Ok, that's all I can teach you. Many thanks for the diary.")

        label("keep")
            npc("Oh, that's a shame... Come back if you change your mind.")

        label("sold")
            npc("Hmm, this is an interesting tome... But you've already sold me one, thanks!")

        label("end")
    }
}

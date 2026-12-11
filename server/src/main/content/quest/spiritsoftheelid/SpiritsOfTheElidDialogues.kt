package content.quest.spiritsoftheelid

import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.BALLAD
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.BALLAD_ITEM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.CHANNELS
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.COMPLETE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.CREVICE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.DEAL
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.SOLE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.SPOKEN
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.STARTED
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.STATUETTE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.STATUETTE_ITEM
import content.quest.spiritsoftheelid.SpiritsOfTheElidListeners.Companion.HALLAK
import content.quest.spiritsoftheelid.SpiritsOfTheElidListeners.Companion.NIRRIE
import content.quest.spiritsoftheelid.SpiritsOfTheElidListeners.Companion.TIRRIE
import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/*
 * Talk-to dialogues of Spirits of the Elid. Lines and option labels are the OSRS wiki transcript's
 * (archive/online/osrs/transcripts-quests/Transcript_Spirits of the Elid.wikitext) word for word; the RS transcript
 * (archive/online/rs/transcripts-quests/) gives the lines OSRS lacks (Ghaslor with the ballad already, the townspeople
 * after the spirits, the statuette lost, the spirits with it). What neither holds is marked "not in the transcript".
 */

private fun stage(player: Player) = SpiritsOfTheElid.stage(player)
private fun inQuest(player: Player) = stage(player) in STARTED until COMPLETE

/** Awusah the Mayor (3040). Also opened by a knife used on him, from "knife". */
class AwusahDialogue(private val from: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                from != null -> from
                stage == 0 -> "start"
                stage < SPOKEN -> "working"
                stage == SPOKEN -> "spirits"
                stage == CREVICE -> "crevice"
                stage == DEAL -> "sole"
                stage == STATUETTE -> if (inInventory(player, STATUETTE_ITEM)) "statuette" else "lost"
                else -> "after"
            })
        }

        label("start")
            npc("Many salutations to you. What brings you to our little town?")
            options(
                DialogueOption("quests", "I am an adventurer in search of quests."),
                DialogueOption("looking", "I'm just looking around."),
                DialogueOption("menaphos", "I'm passing through on my way to Menaphos."),
            )

        label("quests")
            npc("Hmm, well that could be quite fortuitous. We really could do with some help here. Our town seems to have come under a curse, and we are desperate to get it removed.")
            player("A curse? What sort of curse?")
            npc("Well first of all our fountain, which has served us for many years, suddenly dried up. We then started transporting water from the river, but what we carried would always have completely dried up by the time we")
            npc("got it back to the village.")
            goto("curse_menu")
        label("curse_menu")
            options(
                DialogueOption("water", "So what do you do for water now?"),
                DialogueOption("how", "Any idea how you got this curse?"),
                DialogueOption("end", "I'm sorry to hear of your plight, but I must be going."),
            )

        label("water")
            npc("Well it's tough. There is a guy who calls himself Ali the carter down in the market. He's from Pollnivneach, so the curse doesn't seem to have affected him. He's got a cart full of water which he's selling to the people here.")
            npc("Unfortunately in typical Pollnivneach style he's taking the opportunity to sell the water at outrageous prices because he knows we are desperate. Oh and Rokuh has developed something quite remarkable, called a choc ice")
            npc("which is helping people stay cool.")
            goto("curse_menu")

        label("how")
            npc("Well we think it was because we were negligent in our duty to protect a priest of Saradomin. He came to us a few weeks ago from the north and we welcomed him into our town. He taught us much of the wisdom of")
            npc("Saradomin. Then about a week ago, we found him dead by the river. It seems unlikely that it is coincidence we were then cursed. If you look around the town you might be able to find out more.")
            options(
                DialogueOption("yes", "Yes.", "Ok I will have a look around and see what I can do."),
                DialogueOption("end", "No.", "I'm sorry to hear of your plight, but I must be going."),
                title = "Start the Spirits of the Elid quest?",
            )

        label("yes")
            exec { player, _ -> if (stage(player) == 0) startQuest(player, Quests.SPIRITS_OF_THE_ELID) }
            npc("Good luck to you.")

        label("looking")
            npc("Well we've not fallen on the best of times here, but there are a few shops to look around and we have someone selling a marvelous new invention called a choc ice..")
            npc("Oh, and there's the old temple if you're interested in a bit of history.")

        label("menaphos")
            npc("Oh you don't want to go there. I hear rumours of plagues and the like.")
            player("Thanks for the warning, but I might go and investigate anyway.")

        label("working")
            npc("Many salutations to you sir, have you made any progress in uncovering the reasons for our curse yet?")
            options(
                DialogueOption("on_it", "I am working on it."),
                DialogueOption("again", "What was I meant to do again?"),
                DialogueOption("no_time", "I haven't really had the time to investigate."),
            )

        label("on_it")
            npc("Please try your best, that water salesman is not doing much good for the economy of our town.")

        label("again")
            npc("Look around this town, see if you can uncover any information to why we were cursed and how the curse might be lifted. I suspect that it might be because a priest of Saradomin died while staying at our town, but")
            npc("that isn't much help in getting the curse lifted and it is possible I'm wrong anyway.")

        label("no_time")
            npc("Well I hope somebody can find the time soon, the despair of the people of this town increases daily.")

        label("spirits")
            npc("Many salutations to you sir, have you made any progress in uncovering the reasons for our curse yet?")
            player("Yes I have made some progress. It is the doing of the water spirits at the source of the river.")
            npc("The Spirits of the Elid? I wasn't even sure if they weren't some old wives tale. Why would they do such a thing?")
            player("Did you by any chance throw away a statuette of the goddess Elidinis recently?")
            npc("Oh that old thing. Yeah, the priest of Saradomin said we should get rid of that. He said we should become followers of Saradomin, and therefore we wouldn't need it.")
            player("Well the spirits killed him for imparting that piece of advice about the statuette.")
            npc("Gasps!")
            player("Apparently this town was brought about by Elidinis on the promise that its people would follow her. People here have been waning in their belief of Elidinis for a while now.")
            player("It seems the casting away of the statue was the final straw.")
            npc("Ohh that's not so good if only we hadn't thrown the statue away, we wouldn't have this water problem then. He was a very convincing priest though. He worked many wonders, for example if he prayed hard enough")
            npc("he became impervious to arrows. The way of Saradomin did seem very appealing.")
            exec { player, _ -> if (getStatLevel(player, Skills.PRAYER) < 40) loadLabel(player, "where") }
            player("Oh but that's easy, I can pray to protect myself from arrows too.")
            npc("Then truly you are very powerful too!")
            goto("where")
        label("where")
            player("Where did you throw the statuette?")
            exec { player, _ -> SpiritsOfTheElid.setStage(player, CREVICE) }
            npc("Ohh there's a strange deep crevice in the desert to the west of here. We threw it down there. I don't know if it's lost forever or not.")
            player("Well it's worth a look anyway.")
            npc("If you could retrieve it for us we'll be very grateful. Even if it doesn't give us our water back, maybe it'll calm Shiratti down, she was not pleased at it being thrown away and she's been grumpy ever since.")

        label("crevice")
            npc("Have you had any luck retrieving our statuette yet?")
            options(
                DialogueOption("not_yet", "Not yet, but don't give up hope yet."),
                DialogueOption("threw", "Where did you say you threw it again?"),
            )

        label("not_yet")
            npc("Good luck, may Sarad.. errm I mean Elidinis guide you.")

        label("threw")
            npc("In a deep crevice to the west of this village.")

        label("sole")
            npc("Have you had any luck retrieving our statuette yet?")
            player("Err, well I have made some progress. I met a genie down the crevice. He told me that he would give me the statuette in exchange for your soul.")
            npc("What! That's just asking to much. So, he want's to have my soul when my time to die comes?")
            player("Well not exactly, he sort of basically said I should remove it with a knife.")
            npc("That's barbaric! I simply refuse. The price is too high. We'll just have to find other ways to get the town a good supply of water. Don't go bringing any knives near me.")

        label("knife")
            npc("What do you think you are doing?")
            player("Errm, I'm trying to remove your soul.")
            npc("What, have you lost your mind?")
            player("It's for the good of the village. I met a genie down the crevice. He told me that he would give me the statuette in exchange for your sole.")
            npc("That's barbaric! We'll just have to find other ways to get the town a good supply of water. Keep your knife away from me please.")

        label("shoes")
            npc(ChatAnim.ANGRY, "Hey, leave my shoes alone!")

        label("statuette")
            npc("Have you had any luck retrieving our statuette yet?")
            player("Yes I finally got it. I had to destroy a pair of your shoes though. A crazy genie wanted a sole off your shoe in return for the statuette. I think he got souls and soles confused.")
            npc("I suppose sacrificing a pair of shoes for the greater good of the town is reasonable. I don't begin to understand the ways of genies.")
            player("Yes I thought it best not to correct him. He's somewhat less dangerous than he might be if he's a collector of shoe soles.")
            npc("Anyway thanks for getting the statue back. You should take it to our temple and then we can see if our fountain starts working again.")

        label("lost")
            npc("Have you had any luck retrieving our statuette yet?")
            player("Well I did, but I lost it again.")
            npc("That is not so good. You had best refind it then. I tend to find in life things often return to where you first got them.")

        // not in the transcript: Awusah after the quest
        label("after")
            npc("Many salutations to you. Our fountain flows again, and the people of Nardah have you to thank for it.")

        label("end")
    }
}

/** Ghaslor the Elder (3029), the town's archivist: the river spirits and the ballad of Jareesh. */
class GhaslorDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (player.isMale) "man" else "lady") }

        label("man")
            npc("Good day to you young man.")
            goto("next")
        label("lady")
            npc("Good day to you young lady.")
            goto("next")
        label("next")
            exec { player, _ -> if (stage(player) in SPOKEN until COMPLETE) loadLabel(player, "progress") }
            options(
                DialogueOption("curse", "I am trying to find out the cause of this town's curse."),
                DialogueOption("things", "How are things?"),
            )

        label("curse")
            npc("Oh that's something which no one but the gods and the river spirits seem to know.")
            options(
                DialogueOption("spirits", "River spirits, what are they?"),
                DialogueOption("end", "Thanks for your help."),
            )

        label("spirits")
            npc("They're the guardians of the source of the river Elid, they'll know of our curse, seeing as it's related to water we bring from the river. It's said that nothing happens on the river that they don't know about.")
            player("So would it be possible for me to find these spirits and ask them what is going on?")
            npc("Ahh now the spirits are something which no one from here have seen in a good long time, certainly not in my lifetime, I don't think even in my own grandfather's lifetime.")
            npc("Most the younger people of this town don't even remember that the spirits even exist.")
            exec { player, _ ->
                when {
                    SpiritsOfTheElid.owns(player, BALLAD_ITEM) -> loadLabel(player, "have")
                    stage(player) < STARTED -> loadLabel(player, "thanks")
                }
            }
            npc("Here I have something around here somewhere which may be of interest to you.")
            npc("Aha yes here it is, the ballad of Jareesh. This tells of a previous quest to try and find the spirits.")
            exec { player, _ ->
                if (!SpiritsOfTheElid.owns(player, BALLAD_ITEM)) addItemOrDrop(player, BALLAD_ITEM)
                SpiritsOfTheElid.setStage(player, BALLAD)
            }
            item(Item(BALLAD_ITEM), "Ghaslor hands you a scroll.")
            goto("thanks")

        label("have")
            npc("You already have the ballad of Jareesh, which tells of a previous quest to try and find the spirits.")
            goto("thanks")
        label("thanks")
            player("Thank you very much for your help.")

        label("things")
            npc("Lousy, young people have no respect for their elders, there's too many confusing newfangled magic carpets and snake charmers around these days and now we don't even have any water.")
            player("Well I hope things pick up for you.")

        label("progress")
            npc("Any progress on uncovering the town's curse yet?")
            player("Yes some actually. I managed to speak to the river spirits you told me about.")
            npc("You actually managed to find them? I'm impressed. As I say - no one has seen them in many many years.")
            player("Yes the spirits told me that the town is cursed because you guys have thrown away a statuette to the goddess Elidinis.")
            npc("Ah yes I heard a group led by that Saradominist priest went into the shrine and removed the Statuette. It all seemed a bit unnecessary to me. Didn't realise it would curse us though.")
            npc("I have no idea what they did with it afterwards.")

        label("end")
    }
}

/** Shiratti the Custodian (3044) in the shrine, who keeps the ancestral key. */
class ShirattiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            when {
                stage in SPOKEN..DEAL -> loadLabel(player, "removed")
                stage == STATUETTE -> loadLabel(player, if (inInventory(player, STATUETTE_ITEM)) "got" else "lost")
            }
        }
        options(
            DialogueOption("curse", "I am trying to find out the cause of this town's curse."),
            DialogueOption("good_day", "Good day to you."),
            DialogueOption("building", "What is this building?"),
            DialogueOption("key", "What is that key on display?"),
        )

        label("curse")
            npc("Well with the moral standards of this town lately, I'm hardly surprised.")
            player("Why, what have they been up to?")
            npc("Nothing someone like you would understand.")

        label("good_day")
            npc("Be Careful in here and don't touch anything! There's some old and valuable artefacts around here. Careless outsiders.. you're always coming in and making a mess of things!")
            player("Ok calm down, I'm not going to touch anything.")
            npc("Yes, good don't.")

        label("building")
            npc("This is our local shrine to She.")
            player("What do you mean by She?")
            npc("Such ignorance! I suppose I should come to expect it. People are forgetting the old ways of the desert around here. But then.. What do those bureaucratic fools in Menaphos expect! If they're going to take so long to")
            npc("send us a new priestess of She. Do you know we haven't had one for five years now!")
            player("Errm you still haven't told me what you mean by She.")
            npc("She! Otherwise know as Elidinis, Goddess of growth and fertility, Lady of the river, Wife of Tumeken, Flower of the desert, Mother of Icthlarin.")
            player("That all sounds very confusing, I might just call her Elidinis for short.")

        label("key")
            npc("That's a very valuable artefact. Keep your hands off it.")
            player("..I just wanted to know what it did.")
            npc("That's the key to the holy chambers of the great and mighty Spirits of the Elid, and it's staying right there. There are other holy items about this building and keep your hands off them too, but most definitely keep your")
            npc("hands off the key. People already meddle too much with the affairs of the shrine.")

        label("removed")
            player("I'm told that a statuette was removed from this temple.")
            npc("Yes, that Saradominist priest brought a group of the villagers in here. Took it by force as far as I'm concerned. I'm not at all happy, standards have been slipping here for a while, but that was going too far.")
            npc("It's an insult to She!")
            player("Who?")
            npc("She! Elidinis! Goddess of growth and fertility! Lady of the River, Wife of Tumeken, Flower of the Desert. Mother of Icthlarin!")
            player("..Ah yes, that She. Well you're right, that would be an insult to Elidinis. In fact it seems that affront is what has brought the curse upon this village.")
            npc("Well you know I suspected that all along, but does anyone listen to me anymore? No! Well I'm impressed you've come to the same conclusion as me, maybe I underestimated you.")
            player("Er, why didn't you tell me about your suspicions when I was asking around about the curse then?")
            npc("I have to apologise. We've already had one outsider around stirring trouble, which caused this whole mess in the first place. I feared that you were coming to force your ways on us.")
            player("No I'm here to help.")
            npc("Well I'm grateful, anything you can do to find the statuette would be appreciated.")

        label("got")
            player("I have got the statuette.")
            npc("That is great news! I could kiss you, but they don't allow shrine custodians to engage in that sort of behaviour. You should put the statuette back on its plinth.")

        label("lost")
            player("Well I found the statuette, but I lost it again.")
            npc("That is not good. I hope you find it again so that we can be freed from this awful curse.")
    }
}

/**
 * The Spirits of the Elid: Nirrie (3023), Tirrie (3024) and Hallak (3025), who finish each other's sentences. Each
 * line is drawn with the speaker's own chat head whichever of them was clicked.
 */
class ElidSpiritsDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                stage <= CHANNELS -> "first"
                inInventory(player, STATUETTE_ITEM) && stage < COMPLETE -> "recovered"
                else -> "back"
            })
        }

        label("first")
            npc(NIRRIE, "What brings thee to our domain? It has been a long time since")
            npc(TIRRIE, "we have seen any of your kind. Thou art not even")
            npc(HALLAK, "one of the desert peoples!")
            goto("menu")
        label("menu")
            options(
                DialogueOption("wow", "Wow how do you finish each others sentences like that?"),
                DialogueOption("give", "Give Nardah its water back!"),
                DialogueOption("tough", "Yes, it wasn't so easy getting in here.", "Yes, it wasn't so easy getting in here. Why have you made it so tough? You must really not like guests."),
                DialogueOption("emissary", "I come as an emissary from the people of Nardah.", EMISSARY),
                DialogueOption("beings", "What manner of beings are you?"),
            )

        label("wow")
            npc(NIRRIE, "We are a gestalt entity. We each have our own body, but our minds")
            npc(TIRRIE, "are united and we all think as one. Well except when Hallak doth leaveth")
            npc(NIRRIE, "the toilet seat up.")
            npc(HALLAK, "That's the way it's meant to be!")
            npc(NIRRIE, "Ok we're a mostly gestalt entity. We each have own body, but")
            npc(HALLAK, "our minds are united, except for some little parts which aren't. We mostly")
            npc(TIRRIE, "think as one.")
            player("That doesn't really have the same ring to it.")
            goto("menu")

        label("give")
            npc(NIRRIE, "This little one doth come blundering into our abode making demands, with no thought for")
            npc(TIRRIE, "diplomacy or decorum.")
            goto("give_menu")
        label("give_menu")
            options(
                DialogueOption("emissary", "I come as an emissary from the people of Nardah", EMISSARY),
                DialogueOption("little", "Who are you calling little?"),
                DialogueOption("calm", "Just tell me what it takes to get Nardah some water."),
            )

        label("little")
            npc(NIRRIE, "You are little in power compared to us.")
            goto("give_menu")

        label("calm")
            npc(TIRRIE, "Thou shouldst calm down, getting worked up like that will not help thee.")
            options(
                DialogueOption("emissary", "I come as an emissary from the people of Nardah", EMISSARY),
                DialogueOption("leave", "Tell me what I need and I'll leave."),
                DialogueOption("nonsense", "I haven't time for this nonsense."),
            )

        label("leave")
            npc(TIRRIE, "Well maybe we're not that desperate for thee to leave.")
            options(
                DialogueOption("emissary", "I come as an emissary from the people of Nardah", EMISSARY),
                DialogueOption("annoyed", "Look you don't want me to get annoyed."),
                DialogueOption("nonsense", "I haven't time for this nonsense."),
            )

        label("annoyed")
            npc(NIRRIE, "That's a shame because thou art annoyed already.")
            options(
                DialogueOption("emissary", "I come as an emissary from the people of Nardah", EMISSARY),
                DialogueOption("very_annoyed", "Oh yes I'm annoyed, now give them their water."),
                DialogueOption("nonsense", "I haven't time for this nonsense."),
            )

        label("very_annoyed")
            npc(NIRRIE, "You know thou art really not skilled at diplomacy.")
            options(
                DialogueOption("emissary", "I come as an emissary from the people of Nardah", EMISSARY),
                DialogueOption("nonsense", "I haven't time for this nonsense."),
            )

        label("nonsense")
            npc(NIRRIE, "Well we know ye mortals are always in a rush with")
            npc(TIRRIE, "your very busy little lives. We'd better let thee get on. We")
            npc(HALLAK, "enjoyed thy visit.")
            goto("end")

        label("tough")
            npc(NIRRIE, "We are powerful spirits with direct contact to the great goddess Elidinis, we do not need to be bothered by the trifles of")
            npc(TIRRIE, "each and every human. This way only those of much resource and intellect, may gain audience with us.")
            goto("menu")

        label("emissary")
            npc(NIRRIE, "How unusual, that the one who would come unto us on this issue isn't even from Nardah. Yes, it was indeed we")
            npc(HALLAK, "who have withheld their water from them.")
            player("Was this due to the death of the Saradominist priest as the towns people think?")
            npc(NIRRIE, "No that also was our doing!")
            npc(HALLAK, "He did not respect our ways and the ways of the desert! He did not respect the ways of Elidinis!")
            npc(NIRRIE, "He came preaching the ways of Saradomin. Which is all well and good, but he also did turneth them from the path of the desert gods, especially Elidinis. Elidinis is happy to share the worship of followers, indeed Elidinis")
            npc(NIRRIE, "was allied with Saradomin many ages past. Saradominist mages even gave us those golems you met as a diplomatic gesture, so you can see we have been on good terms. However this is an outrage.")
            goto("emissary_menu")
        label("emissary_menu")
            options(
                DialogueOption("anything", "Is there anything they can do to get their fountain working again?"),
                DialogueOption("stopped", "Hey you've stopped finishing each others sentences.", "Hey you've stopped finishing each others sentences!"),
                DialogueOption("towns", "Don't many other towns not follow Elidinis though?", "Don't many other towns not follow Elidinis though? Why pick on Nardah specifically?"),
            )

        label("stopped")
            npc(NIRRIE, "That seems to be something which happens when we get emotional")
            npc(HALLAK, "We are")
            npc(TIRRIE, "calmer now though.")
            goto("emissary_menu")

        label("towns")
            npc(TIRRIE, "This is the truth, but there is more to the story than that. The answers")
            npc(HALLAK, "lie in the story of Nardarine. Wouldst thou likest to hear the telling of this tale? It is not a short one.")
            options(
                DialogueOption("story", "Yes I would like to hear this story."),
                DialogueOption("anything", "Is there anything they can do to get their fountain working again?"),
            )

        label("story")
            npc(TIRRIE, "Nardarine came from a town towards the north side of the desert which does not exist today. This was in the third age in the time thou callest")
            npc(HALLAK, "the God Wars. Her town was once controlled by Saradomin, but there was a great battle there between Saradominist and Zamorakian forces which pretty much levelled the town")
            npc(NIRRIE, "to the ground. Most of the human citizens perished. Nardarine had the wisdom to escape into the desert before the fighting got really serious and thus survived. However she found herself wandering lost and alone in")
            npc(TIRRIE, "the desert. She prayed to Saradomin for help, but Saradomin was too concerned with the loss of a strategic outpost to worry about the fate of one small human. Nardarine had wandered towards the realm of")
            npc(HALLAK, "the Menaphite God Pantheon. Elidinis heard the prayers of Nardarine, she took pity on the wandering human and came unto her with water. 'Oh great goddess' exclaimed Nardarine 'I wish not to be involved more in")
            npc(NIRRIE, "the wars of the gods for they have caused me so much hardship already, I wish only for a quiet life somewhere'. Elidinis replied 'I will grant this unto thee on the condition that thou swearest to forever pay fealty and")
            npc(TIRRIE, "homage to me and I grant this also unto thine descendents as long as they too will pay an oath of fealty and homage to me'. Nardarine said 'If you would grant me a safe home, with a")
            npc(HALLAK, "supply of food and water, then I would surely do this for it is more than any other God would seem to do for me'. Then Elidinis made")
            npc(NIRRIE, "a spring of water appear at Nardarines feet and brought stone from below the sand so that she")
            npc(TIRRIE, "might have something to build with. She called forth camels which have many uses and taste good in kebabs. She then provided Nardarine with a statuette in her image to worship. Nardarine built up her home. Over")
            npc(HALLAK, "time more refugees from the God Wars found Nardarine's home. Nardarine let them stay with her as long as they did make the same oath as her. Hence the town of Nardah was born and Nardarine lived the rest")
            npc(NIRRIE, "of her days in the peacefulness that she craved. The oath was passed down the generations for many ages, but now seemeth to be forgotten. Now maybe thou canst see why we are not best pleased.")
            player("That does make some sense.")
            player("Is there anything they can do to get their fountain working again?")
            goto("anything")
        label("anything")
            exec { player, _ -> SpiritsOfTheElid.setStage(player, SPOKEN) }
            npc(NIRRIE, "I do not know. The Saradominist priest persuaded the people of Nardah to throw away a statuette of Elidinis which was in the temple. As long as they do not have that image of Elidinis to pray to, then we must consider")
            npc(NIRRIE, "them turned away from her and the curse shalt stand.")
            player("Well that's all very interesting, I wonder what the people of Nardah will think of this.")
            goto("end")

        label("beings")
            npc(NIRRIE, "We are the spirits of the river Elid, many ages ago we used to be mindless wandering spirits, with little mind or purpose, we were here even in the first age. Then great Elidinis came to the desert and bound us to her")
            npc(NIRRIE, "river, we've")
            npc(TIRRIE, "become one with the river and over the centuries become full of the power of Elidinis that was in her river. We are now her trusted guardians of the Elid, we can control the river and anything which happens")
            npc(TIRRIE, "near the river we know about.")
            options(
                DialogueOption("wow", "Wow how do you finish each others sentences like that?"),
                DialogueOption("give", "Give Nardah its water back!"),
                DialogueOption("tough", "Yes, it wasn't so easy getting in here.", "Yes, it wasn't so easy getting in here. Why have you made it so tough? You must really not like guests."),
                DialogueOption("emissary", "I come as an emissary from the people of Nardah.", EMISSARY),
                DialogueOption("elidinis", "Tell me more of Elidinis."),
            )

        label("elidinis")
            npc(NIRRIE, "Elidinis is one of a group of gods, known as the Menaphite Pantheon. She is the wife of their leader Tumeken. She is the Menaphite goddess of growth and fertility, and goddess of the river.")
            options(
                DialogueOption("wow", "Wow how do you finish each others sentences like that?"),
                DialogueOption("give", "Give Nardah its water back!"),
                DialogueOption("emissary", "I come as an emissary from the people of Nardah.", EMISSARY),
            )

        label("back")
            npc(HALLAK, "Thou art back already?")
            options(
                DialogueOption("back_give", "Give Nardah its water back!"),
                DialogueOption("cool", "Yes, it's nice and cool here."),
                DialogueOption("need", "What did the townspeople need to do again?"),
            )

        label("back_give")
            npc(HALLAK, "I thought we had been through this already. You are not in any position to make such demands. As long as they do not have their statuette of Elidinis to pray to, then we")
            npc(TIRRIE, "must consider them turned away from her and the curse shalt stand.")
            goto("end")

        label("cool")
            npc(HALLAK, "That it is, praise the power of Elidinis.")
            goto("end")

        label("need")
            npc(NIRRIE, "As long as they do not have their statuette of Elidinis to pray to, then we")
            npc(TIRRIE, "must consider them turned away from her and the curse shalt stand.")
            goto("end")

        label("recovered")
            player("I have recovered the statuette of Elidinis.")
            npc(NIRRIE, "That's all well and good, but I think thou should give it to the Nardah townspeople, for")
            npc(TIRRIE, "they hath been cursed and not thee.")

        label("end")
    }

    private companion object {
        const val EMISSARY = "I come as an emissary from the people of Nardah. Their fountain has dried up and water they bring from the river dries up. What advice can you give on this matter?"
    }
}

/** The crevice genie of Nardah (3022), who has the statuette and wants the mayor's "soul". */
class CreviceGenieDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            when {
                stage == DEAL -> loadLabel(player, if (inInventory(player, SOLE)) "trade" else "waiting")
                stage == STATUETTE && !SpiritsOfTheElid.owns(player, STATUETTE_ITEM) -> loadLabel(player, "lost")
            }
        }
        npc("I am a mighty and powerful genie. Why do you come here? Speak now or I'll have to think of something exceedingly nasty to do to you.")
        options(
            DialogueOption("statue", "I'm after a statue that was thrown down here.", optionIf = ::seeking),
            DialogueOption("wish", "You're a genie, grant me a wish."),
            DialogueOption("dark", "Why are you sitting here in the dark?"),
            DialogueOption("looking", "I'm just looking around."),
        )

        label("statue")
            npc("Ahh yes someone did drop a statue on my head recently. Very nice workmanship, looks quite old and valuable too. I'm surprised someone threw it away!")
            npc("I have accepted it as a gift as they clearly respect my terrible powers. They seek to keep me at bay by giving me valuables.")
            options(
                DialogueOption("deal", "Maybe I can make a deal for it?", "Maybe I can make a deal for the statuette?"),
                DialogueOption("not_sure", "I'm not sure they know you're down here."),
            )

        label("not_sure")
            npc("Silence cur! They fear and respect me and that's an end to it.")
            player("Maybe I can make a deal for the statuette?")
            goto("deal")
        label("deal")
            npc("Hmm a deal eh? I think we can come to some sort of arrangement. I'll give you the valuable statuette in return for, let me think ....")
            npc("How about I give you the statue in exchange for the sole of the mayor of Nardah?")
            goto("deal_menu")
        label("deal_menu")
            options(
                DialogueOption("harsh", "Isn't that a little harsh?"),
                DialogueOption("soul", "How am I meant to remove someone's soul?"),
                DialogueOption("agree", "Ok I agree to the deal.", skipPlayer = true),
                DialogueOption("no_way", "No way am I agreeing to that."),
            )

        label("harsh")
            npc("I wouldn't have said so. It seems a perfectly reasonable thing to request to me. I can think of many things a lot worse I could have asked for.")
            goto("deal_menu")

        label("soul")
            npc("Oh that's easy. In my experience soles are very easy to remove with just a knife.")
            goto("deal_menu")

        label("agree")
            exec { player, _ -> SpiritsOfTheElid.setStage(player, DEAL) }
            player("Ok I agree to the deal.")
            goto("end")

        label("no_way")
            npc("Ah well it's your loss. No sole, then no statuette.")
            goto("end")

        label("wish")
            npc("Not all genies are goody two shoes who go round granting wishes. It's something that my pathetic brother does to make people like him, but that's not my style.")
            npc("I like to think of myself more as an evil and scary sort of genie, who people talk about in hushed and fearful tones.")
            goto("wish_menu")
        label("wish_menu")
            options(
                DialogueOption("scary", "Well you seem quite scary."),
                DialogueOption("statue", "I'm after a statue that was thrown down here.", optionIf = ::seeking),
                DialogueOption("dark", "Why are you sitting here in the dark."),
                DialogueOption("off", "Well I must be off now."),
            )

        label("scary")
            npc("Why thank you, I put a lot of effort into my terrifyingness.")
            npc("Wait! Did you say quite scary? I'll have you know I am VERY scary!")
            player("Erm yes that's what I meant.")
            goto("wish_menu")

        label("off")
            npc("Yes, run. Ruuuun in fear of.. The crevice genie of Nardah! Muhahaha!")
            goto("end")

        label("dark")
            npc("Two reasons really. Firstly, I can see in the dark, so light or dark makes little difference to me.")
            npc("Lastly, I gather it's normal for powerful terrifying creatures to lurk around in dark caves, so I found this one to lurk in myself, nice isn't it?")
            goto("dark_menu")
        label("dark_menu")
            options(
                DialogueOption("snakes", "Very pleasant, the snakes are a nice touch."),
                DialogueOption("statue", "I'm after a statue that was thrown down here.", optionIf = ::seeking),
                DialogueOption("wish", "You're a genie, grant me a wish."),
                DialogueOption("off", "Well I must be off now."),
            )

        label("snakes")
            npc("Why do I get the sense that I'm not being taken seriously here? Please try to remember I am very dangerous and not to be trifled with.")
            goto("dark_menu")

        label("looking")
            npc("I don't know about that. I can't have just anybody traipsing in here. I have a reputation to keep you see.")
            npc("Actually I'll tell you what, you can hang around here for a bit, but be sure to spread the word about what a terrifying experience you had when you ran into... The crevice genie of Nardah!")
            player("...Ok I think I can manage that.")
            goto("end")

        label("waiting")
            npc("Do you have the sole of Awusah, so that we can make our trade?")
            goto("waiting_menu")
        label("waiting_menu")
            options(
                DialogueOption("soul_again", "How am I meant to remove someone's soul?"),
                DialogueOption("working", "I'm still working on it."),
                DialogueOption("not_easy", "No, it's not an easy thing to get."),
            )

        label("soul_again")
            npc("Oh that's easy. In my experience soles are very easy to remove with just a knife.")
            goto("waiting_menu")

        label("working")
            npc("Well no rush, I quite like the statuette too.")
            goto("end")

        label("not_easy")
            npc("Haha, even a pathetic human should be able to manage to get another human's sole.")
            goto("end")

        label("trade")
            npc("Do you have the sole of Awusah, so that we can make our trade?")
            player("Yes I have it here.")
            exec { player, _ -> swap(player) }
            npc("Ah excellent, here's the statuette then.")
            item(Item(STATUETTE_ITEM), "You trade the sole for the statuette.")
            player("So um, why do you need part of Awusah's footwear anyway? I hope you're not going to do some nasty magic on his feet or something.")
            npc("I hadn't thought of that. I just read that a lot of the most powerful beings are collecting soles these days. I haven't really got many yet though. You provided me with an opportunity to expand my collection.")
            goto("end")

        label("lost")
            player("I have lost my statuette.")
            npc("Well fortunately for you, I am a mighty and powerful genie and managed to reacquire it. I will give it to you for another sole.")
            exec { player, _ -> if (!inInventory(player, SOLE)) loadLabel(player, "no_sole") }
            player("Yes I have one here.")
            exec { player, _ -> swap(player) }
            npc("Ah excellent here's the statuette then.")
            item(Item(STATUETTE_ITEM), "You trade the sole for the statuette.")
            npc("It's good doing business with you again.")
            goto("end")

        label("no_sole")
            player("I will go and get one then.")
            npc("Great! Another one for my collection.")

        label("end")
    }

    private fun seeking(player: Player, @Suppress("UNUSED_PARAMETER") npc: NPC) = stage(player) == CREVICE

    private fun swap(player: Player) {
        if (!removeItem(player, SOLE)) return
        addItemOrDrop(player, STATUETTE_ITEM)
        SpiritsOfTheElid.setStage(player, STATUETTE)
    }
}

/**
 * Ali the Carter (3030) while the curse lasts: his water call and the curse. Before and after the quest the older
 * plugin (AliTheCarter) speaks for him. The buy branch is "quest=no" in the transcript, so its price and lines are
 * the older plugin's.
 */
class AliCurseDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Water, water get your fresh water here, 1000 coins a waterskin, a bargain in these difficult times.")
        options(
            DialogueOption("dear", "That's extortionate! Why so much?"),
            DialogueOption("buy", "Ok, I'll buy some!"),
            DialogueOption("end", "I think I'll give it a miss."),
        )

        label("dear")
            npc("Well it's the cheapest water you'll find in this town.")
            player("Would you happen to know anything about the curse?")
            npc("Yes the people round here can't seem to get the water themselves. It's an ideal business opportunity for one such as myself.")
            player("It does seem to be slightly exploiting their unfortunate situation.")
            npc("I don't see it like that. Without me they'd be in even more of a mess. I'm doing them a favour and in true Pollnivneachian spirit making a profit along the way.")
            goto("end")

        label("buy")
            exec { player, _ ->
                if (removeItem(player, Item(995, 1000))) { addItemOrDrop(player, 1823); loadLabel(player, "end") }
            }
            player("Err, I seem to not have enough gold.")
            npc("Too bad, friend.")

        label("end")
    }

    companion object {
        @JvmStatic fun talk(player: Player, npc: NPC): Boolean {
            if (!inQuest(player)) return false
            DialogueLabeller.open(player, AliCurseDialogue(), npc)
            return true
        }
    }
}

/**
 * The townspeople asked about the curse: Garai (3033), Nkuku (3032), Usi (3031), and Habibah, Meskhenet and Zahra
 * (3034 to 3036). Before the spirits they know nothing; after, they say what became of the statue.
 */
class TownspersonDialogue(private val who: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val after = stage(player) >= SPOKEN
            loadLabel(player, (if (after) "statue_" else "curse_") + when (who) {
                SpiritsOfTheElidListeners.GARAI -> "garai"
                SpiritsOfTheElidListeners.NKUKU -> "nkuku"
                SpiritsOfTheElidListeners.USI -> "usi"
                else -> "hmz"
            })
        }

        label("curse_garai")
            player("Hi, I am trying to find the cause of the curse on your town.")
            npc("What curse is that?")
            player("Don't you know? The curse that has stopped your fountain working and made all the water dry up when you bring it back from the river?")
            npc("Ohh that's because of a curse? I didn't think of that.")
            player("So any ideas about the cause of the curse?")
            npc("Absolutely none.")
            goto("end")

        label("curse_nkuku")
            player("Hi, I am trying to find the cause of the curse on your town.")
            npc("It's terrible isn't it. Surely it is because we let the holy Saradominist priest die.")
            goto("end")

        label("curse_usi")
            player("Hi, I am trying to find the cause of the curse on your town.")
            npc("Well I think that's what everyone wants to know.")
            goto("end")

        label("curse_hmz")
            player("Hi, I am trying to find the cause of the curse on your town.")
            npc("Ah I see. Awusah has enlisted your help?")
            player("Yes he has.")
            npc("Well, I really don't know why it might have happened. Maybe Ghaslor has some ideas. He's very wise and old and is the town's archivist. He lives in the northeast corner of town.")
            goto("end")

        label("statue_garai")
            player("I heard the people of Nardah threw their statue of Elidinis away.")
            npc("Did they? What did they want to go and do a thing like that for?")
            player("A Saradominist priest who was staying here told them too.")
            npc("There was a Saradominist priest here?")
            player("You don't seem to notice much. Do you even live here?")
            npc("Yes, I just don't get out that much.")
            goto("end")

        label("statue_nkuku")
            player("I heard the people of Nardah threw their statue of Elidinis away.")
            npc("Yes, we did. We follow Saradomin now, so we had no use for it.")
            player("But the spirits of the Elid have cursed Nardah for throwing the statue away. Where did you throw it?")
            npc("I don't believe you. I am not going to be swayed into thinking that was the wrong thing to do.")
            goto("end")

        label("statue_usi")
            player("I heard the people of Nardah threw their statue of Elidinis away.")
            npc("Yep we did. Bit of spring cleaning.")
            player("Where did it go?")
            npc("I don't remember exactly now. Awusah might know.")
            goto("end")

        label("statue_hmz")
            player("I heard the people of Nardah threw their statue of Elidinis away.")
            npc("Yes that's correct. Why do you ask?")
            player("I've found out that action seems to have caused this town's curse.")
            npc("Well, I guess that would be logical conclusion. I don't really know where the statue was thrown. Awusah might know.")

        label("end")
    }

    companion object {
        /** True when this quest had something to say; the person's own talk follows otherwise. */
        @JvmStatic fun answer(player: Player, npc: NPC): Boolean {
            if (!inQuest(player)) return false
            DialogueLabeller.open(player, TownspersonDialogue(npc.id), npc)
            return true
        }
    }
}

/** Awusah and Ghaslor's older plugins hand their whole talk to this quest. */
object SpiritsOfTheElidTalk {
    @JvmStatic fun awusah(player: Player, npc: NPC): Boolean { DialogueLabeller.open(player, AwusahDialogue(), npc); return true }
    @JvmStatic fun ghaslor(player: Player, npc: NPC): Boolean { DialogueLabeller.open(player, GhaslorDialogue(), npc); return true }
    /** Rokuh's fourth option while the curse lasts. */
    @JvmStatic fun rokuhAsks(player: Player): Boolean = inQuest(player)
}

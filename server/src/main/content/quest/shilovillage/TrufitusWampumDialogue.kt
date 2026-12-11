package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_SHOW_BELT
import core.api.removeItem
import core.api.setQuestStage
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * Using the Wampum belt on Trufitus
 * Items.WAMPUM_BELT_625
 */

class TrufitusWampumDialogue : DialogueLabeller() {
    override fun addConversation() {
        label("start")
        item(Item(Items.WAMPUM_BELT_625), "You show Trufitus the Wampum belt, he studies it for a long time.")
        npc("Hello Bwana, this message from Mosol Rei bears bad news... Yes, things do look very bad indeed.")
        options(
            DialogueOption("whatrash", "What do you know about Rashiliyia?"),
            DialogueOption("legend", "Mosol Rei said something about a legend?"),
        )

        label("whatrash")
        npc("Hmmm, it's been a long time since I heard that name. Rashiliyia is the Queen of the Undead. And a more fearsome enemy you will be unlikely to find.")
        npc("I fear that you bring me news that she has returned to plague us once again? Alas I know of no weakness that she has.")
        options(
            DialogueOption("hopeless", "So there is nothing we can do?"),
            DialogueOption("evac", "Should I start to evacuate the island?"),
            DialogueOption("legend", "Mosol Rei said something about a legend?"),
        )

        label("hopeless")
        npc("Not that I can think of.")
        options(
            DialogueOption("ohok", "Oh, ok!"),
            DialogueOption("evac", "Should I start to evacuate the Island?"),
        )

        label("ohok")
        npc("Yes, it's a bit sad really, I liked that village.")
        line("Trufitus seems deeply touched...")
        npc("Well, I hope you will excuse me, but I need to get back to my studies.")
        goto("end")

        label("evac")
        npc("Yes, that may be a good idea. Many people could die! If only there was a way to defeat her!")
        options(
            DialogueOption("legend", "Mosol Rei said something about a legend?"),
            DialogueOption("pack", "Will you pack your things now?"),
        )

        label("pack")
        npc("I will wait and see what will happen. Maybe Rashiliyia does not have the power to strike too far from her resting place? But there are many things that I need to do now.")
        options(
            DialogueOption("rest", "Is her resting place important?"),
            DialogueOption("ohok", "Oh, ok!"),
        )

        label("rest")
        npc("I believe it is! It might be that her physical remains are the focal point of her supernatural powers.")
        npc("It is said that many years ago, a group of adventurers once infiltrated her tomb to try to rid the world of Rashiliyia.")
        npc("These adventurers reported seeing a wraith- like creature.")
        npc("Although the adventurers disturbed Rashiliyia's bones, they were not able to properly sanctify them. And this is the most likely reason why she still plagues us today.")
        npc("Of course, she only has to order one of her minions to move her bones and she can quite quickly and easily set up a new headquarters anywhere and continue to launch her plague of undead.")
        options(
            DialogueOption("minions", "What are minions?"),
            DialogueOption("onions", "What are onions?"),
            DialogueOption("weakness", "Does she have any weaknesses?"),
        )

        label("minions")
        npc("Minions are the fiendish undead creatures that she controls. She has very few living worshippers, but they need to be dealt with at some point.")
        options(
            DialogueOption("thx", "Thanks for the information!"),
            DialogueOption("weakness", "Does she have any weaknesses?"),
        )

        label("onions")
        npc("Surely you mean Minions?")
        player("Yes of course, I mean Minions, what made you think I said Onions?")
        line("Trufitus frowns at you but continues about...minions...") // lmao
        npc("Minions are the fiendish undead creatures that Rashiliyia controls. She has very few living worshippers, but they need to be dealt with at some point.")
        npc("Usually a strong creature of some sort will be guarding the bones and it is not to be tackled lightly.")
        options(
            DialogueOption("thx", "Thanks for the information!"),
            DialogueOption("weakness", "Does she have any weaknesses?"),
        )

        label("weakness")
        npc("I am not sure, but the legend about her certainly is long. It's a pity that the temple of Ah Za Rhoon has crumbled as there may be some clues that could help us to defeat her.")
        npc("I think the largest problem will be in locating her resting place.")
        options(
            DialogueOption("ahzawhat", "Why was it called Ah Za Rhoon?"),
            DialogueOption("rest", "Is her resting place important?"),
        )

        label("legend")
        npc("Ah, yes, there is a legend, but it is lost in the mist of antiquity...")
        npc("The last place to hold any details regarding this mystery was in the temple of Ah Za Rhoon....and that has long since vanished... it crumbled into dust...")
        options(
            DialogueOption("ahzawhat", "Why was it called Ah Za Rhoon?"),
            DialogueOption("templedeets", "Do you know anything more about the temple?"),
        )

        label("ahzawhat")
        npc("It is from an ancient language. The direct translation is... 'Magnificence floating on water'. But my research makes me believe that the temple was built on land.")
        npc("And most likely between large bodies of water, for", "example large lakes. However, many people have searched", "for the temple, and have failed. I would hate to see", "you waste your time on a pointless search like that.")
        options(
            DialogueOption("thx", "Thanks for the information!"),
            DialogueOption("templedeets", "Do you know anything more about the temple?"),
            DialogueOption("adventuretime", "I am going to search for Ah Za Rhoon!"),
            DialogueOption("pity", "It's a pity that I can't search for Ah Za Rhoon now."),
        )

        label("thx")
        npc("What information?")
        player("About Ah Za Rhoon and where it is.")
        line("Trufitus looks at you blankly...")
        npc("Hmmm, well, you are welcome Bwana.")
        options(
            DialogueOption("templedeets", "Do you know anything more about the temple?"),
            DialogueOption("adventuretime", "I am going to search for Ah Za Rhoon!"),
            DialogueOption("pity", "It's a pity that I can't search for Ah Za Rhoon now."),
        )

        label("pity")
        npc("Well, I understand. Perhaps you can search for it another time? Come back when you think you're ready. Excuse me now won't you while I return to my studies.")
        goto("end")

        label("adventuretime")
        npc("What?! You must be crazy! That place has passed into myth and legend, it has been buried under rubble for years. It's most likely buried 20 men deep, and that's if you can actually find it.")
        npc("Are you sure you're going to go and look for it? I may be able to do some research into this if you agree. Only I don't want to waste my time if you're not serious about this!")
        options(
            DialogueOption("yes", "Yes, I will seriously look for Ah Za Rhoon and I'd appreciate your help."), // authentically seems to run about off the screen
            DialogueOption("no", "Actually, now it comes to it, I'm having second thoughts."),
        )

        label("yes")
        npc("Ok then Bwana, good luck with your quest, and", "remember to stock up well with adventuring supplies", "before setting off. You never know how useful some", "fairly ordinary things might be when you're")
        npc("adventuring.")
        npc("I'll hold on to this Wampum belt for you for the time being. I'll give it back to you when we have completed this quest.")
        exec { player, _ ->
            if (removeItem(player, Items.WAMPUM_BELT_625)) {
                setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_SHOW_BELT)
            }
        }
        goto("end")

        label("no")
        npc("Well, I understand. Perhaps you can search for it another time? Come back when you think you're ready. Excuse me now won't you while I return to my studies.")
        goto("end")

        label("templedeets")
        npc("Not much... I would say that is about it...")
        npc("Even the great priest Zadimus who built the temple did not survive. Some say that Rashiliyia caused the temple to collapse.")
        npc("She was angry at Zadimus for not returning her affections. She was a great sorceress even before they met.")
        options(
            DialogueOption("moar", "Tell me more."),
            DialogueOption("traps", "Are there any traps there?"),
            DialogueOption("thx", "Thanks for the information!"),
        )

        label("moar")
        npc("I don't know anymore. You're very demanding aren't you!")
        options(
            DialogueOption("thx", "Thanks for the information!"),
            DialogueOption("templedeets", "Do you know anything more about the temple?"),
            DialogueOption("adventuretime", "I am going to search for Ah Za Rhoon!"),
            DialogueOption("pity", "It's a pity that I can't search for Ah Za Rhoon now."),
        )

        label("traps")
        npc("How am I supposed to know? A lot of what I know is most probably wrong but some of it seems right to me. Excuse me but I must get back to my studies.")
        goto("end")
    }
}
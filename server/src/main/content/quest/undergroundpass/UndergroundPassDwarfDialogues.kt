package content.quest.undergroundpass

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items
import content.quest.undergroundpass.UndergroundPass.Companion.ATTR_GAUNTLETS
import content.quest.undergroundpass.UndergroundPass.Companion.ATTR_KAMEN_FOOD
import content.quest.undergroundpass.UndergroundPass.Companion.ATTR_NILOOF_FOOD
import content.quest.undergroundpass.UndergroundPass.Companion.COMPLETE
import content.quest.undergroundpass.UndergroundPass.Companion.DOORS_OPEN
import content.quest.undergroundpass.UndergroundPass.Companion.HAVE_DOLL
import content.quest.undergroundpass.UndergroundPass.Companion.MET_NILOOF

/**
 * The dwarves of the outpost in Iban's lair: Niloof (the witch, food, and the doll if it was lost), Kamen (the brew
 * and the food he sells) and Klank (his gauntlets). Lines are the 2008 video transcript with the OSRS transcript for
 * the later talks. Registered in [UndergroundPassDialogues].
 */
class NiloofDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = UndergroundPass.stage(player)
            when {
                stage <= DOORS_OPEN -> loadLabel(player, "first")
                stage >= COMPLETE -> loadLabel(player, "complete")
                stage < HAVE_DOLL -> loadLabel(player, "again")
                !UndergroundPass.hasDoll(player) -> loadLabel(player, "lost_doll")
                else -> loadLabel(player, "have_doll")
            }
        }

        label("first")
            npc(ChatAnim.OLD_DISTRESSED, "Back away! Back away! ....Wait. ... You're human!")
            player("That's right, I'm on a quest for King Lathas. We need to find a way through these caverns.")
            npc(ChatAnim.OLD_NORMAL, "Ha ha, listen up. We came here as miners decades ago, completely unaware of the evil that lurked here. There's no way through, not while Iban still rules. He controls the gateway, the only way to the other side.")
            player(ChatAnim.ASKING, "What gateway?")
            npc(ChatAnim.OLD_NORMAL, "It once stood as the 'Well of Voyage'. A gateway to the West. Now Iban's moulded it into a pit of the damned, a portal to Zamorak's darkest realms.")
            npc(ChatAnim.OLD_NORMAL, "He sends his followers there, never to return. Only once Iban is destroyed can the well be restored.")
            player(ChatAnim.ASKING, "But how?")
            npc(ChatAnim.OLD_NORMAL, "If I knew, I would have slain him already. Seek out the Witch, his guide, his only confidante. Only she knows how to rid us of Iban.")
            npc(ChatAnim.OLD_NORMAL, "She lives on the platforms above, we dare not go there. Here, take some food to aid your journey.")
            exec { player, _ ->
                if (getAttribute(player, ATTR_NILOOF_FOOD, false)) {
                    loadLabel(player, "first_thanks")
                } else if (freeSlots(player) < 4) {
                    loadLabel(player, "first_no_room")
                } else {
                    addItem(player, Items.SALMON_329, 2)
                    addItem(player, Items.MEAT_PIE_2327, 2)
                    setAttribute(player, ATTR_NILOOF_FOOD, true)
                }
            }
            item(Item(Items.SALMON_329), Item(Items.MEAT_PIE_2327), "Niloof gives you some food.")
            goto("first_thanks")

        label("first_no_room")
            item(Item(Items.SALMON_329), Item(Items.MEAT_PIE_2327), "Niloof tries to give you some food but you don't have enough room for it.")
            goto("first_thanks")

        label("first_thanks")
            player(ChatAnim.HAPPY, "Thanks Niloof, take care.")
            exec { player, _ -> UndergroundPass.setStage(player, MET_NILOOF) }
            npc(ChatAnim.OLD_NORMAL, "You too.")

        label("again")
            player("Hello.")
            npc(ChatAnim.OLD_NORMAL, "You're brave to come to this place. Not many survive down here.")
            player("As I can see.")
            npc(ChatAnim.OLD_NORMAL, "Don't stay too long traveller. Iban's calls will soon penetrate your delicate human mind.")
            npc(ChatAnim.OLD_NORMAL, "You'll also become one of his minions... You must go and find the witch Kardia. She holds the secret to Iban's destruction. She lives on the platforms above.")

        label("have_doll")
            player("Niloof, I found the witch's house.")
            npc(ChatAnim.OLD_NORMAL, "And...?")
            player("I found a strange doll.")
            item(Item(Items.DOLL_OF_IBAN_1492), "You show the doll to Niloof.")
            npc(ChatAnim.OLD_NORMAL, "Ah, I've heard about these dolls. This here be dark magic traveller. They say the witch resurrected Iban from death. She must have used this doll to do it.")
            npc(ChatAnim.OLD_NORMAL, "If this doll created Iban, it can also be his end. Find out what process the witch used to revive him and reverse it. Once that's done, cast it into the Well of Voyage. Iban will be destroyed with it.")
            player(ChatAnim.ASKING, "Where is the well?")
            npc(ChatAnim.OLD_NORMAL, "On the platforms above. Within Iban's foul temple.")

        label("lost_doll")
            player("Hi Niloof.")
            npc(ChatAnim.OLD_HAPPY, "Traveller, thank the stars you're still around! I thought your time had come.")
            player("I've still a few years in me yet.")
            npc(ChatAnim.OLD_NORMAL, "I found something I think you need traveller...")
            player(ChatAnim.ASKING, "The doll?")
            npc(ChatAnim.OLD_NORMAL, "I found it while slaying some of the soulless. Here you go.")
            exec { player, _ ->
                if (freeSlots(player) == 0) {
                    loadLabel(player, "doll_no_room")
                } else {
                    addItem(player, Items.DOLL_OF_IBAN_1492)
                    if (inInventory(player, Items.HISTORY_OF_IBAN_1494)) loadLabel(player, "doll_given")
                }
            }
            item(Item(Items.DOLL_OF_IBAN_1492), "Niloof gives you the doll.")
            npc(ChatAnim.OLD_NORMAL, "I found this old book as well. It seems to detail how Iban was resurrected. It might hold the information you need to destroy him.")
            exec { player, _ ->
                if (freeSlots(player) == 0) {
                    loadLabel(player, "book_no_room")
                } else {
                    addItem(player, Items.HISTORY_OF_IBAN_1494)
                }
            }
            item(Item(Items.HISTORY_OF_IBAN_1494), "Niloof gives you a book.")
            npc(ChatAnim.OLD_NORMAL, "Good luck to you, you'll need it.")
            player("Take care Niloof.")

        label("doll_given")
            item(Item(Items.DOLL_OF_IBAN_1492), "Niloof gives you the doll.")

        label("doll_no_room")
            item(Item(Items.DOLL_OF_IBAN_1492), "Niloof tries to give you the doll but you don't have enough room for it.")

        label("book_no_room")
            item(Item(Items.HISTORY_OF_IBAN_1494), "Niloof tries to give you a book but you don't have enough room for it.")

        label("complete")
            player("Hi Niloof.")
            npc(ChatAnim.OLD_HAPPY, "Traveller, thank the stars you're still around! I thought your time had come.")
            player("I've still a few years in me yet. So what are you still doing down here?")
            npc(ChatAnim.OLD_NORMAL, "Well with Iban and his lot gone, we've been left with a great cavern filled with resources. We thought we'd actually do what we came here for and get mining.")
            player("Fair enough. Well you take care of yourselves.")
            npc(ChatAnim.OLD_NORMAL, "And you.")
    }
}

class KamenDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hi there, you okay?")
        npc(ChatAnim.OLD_DRUNK_LEFT, "Ooooh, my head ... I'm fried.")
        player(ChatAnim.ASKING, "What's wrong?")
        npc(ChatAnim.OLD_DRUNK_LEFT, "Too much of this home brew my friend. We make it from plant roots, but it blows your head off.")
        npc(ChatAnim.OLD_DRUNK_LEFT, "You don't wanna put it near any naked flames. Want some?")
        options(
            DialogueOption("brew", "Okay then."),
            DialogueOption("no_brew", "No thanks.")
        )

        label("brew")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Here you go... Hic!")
            line("You take a sip of brew from Kamen's glass...")
            exec { player, _ ->
                impact(player, RandomFunction.random(2, 5))
                adjustLevel(player, Skills.AGILITY, -2)
            }
            player(ChatAnim.SCARED, "Aaarrgghh!")
            line("...it tastes horrific and burns your throat.")
            exec { player, _ -> if (getAttribute(player, ATTR_KAMEN_FOOD, false)) loadLabel(player, "brew_sell") }
            npc(ChatAnim.OLD_EVIL_LAUGH, "Ha ha! I warned you that it's strong stuff. Have a good meal. It may sober you up a bit.")
            goto("free_food")

        label("brew_sell")
            npc(ChatAnim.OLD_EVIL_LAUGH, "Ha ha! I warned you that it's strong stuff. Have a good meal. It may sober you up a bit. I could part with some food for a few coins.")
            goto("sell_options")

        label("no_brew")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Your losh... Hic!")
            exec { player, _ -> if (getAttribute(player, ATTR_KAMEN_FOOD, false)) loadLabel(player, "no_brew_sell") }
            npc(ChatAnim.OLD_DRUNK_LEFT, "Well maybe a good meal? I've got some spare.")
            goto("free_food")

        label("no_brew_sell")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Well maybe a good meal? I could part with some food for a few coins.")
            goto("sell_options")

        label("free_food")
            exec { player, _ ->
                if (freeSlots(player) < 3) {
                    loadLabel(player, "no_room")
                } else {
                    addItem(player, Items.STEW_2003)
                    addItem(player, Items.MEAT_PIE_2327)
                    addItem(player, Items.SALMON_329)
                    setAttribute(player, ATTR_KAMEN_FOOD, true)
                }
            }
            item(Item(Items.STEW_2003), Item(Items.MEAT_PIE_2327), "The dwarf gives you some food.")
            player(ChatAnim.HAPPY, "Thanks. Enjoy your brew.")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Oh I will.")

        label("no_room")
            item(Item(Items.STEW_2003), Item(Items.MEAT_PIE_2327), "The dwarf tries to give you some food but you don't have enough room for it.")

        label("sell_options")
            options(
                DialogueOption("buy", "Okay then."),
                DialogueOption("no_buy", "No thanks.")
            )

        label("buy")
            npc(ChatAnim.OLD_DRUNK_LEFT, "75 coins pleashe.")
            exec { player, _ ->
                when {
                    freeSlots(player) < 2 -> loadLabel(player, "buy_no_room")
                    !inInventory(player, Items.COINS_995, 75) -> loadLabel(player, "buy_no_coins")
                    else -> {
                        removeItem(player, Item(Items.COINS_995, 75))
                        addItem(player, Items.STEW_2003)
                        addItem(player, Items.MEAT_PIE_2327)
                    }
                }
            }
            item(Item(Items.STEW_2003), Item(Items.MEAT_PIE_2327), "The dwarf gives you some food.")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Enjoy.")

        label("buy_no_room")
            npc(ChatAnim.OLD_DRUNK_LEFT, "You'll need to make some room in your inventory first.")

        label("buy_no_coins")
            player(ChatAnim.SAD, "Oh dear, I haven't enough money...")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Sorry, I can't just give it away to anyone that walks past.")

        label("no_buy")
            npc(ChatAnim.OLD_DRUNK_LEFT, "Well come back any time.")
    }
}

class KlankDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                getAttribute(player, ATTR_GAUNTLETS, false) -> loadLabel(player, "again")
                getAttribute(player, "up:klank-met", false) -> loadLabel(player, "gift")
                else -> loadLabel(player, "first")
            }
        }

        label("first")
            exec { player, _ -> setAttribute(player, "up:klank-met", true) }
            npc(ChatAnim.OLD_NORMAL, "Good day to you outsider. I'm Klank, I'm the only blacksmith still alive down here. In fact we're the only ones that haven't turned yet.")
            npc(ChatAnim.OLD_DISTRESSED, "If you're not careful you'll become one of them too!")
            player(ChatAnim.ASKING, "Who?.. Iban's followers?")
            npc(ChatAnim.OLD_NORMAL, "They're not followers, they're slaves, they're the Soulless...")
            options(
                DialogueOption("what_happened", "What happened to them?"),
                DialogueOption("breath", "No wonder their breath was so bad!")
            )

        label("what_happened")
            npc(ChatAnim.OLD_NORMAL, "They were normal once, adventurers, treasure hunters. But men are weak, they couldn't ignore the voices.")
            npc(ChatAnim.OLD_NORMAL, "Now they all seem to think with one conscience... As if they're being controlled by one being...")
            player(ChatAnim.THINKING, "Iban?")
            npc(ChatAnim.OLD_NORMAL, "Maybe... maybe Zamorak himself. Those who try and fight it Iban locks in cages, until their minds are too weak to resist.")
            npc(ChatAnim.OLD_SAD, "Eventually they all fall to his control...")
            goto("first_gift")

        label("breath")
            npc(ChatAnim.OLD_NOT_INTERESTED, "You think this is funny... Eh?")
            player(ChatAnim.HALF_GUILTY, "Not really, just trying to lighten up the conversation.")
            goto("first_gift")

        label("first_gift")
            exec { player, _ -> if (UndergroundPass.stage(player) < DOORS_OPEN) loadLabel(player, "end") }
            npc(ChatAnim.OLD_NORMAL, "Anyway, I have something that might help you. I crafted these to protect myself from the teeth of the Soulless, their bite is vicious.")
            npc(ChatAnim.OLD_NORMAL, "I haven't seen another pair which can withstand their jaws...")
            exec { player, _ -> loadLabel(player, if (giveGauntlets(player)) "first_given" else "gift_no_room") }

        label("first_given")
            item(Item(Items.KLANKS_GAUNTLETS_1495), "Klank gives you some gauntlets.")
            player(ChatAnim.HAPPY, "Thank you.")
            npc(ChatAnim.OLD_NORMAL, "No problem traveller. Good luck.")

        label("gift")
            player("Hi Klank.")
            npc(ChatAnim.OLD_NORMAL, "Traveller, I hear you plan to destroy Iban?")
            player("That's right.")
            npc(ChatAnim.OLD_NORMAL, "I have a gift for you, they may help. I crafted these long ago to protect myself from the teeth of the Soulless, their bite is vicious.")
            npc(ChatAnim.OLD_NORMAL, "I haven't seen another pair which can withstand their jaws.")
            exec { player, _ -> loadLabel(player, if (giveGauntlets(player)) "gift_given" else "gift_no_room") }

        label("gift_given")
            item(Item(Items.KLANKS_GAUNTLETS_1495), "Klank gives you some gauntlets.")
            player(ChatAnim.HAPPY, "Thanks Klank.")
            npc(ChatAnim.OLD_HAPPY, "Good luck traveller, give Iban a slap for me!")

        label("gift_no_room")
            item(Item(Items.KLANKS_GAUNTLETS_1495), "Klank tries to give you some gauntlets but you don't have enough room for them.")

        label("again")
            player("Hello Klank.")
            npc(ChatAnim.OLD_NORMAL, "Hello again adventurer, so you're still around?")
            player("Still here!")
            options(
                DialogueOption("more", "Have you any more gauntlets?"),
                DialogueOption("take_care", "Take care Klank.")
            )

        label("more")
            npc(ChatAnim.OLD_NORMAL, "Well..yes, but they're not cheap to make. I'll have to sell you a pair...")
            player(ChatAnim.ASKING, "How much?")
            npc(ChatAnim.OLD_NORMAL, "5,000 coins.")
            options(
                DialogueOption("joking", "5,000, you must be joking!"),
                DialogueOption("take_pair", "Okay then, I'll take a pair.")
            )

        label("joking")
            npc(ChatAnim.OLD_NOT_INTERESTED, "We don't joke down here friend...")

        label("take_pair")
            exec { player, _ ->
                when {
                    !inInventory(player, Items.COINS_995, 5000) -> loadLabel(player, "no_coins")
                    freeSlots(player) == 0 -> loadLabel(player, "gift_no_room")
                    else -> {
                        removeItem(player, Item(Items.COINS_995, 5000))
                        addItem(player, Items.KLANKS_GAUNTLETS_1495)
                    }
                }
            }
            item(Item(Items.KLANKS_GAUNTLETS_1495), "Klank gives you some gauntlets.")

        label("no_coins")
            player(ChatAnim.SAD, "Oh dear, I haven't got enough money...")
            npc(ChatAnim.OLD_NORMAL, "Sorry, I can't sell them any cheaper than that.")

        label("take_care")
            npc(ChatAnim.OLD_NORMAL, "You too adventurer...")

        label("end")
    }

    /** Klank's gauntlets and a tinderbox for the tomb; false when there is no room (nothing given). */
    private fun giveGauntlets(player: Player): Boolean {
        if (freeSlots(player) < 2) return false
        addItem(player, Items.KLANKS_GAUNTLETS_1495)
        addItem(player, Items.TINDERBOX_590)
        setAttribute(player, ATTR_GAUNTLETS, true)
        return true
    }
}

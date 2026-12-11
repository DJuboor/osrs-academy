package content.quest.smokingkills

import content.data.Quests
import content.quest.smokingkills.SmokingKills.Companion.ALI_CAT
import content.quest.smokingkills.SmokingKills.Companion.CATSPEAK_AMULET
import content.quest.smokingkills.SmokingKills.Companion.COMPLETE
import content.quest.smokingkills.SmokingKills.Companion.FIND_CATOLAX
import content.quest.smokingkills.SmokingKills.Companion.LEARNED
import content.quest.smokingkills.SmokingKills.Companion.MASKED_EARMUFFS
import content.quest.smokingkills.SmokingKills.Companion.MISTRESS_DEAD
import content.quest.smokingkills.SmokingKills.Companion.STARTED
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player

/*
 * Talk-to dialogues of Smoking Kills, word for word from the RuneScape wiki's transcript of the quest
 * (archive/online/rs/transcripts-quests/Transcript_Smoking Kills.wikitext) and of Catolax
 * (archive/online/rs/transcripts-npcs/Transcript_Catolax.wikitext).
 */

private fun hasMaskedEarmuffs(player: Player) = inInventory(player, MASKED_EARMUFFS) || inEquipment(player, MASKED_EARMUFFS)

/** Sumona until the quest is done; afterwards [SumonaMasterDialogue]. */
class SumonaQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = SmokingKills.stage(player)
            loadLabel(player, when {
                SmokingKills.hasCat(player) -> "cat"
                stage == 0 && !player.questRepository.getQuest(Quests.SMOKING_KILLS).hasRequirements(player) -> "unready"
                stage == 0 -> "start"
                stage == STARTED -> "no_news"
                stage >= MISTRESS_DEAD -> "rescued"
                inEquipment(player, MASKED_EARMUFFS) -> "headgear"
                else -> "smell"
            })
        }

        label("cat")
            npc("How dare you speak to me with that spying cat following you. Keep the vile creature away from me.")

        label("unready")
            player("Hello, there. I have a strange feeling that you are important. Have you any idea why this might be?")
            npc("Oh, I'd have no clue; unless the gods themselves have taken an interest in my plight. Would you be the sort of hero who could rescue a damsel in distress?")
            line("You are not yet the sort of hero Sumona needs: see the quest journal", "for what Smoking Kills requires.")

        label("start")
            player("Hello, there. I have a strange feeling that you are important. Have you any idea why this might be?")
            npc("Oh, I'd have no clue; unless the gods themselves have taken an interest in my plight. Would you be the sort of hero who could rescue a damsel in distress?")
            player("I've had some mixed experiences with this sort of thing in the past. Give me some more details and I'll consider it.")
            npc("Very well. It's a simple tale: my twin sister has been captured by fiendish monsters and is held down the town well. I need a hero to rescue her. Can you help me? If you live, I give a solemn vow to reward you greatly.")
            options(
                DialogueOption("accept", "Certainly, I can help."),
                DialogueOption("refuse", "I'd rather not.")
            )

        label("refuse")
            npc("You don't know what great adventure you are missing.")

        label("accept")
            exec { player, _ -> startQuest(player, Quests.SMOKING_KILLS) }
            npc("Great! All you need to do is to jump down the well in the centre of Pollnivneach and save my sister. Get to it.")

        label("no_news")
            player("Hello, again. Do you have any news for me?")
            npc("No news. My sister is still trapped in the bowels of the earth, awaiting your rescue.")
            player("So, nothing I should know?")
            npc("Nothing. Could you get down there and rescue her? I'm sick with worry, don't you know.")

        label("smell")
            player("Hello, again. Do you have any news for me?")
            npc("No news. My sister is still trapped in the bowels of the earth, awaiting your rescue. You smell funny; of cat, or something.")
            goto("gossip")

        label("headgear")
            npc("What manner of comedy headgear is that? Aren't you supposed to be on a serious mission? I'd really advise destroying it before you are laughed out of town.")
            goto("gossip")

        label("gossip")
            player("Well, I spoke to a cat just recently and talked about our mission. It said-")
            npc("You think I'm interested in your gossip? Go and rescue my sister from that well.")
            player("But-")
            npc("No ifs, no buts, just rescue. We have a deal, remember? I even made a vow to reward you. That's not something I do often.")

        label("rescued")
            player("I rescued your sister or, at least, it seems she escaped. I assume you have some sort of psychic link and know that she is safe.")
            npc("Yes, of course. I am delighted, happy, ecstatic.")
            player("I'll have some questions afterwards, but do I get a nice reward? You swore, quite definitely, to recompense me.")
            npc("As you seem so good at killing things, I can give you some of these 'Slayer tasks' I hear about. I can also show you how to combine some of your existing Slayer equipment. In addition, my powers are such that you will be able to explore the areas beyond the barriers, down below the well, since I have weakened them for you.")
            player("Thanks. I hope you weren't too distressed by the whole affair.")
            npc("Oh, I was more heartbroken than you can ever comprehend.")
            exec { player, _ -> finishQuest(player, Quests.SMOKING_KILLS) }
    }
}

/** Sumona as a Slayer master: her greeting and her sister, with the assignment, shop and rewards handed to the Slayer code. */
class SumonaMasterDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("'Ello. I'm a Slayer master now.")
        options(
            DialogueOption("assignment", "I need another assignment.", skipPlayer = true),
            DialogueOption("trade", "Do you have anything for trade?", skipPlayer = true),
            DialogueOption("rewards", "I am here to discuss any rewards that I might be eligible for.", skipPlayer = true),
            DialogueOption("sister", "I have some questions about your sister."),
            DialogueOption("nothing", "Er, nothing.")
        )

        label("assignment")
            exec { player, npc -> SmokingKillsListeners.slayerDialogue(player, npc) }
        label("trade")
            exec { player, npc -> closeDialogue(player); openNpcShop(player, npc.id) }
        label("rewards")
            exec { player, _ -> closeDialogue(player); content.skill.slayer.SlayerRewardsInterface.open(player) }
        label("nothing")
            exec { _, _ -> }

        label("sister")
            npc("There's not much to say. She's back in a safe place, where no one will see her again.")
            player("She started incinerating things when I freed her, and she said some pretty odd things. I'd prefer it if you gave me some answers.")
            npc("Am I my sister's keeper? Some things must remain a mystery, known only to the gods.")
            goto("questions")

        label("questions")
            options(
                DialogueOption("inhabitants", "I'd like to know about the inhabitants of the dungeons."),
                DialogueOption("shifty", "Why are you so shifty when I talk about your sister?"),
                DialogueOption("barriers", "The barriers in the dungeon confuse me."),
                DialogueOption("nothing", "I'm not after anything, in fact.")
            )

        label("inhabitants")
            npc("They are monsters, so they are fit only for slaying. With no thoughts of an afterlife, they live a simple life of kill and be killed. You should strive for such an existence, for therein lies happiness.")
            player("That's quite a grim philosophy.")
            goto("questions")

        label("shifty")
            npc("Shifty? Me? I'm protecting her and leaving no clues to her location.")
            player("But why not tell me?")
            npc("There has already been a kidnap attempt and there may be another. Now, I shall be silent, in case I reveal too much.")
            goto("questions")

        label("barriers")
            npc("Well, they should be mostly passable. I weakened them for you after you rescued Jesmona. You should be able to sate your destructive appetite upon these creatures.")
            goto("questions")
    }
}

/** The stray by the well, once it has stopped you (the first meeting is [AliCatScene]). */
class AliCatDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = SmokingKills.stage(player)
            loadLabel(player, when {
                !inEquipment(player, CATSPEAK_AMULET) -> "meow"
                stage >= COMPLETE -> "after"
                stage >= MISTRESS_DEAD -> "rescued"
                stage >= LEARNED && hasMaskedEarmuffs(player) -> "made"
                stage == ALI_CAT -> "warning"
                else -> "remind"
            })
        }

        label("meow")
            npc("Meeeeeow.")
            player("Ah yes, I can't understand you without my amulet of catspeak.")

        label("warning")
            npc("Stop, stop. Silly human.")
            player("Look, fleabag, I need to go down here to rescue a damsel in distress. I know it's dangerous.")
            npc("You think you can fight banshees while surrounded by smoke? More skilled folk than you have died horribly in there.")
            player("Smoke and banshees? Well, I'm sure I'll prevail.")
            npc("Try wearing your earmuffs and a face mask at the same time, bonehead: it can't be done. You'd be as helpless as a newborn kitten thrown into the Fight Pit. Luckily, I know a solution to this problem.")
            player("I suppose you'll have me travelling the globe on some epic quest?")
            npc("Oh, no. All you need to do is seek out Catolax, a Slayer master who died ages ago, and have a chat with him. He was buried in the desert, so he may be hard to talk to.")
            player("The desert's a big place, any better directions?")
            npc("A deity told me to look near the ruins of Ullek. That's some-way east of what you humans call the Agility Pyramid. There are some old tombs in the valley walls there, which are only openable if you know the trick.")
            player("Okay, the tombs east of the Agility Pyramid, talk to dead Slayer guy, learn the 'trick' and I can be off. Oh, and thanks, too.")
            npc("My pleasure. A warning: don't trust any redheads. Oh, take your cat friend and this...")
            exec { player, _ -> SmokingKills.setStage(player, FIND_CATOLAX) }
            line("You have a momentary insight, from a source that is completely", "unknown. You feel you know how to enter one of the tombs of Ullek.")

        label("remind")
            npc("Hello again, human. There's still no way you'd survive in there, so you can't go in.")
            player("Can you remind me what I was supposed to be doing?")
            npc("You need to seek out Catolax, a Slayer master who died ages ago, and have a chat with him. He was buried in the desert, so he may be hard to talk to.")
            player("The desert's a big place, any better directions?")
            npc("A deity told me to look near the ruins of Ullek. That's some-way east of what you humans call the Agility Pyramid. There are some old tombs in the valley walls there, which are only openable if you know the trick.")
            player("Okay, the tombs east of the Agility Pyramid, talk to dead Slayer guy, learn the 'trick' and I can be off. Oh, and thanks, too.")
            npc("My pleasure. A warning: don't trust any redheads. Oh, take your cat friends.")

        label("made")
            player("Hello, Ali. I made myself masked earmuffs, so I'm safe in that vile dungeon.")
            npc("Good for you. I hope the hunting is great down there. If only there were more mouse-sized monsters, I'd be heroic too.")

        label("rescued")
            npc("Word on the street is that you rescued the damsel and are due a hefty reward.")
            player("That's what I'm hoping.")
            npc("Well, she's the sort to keep her promises, so you should be fine. Don't expect her to be gracious about it, though.")
            player("I'll bear that in mind.")

        label("after")
            npc("So, you've finished Sumona's mission and you're now using her to your advantage. Well done.")
            player("Well, I wouldn't put it quite like that.")
            npc("Oh, but I would. Using folk who think they're superior, but you know are not, is a useful life skill. You're becoming ever more feline, which is a good thing - trust me.")
            player("I think that was a compliment, so thanks.")
    }
}

/** Catolax's ghost, in his tomb and (once Sumona has paid up) below the well. */
class CatolaxDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = SmokingKills.stage(player)
            loadLabel(player, when {
                !SmokingKills.speaksToGhosts(player) -> "woo"
                stage >= COMPLETE -> "after"
                stage >= MISTRESS_DEAD -> "how_goes"
                stage >= LEARNED && hasMaskedEarmuffs(player) -> "made"
                stage >= LEARNED -> "pester"
                stage >= FIND_CATOLAX -> "teach"
                else -> "woo"
            })
        }

        label("woo")
            npc("Woo woo.")
            player("Now, where did I leave my amulet of ghostspeak?")

        label("teach")
            player("At last, I reach you. I was told that you could help me in a quest.")
            npc("Indeed I can. The master of the dead told me of your need.")
            player("Master of the dead? I'm already a bit confused, so some clarifications would be handy.")
            npc("I am dead, so my appetite for conversation is not large. I will give you the knowledge, but will not submit to further examination. You already know the answers to your own questions.")
            exec { player, _ -> SmokingKills.setStage(player, LEARNED) }
            line("You have a momentary insight, from a source that is completely", "unknown. You feel you know how to combine earmuffs with a Slayer", "face mask.")

        label("pester")
            npc("Why must you pester me now? Combine your earmuffs and Slayer face mask, then go forth and rescue your damsel in distress. Anything more?")
            goto("ask")

        label("made")
            player("I made the masked earmuffs.")
            npc("The sister is rescued?")
            player("Well, no. I thought I'd come and chat with you, as it didn't seem that urgent.")
            npc("Heroes aren't the same as they were in my day. Can I help you with anything else?")
            goto("ask")

        label("ask")
            options(
                DialogueOption("expect", "Could you tell me what to expect during the rescue?"),
                DialogueOption("nothing", "I'm not after anything, in fact.")
            )

        label("expect")
            npc("Indeed I can, for it was there that I died, many years ago.")
            player("Really? I'm sorry to hear that.")
            npc("It is no matter, as my life would have passed by now. As for the area beneath the well: it is the source of some creatures sought by slayers.")
            player("I'd wondered where these came from, but I thought it was spontaneous generation, or something.")
            npc("Many of the perils of this world are there by design, not by accident. You will find, however, that much of the dungeon you intend to visit is sealed off. Only by successfully rescuing Jesmona and weakening the barriers will you be able to access the whole area.")
            player("It sounds simple enough.")
            npc("Be warned, however; this Sumona might not be expecting for you to succeed. Also, there is a monstrous banshee there which has a scream capable of penetrating earmuffs, so you will simply have to tolerate its attacks. Luckily, the effect of this scream is more awkward than deadly in effect.")

        label("nothing")
            exec { _, _ -> }

        label("how_goes")
            npc("How goes it?")
            player("I have rescued Jesmona, although it got slightly confusing at the end.")
            npc("Yes, the whole affair seems to have been played out behind the scenes, one might say. It's best you fetch your reward from that damsel in distress. Anything more?")
            options(
                DialogueOption("going_on", "Could you tell me what's going on?", skipPlayer = true),
                DialogueOption("nothing", "I'm not after anything, in fact.")
            )

        label("after")
            npc("I sense you are becoming adept at new Slayer techniques. Impressive.")
            player("It was all thanks to your help.")
            npc("Nice of you to say so, although the cats have definitely had something to do with it. It hints at divine intervention.")
            player("It seems I'm the subject of a few too many divine interventions for comfort. It's lucky indeed that I have my feline friend.")
            npc("Heroes aren't the same as they were in my day. Can I help you with anything else?")
            goto("after_ask")

        label("after_ask")
            options(
                DialogueOption("going_on", "Could you tell me what's going on?", skipPlayer = true),
                DialogueOption("dungeon", "Can you tell me about the smoky dungeon?", skipPlayer = true),
                DialogueOption("guardians", "I'd like some information on the remaining guardians."),
                DialogueOption("both", "Are you both in your tomb and the smoky dungeon?", skipPlayer = true),
                DialogueOption("nothing", "I'm not after anything, in fact.")
            )

        label("going_on")
            player("Could you tell me what was going on?")
            npc("The crux of the matter is that you were working for Sumona, who is the Devourer.")
            player("I can't say I am happy to have helped her in her plans. She never struck me as a nice type.")
            npc("Oh, but you didn't help her - she expected you to die. She did promise to reward you, however, so take advantage of that.")
            player("What about this twin sister then? Is she a deity too?")
            npc("Twin sister? It was the Devourer too; she just wanted to watch when the banshee defeated you.")
            player("I presume that her being a deity is going to make it awkward for me, having riled her so much.")
            npc("Her bargain isn't one she can wriggle out of easily, although sending you on Slayer tasks will be far from safe. You'll also find that you forget her evil deeds when talking with her, such is the power she possesses.")
            player("The fake-sister thing explains why she burned that book and what the insectoids were doing there.")
            npc("Indeed. Thank you for avenging me. It is as much as can be expected by a dead mortal who wishes revenge on an immortal deity.")

        label("dungeon")
            player("Can you tell me about the smoky dungeon at all?")
            npc("You will, of course, be aware that the place is a hive of Slayer creatures. Each of these must be combated within the smoke you mention.")
            player("There are no new dangers I should be aware of?")
            npc("There are four guardians - turoth, kurask, cave crawler and basilisk - that must be slain in order to access the four new areas within the underground passages. No problem for you, I would suspect, as you were able to easily deal with the banshee mistress. Is there anything more I can help with?")
            goto("after_ask")

        label("guardians")
            exec { player, _ -> loadLabel(player, if (getAttribute(player, SmokingKills.ATTR_BOSSES, 0) == 15) "all_dead" else "which") }

        label("all_dead")
            npc("You seem to have killed all of these creatures already. I'm not sure what more you need to know.")

        label("which")
            options(
                DialogueOption("turoth", "I'd like to know about the mightiest turoth."),
                DialogueOption("kurask", "I'd like to know about the kurask overlord."),
                DialogueOption("crawler", "I'd like to know about the monstrous cave crawler."),
                DialogueOption("basilisk", "I'd like to know about the basilisk boss."),
                DialogueOption("nothing", "I'm not after anything, in fact.")
            )

        label("turoth")
            npc("From what I've heard, the mightiest turoth can summon its offspring to aid it. These are smaller and weaker than the mightiest turoth but they are essentially unlimited in number.")
            player("How can I deal with such an onslaught?")
            npc("I'd guess that killing the leader first would be wise. If you like infinite carnage, however, then slaughtering the offspring might be pleasant for a few moments.")
            goto("which")

        label("kurask")
            npc("As far as I can divine, the kurask overlord in the caves can summon its cohorts to aid it. These are almost the equal of the creature itself.")
            player("What would you suggest?")
            npc("I'd guess that killing the overlord as quickly as you can would be the plan. They are bulky creatures, however, so you may be able to use this to your advantage.")
            goto("which")

        label("crawler")
            npc("The cave crawlers are a venomous bunch and their guardian even more so. Adventurers who have seen it and lived have told of its power to poison, even if an opponent has temporary immunity. I certainly would not look at it as a feeble pushover. Take loads of some poison cure.")
            goto("which")

        label("basilisk")
            npc("The basilisk boss is similar to most of its kind, but with a fiercer glare. Whatever draining effects a normal basilisk unleashes, you can expect the basilisk boss to unleash with more power.")
            goto("which")

        label("both")
            player("Are you in both your tomb and the smoky dungeon?")
            npc("I have a spiritual presence in both places associated with my death - my tomb and the place of my murder.")
            player("That must be useful. I wish I could be in two places at once.")
            npc("I don't think that my position is altogether enviable. After all, I'm dead and can only ever exist in two places. You are alive and can go anywhere your legs take you.")
    }
}

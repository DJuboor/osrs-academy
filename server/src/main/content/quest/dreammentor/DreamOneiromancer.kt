package content.quest.dreammentor

import content.data.Quests
import content.quest.dreammentor.DreamMentor.Companion.COMPLETE
import content.quest.dreammentor.DreamMentor.Companion.DREAM
import content.quest.dreammentor.DreamMentor.Companion.ONEIROMANCER
import content.quest.dreammentor.DreamMentor.Companion.WON
import content.quest.dreammentor.DreamMentor.Companion.stage
import content.quest.lunardiplomacy.LunarDiplomacyListeners
import content.quest.lunardiplomacy.OneiromancerDialogue
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player

/**
 * The Oneiromancer's part, the Potion of Shared Dreaming, and Cyrisus at her side and at the Dream Hall's brazier.
 * She belongs to Lunar Diplomacy's listener; one `// academy:` line there asks [answer] first.
 */
object DreamOneiromancer {
    val VIALS = intArrayOf(DreamItems.VIAL_EMPTY, DreamItems.VIAL_WATER, DreamItems.VIAL_HERB, DreamItems.DREAM_POTION)

    /** True when Dream Mentor had something to say: her menu gains "Cyrisus." while the quest needs her. */
    fun answer(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        if (s !in ONEIROMANCER until COMPLETE) return false
        val steps = script(DreamNpcs.ONEIROMANCER) {
            n("Hello there. What do you want to talk about?")
            choose("Select an Option") {
                option("The state of the island.") { act { p -> DialogueLabeller.open(p, OneiromancerDialogue(), npc) } }
                option("Cyrisus.") { later { p -> aboutCyrisus(p) } }
                option("Nothing.") {}
            }
        }
        DreamTalk.open(player, steps, npc)
        return true
    }

    private fun cyrisus(player: Player) = DreamNpcs.DRESSED[DreamMentor.combatType(player)]

    private fun aboutCyrisus(player: Player): List<Step> {
        val s = stage(player)
        val c = cyrisus(player)
        if (s < DREAM) return script(DreamNpcs.ONEIROMANCER) {
            p("Hello again."); n("Oh hello [player name]! It has been a while.", "What brings you here again? Creating more astral runes?")
            p("Not at the moment. I've come on behalf of a friend. You will probably have met him - his name is Cyrisus.")
            n("Oh yes, I know him. A bright man. What is it about him, my dear?"); p("Well, I..."); n("Oh my.")
            by(c, "Hello!"); n("Cyrisus. It's been a while. Your kind friend here was just talking about you.")
            by(c, "Good. We were hoping you could help us."); n("Yes? I can try.")
            by(c, "I need to get over my fear of combat. Surely I can sort that out in the Dreamland?")
            n("Of course. With the Potion of Shared Dreaming. It'll send you both into the Dreamland, and sort out your biggest issue.")
            p("Sounds simple."); n("In most ways, yes. However, it will be dangerous."); p("Why?")
            n("To get you into the dream together, the potion works by binding your subconsciousnesses together. The brazier has its own intelligence in interpreting your subconscious so it will understand your intentions when",
                "placing you in the dream.")
            by(c, "Okay, I shall just take your word for that bit, but I still can't see the dangerous part...")
            n("With your minds melded as one, you need each other to survive. If one of you dies, you both die for real. Unlike before, you will die just as if you were killed by a monster in the wild.")
            by(c, "I'm not so sure about this anymore.")
            p("Don't worry Cyrisus, we can do this. Oneiromancer, how do we make the potion?")
            n("Simple. I shall give you a vial, within which you should place water followed by one ground astral rune and goutweed. Then just use it on the brazier. Oh! You'll have to light it first, of course.")
            act { pl -> addItemOrDrop(pl, DreamItems.VIAL_EMPTY) }
            p("Very well."); n("Good luck!")
            by(c, "Wait. Do we need to wear the clothes we had to wear to go to the dreamland before.")
            n("Oh no, no need. They were simply ceremonial clothes, you can wear whatever you want.")
            p("Thanks."); by(c, "See you at the brazier!")
            act { pl ->
                DreamMentor.setStage(pl, DREAM)
                setVarbit(pl, DreamMentor.VB_CYRISUS, DreamMentor.cyrisusForm(DreamMentor.combatType(pl)) + 3, true)
            }
        }
        if (s == WON) return script(DreamNpcs.ONEIROMANCER) {
            p("We did it!"); n("You did?"); by(c, "Yes, I've conquered my fear of combat.")
            p("We beat those monsters well and good, didn't we?")
            by(c, "We sure did! I was very afraid to start off with, but once I saw how you dealt with combat I felt sure I could do it too.")
            n("Oh, I'm pleased. Congratulations.")
            by(c, "Thank you [player name]. I really couldn't have done it without your help. Please, let me pass some of my knowledge onto you.")
            later { pl ->
                if (freeSlots(pl) == 0) script(c) { n("Ah, sorry but could you do me a favour and clear some inventory space first?"); p("Oh, okay.") }
                else script(c) {
                    p("Okay, in what way?")
                    n("On my last visit to this island I spent a good while with the Moon Clan. It seems it isn't all that impossible to instantly transfer knowledge to one another.")
                    p("Huh?"); n("I shall just use lunar magic to pass some information onto you.", "Just keep your mind blank, relax and hold still.")
                    p("Ooooh. That was a weird sensation.", "I must admit, I do feel enlightened already. Thank you!")
                    n("My pleasure. And I best be off, I think I am going to put my courage to the test! I have a new goal to reach - the ultimate warrior!")
                    p("Be careful!"); n("I will. I'll see you around, I'm sure!")
                    act { p2 -> finishQuest(p2, Quests.DREAM_MENTOR) }
                }
            }
        }
        // making the potion, or between tries at the dream
        return when {
            VIALS.none { inInventory(player, it) } -> script(DreamNpcs.ONEIROMANCER) {
                p("Hello."); n("How's it going?"); p("Any chance you have a vial you can give me?"); n("And the magic word is?")
                p("Erm. Lunar?"); n("Oh dear, of course not!"); p("Oh, sorry. PLEASE!"); n("Now that wasn't difficult, was it?")
                later { pl ->
                    if (freeSlots(pl) == 0) script(PLAYER) { p("Apparently so. I don't have any free space to take a vial. I'll be back in a second.") }
                    else { addItem(pl, DreamItems.VIAL_EMPTY); emptyList() }
                }
            }
            getVarbit(player, DreamMentor.VB_DREAM_SEEN) == 1 -> script(DreamNpcs.ONEIROMANCER) {
                p("Hello."); n("How's it going?"); p("Not bad. We've been into the dream, but we are yet to conquer it.")
                n("Very good."); p("We're probably going to need more of that potion."); n("Perhaps Cyrisus can help you out there, he's a resourceful chap.")
            }
            inInventory(player, DreamItems.DREAM_POTION) -> script(DreamNpcs.ONEIROMANCER) {
                p("Hello."); n("How's it going?"); p("Very well so far, we have the Potion of Shared Dreaming.", "We just need to visit Cyrisus's dreams and come to a solution.")
                n("I like your spirit!")
            }
            else -> script(DreamNpcs.ONEIROMANCER) {
                p("Hello."); n("How's it going?"); p("I'm still making the potion. Can you tell me what ingredients it takes again?")
                n("Water, an astral rune and goutweed."); p("Thanks.")
            }
        }
    }

    fun brazierLit(player: Player) = getAttribute(player, LunarDiplomacyListeners.ATTR_BRAZIER_LIT, false)

    /** Cyrisus, wherever he stands for this player: the cave, by the Oneiromancer, or by the brazier. */
    fun talk(player: Player, npc: NPC) {
        if (DreamCave.base(player) != null) return DreamCave.talk(player, npc)
        val s = stage(player)
        val c = npc.id
        val steps: List<Step> = when {
            s == ONEIROMANCER -> script(c) {
                p("Hi Cyrisus."); n("Hi [player name]. I must admit to being a bit nervous. Could you talk to the Oneiromancer? I want to get this out of the way quickly.")
                p("Will do.")
            }
            s == DREAM -> atBrazier(player, c)
            s == WON -> script(c) {
                p("You did it!"); n("No, WE did it. Thank you [player name]. It really is appreciated."); p("Ah, no worries, it was fun.")
                n("Well I'm not sure I enjoyed almost getting killed, but yes, it was good.")
            }
            else -> return
        }
        DreamTalk.open(player, steps, npc)
    }

    private fun warning(c: Int, again: Boolean): Script.() -> Unit = {
        box("<col=800000>Warning: <col=000000>The lectern in the dream has a right-click option to leave should you want a fast exit!")
        choose("Proceed into the dream?") {
            option("Yes, let's go!") { p("Yes, let's go!"); act { pl -> if (again || removeItem(pl, DreamItems.DREAM_POTION)) DreamFight.enter(pl) } }
            option("Not yet.") { p("Not yet."); by(c, "Let me know when you're ready.") }
        }
    }

    fun atBrazier(player: Player, c: Int): List<Step> = when {
        inInventory(player, DreamItems.DREAM_POTION) -> script(c) {
            p("Okay, I have the Potion of Shared Dreaming; now what?"); n("Best you light the brazier with a tinderbox first, then give me the potion.")
            if (brazierLit(player)) warning(c, false).invoke(this)
        }
        getVarbit(player, DreamMentor.VB_DREAM_SEEN) == 1 && !brazierLit(player) -> script(c) {
            p("We need to go into the dream again."); n("That may be the case, but you need to light the brazier with a tinderbox first.")
        }
        getVarbit(player, DreamMentor.VB_DREAM_SEEN) == 1 -> script(c) {
            p("We need to go into the dream again."); n("Do we have to?"); p("Yes."); n("It looks like there is a little potion left in the bottle.")
            warning(c, true).invoke(this)
        }
        VIALS.any { inInventory(player, it) } -> script(c) {
            p("Okay, so we need to make the Potion of Shared Dreaming."); n("Yes. Water, goutweed and one astral rune all in that tiny vial.")
        }
        else -> script(c) {
            p("Okay, so we need to make the Potion of Shared Dreaming."); n("Yes. Water, goutweed and one astral rune all in that...", "Wait, where did you put the vial?")
            p("Oops."); n("Ask the Oneiromancer nicely, I'm sure she will have another.")
        }
    }

    // ---- the Potion of Shared Dreaming ----

    fun mix(player: Player, vial: Int, ingredient: Int, result: Int, message: String) {
        if (!removeItem(player, vial) || !removeItem(player, ingredient)) return
        addItem(player, result)
        sendMessage(player, message)
    }
}

class DreamOneiromancerListeners : InteractionListener {
    override fun defineListeners() {
        val cyrisus = intArrayOf(DreamNpcs.OUTSIDE, DreamNpcs.AT_BRAZIER, *DreamNpcs.DRESSED)
        on(cyrisus, IntType.NPC, "talk-to") { player, node ->
            DreamOneiromancer.talk(player, node as NPC)
            return@on true
        }
        on(intArrayOf(DreamNpcs.OUTSIDE, DreamNpcs.AT_BRAZIER), IntType.NPC, "inspect") { player, _ ->
            sendMessage(player, "He looks well.")
            return@on true
        }

        onUseWith(IntType.SCENERY, DreamItems.VIAL_EMPTY, *LunarDiplomacyListeners.SINKS) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                addItem(player, DreamItems.VIAL_WATER)
                sendMessage(player, "You fill the vial with water.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, DreamItems.VIAL_WATER, DreamItems.GOUTWEED) { player, _, _ ->
            DreamOneiromancer.mix(player, DreamItems.VIAL_WATER, DreamItems.GOUTWEED, DreamItems.VIAL_HERB, "You add the goutweed to the vial.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, DreamItems.VIAL_WATER, DreamItems.GROUND_ASTRAL) { player, _, _ ->
            sendMessage(player, "You should add the goutweed first.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, DreamItems.VIAL_HERB, DreamItems.GROUND_ASTRAL) { player, _, _ ->
            DreamOneiromancer.mix(player, DreamItems.VIAL_HERB, DreamItems.GROUND_ASTRAL, DreamItems.DREAM_POTION, "You add the ground astral rune to the vial. It makes a Potion of Shared Dreaming.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, DreamItems.HAMMER, DreamItems.ASTRAL_RUNE) { player, _, _ ->
            if (removeItem(player, DreamItems.ASTRAL_RUNE)) {
                animate(player, 898)
                addItem(player, DreamItems.ASTRAL_SHARDS)
                sendMessage(player, "You break the astral rune into shards.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, DreamItems.PESTLE, DreamItems.ASTRAL_SHARDS) { player, _, _ ->
            if (removeItem(player, DreamItems.ASTRAL_SHARDS)) {
                animate(player, 364)
                addItem(player, DreamItems.GROUND_ASTRAL)
                sendMessage(player, "You grind the shards into a powder.")
            }
            return@onUseWith true
        }
        // "Then just use it on the brazier": the potion on the brazier is the same as handing it to Cyrisus there
        onUseWith(IntType.SCENERY, DreamItems.DREAM_POTION, LunarDiplomacyListeners.BRAZIER, 16810, 16811) { player, _, _ ->
            if (DreamMentor.stage(player) != DREAM) return@onUseWith false
            val c = DreamNpcs.DRESSED[DreamMentor.combatType(player)]
            DreamTalk.open(player, DreamOneiromancer.atBrazier(player, c))
            return@onUseWith true
        }
    }
}

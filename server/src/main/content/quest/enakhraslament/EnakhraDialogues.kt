package content.quest.enakhraslament

import content.data.Quests
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS
import content.quest.enakhraslament.EnakhrasLament.Companion.ATTR_HEAD_OK
import content.quest.enakhraslament.EnakhrasLament.Companion.BIG_BONEGUARD
import content.quest.enakhraslament.EnakhrasLament.Companion.CAMULET
import content.quest.enakhraslament.EnakhrasLament.Companion.COMPLETE
import content.quest.enakhraslament.EnakhrasLament.Companion.CRUMBLED
import content.quest.enakhraslament.EnakhrasLament.Companion.ENAKHRA
import content.quest.enakhraslament.EnakhrasLament.Companion.HEADS
import content.quest.enakhraslament.EnakhrasLament.Companion.HELPING
import content.quest.enakhraslament.EnakhrasLament.Companion.IN_TEMPLE
import content.quest.enakhraslament.EnakhrasLament.Companion.LAZIM
import content.quest.enakhraslament.EnakhrasLament.Companion.PENTYN
import content.quest.enakhraslament.EnakhrasLament.Companion.PUZZLES
import content.quest.enakhraslament.EnakhrasLament.Companion.REWARDED
import content.quest.enakhraslament.EnakhrasLament.Companion.SANDSTONE
import content.quest.enakhraslament.EnakhrasLament.Companion.SANDSTONE_KG
import content.quest.enakhraslament.EnakhrasLament.Companion.STARTED
import content.quest.enakhraslament.EnakhrasLament.Companion.TOP_FLOOR
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_BLOOD
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_BODY_BLURB
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_CARRYING
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_HANDED_HEAD
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_HEAD_BLURB
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_HEAD_CHOICE
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_HELPS
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_QUESTEND
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_REALLY_A_MAGE
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_SEEN_BONEGUARD
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_SEEN_LARGER
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_SEEN_PEDESTAL
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_SMACKDOWN
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_STATUE
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_WALL
import content.quest.enakhraslament.EnakhrasLament.Companion.VB_WRONG_HEAD
import content.quest.enakhraslament.EnakhrasLament.Companion.isOn
import content.quest.enakhraslament.EnakhrasLament.Companion.set
import content.quest.enakhraslament.EnakhrasLament.Companion.stage as questStage
import content.quest.enakhraslament.EnakhrasLament.Companion.vb
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Enakhra's Lament. Lines are the OSRS transcript's, word for word, with the RS transcript's where
 * OSRS has none (Lazim before a head is carved, and when the stone for it is in hand).
 */

private fun Player?.vbOr(id: Int) = this?.let { vb(it, id) } ?: 0

/** "Lazim", "Zamorak", "Icthlarin" or "a camel" as Lazim names the head chosen. */
private fun headWord(p: Player?) = when (p.vbOr(VB_HEAD_CHOICE)) { 0 -> "my"; 1 -> "Zamorak's"; 2 -> "Icthlarin's"; else -> "a camel's" }

/** Lazim at the quarry: the quest's start and the statue (stage 0 and 10). [fromStatue]: the player used a head on it. */
class LazimStatueDialogue(private val fromStatue: Boolean = false) : DialogueLabeller() {
    private val r = RandomFunction.random(3)
    private val r2 = RandomFunction.random(3)

    private fun need(p: Player?) = if (p.vbOr(VB_STATUE) == 0) 32 else 20
    private fun left(p: Player?) = need(p) - p.vbOr(VB_CARRYING)
    private fun part(p: Player?) = if (p.vbOr(VB_STATUE) == 0) "base" else "body"
    private fun hasBlock(p: Player, i: Int) = inInventory(p, SANDSTONE[i]) && SANDSTONE_KG[i] <= left(p)
    private fun tooBig(p: Player) = SANDSTONE.indices.any { inInventory(p, SANDSTONE[it]) && SANDSTONE_KG[it] > left(p) }
    private fun hasAnySandstone(p: Player) = SANDSTONE.any { inInventory(p, it) }

    private fun give(p: Player, i: Int) {
        if (!removeItem(p, SANDSTONE[i])) return
        set(p, VB_CARRYING, p.vbOr(VB_CARRYING) + SANDSTONE_KG[i])
    }

    override fun addConversation() {
        exec { player, _ ->
            val statue = vb(player, VB_STATUE)
            val head = EnakhrasLament.carvedHead(player)
            loadLabel(player, when {
                fromStatue -> "hold_it"
                questStage(player) == 0 -> "start"
                statue == 0 && inInventory(player, Items.SANDSTONE_BASE_6988) -> "made_base"
                statue == 0 && inInventory(player, Items.SANDSTONE_32KG_6986) -> "big_block_32"
                statue == 1 && vb(player, VB_BODY_BLURB) == 0 -> "after_base"
                statue == 1 && inInventory(player, Items.SANDSTONE_BODY_6987) -> "made_body"
                statue == 1 && inInventory(player, Items.SANDSTONE_20KG_6985) -> "big_block_20"
                statue <= 1 && hasAnySandstone(player) -> "have_stone"
                statue == 0 -> "what_now"
                statue == 1 -> "after_base"
                statue == 2 -> "after_body"
                vb(player, VB_HEAD_BLURB) == 0 -> "choose_head"
                head != null -> "check_head"
                inInventory(player, Items.GRANITE_5KG_6983) -> "have_granite"
                else -> "no_head"
            })
        }

        label("start")
            npc(ChatAnim.NEUTRAL, LAZIM, "Ah, an adventurer. Could you spare some of your time to help me?")
            player(ChatAnim.ASKING, "Why, what's the matter?")
            npc(ChatAnim.SAD, LAZIM, "It's a sorry tale. I was once an accomplished sculptor, you see.")
            npc(ChatAnim.SAD, LAZIM, "I made statues for the kings, queens and rulers of Gielinor. But then there was the accident...")
            npc(ChatAnim.SAD, LAZIM, "After that, I could never hold a chisel again.")
            npc(ChatAnim.HAPPY, LAZIM, "But I have been struck by my muse while travelling the desert, and want nothing more than to build a statue in this area.")
            npc(ChatAnim.NEUTRAL, LAZIM, "The desert's plain and full of sand, and needs more decoration.")
            player(ChatAnim.ASKING, "So, what would you need my help with?")
            npc(ChatAnim.NEUTRAL, LAZIM, "As I said, I can't hold a chisel, but I can guide you in crafting the statue for me.")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'd need you to quarry the stone for it, as well.")
            npc(ChatAnim.ASKING, LAZIM, "Well, will you help me with my art?")
            options(
                DialogueOption("accept", "Of course!", expression = ChatAnim.HAPPY),
                DialogueOption("decline", "I don't know, that sounds like a lot of work.")
            )

        label("decline")
            npc(ChatAnim.NEUTRAL, LAZIM, "All true art requires work.")
            goto("end")

        label("accept")
            exec { player, _ -> if (!startQuest(player, Quests.ENAKHRAS_LAMENT)) loadLabel(player, "end") }
            player(ChatAnim.HAPPY, "You'll have to explain it to me as you go along, but count me in.")
            npc(ChatAnim.HAPPY, LAZIM, "Excellent.")

        label("what_now")
            player(ChatAnim.ASKING, "What should I be doing to make your statue?")
            npc(ChatAnim.NEUTRAL, LAZIM, "There is a stone quarry nearby; I require several blocks of sandstone in order to make the statue.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Each of these blocks should be around... well, let's say thirty two kilograms for the first one.")
            player(ChatAnim.WORRIED, "I can't mine a block that big!")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, then, bring me enough smaller blocks to make thirty two kilograms, and I will deal with it.")
            options(
                DialogueOption("weights", "So, how much do different blocks of sandstone weigh?", expression = ChatAnim.ASKING),
                DialogueOption("end", "Okay, I'll get on with it.")
            )

        label("weights")
            npc(ChatAnim.NEUTRAL, LAZIM, "From what the last adventurer told me, there are tiny blocks that weigh 1 kg, small blocks that weigh 2 kg, and medium-sized blocks that weigh 5 kg.")
            npc(ChatAnim.NEUTRAL, LAZIM, "There are also large blocks that weigh 10 kg, but I doubt a weedy adventurer like you could even carry one, let alone mine one cleanly.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Apparently, the more skilled you are at mining, the larger the blocks you can chip off the rock.")
            goto("end")

        label("have_stone")
            player(ChatAnim.HAPPY, "I have some sandstone for you!")
            exec { player, _ -> if (player.vbOr(VB_CARRYING) == 0) loadLabel(player, "hand_it_over") }
            npc(ChatAnim.NEUTRAL, LAZIM, when (r) {
                0 -> "That makes ${player.vbOr(VB_CARRYING)} kg I'm carrying now."
                1 -> "I'm now carrying ${player.vbOr(VB_CARRYING)} kg of your inexpertly-quarried stone."
                else -> "That's ${player.vbOr(VB_CARRYING)} kg I have now."
            })
            goto("need_more")
        label("hand_it_over")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, hand it over, then.")
            goto("more") // the line above does not run on into a label: the talk ended before the blocks could be given

        label("need_more")
            npc(ChatAnim.ANNOYED, LAZIM, when (r2) {
                0 -> "I need ${left(player)} kg more stone to make the ${part(player)}. Any more stone you want to burden me down with?"
                1 -> "I need ${left(player)} kg more stone to make the ${part(player)}. Have you any more to make me carry?"
                else -> "I need ${left(player)} kg more stone to make the ${part(player)}. Do you have any more stone you want to offload onto me?"
            })
            options(
                DialogueOption("more", "Yes, I have more stone."),
                DialogueOption("end", "No, that's all for now.")
            )

        label("more")
            options(
                DialogueOption("give10", "Here's a large 10 kg block.", optionIf = { p, _ -> hasBlock(p, 3) }),
                DialogueOption("give5", "Here's a medium 5 kg block.", optionIf = { p, _ -> hasBlock(p, 2) }),
                DialogueOption("give2", "Here's a small 2 kg block.", optionIf = { p, _ -> hasBlock(p, 1) }),
                DialogueOption("give1", "Here's a tiny 1 kg block.", optionIf = { p, _ -> hasBlock(p, 0) }),
                DialogueOption("why_not", if (player.vbOr(VB_STATUE) == 0) "Why won't you take more than 32 kg of stone?" else "Why won't you take more than 20 kg of stone?",
                    spokenText = "Why won't you take more than 32 kg of stone?", optionIf = { p, _ -> tooBig(p) })
            )

        label("why_not")
            npc(ChatAnim.ANNOYED, LAZIM, "Because, adventurer, I'm not going to carry more of your blocks than I absolutely must.")
            npc(ChatAnim.NEUTRAL, LAZIM, "If your blocks are too big, break them with a chisel or a pick.")
            goto("end")

        label("give10")
            exec { player, _ -> give(player, 3) }
            npc(ChatAnim.HAPPY, LAZIM, "Thank you, adventurer.")
            goto("given")
        label("give5")
            exec { player, _ -> give(player, 2) }
            npc(ChatAnim.ROLLING_EYES, LAZIM, "Oh, joy. I'm sure I'll treasure it.")
            goto("given")
        label("give2")
            exec { player, _ -> give(player, 1) }
            npc(ChatAnim.ROLLING_EYES, LAZIM, "So generous of you, adventurer.")
            goto("given")
        label("give1")
            exec { player, _ -> give(player, 0) }
            npc(ChatAnim.ANNOYED, LAZIM, "Either you've been splitting stone into smaller blocks, or you're worse at quarrying stone than I expected.")
            goto("given")

        label("given")
            npc(ChatAnim.NEUTRAL, LAZIM, when (r) {
                0 -> "That makes ${player.vbOr(VB_CARRYING)} kg I'm carrying now."
                1 -> "I'm now carrying ${player.vbOr(VB_CARRYING)} kg of your inexpertly-quarried stone."
                else -> "That's ${player.vbOr(VB_CARRYING)} kg I have now."
            })
            exec { player, _ ->
                if (left(player) > 0) { loadLabel(player, "need_more"); return@exec }
                set(player, VB_CARRYING, 0)
                if (vb(player, VB_STATUE) == 0) { addItemOrDrop(player, Items.SANDSTONE_32KG_6986); loadLabel(player, "block_32") }
                else { addItemOrDrop(player, Items.SANDSTONE_20KG_6985); loadLabel(player, "block_20") }
            }

        label("block_32")
            npc(ChatAnim.HAPPY, LAZIM, "That's enough for the base of the statue, certainly.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Here you are, adventurer. Now, use a chisel to craft it into a base for the statue.")
            player(ChatAnim.WORRIED, "How am I supposed to carry that? It's huge!")
            npc(ChatAnim.ANNOYED, LAZIM, "Oh, stop whining. The last adventurer who helped me was carrying around a girl in a barrel.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Zamorak only knows why, but ${if (player?.isMale != false) "he" else "she"} didn't complain.")
            goto("end")

        label("block_20")
            npc(ChatAnim.HAPPY, LAZIM, "That should be enough to use for the statue's body.")
            npc(ChatAnim.NEUTRAL, LAZIM, "All you have to do with it, adventurer, is chisel it into the body of the statue.")
            goto("end")

        label("big_block_32")
            player(ChatAnim.NEUTRAL, "I have this large block of sandstone you gave me...")
            npc(ChatAnim.ASKING, LAZIM, "I told you to carve it into the base of the statue, correct?")
            player(ChatAnim.NEUTRAL, "Yes, you did.")
            npc(ChatAnim.ANGRY, LAZIM, "Then why are you standing around brainlessly? Get on with it!")
            goto("end")

        label("made_base")
            player(ChatAnim.HAPPY, "I've made the base of the statue!")
            npc(ChatAnim.HAPPY, LAZIM, "Excellent. Now, just put it on the flat ground next to me.")
            goto("end")

        label("after_base")
            exec { player, _ -> set(player, VB_BODY_BLURB, 1) }
            player(ChatAnim.ASKING, "What do you want me to do now?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Hmph. Well, the base of the statue is done, but it needs a body. Twenty kilograms should be enough for you to make it.")
            options(
                DialogueOption("weights", "So, how much do different blocks of sandstone weigh?", expression = ChatAnim.ASKING),
                DialogueOption("end", "I'll do it right away!")
            )

        label("big_block_20")
            player(ChatAnim.NEUTRAL, "I have this large block of sandstone you gave me.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Very nice, adventurer. You're supposed to make it into the statue's body.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Get your chisel ready and start working.")
            goto("end")

        label("made_body")
            player(ChatAnim.HAPPY, "I've made the statue's body!")
            npc(ChatAnim.HAPPY, LAZIM, "Well done, adventurer. Not as dense as you look.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Go on, add it to the base of the statue.")
            goto("end")

        label("after_body")
            npc(ChatAnim.ANGRY, LAZIM, "You utter incompetent! Have you added the body to the statue yet?")
            player(ChatAnim.ANNOYED, "Of course I have!")
            npc(ChatAnim.THINKING, LAZIM, "Hmm, then perhaps I'm still missing something...")
            player(ChatAnim.ASKING, "What do you want me to do next?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Oh, I don't know, adventurer. Go and chisel the statue a bit more, or something.")
            player(ChatAnim.NEUTRAL, "Okay then.")
            goto("end")

        label("choose_head")
            npc(ChatAnim.THINKING, LAZIM, "It shouldn't have taken this long... did I miscalculate?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Ah, adventurer. As you can see, the statue is nearly complete. All it needs is a head.")
            npc(ChatAnim.NEUTRAL, LAZIM, "The head should be made out of granite, which you can find in that quarry nearby.")
            npc(ChatAnim.NEUTRAL, LAZIM, "As for whose head... well, perhaps I'll let you impose your own artistic vision on it.")
            goto("whose")
        label("whose")
            npc(ChatAnim.ASKING, LAZIM, "Whose head do you think should be on the statue?")
            goto("head_menu") // a label is a stage of its own: the line above does not run on into it
        label("head_menu")
            options(
                DialogueOption("mine", "I think it should have my head!", expression = ChatAnim.HAPPY),
                DialogueOption("lazims", "I think it should have your head."),
                DialogueOption("gods", "I think it should have a god's head."),
                DialogueOption("camels", "I think it should have a camel's head.", skipPlayer = true),
                DialogueOption("dwarf", "You know, I've done something like this before...", skipPlayer = true,
                    optionIf = { p, _ -> isQuestComplete(p, Quests.THE_GIANT_DWARF) && vb(p, VB_HEAD_BLURB) == 0 })
            )

        label("mine")
            exec { player, _ -> set(player, VB_SMACKDOWN, 1) }
            npc(ChatAnim.AMAZED, LAZIM, "Are you mad?")
            npc(ChatAnim.ANGRY, LAZIM, "You'd start carving it, then you'd take a helmet off or change your hairstyle, and nobody would know who on Gielinor it was supposed to be!")
            npc(ChatAnim.NEUTRAL, LAZIM, "Statues are far more permanent than you adventurers and your fashions.")
            player(ChatAnim.SAD, "So I can't put my head on the statue?")
            npc(ChatAnim.ANNOYED, LAZIM, "No. Now choose something sensible.")
            goto("head_menu")

        label("lazims")
            exec { player, _ -> choose(player, 0) }
            player(ChatAnim.HAPPY, "After all, it's your statue.")
            npc(ChatAnim.HAPPY, LAZIM, "Why, that's very generous of you, adventurer.")
            npc(ChatAnim.SUSPICIOUS, LAZIM, "Are you hoping for a bigger reward for saying that?")
            player(ChatAnim.HALF_GUILTY, "Er, maybe.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Wonderful. Well, at least you have me here for reference.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Now, go and find a suitable block of granite and make that head.")
            npc(ChatAnim.NEUTRAL, LAZIM, "And do try to remember which one it is you're carving.")
            goto("end")

        label("gods")
            npc(ChatAnim.THINKING, LAZIM, "I see...")
            npc(ChatAnim.ASKING, LAZIM, "And which god were you thinking of? There's very little reference material here in the desert.")
            player(ChatAnim.NEUTRAL, "That's true.")
            player(ChatAnim.ASKING, "Whose head do you think I should make?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, some of the people in the desert worship a god called Icthlarin.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Or, if you prefer, I'm sure you could sculpt Zamorak instead.")
            options(
                DialogueOption("zamorak", "I'll use Zamorak's head for the statue."),
                DialogueOption("icthlarin", "I'll use Icthlarin's head for the statue.")
            )
        label("zamorak")
            exec { player, _ -> choose(player, 1) }
            npc(ChatAnim.HAPPY, LAZIM, "Ah, an excellent choice.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Now you should find a suitable block of granite, and make that head.")
            npc(ChatAnim.ANNOYED, LAZIM, "Try to remember which head you've decided to carve - I know you adventurers. Memories like fishing nets.")
            goto("end")
        label("icthlarin")
            exec { player, _ -> choose(player, 2) }
            npc(ChatAnim.NEUTRAL, LAZIM, "An interesting choice - I'm sure there's some reference material you can use around here.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Find a suitable block of granite, and get carving.")
            npc(ChatAnim.ANNOYED, LAZIM, "And make sure to remember which one you're supposed to be carving. I've known some of you adventurers to forget things you were told three seconds ago.")
            goto("end")

        label("camels")
            exec { player, _ -> choose(player, 3) }
            npc(ChatAnim.ASKING, LAZIM, "A human statue with a camel's head? Is there any particular reason?")
            player(ChatAnim.HALF_GUILTY, "Er, no. I just thought it would be funny.")
            npc(ChatAnim.THINKING, LAZIM, "Well, it is appropriate, all things considered...")
            npc(ChatAnim.NEUTRAL, LAZIM, "Very well, it'll work well in a desert setting. Now, find a suitable block of granite, and carve that head.")
            npc(ChatAnim.ANNOYED, LAZIM, "Make sure you remember which head you're carving. The last adventurer who tried to help me forgot half- way through carving, and produced the strangest mixture of camel and human I've ever seen.")
            goto("end")

        label("dwarf")
            player(ChatAnim.NEUTRAL, "You know, I've done something like this before.")
            player(ChatAnim.HAPPY, "I had to help rebuild a statue in the city of Keldagrim, and then choose whose head should be placed on the top!")
            npc(ChatAnim.ANNOYED, LAZIM, "Keldagrim? Hmph. Technically good sculptors, the dwarves, but they have no sense of art.")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'm sure that none of them would even think of travelling to the desert and building a statue here.")
            player(ChatAnim.ASKING, "Can I use the head I chose for that statue on yours?")
            npc(ChatAnim.ASKING, LAZIM, "Do you even remember what it looked like?")
            player(ChatAnim.HALF_GUILTY, "Er... no.")
            npc(ChatAnim.ANNOYED, LAZIM, "Then no, you can't. Now, choose something else.")
            goto("head_menu")

        label("no_head")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, adventurer, get on with crafting that granite head for me. Or do you want to change the one you've chosen?")
            options(
                DialogueOption("keep_choice", "No, I'll stay with the one I chose first."),
                DialogueOption("change", "Yes, I'd like to change my choice.")
            )
        label("keep_choice")
            npc(ChatAnim.NEUTRAL, LAZIM, "Your faith in yourself is impressive... and somewhat misguided. You're planning to carve ${headWord(player)} head for the statue, remember that.")
            goto("end")

        label("have_granite")
            player(ChatAnim.HAPPY, "I've got some stone for the statue's head!")
            npc(ChatAnim.NEUTRAL, LAZIM, "Excellent. That medium-sized block you have there should be perfect. Just craft it into the correct head.")
            goto("end")

        label("hold_it")
            npc(ChatAnim.ANGRY, LAZIM, "Hold it! I know you adventurers.")
            npc(ChatAnim.SUSPICIOUS, LAZIM, "I bet you've managed to make the wrong head, or something like that.")
            player(ChatAnim.NEUTRAL, "I know what I'm doing, honest...")
            npc(ChatAnim.ANNOYED, LAZIM, "I don't care if you think you know what you're doing. Let me have a look at that head.")
            player(ChatAnim.ROLLING_EYES, "Fine, fine...")
            goto("look")

        label("check_head")
            player(ChatAnim.NEUTRAL, "I have a head for the statue, but...")
            player(ChatAnim.WORRIED, "I'm not sure it's the right one.")
            goto("look")
        label("look")
            npc(ChatAnim.THINKING, LAZIM, "Let me see...")
            exec { player, _ ->
                val right = inInventory(player, EnakhrasLament.chosenHead(player))
                if (right) setAttribute(player, ATTR_HEAD_OK, true)
                loadLabel(player, (if (right) "right_" else "wrong_") + vb(player, VB_HEAD_CHOICE))
            }

        label("right_0")
            npc(ChatAnim.NEUTRAL, LAZIM, "You decided to make the statue's head look like me, you said.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Hmm. I don't think much of your artistic skills, adventurer, but it's a passable likeness.")
            goto("right")
        label("right_1")
            npc(ChatAnim.NEUTRAL, LAZIM, "You said you'd make the statue's head look like Zamorak.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Hmm. You're not a particularly good sculptor, adventurer, but it's at least recognisable.")
            goto("right")
        label("right_2")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, you said that you'd make the statue's head look like Icthlarin.")
            npc(ChatAnim.NEUTRAL, LAZIM, "You're not much of an artist, but at least you did your research. It'll pass.")
            goto("right")
        label("right_3")
            npc(ChatAnim.NEUTRAL, LAZIM, "You said you'd make the statue's head look like a camel, and that looks like...")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, it wouldn't fool a camel, but it's close enough for the statue.")
            goto("right")
        label("right")
            exec { player, _ -> if (fromStatue) runTask(player, 1) { StatueFallCutscene(player).start() } }
            goto("end")

        label("wrong_0")
            npc(ChatAnim.ANGRY, LAZIM, "...You really have a shorter attention span than a grain of sand, don't you?")
            npc(ChatAnim.ANGRY, LAZIM, "You said you'd make the statue's head look like me, not like modern art!")
            player(ChatAnim.SAD, "I'm sorry, I'll remember next time.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Perhaps it was too difficult for you. Do you want to change what head you'll make?")
            goto("change_menu")
        label("wrong_1")
            npc(ChatAnim.ANGRY, LAZIM, "Do you even remember who you were supposed be carving?")
            npc(ChatAnim.ANGRY, LAZIM, "It was supposed to be Zamorak, not the horrific monstrosity you've carved!")
            player(ChatAnim.HALF_GUILTY, "But I thought that was what he looked like.")
            npc(ChatAnim.ANGRY, LAZIM, "How dare you?")
            npc(ChatAnim.HALF_GUILTY, LAZIM, "Ahem, that is to say, er...")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, it was obviously too tough for you. Do you want to change what head you'll make?")
            goto("change_menu")
        label("wrong_2")
            npc(ChatAnim.ASKING, LAZIM, "Weren't you supposed to be carving Icthlarin's head?")
            player(ChatAnim.HALF_GUILTY, "...I was?")
            npc(ChatAnim.ANNOYED, LAZIM, "Well, you're paying lots of attention, aren't you? Honestly, you adventurers.")
            npc(ChatAnim.NEUTRAL, LAZIM, "It would be easier on your poor little brain if you changed what head you'll make, don't you agree?")
            goto("change_menu")
        label("wrong_3")
            npc(ChatAnim.ANGRY, LAZIM, "I don't believe it. You said you were planning to make a camel head, but what's this?")
            player(ChatAnim.HALF_GUILTY, "Er, not a camel head?")
            npc(ChatAnim.HAPPY, LAZIM, "Correct, adventurer! Have a cake.")
            player(ChatAnim.HAPPY, "Really?")
            npc(ChatAnim.ANGRY, LAZIM, "Of course not! Why would I give something to you for having a worse memory than a piece of burnt fish?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Do you want to change what head you'll make to something you have a chance of remembering?")
            goto("change_menu") // a label is a stage of its own: the line above does not run on into it
        label("change_menu")
            options(
                DialogueOption("stay", "No, I'll stay with the one I chose first."),
                DialogueOption("change", "Yes, I'd like to change my choice.")
            )
        label("stay")
            npc(ChatAnim.NEUTRAL, LAZIM, "Fair enough. Remember, you're carving ${if (player.vbOr(VB_HEAD_CHOICE) == 0) "my" else headWord(player)} head for the statue.")
            goto("end")
        label("change")
            npc(ChatAnim.ASKING, LAZIM, "Well, which will you choose this time?")
            goto("head_menu")

        label("end")
    }

    private fun choose(player: Player, head: Int) {
        set(player, VB_HEAD_BLURB, 1)
        set(player, VB_HEAD_CHOICE, head)
        removeAttribute(player, ATTR_HEAD_OK)
    }
}

/** Lazim inside the temple (stages 20 to 65) and after the quest. */
class LazimTempleDialogue : DialogueLabeller() {
    private val limbs = intArrayOf(Items.STONE_RIGHT_ARM_6998, Items.STONE_LEFT_ARM_6997, Items.STONE_LEFT_LEG_6999, Items.STONE_RIGHT_LEG_7000)
    private val taken = intArrayOf(EnakhrasLament.VB_RIGHT_ARM, EnakhrasLament.VB_LEFT_ARM, EnakhrasLament.VB_LEFT_LEG, EnakhrasLament.VB_RIGHT_LEG)
    private val locks = intArrayOf(EnakhrasLament.VB_RIGHT_ARM_LOCK, EnakhrasLament.VB_LEFT_ARM_LOCK, EnakhrasLament.VB_LEFT_LEG_LOCK, EnakhrasLament.VB_RIGHT_LEG_LOCK)

    private fun lost(p: Player, i: Int) = isOn(p, taken[i]) && !isOn(p, locks[i]) && !inInventory(p, limbs[i]) && !inBank(p, limbs[i])
    private fun hasLimb(p: Player) = limbs.any { inInventory(p, it) }
    private fun headState(p: Player) = when {
        !isOn(p, VB_HANDED_HEAD) -> 0
        inInventory(p, EnakhrasLament.chosenHead(p)) -> 1
        else -> 2
    }
    private fun lostCamulet(p: Player) = !inInventory(p, CAMULET) && !inEquipment(p, CAMULET) && !inBank(p, CAMULET)

    override fun addConversation() {
        exec { player, _ ->
            val stage = questStage(player)
            loadLabel(player, when {
                stage >= COMPLETE && !isOn(player, VB_QUESTEND) -> "after_quest"
                stage >= COMPLETE -> "after_again"
                stage >= HELPING -> "wall"
                stage >= TOP_FLOOR -> "gate"
                stage >= PUZZLES -> "middle"
                !isOn(player, VB_REALLY_A_MAGE) -> "explain"
                (0..3).any { lost(player, it) } -> "lost_" + (0..3).first { lost(player, it) }
                else -> "menu"
            })
        }

        label("explain")
            exec { player, _ -> set(player, VB_REALLY_A_MAGE, 1) }
            npc(ChatAnim.HAPPY, LAZIM, "Ah, excellent, it's all gone as planned.")
            player(ChatAnim.AMAZED, "Gone as planned?")
            player(ChatAnim.ANGRY, "We just fell through the ground into some weird temple!")
            npc(ChatAnim.HAPPY, LAZIM, "Of course we did! That's why I had you build a statue.")
            player(ChatAnim.SUSPICIOUS, "I don't think you really are a sculptor. What are you looking for in this temple?")
            npc(ChatAnim.HALF_GUILTY, LAZIM, "Oh, nothing. No treasure here. No priceless artefacts from the lost ages of Gielinor, or anything like that.")
            player(ChatAnim.NEUTRAL, "I'll be leaving, then.")
            npc(ChatAnim.WORRIED, LAZIM, "Wait! If you help me, then...")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'll give you a share of whatever we find.")
            player(ChatAnim.HAPPY, "That sounds better. So, where's the treasure?")
            npc(ChatAnim.NEUTRAL, LAZIM, "At the top of the temple. We've fallen through to the very bottom, so you'll have to climb up to the next floor.")
            player(ChatAnim.NEUTRAL, "That's good, but...")
            goto("further")

        label("menu")
            options(
                DialogueOption("further", "How do I get further into the temple?"),
                DialogueOption("limbs", "Could you make these stone limbs easier to carry?", optionIf = { p, _ -> hasLimb(p) }),
                DialogueOption("where_head", "Do you know where the statue's head is?", skipPlayer = true),
                DialogueOption("pedestal", "Can you help me with this pedestal I've found?", optionIf = { p, _ -> isOn(p, VB_SEEN_PEDESTAL) })
            )

        label("further")
            player(ChatAnim.ASKING, "How do I get further into the temple?")
            npc(ChatAnim.NEUTRAL, LAZIM, "The stories I've heard say there are odd doors in this temple, that have locks that don't need keys, but... rather large limbs.")
            player(ChatAnim.WORRIED, "Yuck!")
            npc(ChatAnim.NEUTRAL, LAZIM, "You can use your chisel or pick to take them from the statue. They should be the right size.")
            npc(ChatAnim.HAPPY, LAZIM, "Be thankful they're the statue's limbs and not yours, adventurer.")
            goto("end")

        label("limbs")
            player(ChatAnim.SAD, "They're really heavy, and they weigh me down.")
            npc(ChatAnim.ANGRY, LAZIM, "Of course not! I'm not a carnival conjurer.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Adversity builds character, adventurer. Heft them around by yourself.")
            player(ChatAnim.SAD, "Oh, okay.")
            goto("end")

        label("where_head")
            player(ChatAnim.ASKING, "Do you know where the statue's head is?")
            exec { player, _ -> loadLabel(player, "head_" + headState(player)) }
        label("head_0")
            exec { player, _ -> set(player, VB_HANDED_HEAD, 1); addItemOrDrop(player, EnakhrasLament.chosenHead(player)) }
            npc(ChatAnim.NEUTRAL, LAZIM, "Ah, it fell off when the statue dropped through the ceiling. I've been keeping it safe since then.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Try not to lose it, adventurer.")
            goto("end")
        label("head_1")
            npc(ChatAnim.ROLLING_EYES, LAZIM, "...You're carrying it, adventurer.")
            npc(ChatAnim.HAPPY, LAZIM, "Been at the Asgarnian Ale a little too much, have we?")
            goto("end")
        label("head_2")
            exec { player, _ -> addItemOrDrop(player, EnakhrasLament.chosenHead(player)) }
            npc(ChatAnim.ANNOYED, LAZIM, "You didn't get far from here before you mislaid it.")
            npc(ChatAnim.NEUTRAL, LAZIM, "This time, try not to drop it.")
            goto("end")

        label("pedestal")
            player(ChatAnim.ASKING, "Can you help me with this pedestal I've found?")
            npc(ChatAnim.ASKING, LAZIM, "What pedestal?")
            player(ChatAnim.NEUTRAL, "It's on the floor above this. It looks sort of important.")
            npc(ChatAnim.ASKING, LAZIM, "Really? Did it have some sort of recess on the top?")
            exec { player, _ -> if (isOn(player, VB_WRONG_HEAD)) loadLabel(player, "tried_head") }
            player(ChatAnim.NEUTRAL, "Now that you mention it, it did...")
            npc(ChatAnim.NEUTRAL, LAZIM, "In that case, perhaps you should try using the head of the statue on it.")
            goto("where_head")
        label("tried_head")
            player(ChatAnim.NEUTRAL, "Yes, and I tried using the statue's head with it...")
            player(ChatAnim.SAD, "...but it didn't fit properly.")
            npc(ChatAnim.THINKING, LAZIM, "Hmm. Intriguing, adventurer.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Perhaps you should find out what shape the recess is, so you can sculpt something that will fit in it.")
            player(ChatAnim.ASKING, "Are you sure that will work?")
            npc(ChatAnim.ANNOYED, LAZIM, "Adventurer, I know more about this temple than you do.")
            npc(ChatAnim.NEUTRAL, LAZIM, "All you need to do is make a mould of the recess somehow, then use it as a guide to make another head.")
            npc(ChatAnim.NEUTRAL, LAZIM, "It should be made from the same granite as the statue's head was.")
            goto("end")

        label("lost_0")
            exec { player, _ -> addItemOrDrop(player, limbs[0]) }
            player(ChatAnim.HALF_GUILTY, "I mislaid the statue's right arm.")
            npc(ChatAnim.NEUTRAL, LAZIM, "I suppose I'm useful to have around at these times. I found it when you dropped it around here.")
            goto("end")
        label("lost_1")
            exec { player, _ -> addItemOrDrop(player, limbs[1]) }
            player(ChatAnim.HALF_GUILTY, "I can't find the statue's left arm.")
            npc(ChatAnim.NEUTRAL, LAZIM, "It's lucky for you that I notice these things. Here, you managed to drop it in this room.")
            goto("end")
        label("lost_2")
            exec { player, _ -> addItemOrDrop(player, limbs[2]) }
            player(ChatAnim.HALF_GUILTY, "Er... I don't know where I put the statue's left leg.")
            npc(ChatAnim.ANNOYED, LAZIM, "You dropped it near the statue. Do I have to hold your hand through everything?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Here it is.")
            goto("end")
        label("lost_3")
            exec { player, _ -> addItemOrDrop(player, limbs[3]) }
            player(ChatAnim.HALF_GUILTY, "I lost the statue's right leg.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Well, it didn't go far - I found it in here. Take better care of it next time.")
            goto("end")

        label("middle")
            npc(ChatAnim.HAPPY, LAZIM, "Well done unlocking those doors, adventurer. Did you have any problems?")
            player(ChatAnim.WORRIED, "I saw some really strange visions. Everything went grey...")
            npc(ChatAnim.NEUTRAL, LAZIM, "Those are some of the traps to keep people away from this temple.")
            npc(ChatAnim.NEUTRAL, LAZIM, "Thankfully, they didn't send you mad this time.")
            player(ChatAnim.WORRIED, "That doesn't sound good.")
            player(ChatAnim.ASKING, "So, are we at the top of the temple now?")
            npc(ChatAnim.NEUTRAL, LAZIM, "No, there is another floor above this. You have to go up a ladder in the room to the north.")
            player(ChatAnim.HAPPY, "Hah, that's easy. Treasure, here I come!")
            npc(ChatAnim.NEUTRAL, LAZIM, "There's a magic barrier in the way. And right now, it won't let anything through.")
            player(ChatAnim.SAD, "Oh...")
            player(ChatAnim.ASKING, "Is there any other way to get upstairs?")
            npc(ChatAnim.NEUTRAL, LAZIM, "No, but I suspect the other rooms on this floor have magical properties. If you solve all the puzzles they present, then...")
            player(ChatAnim.ASKING, "How will I know when I've solved them?")
            npc(ChatAnim.NEUTRAL, LAZIM, "Oh, it'll be quite obvious.")
            npc(ChatAnim.NEUTRAL, LAZIM, "The globes on the pedestal here will also light when you've solved the room they correspond to.")
            goto("end")

        label("gate")
            npc(ChatAnim.NEUTRAL, LAZIM, "The treasure's up ahead, adventurer. Be careful of the traps.")
            player(ChatAnim.WORRIED, "What traps?")
            npc(ChatAnim.HALF_GUILTY, LAZIM, "Oh, I don't know. Perhaps, say, huge skeletons that'll tear your arms and legs off?")
            player(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.HAPPY, LAZIM, "Nothing, adventurer, nothing. You just trot along and get that treasure, now.")
            goto("end")

        label("wall")
            npc(ChatAnim.ASKING, LAZIM, "Well, adventurer, do you have the treasure yet?")
            player(ChatAnim.SAD, "There doesn't seem to be any treasure there.")
            npc(ChatAnim.AMAZED, LAZIM, "None at all?")
            player(ChatAnim.THINKING, "Hmm... the big skeleton promised to give me something if I helped him.")
            npc(ChatAnim.HAPPY, LAZIM, "Ah ha! So, it's not attacking you? Well done, adventurer. Your second brain cell must be working overtime today.")
            goto("end")

        label("after_quest")
            exec { player, _ -> set(player, VB_QUESTEND, 1) }
            npc(ChatAnim.ANGRY, LAZIM, "Well, thank you, adventurer. You've just deprived me of a wonderful chance to learn from one of Zamorak's first followers.")
            player(ChatAnim.ASKING, "What? What about that treasure you were looking for?")
            npc(ChatAnim.ANGRY, LAZIM, "You utter imbecile! Did you think I was looking for gold?")
            npc(ChatAnim.ANGRY, LAZIM, "I want knowledge!")
            player(ChatAnim.HALF_GUILTY, "Um... sorry.")
            npc(ChatAnim.ANGRY, LAZIM, "'Sorry' won't bring those Mahjarrat back.")
            npc(ChatAnim.SAD, LAZIM, "*sigh* I might as well stay to study this temple. It has some interesting magical properties.")
            player(ChatAnim.HAPPY, "Ooh, you're a mage? Can you teach me any spells?")
            npc(ChatAnim.THINKING, LAZIM, "Well...")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'm sure I've dropped hints the size of Varrock, but you might not have noticed. I'm a Zamorakian mage.")
            npc(ChatAnim.NEUTRAL, LAZIM, "If you really want to learn my spells, you'll have to dedicate yourself to Zamorak.")
            options(
                DialogueOption("refuse", "I couldn't do that!"),
                DialogueOption("sign_up", "Sure, sign me up!", skipPlayer = true)
            )
        label("refuse")
            npc(ChatAnim.NEUTRAL, LAZIM, "Then you won't be learning any of my spells.")
            npc(ChatAnim.HAPPY, LAZIM, "Ha ha ha ha!")
            player(ChatAnim.ANNOYED, "You're not very nice, are you?")
            npc(ChatAnim.NEUTRAL, LAZIM, "What did you expect from a Zamorakian mage?")
            goto("end")
        label("sign_up")
            npc(ChatAnim.HAPPY, LAZIM, "You really thought I would teach you my secrets just like that? Ha ha ha! You are a naive fool.")
            player(ChatAnim.ANNOYED, "That's not very nice of you.")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'm a mage of Zamorak, after all. What else do you expect?")
            goto("end")

        label("after_again")
            npc(ChatAnim.NEUTRAL, LAZIM, "How are you and your defective brain doing nowadays, adventurer?")
            exec { player, _ -> if (lostCamulet(player)) loadLabel(player, if (freeSlots(player) > 0) "camulet_back" else "camulet_full") }
            player(ChatAnim.ANGRY, "Hey! That's not very nice.")
            npc(ChatAnim.NEUTRAL, LAZIM, "I'm not very nice. If you want to see who ruined all of my plans, adventurer, just look in a mirror.")
            player(ChatAnim.NEUTRAL, "Suit yourself. At least I got a nice amulet for my trouble.")
            goto("end")
        label("camulet_full")
            player(ChatAnim.SAD, "I've lost the amulet that Akthanakos gave me.")
            npc(ChatAnim.ANNOYED, LAZIM, "You scatterbrained fool. You dropped it in here. Since you have no space to carry it, I can't give it back yet.")
            goto("end")
        label("camulet_back")
            player(ChatAnim.SAD, "I've lost the amulet that Akthanakos gave me.")
            npc(ChatAnim.ANNOYED, LAZIM, "You really are an idiot, aren't you? You dropped it in here when you left. Try not to lose it next time.")
            exec { player, _ -> addItemOrDrop(player, CAMULET) }
            item(Item(CAMULET), "Lazim returns the Camulet to you.")

        label("end")
    }
}

/** Pentyn, the frozen knight of Avarrocka: talk, food, and the hints he gives once fed (the blood room). */
class PentynDialogue(private val food: Int = -1) : DialogueLabeller() {
    private val r = RandomFunction.random(3)
    private val r4 = RandomFunction.random(4)
    private val r6 = RandomFunction.random(6)

    companion object {
        val BREAD = intArrayOf(Items.BREAD_2309)
        val PIZZA = intArrayOf(2289, 2293, 2297, 2301)
        val CAKE = intArrayOf(Items.CAKE_1891, Items.CHOCOLATE_CAKE_1897)
        val TOPPED_POTATO = intArrayOf(6703, 6705, 7054, 7056, 7058, 7060)
        val PIE = intArrayOf(2323, 2325, 2327, 7178, 7188, 7198, 7208, 7218)
        val HALF = intArrayOf(2331, 2333, 2335, 1893, 1895, 1899, 1901, 2291, 2295, 2299, 2303, 7180, 7190, 7200, 7210, 7220)
        val VEG = intArrayOf(1942, 1957, 1982, 5986, 5504, 1955)
        fun kind(id: Int): String {
            val def = ItemDefinition.forId(id)
            val name = def.name.lowercase()
            return when {
                id in BREAD || id in PIE -> "bread"
                id in PIZZA -> "pizza"
                id in CAKE -> "cake"
                id in TOPPED_POTATO -> "topped"
                id == Items.BAKED_POTATO_6701 -> "potato"
                id in HALF || name.startsWith("half ") || name.startsWith("2/3 ") || name.startsWith("slice of") -> "half"
                id == Items.CABBAGE_1965 -> "cabbage"
                id in VEG -> "veg"
                listOf("batta", "crunchies", "gnomebowl", "toad", "worm", "chocolate bomb", "veg ball", "tangled", "fruit blast", "drunk dragon", "blurberry").any { it in name } -> "gnome"
                !def.hasAction("eat") && !def.hasAction("drink") -> "inedible"
                listOf("meat", "chicken", "shrimps", "trout", "salmon", "lobster", "swordfish", "tuna", "shark", "pike", "bass", "herring", "sardine", "mackerel", "cod", "anchovies", "monkfish", "karambwan", "rabbit", "ugthanki").any { name.startsWith("cooked $it") || name == it || name.endsWith(" $it") } -> "meat"
                else -> "other"
            }
        }
        fun eaten(kind: String) = kind in listOf("bread", "pizza", "cake", "topped")
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                food >= 0 && !isOn(player, VB_BLOOD) -> "feed"
                isOn(player, VB_BLOOD) -> "hints"
                else -> "talk"
            })
        }

        label("talk")
            npc(ChatAnim.ANGRY, PENTYN, "Have you come to torture me again?")
            player(ChatAnim.AMAZED, "What?")
            npc(ChatAnim.ANGRY, PENTYN, "Oh, you may look human, but I know you're not. I've heard stories.")
            npc(ChatAnim.ANGRY, PENTYN, "How you Mahjarrat can take on any form, and use magic to inflict pain without any weapons.")
            player(ChatAnim.WORRIED, "I, er... what?")
            player(ChatAnim.NEUTRAL, "I have no idea what you're talking about, but I'm just as human as you are.")
            npc(ChatAnim.ANGRY, PENTYN, "You'll never get what you want from me. I'm a soldier of Avarrocka, and will stand strong!")
            player(ChatAnim.WORRIED, "Look, I'm not going to hurt you!")
            npc(ChatAnim.SAD, PENTYN, "Besides, I am already wounded, and have been so for many years, thanks to this spell you cast on me. And hungry. So very, very hungry.")
            goto("end")

        label("feed")
            player(ChatAnim.HAPPY, when (r) {
                0 -> "I've got some food you can have. It's quite tasty."
                1 -> "Here, try this. It should fill you up."
                else -> "Have some of this food. It's really good, I promise!"
            })
            exec { player, _ ->
                val k = kind(food)
                if (eaten(k)) {
                    if (!removeItem(player, food)) { loadLabel(player, "end"); return@exec }
                    set(player, VB_BLOOD, 1)
                    EnakhrasLament.roomSolved(player)
                }
                loadLabel(player, "k_$k")
            }
        label("k_bread")
            npc(ChatAnim.HAPPY, PENTYN, "My daughter was learning to cook this when I left.")
            npc(ChatAnim.SAD, PENTYN, "I haven't remembered her in so long... thank you for reminding me of her.")
            goto("better")
        label("k_pizza")
            npc(ChatAnim.HAPPY, PENTYN, "My son loved this dish. He would have eaten it every day if we had let him.")
            npc(ChatAnim.SAD, PENTYN, "I haven't remembered him in so long... thank you for reminding me of him.")
            goto("better")
        label("k_cake")
            npc(ChatAnim.ASKING, PENTYN, "A cake? There's nothing to celebrate, is there?")
            npc(ChatAnim.SAD, PENTYN, "So many years gone by. My children must have grown up and left home.")
            npc(ChatAnim.SAD, PENTYN, "I haven't remembered them in so long... thank you for reminding me of them.")
            goto("better")
        label("k_topped")
            npc(ChatAnim.HAPPY, PENTYN, "That doesn't look too bad at all.")
            npc(ChatAnim.HAPPY, PENTYN, "It could almost be my wife's wonderful cooking.")
            npc(ChatAnim.SAD, PENTYN, "I haven't remembered her in so long... thank you for reminding me of her.")
            goto("better")
        label("k_potato")
            npc(ChatAnim.ANNOYED, PENTYN, "Did you just dig that up and throw it into an oven?")
            npc(ChatAnim.ANNOYED, PENTYN, "It doesn't look good at all.")
            npc(ChatAnim.NEUTRAL, PENTYN, "I'd prefer it with some sort of topping...")
            goto("rejected")
        label("k_cabbage")
            npc(ChatAnim.ANGRY, PENTYN, "What do you take me for? A rabbit?")
            goto("rejected")
        label("k_veg")
            npc(ChatAnim.ANNOYED, PENTYN, "What's this? Did you just dig it out of the ground?")
            goto("rejected")
        label("k_meat")
            npc(ChatAnim.ANGRY, PENTYN, when (r) {
                0 -> "What do you think I am, a bear? It's not even seasoned!"
                1 -> "I'm a civilised man, not a barbarian gnawing on his kill!"
                else -> "Oh, how pleasant. I'm surprised you remembered to cook it after you killed it!"
            })
            goto("rejected")
        label("k_half")
            npc(ChatAnim.ANGRY, PENTYN, when (r6) {
                0 -> "I'm hungry, but not so hungry that I'll eat your leftovers."
                1 -> "That's revolting! Why would you give people food you've already eaten half of?"
                2 -> "I'm not touching that!"
                3 -> "I might have enjoyed that food if you hadn't already eaten part of it."
                4 -> "So, you're throwing scraps of food to me like I'm a dog, are you?"
                else -> "If only you could feel the bite of my sword!"
            })
            goto("rejected")
        label("k_gnome")
            npc(ChatAnim.ANGRY, PENTYN, "Do you think I'm a gnome, or something? I'm not going to eat that!")
            goto("rejected")
        label("k_other")
            npc(ChatAnim.ANGRY, PENTYN, when (r) {
                0 -> "What are you trying to feed me? I don't want that!"
                1 -> "Are you just trying to feed me everything you have?"
                else -> "What do you take me for? A goat who'll eat whatever's in front of him?"
            })
            goto("rejected")
        label("k_inedible")
            npc(ChatAnim.ANGRY, PENTYN, when (r) {
                0 -> "What are you trying to do, kill me?"
                1 -> "Oh, I get it, you're experimenting on me with different things to see what I'll eat."
                else -> "I'm not going to eat something your cat dragged in!"
            })
            goto("rejected")
        label("rejected")
            npc(ChatAnim.SAD, PENTYN, when (r4) {
                0 -> "I'd rather have some good human home baking."
                1 -> "Some fresh home baking would be delicious."
                2 -> "I'd like something that's had some care put into making it."
                else -> "I'd like to have a hearty meal fresh from the oven."
            })
            goto("end")

        label("better")
            player(ChatAnim.ASKING, "Are you feeling better now?")
            npc(ChatAnim.HAPPY, PENTYN, "Yes, thank you.")
            npc(ChatAnim.HAPPY, PENTYN, "The food you gave me healed my wounds, and it also reminded me of my family; that helped me to remember who I was.")
            npc(ChatAnim.NEUTRAL, PENTYN, "I'm afraid that I'm trapped here, but I still remember something of this floor of the temple.")
        label("hints")
            npc(ChatAnim.NEUTRAL, PENTYN, "If you need any hints about the rooms nearby, I can give you some help.")
            options(
                DialogueOption("fountain", "Tell me about the room with the fountain.", skipPlayer = true),
                DialogueOption("furnace", "Tell me about the room with the furnace."),
                DialogueOption("dark", "Tell me about the dark room."),
                DialogueOption("end", "It's okay, I don't need any help.")
            )
        label("fountain")
            npc(ChatAnim.NEUTRAL, PENTYN, "When we came to the temple, that fountain was frosted with ice.")
            npc(ChatAnim.NEUTRAL, PENTYN, "Even chipping at it with swords or lighting fires under it didn't do anything.")
            npc(ChatAnim.THINKING, PENTYN, "My guess is that some sort of magic is keeping it that way.")
            goto("end")
        label("furnace")
            npc(ChatAnim.NEUTRAL, PENTYN, "I tried to go in there, but the smoke was so thick I could barely see the furnace.")
            npc(ChatAnim.NEUTRAL, PENTYN, "It may be that it's blocked, in which case you'll have to clear it out.")
            npc(ChatAnim.NEUTRAL, PENTYN, "A good breeze should do the trick.")
            goto("end")
        label("dark")
            npc(ChatAnim.NEUTRAL, PENTYN, "I never went in there myself, but I peered through the door.")
            npc(ChatAnim.NEUTRAL, PENTYN, "There seemed to be fires of some sort all around the room, but they were burning low.")
            npc(ChatAnim.NEUTRAL, PENTYN, "I'd imagine they've gone out by now.")
            goto("end")

        label("end")
    }
}

/** The first Boneguard, on the top floor: it warns, then attacks. */
class BoneguardDialogue : DialogueLabeller() {
    private val r = RandomFunction.random(3)
    override fun addConversation() {
        exec { player, _ -> set(player, VB_SEEN_BONEGUARD, 1) }
        npc(ChatAnim.ANGRY, EnakhrasLament.BONEGUARD, "Leave this temple at once, or I shall be forced to attack!")
        npc(ChatAnim.ANGRY, EnakhrasLament.BONEGUARD, when (r) {
            0 -> "I will defend this door until I am released from this prison of bone..."
            1 -> "You shall not pass me, unless I crumble into dust!"
            else -> "These bones that trap me will block your path!"
        })
        npc(ChatAnim.ANGRY, EnakhrasLament.BONEGUARD, "Now, flee before I attack you!")
        exec { player, npc -> EnakhraListeners.boneguardStrike(npc, player, false) }
    }
}

/** The second Boneguard (Akthanakos) and Akthanakos himself once freed. */
class AkthanakosDialogue : DialogueLabeller() {
    private fun man(p: Player?) = if (p?.isMale != false) "man" else "woman"
    private fun guard(anim: ChatAnim, vararg m: String) = npc(anim, BIG_BONEGUARD, *m)

    override fun addConversation() {
        exec { player, _ ->
            val stage = questStage(player)
            loadLabel(player, when {
                stage >= REWARDED -> "reward"
                stage == HELPING && vb(player, VB_WALL) >= 3 -> "built"
                stage == HELPING -> "about_menu"
                stage == CRUMBLED && !player.prayer.get(PrayerType.PROTECT_FROM_MELEE) -> "attack"
                stage == CRUMBLED -> "protected"
                else -> "warn"
            })
        }

        label("warn")
            guard(ChatAnim.ANGRY, "Leave this place, before I am forced to attack!")
            goto("end")

        label("attack")
            guard(ChatAnim.ANGRY, "Leave this place, before I am forced to attack!")
            exec { player, npc -> set(player, VB_SEEN_LARGER, 1); EnakhraListeners.boneguardStrike(npc, player, true) }
            goto("end")

        label("protected")
            exec { player, _ -> set(player, VB_SEEN_LARGER, 1) }
            guard(ChatAnim.ANGRY, "Leave this place, before I am forced to attack!")
            guard(ChatAnim.ANGRY, "If you value your life, young ${man(player)}, then flee!")
            guard(ChatAnim.ANGRY, "You should not be here! This is a dangerous place for beings such as you!")
            guard(ChatAnim.NEUTRAL, "I am impressed, young ${man(player)}. You seem to have more resilience than those I have fought off before.")
            guard(ChatAnim.ASKING, "Perhaps, then, you could help me with my predicament?")
            player(ChatAnim.ASKING, "Why, what's wrong?")
            guard(ChatAnim.SAD, "I am trapped in this form against my will... it has been a long and painful struggle to even regain control over my own mind.")
            options(
                DialogueOption("who", "Who's trapped you in this form?", skipPlayer = true),
                DialogueOption("why", "Why did you attack me?")
            )
        label("why")
            player(ChatAnim.ANGRY, "I didn't do anything to deserve it!")
            guard(ChatAnim.SAD, "As I said, I am trapped like this against my will.")
            guard(ChatAnim.ANGRY, "I am forced to defend the one who enslaved me from any harm, even though it disgusts me to do so!")
        label("who")
            player(ChatAnim.ASKING, "Who's trapped you in this form?")
            guard(ChatAnim.ANGRY, "SHE has. She was my rival before we came to this world, and supported that upstart Zamorak in his quest to be a god.")
            guard(ChatAnim.ANGRY, "It angers me to think at how she tricked me into slavery...")
            player(ChatAnim.ASKING, "Yes, I understand, but who is 'she'?")
            guard(ChatAnim.ANGRY, "Her name is Enakhra, and she is the one who made this accursed temple and this boneguard that I am trapped in.")
            guard(ChatAnim.ASKING, "Now, since you show some interest in my situation, will you help me?")
            player(ChatAnim.HAPPY, "Of course, I'll help you out. But first of all, do you have any treasure?")
            player(ChatAnim.HALF_GUILTY, "I, er, was just wondering...")
            guard(ChatAnim.NEUTRAL, "Certainly, young ${man(player)}. If you help me, I will give you a valuable amulet, and some of my knowledge.")
            player(ChatAnim.HAPPY, "That's good enough for me. What do I have to do?")
            exec { player, _ -> set(player, VB_HELPS, 1); EnakhrasLament.setStage(player, HELPING) }
            guard(ChatAnim.NEUTRAL, "Enakhra keeps me trapped in this form with magic.")
            guard(ChatAnim.NEUTRAL, "Her hold over me grew weaker over the years, and I began to build a wall to keep her trapped in her own temple forever.")
            guard(ChatAnim.SAD, "Unfortunately, she has strengthened her spells lately, and I can no longer will myself to continue building.")
            guard(ChatAnim.NEUTRAL, "I want you to finish building this wall, that we might seal her in this temple forever, where she cannot taint the world with her creations again.")
            goto("about_menu") // a label is a stage of its own: the line above does not run on into it

        label("about_menu")
            options(
                DialogueOption("about", "About this wall..."),
                DialogueOption("enakhra", "Could you tell me more about Enakhra?"),
                DialogueOption("yourself", "Could you tell me more about yourself?"),
                DialogueOption("build", "Okay, I'll start building.")
            )
        label("other")
            guard(ChatAnim.ASKING, "Is there anything else you wish to know?")
            goto("about_menu")

        label("about")
            options(
                DialogueOption("stone", "Where do I get the stone?"),
                DialogueOption("how", "How do I build the wall?"),
                DialogueOption("long", "How long will it take?")
            )
        label("stone")
            guard(ChatAnim.NEUTRAL, "There is a pile of rubble nearby, made of blocks that have fallen from the walls and the ceiling over time.")
            guard(ChatAnim.NEUTRAL, "I have been trapped here for several thousand years, after all...")
            goto("other")
        label("how")
            guard(ChatAnim.NEUTRAL, "Since the blocks are heavy, you will need to be quite strong in order to lift them up to the wall.")
            guard(ChatAnim.NEUTRAL, "Once you have placed the stones up on the wall, you must trim them with a chisel so that they do not fall off when you place the next layer.")
            goto("other")
        label("long")
            guard(ChatAnim.NEUTRAL, "I was not far from finishing, I must say. It will most likely only take you three loads to finish building it.")
            goto("other")
        label("enakhra")
            guard(ChatAnim.ANGRY, "She is a coward, and a despicable traitor. She even supported Zamorak when he tried to become a god.")
            guard(ChatAnim.ANGRY, "Of course, even though she built a temple for him, he didn't care, and she's been hiding here ever since.")
            goto("other")
        label("yourself")
            guard(ChatAnim.SAD, "I was once a proud mage, and now look at me. Trapped inside a bone skeleton and forced to defend my rival's temple.")
            guard(ChatAnim.ANGRY, "To think I believed her when she said she wanted to become allies and make amends for our rivalry!")
            guard(ChatAnim.ANGRY, "That two-faced, conniving, backstabbing wretch...")
            guard(ChatAnim.NEUTRAL, "I suppose it is our nature, after all.")
            goto("other")
        label("build")
            guard(ChatAnim.HAPPY, "Thank you. Once you are finished, the wall itself will shield me from most of her magic, and I will be free to move once more.")
            goto("end")

        label("built")
            player(ChatAnim.HAPPY, "The wall's finally built!")
            guard(ChatAnim.HAPPY, "Thank you. Thank you very much for all your help. ")
            guard(ChatAnim.NEUTRAL, "I can feel Enakhra's control over me fading. Finally, I can be free from this imprisonment...")
            exec { player, npc -> EnakhraListeners.freeAkthanakos(player, npc) }
        label("reward")
            npc(ChatAnim.HAPPY, AKTHANAKOS, "After thousands of years... finally, I am no longer her slave.")
            exec { player, _ ->
                if (questStage(player) >= REWARDED) return@exec
                if (freeSlots(player) < 1) { loadLabel(player, "no_room"); return@exec }
                addItemOrDrop(player, CAMULET)
                EnakhrasLament.setStage(player, REWARDED)
            }
            npc(ChatAnim.NEUTRAL, AKTHANAKOS, "As thanks for your help, young ${man(player)}, please take this amulet of mine.")
            player(ChatAnim.ASKING, "Wow. Er, what does it do?")
            npc(ChatAnim.NEUTRAL, AKTHANAKOS, "It allows you to understand the speech of the Ugthanki, my patron animals, and other camels.")
            npc(ChatAnim.NEUTRAL, AKTHANAKOS, "It is also bound to the desert, and can thus transport you back to this temple if you wish.")
            exec { player, _ -> runTask(player, 1) { FinalCutscene(player).start() } }
            goto("end")
        label("no_room")
            npc(ChatAnim.NEUTRAL, AKTHANAKOS, "Honour demands that I reward you... and yet you have no room to carry my reward. Please, return when you can take it from me.")

        label("end")
    }
}

/** Enakhra at her wall, keeping Akthanakos under control. */
class EnakhraDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (questStage(player) >= HELPING) loadLabel(player, "meddle") }
        npc(ChatAnim.ANGRY, ENAKHRA, "Don't interrupt me, human! I have to concentrate.")
        player(ChatAnim.ASKING, "What are you doing?")
        npc(ChatAnim.NEUTRAL, ENAKHRA, "I'm keeping a weapon under control. If my attention wavers...")
        npc(ChatAnim.NEUTRAL, ENAKHRA, "...then it tries to escape me. I must keep it safe for my lord Zamorak.")
        goto("end")

        label("meddle")
            npc(ChatAnim.ANGRY, ENAKHRA, "So, you're determined to meddle in other people's business?")
            player(ChatAnim.ASKING, "What do you mean?")
            npc(ChatAnim.ANGRY, ENAKHRA, "That weapon has suddenly become a lot harder to control.")
            npc(ChatAnim.ANGRY, ENAKHRA, "And I know it's your doing. He's tried to get you to help, hasn't he?")
            player(ChatAnim.ANGRY, "If you're talking about Akthanakos, then yes!")
            npc(ChatAnim.SUSPICIOUS, ENAKHRA, "Of course, I don't suppose he's told you who he's trying to support, has he?")
            player(ChatAnim.THINKING, "Er, no. But if you hate him so much, I suppose he doesn't support Zamorak...")
            npc(ChatAnim.ANGRY, ENAKHRA, "How dare you throw around his name so casually?")
            npc(ChatAnim.NEUTRAL, ENAKHRA, "No, Akthanakos never supported Zamorak. Not even after these thousands of years...")
            npc(ChatAnim.NEUTRAL, ENAKHRA, "He has pledged his allegiance to someone much more foul.")
            player(ChatAnim.ASKING, "Who?")
            npc(ChatAnim.NEUTRAL, ENAKHRA, "...There are some names it is wiser not to mention, human.")
            npc(ChatAnim.ANGRY, ENAKHRA, "Such as the name of my lord Zamorak, that you seem so fond of throwing around.")
            player(ChatAnim.ANNOYED, "But you said 'Zamorak' first!")
            npc(ChatAnim.ANGRY, ENAKHRA, "Out of my sight, you unworthy scum, before I rend your flesh from your bones.")
            npc(ChatAnim.ANGRY, ENAKHRA, "Never dishonour his name again.")
            player(ChatAnim.WORRIED, "Okay...")

        label("end")
    }
}

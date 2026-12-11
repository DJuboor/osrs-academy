package content.minigame.tbwcleanup

import content.data.Quests
import content.minigame.tbwcleanup.TbwCleanup.Refusal
import content.minigame.tbwcleanup.TbwCleanup.Villager
import core.api.*
import core.game.diary.DiaryLevel
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.shops.Shops
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Hack animations 2382 / 6085 / 6086 / 6087 per machete; fence 2385 / 2421 / 2424 / 2427 then 2386; success 2387;
 *   startled push 2390; scenery 2383 (all from upstream MR 1880, not checked in a client).
 * - Sounds 1287 (event), 1288 (cut), 1270 (gem rock), 1282 (gout), 1275 (fence), 1470 (dig), 3038-3042 (swings):
 *   from upstream.
 * - Overlay 377 and varbit 907 shown as a whole percent: from upstream, which said it tested the overlay. Varbits
 *   905/906/908/909 are unused.
 * - Broodoo colours: 2499 green, 2501 yellow, 2503 white (upstream). Mask 6335 poison, 6337 disease, 6339 combat
 *   (OSRS item page plus the cache recolours).
 * - Stick claim size: 10% plus 2% per outfit piece. Only "10 sticks per 1%" and "about 100 sticks for 10%" are
 *   sourced.
 * - Fence: stages per spar (1/2/4), the 500-tick rot and the 2-35 tick repair time (upstream's estimate from
 *   videos).
 * - Medium jungle respawn 150 ticks (the light and dense times are sourced). Spar, XP and favour are given only when
 *   the 4th section falls, inferred from the 1-XP-on-fail note.
 * - Gem rock success chance and gem weights (opal-heavy); 3 gems per rock.
 * - Grove borders 2818-2829 x 3075-3092; the inside/outside door test is x relative to the door tile.
 * - Event-NPC idle despawn 200 ticks; the broodoo drain chance; the insect repellent effect (upstream's halving).
 * - Broodoo shield 100 Crafting XP. The Gabooty shop buy rates are left as shops.json has them.
 */

/**
 * The villagers of Tai Bwo Wannai: who they are, the cleanup explained by Murcaily, trading sticks paid out for
 * favour, Gabooty's shops, Safta Doc's gem machetes, Rionasta's parcel service and Murcaily's hardwood grove doors.
 * Dialogue is the OSRS wiki transcripts' word for word; the few lines no transcript records are marked below.
 */
class TbwVillagers : InteractionListener {
    override fun defineListeners() {
        // Murcaily (2529/2530) is talked to through My Arm's Big Adventure's listener, Gabooty's 2521 through
        // GabootyTrade: both hand over to [TbwVillagers.answer].
        val talkers = Villager.values().filter { it != Villager.MURCAILY }.flatMap { it.ids.toList() }
            .filter { it != Villager.GABOOTY.without }.toIntArray()
        on(talkers, IntType.NPC, "talk-to") { player, node -> answer(player, node as NPC) }

        on(Villager.GABOOTY.withSticks, IntType.NPC, "trade-co-op") { player, _ -> Shops.openId(player, COOP); true }
        on(Villager.GABOOTY.withSticks, IntType.NPC, "trade-drinks") { player, _ -> Shops.openId(player, DRINKS); true }

        on(Villager.RIONASTA.ids, IntType.NPC, "send-parcel") { player, node ->
            if (amountInInventory(player, Items.TRADING_STICKS_6306) < 10) {
                DialogueLabeller.open(player, TbwVillagerDialogue(Villager.RIONASTA, "parcel_poor"), node as NPC)
            } else TbwParcel.open(player)
            true
        }

        on(GROVE_DOORS, IntType.SCENERY, "open") { player, node -> groveDoor(player, node.asScenery(), quickPay = false); true }
        on(GROVE_DOORS, IntType.SCENERY, "quick-pay(100)") { player, node -> groveDoor(player, node.asScenery(), quickPay = true); true }
    }

    private fun groveDoor(player: Player, door: Scenery, quickPay: Boolean) {
        // inside, leaving: the doors' wall is on their tile's west edge, so their own tile is the grove's, and a click from
        // inside walks there first (else the fee is asked of someone leaving)
        if (player.location.x >= door.location.x) {
            if (!inInventory(player, Items.TEAK_LOGS_6333) && !inInventory(player, Items.MAHOGANY_LOGS_6332)) {
                val murcaily = murcaily(player)
                if (murcaily != null) {
                    DialogueLabeller.open(player, TbwVillagerDialogue(Villager.MURCAILY, "grove_leave_empty", door), murcaily)
                    return
                }
            }
            handleAutowalkDoor(player, door)
            return
        }
        if (quickPay) { payAndEnter(player, door); return }
        val murcaily = murcaily(player)
        if (murcaily == null) { payAndEnter(player, door); return }
        DialogueLabeller.open(player, TbwVillagerDialogue(Villager.MURCAILY, "grove", door), murcaily)
    }

    private fun murcaily(player: Player): NPC? =
        findLocalNPC(player, Villager.MURCAILY.wrapper) ?: findLocalNPC(player, Villager.MURCAILY.without)

    companion object {
        const val COOP = 226
        const val DRINKS = 254
        val GROVE_DOORS = intArrayOf(9038, 9039)
        const val GROVE_FEE = 100

        fun payAndEnter(player: Player, door: Scenery) {
            if (!removeItem(player, Item(Items.TRADING_STICKS_6306, GROVE_FEE))) {
                sendMessage(player, "You need 100 trading sticks to enter the hardwood grove.")
                return
            }
            sendMessage(player, "You pay 100 trading sticks and gain access to the hardwood grove.")
            handleAutowalkDoor(player, door)
        }

        /** Opens the villager's dialogue. Returns true when handled (always, for the ten villagers). */
        fun answer(player: Player, npc: NPC): Boolean {
            val v = Villager.forNpc(npc.id) ?: return false
            DialogueLabeller.open(player, TbwVillagerDialogue(v), npc)
            return true
        }

        /** For My Arm's Big Adventure's Murcaily listener: false while that quest needs him (hardy gout tubers). */
        @JvmStatic
        fun answerMurcaily(player: Player, npc: NPC): Boolean {
            val stage = getQuestStage(player, Quests.MY_ARMS_BIG_ADVENTURE)
            if (stage in 34 until 44) return false
            return answer(player, npc)
        }

        /** Whether chopping this tree is allowed: inside the grove, the player must have helped the village. */
        @JvmStatic
        fun mayChop(player: Player, node: core.game.node.Node): Boolean {
            if (!TbwCleanup.GROVE.insideBorder(node.location)) return true
            if (!isQuestComplete(player, Quests.JUNGLE_POTION) || !getAttribute(player, TbwCleanup.ATTR_CLAIMED, false)) {
                sendMessage(player, "You haven't helped the villagers enough to be allowed to cut the trees here.")
                return false
            }
            return true
        }
    }
}

/** Every villager's conversation, by label. [from] jumps straight to a label (the grove doors, the parcel). */
class TbwVillagerDialogue(private val v: Villager, private val from: String = "", private val door: Scenery? = null) : DialogueLabeller() {
    private var paid = 0

    private fun met(player: Player) = getAttribute(player, "/save:tbwcu:met:${v.ordinal}", false)

    override fun addConversation() {
        exec { player, _ ->
            if (from.isNotEmpty()) { loadLabel(player, from); return@exec }
            val refusal = TbwCleanup.refusal(player, v)
            loadLabel(player, when {
                TbwCleanup.wearingMask(player) -> "mask${RandomFunction.random(4)}"
                v == Villager.MURCAILY && refusal == null && !getAttribute(player, TbwCleanup.ATTR_CLAIMED, false) -> "first_pay"
                refusal == null -> "auto_pay"
                v == Villager.MURCAILY && getAttribute(player, TbwCleanup.ATTR_HACKED, false) &&
                    !getAttribute(player, TbwCleanup.ATTR_FENCE, false) && !getAttribute(player, "/save:tbwcu:toldfence", false) -> "told_fence"
                !met(player) -> "first_greet"
                else -> "initial"
            })
        }

        // A tribal mask scares the villagers.
        label("mask0"); npc(ChatAnim.SCARED, "Ahhhhhhhh - Get away from me you beast!"); goto("mask_player")
        label("mask1"); npc(ChatAnim.SCARED, "Waahhhhh! - It's da evil broodoo beast come ta eat my very soul!"); goto("mask_player")
        label("mask2"); npc(ChatAnim.SCARED, "Ahhhhhhhh - It's a monster!"); goto("mask_player")
        label("mask3"); npc(ChatAnim.SCARED, "Ahhhhhhhh!!"); goto("mask_player")
        label("mask_player")
            player(ChatAnim.THINKING, "What's the problem....oh, I'm wearing this big scary mask! I'd better take it off before I start talking to the natives.")
            goto("nowhere")

        label("first_greet")
            exec { player, _ -> setAttribute(player, "/save:tbwcu:met:${v.ordinal}", true) }
            npc(ChatAnim.HAPPY, "Hello there...thanks for helping out Trufitus commune with the gods Bwana. We've been able to return to the village thanks to your help.")
            goto("initial")

        label("told_fence")
            exec { player, _ -> setAttribute(player, "/save:tbwcu:toldfence", true) }
            npc("I see that you've been hacking away at the jungle...good, now if you have some thatching spars you can go and fix the fence. It's just to the south near the jungle, again, you'll need a machete for this.")
            goto("initial")

        // --- paying out ------------------------------------------------------------------------------------------
        label("first_pay")
            npc(ChatAnim.HAPPY, "Great, I saw you were fixing the fence earlier, it looks like you've got the hang of this now! Let me give you something for your effort!")
            goto("pay")
        label("auto_pay")
            npc(ChatAnim.HAPPY, "Hey, I've seen you working around the village. You've been doing a lot of good work around here for us. Let me give you something for your trouble.")
            goto("pay")
        label("work_pay")
            npc(ChatAnim.HAPPY, "Yeah, you've been doing a lot of good work around here. Let me give you something for your time and effort.")
            goto("pay")
        label("pay")
            exec { player, _ -> paid = TbwCleanup.claim(player, v) }
            manual { player, _ ->
                if (paid > 0) interpreter!!.sendItemMessage(Items.TRADING_STICKS_6306, *splitLines(TbwCleanup.claimMessage(player, paid)))
                else interpreter!!.sendDialogue("You don't have enough inventory space.")
            }
            goto("nowhere")

        label("work")
            exec { player, _ ->
                loadLabel(player, when (TbwCleanup.refusal(player, v)) {
                    null -> "work_pay"
                    Refusal.ALREADY_PAID -> "work_paid"
                    Refusal.NO_FAVOUR -> "work_nofavour"
                    Refusal.NO_FENCE -> "work_nofence"
                    Refusal.MURCAILY_FIRST -> "work_murcaily"
                    Refusal.MY_ARM -> "work_paid"
                })
            }
        label("work_paid")
            npc("I've already given you some trading sticks and I don't have any more on me at the moment. Why not go and talk to some of the other villagers and get some contributions?")
            goto("nowhere")
        // No transcript records these three refusals: written in the villagers' voice.
        label("work_nofavour")
            npc("You haven't been doing much around the village lately Bwana. Do some more work and come back, then we'll see.")
            goto("nowhere")
        label("work_nofence")
            npc("Have you been fixing the village fence Bwana? Murcaily will tell you all about it, he's by the hardwood grove.")
            goto("nowhere")
        label("work_murcaily")
            npc("You should go and see Murcaily first Bwana, he looks after the payments around here.")
            goto("nowhere")

        // --- the common menu -------------------------------------------------------------------------------------
        label("initial")
            exec { player, _ -> loadLabel(player, if (v == Villager.GABOOTY) "gabooty_menu" else "menu") }
        label("menu")
            options(
                DialogueOption("jagbakoba_troll", "You got beaten up by a troll!", optionIf = { p, _ ->
                    v == Villager.JAGBAKOBA && isQuestComplete(p, Quests.MY_ARMS_BIG_ADVENTURE) }),
                DialogueOption("what", "What do you do here?"),
                DialogueOption("interesting", "Is there anything interesting to do here?", "Is there anything interesting to do around here?"),
                DialogueOption("work", "I've been doing some work around the village.", optionIf = { p, _ ->
                    if (v == Villager.MURCAILY) getAttribute(p, TbwCleanup.ATTR_FENCE, false) else TbwCleanup.started(p) }),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("bye")
            goto("nowhere")

        label("jagbakoba_troll")
            npc(ChatAnim.ANGRY, "That monster? If it dares to come here again, I will be ready for it, and it shall taste my spear.")
            player(ChatAnim.LAUGH, "You didn't look so tough when the troll knocked you down.")
            npc(ChatAnim.ANNOYED, "Bwana, get knotted.")
            goto("nowhere")

        label("interesting")
            exec { player, _ ->
                when (v) {
                    Villager.MURCAILY -> loadLabel(player, if (getAttribute(player, TbwCleanup.ATTR_HACKED, false)) "m_interesting_hacked" else "m_interesting")
                    Villager.GABOOTY -> loadLabel(player, "busy3")
                    else -> loadLabel(player, "busy${RandomFunction.random(5)}")
                }
            }
        label("busy0"); npc(ChatAnim.ANGRY, "Bwana, if anyone else asks me that question today, I'll explode! Go and ask someone else!"); goto("nowhere")
        label("busy1"); npc("Not that I'm aware of, just sit back and enjoy the sunshine bwana!"); goto("nowhere")
        label("busy2"); npc("It's just village life as normal around here Bwana, always something interesting to find to occupy your time if you look hard enough."); goto("nowhere")
        label("busy3"); npc("Sorry Bwana, I'm already busy, why not go and talk to Murcaily! He's around the village somewhere."); goto("nowhere")
        label("busy4"); npc("Well, I think that there's some work to be done...perhaps Murcaily can help you. He usually tends to the hardwood grove to the east of Trufitus's hut."); goto("nowhere")

        label("what")
            exec { player, _ -> loadLabel(player, "what_${v.name.lowercase()}") }

        // --- Sharimika: jungle slashing -------------------------------------------------------------------------
        label("what_sharimika")
            npc("I's not doing a great deal now Bwana, as I'm no spring chicken. I do my fair share around the village bwana, though, I could tell you a thing or two about the jungle slashing.")
            options(DialogueOption("slashing", "Ok, tell me about jungle slashing!"), DialogueOption("initial", "Previous questions.", skipPlayer = true))
        label("slashing")
            npc("Ok Bwana, I will! To begin with you'll need a machete in order to hack your way through the jungle. There are some better gem edged weapons which you may be able to purchase from Gabooty.")
            npc("Safta Doc makes them for him. You should be aware that hacking away at the jungle is not without its dangers though Bwana. Many times you may find some scary creatures lurking inside.")
            player(ChatAnim.ASKING, "What sort of creatures?")
            npc("Ok, to start with there are spiders! These are pretty tough but if you defeat it, you can get a good meal from it, if you know how to cook it that is. My wife cooks them to a turn - Mmmm, delicious.")
            player("Ok go on!")
            npc("Yes Bwana, of course. Then there are snakes...these are dangerous because they're poisonous - so be prepared! However, they're not without their uses. A bush snake is large enough to have a useful hide.")
            npc("Once the hide is tanned you get a snakeskin and you're able to make things from it, the same way that mainlanders use normal leather! However, it's actually still quite small.")
            npc("You may need several skins in order to make something useful.")
            player("Hmm, sounds interesting!")
            npc("Then there are giant mosquitoes bwana, they're fast and agile. You'll need to be quick if you're to hit them at all! However, it certainly does train your reactions. They're not very tough, just difficult to hit.")
            npc("I also believe that their proboscis is useful in someway, I believe Timfraku's sons sometimes use them for hunting.")
            player("Ok, that sounds helpful...anything else?")
            npc("Yes Bwana, much much more! What next...Oh yes, the tribesmen...you've probably seen them scouting around the village, sometimes sneaking inside the enclosure to steal our chickens!")
            npc("They sometimes hide in the jungle bushes waiting for an opportunity to strike when we least expect it! Take care Bwana, these treacherous jungle natives use poison on their spears!")
            player(ChatAnim.THINKING, "Right Ok, good advice... 'poison on spears....' Anything else I should know about?")
            npc(ChatAnim.WORRIED, "Yes Bwana... and this is serious... The jungle is very ancient and many unspeakable acts have been witnessed on these lands. Bizarre supernatural curses were placed on criminals and then they were buried alive!")
            npc(ChatAnim.WORRIED, "These strange creatures have the curse of the Broodoo on them! They'll rise from their grave with their heads in their chests and move like crazy spirits of the afterlife.")
            npc(ChatAnim.WORRIED, "If they're disturbed they will attack anything in the area with their magical abilities! They suffer little from being attacked as they seem to be protected by some form of defence.")
            npc("However... it is said that the means of their death provides the clue to their destruction. So far three distinct Broodoo have been identified. The Broodoo with a green hued skin is said to have died from poison.")
            npc("There is a broodoo of yellow hue and a pale skinned broodoo, but little is known of these two!")
            player(ChatAnim.SCARED, "Erk! Well that sounds pretty scary!")
            npc("Yes Bwana...")
            player("Ok, thanks a lot....")
            npc("Wait Bwana, there's more!")
            player(ChatAnim.AMAZED, "More... Blimey! Ok carry on...")
            npc("Some of the local villagers have found strange plants which grow here-abouts. If you cut away at the jungle and find one, it's considered a blessing, though the useful part of the plant is usually buried underground.")
            npc("And also, you may find an uncommon rock type which is impregnated with mineral wealth! Well that concludes all the help I can give you regarding the jungle in Tai Bwo Wannai!")
            player(ChatAnim.HAPPY, "I have to say, that's quite a lot of information...thanks very much!")
            npc(ChatAnim.HAPPY, "You're more than welcome bwana!")
            goto("nowhere")

        // --- Mamma Bufetta: roasted spiders ---------------------------------------------------------------------
        label("what_mamma_bufetta")
            npc("I's been cooking up some roasted spiders....I can show you how to make 'em if you like?")
            options(
                DialogueOption("gross", "Errrr..yuck, roasted spiders, that sounds gross!", expression = ChatAnim.DISGUSTED),
                DialogueOption("delicacy", "Hmm, I guess it could be considered a delicacy, so yes please?"),
                DialogueOption("initial", "I'd like to ask another question.", skipPlayer = true),
                DialogueOption("bye", "Sorry, I have to go."),
            )
        label("gross")
            npc("Well, you can suit yourself my friend, but I have to tell you they're delicious!")
            npc(ChatAnim.HAPPY, "Mmmm, mmm, mmmmmm!")
            goto("nowhere")
        label("delicacy")
            npc("Ok my friend, you simply need to get a suitable stick to skewer the spider carcass on and then roast it on a fire!")
            player(ChatAnim.ASKING, "What sort of stick and where would I get one?")
            npc("Well, I prefer to use a skewer stick, you can make one from a thatching spar using a machete. Or, if you're stuck, you could always use an arrow shaft, though they tend to be useless once you've finished eating the spider.")
            player("Ok, thanks!")
            goto("nowhere")

        label("what_layleen")
            npc("Oh, I just walk around a bit...I have to help my Mum and Dad a lot though because I'm still only young. I'd love to visit the mainland one day though and get out of this boring village.")
            goto("initial")
        label("what_karaday")
            npc("Oh, I'm a fisherman by trade and I sometimes help out my father, Safta Doc.")
            goto("initial")
        label("what_jagbakoba")
            npc(ChatAnim.ANGRY, "Why, it should be clear to even the most ignorant of people that I am a fearless jungle hunter...out of my way you sanitised civilian!")
            goto("initial")
        label("what_fanellaman")
            npc("Ha, well I'm retired now, but in my heyday I was quite the expert fisherman! These days I just help out around the village where I can, my old bones don't allow me to do any more than that.")
            goto("initial")

        // --- Murcaily: the cleanup ------------------------------------------------------------------------------
        label("what_murcaily")
            npc("Well, I tend the hardwood grove nearby, you can enter if you like and harvest some of the very fine hardwood that grows within.")
            npc("Apart from that I'm a simple Tai Bwo Wannai villager...I like to try and find out what's going on in the mainland and the rest of the known world.")
            goto("initial")
        label("m_interesting")
            exec { player, _ -> setAttribute(player, TbwCleanup.ATTR_STARTED, true); TbwCleanup.refresh(player) }
            npc("Well Bwana, if you're stuck for something to do, you could always do a bit of handymanship about the village and cut away the jungle that lies here about.")
            npc("If you's is good with da machete Bwana, you's can get's some thatching spars and put them to use repairing the run-down village fence.")
            goto("m_help")
        label("m_interesting_hacked")
            npc("Apart from cutting back the jungle and repairing the fence, I think we've got most things covered now Bwana.")
            options(DialogueOption("m_help", "Ask about cutting back the jungle.", skipPlayer = true), DialogueOption("bye", "Ok, thanks."))
        label("m_help")
            options(
                DialogueOption("m_reward", "Do I get anything for doing this?"),
                DialogueOption("m_machete", "Where can I get a machete from?"),
                DialogueOption("m_jungle", "Where is this jungle?"),
                DialogueOption("m_fence", "Where is the fence that needs to be repaired?"),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("m_reward")
            npc("Yes Bwana, you gain experience in woodcutting. In addition many members of the community will reward you with trading sticks, our local currency, for your efforts.")
            player(ChatAnim.ASKING, "Trading sticks?")
            npc("Correct Bwana, trading sticks! It's our form of local currency! Everything you do to help out in the village will give you some favour, but there's a maximum limit!")
            npc("When you've reached one hundred percent, you cannot gain any more favour, you need to cash in your favour for trading sticks before you can increase your favour again.")
            options(DialogueOption("m_who", "Who do I get trading sticks from?"), DialogueOption("m_help", "Previous questions.", skipPlayer = true))
        label("m_who")
            npc("Well Bwana, there's a good ten villagers I know of who would show their appreciation for your effort. Who do you want to ask about?")
            goto("m_who1") // a label is a stage of its own: the lines above it do not run on into it
        label("m_who1")
            options(
                DialogueOption("w_sharimika", "Sharimika.", skipPlayer = true),
                DialogueOption("w_mamma", "Mamma Bufetta.", skipPlayer = true),
                DialogueOption("w_layleen", "Layleen.", skipPlayer = true),
                DialogueOption("w_karaday", "Karaday.", skipPlayer = true),
                DialogueOption("m_who2", "-- Villager Menu 2 --", skipPlayer = true),
            )
        label("m_who2")
            options(
                DialogueOption("w_safta", "Safta Doc.", skipPlayer = true),
                DialogueOption("w_gabooty", "Gabooty.", skipPlayer = true),
                DialogueOption("w_fanellaman", "Fanellaman.", skipPlayer = true),
                DialogueOption("w_jagbakoba", "Jagbakoba.", skipPlayer = true),
                DialogueOption("m_who3", "-- Villager Menu 3 --", skipPlayer = true),
            )
        label("m_who3")
            options(
                DialogueOption("w_rionasta", "Rionasta.", skipPlayer = true),
                DialogueOption("w_murcaily", "Murcaily.", skipPlayer = true),
                DialogueOption("m_help", "* Back to original questions *", skipPlayer = true),
                DialogueOption("m_another", "* Ask another question *", skipPlayer = true),
                DialogueOption("m_who1", "-- Villager Menu 1 --", skipPlayer = true),
            )
        label("w_sharimika"); npc("Sharimika is married to Mamma Bufetta, Bwana. They live in the houses just in front of the tribal statue."); goto("m_who1")
        label("w_mamma"); npc("Mamma Bufetta lives with her family in the building that faces the stone statue, she lives there with her husband Sharimika and her daughter Layleen."); goto("m_who1")
        label("w_layleen"); npc("Layleen is a young girl, the daughter of Mamma Bufetta and Sharimika, she lives with her parents."); goto("m_who1")
        label("w_karaday"); npc("Karaday is a young man and his chosen profession is fishing, he follows after his father Safta Doc in that respect. You can find him usually around the center of the village, that is when he's not off fishing."); goto("m_who1")
        label("w_safta")
            npc("Safta Doc used to be a fisherman, but he's just about retired now. He has an interesting profession which you might like to talk to him about. You'll find him usually near the building with the anvil in it.")
            npc("It's just slightly north of the village statue.")
            goto("m_who2")
        label("w_gabooty"); npc("Gabooty is a bit of a mystery, no one's sure where he came from! He's quite helpful though, you can find him in the middle of the village enclosure, to the south of Sharimika's house."); goto("m_who2")
        label("w_fanellaman"); npc("Fanellaman was a fisherman, he's retired now, but he'll try and regale you with tales of his salty sea dog days. He's often walking up and down the western beach."); goto("m_who2")
        label("w_jagbakoba"); npc("Jagbakoba is a wild hunter. He can be a bit aggressive but he'll reward anyone who helps to keep the village in good order. You'll find him to the south of the enclosure, near the fires."); goto("m_who2")
        label("w_rionasta"); npc("Ah Rionasta! He's an enterprising man! Had a very good idea and is now much in demand, you'll find him between the blacksmith's and Timfraku's hut."); goto("m_who3")
        label("w_murcaily"); npc(ChatAnim.HAPPY, "Murcaily! That's me! Well, what do you want to know?! I look after the teak and mahogany trees and make sure that we get payment of anyone who uses the facility. And I'm usually standing just about here!"); goto("m_who3")
        label("m_another")
            exec { player, _ -> loadLabel(player, if (TbwCleanup.refusal(player, v) == null) "auto_pay" else "initial") }
        label("m_machete")
            npc("You can purchase a standard machete from Jiminua's store. Gabooty has a selection of local items which you may like to purchase, including better machetes. Also, you may like to chat to Safta Doc, he may have a deal you'll find interesting.")
            goto("m_help")
        label("m_jungle")
            npc("You'll find much of it to the southern end of Tai Bwo Wannai, outside of the village. Some is tougher than others so you may have difficulties cutting it back.")
            npc(ChatAnim.WORRIED, "Beware though Bwana, those bushes can conceal a great many dangers or trophies, it could be the death... or the making of you!")
            player(ChatAnim.ASKING, "What do you mean by that?")
            npc("It means that you may find something you wish you hadn't but then discover something you never thought you could! If you find me too vague, go and have a chat with Sharimika about it!")
            goto("m_help")
        label("m_fence")
            npc("This is to the South Bwana, you should see that there are sections which are rotten, but some other passers-by sometimes help out repairing it.")
            npc("You'll need some thatching spars and a machete in order to repair the fence though Bwana.")
            goto("m_help")

        // The hardwood grove doors.
        label("grove")
            npc("Hey there, you wanna go in there to chop da special wood, it's gonna cost you's 100 trading sticks my friend.")
            options(
                DialogueOption("grove_pay", "Ok, I'll pay 100 trading sticks to enter."),
                DialogueOption("grove_no", "Nah thanks, I'll give it a miss at the moment I think."),
            )
        label("grove_pay")
            exec { player, _ -> door?.let { TbwVillagers.payAndEnter(player, it) } }
            goto("nowhere")
        label("grove_no")
            npc("Fair enough, pop back if you change your mind.")
            goto("nowhere")
        // No transcript records Murcaily's warning on leaving empty-handed: written in his voice.
        label("grove_leave_empty")
            npc(ChatAnim.ASKING, "You's leaving without any wood Bwana? You'll have to pay again to come back in.")
            options(DialogueOption("grove_leave", "Yes, I'm leaving."), DialogueOption("bye", "No, I'll stay a while longer."))
        label("grove_leave")
            exec { player, _ -> door?.let { handleAutowalkDoor(player, it) } }
            goto("nowhere")

        // --- Gabooty: the co-op ----------------------------------------------------------------------------------
        label("gabooty_menu")
            options(
                DialogueOption("g_open", "Can you open the shop please?", optionIf = { p, _ -> getAttribute(p, TbwCleanup.ATTR_GABOOTY, false) }),
                DialogueOption("what", "What do you do here?"),
                DialogueOption("interesting", "Is there anything interesting to do here?", "Is there anything interesting to do around here?"),
                DialogueOption("work", "I've been doing some work around the village.", optionIf = { p, _ -> TbwCleanup.started(p) }),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("g_open")
            exec { player, _ -> Shops.openId(player, TbwVillagers.COOP) }
            goto("nowhere")
        label("what_gabooty")
            exec { player, _ -> setAttribute(player, TbwCleanup.ATTR_GABOOTY, true) }
            npc("Not much really... I run a local shop which earns me a few trading sticks, but that's about it. I keep myself to myself really.")
            goto("g_menu1") // a label is a stage of its own: the line above does not run on into it
        label("g_menu1")
            options(
                DialogueOption("g_sticks", "What are trading sticks?"),
                DialogueOption("g_shop", "You run a shop?"),
                DialogueOption("g_another", "I want to ask another question."),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("g_sticks")
            npc("They're the local currency Bwana, it's used in Tai Bwo Wannai, there's usually some odd jobs that need doing around the village which you could do to earn some trading sticks.")
            npc("Or, if you have something which the local villagers might like, you could sell it to me and I'll pay you for it in trading sticks.")
            options(
                DialogueOption("g_like", "What sort of things do the local villagers like?"),
                DialogueOption("g_shop", "You run a shop?"),
                DialogueOption("g_another", "I want to ask another question."),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("g_like")
            npc(ChatAnim.HAPPY, "Gnome cocktails! It's amazing but we all just love them! Luckily I've managed to get stocks of the gnome made cocktails and I supply those to my favourite customers. However, many of the customers really like the cocktails")
            npc("made by the adventurers passing through this way. If you ever happen to have any, bring them my way! I'll give you a good deal on it that's for sure!")
            player(ChatAnim.ASKING, "How did the villagers ever get to try any gnome cocktails?")
            npc("I think it was that gnome pilot who crashed his glider, perhaps he had a little mini-bar on board? Come to think about it, you'd expect the little guy to get his stuff together and move on out of here wouldn't you? He")
            npc("must love the jungle to have stayed here so long!")
            goto("gabooty_menu")
        label("g_shop")
            npc("Yes, it's the Tai Bwo cooperative... catchy name huh! We sell a few local village trinkets and tools. Also, there are a few items that we're actually looking to stock for the locals' sake.")
            npc("If you happen across any of them please bring them to me, I'll pay a good price for them. I'm sure you'll find the prices very reasonable.")
            goto("g_menu2") // a label is a stage of its own: the line above does not run on into it
        label("g_menu2")
            options(
                DialogueOption("g_sticks", "What are trading sticks?"),
                DialogueOption("g_shop", "You run a shop?"),
                DialogueOption("g_look", "Can I take a look at what you have to sell?"),
                DialogueOption("g_cocktail", "Why do you only take one sort of Gnome cocktail?"),
                DialogueOption("g_another", "I want to ask another question."),
            )
        label("g_look")
            npc("Sure you can...which shop would you like to see? The Cooperative or Drinks store?")
            options(
                DialogueOption("g_open", "The Cooperative", skipPlayer = true),
                DialogueOption("g_drinks", "The Drinks Store", skipPlayer = true),
                DialogueOption("bye", "None thanks..."),
            )
        label("g_drinks")
            exec { player, _ -> Shops.openId(player, TbwVillagers.DRINKS) }
            goto("nowhere")
        label("g_cocktail")
            npc("It's funny that actually. I've managed to get a good deal with the pilot of that gnome glider. He can supply me directly now. However, it's really interesting that the local villagers really like the gnome cocktails made by the")
            npc("adventurers passing through this way.")
            player(ChatAnim.ASKING, "Why, what's the difference?")
            npc("I think it may just be that they're made fresher, or there is a slight twist in the flavour of the drink, you know, a little more of this, a little less of that, it all adds up and makes for an interesting tipple!")
            goto("g_menu2")
        label("g_another")
            npc("Sure, what do you want to ask?")
            goto("gabooty_menu")

        // --- Safta Doc: gem machetes -----------------------------------------------------------------------------
        label("what_safta_doc")
            npc("I's been making da machetes for Gabooty's shop Bwana!")
            npc("If you want me to make you a machete we can do a deal if you like.")
            options(
                DialogueOption("s_deal", "Yes, I'd like to get a machete."),
                DialogueOption("initial", "No thanks, but I'd like to ask another question.", skipPlayer = true),
                DialogueOption("bye", "No thanks, I have to go."),
            )
        label("s_deal")
            npc("Ok Bwana, here's the deal. There are three gem bladed machete types, in order of quality and hacking proficiency, they're ordered from low to high as follows.")
            goto("s_list") // a label is a stage of its own: the line above does not run on into it
        label("s_list")
            options(
                DialogueOption("s_opal", "Opal machete.", skipPlayer = true),
                DialogueOption("s_jade", "Jade machete.", skipPlayer = true),
                DialogueOption("s_topaz", "Red Topaz machete.", skipPlayer = true),
                DialogueOption("s_talk", "Talk to Safta-doc", skipPlayer = true),
            )
        for (m in SaftaMachete.values()) {
            label("s_${m.key}")
                item(Item(m.machete), m.description)
                options(DialogueOption("s_order_${m.key}", "Order the ${m.title} machete.", skipPlayer = true), DialogueOption("s_list", "Go back to machete descriptions", skipPlayer = true))
            label("s_order_${m.key}")
                npc(m.order)
                exec { player, _ -> loadLabel(player, SaftaMachete.missing(player, m)?.let { "s_missing_${m.key}_$it" } ?: "s_make_${m.key}") }
            label("s_make_${m.key}")
                exec { player, _ -> SaftaMachete.make(player, m) }
                // The transcripts record only the red topaz line; the other two follow it.
                npc(ChatAnim.HAPPY, "There you go Bwana, a nice new ${m.title} machete for you.")
                goto("nowhere")
            label("s_missing_${m.key}_sticks"); player(ChatAnim.SAD, "I don't have enough trading sticks, sorry."); goto("s_later")
            label("s_missing_${m.key}_tuber"); player(ChatAnim.SAD, "I don't have a gout plant tuber sorry."); goto("s_later")
            label("s_missing_${m.key}_gems"); player(ChatAnim.SAD, "I don't have three ${m.plural}!"); goto("s_later")
        }
        label("s_later")
            npc("Ok Bwana, come back when you have them.")
            goto("nowhere")
        label("s_talk")
            npc(ChatAnim.ASKING, "So Bwana, do you like the look of the machetes?")
            goto("s_talk_menu") // a label is a stage of its own: the lines above it do not run on into it
        label("s_talk_menu")
            options(
                DialogueOption("s_gems", "Why do you need gems?"),
                DialogueOption("s_tuber", "Why do you need a gout plant tuber?"),
                DialogueOption("s_expensive", "Why is it so expensive?"),
                DialogueOption("s_list", "Let me see the machetes again.", skipPlayer = true),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("s_gems")
            npc("They're tougher than just metal on its own, plus it's the only such resource naturally available in this region.")
            goto("s_talk_menu")
        label("s_tuber")
            npc("It's one of the harder to find resources which I mix with other ingredients in order to bind the ground down gem dust to the surface of the metal bladed machete.")
            npc("You can sometimes, if you're lucky, find the plant if you hack away at the jungle around here. You'll need to find a way to dig up the tubers though, they're the important part of the plant.")
            goto("s_talk_menu")
        label("s_expensive")
            npc(ChatAnim.ANNOYED, "Expensive bwana, it's quite reasonably priced if you ask me. I can make it cheaper than Gabooty charges for it, that's for sure. And after all, I have to earn a living around here as well you know, I have children to feed!")
            goto("s_talk_menu")

        // --- Rionasta: the parcel service ------------------------------------------------------------------------
        label("what_rionasta")
            npc("Well, it's funny you should ask that actually, I run the local parcel service to the mainland.")
            player(ChatAnim.ASKING, "Parcel service?")
            npc("Yes, we sometimes get asked to send items back to the mainland. We can send items to individuals' bank accounts, for a small fee of course.")
            options(
                DialogueOption("r_cost", "How much does it cost?"),
                DialogueOption("r_send", "Can I send a parcel please?"),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("r_cost")
            npc("It costs 10 trading sticks per item, unfortunately, even stackable items cost the same.")
            options(
                DialogueOption("r_sticks", "What are trading sticks and how do I get some?"),
                DialogueOption("r_send", "Can I send a parcel please?"),
                DialogueOption("bye", "Ok, thanks."),
            )
        label("r_sticks")
            npc("Trading sticks are our local currency, you could perhaps earn some trading sticks by doing some work around the village.")
            npc("Have a chat with Murcaily, I think he was looking for someone to help him, he works near the hardwood grove to the east of Trufitus' hut.")
            goto("r_cost")
        label("r_send")
            exec { player, _ -> if (amountInInventory(player, Items.TRADING_STICKS_6306) < 10) loadLabel(player, "parcel_poor") }
            npc("Of course...which items would you like to send to your bank?")
            exec { player, _ -> TbwParcel.open(player) }
            goto("nowhere")
        label("parcel_poor")
            npc("It costs at least 10 trading sticks to use this service. Sorry but you don't have enough.")
            options(DialogueOption("r_sticks", "What are trading sticks and how do I get some?"), DialogueOption("bye", "Ok, thanks."))
    }
}

/** Safta Doc's three gem machetes: three of the gem (cut or uncut), a gout tuber and the sticks. */
enum class SaftaMachete(val key: String, val title: String, val plural: String, val machete: Int, val cut: Int, val uncut: Int, val sticks: Int) {
    OPAL("opal", "Opal", "opals", Items.OPAL_MACHETE_6313, Items.OPAL_1609, Items.UNCUT_OPAL_1625, 300),
    JADE("jade", "Jade", "jades", Items.JADE_MACHETE_6315, Items.JADE_1611, Items.UNCUT_JADE_1627, 600),
    TOPAZ("topaz", "Red Topaz", "Red Topaz", Items.RED_TOPAZ_MACHETE_6317, Items.RED_TOPAZ_1613, Items.UNCUT_RED_TOPAZ_1629, 1200);

    val description get() = "$title bladed machete - Safta doc needs the following to make this machete : 3 ${if (this == OPAL) "opals" else plural} - cut or uncut, 1 gout tuber plant and $sticks trading sticks."
    val order get() = "Ok Bwana, if you want to order the ${if (this == OPAL) "opal" else title} machete, I need 3 ${if (this == TOPAZ) "Red Topaz" else key + "s"}, either cut or uncut, 1 gout plant tuber and $sticks trading sticks please."

    companion object {
        fun gems(player: Player, m: SaftaMachete) = amountInInventory(player, m.cut) + amountInInventory(player, m.uncut)

        fun missing(player: Player, m: SaftaMachete): String? = when {
            amountInInventory(player, Items.TRADING_STICKS_6306) < m.sticks -> "sticks"
            !inInventory(player, Items.GOUT_TUBER_6311) -> "tuber"
            gems(player, m) < 3 -> "gems"
            else -> null
        }

        fun make(player: Player, m: SaftaMachete) {
            if (missing(player, m) != null) return
            val uncut = minOf(3, amountInInventory(player, m.uncut))
            if (!removeItem(player, Item(Items.TRADING_STICKS_6306, m.sticks)) || !removeItem(player, Items.GOUT_TUBER_6311)) return
            if (uncut > 0) removeItem(player, Item(m.uncut, uncut))
            if (uncut < 3) removeItem(player, Item(m.cut, 3 - uncut))
            addItemOrDrop(player, m.machete)
            finishTask(player, DiaryType.KARAMJA, DiaryLevel.MEDIUM, TbwCleanup.DIARY_MACHETE_TRADE)
        }
    }
}

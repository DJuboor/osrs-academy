package content.area.alkharid

import content.data.Quests
import content.area.varrock.*
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.shops.Shops
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Rogue Trader: after The Feud, Ali Morrisane in Al Kharid wants new stock. Aubury in Varrock supplies runes (the
 * caskets open by force, a picked lock or the runes puzzle, Runedoku), the Pollnivneach blackjack seller makes new
 * blackjacks (the street urchin's robbery or two blows to your head), and Siamun in Sophanem makes clothes for three
 * dyes or three pelts. Each opens a section of Ali's Discount Wares; Ali's carpet men halve the fare. Dialogue is the
 * OSRS transcript (archive/online/osrs/transcripts-miniquests/Transcript_Rogue Trader.wikitext).
 */
object RogueTrader {
    private const val A = "/save:rt:"
    const val ATTR_STARTED = A + "started"
    const val ATTR_DISCOUNT = A + "discount"
    const val ATTR_RUNES = A + "runes"          // 1 Aubury to ask, 2 Aubury agreed, 3 Ali told of the caskets
    const val ATTR_SMALL = A + "small"          // the small (elemental) casket is open
    const val ATTR_LARGE = A + "large"          // the large casket is open
    const val ATTR_BJ = A + "bj"                // 1 seller to ask, 2 the cunning plan, 3 robbed or beaten: shipping
    const val ATTR_BJ_TYPE = A + "bj-type"      // "o" offensive, "d" defensive
    const val ATTR_BJ_ACK = A + "bj-ack"        // Ali has the blackjacks (and may ask for the other kind)
    const val ATTR_CLOTHES = A + "clothes"      // 1 Siamun to ask, 2 shipping
    const val ATTR_CLOTHES_TYPE = A + "clothes-type" // "desert" or "menaphite"
    const val ATTR_CLOTHES_ACK = A + "clothes-ack"
    const val ATTR_DONE = A + "done"
    const val SHOP_ID = 112
    private const val ALI = NPCs.ALI_MORRISANE_1862
    private const val SIAMUN = NPCs.SIAMUN_1983
    private const val SELLER = NPCs.BLACKJACK_SELLER_2548
    private const val URCHIN = NPCs.STREET_URCHIN_6357

    val ELEMENTAL = intArrayOf(Items.AIR_RUNE_556, Items.WATER_RUNE_555, Items.EARTH_RUNE_557, Items.FIRE_RUNE_554)
    val CATALYTIC = intArrayOf(Items.MIND_RUNE_558, Items.BODY_RUNE_559, Items.CHAOS_RUNE_562, Items.COSMIC_RUNE_564, Items.NATURE_RUNE_561,
        Items.LAW_RUNE_563, Items.DEATH_RUNE_560, Items.BLOOD_RUNE_565, Items.SOUL_RUNE_566)
    private val BLACKJACK_O = intArrayOf(Items.OAK_BLACKJACKO_6408, Items.OAK_BLACKJACKO_6409, Items.WILLOW_BLACKJACKO_6412, Items.WILLOW_BLACKJACKO_6413, Items.MAPLE_BLACKJACKO_6418, Items.MAPLE_BLACKJACKO_6419)
    private val BLACKJACK_D = intArrayOf(Items.OAK_BLACKJACKD_6410, Items.OAK_BLACKJACKD_6411, Items.WILLOW_BLACKJACKD_6414, Items.WILLOW_BLACKJACKD_6415, Items.MAPLE_BLACKJACKD_6420, Items.MAPLE_BLACKJACKD_6421)
    private val DESERT = intArrayOf(6382, 6384, 6388, 6390, 6386) // fez, top, overcoat, legs, robes: OSRS's five
    private val MENAPHITE = intArrayOf(6392, 6394, 6396, 6398, 6400, 6402, 6404, 6406)

    private fun get(p: Player, key: String) = getAttribute(p, key, 0)
    private fun set(p: Player, key: String, v: Any) = setAttribute(p, key, v)
    private fun ilh(p: Player) = isQuestComplete(p, Quests.ICTHLARINS_LITTLE_HELPER)
    fun available(p: Player) = hasRequirement(p, Quests.THE_FEUD, false)

    @JvmStatic
    fun carpetFare(player: Player) = if (getAttribute(player, ATTR_DISCOUNT, false)) 100 else 200

    // ---- Ali's Discount Wares, by what has been unlocked ----

    fun shop(player: Player) {
        val shop = Shops.shopsById[SHOP_ID] ?: return
        val small = getAttribute(player, ATTR_SMALL, false)
        val large = getAttribute(player, ATTR_LARGE, false)
        val bj = if (get(player, ATTR_BJ) >= 3) getAttribute(player, ATTR_BJ_TYPE, "") else ""
        val clothes = if (get(player, ATTR_CLOTHES) >= 2) getAttribute(player, ATTR_CLOTHES_TYPE, "") else ""
        shop.openFor(player) { _, item ->
            when (item.id) {
                in ELEMENTAL -> if (small) item else null
                in CATALYTIC -> if (large) item else null
                in BLACKJACK_O -> if (bj == "o") item else null
                in BLACKJACK_D -> if (bj == "d") item else null
                in DESERT -> if (clothes == "desert") item else null
                in MENAPHITE -> if (clothes == "menaphite") item else null
                else -> item
            }
        }
    }

    private fun say(p: Player, npc: Int, vararg raw: String) = lines(p, npc, raw.toList())
    private fun ali(p: Player, vararg raw: String) = say(p, ALI, *raw)

    private fun junkSale(p: Player): List<Step> = ali(p, "N|Well you had better get going, you've a fair bit of travelling ahead of you. Unless you want to make a small purchase from me first?") +
        Act { if (removeItem(it, Item(Items.COINS_995, 10))) sendMessage(it, "Despite your best efforts Ali M still manages to sell you some junk.") } +
        Choose("Select an Option", listOf(
            "No I'm really too busy." to { ali(p, "P|No, I'm really too busy.") },
            "Ok" to { listOf<Step>(Act { shop(it) }) },
        ))

    private fun discountAgain(p: Player): List<Step> = ali(p, "P|What's in this for me?", "N|I thought you wanted to help.",
        "P|Of course, but everyone seems to be benefiting here but me.", "N|What do you mean?",
        "P|Well the trader gets their product sold, you get your cut, but what do I get?",
        "N|You get access to more products. Is that not reward enough?", "N|Hmmm... Perhaps not.") +
        if (!getAttribute(p, ATTR_DISCOUNT, false)) ali(p, "N|I'll tell you what then, how about I let you have discounted flights on my magic carpet rides?",
            "P|Wow that would be great.", "N|Fair enough so, we have a win, win, win situation on our hands then.") + Act { set(it, ATTR_DISCOUNT, true) }
        else ali(p, "N|Didn't we also agree that you would get discounted travel on my magic carpet network?", "P|Oh ya, I forgot.",
            "N|So what's your problem then?", "P|I don't have one I guess.", "N|Good, that's what I like to hear. Now where were we?")

    private fun runesTalk(p: Player): List<Step> {
        val out = ali(p, "N|I think I need just one more product type, something magical ... now what could I stock that's magical, has large demand and a pretty good profit margin...",
            "P|How about runes?", "N|Yes, that would be perfect, but who could I get that would supply? There really seems to be a gap in the market in the desert but I don't know anyone in that line of business.")
        if (!isQuestComplete(p, Quests.RUNE_MYSTERIES)) return out
        return out + ali(p, "P|Hang on, I know somebody called Aubury, decent fella. I helped him out a while back. Perhaps I could approach him about the idea.",
            "N|Oh yes, the rune seller from Varrock. That would be perfect. He's far enough away that he wouldn't end up competing with himself.",
            "P|What do you mean?", "N|Well the rune market is a limited one, if I were to sell his runes from a location nearby his shop, then I would take part of his market share so he would in fact not benefit from me selling runes.",
            "P|Ah ha I think I know where this is going. So because you're located far enough away from him you will take up someone else's share in the market and Aubury will make more money as a result.",
            "N|Very well anticipated.") + Act { if (get(it, ATTR_RUNES) == 0) set(it, ATTR_RUNES, 1) } + Choose("Select an Option", listOf(
            "So what's in this for me?" to { discountAgain(p) + junkSale(p) },
            "Ok I'll see what I can do." to { ali(p, "P|Ok I'll see what I can do.") + junkSale(p) },
        ))
    }

    private fun start(p: Player): List<Step> {
        val out = ali(p, "N|Hello @name. How's the adventuring going?", "P|Hi Ali. Not bad. How are you?", "N|Still selling.", "P|Anything interesting?",
            "N|For you, always. As a matter of fact I have just acquired a fleet of magic carpets, which operate throughout the Kharidian desert.",
            "P|Wow, that sounds great, how about your stall?", "N|Trade is good, but I would like to expand and diversify, but it's proving a little more difficult than I initially thought.",
            "P|How so?", "N|I think the other merchants in this town are conspiring against me.", "P|Oh come on! You're just being paranoid now.",
            "N|Well maybe I can't get any new suppliers then because I'm Pollnivnian.", "P|You're what?", "N|From Pollnivneach.",
            "P|Maybe I could help you then?", "N|Perhaps you could.") + Act { p2 ->
            set(p2, ATTR_STARTED, true)
            if (get(p2, ATTR_BJ) == 0) set(p2, ATTR_BJ, 1)
            if (ilh(p2) && get(p2, ATTR_CLOTHES) == 0) set(p2, ATTR_CLOTHES, 1)
        }
        val who = if (ilh(p)) ali(p, "N|I have an old friend - a cloth merchant Siamun, who lives in Sophanem - Do you know the place?",
            "P|Umm..... Images of cats and priests come to mind. Ah yes! There we go, it's the city of the dead South of Pollnivneach isn't it?",
            "N|That's the one, well if you could convince him to supply me with some of his merchandise, I would be more than willing to sell them to the masses ...... for a small percentage of course.")
        else ali(p, "N|My friend in Sophanem... Ahh never mind him, maybe we might have a look at him another time.",
            "P|Is there anyone else you want me to talk to on your behalf?",
            "N|There's a blackjack seller in Pollnivneach, a cautious type of guy, not the usual entrepreneurial sort that I would normally deal with, but...",
            "N|I think that he has a product with real potential...", "P|What? .... Blackjacks?",
            "N|Yes, but at the moment the product isn't polished enough, if you could convince him to create a larger variety of weapon I would gladly stock his products.")
        return out + who + Choose("Select an Option", listOf(
            "So what's in this for me?" to { discountAgain(p) + runesTalk(p) },
            "Ok I'll get on to it." to { ali(p, "P|Ok I'll get on to it.") + runesTalk(p) },
        ))
    }

    private fun hello(p: Player) = ali(p, "N|Hello @name. How's the adventuring going?", "P|Hi Ali. Not bad. How are you?", "N|Still selling.")

    private fun reminders(p: Player): List<Step> {
        val out = ArrayList<Step>()
        if (!ilh(p)) out += ali(p, "N|~Sigh.", "P|What's up with you?",
            "N|Well, I always fancied that I could be a great draper, but the way things are looking that's not about to happen any time soon.",
            "P|Is there anything I could do to help?", "N|I have a friend - well, actually more of an acquaintance - who lives in Sophanem, some way to the south of here, and who may be able to help. But, from what I've heard, no one can enter or leave the city.",
            "P|Maybe I could give it a look.")
        out += ali(p, "N|Is there any chance of getting you to look up a merchant to supply me?")
        out += Choose("Select an Option", listOf(
            "Who did you want me to talk to again?" to {
                val r = ArrayList<Step>()
                if (ilh(p)) { r += ali(p, "P|Who did you want me to talk to again?", "N|Go see Siamun in Sophanem about some clothes.", "P|Right, so I'll go see Siamun of Sophanem.", "N|Good, good."); r += Act { if (get(it, ATTR_CLOTHES) == 0) set(it, ATTR_CLOTHES, 1) } }
                if (get(p, ATTR_RUNES) < 2) r += ali(p, "N|Could you talk to your friend Aubury in Varrock about supplying me with runes?",
                    "P|Hmm, that could work out quite well. Varrock is always quite busy, so I might try to get a couple of other things done while I'm there.",
                    "N|Don't tarry there too long, I'm quite anxious to get a rune store open before anyone else in this area.")
                if (get(p, ATTR_BJ) < 3) r += ali(p, "N|In Pollnivneach go and talk to the blackjack seller. Convince him to supply me with his produce.",
                    "P|Any ideas how I should go about that?", "N|You're a bright chap. I'm sure you'll work something out.", "P|I'll get to it right away.")
                r + junkSale(p)
            },
            "Ya, I'll get to it soon." to { ali(p, "P|Ya, I'll get to it soon.") + junkSale(p) },
        ))
        return out
    }

    private fun stockMenu(p: Player): Step = Choose("Select an Option", listOfNotNull(
        if (get(p, ATTR_BJ) >= 3) "I would like to have a look at your selection of blackjacks." to { listOf<Step>(Act { shop(it) }) } else null,
        if (get(p, ATTR_CLOTHES) >= 2) "I would like to have a look at your selection of clothes." to { listOf<Step>(Act { shop(it) }) } else null,
        if (get(p, ATTR_RUNES) >= 2) "I would like to have a look at your selection of runes." to { runes(p) } else null,
        "I would like to have a look at your general stock." to { listOf<Step>(Act { shop(it) }) },
    ))

    /** Talk-to on Ali Morrisane once The Feud is done. True when Rogue Trader answered. */
    @JvmStatic
    fun aliTalk(player: Player, npc: NPC): Boolean {
        if (!available(player)) return false
        openDialogue(player, Script(aliSteps(player)), npc)
        return true
    }

    fun aliSteps(p: Player): List<Step> {
        if (!getAttribute(p, ATTR_STARTED, false)) return start(p)
        val news = ArrayList<Step>()
        if (get(p, ATTR_RUNES) == 2) {
            news += ali(p, "N|Good job on getting the rune shipments sorted. I'm just receiving the first of them. Though there seems to be a funny sort of locking mechanism on them, which I haven't completely figured out.",
                "P|No problem. I might have a look at it later.")
            news += Choose("Select an Option", listOf(
                "I would like to have a look at your selection of runes." to { runes(p) },
                "I would like to have a look at your general stock." to { listOf<Step>(Act { shop(it) }) },
            ))
            return hello(p) + news
        }
        if (get(p, ATTR_BJ) >= 3 && !getAttribute(p, ATTR_BJ_ACK, false)) {
            news += ali(p, "N|Fantastic job on the blackjacks. I started getting the first batches of them a short time ago, and they've being flying off the shelves, although the demand seems to be dropping off a little.",
                "P|Not too badly, I hope.", "N|No, no, they're still selling fine, but if you could perhaps convince the blackjack man to send a different variety the next time you see him, I would be more than happy.",
                "P|I should like to have a look at them, at some stage.") + Act { set(it, ATTR_BJ_ACK, true) }
        }
        if (get(p, ATTR_CLOTHES) >= 2 && !getAttribute(p, ATTR_CLOTHES_ACK, false)) {
            news += ali(p, "N|Siamun's clothes seem to have really struck a chord with the locals in Al Kharid. Menaphite culture seems to be taking off here, rumour has it that one of Prince Ali's servants bought him one of Siamun's robes.",
                "P|Wow, that sounds positive.", "N|Quite, if I don't say so myself. But in order to keep things fresh, the next time you're in Sophanem, could you ask that cranky old so-and-so Siamun to produce a new line of clothing?",
                "P|Sure, why not. The Sultan himself might even buy some of the new range.", "N|That would be the day.") + Act { set(it, ATTR_CLOTHES_ACK, true) }
        }
        if (news.isNotEmpty()) return news
        val allDone = getAttribute(p, ATTR_SMALL, false) && getAttribute(p, ATTR_LARGE, false) && get(p, ATTR_BJ) >= 3 && get(p, ATTR_CLOTHES) >= 2
        if (allDone && !getAttribute(p, ATTR_DONE, false)) return ali(p, "N|@name, I would like to commend you on all the selfless help you have given me.",
            "P|It was nothing, really.", "N|I think you underestimate your efforts. Anyway, as a token of my gratitude I have told all my magic carpet attendants to allow you to travel on the carpets at a discounted rate.",
            "P|Really, Ali, there is no need.", "N|I insist.") + Act { set(it, ATTR_DONE, true); set(it, ATTR_DISCOUNT, true) } + stockMenu(p)
        if (allDone) return hello(p) + stockMenu(p)
        if (get(p, ATTR_RUNES) >= 3) return hello(p) + Choose("Select an Option", listOf(
            "I would like to have a look at your selection of runes." to { runes(p) },
            "I would like to have a look at your general stock." to { listOf<Step>(Act { shop(it) }) },
            "Is there anything else I can do for you?" to { reminders(p) },
        ))
        return hello(p) + reminders(p)
    }

    // ---- The rune caskets ----

    fun runes(p: Player): List<Step> {
        if (getAttribute(p, ATTR_SMALL, false) && getAttribute(p, ATTR_LARGE, false)) return listOf(Act { shop(it) })
        val intro = if (get(p, ATTR_RUNES) < 3) ali(p, "N|Hang on a second.", "N|Well at the moment I don't exactly have a selection of runes.", "P|You don't?",
            "N|Those boxes from your friend Aubury have a very odd locking mechanism.", "P|You have managed to get them off?", "N|Not exactly.",
            "P|What do you mean by 'not exactly'?", "N|What I mean by 'not exactly' is 'no, I haven't managed to get the lock off'.", "P|Oh.",
            "N|I was kind of hoping that you would have a look at them. There are two distinctive types of caskets one with a simple locking mechanism and another, which ummm... looks a little tricky to say the least.") +
            Act { set(it, ATTR_RUNES, 3) } else emptyList()
        return intro + Choose("Select an Option", listOf(
            "Try opening a small casket of runes" to { ali(p, "P|I think I'll have a go at opening a small casket of runes.") + casket(p, false) },
            "Try opening a large casket of runes" to { ali(p, "P|I'm feeling lucky, let's have a look at opening one of those large caskets.") + casket(p, true) },
            "On second thoughts I don't really need any runes." to { ali(p, "P|On second thoughts I don't really need any runes.") },
        ))
    }

    private fun chance(low: Double, high: Double, level: Int) = RandomFunction.random(10000) / 100.0 < RandomFunction.getSkillSuccessChance(low, high, level)

    private fun drain(p: Player, vararg skills: Int) {
        val amount = RandomFunction.random(4)
        if (amount > 0) skills.forEach { adjustLevel(p, it, -amount) }
    }

    private fun casket(p: Player, large: Boolean): List<Step> = listOf(Choose("Select an Option", listOf(
        "Force box." to {
            listOf(Later { pl ->
                val ok = !large && chance(70.0, 170.0, getDynLevel(pl, Skills.STRENGTH)) && chance(120.0, 255.0, getDynLevel(pl, Skills.AGILITY))
                if (!ok) {
                    drain(pl, Skills.STRENGTH, Skills.AGILITY)
                    sendMessage(pl, "Your arms tire from the exertions of trying to open the casket...")
                    if (large) say(pl, ALI, "P|Hmmm... This lock looks like it may be impossible to prise open.") else listOf(Act { sendMessage(it, "You fail to open the chest.") })
                } else {
                    rewardXP(pl, Skills.STRENGTH, 2.5); rewardXP(pl, Skills.AGILITY, 2.5)
                    opened(pl, false)
                }
            })
        },
        "Pick lock." to {
            listOf(Later { pl ->
                val pick = inInventory(pl, Items.LOCKPICK_1523)
                val ok = !large && chance(70.0, if (pick) 240.0 else 170.0, getDynLevel(pl, Skills.THIEVING))
                if (!ok) {
                    drain(pl, Skills.THIEVING)
                    if (pick && RandomFunction.random(5) == 0 && removeItem(pl, Items.LOCKPICK_1523)) { rewardXP(pl, Skills.THIEVING, 0.5); sendMessage(pl, "Your lockpick breaks.") }
                    sendMessage(pl, "You fail to pick the lock - your fingers get numb from fumbling with the lock.")
                    if (large) say(pl, ALI, "P|Hmmm... This lock looks like it may be impossible to pick open.") else emptyList()
                } else {
                    rewardXP(pl, Skills.THIEVING, 5.0)
                    opened(pl, false)
                }
            })
        },
        "Examine lock." to { listOf<Step>(Act { Runedoku.open(it, large) }) },
    )))

    /** The casket is open: its runes go on sale, or all of them at once for a price. */
    fun opened(p: Player, large: Boolean): List<Step> {
        set(p, if (large) ATTR_LARGE else ATTR_SMALL, true)
        val types = if (large) CATALYTIC else ELEMENTAL
        val haul = types.map { Item(it, if (large) RandomFunction.random(10, 31) else RandomFunction.random(30, 91)) }
        val price = (haul.sumOf { it.definition.value * it.amount } * 0.7).toInt().coerceAtLeast(1)
        return listOf(Choose("Select an Option", listOf(
            "Buy all the runes for $price." to {
                listOf(Act { pl ->
                    if (!inInventory(pl, Items.COINS_995, price)) { sendMessage(pl, "You don't have enough coins."); return@Act }
                    if (freeSlots(pl) < haul.count { !inInventory(pl, it.id) }) { sendMessage(pl, "You don't have enough space in your inventory."); return@Act }
                    removeItem(pl, Item(Items.COINS_995, price))
                    haul.forEach { addItemOrDrop(pl, it.id, it.amount) }
                })
            },
            "Find out what the runes are." to { listOf<Step>(Act { shop(it) }) },
        )))
    }

    // ---- Aubury ----

    @JvmStatic
    fun aubury(player: Player, npc: NPC): Boolean {
        val stage = get(player, ATTR_RUNES)
        if (stage != 1 && stage != 2) return false
        val au = NPCs.AUBURY_553
        val steps = if (stage == 1) say(player, au, "N|Do you want to buy some runes?") + Choose("Select an Option", listOf(
            "Yes please!" to { listOf<Step>(Act { npc.openShop(it) }) },
            "No thank you." to { say(player, au, "P|No thank you.") },
            "Actually, I'm here with a business proposal from Ali Morrisane." to { say(player, au,
                "P|Actually, I'm here with a business proposal from Ali Morrisane.", "N|Ali who?", "P|Ali Morrisane, a salesman of great repute based in Al Kharid.",
                "N|What is this proposal then?", "P|He wants to set up a rune-selling franchise in the markets of Al Kharid and he wants you to supply him with the stock.",
                "N|Why doesn't he get his own runes and sell them?", "P|His talents don't lie in that area. What he's good at is selling things, and lots of them.",
                "N|Hmm, interesting... So let's get this straight, he wants me to supply him with runes, which he will sell, and send me the profits?",
                "P|Nearly. He will charge a small commission on the runes.", "N|Do you think that it will work? Will people actually buy these runes off him?",
                "P|I wouldn't be surprised. Supply and demand are his rune essence and ore.", "N|Now this is very important, is he trustworthy?",
                "P|Yes, I believe so. Trust is a key part of commerce and something, which I doubt he would neglect.", "N|Fair enough, I'll trust your judgement.",
                "P|So you'll supply him with runes then?") + Act { set(it, ATTR_RUNES, 2) } + say(player, au,
                "N|Well if he's half as good a salesman as you suggest I should have no problem in funding my research and maybe even redecorating this place.") },
        )) else say(player, au, "N|Do you want to buy some runes?",
            "N|Oh, sorry @name, I didn't recognise you for a second, you're back again so soon. Have you spoken to Ali Morrisane yet about the runes?",
            "P|Umm... not yet, I'll try to get around to doing that soon.", "N|Great! Now, do want to buy some runes?") + Choose("Select an Option", listOf(
            "Yes please!" to { listOf<Step>(Act { npc.openShop(it) }) },
            "No thank you." to { say(player, au, "P|No thank you.") },
        ))
        openDialogue(player, Script(steps), npc)
        return true
    }

    // ---- The blackjack seller and the street urchin ----

    private fun hit(p: Player): Boolean = chance(100.0, 255.0, getDynLevel(p, Skills.DEFENCE))
    private val OUCH = listOf("P|Ow! Ha! You didn't knock me down.", "P|Pah, you didn't even draw blood.", "P|Yeeeoouch that hurt! I'm still standing though. You can't knock me down.")

    private fun swing(p: Player, seller: NPC, then: (Player) -> List<Step>): Step = Later { pl ->
        animate(seller, Animation(4603))
        if (!hit(pl)) {
            impact(pl, 3)
            stun(pl, 4)
            sendMessage(pl, "You've been knocked out!")
            emptyList()
        } else say(pl, SELLER, OUCH.random()) + then(pl)
    }

    private fun bet(p: Player, seller: NPC): List<Step> = say(p, SELLER, "P|I bet you couldn't knock me out with your blackjack.", "N|I reckon I could.",
        "P|I'll tell you what, if you can't knock me out with one blow, you should make better blackjacks.",
        "N|Nah, I don't like the sounds of that. It leaves a lot up to chance.", "P|Ok, ok, how about two blows to the head?",
        "N|Are you sure? I could possibly kill you?") + Choose("Select an option", listOf(
        "Umm... on second thoughts I might give it a skip." to { skip(p) },
        "I'm sure. No pain no gain. Grrr!" to { say(p, SELLER, "P|I'm sure. No pain no gain. Grrr!", "N|You adventurers are crazy.") + swing(p, seller) { pl ->
            listOf(Choose("Select an option", listOf(
                "Go again." to { say(pl, SELLER, "N|You really are truly mad.", "P|Are you going to hit me again? I really want to get this over with.") + swing(pl, seller) { p3 ->
                    say(p3, SELLER, "N|Either your head is thicker than it looks or else I need to rework my blackjack.",
                        "P|Umm... definitely the blackjack. You just about fight off another bout of dizziness and nausea.",
                        "N|I suppose I'll just have to modify the blackjack so that it has a better attack.",
                        "P|Great, so I take it you will be supplying Ali Morrisane with the new variety of blackjack then?",
                        "N|Yes, yes. I'll start shipping it by carpet as soon as the first batch is ready.") + Act { shipping(it, "o") }
                } },
                "Chicken out." to { skip(pl) },
            )))
        } },
    ))

    private fun skip(p: Player) = say(p, SELLER, "P|Umm... on second thoughts I might give it a skip. I just had my hair done, I wouldn't want to mess it up.",
        "N|Phew! Sighs with relief. At last the voice of reason speaks.", "N|Now if you don't mind I'll be getting back to work. Thank you.")

    private fun shipping(p: Player, type: String) {
        set(p, ATTR_BJ, 3)
        set(p, ATTR_BJ_TYPE, type)
        removeAttribute(p, ATTR_BJ_ACK)
    }

    @JvmStatic
    fun seller(player: Player, seller: NPC): Boolean {
        val stage = get(player, ATTR_BJ)
        if (stage == 0) return false
        val open = say(player, SELLER, "N|Hello. Could I interest you in a Blackjack?")
        val steps: List<Step> = when {
            stage >= 3 && getAttribute(player, ATTR_BJ_ACK, false) -> open + Choose("Select an option", listOf(
                "Yes, let me see your blackjacks." to { listOf<Step>(Act { seller.openShop(it) }) },
                "Ali Morrisane would like a different variety." to { proposal(player, seller) },
            ))
            getAttribute(player, "rt:robbed", false) -> open + say(player, SELLER, "N|That pesky little urchin has done it again! I can't believe it he's managed to rob me again.",
                "P|Well maybe you should modify the blackjack to have better defensive qualities.", "N|I might as well. Next time I'll get him.",
                "P|So I take it you will be supplying Ali Morrisane with the new variety of blackjack then?",
                "N|Yes, yes. I'll start shipping it by carpet as soon as the first batch is ready.") + Act { removeAttribute(it, "rt:robbed"); shipping(it, "d") }
            stage >= 3 && !getAttribute(player, ATTR_BJ_ACK, false) -> open + say(player, SELLER, "N|Oh sorry @name. I mistook you for another customer.", "P|No problem.",
                "N|Have you checked with Ali Morrisane whether my blackjacks are selling or not?", "P|Not yet, I have a few thing to do first.",
                "N|Well I would be very grateful if you could have a talk with him sooner rather than later, I am still a little nervous about the new variation of my blackjack.",
                "P|Don't worry, I'll get to it.")
            else -> open + proposal(player, seller)
        }
        openDialogue(player, Script(steps), seller)
        return true
    }

    private fun proposal(player: Player, seller: NPC): List<Step> {
                val stage = get(player, ATTR_BJ)
                val first = if (stage == 1 && !getAttribute(player, "/save:rt:bj-met", false)) say(player, SELLER, "P|Can I interest you in a proposal?",
                    "N|What are we talking about here? Nothing dodgy I hope. I don't like anything dodgy, I had enough of that sort of thing when the bandits and those rogue Menaphites were running things here, so I packed up my things.",
                    "P|No no nothing of the sort, a friend of mine Ali Morrisane, have you ever heard of him?",
                    "N|Have I what? He's my idol, he's the greatest salesman in all of Gielinor. Word has it that he even sold...",
                    "P|...yeah yeah, sand to the Bedabin. Hmpf!! I have heard that story more times that I care for.. Anyway he has a proposal for you...",
                    "N|I'm all ears. Does he want to take me on as an apprentice?", "P|No no nothing of the sort.", "N|Oh...?",
                    "P|He sees quite a bit of potential in your product.", "N|The urchins of the town do too, they're always trying to steal my products.",
                    "P|Yes, but Ali says if he were to stock your products he would need a larger variation of product.",
                    "N|I don't know. I'm quite happy with the product that I'm making at the moment.",
                    "P|Hmm.. Ali did voice some concerns about you. He said you were an over cautious individual and ...", "N|He did?") + Act { setAttribute(it, "/save:rt:bj-met", true) } else emptyList()
                return first + say(player, SELLER, "P|Look will you create a larger variety of blackjacks or not?", "N|I don't know.",
                    "P|What do I have to do to convince you that you should make a larger variety?", "N|Well I suppose if you could demonstrate to me that they weren't up to the job.") +
                    Choose("Select an option", listOf(
                        "Hmm... I'll have to think of a cunning plan." to { say(player, SELLER, "P|Hmm... I'll have to think of a cunning plan.", "N|What was that?",
                            "P|What was what? Oh I must have been thinking out loud again, sorry.") + Act { pl ->
                            if (get(pl, ATTR_BJ) < 3) set(pl, ATTR_BJ, 2)
                            setAttribute(pl, "rt:plan", true)
                            findLocalNPC(pl, URCHIN)?.let { u -> face(u, pl, 3); sendChat(u, "Psst... ${pl.username} Come here.") }
                            sendMessage(pl, "Psst... ${pl.username} Come here.")
                        } },
                        "I bet you couldn't knock me out with your blackjack." to { bet(player, seller) },
                    ))
    }

    @JvmStatic
    fun urchin(player: Player, urchin: NPC): Boolean {
        if (!getAttribute(player, "rt:plan", false)) return false
        val near = findLocalNPC(urchin, SELLER)?.let { it.location.getDistance(urchin.location) <= 10 } ?: false
        val fee = 100
        val open = if (near) say(player, URCHIN, "N|Word has it that you're trying to get the blackjack man to change his kit.", "P|How did you know that?")
        else say(player, URCHIN, "N|Hey there I heard that you were trying to get the blackjack man to change his gear.", "P|You did?")
        val steps = open + say(player, URCHIN, "N|Do you forget who you're talking to? I'm the fastest and sneakiest urchin in this town.",
            "P|Ok, so what's it to you then?", "N|Well it suits my purpose nearly as much as yours if the blackjack seller produces a wider variety of wares.",
            "P|How so?", "N|Well chances are, he'll produce some even higher quality items for me to steal",
            "P|Aha so if you can rob the blackjack seller and get away with it, it should prove to him that his blackjack isn't up to the job?",
            "N|There's hope for you yet.", "N|Seeing as we've worked successfully together in the past I will only charge you 100 gold.") + Later { pl ->
            if (!inInventory(pl, Items.COINS_995, fee)) say(pl, URCHIN, "P|I don't have that much money on me.", "N|Pity, maybe we can do it again sometime.")
            else listOf(Choose("Select an option", listOf(
                "Woah! That's far too much." to { say(pl, URCHIN, "P|Woah! That's far too much.") },
                "Fair enough, here you go." to { say(pl, URCHIN, "P|Fair enough, here you go.") + Act { removeItem(it, Item(Items.COINS_995, fee)) } +
                    say(pl, URCHIN, "N|Now walk up to the merchant, engage him in conversation and leave the rest up to me.") + Act { robbery(it, urchin) } },
            )))
        }
        openDialogue(player, Script(steps), urchin)
        return true
    }

    /** The urchin's raid on the stall while the player keeps the seller talking. */
    private fun robbery(player: Player, urchin: NPC) {
        val seller = findLocalNPC(player, SELLER) ?: return
        lock(player, 8)
        forceWalk(player, seller.location.transform(0, -1, 0), "smart")
        runWorldTask(3) {
            face(player, seller, 4)
            sendChat(player, "Hi, I'm back.")
            sendChat(seller, "What is it now?")
            forceWalk(urchin, seller.location.transform(1, 0, 0), "smart")
        }
        runWorldTask(6) {
            sendChat(urchin, "Yoink!")
            sendChat(seller, "Hey come back you thief!")
            face(seller, urchin, 3)
            animate(seller, Animation(4603))
            sendDialogue(player, "The blackjack seller takes a swing at the urchin, but the blow only glances off the urchin's head.")
            removeAttribute(player, "rt:plan")
            setAttribute(player, "rt:robbed", true)
        }
    }

    // ---- Siamun ----

    private val PELTS = intArrayOf(Items.COWHIDE_1739, Items.GREY_WOLF_FUR_958, Items.SNAKESKIN_6289, Items.BEAR_FUR_948, Items.WOOL_1737)
    private val DYES = intArrayOf(Items.RED_DYE_1763, Items.YELLOW_DYE_1765, Items.BLUE_DYE_1767, Items.ORANGE_DYE_1769, Items.GREEN_DYE_1771, Items.PURPLE_DYE_1773)

    private fun materials(p: Player, wantDye: Boolean?): Pair<String, IntArray>? {
        if (wantDye != false && DYES.sumOf { amountInInventory(p, it) } >= 3) return "menaphite" to DYES
        if (wantDye != true) PELTS.firstOrNull { amountInInventory(p, it) >= 3 }?.let { return "desert" to intArrayOf(it) }
        return null
    }

    private fun give(p: Player, kind: Pair<String, IntArray>) {
        var left = 3
        for (id in kind.second) { val n = minOf(left, amountInInventory(p, id)); if (n > 0) { removeItem(p, Item(id, n)); left -= n }; if (left == 0) break }
        set(p, ATTR_CLOTHES, 2)
        set(p, ATTR_CLOTHES_TYPE, kind.first)
        removeAttribute(p, ATTR_CLOTHES_ACK)
    }

    private fun handOver(p: Player, wantDye: Boolean?, again: String): List<Step> = say(p, SIAMUN, "P|Ok, I'll get you the materials.", "N|Unless you've got the materials on you?") + Later { pl ->
        val kind = materials(pl, wantDye)
        if (kind == null) say(pl, SIAMUN, "P|Ummm.. No.", "N|Keh! Come back when you have what I need.") + Choose("Select an option", listOf(
            "Umm... What do you need again?" to { say(pl, SIAMUN, "P|Umm... What do you need again?", again) },
            "Ok." to { say(pl, SIAMUN, "P|Ok.") },
        ))
        else say(pl, SIAMUN, "P|Yup, I've got what you want with me.", "M|You give the merchant ${if (kind.first == "menaphite") "the dye" else "the animal pelts"}.",
            "N|Thank you adventurer. I will get my goods up to that merchant thief - Ali Morrisane as quickly as possible.",
            "P|Think nothing of it. I'm looking forward to seeing what you've produced for the Al Kharid market.") + Act { give(it, kind) }
    }

    @JvmStatic
    fun siamun(player: Player, npc: NPC): Boolean {
        val stage = get(player, ATTR_CLOTHES)
        if (stage == 0) return false
        val steps: List<Step> = when {
            stage == 1 -> say(player, SIAMUN, "P|Hello, Siamun?", "N|What?", "P|So you are Siamun then?", "N|Yes now what do you want?",
                "P|Wow, are you this friendly to everyone?", "N|Just you. Now what do you want?",
                "P|A mutual friend of ours, Ali Morrisane, wants you to supply his stall in Al Kharid with your garments.", "N|Now why would I do that?",
                "P|Well for one, you'd probably sell more clothes and once the people of Al Kharid see your amazing works of tailoring, I'm sure they'd spread the word of your clothes far and wide.",
                "N|Interesting, but I would need more materials to accomplish what you ask of me.", "P|Well than what do you need?",
                "N|Either get me 3 pots of dye, or 3 animal pelts of the same variety and whatever you do, don't bring me banknotes!") +
                Choose("Select an option", listOf(
                    "What do you mean by animal pelt?" to { say(player, SIAMUN, "P|What do you mean by animal pelt?",
                        "N|Just get me 3 cowhides, 3 wolf or snake skins or the shearings of 3 sheep. Simpler still get me 3 pots of dye and, remember, I won't accept banknotes.") +
                        handOver(player, null, "N|Just get me 3 cowhides, 3 wolf or snake skins or the shearings of 3 sheep and, remember, I won't accept banknotes.") },
                    "Ok, I'll get you the materials." to { handOver(player, null, "N|Three pots of dye or three pelts of the same animal, no banknotes. Can you remember that?") },
                ))
            !getAttribute(player, ATTR_CLOTHES_ACK, false) -> say(player, SIAMUN, "N|Hello adventurer. Have you checked with Ali M whether my garments are selling or not?",
                "P|Not yet, I have a few things to do first.",
                "N|Well I would be very much obliged it you could have a talk with him sooner rather than later, I'm not all that sure of the trustworthiness of those carpet men.",
                "P|Don't worry, I'll get to it.")
            getAttribute(player, ATTR_CLOTHES_TYPE, "") == "desert" -> say(player, SIAMUN, "N|Hello adventurer. How are sales going?",
                "P|Not too bad, Ali was well impressed by the reaction and demand they had initially but he's a little concerned about how the sales have dropped off of recent.",
                "N|Hmmm... Maybe I could produce a different range of products.",
                "N|I'll tell you what, get me 3 pots of dye and I'll change the type of garments I'm sending to Ali and, remember, I won't accept banknotes.") +
                handOver(player, true, "N|Three pots of dye, no banknotes. Can you remember that?")
            else -> say(player, SIAMUN, "P|Hello Siamun.", "N|Hello adventurer. How are sales going?",
                "P|Not too bad, Ali was well impressed by the reaction and demand they had initially but he's a little concerned about how the sales have dropped off of recent.",
                "N|Hmmm... Maybe I could produce a different range of products.",
                "N|I tell you what, get me 3 animal pelts of the same variety and I'll change the shipments around and, remember, I won't accept banknotes.") +
                handOver(player, false, "N|Just get me 3 cowhides, 3 wolf or snake skins or the shearings of 3 sheep and, remember, I won't accept banknotes.")
        }
        openDialogue(player, Script(steps), npc)
        return true
    }
}

package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.shops.Shop
import core.game.shops.ShopItem
import core.tools.END_DIALOGUE

/**
 * The Smuggler, "our contact on the inside", in every floor's start room; he trades in rusty coins and is the only
 * trader who buys what can't be traded (wiki, Smuggler 2010-04-17; complexity page 2011-08: no shop at complexity 1,
 * minimal stock at 2, full at 5 and 6). His stock at each complexity is 601's own (enums 2989-2994, and 2987-2988 from
 * complexity 5); each item's price is its rusty_coin_price (item_configs.json: 601's value times its obj param 1046);
 * he pays 30% of an item's value (the wiki's "Smuggler value" on the forgotten warrior and mage pages). Ours: where he
 * stands (a fan server's: start-room tile 8, 8), his talk (the fan server's) and the 100 of each item his window shows.
 * Buying never lowers it: his stock is unlimited (wiki, Shop (Smuggler)).
 */
object Smuggler {
    const val NPC_ID = 11226
    val COINS = Dg.obj(18201)

    /** 601's stock by complexity, in 601's obj ids: goods then tools, as 601's enums list them. */
    private val STOCK: Map<Int, List<Int>> = mapOf(
        2 to listOf(17797, 17682) + listOf(16361, 17678, 17794, 17796, 17566),
        3 to listOf(17630, 17632, 17634, 17797, 17799, 17801, 17682, 17684, 17686, 17776, 16867, 16317, 16977, 16935, 17341, 16427) +
            listOf(16295, 16361, 17883, 17678, 17794, 17754, 17752, 17796, 17566),
        4 to listOf(17630, 17632, 17634, 17448, 17450, 17452, 17424, 17426, 17428, 17797, 17799, 17801, 17682, 17684, 17686, 17776, 16427) +
            listOf(16867, 16317, 16977, 16935, 17341, 16295, 16361, 17883, 17678, 17794, 17754, 17752, 17446, 17447, 17796, 17566),
        5 to (17630..17648 step 2) + (17448..17466 step 2) + (17424..17442 step 2) + (17797..17815 step 2) + (17682..17700 step 2) +
            listOf(17823, 17824, 17825, 17776) + (16427..16447 step 5) + listOf(18015, 18016, 17530, 17536, 17534, 17532) +
            listOf(16867, 16317, 16977, 16935, 17341, 16295, 16297, 16299, 16361, 16363, 16365, 17883, 17678, 17794, 17754, 17752,
                17446, 17447, 17490, 17796, 17566),
    )

    /** What he sells at [complexity], our obj ids; nothing at complexity 1. */
    fun stock(complexity: Int): List<Int> = STOCK[complexity.coerceAtMost(5)].orEmpty().map { Dg.obj(it) }

    /** 601's tools enum at complexity 5 and 6 (2987-2988), the second of his two lists there. */
    private val TOOLS = setOf(16867, 16317, 16977, 16935, 17341, 16295, 16297, 16299, 16361, 16363, 16365, 17883, 17678, 17794, 17754,
        17752, 17446, 17447, 17490, 17796, 17566).map { Dg.obj(it) }.toSet()

    /** 601's raw materials at complexity 5 and 6: ores, herbs, hides and branches, one tab's 40. */
    private val RESOURCES = ((17630..17648 step 2) + (17448..17466 step 2) + (17424..17442 step 2) + (17682..17700 step 2)).map { Dg.obj(it) }.toSet()

    /**
     * A floor's stock as the tabs of his one trade window (Shop.TAB_NAMES: Resources, Supplies, Tools), each a shop of its
     * own within the window's 40 slots and only those the complexity has stock for: 86 items at complexity 5 and 6, where
     * one grid of 40 cut every tool, the feathers and the fly fishing rod, and a chat menu of three windows was
     * not what he is. None at 1.
     */
    fun shops(complexity: Int): List<Shop> {
        val ids = stock(complexity)
        val tabs = listOf(ids.filter { it in RESOURCES }, ids.filter { it !in RESOURCES && it !in TOOLS }, ids.filter { it in TOOLS }).map { of ->
            if (of.isEmpty()) null else Shop("Smuggler", of.map { ShopItem(it, 100) }.toTypedArray(), general = true, currency = COINS, forceShared = true, endless = true)
        }
        tabs.forEach { it?.tabs = tabs }
        return tabs.filterNotNull()
    }

    /** Of the window's [tabs] (Resources, Supplies, Tools), the one [id] belongs under, or null if the complexity has none. */
    fun tab(tabs: List<Shop?>, id: Int): Shop? = tabs.getOrNull(when (id) { in RESOURCES -> 0; in TOOLS -> 2; else -> 1 })

    /**
     * What he pays for one of [id], or -1 for what he won't take: keys, the ring, a gatestone, bound items and his own
     * coins (the fan server's list), nor a puzzle's one crystal or ring (ours); nothing worth less than a coin.
     */
    fun pays(id: Int): Int {
        val def = itemDefinition(id)
        val name = def.name.lowercase()
        if (id == COINS || "key" in name || "(b)" in name || "of kinship" in name || "gatestone" in name || name == "power crystal" || name == "antique ring") return -1
        return (def.value * 3 / 10).takeIf { it >= 1 } ?: -1
    }

    /** What he [pays] for one of each thing he buys, by our obj id: the price the client shows for an item on a floor (/api/prices). */
    val prices: Map<Int, Int> by lazy { (Dg.DUNGEON_OBJS + Dg.objs634.values).associateWith { pays(it) }.filterValues { it > 0 } }

    /**
     * The items the Smuggler pages (2011-10, 2014-11) name as ones he has "never seen anything like": ashes, journals,
     * bananas, power crystals, blastboxes, arrowtips, the orb of oculus, potatoes but the plain baked one, and 634's
     * puzzle items (meatcorn, the climbing hook, the coloured vials, planks, the antique ring).
     */
    private val NEVER_SEEN = listOf("ashes", "journal", "banana", "power crystal", "blastbox", "arrowtips", "orb of oculus", "meatcorn",
        "climbing hook", "plank", "antique ring")

    /**
     * An item used on him: "he will offer an explanation as to its usage" (2010-04), or for those above "Never seen anything
     * like it before. I've no idea, sorry." No capture holds an explanation: ours tells its examine and what he pays.
     */
    fun explain(p: Player, id: Int) {
        val def = itemDefinition(id)
        val name = def.name.lowercase()
        val npc = Dg.npc(NPC_ID)
        if (NEVER_SEEN.any { it in name } || name.endsWith(" vial") || ("potato" in name && name != "baked potato")) {
            sendNPCDialogue(p, npc, "Never seen anything like it before. I've no idea, sorry."); return
        }
        val pay = pays(id)
        sendNPCDialogue(p, npc, "That? ${def.examine.orEmpty()}" + if (pay > 0) " I'd give you $pay coins for one." else "")
    }

    /**
     * His advice on the floor's boss, once its room is open (2011-10: "after opening the door that leads to the boss room,
     * he'll offer advice"): Icy Bones's in his words (Icy Bones, 2011-10), Lakhrahnaz's too (his dialogue's transcript,
     * 2021; Tip.It's bestiary of 2010 has the second half); Astea's first sentence his, the rest as Tip.It's bestiary
     * reports it; the luminescent icefiend's, the behemoth's, To'Kash's, the skeletal horde's, the bulwark beast's, the unholy
     * cursebearer's, Ihlakhizan's, the geomancer's, Bal'lak's, the Rammernaut's, Stomp's, Har'Lakk's, Lexicus's, Sagittare's,
     * Night-gazer's, the skeletal trio's, the Gravecreeper's, the Necrolord's, Flesh-Spoiler Haasghenahk's, Blink's, the Warped Gulega's, Dreadnaut's, the Hope devourer's, World-gorger's, Kal'Ger's, the runebound behemoth's and Yk'Lagor's in his words (the wiki's transcripts).
     */
    fun advice(d: Dungeon): String? {
        if (d.layout.boss !in d.map.opened) return null
        return when (d.boss) {
            Boss.ICY_BONES -> "Icy Bones is a slow but strong ice troll. He will use ranged attacks unless he catches you, in which case he will pummel you with his club."
            Boss.GLUTTONOUS_BEHEMOTH -> "The gluttonous behemoth is a great beast with a huge appetite. It will fight using powerful melee attacks, and it has some magical ability. " +
                "When wounded, the behemoth will eat in an effort to heal itself. It always has a stockpile of food nearby, so you'll need to stand between the two to stop it from healing. A warning to you: it will ferociously attack anyone blocking its path."
            Boss.ASTEA_FROSTWEB -> "Astea Frostweb is a mage with a considerable dominion over ice. She will try to freeze you, and summons more ice spiders against those who block her magic. She can also call on protection from melee, ranged or magic."
            Boss.LUMINESCENT_ICEFIEND -> "The luminescent icefiend is a larger, more powerful variant of the icefiends wandering Daemonheim. It uses magic and ranged attacks with equal proficiency. It will use a devastating spell at certain pain thresholds. Encasing itself in ice, it will become immune to all damage and rain down icicles from above. It is best to avoid these icicles at all costs!"
            Boss.PLANE_FREEZER_LAKHRAHNAZ -> "Plane-freezer Lakhrahnaz is a strange creature known as a stalker. It is resistant to ranged and magic attacks, but, unfortunately, striking it with your sword won't be easy. " +
                "It has frozen the area around it, which has become too slippery to walk on. You must overcome its variety of melee, ranged and magic attacks, as well as the slippery floor of its lair, to get up close and strike at the beast."
            Boss.TOKASH_THE_BLOODCHILLER -> "To'Kash the Bloodchiller is a powerful demon. Like all of its kind, it is susceptible to magic. The demon uses magical as well as melee attacks. " +
                "To'Kash has the power to flash-freeze the air's moisture, encasing its victims in blocks of ice. If this happens, I hope you have a friend with you. " +
                "You can break a fellow adventurer out of the ice and free them without harming them. If To'Kash frees them, however, he is far from gentle."
            Boss.DIVINE_SKINWEAVER -> "There is a room full of tunnels with skeletons pouring in. A healer of the gorajo tribe is trying to fight back. She will help you, so long as you are close to her. " +
                "Her healing is most effective when she's concentrating on only one target. As you defeat more skeletons, watch for the signal that it is time to block a tunnel."
            Boss.BULWARK_BEAST -> "The bulwark beast is a stalwart behemoth. His outer shell is as hard as rock and standard weapons won't penetrate it. " +
                "Your best plan would be either to mine away his shell with pickaxes or get around his protection by using magical spells."
            Boss.UNHOLY_CURSEBEARER -> "The unholy cursebearer is a powerful user of magic. It will constantly drain your strength while you are close to it. " +
                "You can restore this strength by worshipping the cursebearer, but this will only make it stronger."
            Boss.SHADOW_FORGER_IHLAKHIZAN -> "Shadow Forger Ihlakhizan is a creature of both day and night. Be careful when it flashes, as that is a sign that it will try to blind you. " +
                "It's best to find something to hide behind to prevent massive damage."
            Boss.HOBGOBLIN_GEOMANCER -> "The Hobgoblin Geomancer is a powerful hobgoblin. He carries a spear and conjures various spells. He also has the ability to temporarily sever your link to the gods. " +
                "Aside from disabling your prayers, he'll sometimes snare you to the spot, so carrying a ranged weapon might be an advantage."
            Boss.BALLAK_THE_PUMMELLER -> "Bal'lak the Pummeller is a potent demon. Its defences increase over time, and its weapons open rifts in the ground, through which noxious gases rise. " +
                "It doesn't seem to like the fumes itself, however, so, if you have a defensive party member, lure Bal'lak over them."
            Boss.RAMMERNAUT -> "Rammernaut is a brutish human. He carries a huge maul and only uses melee attacks, giving magic users the advantage if they take him on. " +
                "He's known to get very angry if the gods try to influence the outcome of his fights. " +
                "If he gets enraged, he'll look to charge down his opponents. Best you try to get him to run into a wall whenever he charges blindly."
            Boss.LEXICUS_RUNEWRIGHT -> "Lexicus Runewright is, well, mad. He is a powerful librarimancer and is obsessed with books, often using them as weapons. " +
                "Since he uses magic to do this, you'll find stabbing weapons or ranged attacks are effective in defeating him."
            Boss.STOMP -> "Stomp is an enormous behemoth. Not all of him can fit through the portal to our realm. As he takes damage, you'll find that the lodestones powering the portal will turn on. " +
                "If you take the associated stones from the floor and put them into the lodestones, the portal will weaken. Do this enough times and... well, you'll see."
            Boss.HARLAKK_THE_RIFTSPLITTER -> "Har'Lakk the Riftsplitter is a mighty demon. He uses massive magical energy to summon hazardous portals which you would do well to avoid. " +
                "Magic is his strength as well as his weakness."
            Boss.SAGITTARE -> "Sagittare is a skilled mercenary. He is extremely fast, and can render you immobile. " +
                "It's best that you try to protect against his magical arrows and figure how to chase him about the room."
            Boss.YKLAGOR_THE_THUNDEROUS -> "Yk'Lagor the Thunderous is a powerful demon, contained by evil mages trying to siphon his power as he remains passive. " +
                "If you distract enough of the mages pinning him down, their power won't be enough and he'll break free. " +
                "Watch out as he unleashes true power: if you don't hide from his attacks, you can expect death or a longer fight."
            Boss.NIGHT_GAZER_KHIGHORAHK -> "Night-gazer Khighorahk is a stalker that cloaks itself in a shield of shadows. Illumination is its weakness, so keep the torches in the corners of the room lit. " +
                "This will weaken it and, when weakened fully, it'll make its last stand."
            Boss.SKELETAL_TRIO -> "The skeletal trio fight as any adventurer would, switching targets and defences to counter their opponents' tactics. " +
                "You'll need to use magic, ranged, melee and wits to kill off the trio effectively."
            Boss.GRAVECREEPER -> "A powerful zombie named Grave Creeper lords over a dark mausoleum. As you damage him, watch out for the burning effect to the ground about him. " +
                "As he gets closer to death, he'll call on the deceased and choose graves around him. If you don't bless these chosen graves before he rises again, they'll explode and damage anyone near them."
            Boss.RUNEBOUND_BEHEMOTH -> "The runebound behemoth is a beast enhanced by mages. " +
                "It is still tied to the locations that bind it, so operate one class of pillar to remove its defences for a while."
            Boss.NECROLORD -> "Necrolords weave rotten flesh and bone into armour and weaponry; a meaty shield keeps swords at bay, a bony sword makes rangers pay."
            Boss.FLESH_SPOILER_HAASGHENAHK -> "Be wary of Flesh-spoiler Haasghenahk. It is somewhat unstable, and liable to burst. " +
                "Stabbing attacks will help make it explode quicker; just be careful, as there is more inside than meets the eye."
            Boss.BLINK -> "Blink will run forever if not stopped, and cannot be hit while he is running. " +
                "Use something in the room to stop him and then damage him before he runs off again."
            Boss.HOPE_DEVOURER -> "The hope devourers feed on faith and fill all with despair. If you see it growl, it would be wise to show that you are not relying on your hope, turning off prayers before he sucks the power from you."
            Boss.DREADNAUT -> "The dreadnauts were human once, but are now screaming monsters. It's best to stay behind him, as he can only kill what he sees in front of him. " +
                "If you are a quick mage, you'll find running around and firing spells is effective."
            Boss.WARPED_GULEGA -> "The warped gulega is a demented familiar from a long-forgotten plane. You'll find that it has great resistance to your attacks. " +
                "This doesn't apply to things from its own plane, so you'll find familiars are extremely effective against it."
            Boss.WORLD_GORGER_SHUKARHAZH -> "The World-gorger's strengths and weaknesses leak into the world about it. " +
                "Destroying the eyes on the walls will change its defences to different combat styles; use this to your advantage."
            Boss.KALGER_THE_WARMONGER -> "Kal'Ger the Warmonger possesses knowledge of how to forge great primal weaponry. He can fly around the room, changing weapons and attack styles; so, keep this in mind and change to new styles to defeat him quickly. " +
                "If you use protect prayers too often he might enrage, so be careful how you use them. As weapons are his strength, wearing armour might be yours..."
            else -> null
        }
    }

    /** What a chat box's four lines hold: 54 letters each, less what wrapping leaves. */
    private const val PAGE = 200
    /** [text] by whole sentences, as many to a chat box as it holds. */
    fun pages(text: String): List<String> = text.split(Regex("(?<=[.!?]) ")).fold(emptyList()) { pages, s ->
        val more = pages.lastOrNull()?.let { "$it $s" }
        if (more != null && more.length <= PAGE) pages.dropLast(1) + more else pages + s
    }

    /** Stands him in [d]'s start room. */
    fun spawn(d: Dungeon): NPC = NPC(Dg.npc(NPC_ID), d.map.tile(d.layout.start, 8, 8)).also { it.isWalks = false; it.init() }

    fun trade(p: Player, d: Dungeon) {
        d.smuggler.firstOrNull()?.openFor(p) ?: sendNPCDialogue(p, Dg.npc(NPC_ID), "Sorry, but I don't have anything to sell.")
    }
}

class SmugglerListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        on(Dg.npc(Smuggler.NPC_ID), IntType.NPC, "trade") { player, _ ->
            Dungeon.of(player)?.let { Smuggler.trade(player, it) }
            return@on true
        }
        on(Dg.npc(Smuggler.NPC_ID), IntType.NPC, "bind") { player, _ ->
            if (Dungeon.of(player) != null) BindSetup.open(player)
            return@on true
        }
        onUseWithWildcard(IntType.NPC, { _, with -> with == Dg.npc(Smuggler.NPC_ID) }) { player, used, _ ->
            if (Dungeon.of(player) != null) Smuggler.explain(player, used.id)
            true
        }
        on(Dg.npc(Smuggler.NPC_ID), IntType.NPC, "talk-to") { player, _ ->
            val d = Dungeon.of(player) ?: return@on true
            openDialogue(player, SmugglerTalk(d))
            return@on true
        }
    }
}

/** His talk (a fan server's): who he is, and trade; his advice on the boss once its room is open ([Smuggler.advice]). */
private class SmugglerTalk(val d: Dungeon) : DialogueFile() {
    private var advice = emptyList<String>()

    override fun handle(componentID: Int, buttonID: Int) {
        val npc = Dg.npc(Smuggler.NPC_ID)
        val p = player!!
        when (stage) {
            0 -> npcl(npc, FacialExpression.NEUTRAL, "Hail, ${p.name}. Need something?").also { stage++ }
            1 -> options(*choices(p).toTypedArray()).also { stage++ }
            2 -> when (choices(p).getOrNull(buttonID - 1)) {
                WHO -> playerl(FacialExpression.NEUTRAL, WHO).also { stage = 10 }
                RUNES -> { DaemonheimTasks.collectRunes(p); npcl(npc, FacialExpression.NEUTRAL, "Forty law and forty cosmic, as agreed. Don't spend them all at once.").also { stage = END_DIALOGUE } }
                BOSS -> { advice = Smuggler.pages(Smuggler.advice(d)!!); stage = ADVICE; handle(componentID, buttonID) }
                else -> { end(); Smuggler.trade(p, d) }
            }
            in ADVICE until ADVICE + advice.size -> npcl(npc, FacialExpression.NEUTRAL, advice[stage - ADVICE]).also { stage++ }
            10 -> npcl(npc, FacialExpression.NEUTRAL, "A friend.").also { stage++ }
            11 -> playerl(FacialExpression.NEUTRAL, "Okay, what are you doing here, friend?").also { stage++ }
            12 -> npcl(npc, FacialExpression.NEUTRAL, "I'm here to help out.").also { stage++ }
            13 -> playerl(FacialExpression.NEUTRAL, "With what?").also { stage++ }
            14 -> npcl(npc, FacialExpression.NEUTRAL, "Well, let's say you find yourself in need of an adventuring kit, and you've a heavy pile of rusty coins weighing you down. I can help you with both those problems. Savvy?").also { stage++ }
            15 -> playerl(FacialExpression.NEUTRAL, "Ah, so you're a trader?").also { stage++ }
            16 -> npcl(npc, FacialExpression.NEUTRAL, "Keep it down, you fool! Yes, I'm a trader. But I'm not supposed to be trading here. If you want my goods, you'll learn not to talk about me.").also { stage++ }
            17 -> playerl(FacialExpression.NEUTRAL, "Right, got you.").also { stage = END_DIALOGUE }
            else -> end()
        }
    }

    private fun choices(p: Player) = listOfNotNull(WHO, TRADE, RUNES.takeIf { DaemonheimTasks.canCollectRunes(p) }, BOSS.takeIf { Smuggler.advice(d) != null })

    companion object {
        const val ADVICE = 100
        const val WHO = "Who are you?"; const val TRADE = "I'm here to trade."; const val RUNES = "I've come for my runes."
        const val BOSS = "What do you know of the boss?"
    }
}

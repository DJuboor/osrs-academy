package content.quest.dreammentor

import content.quest.dreammentor.DreamMentor.Companion.ARMAMENT
import content.quest.dreammentor.DreamMentor.Companion.RECOVERED
import content.quest.dreammentor.DreamMentor.Companion.stage
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import org.rs09.consts.Components

/**
 * Cyrisus's armament: his account at the Lunar Isle bank, opened by 'Bird's-Eye' Jack, and the chest Jack lends to
 * carry five pieces to him. What the chest holds lives in the cache's own varbits (DREAM_ARMA_ITEM1 to 5: helmet, body,
 * legs, boots, weapon), each holding the bank's code for the piece (the quest helper's table). He wants the set that
 * suits the player's own best style (DreamMentor.combatType).
 */
object DreamArmament {
    val VB_ITEM = intArrayOf(3627, 3628, 3629, 3630, 3631)
    const val HELMET = 0; const val BODY = 1; const val LEGS = 2; const val BOOTS = 3; const val WEAPON = 4

    class Piece(val code: Int, val item: Int, val slot: Int, val name: String)

    /** His bank, in its codes' order. */
    val BANK = listOf(
        Piece(1, 3140, BODY, "Dragon chainbody"),
        Piece(2, 4712, BODY, "Ahrim's robetop"),
        Piece(3, 4736, BODY, "Karil's leathertop"),
        Piece(15, 1149, HELMET, "Dragon med helm"),
        Piece(16, 3385, HELMET, "Splitbark helm"),
        Piece(17, 2581, HELMET, "Robin hood hat"),
        Piece(19, 4151, WEAPON, "Abyssal whip"),
        Piece(20, 4675, WEAPON, "Ancient staff"),
        Piece(21, 861, WEAPON, "Magic shortbow"),
        Piece(26, 4751, LEGS, "Torag's platelegs"),
        Piece(27, 4714, LEGS, "Ahrim's robeskirt"),
        Piece(28, 2497, LEGS, "Black d'hide chaps"),
        Piece(29, 6920, BOOTS, "Infinity boots"),
        Piece(30, 2577, BOOTS, "Ranger boots"),
        Piece(31, 4129, BOOTS, "Adamant boots"),
    )
    fun piece(code: Int) = BANK.firstOrNull { it.code == code }

    /** What he wants for combat type 0 melee, 1 ranged, 2 magic: helmet, body, legs, boots, weapon. */
    val WANTS = arrayOf(
        intArrayOf(15, 2, 27, 30, 19),
        intArrayOf(16, 3, 26, 31, 21),
        intArrayOf(17, 1, 28, 29, 20),
    )

    // his word on a piece shown over Astral Contact: right, then wrong, by slot
    val PRAISE = arrayOf("Perfect!", "Oh, good choice!", "Very good.", "That's spot-on.", "Superb!")
    val DOUBT = arrayOf("It doesn't particularly impress me...", "No comment.", "Not too sure about that.", "Not too sure about that.", "Hmmm, I'd rather something else.")
    // his word on a wrong piece once he has tried the lot on
    val COMPLAINT = arrayOf(
        "I can't stand the item of headgear you've chosen - get rid of that straight away!",
        "What's with the body armour? Totally not my style!",
        "I'd much rather have something else protecting my legs.",
        "The footwear has to go. I can't rely on them to help me.",
        "I'm not all that good at using the type of weapon you offered. Please bring something else.",
    )

    fun chest(player: Player) = IntArray(5) { getVarbit(player, VB_ITEM[it]) }
    fun wants(player: Player) = WANTS[DreamMentor.combatType(player)]
    fun right(player: Player): Int { val c = chest(player); val w = wants(player); return (0..4).count { c[it] == w[it] } }

    // ---- 'Bird's-Eye' Jack ----

    /** The set he wants, by name, for quest_helper ({attr:dream:armour} in the guide). */
    fun note(player: Player) = setAttribute(player, ATTR_WANTS, wants(player).asList().mapNotNull { piece(it)?.name }.joinToString(", "))
    const val ATTR_WANTS = "dream:armour"

    /** The clicks in his bank that make the chest hold what he wants: out with each wrong piece, in with each right one. */
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        if (stage(player) != ARMAMENT || DreamMentor.armament(player) >= 100) return null
        val c = chest(player); val w = wants(player)
        val clicks = ArrayList<Map<String, Any>>()
        for (slot in 0..4) {
            if (c[slot] == w[slot]) continue
            if (c[slot] != 0) clicks.add(linkedMapOf("interface" to Components.DREAM_ARMOUR_260, "component" to CHEST_LAYER, "slot" to slot, "option" to "Deposit"))
            val i = BANK.indexOfFirst { it.code == w[slot] }
            clicks.add(linkedMapOf("interface" to Components.DREAM_ARMOUR_260, "component" to BANK_LAYER, "slot" to i, "option" to "Withdraw", "item" to BANK[i].name))
        }
        return clicks
    }

    fun jack(player: Player, npc: NPC) {
        note(player)
        val steps = script(DreamNpcs.JACK) {
            choose("What would you like to talk about?") {
                option("Using the bank") { act { p -> openBankAccount(p) } }
                option("Cyrisus in the mine") { later { p -> aboutCyrisus(p) } }
            }
        }
        DreamTalk.open(player, steps, npc)
    }

    private fun aboutCyrisus(player: Player): List<Step> {
        val s = stage(player)
        if (s >= RECOVERED) return script(DreamNpcs.JACK) {
            p("Hi."); n("How's Cyrisus? Where is he?"); p("He's fine now. Back to full health."); n("Good, I'm pleased."); p("No problem.")
            n("Don't think that this means I like you now!"); p("Look at my face."); n("Yes? What about it."); p("Does it look like I care?")
            n("Not really."); p("Well, there you go.")
        }
        if (getVarbit(player, DreamMentor.VB_BANKER_INTRO) == 0) return script(DreamNpcs.JACK) {
            p("Hi there, this may sound a bit random, but do you know Cyrisus?")
            n("That I do. But I must say you seem quite familiar too."); p("I do?"); n("...")
            n("Why! You're that insolent fool who insulted my navigational skills!"); p("What!"); n("Accusing me of navigating in circles!")
            p("Wait a minute! Now I recognise you; you're the navigator on the ship that first took me to Lunar Isle! The first time I visited this place your navigation was useless!")
            n("How dare you! It was a jinx."); p("Ahh.", "Of course.", "Well, if it wasn't for me you would never have reached this place.")
            n(if (player.appearance.isMale) "Oh, behold the great adventurer [player name]. How the world would crumble without him." else "Oh, behold the great adventurer [player name]. How the world would crumble without her.")
            p("Oh, the wit."); n("Better than yours."); p("Er, no it isn't."); n("Er. Yes it is."); p("Er. No, it...")
            p("Stop. Let's not do that again. So, why are you working here now?"); n("Why, you have a problem with it?")
            p("Oh no. It's just that the job of banker doesn't seem quite as... 'exotic' as 'pirate'. Seems like a step-down to me.")
            n("How dare you! I'll have you know that the job of a banker is far more exciting than that of a pirate!")
            p("Er, yeah, whatever you say mate."); n("It is! And it's an honest living.", "I was tired of looting and hunting for treasure. It was time to turn my life around.")
            p("What a heart touching story."); n("Don't patronise me."); p("Anyway, as I was saying, do you know Cyrisus?"); n("Yes.")
            p("Well, he's down in the caves at the north of this island, and I need your help."); n("Listening.")
            p("I need to get some items out of his bank account. Is that possible?"); n("I suppose. Knock yourself out.")
            later { who ->
                if (freeSlots(who) == 0) script(DreamNpcs.JACK) { n("Ah, I would if you had any space.") }
                else script(DreamNpcs.JACK) {
                    n("I suppose you had better take this chest to carry his stuff. Don't want you losing any of it.")
                    act { pl -> addItem(pl, DreamItems.CHEST); setVarbit(pl, DreamMentor.VB_BANKER_INTRO, 1, true); openBank(pl) }
                }
            }
        }
        return script(DreamNpcs.JACK) {
            p("Hello again. Could I access Cyrisus's bank account again.")
            n("Okay. You best help him quickly or else I'll be after you!")
            later { who ->
                when {
                    inInventory(who, DreamItems.CHEST) -> { openBank(who); emptyList() }
                    inBank(who, DreamItems.CHEST) -> script(DreamNpcs.JACK) { n("Ah, you can't unless you have the chest."); p("Yes, I think I left it in my bank account.") }
                    freeSlots(who) == 0 -> script(DreamNpcs.JACK) { n("Ah, you can't unless you have the chest."); p("Well, I'm afraid I have lost it."); n("Ah, I would if you had any space.") }
                    else -> script(DreamNpcs.JACK) {
                        n("Ah, you can't unless you have the chest."); p("Well, I'm afraid I have lost it.")
                        n("Well, I don't suppose it would be a problem to give you another. Here you go.")
                        act { pl -> addItem(pl, DreamItems.CHEST) }
                        p("Thanks!")
                    }
                }
            }
        }
    }

    // ---- Cyrisus's bank (interface 260): the bank's pieces, and the chest's ----

    const val BANK_LAYER = 42
    const val CHEST_LAYER = 45

    fun openBank(player: Player) {
        if (stage(player) != ARMAMENT) return
        openInterface(player, Components.DREAM_ARMOUR_260)
        refreshBank(player)
    }

    fun refreshBank(player: Player) {
        val bank = BANK.map { Item(it.item) }.toTypedArray()
        val inChest = chest(player).map { code -> piece(code)?.let { Item(it.item) } }.toTypedArray()
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, Components.DREAM_ARMOUR_260, BANK_LAYER, -1, bank, false))
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, Components.DREAM_ARMOUR_260, CHEST_LAYER, -1, inChest, false))
    }

    fun withdraw(player: Player, slot: Int) {
        val p = BANK.getOrNull(slot) ?: return sendMessage(player, "Cyrisus isn't going to want to wear that!")
        setVarbit(player, VB_ITEM[p.slot], p.code, true)
        refreshBank(player)
    }

    fun deposit(player: Player, slot: Int) {
        if (slot !in 0..4) return
        setVarbit(player, VB_ITEM[slot], 0, true)
        refreshBank(player)
    }

    fun lookIn(player: Player) {
        val pieces = chest(player).asList().mapNotNull { piece(it)?.name }
        if (pieces.isEmpty()) return sendDialogue(player, "Looking inside the chest, it contains absolutely nothing. I should visit 'Bird's-Eye' Jack at the bank to get it filled.")
        sendDialogue(player, "The chest holds: ${pieces.joinToString(", ")}.")
    }

    // ---- showing him ----

    /** "Talk about the Armament" in the cave. */
    fun inPerson(player: Player, who: Int): List<Step> {
        val filled = chest(player).any { it != 0 }
        if (!inInventory(player, DreamItems.CHEST) || !filled) return script(who) {
            p("So you're in need of some armour?")
            n("It would be good, yes. You should be able to talk to my friend in the bank on this island.")
        }
        val right = right(player)
        val c = chest(player); val w = wants(player)
        return script(who) {
            p("Hi, I've been to see 'Bird's-Eye' Jack, and I've got a chest.", "I've also filled it with some armour; what do you think?")
            n("Okay, I'll try it on. No peeking!"); p("Oh, I won't. I'll close my eyes.")
            act { pl -> openInterface(pl, Components.FADE_TO_BLACK_120) }
            n("Still changing.", "Hmmm....")
            act { pl -> openInterface(pl, Components.FADE_FROM_BLACK_170) }
            if (right == 5) {
                act { pl -> dress(pl) }
                n("Perfect! I couldn't ask for a better set-up!"); p("Excellent!")
                later { pl -> DreamCave.thresholds(pl) }
            } else {
                act { pl -> DreamMentor.setArmament(pl, right * 20) }
                n("I've put the clothes back in the chest, they're not too bad.", "But not too good either. I need a different combination.")
                p("Well, I'm confused, any tips?")
                for (slot in 0..4) if (c[slot] != w[slot]) n(COMPLAINT[slot])
            }
        }
    }

    fun dress(player: Player) {
        DreamMentor.setArmament(player, 100)
        removeItem(player, DreamItems.CHEST)
        for (v in VB_ITEM) setVarbit(player, v, 0, true)
        DreamCave.refresh(player, DreamCave.ANIM_ADMIRE)
    }

    /** Cyrisus over the Astral Contact spell, while his armour is being found. */
    fun contact(player: Player): List<Step> {
        val who = DreamNpcs.STANDING
        val filled = chest(player).any { it != 0 }
        if (!filled) return script(who) {
            p("Hi there!"); n("Hi! Managed to get my armour yet?"); p("I think I had best visit the bank and see what I can get.")
            n("Well, I would appreciate it if you could hurry."); p("Why?"); n("I'm getting a bit cold.")
        }
        val c = chest(player); val w = wants(player)
        return script(who) {
            p("Hi there!"); n("Hi! Managed to get my armour yet?"); p("I have got a chest and filled it with some items.")
            n("Superb! What have you got?"); p("There is...")
            for (slot in 0..4) {
                val piece = piece(c[slot]) ?: continue
                p(piece.name); n(if (c[slot] == w[slot]) PRAISE[slot] else DOUBT[slot])
            }
            p("I'm glad you know what you want.")
        }
    }

    fun canContact(player: Player) = stage(player) == ARMAMENT && DreamMentor.armament(player) < 100
}

class DreamArmamentListeners : InteractionListener {
    override fun defineListeners() {
        val jack = intArrayOf(DreamNpcs.JACK, DreamNpcs.JACK_WRAPPER)
        on(jack, IntType.NPC, "talk-to") { player, node ->
            DreamArmament.jack(player, node as NPC)
            return@on true
        }
        on(jack, IntType.NPC, "bank") { player, _ ->
            openBankAccount(player)
            return@on true
        }
        on(jack, IntType.NPC, "collect") { player, _ ->
            openGrandExchangeCollectionBox(player)
            return@on true
        }
        on(DreamItems.CHEST, IntType.ITEM, "look-in") { player, _ ->
            DreamArmament.lookIn(player)
            return@on true
        }
    }
}

class CyrisusBankInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.DREAM_ARMOUR_260) { player, _, _, buttonID, slot, _ ->
            when (buttonID) {
                DreamArmament.BANK_LAYER -> DreamArmament.withdraw(player, slot)
                DreamArmament.CHEST_LAYER -> DreamArmament.deposit(player, slot)
            }
            return@on true
        }
    }
}

/** Astral Contact's Cyrisus: the spell's interface asks here (a `// academy:` line in NPCContactInterface). */
object DreamContact {
    fun canContact(player: Player) = DreamArmament.canContact(player)
    fun dialogue(): core.game.dialogue.DialogueFile = DreamTalk(listOf(Later { p -> DreamArmament.contact(p) }))
}

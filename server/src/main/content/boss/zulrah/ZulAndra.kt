package content.boss.zulrah

import core.api.addItem
import core.api.amountInInventory
import core.api.freeSlots
import core.api.getAttribute
import core.api.openDepositBox
import core.api.removeItem
import core.api.sendMessage
import core.api.setAttribute
import core.api.teleport
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * Zul-Andra (OSRS, 2015), OSRS's own village south of Port Tyras: its map squares 8751 and 8495, which 530's map lacks,
 * ported where OSRS has them by server/tools/cache OsrsMap.kt, and the coast path from Port Tyras down to it opened as
 * OSRS has it (OSRS_WALKABLE).
 * High Priestess Zul-Harcinqa (8727) and Priestess Zul-Gwenwynig (8726, on the pier by the sacrificial boat, loc 44700
 * at 2214,3056) stand on OSRS's spawn tiles (npc_spawns.json); the chest (44702) is at 2196,3051. Their dialogue is
 * the OSRS transcripts' (archive/online/osrs/bosses-zulrah), word for
 * word; the reclaim fee's two lines are written (the transcript has the chest menu instead).
 *
 * The High Priestess takes the player as the next sacrifice in place of a gnome ([Zulrah.OFFERED]); after that the
 * boat (or the priestess) rows them to the shrine ([Zulrah.enter]) and the chest deposits into the bank. The priestess
 * gives back what a death at the shrine left with her ([Zulrah.HELD]): free for the first 50 kills, then 100,000 coins.
 */
object ZulAndra {
    const val PRIESTESS = 8726
    const val HIGH_PRIESTESS = 8727
    const val BOAT = 44700
    const val CHEST = 44702
    /** The village's middle, where OSRS's Zul-andra teleport lands; where a death at the shrine, logging out there and the teleport put the player. */
    @JvmField val SHORE: Location = Location.create(2197, 3056, 0)

    fun offered(player: Player): Boolean = getAttribute(player, Zulrah.OFFERED, false)
    fun visited(player: Player): Boolean = getAttribute(player, Zulrah.VISITED, false)
    fun killed(player: Player): Boolean = Zulrah.killCount(player) > 0

    /** The priestess's Collect: what she holds, back into the inventory as far as it goes, the fee taken first after 50 kills. */
    fun collect(player: Player, npc: NPC) {
        val held = Zulrah.heldItems(player)
        val say = { line: String -> core.api.sendNPCDialogue(player, npc.id, line) }
        if (held.isEmpty()) {
            say("I'm afraid I don't have anything for you to collect. If I had any of your items, but you died before collecting them from me, I'd lose them.")
            return
        }
        if (Zulrah.killCount(player) >= Zulrah.FREE_RECLAIMS && !getAttribute(player, "academy:zulrah:fee-paid", false)) {
            if (amountInInventory(player, 995) < Zulrah.RECLAIM_FEE || !removeItem(player, Item(995, Zulrah.RECLAIM_FEE))) {
                say("You have slain Zulrah many times; retrieving your things now costs 100,000 coins. Bring the coins and I'll hand them over.")
                return
            }
            setAttribute(player, "academy:zulrah:fee-paid", true)
        }
        if (freeSlots(player) == 0) {
            say("You left some stuff at Zulrah's shrine when you left earlier. Clear some inventory space and I'll give it back.")
            return
        }
        val left = ArrayList<Item>()
        for (item in held) if (!player.inventory.add(Item(item.id, item.amount, item.charge))) left += item
        Zulrah.setHeld(player, left)
        if (left.isEmpty()) {
            core.api.removeAttribute(player, "academy:zulrah:fee-paid")
            say("You left some stuff at Zulrah's shrine when you left earlier. I've returned it to you now.")
        } else say("You left some stuff at Zulrah's shrine when you left earlier. Clear some more inventory space and I'll give you the rest.")
    }

    /** The boat's Board, after the High Priestess accepted the player. */
    fun board(player: Player) { if (!platform.live.Update.refuse(player, "boss fights")) Zulrah.enter(player) }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(HIGH_PRIESTESS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, HighPriestessDialogue(), node as NPC); true }
            on(PRIESTESS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, PriestessDialogue(), node as NPC); true }
            on(PRIESTESS, IntType.NPC, "collect") { player, node -> collect(player, node as NPC); true }
            on(BOAT, IntType.SCENERY, "board") { player, _ ->
                DialogueLabeller.open(player, BoatDialogue(), NPC(PRIESTESS)); true
            }
            on(BOAT, IntType.SCENERY, "quick-board") { player, _ ->
                if (offered(player)) board(player) else DialogueLabeller.open(player, BoatDialogue(), NPC(PRIESTESS))
                true
            }
            on(CHEST, IntType.SCENERY, "deposit") { player, _ ->
                if (offered(player)) openDepositBox(player)
                else sendMessage(player, "The chest is for those who have offered themselves to Zulrah.")
                true
            }
            on(Zulrah.EXIT_SCROLL, IntType.SCENERY, "teleport") { player, _ -> teleport(player, SHORE, TeleportManager.TeleportType.NORMAL); true }
            on(ZulrahItems.ZUL_ANDRA_TELEPORT, IntType.ITEM, "teleport") { player, node ->
                if (removeItem(player, Item(ZulrahItems.ZUL_ANDRA_TELEPORT, 1)) && !teleport(player, SHORE, TeleportManager.TeleportType.NORMAL)) {
                    addItem(player, ZulrahItems.ZUL_ANDRA_TELEPORT)
                }
                true
            }
        }
    }
}

/** High Priestess Zul-Harcinqa (Transcript:High Priestess Zul-Harcinqa). */
class HighPriestessDialogue : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(ZulAndra.HIGH_PRIESTESS)
        exec { player, _ ->
            loadLabel(player, when {
                ZulAndra.visited(player) -> "returned"
                ZulAndra.offered(player) -> "offered"
                else -> "first"
            })
        }

        label("first") {
            npc(ChatAnim.NEUTRAL, "Do you wish me to tell you more of Zulrah, human?")
            goto("menu_first")
        }
        label("menu_first") {
            options(
                DialogueOption("chosen", "How do people get chosen as a sacrifice to Zulrah?"),
                DialogueOption("about", "Tell me about Zulrah."),
                DialogueOption("who", "Who are you all?"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("chosen") {
            npc(ChatAnim.NEUTRAL, "Volunteers offer themselves gladly, knowing that their sacrifice is for the good of the tribe. Also, I grant their families extra rations of food.")
            npc(ChatAnim.NEUTRAL, "The next sacrifice is a brave gnome who has just come of age. He waits by the boat now.")
            options(
                DialogueOption("take_me", "I won't let you sacrifice him - take me instead!"),
                DialogueOption("about", "Tell me about Zulrah."),
                DialogueOption("who", "Who are you all?"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("take_me") {
            npc(ChatAnim.NEUTRAL, "You would offer yourself as a sacrifice in his place? Your dedication to Zulrah must be truly profound to make such an offer...")
            exec { player, _ -> setAttribute(player, Zulrah.OFFERED, true) }
            npc(ChatAnim.NEUTRAL, "... and I accept. You shall be our next sacrifice. Board the boat when you are ready, and give glory to Zulrah through your death.")
            options(
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("offered") {
            npc(ChatAnim.NEUTRAL, "I see you have not yet offered yourself as a sacrifice to Zulrah, human. Climb into the boat, and the priestess will deliver you to the shrine.")
            options(
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("about", "Tell me about Zulrah."),
            )
        }
        label("returned") {
            npc(ChatAnim.NEUTRAL, "You offered yourself to Zulrah as a sacrifice, yet here you stand before me. Did Zulrah reject you?")
            options(
                DialogueOption("left", "I kinda left the shrine.", optionIf = { p, _ -> !ZulAndra.killed(p) }),
                DialogueOption("killed", "I killed Zulrah.", optionIf = { p, _ -> ZulAndra.killed(p) }),
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("about", "Tell me about Zulrah."),
                DialogueOption("who", "Who are you all?"),
            )
        }
        label("left") {
            npc(ChatAnim.NEUTRAL, "Perhaps you should try offering yourself again, before the mighty Zulrah grows impatient.")
            goto("menu_after")
        }
        label("killed") {
            npc(ChatAnim.NEUTRAL, "Very funny, human, but I find that hard to believe. Go and offer yourself as a sacrifice again, before the mighty Zulrah grows impatient.")
            goto("menu_after")
        }
        label("menu_after") {
            options(
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("about", "Tell me about Zulrah."),
                DialogueOption("who", "Who are you all?"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("advice") {
            npc(ChatAnim.NEUTRAL, "I think you have misunderstood the nature of the sacrifice, human. Never mind, the mighty Zulrah will make the matter clear to you.")
        }
        label("about") {
            npc(ChatAnim.NEUTRAL, "Zulrah is the all-powerful snake god of the southern wastes. He rises from the swamp to show his divine majesty and to accept our homage.")
            npc(ChatAnim.NEUTRAL, "Long ago, our forebears came to this place, not realising that they were trespassing in Zulrah's domain. He arose from the swamp in wrath, and many were slain.")
            npc(ChatAnim.NEUTRAL, "But Zulrah, in his mercy, allowed some of those transgressors to live, sparing them the punishment they deserved, and allowing them the chance to repent.")
            npc(ChatAnim.NEUTRAL, "Then my mother, oldest and wisest of the tribe, dared to intercede with the mighty Zulrah on behalf of her people, and thus a sacred contract was declared.")
            npc(ChatAnim.NEUTRAL, "Zulrah granted us the right to dwell in his lands, and to eat of their bounty. None shall ever drive us out, for Zulrah protects us.")
            npc(ChatAnim.NEUTRAL, "All he asks in return is a periodic sacrifice at his sacred shrine. As long as the sacrifices continue, Zulrah will let us live peacefully in his lands.")
            npc(ChatAnim.NEUTRAL, "Willing volunteers are never hard to find, for their sacrifice buys peace for the tribe, and I grant their families extra rations of food.")
            options(
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("who", "Who are you all?"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("who") {
            npc(ChatAnim.NEUTRAL, "The southern wastes are a perilous place where travellers often become lost. Elves from the woodland villages, gnomes from the eastern caves, and many others.")
            npc(ChatAnim.NEUTRAL, "Some find their way here, like my forebears did. They eat of the sacred swamp eels that Zulrah sends, and become one with the tribe.")
            npc(ChatAnim.NEUTRAL, "Their original families and tribes shun them as unclean creatures once they have tasted of the sacred swamp eels, so they remain here to worship Zulrah.")
            options(
                DialogueOption("advice", "Have you any advice for surviving against Zulrah?"),
                DialogueOption("about", "Tell me about Zulrah."),
                DialogueOption("end", "I'm off."),
            )
        }
    }
}

/** Priestess Zul-Gwenwynig (Transcript:Priestess Zul-Gwenwynig). */
class PriestessDialogue : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(ZulAndra.PRIESTESS)
        exec { player, _ ->
            loadLabel(player, when {
                ZulAndra.visited(player) -> "returned"
                ZulAndra.offered(player) -> "offered"
                else -> "busy"
            })
        }
        label("busy") {
            npc(ChatAnim.NEUTRAL, "Leave me, human, I have a sacrifice to prepare. If you wish for information, go and see the High Priestess.")
        }
        label("offered") {
            player(ChatAnim.NEUTRAL, "The High Priestess said I could offer myself as a sacrifice to Zulrah.")
            npc(ChatAnim.NEUTRAL, "It is rare for a traveller to make such an offer! Very well, I shall explain the ritual to you...")
            npc(ChatAnim.NEUTRAL, "Once I have brought you to the shrine, I will leave you there as an offering to Zulrah. You cannot use the boat to return.")
            npc(ChatAnim.NEUTRAL, "You can use your magical powers to flee from Zulrah's grasp, though that would defeat the point of the sacrifice, and you'll have to try again.")
            npc(ChatAnim.NEUTRAL, "When Zulrah inevitably kills you, I may be able to retrieve your dropped possessions. If so, I will hold them here.")
            npc(ChatAnim.NEUTRAL, "Are you ready to face Zulrah?")
            options(
                DialogueOption("go", "Yes, let's go."),
                DialogueOption("end", "No, I've changed my mind."),
            )
        }
        label("go") {
            npc(ChatAnim.NEUTRAL, "I shall now transport you to Zulrah's shrine and offer your life on behalf of our tribe.")
            exec { player, _ -> ZulAndra.board(player) }
        }
        label("returned") {
            npc(ChatAnim.NEUTRAL, "You left the shrine. Did Zulrah reject your sacrifice?")
            options(
                DialogueOption("left", "I've been there, but I left.", optionIf = { p, _ -> !ZulAndra.killed(p) }),
                DialogueOption("killed", "I killed Zulrah.", optionIf = { p, _ -> ZulAndra.killed(p) }),
                DialogueOption("ritual", "Remind me how this ritual works."),
                DialogueOption("end", "I'm off."),
            )
        }
        label("left") {
            npc(ChatAnim.NEUTRAL, "Well, board the boat and let me take you there again quickly, before Zulrah becomes impatient!")
            goto("return")
        }
        label("killed") {
            npc(ChatAnim.NEUTRAL, "Is that what you think? Board the boat again, and I am sure you will find Zulrah has overcome whatever pitiful attacks you used against him.")
        }
        label("return") {
            options(
                DialogueOption("go_now", "Yes.", skipPlayer = true),
                DialogueOption("end", "No.", skipPlayer = true),
                title = "Return to Zulrah's shrine?",
            )
        }
        label("go_now") {
            exec { player, _ -> ZulAndra.board(player) }
        }
        label("ritual") {
            npc(ChatAnim.NEUTRAL, "Once I have brought you to the shrine, I will leave you there as an offering to Zulrah. You cannot use the boat to return.")
            npc(ChatAnim.NEUTRAL, "You can use your magical powers to flee from Zulrah's grasp, though that would defeat the point of the sacrifice, and you'll have to try again.")
            npc(ChatAnim.NEUTRAL, "When Zulrah inevitably kills you, I may be able to retrieve your dropped possessions. If so, I will hold them here.")
            npc(ChatAnim.NEUTRAL, "Now board the boat and prepare to be sacrificed.")
        }
    }
}

/** The sacrificial boat's Board: the priestess stops a player the High Priestess hasn't accepted; others confirm the crossing. */
class BoatDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (ZulAndra.offered(player)) "confirm" else "refuse") }
        label("refuse") {
            npc(ChatAnim.NEUTRAL, ZulAndra.PRIESTESS, "The sacrificial boat is not for you! Begone, and do not meddle in our sacred rites.")
            options(
                DialogueOption("want", "But I really want to ride the boat!"),
                DialogueOption("end", "I'm off."),
            )
        }
        label("want") {
            npc(ChatAnim.NEUTRAL, ZulAndra.PRIESTESS, "You display complete ignorance of our sacred rites. Perhaps the High Priestess will consent to enlighten you.")
        }
        label("confirm") {
            options(
                DialogueOption("go", "Yes.", skipPlayer = true),
                DialogueOption("end", "No.", skipPlayer = true),
                title = "Return to Zulrah's shrine?",
            )
        }
        label("go") {
            exec { player, _ -> ZulAndra.board(player) }
        }
    }
}

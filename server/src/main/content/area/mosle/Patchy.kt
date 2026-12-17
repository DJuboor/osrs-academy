package content.area.mosle

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Patchy, on Mos Le'Harmless: sews two things into one for 500 coins and takes them apart again for 600 (the 2009 wiki's
 * Patchy; the items' own examines say which patch is on which bandana). His words follow his OSRS transcript. His trade
 * window is a list of what the pack allows.
 */
object Patchy {
    const val SEW = 500
    const val UNPICK = 600

    class Seam(val a: Int, val b: Int, val into: Int)

    private const val RIGHT = 1025
    private const val LEFT = 13355
    private const val BOTH = 13353
    private const val PIRATE_HAT = 2651

    /** A hat, then the same hat with the right eye patched, the left and both. */
    private val PATCHED = listOf(
        listOf(7112, 8924, 13339, 13340), listOf(7124, 8925, 13341, 13342), listOf(7130, 8926, 13343, 13344), listOf(7136, 8927, 13345, 13346), // white, red, blue, brown
        listOf(13370, 13378, 13347, 13348), listOf(13372, 13376, 13349, 13350), listOf(13374, 13377, 13351, 13352), // grey, purple, orange
        listOf(PIRATE_HAT, 8928, 13357, 13354))

    /** What sews into what. Where a thing can be made two ways, the first is how it comes apart. */
    val SEAMS: List<Seam> = listOf(Seam(RIGHT, LEFT, BOTH)) +
        PATCHED.flatMap { (hat, right, left, both) -> listOf(Seam(hat, RIGHT, right), Seam(hat, LEFT, left), Seam(hat, BOTH, both), Seam(right, LEFT, both), Seam(left, RIGHT, both)) } +
        listOf(Seam(7537, 2997, 8929), Seam(2643, 2631, 11280), Seam(2635, 3057, 11282)) // crab claw and hook, black cavalier and highwayman mask, black beret and mime mask

    fun sewable(p: Player) = SEAMS.filter { inInventory(p, it.a) && inInventory(p, it.b) }.distinctBy { it.into }
    fun unpickable(p: Player) = SEAMS.distinctBy { it.into }.filter { inInventory(p, it.into) }

    fun sew(p: Player, s: Seam): Boolean = swap(p, SEW, listOf(s.a, s.b), listOf(s.into))
    fun unpick(p: Player, s: Seam): Boolean = swap(p, UNPICK, listOf(s.into), listOf(s.a, s.b))

    private fun swap(p: Player, price: Int, gives: List<Int>, takes: List<Int>): Boolean {
        if (!inInventory(p, Items.COINS_995, price)) { sendMessage(p, "You need $price coins for that."); return false }
        if (!gives.all { inInventory(p, it) }) return false
        if (freeSlots(p) + gives.size + (if (amountInInventory(p, Items.COINS_995) == price) 1 else 0) < takes.size) { sendMessage(p, "You don't have enough inventory space."); return false }
        removeItem(p, Item(Items.COINS_995, price))
        gives.forEach { removeItem(p, it) }
        takes.forEach { addItem(p, it) }
        return true
    }

    private fun what(id: Int) = getItemName(id).lowercase()

    /** Everything he can do with what is in the pack, four a page. */
    fun window(p: Player, page: Int = 0) {
        val jobs = sewable(p).map { "Sew: ${what(it.a)} and ${what(it.b)} ($SEW coins)" to { sew(p, it) } } +
            unpickable(p).map { "Take apart: ${what(it.into)} ($UNPICK coins)" to { unpick(p, it) } }
        if (jobs.isEmpty()) { sendMessage(p, "You have nothing with you that Patchy can sew together or take apart."); return }
        val shown = jobs.drop(page * 4).take(4)
        val names = shown.map { it.first } + if (jobs.size > 4) listOf("More...") else listOf("Nothing, thank you.")
        sendDialogueOptions(p, "What should Patchy do?", *names.toTypedArray())
        addDialogueAction(p) { _, button ->
            val i = button - 2
            when {
                i in shown.indices -> { closeDialogue(p); shown[i].second() }
                i == shown.size && jobs.size > 4 -> window(p, if ((page + 1) * 4 < jobs.size) page + 1 else 0)
                else -> closeDialogue(p)
            }
        }
    }
}

class PatchyListeners : InteractionListener {
    override fun defineListeners() {
        on(NPCs.PATCHY_4359, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, PatchyDialogue(), node as NPC); return@on true }
        on(NPCs.PATCHY_4359, IntType.NPC, "sew") { player, _ -> Patchy.window(player); return@on true }
    }
}

class PatchyDialogue : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(NPCs.PATCHY_4359)
        npc(ChatAnim.FRIENDLY, "Hello there! Can I sew ye somethin' tegether?")
        options(DialogueOption("mean", "What do you mean?"), DialogueOption("window", "Let me see what you can do."), DialogueOption("bye", "No, thank you."))

        label("mean") {
            npc("Well, I can sew eye patches onto pirate hats or pirate bandanas. Just pirate bandanas mind ye, I hate the feel of snakeskin.")
            npc("I can do crab claws with pirate hooks, highwayman masks with black cavaliers and mime masks with black berets.")
            npc("It'll cost ye 500 gold to have 'em put together, or 600 to have 'em separated again.")
            options(DialogueOption("scissors", "Why does it cost more to get them separated again?"), DialogueOption("window", "Let me see what you can do."), DialogueOption("bye", "No, thank you."))
        }
        label("scissors") {
            npc("Wear and tear on scissors. So, do ye have anything ye wants doin?")
            options(DialogueOption("window", "Let me see what you can do."), DialogueOption("bye", "No, thank you."))
        }
        label("window") {
            exec { player, _ -> Patchy.window(player) }
        }
        label("bye") {
            npc("Fair enough. See you around!")
        }
    }
}

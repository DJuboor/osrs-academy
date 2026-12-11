package content.area.morulrek

import content.minigame.inferno.Inferno
import core.api.getAttribute
import core.api.inEquipmentOrInventory
import core.api.inInventory
import core.api.openBankAccount
import core.api.openDepositBox
import core.api.openGrandExchangeCollectionBox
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
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * OSRS's Mor Ul Rek, the TzHaar's inner city (content in cache squares 9807 and 10063, and the south of 9808 and
 * 10064, ported by server/tools/cache Inferno.kt): its hot vent doors (a fire or infernal cape shown once to pass), its bank
 * (TzHaar-Ket-Yil, the bank chest and deposit box), TzHaar-Hur-Rin's and TzHaar-Hur-Zal's shops (shops.json), and
 * TzHaar-Ket-Keh, who guards the Inferno: a fire cape given to him once lets the player jump in, and an infernal cape
 * given to him is a 1 in 100 chance at Jal-Nib-Rek (OSRS wiki, TzHaar-Ket-Keh). His lines are ours; the wiki keeps no
 * transcript of them.
 */
object MorUlRek {
    fun hasCape(player: Player) = inEquipmentOrInventory(player, Inferno.FIRE_CAPE) || inEquipmentOrInventory(player, Inferno.INFERNAL_CAPE)

    /** A cape shown at a vent door once: the doors pass that player from then on. Asked for at every pass, a player who
     *  gave Ket-Keh their only fire cape stood locked inside the city. */
    const val SHOWN = "/save:academy:morulrek:shown"
    /** Where Jump-in is made from: the mouth is a pool with no tile to stand on beside it, so the engine's walk to the
     *  loc itself ends in "I can't reach that." from everywhere. */
    val LEDGE: Location = Location.create(2496, 5119, 0)

    /** Through a hot vent door: to the tile on its far side from the player. */
    fun passVent(player: Player, door: Location) {
        if (hasCape(player)) setAttribute(player, SHOWN, true)
        if (!getAttribute(player, SHOWN, false)) {
            sendMessage(player, "The heat coming from the vent is too much to bear without a fire cape.")
            return
        }
        val dx = Integer.signum(door.x - player.location.x)
        val dy = if (dx != 0) 0 else Integer.signum(door.y - player.location.y)
        teleport(player, door.transform(dx, dy, 0))
    }

    fun jumpIn(player: Player) {
        if (!Inferno.sacrificed(player)) {
            sendMessage(player, "TzHaar-Ket-Keh will not let you in until you have offered him a fire cape.")
            return
        }
        if (platform.live.Update.refuse(player, "Inferno runs")) return
        Inferno.enter(player)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(Inferno.KET_KEH, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, KetKehDialogue(), node as NPC); true }
            on(Inferno.KET_KEH, IntType.NPC, "exchange") { player, node -> DialogueLabeller.open(player, KetKehDialogue("exchange"), node as NPC); true }
            on(Inferno.KET_YIL, IntType.NPC, "bank") { player, _ -> openBankAccount(player); true }
            on(Inferno.VENT_DOOR, IntType.SCENERY, "pass") { player, node -> passVent(player, node.location); true }
            setDest(IntType.SCENERY, intArrayOf(Inferno.MOUTH), "jump-in") { _, _ -> LEDGE }
            on(Inferno.MOUTH, IntType.SCENERY, "jump-in") { player, _ -> jumpIn(player); true }
            on(Inferno.BANK_CHEST, IntType.SCENERY, "use") { player, _ -> openBankAccount(player); true }
            on(Inferno.BANK_CHEST, IntType.SCENERY, "collect") { player, _ -> openGrandExchangeCollectionBox(player); true }
            on(Inferno.DEPOSIT_BOX, IntType.SCENERY, "deposit") { player, _ -> openDepositBox(player); true }
            on(Inferno.EXIT, IntType.SCENERY, "exit") { player, _ -> DialogueLabeller.open(player, ExitDialogue(), NPC(Inferno.KET_KEH)); true }
            on(Inferno.EXIT, IntType.SCENERY, "quick-exit") { player, _ -> Inferno.run(player)?.quit(); true }
        }
    }
}

/** TzHaar-Ket-Keh: the fire cape's sacrifice, the infernal cape's exchange. */
class KetKehDialogue(private val start: String = "talk") : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(Inferno.KET_KEH)
        exec { player, _ -> loadLabel(player, if (start == "exchange") "exchange" else if (Inferno.sacrificed(player)) "open" else "closed") }

        label("closed") {
            npc(ChatAnim.NEUTRAL, "JalYt. You stand before the Inferno, prison of TzKal-Zuk. None enter it without first proving themselves.")
            npc(ChatAnim.NEUTRAL, "Give me a fire cape, won in the Fight Cave, and the Inferno is open to you.")
            options(
                DialogueOption("give", "Here, take my fire cape.", optionIf = { p, _ -> inInventory(p, Inferno.FIRE_CAPE) }),
                DialogueOption("nocape", "I'll come back with a fire cape.", optionIf = { p, _ -> !inInventory(p, Inferno.FIRE_CAPE) }),
                DialogueOption("end", "Not now."),
            )
        }
        label("give") {
            exec { player, _ ->
                if (removeItem(player, Item(Inferno.FIRE_CAPE))) setAttribute(player, Inferno.SACRIFICED, true)
                else loadLabel(player, "nocape")
            }
            npc(ChatAnim.NEUTRAL, "The sacrifice is accepted. Jump into the Inferno when you are ready, JalYt. Few come back.")
        }
        label("nocape") {
            npc(ChatAnim.NEUTRAL, "Then go to the Fight Cave, JalYt, and come back when you have won your cape.")
        }
        label("open") {
            npc(ChatAnim.NEUTRAL, "The Inferno is open to you, JalYt. Jump in when you are ready.")
            options(
                DialogueOption("exchange", "Will you take my infernal cape?", optionIf = { p, _ -> inInventory(p, Inferno.INFERNAL_CAPE) }),
                DialogueOption("end", "I'll be going."),
            )
        }
        label("exchange") {
            exec { player, _ -> if (!inInventory(player, Inferno.INFERNAL_CAPE)) loadLabel(player, "nothing") }
            npc(ChatAnim.NEUTRAL, "You would give back the cape of TzKal-Zuk? Give it to me and you may yet find something of the Inferno to follow you.")
            options(
                DialogueOption("swap", "Take it."),
                DialogueOption("end", "No, I'll keep it."),
            )
        }
        label("swap") {
            exec { player, _ ->
                if (!removeItem(player, Item(Inferno.INFERNAL_CAPE))) { loadLabel(player, "nothing"); return@exec }
                if (!Inferno.rollPet(player)) sendMessage(player, "TzHaar-Ket-Keh takes the cape. Nothing comes of it this time.")
            }
        }
        label("nothing") {
            npc(ChatAnim.NEUTRAL, "You have no infernal cape, JalYt.")
        }
        label("end") {}
    }
}

/** The cave exit's warning: leaving ends the run. */
class ExitDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.NEUTRAL, Inferno.KET_KEH, "Leave, and you will have to start the Inferno again from the beginning.")
        options(
            DialogueOption("leave", "Leave."),
            DialogueOption("stay", "Stay."),
        )
        label("leave") { exec { player, _ -> Inferno.run(player)?.quit() } }
        label("stay") {}
    }
}

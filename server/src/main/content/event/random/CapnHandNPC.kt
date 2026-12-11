package content.event.random

import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.system.timer.impl.AntiMacro
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Lost Pirate, Cap'n Hand (2005-2009): he takes the player for one of his shipmates. Talked to, he hands over a
 * share of the loot; ignored, he shoots at them with his crossbow (3s and 4s).
 */
class CapnHandNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.CAPN_HAND_2539) {
    private var attackDelay = 0
    private lateinit var phrases: Array<String>

    override fun init() {
        super.init()
        phrases = arrayOf(
            "Ahoy there, ${player.username}!",
            "Arrr, is that ye, ${player.username}?",
            "Shiver me timbers, it's ${player.username}!",
            "Avast, ${player.username}! Don't ye know yer old cap'n?",
            "Mutiny! Ye'll walk the plank for this, ${player.username}!"
        )
    }

    override fun tick() {
        sayLine(this, phrases, true, true)
        if (ticksLeft <= 10) {
            ticksLeft = 10
            if (attackDelay <= getWorldTicks()) this.attack(player)
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        attackDelay = getWorldTicks() + 10
        this.pulseManager.clear()
        openDialogue(player, CapnHandDialogue(), this.asNpc())
    }

    override fun onTimeUp() {
        if (attackDelay <= getWorldTicks()) this.attack(player)
    }

    companion object {
        /** The 2009 Lost Pirate list: spinach roll, kebab, uncut gems, cosmic talisman, 20-640 coins, a half key. */
        val LOOT: WeightBasedTable = WeightBasedTable.create(
            WeightedItem(Items.SPINACH_ROLL_1969, 1, 1, 1.5),
            WeightedItem(Items.KEBAB_1971, 1, 1, 1.7),
            WeightedItem(Items.UNCUT_SAPPHIRE_1623, 1, 1, 3.4),
            WeightedItem(Items.UNCUT_EMERALD_1621, 1, 1, 1.7),
            WeightedItem(Items.UNCUT_RUBY_1619, 1, 1, 0.86),
            WeightedItem(Items.UNCUT_DIAMOND_1617, 1, 1, 0.22),
            WeightedItem(Items.COSMIC_TALISMAN_1454, 1, 1, 0.43),
            WeightedItem(Items.COINS_995, 20, 20, 1.1),
            WeightedItem(Items.COINS_995, 40, 40, 1.1),
            WeightedItem(Items.COINS_995, 80, 80, 1.1),
            WeightedItem(Items.COINS_995, 160, 160, 1.1),
            WeightedItem(Items.COINS_995, 320, 320, 1.1),
            WeightedItem(Items.COINS_995, 640, 640, 1.1),
            WeightedItem(Items.TOOTH_HALF_OF_A_KEY_985, 1, 1, 0.1),
            WeightedItem(Items.LOOP_HALF_OF_A_KEY_987, 1, 1, 0.1)
        )
    }
}

class CapnHandDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.HAPPY, "Arrr, there ye be, ${player!!.username}! Ye've been ashore too long, matey. Here, I kept yer share of the plunder.").also { stage++ }
            1 -> {
                AntiMacro.rollEventLoot(player!!).forEach { addItemOrDrop(player!!, it.id, it.amount) }
                AntiMacro.terminateEventNpc(player!!)
                end()
            }
        }
    }
}

/** His crossbow hits for 3s and 4s (Lost Pirate, 2009 wiki). */
class CapnHandBehavior : NPCBehavior(NPCs.CAPN_HAND_2539) {
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        state.estimatedHit = RandomFunction.random(0, 5)
    }
}

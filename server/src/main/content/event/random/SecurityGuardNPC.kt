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
 * The Security Guard (2007-2009): hands out a security book (not a second one), a small reward, and a word for the
 * Stronghold of Security. He can be fought: 250 hitpoints, high Defence, max hit 2, immune to poison, a quarter of
 * the usual xp; if the player teleports away he says they got away.
 */
class SecurityGuardNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.SECURITY_GUARD_4375) {
    private val phrases by lazy { arrayOf(
        "Excuse me, ${player.username}!",
        "${player.username}, do you have a moment?",
        "Security check, ${player.username}!",
        "I have something for you, ${player.username}."
    ) }

    override fun tick() {
        sayLine(this, phrases, true, false)
        if (initialized && !finalized && (!player.isActive || !player.location.withinDistance(location, 10))) {
            sendChat(if (player.isMale) "He got away!" else "She got away!")
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        pulseManager.clear()
        openDialogue(player, SecurityGuardDialogue(), this.asNpc())
    }

    companion object {
        /** 2009 list: 20-640 coins, uncut gems, half key, cosmic talisman, spinach roll, kebab, or nothing. */
        val LOOT: WeightBasedTable = WeightBasedTable.create(
            WeightedItem(Items.COINS_995, 20, 20, 1.1),
            WeightedItem(Items.COINS_995, 40, 40, 1.1),
            WeightedItem(Items.COINS_995, 80, 80, 1.1),
            WeightedItem(Items.COINS_995, 160, 160, 1.1),
            WeightedItem(Items.COINS_995, 320, 320, 1.1),
            WeightedItem(Items.COINS_995, 640, 640, 1.1),
            WeightedItem(Items.UNCUT_SAPPHIRE_1623, 1, 1, 3.4),
            WeightedItem(Items.UNCUT_EMERALD_1621, 1, 1, 1.7),
            WeightedItem(Items.UNCUT_RUBY_1619, 1, 1, 0.86),
            WeightedItem(Items.UNCUT_DIAMOND_1617, 1, 1, 0.22),
            WeightedItem(Items.TOOTH_HALF_OF_A_KEY_985, 1, 1, 0.1),
            WeightedItem(Items.LOOP_HALF_OF_A_KEY_987, 1, 1, 0.1),
            WeightedItem(Items.COSMIC_TALISMAN_1454, 1, 1, 0.43),
            WeightedItem(Items.SPINACH_ROLL_1969, 1, 1, 1.5),
            WeightedItem(Items.KEBAB_1971, 1, 1, 1.7),
            WeightedItem(0, 1, 1, 1.0) // nothing (filtered out when handed over)
        )
    }
}

/** RuneScape wiki transcript (random event): "Hiya. I'm giving out free books..." */
class SecurityGuardDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val hasBook = inInventory(p, Items.SECURITY_BOOK_9003)
        when (stage) {
            0 -> npcl(FacialExpression.HAPPY, "Hiya. I'm giving out free books that teach you how to keep your account secure.").also { stage = if (hasBook) 10 else 1 }
            1 -> {
                addItemOrDrop(p, Items.SECURITY_BOOK_9003)
                sendItemDialogue(p, Items.SECURITY_BOOK_9003, "The Security Guard hands you a book about security.")
                stage = 2
            }
            2 -> playerl(FacialExpression.HAPPY, "Oh? Thanks.").also { stage = 3 }
            3 -> npcl(FacialExpression.HAPPY, "You're welcome. If you want to learn more, visit the Stronghold of Security under Barbarian Village.").also { stage = 20 }
            10 -> playerl(FacialExpression.NEUTRAL, "Got one already, thanks.").also { stage = 11 }
            11 -> npcl(FacialExpression.HAPPY, "Okay. Have a nice day.").also { stage = 20 }
            20 -> {
                AntiMacro.rollEventLoot(p).filter { it.id > 0 }.forEach { addItemOrDrop(p, it.id, it.amount) }
                AntiMacro.terminateEventNpc(p)
                end()
            }
        }
    }
}

/** Max hit 2; a quarter of an xp point per damage (2009 wiki). */
class SecurityGuardBehavior : NPCBehavior(NPCs.SECURITY_GUARD_4375) {
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        state.estimatedHit = RandomFunction.random(0, 3)
    }

    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = super.getXpMultiplier(self, attacker) / 16.0
}

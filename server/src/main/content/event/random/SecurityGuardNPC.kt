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
 * The Security Guard (2006-2014): hands out a security book (not a second one), a small reward, and a word for the
 * Stronghold of Security. He calls the player five times, 20 ticks apart, and attacks 20 ticks after the last call; a
 * word with him calls him off. He can be fought from the start, as in 2009 (his first option is Attack): 250 hitpoints,
 * high Defence, max hit 2, immune to poison, a quarter of the usual xp. His lines are the OSRS wiki's transcript's.
 */
class SecurityGuardNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.SECURITY_GUARD_4375) {
    /** Ticks he has gone unanswered. */
    private var ignored = 0

    override fun tick() {
        if (initialized && !finalized) when {
            !player.isActive -> sendChat("Drat!")
            !player.location.withinDistance(location, 10) -> sendChat(if (player.isMale) "He got away!" else "She got away!")
            !properties.combatPulse.isAttacking -> call()
        }
        super.tick()
    }

    private fun call() {
        if (ignored >= CALL_TICKS * CALLS.size) return attack(player)
        if (ignored % CALL_TICKS == 0) sendChat(CALLS[ignored / CALL_TICKS].replace("@name", player.username))
        ignored++
    }

    override fun talkTo(npc: NPC) {
        ignored = 1 // answered: a player who walks off mid-talk is called again, from the second call on
        properties.combatPulse.stop()
        player.properties.combatPulse.stop()
        pulseManager.clear()
        openDialogue(player, SecurityGuardDialogue(), this.asNpc())
    }

    companion object {
        const val CALL_TICKS = 20
        val CALLS = listOf("Stop right there @name!", "@name, I'm talking to you!", "Are you there @name?!",
            "Don't ignore me, @name!", "Right, that does it @name!")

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

/** OSRS wiki transcript (random event), for a player with recovery questions set: there are none to set here. */
class SecurityGuardDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> {
                val gift = if (inInventory(p, Items.SECURITY_BOOK_9003)) "this small gift" else "this small gift and book"
                npcl(FacialExpression.NEUTRAL, "My records show you have your recovery questions set. Here, take $gift and explore the Stronghold of Security. There's some great rewards to be had there!")
                stage = 1
            }
            1 -> {
                if (!inInventory(p, Items.SECURITY_BOOK_9003)) addItemOrDrop(p, Items.SECURITY_BOOK_9003)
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

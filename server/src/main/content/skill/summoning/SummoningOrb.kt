package content.skill.summoning

import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import content.skill.summoning.Pet
import core.api.LoginListener
import core.api.getVarp
import core.api.sendMessage
import core.api.setVarp
import core.game.component.Component
import core.game.dialogue.DialogueFile
import core.game.interaction.InterfaceListener
import core.game.interaction.InterfaceListeners
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Components

/**
 * 2009's summoning orb on 530's (747), which has no options: the academy client (the client's AcademySummoningOrb) gives the orb
 * its options from [VARP_STATE] and makes [VARP_LEFT_CLICK]'s the left click, as "Select left-click option" did after
 * 18 August 2009.
 *
 * The orb's frame (747:1) carries Follower Details, Call Follower, Dismiss, Take BoB, Renew Familiar, Select left-click
 * option and, while the owner is fighting, Attack (the familiar joins on the owner's target); with a combat familiar
 * and no fight, Attack is the frame's target verb instead (747:1 on an NPC or player). The orb's layer (747:0) carries
 * the familiar's special as the Summoning tab's button does: a special with no target casts at once (op 1), a
 * targeted one is a target verb ("Cast" on the NPC, player, item or object; [castOn]) or, on a combat target while
 * the owner is fighting, op 2 casts it on the owner's opponent.
 */
object SummoningOrb {
    /** [HANDLED] | [FOLLOWER] | [FAMILIAR] | [COMBAT] | [BOB] | [FIGHTING]. */
    const val VARP_STATE = 3498
    /** The left click: an index into [Choice]. Saved. */
    const val VARP_LEFT_CLICK = 3499
    const val HANDLED = 1 // this world handles the orb; a client adds its options only then
    const val FOLLOWER = 2 // a familiar or a pet
    const val FAMILIAR = 4 // a familiar (not a pet): its special, Renew
    const val COMBAT = 8 // a familiar that can fight: Attack
    const val BOB = 16 // a beast of burden: Take BoB
    const val FIGHTING = 32 // the owner has an opponent the familiar can join on

    const val LAYER = 0
    const val FRAME = 1
    private val OPCODES = intArrayOf(155, 196, 124, 199, 234, 168, 166, 64, 53, 9)

    /** The frame's ops, in slot order (the client's AcademySummoningOrb.FRAME_OPS). */
    enum class FrameOp { DETAILS, CALL, DISMISS, TAKE_BOB, RENEW, SELECT, ATTACK }

    /** What the left click can be, in the client's order (AcademySummoningOrb.CHOICES). */
    enum class Choice(val label: String) {
        DETAILS("Follower Details"), CAST("Cast"), ATTACK("Attack"), CALL("Call Follower"),
        DISMISS("Dismiss"), TAKE_BOB("Take BoB"), RENEW("Renew Familiar")
    }

    /** Sends the orb's state when it has changed; every familiar tick, at login, summon and dismissal. */
    @JvmStatic
    fun sync(player: Player) {
        val f = player.familiarManager.familiar
        var state = HANDLED
        if (f != null) {
            state = state or FOLLOWER
            if (f !is Pet) {
                state = state or FAMILIAR
                if (f.isCombatFamiliar && !f.isBurdenBeast && !f.isPeacefulFamiliar) state = state or COMBAT
                if (f.isBurdenBeast) state = state or BOB
                if (opponent(player, f) != null) state = state or FIGHTING
            }
        }
        if (getVarp(player, VARP_STATE) != state) setVarp(player, VARP_STATE, state)
    }

    /** The owner's opponent while fighting, as the familiar's own auto-attack picks it (Familiar.handleTickActions). */
    fun opponent(player: Player, f: Familiar): Entity? {
        val combat = player.properties.combatPulse
        if (!combat.isAttacking && !player.inCombat()) return null
        val victim = combat.getVictim() ?: player.getAttribute<Entity>("combat-attacker", null) ?: return null
        return if (victim != f && victim.isActive && !victim.isInvisible) victim else null
    }

    fun frame(player: Player, opcode: Int) {
        val op = FrameOp.values().getOrNull(OPCODES.indexOf(opcode)) ?: return
        when (op) {
            FrameOp.DETAILS -> details(player)
            FrameOp.CALL -> tab(player, 155, 51)
            FrameOp.DISMISS -> tab(player, 155, 53)
            FrameOp.TAKE_BOB -> tab(player, 155, 67)
            FrameOp.RENEW -> renew(player)
            FrameOp.SELECT -> player.dialogueInterpreter.open(SelectLeftClick())
            FrameOp.ATTACK -> {
                val f = familiar(player) ?: return
                val target = opponent(player, f) ?: return sendMessage(player, "You're not fighting anything.")
                attack(player, target)
            }
        }
    }

    /** The layer's ops: 1 casts a special that takes no target, 2 casts a combat special on the owner's opponent. */
    fun layer(player: Player, opcode: Int) {
        val f = familiar(player) ?: return
        when (opcode) {
            OPCODES[0] -> f.executeSpecialMove(FamiliarSpecial(player))
            OPCODES[1] -> {
                val target = opponent(player, f) ?: return sendMessage(player, "You're not fighting anything.")
                f.executeSpecialMove(FamiliarSpecial(target, Components.TOPSTAT_LORE_747, LAYER, null))
            }
        }
    }

    /** A target chosen with the orb: the special (the layer's Cast) or Attack (the frame's). */
    @JvmStatic
    fun castOn(player: Player, child: Int, target: Node) {
        val f = familiar(player) ?: return
        when (child) {
            LAYER -> f.executeSpecialMove(FamiliarSpecial(target, Components.TOPSTAT_LORE_747, child, target as? Item))
            FRAME -> if (target is Entity) attack(player, target)
        }
    }

    private fun attack(player: Player, target: Entity) {
        val f = familiar(player) ?: return
        if (!f.isCombatFamiliar || f.isBurdenBeast || f.isPeacefulFamiliar) return sendMessage(player, "Your familiar can't fight.")
        if (f.isInvisible) return sendMessage(player, "Your familiar is too far away!")
        if (!f.canAttack(target, true)) return
        f.properties.combatPulse.attack(target)
    }

    private fun details(player: Player) {
        if (!player.familiarManager.hasFamiliar()) return sendMessage(player, "You don't have a follower.")
        player.interfaceManager.setViewedTab(7) // the Summoning tab (662)
    }

    /** The Summoning tab's own button, so the orb and the tab say and do the same. */
    private fun tab(player: Player, opcode: Int, button: Int) {
        InterfaceListeners.run(player, Component(Components.LORE_STATS_SIDE_662), opcode, button, -1, -1)
    }

    /** Renew Familiar: another of its pouch restores the timer, at any time (2009's 2.5-minute limit lifted). */
    private fun renew(player: Player) {
        val f = familiar(player) ?: return
        val pouch = Item(f.getPouchId())
        if (!player.inventory.containsItem(pouch)) return sendMessage(player, "You need a ${pouch.name.lowercase()} to renew your familiar.")
        player.familiarManager.summon(pouch, false)
    }

    private fun familiar(player: Player): Familiar? {
        val f = player.familiarManager.familiar
        if (f == null || f is Pet) {
            sendMessage(player, if (f == null) "You don't have a follower." else "Your pet can't do that.")
            return null
        }
        return f
    }

    /** "Select left-click option": the choices over two pages, as 530's dialogue options hold five. */
    class SelectLeftClick : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val all = Choice.values()
            when (stage) {
                0 -> {
                    interpreter!!.sendOptions("Select left-click option", *all.take(4).map { it.label }.toTypedArray(), "More...")
                    stage = 1
                }
                1 -> if (buttonID == 5) {
                    interpreter!!.sendOptions("Select left-click option", *all.drop(4).map { it.label }.toTypedArray(), "Back")
                    stage = 2
                } else choose(all[buttonID - 1])
                2 -> if (buttonID == all.size - 4 + 1) {
                    stage = 0
                    handle(componentID, buttonID)
                } else choose(all[4 + buttonID - 1])
            }
        }

        private fun choose(choice: Choice) {
            end()
            setVarp(player!!, VARP_LEFT_CLICK, choice.ordinal, true)
            sendMessage(player!!, "Your summoning orb's left-click option is now ${choice.label}.")
        }
    }
}

class SummoningOrbListeners : InterfaceListener, LoginListener {
    override fun defineInterfaceListeners() {
        on(Components.TOPSTAT_LORE_747, SummoningOrb.FRAME) { player, _, opcode, _, _, _ ->
            SummoningOrb.frame(player, opcode)
            true
        }
        on(Components.TOPSTAT_LORE_747, SummoningOrb.LAYER) { player, _, opcode, _, _, _ ->
            SummoningOrb.layer(player, opcode)
            true
        }
    }

    override fun login(player: Player) {
        setVarp(player, SummoningOrb.VARP_LEFT_CLICK, getVarp(player, SummoningOrb.VARP_LEFT_CLICK), true)
        setVarp(player, SummoningOrb.VARP_STATE, 0)
        SummoningOrb.sync(player)
    }
}

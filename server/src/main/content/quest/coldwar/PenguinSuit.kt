package content.quest.coldwar

import content.quest.coldwar.ColdWarIds as Ids
import core.api.*
import core.game.component.Component
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.map.Location
import org.rs09.consts.Components

/**
 * The clockwork penguin suit: Larry shrinks the player into it, the emote tab becomes the penguin emote tab, and
 * the spell holds only near Larry, except on the iceberg, whose ice magnifies it. The suit item is held by the
 * spell while it is worn and comes back when Larry lets the player out (or the spell breaks).
 */
object PenguinSuit {

    fun isPenguin(player: Player) = getAttribute(player, ColdWar.ATTR_PENGUIN, false)

    /** The iceberg, its outpost and the agility course: the ice magnifies the spell. */
    fun onIce(loc: Location): Boolean {
        val r = loc.regionId
        return r == 10558 || r == 10559 || r == 10658 || r == 10659
    }

    /** In the outpost under the avalanche or on its agility course: leaving the suit puts the player by Larry. */
    fun inOutpost(loc: Location): Boolean = loc.regionId == 10658 || loc.regionId == 10659 || loc.regionId == 10559

    /** Why Larry can't put the player in the suit, or null if he can (the transcript's three refusals). */
    fun refusal(player: Player): String? = when {
        !inInventory(player, Ids.CLOCKWORK_SUIT) -> "You don't seem to have the suit with you."
        player.equipment.get(3) != null || player.equipment.get(5) != null -> "You will need your hands free to operate the suit."
        player.equipment.get(1) != null -> "You can't wear a cape inside the suit, it might get caught."
        else -> null
    }

    fun suitUp(player: Player) {
        if (isPenguin(player) || !removeItem(player, Item(Ids.CLOCKWORK_SUIT))) return
        lock(player, 3)
        visualize(player, Ids.ANIM_HUMAN_INTO_SUIT, Ids.GFX_TRANSMOG)
        setAttribute(player, ColdWar.ATTR_PENGUIN, true)
        queueScript(player, 2) { _ ->
            transform(player)
            animate(player, Ids.ANIM_PENGUIN_APPEARS)
            sendMessage(player, "You shrink and Larry puts you in the penguin suit.")
            return@queueScript stopExecuting(player)
        }
    }

    /** Puts the transformation and the emote tab back on a player the spell holds (after login or a cutscene). */
    fun transform(player: Player) {
        player.appearance.transformNPC(Ids.PENGUIN_CUTSCENE)
        setVarbit(player, Ids.VARBIT_TRANSMOG, 1)
        player.interfaceManager.openTab(12, Component(Components.PENG_EMOTE_223))
        watch(player)
    }

    /**
     * Out of the suit. The suit comes back unless [keepSuit] is false (Pescaling Pax takes it); [message] is the
     * line the player sees.
     */
    fun suitDown(player: Player, message: String? = "The spell wears off as you climb out of the suit, growing back to normal size.", keepSuit: Boolean = true) {
        if (!isPenguin(player)) return
        removeAttribute(player, ColdWar.ATTR_PENGUIN)
        removeAttribute(player, Greeting.ATTR_TARGET)
        player.appearance.transformNPC(-1)
        setVarbit(player, Ids.VARBIT_TRANSMOG, 0)
        player.interfaceManager.openTab(12, Component(Components.EMOTES_464))
        visualize(player, Ids.ANIM_HUMAN_OUT_OF_SUIT, Ids.GFX_DETRANSMOG)
        if (keepSuit) addItemOrDrop(player, Ids.CLOCKWORK_SUIT)
        if (message != null) sendMessage(player, message)
    }

    /** Out of the suit inside the outpost or on its course: the spell drops the player beside Larry on the iceberg. */
    fun leaveOutpost(player: Player) {
        suitDown(player)
        teleport(player, Ids.LARRY_ICE_SPAWN.transform(-1, 0, 0))
    }

    /** Larry casts the spell constantly: away from him and off the ice, it breaks. */
    private fun watch(player: Player) {
        if (getAttribute(player, ATTR_WATCHING, false)) return
        setAttribute(player, ATTR_WATCHING, true)
        submitIndividualPulse(player, object : Pulse(3) {
            override fun pulse(): Boolean {
                if (!isPenguin(player) || !player.isActive) {
                    removeAttribute(player, ATTR_WATCHING)
                    return true
                }
                if (player.getCutscene() != null || onIce(player.location)) return false
                val larry = findLocalNPCs(player, intArrayOf(Ids.LARRY_ZOO, Ids.LARRY_LUMBRIDGE), SPELL_RANGE)
                    .any { it.getShownNPC(player).id == Ids.LARRY_ZOO }
                if (!larry) {
                    suitDown(player, "You move too far away from Larry and the spell breaks. You grow back to normal size.")
                    removeAttribute(player, ATTR_WATCHING)
                    return true
                }
                return false
            }
        })
    }

    /** A penguin can't wear, wield or fight; returns true and says so if the player is one. */
    fun blocked(player: Player, message: String = "You can't do that while you're in the penguin suit."): Boolean {
        if (!isPenguin(player)) return false
        sendMessage(player, message)
        return true
    }

    private const val ATTR_WATCHING = "coldwar:spell-watch"
    const val SPELL_RANGE = 16
}

/**
 * The secret greeting: three penguin emotes, in the order the two penguins on the iceberg used them. A penguin who
 * wants the greeting is the target; each right emote moves it on, a wrong one ends it.
 */
object Greeting {
    const val ATTR_TARGET = "coldwar:greet-target"
    const val ATTR_STEP = "coldwar:greet-step"

    fun begin(player: Player, npc: NPC) {
        setAttribute(player, ATTR_TARGET, npc)
        setAttribute(player, ATTR_STEP, 0)
        ColdWar.ensureEmotes(player)
    }

    /**
     * The greeting still to make, for quest_helper: the penguin emote tab's buttons in order, from the step the
     * player has reached with the penguin they are greeting.
     */
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        val code = ColdWar.emotes(player)
        if (code.isEmpty()) return null
        val from = if (getAttribute<NPC?>(player, ATTR_TARGET, null) != null) getAttribute(player, ATTR_STEP, 0) else 0
        return code.drop(from).map { linkedMapOf<String, Any>("interface" to Components.PENG_EMOTE_223, "component" to it, "option" to Ids.EMOTE_NAMES[it]) }
    }

    /** An emote button on the penguin emote tab. */
    fun emote(player: Player, button: Int) {
        if (button !in 1..8 || !PenguinSuit.isPenguin(player)) return
        animate(player, Ids.EMOTE_ANIMS[button])
        val npc = getAttribute<NPC?>(player, ATTR_TARGET, null) ?: return
        if (!npc.isActive || !npc.location.withinDistance(player.location, 8)) {
            removeAttribute(player, ATTR_TARGET)
            return
        }
        val code = ColdWar.ensureEmotes(player)
        val step = getAttribute(player, ATTR_STEP, 0)
        if (code[step] != button) {
            removeAttribute(player, ATTR_TARGET)
            removeAttribute(player, ATTR_STEP)
            ColdWarDialogues.greetingFailed(player, npc)
            sendMessage(player, "That is not the right greeting.")
            return
        }
        when (step + 1) {
            1 -> sendPlayerDialogue(player, "*Whew, that was right. Two more moves to do. If I get those right, he should speak to me.*")
            2 -> sendPlayerDialogue(player, "*I just need to do one more move and I'll have gotten the greeting right.*")
            else -> {
                removeAttribute(player, ATTR_TARGET)
                removeAttribute(player, ATTR_STEP)
                ColdWarDialogues.greeted(player, npc)
                return
            }
        }
        setAttribute(player, ATTR_STEP, step + 1)
    }
}

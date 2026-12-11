package content.quest.thefremennikisles

import core.api.*
import core.game.activity.Cutscene
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import core.game.system.task.Pulse

/**
 * The jester's performance in the Burgher's hall (Neitiznot, map square 9275, played in a copy of it). The Burgher calls
 * out what to do and the jester controls (interface 506) do it; one wrong move or a moment's dithering ends the show
 * ("Useless fool!"). Between the Burgher's calls his advisors talk over their plans (the lines Slug asks about) and the
 * honour guards mutter. The show lasts as long as the advisors' conversation: ten calls.
 */
class JesterShow(player: Player, private val second: Boolean, private val intro: List<N>) : Cutscene(player) {
    companion object {
        const val CONTROLS = 506
        const val ATTR_SHOW = "fremisles:show"
        private const val WINDOW = 8   // ticks to answer a call

        /** A call of the Burgher's (L655), the control that answers it (506's child), and its animation and sound. */
        class Act(val call: String, val child: Int, val anim: Int, val sound: Int, val gfx: Int = -1)
        /** The Burgher's calls are the transcript's (Talk, Dance, Juggle, Skip, Pie, Jig, in its order). */
        val ACTS = IslesScript.L655().filterIsInstance<O>().map { it.text }.zip(listOf(
            intArrayOf(5, 5762, 3400, -1), intArrayOf(9, 866, 3390, -1), intArrayOf(12, 5759, 3398, 1020),
            intArrayOf(15, 5761, 3399, -1), intArrayOf(18, 5763, 3401, -1), intArrayOf(21, 5760, 3396, -1),
        )) { call, a -> Act(call, a[0], a[1], a[2], a[3]) }
        val BOW = Act("", 24, 858, 3392)

        fun start(player: Player, second: Boolean, intro: List<N>) {
            if (player.familiarManager.hasFamiliar()) {
                sendMessage(player, "You must put away your follower before you can perform for the Burgher.")
                return
            }
            JesterShow(player, second, intro).start()
        }

        fun current(player: Player): JesterShow? = getAttribute<JesterShow?>(player, ATTR_SHOW, null)

        /** The control the Burgher is waiting for, for the quest helper to show (null when nothing is called for). */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            val act = current(player)?.waiting ?: return null
            return listOf(linkedMapOf("interface" to CONTROLS, "component" to act.child, "option" to act.call.substringBefore(",").ifEmpty { "Bow" }))
        }
    }

    private fun x(x: Int) = x - 2304
    private fun y(y: Int) = y - 3776
    private var burgher: NPC? = null
    var waiting: Act? = null
    private var last: Act? = null
    private var calls = 0
    private var deadline = 0
    private var over = false
    private val plans: List<N> = if (second) IslesScript.L1704() else IslesScript.L676()
    // the second show's calls, mutters and thanks are the transcript's "the same as above"
    private val callLines: List<O> = IslesLines.above(if (second) IslesScript.L1698() else IslesScript.L655(), IslesScript.L655()).filterIsInstance<O>()
    private val mutters: List<N> = IslesLines.above(if (second) IslesScript.L1701() else IslesScript.L664(), IslesScript.L664())

    override fun setup() {
        setExit(player.location)
        loadRegion(9275)
        (region as core.game.world.map.build.DynamicRegion).setMusicId(221) // "Jester Minute"
        addNPC(if (second) 5504 else 5503, x(2336), y(3799), Direction.WEST)
        addNPC(5465, x(2334), y(3800), Direction.EAST)
        addNPC(5466, x(2334), y(3798), Direction.EAST)
        addNPC(5464, x(2333), y(3802), Direction.SOUTH)
        addNPC(5464, x(2333), y(3796), Direction.NORTH)
        burgher = getNPC(if (second) 5504 else 5503)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { setAttribute(player, ATTR_SHOW, this); fadeToBlack(); timedUpdate(6) }
            1 -> {
                teleport(player, x(2331), y(3799))
                player.faceLocation(base.transform(x(2336), y(3799), 0))
                moveCamera(x(2328), y(3794), 450)
                rotateCamera(x(2334), y(3799), 300)
                timedUpdate(2)
            }
            2 -> {
                fadeFromBlack()
                // what the Burgher and the jester say in the hall before the show (the rest of the talk that led here)
                if (intro.isNotEmpty()) burgher?.let { openDialogue(player, IslesTalk(listOf(intro), IslesDialogues.Rules()), it) }
                openSingleTab(player, CONTROLS)
                timedUpdate(4)
            }
            3 -> {
                if (player.dialogueInterpreter.dialogue != null) { timedUpdate(2, 3); return }
                submitWorldPulse(object : Pulse(1) { override fun pulse(): Boolean { tick(); return over || !player.isActive } })
            }
        }
    }

    /** One game tick of the show: calls, the advisors' talk, the guards' mutters, and the clock on the current call. */
    private fun tick() {
        if (over) return
        val now = getWorldTicks()
        val call = waiting
        if (call != null) {
            if (now >= deadline) fail()
            return
        }
        if (calls >= plans.size) { succeed(); return }
        if (now < deadline) return
        // the advisors' next line, a guard's mutter now and then, and the Burgher's next call
        (plans[calls] as? O)?.let { o -> getNPC(if (o.who.startsWith("Fridleif")) 5465 else 5466)?.let { sendChat(it, IslesRules().fill(player, o.text)) } }
        if (RandomFunction.random(3) == 0) (mutters.random() as? O)?.let { o -> getNPC(5464)?.let { sendChat(it, o.text) } }
        val next = ACTS.filter { it !== last }.random()
        last = next
        burgher?.let { sendChat(it, callLines[ACTS.indexOf(next)].text) }
        waiting = next
        deadline = now + WINDOW
        calls++
    }

    /** A control was clicked. */
    fun press(child: Int) {
        if (over) return
        val act = ACTS.firstOrNull { it.child == child } ?: if (child == BOW.child) BOW else return
        animate(player, act.anim)
        if (act.gfx >= 0) player.graphics(Graphics(act.gfx))
        playAudio(player, act.sound)
        val call = waiting ?: return
        if (act !== call) { fail(); return }
        waiting = null
        deadline = getWorldTicks() + 3
    }

    private fun fail() {
        over = true
        waiting = null
        burgher?.let { IslesLines.say(player, IslesScript.L688(), by = it) }
        submitWorldPulse(object : Pulse(3) { override fun pulse(): Boolean { finish(false); return true } })
    }

    private fun succeed() {
        over = true
        animate(player, BOW.anim)
        submitWorldPulse(object : Pulse(2) { override fun pulse(): Boolean { finish(true); return true } })
    }

    private fun finish(won: Boolean) {
        removeAttribute(player, ATTR_SHOW)
        val key = if (second) FremennikIsles.ATTR_JESTED + "2" else FremennikIsles.ATTR_JESTED
        setAttribute(player, key, getAttribute(player, key, 0) + 1)
        end {
            if (!won) return@end
            FremennikIsles.setStage(player, if (second) FremennikIsles.PERFORMED_AGAIN else FremennikIsles.PERFORMED)
            val npc = findLocalNPC(player, 5530) ?: findLocalNPC(player, 5504) ?: findLocalNPC(player, 5503)
            val thanks = IslesLines.above(if (second) IslesScript.L1716() else IslesScript.L691(), IslesScript.L691())
            if (npc != null) openDialogue(player, IslesTalk(listOf(thanks)), npc)
        }
    }
}

/** The jester controls' buttons. */
class JesterControls : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(JesterShow.CONTROLS) { player, _, _, buttonID, _, _ ->
            JesterShow.current(player)?.press(buttonID)
            return@on true
        }
    }
}

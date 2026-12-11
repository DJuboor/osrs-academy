package content.quest.pathofglouphrie

import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components
import org.rs09.consts.NPCs

/**
 * The quest's cutscenes, each in its own copy of the place it shows: Bolrie's diary (three chapters, the 2007 text),
 * Yewnock's machine unmasking Dumpling, the chime cleansing Incomitatus, and the terrorbird guards' trap with
 * Hazelmere's rescue. Lines are the transcripts'; where the scene moves is from their stage directions.
 */
object PathOfGlouphrieCutscenes {
    private const val TGV = 10033          // Tree Gnome Village, King Bolren at local 46,33
    private const val GRAND_TREE = 9782    // the Grand Tree's ground floor, local 33,39 its middle
    private const val TREE = 9264          // Incomitatus at local 35,39
    private const val SEWER = 8002         // the final room, plane 1; the hatch door at local 49,31

    private const val BOLRIE = 6304
    private const val BOLRIE_OLD = 6306
    private const val ADVISOR = 6307
    private const val PRINCE = 6309
    private const val GLOUPHRIE = NPCs.GLOUPHRIE_THE_UNTRUSTED_4645
    private const val HEALTHORG = 4646
    private const val YEWNOCK = 6303
    private const val GUARD_21 = 6314
    private const val GUARD_72 = 6315
    private const val HAZEL = 6305
    private const val INCOMITATUS = 6321

    fun diary(player: Player, chapter: Int) = when (chapter) {
        1 -> Scene(player, TGV, 0, intArrayOf(40, 26), intArrayOf(46, 31, 46, 33), listOf(
            intArrayOf(BOLRIE, 46, 33), intArrayOf(ADVISOR, 46, 30)), listOf(
            say(BOLRIE, "T'was a time of peace for the gnomes, but the two main gnome settlements, The Grand Tree to the north and the Tree Gnome Village to the south, were becoming increasingly separated."),
            say(BOLRIE, "I led the gnomes of the Tree Gnome Village. King Healthorg was getting old and still ruled the Grand Tree, but he was losing his grip and becoming less and less aware of the affairs of man."),
            say(BOLRIE, "Humans had settled in the area and were looking to establish a foothold in what had been gnomish lands."),
            act { it.move(it.getNPC(ADVISOR)!!, 46, 32); it.timedUpdate(3) },
            say(ADVISOR, "My watchers tell me that a dangerous and charismatic warrior called Khazard now leads the humans to the north. He will bring disaster to the gnomes. The spirit trees tell me this."),
            say(BOLRIE, "What is Healthorg doing about this? Nothing! He's weak and dying. He has become blind to our problems."),
            say(ADVISOR, "It seems that Argenthorg wishes to follow his father's path. It is a shame he is so isolated in the Grand Tree."),
            say(BOLRIE, "If Argenthorg becomes King, he will only appease the humans, and let them take away our lands."),
            say(ADVISOR, "If the next King of the Gnome Stronghold does not remove this threat, the Empire will be rent asunder. I have forseen this."),
            say(ADVISOR, "If a strong leader, who understood the real threat, were to succeed Healthorg, maybe this disaster would be averted."),
            say(ADVISOR, "A leader who might take on the humans without fear and defeat them would surely win the hearts of all gnomes."),
            say(ADVISOR, "That gnome would surely be crowned King of the Gnome Stronghold!"),
            say(BOLRIE, "Hmmm, I would certainly be a better King of the Gnome Stronghold than Argenthorg. What do I need to do?"),
            say(ADVISOR, "Attack the humans now, whil they are still weak. When you defeat Khazard, you will be a hero - and when Healthorg passes on - which will be soon - you will stand for election. How can you lose?"),
        )).start()
        2 -> Scene(player, GRAND_TREE, 0, intArrayOf(28, 34), intArrayOf(33, 36, 33, 40), listOf(intArrayOf(HEALTHORG, 33, 40)), listOf(
            say(BOLRIE, "And, so, the reign of the most famous Gnome King came to an end."),
            act { it.getNPC(HEALTHORG)?.animate(Animation(7085)); it.timedUpdate(4) },
            say(BOLRIE, "And while most gnomes mourned, Argenthorg and I started to plan separately."),
            act { it.moveCamera(33, 38, 250, 80); it.timedUpdate(3) },
            say(BOLRIE, "The King is dead, long live...who?"),
            say(BOLRIE, "And so the electioneering began."),
        )).start()
        else -> Scene(player, GRAND_TREE, 0, intArrayOf(28, 34), intArrayOf(33, 35, 31, 40), listOf(
            intArrayOf(PRINCE, 31, 40), intArrayOf(ADVISOR, 36, 36), intArrayOf(BOLRIE_OLD, 35, 36), intArrayOf(YEWNOCK, 26, 44)), listOf(
            say(BOLRIE, "Argenthorg was Healthorg's son. The gnome populace loved Healthorg and assumed that Argenthorg would be as great a king as he."),
            say(BOLRIE, "I knew this was a lie; Argenthorg was weak, but he was popular. My advisor suggested he could change that."),
            say(BOLRIE, "I didn't ask how. I regret that now."),
            act { it.move(it.getNPC(BOLRIE_OLD)!!, 32, 39); it.move(it.getNPC(ADVISOR)!!, 33, 39); it.timedUpdate(4) },
            say(BOLRIE_OLD, "It seems that Argenthorg prefers human food to traditional gnomish cuisine."),
            say(BOLRIE_OLD, "Behold, fellow gnomes, a gnome who loves humans more than his own kind!"),
            say(BOLRIE_OLD, "Argenthorg, you have allowed the humans to beguile you."),
            say(PRINCE, "B-b-but I haven't done anything!"),
            say(BOLRIE_OLD, "Argenthorg, stand down from the elections. You are not fit to be King!"),
            say(PRINCE, "This is all a lie! I've been framed. It's not fair!"),
            say(BOLRIE_OLD, "Fairness has nothing to do with it. How can the Gnome Kingdom expect to be truly great if it is led by the spoilt, weak son of a great leader. You are but a pale shadow of your father."),
            say(PRINCE, "No, no, no! This can't be happening! Daddy! Help me!"),
            say(BOLRIE_OLD, "Your father cannot help you now. You are on your own and have been found wanting."),
            say(PRINCE, "What would daddy do? What would daddy do?"),
            say(PRINCE, "Wait! I remember something that daddy said to me once, about being wary of illusions. That must be it. This must all be an illusion."),
            say(PRINCE, "Yewnock! Switch the machine on!"),
            act { it.moveCamera(26, 42, 300, 100); it.getNPC(YEWNOCK)?.animate(Animation(832)); it.timedUpdate(4) },
            act { it.moveCamera(33, 35, 300, 100); it.timedUpdate(2) },
            say(ADVISOR, "Curse you, Yewnock, son of Oaknock! And curse your use of elven magics!"),
            act { it.getNPC(ADVISOR)?.transform(GLOUPHRIE); it.timedUpdate(3) },
            say(PRINCE, "Aha! I knew it. Glouphrie. Daddy warned me of gnomes like you! And Bolrie, the shame is yours now!"),
            say(BOLRIE_OLD, "No! I don't believe it. I trusted you!"),
            say(GLOUPHRIE, "I gave good advice. I told you what you needed to hear and gave you the tools to achieve it. Nearly."),
            say(BOLRIE_OLD, "No one will vote for me now! You've ruined everything. I've been taken for a fool by the most untrustworthy gnome ever known!"),
            say(GLOUPHRIE, "I sought only to strengthen the Gnomish Empire against its true enemies. It seems I have failed. I shall leave and create a new city, a city with vision. Anyone who wishes to see gnomes great again should join me. Are you with me, Bolrie?"),
            say(BOLRIE_OLD, "What? Follow you, a shape-shifter, a honey-tongued deceiver? No. I have failed the gnomish people and brought shame upon my family. I will not follow you and dare not stay here. I must find my own path to redemption."),
            say(BOLRIE_OLD, "You, Glouphrie, have forced me to leave my people in shame. I will not forget this."),
            say(GLOUPHRIE, "As you wish. I have followers enough."),
            say(BOLRIE_OLD, "Follower! I was never your follower!"),
            say(GLOUPHRIE, "Weren't you?"),
            act { it.move(it.getNPC(BOLRIE_OLD)!!, 33, 30); it.move(it.getNPC(ADVISOR)!!, 34, 30); it.timedUpdate(4) },
            say(BOLRIE, "There ended my ambitions to become King of the Gnome Stronghold, and Argenthorg was pronounced the new king shortly afterwards. My shame is so great I cannot bear to remain in the Tree Gnome Village."),
            say(BOLRIE, "So I prepare to leave the lands of my people. Foul illusions cannot be allowed to shame us ever again. I will plead with Yewnock to install an anti-illusion device in the Tree Gnome Village, so that my family remains protected from such treacheries."),
            say(BOLRIE, "As for the one who chooses to practise such dark arts, he will be punished. I will make it my life's purpose."),
        )).start()
    }

    /** Yewnock's machine is on: Dumpling shows what it is, beside King Bolren. */
    fun unmask(player: Player) = Scene(player, TGV, 0, intArrayOf(40, 27), intArrayOf(45, 31, 45, 34), listOf(
        intArrayOf(NPCs.KING_BOLREN_469, 46, 33), intArrayOf(PathOfGlouphrieListeners.CUTE, 45, 34)), listOf(
        act { it.getNPC(PathOfGlouphrieListeners.CUTE)?.transform(PathOfGlouphrieListeners.EVIL); it.timedUpdate(4) },
        act { it.moveCamera(46, 31, 300, 100); it.timedUpdate(2) },
        say(NPCs.KING_BOLREN_469, "Oh dear, it seems ${player.username.replaceFirstChar { c -> c.uppercase() }} was right."),
    )).start()

    /** Hazelmere sensing the tree through the meld: the nightmare goes dark. */
    fun senseTree(player: Player) = openOverlay(player, Components.FADE_TO_BLACK_120)

    /** The chime rung at Incomitatus: it is cleansed and parts its roots. */
    fun heal(player: Player) = Scene(player, TREE, 0, intArrayOf(35, 37), intArrayOf(35, 35, 35, 39), emptyList(), listOf(
        act { it.player.faceLocation(it.base.transform(35, 39, 0)); animate(it.player, Animation(4542)); it.timedUpdate(3) },
        narrate("You feel a wave of relief wash over you and, for a brief second, you feel cries of joy and friendship from all of the spirit trees on Gielinor."),
        act { PathOfGlouphrie.setStage(it.player, PathOfGlouphrie.TREE_HEALED); PathOfGlouphrie.refresh(it.player); it.timedUpdate(3) },
        say(INCOMITATUS, "Thank you. You truly are a friend of spirit trees; a true tree whisperer. Now that my connection with the anima mundi has cleared I sense that my roots have been blocking your path into the caves underground."),
        say(INCOMITATUS, "I shall move them to allow you access. Something that is tainting the anima is happening around here, and the answer lies beyond those caves. Please, for all of our sakes, seek the source of this. May Guthix be with you."),
    )).start()

    /** Through the hatch door: the guards, the red button, the tar and gas, and Hazelmere. Ends at his tower. */
    fun finale(player: Player) = Scene(player, SEWER, 1, intArrayOf(48, 31), intArrayOf(52, 31, 56, 31), listOf(
        intArrayOf(GUARD_21, 55, 30), intArrayOf(GUARD_72, 55, 33)), listOf(
        act { PathOfGlouphrie.setStage(it.player, PathOfGlouphrie.CUTSCENE); it.timedUpdate(1) },
        say(GUARD_21, "So, how did you get this ropey old job then, Seventy Two?"),
        say(GUARD_72, "I think it's a punishment, Twenty One."),
        say(GUARD_21, "What for?"),
        say(GUARD_72, "I fell asleep while guarding upstairs."),
        say(GUARD_21, "You fell asleep? I thought the masters made it impossible for us to fall asleep."),
        say(GUARD_72, "I dunno, maybe I'm defective. I blame the masters myself. Anyway, I got the choice, either take this job or go outside."),
        say(GUARD_21, "Outside?! I don't even want to think about it!"),
        say(GUARD_21, "Still, at least you got to guard upstairs! Things are always happening up there. I've been down here since I was de-podded and nothing happens down here."),
        say(GUARD_72, "You'd have thought the masters would make it impossible for us to get bored as well."),
        say(GUARD_21, "You'd think so, but they always seem to be making a mess of the pods. After all, you've seen how many failures get dumped outside."),
        say(GUARD_72, "True."),
        say(GUARD_72, "Wait! Did you hear something?"),
        say(GUARD_21, "Calm down, nothing ever-"),
        act { it.getNPC(GUARD_72)?.transform(6317); it.timedUpdate(2) },
        say(GUARD_72, "There's someone outside! What do we do?"),
        act { it.getNPC(GUARD_21)?.transform(6316); it.timedUpdate(2) },
        say(GUARD_21, "Press the red button! Quickly!"),
        say(GUARD_72, "They told us to never press the red button!"),
        say(GUARD_21, "Unless it's an emergency! Press the red button. Now!"),
        say(GUARD_72, "Don't panic!"),
        say(GUARD_21, "I'm not panicking, you're panicking! Press the red button!"),
        act { val g = it.getNPC(GUARD_21); if (g != null) { it.move(g, 56, 30) }; it.timedUpdate(3) },
        act { it.moveCamera(46, 31, 400, 100); it.rotateCamera(48, 31); it.timedUpdate(2) },
        me("This might be a problem..."),
        act { it.player.faceLocation(it.base.transform(40, 31, 1)); it.timedUpdate(2) },
        me("Yup, that's a problem!"),
        act { it.move(it.player, 44, 31); it.timedUpdate(4) },
        me("Oh good. Now I'm stuck!"),
        act { it.shakeCamera(core.api.utils.CameraShakeType.TRUCK, 0, 4, 128, 2); it.timedUpdate(3) },
        me("Gas as well? Wonderful!"),
        me("Feeling dizzy... I can't think straight..."),
        act { it.fadeToBlack(); it.timedUpdate(6) },
        me("This is it. This is the end."),
        me("Help! Someone, help me! I'm dying..."),
        say(HAZEL, "What are you doing, stupid human?"),
        me("Are you Death? You remind me a lot of a gnome I knew when I was alive."),
        say(HAZEL, "You're not dead yet, fool! Snap out of it!"),
        me("Hazelmere?"),
        act { it.resetCamera(); it.addNPC(HAZEL, 45, 31, Direction.WEST, 1); it.fadeFromBlack(); it.timedUpdate(5) },
        say(HAZEL, "Pull yourself together! We haven't got much time."),
        say(HAZEL, "Argento's last gift to me. I was saving it for a special occasion. I suppose saving your hide counts."),
        act { it.getNPC(HAZEL)?.animate(Animation(811)); it.player.graphics(core.game.world.update.flag.context.Graphics(1229)); it.timedUpdate(3) },
        me("Wow, that's some trick!"),
        say(HAZEL, "Megal!"),
        say(HAZEL, "It seems I have made my choice. So be it."),
        me("What did you say?"),
        say(HAZEL, "Nothing you need to worry about now. We need to get out of here."),
    ), exit = Location(2677, 3087, 1)) { p ->
        PathOfGlouphrie.setStage(p, PathOfGlouphrie.RESCUED)
        runTask(p, 2) {
            val hazel = findLocalNPC(p, NPCs.HAZELMERE_669) ?: NPC(NPCs.HAZELMERE_669, Location(2677, 3088, 1))
            DialogueLabeller.open(p, HazelmereDialogue(), hazel)
        }
    }.start()

    // ---- a scripted scene ----

    private fun say(npc: Int, text: String): (Scene) -> Unit = { it.dialogueUpdate(npc, FacialExpression.NEUTRAL, text) }
    private fun me(text: String): (Scene) -> Unit = { it.playerDialogueUpdate(FacialExpression.NEUTRAL, text) }
    private fun narrate(text: String): (Scene) -> Unit = { it.dialogueUpdate(text) }
    private fun act(step: (Scene) -> Unit): (Scene) -> Unit = step

    /**
     * Fades into a copy of [regionId], puts the player at [at] (region-local) on [plane], the [npcs] (id, x, y) about,
     * points the camera from [cam] (x, y) at (x2, y2), runs [script] one step per stage and fades back out to
     * [exit] (where the player was, by default), then [after].
     */
    class Scene(player: Player, private val regionId: Int, private val plane: Int, private val at: IntArray, private val cam: IntArray,
                private val npcs: List<IntArray>, private val script: List<(Scene) -> Unit>, private val exit: Location? = null,
                private val after: (Player) -> Unit = {}) : Cutscene(player) {
        override fun setup() {
            setExit(exit ?: player.location.transform(0, 0, 0))
            loadRegion(regionId)
            npcs.forEach { addNPC(it[0], it[1], it[2], Direction.SOUTH, plane) }
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(6) }
                1 -> {
                    teleport(player, at[0], at[1], plane)
                    moveCamera(cam[0], cam[1], 400, 100)
                    rotateCamera(cam[2], cam[3], 300, 100)
                    timedUpdate(2)
                }
                2 -> { fadeFromBlack(); timedUpdate(4) }
                else -> {
                    val i = stage - 3
                    if (i < script.size) script[i](this)
                    else end { after(player) }
                }
            }
        }
    }
}

package content.quest.asoulsbane

import content.quest.asoulsbane.ASoulsBane.Companion.BRANA
import content.quest.asoulsbane.ASoulsBane.Companion.LAUNA_YOUNG
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_BOY
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_HEADS
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction

/**
 * The quest's cutscenes, from the OSRS transcript: the camera's look round each room as Tolna's voice speaks, the three
 * memories (Tolna leaving home, falling into the rift, lost in the confusion room) and finding Tolna with his father.
 * Room scenes play in the player's own copy of the rift; coordinates are region-local (the cache's tile and 63).
 */
object SoulsBaneCutscenes {

    /** A cutscene as a list of steps; a step returns the ticks to wait, or 0 when a dialogue's continue moves it on. */
    abstract class Scripted(player: Player) : Cutscene(player) {
        abstract fun steps(): List<() -> Int>
        private val list by lazy { steps() }
        override fun runStage(stage: Int) {
            val step = list.getOrNull(stage) ?: return
            val wait = step()
            if (wait > 0) timedUpdate(wait)
        }
    }

    private fun voice(c: Cutscene, line: String) = c.dialogueUpdate(TOLNA, FacialExpression.ANGRY, line)

    /** Entering a room for the first time: the camera looks round it while Tolna's voice speaks. */
    class RoomPan(player: Player, val room: TolnasRift.Room, val then: () -> Unit) : Scripted(player) {
        override fun setup() {}
        override fun steps(): List<() -> Int> {
            // camera start, camera end (region-local), then the voice
            val (from, to, lines) = when (room) {
                TolnasRift.Room.ANGER -> Triple(4 to 59, 30 to 44, listOf("Why should I, Tolna, be trapped in such a wretched place?", "Arrghh, It's not fair! Feel my ANGER!"))
                TolnasRift.Room.FEAR -> Triple(38 to 55, 59 to 35, listOf("It's so quiet and dark. I FEAR I may never escape this horrid place.", "Mum, Dad, help me!"))
                TolnasRift.Room.CONFUSION -> Triple(52 to 26, 43 to 11, listOf("Where am I? How long have I been here? Am I still the person I once was?", "Oh why am I so CONFUSED?"))
                else -> Triple(13 to 26, 13 to 4, listOf("What's the point? No-one will ever help me.", "I'm not worth anything. Will anyone ever combat my HOPELESSNESS?"))
            }
            val steps = ArrayList<() -> Int>()
            steps += { moveCamera(from.first, from.second, 500, 100); rotateCamera(to.first, to.second, 300, 100); 2 }
            steps += { moveCamera(to.first, to.second, 600, 3); rotateCamera(from.first, from.second, 300, 3); 6 }
            lines.forEach { line -> steps += { voice(this, line); 0 } }
            if (room == TolnasRift.Room.FEAR) steps += {
                playerDialogueUpdate(FacialExpression.THINKING, "Hmmm, no light sources. So why can I still see down here? This can't just be a simple dungeon."); 0
            }
            steps += { dialogueClose(); resetCamera(); endWithoutFade { then() }; 0 }
            return steps
        }
    }

    private fun Cutscene.chat(id: Int, line: String) { getNPC(id)?.let { sendChat(it, line) } }

    /** After the rage: Varrock, years ago, as Tolna leaves his mother. (The house is Old Man Yarlo's; tile read by eye.) */
    class TolnaLeaves(player: Player, val then: () -> Unit) : Scripted(player) {
        override fun setup() { setExit(player.location.transform(0, 0, 0)) }
        override fun steps(): List<() -> Int> = listOf(
            { fadeToBlack(); 6 },
            {
                loadRegion(12853)
                addNPC(LAUNA_YOUNG, 40, 4, Direction.NORTH)
                addNPC(TOLNA_BOY, 40, 6, Direction.SOUTH)
                teleport(player, 34, 10)
                moveCamera(46, 0, 400, 100); rotateCamera(40, 5, 300, 100)
                2
            },
            { fadeFromBlack(); 4 },
            { chat(LAUNA_YOUNG, "Where are you going?"); 3 },
            { chat(TOLNA_BOY, "I can't live with your rules any more, Mother."); 3 },
            { chat(TOLNA_BOY, "I'm tired of working hard for very little money. There's great wealth that's mine for the taking!"); 4 },
            { chat(LAUNA_YOUNG, "But why? We're surviving perfectly fine on what we're earning."); 4 },
            { chat(TOLNA_BOY, "I'm tired of your pathetic outlook. Good bye."); getNPC(TOLNA_BOY)?.let { move(it, 40, 20) }; 4 },
            { chat(LAUNA_YOUNG, "Tolna?"); 3 },
            { chat(LAUNA_YOUNG, "TOLNA !!!"); 4 },
            { end { then() }; 0 },
        )
    }

    /** After the fear: the rift before it opened fully, and Tolna falling in. */
    class TolnaFalls(player: Player, val then: () -> Unit) : Scripted(player) {
        override fun setup() { setExit(player.location.transform(0, 0, 0)) }
        override fun steps(): List<() -> Int> = listOf(
            { fadeToBlack(); 6 },
            {
                loadRegion(13109)
                addNPC(TOLNA, 46, 52, Direction.NORTH)
                teleport(player, 52, 48)
                moveCamera(40, 50, 400, 100); rotateCamera(46, 58, 200, 100)
                2
            },
            { fadeFromBlack(); 3 },
            { getNPC(TOLNA)?.let { move(it, 46, 58) }; 5 },
            { getNPC(TOLNA)?.let { animate(it, 3837) }; 3 },
            { getNPC(TOLNA)?.let { animate(it, 3836) }; 3 },
            { getNPC(TOLNA)?.let { it.setInvisible(true) }; 3 },
            { end { then() }; 0 },
        )
    }

    /** After the confusion: Tolna sitting lost in the room. */
    class TolnaConfused(player: Player) : Scripted(player) {
        override fun setup() {}
        override fun steps(): List<() -> Int> = listOf(
            { addNPC(TOLNA, 48, 16, Direction.SOUTH); moveCamera(48, 10, 400, 100); rotateCamera(48, 16, 200, 100); 2 },
            { getNPC(TOLNA)?.let { animate(it, 3837) }; chat(TOLNA, "Leave me... But I don't want to... How can you say that..."); 5 },
            { chat(TOLNA, "I've done nothing wrong... Arrrghhh..."); 5 },
            { resetCamera(); endWithoutFade(); 0 },
        )
    }

    /** Through the last exit: Brana pleading with what his son has become. The fight starts when it ends. */
    class FindingTolna(player: Player, val then: () -> Unit) : Scripted(player) {
        override fun setup() {}
        private fun brana(line: String) { TolnasRift.rift(player)?.npcs?.firstOrNull { it.id == BRANA }?.let { sendChat(it, line) } }
        override fun steps(): List<() -> Int> = listOf(
            {
                addNPC(TOLNA_HEADS[0], 40, 25, Direction.NORTH, 1)
                addNPC(TOLNA_HEADS[1], 43, 28, Direction.WEST, 1)
                addNPC(TOLNA_HEADS[2], 40, 31, Direction.SOUTH, 1)
                moveCamera(30, 28, 500, 100); rotateCamera(40, 28, 300, 100)
                2
            },
            { brana("Son! Is that you?"); 3 },
            { brana("Please speak to me! Tolna?"); 3 },
            { voice(this, "Why should I speak to you? Besides, I'm no longer the boy you once knew."); 0 },
            { dialogueClose(); brana("What do you mean?"); 3 },
            { brana("You'll always be my son!"); 3 },
            { voice(this, "No. Something evil in this dungeon has morphed my body and mind."); 0 },
            { dialogueClose(); brana("There must be a way."); 3 },
            { brana("Don't give up so easily!"); 3 },
            { voice(this, "Don't give up? You had your chance to help me, 25 years it's taken you!"); 0 },
            { dialogueClose(); brana("Sorry, but your mother and I..."); 3 },
            { brana("tried so hard to find you!"); 3 },
            { voice(this, "Lies!"); 0 },
            { voice(this, "Ah, we have a visitor!"); 0 },
            { playerDialogueUpdate(FacialExpression.ANGRY, "Your father isn't lying."); 0 },
            { voice(this, "Hah! If that's the way you think, then you shall both die!"); 0 },
            { dialogueClose(); resetCamera(); endWithoutFade { then() }; 0 },
        )
    }
}

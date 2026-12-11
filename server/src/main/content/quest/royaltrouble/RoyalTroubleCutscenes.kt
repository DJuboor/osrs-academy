package content.quest.royaltrouble

import content.quest.royaltrouble.RoyalTrouble.Companion.M_KIDS
import content.quest.royaltrouble.RoyalTrouble.Companion.M_KIDS_SEEN
import content.quest.royaltrouble.RoyalTrouble.Companion.PLANNED
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_KIDS_SCENE
import content.quest.royaltrouble.RoyalTrouble.Companion.VB_MISC
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.NPCs

/**
 * Royal Trouble's two cutscenes, word for word from the OSRS transcript: the throne room, where the regent's partner
 * and the other heir hatch the wedding plan, and the Rellekka teenagers in their cave. Who leads the throne room talk
 * is the partner, whichever heir the regent spoke to (the transcript's note). Standing tiles inside each copied
 * region are chosen to match the rooms; the cache does not record where a cutscene puts its actors.
 */
object RoyalTroubleCutscenes {
    /** One line of a cutscene: [who] 0 is the player, else an NPC id; [act] runs as the line opens. */
    class Line(val who: Int, val text: String, val face: FacialExpression = FacialExpression.NEUTRAL, val act: (() -> Unit)? = null)

    private const val P = 0
    private const val BRAND = NPCs.PRINCE_BRAND_1371
    private const val ASTRID = NPCs.PRINCESS_ASTRID_1372

    fun throneLines(player: Player): List<Line> {
        val brandLed = !RoyalTrouble.partnerIsAstrid(player)
        val lead = if (brandLed) BRAND else ASTRID
        val head = ArrayList<Line>()
        if (brandLed) head.add(Line(P, "Advisor Ghrim told me to talk to you about the situation in Miscellania."))
        head += listOf(
            Line(P, "What has happened while I've been away?", FacialExpression.ASKING),
            Line(lead, "It's terrible, my dear! My father's been arguing with the Queen of Etceteria, and has managed to start a war again.", FacialExpression.SAD),
            Line(lead, "It's awful that your work has been undone by such an accident.", FacialExpression.SAD),
            Line(P, "What do you mean, 'an accident'?", FacialExpression.ASKING),
            Line(lead, "Well, if my father had had something to occupy him, he wouldn't have gotten bored and decided to argue with Queen Sigrid again."),
            Line(P, "What would you suggest he do, then?", FacialExpression.ASKING),
            Line(ASTRID, "We can't have him declaring war all the time. Even if it would give us a chance to show off our military might."),
            Line(ASTRID, "And I could finally show him that archery isn't a cowardly skill. If only we had an army, we could prove ourselves against the Etceterians."),
            Line(BRAND, "Astrid, I have an even better idea.", FacialExpression.HAPPY),
            Line(ASTRID, "Better than archery? What is it?", FacialExpression.ASKING),
            Line(BRAND, "I think we should persuade our father and Queen Sigrid to marry!", FacialExpression.HAPPY),
            Line(ASTRID, "...What are you talking about, Brand?", FacialExpression.SUSPICIOUS),
            Line(BRAND, "Think of the poetic irony of the situation!", FacialExpression.HAPPY),
            Line(BRAND, "The best part is that I could write their wedding hymn for them.", FacialExpression.HAPPY),
            Line(BRAND, "'Today is a happy day, we are getting married,", FacialExpression.HAPPY),
            Line(BRAND, "Our national anthems are wonderful, won't you sing this song?'", FacialExpression.HAPPY),
            Line(P, "I'm not sure that's such a good idea...", FacialExpression.WORRIED),
            Line(lead, "I think it will work."),
            Line(if (brandLed) ASTRID else BRAND, "I quite agree!", FacialExpression.HAPPY),
        )
        val tail = if (brandLed) listOf(
            Line(BRAND, "Perhaps it's an odd idea, my dear, but since we don't have an army, we can hardly declare war..."),
            Line(P, "Are you sure it'll work?", FacialExpression.ASKING),
            Line(BRAND, "Of course it will! It always happens in the ballads and stories.", FacialExpression.HAPPY),
            Line(BRAND, "Two people who start out hating each other, and end up falling in love. It's a classic tale.", FacialExpression.HAPPY),
            Line(P, "That doesn't always work...", FacialExpression.WORRIED),
            Line(ASTRID, "But we don't have an army, so it's our best hope."),
            Line(BRAND, "So, will you talk to our father and Queen Sigrid, then?", FacialExpression.ASKING),
            Line(BRAND, "I'm sure you can manage to arrange it all."),
            Line(P, "I'll give it a try. But they'll still be angry with each other, so I don't think it'll work."),
            Line(BRAND, "I'm sure you'll manage to do it, dear.", FacialExpression.HAPPY),
        ) else listOf(
            Line(ASTRID, "Perhaps it's an odd idea, my dear, but since we don't have an army, we can hardly declare war..."),
            Line(P, "Are you sure it'll work?", FacialExpression.ASKING),
            Line(ASTRID, "I trust my brother's judgement."),
            Line(ASTRID, "Though his ideas can sometimes be a little... strange.", FacialExpression.HALF_ROLLING_EYES),
            Line(BRAND, "What was that, Astrid?", FacialExpression.ASKING),
            Line(ASTRID, "I'm just telling ${RoyalTrouble.name(player)} about your poetic accomplishments."),
            Line(BRAND, "Oh, that's all right, then.", FacialExpression.HAPPY),
            Line(ASTRID, "So, will you talk to our father and Queen Sigrid, then?", FacialExpression.ASKING),
            Line(ASTRID, "I'm sure you can manage to arrange it all."),
            Line(P, "I'll give it a try. But they'll still be angry with each other, so I don't think it'll work."),
            Line(ASTRID, "I'm sure you'll manage to do it, dear.", FacialExpression.HAPPY),
        )
        return head + tail
    }

    /** A cutscene that plays its [lines] one per stage after [intro] stages of its own. */
    abstract class Talk(player: Player) : Cutscene(player) {
        abstract val lines: List<Line>
        abstract val intro: Int
        abstract fun introStage(stage: Int)
        abstract fun finish()

        override fun runStage(stage: Int) {
            if (stage < intro) { introStage(stage); return }
            val i = stage - intro
            if (i >= lines.size) { end { finish() }; return }
            val line = lines[i]
            line.act?.invoke()
            if (line.who == P) playerDialogueUpdate(line.face, line.text)
            else dialogueUpdate(line.who, line.face, line.text)
        }
    }

    /** The throne room: Miscellania castle's first floor, region 10044. */
    class ThroneRoom(player: Player, @Suppress("UNUSED_PARAMETER") brandLed: Boolean) : Talk(player) {
        override val lines = throneLines(player)
        override val intro = 2
        private fun x(x: Int) = x - 2496
        private fun y(y: Int) = y - 3840

        override fun setup() {
            setExit(player.location)
            loadRegion(10044)
            addNPC(NPCs.KING_VARGAS_1373, x(2502), y(3860), Direction.SOUTH, 1)
            addNPC(BRAND, x(2501), y(3857), Direction.SOUTH, 1)
            addNPC(ASTRID, x(2503), y(3857), Direction.SOUTH, 1)
        }

        override fun introStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, x(2502), y(3855), 1)
                    player.faceLocation(base.transform(x(2502), y(3858), 1))
                    moveCamera(x(2502), y(3851), 450)
                    rotateCamera(x(2502), y(3858), 300)
                    fadeFromBlack()
                    timedUpdate(3)
                }
            }
        }

        override fun finish() {
            RoyalTrouble.setStage(player, PLANNED)
        }
    }

    // ---- the teenagers ----

    private const val SIGNY = NPCs.SIGNY_3928
    private const val HILD = NPCs.HILD_3929
    private const val ARMOD = NPCs.ARMOD_3930
    private const val BEIGARTH = NPCs.BEIGARTH_3931
    private const val REINN = NPCs.REINN_3932

    /** Their cave, region 10400: the teenagers stand where the spawn list has them. */
    class KidsScene(player: Player) : Talk(player) {
        private fun x(x: Int) = x - 2560
        private fun y(y: Int) = y - 10240
        private fun hide(id: Int, ax: Int, ay: Int) { getNPC(id)?.let { move(it, x(ax), y(ay)) } }
        private fun comeOut() {
            hide(SIGNY, 2571, 10278); hide(HILD, 2573, 10278); hide(BEIGARTH, 2573, 10277); hide(REINN, 2572, 10278)
        }

        override val intro = 2
        override val lines = listOf(
            Line(ARMOD, "What do we do now?", FacialExpression.WORRIED),
            Line(ARMOD, "If you hadn't got drunk in that inn, Signy, we could have stayed there for longer.", FacialExpression.ANNOYED),
            Line(SIGNY, "It wasn't just me who got drunk. You looked like you were about to puke all over the barmaid.", FacialExpression.ANNOYED),
            Line(HILD, "Reinn threw up anyway."),
            Line(REINN, "I can't help it, I just have a weak stomach.", FacialExpression.SAD),
            Line(REINN, "You're no better, Hild. You said you knew where we were, and now look at us!", FacialExpression.ANGRY),
            Line(REINN, "We're cold, we're hungry and now we're LOST!", FacialExpression.ANGRY),
            Line(HILD, "We wouldn't have been so cold if Armod had more diary pages he'd let us use!", FacialExpression.ANNOYED),
            Line(ARMOD, "Hey! I have to write down what's happened.", FacialExpression.ANGRY),
            Line(ARMOD, "Otherwise father won't believe me when I tell him."),
            Line(SIGNY, "If your father listened to what you say, we wouldn't BE here.", FacialExpression.ANNOYED),
            Line(SIGNY, "We'd have passed the trials and we'd be proper adults!", FacialExpression.ANNOYED),
            Line(REINN, "Besides, it's not like he'll even look at the rubbish you've written in your diary."),
            Line(ARMOD, "If only my father would come and save us.", FacialExpression.SAD),
            Line(HILD, "If only SOMEONE would come and save us.", FacialExpression.SAD),
            Line(ARMOD, "Someone's coming!", FacialExpression.AMAZED) { player.walkingQueue.reset(); move(player, x(2578), y(10270)) },
            Line(SIGNY, "Quick, let's hide!", FacialExpression.SCARED) {
                hide(SIGNY, 2568, 10281); hide(HILD, 2576, 10281); hide(BEIGARTH, 2575, 10281); hide(REINN, 2569, 10281)
            },
            Line(ARMOD, "What if it's the monster again? What if it's one of the townspeople?", FacialExpression.SCARED),
            Line(ARMOD, "What if my father's found out what we've been doing?", FacialExpression.SCARED),
            Line(ARMOD, "H-hey! Where am I going to hide?", FacialExpression.PANICKED),
            Line(HILD, "Shhhh! Just pretend you're part of the scenery, or something!"),
            Line(REINN, "You're almost smart enough to make a good rock.", FacialExpression.LAUGH),
            Line(ARMOD, "You want me to hit you?", FacialExpression.ANGRY),
            Line(SIGNY, "Just act normal, Armod! And hurry!"),
            Line(ARMOD, "O-okay.", FacialExpression.WORRIED) { getNPC(ARMOD)?.let { it.animate(Animation(4036)) } ; move(player, x(2574), y(10276)) },
            Line(P, "Hello there."),
            Line(ARMOD, "Don't bother me!", FacialExpression.ANNOYED),
            Line(P, "Sorry?", FacialExpression.ASKING),
            Line(ARMOD, "I said, don't bother me!", FacialExpression.ANNOYED),
            Line(ARMOD, "I'm being a rock at the moment."),
            Line(P, "You can't be a rock. I heard you talking to people earlier.", FacialExpression.SUSPICIOUS),
            Line(ARMOD, "What did you hear?", FacialExpression.WORRIED),
            Line(P, "Your name's Armod, isn't it? I found your diary.") { player.animate(Animation(4036)) },
            Line(ARMOD, "What? How did you get it? Give it back!", FacialExpression.ANGRY),
            Line(P, "Not until you tell me what's going on."),
            Line(ARMOD, "Why should I tell you? We're going to do really well and show my father that we're true adults!", FacialExpression.ANNOYED),
            Line(P, "What, by starting a war?", FacialExpression.SUSPICIOUS),
            Line(ARMOD, "What the-", FacialExpression.AMAZED),
            Line(ARMOD, "Did you read my diary?", FacialExpression.WORRIED),
            Line(P, "Yes, all of it."),
            Line(ARMOD, "What are you even doing in these caves anyway? Everyone else was scared to come down here.", FacialExpression.ASKING),
            Line(P, "Well, I'm the Regent of Miscellania. The King asked me to take a look-"),
            Line(ARMOD, "You're the REGENT?", FacialExpression.EXTREMELY_SHOCKED),
            Line(ARMOD, "Um, you four, I think you'd better come out now. We're in big trouble.", FacialExpression.WORRIED) { comeOut() },
        )

        override fun setup() {
            setExit(Location(2574, 10276, 0))
            loadRegion(10400)
            addNPC(SIGNY, x(2571), y(10278), Direction.SOUTH)
            addNPC(HILD, x(2573), y(10278), Direction.SOUTH)
            addNPC(ARMOD, x(2572), y(10277), Direction.EAST)
            addNPC(BEIGARTH, x(2573), y(10277), Direction.WEST)
            addNPC(REINN, x(2572), y(10278), Direction.SOUTH)
        }

        override fun introStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(4) }
                1 -> {
                    teleport(player, x(2584), y(10263))
                    moveCamera(x(2577), y(10272), 500)
                    rotateCamera(x(2572), y(10277), 300)
                    fadeFromBlack()
                    timedUpdate(3)
                }
            }
        }

        override fun finish() {
            RoyalTrouble.setVb(player, VB_KIDS_SCENE, 1)
            RoyalTrouble.advance(player, VB_MISC, M_KIDS_SEEN)
            runTask(player, 2) { kidsTalk(player, findLocalNPC(player, ARMOD) ?: NPC(ARMOD)) }
        }
    }

    /** Talk to any of the five while the story is owed: the rest of the scene, ending in Armod's plea. */
    fun kidsTalk(player: Player, npc: NPC): Boolean {
        val stage = RoyalTrouble.stage(player)
        if (stage !in RoyalTrouble.STARTED until RoyalTrouble.COMPLETE || RoyalTrouble.misc(player) != M_KIDS_SEEN) return false
        DialogueLabeller.open(player, KidsDialogue(), npc)
        return true
    }
}

/** After the teenagers' scene: the story of the stolen goods and the snake, word for word from the transcript. */
class KidsDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.LAUGH, NPCs.REINN_3932, "Nice impression of a rock you did there, Armod.")
        npc(NPCs.SIGNY_3928, "So you're the adventurer we heard about, then. The one who married the ${title()}.")
        player("Yes, that's me.")
        player("And you five are the people mentioned in Armod's diary, right?")
        npc(ChatAnim.ANNOYED, NPCs.BEIGARTH_3931, "Armod, you should have burnt it all.")
        player(ChatAnim.ASKING, "Did you steal those goods from the Etceterians and the Miscellanians?")
        npc(ChatAnim.WORRIED, NPCs.ARMOD_3930, "It was Beigarth's idea, not mine!")
        npc(NPCs.ARMOD_3930, "He said that if we disguised ourselves as soldiers, we could convince both the King and Queen that they were under attack. And it almost worked, too.")
        npc(ChatAnim.ANGRY, NPCs.REINN_3932, "It would have worked, if it hadn't been for that huge snake!")
        player(ChatAnim.ASKING, "...What huge snake?")
        npc(NPCs.REINN_3932, "We put the things we'd taken somewhere safe, so we could get them back when we made peace again.")
        npc(NPCs.REINN_3932, "Everything was going well, until we got back to that place, and a giant sea snake had moved in!")
        npc(NPCs.REINN_3932, "It's made a nest out of all the boxes and barrels.")
        npc(NPCs.ARMOD_3930, "I don't care about the plan. If you can get rid of that sea snake, we'll be really grateful to you.")
        npc(ChatAnim.SAD, NPCs.ARMOD_3930, "We can't even get out of these dungeons while it's there.")
        npc(ChatAnim.SAD, NPCs.HILD_3929, "I agree with him. I want to go back home.")
        npc(ChatAnim.SAD, NPCs.HILD_3929, "It's cold here, we've got no food, and we can't go back to the town.")
        npc(NPCs.SIGNY_3928, "Not after we got drunk and then didn't pay our bill.")
        npc(ChatAnim.ASKING, NPCs.ARMOD_3930, "So, will you get rid of that sea snake?")
        player("Of course. I was going to do that anyway.")
        npc(ChatAnim.HAPPY, NPCs.ARMOD_3930, "Thank you so much. You've saved us from the brink of death.")
        npc(ChatAnim.ASKING, NPCs.ARMOD_3930, "Could I ask you for one more thing?")
        player(ChatAnim.ASKING, "What is it?")
        npc(ChatAnim.WORRIED, NPCs.ARMOD_3930, "PLEASE don't tell my father how badly we messed up.")
        exec { player, _ -> RoyalTrouble.advance(player, VB_MISC, M_KIDS) }
    }

    private fun title(): String = player?.let { RoyalTrouble.partnerTitle(it) } ?: "prince"
}

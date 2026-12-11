package content.quest.toweroflife

import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/**
 * The top of the tower when you follow the alchemists up: they bring the Homunculus to life in the cage you finished,
 * it turns on them and they flee (the transcript's "Going to the top of the tower", word for word). Played in a copy
 * of the tower's region; you are left at the top with the stage at [TowerOfLife.CREATED].
 */
class CreationCutscene(player: Player) : Cutscene(player) {

    companion object {
        const val REGION = 10546
        private const val PLAYER = -1
        private const val EFFIGY = TolNpc.EFFIGY_STILL
        private const val TRANSMUTE = TolNpc.TRANSMUTE_STILL
        private const val CURRENCY = TolNpc.CURRENCY_STILL
        private const val HOMUNCULUS = TolNpc.HOMUNCULUS_CAGED

        /** The scene's lines in order: speaker (PLAYER for you), expression, text. */
        private val LINES: List<Triple<Int, FacialExpression, String>> = listOf(
            Triple(PLAYER, FacialExpression.AMAZED, "What on Gielinor is..."),
            Triple(EFFIGY, FacialExpression.HAPPY, "It is time, my friends! The culmination of our work is complete!"),
            Triple(TRANSMUTE, FacialExpression.HAPPY, "Long time indeed!"),
            Triple(CURRENCY, FacialExpression.HAPPY, "Many hours we have worked!"),
            Triple(EFFIGY, FacialExpression.HAPPY, "A great many years of planning and preparation has brought us here, my fellow alchemists. Now we have... The Tower of Life! We can already create gold, we can already transform matter from one thing to"),
            Triple(EFFIGY, FacialExpression.HAPPY, "another, and now we have the ability to create life itself! We owe much to the power of Guthix, for without the life essence he left below ground, we would never have been able to bring this tower alive!"),
            Triple(PLAYER, FacialExpression.SCARED, "They're insane!"),
            Triple(EFFIGY, FacialExpression.HAPPY, "It begins! The first day of creation!"),
            // 8: the creation
            Triple(EFFIGY, FacialExpression.AMAZED, "It worked!"),
            Triple(CURRENCY, FacialExpression.HAPPY, "Marvellous!"),
            Triple(PLAYER, FacialExpression.AMAZED, "How is this possible?"),
            Triple(CURRENCY, FacialExpression.HAPPY, "It's alive!"),
            Triple(EFFIGY, FacialExpression.HAPPY, "We did it. A Homunculus!"),
            Triple(TRANSMUTE, FacialExpression.HAPPY, "Beautiful."),
            // 14: its first words, overhead
            Triple(TRANSMUTE, FacialExpression.AMAZED, "It can talk! A real success."),
            Triple(HOMUNCULUS, FacialExpression.SAD, "Where me? Skin burn...arrgh...eyes hurt...let me go!"),
            Triple(CURRENCY, FacialExpression.HAPPY, "Excellent, it can feel! It's self-aware. This is really a great day."),
            Triple(HOMUNCULUS, FacialExpression.SCARED, "Whyeee cage? Argh...please help me! Graaahhh!"),
            Triple(PLAYER, FacialExpression.ANGRY, "This is terrible, you must do something!"),
            Triple(EFFIGY, FacialExpression.HAPPY, "Ah, it's our helper. Thank you for fixing the tower; we will reward you greatly."),
            Triple(PLAYER, FacialExpression.ANGRY, "I don't want a reward, just let it go. Can't you see it's in pain?"),
            Triple(EFFIGY, FacialExpression.NEUTRAL, "Don't worry. It has no soul; it has no worth."),
            Triple(TRANSMUTE, FacialExpression.NEUTRAL, "Yes, it's just an experiment in alchemy."),
            Triple(CURRENCY, FacialExpression.NEUTRAL, "The creature must be grateful for his creation."),
            Triple(HOMUNCULUS, FacialExpression.ANGRY, "You create hurt. Not fair, let me free!"),
            Triple(CURRENCY, FacialExpression.ANGRY, "Silence, creature!"),
            Triple(EFFIGY, FacialExpression.ANGRY, "Yes, be still and quit your moaning."),
            Triple(HOMUNCULUS, FacialExpression.ANGRY, "No, mean, nasty peoples."),
            Triple(EFFIGY, FacialExpression.ANGRY, "Shut up, you pathetic being."),
            Triple(HOMUNCULUS, FacialExpression.FURIOUS, "Arghh! Let me go!"),
            Triple(EFFIGY, FacialExpression.ANGRY, "Don't make us hurt you."),
            Triple(PLAYER, FacialExpression.ANGRY, "Stop this! Let it go!"),
            Triple(HOMUNCULUS, FacialExpression.FURIOUS, "So horrible beings. Daarrrr!"),
            Triple(PLAYER, FacialExpression.WORRIED, "It's getting angry."),
            Triple(EFFIGY, FacialExpression.ANGRY, "You should know your place, adventurer. This is no concern of yours now."),
            Triple(CURRENCY, FacialExpression.NEUTRAL, "You should be satisfied and leave. Then we can begin our experiments."),
            Triple(PLAYER, FacialExpression.WORRIED, "Not wise."),
            Triple(HOMUNCULUS, FacialExpression.FURIOUS, "Arghhh!"),
            // 38: the sparks
            Triple(EFFIGY, FacialExpression.SCARED, "Oh no..."),
            Triple(TRANSMUTE, FacialExpression.SCARED, "Get out of the tower before it's too late!"),
            Triple(CURRENCY, FacialExpression.SCARED, "Run away!"),
            Triple(EFFIGY, FacialExpression.SCARED, "Flee for your lives!"),
        )
        private const val CREATION = 8
        private const val OVERHEAD = 14
        private const val SPARKS = 38
    }

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(REGION)
        addNPC(EFFIGY, 25, 15, Direction.NORTH, 3)
        addNPC(TRANSMUTE, 22, 18, Direction.EAST, 3)
        addNPC(CURRENCY, 27, 18, Direction.WEST, 3)
    }

    override fun runStage(stage: Int) {
        // stage 0 sets the scene; stages 1.. are the lines, with the creation, the overhead cry and the sparks between
        when (stage) {
            0 -> {
                teleport(player, 24, 21, 3)
                moveCamera(24, 25, 700, 100)
                rotateCamera(25, 18, 300, 100)
                timedUpdate(2)
                return
            }
            CREATION + 1 -> {
                for (id in intArrayOf(EFFIGY, TRANSMUTE, CURRENCY)) getNPC(id)?.animate(Animation(TolAnim.MAGE_READY))
                getObject(24, 17, 3)?.let { animateScenery(player, it, TolAnim.CAGE_SURROUND) }
                addNPC(HOMUNCULUS, 24, 17, Direction.SOUTH, 3)
                getNPC(HOMUNCULUS)?.let { it.animate(Animation(TolAnim.HOMUNCULUS_SUMMON)); it.graphics(Graphics(TolAnim.GFX_MAGIC)) }
                timedUpdate(4, CREATION + 101)
                return
            }
            OVERHEAD + 1 -> {
                getNPC(HOMUNCULUS)?.let { sendChat(it, "Nwwooo! Whyyy? Where meee? Glarrraaa.") }
                timedUpdate(3, OVERHEAD + 101)
                return
            }
            SPARKS + 1 -> {
                getNPC(HOMUNCULUS)?.let { it.animate(Animation(TolAnim.HOMUNCULUS_MAGIC)); it.graphics(Graphics(TolAnim.GFX_MAGIC)) }
                for (id in intArrayOf(EFFIGY, TRANSMUTE, CURRENCY)) getNPC(id)?.graphics(Graphics(TolAnim.GFX_MAGIC))
                shakeCamera(CameraShakeType.TRUCK, 2, 6, 128, 4)
                timedUpdate(3, SPARKS + 101)
                return
            }
            LINES.size + 101 -> {
                for (id in intArrayOf(EFFIGY, TRANSMUTE, CURRENCY)) getNPC(id)?.let { move(it, 23, 21) }
                timedUpdate(4)
                return
            }
            LINES.size + 102 -> {
                for (id in intArrayOf(EFFIGY, TRANSMUTE, CURRENCY)) getNPC(id)?.let { poofClear(it) }
                resetCamera()
                playerDialogueUpdate(FacialExpression.THINKING, "They've run away. I must go confront those alchemists downstairs.")
                return
            }
            LINES.size + 103 -> {
                end(fade = false) { TowerOfLife.setStage(player, TowerOfLife.CREATED) }
                return
            }
        }
        // A line: stages 1..LINES.size, and the same lines resumed after each interlude (101 + index)
        val index = if (stage > 100) stage - 101 else stage - 1
        val (who, face, text) = LINES[index]
        val next = { updateStage(if (index + 1 == LINES.size) LINES.size + 101 else if (index + 1 in intArrayOf(CREATION, OVERHEAD, SPARKS)) index + 2 else index + 102) }
        if (who == PLAYER) playerDialogueUpdate(face, text, next) else dialogueUpdate(who, face, text, next)
    }
}

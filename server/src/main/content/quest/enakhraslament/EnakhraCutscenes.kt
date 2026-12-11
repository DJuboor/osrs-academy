package content.quest.enakhraslament

import content.data.Quests
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS_SKELETON
import content.quest.enakhraslament.EnakhrasLament.Companion.BIG_BONEGUARD
import content.quest.enakhraslament.EnakhrasLament.Companion.ENAKHRA
import content.quest.enakhraslament.EnakhrasLament.Companion.ENAKHRA_SKELETON
import content.quest.enakhraslament.EnakhrasLament.Companion.KNIGHT
import content.quest.enakhraslament.EnakhrasLament.Companion.SKELETON
import content.quest.enakhraslament.EnakhrasLament.Companion.set
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.update.flag.context.Graphics

/** The temple's region: every flashback and the ending play in a private copy of it. */
private const val TEMPLE_REGION = 12433

/**
 * The statue drops through the quarry floor: the head goes on, the statue sinks through the cache's falling frames into
 * a hole, Lazim pushes the player in after it, and the player wakes in the temple beside the fallen statue.
 */
class StatueFallCutscene(player: Player) : Cutscene(player) {
    private val head = EnakhrasLament.choice(player)

    override fun setup() {
        setExit(EnakhrasLament.free(EnakhrasLament.TEMPLE_LANDING))
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                removeItem(player, EnakhrasLament.HEADS[head])
                set(player, EnakhrasLament.VB_STATUE, 4 + head)
                moveCamera(53, 40, 500)
                rotateCamera(53, 45, 300)
                timedUpdate(3)
            }
            1 -> { set(player, EnakhrasLament.VB_STATUE, 12 + head); shakeCamera(core.api.utils.CameraShakeType.PEDESTAL, 0, 3, 128, 2); timedUpdate(2) }
            2 -> { set(player, EnakhrasLament.VB_STATUE, 20 + head); timedUpdate(2) }
            3 -> {
                set(player, EnakhrasLament.VB_STATUE, 28)
                resetCamera()
                sendMessage(player, "The statue breaks through the ground.")
                playerDialogueUpdate(FacialExpression.WORRIED, "What's going on?")
            }
            4 -> {
                findLocalNPC(player, EnakhrasLament.LAZIM_QUARRY)?.let { face(it, player, 3); it.animate(core.game.world.update.flag.context.Animation(PUSH_ANIM)) }
                sendMessage(player, "Lazim pushes you into the hole.")
                fadeToBlack()
                timedUpdate(6)
            }
            5 -> playerDialogueUpdate(FacialExpression.SAD, "Ow!")
            6 -> playerDialogueUpdate(FacialExpression.SAD, "Ouch!")
            7 -> playerDialogueUpdate(FacialExpression.ANGRY, "Argh, my duodenum!")
            8 -> end {
                EnakhrasLament.setStage(player, EnakhrasLament.IN_TEMPLE)
                set(player, EnakhrasLament.VB_LAZIM_WHERE, 1)
                removeAttribute(player, EnakhrasLament.ATTR_HEAD_OK)
                player.musicPlayer.unlock(EnakhrasLament.LAMENT_MUSIC)
                sendPlayerDialogue(player, "Ow... Lazim has some explaining to do!", FacialExpression.ANGRY)
            }
        }
    }

    companion object { const val PUSH_ANIM = 832 }
}

/**
 * A limb in its lock gives the player a headache and a grey vision of the temple's past: [door] 0 the north door (right
 * arm), 1 the north-west (left leg), 2 the south-west (left arm), 3 the south-east (right leg).
 */
class FlashbackCutscene(player: Player, private val door: Int) : Cutscene(player) {
    private val local = (player.location.x and 63) to (player.location.y and 63)

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(TEMPLE_REGION)
        val (x, y) = local
        when (door) {
            0 -> addNPC(ENAKHRA, x + 2, y, Direction.WEST)
            1 -> {
                addNPC(ENAKHRA, x + 3, y, Direction.WEST)
                for (i in 0 until 4) addNPC(KNIGHT, x - 1, y - 2 + i, Direction.EAST)
            }
            2 -> { addNPC(ENAKHRA, x + 2, y, Direction.WEST); addNPC(AKTHANAKOS, x + 2, y + 2, Direction.SOUTH) }
            else -> addNPC(ENAKHRA, x + 2, y, Direction.WEST)
        }
    }

    override fun runStage(stage: Int) {
        val (x, y) = local
        when (door) {
            0 -> when (stage) {
                0 -> { teleport(player, x, y); moveCamera(x - 3, y - 3, 400); rotateCamera(x + 2, y); timedUpdate(2) }
                1 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "At last, it's complete. A temple fit for my lord.")
                else -> finish()
            }
            1 -> when (stage) {
                0 -> { teleport(player, x, y); moveCamera(x - 3, y - 4, 450); rotateCamera(x + 1, y); timedUpdate(2) }
                1 -> dialogueUpdate(KNIGHT, FacialExpression.ANGRY, "All right, men, destroy that evil sorceress... and her temple with her!")
                2 -> dialogueUpdate(ENAKHRA, FacialExpression.ANGRY, "You will never have this temple - it belongs to my lord!")
                3 -> {
                    getNPC(ENAKHRA)?.animate(core.game.world.update.flag.context.Animation(CAST_ANIM))
                    getNPCs(KNIGHT).take(3).forEach { it.graphics(Graphics(KILL_GFX)); it.animate(core.game.world.update.flag.context.Animation(DEATH_ANIM)) }
                    timedUpdate(3)
                }
                4 -> { getNPCs(KNIGHT).take(3).forEach { it.clear() }; dialogueUpdate(KNIGHT, FacialExpression.SCARED, "F-for Avarrocka!") }
                5 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "Ah ha ha ha ha!")
                6 -> { getNPC(ENAKHRA)?.animate(core.game.world.update.flag.context.Animation(CAST_ANIM)); getNPCs(KNIGHT).lastOrNull()?.graphics(Graphics(FREEZE_GFX)); timedUpdate(2) }
                7 -> dialogueUpdate(KNIGHT, FacialExpression.SCARED, "Aaaaaargh!")
                else -> finish()
            }
            2 -> when (stage) {
                0 -> { teleport(player, x, y); moveCamera(x - 3, y - 3, 400); rotateCamera(x + 2, y + 1); timedUpdate(2) }
                1 -> dialogueUpdate(AKTHANAKOS, FacialExpression.ASKING, "Well, why would Zamorak want a temple? You said he needed weapons instead.")
                2 -> dialogueUpdate(ENAKHRA, FacialExpression.SAD, "I wish I'd never supported him.")
                3 -> dialogueUpdate(AKTHANAKOS, FacialExpression.ASKING, "So you've seen sense? You'll join our side?")
                4 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "Of course.")
                5 -> { getNPC(AKTHANAKOS)?.let { move(it, x + 2, y + 7) }; timedUpdate(4) }
                6 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "Heh heh heh...")
                else -> finish()
            }
            else -> when (stage) {
                0 -> { teleport(player, x, y); moveCamera(x - 3, y - 3, 400); rotateCamera(x + 2, y); timedUpdate(2) }
                1 -> dialogueUpdate(ENAKHRA, FacialExpression.THINKING, "Surely this would make a good weapon...")
                2 -> {
                    getNPC(ENAKHRA)?.animate(core.game.world.update.flag.context.Animation(CAST_ANIM))
                    addNPC(SKELETON, x + 1, y + 1, Direction.SOUTH)
                    timedUpdate(3)
                }
                3 -> { getNPC(SKELETON)?.animate(core.game.world.update.flag.context.Animation(DEATH_ANIM)); timedUpdate(2) }
                4 -> { getNPC(SKELETON)?.clear(); dialogueUpdate(ENAKHRA, FacialExpression.ANGRY, "No, no! Curse it, that doesn't work!") }
                else -> finish()
            }
        }
    }

    private fun finish() = end { resetCamera() }

    companion object {
        const val CAST_ANIM = 811
        const val DEATH_ANIM = 836
        const val KILL_GFX = 76
        const val FREEZE_GFX = 369
    }
}

/** The camel head in the pedestal: Enakhra's betrayal of Akthanakos, who is frozen into a Boneguard. */
class PedestalCutscene(player: Player) : Cutscene(player) {
    private val local = (player.location.x and 63) to (player.location.y and 63)

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(TEMPLE_REGION)
        val (x, y) = local
        addNPC(ENAKHRA, x + 2, y + 1, Direction.WEST, 1)
        addNPC(AKTHANAKOS, x - 1, y + 2, Direction.EAST, 1)
    }

    override fun runStage(stage: Int) {
        val (x, y) = local
        when (stage) {
            0 -> { teleport(player, x, y, 1); moveCamera(x - 3, y - 3, 400); rotateCamera(x, y + 1); timedUpdate(2) }
            1 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "But it's still a nice temple, isn't it?")
            2 -> dialogueUpdate(AKTHANAKOS, FacialExpression.ASKING, "Wait... What is this?")
            3 -> dialogueUpdate(ENAKHRA, FacialExpression.HAPPY, "Ha ha ha. You believed me, didn't you?")
            4 -> dialogueUpdate(ENAKHRA, FacialExpression.ANGRY, "I would never desert my lord!")
            5 -> {
                getNPC(ENAKHRA)?.animate(core.game.world.update.flag.context.Animation(FlashbackCutscene.CAST_ANIM))
                getNPC(AKTHANAKOS)?.let { it.graphics(Graphics(FlashbackCutscene.FREEZE_GFX)); transformNpc(it, BIG_BONEGUARD, 20) }
                timedUpdate(4)
            }
            else -> end {
                resetCamera()
                EnakhrasLament.setStage(player, EnakhrasLament.PUZZLES)
                set(player, EnakhrasLament.VB_LAZIM_WHERE, 2)
            }
        }
    }
}

/** Akthanakos and Enakhra take their skeleton forms and leave for the north: the quest ends. */
class FinalCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(TEMPLE_REGION)
        addNPC(ENAKHRA, 32, 6, Direction.NORTH, 1)
        addNPC(AKTHANAKOS, 33, 17, Direction.SOUTH, 1)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { teleport(player, 33, 15, 1); moveCamera(28, 8, 600); rotateCamera(33, 12); timedUpdate(2) }
            1 -> dialogueUpdate(ENAKHRA, FacialExpression.ANGRY, "After so many years, why didn't you just give up?")
            2 -> dialogueUpdate(ENAKHRA, FacialExpression.ANGRY, "Now my lord will punish you for destroying his weapon.")
            3 -> dialogueUpdate(AKTHANAKOS, FacialExpression.HAPPY, "Ha ha... in that case, I'm sure lord Zaros will be happy to intervene.")
            4 -> {
                getNPC(ENAKHRA)?.let { transformNpc(it, ENAKHRA_SKELETON, 30) }
                getNPC(AKTHANAKOS)?.let { transformNpc(it, AKTHANAKOS_SKELETON, 30) }
                timedUpdate(3)
            }
            5 -> dialogueUpdate(ENAKHRA_SKELETON, FacialExpression.ANGRY, "I'll be waiting for you in the north, Akthanakos.")
            6 -> dialogueUpdate(AKTHANAKOS_SKELETON, FacialExpression.HAPPY, "It'll be a pleasure to fight you once more...")
            7 -> {
                getNPC(ENAKHRA)?.graphics(Graphics(TELE_GFX))
                getNPC(AKTHANAKOS)?.graphics(Graphics(TELE_GFX))
                timedUpdate(3)
            }
            8 -> { clearNPCs(); timedUpdate(2) }
            else -> end {
                resetCamera()
                if (!isQuestComplete(player, Quests.ENAKHRAS_LAMENT)) finishQuest(player, Quests.ENAKHRAS_LAMENT)
            }
        }
    }

    companion object { const val TELE_GFX = 110 }
}

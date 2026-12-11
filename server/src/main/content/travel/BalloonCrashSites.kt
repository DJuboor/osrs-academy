package content.travel

import core.api.MapArea
import core.api.closeInterface
import core.api.closeOverlay
import core.api.closeTabInterface
import core.api.delayScript
import core.api.face
import core.api.getAttribute
import core.api.getRegionBorders
import core.api.inBorders
import core.api.openDialogue
import core.api.openOverlay
import core.api.playAudio
import core.api.queueScript
import core.api.removeAttribute
import core.api.sendDialogue
import core.api.sendPlayerDialogue
import core.api.setAttribute
import core.api.stopExecuting
import core.api.teleport
import core.api.unlock
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.MinimapStateContext
import core.net.packet.out.MinimapState
import org.rs09.consts.Components

/**
 * Handles balloon crash site travel and dialogue.
 * @author Edith
 */

object BalloonCrashSites {
    const val CRASH_SITE_REGION_7244 = 7244
    const val SCENERY_OCEAN_PLANK_19126 = 19126
    const val SCENERY_WOODLAND_DIRT_19125 = 19125

    const val NPC_OCEAN_AUGUSTE_5051 = 5051
    const val NPC_WOODLAND_AUGUSTE_5052 = 5052

    private const val SOUND_CRASH_3244 = 3244
    private const val RENDER_ANIMATION_SWIM_188 = 188

    private val OCEAN_CRASH_LANDING = Location.create(1805, 4889, 0)
    private val OCEAN_CRASH_FACE_LOCATION = Location.create(1804, 4889, 0)
    private val OCEAN_CRASH_EXIT = Location.create(2867, 3368, 0)
    private val OCEAN_CRASH_EXIT_FACE_LOCATION = Location.create(2866, 3368, 0)

    private val WOODLAND_CRASH_LANDING = Location.create(1844, 4920, 0)
    private val WOODLAND_CRASH_FACE_LOCATION = Location.create(1843, 4921, 0)
    private val WOODLAND_FALADOR_EXIT = Location.create(3068, 3358, 0)
    private val WOODLAND_FALADOR_EXIT_FACE_LOCATION = Location.create(3068, 3357, 0)
    private val WOODLAND_ARDOUGNE_EXIT = Location.create(2625, 3243, 0)
    private val WOODLAND_ARDOUGNE_EXIT_FACE_LOCATION = Location.create(2625, 3242, 0)

    private const val ATTRIBUTE_WOODLAND_EXIT = "/save:enlightenedjourney_woodland_crash_exit"

    enum class WoodlandExit {
        FALADOR,
        ARDOUGNE
    }


    fun returnToEntrana(player: Player) {
        val exit = Location.create(player.location)
        fadeTransition(player) {
            closeFlightInterface(player)
            teleport(player, exit)
            sendDialogue(player, "You bail, but land safely on Entrana.")
        }
    }

    fun crashAtOceanSite(player: Player) {
        playAudio(player, SOUND_CRASH_3244)
        fadeTransition(player) {
            closeFlightInterface(player)
            teleport(player, OCEAN_CRASH_LANDING)
            oceanSwimmingAnimation(player)
            face(player, OCEAN_CRASH_FACE_LOCATION)
            sendDialogue(player, "The balloon crashes.")
        }
    }

    fun leaveOceanCrashSite(player: Player) {
        player.appearance.setAnimations()
        player.appearance.sync()
        teleport(player, OCEAN_CRASH_EXIT)
        face(player, OCEAN_CRASH_EXIT_FACE_LOCATION)
        sendDialogue(player, "You manage to swim back to shore.")
    }

    fun oceanSwimmingAnimation(player: Player) {
        player.appearance.setAnimations(Animation(RENDER_ANIMATION_SWIM_188))
        player.appearance.sync()
    }

    fun crashAtWoodlandSite(player: Player, exit: WoodlandExit) {
        playAudio(player, SOUND_CRASH_3244)
        setAttribute(player, ATTRIBUTE_WOODLAND_EXIT, exit.name)
        fadeTransition(player) {
            closeFlightInterface(player)
            teleport(player, WOODLAND_CRASH_LANDING)
            face(player, WOODLAND_CRASH_FACE_LOCATION)
            sendDialogue(player, "The balloon crashes.")
        }
    }

    fun leaveWoodlandCrashSite(player: Player) {
        val exit = getWoodlandExit(player)
        fadeTransition(player, fadeToBlack = true) {
            when (exit) {
                WoodlandExit.FALADOR -> {
                    teleport(player, WOODLAND_FALADOR_EXIT)
                    face(player, WOODLAND_FALADOR_EXIT_FACE_LOCATION)
                    sendPlayerDialogue(player, "The crash must have really sent us off course; I'm near Falador!")
                }

                WoodlandExit.ARDOUGNE -> {
                    teleport(player, WOODLAND_ARDOUGNE_EXIT)
                    face(player, WOODLAND_ARDOUGNE_EXIT_FACE_LOCATION)
                    // academy: no transcript has the Ardougne exit's line; it mirrors the Falador one
                    sendPlayerDialogue(player, "The crash must have really sent us off course; I'm near Ardougne!")
                }
            }
            removeAttribute(player, ATTRIBUTE_WOODLAND_EXIT)
        }
    }

    private fun getWoodlandExit(player: Player): WoodlandExit {
        return when (getAttribute(player, ATTRIBUTE_WOODLAND_EXIT, WoodlandExit.FALADOR.name)) {
            WoodlandExit.ARDOUGNE.name -> WoodlandExit.ARDOUGNE
            else -> WoodlandExit.FALADOR
        }
    }

    private fun closeFlightInterface(player: Player) {
        closeInterface(player)
        closeTabInterface(player)
        player.interfaceManager.restoreTabs()
        PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, 0))
    }

    private fun fadeTransition(player: Player, fadeToBlack: Boolean = false, whileBlack: () -> Unit) {
        if (fadeToBlack) {
            player.lock()
            openOverlay(player, Components.FADE_TO_BLACK_120)
            queueScript(player, 4, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> {
                        whileBlack()
                        closeOverlay(player)
                        openOverlay(player, Components.FADE_FROM_BLACK_170)
                        return@queueScript delayScript(player, 3)
                    }

                    else -> {
                        closeOverlay(player)
                        unlock(player)
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return
        }
        whileBlack()
        closeOverlay(player)
        openOverlay(player, Components.FADE_FROM_BLACK_170)
        queueScript(player, 3, QueueStrength.SOFT) {
            closeOverlay(player)
            unlock(player)
            return@queueScript stopExecuting(player)
        }
    }
}

class BalloonCrashSiteListener : InteractionListener, MapArea {
    override fun defineListeners() {
        on(BalloonCrashSites.SCENERY_OCEAN_PLANK_19126, IntType.SCENERY, "use") { player, _ ->
            openDialogue(player, BalloonCrashExitDialogue("You climb onto the plank and swim to shore.") {
                BalloonCrashSites.leaveOceanCrashSite(it)
            })
            return@on true
        }

        on(BalloonCrashSites.SCENERY_WOODLAND_DIRT_19125, IntType.SCENERY, "leave") { player, _ ->
            openDialogue(player, BalloonCrashExitDialogue("You walk away from the crash site.") {
                BalloonCrashSites.leaveWoodlandCrashSite(it)
            })
            return@on true
        }

        on(BalloonCrashSites.NPC_OCEAN_AUGUSTE_5051, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, BalloonCrashDialogue(), node.asNpc())
            return@on true
        }

        on(BalloonCrashSites.NPC_WOODLAND_AUGUSTE_5052, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, BalloonCrashDialogue(), node.asNpc())
            return@on true
        }

    }

    override fun areaEnter(entity: Entity) {
        if (entity !is Player || !inBorders(entity, 1795, 4883, 1810, 4898)) return

        queueScript(entity, 0, QueueStrength.SOFT) {
            BalloonCrashSites.oceanSwimmingAnimation(entity)
            return@queueScript stopExecuting(entity)
        }
    }

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(getRegionBorders(BalloonCrashSites.CRASH_SITE_REGION_7244))
    }

    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(ZoneRestriction.TELEPORT)
    }
}

/** Displays a crash site exit message and continues the exit after the player clicks Continue. */
private class BalloonCrashExitDialogue(private val message: String, private val onContinue: (Player) -> Unit) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> sendDialogue(player!!, message).also { stage++ }
            1 -> {
                val player = player!!
                end()
                onContinue(player)
            }
        }
    }
}

class BalloonCrashDialogue : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(BalloonCrashSites.NPC_OCEAN_AUGUSTE_5051)

        exec { player, npc ->
            when (npc.id) {
                BalloonCrashSites.NPC_OCEAN_AUGUSTE_5051 -> loadLabel(player, "ocean_crash")
                BalloonCrashSites.NPC_WOODLAND_AUGUSTE_5052 -> loadLabel(player, "woodland_crash")
            }
        }

        label("ocean_crash")
            npc(FacialExpression.SCARED, "Great Scott! Ocean! Ahhh!")
            player(FacialExpression.SCARED, "What happened?")
            npc(FacialExpression.SCARED, "Crashed, off course. Ocean! Oh dear... I feel very...")
            player(FacialExpression.ASKING, "Contemplative? Concerned for your life? Desperate?")
            npc(FacialExpression.SCARED, "No...more along the lines of ill...You might want to swim away now. Use the plank...")
            player(FacialExpression.SCARED, "How are you going to get back? What about the balloon?")
            npc(FacialExpression.THINKING, "I'm sure a fishing trawler will come by and give me a lift. Don't worry, I shall return.")

        label("woodland_crash")
            npc(FacialExpression.ANGRY, "Well, that didn't go as planned.")
            player("So what now? How will we get the balloon back?")
            npc(FacialExpression.SAD, "I'll have to get one of the monks to come pick it up. You head back on your own; just follow the path. I'll meet you back at Entrana.")
    }
}
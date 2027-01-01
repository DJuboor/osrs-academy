package content.quest.icthlarinslittlehelper

import content.quest.TranscriptDialogue
import content.quest.ratcatchers.Ratcatchers
import core.api.*
import core.api.utils.PlayerCamera
import core.game.activity.Cutscene
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/*
 * The quest's scenes: the Wanderer's spell, the ceremony she breaks into, Icthlarin by the ladder, and what the cat
 * saw. Who stands where, what moves and how long it takes are from recordings of the live game.
 */

/** "Don't blink...": the dark, and a strange city. */
object Hypnosis {
    private val AWAKENING: Location = Location.create(3294, 2782, 0)
    private const val KNEEL = 1332
    private const val HYPNOTIZED = 384

    fun start(player: Player) {
        val s = Steps.begin(player) ?: return
        registerLogoutListener(player, LOGOUT) { arrive(it); it.location = AWAKENING }
        IcthlarinTalk.pickUpCat(player)
        I.setStage(player, I.HYPNOTISED)
        playAudio(player, IcthlarinSounds.HYPNOTISE)
        Screen.toBlack(player)
        player.musicPlayer.unlock(HYPNOTIZED, true)
        s.after(1) { Screen.minimap(player, false) }
        s.after(5) {
            clearLogoutListener(player, LOGOUT)
            arrive(player)
            teleport(player, AWAKENING)
        }
        s.after(7) { player.faceLocation(AWAKENING.transform(Direction.SOUTH)) }
        s.after(8) { player.animator.forceAnimation(Animation(KNEEL)) }
        s.after(9) { Screen.minimap(player, true); Screen.fromBlack(player) }
        s.after(11) { s.done(); IcthlarinTalk.play(player, IcthlarinTalk.ARRIVAL) }
    }

    /** What she has taken and given, all at once: nobody is left half way. */
    fun arrive(player: Player) {
        if (I.stage(player) >= I.AWOKE) return
        IcthlarinListeners.chooseJar(player)
        val slot = player.inventory.getSlot(Item(I.WATERSKIN_4))
        if (slot >= 0) replaceSlot(player, slot, Item(I.jar(player))) else addItemOrDrop(player, I.jar(player))
        removeItem(player, I.TINDERBOX)
        I.setStage(player, I.AWOKE)
        PyramidMemory.refresh(player)
    }
    private const val LOGOUT = "icthlarin-hypnosis"
}

/** The eastern chamber on the day of the ceremony: who stands there, and what becomes of it. */
object Ceremony {
    private const val HIGH_PRIEST = 1986
    private const val PRIEST = 1988
    private val WANDERER_TILE: Location = Location.create(3308, 9197, 0)
    private const val ATTR_ON = "icthlarin:ceremony"

    private fun cast(player: Player, id: Int) = PyramidMemory.visit(player)?.npcs?.filter { it.isActive && it.id == id }.orEmpty()
    private fun victim(player: Player) = cast(player, PRIEST).firstOrNull { PyramidMemory.real(player, it.location) == IcthlarinFoes.PRIEST_TILE }
    fun playing(player: Player) = getAttribute(player, ATTR_ON, false)

    /** The priests take their places once the symbol is made, until the player leaves them to their work. */
    fun gather(player: Player, v: PyramidMemory.Visit) {
        val stage = I.stage(player)
        if (v.flashback || stage !in I.HAVE_SYMBOL..I.LEAVE_CHAMBER) return
        PyramidMemory.spawn(v, HIGH_PRIEST, Location.create(3308, 9195, 0), Direction.WEST)
        PyramidMemory.spawn(v, PRIEST, Location.create(3307, 9193, 0), Direction.NORTH)
        PyramidMemory.spawn(v, PRIEST, Location.create(3304, 9193, 0), Direction.NORTH)
        if (stage < I.POSSESSED) PyramidMemory.spawn(v, PRIEST, IcthlarinFoes.PRIEST_TILE, Direction.EAST)
    }

    /** The player is through the door: the camera on the room, then the lines at the player's own pace. */
    fun start(player: Player) {
        val s = Steps.begin(player) ?: return
        setAttribute(player, ATTR_ON, true)
        Screen.minimap(player, false)
        player.interfaceManager.removeTabs(*TABS)
        val camera = PlayerCamera(player)
        val from = PyramidMemory.inst(player, Location.create(3297, 9191, 0))
        val to = PyramidMemory.inst(player, Location.create(3310, 9197, 0))
        camera.panTo(from.x, from.y, 520, 100)
        camera.rotateTo(to.x, to.y, 320, 100)
        s.after(2) { IcthlarinTalk.scene(player, IcthlarinTalk.CEREMONY) { ends(s) } }
    }

    /** "(The wanderer teleports into the chamber)" */
    fun wandererComes(player: Player) {
        val v = PyramidMemory.visit(player) ?: return
        PyramidMemory.spawn(v, IcthlarinListeners.WANDERER, WANDERER_TILE, Direction.WEST).graphics(Graphics(IcthlarinFoes.APPARITION))
        playAudio(player, IcthlarinSounds.QUICK_TELEPORT)
    }

    /** "You are now mine." */
    fun possession(player: Player) { victim(player)?.transform(IcthlarinListeners.POSSESSED_PRIEST) }

    /** "(The Devourer teleports away)" */
    fun wandererGoes(player: Player) {
        val her = cast(player, IcthlarinListeners.WANDERER).firstOrNull() ?: return
        her.graphics(Graphics(IcthlarinFoes.APPARITION, 0, 20))
        playAudio(player, IcthlarinSounds.QUICK_TELEPORT, 20)
        runWorldTask(2) { if (her.isActive) her.clear() }
    }

    private fun ends(s: Steps) {
        val player = s.player
        if (!playing(player)) return
        over(player)
        s.done()
        if (!PyramidMemory.inPyramid(player)) return
        cast(player, IcthlarinListeners.WANDERER).forEach { it.clear() }
        PyramidMemory.visit(player)?.npcs?.firstOrNull { it.isActive && it.id == IcthlarinListeners.POSSESSED_PRIEST }?.clear()
        I.setStage(player, I.POSSESSED)
        IcthlarinFoes.possessedPriest(player)
    }

    /** The screen as it was, however the scene ended. */
    fun over(player: Player) {
        if (!playing(player)) return
        removeAttribute(player, ATTR_ON)
        player.interfaceManager.restoreTabs()
        Screen.minimap(player, true)
        PlayerCamera(player).reset()
    }

    val TABS = IntArray(15) { it }
}

/** The last memory: who was waiting by the ladder that night. */
object LastFlashback {
    private val PLAYER_TILE: Location = Location.create(3282, 9171, 0)
    private val ICTHLARIN_TILE: Location = Location.create(3274, 9171, 0)
    private const val ATTR_ON = "icthlarin:last-flashback"

    fun start(player: Player) {
        val s = Steps.begin(player) ?: return
        Screen.box(player, IlhBook.box(IcthlarinTalk.FLASHBACK_4))
        s.after(3) {
            closeDialogue(player)
            playAudio(player, IcthlarinSounds.HYPNOTISE)
            Screen.toBlack(player)
            s.after(3) {
                setAttribute(player, ATTR_ON, true)
                Screen.minimap(player, false)
                player.interfaceManager.removeTabs(*Ceremony.TABS)
                I.setStage(player, I.FLASHBACK_4)
                val v = PyramidMemory.enter(player, PLAYER_TILE, true)
                v.npcs.forEach { it.clear() }
                v.npcs.clear()
                PyramidMemory.spawn(v, IcthlarinListeners.ICTHLARIN, ICTHLARIN_TILE, Direction.EAST)
                s.after(1) {
                    player.faceLocation(PyramidMemory.inst(player, ICTHLARIN_TILE))
                    val camera = PlayerCamera(player)
                    val from = PyramidMemory.inst(player, Location.create(3286, 9169, 0))
                    val to = PyramidMemory.inst(player, Location.create(3277, 9171, 0))
                    camera.panTo(from.x, from.y, 510, 100)
                    camera.rotateTo(to.x, to.y, 110, 100)
                }
                s.after(2) { Screen.fromBlack(player) }
                s.after(5) { Screen.trance(player); IcthlarinTalk.scene(player, IcthlarinTalk.FLASHBACK_4, from = "And what do we have here?", until = "Well I guess that explains") { ends(s) } }
            }
        }
    }

    private fun ends(s: Steps) {
        val player = s.player
        if (!getAttribute(player, ATTR_ON, false)) return
        playAudio(player, IcthlarinSounds.HYPNOTISE)
        Screen.toBlack(player)
        I.setStage(player, I.FREED)
        s.after(3) {
            s.done()
            PyramidMemory.leave(player)
            heal(player, 99)
            val t = Steps.begin(player) ?: return@after
            t.after(2) {
                t.done()
                over(player)
                Screen.fromBlack(player)
                IcthlarinTalk.play(player, IcthlarinTalk.FLASHBACK_4, from = "Well I guess that explains")
            }
        }
    }

    fun over(player: Player) {
        if (!getAttribute(player, ATTR_ON, false)) return
        removeAttribute(player, ATTR_ON)
        player.interfaceManager.restoreTabs()
        Screen.minimap(player, true)
        PlayerCamera(player).reset()
    }
}

/** After the quest, through the amulet of catspeak: the hour at the Wanderer's tent the player has lost. */
class CatspeakCutscene(player: Player) : Cutscene(player) {
    private val wanderer = IcthlarinListeners.WANDERER
    private val cat = I.catNpc(player)
    private val words = IcthlarinTalk.lines(IcthlarinTalk.CAT_TENT).filter { it.kind == 'L' }

    override fun setup() {
        setExit(player.location)
        loadRegion(13100)
        addNPC(wanderer, 51, 33, Direction.SOUTH)
        addNPC(cat, 49, 30, Direction.NORTH_EAST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { playAudio(player, IcthlarinSounds.HYPNOTISE); fadeToBlack(); timedUpdate(5) }
            1 -> { teleport(player, 51, 31); player.faceLocation(base.transform(51, 33, 0)); timedUpdate(2) }
            2 -> {
                moveCamera(47, 28, 380)
                rotateCamera(51, 32, 150)
                fadeFromBlack()
                timedUpdate(4)
            }
            else -> {
                if (stage == 3) openOverlay(player, Screen.TRANCE)
                val line = words.getOrNull(stage - 3) ?: return end {
                    resetCamera()
                    setAttribute(player, I.ATTR_CAT_SCENE, true)
                }
                // the symbol changes hands
                if (line.b.startsWith("Take this symbol")) getNPC(wanderer)?.animate(Animation(881))
                if (line.a == "Player") playerDialogueUpdate(IlhBook.expression(line.b), line.b)
                else dialogueUpdate(wanderer, IlhBook.expression(line.b), line.b)
            }
        }
    }
}

/** Talking to your own cat: with the amulet of catspeak on, it answers. */
class CatTalkListener : InteractionListener {
    companion object {
        /** Every kitten, cat, overgrown, wily and lazy cat and hellcat with a Talk-to option in this cache. */
        val CATS = intArrayOf(761, 762, 763, 764, 765, 766, 768, 769, 770, 771, 772, 773, 774, 775, 776, 777, 778, 779,
            2662, 2663, 2664, 2665, 2666, 2667, 2668, 2669, 2670, 2671, 2672, 2673, 3503, 3504, 3505, 3506, 3507,
            8214, 8215, 8216, 8217, 8218) // Meiyerditch's street cats 4768/4769 talk through Darkness of Hallowvale
        fun wearingAmulet(player: Player) = inEquipment(player, IcthlarinsLittleHelper.CATSPEAK_AMULET) || inEquipment(player, 6544)
    }

    override fun defineListeners() {
        on(CATS, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.tailoftwocats.TwoCatsListeners.cat(player, node as NPC)) return@on true // academy: A Tail of Two Cats' chores
            val pet = node as? content.skill.summoning.Pet
            when {
                pet == null -> sendMessage(player, "The cat ignores you.")
                pet.owner != player -> sendMessage(player, "This is not your cat.")
                !wearingAmulet(player) -> sendNPCDialogue(player, node.id, "Miaow!")
                else -> IcthlarinTalk.cat(player, node)
            }
            return@on true
        }
    }
}

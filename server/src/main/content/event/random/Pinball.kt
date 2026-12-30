package content.event.random


import core.api.*
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.Music
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/**
 * Pinball (2006-2009): the Mysterious Old Man takes the player to a room with five rune pillars and two trolls, Tilt
 * and Flippa, by the exit. Tag the pillar with glowing rings (one point); tag another and the score resets. Ten points
 * and the exit lets the player out with noted cut gems and the Pinball Wizard tune; leaving early, the trolls knock
 * the player back onto the pillars (no damage since Jagex's change). Mandatory: logging out and in puts the player
 * back in a fresh room.
 *
 * Sound: Pinball Wizard plays in the room; every tag makes the pinball tag sound, a scoring post its own pinball
 * sound (the five pinball_pillar sounds, one a post, west to east), and the trolls' swat their troll_pinball sound.
 */
class PinballNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MYSTERIOUS_OLD_MAN_410) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Good afternoon, @name. Would you like to come and play a game of pinball?", "Yes, pinball is fun.", "No thanks.", OptionalEvents.CALLS)

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("Good afternoon ${player.username}, care for a quick game?")
        RandomEventInstance.makeMandatory(player, RandomEvents.PINBALL)
        val dest = Pinball.enter(player)
        kidnapPlayer(this, player, dest) { p, _ ->
            openDialogue(p, PinballOldManDialogue(), NPC(NPCs.MYSTERIOUS_OLD_MAN_410))
        }
    }

    override fun mandatoryInstanceRecapture(player: Player) {
        teleport(player, Pinball.enter(player), TeleportManager.TeleportType.INSTANT)
        sendMessage(player, "You still have to score 10 points by tagging the flashing pillars.")
    }

    override fun talkTo(npc: NPC) {}
}

object Pinball {
    /** Unlit posts as the map places them (odd ids); the even id before each is the same post with glowing rings. */
    private val POSTS = listOf(
        15001 to Location.create(1967, 5046, 0),
        15003 to Location.create(1969, 5049, 0),
        15005 to Location.create(1972, 5050, 0),
        15007 to Location.create(1975, 5049, 0),
        15009 to Location.create(1977, 5046, 0)
    )
    const val EXIT = 15010
    private val START = Location.create(1972, 5043, 0)
    private val TILT_AT = Location.create(1970, 5038, 0)
    private val FLIPPA_AT = Location.create(1972, 5038, 0)
    /** Where the trolls stand a player who tries to leave early, and the pillar line they knock them back to. */
    private val KNOCKBACK = Location.create(1972, 5047, 0)
    const val SCORE_IFACE = 263
    private const val SCORE_CHILD = 1
    const val ATTR_SCORE = "pinball:score"
    private const val ATTR_LIT = "pinball:lit"
    /** Each post's own sound when it scores, in [POSTS] order. */
    val POST_SOUNDS = intArrayOf(Sounds.PINBALL_PILLAR1_2279, Sounds.PINBALL_PILLAR2_2280, Sounds.PINBALL_PILLAR3_2281,
        Sounds.PINBALL_PILLAR4_2282, Sounds.PINBALL_PILLAR5_2283)

    fun enter(player: Player): Location {
        val region = RandomEventInstance.create(player, RandomEventInstance.REGION_GRAVEDIGGER_PINBALL_BEES)
        // the copy has no music of its own (the real region's track is another), so the room gets the event's tune
        region.setMusicId(Music.PINBALL_WIZARD_614)
        RandomEventInstance.spawn(region, NPC(NPCs.TILT_3913), local(player, TILT_AT), Direction.NORTH)
        RandomEventInstance.spawn(region, NPC(NPCs.FLIPPA_3912), local(player, FLIPPA_AT), Direction.NORTH)
        setAttribute(player, ATTR_SCORE, 0)
        removeAttribute(player, ATTR_LIT)
        queueScript(player, 3, QueueStrength.SOFT) {
            openOverlay(player, SCORE_IFACE)
            showScore(player)
            light(player)
            return@queueScript stopExecuting(player)
        }
        return local(player, START)
    }

    private fun local(player: Player, real: Location) = RandomEventInstance.local(player, real)

    private fun showScore(player: Player) =
        setInterfaceText(player, "Score: ${getAttribute(player, ATTR_SCORE, 0)}", SCORE_IFACE, SCORE_CHILD)

    /** Puts the glowing rings on one pillar (a different one each time) and takes them off the last. */
    private fun light(player: Player) {
        val last = getAttribute(player, ATTR_LIT, -1)
        if (last >= 0) swap(player, last, false)
        if (getAttribute(player, ATTR_SCORE, 0) >= 10) { removeAttribute(player, ATTR_LIT); return }
        var next: Int
        do { next = RandomFunction.random(POSTS.size) } while (next == last)
        swap(player, next, true)
        setAttribute(player, ATTR_LIT, next)
    }

    private fun swap(player: Player, index: Int, lit: Boolean) {
        val (unlit, real) = POSTS[index]
        val at = local(player, real)
        val now = getScenery(at) ?: return
        SceneryBuilder.replace(now, now.transform(if (lit) unlit - 1 else unlit))
    }

    fun tag(player: Player, post: Scenery) {
        val index = POSTS.indexOfFirst { local(player, it.second) == post.location }
        if (index < 0) return
        animate(player, 832)
        playAudio(player, Sounds.PILLARTAG_PINBALL_2278)
        if (getAttribute(player, ATTR_SCORE, 0) >= 10) {
            sendMessage(player, "You've already scored 10 points. Leave through the cave exit.")
            return
        }
        if (index == getAttribute(player, ATTR_LIT, -1)) {
            playAudio(player, POST_SOUNDS[index])
            val score = getAttribute(player, ATTR_SCORE, 0) + 1
            setAttribute(player, ATTR_SCORE, score)
            if (score >= 10) sendMessage(player, "Congratulations - you can now leave the arena.")
        } else {
            setAttribute(player, ATTR_SCORE, 0)
            sendMessage(player, "Wrong post! Your score has been reset.")
        }
        showScore(player)
        light(player)
    }

    fun exit(player: Player) {
        if (getAttribute(player, ATTR_SCORE, 0) < 10) {
            // Leaving early: Tilt and Flippa swat the player back onto the pillars (no damage).
            val tilt = findLocalNPC(player, NPCs.TILT_3913)
            tilt?.let { face(it, player); animate(it, 1932) }
            findLocalNPC(player, NPCs.FLIPPA_3912)?.let { face(it, player); animate(it, 1932) }
            playAudio(player, Sounds.TROLL_PINBALL_2284)
            sendChat(player, "Ouch!")
            teleport(player, local(player, KNOCKBACK), TeleportManager.TeleportType.INSTANT)
            setAttribute(player, ATTR_SCORE, 0)
            showScore(player)
            light(player)
            sendMessage(player, "The trolls knock you back into the arena. Score 10 points first!")
            return
        }
        finish(player)
    }

    private fun finish(player: Player) {
        closeOverlay(player)
        removeAttributes(player, ATTR_SCORE, ATTR_LIT)
        returnPlayer(player)
        RandomEventInstance.finish(player)
        val osrs = if (OsrsRewards.on) OsrsRewards.PINBALL.roll(player)[0] else null
        val (gem, amount) = if (osrs != null) osrs.id to osrs.amount else when (RandomFunction.random(4)) {
            0 -> Items.SAPPHIRE_1608 to 5
            1 -> Items.EMERALD_1606 to 5
            2 -> Items.RUBY_1604 to 5
            else -> Items.DIAMOND_1602 to RandomFunction.random(2, 4)
        }
        addItemOrDrop(player, gem, amount)
        player.musicPlayer.unlock(614)
        sendMessage(player, "You have been rewarded with $amount noted ${getItemName(gem - 1).lowercase()}${if (amount > 1) "s" else ""}.")
    }
}

class PinballListeners : InteractionListener {
    override fun defineListeners() {
        on((15000..15009).toList().toIntArray(), IntType.SCENERY, "tag") { player, node ->
            Pinball.tag(player, node as Scenery)
            return@on true
        }
        on(Pinball.EXIT, IntType.SCENERY, "exit") { player, _ ->
            Pinball.exit(player)
            return@on true
        }
        on(intArrayOf(NPCs.TILT_3913, NPCs.FLIPPA_3912), IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, TrollDialogue(), node as NPC)
            return@on true
        }
    }
}

/** OSRS transcripts of Tilt and Flippa inside the event. */
class TrollDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val done = getAttribute(player!!, Pinball.ATTR_SCORE, 0) >= 10
        when (stage) {
            0 -> if (done) playerl(FacialExpression.ASKING, "So...I'm free to go now, right?").also { stage = 10 }
                 else playerl(FacialExpression.ASKING, "Err...what am I supposed to do here again?").also { stage = 1 }
            1 -> npcl(FacialExpression.OLD_NORMAL, "You gotta poke dem pillars.").also { stage++ }
            2 -> playerl(FacialExpression.ASKING, "What? All of them?").also { stage++ }
            3 -> npcl(FacialExpression.OLD_NORMAL, "No, no. If you poke dem ones dat don't have a dem flashin' rings, den dats bad.").also { stage++ }
            4 -> playerl(FacialExpression.ASKING, "So I have to poke the pillars that are flashing?").also { stage++ }
            5 -> npcl(FacialExpression.OLD_NORMAL, "Yer. You do dat ten times, you get prize.").also { stage = 99 }
            10 -> npcl(FacialExpression.OLD_NORMAL, "Yer, get going. We get break now.").also { stage++ }
            11 -> playerl(FacialExpression.NEUTRAL, "Ok. Err...have a nice break.").also { stage = 99 }
            99 -> end()
        }
    }
}

/** The Old Man's rules on arrival (OSRS transcript, Mysterious Old Man: Pinball). */
class PinballOldManDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, "The rules of the game are quite simple. You have to score 10 points by tagging the flashing pillars.").also { stage++ }
            1 -> npcl(FacialExpression.NEUTRAL, "Don't tag the ones that do not have rings around the base, as that will reset your points, and don't try and get past those trolls until you are done!").also { stage++ }
            2 -> npcl(FacialExpression.HAPPY, "See you later!").also { stage++ }
            3 -> playerl(FacialExpression.SCARED, "Wait!").also { stage = 99 }
            99 -> end()
        }
    }
}

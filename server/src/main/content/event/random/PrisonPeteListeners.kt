package content.event.random

import content.event.random.RandomEvents
import content.event.random.returnPlayer
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.*

// Model 6474 is interesting
// http://youtu.be/a1R5vdqiBCQ
// http://youtu.be/6PKLqIjoR4c
// http://youtu.be/7eHhptb80WU
// http://youtu.be/28Ah8i6PUK0
// http://youtu.be/qqncnqOc_MA - Popup Yes I need to collect some stuff - sendMessage("Exit when you are ready.")
// http://youtu.be/tQfxqmPyFCA - The closest to Jan 2009 which is Feb 2009 and shows that prison pete is still the old one.
/**
 * Prison Pete Random / Evil Bob 2
 * Do note that this is the most patchwork random ever, due to the map being in transition to a newer one.
 * The old one (seen in osrs too) has a corridor on the east with 3 barriers.
 * The new one (seen in rs3) came in around Mar 2009 and includes a locked door to the south.
 * Due to the shit map and half fucked version of objects, we are following the locked door variation.
 * Note that there are a lot of moving parts due to Jigglyflex trying stupid shit.
 *
 * https://www.youtube.com/watch?v=rqtA7pbgInA - All your attributes become 1/99
 * There used to be a 15 mins timer, but I think it's later, so I'm here to make you suffer this random event.
 *
 * Note: On server load, some sceneries are patched into Prison Pete in ObjectParser.xml file.
 */
class PrisonPeteListeners : InteractionListener, InterfaceListener, MapArea {

    companion object {
        val balloons = intArrayOf(0, NPCs.BALLOON_ANIMAL_3119,NPCs.BALLOON_ANIMAL_3120,NPCs.BALLOON_ANIMAL_3121,NPCs.BALLOON_ANIMAL_3122)
        val models = intArrayOf(0, 10734, 10735, 10736, 10737)
        const val attributeTimesUnlocked = "/save:prisonpete:timesUnlocked"
        const val attributeCurrentBalloonIndex = "prisonpete:currentballoon"
        const val attributePoppedBalloonIndex = "prisonpete:poppedballoon"

        /** When the sentence is served (epoch ms, saved: it runs on while the player is logged out). */
        const val attributeSentenceEnd = "/save:prisonpete:sentence"
        /** The locked door's sentence (March 2009): "they'll let you out in 15 minutes". */
        const val SENTENCE_MINUTES = 15
        var now: () -> Long = System::currentTimeMillis

        fun sentence(player: Player) = setAttribute(player, attributeSentenceEnd, now() + SENTENCE_MINUTES * 60_000L)

        /** Whole minutes of the sentence still to serve, rounded up. */
        fun minutesLeft(player: Player): Int {
            val end = getAttribute(player, attributeSentenceEnd, 0L)
            return if (end <= 0L) SENTENCE_MINUTES else ((end - now() + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        }

        fun served(player: Player) = getAttribute(player, attributeSentenceEnd, 0L) > 0L && minutesLeft(player) == 0

        private fun minutes(player: Player) = minutesLeft(player).let { if (it == 1) "1 minute" else "$it minutes" }

        /** Pete's "What happens if I get it wrong?" answer, with what is left of the sentence. */
        fun sentenceLines(player: Player) = arrayOf("You haven't got a life sentence, so they'll let you out in",
            "${minutes(player)}, but you should be able to escape much", "faster if you go pull that lever and pop the right balloon", "animals.")

        fun clear(player: Player) {
            removeAttribute(player, attributeTimesUnlocked)
            removeAttribute(player, attributeCurrentBalloonIndex)
            removeAttribute(player, attributePoppedBalloonIndex)
            removeAttribute(player, attributeSentenceEnd)
        }

        fun randomizeBalloon(player: Player) {
            setAttribute(player, attributeCurrentBalloonIndex, (1..4).random())
        }
    }

    override fun defineListeners()  {

        /**
         * Alright, this is the most infuriating component.
         * I cannot for the life of me get this goddamn thing to animate.
         * So here's some details
         *
         * Clicking on the lever should open Components.PRISONPETE_273
         * child 1 is the text below
         * child 2 is the button overlaying the balloon
         * child 3 is the balloon image
         * child 4-6 is unknown
         *
         * There are 2 sets of balloon animal MODELS.
         * 10734, 10735, 10736, 10737 - Models used for NPCs 3119, 3120, 3121, 3122
         * 10749, 10750, 10751, 10752 - Models used for the component(PRISONPETE_273) because 10753 is the grill for it.
         *
         * Animation 3047 is the "old" rotating animation, ([3048, 3049, 3050, 3052] are walking animations for balloons)
         * but the first set animates it waaay too tiny,
         * and the second set doesn't animate at all.
         *
         * I've tried a lot of animations, but I can't find it, so the replacment here is to use:
         * the first set, with animation 7163 as a workaround
         *
         * Update: I've determined from a1R5vdqiBCQ that this is a challenging one.
         * You can click on the interface, which changes the way the thing spins.
         * I'm assuming one of the other childs (4,5,6) are axis controls, that I don't know how to control.
         * maybe all that 562_interface_configs.txt and stuff
         * player.packetDispatch.sendIfaceSettings(281, 5, Components.PRISONPETE_273, 23, 23)
         *
         */
        on(Scenery.LEVER_26191, SCENERY, "pull") { player, node ->
            if (getAttribute(player, attributeTimesUnlocked, 0) >= 3) {
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.FRIENDLY, false,"Come on, we should leave before Evil Bob comes back!", "You go first, I'll follow along.") // laJIqvdRGms
                return@on true
            }
            openInterface(player, Components.PRISONPETE_273)
            randomizeBalloon(player)
            player.packetDispatch.sendModelOnInterface(models[getAttribute(player, attributeCurrentBalloonIndex, 0)], Components.PRISONPETE_273, 3, 0)
            sendAnimationOnInterface(player,7163, Components.PRISONPETE_273, 3)
            return@on true
        }

        // Burst a balloon.
        on(intArrayOf(NPCs.BALLOON_ANIMAL_3119,NPCs.BALLOON_ANIMAL_3120,NPCs.BALLOON_ANIMAL_3121,NPCs.BALLOON_ANIMAL_3122), NPC, "pop") { player, node ->
            if (getAttribute(player, attributeTimesUnlocked, 0) >= 3) {
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.FRIENDLY, false,"Come on, we should leave before Evil Bob comes back!", "You go first, I'll follow along.") // laJIqvdRGms
            } else if (inInventory(player, Items.PRISON_KEY_6966)){
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.ANGRY, false,"Hey, bring me that key you've got!", "I wanna get out of here!") // B6FwlfnRtAo
            } else if (getAttribute(player, attributeCurrentBalloonIndex, 0) == 0) {
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.ANGRY, false,"You're meant to pull the lever to find out", "which sort of animal to pop!") // a1R5vdqiBCQ
            } else {
                animate(player, 10017)
                sendGraphics(524, node.location)
                (node as NPC).finalizeDeath(player)
                queueScript(player, 1, QueueStrength.SOFT) {
                    animate(player, 7270)
                    if(player.inventory.isFull) {
                        sendDialogue(player, "You don't have room to pick up any keys.") // qqncnqOc_MA
                        addItemOrDrop(player, Items.PRISON_KEY_6966)
                        return@queueScript stopExecuting(player)
                    }
                    addItemOrDrop(player, Items.PRISON_KEY_6966)
                    sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.FRIENDLY, false,"Great, now you've got a key!", "Bring it to me so I can try it on the door")
                    setAttribute(player, attributePoppedBalloonIndex, balloons.indexOf(node.id))
                    // Technically, the person autowalks to prison pete, but screw that lmao.
                    return@queueScript stopExecuting(player)
                }
            }
            return@on true
        }


        on(Items.PRISON_KEY_6966, ITEM, "drop") { player, node ->
            // http://youtu.be/c3DJGIVG3MM
            removeItem(player, node)
            sendMessage(player,"The key disappears as it hits the ground.")
            return@on true
        }

        on(Scenery.LOCKED_DOOR_26188, SCENERY, "open") { player, node ->
            if (getAttribute(player, attributeTimesUnlocked, 0) >= 3) {
                sendMessage(player, "You quickly escape the prison with Pete.")
                clear(player)
                closeInterface(player)
                queueScript(player, 0, QueueStrength.SOFT) { stage: Int ->
                    when (stage) {
                        0 -> {
                            lock(player, 6)
                            sendGraphics(Graphics(1576, 0, 0), player.location)
                            animate(player,8939)
                            playAudio(player, Sounds.TELEPORT_ALL_200)
                            return@queueScript delayScript(player, 3)
                        }
                        1 -> {
                            val loot = (if (OsrsRewards.on) OsrsRewards.PRISON_PETE else RandomEvents.CERTER.loot!!).roll(player)[0]
                            addItemOrDrop(player, loot.id, loot.amount)
                            returnPlayer(player)
                            sendGraphics(Graphics(1577, 0, 0), player.location)
                            animate(player,8941)
                            closeInterface(player)
                            return@queueScript stopExecuting(player)
                        }
                        else -> return@queueScript stopExecuting(player)
                    }
                }

            } else if (served(player)) {
                // the sentence served: walk out, Pete stays (no reward)
                clear(player)
                closeInterface(player)
                returnPlayer(player)
            } else  if (inInventory(player, Items.PRISON_KEY_6966)){
                    sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.ANGRY, false,"Hey, bring me that key you've got!", "I wanna get out of here!")
            } else if (getAttribute(player, attributeCurrentBalloonIndex, 0) == 0) {
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.ANGRY, false,"You're meant to pull the lever to find out", "which sort of animal to pop!") // a1R5vdqiBCQ
            } else {
                // https://www.youtube.com/watch?v=Fu5ucx5RDYQ, the new lock version, with what is left of the sentence
                sendNPCDialogueLines(player, NPCs.PRISON_PETE_3118, FacialExpression.SAD, false, "It's locked! They'll let you out in ${minutesLeft(player)} minutes, but you", "should be able to escape much faster if you find the keys", "in these balloon animals.")
//                sendMessage(player, "You need 3 more keys to unlock this gate.") // Inauthentic
            }
            return@on true
        }

        // End of the sentence: PrisonPeteDialogue's "served", then the door lets the player out (SFiAALVHrR8)
    }

    override fun defineInterfaceListeners() {
        on(Components.PRISONPETE_273) { player, _, _, buttonID, _, _ ->
            if (buttonID == 2) {
                // So this is the new thing that happens.
                // On click, this will cause the object to spin in a different direction.
                // Unfortunately I don't know how to do this.
            }
            return@on true
        }
    }
    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(getRegionBorders(8261))
    }

    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.TELEPORT, ZoneRestriction.OFF_MAP)
    }

    override fun areaEnter(entity: Entity) {
        if (entity is Player) {
        }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player) {
            //entity.unhook(this)
        }
    }
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity is Player) {
            //entity.hook(Event.Tick, this)
        }
    }
}

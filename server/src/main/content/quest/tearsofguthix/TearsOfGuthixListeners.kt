package content.quest.tearsofguthix

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.impl.ForceMovement
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery
import org.rs09.consts.Sounds

/** What a step of [steps] answers: do it again next tick, or that was the last. */
internal const val STAY = 0
internal const val DONE = -1

/**
 * Ticks from the last step to an animation. The client holds a body still while one of these plays: started on the step
 * itself, it would play a tile short of where the walk ends, and for as long as it lasts.
 */
internal const val ARRIVE = 1

/** Runs [step] 0, then 1 and on; each answers the ticks until the next, [STAY] or [DONE]. (A queued script's own stage moves on even when told to wait.) */
internal fun steps(player: Player, delay: Int, step: (Int) -> Int) {
    var at = 0
    queueScript(player, delay, QueueStrength.SOFT) {
        val wait = step(at)
        if (wait == DONE) return@queueScript stopExecuting(player)
        if (wait != STAY) at++
        return@queueScript delayScript(player, maxOf(1, wait))
    }
}

class TearsOfGuthixListeners : InteractionListener {

    companion object {
        /** The ledges a light-creature carries its rider between. */
        val SOUTH_LEDGE: Location = Location.create(3229, 9504, 2)
        val NORTH_LEDGE: Location = Location.create(3227, 9527, 2) // beside Movario, who is at 3228 in While Guthix Sleeps

        /** The render set of a rider: every pose of it is 2048, floating. */
        private const val FLOAT_STANCE = 913
        // Jagex's names, from OSRS's cache: tog_player_float_up, tog_player_float_down, light_creature_grow and _shrink
        private const val FLOAT_UP = 2046
        private const val FLOAT_DOWN = 2047
        private const val GROW = 2052
        private const val SHRINK = 2053
        private const val LOGOUT = "light-creature"

        /**
         * The light-creature comes to the beam, closes round the player, carries them over the chasm at a walk and sets
         * them down on the other side.
         */
        fun crossTheChasm(player: Player, creature: NPC) {
            if (getAttribute(creature, LightCreatureBehavior.CARRYING, false)) {
                sendMessage(player, "That one is carrying someone!")
                return
            }
            sendMessage(player, "The light-creature is attracted to your beam and comes towards you...")
            val from = player.location
            val to = if (from.y > 9516) SOUTH_LEDGE else NORTH_LEDGE
            // It waits a tile off, comes under the player as they rise and leaves from there as they are set down: the client
            // doesn't draw an npc that stands still on a player's tile.
            val off = if (from.y > 9516) -1 else 1
            val beside = from.transform(0, off, 0)
            lock(player, 100)
            player.walkingQueue.reset(false)
            LightCreatureBehavior.attract(creature, beside)
            registerLogoutListener(player, LOGOUT) { p ->
                p.location = from
                p.walkingQueue.isRunDisabled = false
                LightCreatureBehavior.release(creature)
            }
            var waited = 0
            steps(player, 1) { stage ->
                when (stage) {
                    0 -> {
                        if (creature.location != beside && waited++ < 20) return@steps STAY
                        if (creature.location != beside) teleport(creature, beside)
                        face(player, to)
                        return@steps ARRIVE
                    }
                    1 -> {
                        player.appearance.setAnimations(Animation(FLOAT_STANCE))
                        animate(player, FLOAT_UP)
                        playAudio(player, Sounds.LIGHT_CREATURE_UP_1799)
                        return@steps 1
                    }
                    2 -> {
                        creature.transform(NPCs.LIGHT_CREATURE_2022)
                        animate(creature, GROW)
                        LightCreatureBehavior.carry(creature, from)
                        return@steps 1
                    }
                    3 -> {
                        LightCreatureBehavior.carry(creature, to)
                        return@steps 1
                    }
                    4 -> { // a tick later: npcs move before players, so the two set off in the same tick
                        player.walkingQueue.isRunDisabled = true
                        player.walkingQueue.reset(false)
                        player.walkingQueue.addPath(to.x, to.y)
                        return@steps 1
                    }
                    5 -> {
                        if (player.location != to && player.walkingQueue.hasPath()) {
                            playAudio(player, Sounds.LIGHT_CREATURE_LOOP_1798)
                            return@steps STAY
                        }
                        if (player.location != to) teleport(player, to)
                        LightCreatureBehavior.carry(creature, to.transform(0, -off, 0))
                        return@steps ARRIVE
                    }
                    6 -> {
                        player.appearance.setAnimations()
                        player.appearance.sync()
                        animate(player, FLOAT_DOWN)
                        animate(creature, SHRINK)
                        playAudio(player, Sounds.LIGHT_CREATURE_DOWN_1792)
                        return@steps 2
                    }
                    else -> {
                        LightCreatureBehavior.release(creature)
                        clearLogoutListener(player, LOGOUT)
                        player.walkingQueue.isRunDisabled = false
                        unlock(player)
                        return@steps DONE
                    }
                }
            }
        }

        /** Jagex's tog_climb_slope_up and _down; the lower ledge lies to the east of both rocks, and both are climbed facing them. */
        private const val CLIMB_UP = 2049
        private const val CLIMB_DOWN = 2050

        private fun climb(player: Player, east: Boolean) {
            val anim = if (east) CLIMB_DOWN else CLIMB_UP
            ForceMovement.run(player, player.location, player.location.transform(if (east) 2 else -2, 0, 0), Animation(anim), Animation(anim), Direction.WEST, 6).endAnimation = Animation.RESET
        }
    }

    override fun defineListeners() {
        on(Scenery.ROCKS_6673, SCENERY, "climb") { player, _ ->
            climb(player, east = player.location.x <= 3240)
            return@on true
        }
        on(Scenery.ROCKS_6672, SCENERY, "climb") { player, _ ->
            if (player.location.x > 3239) sendMessage(player, "You could climb down here, but it is too uneven to climb up.")
            else climb(player, east = true)
            return@on true
        }

        // Please note: part of this is already done in craftBullseyeLantern() except for the swapping out which is here.
        onUseWith(ITEM, Items.BULLSEYE_LANTERN_4548, Items.SAPPHIRE_1607) { player, used, with ->
            sendMessage(player, "You swap the lantern's lens for a sapphire.")
            if(removeItem(player, with) && removeItem(player, used)) {
                addItemOrDrop(player, Items.SAPPHIRE_LANTERN_4701)
                addItemOrDrop(player, Items.LANTERN_LENS_4542)
            }
            return@onUseWith true
        }
        onUseWith(ITEM, Items.SAPPHIRE_LANTERN_4701, Items.LANTERN_LENS_4542) { player, used, with ->
            sendMessage(player, "You swap the lantern's sapphire for a lens.")
            if(removeItem(player, with) && removeItem(player, used)) {
                addItemOrDrop(player, Items.BULLSEYE_LANTERN_4548)
                addItemOrDrop(player, Items.SAPPHIRE_1607)
            }
            return@onUseWith true
        }
        onUseWith(ITEM, Items.BULLSEYE_LANTERN_4549, Items.SAPPHIRE_1607) { player, used, with ->
            sendMessage(player, "The lantern is too hot to do that while it is lit.")
            return@onUseWith true
        }
        onUseWith(ITEM, Items.SAPPHIRE_LANTERN_4702, Items.LANTERN_LENS_4542) { player, used, with ->
            sendMessage(player, "The lantern is too hot to do that while it is lit.")
            return@onUseWith true
        }

        // MAGIC_STONE are set in MiningNode, but I can't change the messages without screwing up
        // When examining ore: sendMessage(player, "This rock contains a magical kind of stone.")
        // When mining: sendMessage(player, "You manage to mine some stone.")
        // If you have stone in your inventory: sendMessage(player, "You have already mined some stone. You don't need any more.")

        // Note: The construction MAGIC_STONE is MAGIC_STONE_8788 NOT MAGIC_STONE_4703 WHICH IS FOR TEARS OF GUTHIX
        onUseWith(ITEM, Items.MAGIC_STONE_4703, Items.CHISEL_1755) { player, used, with ->
            sendMessage(player, "You make a stone bowl.")
            if(removeItem(player, used)) {
                addItemOrDrop(player, Items.STONE_BOWL_4704)
            }
            return@onUseWith true
        }

        onUseWith(NPC, Items.SAPPHIRE_LANTERN_4702, NPCs.LIGHT_CREATURE_2021) { player, used, with ->
            if (content.quest.whileguthixsleeps.WgsChasm.chasmOpen(player)) { // academy: While Guthix Sleeps: its chasm stage
                // Options when you have WGS - B6KHH7AQc2Q
                openDialogue(player, object : DialogueFile(){
                    override fun handle(componentID: Int, buttonID: Int) {
                        when(stage){
                            0 -> interpreter!!.sendOptions("Select an Option", "Across the Chasm.", "Into the Chasm.").also { stage++ }
                            1 -> when(buttonID){
                                1 -> {
                                    crossTheChasm(player, with as NPC)
                                    end()
                                }
                                2 -> {
                                    // This was old.
                                    player.lock(2)
                                    player.teleport(Location.create(2538, 5881, 0))
                                    content.quest.whileguthixsleeps.WgsChasm.light(player) // academy: While Guthix Sleeps
                                    end()
                                }
                            }
                        }
                    }
                })
            } else {
                crossTheChasm(player, with as NPC)
            }
            return@onUseWith true
        }

    }

    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, intArrayOf(NPCs.LIGHT_CREATURE_2021),"use"){ player, node ->
            return@setDest player.location
        }
    }
}
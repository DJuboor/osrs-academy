package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_BURIED_ZAD_CORPSE
import content.quest.shilovillage.ShiloVillageListeners.Companion.HUMAN_FALL
import content.quest.shilovillage.ShiloVillageListeners.Companion.SPLASH_GFX
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld.Pulser
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Animations
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Shilo Village, listeners for the ruins of Ah Za Rhoon.
 */

class AhZaRhoonListeners : InteractionListener {
    override fun defineListeners() {

        // cave in between the two areas of ah za rhoon
        on(Scenery.CAVE_IN_2220, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("You see that there is a narrow gap through into the darkness.", "You could try to wriggle through and see where it takes you.")
                    options(
                        DialogueOption("yes", "Yes, I'll wriggle through.", skipPlayer = true),
                        DialogueOption("no", "No, I'll stay here.", skipPlayer = true),
                        title = "Wriggle through the rubble?"
                    )

                    label("yes")
                    exec { player, _ ->
                        sendMessage(player, "You manage to wriggle through the rubble.")
                        if (player.location.y > 9330) {
                            teleport(player, Location(2888, 9282, 0))
                        } else {
                            teleport(player, Location(2888, 9373, 0))
                        }
                    }
                    goto("end")

                    label("no")
                    exec { player, _ -> sendMessage(player, "You decide to stay where you are.") }
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5355)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // loose rocks that have the tattered scroll
        on(Scenery.LOOSE_ROCKS_2222, IntType.SCENERY, "search") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You notice nothing significant about this.")
                return@on true
            }

            if (!inInventory(player, Items.TATTERED_SCROLL_607)) {
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        line("You can see that there is something hidden behind some rocks. Do", "you want to have a look? It looks a bit dangerous as the ceiling", "doesn't look at all safe.")
                        options(
                            DialogueOption("yes", "Yes, I'll carefully move the rocks to see what's behind them.", skipPlayer = true),
                            DialogueOption("no", "No, I'll leave them alone, I don't like the look of that ceiling.", skipPlayer = true),
                        )

                        label("yes")
                        line("You start to slowly move the rocks to one side.")
                        item(Items.TATTERED_SCROLL_607.asItem(), "You carefully manage to remove enough rocks to see a book shelf. You gingerly remove a delicate scroll from the shelf and place it in your inventory.")
                        exec { player, _ ->
                            addItemOrDrop(player, Items.TATTERED_SCROLL_607)
                        }
                        goto("end")

                        label("no")
                        line("You decide to leave the rocks well alone.", "The ceiling does look a little unsafe.")
                        goto("end")
                    }
                }, NPC(NPCs.UNDEAD_ONE_5355)) // pass an NPC because otherwise the exec function freaks out
            } else sendDialogue(player, "You notice nothing significant about this.")
            return@on true
        }

        // old sacks with the crumpled scroll
        on(Scenery.OLD_SACKS_2223, IntType.SCENERY, "search") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You notice nothing significant about this.")
                return@on true
            }

            if (!inInventory(player, Items.CRUMPLED_SCROLL_608)) {
                sendItemDialogue(player, Items.CRUMPLED_SCROLL_608, "You find a tattered but very ornate scroll, which you place carefully in your inventory.")
                addItemOrDrop(player, Items.CRUMPLED_SCROLL_608)
            } else sendDialogue(player, "You notice nothing significant about this.")
            return@on true
        }

        // gallows with a free corpse! what could go wrong?!
        on(Scenery.ANCIENT_GALLOWS_2224, IntType.SCENERY, "look-at") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You notice nothing significant about this.")
                return@on true
            }

            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("You take a look at the gallows. It's pretty eerie looking.")
                    line("A grisly sight meets your eyes. A human corpse hangs from the", "noose. His hands have been tied behind his back.")
                }
            })
            return@on true
        }

        // gallows with a free corpse! what could go wrong?!
        on(Scenery.ANCIENT_GALLOWS_2224, IntType.SCENERY, "search") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE) || getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)) {
                sendDialogue(player, "You notice nothing significant about this.")
                return@on true
            }

            if (!inInventory(player, Items.ZADIMUS_CORPSE_610)) {
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        line("You find a human corpse hanging in the noose. It looks as if the", "corpse can be removed easily. Would you like to remove the corpse", "from the noose?")
                        options(
                            DialogueOption("no", "I don't think so, it might animate and attack me!", skipPlayer = true),
                            DialogueOption("yes", "Yes, I may find something else on the corpse.", skipPlayer = true),
                        )

                        label("yes")
                        item(Items.ZADIMUS_CORPSE_610.asItem(), "You gently support the frame of the skeleton and lift the skull through the noose.")
                        item(Items.ZADIMUS_CORPSE_610.asItem(), "You find an old sack and place the skeleton in it. Maybe Trufitus can give you some tips on what to do with it.")
                        exec { player, _ ->
                            addItemOrDrop(player, Items.ZADIMUS_CORPSE_610)
                        }
                        line("You sense that there is a spirit that needs to be put to rest.")
                        goto("end")

                        label("no")
                        line("You move away from the corpse quietly and slowly...", "...you have an eerie feeling about this!")
                        goto("end")
                    }
                }, NPC(NPCs.UNDEAD_ONE_5355)) // pass an NPC because otherwise the exec function freaks out
            } else sendDialogue(player, "You notice nothing significant about this.")
            return@on true
        }

        // smashed table you use to escape
        on(Scenery.SMASHED_TABLE_2226, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "This table might be useful with some adjustment.")
            return@on true
        }

        // the construction skill, before it was cool
        on(Scenery.SMASHED_TABLE_2226, IntType.SCENERY, "craft") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    // authentic double space before 'something'
                    line("You may be able to turn this dilapidated table into  something that", "could help you to get out of this place. What would you like to try", "and turn this table into?")
                    options(
                        DialogueOption("wrong_choice", "A ladder", skipPlayer = true),
                        DialogueOption("raft", "A crude raft", skipPlayer = true),
                        DialogueOption("wrong_choice", "A pole vault", skipPlayer = true),
                    )

                    label("wrong_choice")
                    line("You happily start hacking away at the table but realise that you", "won't have enough wood to properly finish the item off!")
                    exec { player, _ ->
                        sendChat(player, "Oops! Not enough wood left to do anything else with the table!")
                    }
                    goto("end")

                    label("raft")
                    line("You see that this table already looks very sea worthy it takes", "virtually no time at all to help fix it into a crude raft.") // text is authentic
                    exec { player, _ ->
                        sendMessage(player, "You place it carefully on the water!")
                        raftCutScript(player)
                    }
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5355)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // waterfall rocks that provide an alternate exit
        on(Scenery.WATERFALL_ROCKS_2225, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "There is a huge cascading waterfall in front of you, the roar of the water is quite loud. To the east you can see what looks like a trecherous pathway, it might lead outside.") // authentic trecherous
            return@on true
        }

        // waterfall rocks that provide an alternate exit
        on(Scenery.WATERFALL_ROCKS_2225, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("You see a huge waterfall blocking your path.", "The path leads on through the cascading waterfall, but", "it looks quite dangerous. Would you like", "to try and follow the path?")
                    options(
                        DialogueOption("yes", "Yes, I'll follow the path.", skipPlayer = true),
                        DialogueOption("no", "No, I'll look for another exit.", skipPlayer = true),
                        title = "Follow the path?"
                    )

                    label("yes")
                    exec { player, _ ->
                        sendMessage(player, "You start carefully edging along the slippery path...")
                        queueScript(player, 2) {
                            /**
                             * There should be a skill check and a fail chance, but I have no good source.
                             *
                             * *If the player fails:*
                             * Chat Message: You fall!
                             * Chat Message: *Player*: Arrgghhhh!
                             * Chat Message: You're pumelled as the thrashing water throws
                             * Chat Message: you against the rocks.
                             * *The player is dealt some damage.*
                             */
                            sendDialogue(player, "You climb your way out of the cavern into the heat of the Jungle.")
                            teleport(player, Location(2931, 2953, 0)) // the river bank: (2931, 2952) is clipped
                            return@queueScript stopExecuting(player)
                        }
                    }
                    goto("end")

                    label("no")
                    line("You decide to have another look around.", "And see if you can find a better way to get out.")
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5357)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // strange looking stone to the east of smashed table
        on(Scenery.STRANGE_LOOKING_STONE_2221, IntType.SCENERY, "look-at") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You notice nothing significant about this stone.")
                return@on true
            }

            sendDialogue(player, "This stone seems to have strange markings on it.")
            return@on true
        }

        // strange looking stone to the east of smashed table
        on(Scenery.STRANGE_LOOKING_STONE_2221, IntType.SCENERY, "investigate") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE) || inInventory(player, Items.STONE_PLAQUE_606)) {
                sendDialogue(player, "You notice nothing significant about this stone.")
                return@on true
            }

            sendDialogue(player, "This stone seems to have strange markings on it. Maybe Trufitus can decipher them? The stone is too heavy to carry but the letters stand proud on a plaque. Maybe you could seperate the plaque from the rock?") // authentic seperate
            return@on true
        }

        // stone plaque that you get from the strange-looking stone
        on(Items.STONE_PLAQUE_606, IntType.ITEM, "read") { player, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You notice nothing significant about this stone.")
                return@on true
            }

            sendDialogue(player, "The markings are very intricate. It's a very strange language. The meaning of it evades you though. Perhaps Trufitus can decipher the markings?")
            return@on true
        }

        // strange looking stone to the east of smashed table
        onUseWith(IntType.SCENERY, intArrayOf(Items.CHISEL_1755, Items.SPADE_952), Scenery.STRANGE_LOOKING_STONE_2221) { player, _, _ ->

            if (isQuestComplete(player, Quests.SHILO_VILLAGE) || inInventory(player, Items.STONE_PLAQUE_606)) {
                sendDialogue(player, "You notice nothing significant about this.")
                return@onUseWith true
            }

            if (!inInventory(player, Items.STONE_PLAQUE_606)) {
                sendItemDialogue(player, Items.STONE_PLAQUE_606, "You cleanly cut the plaque of letters away from the rock. You place it carefully into your inventory.")
                addItemOrDrop(player, Items.STONE_PLAQUE_606)
            } else sendMessage(player, "Nothing interesting happens.") // need authentic text
            return@onUseWith true
        }
    }

    // the script for when the player rides the raft
    fun raftCutScript(player: Player) {
        // ::tele 2894 9377 to test
        val base = player.location.region.baseLocation // region 11666, these were old cutscene locs
        val raft1Loc = base.transform(Location(17, 29))
        val raft2Loc = base.transform(Location(12, 17))
        val raft3Loc = base.transform(Location(22, 7))
        val raft4Loc = base.transform(Location(38, 6))
        val raft5Loc = base.transform(Location(47, 7))
        val raft6Loc = base.transform(Location(55, 7))
        val raft7Loc = base.transform(Location(62, 7))

        val outsideLoc1 = Location(2929, 2949, 0)
        val outsideLoc2 = Location(2930, 2949, 0)
        val outsideLoc3 = Location(2931, 2949, 0)

        val crashedRaft1 = Location(2932, 2950, 0)
        val crashedRaft2 = Location(2933, 2951, 0)

        val playerLoc = Location(2931, 2949, 0)
        val playerLocSplash = Location(2931, 2950, 0)
        val playerLocSwim = Location(2931, 2951, 0)
        val playerLocWalk = Location(2931, 2953, 0) // the river bank: (2931, 2952) is clipped

        queueScript(player, 0, QueueStrength.SOFT) { stage ->
            when (stage) {
                // board raft
                0 -> {
                    sendMessage(player, "You board the raft!")
                    addScenery(Scenery.CRUDE_RAFT_2227, raft1Loc, type = 10)
                    teleport(player, raft1Loc)
                    return@queueScript delayScript(player, 2)
                }

                // push off
                1 -> {
                    // todo camera starts bobbing
                    sendMessage(player, "You push off!")
                    return@queueScript delayScript(player, 1)
                }

                // move to raft spot 2
                2 -> {
                    raftSwap(player, raft2Loc, raft1Loc)
                    sendChat(player, "Weeeeeeee!")
                    return@queueScript delayScript(player, 2)
                }

                // move to raft spot 3
                3 -> {
                    raftSwap(player, raft3Loc, raft2Loc)
                    return@queueScript delayScript(player, 2)
                }

                // move to raft spot 4
                4 -> {
                    raftSwap(player, raft4Loc, raft3Loc)
                    sendChat(player, "Weeeeeeee!")
                    return@queueScript delayScript(player, 2)
                }

                // move to raft spot 5
                5 -> {
                    raftSwap(player, raft5Loc, raft4Loc)
                    return@queueScript delayScript(player, 2)
                }

                // uh oh waterfall
                6 -> {
                    // TODO: the camera stops at the old raft spot and points east
                    raftSwap(player, raft6Loc, raft5Loc)
                    sendMessage(player, "You come to a huge waterfall...")
                    sendChat(player, "* Uh oh! *")
                    return@queueScript delayScript(player, 2)
                }

                // ploughed
                7 -> {
                    raftSwap(player, raft7Loc, raft6Loc)
                    sendMessage(player, "...And plough through it!")
                    return@queueScript delayScript(player, 3)
                }

                // out under the falls: the raft drifts to the bank
                8 -> {
                    raftSwap(player, outsideLoc1, raft7Loc)
                    return@queueScript delayScript(player, 2)
                }

                // inch forward
                9 -> {
                    raftSwap(player, outsideLoc2, outsideLoc1)
                    return@queueScript delayScript(player, 2)
                }

                // inch forward
                10 -> {
                    raftSwap(player, outsideLoc3, outsideLoc2)
                    return@queueScript delayScript(player, 2)
                }

                // crash
                11 -> {
                    sendMessage(player, "The raft soon breaks up.")

                    // break raft
                    val raft = getScenery(outsideLoc3)
                    if (raft != null) replaceScenery(raft, Scenery.BROKEN_LOG_RAFT_1988, -1)

                    // the player falls in, a square up
                    forceMove(player, playerLoc, playerLocSplash, 0, 30, Direction.EAST, HUMAN_FALL)

                    return@queueScript delayScript(player, 2)
                }

                // swim to shore
                12 -> {
                    // a splash, and the player swims a square up
                    raftSwapCrashed(player, crashedRaft1, outsideLoc3)
                    visualize(player, -1, Graphics(SPLASH_GFX))
                    forceMove(player, playerLocSplash, playerLocSwim, 0, 30, Direction.NORTH, Animations.HUMAN_SWIM_164)
                    return@queueScript delayScript(player, 2)
                }

                // the player walks up the bank
                13 -> {
                    raftSwapCrashed(player, crashedRaft2, crashedRaft1)
                    forceMove(player, playerLocSwim, playerLocWalk, 0, 30)
                }

            }
            return@queueScript stopExecuting(player)
        }

        // pulse to remove the final crashed raft
        // TODO: replace pulse with queueWorldScript

        // pulse runs after 120 ticks
        Pulser.submit(object : Pulse(120) {
            override fun pulse(): Boolean {
                val raft = getScenery(crashedRaft2) ?: return true
                removeScenery(raft)

                // return true stops the pulse
                return true
            }
        })
    }

    // moves the player to the new raft location, and removes the old raft
    fun raftSwap(player: Player, newLoc: Location, oldLoc: Location) {
        addScenery(Scenery.CRUDE_RAFT_2227, newLoc, type = 10)
        teleport(player, newLoc)

        val oldRaft = getScenery(oldLoc) ?: return
        removeScenery(oldRaft)
    }

    // same as above, but just for the crashed raft. the HD raft authentically becomes the old broken one lmao
    // https://youtu.be/Gu4-RK1gFdk?si=4nL71BNH5Gt1rxqQ&t=286
    fun raftSwapCrashed(player: Player, newLoc: Location, oldLoc: Location) {
        addScenery(Scenery.BROKEN_LOG_RAFT_1988, newLoc, type = 10)

        val oldRaft = getScenery(oldLoc) ?: return
        removeScenery(oldRaft)
    }
}
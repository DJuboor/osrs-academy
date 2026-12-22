package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ZadimusDialogueFile
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld.Pulser
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.colorize
import org.rs09.consts.Animations
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Listeners for the Shilo Village quest.
 */

class ShiloVillageListeners : InteractionListener {

    companion object {
        // anim
        const val HUMAN_DIG_SPADE = 830
        const val HUMAN_FALL = 764
        const val HUMAN_SLIDE_DOWN = 739
        const val HUMAN_CLIMB_UP = 740
        const val HUMAN_DROWN = 765
        const val HUMAN_BEND_FORWARD = 780

        // iface
        const val MESSAGE_SCROLL = 222

        // gfx
        const val SPLASH_GFX = 69 // nice
    }

    override fun defineListeners() {

        // the cart at the entrance to Shilo Village
        on(Scenery.BROKEN_CART_2216, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "It looks as if you can climb across the cart, but the other side is swarming with undead!") // need authentic message
            return@on true
        }

        // the cart at the entrance to Shilo Village
        // source for cart and gates: https://www.youtube.com/watch?v=h_kakjtomiU
        on(Scenery.BROKEN_CART_2216, IntType.SCENERY, "search") { player, _ ->

            if (!isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "You need to complete the Shilo Village quest before you can do this.") // need authentic message
                return@on true
            }

            sendMessage(player, "You search the cart") // authentic lack of period
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("It looks as if you can climb across the cart. Would you like to try?")
                    options(
                        DialogueOption("yes", "Yes, I am very nimble and agile!", skipPlayer = true),
                        DialogueOption("end", "No, I am happy where I am thanks!", skipPlayer = true),
                        title = "Would you like to climb over the cart?"
                    )

                    label("yes")
                    exec { player, _ ->
                        queueScript(player, 0, QueueStrength.STRONG) { stage ->
                            when (stage) {
                                0 -> {
                                    sendMessage(player, "You attempt to climb up onto the cart..") // authentic ..
                                    return@queueScript delayScript(player, 2)
                                }

                                1 -> {
                                    sendDialogue(player, "You nimbly jump from one side of the cart to the other, and climb down again.")
                                    if (player.location.x == 2876) teleport(player, Location(2880, 2952, 0))
                                    else teleport(player, Location(2876, 2952, 0))
                                    return@queueScript stopExecuting(player)
                                }
                            }
                            return@queueScript stopExecuting(player)
                        }
                    }
                    goto("end")
                }
            }, NPC(NPCs.MOSOL_REI_500)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // metal gates into the village
        on(intArrayOf(Scenery.METAL_GATE_2259, Scenery.METAL_GATE_2260), IntType.SCENERY, "open") { player, node ->
            // the gates stand on the west edge of x 2875: the village is west of them, Mosol Rei and the jungle east from the gates' own tile on (2004 tests the same)
            val outside = player.location.x >= node.location.x
            if (outside && !isQuestComplete(player, Quests.SHILO_VILLAGE)) {
                sendDialogue(player, "The gates are barred from the inside. You need to complete the Shilo Village quest before you can enter the village.") // need authentic message
                return@on true
            }
            if (outside) sendMessage(player, "You open the gates and make your way through into the village.")
            else sendMessage(player, "You open the gates and make your way out of the village.") // need authentic text
            handleAutowalkDoor(player, node.asScenery())
            return@on true
        }

        // wood gate into the village
        on(intArrayOf(Scenery.WOODEN_GATE_2262, Scenery.WOODEN_GATE_2261), IntType.SCENERY, "open") { player, node ->
            if (player.location.x == 2868) sendMessage(player, "You make your way into Shilo Village.")
            else sendMessage(player, "You make your way out of Shilo Village.") // need authentic text
            handleDoor(player, node.asScenery())
            return@on true
        }

        // mound of earth
        on(Scenery.MOUND_OF_EARTH_2217, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "It looks as if something is buried here.")
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage == ShiloVillage.SHILO_SHOW_BELT) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_FOUND_MOUND)
            return@on true
        }

        // mound of earth
        on(Scenery.MOUND_OF_EARTH_2217, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "It looks as if something is buried here. You may need some tools to excavate further.")
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage == ShiloVillage.SHILO_SHOW_BELT) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_FOUND_MOUND)
            return@on true
        }

        // use spade on mound of earth
        onUseWith(IntType.SCENERY, Items.SPADE_952, Scenery.MOUND_OF_EARTH_2217) { player, _, with ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage >= ShiloVillage.SHILO_SHOW_BELT) {
                queueScript(player, 0) { queue ->
                    when (queue) {
                        0 -> {
                            animate(player, HUMAN_DIG_SPADE)
                            sendMessage(player, "You start digging...")
                            return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration)
                        }

                        1 -> {
                            animate(player, HUMAN_DIG_SPADE)
                            sendMessage(player, "You dig a small hole and almost immediately hit granite.")
                            return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration)
                        }

                        2 -> {
                            animate(player, HUMAN_DIG_SPADE)
                            sendMessage(player, "You excavate the hole a bit more...")
                            return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration)
                        }

                        3 -> {
                            animate(player, HUMAN_DIG_SPADE)
                            sendMessage(player, "And see that there is a small fissure...")
                            return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration)
                        }

                        4 -> {
                            animate(player, HUMAN_DIG_SPADE)
                            sendMessage(player, "You might just be able to crawl through it...")
                            // once the rope has been tied, re-digging uncovers the roped fissure: the rope stays in place (2009 wiki)
                            replaceScenery(with.asScenery(), if (stage >= ShiloVillage.SHILO_ROPED) Scenery.FISSURE_2219 else Scenery.FISSURE_2218, 100) // unsure on duration
                            if (stage == ShiloVillage.SHILO_FOUND_MOUND) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_DUG_MOUND)
                            return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration)
                        }
                    }
                    return@queueScript stopExecuting(player)
                }
            } else sendMessage(player, "Nothing interesting happens.") // need authentic text
            return@onUseWith true
        }

        // the fissure, after you excavate the mound of earth
        on(Scenery.FISSURE_2218, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "You see a small fissure in the granite that you might just be able to crawl through. Beyond the fissure is a long fall.")
            return@on true
        }

        // the fissure, after you excavate the mound of earth
        on(Scenery.FISSURE_2218, IntType.SCENERY, "search") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("You see a small fissure in the granite that you might just be able", "to crawl through. Beyond the fissure is a long fall.", "Do you want to try to crawl through the fissure?")
                    options(
                        DialogueOption("yes", "Yes, I'll give it a go!", skipPlayer = true),
                        DialogueOption("no", "No thanks, I'm having second thoughts.", skipPlayer = true),
                        title = "Climb into the fissure?"
                    )

                    label("yes")
                    line("It looks like there is a steep drop just after the fissure.", "It may be dangerous to try to climb down without any sort of support.")
                    exec { player, _ -> sendMessage(player, "It looks very dangerous, and dark... Scary!") }
                    goto("end")

                    label("no")
                    line("You think better of attempting to squeeze into the fissure.")
                    exec { player, _ -> sendMessage(player, "It looks very dangerous, and dark... Scary!") }
                    goto("end")
                }
            }, NPC(NPCs.MOSOL_REI_500)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // use spade on the fissure, after you excavate the mound of earth
        onUseWith(IntType.SCENERY, Items.SPADE_952, Scenery.FISSURE_2218) { player, _, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage >= ShiloVillage.SHILO_DUG_MOUND) {
                sendDialogue(player, "You have already excavated this area. Your spade clangs against the granite.")
            } else sendMessage(player, "Nothing interesting happens.") // need authentic text
            return@onUseWith true
        }

        // use a candle or torch on the fissure
        onUseWith(IntType.SCENERY, intArrayOf(Items.LIT_CANDLE_33, Items.LIT_BLACK_CANDLE_32, Items.LIT_TORCH_594), Scenery.FISSURE_2218) { player, used, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage >= ShiloVillage.SHILO_DUG_MOUND) {
                animate(player, Animations.HUMAN_BURYING_BONES_827)
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        item(used.asItem(), "You drop the ${used.name.lowercase()} into the fissure and see that there is quite a large drop after you get through the hole. There is a good anchor point nearby onto which you could tie a rope.")
                        exec { player, _ ->
                            if (removeItem(player, used)) {
                                if (stage == ShiloVillage.SHILO_DUG_MOUND) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_ILLUMINATED)
                            }
                        }
                        line("The ${used.name.lowercase()} burns out")
                        line("Some rope might help here.")
                        goto("end")
                    }
                }, NPC(NPCs.THE_SHAIKAHAN_1172)) // pass an NPC because otherwise the exec function freaks out
            } else sendMessage(player, "Nothing interesting happens.") // need authentic text
            return@onUseWith true
        }

        // use a rope on the fissure
        onUseWith(IntType.SCENERY, Items.ROPE_954, Scenery.FISSURE_2218) { player, used, with ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            if (stage >= ShiloVillage.SHILO_ILLUMINATED) {
                animate(player, Animations.HUMAN_BURYING_BONES_827)
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        item(used.asItem(), "You see where to attach the rope very clearly. You secure the rope well.")
                        exec { player, _ ->
                            if (removeItem(player, used)) {

                                // change fissure to fissure with rope
                                replaceScenery(with.asScenery(), Scenery.FISSURE_2219, -1)
                                if (stage == ShiloVillage.SHILO_ILLUMINATED) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_ROPED)

                                // this scenery goes from mound -> fissure -> rope, and there's no varbit, so the replacement logic is a little annoying (read: fuck this)
                                // mound -> fissure can work with the normal replaceScenery timeout
                                // the roped fissure needs to go all the way back to mound, so I register a pulse that does the replacement

                                // TODO: replace pulse with queueWorldScript  or a better version of replaceScenery that allows 'into'

                                // pulse runs after 120 ticks
                                Pulser.submit(object : Pulse(120) {
                                    override fun pulse(): Boolean {
                                        val fissure = getScenery(Location(2921, 2999, 0)) ?: return true
                                        replaceScenery(fissure, Scenery.MOUND_OF_EARTH_2217, -1)

                                        // return true stops the pulse
                                        return true
                                    }
                                })
                            }
                        }
                        goto("end")
                    }
                }, NPC(NPCs.TRUFITUS_740)) // pass an NPC because otherwise the exec function freaks out
            } else sendMessage(player, "Nothing interesting happens.") // need authentic text
            return@onUseWith true
        }

        // the fissure with rope on it
        on(Scenery.FISSURE_2219, IntType.SCENERY, "look-at") { player, _ ->
            sendDialogue(player, "You see a small fissure in the granite that you might just be able to crawl through. You can see that a rope is attached nearby.")
            return@on true
        }

        // the fissure with rope on it
        on(Scenery.FISSURE_2219, IntType.SCENERY, "search") { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            val agil = getDynLevel(player, Skills.AGILITY)
            if (agil >= 32) {
                if (stage >= ShiloVillage.SHILO_ROPED) {
                    openDialogue(player, object : DialogueLabeller() {
                        override fun addConversation() {
                            line("You see a small fissure in the granite that you might just be able", "to crawl through. You can see that a rope is attached", "nearby, do you want to try to crawl through the fissure?")
                            options(
                                DialogueOption("yes", "Yes, I'll give it a go!", skipPlayer = true),
                                DialogueOption("no", "No thanks, I'm having second thoughts.", skipPlayer = true),
                                title = "Climb into the fissure?"
                            )

                            label("yes")
                            line("It looks like there is a steep drop just after the fissure.", "It may be dangerous to try to climb down without any sort of support.")
                            exec { player, _ ->
                                sendMessage(player, "You start to contort your body...")
                                // the rest follows the forced move's own end: that end writes the move's destination back, and
                                // a fixed wait was not always longer than it (never on a fast-tick world), which undid the teleport
                                forceMove(player, player.location, Location(2922, 3000, 0), 0, 60) {
                                    sendMessage(player, "With some difficulty you manage to push yourself through the small crack in the rock.")
                                    animate(player, Animations.HUMAN_BURYING_BONES_827)
                                    queueScript(player, 3, QueueStrength.SOFT) { _ ->
                                        sendMessage(player, "You cleverly use the rope to slowly lower yourself to the floor.")
                                        teleport(player, Location(2898, 9401, 0))
                                        if (stage == ShiloVillage.SHILO_ROPED) setQuestStage(player, Quests.SHILO_VILLAGE, ShiloVillage.SHILO_ENTER_CAVERN)
                                        return@queueScript stopExecuting(player)
                                    }
                                }
                            }
                            goto("end")

                            label("no")
                            line("You think better of attempting to squeeze into the fissure.")
                            exec { player, _ -> sendMessage(player, "It looks very dangerous, and dark... Scary!") }
                            goto("end")
                        }
                    }, NPC(NPCs.UNDEAD_ONE_502)) // pass an NPC because otherwise the exec function freaks out
                } else sendMessage(player, "Nothing interesting happens.") // needs authentic interaction
            } else sendDialogue(player, "You need at least 32 Agility to attempt this.") // rs3 wiki says you need 32 agil.
            return@on true
        }

        // trying to drop scrolls and plaque
        on(intArrayOf(Items.TATTERED_SCROLL_607, Items.CRUMPLED_SCROLL_608, Items.STONE_PLAQUE_606), IntType.ITEM, "drop") { player, node ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    line("This looks quite important, are you sure you want to drop it?")
                    options(
                        DialogueOption("yes", "Yes, I'm quite sure.", skipPlayer = true),
                        DialogueOption("end", "No, I think I'll keep it.", skipPlayer = true),
                    )

                    label("yes")
                    line("You decide to throw the item away...")
                    exec { player, _ ->
                        when (node.id) {
                            Items.TATTERED_SCROLL_607 -> loadLabel(player, "tatt")
                            Items.CRUMPLED_SCROLL_608 -> loadLabel(player, "crum")
                            Items.STONE_PLAQUE_606 -> loadLabel(player, "plaq")
                        }
                        removeItem(player, node)
                    }

                    label("tatt")
                    line("As you drop the item, it falls down a narrow crevice,", "never to be seen again.")
                    goto("end")

                    label("crum")
                    line("As you drop the item, it gets carried away by the wind,", "never to be seen again.")
                    goto("end")

                    label("plaq")
                    line("As you drop the item, it bounces into a stream,", "never to be seen again.")
                    goto("end")
                }
            }, NPC(NPCs.RASHILIYIA_506)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // trying to drop the locating crystal
        on(Items.LOCATING_CRYSTAL_611, IntType.ITEM, "drop") { player, node ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(node.asItem(), "Are you sure you want to drop this crystal? It looks very delicate and it may break.")
                    options(
                        DialogueOption("yes", "Yes, I'm quite sure.", skipPlayer = true),
                        DialogueOption("end", "No, I've reconsidered, I'll keep it!", skipPlayer = true),
                    )

                    label("yes")
                    exec { player, _ ->
                        removeItem(player, node)
                        impact(player, 10)
                    }
                    item(node.asItem(), "As you drop the crystal, it hits a rock and explodes. You are lacerated by shards of glass.")
                    goto("end")
                }
            }, NPC(NPCs.NED_743)) // pass an NPC because otherwise the exec function freaks out
            return@on true
        }

        // activating the locating crystal
        on(Items.LOCATING_CRYSTAL_611, IntType.ITEM, "activate") { player, _ ->
            // per OSRS/RS3 wiki, the crystal's furthest reach is 200 tiles away from the tomb (about 3.5 64-tile wide chunks)
            // authentically, the crystal does nothing if you are exactly 200 tiles away (per Mod Ash)
            val tombLoc = Location(2916, 3090, 0)
            val crystalLoc = player.location
            val dist = crystalLoc.getDistance(tombLoc)

            // I have chosen these distances (except for the > 200 and < 200) myself. Neither RS3 nor OSRS have sources I can find for the rest of the thresholds.
            when {
                // very close
                dist < 25 -> {
                    sendItemDialogue(player, Items.LOCATING_CRYSTAL_615, colorize("%WThe Crystal blazes brilliantly."))
                    return@on true
                }

                // kinda close
                dist < 75 -> {
                    sendItemDialogue(player, Items.LOCATING_CRYSTAL_614, colorize("%YThe Crystal is very bright."))
                    return@on true
                }

                // medium away
                dist < 125 -> {
                    sendItemDialogue(player, Items.LOCATING_CRYSTAL_613, colorize("%RThe Crystal glows brightly."))
                    return@on true
                }

                // far away
                dist < 200 -> {
                    sendItemDialogue(player, Items.LOCATING_CRYSTAL_612, colorize("%BThe crystal glows faintly."))
                    return@on true
                }

                // too far
                dist > 200 -> {
                    sendItemDialogue(player, Items.LOCATING_CRYSTAL_611, "There is nothing different about the crystal. You're most likely not close enough for it to be active.")
                    return@on true
                }
            }
            return@on true
        }

        // use chisel on sword pommel
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.SWORD_POMMEL_623) { player, _, with ->
            val crafting = getDynLevel(player, Skills.CRAFTING)
            if (crafting >= 20) {
                openDialogue(player, object : DialogueLabeller() {
                    override fun addConversation() {
                        item(Items.SWORD_POMMEL_623.asItem(), "You prepare the ivory pommel and the chisel to start crafting...")
                        exec { player, _ ->
                            if (removeItem(player, with)) {
                                addItemOrDrop(player, Items.BONE_BEADS_618)
                            }
                        }
                        item(Items.BONE_BEADS_618.asItem(), "You successfully craft some of the ivory into beads. They may look good as part of a necklace.")
                        goto("end")
                    }
                }, NPC(NPCs.UNDEAD_ONE_5356)) // pass an NPC because otherwise the exec function freaks out
            } else sendDialogue(player, "You need to have a Crafting level of at least 20 to work this material.")
            return@onUseWith true
        }

        // sword pommel from Bervi's tomb
        on(Items.SWORD_POMMEL_623, IntType.ITEM, "craft") { player, _ ->
            sendDialogue(player, "You're not quite sure what to make with this.")
            return@on true
        }

        // use bronze wire on bone beads
        onUseWith(IntType.ITEM, Items.BRONZE_WIRE_1794, Items.BONE_BEADS_618) { player, used, with ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    item(Items.BEADS_OF_THE_DEAD_616.asItem(), "You successfully craft the beads and bronze wire into a necklace which you name, 'Beads of the Dead'.")
                    exec { player, _ ->
                        if (removeItem(player, used) && removeItem(player, with)) {
                            addItemOrDrop(player, Items.BEADS_OF_THE_DEAD_616)
                        }
                    }
                    goto("end")
                }
            }, NPC(NPCs.UNDEAD_ONE_5354)) // pass an NPC because otherwise the exec function freaks out
            return@onUseWith true
        }

        // bury the Zadimus corpse
        on(Items.ZADIMUS_CORPSE_610, IntType.ITEM, "bury") { player, _ ->
            if (inInventory(player, Items.SPADE_952)) {
                sendMessage(player, "You feel an unearthly compunction to bury this corpse!")

                // check if player is by tribal statue
                if (player.location.x in 2795..2796 && player.location.y == 3089) {
                    queueScript(player, 0) { stage ->
                        when (stage) {
                            // dig
                            0 -> {
                                animate(player, HUMAN_DIG_SPADE)
                                sendMessage(player, "You dig a hole for the remains.")
                                return@queueScript delayScript(player, Animation(HUMAN_DIG_SPADE).duration + 1)
                            }

                            // bury
                            1 -> {
                                animate(player, Animations.HUMAN_BURYING_BONES_827)
                                sendMessage(player, "You lay the remains of Zadimus to rest.")
                                return@queueScript delayScript(player, Animation(Animations.HUMAN_BURYING_BONES_827).duration + 1)
                            }

                            // moaning
                            2 -> {
                                sendDialogue(player, "You hear an unearthly moaning sound as you see an apparition materialise right in front of you.")
                                return@queueScript delayScript(player, 6)
                            }

                            // convo
                            3 -> {
                                // spawn Zadimus (he will clear after a bit)
                                val loc = if (player.location.x == 2795) Location(2796, 3089, 0) else Location(2795, 3089, 0)
                                val zaddy = core.game.node.entity.npc.NPC.create(NPCs.SPIRIT_OF_ZADIMUS_501, loc)
                                zaddy.init()
                                DialogueLabeller.open(player, ZadimusDialogueFile(), zaddy)
                                return@queueScript stopExecuting(player)
                            }
                        }
                        return@queueScript stopExecuting(player)
                    }
                } else sendDialogue(player, "You hear a ghostly wailing sound coming from the corpse and a whispering voice says, 'Let me rest in a sacred place and assist you I will'.")
            } else sendMessage(player, "You need a spade to bury this.")
            return@on true
        }

        // bone shard received from buring the Zadimus corpse
        on(Items.BONE_SHARD_604, IntType.ITEM, "inspect") { player, _ ->
            sendDialogueLines(player, "You look at the shard of bone. The words of Zadimus come back to", "you. ${colorize("%B'I am the key, but only kin may approach her.'")}")
            return@on true
        }

        // bone shard received from buring the Zadimus corpse
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.BONE_SHARD_604) { player, _, with ->
            if (getAttribute(player, ShiloVillage.ATTR_FOUND_RASHI_TOMB, false)) {
                if (getDynLevel(player, Skills.CRAFTING) >= 20) {
                    if (removeItem(player, with)) {
                        addItemOrDrop(player, Items.BONE_KEY_605)
                        sendDialogue(player, "Remembering Zadimus' words and the strange bone lock, you start to craft the bone. You successfully make a key out of the bone shard.")
                    }
                } else sendDialogue(player, "You need to have a Crafting level of at least 20 to work this material.")
            } else sendDialogue(player, "You're not quite sure what to make with this. Perhaps it will come to you as you discover more about Rashiliyia?")
            return@onUseWith true
        }
    }
}
package content.quest.enlightenedjourney

import content.data.Quests
import content.travel.BalloonFlightInterface
import content.travel.BalloonTravelInterface
import content.travel.BalloonTravelLocation
import content.quest.enlightenedjourney.BalloonExperimentCutscene
import content.quest.enlightenedjourney.SecondBalloonExperimentCutscene
import content.quest.enlightenedjourney.EnlightenedJourney
import core.api.addItem
import core.api.addItemOrDrop
import core.api.amountInBank
import core.api.amountInInventory
import core.api.finishQuest
import core.api.freeSlots
import core.api.getAttribute
import core.api.getQuest
import core.api.getQuestStage
import core.api.hasAnItem
import core.api.inEquipment
import core.api.openDialogue
import core.api.openInterface
import core.api.removeItem
import core.api.sendMessage
import core.api.setAttribute
import core.api.setQuestStage
import core.api.teleport
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.scaling.Batching

/**
 * Dialogue between Auguste and the player for the Enlightened Journey quest.
 * @author Edith
 */

@Initializable
class AugusteDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun newInstance(player: Player): DialoguePlugin {
        return AugusteDialogue(player)
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, AugusteDialogueFile(), npc)
        return false
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.AUGUSTE_5049)
    }
}

class AugusteTalkListener : InteractionListener {
    override fun defineListeners() {
        on(NPCs.AUGUSTE_5049, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, AugusteDialogueFile(), node.asNpc())
            return@on true
        }
    }
}

private fun checkAllItemsDelivered(player: Player): Boolean {
    val allDelivered = getAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, false) &&
            getAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, false) &&
            getAttribute(player, EnlightenedJourney.ATTRIBUTE_SANDBAGS_DELIVERED, false) &&
            getAttribute(player, EnlightenedJourney.ATTRIBUTE_SILK_DELIVERED, false) &&
            getAttribute(player, EnlightenedJourney.ATTRIBUTE_BOWL_DELIVERED, false)
    if (allDelivered) {
        setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_WILLOW_BASKET)
    }
    return allDelivered
}

private fun questStageLabel(stage: Int) = "quest_stage_$stage"

private val EnlightenedJourneyListenersDyed = content.quest.enlightenedjourney.EnlightenedJourneyListeners.DYED_BALLOONS.values

/** The papyrus and wool (or the structure they make) and a candle are still to hand. */
private fun hasOrigamiMaterials(player: Player): Boolean =
    amountInInventory(player, Items.BALLOON_STRUCTURE_9933) > 0 ||
        (amountInInventory(player, Items.PAPYRUS_970) > 0 && amountInInventory(player, Items.BALL_OF_WOOL_1759) > 0 &&
            (amountInInventory(player, Items.CANDLE_36) > 0 || amountInInventory(player, Items.BLACK_CANDLE_38) > 0))

// academy: Auguste turns away banknotes of the four materials (transcript: "What am I supposed to do with a note?")
private fun hasNotedMaterial(player: Player): Boolean =
    intArrayOf(Items.PAPYRUS_970, Items.BALL_OF_WOOL_1759, Items.POTATOES10_5438, Items.CANDLE_36).any {
        val noted = ItemDefinition.forId(it).noteId
        noted > 0 && noted != it && amountInInventory(player, noted) > 0 && amountInInventory(player, it) == 0
    }

private fun hasBomberCap(player: Player): Boolean {
    return hasAnItem(player, arrayOf(Items.BOMBER_CAP_9945, Items.CAP_AND_GOGGLES_9946), false).exists()
}

private fun hasBomberJacket(player: Player): Boolean {
    return hasAnItem(player, Items.BOMBER_JACKET_9944).exists()
}

private fun hasLostBomberReward(player: Player): Boolean {
    return !hasBomberCap(player) || !hasBomberJacket(player)
}

private fun hasCapAndGoggles(player: Player): Boolean {
    val hasCap = amountInInventory(player, Items.BOMBER_CAP_9945) >= 1 || inEquipment(player, Items.BOMBER_CAP_9945)
    val hasGoggles = amountInInventory(player, Items.GNOME_GOGGLES_9472) >= 1 || inEquipment(player, Items.GNOME_GOGGLES_9472)
    return hasCap && hasGoggles
}

class AugusteDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        assignToIds(NPCs.AUGUSTE_5049)
        exec { player, _ ->
            loadLabel(player, "quest_stage_" + getQuestStage(player, Quests.ENLIGHTENED_JOURNEY))
        }

        label("quest_stage_0")
            // academy: without the requirements Auguste keeps his secret (transcript)
            exec { player, _ ->
                if (!getQuest(player, Quests.ENLIGHTENED_JOURNEY).hasRequirements(player)) {
                    loadLabel(player, "requirements_not_met")
                }
            }
            npc(FacialExpression.HAPPY, "Greetings! Would you like to be my number one accomplice? I mean, assistant?")
            player(FacialExpression.ASKING, "Who are you?")
            npc(FacialExpression.HAPPY, "I am Auguste. I am going to be the first balloonist in all of Gielinor!")
            player(FacialExpression.HALF_THINKING, "Balloo-what? I thought only monks lived on Entrana.")
            npc(FacialExpression.SUSPICIOUS, "Well, they do...I was a monk. But I'm so sick of living on this island! I want to explore new frontiers!")
            player(FacialExpression.LAUGH, "And go where no man has gone before?")
            npc(FacialExpression.HAPPY, "Maybe! That sounds good. I was thinking just over to Taverley, though.")
            player(FacialExpression.ASKING, "Why not take the boat then?")
            npc(FacialExpression.ANGRY, "Ugh! Ocean! Don't talk to me about the ocean...oh dear...I feel ill.")
            player(FacialExpression.AMAZED_TALKING, "Whoa, ok, no ocean. How exactly are you going to get off the island, then?")
            npc(FacialExpression.NEUTRAL, "I have devised a new way to travel. But I need an assistant balloonist to help me build my design.")
            npc(FacialExpression.HALF_ASKING, "Are you an experienced adventurer willing to help me?")
            options(
                DialogueOption("sign_me_up", "Yes.", spokenText = "Yes! Sign me up.", expression = FacialExpression.FRIENDLY),
                DialogueOption("decline_quest", "No.", spokenText = "I don't think so."),
                title = "Start the Enlightened Journey quest?"
            )

        label("decline_quest")
            npc("Oh, never mind then.")

        label("sign_me_up")
            npc(FacialExpression.HAPPY, "Wonderful! Let's get started.")
            player(FacialExpression.HALF_THINKING, "Wait. I still don't know exactly what we're doing.")
            npc(FacialExpression.AMAZED_TALKING, "Of course, of course, how foolish of me. Well, we are going to make a balloon.")
            player(FacialExpression.HALF_THINKING, "Which is what exactly?")
            npc(FacialExpression.HAPPY, "Let me show you!")
            exec { player, _ ->
                openInterface(player, 472)
                setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_QUEST_STARTED)
            }

        label("requirements_not_met")
            npc("Greetings!")
            player("What are you doing?")
            npc("Ah, it's a secret I'm afraid.")
            exec { player, _ ->
                sendMessage(player, "You do not meet all of the requirements to start the Enlightened Journey quest.")
            }

        label(questStageLabel(EnlightenedJourney.STAGE_QUEST_STARTED))
            player(FacialExpression.LAUGH, "How exactly do you plan to get to Taverley in that? How will it work?")
            npc(FacialExpression.FRIENDLY, "Have you noticed how ashes float above fires for long periods of time?")
            goto("ashes_float")

        label("ashes_float")
            options(
                DialogueOption("whats_your_point", "Umm, yes. What's your point?", "What's your point?", FacialExpression.THINKING),
                DialogueOption("cant_see_detail", "Err, no. I can't see that kind of detail.")
            )

        label("cant_see_detail")
            npc("You don't? Oh...well...it's just, they rise, you know, from the fire... Maybe you should pay more attention to things!")
            goto("ashes_float")

        label("whats_your_point")
            npc(FacialExpression.HAPPY, "Don't you see? It's the hot air! It rises, taking the ashes with it.")
            npc(FacialExpression.HAPPY, "I had this epiphany while I was at the glass blower's house. If we pump hot air into an envelope it will rise because it is lighter than the cold air around it.")
            player(FacialExpression.HALF_THINKING, "Come again?")
            npc("We are going to sew a big sack and light a fire under it. Once the sack fills with hot air it will begin to rise, taking us along with it in the basket.")
            player(FacialExpression.HALF_WORRIED, "You seem pretty confident about this. Have you tested it?")
            npc(FacialExpression.SAD_TALKING, "Well, no. You see, I don't have the materials here to make any test balloons.")
            npc(FacialExpression.HAPPY, "That's where you come in!")
            npc(FacialExpression.HAPPY, "You are going to collect materials for two test runs of the balloon.")
            npc(FacialExpression.HAPPY, "You will need to get three sheets of papyrus, one ball of wool, one full sack of potatoes, and one unlit candle.")
            player(FacialExpression.THINKING, "What am I supposed to do with all of that junk?")
            npc("When you have all of it, bring it to me and I'll explain what to do next. Any questions?")
            player("Where do I get all this stuff?")
            npc(FacialExpression.ANGRY, "You're the adventurer, you should know! Think of logical places, like, churches; they have tons of candles.")
            exec { player, _ ->
                setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_GATHER_MATERIALS)
            }


        label(questStageLabel(EnlightenedJourney.STAGE_GATHER_MATERIALS))
            npc(FacialExpression.ASKING, "Have you gotten the materials?")
            options(
                DialogueOption("are_materials_gathered?", "Yes.", expression = FacialExpression.HAPPY),
                DialogueOption("failure_not_option", "No."),
                DialogueOption("what_materials_needed", "What do I need to get again?")
            )

        label("are_materials_gathered?")
            exec { player, _ ->
                if (amountInInventory(player, Items.PAPYRUS_970) >= 3
                    && amountInInventory(player, Items.BALL_OF_WOOL_1759) >= 1
                    && amountInInventory(player, Items.POTATOES10_5438) >= 1
                    && amountInInventory(player, Items.CANDLE_36) >= 1
                ) {
                    setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_ORIGAMI_BALLOON)
                    loadLabel(player, "materials_are_gathered")
                } else {
                    loadLabel(player, "missing_materials")
                }
            }

        label("failure_not_option")
            npc("Failure is not an option.")

        label("what_materials_needed")
            npc("You will need to get three sheets of papyrus, one ball of wool, one full sack of potatoes, and one unlit candle.")

        label("missing_materials")
            exec { player, _ ->
                val papyrus = amountInInventory(player, Items.PAPYRUS_970)
                val wool = amountInInventory(player, Items.BALL_OF_WOOL_1759) >= 1
                val potatoes = amountInInventory(player, Items.POTATOES10_5438) >= 1
                val candle = amountInInventory(player, Items.CANDLE_36) >= 1

                val hasAllPapyrus = papyrus >= 3
                val hasSomePapyrus = papyrus in 1..2
                val hasNoPapyrus = papyrus == 0

                when {
                    hasNoPapyrus && !wool && !potatoes && !candle -> loadLabel(player, "missing_all_materials")
                    // academy: the 2009 table (transcript): material in noted form, then one line per combination
                    hasNotedMaterial(player) -> loadLabel(player, "noted_materials")
                    hasSomePapyrus && !wool && !potatoes && !candle -> loadLabel(player, "missing_papyrus_potatoes_and_candle")
                    !hasAllPapyrus && wool && potatoes && candle -> loadLabel(player, "missing_more_papyrus")
                    hasAllPapyrus && !wool && potatoes && candle -> loadLabel(player, "missing_wool")
                    hasAllPapyrus && wool && potatoes && !candle -> loadLabel(player, "missing_candle")
                    hasAllPapyrus && wool && !potatoes && candle -> loadLabel(player, "missing_potatoes")
                    !hasAllPapyrus && !wool && potatoes && candle -> loadLabel(player, "missing_papyrus_and_wool")
                    !hasAllPapyrus && wool && potatoes && !candle -> loadLabel(player, "missing_papyrus_and_candle")
                    !hasAllPapyrus && wool && !potatoes && candle -> loadLabel(player, "missing_papyrus_and_potatoes")
                    hasAllPapyrus && !wool && potatoes && !candle -> loadLabel(player, "missing_wool_and_candle")
                    hasAllPapyrus && !wool && !potatoes && candle -> loadLabel(player, "missing_wool_and_potatoes")
                    hasAllPapyrus && wool && !potatoes && !candle -> loadLabel(player, "missing_candle_and_potatoes")
                    !hasAllPapyrus && !wool && potatoes && !candle -> loadLabel(player, "missing_wool_papyrus_and_candle")
                    !hasAllPapyrus && !wool && !potatoes && candle -> loadLabel(player, "missing_wool_papyrus_and_potatoes")
                    !hasAllPapyrus && wool && !potatoes && !candle -> loadLabel(player, "missing_papyrus_potatoes_and_candle")
                    hasAllPapyrus && !wool && !potatoes && !candle -> loadLabel(player, "missing_wool_candle_and_potatoes")
                }
            }

        label("missing_all_materials")
            npc(FacialExpression.SAD_TALKING, "You don't seem to have any of the materials.")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool, three sheets of papyrus, an unlit candle, and a full sack of potatoes.")

        label("missing_more_papyrus")
            npc(FacialExpression.SAD_TALKING, "You need more papyrus.")

        label("noted_materials")
            npc(FacialExpression.ANGRY, "What am I supposed to do with a note? I can't make a balloon from notes!")

        label("missing_wool")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool.")

        label("missing_candle")
            npc(FacialExpression.SAD_TALKING, "You need an unlit candle.")

        label("missing_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need a full sack of potatoes.")

        label("missing_papyrus_and_wool")
            npc(FacialExpression.SAD_TALKING, "You need more papyrus and a ball of wool.")

        label("missing_papyrus_and_candle")
            npc(FacialExpression.SAD_TALKING, "You need papyrus and an unlit candle.")

        label("missing_papyrus_and_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need more papyrus and a full sack of potatoes.")

        label("missing_wool_and_candle")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool and an unlit candle.")

        label("missing_wool_and_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool and a full sack of potatoes.")

        label("missing_candle_and_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need an unlit candle and a full sack of potatoes.")

        label("missing_wool_papyrus_and_candle")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool, an unlit candle, and papyrus.")

        label("missing_wool_papyrus_and_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool, papyrus, and a full sack of potatoes.")

        label("missing_papyrus_potatoes_and_candle")
            npc(FacialExpression.SAD_TALKING, "You need more papyrus, a full sack of potatoes, and an unlit candle.")

        label("missing_wool_candle_and_potatoes")
            npc(FacialExpression.SAD_TALKING, "You need a ball of wool, an unlit candle, and a full sack of potatoes.")

        label("materials_are_gathered")
            npc(FacialExpression.HAPPY, "Good, you have everything! Now, I need you to create an origami balloon.")
            player(FacialExpression.HALF_THINKING, "How do you make the origami balloon?")
            npc(FacialExpression.HAPPY, "First, use the papyrus on the ball of wool. The papyrus is folded into an origami box and the yarn will support the heat source.")
            npc(FacialExpression.HAPPY, "Next, add the unlit candle to the balloon structure. It will act as the heat source.")
            npc(FacialExpression.HAPPY, "Once you have done that let me know and we will begin our experiment.")

        label(questStageLabel(EnlightenedJourney.STAGE_ORIGAMI_BALLOON))
            exec { player, _ ->
                if (amountInInventory(player, Items.ORIGAMI_BALLOON_9934) >= 1) {
                    loadLabel(player, "first_experiment")
                } else {
                    loadLabel(player, "no_origami_balloon")
                }
            }

        label("no_origami_balloon")
            // academy: the transcript's three cases: a dyed balloon, the materials still in hand, or materials lost
            exec { player, _ ->
                when {
                    EnlightenedJourneyListenersDyed.any { amountInInventory(player, it) > 0 } -> loadLabel(player, "dyed_origami_balloon")
                    hasOrigamiMaterials(player) -> loadLabel(player, "how_make_origami")
                    else -> loadLabel(player, "lost_origami_materials")
                }
            }

        label("dyed_origami_balloon")
            npc("I just need a plain origami balloon. The dye could contaminate the experiment.")
            goto("lost_origami_materials")

        label("lost_origami_materials")
            options(
                DialogueOption("how_make_origami", "How do you make the origami balloon?"),
                DialogueOption("what_materials_needed", "I lost some items, what do I need again?")
            )

        label("how_make_origami")
            player("How do you make the origami balloon?")
            npc("First, use the papyrus on the ball of wool. The papyrus is folded into an origami box and the yarn will support the heat source.")
            npc("Next, add the unlit candle to the balloon structure. It will act as the heat source.")
            npc("Once you have done that let me know and we will begin our experiment.")

        label("first_experiment")
            player(FacialExpression.HAPPY, "I finished the origami balloon!")
            npc(FacialExpression.HAPPY, "Wonderful! I'll take that, and we'll conduct our first experiment.")
            exec { player, _ ->
                removeItem(player, Item(Items.ORIGAMI_BALLOON_9934, 1))
                BalloonExperimentCutscene(player).start()
            }

        label(questStageLabel(EnlightenedJourney.STAGE_FIRST_EXPERIMENT))
            npc(FacialExpression.HAPPY, "Do you have the other two sheets of papyrus and a full sack of potatoes?")
            options(
                DialogueOption("has_second_materials", "Yes, I have them here."),
                DialogueOption("misplaced_second_materials", "Oh, I've misplaced them.")
            )

        label("has_second_materials")
            exec { player, _ ->
                val hasPapyrus = amountInInventory(player, Items.PAPYRUS_970) >= 2
                val hasPotatoes = amountInInventory(player, Items.POTATOES10_5438) >= 1
                when {
                    hasPapyrus && hasPotatoes -> loadLabel(player, "second_experiment")
                    !hasPapyrus && hasPotatoes -> loadLabel(player, "missing_papyrus_second")
                    hasPapyrus && !hasPotatoes -> loadLabel(player, "missing_potatoes_second")
                    else -> loadLabel(player, "missing_both_second")
                }
            }

        label("misplaced_second_materials")
            npc("Failure is not an option.")

        label("missing_papyrus_second")
            npc(FacialExpression.SAD_TALKING, "You need more papyrus.")

        label("missing_potatoes_second")
            npc(FacialExpression.SAD_TALKING, "You need a full sack of potatoes.")

        label("missing_both_second")
            npc(FacialExpression.SAD_TALKING, "You need a full sack of potatoes and more papyrus.")

        label("second_experiment")
            npc(FacialExpression.HAPPY, "Commendable. If I may have those, I will construct this experiment.")
            exec { player, _ ->
                removeItem(player, Item(Items.PAPYRUS_970, 2))
                removeItem(player, Item(Items.POTATOES10_5438, 1))
                SecondBalloonExperimentCutscene(player).start()
            }

        label(questStageLabel(EnlightenedJourney.STAGE_SECOND_EXPERIMENT))
            player(FacialExpression.HALF_THINKING, "Those peasants... where did they come from?")
            npc("Ahh, the flash mob phenomenon. Many have hypothesized that they are beings of great power sent to smite those who question the gods.")
            player(FacialExpression.HALF_THINKING, "And this isn't worrying because...?")
            npc(FacialExpression.HAPPY, "Don't worry! I know exactly what I'm doing.")
            npc(FacialExpression.HAPPY, "Those experiments went extraordinarily well.")
            player(FacialExpression.HALF_WORRIED, "Was I the ONLY one who saw them burning?", "BURNING???")
            npc(FacialExpression.HAPPY, "Yes, very well indeed. Now we will start building the balloon that will carry us off the island.")
            npc(FacialExpression.HAPPY, "This task will be much greater than the last two. I hope you are prepared for it.")
            player("This is madness.")
            npc(FacialExpression.HAPPY, "You need to get the following items:")
            npc(FacialExpression.HAPPY, "Yellow dye", "Red dye", "Ten pieces of silk", "A clay bowl")
            npc(FacialExpression.HAPPY, "and eight sandbags.")
            npc(FacialExpression.HAPPY, "Sandbags can be made by getting empty sacks and filling them at the sand pit here on Entrana.")
            npc(FacialExpression.HAPPY, "However, there are other sand pits around the world that will work as well; there is one in Yanille, Rellekka, and Zanaris.")
            npc("You can bring items back to me as you get them, while you are waiting for the tree to grow.")
            player(FacialExpression.HALF_THINKING, "What tree?")
            npc("I am going to give you a willow sapling and a basket of apples. You must plant the willow sapling at a tree patch.")
            npc("If you give the basket of apples to the gardener near the patch, he will look after the tree for you while it grows.")
            npc("Don't lose the sapling! It took me a long time to save up enough for one. If you do, you'll have to pay me 30,000 coins for a new one.")
            npc("Once the tree is fully grown, cut twelve branches from it using secateurs. Bring the branches back here and use them on the metal frame on the platform to create the basket.")
            npc(FacialExpression.HAPPY, "Here you go. Now be very careful not to lose it!")
            exec { player, _ ->
                addItem(player, Items.AUGUSTES_SAPLING_9932)
                addItem(player, Items.APPLES5_5386)
                setQuestStage(player, Quests.ENLIGHTENED_JOURNEY, EnlightenedJourney.STAGE_MAIN_BALLOON)
            }

        label(questStageLabel(EnlightenedJourney.STAGE_MAIN_BALLOON))
            npc(FacialExpression.HAPPY, "Do you have anything for me?")
            options(
                DialogueOption("yes_give_items", "Yes, I want to give you some items."),
                DialogueOption("trouble_finding_items", "I'm having trouble finding some items."),
                DialogueOption("lost_sapling_check", "I have lost my willow sapling. Can I buy a replacement?",
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SAPLING_PLANTED, false)
                    }),
            )

        label("yes_give_items")
            options(
                DialogueOption(
                    "give_dye", "Dye.", "Here's the dye.", FacialExpression.NEUTRAL, false,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, false) ||
                                !getAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, false)
                    }),
                DialogueOption(
                    "give_sandbags", "Sandbags.", "Here are the sandbags.", FacialExpression.NEUTRAL, false,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SANDBAGS_DELIVERED, false)
                    }),
                DialogueOption(
                    "give_silk", "Silk.", "Here's the silk.", FacialExpression.NEUTRAL, false,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SILK_DELIVERED, false)
                    }),
                DialogueOption(
                    "give_bowl", "Bowl.", "Here's the bowl.", FacialExpression.NEUTRAL, false,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_BOWL_DELIVERED, false)
                    }),
                DialogueOption("nowhere", "Never mind."),
            )

        label("all_items_delivered")
            npc(FacialExpression.HAPPY, "That's the last of it!")
            goto(questStageLabel(EnlightenedJourney.STAGE_WILLOW_BASKET))

        label("noted_item")
            npc(FacialExpression.SAD, "What am I supposed to do with a note? I can't make a balloon from notes!")
            goto("yes_give_items")

        label("give_dye")
            exec { player, _ ->
                val needsYellow = !getAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, false)
                val needsRed = !getAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, false)

                val hasNoted = (needsYellow && amountInInventory(player, Items.YELLOW_DYE_1766) >= 1) ||
                        (needsRed && amountInInventory(player, Items.RED_DYE_1764) >= 1)
                val hasYellow = needsYellow && amountInInventory(player, Items.YELLOW_DYE_1765) >= 1
                val hasRed = needsRed && amountInInventory(player, Items.RED_DYE_1763) >= 1
                when {
                    hasYellow && hasRed -> loadLabel(player, "give_both_dyes")
                    hasYellow -> loadLabel(player, "give_yellow_dye")
                    hasRed -> loadLabel(player, "give_red_dye")
                    hasNoted -> loadLabel(player, "noted_item")
                    else -> loadLabel(player, "no_dye")
                }
            }

        label("give_both_dyes")
            npc(FacialExpression.HAPPY, "Ah, wonderful, yellow dye. Thank you.")
            exec { player, _ ->
                removeItem(player, Item(Items.YELLOW_DYE_1765, 1))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, true)
            }
            npc(FacialExpression.HAPPY, "Red dye. Thank you.")
            exec { player, _ ->
                removeItem(player, Item(Items.RED_DYE_1763, 1))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("give_yellow_dye")
            npc(FacialExpression.HAPPY, "Ah, wonderful, yellow dye. Thank you.")
            exec { player, _ ->
                removeItem(player, Item(Items.YELLOW_DYE_1765, 1))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("give_red_dye")
            npc(FacialExpression.HAPPY, "Red dye! Thank you.")
            exec { player, _ ->
                removeItem(player, Item(Items.RED_DYE_1763, 1))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("no_dye")
            npc("You don't have any dye with you.")
            npc("I need red and yellow dye for the balloon.")
            goto("yes_give_items")

        label("give_sandbags")
            exec { player, _ ->
                val hasSandbags = amountInInventory(player, Items.SANDBAG_9943) >= 8
                when {
                    hasSandbags -> loadLabel(player, "take_sandbags")
                    else -> loadLabel(player, "not_enough_sandbags")
                }
            }

        label("take_sandbags")
            npc(FacialExpression.HAPPY, "Sandbags, thank you. This will allow us to change height.")
            exec { player, _ ->
                removeItem(player, Item(Items.SANDBAG_9943, 8))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_SANDBAGS_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("not_enough_sandbags")
            npc(FacialExpression.SAD, "You don't have enough sandbags. Please bring me eight.")
            npc(FacialExpression.HAPPY, "Sandbags can be made by getting empty sacks and filling them at the sandpit here on Entrana.")
            npc(FacialExpression.HAPPY, "However, there are other sand pits around the world that will work as well.")
            goto("yes_give_items")

        label("give_silk")
            exec { player, _ ->
                val hasEnough = amountInInventory(player, Items.SILK_950) >= 10
                val hasNoted = amountInInventory(player, Items.SILK_951) >= 1

                when {
                    hasEnough -> loadLabel(player, "take_silk")
                    hasNoted -> loadLabel(player, "noted_item")
                    else -> loadLabel(player, "not_enough_silk")
                }
            }

        label("take_silk")
            npc(FacialExpression.HAPPY, "Silk for the balloon, thank you.")
            exec { player, _ ->
                removeItem(player, Item(Items.SILK_950, 10))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_SILK_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("not_enough_silk")
            npc("You don't have enough silk. Please bring me ten pieces.")
            goto("yes_give_items")

        label("give_bowl")
            exec { player, _ ->
                val hasBowl = amountInInventory(player, Items.BOWL_1923) >= 1
                val hasNoted = amountInInventory(player, Items.BOWL_1924) >= 1

                when {
                    hasBowl -> loadLabel(player, "take_bowl")
                    hasNoted -> loadLabel(player, "noted_item")
                    else -> loadLabel(player, "no_bowl")
                }
            }

        label("take_bowl")
            npc(FacialExpression.HAPPY, "Ah the bowl. This will be used to hold the fuel while it heats the air in the balloon.")
            exec { player, _ ->
                removeItem(player, Item(Items.BOWL_1923, 1))
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_BOWL_DELIVERED, true)
                if (checkAllItemsDelivered(player)) {
                    loadLabel(player, "all_items_delivered")
                } else {
                    loadLabel(player, "yes_give_items")
                }
            }

        label("no_bowl")
            npc("I need a plain clay-fired bowl; they're quite easy to come by.") //"ease" seems to be an authentic typo.
            goto("yes_give_items")

        label("lost_sapling_check")
            exec { player, _ ->
                val hasSapling = amountInInventory(player, Items.AUGUSTES_SAPLING_9932) >= 1 ||
                        amountInBank(player, Items.AUGUSTES_SAPLING_9932) >= 1 ||
                        getAttribute(player, EnlightenedJourney.ATTRIBUTE_SAPLING_PLANTED, false)
                if (hasSapling) {
                    loadLabel(player, "dont_be_greedy")
                } else {
                    loadLabel(player, "sapling_replacement_offer")
                }
            }

        label("dont_be_greedy")
            npc("You already have one! Don't be greedy.")

        label("sapling_replacement_offer")
            npc("It will cost you 30,000 gold coins to replace it, do you want to pay that?")
            options(
                DialogueOption("sapling_replacement_yes", "Yes."),
                DialogueOption("nowhere", "No way!"),
            )

        label("sapling_replacement_yes")
            exec { player, _ ->
                if (amountInInventory(player, Items.COINS_995) >= 30000) {
                    loadLabel(player, "sapling_replacement_success")
                } else {
                    loadLabel(player, "sapling_replacement_failure")
                }
            }

        label("sapling_replacement_success")
            npc("Here you go. Now be very careful not to lose it again!")
            exec { player, _ ->
                if (removeItem(player, Item(Items.COINS_995, 30000))) addItemOrDrop(player, Items.AUGUSTES_SAPLING_9932)
            }

        //fallback, no source for what happens when the player has insufficient funds.
        label("sapling_replacement_failure")
            exec { player, _ ->
                sendMessage(player, "You need 30,000 coins.")
            }

        label("trouble_finding_items")
            npc("What do you need help with?")
            options(
                DialogueOption(
                    "hint_dye", "Dye.", skipPlayer = true,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_YELLOW_DYE_DELIVERED, false) ||
                                !getAttribute(player, EnlightenedJourney.ATTRIBUTE_RED_DYE_DELIVERED, false)
                    }),
                DialogueOption(
                    "hint_sandbags", "Sandbags.", skipPlayer = true,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SANDBAGS_DELIVERED, false)
                    }),
                DialogueOption(
                    "hint_silk", "Silk.", skipPlayer = true,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SILK_DELIVERED, false)
                    }),
                DialogueOption(
                    "hint_bowl", "Bowl.", skipPlayer = true,
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_BOWL_DELIVERED, false)
                    }),
                DialogueOption("nowhere", "Never mind.", skipPlayer = true)
            )

        label("hint_dye")
            npc("I was told a while ago that there was a witch who made dye in Draynor Village. Maybe you should start by looking there.")

        label("hint_sandbags")
            npc("Sandbags can be made by getting empty sacks and filling them at the sandpit here on Entrana.")
            npc("However, there are other sand pits around the world that will work as well; there is one in Yanille, Rellekka, and Zanaris.")

        label("hint_silk")
            npc("Hmm, I believe silk is imported from the desert. Perhaps someone there can tell you where to find it.")

        label("hint_bowl")
            npc("I think there is a spare one in the glass blower's house. I rent a room from him there, so I don't think he'll mind you taking it.")

        label(questStageLabel(EnlightenedJourney.STAGE_WILLOW_BASKET))
            npc(FacialExpression.HAPPY, "You just need to build the basket and I can finish the balloon! How are you getting on with the willow?")
            options(
                DialogueOption("lost_sapling_check", "I have lost my willow sapling. Can I buy a replacement?",
                    optionIf = { player, _ ->
                        !getAttribute(player, EnlightenedJourney.ATTRIBUTE_SAPLING_PLANTED, false)
                    }),
                DialogueOption("build_the_basket", "What do I do again?", expression = FacialExpression.HALF_THINKING),
                DialogueOption("nowhere", "Fine thanks."),
            )

        label("build_the_basket")
            npc(FacialExpression.HAPPY, "Use the willow sapling I gave you to grow a willow tree. Cut twelve branches from it using secateurs. Use the branches on the platform here.")

        label(questStageLabel(EnlightenedJourney.STAGE_FLIGHT))
            npc(FacialExpression.HAPPY, "Well, let's get going!")
            options(
                DialogueOption("wait_tell_me", "Wait, tell me what we're doing.", spokenText = "Wait; tell me what we're doing."),
                DialogueOption("maiden_voyage", "Okay."),
                DialogueOption("nowhere", "No, I'm not ready.")
            )

        label("wait_tell_me")
            npc("Theoretically, we are ready for the maiden voyage.")
            player("Theoretically?")
            npc("Well, of course. With you piloting I am sure we will survive.")
            player("WHAT!? This is your balloon! Why aren't you going to pilot it? And what do you mean 'survive'? You never said anything about me flying this bird!")
            npc("Don't be silly. I'm not going to pilot it. We will be safe in the basket, the only thing we will lose are the logs.")
            npc("You will pilot it, won't you?")
            options(
                DialogueOption("fine_i_will", "Fine, I will.", spokenText = "Fine, I will. So how do I control the balloon?"),
                DialogueOption("no_way", "No way!")
            )

        label("no_way")

        label("fine_i_will")
            npc("Wonderful! Let me explain my hypothesis on how to control a balloon.")
            player("Oh no, not another hypothesis!")
            npc("The balloon needs ten normal logs for fuel. I believe the balloon will be controlled based on weight, so you must not have more than 40 kg with you.")
            npc("Also, I seem to have lost my tinderbox...do you think you could bring one? We need it to light the fire.")
            player("And here, I thought all the legwork was done. Fine, I'll bring a tinderbox.")
            npc("Right! So, the balloon mechanics. Your prime direction will always be to land the balloon on the target at the end of our route.")
            npc("I've written to some friends in Taverley who have kindly painted one on the ground there.")
            npc("We must avoid everything, because the balloon is very fragile. Even clouds will be dangerous! But if my calculations are correct, we will be able to squeeze through some surprising spaces, if you pilot it well.")
            npc("Those sandbags you made earlier will give the balloon a big lift when dropped, whereas adding the logs will only make it rise a little bit. But don't use them up too quickly! We have no way of replenishing them.")
            npc("If you do run out of logs and sandbags you will not be able to go up any longer. Just make the best of it and hope we can make it to our destination without going upwards.")
            npc("I've added two ropes, the red one is an emergency rope, it will let the hot air out of the balloon and we will drop quickly. The other rope will only drop us a little.")
            npc("If we get into tribb...beg your pardon, trouble, in all likelihood we will crash. But do not fear! We should be fine. Just make sure you come back to Entrana so we can try again.")
            npc("If it all goes horribly wrong, you can always bail. If we're still over Entrana, we can land quickly and try again. However, once past the island, we will crash.")
            npc("Are you ready to go?")
            options(
                DialogueOption("maiden_voyage", "Yes.", spokenText = "Okay."),
                DialogueOption("nowhere", "No, I'm not ready.")
            )

        label("maiden_voyage")
            exec { player, _ ->
                when {
                    player.familiarManager.hasFamiliar() -> loadLabel(player, "maiden_voyage_pet") // academy: transcript's pet check
                    player.settings.weight > 40.0 -> loadLabel(player, "maiden_voyage_heavy")
                    amountInInventory(player, Items.TINDERBOX_590) < 1 -> loadLabel(player, "maiden_voyage_tinderbox")
                    Batching.held(player, Items.LOGS_1511) < 10 -> loadLabel(player, "maiden_voyage_logs")
                    else -> loadLabel(player, "maiden_voyage_start")
                }
            }

        label("maiden_voyage_pet")
            npc("You need to put your pet into your inventory before the flight.")

        label("maiden_voyage_heavy")
            npc("You have too much weight in your bag. You may only bring 40kg of weight.")

        label("maiden_voyage_tinderbox")
            npc("You need a tinderbox.")

        label("maiden_voyage_logs")
            npc("You don't have enough logs. You need ten normal logs.")

        label("maiden_voyage_start")
            exec { player, _ ->
                if (Batching.take(player, Item(Items.LOGS_1511, 10))) {
                    BalloonFlightInterface.startQuestFlight(player)
                } else {
                    loadLabel(player, "maiden_voyage_logs")
                }
            }

        label(questStageLabel(EnlightenedJourney.STAGE_CLAIM_REWARD))
            npc(FacialExpression.HAPPY, "We have travelled in a way that no man has travelled before! The next step will be to go where no men have gone before.")
            npc(FacialExpression.HAPPY, "@name, it has been a privilege flying with you.")
            npc(FacialExpression.HAPPY, "For all your hard work, I give you this jacket and cap for future ballooning adventures.")
            exec { player, _ ->
                if (freeSlots(player) < 2) {
                    loadLabel(player, "reward_no_space")
                } else {
                    finishQuest(player, Quests.ENLIGHTENED_JOURNEY)
                }
            }

        label("reward_no_space")
            npc("You don't have enough space in your inventory. Speak to me again when you do.")

        label(questStageLabel(EnlightenedJourney.STAGE_COMPLETE))
            exec { player, talkingNpc ->
                if (talkingNpc.originalId == 5062) {
                    loadLabel(player, "post_quest_taverley")
                } else {
                    loadLabel(player, "post_quest_entrana")
                }
            }

        label("post_quest_taverley")
            player("So what are you going to do now?")
            npc("I am considering starting a balloon enterprise. People all over Gielinor will be able to travel in a new, exciting way.")
            npc("As my first assistant, you will always be welcome to use a balloon. You'll have to bring your own fuel, though.")
            player("Thanks!")
            npc("I will base my operations in Entrana. If you'd like to travel to new places, come see me there.")
            npc("Do you want to use the balloon? Just so you know, some locations require special logs and high Firemaking skills.")
            options(
                DialogueOption("post_quest_yes", "Yes."),
                DialogueOption("nowhere", "No."),
                DialogueOption("post_quest_origami", "Could you tell me how to make an origami balloon?")
            )

        label("post_quest_yes")
            npc("Weapons are not allowed on Entrana. I must search you first.")
            line("You are quickly searched.")
            exec { player, _ ->
                if (ItemDefinition.canEnterEntrana(player)) {
                    loadLabel(player, "enter_entrana_allowed")
                } else {
                    loadLabel(player, "enter_entrana_disallowed")
                }
            }

        label("enter_entrana_allowed")
            exec { player, _ ->
                teleport(player, Location.create(2808, 3354, 0))
            }

        label("enter_entrana_disallowed")
            npc("I'm sorry, no weapons or armour may be worn to Entrana. Come back when you have laid them down.")

        label("post_quest_origami")
            npc("First, use the papyrus on the ball of wool. The papyrus is folded into an origami box and the yarn will support the heat source.")
            npc("Next, add the unlit candle to the balloon structure. It will act as the heat source.")
            npc("Now you have an origami balloon!")
            npc("If you use your origami balloon with any dye, you can change the colour.")
            npc("You can release the balloon and watch it float in the air, just use a tinderbox on it.")

        label("post_quest_entrana")
            exec { player, _ ->
                if (getAttribute(player, EnlightenedJourney.ATTRIBUTE_AUGUSTE_POST_EXPLANATION, false)) {
                    loadLabel(player, "post_quest_options")
                } else {
                    loadLabel(player, "post_quest_greeting")
                }
            }

        label("post_quest_greeting")
            npc("Hello, @name. It is good to see you again. My enterprise has grown since we last met. I've expanded all over Gielinor!")
            npc("If you'd like to go to a new location, you will have to help fly the balloon again. Some of the routes are very dangerous!")
            npc("But each route you complete will earn you Firemaking experience.")
            npc("Once you've opened a route, it only costs 1 log of the corresponding type to travel there again, from any location you've already opened!")
            npc("I have also hired assistants to watch over the balloons at each new location we go to. They will help you get where you want to go.")
            exec { player, _ ->
                setAttribute(player, EnlightenedJourney.ATTRIBUTE_AUGUSTE_POST_EXPLANATION, true)
            }
            goto("post_quest_options")

        label("post_quest_options")
            npc("Do you want to use the balloon? Just so you know, some locations require special logs and high Firemaking skills.")
            options(
                DialogueOption("yes_fly_balloon", "Yes."),
                DialogueOption("nowhere", "No."),
                DialogueOption("post_quest_origami", "Could you tell me how to make an origami balloon?"),
                DialogueOption("replace_bomber_clothes", "Could you replace some items for me?") { player, _ -> hasLostBomberReward(player) },
                DialogueOption("combine_cap_goggles", "Could you combine my cap and goggles?") { player, _ -> hasCapAndGoggles(player) }
            )

        label("replace_bomber_clothes")
            exec { player, _ ->
                if (hasBomberCap(player)) {
                    loadLabel(player, "bomber_cap_owned")
                } else if (freeSlots(player) < 1) {
                    loadLabel(player, "bomber_cap_no_space")
                } else {
                    loadLabel(player, "bomber_cap_replace")
                }
            }

        label("bomber_cap_owned")
            npc("You still seem to have your cap.")
            goto("replace_bomber_jacket")

        label("bomber_cap_no_space")
            npc("You don't have enough free space for your cap.")
            goto("replace_bomber_jacket")

        label("bomber_cap_replace")
            npc("Here's your cap. Try to keep better track of it.")
            exec { player, _ ->
                addItem(player, Items.BOMBER_CAP_9945)
            }
            goto("replace_bomber_jacket")

        label("replace_bomber_jacket")
            exec { player, _ ->
                if (hasBomberJacket(player)) {
                    loadLabel(player, "bomber_jacket_owned")
                } else if (freeSlots(player) < 1) {
                    loadLabel(player, "bomber_jacket_no_space")
                } else {
                    loadLabel(player, "bomber_jacket_replace")
                }
            }

        label("bomber_jacket_owned")
            npc("You don't need a new jacket; you still have your original one.")

        label("bomber_jacket_no_space")
            npc("You don't have enough free space for your jacket.")

        label("bomber_jacket_replace")
            npc("Here's your jacket, to keep you warm during flight.")
            exec { player, _ ->
                addItem(player, Items.BOMBER_JACKET_9944)
            }

        label("combine_cap_goggles")
            exec { player, _ ->
                if (inEquipment(player, Items.BOMBER_CAP_9945) || inEquipment(player, Items.GNOME_GOGGLES_9472)) {
                    loadLabel(player, "combine_cap_goggles_worn")
                } else if (amountInInventory(player, Items.BOMBER_CAP_9945) < 1 || amountInInventory(player, Items.GNOME_GOGGLES_9472) < 1) {
                    loadLabel(player, "combine_cap_goggles_no_space")
                } else {
                    loadLabel(player, "combine_cap_goggles_success")
                }
            }

        label("combine_cap_goggles_worn")
            npc("I can't combine them if you are wearing them.")

        label("combine_cap_goggles_no_space")
            npc("You don't have enough free space for the cap and goggles.")

        label("combine_cap_goggles_success")
            npc("There you go! You look like a true airship pilot now.")
            exec { player, _ ->
                removeItem(player, Item(Items.BOMBER_CAP_9945, 1))
                removeItem(player, Item(Items.GNOME_GOGGLES_9472, 1))
                addItem(player, Items.CAP_AND_GOGGLES_9946, 1)
            }

        label("yes_fly_balloon")
            exec { player, _ ->
                BalloonTravelInterface.open(player, BalloonTravelLocation.ENTRANA)
            }

    }
}

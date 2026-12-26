package content.area.tutisland

import content.skill.smithing.Bar
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.event.ResourceProducedEvent
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import org.rs09.consts.NPCs
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import core.game.interaction.QueueStrength
import core.game.node.entity.impl.Animator
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * Handles tutorial-specific node interactions
 * @author Ceikry
 */
class TutorialListeners : InteractionListener {
    val GUIDE_HOUSE_DOOR = 3014
    val COOKS_DOOR = 3017
    val RANGE = 3039
    val COOKS_EXIT = 3018
    val QUEST_ENTER = 3019
    val QUEST_LADDER = 3029
    val QUEST_EXIT_LADDER = 3028
    val TIN_ROCK = 3043
    val COPPER_ROCK = 3042
    val COMBAT_EXIT = 3030
    val BANK_EXIT = 3024
    val FINANCE_EXIT = 3025
    val CHURCH_EXIT = 3026
    val FIRST_GATE = intArrayOf(3015,3016)
    val COMBAT_GATES = intArrayOf(3020,3021)
    val RAT_GATES = intArrayOf(3022, 3023)
    val FURNACE = 3044

    /**
     * Lets the player through one of the island's doors, which going through at [step] ends. It is shut before that step,
     * and says [why], and open to them for good after it, and the step ends only with the walk through: a door somebody
     * else is walking through does not open, and is there to be clicked again.
     */
    private fun openDoor(player: Player, door: Scenery, step: Int, why: String): Boolean {
        val stage = getAttribute(player, "tutorial:stage", 0)
        if (stage < step) openDialogue(player, IslandNote(why))
        else if (handleAutowalkDoor(player, door) && stage == step) {
            TutorialStage.reach(player, step + 1)
        }
        return true
    }

    override fun defineListeners() {
        on(SkippyNPC.TUTORIAL_SKIPPY, IntType.NPC, "skip tutorial") { player, skippy ->
            openDialogue(player, SkippyNPC.TUTORIAL_SKIPPY, skippy)
            return@on true
        }

        on(GUIDE_HOUSE_DOOR, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 3,
            "You need to talk to the RuneScape Guide before you are allowed to proceed through this door.") }

        on(FIRST_GATE, IntType.SCENERY, "open") { player, gate -> openDoor(player, gate as Scenery, 16,
            "You need to talk to the Survival Guide and complete her tasks before you are allowed to proceed through this gate.") }

        on(COOKS_DOOR, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 17,
            "You need to talk to the Survival Guide and complete her tasks before you are allowed to proceed through this door.") }

        fun cookBread(player: Player, dough: Item): Boolean {
            if (getAttribute(player, "tutorial:stage", 0) < 20) {
                return true
            }
            // Need to reinvent the wheel of cooking. Yes, I do. On tutorial island, we don't want the default stuff like asking the player what dough they want to make.
            queueScript(player, 0, QueueStrength.WEAK) { stage ->
                if (stage == 0) {
                    val RANGE_ANIMATION = Animation(883, Animator.Priority.HIGH)
                    lock(player, RANGE_ANIMATION.duration)
                    lockInteractions(player, RANGE_ANIMATION.duration)
                    animate(player, RANGE_ANIMATION)
                    playAudio(player, Sounds.FRY_2577)
                    return@queueScript delayScript(player, RANGE_ANIMATION.duration)
                } else {
                    replaceSlot(player, dough.slot, Item(Items.BREAD_2309), dough)
                    if (getAttribute(player, "tutorial:stage", 0) == 20) {
                        TutorialStage.reach(player, 21)
                    }
                    return@queueScript stopExecuting(player)
                }
            }
            return true
        }
        on(RANGE, IntType.SCENERY, "use") { player, _ ->
            val dough = player.inventory.get(Item(Items.BREAD_DOUGH_2307)) ?: return@on true
            return@on cookBread(player, dough)
        }
        onUseWith(IntType.SCENERY, Items.BREAD_DOUGH_2307, RANGE) { player, dough, _ ->
            return@onUseWith cookBread(player, dough as Item)
        }

        on(COOKS_EXIT, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 22,
            "You need to finish the Master Chef's tasks first.") }

        on(QUEST_ENTER, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 26,
            "You should try turning run on before continuing.") }

        on(QUEST_LADDER, IntType.SCENERY, "climb-down") { player, ladder ->
            if(getAttribute(player, "tutorial:stage", 0) < 29) {
                openDialogue(player, NotYetDialogue(ChatAnim.FRIENDLY, "I don't think you're ready to go down there yet."), NPC(NPCs.QUEST_GUIDE_949))
                return@on true
            }

            if (getAttribute(player, "tutorial:stage", 0) == 29) {
                TutorialStage.reach(player, 30)
            }
            core.game.global.action.ClimbActionHandler.climbLadder(player, ladder.asScenery(), "climb-down")
        }

        on(QUEST_EXIT_LADDER, IntType.SCENERY, "climb-up") { player, ladder ->
            core.game.global.action.ClimbActionHandler.climbLadder(player, ladder.asScenery(), "climb-up")

            submitWorldPulse(object : Pulse(2) {
                override fun pulse(): Boolean {
                    val questTutor = Repository.findNPC(NPCs.QUEST_GUIDE_949) ?: return true
                    sendChat(questTutor, "What are you doing, ${player.username}? Get back down the ladder.")
                    return true
                }
            })

            return@on true
        }

        on(intArrayOf(TIN_ROCK, COPPER_ROCK), IntType.SCENERY, "prospect") { player, rock -> // either first, as in 2006
            val copper = rock.id == COPPER_ROCK
            val stage = getAttribute(player, "tutorial:stage", 0)
            when {
                stage == 31 -> {
                    setAttribute(player, "/save:tutorial:copper-first", copper)
                    TutorialStage.reach(player, 32)
                }
                stage == 33 && copper != TutorialStage.copperFirst(player) -> TutorialStage.reach(player, 34)
                stage != 32 -> openDialogue(player, IslandNote("This rock contains ${if (copper) "copper" else "tin"}."))
            }
            return@on true
        }

        on(COMBAT_GATES, IntType.SCENERY, "open") { player, gate -> openDoor(player, gate as Scenery, 43,
            "You need to finish with Mining and Smithing first.") }

        on(RAT_GATES, IntType.SCENERY, "open") { player, gate ->
            val stage = getAttribute(player, "tutorial:stage", 0)
            if (stage !in 50..53) {
                openDialogue(player, if (stage == 54) NotYetDialogue(ChatAnim.ANGRY, "No, don't enter the pit.", "Range the rats from outside the cage.")
                    else NotYetDialogue(ChatAnim.ANGRY, "Oi, get away from there!", "Don't enter my rat pen unless I say so!"), NPC(NPCs.COMBAT_INSTRUCTOR_944))
                return@on true
            }
            if (stage == 50) {
                TutorialStage.reach(player, 51)
            }
            handleAutowalkDoor(player, gate as Scenery)
            return@on true
        }

        on(COMBAT_EXIT, IntType.SCENERY, "climb-up") { player, ladder ->
            val stage = getAttribute(player, "tutorial:stage", 0)
            if (stage < 55) {
                openDialogue(player, NotYetDialogue(ChatAnim.ANGRY, "You're not ready to continue yet.", "You need to know about combat before you go on."), NPC(NPCs.COMBAT_INSTRUCTOR_944))
                return@on true
            }
            if (stage == 55) {
                TutorialStage.reach(player, 56)
            }
            core.game.global.action.ClimbActionHandler.climbLadder(player, ladder.asScenery(), "climb-up")
        }

        on(BANK_EXIT, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 57,
            "You need to open your bank first.") }

        on(FINANCE_EXIT, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 59,
            "You need to talk to the Financial Advisor before you are allowed to proceed through this door.") }

        on(CHURCH_EXIT, IntType.SCENERY, "open") { player, door -> openDoor(player, door as Scenery, 66,
            "You need to finish Brother Brace's tasks before you are allowed to proceed through this door.") }

        fun smeltBronzeBar(player: Player): Boolean {
            if (getAttribute(player, "tutorial:stage", 0) < 38) {
                return true
            }
            if (!inInventory(player, Items.COPPER_ORE_436) || !inInventory(player, Items.TIN_ORE_438)) {
                return true
            }
            animate(player, 833)
            queueScript(player, 2, QueueStrength.WEAK) {
                if (removeItem(player, Items.COPPER_ORE_436) && removeItem(player, Items.TIN_ORE_438)) {
                    addItem(player, Items.BRONZE_BAR_2349)
                    rewardXP(player, Skills.SMITHING, Bar.BRONZE.experience)
                    player.dispatch(ResourceProducedEvent(Items.BRONZE_BAR_2349, 1, player, Items.COPPER_ORE_436))
                }
                return@queueScript stopExecuting(player)
            }
            return true
        }
        on(FURNACE, IntType.SCENERY, "use") { player, _ -> smeltBronzeBar(player) }
        for (item in arrayOf(Items.COPPER_ORE_436, Items.TIN_ORE_438)) {
            onUseWith(IntType.SCENERY, item, FURNACE) { player, _, _ -> smeltBronzeBar(player) }
        }
    }
}

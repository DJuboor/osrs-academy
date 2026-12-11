package content.travel

import content.data.Quests
import content.quest.enlightenedjourney.AugusteDialogueFile
import content.quest.enlightenedjourney.EnlightenedJourney
import content.diary.VarrockAchivementDiary.Companion.MediumTasks.HOTAIR_BALLOON_TRAVEL_SOMEWHERE
import core.api.amountInInventory
import core.api.animateInterface
import core.api.animationDuration
import core.api.closeInterface
import core.api.findLocalNPC
import core.api.getAttribute
import core.api.getVarbit
import core.api.hasLevelStat
import core.api.isQuestComplete
import core.api.lock
import core.api.openDialogue
import core.api.openInterface
import core.api.playJingle
import core.api.queueScript
import core.api.removeItem
import core.api.rewardXP
import core.api.sendDialogue
import core.api.sendMessage
import core.api.setAttribute
import core.api.setComponentVisibility
import core.api.setVarbit
import core.api.stopExecuting
import core.api.teleport
import core.api.unlock
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Handles the balloon transportation map interface.
 * @author Edith
 */

private const val ASSISTANT_STAN_WRAPPER_5062 = 5062
private const val ASSISTANT_MARROW_WRAPPER_5063 = 5063
private const val ASSISTANT_LE_SMITH_WRAPPER_5064 = 5064
private const val ASSISTANT_BROCK_WRAPPER_5065 = 5065
private const val ASSISTANT_SERF_WRAPPER_5066 = 5066

private const val VARROCK_MEDIUM_DIARY = 1

private val BALLOON_VISIBLE_NPCS = intArrayOf(
    NPCs.AUGUSTE_5049,
    NPCs.ASSISTANT_STAN_5057,
    NPCs.ASSISTANT_MARROW_5055,
    NPCs.ASSISTANT_LE_SMITH_5056,
    NPCs.ASSISTANT_BROCK_5054,
    NPCs.ASSISTANT_SERF_5053
)

private val BALLOON_ASSISTANT_NPCS = intArrayOf(
    NPCs.ASSISTANT_STAN_5057,
    NPCs.ASSISTANT_MARROW_5055,
    NPCs.ASSISTANT_LE_SMITH_5056,
    NPCs.ASSISTANT_BROCK_5054,
    NPCs.ASSISTANT_SERF_5053
)

private val BALLOON_BASKET_LOCS = intArrayOf(19128, 19129)

@Initializable
class BalloonTravelInterface : InterfaceListener, InteractionListener {

    companion object {
        private const val JINGLE_A_HOT_AIR_JOURNEY_118 = 118
        private const val BALLOON_MAP_INTERFACE_469 = 469
        private const val BALLOON_MAP_MODEL_12 = 12

        private const val ATTRIBUTE_BALLOON_START = "balloon_travel_start"

        /** Opens the balloon map interface. */
        fun open(player: Player, start: BalloonTravelLocation) {
            setAttribute(player, ATTRIBUTE_BALLOON_START, start)
            openInterface(player, BALLOON_MAP_INTERFACE_469)
            setComponentVisibility(player, BALLOON_MAP_INTERFACE_469, start.mapComponent, false)
        }

        /** Checks the saved route unlock state. */
        private fun hasRouteUnlocked(player: Player, destination: BalloonTravelLocation): Boolean {
            return getVarbit(player, destination.varbit) > EnlightenedJourney.BALLOON_ROUTE_LOCKED_0
        }

        /** Checks if the player can use an unlocked route. */
        private fun canUseRoute(player: Player, destination: BalloonTravelLocation): Boolean {
            if (!hasRouteUnlocked(player, destination)) {
                return false
            }

            if (!hasLevelStat(player, Skills.FIREMAKING, destination.requiredFiremakingLevel)) {
                sendMessage(
                    player,
                    "You require a Firemaking level of ${destination.requiredFiremakingLevel} to travel there."
                )
                return false
            }

            if (amountInInventory(player, destination.log) < 1) {
                // academy: the assistants' line (transcript: "You need 1 [type] logs to make this trip.")
                sendMessage(player, "You need 1 ${ItemDefinition.forId(destination.log).name.lowercase()} to make this trip.")
                return false
            }
            // academy: the 40 kg limit holds on every trip, not only the maiden voyage (2009 transport page)
            if (player.settings.weight > 40.0) {
                sendMessage(player, "You have too much weight in your bag. You may only bring 40kg of weight.")
                return false
            }
            return true
        }

        private fun canAttemptRouteUnlock(
            player: Player,
            start: BalloonTravelLocation,
            destination: BalloonTravelLocation
        ): Boolean {
            if (start != BalloonTravelLocation.ENTRANA) {
                return false
            }

            if (destination == BalloonTravelLocation.ENTRANA || destination == BalloonTravelLocation.TAVERLEY) {
                return false
            }

            if (!hasLevelStat(player, Skills.FIREMAKING, destination.requiredFiremakingLevel)) {
                sendMessage(
                    player,
                    "You require a Firemaking level of ${destination.requiredFiremakingLevel} to travel there."
                )
                return false
            }

            if (amountInInventory(player, destination.log) < destination.unlockLogAmount) {
                sendMessage(player, "You need some logs to fuel the balloon.")
                return false
            }
            return true
        }

        /** Completes a normal balloon trip. */
        internal fun balloonTravel(player: Player, start: BalloonTravelLocation, destination: BalloonTravelLocation) {
            if (removeItem(player, Item(destination.log, 1))) {
                val animation = BalloonTravelLocation.getMapAnimation(start, destination)
                val duration = animationDuration(Animation(animation))

                lock(player, duration)
                playJingle(player, JINGLE_A_HOT_AIR_JOURNEY_118)
                setComponentVisibility(player, BALLOON_MAP_INTERFACE_469, start.mapComponent, true)
                setComponentVisibility(player, BALLOON_MAP_INTERFACE_469, BALLOON_MAP_MODEL_12, false)
                animateInterface(player, BALLOON_MAP_INTERFACE_469, BALLOON_MAP_MODEL_12, animation)

                queueScript(player, duration, QueueStrength.SOFT) {
                    closeInterface(player)
                    teleport(player, destination.destination)
                    if (start == BalloonTravelLocation.VARROCK) {
                        player.achievementDiaryManager.finishTask(
                            player,
                            DiaryType.VARROCK,
                            VARROCK_MEDIUM_DIARY,
                            HOTAIR_BALLOON_TRAVEL_SOMEWHERE
                        )
                    }
                    unlock(player)
                    return@queueScript stopExecuting(player)
                }
            }
        }

        private fun unlockRoute(player: Player, destination: BalloonTravelLocation) {
            closeInterface(player)
            openDialogue(player, BalloonBoardingDialogue(destination))
        }

        fun unlockDestination(player: Player, destination: BalloonTravelLocation) {
            if (hasRouteUnlocked(player, destination)) {
                return
            }

            setVarbit(player, destination.varbit, EnlightenedJourney.BALLOON_ROUTE_UNLOCKED_1, true)
            rewardXP(player, Skills.FIREMAKING, 2000.0)
        }

    }

    override fun defineInterfaceListeners() {
        on(BALLOON_MAP_INTERFACE_469) { player, _, _, selectId, _, _ ->
            val destination = BalloonTravelLocation.fromSelectId(selectId) ?: return@on false
            val start = getAttribute(player, ATTRIBUTE_BALLOON_START, BalloonTravelLocation.ENTRANA)

            if (destination == start) {
                return@on true
            }

            if (hasRouteUnlocked(player, destination)) {
                if (canUseRoute(player, destination)) {
                    if (destination == BalloonTravelLocation.ENTRANA) {
                        // academy: the assistant searches you for the monks (transcript), then you fly or are turned back
                        closeInterface(player)
                        openDialogue(player, EntranaSearchDialogue(start))
                    } else {
                        balloonTravel(player, start, destination)
                    }
                }
                return@on true
            }

            if (canAttemptRouteUnlock(player, start, destination)) {
                unlockRoute(player, destination)
                return@on true
            }

            return@on true
        }
    }

    override fun defineListeners() {
        on(BALLOON_VISIBLE_NPCS, IntType.NPC, "fly") { player, node ->
            if (!isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) {
                sendMessage(player, "You should speak to Auguste first.")
                return@on true
            }

            val start = BalloonTravelLocation.fromNpcId(node.id) ?: return@on false
            open(player, start)
            return@on true
        }

        on(BALLOON_ASSISTANT_NPCS, IntType.NPC, "talk-to") { player, node ->
            if (!isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) {
                return@on true
            }

            val start = BalloonTravelLocation.fromNpcId(node.id) ?: return@on false
            openDialogue(player, BalloonAssistantsDialogue(start), node.asNpc())
            return@on true
        }

        on(BALLOON_BASKET_LOCS, IntType.SCENERY, "use") { player, node ->
            val start = BalloonTravelLocation.fromSceneryId(node.asScenery().wrapper.id) ?: return@on false
            val routeNpc = findLocalNPC(player, start.npc) ?: return@on true

            if (routeNpc.getShownNPC(player).id == NPCs.AUGUSTE_5049) {
                openDialogue(player, AugusteDialogueFile(), routeNpc)
            } else {
                if (!isQuestComplete(player, Quests.ENLIGHTENED_JOURNEY)) {
                    return@on true
                }
                openDialogue(player, BalloonAssistantsDialogue(start), routeNpc)
            }
            return@on true
        }
    }
}

/** Balloon locations used by the transportation map. */
enum class BalloonTravelLocation(
    val selection: Int,
    val mapComponent: Int,
    val destination: Location,
    val log: Int,
    val unlockLogAmount: Int,
    val requiredFiremakingLevel: Int,
    val varbit: Int,
    val npc: Int,
    val scenery: Int
) {
    CASTLE_WARS(
        14,
        24,
        Location.create(2462, 3108, 0),
        Items.YEW_LOGS_1515,
        10,
        50,
        EnlightenedJourney.VARBIT_CASTLEWARS_BALLOON_2869,
        ASSISTANT_MARROW_WRAPPER_5063,
        19137,
    ),
    GRAND_TREE(
        15,
        23,
        Location.create(2480, 3458, 0),
        Items.MAGIC_LOGS_1513,
        3,
        60,
        EnlightenedJourney.VARBIT_GRANDTREE_BALLOON_2870,
        ASSISTANT_LE_SMITH_WRAPPER_5064,
        19139,
    ),
    CRAFTING_GUILD(
        16,
        20,
        Location.create(2924, 3303, 0),
        Items.OAK_LOGS_1521,
        10,
        30,
        EnlightenedJourney.VARBIT_CRAFTINGGUILD_BALLOON_2871,
        ASSISTANT_BROCK_WRAPPER_5065,
        19141,
    ),
    ENTRANA(
        17,
        25,
        Location.create(2809, 3356, 0),
        Items.LOGS_1511,
        1,
        20,
        EnlightenedJourney.VARBIT_ENTRANA_BALLOON_2867,
        NPCs.AUGUSTE_5049,
        19133,
    ),
    TAVERLEY(
        18,
        22,
        Location.create(2941, 3420, 0),
        Items.LOGS_1511,
        1,
        20,
        EnlightenedJourney.VARBIT_TAVERLEY_BALLOON_2868,
        ASSISTANT_STAN_WRAPPER_5062,
        19135,
    ),
    VARROCK(
        19,
        21,
        Location.create(3298, 3481, 0),
        Items.WILLOW_LOGS_1519,
        10,
        40,
        EnlightenedJourney.VARBIT_VARROCK_BALLOON_2872,
        ASSISTANT_SERF_WRAPPER_5066,
        19143,
    );

    companion object {
        private val selectionMap = values().associateBy { it.selection }
        private val npcMap = values().associateBy { it.npc }
        private val sceneryMap = values().associateBy { it.scenery }

        private val mapAnimation = mapOf(
            ENTRANA to TAVERLEY to 5110,
            TAVERLEY to ENTRANA to 5111,
            ENTRANA to CRAFTING_GUILD to 5112,
            CRAFTING_GUILD to ENTRANA to 5113,
            ENTRANA to VARROCK to 5114,
            VARROCK to ENTRANA to 5115,
            ENTRANA to GRAND_TREE to 5116,
            GRAND_TREE to ENTRANA to 5117,
            ENTRANA to CASTLE_WARS to 5118,
            CASTLE_WARS to ENTRANA to 5119,
            VARROCK to CRAFTING_GUILD to 5120,
            CRAFTING_GUILD to VARROCK to 5121,
            VARROCK to TAVERLEY to 5122,
            TAVERLEY to VARROCK to 5123,
            TAVERLEY to CRAFTING_GUILD to 5124,
            CRAFTING_GUILD to TAVERLEY to 5125,
            TAVERLEY to CASTLE_WARS to 5126,
            CASTLE_WARS to TAVERLEY to 5127,
            CRAFTING_GUILD to CASTLE_WARS to 5128,
            CASTLE_WARS to CRAFTING_GUILD to 5129,
            VARROCK to CASTLE_WARS to 5130,
            CASTLE_WARS to VARROCK to 5131,
            GRAND_TREE to CASTLE_WARS to 5132,
            CASTLE_WARS to GRAND_TREE to 5133,
            GRAND_TREE to CRAFTING_GUILD to 5134,
            CRAFTING_GUILD to GRAND_TREE to 5135,
            TAVERLEY to GRAND_TREE to 5136,
            GRAND_TREE to TAVERLEY to 5137,
            VARROCK to GRAND_TREE to 5138,
            GRAND_TREE to VARROCK to 5139
        )

        fun getMapAnimation(start: BalloonTravelLocation, destination: BalloonTravelLocation): Int {
            return mapAnimation[start to destination] ?: 0
        }

        fun fromSelectId(selectId: Int): BalloonTravelLocation? {
            return selectionMap[selectId]
        }

        fun fromNpcId(npc: Int): BalloonTravelLocation? {
            return npcMap[npc]
        }

        fun fromSceneryId(scenery: Int): BalloonTravelLocation? {
            return sceneryMap[scenery]
        }
    }

}

private class BalloonBoardingDialogue(private val destination: BalloonTravelLocation) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> sendDialogue(player!!, "You board the balloon.").also { stage++ }

            1 -> {
                if (removeItem(player!!, Item(destination.log, destination.unlockLogAmount))) {
                    end()
                    BalloonFlightInterface.startUnlockFlight(player!!, destination)
                } else {
                    end()
                    sendMessage(player!!, "You need some logs to fuel the balloon.")
                }
            }
        }
    }
}

/** academy: an assistant's search before a flight to Entrana (Assistant Stan's and Marrow's transcripts). */
private class EntranaSearchDialogue(private val start: BalloonTravelLocation) : DialogueFile() {
    private val speaker = when (start) {
        BalloonTravelLocation.CRAFTING_GUILD -> NPCs.ASSISTANT_BROCK_5054
        BalloonTravelLocation.VARROCK -> NPCs.ASSISTANT_SERF_5053
        BalloonTravelLocation.CASTLE_WARS -> NPCs.ASSISTANT_MARROW_5055
        BalloonTravelLocation.GRAND_TREE -> NPCs.ASSISTANT_LE_SMITH_5056
        else -> NPCs.ASSISTANT_STAN_5057
    }

    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npc(speaker, "Weapons are not allowed on Entrana. I must search you first.").also { stage++ }
            1 -> sendDialogue(player!!, "You are quickly searched.").also { stage++ }
            2 -> if (!ItemDefinition.canEnterEntrana(player!!)) {
                npc(speaker, "I'm sorry, no weapons or armour may be worn to Entrana. Come back when you have laid them down.")
                stage = END_DIALOGUE
            } else {
                end()
                BalloonTravelInterface.open(player!!, start)
                BalloonTravelInterface.balloonTravel(player!!, start, BalloonTravelLocation.ENTRANA)
            }
        }
    }
}

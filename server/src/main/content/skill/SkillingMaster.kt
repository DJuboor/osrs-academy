package content.skill

import core.api.openDialogue
import core.api.openNpcShop
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.dialogue.Topic
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.tools.END_DIALOGUE
import content.skill.slayer.HandBack
import content.skill.slayer.Points
import content.skill.slayer.SlayerRewardsInterface

/**
 * The Skilling master (NPC 8613, new in server/tools/cache Edits.kt NEW_NPCS, a Lumberjack Leif look-alike), by the pond
 * in Falador Park (npc_spawns.json): Talk-to, Assignment and Rewards, as a Slayer master's, and his conversation is theirs
 * (content.skill.slayer.SlayerMasterDialogue) with the gathering skills in it. He sells the gatherer's gem and tools for
 * coins (shops.json) beside the point rewards.
 */
object SkillingMaster {
    const val ID = 8613
    /** Skills on a page of Pick a skill's options: five options at most, with "More..." and "Never mind". */
    const val PICK_PAGE = 3

    /** The master's answer to "I need another assignment.", a Slayer master's, for how [asking] went. */
    fun assignmentLine(player: Player, asking: SkillingTasks.Assignment = SkillingTasks.newTask(player)): String = when (asking) {
        SkillingTasks.Assignment.STILL_GATHERING -> STILL_ON_TASK
        SkillingTasks.Assignment.NONE -> "I've nothing for you that you haven't blocked. Unblock something in my rewards first."
        SkillingTasks.Assignment.ASSIGNED -> newTaskLine(player)
    }

    /** "Do you have anything easier?" ([LikeSlayer.easier]). */
    const val EASIER = "I can find you something simpler. It's short and it won't pay much, and your tasks in a row start again from nothing. Shall I?"
    const val NOTHING_EASIER = "I've nothing easier than that for you."
    const val STILL_ON_TASK = "You're still working on something. Come back when you've finished your task."
    /** What a player asks next: nothing is handed in, and where the points go. */
    const val COUNTS = "What you gather counts by itself, wherever you are. Spend your points under my Rewards."
    const val WORK = "I can set you to work, and the work will teach you. Do as I ask and I'll pay you in skilling points. $COUNTS"
    /** "How am I doing so far?", on a task. */
    fun progressLine(player: Player) = "${SkillingTasks.progress(player).replace("You're assigned", "You're currently assigned")} $COUNTS"
    fun newTaskLine(player: Player) = "Excellent, you're doing great. Your new task is to ${SkillingTasks.errand(player)}."

    /** Whether [player] has had a task before: the first conversation ("Who are you?") is for those who haven't. */
    fun hasStarted(player: Player) = SkillingTasks.of(player).let { it.task != null || it.completed > 0 }

    class Dialogue(private val assignment: Boolean = false) : DialogueFile() {
        /** Pick a skill's page of skills, [PICK_PAGE] at a time with "More..." (and "Never mind") after them. */
        private var page = 0
        private val pickable by lazy { SkillingPerks.pickable(player!!) }
        private fun pickShown() = pickable.drop(page * PICK_PAGE).take(PICK_PAGE)
        private fun pickMore() = pickable.size > (page + 1) * PICK_PAGE

        private fun pickPage() {
            val shown = pickShown()
            if (shown.isEmpty()) return say("I've nothing I could set you right now.")
            val names = shown.map { core.game.node.entity.skill.Skills.SKILL_NAME[it] }
            options(*(names + (if (pickMore()) listOf("More...") else emptyList()) + "Never mind.").toTypedArray())
            stage = PICKED
        }

        /** The rewards that can be handed back ([HandBack]), a page at a time as Pick a skill's. */
        private var returning: HandBack? = null
        private fun returnShown() = HandBack.open(player!!).drop(page * PICK_PAGE).take(PICK_PAGE)
        private fun returnMore() = HandBack.open(player!!).size > (page + 1) * PICK_PAGE
        private fun returnPage() {
            options(*(returnShown().map { "${it.label} (${it.cost} points)" } + (if (returnMore()) listOf("More...") else emptyList()) + "Never mind.").toTypedArray())
            stage = HAND_BACK + 1
        }

        private fun say(line: String, next: Int = END_DIALOGUE) {
            npcl(ID, FacialExpression.FRIENDLY, line)
            stage = next
        }

        /** A new task's [line], then the gem if this is the first, then "Got any tips for me?". */
        private fun assigned(line: String) = say(line, if (SkillingGem.give(player!!)) GEM else TIPS)

        /** Runs [assign] and says its line, going on to the tips if it gave a task. */
        private fun answer(assign: () -> String) {
            val had = SkillingTasks.of(player!!).active != null
            val line = assign()
            if (!had && SkillingTasks.of(player!!).active != null) assigned(line) else if (had && LikeSlayer.on) say(line, EASIER_ASK) else say(line)
        }

        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> if (assignment) {
                    player("I need another assignment.")
                    stage = ASSIGN
                } else say("'Ello, and what are you after, then?", 1)
                1 -> if (!hasStarted(p)) showTopics(
                    Topic("Who are you?", WHO),
                    Topic("Do you have anything for trade?", TRADE),
                    Topic("Er...nothing...", END_DIALOGUE),
                ) else showTopics(
                    Topic("I need another assignment.", ASSIGN),
                    Topic("I'd like a task in a skill of my choosing.", PICK),
                    Topic("How am I doing so far?", PROGRESS),
                    Topic("Do you have anything for trade?", TRADE),
                    Topic("Er...nothing...", END_DIALOGUE),
                )

                WHO -> say("I'm the Skilling master. The Slayer masters teach folk to fight; I teach them to work the rocks, the trees, the waters and the wilds.", WHO + 1)
                WHO + 1 -> showTopics(Topic("Wow, can you teach me?", WHO + 2), Topic("Sounds useless to me.", WHO + 5))
                WHO + 2 -> say(WORK, WHO + 3)
                WHO + 3 -> { player("Okay then, what's first?"); stage = WHO + 4 }
                WHO + 4 -> answer { assignmentLine(p).replace("Excellent, you're doing great. Your new task is", "We'll start you off with something simple. Your task is") }
                WHO + 5 -> say("That's what you think..")

                ASSIGN -> answer { assignmentLine(p) }
                GEM -> say("You'll also need this gatherer's gem. It lets me contact you and update you on your progress. Don't worry if you lose it; you can buy another from me.", TIPS)
                TIPS -> showTopics(Topic("Got any tips for me?", TIPS + 1), Topic("Okay, great!", END_DIALOGUE))
                TIPS + 1 -> say(SkillingTasks.of(p).active?.let(SkillingGuide::tip) ?: STILL_ON_TASK, TIPS + 2)
                TIPS + 2 -> { player("Great, thanks!"); stage = END_DIALOGUE }

                EASIER_ASK -> showTopics(Topic("Do you have anything easier?", EASIER_ASK + 1), Topic("Okay, I'll get on with it.", END_DIALOGUE))
                EASIER_ASK + 1 -> say(EASIER, EASIER_ASK + 2)
                EASIER_ASK + 2 -> showTopics(Topic("Yes, please.", EASIER_ASK + 3), Topic("No, I'll finish this one.", END_DIALOGUE))
                EASIER_ASK + 3 -> if (LikeSlayer.easier(p)) say("Very well. Your new task is to ${SkillingTasks.errand(p)}.", TIPS) else say(NOTHING_EASIER)

                PROGRESS -> if (SkillingTasks.of(p).active == null) say("You need something new to do. Ask me for another assignment.")
                    else say(progressLine(p), TIPS)

                TRADE -> say("I have a selection of tools for the trade; take a look!", TRADE + 1)
                TRADE + 1 -> {
                    options(*(listOf("Skilling equipment, for coins.", "Rewards for skilling points.") +
                        (if (HandBack.open(p).isEmpty()) emptyList() else listOf("I'd like to hand a reward back."))).toTypedArray())
                    stage = TRADE + 2
                }
                TRADE + 2 -> if (buttonID == 3) say(HAND_BACK_LINE, HAND_BACK) else {
                    end()
                    if (buttonID == 2) SlayerRewardsInterface.openSkilling(p) else openNpcShop(p, ID)
                }

                HAND_BACK -> { page = 0; returnPage() }
                HAND_BACK + 1 -> {
                    val shown = returnShown()
                    when {
                        buttonID <= shown.size -> {
                            returning = shown[buttonID - 1]
                            options("${returning!!.cost} Slayer points, please.", "${returning!!.cost} skilling points, please.", "I'll keep it.")
                            stage = HAND_BACK + 2
                        }
                        returnMore() && buttonID == shown.size + 1 -> { page++; returnPage() }
                        else -> end()
                    }
                }
                HAND_BACK + 2 -> if (buttonID == 3) end() else say(HandBack.take(p, returning!!, if (buttonID == 1) Points.SLAYER else Points.SKILLING))

                PICK -> say("Choose your skill and I'll set you a task in it, for ${SkillingPerks.PICK_SKILL_PRICE} skilling points.", PICK + 1)
                PICK + 1 -> pickPage()
                PICKED -> {
                    val shown = pickShown()
                    when {
                        buttonID <= shown.size -> answer { SkillingPerks.pickSkill(p, shown[buttonID - 1]) }
                        pickMore() && buttonID == shown.size + 1 -> { page++; pickPage() }
                        else -> end()
                    }
                }
                else -> end()
            }
        }
    }

    private const val WHO = 10
    private const val ASSIGN = 20
    private const val GEM = 21
    private const val TIPS = 30
    private const val PROGRESS = 40
    private const val TRADE = 50
    private const val PICK = 60
    private const val PICKED = 62
    private const val EASIER_ASK = 70
    private const val HAND_BACK = 80
    private const val HAND_BACK_LINE = "Some rewards no longer loot for you. I'll take any of them back, once each, for all it cost. Which is it?"

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(ID, IntType.NPC, "talk-to") { player, node -> openDialogue(player, Dialogue(), node.asNpc()); true }
            on(ID, IntType.NPC, "assignment") { player, node -> openDialogue(player, Dialogue(assignment = true), node.asNpc()); true }
            on(ID, IntType.NPC, "rewards") { player, _ -> SlayerRewardsInterface.openSkilling(player); true }
        }
    }
}

package content.activity.effigies

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * Ancient effigies, the Distraction and Diversion of 15 June 2010 (build 634's objs, Drops2011.kt), as January 2012's wiki
 * and the effigy's transcript have it. An effigy craves knowledge of one of eight pairs of skills; investigating it with
 * the level its stage needs (91, 93, 95, 97; boosted and assisted levels count, as the wiki says) gives that stage's
 * experience (15,000 to 30,000) and the next stage, whose pair is drawn afresh; the gorged one crumbles into a dragonkin
 * lamp. The pair is the player's, as one varp was the source's: every effigy they hold craves it until one is nourished.
 * Under the assist system the helper's level counts and the experience is theirs (Skills.getLevel, AssistSession).
 */
object Effigies {
    const val STARVED = 21621
    const val NOURISHED = 21622
    const val SATED = 21623
    const val GORGED = 21624
    const val DRAGONKIN_LAMP = 21625
    /** Historian Minas's lamp for a donated effigy: 5,000 experience in a skill at 50 or more. */
    const val ANTIQUE_LAMP = 21626

    val STAGES = intArrayOf(STARVED, NOURISHED, SATED, GORGED)
    val LEVELS = intArrayOf(91, 93, 95, 97)
    val XP = intArrayOf(15000, 20000, 25000, 30000)

    class SkillPair(val first: Int, val second: Int, val images: String)

    val PAIRS = listOf(
        SkillPair(Skills.CONSTRUCTION, Skills.THIEVING, "buildings and security"),
        SkillPair(Skills.CRAFTING, Skills.AGILITY, "deftness and precision"),
        SkillPair(Skills.FIREMAKING, Skills.COOKING, "fire and preparation"),
        SkillPair(Skills.FISHING, Skills.FARMING, "life and cultivation"),
        SkillPair(Skills.FLETCHING, Skills.WOODCUTTING, "lumber and woodworking"),
        SkillPair(Skills.HUNTER, Skills.HERBLORE, "flora and fauna"),
        SkillPair(Skills.RUNECRAFTING, Skills.SUMMONING, "binding essence and spirits"),
        SkillPair(Skills.SMITHING, Skills.MINING, "metalwork and minerals"),
    )

    const val PAIR = "/save:effigy:pair"

    /** The pair the player's effigies crave, drawn on first sight. */
    fun pair(player: Player): SkillPair {
        val i = getAttribute(player, PAIR, -1)
        if (i in PAIRS.indices) return PAIRS[i]
        return PAIRS[RandomFunction.random(PAIRS.size).also { setAttribute(player, PAIR, it) }]
    }

    private fun redraw(player: Player) {
        val old = getAttribute(player, PAIR, -1)
        setAttribute(player, PAIR, PAIRS.indices.filter { it != old }.random())
    }

    fun stage(id: Int) = STAGES.indexOf(id)

    /**
     * Nourishes the effigy [effigy] with [skill]: false, and nothing changes, below the stage's level; else the
     * experience, the next stage (or the lamp) in its place and a fresh pair.
     */
    fun nourish(player: Player, effigy: Item, skill: Int): Boolean {
        val stage = stage(effigy.id)
        if (stage < 0 || skill !in pair(player).let { listOf(it.first, it.second) }) return false
        if (player.skills.getLevel(skill) < LEVELS[stage]) return false
        val next = if (stage == STAGES.lastIndex) DRAGONKIN_LAMP else STAGES[stage + 1]
        if (replaceSlot(player, effigy.slot, Item(next), effigy) == null) return false
        player.skills.addExperience(skill, XP[stage].toDouble())
        sendMessage(player, "You have gained ${"%,d".format(XP[stage])} ${Skills.SKILL_NAME[skill]} experience!")
        redraw(player)
        return true
    }

    /** The first effigy in the inventory: the one Minas takes, whichever was used on him. */
    fun firstHeld(player: Player): Item? = player.inventory.toArray().firstOrNull { it != null && stage(it.id) >= 0 }

    /** Minas's swap: the first effigy held for his antique lamp. */
    fun donate(player: Player): Boolean {
        val effigy = firstHeld(player) ?: return false
        if (!removeItem(player, effigy)) return false
        addItemOrDrop(player, ANTIQUE_LAMP)
        return true
    }
}

/** Investigating an effigy, as its transcript has it. */
class EffigyDialogue(private val effigy: Item) : DialogueFile() {
    private var skill = -1

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        val pair = Effigies.pair(p)
        when (stage) {
            0 -> { sendItemDialogue(p, effigy.id, "As you inspect the ancient effigy, you begin to feel a strange sensation of the relic searching your mind, drawing on your knowledge."); stage++ }
            1 -> { sendItemDialogue(p, effigy.id, "Images from your experiences of ${pair.images} fill your mind."); stage++ }
            2 -> { options(Skills.SKILL_NAME[pair.first], Skills.SKILL_NAME[pair.second], title = "Which images do you wish to focus on?"); stage++ }
            3 -> {
                skill = if (buttonID == 1) pair.first else pair.second
                sendItemDialogue(p, effigy.id, "As you focus on your memories, you can almost hear a voice in the back of your mind whispering to you...")
                stage++
            }
            4 -> {
                val held = p.inventory.get(effigy.slot)?.takeIf { it.id == effigy.id } ?: return end()
                val gorged = held.id == Effigies.GORGED
                if (!Effigies.nourish(p, held, skill)) {
                    sendItemDialogue(p, effigy.id, "The images in your mind fade; the ancient effigy seems to desire knowledge of experiences you have not yet had.")
                    stage = 10
                    return
                }
                if (gorged) sendItemDialogue(p, Effigies.DRAGONKIN_LAMP, "The ancient effigy crumbles to dust, revealing a strange lamp that had been hidden inside.")
                else sendItemDialogue(p, effigy.id, "The ancient effigy glows briefly; it seems changed somehow and no longer responds to the same memories as before.")
                stage = 20
            }
            10 -> { sendItemDialogue(p, effigy.id, "If you are unable to provide the ancient effigy with the knowledge it seeks, perhaps someone in the Varrock Museum might be able to help?"); stage = 99 }
            20 -> { sendItemDialogue(p, effigy.id, "A sudden bolt of inspiration flashes through your mind, revealing new insight into your experiences!"); stage = 99 }
            else -> end()
        }
    }
}

class EffigyListener : InteractionListener {
    override fun defineListeners() {
        on(Effigies.STAGES, IntType.ITEM, "investigate") { player, node ->
            openDialogue(player, EffigyDialogue(node as Item))
            return@on true
        }
    }
}

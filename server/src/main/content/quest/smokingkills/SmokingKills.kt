package content.quest.smokingkills

import content.data.Quests
import content.skill.slayer.SlayerEquipmentFlags
import content.skill.summoning.Pet
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Smoking Kills (June 2008): Sumona of Pollnivneach says her twin, Jesmona, is trapped at the bottom of the town well.
 * An "Ali Cat" stops you going down unprotected and sends you to the ghost of the slayer master Catolax in the ruins
 * of Ullek, who teaches you to join earmuffs and a face mask. Below the well a banshee's voice opens the barrier to
 * the Banshee Mistress and her insectoid assassins; "Jesmona" watches the fight and shows herself as Amascut.
 *
 * Built by the content README's method for a quest with no 2004 script and no OSRS helper (the quest never reached OSRS): the
 * stages are the cache's own varbit 4764 (0, 10, 20, 50, 75, 100, 150, 175, 200, 250; kept here at two fifths so 250
 * is the engine's 100), ids and tiles are this world's cache and map, the walkthrough is the 2009 wiki snapshot's and
 * the dialogue is the RuneScape wiki's transcript, word for word.
 */
@Initializable
class SmokingKills : Quest(Quests.SMOKING_KILLS, 153, 152, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1232
        /** The quest's stage: the Ali Cat shows from 20, the tome burns to an ashy pedestal at 200, Catolax haunts the dungeon at 250. */
        const val VARBIT = 4764
        const val VARBIT_COMPLETE = 250
        /** 1 once the steel pickaxe has been taken from the tomb by the entrance. */
        const val VB_PICKAXE = 4780

        const val STARTED = 4         // varbit 10. Sumona: climb down the well
        const val ALI_CAT = 8         // 20. the Ali Cat stopped you: talk to it
        const val FIND_CATOLAX = 20   // 50. find Catolax's tomb in the ruins of Ullek
        const val IN_TOMB = 30        // 75. inside the tomb: both levers, then the ghost
        const val LEARNED = 40        // 100. Catolax taught the masked earmuffs: down the well
        const val IN_DUNGEON = 60     // 150. below the well: a banshee voice for the barrier
        const val MISTRESS = 70       // 175. the barrier opened: the Banshee Mistress
        const val MISTRESS_DEAD = 80  // 200. Amascut showed herself: back to Sumona
        const val COMPLETE = 100      // 250

        const val ATTR_LEVER_WEST = "/save:smokingkills:lever-west"
        const val ATTR_LEVER_EAST = "/save:smokingkills:lever-east"
        /** The four trapped walls already searched, as bits: west door, west room, east door, east room. */
        const val ATTR_WALLS = "/save:smokingkills:walls"
        /** The four bosses of the lower level already killed, as bits in the order of [content.quest.smokingkills.Cave]. */
        const val ATTR_BOSSES = "/save:smokingkills:bosses"
        const val ATTR_HEARD_CATOLAX = "/save:smokingkills:catolax-after"

        const val EARMUFFS = 4166
        const val FACE_MASK = 4164
        const val MASKED_EARMUFFS = 13277
        const val BANSHEE_VOICE = 13276
        const val RANGED_PATH_KEY = 13259
        const val MAGIC_PATH_KEY = 13260
        const val STEEL_PICKAXE = 1269
        const val CATSPEAK_AMULET = 4677
        val GHOSTSPEAK = intArrayOf(552, 4250)

        fun stage(player: Player) = getQuestStage(player, Quests.SMOKING_KILLS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SMOKING_KILLS, stage) }
        fun underway(player: Player) = stage(player) in STARTED until COMPLETE

        /** A kitten or cat of any kind walking behind the player. */
        fun hasCat(player: Player): Boolean {
            val pet = player.familiarManager.familiar as? Pet ?: return false
            val name = pet.name.lowercase()
            return "cat" in name || "kitten" in name
        }

        fun bothLevers(player: Player) = getAttribute(player, ATTR_LEVER_WEST, false) && getAttribute(player, ATTR_LEVER_EAST, false)

        /** Masked earmuffs or a slayer helmet: what the smoke and the banshees below the well both need. */
        fun protectedHead(player: Player): Boolean {
            SlayerEquipmentFlags.updateFlags(player)
            return SlayerEquipmentFlags.hasFaceMask(player) && SlayerEquipmentFlags.hasEarmuffs(player)
        }

        fun speaksToGhosts(player: Player) = GHOSTSPEAK.any { inEquipment(player, it) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Sumona?? in her house", ln++)
            line(player, "in the north of !!Pollnivneach??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 35 !!Slayer??", ln++, getStatLevel(player, Skills.SLAYER) >= 35)
            line(player, "Level 25 !!Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 25)
            line(player, "A !!combat level of 85??", ln++, player.properties.currentCombatLevel >= 85)
            line(player, "To have completed !!The Restless Ghost??", ln++, isQuestComplete(player, Quests.THE_RESTLESS_GHOST))
            line(player, "To have completed !!Icthlarin's Little Helper??", ln++, isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sumona's twin sister, Jesmona, is trapped at the bottom", ln++, stage > STARTED)
        line(player, "of the !!well?? in the middle of Pollnivneach.", ln++, stage > STARTED)
        if (stage == STARTED) {
            line(player, "I should !!climb down the well?? and find her.", ln++)
        }
        if (stage >= ALI_CAT) {
            ln++
            line(player, "A cat jumped on me before I could climb down.", ln++, stage > ALI_CAT)
        }
        if (stage == ALI_CAT) {
            line(player, "I should talk to the !!Ali Cat?? by the well. I will need a", ln++)
            line(player, "!!catspeak amulet?? to understand it.", ln++)
        }
        if (stage >= FIND_CATOLAX) {
            line(player, "The Ali Cat says the well is full of smoke and banshees:", ln++, stage > FIND_CATOLAX)
            line(player, "I need earmuffs and a face mask at once. A dead slayer", ln++, stage > FIND_CATOLAX)
            line(player, "master, Catolax, knew how to join them.", ln++, stage > FIND_CATOLAX)
        }
        if (stage == FIND_CATOLAX) {
            line(player, "!!Catolax?? is buried in the ruins of !!Ullek??, east of the", ln++)
            line(player, "!!Agility Pyramid??: through the swamp, up to the plateau and", ln++)
            line(player, "into the first tomb on the left. I should bring a !!cat??, a", ln++)
            line(player, "!!ghostspeak amulet?? and something to fight with at range.", ln++)
        }
        if (stage == IN_TOMB) {
            ln++
            line(player, "I am in Catolax's tomb. My !!cat?? can get me through the", ln++)
            line(player, "!!holey walls??, and a !!pickaxe?? will break the doors beyond.", ln++)
            line(player, "Each side has a !!lever?? behind a locked door:", ln++)
            line(player, "The !!west?? lever", ln++, getAttribute(player, ATTR_LEVER_WEST, false))
            line(player, "The !!east?? lever", ln++, getAttribute(player, ATTR_LEVER_EAST, false))
            line(player, "With both pulled I can walk up the middle to !!Catolax??.", ln++)
        }
        if (stage >= LEARNED) {
            ln++
            line(player, "Catolax's ghost taught me to make masked earmuffs.", ln++, stage > LEARNED)
        }
        if (stage == LEARNED) {
            line(player, "I should use !!earmuffs?? on a !!face mask??, wear the result", ln++)
            line(player, "and !!climb down the well?? in Pollnivneach.", ln++)
        }
        if (stage == IN_DUNGEON) {
            ln++
            line(player, "A !!wavering barrier?? blocks the way north below the well.", ln++)
            line(player, "A !!mighty banshee's voice?? should open it.", ln++)
        }
        if (stage == MISTRESS) {
            ln++
            line(player, "The barrier is open. Jesmona is beyond it, and so is a", ln++)
            line(player, "!!Banshee Mistress??. I must defeat her.", ln++)
        }
        if (stage >= MISTRESS_DEAD) {
            ln++
            line(player, "I killed the Banshee Mistress. 'Jesmona' was Amascut, the", ln++, stage > MISTRESS_DEAD)
            line(player, "Devourer, and the whole errand a trap for me.", ln++, stage > MISTRESS_DEAD)
        }
        if (stage == MISTRESS_DEAD) {
            line(player, "I should go back to !!Sumona??, without my cat at my heels.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "Sumona promised me a reward, and is bound to give it:", ln++, true)
            line(player, "she is a Slayer master now, and pays in reward points.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Smoking Kills!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MASKED_EARMUFFS, 250)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "5,000 Slayer XP", ln++)
        drawReward(player, "Slayer reward points at the full rate", ln++)
        drawReward(player, "Sumona as a Slayer master", ln++)
        drawReward(player, "Access to the Pollnivneach Slayer Dungeon", ln++)
        drawReward(player, "The ability to make masked earmuffs", ln++)
        rewardXP(player, Skills.SLAYER, 5000.0)
        if (!inInventory(player, MASKED_EARMUFFS) && !inEquipment(player, MASKED_EARMUFFS) && !inBank(player, MASKED_EARMUFFS)) addItemOrDrop(player, MASKED_EARMUFFS)
    }

    /** Quest.start would set stage 10; this quest keeps its varbit's steps, so it starts at 4 (varbit 10). */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.THE_RESTLESS_GHOST) && isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) &&
            getStatLevel(player, Skills.SLAYER) >= 35 && getStatLevel(player, Skills.CRAFTING) >= 25 &&
            player.properties.currentCombatLevel >= 85

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The cache draws the Ali Cat, the tome and the dungeon's Catolax from the stage: two and a half times ours. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage * 5 / 2, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

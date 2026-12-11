package content.quest.olafsquest

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - The walkway's 12 slippery tiles are guessed as x 2719-2730, y 10168, from the gap (2722, 2724) and gate (2725)
 *   tiles. Whether the gap tiles block movement server-side has not been seen; crossing works either way.
 * - Ulfric's attack, strength and defence are 94 each, solved from combat level 100 and 60 hitpoints. His OSRS stat
 *   page could not be fetched: the network fetch was refused.
 * - The skeleton id mapping is by combat level. Rock crabs: OSRS 100→1266 and 102→1268.
 * - Ground respawn for barrels and ropes is 30.
 * - A wrong lock choice sends the player into the water. This rule came from the earlier start's code, and no source
 *   confirms it.
 * - Messages marked `// written` (7): there is no transcript line for them.
 */

/**
 * Olaf's Quest (2007): Olaf Hradson wrecked his ship on his first voyage and sits soggy on the shore north-east of
 * Rellekka. Carvings cut from the windswept tree's wood go to his wife and son as gifts from a far island, his fire is lit
 * again, and in return he hands over Sven the Helmsman's last map. Digging at its cross by the tree drops into the Brine
 * Rat Cavern: a picture-wall lever puzzle, a rotten walkway mended with barrels and rope, a gate whose lock matches a
 * skeleton's key, and Ulfric Longbeard rising from his grave to guard the chest.
 *
 * Built by the content README's method for a quest with no 2004 script. Dialogue is the OSRS transcript's, with the RuneScape
 * transcript's lines where only it has a branch (a lost carving, planks or map, a full pack); stages are the quest's own
 * varbit values (varbit 3534, 80 when complete) as the quest helper keys them; ids and tiles are the cache's and the
 * map's; the 2009 walkthrough gives the rewards and what the cavern does after the quest.
 */
@Initializable
class OlafsQuest : Quest(Quests.OLAFS_QUEST, 137, 136, 1, 994, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        /** The quest's varbit (varp 994): the stage while in progress, 80 when complete (the quest list's own test). */
        const val VARBIT = 3534
        const val VARBIT_COMPLETE = 80
        const val VARBIT_VOLF = 3535        // 1 once Volf has his carving
        const val VARBIT_INGRID = 3536      // 1 once Ingrid has hers
        const val VARBIT_FIRE = 3537        // Olaf's fire (loc 14172): 0 burning, 1 embers
        const val VARBIT_ULFRIC = 3539      // 1 once Ulfric is slain
        const val VARBIT_TREASURE = 3540    // 1 once the chest's treasure is taken
        const val VARBIT_DISK_RIGHT = 3541  // the picture wall's four disks, 1 to 4, 4 upright
        const val VARBIT_DISK_BOTTOM = 3542
        const val VARBIT_DISK_LEFT = 3543
        const val VARBIT_DISK_TOP = 3544
        const val VARBIT_WALL_OPEN = 3545   // 1 once the picture wall's puzzle is solved
        const val VARBIT_READ_NOTE = 3546   // 1 once the parchment has been read
        const val VARBIT_WALKWAY_1 = 3547   // 1 once the first gap in the walkway has a barrel in it
        const val VARBIT_WALKWAY_2 = 3548   // the second gap
        const val VARBIT_FALLS = 3549       // falls off the walkway so far (each one steadies the next crossing)

        const val STARTED = 10          // fetch wood from the windswept tree
        const val CARVINGS = 20         // the carvings go to Ingrid and Volf
        const val DELIVERED = 30        // both delivered: back to Olaf, whose fire has gone out
        const val PLANKS = 40           // damp planks in hand: light the embers
        const val FIRE_LIT = 50         // the fire burns: ask Olaf for the map
        const val MAP = 60              // Sven's last map: dig by the tree, cross the cavern, open the chest
        const val ULFRIC_SLAIN = 70     // Ulfric is back in his grave: open the chest again
        const val COMPLETE = 100

        const val OLAF = 2621
        const val VOLF = 3695
        const val INGRID = 3696

        const val DAMP_PLANKS = 11031
        const val CRUDE_CARVING = 11032     // Ingrid's
        const val CRUDER_CARVING = 11033    // Volf's
        const val MAP_ITEM = 11034          // Sven's last map
        const val WINDSWEPT_LOGS = 11035
        const val PARCHMENT = 11036
        /** The rusty keys: cross, square, triangle, circle (a hexagon in the art) and star. */
        val KEYS = intArrayOf(11039, 11040, 11041, 11042, 11043)
        const val BARREL_GROUND = 11044     // a rotten barrel lying in the cavern
        const val BARREL = 11045            // the one carried
        const val ROPE_GROUND = 11046       // the cavern's rope, which is plain rope once picked up

        fun stage(player: Player) = getQuestStage(player, Quests.OLAFS_QUEST)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.OLAFS_QUEST, stage) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Olaf Hradson?? north-east of", ln++)
            line(player, "!!Rellekka??, at the mouth of the hunting area.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Fremennik Trials??", ln++, isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS))
            line(player, "Level 40 !!Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 40)
            line(player, "Level 50 !!Woodcutting??", ln++, getStatLevel(player, Skills.WOODCUTTING) >= 50)
            line(player, "To be able to defeat a !!level 100?? undead warrior.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I met Olaf Hradson, a soggy Fremennik whose ship was wrecked", ln++, true)
        line(player, "on his first voyage. He wants his family to think it went well.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "He wants some !!wood?? from the !!windswept tree?? up the cliff", ln++)
            line(player, "to the east, to carve gifts for his family.", ln++)
            if (inInventory(player, WINDSWEPT_LOGS)) line(player, "I have the !!windswept logs??: I should take them to !!Olaf??.", ln++)
        } else {
            line(player, "I fetched him wood from the windswept tree.", ln++, true)
        }
        if (stage == CARVINGS) {
            line(player, "I must take his carvings to his family in !!Rellekka??, and tell", ln++)
            line(player, "them they come from a distant island:", ln++)
            line(player, "The !!crude carving?? for his wife, !!Ingrid??", ln++, getVarbit(player, VARBIT_INGRID) == 1)
            line(player, "The !!cruder carving?? for his son, !!Volf??", ln++, getVarbit(player, VARBIT_VOLF) == 1)
        } else if (stage > CARVINGS) {
            line(player, "I gave his carvings to his wife and son.", ln++, true)
        }
        if (stage == DELIVERED) {
            line(player, "I should go back and tell !!Olaf?? how they liked them.", ln++)
        }
        if (stage == PLANKS) {
            line(player, "Olaf's fire has gone out and he is freezing. I must light", ln++)
            line(player, "the !!embers?? beside him with his !!damp planks?? and a !!tinderbox??.", ln++)
        } else if (stage > PLANKS) {
            line(player, "I got Olaf's fire burning again.", ln++, true)
        }
        if (stage == FIRE_LIT) {
            line(player, "Now he should give me the !!map?? he promised me.", ln++)
        }
        if (stage >= MAP) {
            line(player, "He gave me !!Sven's last map??, the last his grandfather made.", ln++, stage > MAP)
        }
        if (stage == MAP) {
            line(player, "The cross on it is beside the !!windswept tree??: I should dig", ln++)
            line(player, "there with a !!spade?? and look for Sven's treasure.", ln++)
            line(player, "Olaf thinks the map may be cursed...", ln++)
        }
        if (stage == ULFRIC_SLAIN) {
            line(player, "Ulfric's spirit rose from his grave to guard the chest, and I", ln++)
            line(player, "sent him back. Now I can open the !!chest??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I found Sven's treasure in the wreck in the cavern, guarded", ln++, true)
            line(player, "by the spirit of Ulfric Longbeard.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Olaf's Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MAP_ITEM, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "12,000 Defence XP", ln++)
        drawReward(player, "20,000 coins", ln++)
        drawReward(player, "4 rubies", ln++)
        drawReward(player, "Access to the Brine Rat Cavern", ln++)
        drawReward(player, "A parchment telling of other wrecks", ln++)
        rewardXP(player, Skills.DEFENCE, 12000.0)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest varbit carries the stage itself (80 when complete); Olaf's fire is out from his family's verdict until it is lit. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        setVarbit(player, VARBIT_FIRE, if (stage in DELIVERED until FIRE_LIT) 1 else 0, true)
    }

    override fun reset(player: Player) {
        for (v in intArrayOf(VARBIT_VOLF, VARBIT_INGRID, VARBIT_FIRE, VARBIT_ULFRIC, VARBIT_TREASURE, VARBIT_DISK_RIGHT, VARBIT_DISK_BOTTOM,
                VARBIT_DISK_LEFT, VARBIT_DISK_TOP, VARBIT_WALL_OPEN, VARBIT_READ_NOTE, VARBIT_WALKWAY_1, VARBIT_WALKWAY_2, VARBIT_FALLS))
            setVarbit(player, v, 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

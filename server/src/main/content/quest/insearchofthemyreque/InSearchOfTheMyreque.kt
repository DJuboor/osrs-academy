package content.quest.insearchofthemyreque

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * In Search of the Myreque (2005): Vanstrom Klause in the Hair of the Dog asks for steel weapons to be taken to the
 * Myreque. Cyreg Paddlehorn in Mort'ton is shamed into lending his boat, the rope bridge in the Hollows is mended,
 * Curpile Fyod asks three questions, and in the hideout under the swamp Veliaf takes the weapons: Vanstrom, who
 * followed, kills Sani Piliu and Harold Evans and leaves a skeleton hellhound for the rest. The way out is the wall
 * at the end of the tunnel and the ladder behind the tavern, where a stranger sits in Vanstrom's chair.
 *
 * There is no 2004 script. Dialogue is the RuneScape wiki's transcript (`archive/online/rs/transcripts-quests`), which
 * still carries the 2005 text; Old School's transcript is its 2020 rewrite and is not used. Steps, tiles and the stage
 * numbers are the quest helper's (config 387); the 2009 fare, drops and rewards are the 2009 wiki's.
 */
@Initializable
class InSearchOfTheMyreque : Quest(Quests.IN_SEARCH_OF_THE_MYREQUE, 80, 79, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the stage itself while in progress. The finished value is a guess (the helper's last step is 105). */
        const val VARP = 387
        const val VARP_COMPLETE = 110

        const val STARTED = 5           // Vanstrom: take steel weapons to the Myreque; the boatman in Mort'ton knows the way
        const val CYREG_REFUSED = 10    // Cyreg will not say where they are
        const val CYREG_PERSUADED = 15  // Cyreg lends his boat: druid pouch and planks first
        const val BOAT_FIXED = 20       // three planks given: the boat may be boarded
        const val AT_HOLLOWS = 25       // landed in the Hollows
        const val QUIZ = 52             // Curpile has asked his questions at least once
        const val DOORS_OPEN = 55       // three right answers: Curpile unlocked the doors
        const val IN_HIDEOUT = 60       // found the Myreque's cave
        const val MET_VELIAF = 65       // Veliaf: introduce yourself to the others
        const val MET_ALL = 67          // all five spoken to
        const val FIGHT = 75            // weapons given, Vanstrom came: the skeleton hellhound is loose
        const val HOUND_DEAD = 85       // the hellhound is dead
        const val KNOW_WALL = 90        // Veliaf told of the wall at the end of the tunnel
        const val THROUGH_WALL = 95     // through the wall into the tavern's basement
        const val UP_LADDER = 97        // out by the ladder: Vanstrom's chair has a stranger in it
        const val COMPLETE = 100

        /** Varbits of config 388. 396 is the cache's own (NPC 2020: Vanstrom or the stranger); the others are unnamed in this cache. */
        const val VARBIT_STRANGER = 396
        const val VARBIT_INTRODUCED = 2496                 // five bits: Sani, Harold, Radigad, Polmafi, Ivan
        val VARBIT_RUNGS = intArrayOf(176, 177, 178)       // the three broken rungs of the rope bridge, south to north

        val WEAPONS = mapOf(
            Items.STEEL_LONGSWORD_1295 to 1, Items.STEEL_SWORD_1281 to 2, Items.STEEL_DAGGER_1207 to 1,
            Items.STEEL_MACE_1424 to 1, Items.STEEL_WARHAMMER_1339 to 1
        )

        fun stage(player: Player) = getQuestStage(player, Quests.IN_SEARCH_OF_THE_MYREQUE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.IN_SEARCH_OF_THE_MYREQUE, stage) }
        fun hasWeapons(player: Player) = WEAPONS.all { (id, amount) -> amountInInventory(player, id) >= amount }

        /**
         * What the quest opens (the boat, the doors in the Hollows, the trapdoor, fairy ring DLS) is open to a player who
         * finished it.
         */
        fun unlocked(player: Player) = stage(player) >= COMPLETE
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Vanstrom Klause?? in the", ln++)
            line(player, "!!Hair of the Dog?? tavern in !!Canifis??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Nature Spirit??", ln++, isQuestComplete(player, Quests.NATURE_SPIRIT))
            line(player, "Level 25 !!Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 25)
            line(player, "To be able to defeat a !!level 97 foe??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Vanstrom Klause asked me to take steel weapons to the", ln++, true)
        line(player, "Myreque: a longsword, two swords, a dagger, a mace and", ln++, true)
        line(player, "a warhammer.", ln++, true)
        ln++
        if (stage < CYREG_PERSUADED) {
            line(player, "The !!boatman?? in !!Mort'ton?? may know where the Myreque are,", ln++)
            line(player, "but I may need to be persuasive.", ln++)
        } else {
            line(player, "Cyreg Paddlehorn, the boatman in Mort'ton, agreed to let", ln++, true)
            line(player, "me use his boat.", ln++, true)
            ln++
        }
        if (stage == CYREG_PERSUADED) {
            line(player, "He wants to see a !!druid pouch?? for the ghasts, and", ln++)
            line(player, "!!three planks?? to mend his boat. The bridge beyond will", ln++)
            line(player, "need !!three more planks??, a !!hammer?? and !!steel nails??.", ln++)
        }
        if (stage == BOAT_FIXED) {
            line(player, "I gave Cyreg three planks for his boat. I should !!board??", ln++)
            line(player, "!!the boat?? with three planks, a hammer and steel nails", ln++)
            line(player, "for the bridge.", ln++)
        }
        if (stage >= AT_HOLLOWS) {
            line(player, "I took the boat to the Hollows.", ln++, true)
            ln++
        }
        if (stage == AT_HOLLOWS || stage == QUIZ) {
            line(player, "I should head !!north?? over the !!rope bridge?? and look for an", ln++)
            line(player, "!!unusual tree??. The man guarding it will want his questions", ln++)
            line(player, "answered before he lets me by.", ln++)
        }
        if (stage >= DOORS_OPEN) {
            line(player, "Curpile Fyod believed me and unlocked the doors behind", ln++, true)
            line(player, "his tree.", ln++, true)
            ln++
        }
        if (stage == DOORS_OPEN) {
            line(player, "The Myreque are somewhere in the !!caves?? beyond the doors.", ln++)
        }
        if (stage == IN_HIDEOUT) {
            line(player, "I have found the Myreque. I should speak to their leader,", ln++)
            line(player, "!!Veliaf Hurtz??.", ln++)
        }
        if (stage == MET_VELIAF || stage == MET_ALL) {
            line(player, "Veliaf asked me to introduce myself to the others:", ln++)
            val met = getVarbit(player, VARBIT_INTRODUCED)
            listOf("Sani", "Harold", "Radigad", "Polmafi", "Ivan").forEachIndexed { i, name ->
                line(player, "!!$name??", ln++, met and (1 shl i) != 0)
            }
            if (stage == MET_ALL) line(player, "Now I can give !!Veliaf?? the weapons.", ln++)
        }
        if (stage >= FIGHT) {
            line(player, "I gave the weapons to Veliaf, but Vanstrom had followed", ln++, true)
            line(player, "me. He is a vampyre, and he killed Sani and Harold.", ln++, true)
            ln++
        }
        if (stage == FIGHT) {
            line(player, "He left a !!Skeleton Hellhound?? to finish the rest of us.", ln++)
            line(player, "I must kill it.", ln++)
        }
        if (stage >= HOUND_DEAD) {
            line(player, "I killed the hellhound Vanstrom summoned.", ln++, true)
            ln++
        }
        if (stage == HOUND_DEAD) {
            line(player, "I should speak to !!Veliaf?? and ask him the way out.", ln++)
        }
        if (stage == KNOW_WALL || stage == THROUGH_WALL) {
            line(player, "Veliaf says the main corridor ends at a !!wall?? that moves.", ln++)
            line(player, "Beyond it a !!ladder?? comes out south of the Hair of the", ln++)
            line(player, "Dog. I should see if !!Vanstrom?? is still in the tavern.", ln++)
        }
        if (stage == UP_LADDER) {
            line(player, "I am back in Canifis. I should see if !!Vanstrom?? is still", ln++)
            line(player, "in the !!Hair of the Dog??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "Vanstrom was gone from the tavern; a stranger sat in", ln++, true)
            line(player, "his chair.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed In Search of the Myreque!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.STEEL_LONGSWORD_1295, 240)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "600 XP in each of Attack, Defence,", ln++)
        drawReward(player, "Strength, Hitpoints and Crafting", ln++)
        drawReward(player, "Quick route to Mort'ton from Canifis", ln++)
        for (skill in intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.CRAFTING)) {
            rewardXP(player, skill, 600.0)
        }
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.NATURE_SPIRIT) && getStatLevel(player, Skills.AGILITY) >= 25

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
        setVarbit(player, VARBIT_STRANGER, if (stage >= FIGHT) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

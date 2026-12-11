package content.quest.biohazard

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Biohazard (2002): Elena's distillator is in the mourners' headquarters in West Ardougne. Pigeons distract the
 * watchtower, Omart and Kilron's rope ladder crosses the wall, a rotten apple in the mourners' stew and a doctor's
 * gown open the headquarters, and the plague sample Elena takes goes to Guidor in Varrock by way of the chemist's
 * three errand boys. Guidor finds no plague; King Lathas admits it. Underground Pass follows.
 *
 * Built by the content README's method. Stages, object and item logic and dialogue are the 2004 script
 * (`archive/LostCity/.../quest_biohazard` and its area scripts); the step order, ids by name and place and the
 * requirements are the OSRS quest helper's; the stage numbers are the quest's own config values (varp 68), so the
 * helper's steps key on them unchanged.
 */
@Initializable
class Biohazard : Quest(Quests.BIOHAZARD, 36, 35, 3, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the stage itself while in progress, 16 when complete. */
        const val VARP = 68
        const val VARP_COMPLETE = 16

        const val STARTED = 1             // Elena: Jerico can get you over the wall
        const val SPOKEN_JERICO = 2       // Jerico: Omart waits at the south end of the wall; distract the watchtower
        const val USED_BIRDFEED = 3       // bird feed thrown onto the watchtower
        const val RELEASED_PIGEONS = 4    // the pigeons are out: Omart will throw the ladder
        const val CLIMBED_LADDER = 5      // in West Ardougne: find the distillator
        const val POISONED_STEW = 6       // the rotten apple is in the mourners' stew: they want a doctor
        const val FOUND_DISTILLATOR = 7   // the crate in the caged room gave the distillator
        const val GIVEN_DISTILLATOR = 10  // Elena gave the three vials and the plague sample: the chemist in Rimmington
        const val SPOKEN_CHEMIST = 12     // touch paper in hand: the errand boys carry the vials to Varrock
        const val FOUND_SECRET = 14       // Guidor: there is no plague
        const val REPORTED_ELENA = 15     // Elena: confront King Lathas
        const val COMPLETE = 100

        // What each errand boy carries: 0 nothing, 1 the vial he can be trusted with, 2 one he will lose
        const val ATTR_HOPS = "/save:biohazard:hops"
        const val ATTR_CHANCY = "/save:biohazard:chancy"
        const val ATTR_DA_VINCI = "/save:biohazard:da-vinci"

        /** The mourners' key. 2004's and the cache's id (The Lost Tribe's Sigmund key is 5010). */
        const val KEY = Items.KEY_423
        const val PIGEONS = Items.PIGEON_CAGE_424      // the full cage, with the Open option
        const val EMPTY_CAGE = Items.PIGEON_CAGE_425
        val VIALS = intArrayOf(Items.ETHENEA_415, Items.LIQUID_HONEY_416, Items.SULPHURIC_BROLINE_417)

        fun stage(player: Player) = getQuestStage(player, Quests.BIOHAZARD)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.BIOHAZARD, stage) }
        fun wearingGown(player: Player) = inEquipment(player, Items.DOCTORS_GOWN_430)
        fun dressedAsPriest(player: Player) = allInEquipment(player, Items.PRIEST_GOWN_426, Items.PRIEST_GOWN_428)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Elena?? who is in !!East??", ln++)
            line(player, "!!Ardougne??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Plague City??", ln++, isQuestComplete(player, Quests.PLAGUE_CITY))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I've spoken to Elena, the Mourners stole her distillator.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I need to talk to !!Jerico?? about getting over the wall and", ln++)
            line(player, "into !!West Ardougne??.", ln++)
        } else {
            line(player, "I've spoken to Jerico about getting into West Ardougne.", ln++, true)
            ln++
        }
        if (stage == SPOKEN_JERICO) {
            line(player, "!!Omart?? will be able to get me over the wall.", ln++)
            line(player, "He's waiting at the !!South?? end of the wall.", ln++)
            line(player, "First I need to distract the guards in the !!watchtower??.", ln++)
        }
        if (stage == USED_BIRDFEED) {
            line(player, "I've chucked some birdfeed onto the Watch Tower.", ln++)
        }
        if (stage == RELEASED_PIGEONS) {
            line(player, "The Watch Tower is now surrounded by flapping pigeons!", ln++)
            line(player, "Maybe I can sneak over the wall while the mourners are", ln++)
            line(player, "distracted.", ln++)
        }
        if (stage >= CLIMBED_LADDER) {
            line(player, "I've crossed the wall into West Ardougne.", ln++, true)
            line(player, "Omart and Kilron will stay to help me out again.", ln++, true)
            ln++
            if (stage < FOUND_DISTILLATOR) {
                line(player, "Somewhere in this city is !!Elena's distillator?? - I must find", ln++)
                line(player, "it and return it to her.", ln++)
                ln++
            }
        }
        if (stage == POISONED_STEW) {
            line(player, "I have rather unkindly poisoned the mourners' stew by", ln++)
            line(player, "putting rotten apples into it!", ln++)
            line(player, "At least the mourners aren't very nice people, so I don't", ln++)
            line(player, "feel bad about this.", ln++)
        }
        if (stage > FOUND_DISTILLATOR) {
            line(player, "I've found Elena's Distillator and returned it to her.", ln++, true)
            ln++
        } else if (stage == FOUND_DISTILLATOR) {
            line(player, "I managed to find Elena's distillator.", ln++, true)
            if (inInventory(player, Items.DISTILLATOR_420)) {
                line(player, "Now I can return the !!distillator?? to !!Elena??.", ln++)
            } else {
                line(player, "I seem to have mislaid the !!distillator??.", ln++)
                line(player, "I had better try to find another, or !!Elena?? will be upset.", ln++)
            }
        }
        if (stage > GIVEN_DISTILLATOR) {
            line(player, "Elena gave me some chemicals to take to Guidor.", ln++, true)
            ln++
        } else if (stage == GIVEN_DISTILLATOR) {
            line(player, "Elena's asked me to take the following items to !!Guidor?? who", ln++)
            line(player, "lives in !!Varrock??:", ln++)
            line(player, "!!Plague Sample?? from !!Elena??", ln++, inInventory(player, Items.PLAGUE_SAMPLE_418))
            line(player, "!!Liquid Honey??", ln++, inInventory(player, Items.LIQUID_HONEY_416))
            line(player, "!!Sulphuric Broline??", ln++, inInventory(player, Items.SULPHURIC_BROLINE_417))
            line(player, "!!Ethenea??", ln++, inInventory(player, Items.ETHENEA_415))
            line(player, "!!Touch Paper?? from the !!Chemist?? in !!Rimmington??", ln++)
        }
        if (stage > SPOKEN_CHEMIST) {
            line(player, "I've given all the items to Guidor.", ln++, true)
            ln++
        } else if (stage == SPOKEN_CHEMIST) {
            line(player, "The Varrock guards are out looking for someone carrying", ln++)
            line(player, "suspicious materials. I must smuggle the items to !!Guidor??", ln++)
            line(player, "secretly. The chemist's !!errand boys?? can each carry a vial", ln++)
            line(player, "to the !!Dancing Donkey Inn?? in Varrock.", ln++)
        }
        if (stage == FOUND_SECRET) {
            line(player, "!!Guidor's?? findings were very interesting.", ln++)
            line(player, "Apparently there is no !!Plague??!", ln++)
            line(player, "I should see what !!Elena?? thinks of this.", ln++)
        }
        if (stage >= REPORTED_ELENA) {
            line(player, "I've told Elena Guidor's findings, she was horrified!", ln++, true)
            ln++
        }
        if (stage == REPORTED_ELENA) {
            line(player, "I need to confront the !!King of East Ardougne??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I've spoken to King Lathas, he admits the Plague was fake!", ln++, true)
            ln++
            line(player, "I have been given permission to use the Royal Training", ln++, true)
            line(player, "Grounds which are located North West of Ardougne.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Biohazard Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.DISTILLATOR_420, 250)
        drawReward(player, "3 Quest Points", ln++)
        drawReward(player, "1,250 Thieving XP", ln++)
        drawReward(player, "Use of the Combat Training Camp", ln++)
        drawReward(player, "West Ardougne's gates open for you", ln++)
        rewardXP(player, Skills.THIEVING, 1250.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.PLAGUE_CITY)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

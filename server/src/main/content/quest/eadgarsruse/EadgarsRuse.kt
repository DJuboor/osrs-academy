package content.quest.eadgarsruse

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Eadgar's Ruse (2004): Sanfew wants goutweed, which only the trolls have. Burntmeat the troll cook will tell where
 * it is for a tasty human, so Mad Eadgar builds a fake one: a scarecrow of logs and grain, dressed in a druid's dirty
 * robe, stuffed with chickens, with a drunk parrot inside that has learned to scream in the troll prison. The cook
 * gives up the storeroom key, and the goutweed crate sits beside a sleeping guard at the end of a patrolled storeroom.
 *
 * Built by the content README's method. Stages, object and item logic and dialogue are the 2004 script
 * (`archive/LostCity/.../quest_eadgar`, with Sanfew and Eadgar from their area scripts); step order and places are the
 * OSRS quest helper's. Stage numbers are the quest's own config values (varp 335) with two exceptions forced by this
 * engine, where 100 means complete: "storeroom unlocked" is stage 95 here (config 100) and complete is 100 (config 110).
 */
@Initializable
class EadgarsRuse : Quest(Quests.EADGARS_RUSE, 50, 49, 1, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 335
        const val VARP_UNLOCKED = 100
        const val VARP_COMPLETE = 110

        const val STARTED = 10                 // Sanfew: find goutweed; Eadgar may help
        const val SPOKEN_EADGAR_FIRST = 15     // Eadgar: ask a troll cook
        const val SPOKEN_BURNTMEAT_FIRST = 20  // Burntmeat wants a tasty human (Eadgar skipped)
        const val SPOKEN_BURNTMEAT_SECOND = 25 // the same, having seen Eadgar first
        const val NEEDS_PARROT = 30            // Eadgar has a plan: a parrot from the zoo
        const val EXPLAINED_PLAN = 50          // Eadgar has seen the parrot: hide it where it will hear screaming
        const val HID_PARROT = 60              // the parrot is under the rack in the troll prison
        const val NEEDS_ITEMS = 70             // logs, 10 grain, 5 raw chickens, dirty clothes
        const val NEEDS_POTION = 80            // troll thistle, dried, ground, in a ranarr potion
        const val NEEDS_PARROT_BACK = 85       // fetch the parrot from the rack
        const val GOT_PARROT_BACK = 86
        const val GOT_FAKE_MAN = 87            // give it to Burntmeat
        const val GOT_BURNT_MEAT = 90          // the key is in the kitchen drawers' fake bottom
        const val UNLOCKED_STOREROOM = 95      // config 100
        const val COMPLETE = 100               // config 110

        // What Eadgar has been given towards the scarecrow, and which of Parroty Pete's answers have been heard
        const val ATTR_LOGS = "/save:eadgar:logs"
        const val ATTR_CLOTHES = "/save:eadgar:clothes"
        const val ATTR_CHICKENS = "/save:eadgar:chickens"
        const val ATTR_GRAIN = "/save:eadgar:grain"
        const val ATTR_PETE_VODKA = "/save:eadgar:pete-vodka"
        const val ATTR_PETE_CHUNKS = "/save:eadgar:pete-chunks"

        fun stage(player: Player) = getQuestStage(player, Quests.EADGARS_RUSE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.EADGARS_RUSE, stage) }
        fun chickensNeeded(player: Player) = 5 - getAttribute(player, ATTR_CHICKENS, 0)
        fun grainNeeded(player: Player) = 10 - getAttribute(player, ATTR_GRAIN, 0)
        /** In the inventory or the bank: the script's rule for the items it will not hand out twice. */
        fun owns(player: Player, item: Int) = inInventory(player, item) || inBank(player, item)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Sanfew?? after", ln++)
            line(player, "completing the !!Druidic Ritual?? quest in !!Taverley??. To complete", ln++)
            line(player, "this quest I need !!Level 31 Herblore??. I also need to have", ln++)
            line(player, "rescued !!Mad Eadgar?? from the !!Troll Stronghold??.", ln++)
            ln++
            line(player, "!!Druidic Ritual??", ln++, isQuestComplete(player, Quests.DRUIDIC_RITUAL))
            line(player, "!!Troll Stronghold??", ln++, isQuestComplete(player, Quests.TROLL_STRONGHOLD))
            line(player, "!!Level 31 Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 31)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Sanfew asked me to find him some Goutweed.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I need to find out where to get !!Goutweed?? - !!Mad Eadgar?? may", ln++)
            line(player, "be able to help.", ln++)
        }
        if (stage == SPOKEN_EADGAR_FIRST) {
            line(player, "I need to find out where to get !!Goutweed?? - I should ask the", ln++)
            line(player, "!!Troll Cook??.", ln++)
        }
        if (stage >= SPOKEN_BURNTMEAT_FIRST) {
            line(player, "The Troll Cook will tell me how to find goutweed if I bring him", ln++, true)
            line(player, "a tasty human.", ln++, true)
            if (stage == SPOKEN_BURNTMEAT_FIRST || stage == SPOKEN_BURNTMEAT_SECOND) {
                ln++
                line(player, "I need to get !!a tasty human?? for the !!Troll Cook??. !!Mad Eadgar??", ln++)
                line(player, "may be able to help.", ln++)
            }
        }
        if (stage >= NEEDS_PARROT) {
            line(player, "Mad Eadgar has a plan.", ln++, true)
            if (stage == NEEDS_PARROT) {
                ln++
                line(player, "I need to bring Eadgar a !!parrot?? from the !!Zoo??", ln++)
            }
        }
        if (stage >= EXPLAINED_PLAN) {
            ln++
            line(player, "I got the parrot Eadgar wanted.", ln++, true)
            if (stage == EXPLAINED_PLAN) {
                ln++
                line(player, "I need to !!hide the parrot?? somewhere it can hear what Trolls", ln++)
                line(player, "expect humans to sound like.", ln++)
            }
        }
        if (stage >= HID_PARROT) {
            line(player, "I hid the parrot under the rack in the Troll prison.", ln++, true)
            if (stage == HID_PARROT) {
                ln++
                line(player, "I should go and find out the rest of Mad Eadgar's plan.", ln++)
            }
        }
        if (stage == NEEDS_ITEMS) {
            ln++
            line(player, "Eadgar wants to make a !!fake human?? to give the Troll Cook.", ln++)
            line(player, "I still need to bring him:", ln++)
            val chickens = chickensNeeded(player)
            val grain = grainNeeded(player)
            if (!getAttribute(player, ATTR_LOGS, false)) line(player, "!!Some Logs??", ln++)
            if (chickens > 0) line(player, "!!$chickens raw chicken${if (chickens > 1) "s" else ""}??", ln++)
            if (grain > 0) line(player, if (grain > 1) "!!$grain sheaves of grain??" else "!!1 sheaf of grain??", ln++)
            if (!getAttribute(player, ATTR_CLOTHES, false)) line(player, "!!Some Dirty Clothes??", ln++)
        }
        if (stage >= NEEDS_POTION) {
            line(player, "Eadgar wants to make a fake human to give the troll cook. I", ln++, true)
            line(player, "gave Eadgar everything he needed.", ln++, true)
            if (stage == NEEDS_POTION) {
                if (inInventory(player, Items.TROLL_POTION_3265)) {
                    line(player, "I made the Troll potion. I should go give it to !!Mad Eadgar??", ln++)
                } else {
                    line(player, "I need to make a troll truth potion by putting !!dried, ground??", ln++)
                    line(player, "!!troll thistle?? in a !!potion of ranarr weed??", ln++)
                }
            }
        }
        if (stage >= NEEDS_PARROT_BACK) {
            line(player, "I made the Troll potion and gave it to Mad Eadgar.", ln++, true)
            if (stage == NEEDS_PARROT_BACK) {
                ln++
                line(player, "I need to fetch the parrot back from the !!prison rack??", ln++)
            }
        }
        if (stage >= GOT_PARROT_BACK) {
            line(player, "I fetched the parrot back from the Troll prison rack", ln++, true)
            if (stage == GOT_PARROT_BACK) line(player, "I should go tell !!Eadgar??.", ln++)
        }
        if (stage >= GOT_FAKE_MAN) {
            line(player, "and gave it to Eadgar.", ln++, true)
            ln++
            line(player, "I got Eadgar's fake man", ln++, true)
            if (stage == GOT_FAKE_MAN) line(player, "I should give the fake man to the !!Troll cook??", ln++)
        }
        if (stage >= GOT_BURNT_MEAT) {
            line(player, "and gave it to the Troll Cook.", ln++, true)
            line(player, "The Troll Cook told me the key to the storeroom is in a", ln++, true)
            line(player, "fake bottom in the kitchen drawers.", ln++, true)
            if (stage == GOT_BURNT_MEAT) {
                ln++
                line(player, "I should get the !!key to the storeroom?? and unlock it.", ln++)
            }
        }
        if (stage >= UNLOCKED_STOREROOM) {
            ln++
            line(player, "I've unlocked the storeroom!", ln++, true)
            if (stage == UNLOCKED_STOREROOM) {
                if (!inInventory(player, Items.GOUTWEED_3261)) {
                    line(player, "I should sneak in and get some !!goutweed??", ln++)
                } else {
                    line(player, "I snuck into the storeroom and got some goutweed.", ln++, true)
                    line(player, "I should bring this to !!Sanfew?? and collect my reward.", ln++)
                }
            }
        }
        if (stage >= COMPLETE) {
            line(player, "I snuck into the storeroom and got some goutweed. I gave", ln++, true)
            line(player, "it to Sanfew and he taught me the Trollheim Teleport spell.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Eadgar's Ruse!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.GOUTWEED_3261, 250)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "11,000 Herblore XP", ln++)
        drawReward(player, "The ability to use the", ln++)
        drawReward(player, "Trollheim Teleport spell", ln++)
        rewardXP(player, Skills.HERBLORE, 11000.0)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.DRUIDIC_RITUAL) && isQuestComplete(player, Quests.TROLL_STRONGHOLD) &&
            getStatLevel(player, Skills.HERBLORE) >= 31

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list reads the quest's own config: the stage, with 100 and 110 for the two this engine renumbers. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, when {
            stage >= COMPLETE -> VARP_COMPLETE
            stage == UNLOCKED_STOREROOM -> VARP_UNLOCKED
            else -> stage
        }, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

package content.quest.taibwowannaitrio

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Tai Bwo Wannai Trio (2004): Trufitus found the village safe in Jungle Potion, and Timfraku, its chief, wants his
 * three sons home. Tamayu will not come until he has slain the Shaikahan (four doses of agility potion and a
 * karambwan-poisoned spear better than bronze); Tinsay wants banana in Karamjan rum, a seaweed in monkey skin sandwich
 * and burnt jogre bones marinated in karambwanji; Tiadeche wants to catch a karambwan, which takes Lubufu's vessel and
 * bait, and then crafting instructions from Tinsay. Each son pays his own reward in the village afterwards.
 *
 * Built by the content README's method. Stages, dialogue and item rules are the 2004 script (`archive/LostCity/.../quest_tbwt`
 * and area_karamja's tbwt_* scripts); the stage numbers are the quest's own config values (varp 320), and each son and
 * Lubufu keeps his own counter as the script's five other varps did, here as saved attributes.
 */
@Initializable
class TaiBwoWannaiTrio : Quest(Quests.TAI_BWO_WANNAI_TRIO, 118, 117, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the main stage while in progress, 6 when complete. */
        const val VARP = 320
        const val VARP_COMPLETE = 6

        // tbwt_main
        const val SPOKEN_TIMFRAKU = 1     // spoke to the chief, not yet asked to help
        const val ASKED_FOR_HELP = 2      // he has asked; the start question was declined
        const val STARTED = 3             // find the three sons
        const val ALL_BROTHERS = 4        // all three (and Lubufu) are done: back to Timfraku
        const val GOLD_REWARD = 5         // Timfraku's coins are paid; the quest completes on the same breath
        const val COMPLETE = 100

        // tbwt_tiadeche
        const val TIADECHE_INTRO = 1
        const val TIADECHE_WANTS_KARAMBWAN = 2
        const val TIADECHE_CAUGHT = 3
        const val TIADECHE_WANTS_MANUAL = 4
        const val TIADECHE_MANUAL_IN_HAND = 5
        const val TIADECHE_COMPLETE = 6
        const val TIADECHE_REWARDED = 7

        // tbwt_tamayu
        const val TAMAYU_INTRO = 1
        const val TAMAYU_SLAY = 2
        const val TAMAYU_WATCHED = 3
        const val TAMAYU_COMPLETE = 4
        const val TAMAYU_REWARDED = 5

        // tbwt_tinsay
        const val TINSAY_INTRO = 1
        const val TINSAY_WANTS_RUM = 2
        const val TINSAY_GIVEN_RUM = 3
        const val TINSAY_WANTS_SANDWICH = 4
        const val TINSAY_GIVEN_SANDWICH = 5
        const val TINSAY_WANTS_BONES = 6
        const val TINSAY_COMPLETE = 7
        const val TINSAY_REWARDED = 8

        // tbwt_lubufu: 5 to 25 counts the karambwanji handed over, 25 to 28 the questions asked afterwards
        const val LUBUFU_INTRO = 1
        const val LUBUFU_OPS = 2
        const val LUBUFU_ASKED_WHAT_DO = 3
        const val LUBUFU_OFFERED_HELP = 4
        const val LUBUFU_FETCH = 5
        const val LUBUFU_GIVEN = 25
        const val LUBUFU_ASKED_QUESTIONS = 28
        const val LUBUFU_OFFERED_APPRENTICE = 29
        const val LUBUFU_APPRENTICE = 30
        const val LUBUFU_COMPLETE = 31

        const val ATTR_TIADECHE = "/save:tbwt:tiadeche"
        const val ATTR_TAMAYU = "/save:tbwt:tamayu"
        const val ATTR_TINSAY = "/save:tbwt:tinsay"
        const val ATTR_LUBUFU = "/save:tbwt:lubufu"
        const val ATTR_TITLE = "/save:tbwt:title"                // 0 adventurer, 1 explorer, 2 wayfarer, 3 nobody
        const val ATTR_AGILITY = "/save:tbwt:agility-doses"      // doses of agility potion Tamayu has drunk, to 4
        const val ATTR_SPEAR_GOOD = "/save:tbwt:spear-good"      // his spear is better than bronze
        const val ATTR_SPEAR_POISON = "/save:tbwt:spear-poison"  // it carries some poison
        const val ATTR_SPEAR_KP = "/save:tbwt:spear-kp"          // it carries karambwan poison
        const val ATTR_FIRST_CATCH = "/save:tbwt:first-catch"    // Tiadeche's raw karambwan has been handed over

        // People, by the 2004 pack's ids (confirmed by name and options in this cache)
        const val TIMFRAKU = 1162
        const val TIADECHE = 1163
        const val TIADECHE_VILLAGE = 1164
        const val TINSAY = 1165
        const val TINSAY_VILLAGE = 1166
        const val TAMAYU = 1167
        const val TAMAYU_VILLAGE = 1168
        const val LUBUFU = 1171
        const val LUBUFU_SPOT = 1178

        // Items, by the 2004 pack's ids (the examine texts in this cache agree)
        const val JOGRE_BONES = 3125
        const val BURNT_JOGRE_BONES = 3127
        const val BURNT_BONES_RAW_PASTE = 3128
        const val BURNT_BONES_COOKED_PASTE = 3129
        const val BURNT_BONES_MARINATED = 3130       // the one Tinsay wants
        const val BONES_RAW_PASTE = 3131
        const val BONES_COOKED_PASTE = 3132
        const val BONES_MARINATED = 3133
        const val RAW_KARAMBWAN = 3142
        const val COOKED_KARAMBWAN = 3144
        const val POISON_KARAMBWAN = 3146
        const val RAW_KARAMBWANJI = 3150
        const val COOKED_KARAMBWANJI = 3151
        const val POISON_KARAMBWAN_PASTE = 3153
        const val RAW_KARAMBWANJI_PASTE = 3155
        const val COOKED_KARAMBWANJI_PASTE = 3156
        const val VESSEL = 3157
        const val LOADED_VESSEL = 3159
        const val CRAFTING_MANUAL = 3161
        const val SLICED_BANANA = 3162
        const val RUM_SLICED_BANANA = 3164           // the one Tinsay wants
        const val RUM_WHOLE_BANANA = 3165
        const val MONKEY_CORPSE = 3166
        const val MONKEY_SKIN = 3167
        const val SEAWEED_SANDWICH = 3168
        const val STUFFED_MONKEY = 3169
        const val RUNE_SPEAR_KP = 3175
        const val MONKEY_BONES = 3183
        const val KARAMJAN_RUM = 431
        const val BANANA = 1963
        const val SEAWEED = 401
        const val KNIFE = 946
        const val BONES = 526
        const val COINS = 995

        fun stage(player: Player) = getQuestStage(player, Quests.TAI_BWO_WANNAI_TRIO)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.TAI_BWO_WANNAI_TRIO, stage) }
        fun inProgress(player: Player) = stage(player) in STARTED until COMPLETE

        fun tiadeche(player: Player): Int = getAttribute(player, ATTR_TIADECHE, 0)
        fun tamayu(player: Player): Int = getAttribute(player, ATTR_TAMAYU, 0)
        fun tinsay(player: Player): Int = getAttribute(player, ATTR_TINSAY, 0)
        fun lubufu(player: Player): Int = getAttribute(player, ATTR_LUBUFU, 0)
        fun agility(player: Player): Int = getAttribute(player, ATTR_AGILITY, 0)
        fun flag(player: Player, attribute: String): Boolean = getAttribute(player, attribute, false)

        /** The four counters only ever rise, as the script's did. */
        fun raise(player: Player, attribute: String, value: Int) {
            if (getAttribute(player, attribute, 0) < value) setAttribute(player, attribute, value)
        }

        fun title(player: Player) = arrayOf("adventurer", "explorer", "wayfarer", "nobody")[getAttribute(player, ATTR_TITLE, 0).coerceIn(0, 3)]
        fun fullTitle(player: Player) =
            arrayOf("Roving adventurer", "Travelling explorer", "Wandering wayfarer", "Nobody")[getAttribute(player, ATTR_TITLE, 0).coerceIn(0, 3)]

        /** When the last of the three sons (and Lubufu's lesson) is done, the quest moves on to Timfraku. */
        fun checkBrothers(player: Player) {
            if (stage(player) == STARTED && tinsay(player) == TINSAY_COMPLETE && tamayu(player) == TAMAYU_COMPLETE &&
                tiadeche(player) == TIADECHE_COMPLETE && lubufu(player) == LUBUFU_COMPLETE) setStage(player, ALL_BROTHERS)
        }

        /** Tamayu's next hunt kills the Shaikahan: agile enough, and a spear better than bronze with karambwan poison. */
        fun killingHunt(player: Player) = agility(player) >= 4 && flag(player, ATTR_SPEAR_GOOD) && flag(player, ATTR_SPEAR_KP)

        /** Lubufu has shown this player the vessel. */
        @JvmStatic fun knowsVessel(player: Player) = lubufu(player) >= LUBUFU_COMPLETE || stage(player) >= COMPLETE

        /** Tiadeche has shown this player how long to cook a karambwan; until then every one comes out poisonous. */
        @JvmStatic fun cooksKarambwan(player: Player) = tiadeche(player) >= TIADECHE_REWARDED

        /** A son's stall in the village trades once he has paid his reward. */
        fun trades(player: Player, npc: Int) =
            if (npc == TAMAYU_VILLAGE) tamayu(player) >= TAMAYU_REWARDED else tiadeche(player) >= TIADECHE_REWARDED

        /** The huts' bamboo doors and the tribal statue open to whoever has brought the sons home. */
        fun villageFriend(player: Player) = stage(player) >= COMPLETE
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        val tamayu = tamayu(player)
        val tinsay = tinsay(player)
        val tiadeche = tiadeche(player)
        val lubufu = lubufu(player)
        if (stage < STARTED) {
            if (isQuestComplete(player, Quests.JUNGLE_POTION)) {
                line(player, "In !!Jungle Potion??, !!Trufitus?? found !!Tai Bwo Wannai Village?? was", ln++)
                line(player, "safe to inhabit. To start this quest I must deliver the news", ln++)
                line(player, "to !!Timfraku??, Chief of the village.", ln++)
            } else {
                line(player, "I can start this quest by speaking to !!Timfraku??, the Chief of", ln++)
                line(player, "!!Tai Bwo Wannai Village??, after completing !!Jungle Potion??.", ln++)
            }
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 30 Cooking", ln++, getStatLevel(player, Skills.COOKING) >= 30)
            line(player, "Level 15 Agility", ln++, getStatLevel(player, Skills.AGILITY) >= 15)
            line(player, "Level 5 Fishing", ln++, getStatLevel(player, Skills.FISHING) >= 5)
            line(player, "High level Agility and Herblore is a distinct advantage.", ln++)
            line(player, "I also need to be able to defeat !!level 53 Jogres??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage >= GOLD_REWARD) {
            line(player, "Trufitus communed with the gods to determine Tai Bwo", ln++, true)
            line(player, "Wannai Village is safe. I delivered the news to Timfraku,", ln++, true)
            line(player, "who requested that I seek out his sons and return them to", ln++, true)
            line(player, "the village.", ln++, true)
            ln++
            line(player, "I had to help a depressed fisherman, betray another,", ln++, true)
            line(player, "assist in destroying an insurmountable beast and do", ln++, true)
            line(player, "unspeakable things to Jogre bones.", ln++, true)
            ln++
            line(player, "Mention was also made of a strange accident involving", ln++, true)
            line(player, "these people, but they seem somewhat reluctant to", ln++, true)
            line(player, "discuss it.", ln++, true)
            ln++
            line(player, "As a reward Timfraku gave me a stack of gold coins.", ln++, true)
            ln++
            if (tamayu > TAMAYU_COMPLETE) {
                line(player, "Tamayu has given me a Karambwan poisoned rune spear", ln++, true)
                line(player, "and has trained me in combat technique.", ln++, true)
                ln++
            } else {
                line(player, "I should see !!Tamayu?? in the village.", ln++)
            }
            if (tinsay > TINSAY_COMPLETE) {
                line(player, "Tinsay has trained me in cooking technique. He also said", ln++, true)
                line(player, "he'd done something to the tribal statue, though he didn't", ln++, true)
                line(player, "say what.", ln++, true)
                ln++
            } else {
                line(player, "I should see !!Tinsay?? in the village.", ln++)
            }
            if (tiadeche > TIADECHE_COMPLETE) {
                line(player, "Tiadeche has shown me how to properly cook Karambwan,", ln++, true)
                line(player, "is willing to sell them at a low price and has trained me in", ln++, true)
                line(player, "fishing technique.", ln++, true)
                ln++
            } else {
                line(player, "I should see !!Tiadeche?? in the village.", ln++)
            }
            line(player, "!!QUEST COMPLETE!", ln++)
            limitScrolling(player, ln, false)
            return
        }

        val foundAll = tamayu > 0 && tinsay > 0 && tiadeche > 0
        if (foundAll) line(player, "I have found the three sons of Timfraku:", ln++, true)
        else line(player, "I need to find the three sons of !!Timfraku??:", ln++)
        line(player, "!!Tamayu??", ln++, tamayu >= TAMAYU_INTRO)
        line(player, "!!Tinsay??", ln++, tinsay >= TINSAY_INTRO)
        line(player, "!!Tiadeche??", ln++, tiadeche >= TIADECHE_INTRO)
        if (stage == ALL_BROTHERS) {
            line(player, "I have convinced them to return to the village.", ln++, true)
            ln++
            line(player, "I must speak with !!Timfraku??.", ln++)
        } else {
            line(player, "I need to convince them to return to the village.", ln++)
        }
        ln++

        if (tiadeche > 0) {
            line(player, "!!Tiadeche:??", ln++, tiadeche == TIADECHE_COMPLETE)
            when {
                tiadeche == TIADECHE_INTRO -> line(player, "Nothing of interest.", ln++)
                tiadeche == TIADECHE_WANTS_KARAMBWAN -> {
                    line(player, "He will only return to the village once he has caught a", ln++)
                    line(player, "!!Karambwan??.", ln++)
                }
                tiadeche == TIADECHE_CAUGHT -> line(player, "He has successfully caught a Karambwan.", ln++, true)
                tiadeche == TIADECHE_WANTS_MANUAL -> {
                    line(player, "He has successfully caught a Karambwan.", ln++, true)
                    line(player, "I must take a !!Karambwan vessel?? to !!Tinsay?? and retrieve", ln++)
                    line(player, "!!crafting instructions?? for !!Tiadeche??.", ln++)
                }
                else -> {
                    line(player, "He has successfully caught a Karambwan.", ln++, true)
                    line(player, "I have taken a Karambwan vessel to Tinsay and have", ln++, true)
                    line(player, "retrieved crafting instructions for Tiadeche.", ln++, true)
                    if (tiadeche == TIADECHE_MANUAL_IN_HAND) line(player, "I should give the !!crafting manual?? to !!Tiadeche??.", ln++)
                }
            }
            ln++
        }

        if (tinsay > 0) {
            line(player, "!!Tinsay:??", ln++, tinsay == TINSAY_COMPLETE)
            if (tinsay == TINSAY_INTRO) line(player, "Nothing of interest.", ln++)
            if (tinsay == TINSAY_WANTS_RUM) {
                line(player, "He requires !!banana in Karamja rum?? to repair the tribal", ln++)
                line(player, "statue", ln++)
            }
            if (tinsay >= TINSAY_GIVEN_RUM) line(player, "I have given him sliced banana in Karamja rum.", ln++, true)
            if (tinsay == TINSAY_WANTS_SANDWICH) {
                line(player, "He requires a !!seaweed in monkey skin sandwich?? to repair", ln++)
                line(player, "the tribal statue with.", ln++)
            }
            if (tinsay >= TINSAY_GIVEN_SANDWICH) line(player, "I have given him a seaweed in monkey skin sandwich.", ln++, true)
            if (tinsay == TINSAY_WANTS_BONES) {
                line(player, "He requires !!burnt Jogre bones marinated in Karambwanji??", ln++)
                line(player, "to ... repair the tribal statue with?", ln++)
            }
            if (tinsay == TINSAY_COMPLETE) {
                line(player, "I have given him a burnt Jogre bones marinated in", ln++, true)
                line(player, "Karambwanji paste.", ln++, true)
            }
            ln++
        }

        if (tamayu > 0) {
            line(player, "!!Tamayu:??", ln++, tamayu == TAMAYU_COMPLETE)
            if (tamayu == TAMAYU_INTRO) line(player, "Nothing of interest.", ln++)
            if (tamayu == TAMAYU_SLAY || tamayu == TAMAYU_WATCHED) {
                line(player, "He will only return to the village once he has slain", ln++)
                line(player, "!!Shaikahan??.", ln++)
            }
            if (tamayu == TAMAYU_WATCHED) {
                line(player, "He appears to be having difficulty in the hunt.", ln++)
                if (agility(player) >= 4) line(player, "I have increased his agility to match the Shaikahan's.", ln++, true)
                if (flag(player, ATTR_SPEAR_GOOD) && flag(player, ATTR_SPEAR_KP))
                    line(player, "I have give him a stronger and Karambwan poisoned spear.", ln++, true)
            }
            if (tamayu == TAMAYU_COMPLETE) {
                line(player, "He will only return to the village once he has slain", ln++, true)
                line(player, "Shaikahan.", ln++, true)
                line(player, "He appears to be having difficulty in the hunt.", ln++, true)
                line(player, "I have increased his agility to match the Shaikahan's.", ln++, true)
                line(player, "I have give him a stronger and Karambwan poisoned spear.", ln++, true)
                line(player, "Tamayu has slain the Shaikahan!", ln++, true)
            }
            ln++
        }

        if (lubufu > LUBUFU_INTRO) {
            line(player, "!!Lubufu:??", ln++, lubufu == LUBUFU_COMPLETE)
            line(player, "Lubufu is a crochety old fisherman just south of", ln++, true)
            line(player, "Brimhaven.", ln++, true)
            line(player, "He appears to have a local monopoly over the sale of", ln++, true)
            line(player, "Karambwan.", ln++, true)
            if (lubufu > LUBUFU_OFFERED_HELP) {
                line(player, "Lubufu has difficulty collecting bait, due to his age. I have", ln++, true)
                line(player, "offered to help collect bait. Lubufu has accepted.", ln++, true)
                line(player, "Apparently the bait is Karambwanji, which shoal in a Holy", ln++, true)
                line(player, "Lake south of Tai Bwo Wannai.", ln++, true)
            } else if (lubufu == LUBUFU_OFFERED_HELP) {
                line(player, "Lubufu has difficulty collecting bait, due to his age. I have", ln++)
                line(player, "offered to help collect bait.", ln++)
            }
            if (lubufu in LUBUFU_FETCH until LUBUFU_GIVEN) line(player, "I need to give Lubufu !!${LUBUFU_GIVEN - lubufu}?? more of 20 !!Karambwanji??.", ln++)
            if (lubufu >= LUBUFU_GIVEN) line(player, "I have given Lubufu 20 Karambwanji.", ln++, true)
            if (lubufu > LUBUFU_OFFERED_APPRENTICE) {
                line(player, "Lubufu has offered to train me as his apprentice.", ln++, true)
                line(player, "I have accepted Lubufu's offer.", ln++, true)
            } else if (lubufu == LUBUFU_OFFERED_APPRENTICE) {
                line(player, "Lubufu has offered to train me as his !!apprentice??.", ln++)
            }
            if (lubufu > LUBUFU_OFFERED_APPRENTICE && tiadeche > TIADECHE_WANTS_KARAMBWAN)
                line(player, "I have betrayed the secret of the Karambwan to Tiadeche!", ln++, true)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Tai Bwo Wannai Trio Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, RAW_KARAMBWAN, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,000 coins", ln++)
        drawReward(player, "Each son has a reward for you in", ln++)
        drawReward(player, "Tai Bwo Wannai: Attack and Strength,", ln++)
        drawReward(player, "Cooking and Fishing XP", ln++)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 3. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.JUNGLE_POTION) &&
        getStatLevel(player, Skills.AGILITY) >= 15 && getStatLevel(player, Skills.COOKING) >= 30 && getStatLevel(player, Skills.FISHING) >= 5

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

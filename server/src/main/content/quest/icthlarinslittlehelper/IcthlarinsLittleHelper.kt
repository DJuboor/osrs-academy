package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.skill.summoning.Pet
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Icthlarin's Little Helper (2005): the Wanderer by her tent west of the Agility Pyramid hypnotises you and sends you
 * into Sophanem to steal a canopic jar. You wake outside the pyramid with the jar and remember the theft in four
 * flashbacks: the pit and the tile door, the jar's guardian, the unholy symbol on the sarcophagus, and Icthlarin
 * breaking the spell. Between them you undo it: the Sphinx's riddle, the High Priest, the jar put back, the embalmer
 * and the carpenter, the Possessed Priest.
 *
 * Built by the content README's method for a quest with no 2004 script: steps, stage numbers and option labels are the OSRS
 * quest helper's (the stage is the cache's own varbit 418, complete at 26); ids and tiles are this world's cache and
 * map; the walkthrough is the 2009 wiki snapshot's. Dialogue is written from those, not copied from the game.
 */
@Initializable
class IcthlarinsLittleHelper : Quest(Quests.ICTHLARINS_LITTLE_HELPER, 78, 77, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 445
        /** The stage itself while in progress, 26 when complete. The ceremony's priests and Icthlarin are drawn from it. */
        const val VARBIT = 418
        const val VARBIT_COMPLETE = 26
        /** 1 gives the rock north-east of the Wanderer's tent its Enter option. */
        const val VB_ROCK = 395
        /** Which jar is yours: 1 Het, 2 Scabaras, 3 Apmeken, 4 Crondis. */
        const val VB_JAR = 397
        /** 1 hides a jar from the floor of the west chamber, in the order of [JARS]. */
        val VB_JAR_TAKEN = intArrayOf(404, 406, 407, 405)
        /** 0 shows the High Priest in his temple; 1 while he is at the ceremony in the pyramid. */
        const val VB_PRIEST_AWAY = 408
        /** 0 shows the Wanderer at her tent; 2 and 3 show her in the east chamber. */
        const val VB_WANDERER = 415
        /** The 25 tiles of the door puzzle, row by row from the top left: 0 is the gold side. */
        const val VB_TILE = 420
        /** 1 shows Klenter's ghost outside the pyramid. */
        const val VB_KLENTER = 449

        const val STARTED = 1            // the Wanderer wants a tinderbox and a full waterskin
        const val HYPNOTISED = 2         // she has them: into the rock
        const val AWOKE = 3              // outside the pyramid in Sophanem with a canopic jar: touch the door
        const val FLASHBACK_1 = 4        // inside: the pit, then the west door's tiles
        const val SEE_SPHINX = 5
        const val SEE_PRIEST = 6         // Sphinx's token in hand
        const val RETURN_JAR = 7         // the High Priest: put the remains back, with a cat
        const val FLASHBACK_2 = 8        // over the pit: take your jar from the west chamber
        const val GUARDIAN = 9           // the jar's guardian has appeared
        const val GUARDIAN_DEAD = 11     // take the jar and jump back over the pit
        const val FLASHBACK_2_OVER = 12  // put the jar back: the west door's tiles again
        const val DOOR_OPEN = 13         // drop the jar where it stood
        const val JAR_RETURNED = 14      // tell the High Priest
        const val PREPARE = 15           // the embalmer's three things and the carpenter's willow
        const val HAVE_SYMBOL = 16       // holy symbol in hand: to the east chamber
        const val FLASHBACK_3 = 17       // an unholy symbol: use it on a sarcophagus
        const val DEFILED = 18           // leave the chamber
        const val FLASHBACK_3_OVER = 19  // back over the pit and into the east chamber
        const val POSSESSED = 20         // the Possessed Priest
        const val PRIEST_DEAD = 22       // talk to the High Priest in the chamber
        const val LEAVE_CHAMBER = 23
        const val FLASHBACK_4 = 24       // Icthlarin waits by the ladder
        const val FREED = 25             // the High Priest in his temple
        const val COMPLETE = 100

        const val ATTR_JAR_HELD = "/save:icthlarin:jar-held"       // the jar is off the floor in the second flashback
        const val ATTR_TOKEN_GIVEN = "/save:icthlarin:token"
        const val ATTR_MET_EMBALMER = "/save:icthlarin:embalmer"
        const val ATTR_LINEN = "/save:icthlarin:linen"
        const val ATTR_SALT = "/save:icthlarin:salt"
        const val ATTR_SAP = "/save:icthlarin:sap"
        const val ATTR_MET_CARPENTER = "/save:icthlarin:carpenter"
        const val ATTR_LOGS = "/save:icthlarin:logs"
        const val ATTR_PUZZLE = "/save:icthlarin:tiles"            // the door's tiles as a bit mask, bit i set = dark
        const val ATTR_SUNTRAP = "/save:icthlarin:suntrap"          // salt water is drying in the centre piece
        const val ATTR_SOLUTION = "/save:icthlarin:tiles-answer"   // the tiles still to turn, as a bit mask
        const val ATTR_SOLUTION_START = "/save:icthlarin:tiles-start" // the same when the door was first looked at, for its reset
        const val ATTR_ANSWER = "/save:icthlarin:answer"           // the tiles still to turn in words, for the quick guide
        const val ATTR_SPHINX_CAT = "/save:icthlarin:sphinx-cat"   // the pet item the Sphinx is keeping after a wrong answer
        const val ATTR_CAT_SCENE = "/save:icthlarin:cat-scene"     // the cat has told its story

        const val CATSPEAK_AMULET = 4677
        /** Het's (liver), Scabaras's (stomach), Apmeken's (intestines) and Crondis's (lungs), as VB_JAR counts them. */
        val JARS = intArrayOf(4678, 4680, 4679, 4681)
        const val HOLY_SYMBOL = 4682
        const val UNHOLY_SYMBOL = 4683
        const val LINEN = 4684
        const val BUCKET_OF_SAP = 4687
        const val PILE_OF_SALT = 4689
        const val SPHINX_TOKEN = 4691
        const val SALT_WATER = 4693
        const val BAG_OF_SALT = 4161
        const val TINDERBOX = 590
        const val WATERSKIN_4 = 1823
        const val BUCKET = 1925
        const val WILLOW_LOGS = 1519
        const val COINS = 995

        fun stage(player: Player) = getQuestStage(player, Quests.ICTHLARINS_LITTLE_HELPER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.ICTHLARINS_LITTLE_HELPER, stage) }
        fun underway(player: Player) = stage(player) in STARTED until COMPLETE

        /** A kitten, cat, overgrown, wily, lazy or hell cat walking behind the player. */
        fun hasCat(player: Player): Boolean {
            val pet = player.familiarManager.familiar as? Pet ?: return false
            val name = pet.name.lowercase()
            return "cat" in name || "kitten" in name
        }

        /** Your jar's item, or 0 before the Wanderer has chosen one. */
        fun jar(player: Player): Int = getVarbit(player, VB_JAR).let { if (it in 1..4) JARS[it - 1] else 0 }
        fun hasJar(player: Player) = jar(player).let { it != 0 && inInventory(player, it) }
        fun embalmerDone(player: Player) =
            getAttribute(player, ATTR_LINEN, false) && getAttribute(player, ATTR_SALT, false) && getAttribute(player, ATTR_SAP, false)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Wanderer?? by her", ln++)
            line(player, "tent, south-east of the bridge over the !!River Elid?? and", ln++)
            line(player, "west of the !!Agility Pyramid??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Gertrude's Cat??", ln++, isQuestComplete(player, Quests.GERTRUDES_CAT))
            line(player, "A !!cat?? of my own to follow me", ln++, hasCat(player))
            line(player, "To be able to defeat a !!level 91?? enemy", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage == STARTED) {
            line(player, "The Wanderer will show me a way into !!Sophanem?? if I", ln++)
            line(player, "bring her a !!tinderbox?? and a !!full waterskin??.", ln++)
        } else {
            line(player, "I gave the Wanderer a tinderbox and a waterskin. The", ln++, true)
            line(player, "next thing I knew I was in Sophanem, hours later.", ln++, true)
            ln++
        }
        if (stage == HYPNOTISED) {
            line(player, "I should enter the !!rock?? north-east of her tent.", ln++)
        }
        if (stage == AWOKE) {
            line(player, "I woke outside the !!pyramid?? in the south of Sophanem with", ln++)
            line(player, "a !!canopic jar?? I cannot put down. Perhaps touching the", ln++)
            line(player, "pyramid's !!door?? will help me remember.", ln++)
        }
        if (stage == FLASHBACK_1) {
            line(player, "I remember going into the pyramid. I should follow the", ln++)
            line(player, "passage to the !!pit??, jump it, and open the !!west door?? by", ln++)
            line(player, "turning all its tiles to their gold side.", ln++)
        }
        if (stage > FLASHBACK_1) {
            line(player, "I remembered breaking into the pyramid's burial chamber.", ln++, true)
            ln++
        }
        if (stage == SEE_SPHINX) {
            line(player, "I should ask the !!Sphinx?? in Sophanem for help. She will", ln++)
            line(player, "only deal with me if my !!cat?? is with me.", ln++)
        }
        if (stage > SEE_SPHINX) {
            line(player, "I answered the Sphinx's riddle and she gave me a token.", ln++, true)
            ln++
        }
        if (stage == SEE_PRIEST) {
            line(player, "I should take the !!Sphinx's token?? to the !!High Priest?? in", ln++)
            line(player, "the temple in the south-west of Sophanem.", ln++)
        }
        if (stage in RETURN_JAR..GUARDIAN_DEAD) {
            line(player, "The High Priest says the jar holds part of !!Klenter??, the", ln++)
            line(player, "last high priest, and must go back to the !!burial chamber??.", ln++)
            when (stage) {
                RETURN_JAR -> {
                    line(player, "I should go into the pyramid with my !!cat?? and cross", ln++)
                    line(player, "the !!pit??.", ln++)
                }
                FLASHBACK_2 -> line(player, "I remember the !!west chamber??: my jar is in it.", ln++)
                GUARDIAN -> line(player, "The jar's !!guardian?? stands in my way.", ln++)
                else -> {
                    line(player, "The guardian is dead. I should take the !!jar?? and", ln++)
                    line(player, "jump back over the !!pit??.", ln++)
                }
            }
        }
        if (stage == FLASHBACK_2_OVER) {
            line(player, "I remembered taking the jar. I should put it back: the", ln++)
            line(player, "!!west door's?? tiles need turning to gold again.", ln++)
        }
        if (stage == DOOR_OPEN) {
            line(player, "The west door is open. I should !!drop the jar?? in the", ln++)
            line(player, "chamber, where it stood.", ln++)
        }
        if (stage > DOOR_OPEN) {
            line(player, "I put the canopic jar back in the burial chamber.", ln++, true)
            ln++
        }
        if (stage == JAR_RETURNED) {
            line(player, "I should tell the !!High Priest??.", ln++)
        }
        if (stage == PREPARE) {
            line(player, "The High Priest wants Klenter's burial finished. I should", ln++)
            line(player, "help the !!Embalmer?? south of the temple, who needs:", ln++)
            line(player, "!!Linen?? (Raetul sells it in the east of the city)", ln++, getAttribute(player, ATTR_LINEN, false))
            line(player, "!!Salt?? (a bag, or dry lake water in the sun trap)", ln++, getAttribute(player, ATTR_SALT, false))
            line(player, "A !!bucket of sap??", ln++, getAttribute(player, ATTR_SAP, false))
            line(player, "and the !!Carpenter?? in the east of the city, who needs:", ln++)
            line(player, "!!Willow logs??", ln++, getAttribute(player, ATTR_LOGS, false))
        }
        if (stage > PREPARE) {
            line(player, "The Embalmer and the Carpenter have what they need,", ln++, true)
            line(player, "and the Carpenter gave me a holy symbol.", ln++, true)
            ln++
        }
        if (stage == HAVE_SYMBOL) {
            line(player, "I should take the !!holy symbol?? and my !!cat?? over the pit", ln++)
            line(player, "to the !!east chamber?? of the pyramid.", ln++)
        }
        if (stage == FLASHBACK_3) {
            line(player, "I remember carrying an !!unholy symbol?? in here. I used it", ln++)
            line(player, "on a !!sarcophagus??...", ln++)
        }
        if (stage == DEFILED) {
            line(player, "I remember what I did. I should !!leave the chamber??.", ln++)
        }
        if (stage == FLASHBACK_3_OVER) {
            line(player, "I should not have done that! I must cross the !!pit?? again", ln++)
            line(player, "and reach the !!east chamber?? before the ceremony.", ln++)
        }
        if (stage in POSSESSED until PRIEST_DEAD) {
            line(player, "The Wanderer is !!Amascut??, the Devourer. She has taken", ln++)
            line(player, "one of the priests: I must defeat the !!Possessed Priest??.", ln++)
        }
        if (stage >= PRIEST_DEAD) {
            line(player, "I defeated the Possessed Priest and saved the ceremony.", ln++, true)
            ln++
        }
        if (stage == PRIEST_DEAD) {
            line(player, "I should talk to the !!High Priest?? in the chamber.", ln++)
        }
        if (stage == LEAVE_CHAMBER) {
            line(player, "I should !!leave the chamber??.", ln++)
        }
        if (stage == FLASHBACK_4) {
            line(player, "One memory is left: someone met me on my way out of", ln++)
            line(player, "the pyramid. I should go to the !!ladder??.", ln++)
        }
        if (stage == FREED) {
            line(player, "Icthlarin broke the Devourer's hold on me. I should see", ln++)
            line(player, "the !!High Priest?? in his temple.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "The High Priest thanked me and gave me a catspeak", ln++, true)
            line(player, "amulet. Sophanem is open to me.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Icthlarin's Little Helper!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, CATSPEAK_AMULET, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "4,500 Thieving XP", ln++)
        drawReward(player, "4,000 Agility XP", ln++)
        drawReward(player, "4,000 Woodcutting XP", ln++)
        drawReward(player, "Catspeak amulet", ln++)
        drawReward(player, "Access to Sophanem", ln++)
        rewardXP(player, Skills.THIEVING, 4500.0)
        rewardXP(player, Skills.AGILITY, 4000.0)
        rewardXP(player, Skills.WOODCUTTING, 4000.0)
        addItemOrDrop(player, CATSPEAK_AMULET)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.GERTRUDES_CAT)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /**
     * What the cache draws from: the stage (the ceremony's High Priest at 19 to 24, its priests to 25, Icthlarin at
     * 24), the rock's Enter option once hypnotised, the High Priest away from his temple during the ceremony, the
     * Wanderer in the east chamber while she shows herself and gone from her tent afterwards, Klenter's ghost while
     * his remains are astray, and your jar missing from the chamber floor while you carry it.
     */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        setVarbit(player, VB_ROCK, if (stage >= HYPNOTISED) 1 else 0, true)
        setVarbit(player, VB_PRIEST_AWAY, if (stage in FLASHBACK_3_OVER..FLASHBACK_4) 1 else 0, true)
        setVarbit(player, VB_WANDERER, when {
            stage == FLASHBACK_3_OVER || stage == POSSESSED -> 2
            stage > POSSESSED -> 1
            else -> 0
        }, true)
        setVarbit(player, VB_KLENTER, if (stage in AWOKE until JAR_RETURNED) 1 else 0, true)
        val mine = getVarbit(player, VB_JAR)
        val carried = stage in AWOKE..DOOR_OPEN && (stage !in FLASHBACK_2..GUARDIAN_DEAD || getAttribute(player, ATTR_JAR_HELD, false))
        for (i in VB_JAR_TAKEN.indices) setVarbit(player, VB_JAR_TAKEN[i], if (carried && mine == i + 1) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

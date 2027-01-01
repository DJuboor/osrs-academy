package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.quest.ratcatchers.Ratcatchers
import content.skill.summoning.Pets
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
 * The stage is the cache's own varbit 418 (complete at 26). Every conversation is the wikis' transcripts word for word
 * ([IcthlarinTalk]); ids, animations, sounds and tiles are this world's cache, where all of the quest's own still are;
 * what happens when is the live Old School game's, by its wiki, its quest helper and recordings of it.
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
        /** 0 shows the High Priest in his temple; 1 from when the holy symbol is made until the ceremony is over. */
        const val VB_PRIEST_AWAY = 408
        /** 0 shows the Wanderer at her tent (2 and 3 would show her in the east chamber: the scene brings its own). */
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
        const val ATTR_LOST_CAT = "/save:icthlarin:lost-cat"       // a wrong answer cost the player a cat
        const val ATTR_MET_SPHINX = "/save:icthlarin:met-sphinx"
        const val ATTR_BEGGED_SPHINX = "/save:icthlarin:begged-sphinx" // told of the first flashback, riddle not answered yet
        const val ATTR_BEEN_IN = "/save:icthlarin:been-in"         // the cat has opened the door before
        const val ATTR_COINS = "/save:icthlarin:coins"             // the pyramid's chest has been emptied
        const val ATTR_TREASURE = "/save:icthlarin:treasure"       // finds in the sarcophagi so far
        const val ATTR_KLENTER_GONE = "/save:icthlarin:klenter-gone" // Klenter has said his thanks
        const val ATTR_STORY = "/save:icthlarin:story"             // how much of the story the cat has told, 0 to 2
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
        fun catFollows(player: Player): Boolean = Ratcatchers.cat(player) != null
        /** One at the player's heels or in the backpack: either will do for the Sphinx and the pyramid's door. */
        fun hasCat(player: Player): Boolean = catFollows(player) || Ratcatchers.catItem(player) != null
        /** That cat as an NPC, for its head in a conversation. */
        fun catNpc(player: Player): Int = Ratcatchers.cat(player)?.id
            ?: Ratcatchers.catItem(player)?.let { Pets.forId(it)?.getNpcId(it) } ?: 768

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
        // The journal of the live Old School game, as far as it is on record (up to the ceremony's preparations); the
        // rest follows its wording.
        fun part(done: Boolean, vararg text: String) { text.forEach { line(player, it, ln++, done) } }
        part(stage >= AWOKE,
            "I spoke to a !!Wanderer?? in her camp north of the locked down",
            "city of !!Sophanem??, but she didn't take kindly to the presence",
            "of my !!Cat??. In return for me putting it away, she promised to",
            "tell me about a !!Secret Passage?? into the city.")
        if (stage < AWOKE) part(false, "", "She asked me to bring her a full !!Waterskin?? and a !!Tinderbox??.")
        if (stage == AWOKE) {
            part(false,
                "I woke up outside a !!Pyramid?? in the city of !!Sophanem?? with a",
                "strange !!Burial Jar?? in my possession. I have no memory of how",
                "I obtained it or how I got there, but a nearby !!Ghost?? seems",
                "very angry with me. The last thing I remember was speaking to")
            if (getAttribute(player, ATTR_MET_SPHINX, false)) part(false,
                "the !!Wanderer?? outside the city. Along with my !!Cat??, I spoke to",
                "the !!Sphinx??, a strange cat-like creature living in the city. She",
                "suggested I look around for something that could remind me",
                "what happened.")
            else part(false,
                "the !!Wanderer?? outside the city. I need to try and work out what",
                "happened to me.")
        }
        if (stage > AWOKE) part(true,
            "I woke up outside a Pyramid in the city of Sophanem with a",
            "strange Burial Jar in my possession. I had no memory of how I",
            "obtained it or how I got there, but a nearby Ghost seemed",
            "very angry with me. The last thing I remembered was speaking",
            "to the Wanderer outside the city.")
        if (stage == FLASHBACK_1) {
            part(false, "I touched the door to the !!Pyramid??, and I experienced a")
            if (PyramidMemory.inMemory(player)) part(false, "!!Flashback??. Hopefully this can help me work out what", "happened.")
            else part(false, "!!Flashback??. I should touch the door again to try and work out", "what happened.")
        }
        if (stage == SEE_SPHINX) part(false,
            "I touched the door to the !!Pyramid??, and I experienced a",
            "!!Flashback?? of me going inside to steal something. It seems I",
            "was hypnotised to do so, likely by the !!Wanderer??. I should",
            "discuss this with the !!Sphinx??.")
        if (stage > SEE_SPHINX) part(true,
            "I touched the door to the Pyramid, and I experienced a",
            "Flashback of me going inside to steal something. It seems I",
            "was hypnotised to do so, likely by the Wanderer.")
        if (stage == SEE_PRIEST) part(false,
            "Along with my !!Cat??, I spoke to the !!Sphinx??, a strange cat-like",
            "creature living in !!Sophanem??. She told me that the !!Pyramid?? is",
            "the resting place for !!Klenter??, a former !!High Priest of Icthlarin??,",
            "and that it is his ghost which is now angry with me. She also",
            "suggested that the !!Burial Jar?? I woke up with is likely the thing I",
            "stole from within. To put things right, she suggested I speak",
            "with the new !!High Priest of Icthlarin?? in the south west corner",
            "of the city. To get him to talk to me, I'll need to give him a",
            "!!Token?? from the !!Sphinx??.")
        if (stage > SEE_PRIEST) part(true,
            "Along with my Cat, I spoke to the Sphinx, a strange cat-like",
            "creature living in Sophanem. She told me that the Pyramid was",
            "the resting place for Klenter, a former High Priest of Icthlarin,",
            "and that it was his ghost which was angry with me. She also",
            "suggested that the Burial Jar I woke up with was likely the",
            "thing I stole from within.")
        if (stage == RETURN_JAR) part(false,
            "Following advice from the !!Sphinx??, I spoke with the new !!High??",
            "!!Priest of Icthlarin?? in !!Sophanem??. He told me I could put things",
            "right by returning the !!Burial Jar?? I stole to the !!Pyramid??. He also",
            "told me that I'd need my !!Cat?? with me to enter the !!Pyramid?? due",
            "to them being guardians against the !!Devourer??, the !!Menaphite??",
            "!!Goddess of Destruction??.")
        if (stage > RETURN_JAR) part(true,
            "Following advice from the Sphinx, I spoke with the new High",
            "Priest of Icthlarin in Sophanem. He told me I could put things",
            "right by returning the Burial Jar I stole to the Pyramid. He also",
            "told me that I'd need my Cat with me to enter the Pyramid, due",
            "to them being guardians against the Devourer, the Menaphite",
            "Goddess of Destruction.")
        if (stage in FLASHBACK_2..GUARDIAN_DEAD) part(false,
            "When I entered the !!Pyramid??, I experienced another !!Flashback??.",
            "Perhaps this will give me more information on how I stole the",
            "!!Burial Jar??.")
        if (stage in FLASHBACK_2_OVER..DOOR_OPEN) part(false,
            "When I entered the !!Pyramid??, I experienced another !!Flashback??",
            "of me stealing the !!Burial Jar?? from a room within. I need to go",
            "back to that room and drop the !!Burial Jar?? where it belongs.")
        if (stage > DOOR_OPEN) part(true,
            "When I entered the Pyramid, I experienced another Flashback",
            "of me stealing the Burial Jar from a room within. I returned to",
            "that room and put the Burial Jar back.")
        if (stage == JAR_RETURNED) part(false, "I should let the !!High Priest?? know that it's done.")
        if (stage == PREPARE) {
            part(false,
                "I returned to the !!High Priest??, and he asked me to help prepare",
                "for a !!Ceremony?? to reconsecrate the !!Pyramid??. To do so, he",
                "suggested I speak with the !!Embalmer?? and the !!Carpenter?? within",
                "the city.", "")
            when {
                embalmerDone(player) -> part(true, "I gave the Embalmer some Salt, some Tree Sap and some Linen", "for the Ceremony.")
                !getAttribute(player, ATTR_MET_EMBALMER, false) -> part(false, "I need to speak to the !!Embalmer?? and see what he needs.")
                else -> {
                    part(false, "The !!Embalmer?? needs these for the !!Ceremony??:")
                    line(player, "Some !!Salt??", ln++, getAttribute(player, ATTR_SALT, false))
                    line(player, "Some !!Tree Sap??", ln++, getAttribute(player, ATTR_SAP, false))
                    line(player, "Some !!Linen??", ln++, getAttribute(player, ATTR_LINEN, false))
                }
            }
            ln++
            when {
                getAttribute(player, ATTR_LOGS, false) && embalmerDone(player) -> part(false, "The !!Carpenter?? should have finished the !!Holy Symbol??.")
                getAttribute(player, ATTR_LOGS, false) -> part(false, "The !!Carpenter?? is working on a !!Holy Symbol??.")
                getAttribute(player, ATTR_MET_CARPENTER, false) -> part(false, "The !!Carpenter?? needs some !!Willow Logs?? for a !!Holy Symbol??.")
                else -> part(false, "I need to speak to the !!Carpenter?? and see what he needs.")
            }
        }
        if (stage > PREPARE) part(true,
            "I returned to the High Priest, and he asked me to help prepare",
            "for a Ceremony to reconsecrate the Pyramid. I helped the",
            "Embalmer, and the Carpenter made me a Holy Symbol.")
        if (stage == HAVE_SYMBOL) part(false,
            "The !!High Priest?? will be down in the !!Pyramid?? by now. I should",
            "take my !!Cat?? and the !!Holy Symbol?? to him.")
        if (stage in FLASHBACK_3..DEFILED) part(false,
            "On my way to the !!Ceremony??, I experienced another !!Flashback??.",
            "I need to find out what else I did in the !!Pyramid??.")
        if (stage > DEFILED) part(true,
            "On my way to the Ceremony, I experienced another Flashback",
            "of me hiding an Unholy Symbol in the eastern chamber.")
        if (stage == FLASHBACK_3_OVER) part(false,
            "The !!Wanderer?? is going to attack the !!Ceremony??! I need to warn",
            "the !!High Priest?? in the eastern chamber.")
        if (stage in POSSESSED until PRIEST_DEAD) part(false,
            "The !!Wanderer?? is really the !!Devourer??! She has possessed one",
            "of the priests. I must defeat the !!Possessed Priest??.")
        if (stage >= PRIEST_DEAD) part(true,
            "The Wanderer was really the Devourer. She possessed one of",
            "the priests, but I defeated him and the Ceremony was saved.")
        if (stage == PRIEST_DEAD) part(false, "I should speak to the !!High Priest?? in the eastern chamber.")
        if (stage in LEAVE_CHAMBER..FLASHBACK_4) part(false, "The !!High Priest?? asked me to join him back up in the city.")
        if (stage == FREED) part(false,
            "In one last !!Flashback??, !!Icthlarin?? freed me from the !!Devourer??'s",
            "control. I should speak to the !!High Priest?? in !!Sophanem??.")
        if (stage >= COMPLETE) {
            part(true,
                "In one last Flashback, Icthlarin freed me from the Devourer's",
                "control. The High Priest thanked me for all I'd done.")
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
        // nothing of the quest's is any use now
        for (id in JARS + intArrayOf(HOLY_SYMBOL, UNHOLY_SYMBOL, SPHINX_TOKEN)) while (removeItem(player, id)) { /* every copy */ }
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 1. */
    override fun startStage() = STARTED

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.GERTRUDES_CAT)

    /**
     * What the cache draws from: the stage (the ceremony's High Priest at 19 to 24, its priests to 25, Icthlarin at
     * 24), the rock's Enter option once hypnotised, the High Priest away from his temple for the ceremony, the
     * Wanderer gone from her tent once she has shown herself, Klenter's ghost until he has said his thanks, and your
     * jar missing from the chamber floor while you carry it.
     */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        setVarbit(player, VB_ROCK, if (stage >= HYPNOTISED) 1 else 0, true)
        setVarbit(player, VB_PRIEST_AWAY, if (stage in HAVE_SYMBOL..FLASHBACK_4) 1 else 0, true)
        setVarbit(player, VB_WANDERER, if (stage >= FLASHBACK_3_OVER) 1 else 0, true)
        setVarbit(player, VB_KLENTER, if (stage >= AWOKE && !getAttribute(player, ATTR_KLENTER_GONE, false)) 1 else 0, true)
        val mine = getVarbit(player, VB_JAR)
        val carried = stage in AWOKE..DOOR_OPEN && (stage !in FLASHBACK_2..GUARDIAN_DEAD || getAttribute(player, ATTR_JAR_HELD, false))
        for (i in VB_JAR_TAKEN.indices) setVarbit(player, VB_JAR_TAKEN[i], if (carried && mine == i + 1) 1 else 0, true)
    }
}

package content.quest.thegiantdwarf

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * The Giant Dwarf (2005): the Dwarven Boatman's ship breaks the statue of King Alvis on the way into Keldagrim.
 * Commander Veldaban has you replace it: Blasidar the sculptor needs the last king's clothes (Vermundi's spinning
 * machine, from the library's book on costumes), boots (stolen from Dromund, one by hand and one by Telekinetic Grab)
 * and battleaxe (Santiri's, with three sapphires and Thurgo's sharpening) for his model Riki. The Consortium then
 * cannot agree whose head the statue gets, so you work for one of seven mining companies until its director takes you
 * on and you back him at the meeting.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005): steps, option labels and the journal's
 * key lines are the OSRS quest helper's, ids, varbits and tiles are this cache's, requirements, rewards and the task
 * rules are the 2009 wiki's. The statue's heads are matched by model: object 7031's children 7033 to 7039 use models
 * 7087, 7091, 7088, 7090, 7089, 7090, 7089, and the directors' own head models pair up the same way in company order
 * (Green Gemstone and Silver Cog share NPC head 7029 and statue head 7090). Stages are the quest's own varbit values (varbit 571 in varp 482), except that complete
 * is 100 here and 50 in the varbit. The dialogue is written from the walkthrough, not a transcript.
 */
@Initializable
class TheGiantDwarf : Quest(Quests.THE_GIANT_DWARF, 69, 68, 2, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    /** The seven companies that can be joined, numbered as the cache's company varbits number them. */
    enum class Company(val id: Int, val title: String, val secretary: Int, val director: Int) {
        PURPLE_PEWTER(1, "Purple Pewter", 2092, 2100),
        YELLOW_FORTUNE(2, "Yellow Fortune", 2093, 2102),
        BLUE_OPAL(3, "Blue Opal", 2094, 2101),
        GREEN_GEMSTONE(4, "Green Gemstone", 2095, 2103),
        WHITE_CHISEL(5, "White Chisel", 2096, 2104),
        SILVER_COG(6, "Silver Cog", 2097, 2105),
        BROWN_ENGINE(7, "Brown Engine", 2098, 2106);

        companion object {
            fun of(id: Int): Company? = values().firstOrNull { it.id == id }
            fun ofNpc(npc: Int): Company? = values().firstOrNull { it.secretary == npc || it.director == npc }
        }
    }

    companion object {
        const val VARP = 482
        const val VARBIT = 571
        const val VARBIT_COMPLETE = 50
        const val VB_VELDABAN_MET = 572
        const val VB_SCULPTOR_MET = 573
        /** 1 hides the statue's body (objects 7040 and 7042 on the Kelda): the boat has broken it. */
        const val VB_STATUE_GONE = 575
        /** What Riki wears: bit 0 the clothes, bit 1 the boots, bit 2 the axe (NPC 2142 shows 2143 to 2150 by it). */
        const val VB_MODEL = 576
        /** The statue's head (object 7031): 0 King Alvis, 1 to 7 a company's director, 9 no head. */
        const val VB_STATUE_HEAD = 577
        /** The company joined: 1 to 7, 9 none since the boat ride. */
        const val VB_COMPANY = 578
        /** 1 shows the Black Guard berserkers (NPC 2231) who hold you in front of Veldaban. */
        const val VB_GUARDS = 579
        const val VB_PIE_GIVEN = 580
        const val VB_BOOK_GIVEN = 584
        const val NO_COMPANY = 9
        const val MODEL_CLOTHES = 1
        const val MODEL_BOOTS = 2
        const val MODEL_AXE = 4

        const val ARRESTED = 5      // the statue is broken: Commander Veldaban decides what to do with you
        const val SEE_BLASIDAR = 10 // Veldaban: the sculptor in Keldagrim East will rebuild it, with your help
        const val GATHER = 20       // Blasidar: clothes, boots and an axe fit for a king, for Riki
        const val CONSORTIUM = 30   // Riki is dressed: get a company's director to speak for a head
        const val MEETING = 40      // the director will be backed: Veldaban takes you to the meeting
        const val COMPLETE = 100    // varbit 50

        /** Vermundi's clothes: 1 asked her, 2 the librarian said where the book is, 3 she has the book and wants coal and logs, 4 machine loaded, 5 machine running. */
        const val ATTR_CLOTHES = "/save:giantdwarf:clothes"
        /** The boots: 1 Saro said who bought them, 2 Dromund refused. */
        const val ATTR_BOOTS = "/save:giantdwarf:boots"
        /** The axe: 1 Santiri handed it over. */
        const val ATTR_AXE = "/save:giantdwarf:axe"
        /** The company worked for (1 to 7), tasks done for its secretary and director, and the task in hand. */
        const val ATTR_WORK = "/save:giantdwarf:work"
        const val ATTR_SEC_TASKS = "/save:giantdwarf:sec-tasks"
        const val ATTR_DIR_TASKS = "/save:giantdwarf:dir-tasks"
        const val ATTR_DIR_DECLINED = "/save:giantdwarf:dir-declined"
        const val ATTR_TASK_ITEM = "/save:giantdwarf:task-item"
        const val ATTR_TASK_AMOUNT = "/save:giantdwarf:task-amount"
        const val ATTR_TASK_DUE = "/save:giantdwarf:task-due"
        /** Thurgo's one free trip back to Keldagrim. */
        const val ATTR_THURGO_RETURN = "giantdwarf:thurgo-return"

        const val SECRETARY_TASKS = 5
        const val DIRECTOR_TASKS = 2
        /** The 2009 wiki's minitask limit: "approximately 15 minutes". */
        const val TASK_MINUTES = 15

        const val AXE_RUSTY = 5056       // from Santiri
        const val AXE_SHARP = 5057       // sharpened by Thurgo, hilt still bare
        const val AXE_SAPPHIRES = 5058   // three sapphires in the hilt, still blunt
        const val AXE_RESTORED = 5059    // fit for a king
        const val LEFT_BOOT = 5062
        const val RIGHT_BOOT = 5063
        const val BOOTS = 5064
        const val BOOK = 5065
        const val MEETING_NOTES = 5066
        const val CLOTHES = 5067
        const val COAL = 453
        const val IRON_BAR = 2351
        const val SAPPHIRE = 1607
        const val REDBERRY_PIE = 2325
        const val TINDERBOX = 590
        const val COINS = 995
        /** Any log but arctic pine. */
        val LOGS = intArrayOf(1511, 1521, 1519, 6333, 1517, 6332, 1515, 1513)
        val ORES = intArrayOf(434, 436, 438, 440, 442, 453, 444, 447)      // clay, copper, tin, iron, silver, coal, gold, mithril
        val BARS = intArrayOf(2349, 2351, 2355, 2353, 2357, 2359)          // bronze, iron, silver, steel, gold, mithril

        fun stage(player: Player) = getQuestStage(player, Quests.THE_GIANT_DWARF)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.THE_GIANT_DWARF, stage)
            sync(player)
        }
        fun model(player: Player) = getVarbit(player, VB_MODEL)
        fun hasGiven(player: Player, bit: Int) = model(player) and bit != 0
        fun company(player: Player): Company? = Company.of(getVarbit(player, VB_COMPANY))
        fun working(player: Player): Company? = Company.of(getAttribute(player, ATTR_WORK, 0))
        fun meetsSkills(player: Player) = getStatLevel(player, Skills.CRAFTING) >= 12 && getStatLevel(player, Skills.FIREMAKING) >= 16 &&
            getStatLevel(player, Skills.MAGIC) >= 33 && getStatLevel(player, Skills.THIEVING) >= 14

        /** The cache reads the statue's varbits: whole before the quest, broken during it, whole with the director's head after. */
        fun sync(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
            if (stage >= COMPLETE) {
                setVarbit(player, VB_STATUE_GONE, 0, true)
                setVarbit(player, VB_STATUE_HEAD, company(player)?.id ?: 0, true)
            } else if (stage >= ARRESTED && getVarbit(player, VB_STATUE_GONE) == 0) {
                breakStatue(player)
            }
            setVarbit(player, VB_GUARDS, if (stage == ARRESTED) 1 else 0, true)
        }

        /** The boat has hit the statue: its body and head go, and no company has been joined. */
        fun breakStatue(player: Player) {
            setVarbit(player, VB_STATUE_GONE, 1, true)
            setVarbit(player, VB_STATUE_HEAD, NO_COMPANY, true)
            setVarbit(player, VB_COMPANY, NO_COMPANY, true)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Dwarven Boatman??", ln++)
            line(player, "in the !!mines east of Rellekka??, past the dwarven statues.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 12 Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 12)
            line(player, "!!Level 16 Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 16)
            line(player, "!!Level 33 Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 33)
            line(player, "!!Level 14 Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 14)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "The Dwarven Boatman took me to Keldagrim, and crashed his", ln++, true)
        line(player, "ship into the statue of King Alvis on the way in.", ln++, true)
        ln++
        if (stage == ARRESTED) {
            line(player, "I have been arrested by the Black Guard. I should hear what", ln++)
            line(player, "!!Commander Veldaban?? has to say in !!Keldagrim-West??.", ln++)
        }
        if (stage >= SEE_BLASIDAR) {
            line(player, "Commander Veldaban let me go, if I help rebuild the statue.", ln++, true)
            ln++
        }
        if (stage == SEE_BLASIDAR) {
            line(player, "I should speak to !!Blasidar the sculptor?? in !!Keldagrim-East??,", ln++)
            line(player, "south of the kebab shop.", ln++)
        }
        if (stage == GATHER) {
            line(player, "!!Blasidar?? needs his model dressed as the last king was.", ln++)
            ln++
            ln = clothes(player, ln)
            ln++
            ln = boots(player, ln)
            ln++
            ln = axe(player, ln)
            if (model(player) == 7) {
                ln++
                line(player, "Riki is dressed. I should talk to !!Blasidar?? again.", ln++)
            }
        }
        if (stage >= CONSORTIUM) {
            line(player, "I brought Riki, the sculptor's model, clothes, boots and an", ln++, true)
            line(player, "axe fit for a king.", ln++, true)
            ln++
        }
        if (stage == CONSORTIUM) {
            val joined = company(player)
            val work = working(player)
            line(player, "The !!Consortium?? cannot agree whose head the statue gets.", ln++)
            line(player, "I must find a !!director?? to speak for one at their meeting.", ln++)
            ln++
            if (joined != null) {
                line(player, "I have joined the !!${joined.title}??. I should tell its", ln++)
                line(player, "!!director?? that Blasidar has sent me.", ln++)
            } else if (work != null) {
                val sec = getAttribute(player, ATTR_SEC_TASKS, 0)
                val dir = getAttribute(player, ATTR_DIR_TASKS, 0)
                line(player, "I am working for the !!${work.title}??, upstairs in the", ln++)
                line(player, "marketplace palace.", ln++)
                if (sec < SECRETARY_TASKS) line(player, "Tasks done for its !!secretary??: $sec of $SECRETARY_TASKS.", ln++)
                else if (dir < DIRECTOR_TASKS) line(player, "Tasks done for its !!director??: $dir of $DIRECTOR_TASKS.", ln++)
                else line(player, "The !!director?? trusts me. I can ask to join the company.", ln++)
                val item = getAttribute(player, ATTR_TASK_ITEM, 0)
                if (item > 0) line(player, "I am to bring !!${getAttribute(player, ATTR_TASK_AMOUNT, 0)} x ${getItemName(item)}??.", ln++)
            } else {
                line(player, "The companies' !!secretaries??, upstairs in the marketplace", ln++)
                line(player, "palace, have work for those who want to be trusted.", ln++)
            }
        }
        if (stage >= MEETING) {
            line(player, "I joined a mining company and its director will speak at", ln++, true)
            line(player, "the Consortium's meeting, with my support.", ln++, true)
            ln++
        }
        if (stage == MEETING) {
            line(player, "!!Commander Veldaban?? will take me to the meeting.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "The Consortium has agreed, and Keldagrim has its statue", ln++, true)
            line(player, "again.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    private fun clothes(player: Player, start: Int): Int {
        var ln = start
        val step = getAttribute(player, ATTR_CLOTHES, 0)
        when {
            hasGiven(player, MODEL_CLOTHES) -> line(player, "I have given Riki the exquisite clothes.", ln++, true)
            hasAnItem(player, CLOTHES).exists() -> {
                line(player, "I have the !!exquisite clothes?? that the !!sculptor?? needs. Now I", ln++)
                line(player, "should give them to !!Riki??, his model.", ln++)
            }
            step == 0 -> {
                line(player, "For the clothes I could ask !!Vermundi??, at the !!clothes stall?? in", ln++)
                line(player, "the marketplace of Keldagrim-East.", ln++)
            }
            step == 1 -> {
                line(player, "I should speak to the !!librarian?? in Keldagrim-West. He", ln++)
                line(player, "may have a picture of the king's clothes for Vermundi.", ln++)
            }
            step == 2 && !hasAnItem(player, BOOK).exists() -> {
                line(player, "The book is on the top shelf of a bookcase in the", ln++)
                line(player, "!!library?? of Keldagrim-West. I should !!climb?? for it.", ln++)
            }
            step == 2 -> {
                line(player, "I should go back to !!Vermundi??, in the marketplace,", ln++)
                line(player, "with the !!book on dwarven costumes?? that I got from the", ln++)
                line(player, "library.", ln++)
            }
            step == 3 -> {
                line(player, "Vermundi's spinning machine has no fuel.", ln++)
                line(player, "I must get !!coal?? and !!logs??.", ln++)
            }
            step == 4 -> {
                line(player, "I have to start up the dwarven !!spinning machine?? in the", ln++)
                line(player, "marketplace with a !!tinderbox??.", ln++)
            }
            else -> {
                line(player, "I should ask !!Vermundi??, the owner of the !!clothes stall?? in the", ln++)
                line(player, "marketplace, to make the clothes now. She wants 200 coins.", ln++)
            }
        }
        return ln
    }

    private fun boots(player: Player, start: Int): Int {
        var ln = start
        val step = getAttribute(player, ATTR_BOOTS, 0)
        when {
            hasGiven(player, MODEL_BOOTS) -> line(player, "I have given Riki the exquisite boots.", ln++, true)
            hasAnItem(player, BOOTS).exists() -> {
                line(player, "I have the !!exquisite pair of boots?? that the !!sculptor?? needs.", ln++)
                line(player, "I should give them to !!Riki??, his model.", ln++)
            }
            hasAnItem(player, LEFT_BOOT).exists() || hasAnItem(player, RIGHT_BOOT).exists() -> {
                line(player, "I have sneakily stolen one boots from the old dwarf.", ln++, true)
                line(player, "The other is by his !!window??. !!Telekinetic Grab?? from outside", ln++)
                line(player, "might reach it when he is not near.", ln++)
            }
            step == 0 -> {
                line(player, "For the boots I could ask !!Saro??, at the !!armour shop?? in", ln++)
                line(player, "Keldagrim-West.", ln++)
            }
            step == 1 -> {
                line(player, "I should seek out the !!eccentric old dwarf?? in !!Keldagrim-", ln++)
                line(player, "!!West??, north of the bank, who bought the boots from Saro.", ln++)
            }
            else -> {
                line(player, "I must find some way to get the !!pair of boots?? from the", ln++)
                line(player, "!!old dwarf??. He will not sell them, and he watches them.", ln++)
            }
        }
        return ln
    }

    private fun axe(player: Player, start: Int): Int {
        var ln = start
        when {
            hasGiven(player, MODEL_AXE) -> line(player, "I have given Riki the dwarven battleaxe.", ln++, true)
            hasAnItem(player, AXE_RESTORED).exists() -> {
                line(player, "I must give the !!restored battleaxe?? to !!Riki??, the !!sculptor's", ln++)
                line(player, "!!model??.", ln++)
            }
            getAttribute(player, ATTR_AXE, 0) == 0 -> {
                line(player, "For the axe I could ask !!Santiri??, at the !!weapon shop?? in the", ln++)
                line(player, "north-west of Keldagrim-West.", ln++)
            }
            else -> {
                line(player, "Santiri gave me the king's !!battleaxe??, rusty and worn.", ln++)
                line(player, "The hilt needs !!three sapphires??", ln++, hasAnItem(player, AXE_SAPPHIRES).exists())
                line(player, "The blade needs an !!Imcando dwarf?? and an !!iron bar??.", ln++, hasAnItem(player, AXE_SHARP).exists())
                line(player, "!!Thurgo??, south of Port Sarim, is one. He likes !!redberry pie??.", ln++)
            }
        }
        return ln
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Giant Dwarf!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, AXE_RESTORED, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,500 Mining, Smithing and Crafting XP", ln++)
        drawReward(player, "1,500 Magic, Thieving and Firemaking XP", ln++)
        drawReward(player, "Use of Keldagrim's mine carts", ln++)
        rewardXP(player, Skills.MINING, 2500.0)
        rewardXP(player, Skills.SMITHING, 2500.0)
        rewardXP(player, Skills.CRAFTING, 2500.0)
        rewardXP(player, Skills.MAGIC, 1500.0)
        rewardXP(player, Skills.THIEVING, 1500.0)
        rewardXP(player, Skills.FIREMAKING, 1500.0)
        setAttribute(player, "/save:keldagrim-visited", true)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, ARRESTED)
        player.questRepository.syncronizeTab(player)
        sync(player)
    }

    override fun hasRequirements(player: Player) = meetsSkills(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}

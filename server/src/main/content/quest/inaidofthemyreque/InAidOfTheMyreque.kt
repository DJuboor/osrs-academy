package content.quest.inaidofthemyreque

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Post-2009 OSRS additions in the transcript were left out on purpose: the old diary under the bed, the cracked
 *   wall by the mine, and the stairs south of the fountain.
 * - The monk outside Paterdomus belongs to Devious Minds' transcript, not this quest.
 * - The lab's inner "damaged door" has no option in the 530 cache, so it has no line here.
 */

/**
 * In Aid of the Myreque (2005): Veliaf sends you to Burgh de Rott to find the Myreque a new hideout. The townspeople
 * want food before they open the gate; the inn's cellar is cleared of rubble; the general store, the bank and the
 * furnace are repaired; the furnace's smoke brings Gadderanks and his juvinates; Ivan is escorted to Paterdomus;
 * Drezel's library and Ivandis's tomb give the rod of Ivandis, which Veliaf takes in the new hideout.
 *
 * Built by the content README's method with no 2004 script: the steps, option labels and varbits are the OSRS quest helper's,
 * the ids and tiles are this cache's, and the dialogue is the OSRS transcript's word for word
 * (archive/online/osrs/transcripts-quests). A stage here is the quest's own varbit value (1990) divided by five,
 * because the engine reads 100 as complete: 4 is 20, 84 is 420.
 */
@Initializable
class InAidOfTheMyreque : Quest(Quests.IN_AID_OF_THE_MYREQUE, 79, 78, 2, VARP, VARBIT, 0, 20, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 705
        const val VARBIT = 1990
        const val VARBIT_COMPLETE = 430

        const val STARTED = 4            // 20: Veliaf: scout Burgh de Rott
        const val FED_CHEST = 8          // 40: food in the chest, the gate opens
        const val ASKED_HIDEOUT = 12     // 60: a citizen named the inn's cellar
        const val TRAPDOOR_CLEAR = 16    // 80: the rubble over the trapdoor is mined
        const val IN_CELLAR = 20         // 100: down the trapdoor: clear the cellar
        const val CELLAR_CLEAR = 22      // 110: the last rubble is out
        const val FIX_STORE = 24         // 120: Aurel: the roof, then the wall
        const val ROOF_FIXED = 30        // 150
        const val WALL_FIXED = 32        // 160: ask Aurel what now
        const val STOCKING = 33          // 165: the crate
        const val FIX_BANK = 34          // 170: crate handed in: the bank booth
        const val BOOTH_FIXED = 36       // 180: the bank's wall
        const val BANK_WALL_FIXED = 38   // 190: recruit Cornelius
        const val BANKER = 40            // 200: ask a citizen what now
        const val FIX_FURNACE = 41       // 205: the furnace
        const val FURNACE_FIXED = 42     // 210: coal
        const val FURNACE_FUELLED = 44   // 220: light it
        const val TITHE = 46             // 230: Gadderanks is in the general store
        const val FIGHT = 48             // 240: he has set his juvinates on you
        const val GADDERANKS_DEAD = 56   // 280: speak to Veliaf in the store
        const val VELIAF_LEFT = 57       // 285: Veliaf waits in the Hollows
        const val TELL_OTHERS = 58       // 290: tell Polmafi or Radigad it is time to go
        const val ESCORT = 60            // 300: take Ivan to Paterdomus
        const val DELIVERED = 63         // 315: Ivan is at the temple: Drezel
        const val KEY = 70               // 350: Drezel's library key
        const val LIBRARY = 72           // 360: the trapdoor to the library is open
        const val READ = 75              // 375: The Sleeping Seven is read
        const val BOARDS = 76            // 380: the boards are off Ivandis's tomb
        const val MOULD = 78             // 390: a clay mould of the rod
        const val ROD = 80               // 400: a silvthrill rod is cast
        const val ENCHANTED = 82         // 410: and enchanted
        const val BLESSED = 84           // 420: and blessed in the Salve: Veliaf
        const val COMPLETE = 100

        // Varbits of varp 704: what the town looks like to this player
        const val VB_TRAPDOOR_RUBBLE = 1970
        const val VB_TRAPDOOR_OPEN = 1971
        const val VB_RUBBLE_REMOVED = 1972
        const val VB_ROOF = 1974
        const val VB_STORE_WALL = 1975
        const val VB_BOOTH = 1977
        const val VB_BANK_WALL = 1978
        const val VB_CORNELIUS = 1979
        const val VB_FURNACE = 1980
        const val VB_TITHE = 1981        // 1 Gadderanks, his juvinates and Wiskit; 2 Veliaf; 3 nobody
        const val VB_LIBRARY = 1982
        const val VB_BOARDS = 1983
        const val VB_FIRES = 1984

        /** Loads of rubble in the cellar: five buckets of three. */
        const val RUBBLE_LOADS = 15

        fun stage(player: Player) = getQuestStage(player, Quests.IN_AID_OF_THE_MYREQUE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.IN_AID_OF_THE_MYREQUE, stage) }

        fun gateOpen(player: Player) = stage(player) >= FED_CHEST
        fun shopOpen(player: Player) = stage(player) >= FIX_BANK
        /** The Myreque have moved into the cellar once Ivan is at the temple. */
        fun cellarPlane(player: Player) = if (stage(player) >= DELIVERED) 0 else 1
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Veliaf Hurtz?? in the", ln++)
            line(player, "!!Myreque hideout?? under the Hair of the Dog in !!Canifis??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!In Search of the Myreque??", ln++, isQuestComplete(player, Quests.IN_SEARCH_OF_THE_MYREQUE))
            line(player, "!!Level 25 Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 25)
            line(player, "!!Level 15 Mining??", ln++, getStatLevel(player, Skills.MINING) >= 15)
            line(player, "!!Level 7 Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 7)
            line(player, "To be able to defeat !!level 75 vampyre juvinates??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        fun step(done: Int, past: String, vararg now: String) {
            if (stage >= done) line(player, past, ln++, true) else now.forEach { line(player, it, ln++) }
        }
        line(player, "Veliaf asked me to find the Myreque a new hideout in", ln++, true)
        line(player, "Burgh de Rott, south of Mort'ton.", ln++, true)
        if (stage < FED_CHEST) {
            line(player, "The people of !!Burgh de Rott?? keep their gate locked. They", ln++)
            line(player, "are starving: some !!food?? in the !!chest?? outside might help.", ln++)
        } else step(TRAPDOOR_CLEAR, "The townspeople let me in after I left them some food.",
            "I should ask the townspeople about !!'out of the way' places??,", "or look at the !!rubble?? in the !!inn?? with a !!pickaxe??.")
        if (stage in TRAPDOOR_CLEAR until CELLAR_CLEAR) {
            line(player, "I need to clear the !!cellar?? of the inn: mine the !!rubble??, scoop", ln++)
            line(player, "it into !!buckets?? with a !!spade?? and empty them on the !!rubble??", ln++)
            line(player, "!!pile?? outside. (${getVarbit(player, VB_RUBBLE_REMOVED)} of $RUBBLE_LOADS loads removed.)", ln++)
        } else if (stage >= CELLAR_CLEAR) line(player, "I cleared the rubble out of the inn's cellar.", ln++, true)
        if (stage == CELLAR_CLEAR) line(player, "I should offer to help !!fix up the town??. !!Aurel?? may know how.", ln++)
        if (stage in FIX_STORE until FIX_BANK) {
            step(ROOF_FIXED, "I repaired the general store's roof.", "!!Aurel?? wants the !!roof?? of his store repaired: a !!hammer??,", "!!3 planks?? and !!12 nails??. The ladder is on the south wall.")
            if (stage >= ROOF_FIXED) step(WALL_FIXED, "I repaired the general store's wall.", "The store's !!damaged wall?? needs !!3 planks?? and !!12 nails??.")
            if (stage == WALL_FIXED) line(player, "I should ask !!Aurel?? what to do now.", ln++)
            if (stage == STOCKING) {
                line(player, "Aurel gave me a !!crate?? to fill with !!10 bronze axes??,", ln++)
                line(player, "!!10 ${InAidListeners.foodName(player)}?? and !!3 tinderboxes??.", ln++)
            }
        } else if (stage >= FIX_BANK) line(player, "I repaired and stocked Aurel's general store.", ln++, true)
        if (stage in FIX_BANK until BANKER) {
            step(BOOTH_FIXED, "I repaired the bank booth.", "The !!bank booth?? needs a !!hammer??, !!swamp paste??, !!2 planks??", "and !!8 nails??.")
            if (stage >= BOOTH_FIXED) step(BANK_WALL_FIXED, "I repaired the bank's wall.", "The bank's !!damaged wall?? needs !!3 planks?? and !!12 nails??.")
            if (stage == BANK_WALL_FIXED) line(player, "The bank needs a banker. !!Cornelius?? does nothing all day.", ln++)
        } else if (stage >= BANKER) line(player, "I repaired the bank and Cornelius now runs it.", ln++, true)
        if (stage in BANKER until TITHE) {
            if (stage == BANKER) line(player, "I should ask the townspeople !!what to do now??.", ln++)
            if (stage == FIX_FURNACE) line(player, "The !!furnace?? in the south-east needs a !!hammer?? and !!2 steel bars??.", ln++)
            if (stage == FURNACE_FIXED) line(player, "The repaired !!furnace?? needs !!coal??.", ln++)
            if (stage == FURNACE_FUELLED) line(player, "The !!furnace?? needs lighting with a !!tinderbox??.", ln++)
        } else if (stage >= TITHE) line(player, "I repaired and lit the furnace. Its smoke was seen.", ln++, true)
        if (stage in TITHE until GADDERANKS_DEAD) {
            line(player, "!!Gadderanks?? and his !!juvinates?? are taking a blood tithe in", ln++)
            line(player, "the !!general store??. I should find out what is going on, with", ln++)
            line(player, "a !!silver weapon?? in hand.", ln++)
        } else if (stage >= GADDERANKS_DEAD) line(player, "With Veliaf's help I defeated Gadderanks and his juvinates.", ln++, true)
        if (stage == GADDERANKS_DEAD) line(player, "I should speak to !!Veliaf?? in the general store.", ln++)
        if (stage == VELIAF_LEFT) line(player, "!!Veliaf?? wants to meet me in the !!hideout?? in the Hollows.", ln++)
        if (stage == TELL_OTHERS) line(player, "I should tell !!Polmafi?? or !!Radigad?? it is time to leave.", ln++)
        if (stage == ESCORT) {
            line(player, "I must escort !!Ivan Strom?? to !!Paterdomus??. He can wear a steel", ln++)
            line(player, "med helm, chainbody and platelegs, wield a silver sickle", ln++)
            line(player, "and carry food.", ln++)
        } else if (stage >= DELIVERED) line(player, "I escorted Ivan Strom safely to Paterdomus.", ln++, true)
        if (stage in DELIVERED until KEY) line(player, "!!Drezel??, under the temple, may know more about !!Ivandis??.", ln++)
        if (stage == KEY) line(player, "Drezel gave me a !!key?? to a library: there is a !!keyhole?? near him.", ln++)
        if (stage == LIBRARY) line(player, "I should search the !!library?? for a book on the seven warriors.", ln++)
        if (stage >= READ) line(player, "'The Sleeping Seven' says Ivandis lies beneath the Hollows.", ln++, true)
        if (stage == READ) line(player, "!!Boards?? cover a cave near the old hideout: a !!hammer?? will shift them.", ln++)
        if (stage == BOARDS) line(player, "A piece of !!soft clay?? would take a mould of the rod on the !!coffin??.", ln++)
        if (stage == MOULD) {
            line(player, "With the !!rod mould??, a !!silver bar??, a !!mithril bar?? and a", ln++)
            line(player, "!!sapphire?? I can cast a !!silvthrill rod?? at a furnace.", ln++)
        }
        if (stage == ROD) line(player, "The rod needs an enchantment: !!Lvl-1 Enchant??.", ln++)
        if (stage == ENCHANTED) line(player, "The rod must be blessed in the !!Salve??: the !!well?? under Paterdomus, with a !!rope??.", ln++)
        if (stage == BLESSED) line(player, "I should take the !!Rod of Ivandis?? to !!Veliaf?? in the inn's cellar.", ln++)
        if (stage >= COMPLETE) {
            line(player, "I gave the Rod of Ivandis to Veliaf in the new hideout.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        content.minigame.templetrekking.TrekLogin().login(player) // academy: Temple Trekking's people show at once
        setInterfaceText(player, "You have completed In Aid of the Myreque!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, InAidListeners.ROD_OF_IVANDIS, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,000 Attack, Strength, Defence", ln++)
        drawReward(player, "and Crafting XP", ln++)
        drawReward(player, "Burgh de Rott's shop, bank, furnace", ln++)
        drawReward(player, "Temple Trekking; the Rod of Ivandis", ln++)
        rewardXP(player, Skills.ATTACK, 2000.0)
        rewardXP(player, Skills.STRENGTH, 2000.0)
        rewardXP(player, Skills.DEFENCE, 2000.0)
        rewardXP(player, Skills.CRAFTING, 2000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values over five, so it starts at 4. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        (isQuestComplete(player, Quests.IN_SEARCH_OF_THE_MYREQUE) || hasRequirement(player, Quests.IN_SEARCH_OF_THE_MYREQUE, false)) &&
            getStatLevel(player, Skills.CRAFTING) >= 25 && getStatLevel(player, Skills.MINING) >= 15 && getStatLevel(player, Skills.MAGIC) >= 7

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage * 5, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

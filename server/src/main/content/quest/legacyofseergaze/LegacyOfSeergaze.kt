package content.quest.legacyofseergaze

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Legacy of Seergaze (Myreque IV, 22 April 2008). A mercenary at Paterdomus wants a guide to Burgh de Rott and has
 * seen strangers go into the temple: Zamorakian and Saradominist agents plotting against the Guthixian Edicts, whose
 * two bodyguards switch protection prayers. The mercenary turns out to be Ivan Strom. Veliaf sends a crate of
 * provisions to the Meiyerditch Myreque, where Flaygian's research on the haemalchemy book points to an unpredictable
 * silver weapon: a flail. The player repairs a forgotten furnace in northern Meiyerditch, casts a silvthril chain,
 * follows Safalaan through the laboratory's sawn door into the caverns of the blood altar (where Safalaan's strange
 * power drives off two Vyrewatch), finishes the Ivandis flail, kills a Vyrewatch with it, and lays the corpse to rest
 * on a pyre in the columbarium Drezel found below Paterdomus, which yields the key to a blood talisman.
 *
 * Built by the content README's method for a quest with no 2004 script and no OSRS helper: dialogue is the RuneScape wiki's
 * transcript (archive/online/rs), verbatim; steps, items and rewards are the 2009 wiki snapshot's; ids and tiles are
 * this world's (dump.json and the cache). The quest's own varbit (4569, varp 1218 bits 0-9) is 500 when complete, so
 * a stage here is a fifth of it (stage 95 sends 475) and complete is 100. Varp 1218's other bits and varp 1219 are the
 * cache's own switches for the quest's objects and people (dump.loc/dump.npc multivar), driven from [updateVarps].
 */
@Initializable
class LegacyOfSeergaze : Quest(Quests.LEGACY_OF_SEERGAZE, 150, 149, 2, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1218
        const val VARBIT = 4569
        const val VARBIT_COMPLETE = 500

        // The cache's switches (dump.loc / dump.npc multivar), each named by what it draws
        const val VB_MERCENARY = 4570     // npc 1048 shows the Mercenary Adventurer (7664) at 1
        const val VB_BUNK = 4572          // bunk bed 2490: 1 searchable (30491)
        const val VB_POST = 4573          // wooden post 3480: 1 nailed into a ladder (30494)
        const val VB_WALL = 4574          // damaged wall 3489: 0 / 1 jump-onto, 2 destroyed (jump-thru)
        const val VB_FURNACE = 4575       // 3490: 0 debris, 1-3 debris to excavate, 4 empty, 5 coal-filled, 6 lit furnace
        const val VB_COAL = 4576          // coal barrel 30623: 1 empty
        const val VB_STORES = 4577        // hideout barrel, shelf, tool rack: 1 open to the player
        const val VB_LAB_DOOR = 4580      // lab door 7127: 1 sawn through (climb-thru)
        const val VB_INSTRUCTIONS = 4581  // Flaygian's notes on Safalaan's desk (7128)
        const val VB_STAIRWAY = 4582      // basement wall 30621: 1 the columbarium stairway
        const val VB_STORAGE = 4583       // wall storage 30622: 1 emptied
        const val VB_ANDIESS = 4586       // npc 7688 shows Andiess (7674) at 1
        const val VB_KAEL = 4587          // npc 7689 shows Kael (7675) at 1
        const val VB_DREZEL_AWAY = 4593   // npc 1047 shows Drezel (7707) at 0; 1 while he is down in the columbarium

        // Stages (varbit = stage * 5)
        const val STARTED = 5             // the mercenary: warn Drezel
        const val TALKED_DREZEL = 10      // the columbarium is open; check the top of the temple
        const val AMBUSH = 15             // the meeting broke up; two bodyguards attack
        const val FOUGHT = 20             // both bodyguards teleported away: report to Drezel
        const val SEARCH_TABLE = 25       // Drezel: search the room again
        const val EVIDENCE_GIVEN = 30     // glove and page with Drezel: escort the mercenary
        const val ESCORTING = 35          // on the way to Burgh de Rott
        const val ARRIVED = 40            // Ivan revealed: see Veliaf
        const val GOT_CRATE = 45          // take the crate to Meiyerditch
        const val DELIVERED = 50          // Flaygian has his provisions
        const val RESEARCH = 55           // find the least predictable weapon, and a book to back it
        const val FIND_FURNACE = 60       // hammer and nails: the furnace in the north
        const val FURNACE_LIT = 65        // the furnace works: tell Flaygian
        const val MAKE_CHAIN = 70         // silvthril chain and a flail-head
        const val GAVE_PARTS = 75         // chain and sickle with Flaygian: tell Safalaan
        const val EXPEDITION = 80         // meet Safalaan in the laboratory
        const val DOOR_SAWN = 82          // through the door
        const val IN_TUNNELS = 84         // catch up with the Myreque in the tunnels
        const val MET_UP = 86             // search the stones
        const val STONES_SEARCHED = 88    // report to Safalaan
        const val BACK_AT_BASE = 90       // Safalaan has the flail's parts
        const val MAKE_FLAIL = 91         // build the flail
        const val FIELD_TEST = 92         // kill a Vyrewatch with it
        const val REPORT_VELIAF = 94      // brief Veliaf
        const val SEE_DREZEL = 95         // take the corpse to Drezel
        const val CREMATE = 96            // lay it to rest in the columbarium
        const val GOT_KEY = 97            // the ornate key
        const val GOT_TALISMAN = 98       // the blood talisman: Drezel
        const val REPORT_FINAL = 99       // Veliaf
        const val COMPLETE = 100

        // Saved state
        const val ATTR_TALISMAN_SEEN = "/save:seergaze:talisman-seen"
        const val ATTR_GUARDS_DOWN = "/save:seergaze:guards-down"      // bit 0 Fistandantilus, bit 1 Zaromark
        const val ATTR_EVIDENCE = "/save:seergaze:evidence-found"
        const val ATTR_ASKED_FIGHTER = "/save:seergaze:asked-fighter"
        const val ATTR_POST = "/save:seergaze:post-ladder"
        const val ATTR_WALL = "/save:seergaze:wall"
        const val ATTR_FURNACE = "/save:seergaze:furnace"
        const val ATTR_BARS = "/save:seergaze:bars-taken"
        const val ATTR_SICKLE = "/save:seergaze:sickle-taken"
        const val ATTR_SCARED = "/save:seergaze:lab-scare"
        const val ATTR_RUNES = "/save:seergaze:corpse-runes"
        const val ATTR_CREMATIONS = "/save:seergaze:cremations"
        const val ATTR_KILLS = "/save:seergaze:vyre-kills"

        // Items (cache ids, each checked against dump.json)
        const val GLOVE = Items.GLOVE_13148
        const val BOOK_PAGE = Items.BOOK_PAGE_13149
        const val CRATE = Items.CRATE_13150
        const val COMBAT_BOOK = Items.COMBAT_BOOK_13151
        const val CHAIN_MOULD = Items.CHAIN_LINK_MOULD_13153
        const val CHAIN = Items.SILVTHRIL_CHAIN_13154
        const val SICKLE_B = Items.SILVER_SICKLEB_2963
        const val SICKLE_EMERALD = 13155
        const val SICKLE_ENCHANTED = 13156
        const val VYRE_CORPSE = 13157
        const val COLUMBARIUM_KEY = 13158
        const val ORNATE_KEY = 13159
        const val TOME_3 = 13160
        const val TOME_2 = 13161
        const val TOME_1 = 13162
        const val FLAIL_30 = Items.IVANDIS_FLAIL_30_13117
        const val FLAIL_1 = Items.IVANDIS_FLAIL_1_13146
        const val FLAIL_DUST = 13147
        val FLAILS = (FLAIL_30..FLAIL_1).toList().toIntArray()
        val RODS = (Items.ROD_OF_IVANDIS10_7639..Items.ROD_OF_IVANDIS1_7648).toList().toIntArray()

        const val PAGE_ANSWER = 77

        fun stage(player: Player) = getQuestStage(player, Quests.LEGACY_OF_SEERGAZE)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) in 1 until stage) setQuestStage(player, Quests.LEGACY_OF_SEERGAZE, stage)
        }
        fun complete(player: Player) = stage(player) >= COMPLETE
        fun quest(player: Player): LegacyOfSeergaze? = player.questRepository.getQuest(Quests.LEGACY_OF_SEERGAZE) as? LegacyOfSeergaze
        fun sync(player: Player) { quest(player)?.updateVarps(player) }

        fun furnace(player: Player): Int = if (complete(player)) 6 else getAttribute(player, ATTR_FURNACE, 0)
        fun setFurnace(player: Player, state: Int) { setAttribute(player, ATTR_FURNACE, state); sync(player) }
        fun hasFlail(player: Player) = FLAILS.any { inEquipmentOrInventory(player, it) }
        fun has(player: Player, id: Int) = inInventory(player, id)
        fun owns(player: Player, id: Int) = hasAnItem(player, id).exists()
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = stage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to the !!Mercenary Adventurer??", ln++)
            line(player, "at the !!Burgh de Rott Ramble?? start point, east of !!Paterdomus??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!The Darkness of Hallowvale??", ln++, isQuestComplete(player, Quests.DARKNESS_OF_HALLOWVALE))
            for ((skill, level) in REQUIRED_SKILLS) {
                line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            }
            line(player, "and to be able to defeat two !!level 80?? enemies who use", ln++)
            line(player, "protection prayers, and a !!level 110 Vyrewatch??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "A mercenary at Paterdomus wants a guide down to Burgh de Rott,", ln++, true)
        line(player, "but saw some strange people go into the temple.", ln++, true)
        if (at == STARTED) line(player, "I should tell !!Drezel?? in the temple's basement first.", ln++)
        if (at >= TALKED_DREZEL) {
            line(player, "Drezel found a secret columbarium beneath the well antechamber.", ln++, true)
            if (at < FOUGHT) {
                line(player, "I should check out the !!columbarium??, and the !!top floor of the", ln++)
                line(player, "!!temple?? where the strangers went.", ln++)
            }
        }
        if (at == AMBUSH) line(player, "Two !!bodyguards?? are trying to kill me on the top floor!", ln++)
        if (at >= FOUGHT) line(player, "Saradominist and Zamorakian agents were plotting together. Their bodyguards fought me and teleported away.", ln++, true)
        if (at == FOUGHT) line(player, "I should report to !!Drezel??.", ln++)
        if (at == SEARCH_TABLE) {
            line(player, "Drezel wants me to search the room on the !!top floor?? again", ln++)
            line(player, "for anything the agents left behind.", ln++)
        }
        if (at >= EVIDENCE_GIVEN) line(player, "Drezel keeps the glove and torn map I found.", ln++, true)
        if (at in EVIDENCE_GIVEN..ESCORTING) {
            line(player, "I should guide the !!Mercenary Adventurer?? down to", ln++)
            line(player, "!!Burgh de Rott??.", ln++)
        }
        if (at >= ARRIVED) line(player, "The mercenary was Ivan Strom! He tricked me into bringing him to Burgh de Rott.", ln++, true)
        if (at == ARRIVED) line(player, "I should see !!Veliaf?? in the inn's basement.", ln++)
        if (at >= GOT_CRATE) line(player, "Veliaf gave me a crate of provisions for the Meiyerditch Myreque.", ln++, true)
        if (at == GOT_CRATE) {
            line(player, "I should take the !!crate?? to the Myreque base in !!Meiyerditch??", ln++, has(player, CRATE))
            line(player, "and speak to the researcher, !!Flaygian Screwte??.", ln++)
        }
        if (at == DELIVERED) line(player, "I should ask !!Flaygian?? how I can help his research.", ln++)
        if (at == RESEARCH) {
            line(player, "Flaygian needs a weapon that is hard to master. I should ask", ln++)
            line(player, "the Myreque's !!fighters?? and find a !!book?? to back them up.", ln++, getAttribute(player, ATTR_ASKED_FIGHTER, false))
        }
        if (at >= FIND_FURNACE) line(player, "The flail is the weapon. Flaygian wants the old furnace in northern Meiyerditch.", ln++, true)
        if (at == FIND_FURNACE) {
            line(player, "It is two buildings north of the !!laboratory??, by the northern", ln++)
            line(player, "wall. I could nail a !!ladder?? onto a post in the house to its south.", ln++)
        }
        if (at >= FURNACE_LIT) line(player, "I cleared the debris and lit the furnace.", ln++, true)
        if (at == FURNACE_LIT) line(player, "I should tell !!Flaygian??.", ln++)
        if (at == MAKE_CHAIN) {
            line(player, "Flaygian needs a length of !!silvthril chain?? and a !!flail-head??", ln++, owns(player, CHAIN))
            line(player, "made of something that hurts vampyres.", ln++)
        }
        if (at >= GAVE_PARTS) line(player, "I gave Flaygian a silvthril chain and my blessed silver sickle.", ln++, true)
        if (at == GAVE_PARTS) line(player, "I should tell !!Safalaan??.", ln++)
        if (at in EXPEDITION..STONES_SEARCHED) {
            line(player, "Safalaan, Andiess and Kael are exploring the !!laboratory??;", ln++)
            line(player, "I said I would meet them there.", ln++)
            if (at >= DOOR_SAWN) line(player, "I sawed through its door to the tunnels.", ln++, true)
            if (at == IN_TUNNELS) line(player, "I should catch up with them in the !!tunnels??.", ln++)
            if (at == MET_UP) line(player, "I should search the !!strange stones?? at the north of the cavern.", ln++)
            if (at == STONES_SEARCHED) line(player, "I should report back to !!Safalaan??.", ln++)
        }
        if (at >= BACK_AT_BASE) line(player, "Two Vyrewatch attacked us; a strange power of Safalaan's drove them off.", ln++, true)
        if (at in BACK_AT_BASE..MAKE_FLAIL) line(player, "Flaygian left the !!flail?? unfinished. Safalaan wants me to complete it.", ln++)
        if (at >= FIELD_TEST) line(player, "I made the Ivandis flail.", ln++, true)
        if (at == FIELD_TEST) {
            line(player, "I should test it on a !!Vyrewatch?? and bring its remains", ln++)
            line(player, "to !!Safalaan??.", ln++, has(player, VYRE_CORPSE))
        }
        if (at >= REPORT_VELIAF) line(player, "The flail kills Vyrewatch!", ln++, true)
        if (at == REPORT_VELIAF) line(player, "I should brief !!Veliaf?? in Burgh de Rott.", ln++)
        if (at == SEE_DREZEL) line(player, "Veliaf wants me to show a !!Vyrewatch corpse?? to !!Drezel??.", ln++)
        if (at == CREMATE) {
            line(player, "Drezel sensed a tortured soul in the corpse. I should find a way", ln++)
            line(player, "to lay it to rest in the !!columbarium?? (a pyre, and pyre logs).", ln++)
        }
        if (at >= GOT_KEY) line(player, "I cremated the corpse on a funeral pyre and its spirit left a key.", ln++, true)
        if (at == GOT_KEY) line(player, "I should try the !!key?? on the columbarium's recesses.", ln++)
        if (at >= GOT_TALISMAN) line(player, "It opened the wall storage, which held a blood talisman.", ln++, true)
        if (at == GOT_TALISMAN) line(player, "I should talk to !!Drezel??.", ln++)
        if (at == REPORT_FINAL) line(player, "I should report to !!Veliaf?? in Burgh de Rott.", ln++)
        if (at >= COMPLETE) {
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", ln++)
            line(player, "Vyrewatch I kill with the Ivandis flail can be cremated in the", ln++)
            line(player, "columbarium for keys to its recesses.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Legacy of Seergaze!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, FLAIL_30, 240)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "3,000 Magic, 4,000 Crafting XP", ln++)
        drawReward(player, "2,000 Agility, Mining, Slayer XP", ln++)
        drawReward(player, "1,000 Construction XP", ln++)
        drawReward(player, "A Tome of Experience (2nd Ed.)", ln++)
        drawReward(player, "Blood runecrafting; the columbarium", ln++)
        drawReward(player, "and the Meiyerditch furnace", ln++)
        rewardXP(player, Skills.MAGIC, 3000.0)
        rewardXP(player, Skills.AGILITY, 2000.0)
        rewardXP(player, Skills.CRAFTING, 4000.0)
        rewardXP(player, Skills.MINING, 2000.0)
        rewardXP(player, Skills.CONSTRUCTION, 1000.0)
        rewardXP(player, Skills.SLAYER, 2000.0)
        addItemOrDrop(player, TOME_3)
        updateVarps(player)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list reads varbit 4569; the rest of varp 1218 and 1219 redraw the quest's objects and people. */
    override fun updateVarps(player: Player) {
        val at = stage(player)
        val done = at >= COMPLETE
        setVarbit(player, VARBIT, if (done) VARBIT_COMPLETE else at * 5, true)
        setVarbit(player, VB_MERCENARY, if (at < ESCORTING || (at == ESCORTING && !SeergazeScenes.escorting(player))) 1 else 0)
        setVarbit(player, VB_BUNK, if (at == RESEARCH) 1 else 0)
        setVarbit(player, VB_POST, if (done || getAttribute(player, ATTR_POST, false)) 1 else 0)
        setVarbit(player, VB_WALL, if (done) 2 else getAttribute(player, ATTR_WALL, 0))
        setVarbit(player, VB_FURNACE, furnace(player))
        setVarbit(player, VB_COAL, if (furnace(player) >= 5) 1 else 0)
        setVarbit(player, VB_STORES, if (at >= MAKE_CHAIN) 1 else 0)
        setVarbit(player, VB_LAB_DOOR, if (at >= DOOR_SAWN) 1 else 0)
        setVarbit(player, VB_INSTRUCTIONS, if (at in BACK_AT_BASE..MAKE_FLAIL) 1 else 0)
        setVarbit(player, VB_STAIRWAY, if (at >= TALKED_DREZEL) 1 else 0)
        setVarbit(player, VB_STORAGE, if (at >= GOT_TALISMAN) 1 else 0)
        setVarbit(player, VB_ANDIESS, if (at < EXPEDITION) 1 else 0)
        setVarbit(player, VB_KAEL, if (at < EXPEDITION || at >= BACK_AT_BASE) 1 else 0)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

val REQUIRED_SKILLS = listOf(Skills.AGILITY to 29, Skills.CONSTRUCTION to 20, Skills.CRAFTING to 47, Skills.FIREMAKING to 40,
    Skills.MAGIC to 49, Skills.MINING to 35, Skills.SLAYER to 31)

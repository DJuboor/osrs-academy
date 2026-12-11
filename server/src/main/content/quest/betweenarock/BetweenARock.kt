package content.quest.betweenarock

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Between a Rock... (2005): Dondakan the Dwarf has fired cannonballs at one rock in the mines south of Keldagrim for
 * eighteen years. The Dwarven Engineer sends you to Rolad, whose book on the rock has lost three pages in the Dwarven
 * Mine; the book says the rock holds the Arzinian Being of Bordanzan, bound by gold. A gold cannonball goes through the
 * rock, so Dondakan fires you after it: four schematics refit the cannon, a gold helmet gets you in, and the Being's
 * avatar is fought inside with the gold you mine there.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005): steps and option labels are the OSRS
 * quest helper's, ids, varbits, interfaces and tiles are this cache's, requirements, rewards and the mine's rules are
 * the 2009 wiki's. Stages are the quest's own varbit values (varbit 299 in varp 433), except its last two: the varbit's
 * 100 (avatar beaten) is 95 here and its 110 (complete) is 100. The dialogue is written from the walkthrough, not a
 * transcript.
 */
@Initializable
class BetweenARock : Quest(Quests.BETWEEN_A_ROCK, 34, 33, 2, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 433
        const val VARBIT = 299
        const val VARBIT_DEFEATED = 100
        const val VARBIT_COMPLETE = 110
        const val VB_LOOKING_FOR_INFO = 300
        /** Dondakan has been shown a gold bar and wants a cannonball of it. */
        const val VB_GOLD_IDEA = 301
        /** Rolad has been asked for the base schematics, which he drew in the book. */
        const val VB_ROLAD_ASKED = 303
        const val VB_SCHEMATICS_SOLVED = 305
        const val VB_BROTHERS_MET = 306
        const val VB_BROTHERS_TOLD = 307
        const val VB_INSIDE_VISITED = 308
        const val VB_BOATMAN_MET = 312
        /** 1 hides the cannonball that bounces off the rock (object 5963): the gold one went through. */
        const val VB_FIRED_GOLD = 313
        const val VB_MET_ENGINEER = 314

        const val START = 10        // Dondakan wants to know what the rock is: the Dwarven Engineer in Keldagrim
        const val ROLAD = 20        // the engineer: Rolad, at the Dwarven Mine under Ice Mountain, has a book
        const val PAGES = 30        // Rolad: three pages are lost in the mine
        const val BOOK = 40         // Rolad gave the book: read it through
        const val RETURN = 50       // the book is read: tell Dondakan
        const val GOLD = 60         // Dondakan needs something of gold to fire
        const val AFTER_SHOT = 70   // the gold cannonball went through the rock
        const val SCHEMATICS = 80   // Dondakan will fire you in: four schematics and a gold helmet
        const val INSIDE = 90       // the cannon is refitted: into the rock, and the avatar
        const val DEFEATED = 95     // the avatar is beaten (varbit 100): tell Dondakan
        const val COMPLETE = 100    // varbit 110

        const val GOLD_HELMET = 4567
        const val DWARVEN_LORE = 4568
        const val PAGE_1 = 4569
        const val PAGE_2 = 4570
        const val PAGE_3 = 4571
        const val PAGES_TWO = 4572
        const val PAGES_THREE = 4573
        const val BASE_SCHEMATICS = 4574
        const val SCHEMATIC_DONDAKAN = 4575
        const val SCHEMATICS_ENGINEER = 4576
        const val SCHEMATICS_KHORVAK = 4577
        const val SCHEMATIC_ASSEMBLED = 4578
        const val GOLD_CANNONBALL = 4579
        const val GOLD_BAR = 2357
        const val GOLD_ORE = 444
        const val AMMO_MOULD = 4
        const val HAMMER = 2347
        const val DWARVEN_STOUT = 1913
        const val RING_OF_CHAROS_A = 6465
        const val RUNE_PICKAXE = 1275
        val SCHEMATIC_PARTS = intArrayOf(BASE_SCHEMATICS, SCHEMATIC_DONDAKAN, SCHEMATICS_ENGINEER, SCHEMATICS_KHORVAK)
        val PAGE_ITEMS = intArrayOf(PAGE_1, PAGE_2, PAGE_3, PAGES_TWO, PAGES_THREE)

        /** The pages found so far: bit 0 page 1 (a scorpion), bit 1 page 2 (a mine cart), bit 2 page 3 (a rock). */
        const val ATTR_PAGES = "/save:rock:pages"
        /** Gold ore needed in the pack for the avatar to be harmed at all, and for it to come at its weaker size. */
        const val ORE_TO_FIGHT = 5
        const val ORE_FOR_WEAK = 15

        fun stage(player: Player) = getQuestStage(player, Quests.BETWEEN_A_ROCK)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.BETWEEN_A_ROCK, stage)
            sync(player)
        }
        fun meetsSkills(player: Player) = getStatLevel(player, Skills.DEFENCE) >= 30 && getStatLevel(player, Skills.MINING) >= 40 &&
            getStatLevel(player, Skills.SMITHING) >= 50
        fun meetsQuests(player: Player) = isQuestComplete(player, Quests.DWARF_CANNON) && isQuestComplete(player, Quests.FISHING_CONTEST)
        fun solved(player: Player) = getVarbit(player, VB_SCHEMATICS_SOLVED) == 1
        fun charos(player: Player) = inEquipment(player, RING_OF_CHAROS_A)

        /** The cache reads the quest's varbit: the ore boatman (NPC 1845) shows only at 110. */
        fun sync(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, when {
                stage >= COMPLETE -> VARBIT_COMPLETE
                stage >= DEFEATED -> VARBIT_DEFEATED
                else -> stage
            }, true)
            if (stage >= AFTER_SHOT && getVarbit(player, VB_FIRED_GOLD) == 0) setVarbit(player, VB_FIRED_GOLD, 1, true)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Dondakan the Dwarf??", ln++)
            line(player, "in the !!mines south of Keldagrim??, east of Rellekka: through", ln++)
            line(player, "the tunnel between the dwarven statues and over the river.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 30 Defence??", ln++, getStatLevel(player, Skills.DEFENCE) >= 30)
            line(player, "!!Level 40 Mining??", ln++, getStatLevel(player, Skills.MINING) >= 40)
            line(player, "!!Level 50 Smithing??", ln++, getStatLevel(player, Skills.SMITHING) >= 50)
            line(player, "I must have completed !!Dwarf Cannon??", ln++, isQuestComplete(player, Quests.DWARF_CANNON))
            line(player, "and !!Fishing Contest??.", ln++, isQuestComplete(player, Quests.FISHING_CONTEST))
            line(player, "I must be able to defeat a !!level 75 to 125 enemy??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Dondakan the Dwarf has been firing a cannon at a rock in", ln++, true)
        line(player, "the mines south of Keldagrim for eighteen years.", ln++, true)
        ln++
        if (stage == START) {
            line(player, "He wants to know what the rock is made of. The !!Dwarven", ln++)
            line(player, "!!Engineer?? in the west of !!Keldagrim?? may know more.", ln++)
        }
        if (stage == ROLAD) {
            line(player, "The Dwarven Engineer told me that !!Rolad??, a scholar at the", ln++)
            line(player, "entrance to the !!Dwarven Mine?? south of !!Ice Mountain??, has a", ln++)
            line(player, "book about the rock.", ln++)
        }
        if (stage == PAGES) {
            val found = getAttribute(player, ATTR_PAGES, 0)
            line(player, "!!Rolad??'s book has lost three pages in the !!Dwarven Mine??.", ln++)
            line(player, "One was eaten by a !!scorpion??.", ln++, found and 1 != 0)
            line(player, "One was left in a !!mine cart??.", ln++, found and 2 != 0)
            line(player, "One is buried in the !!rocks?? the dwarves mine.", ln++, found and 4 != 0)
            if (found == 7) line(player, "I have all three. I should take them to !!Rolad??.", ln++)
        }
        if (stage >= BOOK) {
            line(player, "I found the three lost pages of Rolad's book of dwarven", ln++, true)
            line(player, "lore, and he let me borrow it.", ln++, true)
            ln++
        }
        if (stage == BOOK) {
            line(player, "I should !!read the book?? to the end.", ln++)
        }
        if (stage == RETURN) {
            line(player, "The book says the rock holds the !!Arzinian Being of", ln++)
            line(player, "!!Bordanzan??, bound there by the power of !!gold??.", ln++)
            line(player, "I should tell !!Dondakan?? what I have read.", ln++)
        }
        if (stage == GOLD) {
            line(player, "Dondakan wants to fire something made of !!gold?? at the rock.", ln++)
            if (getVarbit(player, VB_GOLD_IDEA) == 0) {
                line(player, "I should show him a !!gold bar??.", ln++)
            } else {
                line(player, "I should make a !!cannon ball?? from a !!gold bar?? at a furnace,", ln++)
                line(player, "with an !!ammo mould??, and give it to !!Dondakan??.", ln++)
            }
        }
        if (stage >= AFTER_SHOT) {
            line(player, "A cannon ball of gold went straight through the rock.", ln++, true)
            ln++
        }
        if (stage == AFTER_SHOT) {
            line(player, "I should talk to !!Dondakan?? about what to do next.", ln++)
        }
        if (stage == SCHEMATICS) {
            line(player, "!!Dondakan?? wants to fire me into the rock. His cannon has", ln++)
            line(player, "to be refitted first, and I need a helmet of gold.", ln++)
            ln++
            if (solved(player)) {
                line(player, "I have put the schematics together.", ln++, true)
            } else {
                line(player, "I need four schematics, and to !!assemble?? them:", ln++)
                line(player, "The one !!Dondakan?? gave me.", ln++, hasAnItem(player, SCHEMATIC_DONDAKAN).exists())
                line(player, "The base, on the last page of !!Rolad's book??.", ln++, hasAnItem(player, BASE_SCHEMATICS).exists())
                line(player, "One from the !!Dwarven Engineer?? in Keldagrim.", ln++, hasAnItem(player, SCHEMATICS_ENGINEER).exists())
                line(player, "One from !!Khorvak??, in the bar under White Wolf Mountain.", ln++, hasAnItem(player, SCHEMATICS_KHORVAK).exists())
            }
            line(player, "A !!gold helmet??: three !!gold bars?? on an anvil, with a hammer.", ln++, hasAnItem(player, GOLD_HELMET).exists())
            if (solved(player) && hasAnItem(player, GOLD_HELMET).exists()) line(player, "I should return to !!Dondakan??, wearing the helmet.", ln++)
        }
        if (stage >= INSIDE) {
            line(player, "I assembled the schematics and smithed a gold helmet, and", ln++, true)
            line(player, "Dondakan refitted his cannon to fire me into the rock.", ln++, true)
            ln++
        }
        if (stage == INSIDE) {
            line(player, "Wearing the !!gold helmet??, I should have !!Dondakan?? fire me in.", ln++)
            line(player, "Inside I must mine !!gold ore?? (at least $ORE_TO_FIGHT, better $ORE_FOR_WEAK), pass", ln++)
            line(player, "the first !!wall of flame?? and speak to the second. The", ln++)
            line(player, "helmet grows too heavy to stay longer than eight minutes.", ln++)
        }
        if (stage >= DEFEATED) {
            line(player, "I defeated the avatar of the Arzinian Being of Bordanzan", ln++, true)
            line(player, "inside the rock.", ln++, true)
            ln++
        }
        if (stage == DEFEATED) {
            line(player, "I should tell !!Dondakan??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "Dondakan has his gold mine at last, and I may use it:", ln++, true)
            line(player, "he will fire me in whenever I wear my gold helmet.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Between a Rock...!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, GOLD_HELMET, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "5,000 Defence XP", ln++)
        drawReward(player, "5,000 Mining XP", ln++)
        drawReward(player, "5,000 Smithing XP", ln++)
        drawReward(player, "A rune pickaxe", ln++)
        drawReward(player, "Use of the Arzinian gold mine", ln++)
        rewardXP(player, Skills.DEFENCE, 5000.0)
        rewardXP(player, Skills.MINING, 5000.0)
        rewardXP(player, Skills.SMITHING, 5000.0)
        addItemOrDrop(player, RUNE_PICKAXE)
        sync(player)
    }

    /** Quest.start would set stage 10 as well, but without the cache's varbit. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, START)
        player.questRepository.syncronizeTab(player)
        setVarbit(player, VB_LOOKING_FOR_INFO, 1, true)
        sync(player)
    }

    override fun hasRequirements(player: Player) = meetsSkills(player) && meetsQuests(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}

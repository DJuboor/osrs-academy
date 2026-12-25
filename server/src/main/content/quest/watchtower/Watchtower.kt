package content.quest.watchtower

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Watchtower (2003): the four crystals that power the shield of Yanille's Watchtower have been stolen. Fingernails in
 * the bushes point to the skavids; three ogre chieftains (Og, Grew, Toban) each give a part of a relic that opens
 * Gu'Tanoth; a rock cake, a toll and a riddle lead to the skavid map; the skavids teach their language and the mad
 * one pays with a crystal; cave nightshade gets past the enclave guards, a magic ogre potion dissolves the six
 * shamans and a pickaxe frees the last crystal from the Rock of Dalgroth.
 *
 * Built by the content README's method. Stages, object and item logic and dialogue are the 2004 script
 * (`archive/LostCity/.../quest_itwatchtower` and Yanille's area scripts); the step order and what 2009 changed (the
 * trellis, the four pillars, one varbit per shaman) are the OSRS quest helper's, whose varbit ids are this cache's.
 * The stage numbers are the quest's own config values (varp 212), so journal, guide and code share them. The 2004
 * script's second varp of flags is kept as saved attributes, except what the cache draws from varp 936: the pillars
 * (varbits 3127-3130) and the shamans (3131-3136).
 */
@Initializable
class Watchtower : Quest(Quests.WATCHTOWER, 131, 130, 4, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the stage itself while in progress, 13 when complete, 14 once the spell scroll is read. */
        const val VARP = 212
        const val VARP_COMPLETE = 13
        const val VARP_READ_SCROLL = 14

        const val STARTED = 1              // the wizard wants evidence from around the tower
        const val GIVEN_FINGERNAILS = 2    // skavids: deal with the tribal ogres to get into Gu'Tanoth
        const val MADE_RELIC = 3           // the wizard has assembled the ogre relic
        const val GIVEN_RELIC = 4          // the north-west gate guards have let you into Gu'Tanoth
        const val GIVEN_RIDDLE = 5         // a city guard has set the riddle (a death rune)
        const val SOLVED_RIDDLE = 6        // the city guard gave the skavid map
        const val SKAVID_CRYSTAL = 7       // the mad skavid gave a crystal
        const val FED_NIGHTSHADE = 8       // cave nightshade got you past the enclave guards: the shamans can't be touched
        const val LEARNED_POTION = 9       // the wizard told you the potion
        const val MADE_POTION = 10         // the wizard enchanted the potion
        const val FOUND_ALL_CRYSTALS = 11  // the wizard has seen all four crystals: pillars, then the lever
        const val COMPLETE = 100

        // The chieftains: 0 not spoken to, 1 errand given, 2 errand done (relic part handed over)
        const val ATTR_OG = "/save:watchtower:og"
        const val ATTR_GREW = "/save:watchtower:grew"
        const val ATTR_TOBAN = "/save:watchtower:toban"
        /** Relic parts the wizard is holding. */
        const val ATTR_RELIC_1 = "/save:watchtower:relic1"
        const val ATTR_RELIC_2 = "/save:watchtower:relic2"
        const val ATTR_RELIC_3 = "/save:watchtower:relic3"
        /** The north-west gate guards have asked for a sign of friendship. */
        const val ATTR_GATE = "/save:watchtower:gate"
        /** The guards of the gate to the mad skavid's cave: 0 not spoken to, 1 want a gold bar, 2 paid. */
        const val ATTR_GOLD = "/save:watchtower:gold"
        /** The battlement guards: 0 not spoken to, 1 want a gift from the market, 2 given a rock cake. */
        const val ATTR_CAKE = "/save:watchtower:cake"
        /** The scared skavid has taught the five common words; then one word learned from each of the four skavids. */
        const val ATTR_SKAVID = "/save:watchtower:skavid"
        const val ATTR_IG = "/save:watchtower:ig"
        const val ATTR_AR = "/save:watchtower:ar"
        const val ATTR_CUR = "/save:watchtower:cur"
        const val ATTR_NOD = "/save:watchtower:nod"
        /** Which phrase the mad skavid last said (0-3), until it is answered. */
        const val ATTR_MAD_PHRASE = "watchtower:mad-phrase"
        /** The reward scroll has been read: Watchtower Teleport is learnt. */
        const val ATTR_SCROLL = "/save:watchtower:scroll"

        /** Varp 936: a pillar is 0 empty, 1 holding its crystal, 2 lit; a shaman is 0 standing, 1 dissolved. */
        val SHAMAN_VARBITS = intArrayOf(3131, 3132, 3133, 3134, 3135, 3136)
        val PILLAR_VARBITS = intArrayOf(3127, 3128, 3129, 3130)

        const val CRYSTAL_GREW = Items.CRYSTAL_2380
        const val CRYSTAL_SKAVID = Items.CRYSTAL_2381
        const val CRYSTAL_SHAMAN = Items.CRYSTAL_2382
        const val CRYSTAL_ROCK = Items.CRYSTAL_2383
        val CRYSTALS = intArrayOf(CRYSTAL_GREW, CRYSTAL_SKAVID, CRYSTAL_SHAMAN, CRYSTAL_ROCK)
        /** Jangerberries in water, and jangerberries in a guam potion: the two "Vial"s of the quest. */
        const val JANGER_VIAL = Items.VIAL_2389
        const val GUAM_JANGER_VIAL = Items.VIAL_2390
        const val OGRE_POTION = Items.POTION_2394

        fun stage(player: Player) = getQuestStage(player, Quests.WATCHTOWER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.WATCHTOWER, stage) }
        fun flag(player: Player, attr: String) = getAttribute(player, attr, false)
        fun count(player: Player, attr: String) = getAttribute(player, attr, 0)
        fun shamansKilled(player: Player) = SHAMAN_VARBITS.count { getVarbit(player, it) == 1 }
        fun hasAllCrystals(player: Player) = CRYSTALS.all { inInventory(player, it) }
        fun knowsSkavid(player: Player) = flag(player, ATTR_SKAVID) && flag(player, ATTR_IG) && flag(player, ATTR_AR) && flag(player, ATTR_CUR) && flag(player, ATTR_NOD)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        val og = count(player, ATTR_OG)
        val grew = count(player, ATTR_GREW)
        val toban = count(player, ATTR_TOBAN)
        val cake = count(player, ATTR_CAKE)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!Watchtower wizard??", ln++)
            line(player, "on the top floor of Yanille's !!Watchtower??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 14 Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 14)
            line(player, "!!Level 40 Mining??", ln++, getStatLevel(player, Skills.MINING) >= 40)
            line(player, "!!Level 14 Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 14)
            line(player, "!!Level 15 Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 15)
            line(player, "!!Level 25 Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 25)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I accepted the challenge of finding the lost crystals.", ln++, true)
        if (stage == STARTED) {
            if (inInventory(player, Items.FINGERNAILS_2384)) {
                line(player, "I found some !!fingernails?? as evidence. I should take them to", ln++)
                line(player, "the !!Watchtower wizard?? in the Watchtower.", ln++)
            } else {
                line(player, "I need to !!find evidence?? of what's happened. It has been", ln++)
                line(player, "suggested I try searching the !!bushes?? near the Watchtower.", ln++)
            }
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I found some fingernails as evidence and took them to", ln++, true)
        line(player, "the Watchtower wizard.", ln++, true)
        ln++
        if (stage <= GIVEN_RIDDLE) {
            line(player, "Now I need to !!deal with the tribal ogres??.", ln++)
            line(player, "I should search the area to see if I can find any ogres", ln++)
            line(player, "and try to communicate with the leaders.", ln++)
            if (og == 2) line(player, "I returned Og's stolen gold.", ln++, true)
            else if (og == 1) {
                if (inInventory(player, Items.TOBANS_GOLD_2393)) line(player, "I have Og's !!stolen gold??; I should give it to !!Og?? for a reward.", ln++)
                else line(player, "Og wants me to !!retrieve his stolen gold?? from Toban.", ln++)
            }
            if (grew == 2) line(player, "I knocked out one of Gorad's teeth and gave it to Grew.", ln++, true)
            else if (grew == 1) {
                if (inInventory(player, Items.OGRE_TOOTH_2377)) line(player, "I have !!one of Gorad's teeth??; I should give it to !!Grew??.", ln++)
                else line(player, "Grew wants me to give him !!one of Gorad's teeth??.", ln++)
            }
            if (toban == 2) line(player, "I gave the dragon bones to Toban.", ln++, true)
            else if (toban == 1) {
                if (inInventory(player, Items.DRAGON_BONES_536)) line(player, "I have the !!dragon bones??; I should give them to !!Toban??.", ln++)
                else line(player, "Toban wants the !!bones of an adult dragon??.", ln++)
            }
            if (stage >= MADE_RELIC) line(player, "The Watchtower wizard made the three parts into an ogre relic.", ln++, true)
            if (stage >= GIVEN_RELIC) line(player, "I gave the ogre relic to the north west guard.", ln++, true)
            else if (flag(player, ATTR_GATE)) {
                line(player, "The north west guard wants a !!sign of friendship??.", ln++)
                if (inInventory(player, Items.OGRE_RELIC_2372)) line(player, "I wonder if this !!relic?? will do...", ln++)
            }
            if (cake == 1) {
                line(player, "The north-east guard wants !!a surprise gift??.", ln++)
                if (inInventory(player, Items.ROCK_CAKE_2379)) {
                    line(player, "I have a !!rock cake?? that is very surprising.", ln++)
                    line(player, "I wonder if it will do...", ln++)
                }
            } else if (cake == 2) line(player, "I gave the north-east guard a rock cake.", ln++, true)
            if (stage == GIVEN_RIDDLE) line(player, "Some guards gave me a !!puzzle to solve??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I got into Gu'Tanoth and solved the guard's puzzle.", ln++, true)
        if (stage == SOLVED_RIDDLE) {
            line(player, "I was given !!a map?? by the guard.", ln++)
            if (inInventory(player, Items.SKAVID_MAP_2376)) line(player, "I have it with me now, so I can navigate the skavid caves.", ln++)
            else line(player, "I do not have the map with me, so I cannot navigate the caves.", ln++)
            line(player, "I need to !!search the skavid caves??.", ln++)
            if (flag(player, ATTR_SKAVID)) {
                ln++
                line(player, "I have been taught a few words of the skavid language:", ln++)
                line(player, "ar, nod, gor, ig, cur", ln++)
            }
            if (flag(player, ATTR_IG)) line(player, "!!'Cur bidith' - 'Ig'??", ln++)
            if (flag(player, ATTR_AR)) line(player, "!!'Gor cur' - 'Ar'??", ln++)
            if (flag(player, ATTR_CUR)) line(player, "!!'Bidith tanath' - 'Cur'??", ln++)
            if (flag(player, ATTR_NOD)) line(player, "!!'Tanath gor' - 'Nod'??", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I was given a map by the guard.", ln++, true)
        line(player, "I found my way into the skavid caves.", ln++, true)
        ln++
        if (stage == SKAVID_CRYSTAL) {
            line(player, "The other crystals are in the !!shamans' enclave??. I should", ln++)
            line(player, "speak to the !!Watchtower wizard?? to find out how to get in.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I used some cave nightshade to distract the guard.", ln++, true)
        if (stage == FED_NIGHTSHADE) {
            line(player, "I need to !!defeat the ogre shamans?? and !!find the other crystals??.", ln++)
            line(player, "The shamans are protected by powerful magics! I should", ln++)
            line(player, "speak with the !!Watchtower wizard??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "The shamans are protected by powerful magics. The", ln++, true)
        line(player, "Watchtower wizard told me of a potion.", ln++, true)
        ln++
        if (stage == LEARNED_POTION) {
            if (inInventory(player, OGRE_POTION)) {
                line(player, "I have made the !!ogre potion??. I need to get it enchanted by", ln++)
                line(player, "the !!Watchtower wizard??.", ln++)
            } else {
                line(player, "I need to make the !!potion?? that will defeat the !!ogre shamans??:", ln++)
                line(player, "a !!guam potion??, then !!jangerberries??, then !!ground bat bones??.", ln++)
            }
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I made the ogre potion and the wizard infused it into a", ln++, true)
        line(player, "magic ogre potion.", ln++, true)
        if (stage == MADE_POTION) {
            val kills = shamansKilled(player)
            if (kills < 6) {
                line(player, "Now I need to !!kill ${6 - kills} ogre shaman(s)??.", ln++)
            } else {
                line(player, "I killed all the ogre shamans.", ln++, true)
                if (inInventory(player, CRYSTAL_ROCK)) {
                    line(player, "I have !!mined the sacred rock?? and have taken the last !!crystal??.", ln++)
                    if (hasAllCrystals(player)) line(player, "I need to !!return all the crystals to the Watchtower wizard??.", ln++)
                    else line(player, "I need to !!recover some of the crystals?? and take them to the wizard.", ln++)
                } else {
                    line(player, "Now the !!shamans?? are dead, I should be able to !!mine the", ln++)
                    line(player, "!!Rock of Dalgroth??.", ln++)
                }
            }
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I killed all the ogre shamans and mined the sacred rock.", ln++, true)
        line(player, "I returned all the crystals to the Watchtower wizard.", ln++, true)
        ln++
        if (stage == FOUND_ALL_CRYSTALS) {
            line(player, "I need to put the !!crystals?? on the four !!pillars?? and throw", ln++)
            line(player, "the !!lever?? to !!activate the shield??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I helped the Wizards in Yanille, and rescued the", ln++, true)
        line(player, "lost crystals.", ln++, true)
        line(player, "I defeated the ogres and their minions.", ln++, true)
        line(player, "My task here is done.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        if (!flag(player, ATTR_SCROLL)) {
            ln++
            line(player, "I have been given a !!spell scroll?? as a reward, which I", ln++)
            line(player, "need to read.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have finished the Watchtower Quest.", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.OGRE_RELIC_2372, 260)
        drawReward(player, "4 Quest Points", ln++)
        drawReward(player, "15,250 Magic XP", ln++)
        drawReward(player, "5,000 coins", ln++)
        drawReward(player, "The Watchtower Teleport spell", ln++)
        rewardXP(player, Skills.MAGIC, 15250.0)
        platform.market.CoinFlow.pay(player, "quests", 5000)
        addItemOrDrop(player, Items.SPELL_SCROLL_2396)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) (if (flag(player, ATTR_SCROLL)) VARP_READ_SCROLL else VARP_COMPLETE) else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

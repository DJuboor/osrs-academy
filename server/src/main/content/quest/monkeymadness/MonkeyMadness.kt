package content.quest.monkeymadness

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Monkey Madness (2004): King Narnode's 10th squad never reached Glough's shipyard. Daero's hangar and Waydar's
 * military glider take you to Crash Island, Lumdo's boat to Ape Atoll, where the monkeys jail you. Garkor wants a
 * monkey insider: Zooknock's monkeyspeak amulet and greegree make you one, Awowogei tests you with a captive from the
 * Ardougne zoo, and Garkor's sigil pulls you into Glough's trap, a jungle demon, alongside the whole squad.
 * Follows The Grand Tree and Tree Gnome Village.
 *
 * Stages run in the order the quest is walked; the items Zooknock has been handed, the monkey child's mood and the
 * reinitialisation are saved attributes. Nothing in this cache is varbit-driven, so the scenes (the shipyard, the
 * plotters under the atoll, the sigil's summons) are dialogue sequences with the speakers' chatheads.
 *
 * Sources: the 2009-02 wiki article and the OSRS wiki transcript for the lines.
 */
@Initializable
class MonkeyMadness : Quest(Quests.MONKEY_MADNESS, 88, 87, 3, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: 0 not started, 1-8 in progress, 9 complete (what the quest list colours by). */
        const val VARP = 365
        const val VARP_COMPLETE = 9

        // Chapter 1
        const val STARTED = 10            // Narnode's royal seal: find out if the 10th squad reached the shipyard
        const val SHIPYARD_DONE = 15      // Caranock: blown off course by southerly winds; report to the King
        const val HAVE_ORDERS = 20        // Narnode's orders for Daero
        const val HANGAR = 25             // Daero took you to the hangar; reinitialisation is Glough's code
        const val REINITIALISED = 30      // the code is broken (the panel, or Glough's fee); tell Daero
        const val FLIGHT_CLEARED = 35     // Daero ordered Waydar to fly you south
        const val CRASH_ISLAND = 40       // landed on Crash Island; Lumdo guards the gliders
        const val LUMDO_REFUSED = 45      // Lumdo won't take orders from you; ask Waydar
        // Chapter 2
        const val BOAT = 50               // Waydar outranked Garkor: Lumdo ferries you; the shipyard scene played
        const val MET_GARKOR = 55         // Garkor: see Zooknock about a monkey disguise
        const val MET_ZOOKNOCK = 60       // Zooknock: a monkey amulet and a monkey talisman
        // Chapter 3
        const val GREEGREE = 65           // the greegree is made; Caranock and Waydar met below the atoll
        const val DISGUISE_APPROVED = 70  // Garkor: seek audience with Awowogei as the Karamjan envoy
        const val CHALLENGED = 75         // Awowogei: free a monkey from the Ardougne zoo
        const val TRUSTED = 80            // the captive delivered; Awowogei will consider the alliance
        // Chapter 4
        const val SIGIL = 85              // Garkor narrated the plot and gave the 10th squad sigil
        const val DEMON_DEAD = 90         // the jungle demon fell on the ledge
        const val DISMISSED = 95          // Garkor: report to Narnode; Zooknock sends you out
        const val COMPLETE = 100

        // Saved attributes
        const val ATTR_REINITIALISED = "/save:mm:reinitialised"  // Glough's code broken (the panel or his fee)
        const val ATTR_ZOOK_GOLD = "/save:mm:zook-gold"          // the gold bar handed to Zooknock
        const val ATTR_ZOOK_MOULD = "/save:mm:zook-mould"        // the m'amulet mould handed to Zooknock
        const val ATTR_ZOOK_DENTURES = "/save:mm:zook-dentures"  // the monkey dentures handed to Zooknock
        const val ATTR_ZOOK_TALISMAN = "/save:mm:zook-talisman"  // the monkey talisman handed to Zooknock
        const val ATTR_ZOOK_BONES = "/save:mm:zook-bones"        // the id of the monkey remains handed to Zooknock (0: none)
        const val ATTR_CHILD = "/save:mm:child"                  // the monkey child: see CHILD_* below
        const val ATTR_CAUGHT = "/save:mm:caught"                // times the jail guards put you back
        const val ATTR_TRAINED = "/save:mm:trained"              // Daero's training taken (the experience)
        const val ATTR_FOUGHT = "/save:mm:fought"                // the sigil has summoned you before

        // The monkey child's mood (ATTR_CHILD)
        const val CHILD_STRANGER = 1   // "You look strange to me!"
        const val CHILD_UNCLE = 2      // he took you for his uncle
        const val CHILD_BANANAS = 3    // he wants twenty bananas for Aunty
        const val CHILD_FED = 4        // he has his bananas; the toy comes next
        const val CHILD_TOY_LENT = 5   // the talisman is yours

        const val BANANAS_FOR_CHILD = 5
        const val GLOUGHS_FEE = 200000

        fun stage(player: Player) = getQuestStage(player, Quests.MONKEY_MADNESS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MONKEY_MADNESS, stage) }
        fun started(player: Player) = stage(player) >= STARTED
        fun canStart(player: Player) = hasRequirement(player, QuestReq(QuestRequirements.GRAND_TREE), false) && hasRequirement(player, QuestReq(QuestRequirements.GNOME_VILLAGE), false)
        fun amuletParts(player: Player) = getAttribute(player, ATTR_ZOOK_GOLD, false) && getAttribute(player, ATTR_ZOOK_MOULD, false) && getAttribute(player, ATTR_ZOOK_DENTURES, false)
        fun greegreeParts(player: Player) = getAttribute(player, ATTR_ZOOK_TALISMAN, false) && getAttribute(player, ATTR_ZOOK_BONES, 0) != 0
        fun child(player: Player) = getAttribute(player, ATTR_CHILD, 0)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!King Narnode Shareen??", ln++)
            line(player, "in the !!Grand Tree??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!The Grand Tree??", ln++, hasRequirement(player, QuestReq(QuestRequirements.GRAND_TREE), false))
            line(player, "To have completed !!Tree Gnome Village??", ln++, hasRequirement(player, QuestReq(QuestRequirements.GNOME_VILLAGE), false))
            line(player, "I must be able to defeat a !!level 195 Jungle demon??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "!!Chapter 1??", ln++)
        if (stage >= STARTED) {
            line(player, "King Narnode sent his Royal Guard's !!10th squad?? to", ln++, stage >= SHIPYARD_DONE)
            line(player, "decommission Glough's shipyard in Karamja and has heard", ln++, stage >= SHIPYARD_DONE)
            line(player, "nothing since. I am to visit the shipyard and find out if", ln++, stage >= SHIPYARD_DONE)
            line(player, "they ever reached it. He gave me his !!Royal Seal??.", ln++, stage >= SHIPYARD_DONE)
            ln++
        }
        if (stage >= SHIPYARD_DONE) {
            line(player, "The shipyard's Gnome Liaison Officer, !!Caranock??, says the", ln++, stage >= HAVE_ORDERS)
            line(player, "squad must have been blown south by strong winds. I should", ln++, stage >= HAVE_ORDERS)
            line(player, "report to the !!King??.", ln++, stage >= HAVE_ORDERS)
            ln++
        }
        if (stage >= HAVE_ORDERS) {
            line(player, "Narnode wrote !!orders?? for his new High Tree Guardian,", ln++, stage >= HANGAR)
            line(player, "!!Daero??, who is somewhere on the Grand Tree.", ln++, stage >= HANGAR)
            ln++
        }
        if (stage >= HANGAR) {
            line(player, "Daero blindfolded me and took me to Glough's secret", ln++, stage >= REINITIALISED)
            line(player, "!!military glider hangar??. The gliders can't be deployed", ln++, stage >= REINITIALISED)
            line(player, "until Glough's !!reinitialisation code?? is entered at the", ln++, stage >= REINITIALISED)
            line(player, "red control panel.", ln++, stage >= REINITIALISED)
            ln++
        }
        if (stage >= REINITIALISED) {
            line(player, "The code is broken. I should tell !!Daero??.", ln++, stage >= FLIGHT_CLEARED)
            ln++
        }
        if (stage >= FLIGHT_CLEARED) {
            line(player, "Daero has ordered Flight Commander !!Waydar?? to fly me to", ln++, stage >= CRASH_ISLAND)
            line(player, "the south of Karamja.", ln++, stage >= CRASH_ISLAND)
            ln++
        }
        if (stage >= CRASH_ISLAND) {
            line(player, "We landed on an island strewn with the squad's wrecked", ln++, stage >= BOAT)
            line(player, "gliders. !!Lumdo?? of the 10th squad guards them and has a", ln++, stage >= BOAT)
            line(player, "boat, but he won't take orders from me.", ln++, stage >= BOAT)
            if (stage == LUMDO_REFUSED) line(player, "Perhaps !!Waydar?? can do something.", ln++)
            ln++
        }
        if (stage >= BOAT) {
            line(player, "!!Chapter 2??", ln++)
            line(player, "Waydar outranks Garkor: Lumdo will ferry me to the", ln++, stage >= MET_GARKOR)
            line(player, "!!atoll?? to the west. Its monkeys are not friendly.", ln++, stage >= MET_GARKOR)
            ln++
        }
        if (stage >= MET_GARKOR) {
            line(player, "I found Sergeant !!Garkor?? listening behind Awowogei's", ln++, stage >= MET_ZOOKNOCK)
            line(player, "house. Three of his squad are in the jail. He wants me", ln++, stage >= MET_ZOOKNOCK)
            line(player, "disguised as a monkey: his mage !!Zooknock?? is tunnelling", ln++, stage >= MET_ZOOKNOCK)
            line(player, "somewhere beneath the atoll.", ln++, stage >= MET_ZOOKNOCK)
            ln++
        }
        if (stage >= MET_ZOOKNOCK) {
            line(player, "Zooknock needs a !!gold bar??, a !!monkey amulet mould?? and", ln++, amuletParts(player))
            line(player, "!!something to do with monkey speech?? for an amulet, and", ln++, amuletParts(player))
            line(player, "!!monkey remains?? and a !!magical monkey talisman?? for the", ln++, greegreeParts(player))
            line(player, "transformation.", ln++, greegreeParts(player))
            if (amuletParts(player) && stage < GREEGREE) {
                line(player, "The enchanted bar must be smithed in the mould somewhere", ln++)
                line(player, "of !!religious significance?? to the monkeys, then strung.", ln++)
            }
            ln++
        }
        if (stage >= GREEGREE) {
            line(player, "!!Chapter 3??", ln++)
            line(player, "I have a !!monkey greegree??. Garkor should see the disguise.", ln++, stage >= DISGUISE_APPROVED)
            ln++
        }
        if (stage >= DISGUISE_APPROVED) {
            line(player, "I am to seek audience with !!Awowogei?? as an envoy of the", ln++, stage >= CHALLENGED)
            line(player, "monkeys of Karamja. !!Kruk??, Captain of the Monkey Guard,", ln++, stage >= CHALLENGED)
            line(player, "must let me in.", ln++, stage >= CHALLENGED)
            ln++
        }
        if (stage >= CHALLENGED) {
            line(player, "Awowogei will test me: free one of the captive monkeys", ln++, stage >= TRUSTED)
            line(player, "in !!Ardougne?? and bring it to him.", ln++, stage >= TRUSTED)
            ln++
        }
        if (stage >= TRUSTED) {
            line(player, "Awowogei is impressed and will consider the alliance.", ln++, stage >= SIGIL)
            line(player, "I should tell !!Garkor??.", ln++, stage >= SIGIL)
            ln++
        }
        if (stage >= SIGIL) {
            line(player, "!!Chapter 4??", ln++)
            line(player, "Caranock and Waydar have given Awowogei a spell to summon", ln++, stage >= DEMON_DEAD)
            line(player, "the whole 10th squad into a trap. Garkor gave me a !!sigil??:", ln++, stage >= DEMON_DEAD)
            line(player, "when I wear it, I go with them.", ln++, stage >= DEMON_DEAD)
            ln++
        }
        if (stage >= DEMON_DEAD) {
            line(player, "The trap was a !!jungle demon??. It is dead and the squad is", ln++, stage >= DISMISSED)
            line(player, "whole. I should speak to !!Garkor??.", ln++, stage >= DISMISSED)
            ln++
        }
        if (stage >= DISMISSED) {
            line(player, "I should report to !!King Narnode??.", ln++, stage >= COMPLETE)
            ln++
        }
        if (stage >= COMPLETE) {
            line(player, "!!QUEST COMPLETE!", ln++)
            line(player, "Daero runs the Royal Guard's training programme.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Monkey Madness Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.MONKEY_GREEGREE_4031, 230)
        drawReward(player, "3 Quest Points", ln++)
        drawReward(player, "10,000 coins and 3 diamonds", ln++)
        drawReward(player, "Training from Daero: 35,000 XP in Attack", ln++)
        drawReward(player, "and Defence or Strength and Hitpoints, and", ln++)
        drawReward(player, "20,000 XP in the other two", ln++)
        drawReward(player, "The dragon scimitar, greegrees and Ape Atoll", ln++)
        platform.market.CoinFlow.pay(player, "quests", 10000)
        addItemOrDrop(player, Items.DIAMOND_1601, 3)
    }

    override fun hasRequirements(player: Player) = canStart(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        val value = when { stage == 0 -> 0; stage >= COMPLETE -> VARP_COMPLETE; else -> minOf(8, maxOf(1, stage / 12)) }
        setVarp(player, VARP, value, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

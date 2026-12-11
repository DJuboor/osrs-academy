package content.quest.mourningsendparti

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Mourning's End Part I (2005): Arianwyn of Lletya wants to know what the mourners of West Ardougne are. A mourner
 * killed on the Arandar pass gives the disguise (the top washed with Tegid's soap, the trousers mended by Oronwen) and
 * a letter; the head mourner in the headquarters' basement sets two jobs: re-dye Farmer Brumty's sheep with the
 * gnome's toad launcher, and poison two of West Ardougne's three grain stores with a toxin Elena helps to make.
 *
 * Built by the content README's method for a quest with no 2004 script: steps, option labels and varbit stages are the OSRS
 * quest helper's (its varbits 799 to 809 are this cache's: 799 draws the gnome on his rack, 800 to 803 the four
 * sheep); ids and tiles are from this world's dump; the dialogue is written from the 2009 walkthrough, not verbatim.
 * The stage numbers are the quest's own config values (varp 517).
 */
@Initializable
class MourningsEndPartI : Quest(Quests.MOURNINGS_END_PART_I, 91, 90, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 517
        const val VARP_COMPLETE = 9

        const val STARTED = 1          // Eluned agreed to take you to Lletya
        const val IN_LLETYA = 2        // in Lletya: speak to Arianwyn
        const val GET_DISGUISE = 3     // Arianwyn: kill a mourner on the Arandar pass, wear his gear into the headquarters
        const val INSIDE = 4           // the door guard has seen the letter: the head mourner is in the basement
        const val DYE_SHEEP = 5        // the head mourner's first job (the gnome, the device, the toads, the sheep)
        const val POISON = 6           // his second: a toxin for two of the three grain stores
        const val POISONED = 7         // two stores are poisoned: report to the head mourner
        const val REPORT = 8           // the head mourner has said what they dig for: tell Arianwyn
        const val COMPLETE = 100

        // The quest's own varbits (all on varp 518)
        const val VB_ELUNED = 797      // 1 shows Eluned in Lletya (wrapper NPC 2375)
        const val VB_GNOME = 799       // 0-6 the gnome is on the rack, 7 and up the rack is empty
        const val VB_SHEEP_BLUE = 800
        const val VB_SHEEP_RED = 801
        const val VB_SHEEP_YELLOW = 802
        const val VB_SHEEP_GREEN = 803
        const val VB_ELENA = 804       // 1 she has asked for a rotten apple, 4 she has given the sieve
        const val VB_AMMO = 805        // the toad in the device: 1 red, 2 green, 3 blue, 4 yellow
        val VB_STORES = intArrayOf(806, 807, 808)
        const val VB_DYE_CHAT = 809    // the gnome has explained the ammunition

        const val GNOME_KNOWN = 3      // he has let slip what he fears and what he loves
        const val GNOME_TICKLED = 5    // tickled with the crunchies in sight: he will talk
        const val GNOME_AGREED = 6     // he will mend the device if he is let off the rack
        const val GNOME_FREE = 7       // off the rack
        const val GNOME_FIXED = 9      // the device is mended

        const val GAS_MASK = 1506
        const val BLOODY_TOP = 6064
        const val TOP = 6065
        const val RIPPED_TROUSERS = 6066
        const val TROUSERS = 6067
        const val GLOVES = 6068
        const val BOOTS = 6069
        const val CLOAK = 6070
        const val LETTER = 6071
        const val SOAP = 6072
        const val BROKEN_DEVICE = 6081
        const val FIXED_DEVICE = 6082
        const val TARNISHED_KEY = 6083
        const val ROTTEN_APPLES = 6093     // a barrel of them
        const val APPLE_BARREL = 6094      // mashed
        const val NAPHTHA_APPLE_MIX = 6095
        const val TOXIC_NAPHTHA = 6096
        const val SIEVE = 6097
        const val TOXIC_POWDER = 6098
        const val TELEPORT_CRYSTAL = 6099
        const val BARREL = 3216
        const val BARREL_OF_NAPHTHA = 3221
        const val ROTTEN_APPLE = 1984
        const val TINY_CRYSTAL = 6103
        const val BEAR_FUR = 948
        const val SILK = 950
        const val CRUNCHIES = 2217
        const val PREMADE_CRUNCHIES = 9538
        const val MAGIC_LOGS = 1513
        const val LEATHER = 1741
        const val FEATHER = 314
        const val BUCKET = 1925
        const val BUCKET_OF_WATER = 1929
        const val BELLOWS = 2871

        val GEAR = intArrayOf(GAS_MASK, TOP, TROUSERS, GLOVES, BOOTS, CLOAK)
        val LLETYA: core.game.world.map.Location = core.game.world.map.Location.create(2329, 3172, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.MOURNINGS_END_PART_I)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MOURNINGS_END_PART_I, stage) }

        fun wearingGear(player: Player) = allInEquipment(player, *GEAR)
        /** The six pieces and nothing else: the mourners turn away non-regulation gear. */
        fun wearingOnlyGear(player: Player) = wearingGear(player) && player.equipment.toArray().count { it != null } == GEAR.size

        fun sheepDyed(player: Player) =
            intArrayOf(VB_SHEEP_BLUE, VB_SHEEP_RED, VB_SHEEP_YELLOW, VB_SHEEP_GREEN).count { getVarbit(player, it) == 1 }
        fun storesPoisoned(player: Player) = VB_STORES.count { getVarbit(player, it) == 1 }

        /** Lletya's trees and the teleport crystal answer to the quest from the moment Eluned leads you in. */
        @JvmStatic
        fun lletyaOpen(player: Player) = stage(player) >= IN_LLETYA
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Eluned?? or !!Islwyn??, who", ln++)
            line(player, "wander the woods of !!Isafdar??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Roving Elves??", ln++, isQuestComplete(player, Quests.ROVING_ELVES))
            line(player, "To have completed !!Big Chompy Bird Hunting??", ln++, isQuestComplete(player, Quests.BIG_CHOMPY_BIRD_HUNTING))
            line(player, "To have completed !!Sheep Herder??", ln++, isQuestComplete(player, Quests.SHEEP_HERDER))
            line(player, "Level 60 !!Ranged??", ln++, getStatLevel(player, Skills.RANGE) >= 60)
            line(player, "Level 50 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 50)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Eluned led me through the forest to the hidden elven", ln++, true)
        line(player, "village of Lletya.", ln++, true)
        ln++
        if (stage <= IN_LLETYA) {
            line(player, "I should speak to !!Arianwyn?? in !!Lletya??.", ln++)
        } else {
            line(player, "Arianwyn believes the mourners of West Ardougne are elves", ln++, true)
            line(player, "of the Iorwerth clan. He gave me a teleport crystal.", ln++, true)
            ln++
        }
        if (stage == GET_DISGUISE) {
            line(player, "I need a mourner's outfit. Mourners cross the !!Arandar??", ln++)
            line(player, "pass: I should kill one and take his !!gear?? and !!letter??.", ln++)
            line(player, "!!Bloody mourner top??: wash it with !!Tegid's soap?? (from his", ln++, hasAnItem(player, TOP).exists())
            line(player, "laundry basket in !!Taverley??) and a !!bucket of water??.", ln++, hasAnItem(player, TOP).exists())
            line(player, "!!Ripped mourner trousers??: !!Oronwen?? in Lletya mends them", ln++, hasAnItem(player, TROUSERS).exists())
            line(player, "for a !!bear fur?? and two pieces of !!silk??.", ln++, hasAnItem(player, TROUSERS).exists())
            line(player, "Then I can walk into the !!mourner headquarters?? in the", ln++)
            line(player, "north-east of !!West Ardougne??, wearing the outfit and", ln++)
            line(player, "nothing else, with the letter.", ln++)
        }
        if (stage == INSIDE) {
            line(player, "The guard read my letter and let me in. The !!head mourner??", ln++)
            line(player, "is in the !!basement??, through the trapdoor.", ln++)
        }
        if (stage >= DYE_SHEEP) {
            line(player, "I have joined the mourners in their headquarters.", ln++, true)
            ln++
        }
        if (stage == DYE_SHEEP) {
            val gnome = getVarbit(player, VB_GNOME)
            when {
                gnome < GNOME_TICKLED -> {
                    line(player, "The head mourner wants Farmer Brumty's sheep dyed again.", ln++)
                    line(player, "The !!gnome?? on the rack next door built the dye device and", ln++)
                    line(player, "will not mend it. I have a !!tarnished key?? to his room.", ln++)
                    if (gnome >= GNOME_KNOWN) {
                        line(player, "He hates his feet tickled and loves !!toad crunchies??: a", ln++)
                        line(player, "!!feather?? used on him, with crunchies in my pack, may do it.", ln++)
                    }
                }
                gnome < GNOME_FREE -> {
                    line(player, "The gnome will mend the device if I !!release?? him. He needs", ln++)
                    line(player, "!!magic logs??, soft !!leather?? and the !!toad crunchies??.", ln++)
                }
                gnome < GNOME_FIXED -> {
                    line(player, "The gnome is off the rack. He needs the !!broken device??,", ln++)
                    line(player, "!!magic logs??, soft !!leather?? and the !!toad crunchies??.", ln++)
                }
                else -> {
                    line(player, "The gnome mended the device. It fires dyed toads: a !!dye??", ln++)
                    line(player, "on empty !!ogre bellows??, the bellows on a !!swamp toad?? in the", ln++)
                    line(player, "Feldip Hills, the toad into the device.", ln++)
                    line(player, "Sheep still to dye, north of Ardougne:", ln++)
                    line(player, "!!Red?? sheep", ln++, getVarbit(player, VB_SHEEP_RED) == 1)
                    line(player, "!!Green?? sheep", ln++, getVarbit(player, VB_SHEEP_GREEN) == 1)
                    line(player, "!!Blue?? sheep", ln++, getVarbit(player, VB_SHEEP_BLUE) == 1)
                    line(player, "!!Yellow?? sheep", ln++, getVarbit(player, VB_SHEEP_YELLOW) == 1)
                    if (sheepDyed(player) == 4) line(player, "All four are dyed. I should tell the !!head mourner??.", ln++)
                }
            }
        }
        if (stage >= POISON) {
            line(player, "I dyed the four sheep for the head mourner.", ln++, true)
            ln++
        }
        if (stage == POISON) {
            line(player, "Now he wants the citizens to fall ill: I am to poison two", ln++)
            line(player, "of West Ardougne's three !!grain stores??.", ln++)
            if (getVarbit(player, VB_ELENA) < 4) {
                line(player, "!!Elena?? in East Ardougne may know a harmless toxin. I", ln++)
                line(player, "should take her a !!rotten apple?? from beside the headquarters.", ln++)
            } else {
                line(player, "Elena's recipe: a !!barrel?? of the orchard's !!rotten apples??,", ln++)
                line(player, "mashed in the !!apple barrel?? there; a !!barrel of naphtha?? on", ln++)
                line(player, "the mash; her !!sieve?? on the mix; the !!toxic naphtha?? cooked", ln++)
                line(player, "on a !!range??, never a fire. The !!powder?? goes on the sacks.", ln++)
                line(player, "Stores poisoned: ${storesPoisoned(player)} of 2.", ln++)
            }
        }
        if (stage >= POISONED) {
            line(player, "I poisoned two of West Ardougne's grain stores.", ln++, true)
            ln++
        }
        if (stage == POISONED) {
            line(player, "I should report to the !!head mourner??.", ln++)
        }
        if (stage >= REPORT) {
            line(player, "The head mourner told me the plague is a lie to keep", ln++, true)
            line(player, "people away while they dig beneath the mountains.", ln++, true)
            ln++
        }
        if (stage == REPORT) {
            line(player, "I must tell !!Arianwyn?? in !!Lletya??.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "Arianwyn thanked me and asked me to stay in the mourners'", ln++, true)
            line(player, "trust until he knows more.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Mourning's End Part I!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, TELEPORT_CRYSTAL, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "25,000 Thieving XP", ln++)
        drawReward(player, "25,000 Hitpoints XP", ln++)
        drawReward(player, "Access to the mourner headquarters", ln++)
        drawReward(player, "A teleport crystal and the run of Lletya", ln++)
        rewardXP(player, Skills.THIEVING, 25000.0)
        rewardXP(player, Skills.HITPOINTS, 25000.0)
        if (!hasAnItem(player, arrayOf(6099, 6100, 6101, 6102)).exists()) addItemOrDrop(player, TELEPORT_CRYSTAL)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.ROVING_ELVES) && isQuestComplete(player, Quests.BIG_CHOMPY_BIRD_HUNTING) &&
            isQuestComplete(player, Quests.SHEEP_HERDER) &&
            getStatLevel(player, Skills.RANGE) >= 60 && getStatLevel(player, Skills.THIEVING) >= 50

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
        if (stage >= IN_LLETYA) setVarbit(player, VB_ELUNED, 1, true)
    }

    override fun newInstance(`object`: Any?): Quest {
        FreedGnomeNPC().init()   // by the rack for good; each player sees him only while he is off it (isHidden)
        return this
    }
}

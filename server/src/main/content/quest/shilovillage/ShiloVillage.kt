package content.quest.shilovillage

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Items

/**
 * Shilo Village Quest
 * @author ovenbreado, oftheshire
 */

/*
 * Thank Jigshit for wiping your quests logs at the end.
 * Thankfully, quest log hasn't changed. RS3 = OSRS quest log here.
 * Also thanks to Lost City quest log.
 *
 * youtu.be/D_jR2BZy5_g
 * https://www.youtube.com/watch?v=SDyXy_FHkKw
 * https://www.youtube.com/watch?v=H7UMBN4HcNk
 * https://www.youtube.com/watch?v=D_jR2BZy5_g
 * https://www.youtube.com/watch?v=h_kakjtomiU
 */

@Initializable
class ShiloVillage : Quest(Quests.SHILO_VILLAGE, 114, 113, 2, SHILO_STAGE_VARP, 0, 1, 15) {

    companion object {
        // varp that tracks the quest stages
        const val SHILO_STAGE_VARP = 116

        // varbit for the doors to Rashi's tomb (this is stored in varp 1244. varp 1244 has no other varbits)
        const val RASH_TOMB_DOOR_VB = 4882

        // attributes to track stuff. to my knowledge there are no known varps/varbits to use instead.
        const val ATTR_READ_TATTERED = "/save:quest:zombiequeen-tattered"     // true after you read the tattered scroll
        const val ATTR_READ_CRUMPLED = "/save:quest:zombiequeen-crumpled"     // true after you read the crumpled scroll
        const val ATTR_DECIPHER_PLAQUE = "/save:quest:zombiequeen-plaque"     // true after you use the plaque on Trufitus
        const val ATTR_BURIED_ZAD_CORPSE = "/save:quest:zombiequeen-buried"   // true after you buried the corpse in front of the Tai Bwo statue
        const val ATTR_FOUND_DOLMEN_SHIT = "/save:quest:zombiequeen-dolmen"   // true after you find pommel/crystal/notes in Bervirius' tomb dolmen
        const val ATTR_FOUND_RASHI_TOMB = "/save:quest:zombiequeen-rashitomb" // true after you find Rashiliyia's tomb, but before you unlock with bone key
        const val ATTR_BONES_IN_DOOR = "/save:quest:zombiequeen-bonesindoor"  // int 0-3 for how many times you've boned the door
        const val ATTR_DEFEATED_NAZA = "/save:quest:zombiequeen-defeatednaza" // int 0-3 for defeating naz stage 1, 2, 3

        // quest stages:
        const val SHILO_NOT_STARTED = 0    // before quest started
        const val SHILO_AGREE_HELP = 1     // speak to Mosol Rei and agree to help
        const val SHILO_SHOW_BELT = 2      // showed the wampum belt to Trufitus
        const val SHILO_FOUND_MOUND = 3    // found the mound of earth
        const val SHILO_DUG_MOUND = 4      // used a spade on the mound of earth
        const val SHILO_ILLUMINATED = 5    // after you light up the fissure
        const val SHILO_ROPED = 6          // after you attach a rope
        const val SHILO_ENTER_CAVERN = 7   // after you climb down into the cavern (Ah Za Rhoon)
        const val SHILO_LEAVE_CAVERN = 8   // after you leave the cavern
        const val SHILO_ENTER_BERVI = 9    // after you enter bervirius's tomb
        const val SHILO_UNLOCK_RASHI = 10  // after unlocking Rashiliyia's outside tomb with bone key and entering the tomb
        const val SHILO_ENTER_W_BEADS = 11 // after entering the inner tomb with beads of the dead
        const val SHILO_UNLOCK_TOMB = 12   // after unlocking the innermost tomb bone door
        const val SHILO_DEFEAT_NAZA = 13   // after defeating Nazastarool
        const val SHILO_GET_CORPSE = 14    // after you get Rashiliyia's remains
        const val SHILO_COMPLETE = 100     // after you bury the remains
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var line = 12

        // quest complete
        if (stage >= SHILO_COMPLETE) {
            // http://youtu.be/ZnpNW0dIX8o
            line++
            line(player, "I discovered Shilo Village was being overrun by zombies", line++, true)
            line(player, "from Rashiliyia the 'Queen of the Dead'. To save Shilo", line++, true)
            line(player, "village I need to stop Rashiliyia from completing her evil", line++, true)
            line(player, "plans. I searched the dolmen in Rashiliyia's tomb and I", line++, true)
            line(player, "found Rashiliyia's remains.", line++, true)
            line++
            line(player, "I took the remains to the tomb of her son Bervirius so that", line++, true)
            line(player, "they could be together in the afterlife. This seemed to", line++, true)
            line(player, "break the curse and free Rashiliyia and Shilo Village is no", line++, true)
            line(player, "longer under attack from Zombies.", line++, true)
            line++
            line(player, "I can now get access to all the features of !!Shilo Village??.", line++, false)
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", line)
            return
        }

        // quest not started
        if (stage == SHILO_NOT_STARTED) {
            line(player, "I can start this quest by speaking to !!Mosol Rei?? deep in the", line++, false)
            line(player, "unexplored jungles of !!Southern Karamja??.", line++, false)
            line(player, "To start this quest I need to complete the following:-", line++, false)
            line(player, "!!Jungle Potion??", line++, isQuestComplete(player, Quests.JUNGLE_POTION))
            line(player, "To complete this quest I'll need the following:-", line++, false)
            line(player, "!!Level 20 Crafting??", line++, hasLevelStat(player, Skills.CRAFTING, 20))
            line(player, "!!Level 32 Agility??", line++, hasLevelStat(player, Skills.AGILITY, 32))
            line(player, "I also need to be able to defeat a !!level 86 Monster??.", line++, false)
            return
        }

        // agreed to help, but haven't delivered belt to Truffy
        if (stage == SHILO_AGREE_HELP) {
            line(player, "I spoke to Mosol Rei in South Karamja, and have agreed to", line++, true)
            line(player, "help his village. He gave me a 'Wampum belt'.", line++, true)
            line(player, "!!Shilo Village?? is being overrun by !!Zombies??!", line++, false)
            line(player, "I should take the !!Wampum belt?? to !!Trufitus?? in !!Tai Bwo Wannai??.", line++, false)
            return
        }

        line(player, "I spoke to Mosol Rei in South Karamja, and have agreed to", line++, true)
        line(player, "help his village. He gave me a 'Wampum belt'. I took the", line++, true)
        line(player, "belt to Trufitus in Tai Bwo Wannai.", line++, true)
        line(player, "After speaking to Trufitus I found that there is a legend", line++, true)
        line(player, "about a place called Ah Za Rhoon that may contain the key", line++, true)
        line(player, "to defeating Rashiliyia and the zombies invading Shilo", line++, true)
        line(player, "Village.", line++, true)

        // showed the belt to Trufitus
        if (stage == SHILO_SHOW_BELT) {
            line++
            line(player, "I need to find the location of '!!Ah Za Rhoon??'.", line++, false)
            return
        }

        line(player, "I need to find the location of 'Ah Za Rhoon'.", line++, true)

        // found the mound of earth
        if (stage == SHILO_FOUND_MOUND) {
            line(player, "I've found a !!mound of earth?? in the jungle which seems", line++, false)
            line(player, "curious.", line++, false)
            return
        }

        line(player, "I've found a mound of earth in the jungle which seems", line++, true)
        line(player, "curious. I've used a spade to excavate the mound of earth.", line++, true)

        // used spade on mound of earth, reveals fissure
        if (stage == SHILO_DUG_MOUND) {
            line(player, "After using the spade on the !!mound of earth?? I hit granite", line++, false)
            line(player, "and discovered a dark !!fissure??.", line++, false)
            return
        }

        line(player, "After using the spade on the mound of earth I hit granite", line++, true)
        line(player, "and discovered a dark fissure. I illuminated the fissure", line++, true)
        line(player, "and saw it was a long way down.", line++, true)

        // used torch/candle on fissure
        if (stage == SHILO_ILLUMINATED) {
            line(player, "I need to find the entrance to !!Ah Za Rhoon??, perhaps this", line++, false)
            line(player, "!!fissure?? could be the way in?", line++, false)
            return
        }

        line(player, "I attached a rope to the start of the fissure.", line++, true)

        // attached a rope to the fissure
        if (stage == SHILO_ROPED) {
            line(player, "I need to find !!Ah Za Rhoon??, perhaps this !!rope?? down this", line++, false)
            line(player, "!!fissure?? will give me some clues as to where it is.", line++, false)
            return
        }

        line(player, "I climbed down the rope into some sort of underground", line++, true)
        line(player, "cavern system, I need to identify this place.", line++, true)

        // inside the ruins of Ah Za Rhoon
        if (stage == SHILO_ENTER_CAVERN || stage == SHILO_LEAVE_CAVERN) {
            line(player, "The !!cavern system?? I found might be !!Ah Za Rhoon??, if I could", line++, false)
            line(player, "!!identify?? the !!cavern?? it would help a lot.", line++, false)

            // plaque
            if (getAttribute(player, ATTR_DECIPHER_PLAQUE, false)) {
                line(player, "Trufitus identified the plaque as coming from Ah Za Rhoon.", line++, true)
                line(player, "The plaque also mentioned something about Zadimus.", line++, true)
            } else if (inInventory(player, Items.STONE_PLAQUE_606)) {
                line(player, "I've found a !!plaque?? which might be worth !!researching??.", line++, false)
                line(player, "Perhaps !!Trufitus?? can give me a hand with this?", line++, false)
            }

            // tattered scroll
            if (getAttribute(player, ATTR_READ_TATTERED, false)) {
                line(player, "I've read the tattered scroll, it gives details about", line++, true)
                line(player, "Bervirius who was Rashiliyia's son.", line++, true)
            } else if (inInventory(player, Items.TATTERED_SCROLL_607)) {
                line(player, "I've found a !!tattered scroll?? behind a hidden bookcase this", line++, false)
                line(player, "may help me to uncover some history of !!Rashiliyia??.", line++, false)
            }

            // crumpled scroll
            if (getAttribute(player, ATTR_READ_CRUMPLED, false)) {
                line(player, "I read the crumpled scroll, it said that Rashiliyia attacked", line++, true)
                line(player, "people, it also said something about a ward.", line++, true)
            } else if (inInventory(player, Items.CRUMPLED_SCROLL_608)) {
                line(player, "I've found a !!crumpled scroll?? in a sack, this might help me", line++, false)
                line(player, "to uncover some history of !!Rashiliyia??.", line++, false)
            }

            // zadimus corpse
            if (getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)) {
                line(player, "I buried Zadimus' remains and got a bone shard.", line++, true)
            } else if (inInventory(player, Items.ZADIMUS_CORPSE_610)) {
                line(player, "I've discovered the grisly !!remains?? of some poor soul.", line++, false)
            }
            return
        }

        // in the interim here, you'll read the scrolls, bury the corpse, and talk to Truffy again, which lets you into bervi's tomb

        line(player, "I'm pretty sure that the cavern accessed by the fissure is", line++, true)
        line(player, "the destroyed temple of Ah Za Rhoon. While in Ah Za", line++, true)
        line(player, "Rhoon I found a scroll which gave details of Bervirius and", line++, true)
        line(player, "where he was buried. I found his tomb on Cairn isle.", line++, true)

        // entered the tomb of Bervirius
        if (stage == SHILO_ENTER_BERVI) {
            line(player, "I should check this place out for possible clues about", line++, false)
            line(player, "!!Rashiliyia?? and her final !!resting place??.", line++, false)

            if (getAttribute(player, ATTR_FOUND_DOLMEN_SHIT, false)) {
                line(player, "I searched the dolmen in Bervirius tomb and found a crystal,", line++, true)
                line(player, "some notes and a bone sword pommel. These items may help", line++, true)
                line(player, "me to locate Rashiliyia's Tomb.", line++, true)
            }

            line++
            line(player, "I need to look for !!Rashiliyia's?? final !!resting place?? perhaps", line++, false)
            line(player, "then I can find a way to stop her reign of terror.", line++, false)

            if (getAttribute(player, ATTR_FOUND_RASHI_TOMB, false)) {
                line(player, "I've found a door in the jungle to the North of Ah Za Rhoon", line++, true)
                line(player, "which I cannot get past. The lock is made out of bone!", line++, true)
                line++

                line(player, "If this is !!Rashiliyia's?? final resting place I'll probably", line++, false)
                line(player, "need to find a suitable !!key?? to get in.", line++, false)
            }
            return
        }

        line(player, "I searched the dolmen in Bervirius tomb and found a crystal,", line++, true)
        line(player, "some notes and a bone sword pommel. These items may help", line++, true)
        line(player, "me to locate Rashiliyia's Tomb.", line++, true)

        line(player, "I've found a door in the jungle to the North of Ah Za", line++, true)
        line(player, "Rhoon which I cannot get past. The lock is made out of", line++, true)
        line(player, "bone! I made a bone key from the bone shard that Zadimus", line++, true)
        line(player, "gave me and I managed to get past the door.", line++, true)

        // unlocked Rashiliyia's outside tomb door and entered the tomb
        if (stage == SHILO_UNLOCK_RASHI) {
            line(player, "If this is !!Rashiliyia's?? final resting place I'd better search", line++, false)
            line(player, "it thoroughly and see if I can find her !!remains??.", line++, false)
            if (inInventory(player, Items.BEADS_OF_THE_DEAD_616)) {
                line(player, "I've made a !!necklace?? which I've named '!!Beads of the dead??',", line++, false)
                line(player, "hopefully these will protect me from !!Rashiliyia??.", line++, false)
            }
            return
        }

        line(player, "I've made a necklace which I've named 'Beads of the dead',", line++, true)
        line(player, "hopefully these will protect me from Rashiliyia.", line++, true)

        // entered the tomb with beads of the dead
        if (stage == SHILO_ENTER_W_BEADS) {
            val bones = getAttribute(player, ATTR_BONES_IN_DOOR, 0)
            if (bones > 0) {
                line(player, "I've found a door with skeletal carvings in it, in some places", line++, true)
                line(player, "the door has recesses where bones should be.", line++, true)
                if (bones == 1) {
                    line(player, "I've placed one !!bone?? in one of the !!recesses??.", line++, false)
                    line(player, "There are !!two recesses?? left.", line++, false)
                } else {
                    line(player, "I've placed two !!bones?? in the door !!recesses??.", line++, false)
                    line(player, "There is !!one recess?? left.", line++, false)
                }
            }
            line++
            line(player, "If this is !!Rashiliyia's?? final resting place I'd better search", line++, false)
            line(player, "it thoroughly and see if I can find her !!remains??.", line++, false)
            return
        }

        line(player, "I found a door with skeletal carvings, some places in the", line++, true)
        line(player, "door had recesses. I've placed three bones in each of the", line++, true)
        line(player, "recesses this seemed to unlock the door.", line++, true)

        // bone door unlocked
        if (stage == SHILO_UNLOCK_TOMB || stage == SHILO_DEFEAT_NAZA) {
            val nazStage = getAttribute(player, ATTR_DEFEATED_NAZA, 0)
            if (nazStage == 1) {
                line++
                line(player, "When I investigated the Dolmen in Rashiliyia's Tomb room a", line++, true)
                line(player, "Zombie Nazastarool attacked me. I managed to slay the", line++, true)
                line(player, "Nazastarool.", line++, true)
            }
            if (nazStage == 2) {
                line(player, "When I investigated the Dolmen in Rashiliyia's Tomb room a", line++, true)
                line(player, "Zombie Nazastarool attacked me which I slayed. A skeletal", line++, true)
                line(player, "Nazastarool appeared after this but I managed to slay this", line++, true)
                line(player, "guardian too.", line++, true)
            }
            if (nazStage == 3) {
                line(player, "When I investigated the Dolmen in Rashiliyia's Tomb room a", line++, true)
                line(player, "Zombie Nazastarool attacked me which I slayed. A skeletal", line++, true)
                line(player, "Nazastarool appeared after this but I managed to slay this", line++, true)
                line(player, "guardian too. The third and final guardian was a ghostly", line++, true)
                line(player, "Nazastarool and after an epic battle, I defeated it.", line++, true)
            }
            line(player, "I need to find !!Rashiliyia's remains?? so that I can put her", line++, false)
            line(player, "!!spirit?? to !!rest??.", line++, false)
            return
        }

        line(player, "When I investigated the Dolmen in Rashiliyia's Tomb room a", line++, true)
        line(player, "Zombie Nazastarool attacked me which I slayed. A skeletal", line++, true)
        line(player, "Nazastarool appeared after this but I managed to slay this", line++, true)
        line(player, "guardian too.", line++, true)
        line(player, "The third and final guardian was a ghostly Nazastarool and", line++, true)
        line(player, "after an epic battle, I defeated it.", line++, true)

        // after you got Rashi's corpse
        if (stage == SHILO_GET_CORPSE) {
            line(player, "I searched the dolmen in Rashiliyia's tomb and I found", line++, true)
            line(player, "Rashiliyia's remains.", line++, true)
            line(player, "I have !!Rashiliyia's remains??. I need to find a way to put", line++, false)
            line(player, "her !!spirit?? to !!rest??.", line++, false)
        } else {
            line(player, "I need to find !!Rashiliyia's remains?? so that I can put her", line++, false)
            line(player, "!!spirit?? to !!rest??.", line++, false)
        }

        // after you bury the corpse, quest completes! (see top)
    }

    // use ::setqueststage 114 0 to reset the quest
    override fun reset(player: Player) {
        setVarp(player, SHILO_STAGE_VARP, 0, true)
        setVarbit(player, RASH_TOMB_DOOR_VB, 0, true)
        removeAttributes(player,
            ATTR_READ_TATTERED,
            ATTR_READ_CRUMPLED,
            ATTR_DECIPHER_PLAQUE,
            ATTR_BURIED_ZAD_CORPSE,
            ATTR_FOUND_DOLMEN_SHIT,
            ATTR_FOUND_RASHI_TOMB,
            ATTR_BONES_IN_DOOR,
            ATTR_DEFEATED_NAZA,
        )
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        player.packetDispatch.sendString("You have completed the Shilo Village Quest!", 277, 4)
        player.packetDispatch.sendItemZoomOnInterface(Items.BEADS_OF_THE_DEAD_616, 230, 277, 5)

        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "3875 Crafting XP", ln++)
        drawReward(player, "Access to Shilo Village", ln++)
        drawReward(player, "Access to Gem Rocks", ln++)

        rewardXP(player, Skills.CRAFTING, 3875.0)

        removeAttributes(player,
            ATTR_READ_TATTERED,
            ATTR_READ_CRUMPLED,
            ATTR_DECIPHER_PLAQUE,
            ATTR_BURIED_ZAD_CORPSE,
            ATTR_FOUND_DOLMEN_SHIT,
            ATTR_FOUND_RASHI_TOMB,
            ATTR_BONES_IN_DOOR,
            ATTR_DEFEATED_NAZA,
        )
    }

    /** Jungle Potion, Crafting 20 and Agility 32 (QuestRequirements.SHILO); Smithing 4 is only for the bronze wire. */
    override fun hasRequirements(player: Player) = QuestRequirements.SHILO.requirements.all { it.evaluate(player).first }

    override fun newInstance(`object`: Any?): Quest {
        return this
    }
}
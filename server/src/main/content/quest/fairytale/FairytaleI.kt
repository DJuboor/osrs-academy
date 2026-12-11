package content.quest.fairytale

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Fairytale I - Growing Pains (2006): the crops are failing. Martin the Master Gardener sends you round the Group of
 * Advanced Gardeners, whose fifth theory is fairies. In Zanaris the Fairy Godfather sits where the Queen sat: she
 * fought a Tanglefoot and lies asleep in Fairy Nuff's grotto. Zandar Horfyre reads Nuff's symptoms list, Malignius
 * Mortifer (for a skull from Draynor Manor) names the cure: secateurs enchanted by the Nature Spirit with three things
 * he picks. Only those hurt the Tanglefoot, which drops the Queen's own secateurs for the Godfather.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2006): steps and places are the OSRS quest
 * helper's, ids, varbits and tiles are this cache's, the requirements and Mortifer's list are the 2009 wiki's.
 * Stages are the quest's own varbit values (varbit 1803 in varp 671, which the cache's gatekeeper and gap read),
 * except that complete is 100 here and 90 in the varbit.
 */
@Initializable
class FairytaleI : Quest(Quests.FAIRYTALE_I_GROWING_PAINS, 57, 56, 2, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 671
        const val VARBIT = 1803
        const val VARBIT_COMPLETE = 90
        /** Mortifer's three items, each an index into [MORTIFER_ITEMS] plus one (0 is not chosen yet). */
        val VB_ITEMS = intArrayOf(1804, 1805, 1806)
        /** 0 shows the Fairy Queen (653) on her throne and hides her bed in Nuff's grotto; 1 swaps them. */
        const val VB_QUEEN = 1807
        /** 0 nobody, 1 the Godfather and his two henchmen, 2 the Godfather with a pocket to pick (Fairytale II). */
        const val VB_GODFATHER = 1808

        const val STARTED = 10          // ask five members of the Group of Advanced Gardeners
        const val SEE_FAIRIES = 20      // Martin: talk to a fairy; go to Zanaris
        const val SEE_NUFF = 30         // the Godfather: the Queen is with Fairy Nuff
        const val SEE_ZANDAR = 40       // Nuff's symptoms list for Zandar Horfyre
        const val SEE_MORTIFER = 50     // Zandar: ask Malignius Mortifer, who wants a skull
        const val ENCHANT = 60          // Mortifer's three items and secateurs to the Nature Spirit
        const val KILL_TANGLEFOOT = 70  // magic secateurs in hand
        const val GOT_SECATEURS = 80    // the Tanglefoot is dead; the Queen's secateurs to the Godfather
        const val COMPLETE = 100        // varbit 90

        /** Gardeners already asked (their NPC ids, comma separated), and how many theories Martin has heard about. */
        const val ATTR_ASKED = "/save:fairy1:asked"
        const val ATTR_REPORTED = "/save:fairy1:reported"
        /** When Fairytale I was finished and Martin was told (epoch ms): he needs time to grow something. */
        const val ATTR_MARTIN_PLANTED = "/save:fairy2:planted"
        const val ATTR_HARVESTED = "/save:fairy2:harvested"

        /**
         * What Mortifer may ask for: the 2009 wiki's list, less the four this world has no source for yet (crushed
         * gem, proboscis, red vine worm, volencia moss), so a roll is never unobtainable.
         */
        val MORTIFER_ITEMS = intArrayOf(
            261,  // clean avantoe
            534,  // baby dragon bones
            243,  // blue dragon scale
            6034, // supercompost
            1987, // grapes
            5001, // raw cave eel
            973,  // charcoal
            403,  // edible seaweed
            3367, // fat snail
            259,  // clean irit
            247,  // jangerberries
            3125, // jogre bones
            2162, // king worm
            2120, // lime
            2970, // mort myre fungus
            2974, // mort myre pear
            2972, // mort myre stem
            1462, // nature talisman
            3138, // potato cactus
            223,  // red spiders' eggs
            3379, // raw slimy eel
            3000, // clean snapdragon
            231,  // snape grass
            1617, // uncut diamond
            1619, // uncut ruby
            407,  // oyster
            239,  // white berries
        )

        fun stage(player: Player) = getQuestStage(player, Quests.FAIRYTALE_I_GROWING_PAINS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.FAIRYTALE_I_GROWING_PAINS, stage) }

        /** Picks Mortifer's three items once; they stay the same for the account. */
        fun rollItems(player: Player) {
            if (getVarbit(player, VB_ITEMS[0]) != 0) return
            val picks = MORTIFER_ITEMS.indices.shuffled().take(3)
            for (i in 0 until 3) setVarbit(player, VB_ITEMS[i], picks[i] + 1, true)
        }

        fun items(player: Player): List<Int> = VB_ITEMS.map { getVarbit(player, it) }.filter { it in 1..MORTIFER_ITEMS.size }.map { MORTIFER_ITEMS[it - 1] }

        /** The quest helper's rows for the account's three items, as a guide step names items. */
        fun servedItems(player: Player): List<Map<String, Any>> = items(player).map { mapOf("item" to getItemName(it), "id" to it) }

        fun itemNames(player: Player): String {
            val names = items(player).map { getItemName(it).lowercase() }
            return if (names.size == 3) "${names[0]}, ${names[1]} and ${names[2]}" else names.joinToString(", ")
        }

        fun asked(player: Player): List<Int> = getAttribute(player, ATTR_ASKED, "").split(",").filter { it.isNotEmpty() }.map { it.toInt() }

        fun hasMagicSecateurs(player: Player) =
            inInventory(player, Items.MAGIC_SECATEURS_7409) || inEquipment(player, Items.MAGIC_SECATEURS_7409) || inBank(player, Items.MAGIC_SECATEURS_7409)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Martin the Master??", ln++)
            line(player, "!!Gardener?? in !!Draynor Village?? market.", ln++)
            ln++
            line(player, "To complete this quest I need to have finished:", ln++)
            line(player, "!!Lost City??", ln++, isQuestComplete(player, Quests.LOST_CITY))
            line(player, "!!Nature Spirit??", ln++, isQuestComplete(player, Quests.NATURE_SPIRIT))
            line(player, "I must be able to defeat a !!level 111 Tanglefoot??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Martin the Master Gardener asked me to find out why the", ln++, true)
        line(player, "crops are failing.", ln++, true)
        if (stage == STARTED) {
            val left = 5 - asked(player).size
            ln++
            if (left > 0) {
                line(player, "I should ask !!$left more member${if (left > 1) "s" else ""}?? of the !!Group of Advanced??", ln++)
                line(player, "!!Gardeners??, the farmers who look after crops, what they think.", ln++)
            } else {
                line(player, "I have asked five gardeners. I should go back and talk to", ln++)
                line(player, "!!Martin?? in !!Draynor Village??.", ln++)
            }
        }
        if (stage >= SEE_FAIRIES) {
            line(player, "One of the gardeners thinks the fairies are behind it, and", ln++, true)
            line(player, "Martin agrees it is worth asking one.", ln++, true)
            if (stage == SEE_FAIRIES) {
                ln++
                line(player, "I should go to !!Zanaris?? and speak to the !!Fairy Queen??.", ln++)
            }
        }
        if (stage >= SEE_NUFF) {
            line(player, "A Fairy Godfather is running Zanaris. The Queen was hurt", ln++, true)
            line(player, "fighting a Tanglefoot and lies in an enchanted sleep.", ln++, true)
            if (stage == SEE_NUFF) {
                ln++
                line(player, "I should speak to !!Fairy Nuff??, who is nursing her in the", ln++)
                line(player, "grotto in the !!north-west of Zanaris??.", ln++)
            }
        }
        if (stage >= SEE_ZANDAR) {
            line(player, "Fairy Nuff gave me a list of the Queen's symptoms.", ln++, true)
            if (stage == SEE_ZANDAR) {
                ln++
                line(player, "I should take the !!symptoms list?? to !!Zandar Horfyre?? at the top", ln++)
                line(player, "of the !!Dark Wizards' Tower?? west of Falador.", ln++)
            }
        }
        if (stage >= SEE_MORTIFER) {
            line(player, "Zandar says the Queen has lost her life essence, and that", ln++, true)
            line(player, "Malignius Mortifer has fought a Tanglefoot before.", ln++, true)
            if (stage == SEE_MORTIFER) {
                ln++
                line(player, "!!Malignius Mortifer??, south of Falador, will help me for a", ln++)
                line(player, "!!skull?? from the grave behind !!Draynor Manor??. I need a !!spade??.", ln++)
            }
        }
        if (stage >= ENCHANT) {
            line(player, "Mortifer told me only magic secateurs can harm a Tanglefoot.", ln++, true)
            if (stage == ENCHANT) {
                ln++
                line(player, "I should take !!secateurs?? and these to the !!Nature Spirit?? in", ln++)
                line(player, "his grotto in !!Mort Myre??, wearing my !!ghostspeak amulet??:", ln++)
                for (item in items(player)) line(player, "!!${getItemName(item)}??", ln++, inInventory(player, item))
            }
        }
        if (stage >= KILL_TANGLEFOOT) {
            line(player, "The Nature Spirit enchanted my secateurs.", ln++, true)
            if (stage == KILL_TANGLEFOOT) {
                ln++
                line(player, "I should squeeze through the gap by the !!Cosmic Altar?? ruins", ln++)
                line(player, "in the south of !!Zanaris?? and kill the !!Tanglefoot??, wielding", ln++)
                line(player, "the !!magic secateurs??.", ln++)
                if (!hasMagicSecateurs(player)) {
                    line(player, "I have lost them: the !!Nature Spirit?? will enchant another", ln++)
                    line(player, "pair for the same three things.", ln++)
                }
            }
        }
        if (stage >= GOT_SECATEURS) {
            line(player, "I killed the Tanglefoot and found the Queen's secateurs.", ln++, true)
            if (stage == GOT_SECATEURS) {
                ln++
                line(player, "I should take the !!Queen's secateurs?? to the !!Fairy Godfather??.", ln++)
            }
        }
        if (stage >= COMPLETE) {
            line(player, "I gave the Queen's secateurs to the Fairy Godfather.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Fairytale I - Growing Pains!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.MAGIC_SECATEURS_7409, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "3,500 Farming XP", ln++)
        drawReward(player, "2,000 Attack XP", ln++)
        drawReward(player, "1,000 Magic XP", ln++)
        drawReward(player, "Magic secateurs", ln++)
        rewardXP(player, Skills.FARMING, 3500.0)
        rewardXP(player, Skills.ATTACK, 2000.0)
        rewardXP(player, Skills.MAGIC, 1000.0)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.LOST_CITY) && isQuestComplete(player, Quests.NATURE_SPIRIT)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /**
     * The cache reads the stage itself (the lair's gap and gatekeeper appear from 10), and from the day Martin sends
     * you to the fairies the Godfather has the throne and the Queen lies in Nuff's grotto. Once Fairytale II has
     * sent you to pick his pocket, the Godfather is the one with a pocket.
     */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        if (stage >= SEE_FAIRIES) {
            setVarbit(player, VB_QUEEN, 1, true)
            setVarbit(player, VB_GODFATHER, if (FairytaleII.stage(player) >= FairytaleII.PICKPOCKET) 2 else 1, true)
        }
    }

    override fun newInstance(`object`: Any?): Quest = this
}

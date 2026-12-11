package content.quest.trollromance

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Sled 4083 is unwaxed and 4084 is waxed. This follows the cache options: only 4084 has "Ride" and render anims.
 * - The reward sled is 4083, the helper's TOBOGGON. Wikis only say "a sled".
 * - Arrg's stats are guesses: attack 140, strength 140, defence 120, ranged 120, 150 HP from the cache config, speed
 *   4. Bonuses are guessed to land near the 2009 page's max hit of 36. Melee anim is 1158 (Dad's) and ranged is anim
 *   1142 with projectile 276 (the thrower trolls').
 * - Arena spots 2905,3618 for the player and 2915,3616 for Arrg are walkable, but I picked them myself.
 * - The slide waypoints in the middle of each run and the 6 cycles per tile speed are mine. The RuneLite rows take
 *   18 and 30 ticks; mine are about 17 for the summit run and about 18 for the plateau run.
 * - Messages with no source: "You need something to keep the wax in.", "It's too steep to climb up here.", "Your
 *   sled needs waxing before you can ride it.", "You need an Agility level of 28 to sled down this slope.", "Your
 *   sled was lost as you teleported away.", "Arrg is busy with someone else.", and the Ug message for unmet
 *   requirements. "It's too dangerous to go down here by foot..." is the slope's examine text.
 * - Waxing message: "You wax the sled." The 2009 wiki has this; the OSRS transcript has the typo "slex".
 */

/**
 * Troll Romance (2005): Ug loves Aga, Aga is with Arrg and wants the rare Trollweiss flower. Tenzing knows where it
 * still grows, on a plateau of Trollweiss Mountain that only a sled can reach; Dunstan builds the sled, swamp tar and
 * wax in a cake tin wax it, and the slide from the summit crashes the player beside the flowers. Ug is too scared to
 * give them while Arrg lives, so the player challenges Arrg to the troll arena.
 *
 * No 2004 script exists (released 2005). Dialogue is the OSRS transcript's, word for word
 * (`archive/online/osrs/transcripts-quests/Transcript_Troll Romance.wikitext`, and `Transcript:Ug/Aga/Arrg` for the
 * before and after lines); the steps and stage numbers are the quest helper's, which are the quest's own config values
 * (varp 385: 45 when complete); the rewards are the 2009 page's.
 */
@Initializable
class TrollRomance : Quest(Quests.TROLL_ROMANCE, 127, 126, 2, VARP, 0, 1, VARP_COMPLETE) {
    companion object {
        const val VARP = 385
        const val VARP_COMPLETE = 45
        const val TALK_TO_AGA = 5      // Ug: talk to Aga
        const val FIND_TROLLWEISS = 10 // Aga wants Trollweiss: someone who knows the mountains (Tenzing)
        const val ASK_DUNSTAN = 15     // Tenzing: a sled, and Dunstan could build one
        const val MATERIALS = 20       // Dunstan wants maple or yew logs, an iron bar and rope
        const val WAX_SLED = 22        // the sled needs waxing: swamp tar on a bucket of wax, with a cake tin
        const val GET_FLOWER = 25      // sled waxed: slide down Trollweiss to the plateau and pick a flower
        const val BRING_FLOWER = 30    // Trollweiss picked: back to Ug
        const val FIGHT_ARRG = 35      // Ug too scared: get rid of Arrg
        const val ARRG_DEFEATED = 40   // back to Ug to finish
        const val COMPLETE = 100

        const val SLED = Items.SLED_4083         // unwaxed (no Ride option)
        const val WAXED_SLED = Items.SLED_4084   // Ride: the equipped sled
        const val WAX = Items.WAX_4085
        const val TROLLWEISS = Items.TROLLWEISS_4086

        fun stage(player: Player) = getQuestStage(player, Quests.TROLL_ROMANCE)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.TROLL_ROMANCE, stage) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Ug?? in the !!Troll??", ln++)
            line(player, "!!Stronghold??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Troll Stronghold??", ln++, isQuestComplete(player, Quests.TROLL_STRONGHOLD))
            line(player, "Level 28 Agility", ln++, hasLevelStat(player, Skills.AGILITY, 28))
            line(player, "To be able to defeat a level 171 troll", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Ug, a troll in the Troll Stronghold, is in love with Aga.", ln++, true)
        line(player, "Aga is with Arrg, who is much stronger than Ug.", ln++, true)
        ln++
        if (stage == TALK_TO_AGA) {
            line(player, "I should talk to !!Aga?? and see what she thinks.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Aga wants Arrg to show his love with a !!Trollweiss?? flower.", ln++, stage > FIND_TROLLWEISS)
        if (stage == FIND_TROLLWEISS) {
            line(player, "Trollweiss has not been found in years. I need someone who", ln++)
            line(player, "has lived their whole life in the mountains.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Tenzing told me Trollweiss still grows on a snowed-over", ln++, true)
        line(player, "plateau that only a sled could reach.", ln++, true)
        ln++
        if (stage == ASK_DUNSTAN) {
            line(player, "I should ask !!Dunstan?? in !!Burthorpe?? about making a sled.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage == MATERIALS) {
            line(player, "Dunstan will build me a sled if I bring him:", ln++)
            line(player, "!!Maple or yew logs??", ln++, inInventory(player, Items.MAPLE_LOGS_1517) || inInventory(player, Items.YEW_LOGS_1515))
            line(player, "!!An iron bar??", ln++, inInventory(player, Items.IRON_BAR_2351))
            line(player, "!!Some rope??", ln++, inInventory(player, Items.ROPE_954))
            limitScrolling(player, ln, false); return
        }
        line(player, "Dunstan built me a sled.", ln++, true)
        if (stage == WAX_SLED) {
            line(player, "It needs waxing: !!swamp tar?? mixed into a !!bucket of wax??, kept", ln++)
            line(player, "in a !!cake tin??, should protect and smoothen it.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I waxed the sled.", ln++, true)
        ln++
        if (stage == GET_FLOWER) {
            line(player, "I need to enter the !!ice troll?? caves north of !!Trollheim??, come", ln++)
            line(player, "out on the mountain, and ride the sled down the !!slope?? to", ln++)
            line(player, "the plateau where the !!Trollweiss?? grows.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I found a Trollweiss flower on the plateau.", ln++, true)
        if (stage == BRING_FLOWER) {
            line(player, "I should take it to !!Ug??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Ug is too scared of Arrg to give the flower to Aga.", ln++, true)
        if (stage == FIGHT_ARRG) {
            line(player, "I must challenge !!Arrg?? and defeat him in the !!troll arena??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I defeated Arrg in the troll arena.", ln++, true)
        if (stage == ARRG_DEFEATED) {
            line(player, "I should tell !!Ug?? the good news.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Ug finally found the courage to go to Aga.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Troll Romance Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, TROLLWEISS, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "8,000 Agility XP", ln++)
        drawReward(player, "4,000 Strength XP", ln++)
        drawReward(player, "A handful of uncut gems", ln++)
        drawReward(player, "A sled", ln++)
        drawReward(player, "Sledding route from Trollweiss", ln++)
        rewardXP(player, Skills.AGILITY, 8000.0)
        rewardXP(player, Skills.STRENGTH, 4000.0)
        addItemOrDrop(player, Items.UNCUT_DIAMOND_1617, 1)
        addItemOrDrop(player, Items.UNCUT_RUBY_1619, 2)
        addItemOrDrop(player, Items.UNCUT_EMERALD_1621, 4)
        addItemOrDrop(player, SLED, 1)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, and Ug's yes sends the player to Aga. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, TALK_TO_AGA)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = TrollRomanceQuest.requirementsMet(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

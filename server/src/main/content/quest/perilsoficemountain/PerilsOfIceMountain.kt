package content.quest.perilsoficemountain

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
 * - Bordiss's chest = 30963 at 3032,9849 (its open form 30962 has no options; 30928 at 3040,9844 looks like a
 *   generic Search/Close chest).
 * - Drorkar spawn 2999,3451 and the ladder landing 2998,3452 (station interior; clipping not checked).
 * - Stage meanings between cache values: 15 crate found, 49 watered/scene owed, 60-90 = 0-3 icefiends given, 100
 *   avalanche, 110 tent fixed, 120 sent to Nurmof, 130 Nurmof told, 140 Bordiss told (the cache shows Arblenap
 *   50-90, consistent).
 * - Baby icefiend varbit values: 0 visible uncatchable, 1 catchable, 2 caught, 3 given (2-3 show nothing).
 * - Cutscene tiles in the Monastery garden, on the mountain and outside the station; parachute landing 3052,3499.
 * - Animations: net catch 6999 (butterfly net), compost 2283, watering 2293, tent 3676, pickpocket 881, Arblenap's
 *   cower 2105 (panic emote on a gnome), seed pod 4547/gfx 768.
 * - Messages with no source line: trapdoor "The trapdoor is locked.", mine ladder "The trapdoor at the top is
 *   locked.", "You will need a hammer and a saw to fix the tent." (2009 needs them; RS3 transcript does not check),
 *   "You release the baby icefiend.", plans Read text, pickpocket outside the quest "Nothing interesting happens."
 * - Bordiss's silent lines shown as "..." (empty in the transcript).
 */

/**
 * Perils of Ice Mountain (May 2008): Lakki the delivery dwarf has lost a crate on its way to Drorkar's power station by
 * the Dwarven Mine. The crate holds a dragon egg: the station burns coal in the bellies of hatchling dragons, and its
 * smoke is warming the land. Brother Althric's roses wilt, the icefiends melt, an avalanche wrecks the Oracle's tent and
 * the Oracle sees the end of the world. Brother Bordiss, who once planned a cleaner power station, lost the key to the
 * chest that holds his plans on a night out with Drorkar; Drorkar still has it.
 *
 * Built by the content README's method for a quest with no 2004 script and no OSRS helper (the quest never reached OSRS): the
 * stages are the cache's own varbit 4684 (0, 10, 15, 20, 30, 40, 45, 49, 50, 60, 70, 80, 90, 100, 110, 120, 130, 140,
 * 150; the quest list's complete value is 150). This engine reads 100 as complete, so the five steps from 100 to 140
 * are kept here as 91 to 95 and 150 as 100; every other stage is the varbit's own number. Ids and tiles are this
 * world's cache and map, the walkthrough and rewards the 2009 wiki snapshot's (members, Construction 10, Farming 10,
 * Hunter 10 and Thieving 11; 500 XP in each), and the dialogue the RuneScape wiki's transcript, word for word.
 */
@Initializable
class PerilsOfIceMountain : Quest(Quests.PERILS_OF_ICE_MOUNTAIN, 151, 150, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1225
        /** The quest's stage: Lakki's cart, the dragon machine, the roses, Arblenap, the icefiends, Drorkar and Bordiss read it. */
        const val VARBIT = 4684
        const val VARBIT_COMPLETE = 150
        /** 1 hides Lakki once his delivery is made. */
        const val VB_LAKKI = 4685
        /** The four baby icefiends (wrappers 7732 to 7735): 0 shows one that cannot be caught, 1 one that can, 2 and 3 none. */
        const val VB_BABY_FIRST = 4686
        /** 1 shows the wrecked tent at the foot of the mountain. */
        const val VB_WRECKED_TENT = 4690
        /** The Oracle's tent: 0 standing, 1 its remains after the avalanche, 2 rebuilt. */
        const val VB_TENT_SITE = 4692

        const val STARTED = 10        // find Lakki's crate in the bushes on the western road
        const val CRATE_FOUND = 15    // take the crate to Drorkar
        const val LETTER = 20         // take Drorkar's letter to Brother Bordiss
        const val ROSES_WILT = 30     // the letter is delivered and Althric's roses wilt
        const val COMPOST = 40        // Althric asked for compost and water
        const val WATER = 45          // composted: water them
        const val WATERED = 49        // watered: the gnome's arrival is owed
        const val GNOME = 50          // see what the gnome is doing on Ice Mountain
        const val CATCHING = 60       // catching baby icefiends: 60, 70, 80, 90 for none to three given to Arblenap
        const val AVALANCHE = 91      // varbit 100. the avalanche: see the Oracle and fix her tent
        const val TENT_FIXED = 92     // 110. the Oracle's prophecy: tell Drorkar
        const val SEE_NURMOF = 93     // 120. Drorkar sent you to Nurmof
        const val NURMOF_TOLD = 94    // 130. Nurmof told you of Bordiss's plans
        const val BORDISS_TOLD = 95   // 140. Bordiss told you of his chest: the key, the plans, Nurmof
        const val COMPLETE = 100      // 150

        const val ATTR_BUSH = "/save:perils:bush"
        const val ATTR_BABIES = "/save:perils:babies"
        const val ATTR_TENT_AGREED = "/save:perils:tent-agreed"
        const val ATTR_TENT_TAKEN = "/save:perils:tent-taken"
        const val ATTR_KEY_SHOWN = "/save:perils:key-shown"
        const val ATTR_CHEST_OPEN = "/save:perils:chest-open"

        const val CRATE = 13228
        const val LETTER_ITEM = 13229
        const val ICEFIEND_NET = 13230
        const val BABY_ICEFIEND = 13231
        const val TENT = 13232
        const val PLANS = 13233
        const val DWARVEN_KEY = 13234

        const val MUSIC_WORRIED_GNOME = 522
        const val MUSIC_TROUBLE_AHEAD = 523

        fun stage(player: Player) = getQuestStage(player, Quests.PERILS_OF_ICE_MOUNTAIN)
        fun quest(player: Player) = player.questRepository.getQuest(Quests.PERILS_OF_ICE_MOUNTAIN)

        /** Moves the quest forward (never back) and redraws everything the cache shows from it. */
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.PERILS_OF_ICE_MOUNTAIN, stage)
            quest(player).updateVarps(player)
        }

        /** The cache's value for a stage of ours. */
        fun varbitFor(stage: Int) = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage in AVALANCHE..BORDISS_TOLD -> 100 + (stage - AVALANCHE) * 10
            else -> stage
        }

        /** Baby icefiends given to Arblenap so far. */
        fun delivered(stage: Int) = if (stage in CATCHING..90) (stage - CATCHING) / 10 else if (stage > 90) 4 else 0

        fun babyState(player: Player, i: Int) = (getAttribute(player, ATTR_BABIES, 0) shr (i * 2)) and 3
        fun setBabyState(player: Player, i: Int, state: Int) {
            val all = getAttribute(player, ATTR_BABIES, 0)
            setAttribute(player, ATTR_BABIES, (all and (3 shl (i * 2)).inv()) or (state shl (i * 2)))
            quest(player).updateVarps(player)
        }

        fun hasNet(player: Player) = inInventory(player, ICEFIEND_NET) || inEquipment(player, ICEFIEND_NET)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Lakki the delivery dwarf??", ln++)
            line(player, "beside his broken cart on the road south of !!Ice Mountain??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 10 !!Construction??", ln++, getStatLevel(player, Skills.CONSTRUCTION) >= 10)
            line(player, "Level 10 !!Farming??", ln++, getStatLevel(player, Skills.FARMING) >= 10)
            line(player, "Level 10 !!Hunter??", ln++, getStatLevel(player, Skills.HUNTER) >= 10)
            line(player, "Level 11 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 11)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Lakki the delivery dwarf has lost a crate on its way to", ln++, stage >= CRATE_FOUND)
        line(player, "!!Drorkar's power station?? by the Dwarven Mine.", ln++, stage >= CRATE_FOUND)
        if (stage == STARTED) line(player, "He came up the !!western road??; it must be in a bush there.", ln++)
        if (stage >= CRATE_FOUND) line(player, "I found the crate. There is a large egg inside it.", ln++, stage >= LETTER)
        if (stage == CRATE_FOUND) line(player, "I should take it to !!Drorkar?? in the power station.", ln++)
        if (stage >= LETTER) {
            ln++
            line(player, "Drorkar gave me a letter for !!Brother Bordiss?? in the", ln++, stage >= ROSES_WILT)
            line(player, "!!Monastery?? north-east of the power station.", ln++, stage >= ROSES_WILT)
        }
        if (stage >= ROSES_WILT) {
            ln++
            line(player, "Bordiss broke his vow of silence over the letter, and", ln++, stage >= GNOME)
            line(player, "Brother Althric's red roses began to die in the heat.", ln++, stage >= GNOME)
        }
        if (stage == ROSES_WILT) line(player, "I should talk to !!Brother Althric?? about his roses.", ln++)
        if (stage == COMPOST) line(player, "I should put !!compost?? on the dying roses, then !!water?? them.", ln++)
        if (stage == WATER || stage == WATERED) line(player, "I have composted the roses. Now I need to !!water?? them.", ln++)
        if (stage >= GNOME) {
            ln++
            line(player, "A gnome landed in the garden by parachute and ran off", ln++, stage >= CATCHING)
            line(player, "towards Ice Mountain.", ln++, stage >= CATCHING)
        }
        if (stage == GNOME) line(player, "I should find out what he is doing on !!Ice Mountain??.", ln++)
        if (stage >= CATCHING) {
            ln++
            line(player, "Professor Arblenap is saving baby icefiends from the heat.", ln++, stage >= AVALANCHE)
        }
        if (stage in CATCHING..90) {
            line(player, "I need to wield his !!icefiend net??, catch !!four baby icefiends??", ln++)
            line(player, "and give them to him. I have given him ${delivered(stage)} so far.", ln++)
        }
        if (stage >= AVALANCHE) {
            ln++
            line(player, "An avalanche struck the northern end of the mountain and", ln++, stage >= TENT_FIXED)
            line(player, "swept the Oracle's tent down to its foot.", ln++, stage >= TENT_FIXED)
        }
        if (stage == AVALANCHE) {
            if (!getAttribute(player, ATTR_TENT_AGREED, false)) {
                line(player, "I should talk to the !!Oracle?? at the top of the mountain.", ln++)
            } else {
                line(player, "I said I would fix it: the !!wrecked tent?? lies at the foot of the", ln++)
                line(player, "mountain. I need !!two planks??, !!two nails??, a !!hammer?? and a !!saw??,", ln++)
                line(player, "and must rebuild it where it stood.", ln++)
            }
        }
        if (stage >= TENT_FIXED) {
            ln++
            line(player, "I fixed the Oracle's tent. She foresaw a world without ice:", ln++, stage >= SEE_NURMOF)
            line(player, "floods, deserts and famine. Drorkar's power station must stop.", ln++, stage >= SEE_NURMOF)
        }
        if (stage == TENT_FIXED) line(player, "I should tell !!Drorkar?? to shut down his power station.", ln++)
        if (stage >= SEE_NURMOF) line(player, "Drorkar says only Nurmof can shut it down.", ln++, stage >= NURMOF_TOLD)
        if (stage == SEE_NURMOF) line(player, "I should talk to !!Nurmof?? in his pickaxe shop in the Dwarven Mine.", ln++)
        if (stage >= NURMOF_TOLD) {
            line(player, "Nurmof says Bordiss planned a power station that needs no fuel,", ln++, stage >= BORDISS_TOLD)
            line(player, "but never presented it.", ln++, stage >= BORDISS_TOLD)
        }
        if (stage == NURMOF_TOLD) line(player, "I should ask !!Brother Bordiss?? about his plans.", ln++)
        if (stage == BORDISS_TOLD) {
            line(player, "Bordiss's plans are in his chest in the Dwarven Mine, near", ln++)
            line(player, "!!Drogo's shop??. Drorkar has the !!key??: I could pick his pocket.", ln++)
            line(player, "Then I must show the !!plans?? to !!Nurmof??.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "Nurmof built Bordiss's wind power station in place of", ln++, true)
            line(player, "Drorkar's, and Drorkar went back to Keldagrim.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Perils of Ice Mountain!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, PLANS, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "500 Construction XP", ln++)
        drawReward(player, "500 Farming XP", ln++)
        drawReward(player, "500 Hunter XP", ln++)
        drawReward(player, "500 Thieving XP", ln++)
        drawReward(player, "The ability to smith pickaxes", ln++)
        drawReward(player, "Use of the power station ladder", ln++)
        rewardXP(player, Skills.CONSTRUCTION, 500.0)
        rewardXP(player, Skills.FARMING, 500.0)
        rewardXP(player, Skills.HUNTER, 500.0)
        rewardXP(player, Skills.THIEVING, 500.0)
        updateVarps(player)
    }

    /** Quest.start's stage 10 is the varbit's own first step; each player's crate lies in one of the eight bushes. */
    override fun start(player: Player) {
        setAttribute(player, ATTR_BUSH, core.tools.RandomFunction.random(PerilsListeners.BUSHES.size))
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        getStatLevel(player, Skills.CONSTRUCTION) >= 10 && getStatLevel(player, Skills.FARMING) >= 10 &&
            getStatLevel(player, Skills.HUNTER) >= 10 && getStatLevel(player, Skills.THIEVING) >= 11

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The cache draws the quest's people and places from these: see the constants. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, varbitFor(stage), true)
        setVarbit(player, VB_LAKKI, if (stage >= LETTER) 1 else 0, true)
        for (i in 0 until 4) setVarbit(player, VB_BABY_FIRST + i, babyState(player, i), true)
        val wrecked = stage == AVALANCHE && getAttribute(player, ATTR_TENT_AGREED, false) && !getAttribute(player, ATTR_TENT_TAKEN, false)
        setVarbit(player, VB_WRECKED_TENT, if (wrecked) 1 else 0, true)
        setVarbit(player, VB_TENT_SITE, when { stage < AVALANCHE -> 0; stage == AVALANCHE -> 1; else -> 2 }, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

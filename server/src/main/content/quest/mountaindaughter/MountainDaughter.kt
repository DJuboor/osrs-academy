package content.quest.mountaindaughter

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
 * Nothing. Dialogue is verbatim from the OSRS transcripts. The RS transcript fills only the branches OSRS lacks
 *   (Hamal's "rel_coward"/"rel_looking", Brundt's in-between lines, lost-item returns, pre-quest camp lines). The
 *   quest has no projectiles or camera cutscenes.
 */

/**
 * Mountain Daughter (2005): Hamal, chieftain of the Mountain Camp east of Rellekka, will not move his tribe on while his
 * daughter Asleif is missing. Her voice in the shining pool asks for peace with Rellekka and a new supply of food; the
 * Kendal, a man in a bearsuit posing as a god, killed her fourteen years ago; she is buried on the island in the pool
 * under a cairn of muddy rocks.
 *
 * Built by the content README's method without a 2004 script (the quest is from March 2005): the stages are the quest's own
 * config (varbit 260 of varp 423, the client's quest list reads above 69 as complete), so the journal, code and guide
 * share 10 to 60 and complete is 100 here, sent as 70. The quest's other varbits on varp 423 are the cache's and
 * RuneLite names them: the tree's mud, the relations and food errands, what Hamal has heard, the Kendal's two forms and
 * the burial mound and cairn, which the client draws from them. Dialogue is the OSRS and 2009-era RuneScape wiki
 * transcripts (archive/online), word for word; ids and tiles are this world's.
 */
@Initializable
class MountainDaughter : Quest(Quests.MOUNTAIN_DAUGHTER, 90, 89, 2, VARP, VB_STAGE, 0, 10, CONFIG_COMPLETE) {

    companion object {
        const val VARP = 423
        const val VB_STAGE = 260          // MDAUGHTER_QUEST_VAR
        const val VB_MUD = 261            // the tall tree's bark is muddied (1)
        const val VB_RELATIONS = 262      // the peace with Rellekka, 10 to 60 below
        const val VB_FOOD = 263           // the new food, 10 to 20 below
        const val VB_HEARD_DEATH = 264    // Hamal has been told his daughter is dead (and refused it)
        const val VB_BRUNDT_DONE = 265    // Brundt has handed over a safety guarantee
        const val VB_RELATIONS_DONE = 266 // Hamal has heard Svidi's meeting went well
        const val VB_BEAR_DISCOVERY = 267 // the Kendal admitted the bearsuit
        const val VB_BEAR_MAYATTACK = 268 // the Kendal can be fought
        const val VB_BEAR_HIDDEN = 269    // the talking Kendal (1811 showing 1812) is hidden: fighting or dead
        const val VB_HEARD_BEAR = 270     // Hamal has heard of the Kendal
        const val VB_GAVE_NECKLACE = 271  // Ragnar has given Asleif's necklace
        const val VB_HEARD_BURIAL = 272   // Hamal has asked for the burial
        const val VB_BURIAL = 273         // 0 nothing, 1 burial mound, 2 burial cairn (loc 5861 shows 5862, 5863)

        const val CONFIG_COMPLETE = 70

        const val STARTED = 10            // Hamal lets you look for his daughter
        const val HEARD_SPIRIT = 20       // Asleif's voice: peace with Rellekka and a new supply of food
        const val LAST_REQUEST = 30       // both done: convince her father; the Kendal's cave
        const val BEAR_REVEALED = 40      // the Kendal is a man in a bearsuit, and will fight
        const val BEAR_KILLED = 50        // the Kendal is dead: Asleif's corpse to Hamal
        const val BURIAL = 60             // Hamal asks for the burial on the island
        const val COMPLETE = 100

        // the errands' own values (varbits 262 and 263)
        const val REL_ASKED_HAMAL = 10    // Hamal sent Svidi to Rellekka
        const val REL_FOUND_SVIDI = 20    // Svidi wants a guarantee of safe passage
        const val REL_ASKED_BRUNDT = 30   // Brundt wants the ancient rock back
        const val REL_MINED_ROCK = 40     // half a rock split off
        const val REL_GOT_GUARANTEE = 50  // Brundt shared the rock and gave the guarantee
        const val REL_GAVE_GUARANTEE = 60 // Svidi has it and goes to Brundt
        const val FOOD_ASKED_HAMAL = 10   // Hamal let you look for food
        const val FOOD_ASKED_JOKUL = 15   // Jokul told of the White Pearl (this world's value: the cache's own is not known)
        const val FOOD_GAVE_SEED = 20     // Hamal has the seed

        fun stage(player: Player) = getQuestStage(player, Quests.MOUNTAIN_DAUGHTER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.MOUNTAIN_DAUGHTER, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun setVb(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)
        fun relations(player: Player) = vb(player, VB_RELATIONS)
        fun food(player: Player) = vb(player, VB_FOOD)
        /** Raises an errand's value, never lowers it. */
        fun raise(player: Player, id: Int, value: Int) { if (vb(player, id) < value) setVb(player, id, value) }
        fun peaceDone(player: Player) = vb(player, VB_RELATIONS_DONE) == 1
        fun foodDone(player: Player) = food(player) >= FOOD_GAVE_SEED

        /** The name the camp calls you by: your Fremennik name once the trials made you one. */
        fun name(player: Player): String =
            if (isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)) content.quest.thefremenniktrials.FremennikName.of(player) else player.username
        fun fremennik(player: Player) = isQuestComplete(player, Quests.THE_FREMENNIK_TRIALS)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Hamal the Chieftain?? in the", ln++)
            line(player, "!!Mountain Camp?? east of !!Rellekka??.", ln++)
            line(player, "There is a boulder up the slope above the camp's guard;", ln++)
            line(player, "a !!rope?? tied to it would get me down into the camp.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 20 Agility", ln++, getDynLevel(player, Skills.AGILITY) >= 20)
            line(player, "To be able to defeat a level 70 monster.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Hamal the Chieftain's daughter is missing, and he has let me", ln++, at > STARTED)
        line(player, "look for her.", ln++, at > STARTED)
        if (at == STARTED) {
            line(player, "She used to go to the !!large pool?? beyond the camp. Her fiance", ln++)
            line(player, "!!Ragnar?? waits there. I could listen to the pool, but the voice", ln++)
            line(player, "seems to come from the !!island?? at its centre.", ln++)
            if (vb(player, VB_MUD) == 0) {
                line(player, "The bark of the !!tall tree?? by the pool is slippery; !!mud?? from", ln++)
                line(player, "the pond south of Hamal's tent might help.", ln++)
            }
            line(player, "A !!staff?? or !!pole?? and a !!plank?? would get me across the rocks.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        ln++
        line(player, "On the island I heard the voice of !!Asleif??, Hamal's daughter. She", ln++, at > HEARD_SPIRIT)
        line(player, "is dead, and her spirit asked me to help her people.", ln++, at > HEARD_SPIRIT)
        if (at == HEARD_SPIRIT) {
            ln++
            val rel = relations(player)
            when {
                peaceDone(player) -> line(player, "I have brought the camp and Rellekka closer together.", ln++, true)
                rel == 0 -> line(player, "I should ask !!Hamal?? about the people of !!Rellekka??.", ln++)
                rel == REL_ASKED_HAMAL -> {
                    line(player, "Hamal sent !!Svidi?? to Rellekka and has not heard from him.", ln++)
                    line(player, "He was last seen between the camp and the village.", ln++)
                }
                rel == REL_FOUND_SVIDI -> line(player, "Svidi wants a !!guarantee of safe passage?? from !!Brundt??.", ln++)
                rel == REL_ASKED_BRUNDT || rel == REL_MINED_ROCK -> {
                    line(player, "Brundt will only meet Svidi if Rellekka gets back its", ln++)
                    line(player, "!!ancient rock??, which is in a tent in the Mountain Camp.", ln++)
                }
                rel == REL_GOT_GUARANTEE -> line(player, "I should take Brundt's !!safety guarantee?? to !!Svidi??.", ln++)
                else -> line(player, "Svidi has the guarantee. I should tell !!Hamal??.", ln++)
            }
            val food = food(player)
            when {
                foodDone(player) -> line(player, "I have found the camp a new supply of food.", ln++, true)
                food == 0 -> line(player, "I should ask !!Hamal?? about the camp's food supplies.", ln++)
                food == FOOD_ASKED_HAMAL -> line(player, "Someone in the camp may know of food. !!Jokul?? the goat herd?", ln++)
                else -> {
                    line(player, "Jokul spoke of the !!White Pearl?? fruit that grows in the", ln++)
                    line(player, "mountains. I'd need !!gloves?? to pick it. Its seed is for !!Hamal??.", ln++)
                }
            }
            limitScrolling(player, ln, false)
            return
        }
        ln++
        line(player, "I made peace with Rellekka and found the camp new food.", ln++, true)
        ln++
        if (at == LAST_REQUEST) {
            line(player, "Asleif asks me to convince her father that she is dead.", ln++)
            line(player, "Something attacked her by the lake and dragged her off.", ln++)
            line(player, "There was a !!cave?? behind some dead trees north of the pool.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "In a cave north of the pool I found the !!Kendal??, a man in a", ln++, at >= BEAR_KILLED)
        line(player, "bearsuit who pretended to be a god. He killed Asleif.", ln++, at >= BEAR_KILLED)
        if (at == BEAR_REVEALED) {
            line(player, "He will not give up her remains. I will have to !!kill him??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        if (at == BEAR_KILLED) {
            ln++
            line(player, "I killed the Kendal. I must bring !!Asleif's corpse?? to !!Hamal??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        ln++
        line(player, "Hamal believes me now, and asked me to bury her.", ln++, at > BURIAL)
        if (at == BURIAL) {
            val burial = vb(player, VB_BURIAL)
            if (burial == 0) {
                line(player, "She must be buried on the !!island?? in the pool with one of", ln++)
                line(player, "her possessions. !!Ragnar?? may have something of hers.", ln++)
            } else {
                line(player, "I have buried her on the island.", ln++, true)
            }
            line(player, "A !!cairn?? of about !!five rocks?? must be built on the grave.", ln++)
            line(player, "There are !!muddy rocks?? around the camp.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I buried Asleif on the island and built a cairn on her grave.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        playJingle(player, MountainDaughterListeners.ECHO_OF_BEAUTY) // her singing instead of the usual fanfare
        setInterfaceText(player, "You have completed the Mountain Daughter Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MountainDaughterListeners.BEARHEAD, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,000 Prayer XP", ln++)
        drawReward(player, "1,000 Attack XP", ln++)
        drawReward(player, "The Bearhead", ln++)
        drawReward(player, "Free passage into the Mountain Camp", ln++)
        rewardXP(player, Skills.PRAYER, 2000.0)
        rewardXP(player, Skills.ATTACK, 1000.0)
    }

    /** Quest.start would set stage 10 too, but goes through the repository's sync; this keeps the varbits in step. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = getDynLevel(player, Skills.AGILITY) >= 20

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun reset(player: Player) {
        for (vb in VB_MUD..VB_BURIAL) setVarbit(player, vb, 0, true)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VB_STAGE, if (stage >= COMPLETE) CONFIG_COMPLETE else stage, true)
        // the talking Kendal stays hidden once he is dead (and while his fighting form is out, see KendalFight)
        if (stage >= BEAR_KILLED) setVarbit(player, VB_BEAR_HIDDEN, 1, true)
        if (stage >= COMPLETE) setVarbit(player, VB_BURIAL, 2, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

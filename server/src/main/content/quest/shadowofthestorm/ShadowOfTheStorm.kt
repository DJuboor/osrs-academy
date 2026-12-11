package content.quest.shadowofthestorm

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * Shadow of the Storm (2005): Father Reen and Father Badden want the demon Agrith-Naar summoned and killed. The
 * player dyes Silverlight black, dresses in black, joins Denath's cult in the throne room beneath Uzer, learns the
 * incantation, casts a demonic sigil and finds Josef's tome in a kiln. The first ritual, in Denath's word order, sends
 * Denath (the demon himself) home; Evil Dave, the two priests and the reprogrammed golem fill the circle for a second
 * ritual in the tome's order, and Agrith-Naar is finished off with Silverlight, which becomes Darklight.
 *
 * Built by the content README's method without a 2004 script: steps and option labels are the OSRS quest helper's, ids,
 * varbits and tiles this cache's, the walkthrough and rewards the 2009 wiki's. Stages are the quest's own varbit
 * values (varbit 1372 in varp 602: Reen in Al Kharid, Evil Dave at the door, the kilns, Eric's rubble all read it) up
 * to 90; the varbit's 110, 120, 124 and 125 are 92, 95, 97 and 100 here, because this engine reads 100 as complete.
 */
@Initializable
class ShadowOfTheStorm : Quest(Quests.SHADOW_OF_THE_STORM, 112, 111, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 602
        const val VARBIT = 1372
        const val VARBIT_COMPLETE = 125

        const val STARTED = 10          // Reen: Badden is at Uzer
        const val SPOKEN_BADDEN = 20    // Badden: join the cult; black sword, black clothes
        const val JOINED = 30           // Evil Dave let you through: see Denath
        const val BRIEFED = 40          // Denath gave the incantation: a sigil is needed, Matthew has doubts
        const val SPOKEN_MATTHEW = 50   // Matthew: Josef vanished; someone outside may have seen
        const val SPOKEN_GOLEM = 60     // the golem: Josef hid a book in a kiln (the kilns open at this value)
        const val SHOWN_BOOK = 70       // Matthew has seen the tome; Denath calls the circle
        const val RITUAL = 80           // stand in the gap and chant, in Denath's order
        const val BANISHED = 90         // Denath was Agrith-Naar and has gone home: refill the circle
        const val SECOND_RITUAL = 92    // varbit 110: everyone is in the circle; chant in the tome's order
        const val FIGHT = 95            // varbit 120: Agrith-Naar is here
        const val SLAIN = 97            // varbit 124: Darklight in hand, the reward not yet chosen
        const val COMPLETE = 100

        /** The incantation, first to fifth word in the tome's order; each holds an index into [WORDS]. */
        val VB_WORDS = intArrayOf(1373, 1374, 1375, 1376, 1377)
        const val VB_KILN = 1378        // which of the four kilns holds the tome
        const val VB_GOLEM = 1379       // 1 refused, 2 reprogrammed, 3 in the circle
        const val VB_DAVE = 1380        // 1 hiding in the passage, 2 back in the circle
        const val VB_BADDEN = 1381      // 1 at Uzer, 2 in the circle
        const val VB_REEN = 1382        // 1 at Uzer, 2 in the circle
        val WORDS = arrayOf("Caldar", "Nahudu", "Agrith-Naar", "Camerinthum", "Tarren")

        const val ATTR_READ_TOME = "/save:shadow-of-the-storm:read-tome"

        const val SILVERLIGHT = 2402
        const val DYED_SILVERLIGHT = 6745
        const val DARKLIGHT = 6746
        const val MOULD = 6747
        const val SIGIL = 6748
        const val TOME = 6749
        const val INK = 4622
        const val IMPLEMENT = 4619

        /**
         * What counts as black for Evil Dave (the helper's list, by this cache's ids): dyed desert shirt and robe,
         * black armour, priest gown, dark mystic, ghostly robes, shade robes, black robe, skirt and wizard hat, black
         * cape, black dragonhide.
         */
        val BLACK_CLOTHES = intArrayOf(
            6750, 6752, 1107, 1125, 1077, 1089, 1165, 1151, 426, 428, 4099, 4101, 4103, 4105, 4107,
            6106, 6107, 6108, 6109, 6110, 6111, 546, 548, 1017, 581, 1015, 1019, 2503, 2497, 2491
        )

        /**
         * The ruin beneath Uzer, the desert above it, and the demon's throne room. The cache has one throne room
         * (region 14157, reached by the ruin's portal); while the quest runs each player gets a private copy of it.
         */
        val RUIN = ZoneBorders(2706, 4881, 2738, 4918, 0)
        val UZER = ZoneBorders(3456, 3072, 3519, 3135, 0)
        const val THRONE_REGION = 14157
        const val RUIN_REGION = 10828
        const val ATTR_THRONE = "shadow-of-the-storm:throne"
        const val ATTR_SAW_DEATHS = "/save:shadow-of-the-storm:saw-deaths"
        val RUIN_ARRIVAL: Location = Location.create(2722, 4911, 0)

        /** The base of this player's copy of the throne room, while they are in it. */
        fun throneBase(player: Player): Location? = getAttribute<Location?>(player, ATTR_THRONE, null)
        fun inThrone(player: Player): Boolean { val base = throneBase(player) ?: return false; return player.location.regionId == base.regionId }
        /** A tile of the real throne room, in a copy whose south-west corner is [base]. */
        fun local(base: Location, global: Location): Location = base.transform(global.x - 3520, global.y - 4928, 0)
        val CIRCLE_CENTRE: Location = Location.create(3552, 4963, 0)
        /** The gap in the circle, on its south side. */
        val PLAYER_SPOT: Location = Location.create(3552, 4961, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.SHADOW_OF_THE_STORM)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SHADOW_OF_THE_STORM, stage) }
        fun inProgress(player: Player) = stage(player) in STARTED until COMPLETE

        fun blackWorn(player: Player) = player.equipment.toArray().count { it != null && it.id in BLACK_CLOTHES }
        fun carries(player: Player, id: Int) = inInventory(player, id) || inEquipment(player, id)
        fun owns(player: Player, id: Int) = carries(player, id) || inBank(player, id)

        /** Denath's choice of word order, fixed per player the first time it is needed. */
        fun rollWords(player: Player) {
            if (getVarbit(player, VB_WORDS[1]) != 0 || getVarbit(player, VB_WORDS[2]) != 0) return
            val order = (0 until 5).shuffled()
            for (i in 0 until 5) setVarbit(player, VB_WORDS[i], order[i], true)
        }

        /** The incantation as the tome has it (the summoning). Denath teaches it backwards (the banishing). */
        fun tomeOrder(player: Player): List<Int> { rollWords(player); return VB_WORDS.map { getVarbit(player, it).coerceIn(0, 4) } }
        fun denathOrder(player: Player): List<Int> = tomeOrder(player).reversed()
        fun spoken(order: List<Int>) = order.joinToString(" ") { WORDS[it] }

        /** The Uzer door's portal is Evil Dave's to guard until the player has joined. */
        @JvmStatic fun portalBlocked(player: Player): Boolean = stage(player) in STARTED until JOINED

        /** The golem is this quest's to talk to from Matthew's doubts until the demon is dead. */
        @JvmStatic fun wantsGolem(player: Player): Boolean = stage(player) in SPOKEN_MATTHEW until SLAIN

        @JvmStatic fun rewardOwed(player: Player): Boolean = stage(player) == SLAIN

        /** While the golem stands in the circle the Uzer golem is hidden (The Golem's varbit 348 shows 2926 at 5). */
        @JvmStatic fun golemInCircle(player: Player): Boolean = stage(player) in BANISHED until SLAIN && getVarbit(player, VB_GOLEM) >= 3

        /** A demonic sigil can be cast while the quest runs and not after it. */
        @JvmStatic fun canCastSigil(player: Player): Boolean = stage(player) < COMPLETE

        /** Unlocks a music track by its name in the cache, and plays it. */
        fun music(player: Player, name: String) {
            core.game.node.entity.player.link.music.MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, true) }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Father Reen??, just", ln++)
            line(player, "south of the bank in !!Al Kharid??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Demon Slayer??", ln++, isQuestComplete(player, Quests.DEMON_SLAYER))
            line(player, "To have completed !!The Golem??", ln++, isQuestComplete(player, Quests.THE_GOLEM))
            line(player, "Level 30 !!Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 30)
            line(player, "To be able to defeat a level 100 !!demon??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Father Reen is hunting the demon Agrith-Naar. His colleague", ln++, true)
        line(player, "Father Badden is watching a cult in the ruins of Uzer.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I should speak to !!Father Badden?? in !!Uzer??.", ln++)
        }
        if (stage >= SPOKEN_BADDEN) {
            line(player, "Badden wants the demon summoned so that it can be killed.", ln++, true)
            ln++
        }
        if (stage == SPOKEN_BADDEN) {
            line(player, "I must join the cult in the ruins beneath Uzer. To look", ln++)
            line(player, "evil enough I need to wear !!three black items?? and dye", ln++)
            line(player, "!!Silverlight?? black with !!black mushroom ink??.", ln++, carries(player, DYED_SILVERLIGHT))
            line(player, "!!Evil Dave?? guards the portal at the north end.", ln++)
        }
        if (stage >= JOINED) {
            line(player, "Evil Dave let me into the cult.", ln++, true)
            ln++
        }
        if (stage == JOINED) {
            line(player, "I should speak to the cult's leader, !!Denath??, by the throne.", ln++)
        }
        if (stage >= BRIEFED) {
            line(player, "Denath taught me the incantation:", ln++, stage >= BANISHED)
            line(player, "!!${spoken(denathOrder(player))}??", ln++, stage >= BANISHED)
            ln++
        }
        if (stage in BRIEFED until SHOWN_BOOK) {
            line(player, "I need a !!demonic sigil??: !!Jennifer?? has the mould, and it is", ln++, owns(player, SIGIL))
            line(player, "cast from a !!silver bar?? at a furnace.", ln++, owns(player, SIGIL))
        }
        if (stage == BRIEFED) {
            line(player, "!!Matthew?? seems uneasy. I should ask him about !!Josef??,", ln++)
            line(player, "whose place in the circle I am taking.", ln++)
        }
        if (stage == SPOKEN_MATTHEW) {
            line(player, "Josef vanished in the night with a book. Matthew thinks the", ln++)
            line(player, "!!clay golem?? in Uzer may have seen what happened.", ln++)
        }
        if (stage == SPOKEN_GOLEM) {
            line(player, "The golem saw Josef hide a book in a !!kiln?? before Denath", ln++)
            line(player, "caught him. I should search the kilns of !!Uzer??, read the", ln++)
            line(player, "book and show it to !!Matthew??.", ln++)
        }
        if (stage == SHOWN_BOOK || stage == RITUAL) {
            line(player, "Matthew has seen the tome, but Denath has called the circle.", ln++)
            line(player, "I should stand in the !!gap in the circle?? in the throne room", ln++)
            line(player, "and !!chant?? the incantation with my sigil.", ln++)
        }
        if (stage >= BANISHED) {
            line(player, "The ritual sent Denath home: he was Agrith-Naar all along,", ln++, true)
            line(player, "and in his own world he is free to do as he likes with ours.", ln++, true)
            ln++
        }
        if (stage == BANISHED) {
            line(player, "To summon him back I need eight in the circle. I need a", ln++)
            line(player, "!!sigil?? for each newcomer; the dead cultists dropped theirs.", ln++)
            line(player, "!!Evil Dave?? is hiding in the ruin", ln++, getVarbit(player, VB_DAVE) >= 2)
            line(player, "!!Father Badden?? is at Uzer", ln++, getVarbit(player, VB_BADDEN) >= 2)
            line(player, "!!Father Reen?? is at Uzer", ln++, getVarbit(player, VB_REEN) >= 2)
            line(player, "The !!clay golem?? is at Uzer", ln++, getVarbit(player, VB_GOLEM) >= 3)
            if (getVarbit(player, VB_GOLEM) == 1) {
                line(player, "The golem is forbidden to summon demons. The !!strange??", ln++)
                line(player, "!!implement?? from the ruin would open its head.", ln++)
            }
            if (getVarbit(player, VB_DAVE) >= 2 && getVarbit(player, VB_BADDEN) >= 2 && getVarbit(player, VB_REEN) >= 2 && getVarbit(player, VB_GOLEM) >= 3) {
                line(player, "Everyone is in the throne room. I should tell !!Matthew??.", ln++)
            }
        }
        if (stage == SECOND_RITUAL) {
            line(player, "The circle is full. I should stand in the !!gap?? and !!chant??", ln++)
            line(player, "the incantation as the tome has it:", ln++)
            line(player, "!!${spoken(tomeOrder(player))}??", ln++)
        }
        if (stage == FIGHT) {
            line(player, "Agrith-Naar is back in the throne room. I must kill him,", ln++)
            line(player, "and the last blow must be struck with !!Silverlight??.", ln++)
        }
        if (stage == SLAIN) {
            line(player, "Agrith-Naar is dead and his blood has turned Silverlight", ln++)
            line(player, "into Darklight. I should !!wield or remove Darklight?? to", ln++)
            line(player, "choose the combat skill my reward goes to.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "I summoned Agrith-Naar back and killed him with Silverlight,", ln++, true)
            line(player, "which his blood turned into Darklight.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    /** The combat XP is given where the player chooses it (ShadowListeners.reward), before this is called. */
    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Shadow of the Storm!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, DARKLIGHT, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "10,000 XP in the combat skill you chose", ln++)
        drawReward(player, "Darklight", ln++)
    }

    /** Quest.start would set stage 10 as well, but the varbits must follow: Badden appears at Uzer. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        updateVarps(player)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.DEMON_SLAYER) && isQuestComplete(player, Quests.THE_GOLEM) && getStatLevel(player, Skills.CRAFTING) >= 30

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /**
     * The cache reads the stage (Reen leaves Al Kharid at 30, Dave guards the door from 10 to 70, the kilns open at
     * 60, Eric's rubble lies in the ruin from 90 to 110) and one varbit each for where Dave, Badden and Reen stand.
     */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        val shown = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage == SLAIN -> 124
            stage == FIGHT -> 120
            stage == SECOND_RITUAL -> 110
            else -> stage
        }
        setVarbit(player, VARBIT, shown, true)
        if (stage >= STARTED && getVarbit(player, VB_BADDEN) == 0) setVarbit(player, VB_BADDEN, 1, true)
        if (stage >= JOINED && getVarbit(player, VB_REEN) == 0) setVarbit(player, VB_REEN, 1, true)
        if (stage >= BRIEFED) rollWords(player)
        if (stage == SPOKEN_GOLEM && getAttribute(player, "shadow-of-the-storm:kiln-rolled", false) == false) {
            // the kiln is rolled once per account: the varbit alone cannot tell "kiln 0" from "not rolled"
            setVarbit(player, VB_KILN, RandomFunction.random(4), true)
            setAttribute(player, "/save:shadow-of-the-storm:kiln-rolled", true)
        }
        if (stage >= BANISHED && getVarbit(player, VB_DAVE) == 0) setVarbit(player, VB_DAVE, 1, true)
        if (stage >= SLAIN) {
            // the priests go back to their post once the demon is dead
            setVarbit(player, VB_BADDEN, 1, true)
            setVarbit(player, VB_REEN, 1, true)
            setVarbit(player, VB_DAVE, 2, true)
        }
        // the golem's own varbit: hidden at Uzer while it stands in the circle, back when the demon is dead
        content.quest.thegolem.TheGolemListeners.updateVarps(player)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

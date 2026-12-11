package content.quest.coldwar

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
 * - Tiles of the spawns are OSRS's (pre-2009 content); the Rellekka/iceberg Larrys, drilling penguins, crushers and
 *   Ice Lords were
 *   not on this world before.
 * - Water entry (ice steps tile -1 y, plane 0), fall-in tile (2632,4056,0), slide waypoints on plane 1, and the
 *   planes of the
 *   course's water objects (placements put the ice steps and water stone on plane 0) are guesses.
 * - Success chance on the course (55% at 30 to 92% cap) and the cowbell roll (50 + Thieving in 100) are mine.
 * - Penguin emote tab buttons 1..8 = Ids.EMOTE_ANIMS (from the earlier start); interface 223 component ids
 *   unverified.
 * - War-room trigger at x >= 2667 between y 10410 and 10419; the door 21065 between corridor and Ice Lord room kept
 *   locked.
 * - Messages without a source and written by me: hide materials refusal, "The zoo keepers would stop you going in
 *   there.",
 *   "The penguin is too busy to talk." (outpost penguins in the suit), panel/door/course refusals,
 *     crusher/ice/icicle fail lines,
 *   suit wind/release lines, Larry refusing a penguin on the boat.
 */

/**
 * Cold War (2007): Larry, sacked from Ardougne Zoo, is sure the penguins are up to something. A bird hide on the
 * iceberg north of Rellekka, a clockwork penguin suit built at a crafting table, a secret greeting of three penguin
 * emotes, the operatives at the Zoo and in Fred's sheep field, Noodle's black market, the KGP outpost under the
 * avalanche, its agility course, two bards who want a cowbell and bongos, and the war room of Pescaling Pax.
 *
 * Built by the content README's method without a 2004 script: stages and steps are the OSRS quest helper's, every line of
 * dialogue is the OSRS wiki transcript's (archive/online/osrs/transcripts-quests), ids and tiles are this world's
 * (dump.json, the 530 cache's NPC and loc definitions), requirements and rewards are the 2009 wiki's.
 *
 * The quest's own varbit (3293, varp 968) runs from 5 to 135 in steps of 5. This engine reads any stage of 100 or
 * more as complete, so a stage here is the config value halved and rounded down (config 115 is stage 57), written as
 * `115 / 2` so code, journal and guide share the quest's numbering; the varbit is sent as the config value.
 */
@Initializable
class ColdWar : Quest(Quests.COLD_WAR, 132, 131, 1, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 968
        const val VARBIT = 3293
        const val VARBIT_COMPLETE = 135

        const val STARTED = 5 / 2          // Larry: bring 10 oak planks, 10 steel nails, a hammer and a spade
        const val OBSERVE = 10 / 2         // the bird hide is built and covered: watch the penguins with Larry
        const val OBSERVED = 15 / 2        // the penguins greeted each other: Larry's reaction
        const val PLANS = 20 / 2           // away from the iceberg, Larry tells his plan
        const val MAKE_SUIT = 25 / 2       // the clockwork book: build the suit at a crafting table 3 or 4
        const val SUIT_TEST = 30 / 2       // back on the iceberg: the hide is destroyed
        const val ZOO_TEST = 35 / 2        // tuxedo time at the Zoo, greet the zoo penguin
        const val ZOO_GREETED = 40 / 2     // the greeting was right: the penguin talks
        const val LUMBRIDGE = 45 / 2       // the Ardougne report: on to the sheep in Lumbridge
        const val PHRASE = 50 / 2          // the sheep want a secret phrase: ask the zoo penguin
        const val PHRASE_KNOWN = 55 / 2    // 'Do not trust the walrus'
        const val FARMER = 60 / 2          // investigate Fred the Farmer
        const val FARMER_DONE = 65 / 2     // tell the sheep about Fred
        const val OUTPOST = 70 / 2         // the Lumbridge report and the outpost's password: back to the iceberg
        const val NEED_ID = 75 / 2         // the KGP agent wants ID
        const val NOODLE = 80 / 2          // Noodle wants swamp tar and five feathers
        const val HAVE_ID = 85 / 2         // ID and a fake report: back to the KGP agent
        const val ENTER = 90 / 2           // into the avalanche, the debrief room on the left
        const val DEBRIEFED = 95 / 2       // reports handed over
        const val AGILITY = 100 / 2        // the physical: the agility course
        const val ARMY = 105 / 2           // tell Larry about the army
        const val BARDS = 110 / 2          // find a way into the war room: Ping and Pong
        const val INSTRUMENTS = 115 / 2    // a cowbell and penguin bongos for the bards
        const val DOORS = 120 / 2          // the guard has left his booth: the control panel opens the doors
        const val CAUGHT = 125 / 2         // thrown to the Icelords
        const val ESCAPED = 130 / 2        // out through the chasm: tell Larry
        const val COMPLETE = 100

        // Saved per player
        const val ATTR_EMOTES = "/save:coldwar:emotes"        // the greeting, three emote buttons as digits
        const val ATTR_PENGUIN = "/save:coldwar:penguin"      // inside the suit
        const val ATTR_REFUSED = "/save:coldwar:refused"      // the zoo penguin would not give the phrase
        const val ATTR_FRED_KING = "/save:coldwar:fred-king"  // told the sheep Fred is the King of Lumbridge
        const val ATTR_ICELORD_KILLS = "/save:coldwar:icelords"
        const val ATTR_ICELORDS_NEEDED = "/save:coldwar:icelords-needed"
        const val ATTR_SEEN_ARMY = "/save:coldwar:army"
        const val ATTR_ROUTE = "/save:coldwar:route"          // agility course obstacles done this lap, bits

        fun stage(player: Player) = getQuestStage(player, Quests.COLD_WAR)
        fun setStage(player: Player, stage: Int) { if (stage(player) in 1 until stage) setQuestStage(player, Quests.COLD_WAR, stage) }
        fun complete(player: Player) = isQuestComplete(player, Quests.COLD_WAR)

        /** The quest's own config value for a stage. */
        fun configValue(stage: Int): Int = when {
            stage >= COMPLETE -> VARBIT_COMPLETE
            stage <= 0 -> 0
            (stage * 2) % 5 == 0 -> stage * 2
            else -> stage * 2 + 1
        }

        /** The varbits the cache draws the quest's NPCs and objects from, for a stage. */
        fun syncWorld(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, configValue(stage), true)
            setVarbit(player, ColdWarIds.VARBIT_HIDE, when {
                stage >= MAKE_SUIT -> 3
                stage >= OBSERVE -> 2
                else -> getVarbit(player, ColdWarIds.VARBIT_HIDE).coerceAtMost(1)
            }, true)
            setVarbit(player, ColdWarIds.VARBIT_LARRY_LUMBRIDGE, if (stage in LUMBRIDGE..OUTPOST) 1 else 0, true)
            setVarbit(player, ColdWarIds.VARBIT_KGP, when {
                stage in OUTPOST until DOORS -> 1
                stage in DOORS until COMPLETE -> 2
                else -> 0
            }, true)
            val code = emotes(player)
            if (code.isNotEmpty()) {
                setVarbit(player, ColdWarIds.VARBIT_EMOTE_1, code[0], true)
                setVarbit(player, ColdWarIds.VARBIT_EMOTE_2, code[1], true)
                setVarbit(player, ColdWarIds.VARBIT_EMOTE_3, code[2], true)
            }
        }

        /** The player's greeting: three different emote buttons (1 to 8), chosen when the penguins are first watched. */
        fun emotes(player: Player): IntArray {
            val saved = getAttribute(player, ATTR_EMOTES, 0)
            if (saved == 0) return IntArray(0)
            return intArrayOf(saved / 100, (saved / 10) % 10, saved % 10)
        }

        fun ensureEmotes(player: Player): IntArray {
            if (emotes(player).isEmpty()) {
                val pick = (1..8).shuffled().take(3)
                setAttribute(player, ATTR_EMOTES, pick[0] * 100 + pick[1] * 10 + pick[2])
                syncWorld(player)
            }
            return emotes(player)
        }

        val REQUIRED_SKILLS = listOf(Skills.HUNTER to 10, Skills.AGILITY to 30, Skills.CRAFTING to 30,
            Skills.CONSTRUCTION to 34, Skills.THIEVING to 15)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Larry?? at !!Ardougne Zoo??.", ln++)
            ln++
            line(player, "I will need:", ln++)
            for ((skill, level) in REQUIRED_SKILLS) {
                line(player, "!!Level $level ${Skills.SKILL_NAME[skill]}??", ln++, getStatLevel(player, skill) >= level)
            }
            line(player, "!!Access to a crafting table 3??", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Larry at Ardougne Zoo wants to observe penguins in their", ln++, true)
        line(player, "natural habitat.", ln++, true)
        if (at == STARTED) {
            line(player, "I need to bring !!10 oak planks??, !!10 steel nails??, a !!hammer?? and", ln++)
            line(player, "a !!spade??, then meet him by the entrance to !!Keldagrim??, east", ln++)
            line(player, "of !!Rellekka??, or ask him at the Zoo to take me there.", ln++)
            line(player, "On the iceberg I use the !!planks?? on the !!firm snow?? and", ln++)
            line(player, "cover the hide with the !!spade??.", ln++)
        }
        if (at >= OBSERVE) line(player, "I built a bird hide on the iceberg and covered it in snow.", ln++, true)
        if (at == OBSERVE) line(player, "I should talk to !!Larry?? to start observing.", ln++)
        if (at >= OBSERVED) {
            line(player, "We watched two penguins greet each other with three", ln++, true)
            line(player, "moves: ${greetingText(player)}.", ln++, at > OBSERVED)
        }
        if (at == OBSERVED) line(player, "I should talk to !!Larry?? about what we saw.", ln++)
        if (at == PLANS) line(player, "Larry will tell me his plan away from the iceberg, in !!Rellekka??.", ln++)
        if (at >= MAKE_SUIT) line(player, "Larry gave me a book to make a clockwork penguin suit.", ln++, true)
        if (at == MAKE_SUIT) {
            line(player, "I need a !!plank??, a piece of !!silk?? and a !!clockwork?? mechanism,", ln++)
            line(player, "and a !!crafting table 3?? in a house. Then back to !!Larry??.", ln++)
        }
        if (at >= SUIT_TEST) line(player, "I made the suit.", ln++, true)
        if (at == SUIT_TEST) line(player, "Larry and I went back to the iceberg. I should talk to !!Larry??.", ln++)
        if (at >= ZOO_TEST) line(player, "The hide was destroyed, so we tried the suit at the Zoo.", ln++, true)
        if (at == ZOO_TEST) {
            line(player, "With my hands and cape slot free, !!Larry?? puts me in the", ln++)
            line(player, "suit. Then the little gate into the !!penguin enclosure??.", ln++)
        }
        if (at == ZOO_GREETED) line(player, "The penguin accepted my greeting. I should talk to it.", ln++)
        if (at >= LUMBRIDGE) line(player, "The penguin gave me its mission report.", ln++, true)
        if (at == LUMBRIDGE) {
            line(player, "I should check with the operatives in !!Lumbridge??. Larry will", ln++)
            line(player, "meet me by !!Fred the Farmer's?? sheep field.", ln++)
        }
        if (at >= PHRASE) line(player, "The 'sheep' in Lumbridge wanted a secret phrase.", ln++, true)
        if (at == PHRASE) {
            line(player, "The !!Zoo penguin?? might tell me, for a !!raw cod?? or with", ln++)
            line(player, "some kind of magic.", ln++)
        }
        if (at >= PHRASE_KNOWN) line(player, "The phrase is 'Do not trust the walrus'.", ln++, true)
        if (at == PHRASE_KNOWN) line(player, "I should give it to the !!sheep?? in Lumbridge.", ln++)
        if (at == FARMER) line(player, "The sheep want me to investigate !!Fred the Farmer??, out of the suit.", ln++)
        if (at >= FARMER_DONE) line(player, "I talked to Fred the Farmer.", ln++, true)
        if (at == FARMER_DONE) line(player, "I should tell the !!sheep?? what I found.", ln++)
        if (at >= OUTPOST) {
            line(player, "The outpost is on the iceberg, under an avalanche. The", ln++, true)
            line(player, "password is 'cabbage'.", ln++, true)
        }
        if (at == OUTPOST) line(player, "I should tell !!Larry??, then greet the !!KGP Agent?? on the iceberg.", ln++)
        if (at == NEED_ID) line(player, "The agent wants !!ID??. Larry knows of a shifty pasta penguin.", ln++)
        if (at == NOODLE) line(player, "!!Noodle?? wants !!swamp tar?? and !!five feathers??.", ln++)
        if (at >= HAVE_ID) line(player, "Noodle sold me an ID card and a mission report.", ln++, true)
        if (at == HAVE_ID) line(player, "I should show the !!KGP Agent?? my ID.", ln++)
        if (at == ENTER || at == DEBRIEFED) {
            line(player, "I can enter the !!avalanche?? and be debriefed by the !!KGP Agent??", ln++)
            line(player, "in the room to the left, with all three mission reports.", ln++)
        }
        if (at >= AGILITY) line(player, "I was debriefed. They believed every word.", ln++, true)
        if (at == AGILITY) line(player, "I must finish the !!agility course?? and see the !!instructor??.", ln++)
        if (at >= ARMY) line(player, "I passed the physical and saw a penguin army drilling.", ln++, true)
        if (at == ARMY) line(player, "I should tell !!Larry?? on the iceberg.", ln++)
        if (at >= BARDS) line(player, "Larry thinks the war plans are in a secret room.", ln++, true)
        if (at == BARDS) {
            line(player, "The big doors in the outpost are guarded. Someone inside", ln++)
            line(player, "might know a way through.", ln++)
        }
        if (at == INSTRUMENTS) {
            line(player, "!!Ping?? and !!Pong?? want a !!cowbell?? (from a dairy cow) and", ln++)
            line(player, "!!penguin bongos?? (a mahogany plank on leather).", ln++)
        }
        if (at >= DOORS) line(player, "The bards' song drew the guard away from his booth.", ln++, true)
        if (at == DOORS) line(player, "The !!control panel?? by the big doors should open them.", ln++)
        if (at >= CAUGHT) line(player, "Pescaling Pax caught me in the war room and took my suit.", ln++, true)
        if (at == CAUGHT) line(player, "I must get past the !!Icelords?? and out of their cage.", ln++)
        if (at >= ESCAPED) line(player, "I escaped the Icelords' cage.", ln++, true)
        if (at == ESCAPED) line(player, "I should leave by the !!chasm?? and tell !!Larry?? on the iceberg.", ln++)
        if (at >= COMPLETE) {
            line(player, "I told Larry about the map and the little penguin figures.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    private fun greetingText(player: Player): String =
        emotes(player).joinToString(", ") { ColdWarIds.EMOTE_NAMES[it] }.ifEmpty { "a greeting" }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Cold War!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, ColdWarIds.CLOCKWORK_SUIT, 240)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "2,000 Crafting XP", ln++)
        drawReward(player, "5,000 Agility XP", ln++)
        drawReward(player, "1,500 Construction XP", ln++)
        drawReward(player, "Penguin suits and the agility course", ln++)
        drawReward(player, "Bongos and cowbells", ln++)
        rewardXP(player, Skills.CRAFTING, 2000.0)
        rewardXP(player, Skills.AGILITY, 5000.0)
        rewardXP(player, Skills.CONSTRUCTION, 1500.0)
        syncWorld(player)
    }

    override fun hasRequirements(player: Player) = REQUIRED_SKILLS.all { (skill, level) -> getStatLevel(player, skill) >= level }

    /** The quest starts at its own first config value, not the engine's default. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list and the cache's stage-drawn NPCs and objects read the quest's own varbits. */
    override fun updateVarps(player: Player) = syncWorld(player)

    override fun newInstance(`object`: Any?): Quest = this
}

package content.quest.dreammentor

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
 * - Interface 260 (Cyrisus's bank): the items are sent to child 42 (bank) and child 45 (chest) as plain interface
 *   containers (container id -1). Clicks are read from those children with `slot` = list index. The real client
 *   script (cs2 60 "Withdraw" / 61 "Deposit") was not decoded, so the items may not draw.
 * - Interface 521: info buttons 32/47/58 and text children 79/80, read from the cache's component strings.
 * - Interface 524: overlay texts children 1 and 2, used for "Cyrisus' Courage" and the %.
 * - Cave tiles: player in the mine at 2335,10345; just inside the room at 2341,10356; Cyrisus at 2346,10360 (the
 *   quest helper's tile).
 * - Dream tiles: player start 1822,5162; Cyrisus 1826,5162; the first fear at 1823,5149 (OSRS's spawn); the arena
 *   box 1808-1838 x 5137-5163.
 * - Crawl animation 844. Hammer animation 898, pestle animation 364.
 * - Cyrisus's attack animations: 422, 426, 711. His heal/vengeance animation: 4411, and spotanim 725 on the player.
 * - The Dream Mentor animations and spotanims are OSRS's gameval numbers (6280 to 6363, 1056 to 1075), taken to
 *   match 530 for 2007 content.
 * - Spirit +8 per good reply, health +5 per food, courage full at 200 damage dealt by the player.
 * - Spirit conversation menu title "Select an Option".
 */

/**
 * Dream Mentor (2007): a fallen adventurer lies in a cave off the Lunar Isle mine. Fed, talked round and dressed from his
 * own bank by 'Bird's-Eye' Jack, Cyrisus admits he is afraid of combat; the Oneiromancer's Potion of Shared Dreaming
 * takes him and the player into his dream, where four of his fears are fought one after another, and his thanks is
 * lunar knowledge: seven more spells.
 *
 * Built by the content README's method for a quest with no 2004 script: stages are the cache's own (varbit 3618, DREAM_PROG,
 * 2 to 26 while in progress and 28 complete, which the quest list reads), and so are the quest's other varbits
 * (RuneLite's gameval names them: health 3621, spirit 3622, armament 3623, Cyrisus's place 3634); dialogue is the OSRS
 * wiki transcript's word for word; ids and tiles are this world's cache and map; the bosses' numbers are the 2009 wiki's.
 */
@Initializable
class DreamMentor : Quest(Quests.DREAM_MENTOR, 139, 138, 2, VARP, PROG, 0, 2, PROG_COMPLETE) {

    companion object {
        const val VARP = 1003
        const val PROG = 3618
        const val PROG_COMPLETE = 28

        const val STARTED = 2      // "Yes.": the man's stats are on screen
        const val FEED_1 = 4       // health to 20
        const val TALK_1 = 6       // he opened his eyes: talk
        const val FEED_2 = 8       // health to 40
        const val TALK_2 = 10      // spirit to 32: he sits up and says his name
        const val FEED_3 = 12      // health to 70
        const val TALK_3 = 14      // spirit to 72: he stands
        const val ARMAMENT = 16    // armour from his bank, then health and spirit to 100
        const val RECOVERED = 18   // he told of his fear: "Ready?"
        const val ONEIROMANCER = 20 // he waits by the Oneiromancer
        const val DREAM = 24       // the Potion of Shared Dreaming, the brazier and the fight
        const val WON = 26         // the Illusive is stomped: back to the Oneiromancer
        const val COMPLETE = 100

        // the cache's varbits for the quest (gameval DREAM_*)
        const val VB_COMBATTYPE = 3619
        const val VB_HEALTH = 3621
        const val VB_SPIRIT = 3622
        const val VB_ARMAMENT = 3623
        const val VB_BANKER_INTRO = 3624
        const val VB_DREAM_SEEN = 3625
        const val VB_SPIRIT_QUES = 3626
        const val VB_LAMP_USED = 3632
        const val VB_DAMAGE = 3633
        const val VB_CYRISUS = 3634

        fun stage(player: Player) = getQuestStage(player, Quests.DREAM_MENTOR)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.DREAM_MENTOR, stage) }

        fun health(player: Player) = getVarbit(player, VB_HEALTH)
        fun spirit(player: Player) = getVarbit(player, VB_SPIRIT)
        fun armament(player: Player) = getVarbit(player, VB_ARMAMENT)
        fun setHealth(player: Player, v: Int) = setVarbit(player, VB_HEALTH, v.coerceIn(0, 100), true)
        fun setSpirit(player: Player, v: Int) = setVarbit(player, VB_SPIRIT, v.coerceIn(0, 100), true)
        fun setArmament(player: Player, v: Int) = setVarbit(player, VB_ARMAMENT, v.coerceIn(0, 100), true)

        /** How far his health may rise at a stage: the markers on the health bar. */
        fun healthCap(stage: Int, armed: Boolean) = when {
            stage <= FEED_1 -> 20
            stage <= FEED_2 -> 40
            stage <= TALK_3 -> 70
            armed -> 100
            else -> 70
        }

        /** How far his spirit may rise at a stage: the markers on the spirit bar. */
        fun spiritCap(stage: Int, armed: Boolean) = when {
            stage < TALK_1 -> 0
            stage <= FEED_2 -> 8
            stage <= FEED_3 -> 32
            stage <= TALK_3 -> 72
            armed -> 100
            else -> 72
        }

        /** Cyrisus's fighting style, read from the player's own (the quest helper's rule): 0 melee, 1 ranged, 2 magic. */
        fun combatType(player: Player): Int {
            val melee = player.skills.getStaticLevel(Skills.ATTACK) + player.skills.getStaticLevel(Skills.STRENGTH)
            val ranged = player.skills.getStaticLevel(Skills.RANGE) * 1.5
            val magic = player.skills.getStaticLevel(Skills.MAGIC) * 1.5
            return when {
                melee >= ranged && melee >= magic -> 0
                ranged > magic && ranged > melee -> 1
                else -> 2
            }
        }

        /** The cache's wrapper value for Cyrisus by the Oneiromancer (1 melee, 2 caster, 3 ranger); +3 at the brazier. */
        fun cyrisusForm(type: Int) = when (type) { 0 -> 1; 2 -> 2; else -> 3 }

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.LUNAR_DIPLOMACY) && isQuestComplete(player, Quests.EADGARS_RUSE) &&
                player.properties.currentCombatLevel >= 85

        /**
         * The seven Lunar spells Dream Mentor teaches (Monster Examine, Humidify, Hunter Kit, Stat Spy, Dream, Plank Make,
         * Spellbook Swap): castable by whoever finished the quest.
         * Throws like the spell listener's own checks, which abandons the cast.
         */
        fun spellGate(player: Player) {
            if (player.getAttribute("tablet-spell", false)) return
            if (isQuestComplete(player, Quests.DREAM_MENTOR)) return
            sendMessage(player, "You need to complete Dream Mentor to cast this spell.")
            throw IllegalStateException()
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to the !!fallen man?? in the", ln++)
            line(player, "small cave off the !!Lunar Isle mine??.", ln++)
            line(player, "I need to have completed:", ln++)
            line(player, "!!Lunar Diplomacy??", ln++, isQuestComplete(player, Quests.LUNAR_DIPLOMACY))
            line(player, "!!Eadgar's Ruse??", ln++, isQuestComplete(player, Quests.EADGARS_RUSE))
            line(player, "!!Level 85 Combat??", ln++, player.properties.currentCombatLevel >= 85)
            line(player, "and be able to defeat !!four powerful monsters?? without prayer.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "I found a man lying in a cave off the Lunar Isle mine.", ln++, true)
        if (at < ARMAMENT) {
            line(player, "He is badly hurt. I should improve his !!health??, with three", ln++)
            line(player, "kinds of !!food?? in turn, and his !!spirit??, by talking to him.", ln++)
            line(player, "The !!Inspect?? option shows how far he has to go.", ln++)
            line(player, "Health ${health(player)}%, spirit ${spirit(player)}%.", ln++)
        }
        if (at >= FEED_3) line(player, "His name is Cyrisus. Suqahs chased him into the cave.", ln++, true)
        if (at >= ARMAMENT) line(player, "Cyrisus is back on his feet.", ln++, true)
        if (at == ARMAMENT) {
            if (armament(player) < 100) {
                line(player, "He needs !!armour??: his friend at the !!Lunar Isle bank?? can let", ln++)
                line(player, "me into his account. A !!helmet, body, legs, boots and weapon??.", ln++)
            } else line(player, "He likes the armour I chose for him.", ln++, true)
            line(player, "His health and spirit must reach !!100%??: health ${health(player)}%,", ln++)
            line(player, "spirit ${spirit(player)}%.", ln++)
        }
        if (at >= RECOVERED) line(player, "Cyrisus is afraid of combat.", ln++, true)
        if (at == RECOVERED) line(player, "I should talk to !!Cyrisus?? once more before I leave.", ln++)
        if (at == ONEIROMANCER || at == ONEIROMANCER + 2) line(player, "I should speak to the !!Oneiromancer?? about !!Cyrisus??.", ln++)
        if (at >= DREAM) line(player, "The Oneiromancer will send us into his dream together.", ln++, true)
        if (at == DREAM) {
            line(player, "I need the !!Potion of Shared Dreaming??: her vial with !!water??,", ln++)
            line(player, "!!goutweed?? and a !!ground astral rune??. Then I light the", ln++)
            line(player, "!!brazier?? in the dream hall and talk to !!Cyrisus?? there.", ln++)
            line(player, "In the dream I must defeat his fears, without prayer.", ln++)
        }
        if (at >= WON) line(player, "We defeated his fears in the Dreamland.", ln++, true)
        if (at == WON) line(player, "I should go back to the !!Oneiromancer?? with Cyrisus.", ln++)
        if (at >= COMPLETE) {
            line(player, "Cyrisus passed some of his lunar knowledge on to me.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Dream Mentor!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, DreamItems.DREAMY_LAMP, 240)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "15,000 Hitpoints XP", ln++)
        drawReward(player, "10,000 Magic XP", ln++)
        drawReward(player, "A dreamy lamp", ln++)
        drawReward(player, "7 new Lunar spells", ln++)
        drawReward(player, "'Bird's-Eye' Jack's bank", ln++)
        rewardXP(player, Skills.HITPOINTS, 15000.0)
        rewardXP(player, Skills.MAGIC, 10000.0)
        addItemOrDrop(player, DreamItems.DREAMY_LAMP)
        setVarbit(player, VB_CYRISUS, 0, true)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    /** The quest starts at its own first value, not the engine's default. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list and the cache's wrappers (Jack at the bank, Cyrisus outside) read the quest's own varbit. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, PROG, if (stage >= COMPLETE) PROG_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

/** The quest's items (cache ids, named in dump.obj). */
object DreamItems {
    const val VIAL_EMPTY = 11151
    const val VIAL_WATER = 11152
    const val VIAL_HERB = 11153
    const val DREAM_POTION = 11154
    const val GROUND_ASTRAL = 11155
    const val ASTRAL_SHARDS = 11156
    const val DREAMY_LAMP = 11157
    const val CHEST = 11158
    const val ASTRAL_RUNE = 9075
    const val GOUTWEED = 3261
    const val HAMMER = 2347
    const val PESTLE = 233
    const val TINDERBOX = 590
    const val SEAL_OF_PASSAGE = 9083
}

/** The quest's people (cache ids: dump.npc; 432 to 434 are the dream's fighting Cyrisus by model). */
object DreamNpcs {
    const val LYING = 5893          // the fallen man, on the cave floor
    const val STANDING = 5894       // back on his feet, in his own clothes
    const val RANGER = 5895
    const val MELEE = 5896
    const val CASTER = 5897
    const val JACK = 5898           // 'Bird's-Eye' Jack, banker
    const val OUTSIDE = 5899        // wrapper by the Oneiromancer: varbit 3634 = 1 to 3
    const val AT_BRAZIER = 5900     // wrapper by the brazier: varbit 3634 = 4 to 6
    const val JACK_WRAPPER = 5901   // the bank's Jack: varbit 3618 = 16 to 28
    const val FIGHT_RANGER = 432
    const val FIGHT_MELEE = 433
    const val FIGHT_CASTER = 434
    const val INADEQUACY = 5902
    const val EVERLASTING = 5903
    const val UNTOUCHABLE = 5904
    const val ILLUSIVE = 5905
    const val DOUBT = 5906
    const val ILLUSIVE_HIDDEN = 5907
    const val ONEIROMANCER = 4511

    val CYRISUS = intArrayOf(LYING, STANDING, RANGER, MELEE, CASTER, OUTSIDE, AT_BRAZIER)
    val DRESSED = intArrayOf(MELEE, RANGER, CASTER)   // by combat type 0, 1, 2
    val FIGHTER = intArrayOf(FIGHT_MELEE, FIGHT_RANGER, FIGHT_CASTER)
}

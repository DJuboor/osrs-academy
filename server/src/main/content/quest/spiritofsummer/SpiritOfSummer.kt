package content.quest.spiritofsummer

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
 * - Ring NPCs 7976–7980: 5 "Spirit"s with their own ready anims 10027–10031, read as the five rings. The bound girl
 *   is 7963.
 * - Father's spirit 7987; Jallek's and Meranek's spirits 7990 and 7992.
 * - Real farm spirit spot (3240,3740), real village spirit spot (2991,3691), farm arrival (3233,3738).
 * - Realm farm positions: girl, father, farmhands, Summer in the cave (2839,4317), cave arrival (2835,4317).
 * - The Beast's beat corners. The portal edge box (2914–2976 × 4272–4324).
 * - Disc groups: wolf = 37752–37776 at 2953–2957 × 4307–4311, wyrm = 37777–37797 at 2944–2948, scorpion =
 *   37798–37806 at 2922–2924.
 * - Which realm portal pairs with the cemetery (2787,4330) and which with the axe hut (2786,4383).
 * - Animations:
 *   - Girl: wash 10032, eat 10033, clothes 10036, doll 10037 (skeleton 1628).
 *   - Beast: devour 10057, shove 10058, shocked 10059, break free 10065 (skeleton 2192).
 * - Graphics:
 *   - devour 1738 (named "corporal beast eats summoning creature")
 *   - shock 1740 ("thunder thingy")
 *   - soul 1737 (spot animation for the familiar given up on a disc)
 *   - cage 1744 ("cage made of light")
 * - Ground spawn tiles in the ruins and farm: walkability not checked.
 * - The crates that hold the seed (2998,3706) and the nails.
 * - Ghostly warrior stats and anims.
 * - Revenant ring bonus (1 in 4 second roll).
 * - The farm arrival is 3232,3737 (3233,3738 is not a tile to stand on).
 */

/**
 * Spirit of Summer (2008, RuneScape only). A little ghost at the abandoned farm in the Wilderness, north-west of Clan
 * Wars, pulls the player into the Spirit Realm. Her father has bound her in five rings and answers only in gestures;
 * freed, she is too weak to talk, and four wishes granted from the real world (water in the barrel, the mushrooms on
 * the hollow log, the mended wardrobe, a limpwurt grown over her doll) restore her as Summer Bonde. Her family is fed
 * on by the Spirit Beast: the altar under the farm wakes Jallek's discs, and three newly summoned familiars given up
 * on them shock the Beast until the elders can trap it. They say the player has only made it stronger. Summer gives
 * her mother's ring, and the Beast breaks free. Summer's End follows.
 *
 * Built by the content README's method. Dialogue is the RuneScape wiki transcript, word for word
 * (`archive/online/rs/transcripts-quests/Transcript_Spirit of Summer.wikitext`); stages are the cache's own varbit 5032
 * (varp 1271, complete at 80: the quest list's clientscript), whose values also switch the village girl (NPC 7985:
 * 15, 20, 25, 30, 35) and the Goth leprechaun (8001: 80). The wishes are the cache's own varbits 5037-5040, the realm
 * trapdoor 5043, the altar's slots 5044, the ring's portals 5046 and the farm's portal 5071.
 */
@Initializable
class SpiritOfSummer : Quest(Quests.SPIRIT_OF_SUMMER, 155, 154, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1271
        const val VARBIT = 5032
        const val VARBIT_COMPLETE = 80

        const val FOLLOW = 5        // accepted: follow her into the Spirit Realm
        const val RINGS = 10        // in the realm: her father has her in five rings
        const val FREED = 15        // the rings are gone: she wants water in the barrel to wash
        const val WASHED = 20       // she wants something to eat
        const val FED = 25          // she wants clean clothes from the wardrobe
        const val DRESSED = 30      // she wants her doll from under the dead limpwurt
        const val DOLL = 35         // she can talk: come to the farm
        const val SUMMER = 40       // Summer at the farm: brought up to speed
        const val HELPING = 50      // agreed to help: wake the discs at the altar
        const val DISCS = 55        // the discs are awake: the wolf disc
        const val WOLF = 60         // the Beast shocked once: the desert wyrm disc
        const val WYRM = 65         // twice: the spirit scorpion disc
        const val TRAPPED = 70      // the elders hold the Beast: talk to them
        const val ELDERS_GONE = 75  // the elders have spoken: Summer's ring
        const val COMPLETE = 100

        // The cache's own sub-state varbits on varp 1271/1272 (dump.varbit, dump.loc multiloc lines)
        const val VB_BARREL = 5037      // 1: the real barrel emptied, the realm barrel full
        const val VB_LOG = 5038         // 1: the real log picked, the realm log full of mushrooms
        const val VB_WARDROBE = 5039    // 1: the real wardrobe mended, the realm wardrobe open
        const val VB_PATCH = 5040       // 1: the realm's dead limpwurt gone (a limpwurt grows in the real patch)
        const val VB_TRAPDOOR = 5043    // 1: the realm trapdoor open
        const val VB_ALTAR = 5044       // bones placed + 6 with the skull
        const val VB_PORTALS = 5046     // 1: the ring's portals show
        const val VB_FARM_PORTAL = 5071 // 1: the farm's portal shows

        const val ATTR_TALKED_FREED = "/save:sos:freed-talk"
        const val ATTR_ASKED_WHO = "/save:sos:asked-who"
        const val ATTR_REFUSED = "/save:sos:refused"
        const val ATTR_DISC_TALK = "/save:sos:disc-talk"
        const val ATTR_DISC_DOUBT = "/save:sos:disc-doubt"
        const val ATTR_DISC_REFUSED = "/save:sos:disc-refused"
        const val ATTR_BEAST_SEEN = "/save:sos:beast-seen"

        fun stage(player: Player) = getQuestStage(player, Quests.SPIRIT_OF_SUMMER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SPIRIT_OF_SUMMER, stage) }
        fun ghostspeak(player: Player) = inEquipment(player, Items.GHOSTSPEAK_AMULET_552) || inEquipment(player, Items.GHOSTSPEAK_AMULET_4250)
        fun name(player: Player) = player.username.replaceFirstChar { it.uppercase() }

        /** The Goth leprechaun and his patch: the quest's reward. */
        fun gothOpen(player: Player) = isQuestComplete(player, Quests.SPIRIT_OF_SUMMER)
        /** The Wilderness flower patch: from the doll wish on, and for whoever has the leprechaun. */
        fun patchOpen(player: Player) = stage(player) >= DRESSED || gothOpen(player)

        fun meetsRequirements(player: Player) = isQuestComplete(player, Quests.THE_RESTLESS_GHOST) &&
            hasLevelStat(player, Skills.CONSTRUCTION, 40) && hasLevelStat(player, Skills.FARMING, 26) &&
            hasLevelStat(player, Skills.PRAYER, 35) && hasLevelStat(player, Skills.SUMMONING, 19)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = getStage(player)
        if (s == 0) {
            line(player, "I can start this quest by speaking to the !!little ghost?? at the", ln++)
            line(player, "!!abandoned farm?? in the !!Wilderness??, north-west of !!Clan Wars??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 40 Construction", ln++, hasLevelStat(player, Skills.CONSTRUCTION, 40))
            line(player, "Level 26 Farming", ln++, hasLevelStat(player, Skills.FARMING, 26))
            line(player, "Level 35 Prayer", ln++, hasLevelStat(player, Skills.PRAYER, 35))
            line(player, "Level 19 Summoning", ln++, hasLevelStat(player, Skills.SUMMONING, 19))
            line(player, "To have completed !!The Restless Ghost??", ln++, isQuestComplete(player, Quests.THE_RESTLESS_GHOST))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "A little ghost at the abandoned farm wanted me to go with her.", ln++, s > FOLLOW)
        if (s == FOLLOW) line(player, "I should talk to her again and let her take me where she wants.", ln++)
        if (s >= RINGS) {
            line(player, "She took me into a !!Spirit Realm??, where a man's spirit had", ln++, s > RINGS)
            line(player, "trapped her in !!rings??. He only answers in !!gestures??.", ln++, s > RINGS)
        }
        if (s == RINGS) line(player, "If I answer each of his gestures, the rings may disappear.", ln++)
        if (s >= FREED) line(player, "The girl is free, but too weak to talk. She took me to a village.", ln++, s > FREED)
        if (s == FREED) line(player, "She wants to !!wash??: the barrel by her is empty in her realm.", ln++)
        if (s == WASHED) line(player, "She is !!hungry??. Something by the statue might do.", ln++)
        if (s == FED) line(player, "She needs clean clothes from the !!wardrobe?? she cannot open.", ln++)
        if (s == DRESSED) line(player, "Her !!doll?? is stuck under a dead !!limpwurt?? plant.", ln++)
        if (s >= DOLL) line(player, "Each wish I granted in the real world strengthened her.", ln++, s > DOLL)
        if (s == DOLL) line(player, "She can talk now: I should speak to her again.", ln++)
        if (s >= SUMMER) line(player, "Her name is !!Summer Bonde??. She took me back to the farm.", ln++, s > SUMMER)
        if (s == SUMMER) line(player, "I should talk to Summer about what is going on.", ln++)
        if (s >= HELPING) line(player, "A !!Spirit Beast?? feeds on her family's souls. I agreed to help.", ln++, s > HELPING)
        if (s == HELPING) {
            line(player, "The !!altar?? under the farm must feed on a !!skull?? and five", ln++)
            line(player, "!!bones?? to wake Jallek's discs.", ln++)
        }
        if (s >= DISCS && s < TRAPPED) {
            line(player, "The discs channel newly summoned souls. I must summon a", ln++)
            line(player, "familiar on each disc and dismiss it when the Beast steps on:", ln++)
            line(player, "!!spirit wolf??", ln++, s > DISCS)
            if (s >= WOLF) line(player, "!!desert wyrm??", ln++, s > WOLF)
            if (s >= WYRM) line(player, "!!spirit scorpion??", ln++, s > WYRM)
        }
        if (s >= TRAPPED) line(player, "The three elders trapped the Beast on the last disc.", ln++, s > TRAPPED)
        if (s == TRAPPED) line(player, "The elders want to talk to me.", ln++)
        if (s == ELDERS_GONE) line(player, "Summer has something for me, if I have room for it.", ln++)
        if (s >= COMPLETE) {
            line(player, "The elders say I only made the Beast stronger. Summer gave me", ln++, true)
            line(player, "her mother's ring before the Beast broke loose.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, s >= COMPLETE)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Spirit of Summer!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.JENNICAS_RING_13566, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "7,500 Construction XP", ln++)
        drawReward(player, "5,000 Prayer XP", ln++)
        drawReward(player, "2,000 Farming XP", ln++)
        drawReward(player, "1,000 Summoning XP", ln++)
        drawReward(player, "Jennica's ring", ln++)
        drawReward(player, "The Spirit Realm to explore", ln++)
        rewardXP(player, Skills.CONSTRUCTION, 7500.0)
        rewardXP(player, Skills.PRAYER, 5000.0)
        rewardXP(player, Skills.FARMING, 2000.0)
        rewardXP(player, Skills.SUMMONING, 1000.0)
        setVarbit(player, VB_PORTALS, 1, true)
        setVarbit(player, VB_LOG, 0, true)
        setVarbit(player, VB_ALTAR, 0, true)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, FOLLOW)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val s = stage(player)
        setVarbit(player, VARBIT, if (s >= COMPLETE) VARBIT_COMPLETE else s, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

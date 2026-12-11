package content.quest.greatbrainrobbery

import content.data.Quests
import content.quest.recipefordisaster.Guest
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Blessing spotanim 1177 and Mi-Gor's departure spotanim 1576: no named spotanim for either in gameval or the
 *   cache dumps.
 * - Climb anims 827/828 and build anim 3676 (the house's).
 * - Landing tiles (entrance 3786,9254; water 3787/3828,9254,1; exit 3829,9254; secret room 3818,2844; basement
 *   3788,9226; granary 3788,2826; ship 3803,2873 z0/z1; Harmony arrival 3785,2824; Mos 3682,2963) from a clipping
 *   probe of the cache, not from a source.
 * - Deck keg/tinderbox tiles (3806,2874,1 / 3806,2872,1): walkable deck tiles, the OSRS tiles were not found
 *   locally.
 * - Barrelchest: slam after 4 ticks out of reach, 12-tile reach of the shock, 1 + hit/10 prayer points and 1 Defence
 *   a hit, prayers off on 1 in 4 hits; HP set to 134 over npc_configs' 285.
 * - Prayer book cure cost (up to 10 points, partial cure below that).
 * - The follower refusal line ("You cannot take your follower diving with you.") is mine; the pull-statue and other
 *   messages are the transcript's.
 */

/**
 * The Great Brain Robbery (2007): Mi-Gor's zombie pirates have swapped the brains of the monks of Harmony Island into
 * zombie bodies. The player spies on the pirates through a flooded tunnel, wards the granary against their sleeping
 * gas with an Edgeville prayer book, smuggles Dr Fenkenstrain off his castle in a crate of wooden cats, blows the
 * monastery doors open for the surgical tools and finally fights Mi-Gor's Barrelchest.
 *
 * Built by the content README's method without a 2004 script: stages and checks are the OSRS quest helper's, dialogue is the
 * OSRS wiki transcript's word for word, ids are this cache's (the quest's config is varp 980, its flags are varbits
 * 3383-3411 on varps 981 and 982, read from server/dumps/530/config and named by RuneLite's gameval). This engine reads any
 * stage of 100 or more as complete and varp 980 runs to 130 (complete), so a stage here is half the config value and
 * complete is 100; the varp is sent as the config value.
 */
@Initializable
class GreatBrainRobbery : Quest(Quests.THE_GREAT_BRAIN_ROBBERY, 135, 134, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 980
        const val VARP_COMPLETE = 130

        const val STARTED = 5           // config 10. On Harmony: find out what the pirates plan (the statue, the flooded tunnel, the peephole)
        const val SPIED = 10            // 20. heard Mi-Gor through the peephole: tell Brother Tranquility
        const val GET_BOOK = 15         // 30. fetch the abbot's prayer book from the Edgeville Monastery
        const val GASSED = 20           // 40. back on Harmony, the gas is out: recite the prayer
        const val WARDED = 25           // 50. the granary is warded: talk to Brother Tranquility
        const val FETCH_FENK = 30       // 60. bring Dr Fenkenstrain (BRAIN_FENK_PUZZLE and BRAIN_CRATE track the crate)
        const val FENK_ARRIVED = 35     // 70. the crate is shipped: see the doctor in the windmill basement
        const val GET_TOOLS = 40        // 80. the doctor wants a clamp, tongs, three bell jars, thirty staples and a hammer
        const val DOOR_BLOWN = 45       // 90. the monastery doors are blown in
        const val OPERATED = 50         // 100. the brains are back: talk to Brother Tranquility
        const val CONFRONT = 55         // 110. confront Mi-Gor in the monastery
        const val BARRELCHEST_DEAD = 60 // 120. tell Brother Tranquility
        const val COMPLETE = 100        // 130

        // Varbits (server/dumps/530/config/dump.varbit; names from RuneLite's VarbitID)
        const val VB_INTRO = 3383       // 1 heard him out, 2 agreed
        const val VB_FLOOD = 3384       // found the tunnel flooded
        const val VB_STEPS = 3385       // 1: the broken underwater steps are repaired (stairs 22370)
        const val VB_READ = 3386        // read the prayer book
        const val VB_WORDS = 3387       // Tranquility admitted the words he forgot
        const val VB_FENK = 3388        // 1 Fenkenstrain mid-chat, 2 agreed, 3 Rufus agreed
        const val VB_DOOR_MESSAGE = 3389
        const val VB_CRATE = 3390       // crate 22489: 1 spot, 2 walls, 3 bottom, 4 cats, 5 doctor inside, 6 sent
        const val VB_HARMLESS_CRATE = 3391
        const val VB_CATS = 3392        // wooden cats in the crate, 0..10
        const val VB_BARREL = 3393      // door 22119: 0 shut, 1 barred, 2 keg, 3 fuse, 4 crumbling, 5 gone
        const val VB_FUSE_1 = 3394      // fuse trail 22? (BRAIN_MULTI_FUSE_1)
        const val VB_FUSE_2 = 3395
        const val VB_CLAMP = 3396
        const val VB_TONGS = 3397
        const val VB_HAMMER = 3398
        const val VB_JARS = 3399        // 0..3
        const val VB_STAPLES = 3400     // 0..30
        const val VB_STATUE = 3401      // statue 22355: 0 standing, 1 moving, 2 moved (hole)
        const val VB_SECRET_WALL = 3404 // 0 whole, 1 crumbling, 2 broken (the Barrelchest's way out)
        const val VB_MONKS = 3407       // 1: brains back in their own bodies
        const val VB_OPERATION = 3408
        const val VB_LAMP_USED = 3409
        const val VB_WALLBREAKER = 3410 // seen the Barrelchest
        const val VB_BLESSED = 3411

        const val JARS_NEEDED = 3
        const val STAPLES_NEEDED = 30
        const val CATS_NEEDED = 10

        /** Harmony Island, all planes (the quest helper's zone), and the granary that the prayer wards. */
        val HARMONY = ZoneBorders(3771, 2813, 3840, 2881, 0, false)
        val GRANARY = ZoneBorders(3783, 2822, 3790, 2829)
        val MOS_ARRIVE: Location = Location.create(3682, 2963, 0)
        val HARMONY_ARRIVE: Location = Location.create(3785, 2824, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.THE_GREAT_BRAIN_ROBBERY)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.THE_GREAT_BRAIN_ROBBERY, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun setVb(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)

        fun configValue(stage: Int) = if (stage >= COMPLETE) VARP_COMPLETE else stage * 2

        /** The gas covers the island from the moment it is released until Mi-Gor is gone. */
        fun gassed(player: Player) = stage(player) in GASSED until COMPLETE
        fun wearingDivingGear(player: Player) = BrainItems.wearingDivingGear(player)

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.CREATURE_OF_FENKENSTRAIN) && isQuestComplete(player, Quests.CABIN_FEVER) &&
                Guest.PETE.freed(player) &&
                getStatLevel(player, Skills.CRAFTING) >= 16 && getStatLevel(player, Skills.CONSTRUCTION) >= 30 &&
                getStatLevel(player, Skills.PRAYER) >= 50
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val at = getStage(player)
        if (at == 0) {
            line(player, "I can start this quest by speaking to !!Brother Tranquility?? on", ln++)
            line(player, "!!Mos Le'Harmless??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "!!Creature of Fenkenstrain?? completed", ln++, isQuestComplete(player, Quests.CREATURE_OF_FENKENSTRAIN))
            line(player, "!!Cabin Fever?? completed", ln++, isQuestComplete(player, Quests.CABIN_FEVER))
            line(player, "!!Pirate Pete?? freed in !!Recipe for Disaster??", ln++, Guest.PETE.freed(player))
            line(player, "!!Level 16 Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 16)
            line(player, "!!Level 30 Construction??", ln++, getStatLevel(player, Skills.CONSTRUCTION) >= 30)
            line(player, "!!Level 50 Prayer??", ln++, getStatLevel(player, Skills.PRAYER) >= 50)
            line(player, "and to be able to defeat a !!level 170 Barrelchest??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Brother Tranquility, a monk in a zombie's body, took me to", ln++, at > STARTED)
        line(player, "Harmony Island, where zombie pirates have swapped the", ln++, at > STARTED)
        line(player, "monks' brains into zombie bodies.", ln++, at > STARTED)
        if (at == STARTED) {
            line(player, "I should pull the !!statue?? in the garden and use the secret", ln++)
            line(player, "tunnel to find out what the pirates are planning. The tunnel", ln++)
            line(player, "is flooded, so I'll need my !!diving gear??.", ln++)
        }
        if (at >= SPIED) line(player, "Through a peephole I heard Mi-Gor plan to gas the granary.", ln++, at > SPIED)
        if (at == SPIED) line(player, "I must warn !!Brother Tranquility?? at once.", ln++)
        if (at == GET_BOOK) {
            line(player, "Brother Tranquility wants the !!prayer book?? an abbot wrote, kept", ln++)
            line(player, "in the !!Edgeville Monastery??. I'll need a !!holy symbol?? to use it.", ln++)
        }
        if (at >= GASSED) line(player, "I brought the prayer book back to Harmony.", ln++, at > GASSED)
        if (at == GASSED) line(player, "The gas is out! I must !!recite the prayer?? wearing a !!holy symbol??.", ln++)
        if (at >= WARDED) line(player, "The prayer warded the granary against the gas.", ln++, at > WARDED)
        if (at == WARDED) line(player, "I should talk to !!Brother Tranquility?? again.", ln++)
        if (at == FETCH_FENK) {
            val fenk = getVarbit(player, VB_FENK)
            val crate = getVarbit(player, VB_CRATE)
            line(player, "The monks want !!Dr Fenkenstrain?? to put their brains back.", ln++, fenk >= 2)
            if (fenk < 2) line(player, "He hides at the top of his !!castle?? from the werewolves.", ln++)
            if (fenk == 2) line(player, "He'll come if I smuggle him past the werewolves: !!Rufus?? in !!Canifis??", ln++)
            if (fenk == 2) line(player, "ships meat crates. I should wear my !!Ring of Charos??.", ln++)
            if (fenk >= 3 && crate < 5) {
                line(player, "Rufus will ship a 'crate of cats'. I must build the !!crate?? by the", ln++)
                line(player, "doctor (6 crate parts, 20 nails, a hammer), give it a !!false bottom??", ln++)
                line(player, "(4 planks, 8 nails) and fill it with !!10 wooden cats??.", ln++)
                line(player, "Then I blow the !!wolf whistle?? wearing the Ring of Charos.", ln++)
            }
            if (crate >= 5) line(player, "Rufus passed the crate. I must paste the !!shipping order?? on it.", ln++)
        }
        if (at >= FENK_ARRIVED) line(player, "The crate, with the doctor inside, was sent to Harmony.", ln++, at > FENK_ARRIVED)
        if (at == FENK_ARRIVED) line(player, "I should see !!Dr Fenkenstrain?? in the windmill !!basement??.", ln++)
        if (at in GET_TOOLS until OPERATED) {
            line(player, "The doctor needs a !!cranial clamp??, !!brain tongs??, !!3 bell jars??,", ln++)
            line(player, "!!30 skull staples?? and a !!hammer??. The sorebones in the monastery", ln++)
            line(player, "have them, but its doors are sealed. The ship has gunpowder.", ln++)
            line(player, "I must keep my diving gear on outside the granary.", ln++)
        }
        if (at >= OPERATED) line(player, "Dr Fenkenstrain put the monks' brains back.", ln++, at > OPERATED)
        if (at == OPERATED) line(player, "I should see how !!Brother Tranquility?? is feeling.", ln++)
        if (at == CONFRONT) line(player, "I must confront !!Mi-Gor?? in the !!monastery??.", ln++)
        if (at >= BARRELCHEST_DEAD) line(player, "I defeated Mi-Gor's Barrelchest; Mi-Gor slipped away.", ln++, at > BARRELCHEST_DEAD)
        if (at == BARRELCHEST_DEAD) line(player, "I should tell !!Brother Tranquility??.", ln++)
        if (at >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Great Brain Robbery!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, BrainItems.BROKEN_ANCHOR, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "6,000 Prayer XP", ln++)
        drawReward(player, "3,000 Crafting XP", ln++)
        drawReward(player, "2,000 Construction XP", ln++)
        drawReward(player, "A blessed lamp", ln++)
        drawReward(player, "The Barrelchest anchor", ln++)
        drawReward(player, "The prayer book", ln++)
        rewardXP(player, Skills.PRAYER, 6000.0)
        rewardXP(player, Skills.CRAFTING, 3000.0)
        rewardXP(player, Skills.CONSTRUCTION, 2000.0)
        addItemOrDrop(player, BrainItems.BLESSED_LAMP)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    /** The quest starts at its own first config value, not the engine's default. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The quest list, Brother Tranquility's and Dr Fenkenstrain's wrappers read varp 980 itself. */
    override fun updateVarps(player: Player) {
        setVarp(player, VARP, configValue(stage(player)), true)
        // shipped to Harmony: the castle's Fenkenstrain (1669, shown only at Creature of Fenkenstrain's config 8) is gone
        if (stage(player) >= FENK_ARRIVED && isQuestComplete(player, Quests.CREATURE_OF_FENKENSTRAIN)) setVarp(player, 399, 9, true)
    }

    override fun reset(player: Player) {
        for (vb in intArrayOf(VB_INTRO, VB_FLOOD, VB_STEPS, VB_READ, VB_WORDS, VB_FENK, VB_DOOR_MESSAGE, VB_CRATE, VB_HARMLESS_CRATE,
                VB_CATS, VB_BARREL, VB_FUSE_1, VB_FUSE_2, VB_CLAMP, VB_TONGS, VB_HAMMER, VB_JARS, VB_STAPLES, VB_STATUE,
                VB_SECRET_WALL, VB_MONKS, VB_OPERATION, VB_LAMP_USED, VB_WALLBREAKER, VB_BLESSED)) setVb(player, vb, 0)
        setVarp(player, VARP, 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

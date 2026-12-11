package content.quest.rumdeal

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Pete's bottle swing: animation 422 (human punch); no named bottle-swing sequence found. Player unconscious 838,
 *   get up 534.
 * - Donnie drinking: 1327 (human drinking) on a zombie model.
 * - Rake 2273, dibber 2291, herb pick 2282, lever pull 2140 (the engine's usual farming/lever ids); lever object
 *   anim 2808 (PRESS_PRESS).
 * - Brewer 1-8 of the transcript mapped to ids 2851-2858 in order.
 * - Swab taunt/insult N mapped to ids 2843-2848 in order.
 * - Gate side for Luke: read from DoorActionHandler.getEndLocation; crossing tiles 2120,5097 <-> 2120,5099 assumed.
 * - Arrival tiles: wake 2145,5107,1; island landing 2161,5113,1; dock 3680,3536,0.
 * - Evil spirit lifetime 300 ticks (no source gives one).
 * - The island landing is 2162,5113,1 (2161,5113 is not a tile to stand on).
 */

/**
 * Rum Deal (2005): Pirate Pete knocks you out with a bottle and rows you to Braindeath Island, where Captain
 * Braindeath's 'rum' brewery is besieged by Captain Donnie's zombie pirates. Grow blindweed past the zombie swabs,
 * fetch stagnant water from the volcano past 50% Luke, pressurise five sluglings, banish the evil spirit from the
 * brewing controls with a wrench Davey blesses, add a fever spider's body, and serve the swill to Donnie.
 *
 * Built by the content README's method. No 2004 script exists (the quest is from October 2005): the step order, the varbit
 * values and the requirements are the OSRS quest helper's, every line of dialogue is the OSRS wiki's transcript
 * (`archive/online/osrs/transcripts-quests/Transcript_Rum Deal.wikitext` and its NPC transcripts), ids and tiles are
 * this cache's and the OSRS spawn list's. The stage numbers are the quest's own config values (varp 600, which the
 * quest list reads as complete above 18), so journal, guide and helper share them.
 *
 * Varp 601 carries the island's state: varbit 1366 the blindweed patch (0-2 weeds, 3 raked, 4 growing, 5 grown),
 * varbit 1354 the sea creatures in the pressure barrel (5 shows the lever ready), varbit 1355 the brewing controls
 * (0 still, 1 possessed, 2 brewing), varbits 1359-1364 the six zombie swabs a player has intimidated.
 */
@Initializable
class RumDeal : Quest(Quests.RUM_DEAL, 107, 106, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 600
        const val VARP_COMPLETE = 19

        const val STARTED = 1            // agreed to help Pete; waiting for him to take you
        const val ON_ISLAND = 2          // knocked out and rowed over: talk to Captain Braindeath
        const val GROW_BLINDWEED = 3     // Braindeath gave the seed
        const val PLANTED = 4            // the seed is in the patch
        const val PICKED = 5             // blindweed picked: show Braindeath
        const val SHOWN_BLINDWEED = 6    // Braindeath: shove it in the intake hopper
        const val BLINDWEED_IN = 7       // blindweed in the hopper
        const val FETCH_WATER = 8        // Braindeath: stagnant water from the volcano
        const val HAVE_WATER = 9         // a bucket of stagnant water scooped
        const val WATER_IN = 10          // water in the hopper
        const val FETCH_SLUGS = 11       // Braindeath: five sluglings, pressurised
        const val PRESSURISED = 12       // the lever is pulled
        const val FIGHT_SPIRIT = 13      // Braindeath gave the wrench: get it blessed, smite the controls
        const val SPIRIT_BANISHED = 14   // the evil spirit is beaten
        const val FETCH_SPIDER = 15      // Braindeath: a fever spider's body
        const val SPIDER_IN = 16         // the body is in the hopper
        const val SERVE_DONNIE = 17      // the brew is done: take a bucket of it to Captain Donnie
        const val DONNIE_DRANK = 18      // Donnie drank it and named Rabid Jack: back to Braindeath
        const val COMPLETE = 100

        // varp 601's varbits (see the class note)
        const val VARBIT_PATCH = 1366
        const val VARBIT_BARREL = 1354
        const val VARBIT_CONTROLS = 1355
        const val VARBIT_SWAB_FIRST = 1359

        /** Which of Pete's two refusals the player last gave (the second visit's greeting differs). */
        const val ATTR_ASKED_REWARD = "/save:rumdeal:asked-reward"
        /** When the blindweed seed went in (ms): it grows in five minutes. */
        const val ATTR_PLANTED_AT = "/save:rumdeal:planted-at"

        val ISLAND = ZoneBorders(2110, 5054, 2178, 5185) // every floor
        val SPIDER_ROOM = ZoneBorders(2138, 5091, 2164, 5106, 0, true) // the basement floor only
        /** Where Pete's victims wake: the captain's room on the brewery's first floor. */
        val WAKE_UP: Location = Location.create(2145, 5107, 1)
        /** Pete's own landing on the island, and his dock north of Port Phasmatys. */
        val ISLAND_LANDING: Location = Location.create(2162, 5113, 1) // tile: 2161,5113 is not a tile to stand on
        val DOCK: Location = Location.create(3680, 3536, 0)

        val SEA_CREATURES = intArrayOf(Items.SLUGLINGS_6715, Items.KARAMTHULHU_6716, Items.KARAMTHULHU_6717)
        val SLAYER_GLOVES = intArrayOf(Items.SLAYER_GLOVES_6708, Items.SLAYER_GLOVES_6720)
        /** The quest's own items: none of them outlives the quest but the holy wrench. */
        val QUEST_ITEMS = intArrayOf(Items.BLINDWEED_SEED_6710, Items.BLINDWEED_6711, Items.BUCKET_OF_WATER_6712,
            Items.WRENCH_6713, Items.SLUGLINGS_6715, Items.KARAMTHULHU_6716, Items.KARAMTHULHU_6717,
            Items.FEVER_SPIDER_BODY_6718, Items.UNSANITARY_SWILL_6719)

        fun stage(player: Player) = getQuestStage(player, Quests.RUM_DEAL)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.RUM_DEAL, stage) }
        fun onIsland(player: Player) = inBorders(player, ISLAND)
        fun wearingSlayerGloves(player: Player) = anyInEquipment(player, *SLAYER_GLOVES)

        /** Pete takes anyone who has started the quest, and any account the quest's soft gate already let in. */
        fun mayTravel(player: Player) = stage(player) >= ON_ISLAND || hasRequirement(player, Quests.RUM_DEAL, false)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Pirate Pete?? on the dock", ln++)
            line(player, "north of !!Port Phasmatys??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Level 42 Crafting??", ln++, hasLevelStat(player, Skills.CRAFTING, 42))
            line(player, "!!Level 50 Fishing??", ln++, hasLevelStat(player, Skills.FISHING, 50))
            line(player, "!!Level 40 Farming??", ln++, hasLevelStat(player, Skills.FARMING, 40))
            line(player, "!!Level 47 Prayer??", ln++, hasLevelStat(player, Skills.PRAYER, 47))
            line(player, "!!Level 42 Slayer??", ln++, hasLevelStat(player, Skills.SLAYER, 42))
            line(player, "To have completed !!Zogre Flesh Eaters??", ln++, isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS))
            line(player, "To have completed !!Priest in Peril??", ln++, isQuestComplete(player, Quests.PRIEST_IN_PERIL))
            line(player, "To be able to defeat a !!level 150?? monster", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage == STARTED) {
            line(player, "!!Pirate Pete?? on the dock north of !!Port Phasmatys?? wants a", ln++)
            line(player, "brave adventurer to win back his family sword from the", ln++)
            line(player, "demon !!Barrelor??. I should tell him I'll help.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I agreed to help Pirate Pete, and woke up on Braindeath", ln++, true)
        line(player, "Island with a lump on my head.", ln++, true)
        ln++
        if (stage == ON_ISLAND) {
            line(player, "I should talk to !!Captain Braindeath?? about what is going on.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Captain Braindeath's 'rum' brewery is besieged by zombie", ln++, true)
        line(player, "pirates. He wants their captain drunk enough to stop.", ln++, true)
        ln++
        if (stage < PICKED) {
            line(player, "I need to grow some !!Blindweed?? in the one patch the zombies", ln++)
            line(player, "left, south of the brewery. There are tools in the cupboard", ln++)
            line(player, "in the !!basement??. I can !!intimidate?? the !!zombie swabs??.", ln++)
            if (stage == PLANTED) line(player, "I've planted the seed. It should be grown in a few minutes.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage < BLINDWEED_IN) {
            line(player, "I have grown some Blindweed. I should take it to !!Captain??", ln++)
            line(player, "!!Braindeath?? and put it in the !!intake hopper?? upstairs.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I put Blindweed into the brewery's intake hopper.", ln++, true)
        if (stage == BLINDWEED_IN) {
            line(player, "I should ask !!Captain Braindeath?? what comes next.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage < WATER_IN) {
            line(player, "I need a bucket of !!stagnant water?? from the lake on the", ln++)
            line(player, "!!volcano?? to the north, past the lookout !!50% Luke??, and pour", ln++)
            line(player, "it into the !!hopper??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I poured stagnant water into the hopper.", ln++, true)
        if (stage == WATER_IN) {
            line(player, "I should ask !!Captain Braindeath?? what comes next.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage == FETCH_SLUGS) {
            line(player, "I need to catch five !!sea creatures?? with a !!fishbowl and net??,", ln++)
            line(player, "put them in the !!pressure barrel?? in the attic and pull the", ln++)
            line(player, "!!pressure lever??.", ln++)
            line(player, "In the barrel: " + getVarbit(player, VARBIT_BARREL).coerceAtMost(5) + " of 5.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I pressurised five sea creatures.", ln++, true)
        if (stage == PRESSURISED) {
            line(player, "I should ask !!Captain Braindeath?? what comes next.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage == FIGHT_SPIRIT) {
            line(player, "The brewing equipment is possessed. I need !!Davey?? to bless", ln++)
            line(player, "the !!wrench?? the captain gave me, then use it on the !!brewing??", ln++)
            line(player, "!!controls?? and defeat the !!Evil Spirit??.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I banished the Evil Spirit from the brewing controls.", ln++, true)
        if (stage == SPIRIT_BANISHED) {
            line(player, "I should ask !!Captain Braindeath?? what comes next.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage == FETCH_SPIDER) {
            line(player, "I need the body of a !!Fever Spider?? from the !!basement??, put", ln++)
            line(player, "in the !!hopper??. !!Slayer gloves?? will keep me from catching", ln++)
            line(player, "their disease.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "I put a Fever Spider's body into the hopper.", ln++, true)
        if (stage == SPIDER_IN) {
            line(player, "I should ask !!Captain Braindeath?? what comes next.", ln++)
            limitScrolling(player, ln, false); return
        }
        if (stage == SERVE_DONNIE) {
            line(player, "The 'rum' is brewed. I need to fill a !!bucket?? at the !!output??", ln++)
            line(player, "!!tap?? and give it to !!Captain Donnie?? south of the brewery.", ln++)
            limitScrolling(player, ln, false); return
        }
        line(player, "Captain Donnie drank the 'rum', and let slip that Rabid Jack", ln++, true)
        line(player, "sent him.", ln++, true)
        if (stage == DONNIE_DRANK) {
            line(player, "I should tell !!Captain Braindeath??.", ln++)
            limitScrolling(player, ln, false); return
        }
        ln++
        line(player, "The zombies are legless, and the brewers are staying to keep", ln++, true)
        line(player, "the 'rum' flowing.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        for (item in QUEST_ITEMS) removeAll(player, item, core.api.Container.INVENTORY)
        setVarbit(player, VARBIT_CONTROLS, 0, true)
        setInterfaceText(player, "You have completed Rum Deal!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.HOLY_WRENCH_6714, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "7,000 Fishing XP", ln++)
        drawReward(player, "7,000 Prayer XP", ln++)
        drawReward(player, "7,000 Farming XP", ln++)
        drawReward(player, "A holy wrench", ln++)
        drawReward(player, "Access to Braindeath Island", ln++)
        rewardXP(player, Skills.FISHING, 7000.0)
        rewardXP(player, Skills.PRAYER, 7000.0)
        rewardXP(player, Skills.FARMING, 7000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    /** Pete takes anyone who has finished both quests; levels short of the requirements only draw a warning (transcript). */
    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS) && isQuestComplete(player, Quests.PRIEST_IN_PERIL)

    fun skillsShort(player: Player) = !hasLevelStat(player, Skills.CRAFTING, 42) || !hasLevelStat(player, Skills.FISHING, 50) ||
        !hasLevelStat(player, Skills.FARMING, 40) || !hasLevelStat(player, Skills.PRAYER, 47) || !hasLevelStat(player, Skills.SLAYER, 42)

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

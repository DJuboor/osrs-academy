package content.quest.asafirstresort

import content.data.Quests
import content.skill.hunter.HunterManager
import core.api.*
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Quest varbit 4321 (varp 1184 bits 0-9) as the stage and 200 as complete (the quest list's clientscript 5 reads
 *   4321 == 200 as complete). Nothing local names the quest's journal varbit.
 * - Pit index to pool by tile: 4349 mud, 4350 sulphur, 4351 Bandos, 4352 salt-water, 4353 thermal. Pool states: 2 =
 *   lit but bugs remain, 3 = bugs gone.
 * - Platypus spawn tiles (2528,2858), (2530,2860), (2527,2861), (2531,2862): walkability not checked.
 * - Rock passage destination ±2 tiles north/south of 29099, with anims 2589/2591.
 * - Gangplank tiles (2627,2857,1) / (2622,2857,0).
 * - Cutscene:
 *   - generic NPC ids: fairies 4443-4445, goblins 100/101, men/women 1/2/4, gnomes 66/67, ogress 7081.
 *   - animations 711/862/829.
 *   - region-local tiles.
 * - Kneel anim 827, firelight 733.
 * - Thump's gnome line uses Gnome 66's chathead.
 * - Pool effect sizes and durations, where the 2009 pages give no figure: Bandos and mud 20 min, salt 10-25 min by
 *   Agility, thermal LP to 110% and 1000-tick poison immunity, Prayer and Hunter +10%.
 * - Disease bite chance 1 in 4, poison severity 28.
 * - Quest kebbits and birds give the jungle creatures' loot and XP when the trap is checked. The quest platypus node
 *   gives item 12547 and no XP.
 */

/**
 * As a First Resort... (January 2008): Balnea, a tavern-keeper's daughter from Yanille, has talked the ogresses of
 * Oo'glog into turning their hot springs into a spa. The player sets Chargurr up with a spit-roast, brings Snurgh
 * feathers for pillows and Kringk bones and fur for hairbrushes, clears the insects from the five pools with smoky
 * fires (the ogre children have swapped what Seegud's stone piles mean), and traps the diseased kebbits, wimpy birds
 * and the platypus family with smouldering herbs. The spa opens with a cutscene; the pools, the bank, the shops, the
 * charter ship and the platypus pet follow.
 *
 * Built by the content README's method for a quest that never reached OSRS and has no 2004 script: the dialogue is the
 * RuneScape wiki's transcript of the quest and of each Oo'glog NPC (archive/online/rs/transcripts-*), word for word;
 * the morph varbits are the cache's own (server/dumps/530 dump.npc / dump.loc multivar lines); the steps and the pool effects
 * are the 2009 wiki snapshot's. The quest's stage varbit is a guess (4321, varp 1184 bits 0-9: the one wide field in
 * the quest's varp block); its values here are this file's own stage numbers.
 */
@Initializable
class AsAFirstResort : Quest(Quests.AS_A_FIRST_RESORT, 147, 146, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1184
        const val VARBIT = 4321
        const val VARBIT_COMPLETE = 200 // what the quest list (clientscript 5) reads as complete

        // cache morph varbits (dump.npc / dump.loc multivar)
        const val VB_OPEN = 4322          // 1: the spa is open (Chargurr's shop, Kringk's wigs, Thump, the hotel beds, the salon)
        const val VB_SPIT = 4347          // Chargurr's trees: 0 achey tree, 1 spear spit, 2 uncooked chompies, 3 roasting
        const val VB_FIRE = 4348          // Chargurr's pit: 0 fire pit, 1 unlit fire, 2 cooking fire
        /** Pool fire pits: 0 bugs and an empty pit, 1 something in it, 2 lit (bugs still there), 3 bugs gone. */
        val VB_POOLS = intArrayOf(4349, 4350, 4351, 4352, 4353)   // mud, sulphur, Bandos, salt-water, thermal
        val VB_BIRDS = intArrayOf(4325, 4326, 4327, 4328, 4329)
        val VB_PLATYPUS = intArrayOf(4331, 4332, 4333, 4334)     // 1: caught (gone from the pools)
        val VB_RELEASED = intArrayOf(4335, 4336, 4337, 4338)     // 1: swimming at the release spot
        val VB_KEBBITS = intArrayOf(4342, 4343, 4344, 4345)

        // NPC wrappers whose varbit hides them once caught
        val BIRD_NPCS = intArrayOf(7032, 7033, 7034, 7035, 7036)
        val KEBBIT_NPCS = intArrayOf(7040, 7041, 7042, 7043)
        val PLATYPUS_NPCS = intArrayOf(7091, 7092, 7093, 7094)

        // stages (this file's own numbers; the journal and the guide key on them)
        const val TESS = 1                // Tess: talk to the bossy lady at the bank
        const val BALNEA_JOB = 3          // Balnea took you on: Chargurr's catering
        const val LOGS_ASKED = 5          // Chargurr wants 8 achey and 10 eucalyptus logs
        const val LOGS_LAID = 7           // the logs are in her pit: spears next
        const val SPEARS_ASKED = 9
        const val SPIT_BUILT = 11         // four spears hang over the pit: chompies next
        const val CHOMPIES_ASKED = 13
        const val CHOMPIES_ON = 15        // the chompies are on the spit: light the fire
        const val FIRE_LIT = 17           // back to Balnea
        const val HOTEL = 20              // Snurgh at the hotel
        const val FEATHERS_ASKED = 22
        const val FEATHERS_GIVEN = 24     // back to Balnea
        const val SALON = 30              // Kringk at the salon
        const val SALON_ASKED = 32
        const val SALON_DONE = 34         // back to Balnea
        const val SEEGUD = 40             // Seegud and the insects
        const val STONES_TOLD = 42        // Seegud explained her stones
        const val MISCHIEF = 44           // the first fire failed and a child laughed
        const val SWAPPED = 46            // Seegud: the children swapped the stones' meanings
        const val BUGS_CLEARED = 50       // all five pools clear: tell Seegud
        const val BUGS_REPORTED = 52      // back to Balnea
        const val PESTS = 60              // Balnea: trap the creatures; talk to Chief Tess
        const val TESS_TAUGHT = 62        // Tess explained the smouldering lures
        const val PESTS_CLEARED = 70      // all creatures dealt with: back to Balnea
        const val COMPLETE = 100

        const val ATTR_BALNEA = "/save:afr:balnea"       // how far the first talk with Balnea got before agreeing
        const val ATTR_STONES = "/save:afr:stones"       // the children's swap: plant index per stone colour
        const val ATTR_RELEASED = "/save:afr:released"   // platypodes released at the shore
        const val ATTR_BANDOS = "/save:afr:bandos-until" // the Bandos pool's favour, epoch millis
        const val ATTR_SALT = "/save:afr:salt-until"     // the salt-water spring's run, epoch millis
        const val ATTR_MUD = "/save:afr:mud-until"       // the mud bath's lost scent, epoch millis
        fun pitAttr(pool: Int) = "/save:afr:pit$pool"
        fun answerAttr(pool: Int) = "/save:afr:answer-${POOL_KEYS[pool]}"
        val POOL_KEYS = arrayOf("mud", "sulphur", "bandos", "salt", "thermal")
        val POOL_NAMES = arrayOf("mud bath", "sulphur spring", "Bandos pool", "salt-water spring", "thermal bath")

        // what burns in the pool fires: bit, item
        val FUEL = intArrayOf(Items.EUCALYPTUS_LOGS_12581, Items.FEVER_GRASS_12574, Items.PRIMWEED_12588,
            Items.TANSYMUM_12576, Items.STINKBLOOM_12590, Items.LAVENDER_12572)
        val FUEL_NAMES = arrayOf("eucalyptus logs", "fever grass", "primweed", "tansymum", "stinkbloom", "lavender")
        /** The five coloured stones and the plant each meant before the children got to them (index into FUEL). */
        val STONE_NAMES = arrayOf("green gumdrop", "red sphere", "yellow egg-shaped", "orange squarish", "purple tall")
        val SEEGUD_MEANING = intArrayOf(1, 2, 3, 4, 5)
        /** The coloured stones by each pool, beside the long brown one (eucalyptus) every pile has. */
        val POOL_STONES = arrayOf(
            intArrayOf(1, 2),       // mud bath: red sphere, yellow egg-shaped
            intArrayOf(4, 0),       // sulphur spring: purple tall, green gumdrop
            intArrayOf(1, 4, 3),    // Bandos pool: red sphere, purple tall, orange squarish
            intArrayOf(1, 0),       // salt-water spring: red sphere, green gumdrop
            intArrayOf(2),          // thermal bath: yellow egg-shaped
        )

        val SPEARS = intArrayOf(Items.BRONZE_SPEAR_1237, Items.IRON_SPEAR_1239, Items.STEEL_SPEAR_1241, Items.MITHRIL_SPEAR_1243,
            Items.ADAMANT_SPEAR_1245, Items.RUNE_SPEAR_1247, Items.DRAGON_SPEAR_1249, Items.BLACK_SPEAR_4580, Items.BONE_SPEAR_5016)

        /** Inside Oo'glog's walls: where the ogre children allow one trap at a time during the quest. */
        val TOWN = ZoneBorders(2508, 2832, 2626, 2876)
        val RELEASE_SPOT = ZoneBorders(2604, 2857, 2616, 2869)
        const val BANK_REGION = 10028

        fun stage(player: Player) = getQuestStage(player, Quests.AS_A_FIRST_RESORT)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.AS_A_FIRST_RESORT, stage) }
        fun done(player: Player) = isQuestComplete(player, Quests.AS_A_FIRST_RESORT)

        // ---- the stones puzzle ----

        /** The children's swap for this player: a derangement, so Seegud's own key never works at any pool. */
        fun stones(player: Player): IntArray {
            val saved = getAttribute(player, ATTR_STONES, "")
            if (saved.length == 5) return IntArray(5) { saved[it] - '0' }
            var perm: IntArray
            do { perm = intArrayOf(1, 2, 3, 4, 5).also { it.shuffle() } } while ((0 until 5).any { perm[it] == SEEGUD_MEANING[it] })
            setAttribute(player, ATTR_STONES, perm.joinToString(""))
            return perm
        }

        /** The bits of the fuel each pool's fire needs: by Seegud's key, or by the children's. */
        fun wanted(pool: Int, key: IntArray): Int = POOL_STONES[pool].fold(1) { acc, s -> acc or (1 shl key[s]) }

        /** Each pool's fire pit tile, in POOL_KEYS order (the quest guide's). */
        val POOL_PITS = arrayOf(intArrayOf(2603, 2860), intArrayOf(2534, 2850), intArrayOf(2519, 2845), intArrayOf(2562, 2865), intArrayOf(2579, 2865))

        /**
         * The quest helper's clicks for a pool's fire pit (puzzle afr-<pool>): the fuels this player's answer still needs
         * put in, then the tinderbox; a pit holding a wrong fuel is lit first, which burns it off. Null once the pool's
         * insects are gone.
         */
        fun poolClicks(player: Player, key: String): List<Map<String, Any>>? {
            val pool = POOL_KEYS.indexOf(key).takeIf { it >= 0 } ?: return null
            if (getVarbit(player, VB_POOLS[pool]) == 3) return null
            val (x, y) = POOL_PITS[pool].let { it[0] to it[1] }
            fun use(item: Int) = linkedMapOf<String, Any>("object" to "Fire pit", "x" to x, "y" to y, "z" to 0, "use" to item)
            val want = wanted(pool, stones(player))
            val inside = getAttribute(player, pitAttr(pool), 0)
            if (inside and want.inv() != 0) return listOf(use(Items.TINDERBOX_590))
            return FUEL.indices.filter { want and (1 shl it) != 0 && inside and (1 shl it) == 0 }.map { use(FUEL[it]) } + use(Items.TINDERBOX_590)
        }

        /** Writes the answer quest_helper shows for each pool ({attr:afr:answer-<pool>} in the guide). */
        fun writeAnswers(player: Player) {
            val key = stones(player)
            for (pool in POOL_KEYS.indices) {
                val want = wanted(pool, key)
                setAttribute(player, answerAttr(pool), FUEL_NAMES.indices.filter { want and (1 shl it) != 0 }.joinToString(", ") { FUEL_NAMES[it] })
            }
        }

        // ---- gates ----

        /** Oo'glog's bank opens once the quest is started (2009). */
        @JvmStatic fun bankClosed(player: Player, node: Node): Boolean =
            node.location.regionId == BANK_REGION && stage(player) == 0

        /** Frawd's gift shop and Chargurr's meat open with the spa. */
        @JvmStatic fun shopClosed(player: Player, npc: NPC): Boolean {
            if (npc.id != 7048 && npc.id != 7054 && npc.id != 7056) return false
            if (done(player)) return false
            if (npc.id == 7048) {
                sendNPCDialogue(player, npc.id, "Go away, human. We not open yet!")
                addDialogueAction(player) { p, _ -> sendPlayerDialogue(p, "Well, excuse me!") }
            } else sendNPCDialogue(player, 7053, "You scrawny, but look like you might make good dessert. You come back when fire lit and I introduce you to cooking spit.")
            return true
        }

        /** The charter ship's Oo'glog stop is a reward of the quest. */
        @JvmStatic fun charterAllowed(player: Player): Boolean {
            if (done(player)) return true
            sendMessage(player, "You need to complete As a First Resort... to sail to Oo'glog.")
            return false
        }

        /** Baby platypodes may be caught for pets after the quest. */
        @JvmStatic fun platypusPets(player: Player) = done(player)

        /** The jungle's wimpy birds come to a snare only after the quest is started, led by smouldering tansymum. */
        @JvmStatic fun jungleBird(player: Player) = stage(player) > 0 && inEquipment(player, Items.SMOULDERING_TANSYMUM_12580)

        /** The jungle's diseased kebbits: after starting the quest, led by smouldering fever grass. */
        @JvmStatic fun jungleKebbit(player: Player) = stage(player) > 0 && inEquipment(player, Items.SMOULDERING_FEVER_GRASS_12578)

        /** The Bandos pool: no follower of Bandos raises a hand against you while its favour lasts. */
        @JvmStatic fun bandosFavour(player: Player) = getAttribute(player, ATTR_BANDOS, 0L) > platform.clock.GameClock.millis() // academy: game clock

        /** The mud bath hides your scent: traps count as smoked. */
        @JvmStatic fun mudScent(player: Player) = getAttribute(player, ATTR_MUD, 0L) > platform.clock.GameClock.millis() // academy: game clock

        /** One trap at a time inside the walls while the quest's creatures are being cleared. */
        @JvmStatic fun refuseTrap(player: Player): Boolean {
            val s = stage(player)
            if (s < PESTS || s >= PESTS_CLEARED || !TOWN.insideBorder(player)) return false
            if (HunterManager.getInstance(player).trapAmount < 1) return false
            sendNPCDialogue(player, 7067, "Hey, you, human! You no allowed to clutter up Oo'glog wiv traps. You only set one at a time here.")
            return true
        }

        /** A platypus pet released where the family went: it fishes a casket or an oyster up for you. */
        @JvmStatic fun petReleased(player: Player, item: Item) {
            if (item.id !in Items.PLATYPUS_12548..Items.BABY_PLATYPUS_12553) return
            if (!done(player) || !RELEASE_SPOT.insideBorder(player)) return
            platypusGift(player)
        }

        fun platypusGift(player: Player) {
            addItemOrDrop(player, if (RandomFunction.random(2) == 0) Items.CASKET_405 else Items.OYSTER_407)
        }

        /** Every varbit the quest drives, from the stage (login and each stage change). */
        fun sync(player: Player) {
            val s = stage(player)
            val open = s >= COMPLETE
            setVarbit(player, VB_OPEN, if (open) 1 else 0, true)
            setVarbit(player, VB_SPIT, when { s >= FIRE_LIT -> 3; s >= CHOMPIES_ON -> 2; s >= SPIT_BUILT -> 1; else -> 0 }, true)
            setVarbit(player, VB_FIRE, when { s >= FIRE_LIT -> 2; s >= LOGS_LAID -> 1; else -> 0 }, true)
            if (s >= BUGS_CLEARED) VB_POOLS.forEach { setVarbit(player, it, 3, true) }
            if (open) {
                (VB_BIRDS + VB_KEBBITS + VB_PLATYPUS + VB_RELEASED).forEach { setVarbit(player, it, 1, true) }
            }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Chief Tess?? in the centre", ln++)
            line(player, "of !!Oo'glog??, south of the Feldip Hills.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Zogre Flesh Eaters??", ln++, isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS))
            line(player, "Level 48 !!Hunter??", ln++, getStatLevel(player, Skills.HUNTER) >= 48)
            line(player, "Level 51 !!Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 51)
            line(player, "Level 58 !!Woodcutting??", ln++, getStatLevel(player, Skills.WOODCUTTING) >= 58)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Chief Tess says Oo'glog can't open until the bossy human at", ln++, stage > TESS)
        line(player, "the bank says it is ready.", ln++, stage > TESS)
        if (stage == TESS) line(player, "I should talk to the bossy lady, !!Balnea??, in the !!bank??.", ln++)
        if (stage >= BALNEA_JOB) {
            ln++
            line(player, "Balnea wants Oo'glog turned into a spa resort, and I've", ln++, true)
            line(player, "agreed to help the ogresses get ready for the opening.", ln++, true)
            ln++
            if (stage < FIRE_LIT) {
                line(player, "First, !!Chargurr?? the cook needs a cooking fire and a spit.", ln++)
                when (stage) {
                    BALNEA_JOB -> line(player, "She is just north of the bank.", ln++)
                    LOGS_ASKED -> line(player, "She wants !!8 achey tree logs?? and !!10 eucalyptus logs??.", ln++)
                    LOGS_LAID, SPEARS_ASKED -> line(player, "The logs are in her fire pit. She wants !!4 spears?? for a spit.", ln++)
                    SPIT_BUILT, CHOMPIES_ASKED -> line(player, "The spit is up. She wants !!2 raw chompies?? to roast.", ln++)
                    CHOMPIES_ON -> line(player, "The chompies are on the spit: I need to !!light the fire??.", ln++)
                }
            } else line(player, "I built Chargurr a cooking fire and a spit-roast of chompies.", ln++, true)
        }
        if (stage >= FIRE_LIT && stage < HOTEL) line(player, "I should tell !!Balnea?? the fire is lit.", ln++)
        if (stage >= HOTEL) {
            if (stage < FEATHERS_GIVEN) {
                line(player, "!!Snurgh?? at the hotel in the east of the village is making", ln++)
                line(player, "pillows out of raw meat.", ln++)
                if (stage == FEATHERS_ASKED) line(player, "She wants !!8 stripy feathers?? from tropical wagtails.", ln++)
            } else line(player, "I brought Snurgh stripy feathers for her pillows.", ln++, true)
        }
        if (stage == FEATHERS_GIVEN) line(player, "I should tell !!Balnea?? the hotel is sorted.", ln++)
        if (stage >= SALON) {
            if (stage < SALON_DONE) {
                line(player, "!!Kringk?? in the salon east of the bank has no tools.", ln++)
                if (stage == SALON_ASKED) line(player, "She wants !!4 wolf bones?? and !!8 larupia furs??.", ln++)
            } else line(player, "I brought Kringk wolf bones and larupia fur for brushes.", ln++, true)
        }
        if (stage == SALON_DONE) line(player, "I should tell !!Balnea?? the salon is sorted.", ln++)
        if (stage >= SEEGUD) {
            if (stage < BUGS_CLEARED) {
                line(player, "!!Seegud??, north-east of the bank, knows how to drive the", ln++)
                line(player, "insects from the five pools with smoky fires.", ln++)
                if (stage == STONES_TOLD) line(player, "Her !!piles of stones?? by each fire pit say what to burn.", ln++)
                if (stage == MISCHIEF) line(player, "Her stones didn't work; I should ask !!Seegud?? why.", ln++)
                if (stage == SWAPPED) {
                    line(player, "The children swapped what the stones mean. Every fire needs", ln++)
                    line(player, "!!eucalyptus logs??; I must find which plant each stone is now.", ln++)
                    for (pool in POOL_NAMES.indices) line(player, "The ${POOL_NAMES[pool]}", ln++, getVarbit(player, VB_POOLS[pool]) == 3)
                }
            } else line(player, "I cleared the insects from all five pools.", ln++, true)
        }
        if (stage == BUGS_CLEARED) line(player, "I should tell !!Seegud?? the insects are gone.", ln++)
        if (stage == BUGS_REPORTED) line(player, "I should tell !!Balnea?? the pools are clear.", ln++)
        if (stage >= PESTS) {
            if (stage < PESTS_CLEARED) {
                line(player, "Balnea wants the diseased kebbits and wimpy birds trapped", ln++)
                line(player, "and the platypus family moved to the shore in the north-east.", ln++)
                if (stage == PESTS) line(player, "!!Chief Tess?? can tell me how to catch them.", ln++)
                else {
                    line(player, "Smouldering !!fever grass?? leads kebbits to a !!deadfall??.", ln++)
                    line(player, "Smouldering !!tansymum?? leads wimpy birds to a !!bird snare??.", ln++)
                    line(player, "Smouldering !!lavender?? leads platypodes to a !!box trap??.", ln++)
                    line(player, "Diseased kebbits", ln++, VB_KEBBITS.all { getVarbit(player, it) == 1 })
                    line(player, "Wimpy birds", ln++, VB_BIRDS.all { getVarbit(player, it) == 1 })
                    line(player, "Platypodes released", ln++, getAttribute(player, ATTR_RELEASED, 0) >= 4)
                }
            } else line(player, "I cleared the creatures from around the pools.", ln++, true)
        }
        if (stage == PESTS_CLEARED) line(player, "I should tell !!Balnea?? everything is ready.", ln++)
        if (stage >= COMPLETE) {
            ln++
            line(player, "Oo'glog is open for business!", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed As a First Resort...!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.PLATYPUS_12547, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "15,000 Firemaking XP", ln++)
        drawReward(player, "15,000 Hunter XP", ln++)
        drawReward(player, "15,000 Woodcutting XP", ln++)
        drawReward(player, "Use of the spa and Oo'glog", ln++)
        drawReward(player, "Platypus pets", ln++)
        rewardXP(player, Skills.FIREMAKING, 15000.0)
        rewardXP(player, Skills.HUNTER, 15000.0)
        rewardXP(player, Skills.WOODCUTTING, 15000.0)
        player.musicPlayer.unlock(472, true)   // Spa Bizarre
        sync(player)
    }

    /** Quest.start would set stage 10; this quest's stages are its own, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, TESS)
        player.questRepository.syncronizeTab(player)
        player.musicPlayer.unlock(477, true)   // Hot 'n' Bothered
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS) && getStatLevel(player, Skills.HUNTER) >= 48 &&
            getStatLevel(player, Skills.FIREMAKING) >= 51 && getStatLevel(player, Skills.WOODCUTTING) >= 58

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
        if (stage >= SEEGUD) player.musicPlayer.unlock(468, false)   // Shaping Up
        if (stage >= PESTS) player.musicPlayer.unlock(474, false)    // Bish Bash Bosh
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        sync(player)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

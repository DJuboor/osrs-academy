package content.quest.scabaras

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
 * - Rune faces on interface 269: models 31026-29, 31031-36, 31038-39. These are the 12 unreferenced models beside
 *   the tile face 31025, so the order is guessed.
 * - The furnace's burn time per log (200 ticks) and the scarab swarm count (2): no source gives them.
 * - Note items: 11975 to 11993 are taken as Tattered through Creased in the order the wiki lists them. The north
 *   chest gives 11992 and the south chest 11993.
 * - Varbit values: 4238 counts the piles taken (0 to 3), and 4239 = 1 means the furnace is lit.
 * - Abigail's number ranges, the 1-in-6 note drop rate, the trap damage and poison, and the High Priest fight's
 *   maximum hit of 16.
 * - Anims: pipe crossing 762 and fall 770; priest forms use the lancer (7612), ranger (7607) and mage (7615)
 *   animations; the scarab's are 7596. Projectiles 11 and 139.
 * - The vault "door" is the corridor at x 3420 between the hall and the trap at 3416/3417. The cache places no door
 *   object there.
 * - Shortcut landing tiles were taken from the clipping print: 3381,2825,0 at the bottom and 3382,2823,1 at the top.
 */

/**
 * Dealing with Scabaras (2008): Maisa wakes up on the embalming table in Sophanem and sends the player east, after
 * the beetle-folk. Two archaeologists on the Cliffs of Ullek test the player's sums and send them to Simon Templeton
 * with gold, the pyramid top and a crate of "antique" bronze; four Scabarite notes earn the key to the storehouses of
 * Ullek, where a clay golem's furnace powers four levers that must all be pulled before it burns out; past them, the
 * High Priest of Scabaras is beaten until he remembers himself.
 *
 * No 2004 script and no quest helper: the quest never reached Old School. Dialogue is the RuneScape wiki transcript's
 * (archive/online/rs/transcripts-quests), word for word where it exists; the walkthrough is the 2009 snapshot's; ids,
 * tiles and varbits are this cache's. The quest's varbit is 4230 (varp 1165, bits 0 to 9), 700 when complete, so
 * stages here are its value over ten. Varbit 4231 draws the rope on the Ullek shortcut rock, 4235 shows Maisa
 * (6793 -> 6782), 4238 empties the storage box pile by pile and 4239 lights the furnace.
 */
@Initializable
class DealingWithScabaras : Quest(Quests.DEALING_WITH_SCABARAS, 145, 144, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1165
        const val VARBIT = 4230
        const val VARBIT_COMPLETE = 700
        const val VB_ROPE = 4231
        const val VB_MAISA = 4235
        const val VB_BOX = 4238
        const val VB_FURNACE = 4239

        const val STARTED = 1        // "Accept": go up the ladder east of the altar
        const val CORPSE_SEEN = 2    // the corpse sat up: talk to Maisa
        const val MAISA_TALKED = 3   // Maisa wants the Scabarites dead: ask the High Priest
        const val SENT_EAST = 4      // the High Priest agrees: find the archaeologists
        const val TESTED = 5         // passed Abigail's sums: supply Simon Templeton
        const val RECEIPT = 6        // Simon's receipt: back to the camp
        const val RESEARCH = 7       // the research journal: four Scabarite notes
        const val KEY = 8            // the Scabarite key: the locked door to the north
        const val DUNGEON = 9        // through the door: the clay golem's levers
        const val VAULT = 10         // all four levers pulled: the vault is open
        const val PRIEST = 11        // met the High Priest of Scabaras
        const val PEACE = 12         // he is himself again: back to Sophanem
        const val COMPLETE = 100

        // Items
        const val ENCHANTED_TIARA = 11969
        const val SMELLY_CRATE = 11970
        const val FULL_CRATE = 11971
        const val EMPTY_CRATE = 11972
        const val RESEARCH_BOOK = 11973
        const val RECEIPT_ITEM = 11974
        const val FIRST_NOTE = 11975
        const val LAST_NOTE = 11993
        const val SCAB_KEY = 11994
        const val UGTHANKI_DUNG = 4601
        const val BUCKET = 1925
        const val PYRAMID_TOP = 6970
        val GOLD_ARTEFACTS = intArrayOf(9028, 9034, 9040)
        const val WATER_TIARA = 5531
        const val WATER_RUNE = 555
        const val ROPE = 954

        /** Bronze gear Simon wants, by group: the new item, its oxidised form. 18, 9 or 6 of one of them. */
        val BRONZE: List<List<Pair<Int, Int>>> = listOf(
            listOf(1205 to 11995, 1139 to 11996, 1277 to 11997),
            listOf(1321 to 11998, 1291 to 11999, 1155 to 12000, 1173 to 12001),
            listOf(1103 to 12002, 1189 to 12003, 1307 to 12004, 1075 to 12005, 1087 to 12006),
        )
        val BRONZE_COUNTS = intArrayOf(18, 9, 6)
        val BRONZE_NAMES = mapOf(1205 to "daggers", 1139 to "medium helms", 1277 to "swords", 1321 to "scimitars",
            1291 to "longswords", 1155 to "full helms", 1173 to "square shields", 1103 to "chainbodies",
            1189 to "kiteshields", 1307 to "two-handed swords", 1075 to "platelegs", 1087 to "plateskirts")

        // Saved state
        const val ATTR_BRONZE = "/save:scab:bronze"          // index into the flattened BRONZE list, -1 unset
        const val ATTR_CRATE = "/save:scab:crate"            // items in the crate
        const val ATTR_SUPPLIED = "/save:scab:supplied"      // 1 plunder gold, 2 pyramid top, 4 crate
        const val ATTR_MATH = "/save:scab:math"              // test passed
        const val ATTR_DISTRESS_AT = "/save:scab:distress-at" // when the archaeologists finish the crate (ms)
        const val ATTR_NOTES = "/save:scab:notes"            // copied notes, bit per note
        const val ATTR_LECTURE = "/save:scab:lecture"        // Abigail's theories in the journal
        const val ATTR_PRIEST_NOTES = "/save:scab:priest-notes"
        const val ATTR_BOOK_PAID = "/save:scab:book-paid"
        const val ATTR_ROPE = "/save:scab:rope"
        const val ATTR_SIMON_JOB = "/save:scab:simon-job"    // 1 asked, 2 rebuked, 3 reported: noted artefacts
        const val ATTR_FIGHTS = "/save:scab:fights"          // times the High Priest has been beaten
        const val ATTR_TIARA_RUNES = "/save:scab:tiara-runes"
        const val ATTR_BOX_DRAWN = "/save:scab:box-drawn"    // which log the storage box gives, set once per run

        fun stage(player: Player) = getQuestStage(player, Quests.DEALING_WITH_SCABARAS)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.DEALING_WITH_SCABARAS, stage) }
        fun done(player: Player) = stage(player) >= COMPLETE

        fun bronze(player: Player): Pair<Int, Int> {
            var i = getAttribute(player, ATTR_BRONZE, -1)
            val flat = BRONZE.flatten()
            if (i !in flat.indices) {
                i = core.tools.RandomFunction.random(flat.size)
                setAttribute(player, ATTR_BRONZE, i)
            }
            return flat[i]
        }
        fun bronzeCount(player: Player): Int {
            val pair = bronze(player)
            return BRONZE_COUNTS[BRONZE.indexOfFirst { pair in it }]
        }
        fun bronzeName(player: Player) = BRONZE_NAMES[bronze(player).first] ?: "items"

        /** Where the desert sun distresses bronze, beside Simon Templeton at the Agility Pyramid. */
        val DESERT_SPOT: core.game.world.map.Location = core.game.world.map.Location.create(3343, 2828, 0)

        /**
         * The quest helper's crate (puzzle scab-crate): Abigail's crate, then this player's bronze kind distressed one by one
         * with camel dung under the desert sun and put in, until it is the smelly crate Simon takes. Null once it is
         * carried or delivered.
         */
        fun crateMove(player: Player): Map<String, Any>? {
            if (supplied(player, 4) || inInventory(player, SMELLY_CRATE)) return null
            if (!inInventory(player, EMPTY_CRATE))
                return mapOf("action" to mapOf("option" to "Talk-to"), "target" to mapOf("name" to "Lead archaeologist Abigail", "x" to 3409, "y" to 2812, "z" to 1))
            val (new, old) = bronze(player)
            val left = bronzeCount(player) - getAttribute(player, ATTR_CRATE, 0)
            if (inInventory(player, old)) return mapOf("action" to mapOf("use" to "${getItemName(old)} ($old)", "on" to getItemName(EMPTY_CRATE)))
            val carry = listOf(mapOf("item" to getItemName(new), "id" to new, "count" to left), mapOf("item" to getItemName(UGTHANKI_DUNG), "id" to UGTHANKI_DUNG))
            // the bronze takes a slot a piece: with no room for what is still to fetch, the rest is banked first (it was
            // left in the bank for good, "Not enough space in your inventory")
            if (left - amountInInventory(player, new) > freeSlots(player))
                return mapOf("action" to mapOf("bank" to "deposit"), "items" to carry + mapOf("item" to getItemName(EMPTY_CRATE), "id" to EMPTY_CRATE))
            if (inInventory(player, new) && player.zoneMonitor.isInZone("Desert Zone"))
                return mapOf("action" to mapOf("use" to getItemName(UGTHANKI_DUNG), "on" to "${getItemName(new)} ($new)"), "items" to carry)
            return mapOf("action" to mapOf("travel" to true), "items" to carry,
                "target" to mapOf("name" to "the desert", "x" to DESERT_SPOT.x, "y" to DESERT_SPOT.y, "z" to DESERT_SPOT.z))
        }
        fun supplied(player: Player, bit: Int) = getAttribute(player, ATTR_SUPPLIED, 0) and bit != 0
        fun notes(player: Player) = Integer.bitCount(getAttribute(player, ATTR_NOTES, 0))
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!High Priest?? in", ln++)
            line(player, "the temple in the south of !!Sophanem??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Contact!??", ln++, isQuestComplete(player, Quests.CONTACT))
            line(player, "To have completed !!Zogre Flesh Eaters??", ln++, isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS))
            line(player, "To have completed !!The Feud??", ln++, isQuestComplete(player, Quests.THE_FEUD))
            line(player, "Level 21 !!Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 21)
            line(player, "Level 50 !!Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 50)
            line(player, "Level 60 !!Strength??", ln++, getStatLevel(player, Skills.STRENGTH) >= 60)
            line(player, "Level 60 !!Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 60)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "The High Priest of Sophanem had a corpse for me to identify.", ln++, stage > STARTED)
        if (stage == STARTED) line(player, "He will meet me up the !!ladder?? directly east of his !!altar??.", ln++)
        if (stage > STARTED) { line(player, "It was Maisa, alive, playing dead on a cadavaberry potion.", ln++, true); ln++ }
        if (stage == CORPSE_SEEN) line(player, "I should talk to !!Maisa?? about why she is here.", ln++)
        if (stage == MAISA_TALKED) {
            line(player, "Maisa wants revenge on the Scabarites who killed Kaleef.", ln++)
            line(player, "I should tell the !!High Priest?? of the plan first.", ln++)
        }
        if (stage > MAISA_TALKED) { line(player, "The High Priest asked me to pacify the Scabarites' priest.", ln++, true); ln++ }
        if (stage == SENT_EAST) {
            line(player, "Some !!archaeologists?? are camped on the !!cliffs of Ullek??, east", ln++)
            line(player, "of the Agility Pyramid. I should find them.", ln++)
        }
        if (stage > SENT_EAST) { line(player, "The archaeologists tested my sums and sent me to Simon.", ln++, true); ln++ }
        if (stage == TESTED) {
            line(player, "!!Simon Templeton?? wants ten gold !!Pyramid Plunder?? objects,", ln++, supplied(player, 1))
            line(player, "a !!pyramid top?? from the Agility Pyramid and a crate of", ln++, supplied(player, 2))
            line(player, "${bronzeCount(player)} distressed bronze !!${bronzeName(player)}??.", ln++, supplied(player, 4))
            line(player, "Camel dung rubbed in under the desert sun ages bronze", ln++)
            line(player, "(60 Crafting), or the archaeologists will do it slowly.", ln++)
        }
        if (stage > TESTED) { line(player, "Simon took the goods and gave me a receipt.", ln++, true); ln++ }
        if (stage == RECEIPT) line(player, "I should take the !!receipt?? to the archaeologists.", ln++)
        if (stage == RESEARCH) {
            line(player, "I need !!four Scabarite notes?? from the undead and the", ln++)
            line(player, "Scabarites around the camp, copied into the !!research??.", ln++)
            line(player, "Notes copied: ${notes(player)}", ln++)
        }
        if (stage > RESEARCH) { line(player, "Abigail gave me a key to a locked door to the north.", ln++, true); ln++ }
        if (stage == KEY) line(player, "I should open the !!door?? in the ruins north of the camp.", ln++)
        if (stage == DUNGEON) {
            line(player, "A !!clay golem?? guards the storehouses of Ullek. With the", ln++)
            line(player, "!!furnace?? stoked he can power four levers; all four must", ln++)
            line(player, "be pulled before the fire burns out.", ln++)
        }
        if (stage > DUNGEON) { line(player, "I pulled all four levers and the way west opened.", ln++, true); ln++ }
        if (stage == VAULT) line(player, "I should find the !!High Priest of Scabaras?? to the north-west.", ln++)
        if (stage == PRIEST) line(player, "The !!High Priest of Scabaras?? is not himself. I must bring him round.", ln++)
        if (stage > PRIEST) { line(player, "The High Priest of Scabaras came to his senses.", ln++, true); ln++ }
        if (stage == PEACE) line(player, "I should tell the !!High Priest?? in !!Sophanem??.", ln++)
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Dealing with Scabaras!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, ENCHANTED_TIARA, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "7,000 Strength XP", ln++)
        drawReward(player, "7,000 Thieving XP", ln++)
        drawReward(player, "7,000 Agility XP", ln++)
        drawReward(player, "7,000 Prayer XP", ln++)
        drawReward(player, "Enchanted water tiaras", ln++)
        rewardXP(player, Skills.STRENGTH, 7000.0)
        rewardXP(player, Skills.THIEVING, 7000.0)
        rewardXP(player, Skills.AGILITY, 7000.0)
        rewardXP(player, Skills.PRAYER, 7000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are a tenth of its varbit, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.CONTACT) && isQuestComplete(player, Quests.ZOGRE_FLESH_EATERS) &&
            isQuestComplete(player, Quests.THE_FEUD) && getStatLevel(player, Skills.FIREMAKING) >= 21 &&
            getStatLevel(player, Skills.AGILITY) >= 50 && getStatLevel(player, Skills.STRENGTH) >= 60 &&
            getStatLevel(player, Skills.THIEVING) >= 60

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage * 10, true)
        setVarbit(player, VB_MAISA, if (stage in CORPSE_SEEN..SENT_EAST) 1 else 0, true)
        setVarbit(player, VB_ROPE, if (getAttribute(player, ATTR_ROPE, false)) 1 else 0, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

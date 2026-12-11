package content.quest.ghostsahoy

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Interface 9 components: 8-17 player's runes, 18-27 Robin's, 28/30 DEATH, 4/5 score labels (written "Your Score:
 *   n"),
 *   29/31 status text, 33 Draw, 35 Hold. Read from `server/dumps/530/interface/interface_9.if3` layout, not from a
 *     script.
 * - Interface 7 component 1 for the trip text; interface 10 component 2 for "high"/"low".
 * - Landing tiles: Dragontooth 3793,3560,0 and the docks 3702,3487,0 (beside each captain; walkability not checked).
 * - Gangplank landing 3605,3548,0; lobster spawn 3617,3543,0.
 * - Map scrap per chest: lobster 4275, captain's 4274, rocks 4276 (the helper's naming; the transcript's pictures
 *   differ).
 * - Which 5270/5272 chests are "locked" versus "nothing inside": only the three quest chests are certain.
 * - The disguise NPCs 1707 (white) / 1708 (green) told apart by their recolour lightness.
 * - Robin's AI (holds ahead on 20+; after you hold, draws until ahead) and who draws first: not in any source.
 * - Giant lobster stats are the existing npc_configs row (128 lifepoints, high for level 32), not changed.
 */

/**
 * Ghosts Ahoy (2003): Velorina asks for the ghosts of Port Phasmatys to be freed from Necrovarus's psychic barrier. The
 * old crone east of the Slayer Tower, once his disciple, can enchant a ghostspeak amulet to command him if she is
 * brought his robes (a petition, a dropped bone key and his coffin), the Book of Haricanto (a shipwreck's three map
 * scraps and a dig on Dragontooth Island) and a translation manual (Robin's signature on an oak longbow for Ak-Haranu).
 *
 * There is no 2004 script for it (it postdates LostCity's world). Built by the content README's method for a later quest: the OSRS
 * transcript gives every line of dialogue verbatim (`archive/online/osrs/transcripts-quests/Transcript_Ghosts Ahoy`),
 * the OSRS quest helper the step order and its varbits, the 530 cache the ids and tiles (`server/target/knowledge/dump.json`)
 * and the quest's own interfaces (7 blackout, 8 island map, 9 Rune-Draw, 10 windspeed). Stages are varbit 217's values
 * (varp 408 bits 28 to 31; Ak-Haranu's multinpc shows him at 4 to 8), except that complete is 100 here and 8 in the
 * varbit. The other helper varbits of varp 408 keep the sub-quests, so the client's helper reads them unchanged.
 */
@Initializable
class GhostsAhoy : Quest(Quests.GHOSTS_AHOY, 68, 67, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 408
        const val VARBIT = 217
        const val VARBIT_COMPLETE = 8

        const val STARTED = 1        // Velorina: plead with Necrovarus
        const val NECRO_REFUSED = 2  // Necrovarus would not listen: back to Velorina
        const val FIND_CRONE = 3     // a disciple who fled: the shack between two castles; she wants milky nettle tea
        const val GATHER = 4         // the crone remembers: robes, book and something to translate it
        const val NEED_AMULET = 5    // she has all three, but no ghostspeak amulet to enchant
        const val ENCHANTED = 6      // the amulet is enchanted: command Necrovarus
        const val COMMANDED = 7      // the ghosts may pass: back to Velorina
        const val COMPLETE = 100

        // The helper varbits of varp 408 (OSRS gameval names in brackets).
        const val VB_WINDSPEED = 205       // [AHOY_WINDSPEED] 1 when the wind is low
        const val VB_GIVEN_MANUAL = 206    // the crone has the translation manual
        const val VB_GIVEN_ROBES = 207     // ... the robes of Necrovarus
        const val VB_GIVEN_BOOK = 208      // ... the Book of Haricanto
        /** 0 no petition yet, 1 to 11 a petition with that many signatures less one, 31 shown to Necrovarus. */
        const val VB_SIGNATURES = 209
        const val VB_TEA = 211             // 1 the crone has given her porcelain cup
        /** 0, 1 Ak-Haranu wants a signed bow, 2 Robin has signed it, 8 Ak-Haranu gave the manual. */
        const val VB_BOW = 212
        const val VB_DOOR = 213            // the door of Necrovarus's coffin room is unlocked
        /** 0, 1 the crone gave the model ship, 2 the old man gave the chest key, 3 the captain's chest is unlocked. */
        const val VB_BOAT = 214
        const val VB_LOBSTER = 215         // the giant lobster is dead
        const val VB_SHEET = 216           // the innkeeper has given a bedsheet

        const val SIGNATURES_FULL = 11
        const val SIGNATURES_SHOWN = 31

        /** The flag of the shipwreck, a colour for each part, picked once per player; the model ship's own colours. */
        const val ATTR_FLAG = "/save:ahoy:flag"          // "top,bottom,skull" colour names
        const val ATTR_MODEL = "/save:ahoy:model"        // the model ship's, same order, "white" when not dyed
        /** The flag's colours in words, the answer quest_helper shows ({attr:ahoy:flag-words} in the quick guide). */
        const val ATTR_FLAG_SEEN = "/save:ahoy:flag-words"
        const val ATTR_ROBIN_OWES = "/save:ahoy:robin-owes"
        const val ATTR_UNLIMITED = "/save:ahoy:dragontooth-unlimited"

        val PARTS = arrayOf("top", "bottom", "skull")
        val COLOURS = arrayOf("red", "blue", "yellow", "orange", "green", "purple")
        val DYES = mapOf(
            Items.RED_DYE_1763 to "red", Items.BLUE_DYE_1767 to "blue", Items.YELLOW_DYE_1765 to "yellow",
            Items.ORANGE_DYE_1769 to "orange", Items.GREEN_DYE_1771 to "green", Items.PURPLE_DYE_1773 to "purple")

        const val AMULET = Items.GHOSTSPEAK_AMULET_552
        const val ENCHANTED_AMULET = Items.GHOSTSPEAK_AMULET_4250
        const val BEDSHEET = Items.BEDSHEET_4284
        const val SLIMY_BEDSHEET = Items.BEDSHEET_4285
        const val MODEL_SHIP = Items.MODEL_SHIP_4253
        const val REPAIRED_SHIP = Items.MODEL_SHIP_4254
        /** The helper's names: SCRAP_2 is the lobster's chest, SCRAP_1 the captain's, SCRAP_3 the rocky island's. */
        const val SCRAP_LOBSTER = Items.MAP_SCRAP_4275
        const val SCRAP_CAPTAIN = Items.MAP_SCRAP_4274
        const val SCRAP_ROCKS = Items.MAP_SCRAP_4276
        const val MAP = Items.TREASURE_MAP_4277
        const val BOOK = Items.BOOK_OF_HARICANTO_4248
        const val MANUAL = Items.TRANSLATION_MANUAL_4249
        const val ROBES = Items.MYSTICAL_ROBES_4247
        const val PETITION = Items.PETITION_FORM_4283
        const val BONE_KEY = Items.BONE_KEY_4272
        const val CHEST_KEY = Items.CHEST_KEY_4273
        const val SIGNED_BOW = Items.SIGNED_OAK_BOW_4236
        const val OAK_LONGBOW = Items.OAK_LONGBOW_845
        const val ECTO_TOKEN = Items.ECTO_TOKEN_4278

        fun stage(player: Player) = getQuestStage(player, Quests.GHOSTS_AHOY)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.GHOSTS_AHOY, stage)
            sync(player)
        }
        fun sync(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        }
        fun vb(player: Player, varbit: Int) = getVarbit(player, varbit)
        fun setVb(player: Player, varbit: Int, value: Int) = setVarbit(player, varbit, value, true)

        /** Wearing an amulet of ghostspeak, plain or enchanted. */
        fun ghostspeak(player: Player) = anyInEquipment(player, AMULET, ENCHANTED_AMULET)
        fun carriesAmulet(player: Player) = inInventory(player, AMULET) || inEquipment(player, AMULET)
        fun has(player: Player, id: Int) = hasAnItem(player, id).exists()
        /** The barrier lets a player through without tokens once Necrovarus has been commanded. */
        fun freePassage(player: Player) = stage(player) >= COMMANDED

        fun flag(player: Player): Array<String> {
            val saved = getAttribute(player, ATTR_FLAG, "")
            if (saved.isNotEmpty()) return saved.split(",").toTypedArray()
            val picked = Array(3) { COLOURS.random() }
            setAttribute(player, ATTR_FLAG, picked.joinToString(","))
            setAttribute(player, ATTR_FLAG_SEEN, "top half ${picked[0]}, bottom half ${picked[1]}, skull emblem ${picked[2]}")
            return picked
        }
        fun model(player: Player): Array<String> =
            getAttribute(player, ATTR_MODEL, "white,white,white").split(",").toTypedArray()
        fun setModel(player: Player, part: Int, colour: String) {
            val m = model(player)
            m[part] = colour
            setAttribute(player, ATTR_MODEL, m.joinToString(","))
        }
        fun modelMatches(player: Player) = model(player).contentEquals(flag(player))

        /**
         * The next dye for the model ship's flag, for quest_helper (a step with `puzzle: "ahoy-flag"`): the act and the
         * menu answer that put this player's colour on the first part still wrong. Null once the model matches the
         * wreck's flag, or while the player carries no mended ship.
         */
        @JvmStatic
        fun flagMove(player: Player): Map<String, Any>? {
            if (!inInventory(player, REPAIRED_SHIP)) return null
            val want = flag(player)
            val have = model(player)
            val part = PARTS.indices.firstOrNull { have[it] != want[it] } ?: return null
            return linkedMapOf(
                "action" to linkedMapOf("use" to want[part].replaceFirstChar { it.uppercase() } + " dye", "on" to "Model ship"),
                "dialogue" to listOf(arrayOf("Top half", "Bottom half", "Skull emblem")[part]))
        }

        /** Inside the walls of Port Phasmatys (the quest helper's eight zones), where the bedsheet may be worn. */
        fun inTown(l: Location): Boolean = l.z == 0 && TOWN.any { (x1, y1, x2, y2) -> l.x in x1..x2 && l.y in y1..y2 }
        private val TOWN = listOf(
            intArrayOf(3653, 3457, 3710, 3507), intArrayOf(3669, 3508, 3710, 3510), intArrayOf(3672, 3511, 3710, 3513),
            intArrayOf(3675, 3514, 3710, 3516), intArrayOf(3684, 3517, 3693, 3532), intArrayOf(3661, 3454, 3674, 3456),
            intArrayOf(3675, 3456, 3709, 3456), intArrayOf(3694, 3454, 3706, 3455))
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Velorina?? in !!Port??", ln++)
            line(player, "!!Phasmatys??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Priest in Peril??", ln++, isQuestComplete(player, Quests.PRIEST_IN_PERIL))
            line(player, "To have completed !!The Restless Ghost??", ln++, isQuestComplete(player, Quests.THE_RESTLESS_GHOST))
            line(player, "Level 25 !!Agility??", ln++, getStatLevel(player, Skills.AGILITY) >= 25)
            line(player, "Level 20 !!Cooking??", ln++, getStatLevel(player, Skills.COOKING) >= 20)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Velorina asked me to help the ghosts of Port Phasmatys pass", ln++, true)
        line(player, "over into the next world.", ln++, true)
        ln++
        if (stage == STARTED) {
            line(player, "I should plead their cause with !!Necrovarus?? in the !!Temple??", ln++)
            line(player, "of !!Phasmatys??.", ln++)
        } else {
            line(player, "Necrovarus would not listen to me.", ln++, true)
            ln++
        }
        if (stage == NECRO_REFUSED) line(player, "I should tell !!Velorina?? what happened.", ln++)
        if (stage == FIND_CRONE) {
            line(player, "Velorina told me of a disciple of Necrovarus who fled. She", ln++)
            line(player, "lives in a !!wooden shack?? by the sea, between !!two castles??.", ln++)
            line(player, "She may remember more after a cup of !!nettle tea?? with !!milk??,", ln++)
            line(player, "in her own !!porcelain cup??.", ln++)
        }
        if (stage >= GATHER) {
            line(player, "The old crone, once a disciple of Necrovarus, can enchant", ln++, stage > NEED_AMULET)
            line(player, "a ghostspeak amulet to command him.", ln++, stage > NEED_AMULET)
            ln++
        }
        if (stage == GATHER) {
            line(player, "She needs:", ln++)
            line(player, "The !!Robes of Necrovarus??", ln++, vb(player, VB_GIVEN_ROBES) == 1)
            line(player, "The !!Book of Haricanto??", ln++, vb(player, VB_GIVEN_BOOK) == 1)
            line(player, "Something to !!translate?? the book", ln++, vb(player, VB_GIVEN_MANUAL) == 1)
        }
        if (stage == NEED_AMULET) {
            line(player, "She has everything but a !!ghostspeak amulet?? to enchant.", ln++)
        }
        if (stage == ENCHANTED) {
            line(player, "Wearing the !!enchanted amulet??, I must command !!Necrovarus??", ln++)
            line(player, "to let the ghosts pass on.", ln++)
        }
        if (stage >= COMMANDED) {
            line(player, "I commanded Necrovarus to let any ghost who wishes pass", ln++, true)
            line(player, "on into the next world.", ln++, true)
            ln++
        }
        if (stage == COMMANDED) line(player, "I should tell !!Velorina?? the good news.", ln++)
        if (stage >= COMPLETE) {
            line(player, "Velorina gave me an Ectophial in thanks.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Ghosts Ahoy Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.ECTOPHIAL_4251, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "2,400 Prayer XP", ln++)
        drawReward(player, "An Ectophial", ln++)
        drawReward(player, "Free passage into Port Phasmatys", ln++)
        rewardXP(player, Skills.PRAYER, 2400.0)
        sync(player)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
        sync(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.PRIEST_IN_PERIL) && isQuestComplete(player, Quests.THE_RESTLESS_GHOST) &&
            getStatLevel(player, Skills.AGILITY) >= 25 && getStatLevel(player, Skills.COOKING) >= 20

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) = sync(player)

    override fun newInstance(`object`: Any?): Quest = this
}

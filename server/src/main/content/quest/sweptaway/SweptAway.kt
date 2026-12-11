package content.quest.sweptaway

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Sand pattern tiles: the cache gives the 27 pieces (order: blank ends, lines, joints) but no placement exists
 *   locally
 *   (the server spawned them); laid out here as five rows at 3290-3297, 4511-4515 of the clearing copy. Which piece
 *     is
 *   which edge of the rhombus is inferred from that order. The second block of identical pieces (39390-39416) is
 *     unused.
 * - Clearing location: region 13126 (3283-3305, 4500-4520: only the plants, trees and rocks of a clearing). The
 *   other
 *   copy of the caravan and cauldron at 3221-3243, 4439-4459 is unused (its purpose is not in any local source).
 * - Spawn tiles for Maggie, Babe, Norman, Gus, Lottie and the clearing Aggie; cellar arrival tiles (3221,4522 /
 *   3165,4515)
 *   and surface tiles (3016,3257 / 2969,3201).
 * - Chamber bounds in Betty's cellar (x 3218-25 / 3227-34 / 3236-44, y 4500-07 / 4509-16) and which chambers connect
 *   (from the wiki's six-move answer: cellar-blackbird, each chamber to its row and column neighbours).
 * - Pen varbit order (5470 holding, 5471 bat, 5472 blackbird, 5473 rat, 5474 snail, 5475 spider, 5476 lizard) from
 *   interface 799's component positions; pen NPC 8219+i at each pen's centre.
 * - Animations: sweep and stir 10532 (a player-skeleton animation of the quest's month, not confirmed), drink 1327,
 *   chest 536/535, ladders 827/828, extract 832; Aggie's teleport uses the standard NORMAL teleport (her own cast
 *     unknown).
 * - Which of the two mix-ups a player gets (random), and the mixed crate's creature (random).
 * - Varbits 5442-5447, 5449-5459, 5463-5464, 5466, 5468, 5477-5479 (varps 1317/1327/1328) are not used: their
 *   meaning is
 *   not in any local source; enchantments and puzzle progress are saved attributes (`swept:aggie|betty|hetty`,
 *     etc.).
 */

/**
 * Swept Away (Hallowe'en 2008, kept on this world for good): Maggie the travelling witch, camped west of the Legends'
 * Guild in 2009, needs her broom enchanted by Aggie in Draynor (the sand pattern in the witches' clearing), Betty in
 * Port Sarim (her wand, locked in a chest that opens once the menagerie in her cellar is in order) and Hetty in
 * Rimmington (an ointment that needs a newt from the mislabelled crates in her cellar). The broom stirs her cauldron of
 * goulash, and ten bowls of it each give experience as a genie's lamp does.
 *
 * Built by the content README's method. Dialogue is the RuneScape wiki's quest transcript (`archive/online/rs/transcripts-quests`),
 * word for word where it exists; the quest never reached OSRS and has no 2004 script. Ids, varbits and tiles are this
 * cache's: the quest's own varbit 5448 (varp 1327) drives Maggie's cauldron (30 stir, 50-59 a portion left, 60 empty),
 * so the stage numbers are its values; the trapdoors, Betty's chest, Hetty's crates and the magic slate's seven pens
 * (interface 799, client script 1861) have their own varbits, listed below.
 */
@Initializable
class SweptAway : Quest(Quests.SWEPT_AWAY, 160, 159, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1327
        const val VARBIT = 5448
        /** The cauldron offers Fill-bowl from 50 to 59 and is empty at 60. */
        const val VARBIT_COMPLETE = 50
        const val VARBIT_EMPTY = 60

        const val STARTED = 10            // Maggie gave her broom: Aggie, Betty and Hetty are to enchant it
        const val ENCHANTED = 20          // all three enchantments are on the broom
        const val STIR = 30               // Maggie asked for a stir of the cauldron (the cauldron's Stir option)
        const val STIRRED = 40            // stirred: Maggie has a treat
        const val COMPLETE = 100

        // The other varbits the cache's objects and the slate read
        const val VB_BETTY_TRAPDOOR = 5469   // loc 39442: 0 closed, 1 open
        const val VB_HETTY_TRAPDOOR = 5465   // loc 39444
        const val VB_CHEST = 5467            // loc 39443 in Betty's cellar: 0 shut, 1 open
        val VB_CRATES = intArrayOf(5460, 5461, 5462)   // locs 39445-39447, west to east: 0 the wrong label, 1 newts, 2 toads, 3 both
        val VB_PENS = intArrayOf(5470, 5471, 5472, 5473, 5474, 5475, 5476) // holding, bat, blackbird, rat, snail, spider, lizard

        const val ENCHANT_AGGIE = 1
        const val ENCHANT_BETTY = 2
        const val ENCHANT_HETTY = 4
        /** One saved flag per witch: swept:aggie, swept:betty, swept:hetty. */
        fun enchantAttr(flag: Int) = when (flag) { ENCHANT_AGGIE -> "/save:swept:aggie"; ENCHANT_BETTY -> "/save:swept:betty"; else -> "/save:swept:hetty" }
        const val ATTR_BETTY_ASKED = "/save:swept:betty-asked"
        const val ATTR_LOTTIE = "/save:swept:lottie"
        const val ATTR_HETTY_ASKED = "/save:swept:hetty-asked"
        const val ATTR_NEWT_GIVEN = "/save:swept:newt-given"
        const val ATTR_GUS = "/save:swept:gus"            // 0 not yet, 1 the deal is made, 2 the crates are labelled right
        const val ATTR_CRATES = "/save:swept:crates"      // which of the two possible mix-ups this player's crates are
        const val ATTR_PICKED = "/save:swept:picked"      // crate * 4 + creature (1 newt, 2 toad) of the one look, -1 none
        const val ATTR_BOWLS = "/save:swept:bowls"
        /** One-shot: the witch's own dialogue answers this once (the "something else" option). */
        const val ATTR_SKIP = "swept:skip"

        val MAGGIE = NPCs.MAGGIE_8078
        val CLEARING_AGGIE = NPCs.AGGIE_8207
        const val BROOM = Items.BROOMSTICK_14057
        const val GOULASH = Items.GOULASH_14058
        const val OINTMENT = Items.BROOM_OINTMENT_14062
        const val NEWT = Items.NEWT_14064
        val LABELS = intArrayOf(Items.NEWT_LABEL_14065, Items.TOAD_LABEL_14066, Items.NEWTS_AND_TOADS_LABEL_14067)
        const val WAND = Items.BETTYS_WAND_14068
        const val SLATE = Items.MAGIC_SLATE_14069

        val DRAYNOR_RETURN = Location(3086, 3258, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.SWEPT_AWAY)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SWEPT_AWAY, stage) }
        fun done(player: Player) = isQuestComplete(player, Quests.SWEPT_AWAY)
        fun active(player: Player) = stage(player) in STARTED until COMPLETE
        fun enchanted(player: Player, flag: Int): Boolean = getAttribute(player, enchantAttr(flag), false)
        fun hasBroom(player: Player) = inInventory(player, BROOM) || inEquipment(player, BROOM)

        /** Records one witch's enchantment; the third moves the quest on. */
        fun enchant(player: Player, flag: Int) {
            setAttribute(player, enchantAttr(flag), true)
            if (enchanted(player, ENCHANT_AGGIE) && enchanted(player, ENCHANT_BETTY) && enchanted(player, ENCHANT_HETTY)) setStage(player, ENCHANTED)
        }

        fun bowlsTaken(player: Player): Int = getAttribute(player, ATTR_BOWLS, 0)

        fun refresh(player: Player) = player.questRepository.getQuest(Quests.SWEPT_AWAY).updateVarps(player)

        /**
         * Aggie (922), Betty (583) and Hetty (307) keep their own DialoguePlugins; each calls this first (one `// academy:`
         * line) and Swept Away answers while the witch has a part in it. The "something else" option sets [ATTR_SKIP]
         * and reopens the witch's own dialogue, which then passes through here once.
         */
        @JvmStatic
        fun answer(player: Player, npc: NPC): Boolean {
            if (getAttribute(player, ATTR_SKIP, false)) { removeAttribute(player, ATTR_SKIP); return false }
            if (!active(player)) return false
            val dialogue: Any = when (npc.id) {
                NPCs.AGGIE_922 -> AggieDraynorDialogue()
                NPCs.BETTY_583 -> if (enchanted(player, ENCHANT_BETTY)) return false else BettySweptDialogue()
                NPCs.HETTY_307 -> if (enchanted(player, ENCHANT_HETTY) || (getAttribute(player, ATTR_NEWT_GIVEN, false) && inInventory(player, OINTMENT))) return false else HettySweptDialogue()
                else -> return false
            }
            openDialogue(player, dialogue, npc)
            return true
        }

        /** Back to the witch's own dialogue, past [answer]. */
        fun ownDialogue(player: Player, npc: NPC) {
            setAttribute(player, ATTR_SKIP, true)
            openDialogue(player, npc.id, npc)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Maggie?? the travelling", ln++)
            line(player, "witch, at her caravan west of the !!Legends' Guild??.", ln++)
            ln++
            line(player, "There are no requirements for this quest.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Maggie is brewing something special in her cauldron, but", ln++, true)
        line(player, "it needs a stir with an enchanted broomstick.", ln++, true)
        ln++
        if (stage < ENCHANTED) {
            line(player, "I need to take !!Maggie's broom?? to three witches and ask", ln++)
            line(player, "each of them to enchant it:", ln++)
            line(player, "!!Aggie?? in !!Draynor Village??", ln++, enchanted(player, ENCHANT_AGGIE))
            line(player, "!!Betty?? in !!Port Sarim??", ln++, enchanted(player, ENCHANT_BETTY))
            line(player, "!!Hetty?? in !!Rimmington??", ln++, enchanted(player, ENCHANT_HETTY))
            if (!hasBroom(player)) line(player, "I seem to have lost the broom. !!Maggie?? may have another.", ln++)
            ln++
            if (!enchanted(player, ENCHANT_AGGIE) && SweptAwayListeners.inClearing(player)) {
                line(player, "To enchant the broom I must sweep away !!4?? of the !!16?? sand", ln++)
                line(player, "lines, leaving only !!4 small triangles?? and nothing else.", ln++)
            }
            if (!enchanted(player, ENCHANT_BETTY) && getAttribute(player, ATTR_BETTY_ASKED, false)) {
                line(player, "Betty needs her !!wand??, locked in a chest in her cellar. Her", ln++)
                line(player, "apprentice !!Lottie?? says it opens once every creature of the", ln++)
                line(player, "menagerie is in its own pen.", ln++)
                if (inInventory(player, WAND)) line(player, "I have the wand: I should give it to !!Betty??.", ln++)
            }
            if (!enchanted(player, ENCHANT_HETTY) && getAttribute(player, ATTR_HETTY_ASKED, false)) {
                when {
                    inInventory(player, OINTMENT) -> line(player, "Hetty made a !!broom ointment??: I should rub it on the broom.", ln++)
                    getAttribute(player, ATTR_GUS, 0) == 2 -> line(player, "Gus's crates are labelled: I need a !!newt?? from the newt crate.", ln++)
                    else -> {
                        line(player, "Hetty needs a !!newt?? from the crates in her cellar, but !!Gus??", ln++)
                        line(player, "the delivery ghoul has mixed up all of their labels.", ln++)
                    }
                }
            }
        } else {
            line(player, "Aggie, Betty and Hetty have all enchanted the broom.", ln++, true)
            ln++
            when (stage) {
                ENCHANTED -> line(player, "I should take the broom back to !!Maggie??.", ln++)
                STIR -> {
                    line(player, "Maggie wants me to stir her !!cauldron?? with the enchanted", ln++)
                    line(player, "broom.", ln++)
                }
                STIRRED -> line(player, "I've stirred the cauldron: I should tell !!Maggie??.", ln++)
            }
        }
        if (stage >= COMPLETE) {
            line(player, "I stirred the cauldron. Maggie was brewing goulash all along!", ln++, true)
            line(player, "She let me keep the broom, and I can dip a bowl in her", ln++, true)
            line(player, "cauldron for ten bowlfuls of magical goulash.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Swept Away!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, BROOM, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "Maggie's broomstick", ln++)
        drawReward(player, "10 bowls of goulash, each worth", ln++)
        drawReward(player, "10x a skill's level in experience", ln++)
        addItemOrDrop(player, Items.BOWL_1923)
    }

    /** Quest.start would set stage 10, which is this quest's own first stage. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        val value = when {
            stage >= COMPLETE -> minOf(VARBIT_COMPLETE + bowlsTaken(player), VARBIT_EMPTY)
            else -> stage
        }
        setVarbit(player, VARBIT, value, true)
        SweptAwayListeners.sync(player)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

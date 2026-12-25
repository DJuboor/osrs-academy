package content.quest.catapultconstruction

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - 4443 = 2 is "repaired" (29438). 1 (29436) may be the pre-rot catapult.
 * - The catapult's firing animation is the loc's own seq 1223.
 * - Projectile and impact graphics are 857 and 406, reused from the Castle Wars catapult.
 * - Spawn tiles: the engineer at 2185,3199 (RS wiki NPC map) and guard 7120 at 2181,3184 (RS wiki). Regicide's guard
 *   1200 stays at 2187,3184, so two guards now stand by the catapult.
 * - **Builder grid:** origin pixel (65, -2) on the 18-pixel grid; the row offset of the frames measured from the
 *   screenshot may be one row off visually. Validation is consistent with itself either way.
 * - **Builder components:** enum 1355 is read as the selected piece's overlay; the purpose of 1358 is unknown and it
 *   only gets the angle.
 * - **Builder rotation:** the turn direction follows the "Rotate-Left" label (+512 yaw is anticlockwise).
 * - **Piece shapes** come from the tray in the screenshot; all ten solution outlines matched a unique piece and
 *   turn.
 * - **Firing panel:** button ids 9/11 for direction, 24/25 for weight and 3 for Fire.
 * - **Schematics:** dialogue option buttons are assumed to be 2/3/4.
 * - **Firing camera:** position 4 tiles behind the catapult at height 900, look-at 20 tiles out along the bearing.
 */

/**
 * Catapult Construction (February 2008): the catapult guard outside the Tyras Camp forgot to treat the catapult's wood
 * and it has rotted. General Hining lets you repair it: his lost young engineer has the schematics, the parts are cut
 * from mahogany and mithril nails, and the dwarven metal parts are stuck in Port Sarim with Thaki, who only hands them
 * to a sailor. The two sides of the frame are fitted on the cache's own builder (interfaces 681 and 683), then the
 * catapult is aimed at three marked boulders east of the camp (interfaces 682 and 680).
 *
 * Built by the content README's method for a quest with no 2004 script and no OSRS helper: the stage is the cache's varbit 4396
 * (varp 1190 bits 0-5; the engineer shows at 10 to 25, the sleeping sailor at 20, the searchable one at 25 to 55, the
 * clientscripts treat 60 as done), the builder's pieces are varbits 4397 to 4439, the target rocks 4440 to 4442 and the
 * catapult itself 4443; dialogue is the RuneScape wiki transcript word for word.
 */
@Initializable
class CatapultConstruction : Quest(Quests.CATAPULT_CONSTRUCTION, 148, 147, 2, VARP, VARBIT, 0, 5, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1190
        const val VARBIT = 4396
        const val VARBIT_COMPLETE = 60

        // The stage is the varbit itself until the quest completes (100 here, 60 in the cache).
        const val STARTED = 5         // the guard asked for help
        const val SEE_HINING = 8      // agreed to speak to General Hining
        const val LETTER = 10         // Hining gave the engineer's letter; the engineer shows in the forest
        const val DELIVERED = 15      // the letter is with the engineer
        const val ASKED_ENGINEER = 16 // told him the General sent you
        const val SCHEMATICS = 18     // he gave the schematics
        const val PARTS_MADE = 19     // the mahogany parts are cut
        const val READ_LETTER = 20    // read the chief engineer's letter: metal parts from Rolad
        const val SPOKEN_ROLAD = 25   // Rolad sent them to Port Sarim with Thaki
        const val SPOKEN_THAKI = 30   // Thaki wants a sailor
        const val METAL_PARTS = 35    // Thaki handed over the metal parts
        const val BUILDING = 40       // the guard opened the builder at least once
        const val BUILT = 45          // both sides fitted: the catapult is repaired
        const val TESTING = 50        // agreed to test it
        const val TESTED = 55         // all three boulders hit
        const val COMPLETE = 100

        /** The catapult by the camp (locs 3976 to 3978): 0 rotten, 1 sound, 2 repaired. */
        const val VB_CATAPULT = 4443
        const val CATAPULT_REPAIRED = 2

        val MAHOGANY_PARTS = (Items.MAHOGANY_CATAPULT_PART_12597..Items.MAHOGANY_CATAPULT_PART_12606).toList().toIntArray()

        fun stage(player: Player) = getQuestStage(player, Quests.CATAPULT_CONSTRUCTION)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.CATAPULT_CONSTRUCTION, stage) }
        fun hasAllWoodenParts(player: Player) = MAHOGANY_PARTS.all { inInventory(player, it) }
        fun hasAllParts(player: Player) = hasAllWoodenParts(player) && inInventory(player, Items.METAL_CATAPULT_PARTS_12596)
        fun ready(player: Player) = player.questRepository.getQuest(Quests.CATAPULT_CONSTRUCTION).hasRequirements(player)

        fun unlockMeridian(player: Player) {
            MusicEntry.getSongs().values.firstOrNull { it.name.equals("Meridian", true) }?.let { player.musicPlayer.unlock(it.id, true) }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!catapult guard??", ln++)
            line(player, "just north of the !!Tyras Camp??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Regicide??", ln++, isQuestComplete(player, Quests.REGICIDE))
            line(player, "Level 42 !!Fletching??", ln++, getStatLevel(player, Skills.FLETCHING) >= 42)
            line(player, "Level 44 !!Construction??", ln++, getStatLevel(player, Skills.CONSTRUCTION) >= 44)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "The guard by the Tyras Camp catapult forgot to treat its wood,", ln++, stage > STARTED)
        line(player, "and now the frame has rotted.", ln++, stage > STARTED)
        if (stage == STARTED) line(player, "He wants me to help him so he can keep his job.", ln++)
        if (stage == SEE_HINING) line(player, "I should speak to !!General Hining??, inside the camp towards the back.", ln++)
        if (stage >= LETTER) {
            ln++
            line(player, "General Hining will let me help repair the catapult.", ln++, true)
        }
        if (stage == LETTER) {
            line(player, "I must take the !!engineer's letter?? to the !!catapult engineer??,", ln++)
            line(player, "who is somewhere in the forest north of the catapult.", ln++)
        }
        if (stage in DELIVERED until SCHEMATICS) {
            line(player, "I delivered the letter to the catapult engineer.", ln++, true)
            line(player, "I should convince him to let me help with the repairs.", ln++)
        }
        if (stage >= SCHEMATICS) {
            line(player, "The engineer gave me a copy of the catapult schematics.", ln++, true)
        }
        if (stage in SCHEMATICS until READ_LETTER) {
            line(player, "I should study the !!schematics?? and ask to read the !!letter??", ln++)
            line(player, "to find out what the parts must be made from.", ln++)
        }
        if (stage >= READ_LETTER && stage < BUILT) {
            if (hasAllWoodenParts(player)) {
                line(player, "I have made the mahogany parts for the catapult.", ln++, true)
            } else {
                line(player, "I need to make the parts from !!10 mahogany planks?? and", ln++)
                line(player, "!!90 mithril nails??, with a !!hammer??, a !!saw?? and a !!knife??.", ln++)
            }
        }
        if (stage in READ_LETTER until SPOKEN_ROLAD) {
            line(player, "The metal parts were ordered from !!Rolad??, whose workshop is", ln++)
            line(player, "on !!Ice Mountain??.", ln++)
        }
        if (stage in SPOKEN_ROLAD until METAL_PARTS) {
            line(player, "Rolad sent !!Thaki the delivery dwarf?? to !!Port Sarim?? with them.", ln++)
        }
        if (stage == SPOKEN_THAKI) {
            line(player, "Thaki will only hand the parts to a !!sailor??.", ln++)
            line(player, "Perhaps I can look the part with the right !!hat??.", ln++)
        }
        if (stage in METAL_PARTS until BUILT) {
            line(player, "Thaki gave me the metal catapult parts.", ln++, true)
            line(player, "I should take all the parts to the !!catapult guard?? and", ln++)
            line(player, "fit both sides of the frame.", ln++)
        }
        if (stage >= BUILT) {
            ln++
            line(player, "I have repaired the Tyras Camp catapult.", ln++, true)
        }
        if (stage in BUILT until TESTED) {
            line(player, "The guard wants me to !!test its aim?? on the three marked", ln++)
            line(player, "boulders.", ln++)
        }
        if (stage == TESTED) {
            line(player, "The catapult hit all three boulders.", ln++, true)
            line(player, "I should talk to the !!catapult guard??.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "<col=FF0000>QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Catapult Construction!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.METAL_CATAPULT_PARTS_12596, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "15,000 Construction XP", ln++)
        drawReward(player, "5,000 Fletching XP", ln++)
        drawReward(player, "30 teak planks, 2,000 coins", ln++)
        drawReward(player, "An adamant halberd", ln++)
        drawReward(player, "More damage with Castle Wars catapults", ln++)
        rewardXP(player, Skills.CONSTRUCTION, 15000.0)
        rewardXP(player, Skills.FLETCHING, 5000.0)
        platform.market.CoinFlow.pay(player, "quests", 2000)
        addItemOrDrop(player, Items.TEAK_PLANK_8781, 30)
        addItemOrDrop(player, Items.ADAMANT_HALBERD_3200, 1)
        setVarbit(player, VB_CATAPULT, CATAPULT_REPAIRED, true)
    }

    /** Quest.start would set stage 10; this quest's stages are the cache's varbit values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.REGICIDE) &&
            getStatLevel(player, Skills.FLETCHING) >= 42 && getStatLevel(player, Skills.CONSTRUCTION) >= 44

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        if (stage >= BUILT) setVarbit(player, VB_CATAPULT, CATAPULT_REPAIRED, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

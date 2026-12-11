package content.quest.contact

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Contact! (2007): the High Priest of Sophanem wants his citizens out of Menaphos. Jex shows the way under the Temple
 * of the Lesser Gods: the ruined bank, a dark maze of traps, and a cavern where Osman's agent Kaleef lies dead and
 * Maisa waits across a chasm. Osman is talked into coming, a giant scarab forms around him, and its death ends it.
 *
 * Built by the content README's method for a quest with no 2004 script: steps and stage numbers are the OSRS quest helper's
 * (the cache's own varbit 3274 runs 10 to 130; this engine reads 100 as complete, so stages here are a tenth of it),
 * dialogue is the OSRS wiki transcript's, ids and tiles are this world's cache and map, spawns are OSRS's.
 */
@Initializable
class Contact : Quest(Quests.CONTACT, 39, 38, 1, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 964
        /** Ten times the stage while in progress, 130 when complete. Osman outside Sophanem is drawn at 70 and 80. */
        const val VARBIT = 3274
        const val VARBIT_COMPLETE = 130
        /** 1 shows Sophanem's stonemason, stall keepers and guards (5261 to 5275). */
        const val VB_PEOPLE = 3275
        /** 1 shows the bankers of the repaired bank (5257, 5259). */
        const val VB_BANKERS = 3276
        /** Al Kharid's Osman (5282): 0 himself, 2 the man who is not Osman, 3 nobody. */
        const val VB_OSMAN = 3280
        /** 1 hides Maisa (5280) from her side of the chasm. */
        const val VB_MAISA_GONE = 3284

        const val STARTED = 1          // "Yes.": the High Priest tells of the bridge
        const val HEARD = 2            // the bridge scene is over: ideas wanted
        const val SEE_JEX = 3          // "Is there any way into Menaphos from below?"
        const val INVESTIGATE = 4      // Jex: the cellar, the trapdoor, the tunnels
        const val READ_PARCHMENT = 5   // Kaleef's parchment has been read
        const val FETCH_OSMAN = 6      // Maisa trusts you: Osman must come himself
        const val OSMAN_COMING = 7     // persuaded: he waits outside Sophanem
        const val OSMAN_SNEAKING = 8   // "a secret entrance to the north"
        const val FIND_OSMAN = 9       // he has been gone for hours
        const val SCARAB = 10          // the cavern shook: the giant scarab
        const val SCARAB_DEAD = 11     // Osman steps out of the shadows
        const val REPORT = 12          // back to the High Priest
        const val COMPLETE = 100

        const val ATTR_MAISA_FAILED = "/save:contact:maisa-failed"
        const val ATTR_OSMAN_REFUSED = "/save:contact:osman-refused"
        const val ATTR_BEEN_BELOW = "/save:contact:been-below"
        /** Wishes left in the combat lamp: 2 when the quest ends. */
        const val ATTR_WISHES = "/save:contact:lamp-wishes"
        /** Set once Osman has replaced a Keris for nothing. */
        const val ATTR_KERIS_FREE = "/save:contact:keris-replaced"

        const val KERIS = 10581
        val KERISES = intArrayOf(10581, 10582, 10583, 10584)
        const val PARCHMENT = 10585
        const val COMBAT_LAMP = 10586
        const val COINS = 995
        const val TINDERBOX = 590
        const val UNLIT_TORCH = 596
        const val LIT_TORCH = 594

        fun stage(player: Player) = getQuestStage(player, Quests.CONTACT)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.CONTACT, stage) }
        fun done(player: Player) = stage(player) >= COMPLETE
        fun ownsKeris(player: Player) = KERISES.any { inInventory(player, it) || inEquipment(player, it) || inBank(player, it) }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to the !!High Priest?? in", ln++)
            line(player, "the temple in the south-west of !!Sophanem??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Prince Ali Rescue??", ln++, isQuestComplete(player, Quests.PRINCE_ALI_RESCUE))
            line(player, "To have completed !!Icthlarin's Little Helper??", ln++, isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER))
            line(player, "To be able to defeat a !!level 191?? enemy", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "The High Priest of Sophanem wants his citizens home from", ln++, stage > HEARD)
        line(player, "Menaphos, whose guards fired on him at the bridge.", ln++, stage > HEARD)
        if (stage <= HEARD) {
            line(player, "I should give the !!High Priest?? an idea for getting in.", ln++)
        }
        if (stage == SEE_JEX) {
            line(player, "There may be tunnels of the Sect of Scabaras under the", ln++)
            line(player, "city. I should ask !!Jex?? at the !!Temple of the Lesser Gods??", ln++)
            line(player, "in the north-east corner of Sophanem.", ln++)
        }
        if (stage > SEE_JEX) {
            line(player, "Jex told me of tunnels under his temple's cellar.", ln++, true)
            ln++
        }
        if (stage == INVESTIGATE || stage == READ_PARCHMENT) {
            line(player, "I should take a !!light source?? and a !!tinderbox?? down the", ln++)
            line(player, "!!trapdoor?? in the cellar and follow the tunnels, minding", ln++)
            line(player, "the traps, to the ladder in the south-west.", ln++)
            if (stage == READ_PARCHMENT) {
                line(player, "I found the body of !!Kaleef??, an agent of Osman's sent to", ln++)
                line(player, "meet a contact from Menaphos. I should find the !!contact??.", ln++)
            }
        }
        if (stage > READ_PARCHMENT) {
            line(player, "Beyond the tunnels I found Osman's agent Kaleef dead,", ln++, true)
            line(player, "and Maisa, his spy in Menaphos, across a chasm.", ln++, true)
            ln++
        }
        if (stage == FETCH_OSMAN) {
            line(player, "Maisa will help Sophanem's citizens if !!Osman?? comes to", ln++)
            line(player, "meet her. I should talk to him in !!Al Kharid??.", ln++)
        }
        if (stage == OSMAN_COMING || stage == OSMAN_SNEAKING) {
            line(player, "Osman agreed. I should meet him outside the !!gates of??", ln++)
            line(player, "!!Sophanem??.", ln++)
        }
        if (stage > OSMAN_SNEAKING) {
            line(player, "Osman came to Sophanem and went into the tunnels alone.", ln++, true)
            ln++
        }
        if (stage == FIND_OSMAN) {
            line(player, "He has been gone for hours. I should look for him in the", ln++)
            line(player, "!!cavern?? beyond the tunnels.", ln++)
        }
        if (stage == SCARAB) {
            line(player, "A !!giant scarab?? formed in the cavern and Osman vanished.", ln++)
            line(player, "I must kill it.", ln++)
        }
        if (stage > SCARAB) {
            line(player, "I killed the giant scarab.", ln++, true)
            ln++
        }
        if (stage == SCARAB_DEAD) {
            line(player, "I should speak to !!Osman?? in the cavern.", ln++)
        }
        if (stage == REPORT) {
            line(player, "Maisa will help the citizens home. I should tell the", ln++)
            line(player, "!!High Priest?? in Sophanem.", ln++)
        }
        if (stage >= COMPLETE) {
            line(player, "Sophanem's citizens came home among Menaphos's dead,", ln++, true)
            line(player, "and the High Priest rewarded me.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Contact!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, KERIS, 250)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "7,000 Thieving XP", ln++)
        drawReward(player, "A combat lamp with two wishes of", ln++)
        drawReward(player, "7,000 XP in a combat skill", ln++)
        drawReward(player, "Keris", ln++)
        drawReward(player, "Access to Sophanem's bank", ln++)
        rewardXP(player, Skills.THIEVING, 7000.0)
        setAttribute(player, ATTR_WISHES, 2)
        addItemOrDrop(player, COMBAT_LAMP)
        player.musicPlayer.unlock(616)
    }

    /** Quest.start would set stage 10; this quest's stages are a tenth of its varbit's values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.PRINCE_ALI_RESCUE) && isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /**
     * What the cache draws from: the stage itself (Osman outside the gates at 70 and 80), the city's people once the
     * quarantine is over (Icthlarin's Little Helper done), the bankers once the bank is the player's to use, Al
     * Kharid's Osman replaced by his double while he is away, and Maisa gone once Osman has reached her.
     */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage * 10, true)
        setVarbit(player, VB_PEOPLE, if (isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER)) 1 else 0, true)
        setVarbit(player, VB_BANKERS, if (ContactListeners.bankOpen(player)) 1 else 0, true)
        setVarbit(player, VB_OSMAN, if (stage in OSMAN_SNEAKING..SCARAB_DEAD) 2 else 0, true)
        setVarbit(player, VB_MAISA_GONE, if (stage in INVESTIGATE..FIND_OSMAN) 0 else 1, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

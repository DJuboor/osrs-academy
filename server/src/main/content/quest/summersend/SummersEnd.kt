package content.quest.summersend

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
 * - **NPC roles from cache models:**
 *   - 8135 real-world Summer and 8114 realm Summer.
 *   - 8115/8117/8119 elders in the farm and outside the cave.
 *   - 8136/8137/8138 elders in the cave.
 *   - 8116/8118/8120 the coloured souls (the second model of each elder).
 *   - 8128 Beast whole, 8130 chest open, 8131 weak.
 *   - 8126 the quest's dark core; 8127, the attackable one, is left to Corp.
 * - **Animations:**
 *   - Beast: 10053 cast, 10059 devour, 10386 recoil, 10388 bend, 10410 charge, 10385 death (frame group 2463).
 *   - Dark core: 10387 out, 10394 trapped (frame group 2538).
 *   - Player and elders: 390 for Meranek's strike, 811 for Jallek's cast, 645 for blessing, 832/733 for
 *     logs/lighting.
 * - **Spot animations, inferred from model and recolour:**
 *   - 1824/1823/1825 the bolt, its splits and its landing.
 *   - 1805/1808/1807 the souls (red/yellow/blue).
 *   - 1817/1818/1816 the charges and 1820/1819/1821 the releases.
 *   - 1814/1813/1815 the coloured shots.
 *   - 1810 Meranek's strike, 1829/1830 Jallek's spell and its hit.
 * - **Fire pit states:** 38817-38821 are one to five loads, by model order; 38827 is the lit pyre (white recolour).
 *   38822-38826 and 38828 are treated as other pit states and accepted for use-with but never shown.
 * - **Grave to Bless mapping by model:** 37971 -> 38829, 37973 -> 38831, 37975 -> 38830, 37977 -> 38832, 37979 ->
 *   38833.
 * - **Tiles not confirmed walkable:**
 *   - Summer at 3232,3734 and the rubble at 3226,3737 (inside the farmhouse, between the beds and the table).
 *   - The patrol rectangle 2922-2962 x 4302-4328.
 *   - The farm arrival 2944,4285, from upstream's portal offset.
 *   - The elders' standing tiles in the farm and rooms, the room 1 arrival 2886,4373, and the Beast's start tiles
 *     2898,4396 / 2940,4380 / 2985,4382.
 * - **Numbers scaled from RS3 by dividing by 10:** bolt damage 45-105, shove 5-14, core touch 10-30, empty-grave
 *   drain 30-60, bless cost 5 prayer points, root chop chance, hole lifetime 16 ticks, core after 4+2n bolts.
 * - **Invented short lines (no source):**
 *   - Summer to a player who has not finished Spirit of Summer.
 *   - "Summer has gone on to her rest." after the quest.
 *   - "You should lure the Beast in here first."
 *   - "The Beast is still in this chamber."
 *   - "You have no reason to do that."
 *   - "You need prayer points to bless the grave."
 *   - The level-shortfall message, the root, chop and inventory messages, and the death message.
 *   - The quest-start options are titled "Start Summer's End?".
 */

/**
 * Summer's End (released 2008, RS only: it never reached OSRS). The sequel to Spirit of Summer: the Spirit Beast has
 * broken free and is crashing through the veil, and Summer and the three elders ask for help to lure it into the cave
 * north of the farm and destroy it there in three rooms (fire, the dark core, the graves).
 *
 * Sources: the RS wiki's quest page and transcript (archive/online/rs), the cache's own ids and varbits, and upstream
 * merge request 1933 (journal text). There is no 2004 script and no OSRS quest helper. The stage is varbit 5331 (varp
 * 1306 bits 0-5), which the client's quest list reads as complete at 35, and the cache's roots (38846/38848/38850) show
 * as uncuttable at 0, 5 and 10: so the lure is stage 10 and the first room 15. Varbit 5333 (bit 7) swaps the cave
 * mouth: 0 is open in the real world (38815 -> 37749) and shut in the Spirit Realm (38816 -> 37750), 1 the reverse.
 */
@Initializable
class SummersEnd : Quest(Quests.SUMMERS_END, 158, 157, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 1306
        const val VARBIT = 5331
        const val VARBIT_COMPLETE = 35
        /** The cave mouth: 1 once it is collapsed in the real world (and so open in the Spirit Realm). */
        const val VARBIT_CAVE = 5333

        const val STARTED = 5      // Summer took the player into the veil: the elders explain
        const val LURE = 10        // collapse the cave in the real world and lure the Beast in with a new kind of soul
        const val ROOM_FIRE = 15   // the first room: three pyres for Meranek
        const val ROOM_CORE = 20   // the second room: trap the dark core three times for Jallek
        const val ROOM_GRAVES = 25 // the third room: bless the graves at the Beast's matching attacks
        const val DESTROYED = 30   // the Beast is gone: speak to the elders outside the cave
        const val COMPLETE = 100   // varbit 35

        const val FIREMAKING = 47
        const val HUNTER = 35
        const val MINING = 45
        const val PRAYER = 55
        const val SUMMONING = 23
        const val WOODCUTTING = 37

        // saved progress (kept through deaths and logouts, as 2009's checkpoints were)
        const val ATTR_PYRES = "/save:summersend:pyres"           // bitmask of lit fire pits, 0-4
        const val ATTR_TRAPPED = "/save:summersend:trapped"       // dark cores trapped, 0-3
        const val ATTR_STRUCK = "/save:summersend:struck"         // bitmask of elders whose backlash landed (Erik 1, Jallek 2, Meranek 4)
        const val ATTR_FAITH = "/save:summersend:faith"           // 1 said Saradomin would be with them, 2 did not
        const val ATTR_TALKED = "/save:summersend:talked"         // bitmask of first-time talks: 1 Summer, 2 Meranek, 4 Jallek, 8 Erik
        const val ATTR_CORPSE = "/save:summersend:corpse"         // 0 the real-world corpse can be looted, 1 the spirit-world one
        const val ATTR_NO_ASK = "/save:summersend:no-ask"         // "Yes, and don't ask me again" at the realm's edge

        val GHOSTSPEAK = intArrayOf(Items.GHOSTSPEAK_AMULET_552, Items.GHOSTSPEAK_AMULET_4250)

        fun stage(player: Player) = getQuestStage(player, Quests.SUMMERS_END)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SUMMERS_END, stage) }

        fun ghostspeak(player: Player) = anyInEquipment(player, *GHOSTSPEAK)
        fun hasRing(player: Player) = inInventory(player, Items.JENNICAS_RING_13566) || inEquipment(player, Items.JENNICAS_RING_13566)

        fun flag(player: Player, attr: String, bit: Int) = getAttribute(player, attr, 0) and bit != 0
        fun setFlag(player: Player, attr: String, bit: Int) = setAttribute(player, attr, getAttribute(player, attr, 0) or bit)

        fun meetsLevels(player: Player) =
            getStatLevel(player, Skills.FIREMAKING) >= FIREMAKING && getStatLevel(player, Skills.HUNTER) >= HUNTER &&
            getStatLevel(player, Skills.MINING) >= MINING && getStatLevel(player, Skills.PRAYER) >= PRAYER &&
            getStatLevel(player, Skills.SUMMONING) >= SUMMONING && getStatLevel(player, Skills.WOODCUTTING) >= WOODCUTTING

        /**
         * Summer's blessing on Jennica's ring at the end of the quest: it then passes the weak and the invisible spirit
         * portals too. The ring's portals belong to Spirit of Summer's code, which asks this.
         */
        @JvmStatic fun ringBlessed(player: Player) = isQuestComplete(player, Quests.SUMMERS_END)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var line = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by talking to !!Summer?? at the", line++, false)
            line(player, "!!abandoned farm?? in the !!Wilderness??.", line++, false)
            line++
            line(player, "Minimum requirements:", line++, false)
            line(player, "!!Level $FIREMAKING Firemaking.??", line++, getStatLevel(player, Skills.FIREMAKING) >= FIREMAKING)
            line(player, "!!Level $HUNTER Hunter.??", line++, getStatLevel(player, Skills.HUNTER) >= HUNTER)
            line(player, "!!Level $MINING Mining.??", line++, getStatLevel(player, Skills.MINING) >= MINING)
            line(player, "!!Level $PRAYER Prayer.??", line++, getStatLevel(player, Skills.PRAYER) >= PRAYER)
            line(player, "!!Level $SUMMONING Summoning.??", line++, getStatLevel(player, Skills.SUMMONING) >= SUMMONING)
            line(player, "!!Level $WOODCUTTING Woodcutting.??", line++, getStatLevel(player, Skills.WOODCUTTING) >= WOODCUTTING)
            line(player, "!!A fairly high Constitution level and a higher Woodcutting??", line++, false)
            line(player, "!!level will be an advantage.??", line++, false)
            line++
            line(player, "I also need to have completed the following quests:", line++, false)
            line(player, "!!Spirit of Summer.??", line++, isQuestComplete(player, Quests.SPIRIT_OF_SUMMER))
            limitScrolling(player, line, true)
            return
        }
        line(player, "As I approached the farm, I felt the ground shaking and I", line++, true)
        line(player, "found Summer waiting for me by the portal. She looked", line++, true)
        line(player, "scared and insisted that I come back to the Beast's realm", line++, true)
        line(player, "with her.", line++, true)
        if (stage >= LURE) {
            line++
            line(player, "Summer brought me to the portal at the farm and we", line++, true)
            line(player, "ended up in a horribly bright place where the three elders", line++, true)
            line(player, "were waiting for us. They explained that the Spirit Beast", line++, true)
            line(player, "has broken free from the prison they set up last time I", line++, true)
            line(player, "went there and it is now stronger than ever. Over the", line++, true)
            line(player, "centuries, it has been attempting to break through into", line++, true)
            line(player, "Gielinor and, with its new powers, it is now closer than", line++, true)
            line(player, "ever to achieving this, so they asked me if I could help", line++, true)
            line(player, "defeating it.", line++, true)
        }
        if (stage >= ROOM_FIRE) {
            line++
            line(player, "The elders wanted me to lure the Beast into the cave north", line++, true)
            line(player, "of the farm, but the entrance had collapsed. I used my", line++, true)
            line(player, "Mining skills to collapse the cave in the real world, which", line++, true)
            line(player, "opened it up in the Beast's realm. I then used a familiar to", line++, true)
            line(player, "lure the Beast in there.", line++, true)
        } else if (stage >= LURE) {
            line++
            line(player, "The spirits have previously tried to defeat the beast, but", line++, false)
            line(player, "failed. We will now try again, but first I have to !!lure it into??", line++, false)
            line(player, "!!the cave north of the farm??. The elders suggest that I lure", line++, false)
            line(player, "it the same way as I did before - using a !!familiar?? - but it", line++, false)
            line(player, "has to be a !!familiar of a completely new kind?? and not one", line++, false)
            line(player, "of the three categories I used before.", line++, false)
            if (getVarbit(player, VARBIT_CAVE) == 0) {
                line(player, "The cave entrance is closed in the Beast's realm: I must", line++, false)
                line(player, "!!collapse the cave entrance?? in the !!real world?? to open it.", line++, false)
            }
        }
        if (stage >= ROOM_CORE) {
            line++
            line(player, "Once inside the cave, I cut logs from the cursed willow", line++, true)
            line(player, "roots growing from the walls. I used the logs to create", line++, true)
            line(player, "big pyres which burned with a supernatural intensity and", line++, true)
            line(player, "fooled the Beast into thinking they were souls. When it", line++, true)
            line(player, "came up to devour the souls, it recoiled in surprise and", line++, true)
            line(player, "Meranek got a chance to strike at its chest. After a few", line++, true)
            line(player, "blows, he managed to break through the shield protecting", line++, true)
            line(player, "its chest and the Beast fled into the next chamber.", line++, true)
        } else if (stage >= ROOM_FIRE) {
            line++
            line(player, "Now that the Beast is in place, we can start fighting it", line++, false)
            line(player, "according to the elders' plan. !!Meranek?? told me that the", line++, false)
            line(player, "Beast has a weakness in its chest and I must help", line++, false)
            line(player, "!!exposing this weakness??. I will do so by gathering !!cursed??", line++, false)
            line(player, "!!logs from the roots growing in the cave?? and create !!large??", line++, false)
            line(player, "!!fires in the already existing fire pits??. The cursed logs burn", line++, false)
            line(player, "with a supernatural intensity, which the Beast hopefully", line++, false)
            line(player, "will mistake for a soul. As it tries to devour the soul, it will", line++, false)
            line(player, "get burned and !!Meranek?? will have a chance to strike at it.", line++, false)
            line(player, "The Beast will now be trying to attack me, so I must be", line++, false)
            line(player, "prepared to !!avoid its attacks?? by !!looking at, as well as??", line++, false)
            line(player, "!!listening to?? what it does.", line++, false)
        }
        if (stage >= ROOM_GRAVES) {
            line++
            line(player, "I followed the Beast into the second chamber and Jallek", line++, true)
            line(player, "explained to me that all the soul fragments the Beast", line++, true)
            line(player, "devours and draws energy from has formed into a", line++, true)
            line(player, "separate creature within the Beast's chest. It was now", line++, true)
            line(player, "free to escape and I used my Hunter skills to trap it in", line++, true)
            line(player, "holes I had dug in the soft soil. When the Beast tried to", line++, true)
            line(player, "get it back out, Jallek cast a weakening spell at its head.", line++, true)
            line(player, "After a couple of hits, the Beast fled into the last", line++, true)
            line(player, "chamber of the cave.", line++, true)
        } else if (stage >= ROOM_CORE) {
            line++
            line(player, "After !!Meranek?? had shattered the Beast's breast plate, it", line++, false)
            line(player, "fled into the second chamber of the cave. I went in there", line++, false)
            line(player, "and !!Jallek?? explained to me that we must now use a spell to", line++, false)
            line(player, "weaken the Beast. I must wait for the !!dark core?? to escape", line++, false)
            line(player, "from the hole in the Beast's chest and then !!dig holes in??", line++, false)
            line(player, "!!the soft soil?? around the cave and use my Hunter skills to", line++, false)
            line(player, "!!lure the dark core into the holes??. It will be attracted to me", line++, false)
            line(player, "so I can use myself as bait. When the Beast bends over to", line++, false)
            line(player, "get the dark core out of the hole, !!Jallek?? will have a chance", line++, false)
            line(player, "to cast his spell at the Beast's head.", line++, false)
        }
        if (stage >= DESTROYED) {
            line++
            line(player, "The last chamber of the cave held Summer's, Jennica's,", line++, true)
            line(player, "and the three elders' graves. The three elders projected", line++, true)
            line(player, "themselves into the graves and I blessed them with holy", line++, true)
            line(player, "power to cause a backlash of energy at the Beast when", line++, true)
            line(player, "it was charging its own powers. After each of the three", line++, true)
            line(player, "spirits had damaged the Beast, it was finally destroyed!", line++, true)
        } else if (stage >= ROOM_GRAVES) {
            line++
            line(player, "I followed the Beast into the third chamber of the cave,", line++, false)
            line(player, "where the elders and Summer were buried four hundred", line++, false)
            line(player, "years ago. Now that the Beast is weakened, we can use", line++, false)
            line(player, "!!holy power?? to defeat it for good. The !!three elders?? will jump", line++, false)
            line(player, "between their !!graves?? and I must infuse them with holy", line++, false)
            line(player, "power by !!blessing the gravestones?? by the graves they", line++, false)
            line(player, "are currently in. Doing so will allow them to strike at the", line++, false)
            line(player, "Beast. However, this must be !!timed to the Beast's own??", line++, false)
            line(player, "!!attacks??, so that when the Beast is charging up an attack", line++, false)
            line(player, "of a particular type - which I can tell apart by !!color and??", line++, false)
            line(player, "!!shape?? - I must bless the grave which holds the !!elder of??", line++, false)
            line(player, "!!that same type??. This will cause a backlash of energy and", line++, false)
            line(player, "harm the Beast. To defeat it, the !!elders must strike once??", line++, false)
            line(player, "!!each??.", line++, false)
        }
        if (stage == DESTROYED) {
            line++
            line(player, "I should talk to the !!elders??: they want to speak to me", line++, false)
            line(player, "!!outside the cave??.", line++, false)
        }
        if (stage >= COMPLETE) {
            line++
            line(player, "I talked to the elders and they asked me to come outside", line++, true)
            line(player, "and talk to them there. They had some something they", line++, true)
            line(player, "wanted to give me.", line++, true)
            line++
            line(player, "I talked to the elders and Summer outside of the cave", line++, true)
            line(player, "and they were very thankful for everything I'd done for", line++, true)
            line(player, "them - they are finally free from the Beast's torment!", line++, true)
            line(player, "They sealed off the cave entrance. Summer gave a", line++, true)
            line(player, "proper blessing to Jennica's ring, and Meranek gave me", line++, true)
            line(player, "his shield. Then they were finally allowed to die as they", line++, true)
            line(player, "should've done a long time ago.", line++, true)
            line++
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", line++, false)
        }
        limitScrolling(player, line, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Summer's End!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.SPIRIT_SHIELD_13734, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "1,500 Summoning XP", ln++)
        drawReward(player, "5,000 Hunter, Mining and Woodcutting XP", ln++)
        drawReward(player, "10,000 Prayer XP", ln++)
        drawReward(player, "15,000 Firemaking XP", ln++)
        drawReward(player, "A spirit shield and the ability to wield spirit shields", ln++)
        drawReward(player, "A blessing on Jennica's ring", ln++)
        rewardXP(player, Skills.SUMMONING, 1500.0)
        rewardXP(player, Skills.HUNTER, 5000.0)
        rewardXP(player, Skills.MINING, 5000.0)
        rewardXP(player, Skills.WOODCUTTING, 5000.0)
        rewardXP(player, Skills.PRAYER, 10000.0)
        rewardXP(player, Skills.FIREMAKING, 15000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = isQuestComplete(player, Quests.SPIRIT_OF_SUMMER) && meetsLevels(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

package content.quest.anothersliceofham

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Hotspot n -> artefact n by OSRS SLICE_ARTIFACT order (armour, shield, helmet, sword, axe, mace) for dig spots
 *   23290, 23293, 23296, 23534, 23301, 23304.
 * - Sigmund forms: 3716 showdown, 3717/3718/3719 protect melee/missiles/magic (cache headicons 0/1/2), 3720 no
 *   prayer; his stats (70 hp, 55 att/str/def) and sword animation 451.
 * - H.A.M. guard = 3715 "Guard" (the quest's 3710-3727 block). Cutscene NPCs 3723/3724/3725/3726, Zanik 5857, Ur-tag
 *   5858.
 * - Animations/graphics: sphere smash 6107, crouch 2111, brushing 6159, cheer 862, falling 4367, flash 1052, hostage
 *   walk 6151 (6150/6151 are 5862's own), train sound 2400.
 * - Tiles: dig entry (2520,5606), DK exit (2695,5278,1), station (2488,5537), Dorgesh-Kaan sphere landing
 *   (2704,5363), tower/ village tiles in the 9812 copy, the tunnel's patrol route
 *   (2404,5533)->(2400,5540)->(2399,5544)->(2397,5551), the last guard at (2412,5529), Sigmund's spawn (2546,5512).
 * - The Dorgesh-Kaan exit is 2696,5277,1 (2695,5278 is not a tile to stand on).
 */

/**
 * Another Slice of H.A.M. (2008): the Dorgesh-Kaan - Keldagrim train link is held up by an archaeological dig. The
 * player digs up six artefacts for Tegdak; the ancient mace among them goes with Zanik to the goblin scribe, then by
 * Oldak's spheres to the Goblin Village, where Grubfoot names Zanik the Chosen Commander, H.A.M. snipers break up her
 * speech and Sigmund carries her off to tie her to the new tracks. Two goblin sergeants help the player through the
 * H.A.M. tunnel; the mace's special attack strips Sigmund's prayers.
 *
 * No 2004 script exists. Dialogue is the OSRS wiki transcript word for word
 * (`archive/online/osrs/transcripts-quests/Transcript_Another Slice of H.A.M..wikitext`); steps and tiles are the OSRS
 * quest helper's; ids, varbits and the people each stage shows are this cache's (`server/dumps/530/config`): the quest's
 * varbit is 3550 in varp 997 (0 to 10 while in progress, 11 when done: the post-quest Alvijar 5887 and Tegdak 5869
 * show at 11, the sergeants 5889/5890 at the swamp at 8 and 9, 5891/5892 in the cave at 9, the swamp ladder 23282 at
 * 8 to 10), the six dig spots are varbits 3551 to 3556 (0 artefact, 1 dug, 2 handed in) and Zanik at the dig is varbit
 * 3557. Stage numbers are the varbit's, so journal, code and guide share them; complete is 100 here.
 */
@Initializable
class AnotherSliceOfHam : Quest(Quests.ANOTHER_SLICE_OF_HAM, 138, 137, 1, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 997
        const val VARBIT = 3550
        const val VARBIT_COMPLETE = 11
        const val VARBIT_ZANIK_AT_DIG = 3557
        /** The six dig spots, hotspot 1 to 6 by the helper's order, each with the artefact it gives and its clean form. */
        val DIG_VARBITS = intArrayOf(3551, 3552, 3553, 3554, 3555, 3556)

        const val STARTED = 1           // Ur-tag: help at the dig in the south-west of the city
        const val DIGGING = 2           // Tegdak gave the trowel and brush
        const val DUG_ALL = 3           // all six handed in: Zanik takes the mace to the scribe
        const val SEEN_SCRIBE = 4       // the scribe: ask the surface generals; Oldak can make a sphere
        const val IN_VILLAGE = 5        // Oldak's spheres: Zanik and the player are in the Goblin Village
        const val SNIPERS = 6           // the generals' gathering was attacked: kill the two H.A.M. snipers
        const val KIDNAPPED = 7         // Sigmund has Zanik: talk to the generals
        const val SERGEANTS = 8         // the sergeants wait at the Lumbridge Swamp Caves
        const val INFILTRATE = 9        // into the H.A.M. tunnel below the swamp caves
        const val BEATEN_SIGMUND = 10   // Sigmund is gone: untie Zanik
        const val COMPLETE = 100

        val QUEST = Quests.ANOTHER_SLICE_OF_HAM

        const val TEGDAK = NPCs.TEGDAK_5868
        const val ZANIK = NPCs.ZANIK_5861          // the railway's Zanik, and the one who follows the player
        const val ZANIK_DIG = 5888                 // the cache's wrapper: Zanik 5870 at the dig while varbit 3557 is 1
        const val ZANIK_CUTSCENE = NPCs.ZANIK_5857
        const val ALVIJAR = NPCs.AMBASSADOR_ALVIJAR_5863
        val BUILDERS = intArrayOf(5864, 5865, 5866, 5867)
        const val MOSSFISTS = NPCs.SERGEANT_MOSSFISTS_5871
        const val SLIMETOES = NPCs.SERGEANT_SLIMETOES_5872
        const val URTAG = NPCs.UR_TAG_5799
        const val URTAG_CUTSCENE = NPCs.UR_TAG_5858
        const val SCRIBE = NPCs.GOBLIN_SCRIBE_5786
        const val OLDAK = NPCs.OLDAK_6392
        const val WARTFACE = NPCs.GENERAL_WARTFACE_4494
        const val BENTNOZE = NPCs.GENERAL_BENTNOZE_4493
        const val HAM_ARCHER = NPCs.HAM_ARCHER_5859
        const val HAM_MAGE = NPCs.HAM_MAGE_5860
        const val GUARD = 3715                     // "Guard", level 22, the quest's H.A.M. guard (3710-3727 is the quest's block)
        const val TICKET_GOBLIN = 5879
        const val TICKET_DWARF = 5886
        /** Sigmund's showdown forms: no prayer yet, protect from melee, missiles, magic (headicons 0, 1, 2), no prayer left. */
        const val SIGMUND_SHOWDOWN = 3716
        const val SIGMUND_MELEE = 3717
        const val SIGMUND_RANGED = 3718
        const val SIGMUND_MAGIC = 3719
        const val SIGMUND_NOPRAYER = 3720

        /** Dirty artefact to clean artefact, by hotspot 1 to 6 (OSRS SLICE_ARTIFACT_n: armour, shield, helmet, sword, axe, mace). */
        val DIRTY = intArrayOf(Items.ARTEFACT_11049, Items.ARTEFACT_11055, Items.ARTEFACT_11053, Items.ARTEFACT_11057, Items.ARTEFACT_11051, Items.ARTEFACT_11059)
        val CLEAN = intArrayOf(Items.ARMOUR_SHARD_11048, Items.SHIELD_FRAGMENT_11054, Items.HELMET_FRAGMENT_11052, Items.SWORD_FRAGMENT_11056, Items.AXE_HEAD_11050, Items.MACE_11058)
        const val MACE = Items.ANCIENT_MACE_11061
        const val TROWEL = Items.TROWEL_676
        const val BRUSH = Items.SPECIMEN_BRUSH_670
        const val GV_SPHERE = Items.GOBLIN_VILLAGE_SPHERE_11060
        const val DK_SPHERE = Items.DORGESH_KAAN_SPHERE_10972

        const val ATTR_ZANIK = "slice:zanik"
        const val ATTR_SPHERE_TRIP = "/save:slice:oldak-teleported"

        fun stage(player: Player) = getQuestStage(player, QUEST)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, QUEST, stage) }
        fun handedIn(player: Player) = DIG_VARBITS.count { getVarbit(player, it) == 2 }
        fun name(player: Player) = player.username.replaceFirstChar { it.uppercase() }

        fun unlockMusic(player: Player, name: String) {
            MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, true) }
        }

        /**
         * What this quest has to say when the player talks to an NPC another listener owns (the Goblin Village
         * generals in RfdGoblins). Returns true when this quest took the conversation.
         */
        fun answer(player: Player, npc: NPC): Boolean {
            val stage = stage(player)
            return when (npc.id) {
                WARTFACE, BENTNOZE -> when (stage) {
                    IN_VILLAGE -> if (zanik(player) == null) false else { GeneralsCutscene(player).start(); true }
                    SNIPERS -> { SliceInstances.enterVillage(player); true }
                    in KIDNAPPED until COMPLETE -> { DialogueLabeller.open(player, GeneralsDialogue(), npc); true }
                    else -> false
                }
                else -> false
            }
        }

        // ---------------------------------------------------------------- Zanik following the player

        fun zanik(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_ZANIK, null)?.takeIf { it.isActive }

        /** Zanik leaves the railway and follows the player until dismissed or the player logs out. */
        fun followMe(player: Player, from: Location = player.location) {
            if (zanik(player) != null) return
            val npc = NPC(ZANIK, from)
            npc.isRespawn = false
            npc.isWalks = false
            npc.init()
            setAttribute(player, ATTR_ZANIK, npc)
            setVarbit(player, VARBIT_ZANIK_AT_DIG, 0, true)
            registerLogoutListener(player, ATTR_ZANIK) { dismiss(it) }
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (!npc.isActive || !player.isActive || zanik(player) !== npc) { if (npc.isActive) npc.clear(); return true }
                    val far = npc.location.z != player.location.z || !npc.location.withinDistance(player.location, 10)
                    if (SliceInstances.followTick(player, npc)) return true
                    if (far) npc.properties.teleportLocation = player.location.transform(0, -1, 0)
                    else if (!npc.location.withinDistance(player.location, 1) && !npc.pulseManager.hasPulseRunning())
                        npc.pulseManager.run(object : MovementPulse(npc, player, Pathfinder.SMART) {
                            override fun pulse(): Boolean { npc.face(player); return true }
                        }, PulseType.STANDARD)
                    return false
                }
            })
        }

        /** Zanik goes back to the railway dig. */
        fun dismiss(player: Player) {
            zanik(player)?.let { poofClear(it) }
            removeAttribute(player, ATTR_ZANIK)
            clearLogoutListener(player, ATTR_ZANIK)
            if (stage(player) in DUG_ALL until COMPLETE) setVarbit(player, VARBIT_ZANIK_AT_DIG, 1, true)
        }

        /** Fades to black, moves the player, fades back. */
        fun fadeTeleport(player: Player, to: Location, after: () -> Unit = {}) {
            lock(player, 7)
            GameWorld.Pulser.submit(object : Pulse(1) {
                var t = 0
                override fun pulse(): Boolean {
                    when (t++) {
                        0 -> player.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_TO_BLACK_120))
                        3 -> player.properties.teleportLocation = to
                        4 -> { player.interfaceManager.closeOverlay(); player.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_FROM_BLACK_170)) }
                        6 -> { player.interfaceManager.closeOverlay(); unlock(player); after(); return true }
                    }
                    return false
                }
            })
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Ur-tag?? in his house in", ln++)
            line(player, "!!Dorgesh-Kaan??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!Death to the Dorgeshuun??", ln++, isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN))
            line(player, "To have completed !!The Giant Dwarf??", ln++, isQuestComplete(player, Quests.THE_GIANT_DWARF))
            line(player, "To have completed !!The Dig Site??", ln++, isQuestComplete(player, Quests.THE_DIG_SITE))
            line(player, "Level 15 !!Attack??", ln++, hasLevelStat(player, Skills.ATTACK, 15))
            line(player, "Level 25 !!Prayer??", ln++, hasLevelStat(player, Skills.PRAYER, 25))
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Ur-tag asked me to help with the archaeological dig holding", ln++, stage > STARTED)
        line(player, "up the new train link to Keldagrim.", ln++, stage > STARTED)
        if (stage == STARTED) line(player, "I should talk to !!Tegdak?? in the !!railway tunnel?? south-west of the city.", ln++)
        if (stage >= DIGGING) {
            ln++
            line(player, "Tegdak asked me to extract, clean and hand in six artefacts.", ln++, stage > DIGGING)
            if (stage == DIGGING) line(player, "I have handed in !!${handedIn(player)}?? of the six artefacts.", ln++)
        }
        if (stage >= DUG_ALL) {
            ln++
            line(player, "Zanik and I took the ancient mace to the goblin scribe.", ln++, stage > DUG_ALL)
            if (stage == DUG_ALL) line(player, "I should take !!Zanik?? and the mace to the !!goblin scribe??.", ln++)
        }
        if (stage >= SEEN_SCRIBE) {
            line(player, "He suggested we ask the generals in the Goblin Village.", ln++, stage > SEEN_SCRIBE)
            if (stage == SEEN_SCRIBE) line(player, "Perhaps !!Oldak?? can help Zanik and me get there.", ln++)
        }
        if (stage >= IN_VILLAGE) {
            ln++
            line(player, "Oldak's spheres took us to the Goblin Village.", ln++, stage > IN_VILLAGE)
            if (stage == IN_VILLAGE) line(player, "Zanik and I should talk to the !!goblin generals??.", ln++)
        }
        if (stage >= SNIPERS) {
            line(player, "Snipers on a tower attacked the gathering of goblins.", ln++, stage > SNIPERS)
            if (stage == SNIPERS) line(player, "I must get to the !!tower?? and kill them with !!Ranged?? or !!Magic??.", ln++)
        }
        if (stage >= KIDNAPPED) {
            ln++
            line(player, "Sigmund has kidnapped Zanik!", ln++, stage > KIDNAPPED)
            if (stage == KIDNAPPED) line(player, "I should talk to the !!generals?? about rescuing her.", ln++)
        }
        if (stage >= SERGEANTS) {
            line(player, "The generals sent two sergeants to help me.", ln++, stage > SERGEANTS)
            if (stage == SERGEANTS) line(player, "They are waiting at the !!Lumbridge Swamp Caves?? entrance.", ln++)
        }
        if (stage >= INFILTRATE) {
            line(player, "We went down into H.A.M.'s tunnel below the swamp caves.", ln++, stage > INFILTRATE)
            if (stage == INFILTRATE) {
                line(player, "I must get past the !!guards?? and rescue Zanik from !!Sigmund??.", ln++)
                line(player, "The !!ancient mace's?? special attack can take away prayers.", ln++)
            }
        }
        if (stage >= BEATEN_SIGMUND) {
            line(player, "I defeated Sigmund.", ln++, stage > BEATEN_SIGMUND)
            if (stage == BEATEN_SIGMUND) line(player, "I must !!untie Zanik?? before the train comes!", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "Zanik is safe and the train link to Keldagrim is open.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Another Slice of H.A.M.!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, MACE, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "3,000 Mining XP", ln++)
        drawReward(player, "3,000 Prayer XP", ln++)
        drawReward(player, "The ancient mace", ln++)
        drawReward(player, "A Dorgesh-Kaan sphere", ln++)
        drawReward(player, "Goblin Village spheres from Oldak", ln++)
        drawReward(player, "Free use of the Keldagrim train", ln++)
        rewardXP(player, Skills.MINING, 3000.0)
        rewardXP(player, Skills.PRAYER, 3000.0)
        if (!inInventory(player, MACE) && !inEquipment(player, MACE) && !inBank(player, MACE)) addItemOrDrop(player, MACE)
        addItemOrDrop(player, DK_SPHERE)
        setVarbit(player, VARBIT_ZANIK_AT_DIG, 0, true)
        dismiss(player)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN) && isQuestComplete(player, Quests.THE_GIANT_DWARF) &&
            isQuestComplete(player, Quests.THE_DIG_SITE) && hasLevelStat(player, Skills.ATTACK, 15) && hasLevelStat(player, Skills.PRAYER, 25)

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

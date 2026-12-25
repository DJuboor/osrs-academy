package content.quest.asoulsbane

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
 * - Room entry tiles: one tile in from each room's exit object (3015,5244; 3054,5244; 3060,5210; 3085,5210 /
 *   3021,5210; 2967,5211,1). All monster spots are read by eye around the helper's tiles. Every spot goes through
 *   `free()`, which takes the nearest tile `RegionManager.isTeleportPermitted` allows; still unchecked on the map.
 * - Tolna boy = 3644, surface Tolna = 1732→5462, human Tolna = 3643. These come from the OSRS order and the dump.npc
 *   multinpc.
 * - Rack varbit order 1 sword, 2 spear, 3 mace, 4 battleaxe (the helper's hasSword..hasBattleaxe; the model each
 *   value draws is unchecked).
 * - Rage full at 8 kills (wiki "7-8"). Bar value scaled to varbit 2036's width; whether interface 315 reads 2036 is
 *   unchecked.
 * - Spotanims 633-641 (OSRS SOULBANE_HOPE/CONF/TOLNA launch/travel/impact) assumed equal in 530. Anims from gameval:
 *   3804, 3816/3818, 3823, 3829/3831, 3836/3837, 3838.
 * - Poison severity 10 for the confusion beasts and heads.
 * - The Varrock flashback house tile (region 12853 local 40,4) and the rift flashback tiles (region 13109).
 * - Written messages with no source (to replace from a transcript if one turns up):
 *   - "There's already a rope tied here."
 *   - "You tie the rope to the edge of the rift."
 *   - "The flames of Tolna's anger block the way."
 *   - "It's too dark to go in there."
 *   - "There is no way across."
 *   - "It's too dark and frightening to search that hole again."
 *   - "I should talk to Tolna."
 *   - "You don't have enough inventory space."
 */

/**
 * A Soul's Bane (2006). Launa waits at the rift east of Varrock for her son Tolna; the rift below is Tolna's mind: rooms
 * of anger, fear, confusion and hopelessness, then Tolna himself. Stages are the cache's progress varbit (2011, the quest
 * helper's SOULBANE_PROG): 0 not started .. 12 Tolna back on the surface, 13 complete. The rooms are one private copy
 * of the cache's map per player (TolnasRift); the sub-state varbits are the cache's own (RuneLite gameval SOULBANE_*).
 */
@Initializable
class ASoulsBane : Quest(Quests.A_SOULS_BANE, 115, 114, 1, VARP, PROG, 0, 1, PROG_COMPLETE) {

    companion object {
        val QUEST = Quests.A_SOULS_BANE
        const val VARP = 709
        const val PROG = 2011
        const val PROG_COMPLETE = 13

        // stages (= varbit 2011 values)
        const val TALKED_LAUNA = 1
        const val IN_ANGER = 2
        const val ANGER_DONE = 3
        const val IN_FEAR = 4
        const val FEAR_DONE = 5
        const val IN_CONFUSION = 6
        const val CONFUSION_DONE = 7
        const val IN_HOPELESS = 8
        const val HOPELESS_DONE = 9
        const val FOUND_TOLNA = 10
        const val TOLNA_BEATEN = 11
        const val TOLNA_SURFACE = 12
        const val COMPLETE = 100

        // the cache's sub-state varbits (gameval SOULBANE_*)
        const val FEAR_ENEMYDOOR = 2012
        val CONFU_DOOR_PRES = intArrayOf(2014, 2015, 2016, 2017, 2018)
        const val FEAR_KILLEDTALLY = 2019
        const val HOPE_BRIDGEPRES = 2020
        const val HOPE_KILLEDTALLY = 2021
        val FINAL_TOL_DEAD = intArrayOf(2022, 2023, 2024)
        const val TOLNA_PRES = 2025
        const val LAUNA_PRES = 2026
        const val FEAR_ENEMYDOOR_OLD = 2027
        const val ANGER_FLAMEPRES = 2028
        const val ANGER_WEAPONMULTI = 2029
        const val FEAR_EXITLIT = 2030
        const val CONFU_DOOR6OPEN = 2031
        const val RIFTROPE_PRES = 2032
        const val FINAL_SEENCUT = 2033
        const val WARNING_PRES = 2034
        const val FEAR_MONSPRES = 2035
        const val ANGER_DAMAGEDEALT = 2036
        val CONFU_HITCOUNT = intArrayOf(2037, 2038, 2039, 2040)
        const val HOPE_MONMES = 2041
        const val ANGER_DONESPECIAL = 2042
        const val WATCHEDCUTSCENE = 2560

        // NPCs (this cache's ids; the OSRS helper's SOULBANE_* in the same order)
        const val LAUNA_MULTI = 3638
        const val LAUNA = 3639
        const val LAUNA_YOUNG = 3640
        const val BRANA = 3641
        const val TOLNA = 3643
        const val TOLNA_BOY = 3644
        const val ANGRY_BEAR = 3645
        const val ANGRY_UNICORN = 3646
        const val ANGRY_RAT = 3647
        const val ANGRY_GOBLIN = 3648
        const val FEAR_REAPER = 3649
        const val CONFUSION_REAL = 3650
        val CONFUSION_FAKES = intArrayOf(3651, 3652, 3653, 3654)
        val HOPELESS_FORMS = intArrayOf(3655, 3656, 3657)
        val TOLNA_HEADS = intArrayOf(3658, 3659, 3660) // southern, eastern, northern
        const val TOLNA_SURFACE_MULTI = 1732 // shows 5462 when varbit 2025 is 1
        const val TOLNA_SURFACE_NPC = 5462

        // the rack's weapons, in the rack varbit's order (1 sword, 2 spear, 3 mace, 4 battleaxe: the helper's hasSword..hasBattleaxe)
        val ANGER_WEAPONS = intArrayOf(Items.ANGER_SWORD_7806, Items.ANGER_SPEAR_7809, Items.ANGER_MACE_7808, Items.ANGER_BATTLEAXE_7807)
        val ANGER_PREY = intArrayOf(ANGRY_UNICORN, ANGRY_BEAR, ANGRY_RAT, ANGRY_GOBLIN)

        fun stage(player: Player) = getQuestStage(player, QUEST)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, QUEST, stage) }

        fun unlockMusic(player: Player, name: String) {
            MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, true) }
        }

        /** The surface's NPCs and signs by stage: Launa leaves and Tolna waits once he is out; the signs go up when he opens his dungeon. */
        fun syncSurface(player: Player) {
            val s = stage(player)
            setVarbit(player, LAUNA_PRES, if (s >= TOLNA_SURFACE) 1 else 0, true)
            setVarbit(player, TOLNA_PRES, if (s >= TOLNA_SURFACE) 1 else 0, true)
            setVarbit(player, WARNING_PRES, if (s >= COMPLETE) 1 else 0, true)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var line = 12
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by talking to !!Launa?? at the !!Rift??", line++, false)
            line(player, "!!entrance north west of the dig site??.", line++, false)
            line++
            line(player, "There are no minimum requirements.", line++, false)
            limitScrolling(player, line, true)
            return
        }
        line(player, "I spoke with Launa next to the rift and she told me about", line++, true)
        line(player, "her lost Son.", line++, true)
        line++
        fun step(done: Int, open: Int, doneText: List<String>, openText: List<String>) {
            if (stage >= done) doneText.forEach { line(player, it, line++, true) }
            else if (stage >= open) openText.forEach { line(player, it, line++, false) }
        }
        step(IN_ANGER, TALKED_LAUNA, listOf("I heard Tolna's voice say, 'Why should I, Tolna, be trapped", "in such a wretched place? Feel my ANGER!'"),
            listOf("I should enter the !!rift?? to find !!Launa's Son, Tolna??."))
        step(ANGER_DONE, IN_ANGER, listOf("I beat the anger beasts in the rift."), listOf("I must conquer the !!anger beasts?? in the !!rift??."))
        step(IN_FEAR, ANGER_DONE, listOf("I heard Tolna's voice say, 'I'm trapped and it's so dark. I", "FEAR I may never escape this place. Mum, help me!'"),
            listOf("I must go through the door in the !!rift?? to the next area."))
        step(FEAR_DONE, IN_FEAR, listOf("I defeated the fear beasts in the rift."), listOf("I must solve the !!room of fear?? in the !!rift??."))
        step(IN_CONFUSION, FEAR_DONE, listOf("I heard Tolna's voice say, 'Where am I? How long have I", "been here? Am I still the person I once was? I hate my", "CONFUSION'."),
            listOf("I must venture into the next room of the !!rift??"))
        step(CONFUSION_DONE, IN_CONFUSION, listOf("I conquered the beasts of confusion."), listOf("I have to defeat the !!confusion room??."))
        step(IN_HOPELESS, CONFUSION_DONE, listOf("I heard Tolna's voice say, 'What's the point? Why do I defy", "such HOPELESSNESS? No-one will ever help me'."),
            listOf("The next door awaits in the !!rift??."))
        step(HOPELESS_DONE, IN_HOPELESS, listOf("I overcame the emotion of hopelessness."), listOf("I have to work through the !!hopelessness?? of the !!rift??."))
        step(FOUND_TOLNA, HOPELESS_DONE, listOf("I've discovered the physical form of Tolna, and his father."), listOf("The next doorway awaits in the !!rift??"))
        step(TOLNA_BEATEN, FOUND_TOLNA, listOf("I fought Tolna and he appears to have returned to his", "human form."),
            listOf("If I fight !!Tolna??, maybe I can destroy his physical mutation."))
        step(TOLNA_SURFACE, TOLNA_BEATEN, listOf("Tolna has repented and returned to the entrance of the", "rift."), listOf("I should talk with !!Tolna?? and see if he is OK."))
        if (stage >= COMPLETE) {
            line(player, "Tolna has set up a dungeon to help others avoid his", line++, true)
            line(player, "mistakes.", line++, true)
            line++
            line(player, "<col=FF0000>QUEST COMPLETE!</col>", line++, false)
        } else if (stage >= TOLNA_SURFACE) {
            line(player, "I need to talk with !!Tolna?? at the !!rift entrance??.", line++, false)
        }
        line++
        limitScrolling(player, line, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed A Soul's Bane!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.COINS_995, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "500 Defence XP", ln++)
        drawReward(player, "500 Hitpoints XP", ln++)
        drawReward(player, "500 coins", ln++)
        drawReward(player, "Access to Tolna's rift", ln++)
        rewardXP(player, Skills.DEFENCE, 500.0)
        rewardXP(player, Skills.HITPOINTS, 500.0)
        platform.market.CoinFlow.pay(player, "quests", 500)
        syncSurface(player)
    }

    /** Quest.start would set stage 10; this quest's stages are its varbit's values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, TALKED_LAUNA)
        player.questRepository.syncronizeTab(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, PROG, if (stage >= COMPLETE) PROG_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

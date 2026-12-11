package content.quest.shadesofmortton

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Shades of Mort'ton (2004): the diary of Herbi Flax in a shack in Mort'ton gives the recipe of Serum 207, which
 * brings Razmire the shopkeeper and Ulsquire the priest to their senses for a while. Razmire wants five Loar shades
 * dead, Ulsquire wants to see the remains and talks of the Flamtaer temple; the temple is rebuilt, its fire altar lit,
 * olive oil sanctified in the flame, logs oiled into pyre logs and a shade cremated on a funeral pyre.
 *
 * Built by the content README's method. Stages, object and item rules and dialogue are the 2004 script
 * (`archive/LostCity/.../quest_mortton` and `minigames/game_mortton`); what changed by 2009 (timber beams beside
 * planks, the rewards) is from the 2009 wiki. The stage numbers are the quest's own config values (varp 339), so the
 * journal, the guide and the code share them. The activity the quest opens is in `content.minigame.shadesofmortton`.
 */
@Initializable
class ShadesOfMortton : Quest(Quests.SHADES_OF_MORTTON, 111, 110, 3, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the stage itself while in progress, 85 when complete. */
        const val VARP = 339
        const val VARP_COMPLETE = 85

        const val READ_DIARY = 5          // the last page of the diary read
        const val MADE_SERUM = 10         // Serum 207 mixed
        const val KILL_SHADES = 15        // Razmire: kill five shades
        const val KILLED_1 = 20
        const val KILLED_2 = 25
        const val KILLED_3 = 30
        const val KILLED_4 = 35
        const val KILLED_5 = 40
        const val SHADES_TO_RAZMIRE = 45  // Razmire took two remains; his shops open
        const val SHADES_TO_ULSQUIRE = 47 // Ulsquire has seen a remains
        const val ULSQUIRE_TEMPLE = 50    // Ulsquire spoke of rebuilding the temple
        const val REBUILD_TEMPLE = 55     // first repair made
        const val CAN_LIGHT_ALTAR = 60    // the temple stood whole once
        const val CREATED_SACRED_OIL = 65
        const val CREATED_PYRE_LOGS = 70
        const val LOGS_ON_PYRE = 75
        const val LIT_PYRE = 80
        const val COMPLETE = 100

        // Items, each confirmed against this cache's names
        const val DIARY = 3395
        const val LOAR_REMAINS = 3396
        val SERUM_207 = intArrayOf(3408, 3410, 3412, 3414)   // 4, 3, 2, 1 doses
        val SERUM_208 = intArrayOf(3416, 3417, 3418, 3419)
        val OLIVE_OIL = intArrayOf(3422, 3424, 3426, 3428)
        val SACRED_OIL = intArrayOf(3430, 3432, 3434, 3436)
        const val VIAL = 229
        const val VIAL_OF_WATER = 227
        const val SWAMP_PASTE = 1941
        const val LIMESTONE = 3211
        const val LIMESTONE_BRICK = 3420
        const val ROCK = 1480
        const val TIMBER_BEAM = 8837
        const val PLANK = 960
        const val HAMMER = 2347
        const val FLAMTAER_HAMMER = 3678
        const val TINDERBOX = 590
        const val CHISEL = 1755
        const val GRIMY_TARROMIN = 203
        const val GRIMY_ROGUES_PURSE = 1533
        const val LOGS = 1511
        const val COINS = 995

        // People. The afflicted forms are the spawns; the serum shows the cured form for a while.
        const val ULSQUIRE_AFFLICTED = 1251
        const val ULSQUIRE = 1252
        const val RAZMIRE_AFFLICTED = 1253
        const val RAZMIRE = 1254
        val AFFLICTED = intArrayOf(1257, 1258, 1261, 1262)
        val LOCALS = intArrayOf(1255, 1256, 1259, 1260)
        const val APOTHECARY = 638

        // Objects, each confirmed by tile
        const val SHELF = 4062            // 3481,3279
        const val SMASHED_TABLE = 4064    // 3482,3278
        const val SIGNPOST = 4066         // 3463,3310

        const val RAZMIRE_GENERAL_STORE = 28
        const val RAZMIRE_BUILDERS_STORE = 265

        /** How long a dose of Serum 207 holds, in ticks. */
        const val CURE_TICKS = 200

        fun stage(player: Player) = getQuestStage(player, Quests.SHADES_OF_MORTTON)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.SHADES_OF_MORTTON, stage) }

        /** The quest's lasting flags (2004's %morttonmulti bits). */
        fun flag(player: Player, name: String): Boolean = getAttribute(player, "/save:mortton:$name", false)
        fun setFlag(player: Player, name: String) = setAttribute(player, "/save:mortton:$name", true)

        /** A dose of Serum 207 holds for [CURE_TICKS] for the player who gave it; Serum 208 holds for good. */
        fun cured(player: Player, who: String): Boolean =
            flag(player, "perm-$who") || getAttribute(player, "mortton:cured-$who", 0) > GameWorld.ticks
        fun cure(player: Player, who: String) = setAttribute(player, "mortton:cured-$who", GameWorld.ticks + CURE_TICKS)

        /** The item one dose down from [id] in [doses], or an empty vial after the last. */
        fun doseDown(doses: IntArray, id: Int): Int {
            val i = doses.indexOf(id)
            return if (i < 0 || i == doses.size - 1) VIAL else doses[i + 1]
        }

        /** Doses left in [id], 0 if it is not one of [doses]. */
        fun dosesIn(doses: IntArray, id: Int): Int = doses.indexOf(id).let { if (it < 0) 0 else 4 - it }

        /** Mixing Serum 207 for the first time moves the quest on (called from the herblore pulse). */
        @JvmStatic
        fun madePotion(player: Player, product: Item) {
            if (product.id in SERUM_207 && stage(player) == READ_DIARY) setStage(player, MADE_SERUM)
        }

        /** Serum 207 can be mixed once the diary's last page is read. */
        fun knowsSerum(player: Player) = stage(player) >= READ_DIARY
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by exploring the town of !!Mort'ton??", ln++)
            line(player, "which is accessible from the southern edge of !!Mort Myre??.", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Priest in Peril??", ln++, isQuestComplete(player, Quests.PRIEST_IN_PERIL))
            line(player, "!!Level 20 Crafting??", ln++, getStatLevel(player, Skills.CRAFTING) >= 20)
            line(player, "!!Level 15 Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 15)
            line(player, "!!Level 5 Firemaking??", ln++, getStatLevel(player, Skills.FIREMAKING) >= 5)
            line(player, "To be able to defeat five !!Level 40 shades??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage >= COMPLETE) {
            line(player, "I travelled to the town of Mort'ton where the people had an", ln++, true)
            line(player, "affliction. I found the diary of 'Herbi Flax' and managed to", ln++, true)
            line(player, "work out the ingredients for a special serum. The serum", ln++, true)
            line(player, "worked on the afflicted and I was able to speak to several", ln++, true)
            line(player, "villagers.", ln++, true)
            line(player, "After slaying five shades and helping to rebuild a sacred", ln++, true)
            line(player, "temple, I was able to put the shades spirits to rest. The", ln++, true)
            line(player, "town has pretty much returned to normal, except for all the", ln++, true)
            line(player, "shade activity, but now I have a way to put the shades", ln++, true)
            line(player, "spirits to rest and gain access to their treasure filled lairs!", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I can start this quest by exploring the town of Mort'ton", ln++, true)
        line(player, "which is accessible from the southern edge of Mort Myre.", ln++, true)
        if (stage >= MADE_SERUM) {
            line(player, "I made my way down through Mort Myre and found the town", ln++, true)
            line(player, "of Mort'ton. I discovered a diary which had some notes on", ln++, true)
            line(player, "a special serum in it. I made the serum.", ln++, true)
        }
        if (stage >= KILL_SHADES) {
            line(player, "I made serum 207 from tarromin, water and ashes by using", ln++, true)
            line(player, "Herbi Flax's diary. I wonder what the serum is used for?", ln++, true)
            line(player, "I used the serum on a local NPC and I've been able to ask", ln++, true)
            line(player, "a few questions about the place.", ln++, true)
            line(player, "I talked to !!Razmire Keelgan?? and he asked me to kill !!five??", ln++, stage > KILL_SHADES)
            line(player, "!!shades?? for him. He seems to hate them!", ln++, stage > KILL_SHADES)
        }
        if (stage >= SHADES_TO_RAZMIRE) {
            line(player, "I've killed five shades and showed the remains to Razmire.", ln++, true)
            line(player, "Razmire told me to show the remains to Ulsquire.", ln++, true)
        }
        if (stage >= SHADES_TO_ULSQUIRE) {
            line(player, "I showed Ulsquire the shade remains and he gave me some", ln++, true)
            line(player, "information which may be useful.", ln++, true)
        }
        if (stage >= REBUILD_TEMPLE) {
            line(player, "Ulsquire seems to know a lot about this area, he's quite", ln++, true)
            line(player, "interested in 'Flaemtaer temple' and wishes he could", ln++, true)
            line(player, "rebuild it.", ln++, true)
        }
        if (stage >= CAN_LIGHT_ALTAR) {
            line(player, "I helped rebuild the temple using limestone bricks, timber", ln++, true)
            line(player, "beams and swamp paste.", ln++, true)
        }
        if (stage >= CREATED_SACRED_OIL) {
            line(player, "When all of the temple walls were rebuilt, a fire altar", ln++, true)
            line(player, "appeared. The flame from the altar was sacred.", ln++, true)
            line(player, "I placed a flask of olive oil in the flame and it became", ln++, true)
            line(player, "sacred oil.", ln++, true)
        }
        if (stage >= CREATED_PYRE_LOGS) {
            line(player, "I used sacred oil on logs turning them into pyre logs.", ln++, true)
        }
        if (stage >= LOGS_ON_PYRE) {
            line(player, "I placed some pyre logs onto a funeral pyre.", ln++, true)
        }
        if (stage >= LIT_PYRE) {
            line(player, "I placed the shade remains on the pyre and set it on fire in", ln++, true)
            line(player, "order to put the Shades to rest.", ln++, true)
        }
        when (stage) {
            READ_DIARY -> {
                line(player, "I made my way down through !!Mort Myre?? and I found the town", ln++)
                line(player, "of !!Mort'ton??.", ln++)
                if (inInventory(player, DIARY)) {
                    line(player, "I've found a !!diary?? which has some interesting !!notes?? in it.", ln++)
                    line(player, "Perhaps this can help me?", ln++)
                } else if (inBank(player, DIARY)) {
                    line(player, "I discovered a !!diary?? which had some interesting !!notes?? in it,", ln++)
                    line(player, "I placed the book in my !!bank??.", ln++)
                } else {
                    line(player, "I discovered a !!diary?? which had some interesting !!notes?? in it.", ln++)
                    line(player, "Maybe it was important?", ln++)
                }
            }
            MADE_SERUM -> {
                if (flag(player, "used-razmire") || flag(player, "used-ulsquire")) {
                    line(player, "I made serum 207 from tarromin, water and ashes by", ln++, true)
                    line(player, "using Herbi Flax's diary. I wonder what the serum is used", ln++, true)
                    line(player, "for?", ln++, true)
                    line(player, "I used the !!serum?? on a local NPC and I've been able to ask a", ln++)
                    line(player, "few questions about the place.", ln++)
                } else {
                    line(player, "I made !!serum 207?? from tarromin, water and ashes by using", ln++)
                    line(player, "!!Herbi Flax's?? diary. I wonder what the !!serum?? is used for?", ln++)
                }
            }
            KILL_SHADES -> line(player, "I have to kill !!five?? shades.", ln++)
            KILLED_1 -> line(player, "I've killed !!one?? shade, I need to kill another !!four??.", ln++)
            KILLED_2 -> line(player, "I've killed !!two?? shades, I need to kill another !!three??.", ln++)
            KILLED_3 -> line(player, "I've killed !!three?? shades, I need to kill another !!two??.", ln++)
            KILLED_4 -> line(player, "I've killed !!four?? shades, I need to kill another !!one??.", ln++)
            KILLED_5 -> line(player, "I've killed all !!five shades??, I should return to !!Razmire?? now.", ln++)
            SHADES_TO_RAZMIRE -> line(player, "I should show the !!shade?? remains to !!Ulsquire??.", ln++)
            SHADES_TO_ULSQUIRE -> {
                line(player, "!!Ulsquire?? seems to know a lot about this area, maybe if I", ln++)
                line(player, "!!investigate?? around here a little more I can help the locals.", ln++)
            }
            ULSQUIRE_TEMPLE -> {
                line(player, "!!Ulsquire?? seems to know a lot about this area, he's quite", ln++)
                line(player, "interested in !!'Flaemtaer temple'?? and wishes he could", ln++)
                line(player, "rebuild it.", ln++)
            }
            REBUILD_TEMPLE -> {
                line(player, "I've started !!rebuilding?? the !!temple?? using !!limestone bricks??,", ln++)
                line(player, "!!timber beams?? and !!swamp paste??. I wonder what !!power?? the", ln++)
                line(player, "!!temple?? has, if any?", ln++)
                if (OLIVE_OIL.any { inInventory(player, it) }) {
                    line(player, "I have some !!olive oil?? which !!Ulsquire?? said may be useful", ln++)
                    line(player, "when the !!temple?? is constructed.", ln++)
                }
            }
            CAN_LIGHT_ALTAR -> {
                line(player, "There must be some way to make use of the !!altar?? that", ln++)
                line(player, "appears in the !!middle?? of the !!temple??.", ln++)
            }
            CREATED_SACRED_OIL -> {
                line(player, "!!Ulsquire?? said something about putting the !!Shades?? to rest by", ln++)
                line(player, "giving them a !!holy cremation??, maybe this !!oil?? can help?", ln++)
            }
            CREATED_PYRE_LOGS -> {
                line(player, "I have some !!pyre logs??, perhaps with some !!Shade?? remains I", ln++)
                line(player, "can put a !!Shade's spirit?? to rest on a funeral pyre.", ln++)
            }
            LOGS_ON_PYRE -> {
                line(player, "I need to put the !!shade remains?? on the !!funeral pyre?? and", ln++)
                line(player, "then !!light?? it in order to put the !!shade spirit?? to rest.", ln++)
            }
            LIT_PYRE -> line(player, "The !!shades spirit?? was released, I should tell !!Ulsquire??.", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Shades of Mort'ton!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, 3469, 250)
        drawReward(player, "3 Quest Points", ln++)
        drawReward(player, "2,000 Crafting XP", ln++)
        drawReward(player, "2,000 Herblore XP", ln++)
        drawReward(player, "Access to the Shades of Mort'ton activity", ln++)
        rewardXP(player, Skills.CRAFTING, 2000.0)
        rewardXP(player, Skills.HERBLORE, 2000.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 5. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, READ_DIARY)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.PRIEST_IN_PERIL) &&
            getStatLevel(player, Skills.CRAFTING) >= 20 &&
            getStatLevel(player, Skills.HERBLORE) >= 15 &&
            getStatLevel(player, Skills.FIREMAKING) >= 5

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

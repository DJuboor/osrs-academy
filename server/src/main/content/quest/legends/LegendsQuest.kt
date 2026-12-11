package content.quest.legends

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Legends' Quest (2003): Radimus Erkle sends you to map the Kharazi Jungle and bring back a gift from its people.
 *
 * Built by the content README's method from the 2004 script (`archive/LostCity/.../quest_legends`); stage numbers are the
 * quest's own config values (varp 139) and the flags are the script's `legends_bits`, kept in a saved attribute.
 *
 * The whole quest: the guild's gate, guards and doors, Radimus, the map, the forester and Gujuo ([LegendsListeners]);
 * Ungadulu's cave, the trials, the Viyeldi caves, the sacred water, the Yommi tree and the totem ([LegendsCaves]);
 * Nezikchened's three fights and the dead heroes ([LegendsCombat]). Radimus's four training sessions end the quest.
 */
@Initializable
class LegendsQuest : Quest(Quests.LEGENDS_QUEST, 82, 81, 4, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 139
        const val VARP_COMPLETE = 75
        const val COMPLETE = 100
        const val NOT_STARTED = 0
        const val REQUIRED_QUESTPOINTS = 107
        const val STARTED = 1
        const val MAPPED_JUNGLE = 2
        const val GOT_BULLROARER = 3
        const val SWUNG_BULLROARER = 4
        const val ACCEPTED_RESCUE_UNGADULU = 5
        const val FOUND_ENTRANCE = 6
        const val SPOKE_UNGADULU = 7
        const val ASKED_GUJUO_HOLY_WATER = 8
        const val FILLED_BOWL = 10
        const val SUMMONED_NEZIKCHENED_FIRE = 11
        const val DEFEATED_NEZIKCHENED_FIRE = 12
        const val GERMINATED_SEEDS = 13
        const val WATER_POOL_DRIED_UP = 14
        const val TALK_GUJUO_POOL = 15
        const val ENTER_LOWER_DUNGEON = 16
        const val CRYSTAL_PIECES_SMELTED = 17
        const val HEART_IN_RECESS = 18
        const val PUSHED_BOULDER = 19
        const val RECEIVED_DAGGER = 20
        const val DEFEATED_NEZIKCHENED_WATER = 22
        const val SACRED_WATER_COLLECTED = 25
        const val COLLECTED_TOTEM = 30
        const val SPAWNED_NEZIKCHENED_FINAL = 32
        const val DEFEATED_NEZIKCHENED_FINAL = 35
        const val REPLACED_TOTEM = 40
        const val GOT_GILDED_TOTEM = 45
        const val RETURNED_TO_RADIMUS = 50
        const val RADIMUS_TRAINING_1 = 55
        const val RADIMUS_TRAINING_2 = 60
        const val RADIMUS_TRAINING_3 = 65
        const val RADIMUS_TRAINING_4 = 70
        const val B_JUNGLE_WEST_MAPPED = 0
        const val B_JUNGLE_MIDDLE_MAPPED = 1
        const val B_JUNGLE_EAST_MAPPED = 2
        const val B_ENTERED_CAVERN = 3
        const val B_ASKED_UNGADULU_WHERE = 4
        const val B_ASKED_UNGADULU_WHO = 5
        const val B_UNGADULU_CALLED_VACU = 6
        const val B_SOUL_RUNE_USED = 7
        const val B_MIND_RUNE_USED = 8
        const val B_EARTH_RUNE_USED = 9
        const val B_LAW_RUNE_1_USED = 10
        const val B_LAW_RUNE_2_USED = 11
        const val B_OPAL_USED = 12
        const val B_JADE_USED = 13
        const val B_TOPAZ_USED = 14
        const val B_SAPPHIRE_USED = 15
        const val B_DIAMOND_USED = 16
        const val B_RUBY_USED = 17
        const val B_EMERALD_USED = 18
        const val B_GOLDEN_BOWL_USES_START = 19
        const val B_GOLDEN_BOWL_USES_END = 23
        const val B_TIED_ROPE_WINCH = 24
        const val B_DRANK_BRAVERY_POTION = 25
        const val B_SMELTING_CHUNK = 26
        const val B_SMELTING_HUNK = 27
        const val B_SMELTING_LUMP = 28
        const val B_KILLED_VIYELDI = 29
        const val B_GIVEN_DAGGER = 30
        const val B_DEFEATED_SAN_FINAL = 4
        const val B_DEFEATED_IRVIG_FINAL = 5
        const val B_DEFEATED_RANALPH_FINAL = 6

        const val ATTR_BITS = "/save:legends:bits"
        const val NOTES = Items.RADIMUS_NOTES_714
        const val NOTES_COMPLETE = Items.RADIMUS_NOTES_715
        const val BULLROARER = Items.BULL_ROARER_716

        /** Radimus's sixteen training choices, by the name his menu shows. */
        val TRAINING = linkedMapOf(
            "Attack" to Skills.ATTACK, "Defence" to Skills.DEFENCE, "Strength" to Skills.STRENGTH,
            "Hitpoints" to Skills.HITPOINTS, "Prayer" to Skills.PRAYER, "Magic" to Skills.MAGIC,
            "Woodcutting" to Skills.WOODCUTTING, "Crafting" to Skills.CRAFTING, "Smithing" to Skills.SMITHING,
            "Herblore" to Skills.HERBLORE, "Agility" to Skills.AGILITY, "Thieving" to Skills.THIEVING)

        fun stage(player: Player) = getQuestStage(player, Quests.LEGENDS_QUEST)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.LEGENDS_QUEST, stage) }
        fun bits(player: Player): Int = getAttribute(player, ATTR_BITS, 0)
        fun bit(player: Player, bit: Int) = bits(player) and (1 shl bit) != 0
        fun setBit(player: Player, bit: Int) = setAttribute(player, ATTR_BITS, bits(player) or (1 shl bit))
        fun clearBit(player: Player, bit: Int) = setAttribute(player, ATTR_BITS, bits(player) and (1 shl bit).inv())
        /** Inventory, equipment and bank together (the script's obj_gettotal). */
        fun total(player: Player, item: Int) = amountInInventory(player, item) + amountInEquipment(player, item) + amountInBank(player, item)
        fun removeAll(player: Player, item: Int, bank: Boolean) {
            val container = if (bank) player.bank else player.inventory
            val amount = container.getAmount(item)
            if (amount > 0) container.remove(Item(item, amount))
        }
        /** The script's stat_random: a chance out of 256 that rises from [low] at level 1 to [high] at level 99. */
        fun statRandom(player: Player, skill: Int, low: Int, high: Int): Boolean {
            val level = getDynLevel(player, skill).coerceIn(1, 99)
            return RandomFunction.random(256) < low + (high - low) * (level - 1) / 98
        }
        /** Gujuo leaves: he is summoned per player and removed when the talk ends. */
        fun dismiss(npc: NPC) { npc.clear() }
        /** One of Radimus's four training sessions: 7,650 XP and the stage moves on by five. */
        fun train(player: Player, skill: Int) {
            val stage = stage(player)
            if (stage < RETURNED_TO_RADIMUS || stage >= RADIMUS_TRAINING_4) return
            setQuestStage(player, Quests.LEGENDS_QUEST, stage + 5)
            rewardXP(player, skill, 7650.0)
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Radimus Erkle?? in the", ln++)
            line(player, "!!Legends Guild??, North East of !!Ardougne??.", ln++)
            line(player, "To start this quest I need to complete the following:-", ln++)
            line(player, "!!'Heroes Quest'??", ln++, isQuestComplete(player, Quests.HEROES_QUEST))
            line(player, "!!'Family Crest Quest'??", ln++, isQuestComplete(player, Quests.FAMILY_CREST))
            line(player, "!!'Shilo Village Quest'??", ln++, isQuestComplete(player, Quests.SHILO_VILLAGE))
            line(player, "!!'Underground Pass Quest'??", ln++, isQuestComplete(player, Quests.UNDERGROUND_PASS))
            line(player, "!!'Waterfall Quest'??", ln++, isQuestComplete(player, Quests.WATERFALL_QUEST))
            line(player, "And gain a total of !!107 quest points??.", ln++, player.questRepository.points >= 107)
            line(player, "To complete this quest I need:-", ln++)
            for ((skill, level) in SKILLS) line(player, "!!Level $level ${Skills.SKILL_NAME[skill].lowercase()}??", ln++, getStatLevel(player, skill) >= level)
            limitScrolling(player, ln, true)
            return
        }
        if (stage >= COMPLETE) {
            line(player, "Radimus Erkle asked me to go to map the Kharazi Jungle.", ln++, true)
            line(player, "In addition, he asked me to meet with the tribe of the", ln++, true)
            line(player, "Kharazi Jungle and return with some sort of gift or token", ln++, true)
            line(player, "to display in the Legends Guild.", ln++, true)
            line(player, "Radimus Erkle granted me access to the Legends' Guild", ln++, true)
            line(player, "facilities.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
            limitScrolling(player, ln, false)
            return
        }
        val met = stage >= SWUNG_BULLROARER
        line(player, "!!Radimus Erkle?? asked me to map the !!Kharazi jungle??", ln++, met)
        line(player, "and bring back a !!gift?? to display in the !!Legends Guild??.", ln++, met)
        if (stage >= MAPPED_JUNGLE) {
            line(player, "I have mapped the Kharazi Jungle for Radimus Erkle.", ln++, true)
        } else {
            line(player, "To get in to the !!Kharazi Jungle?? I'll need-:", ln++)
            line(player, "An !!axe??.", ln++)
            line(player, "A !!machette??.", ln++)
            line(player, "The !!Radimus notes??.", ln++)
            line(player, "To map the !!Kharazi Jungle?? I'll need:-.", ln++)
            line(player, "!!Papyrus??", ln++)
            line(player, "!!Charcoal??", ln++)
        }
        if (stage >= GOT_BULLROARER) {
            line(player, "A local forester took a copy of my Kharazi map and in", ln++, true)
            line(player, if (met) "return I got a bullroarer which I used to attract 'Gujuo'." else "return I got a bullroarer which may attract a native.", ln++, true)
        }
        if (stage == MAPPED_JUNGLE || stage == GOT_BULLROARER) {
            line(player, "I need to make friends with a !!native?? and bring back a !!gift??", ln++)
            line(player, "which can be displayed in the !!Legends Guild??.", ln++)
        }
        if (stage == SWUNG_BULLROARER) {
            line(player, "I've met '!!Gujuo??', a !!Kharazi Jungle native??. Perhaps I can", ln++)
            line(player, "make friends with him?", ln++)
        }
        // One entry per step of the quest: the stage it starts at, the stage it is done at, its line while open and once done
        val steps = listOf(
            Step(ACCEPTED_RESCUE_UNGADULU, FOUND_ENTRANCE, "I agreed to help !!Gujuo?? by releasing a !!Shaman?? who is being held in some !!caves?? in !!North West Kharazi??.", "I agreed to help Gujuo by freeing a Shaman. The shaman is in some caves in North West Kharazi."),
            Step(FOUND_ENTRANCE, SPOKE_UNGADULU, "I need to get some !!Yommi tree seeds?? from !!Ungadulu??.", "The Shaman Ungadulu is trapped in a flaming octagon."),
            Step(SPOKE_UNGADULU, ASKED_GUJUO_HOLY_WATER, "!!Ungadulu?? is acting weird and talking a lot of nonsense, perhaps someone else can help me understand what he's talking about.", "Ungadulu acted strange and mentioned sacred water."),
            Step(ASKED_GUJUO_HOLY_WATER, FILLED_BOWL, "Gujuo mentioned a !!blessed vessel?? made from !!metal?? of the !!sun??. Perhaps I can get some !!sacred water?? with this?", "Gujuo said I need a blessed vessel of sun metal."),
            Step(FILLED_BOWL, SUMMONED_NEZIKCHENED_FIRE, "I have some !!sacred water??. It may help me to get closer to !!Ungadulu??; a !!book of binding?? may show how to release him.", "I used sacred water on flames to get into octagon."),
            Step(SUMMONED_NEZIKCHENED_FIRE, DEFEATED_NEZIKCHENED_FIRE, "I used the book of binding on Ungadulu and a demon called !!Nezikchened?? appeared. I need to release !!Ungadulu??.", "I used the book of binding to force the demon Nezikchened out of Ungadulu. I then slew the demon."),
            Step(DEFEATED_NEZIKCHENED_FIRE, GERMINATED_SEEDS, "I need !!Yommi tree seeds?? from !!Ungadulu??, to !!germinate?? in !!sacred water?? before planting them in !!fertile soil??.", "I used sacred water to germinate the Yommi tree seeds that Ungadulu gave me."),
            Step(GERMINATED_SEEDS, WATER_POOL_DRIED_UP, "I have some !!germinated Yommi tree seeds??. I just need to plant them now in some !!fertile soil??, with more !!sacred water?? to hand.", "The sacred pool dried up before I could grow the tree."),
            Step(WATER_POOL_DRIED_UP, TALK_GUJUO_POOL, "I need to get some more !!sacred water?? in order for the !!Yommi tree?? to grow. Maybe !!Gujuo?? knows what has happened.", "Gujuo said the sacred water source is in the Viyeldi caves."),
            Step(TALK_GUJUO_POOL, ENTER_LOWER_DUNGEON, "I need a !!bravery potion?? (!!Snake weed?? and !!Ardrigal??) before I can enter the !!Viyeldi caves?? under Ungadulu's.", "I had to make a bravery potion in order to enter the caves."),
            Step(ENTER_LOWER_DUNGEON, CRYSTAL_PIECES_SMELTED, "I need to find the source of !!sacred water??, which may be protected. Three !!crystals?? may fit a !!lava furnace??.", "I fixed chunks of crystal into dragon heart shape."),
            Step(CRYSTAL_PIECES_SMELTED, HEART_IN_RECESS, "I have a !!dragon heart?? crystal which might help me to gain access to the !!sacred water??.", "I made a glowing dragon heart stone which gave me access to a strange cave."),
            Step(HEART_IN_RECESS, DEFEATED_NEZIKCHENED_WATER, "A strange !!spirit?? seems to be guarding the !!sacred water??. I need to find a way to get some.", "I defeated the demon at the source of the sacred water."),
            Step(DEFEATED_NEZIKCHENED_WATER, SACRED_WATER_COLLECTED, "I need to collect some !!sacred water?? in order to grow a !!Yommi tree?? and make it into a !!totem pole??.", "I now have some pure sacred water."),
            Step(SACRED_WATER_COLLECTED, COLLECTED_TOTEM, "I can now try to grow a !!Yommi tree?? in order to make a !!Yommi tree totem pole??.", "I made a Yommi tree totem pole by growing a Yommi tree and watering it with sacred water."),
            Step(COLLECTED_TOTEM, DEFEATED_NEZIKCHENED_FINAL, "I need to replace the !!evil totem pole?? with the one I made, and defeat whatever !!Nezikchened?? sends.", "I fought Nezikchened and finally defeated him."),
            Step(DEFEATED_NEZIKCHENED_FINAL, REPLACED_TOTEM, "I need to replace the !!evil totem pole?? with the one I made.", "I replaced the evil totem with the good one I made."),
            Step(REPLACED_TOTEM, GOT_GILDED_TOTEM, "Perhaps !!Gujuo?? can call his people together now.", "Gujuo gave me a fine gilded totem pole."),
            Step(GOT_GILDED_TOTEM, RETURNED_TO_RADIMUS, "The !!gilded totem pole?? and my !!map?? should go to !!Radimus Erkle?? at the !!Legends Guild??.", "I've handed the totem pole and map over to Radimus."),
            Step(RETURNED_TO_RADIMUS, COMPLETE, "!!Radimus?? has offered me four !!training?? sessions inside the !!Legends Guild?? as my reward.", ""))
        for (step in steps) {
            if (stage < step.from) break
            val done = stage >= step.to
            for (text in splitLines(if (done) step.done else step.open, 58)) line(player, text, ln++, done)
        }
        limitScrolling(player, ln, false)
    }

    private class Step(val from: Int, val to: Int, val open: String, val done: String)

    private val SKILLS = listOf(Skills.MAGIC to 56, Skills.MINING to 52, Skills.AGILITY to 50, Skills.CRAFTING to 50,
        Skills.SMITHING to 50, Skills.STRENGTH to 50, Skills.THIEVING to 50, Skills.WOODCUTTING to 50,
        Skills.HERBLORE to 45, Skills.PRAYER to 42)

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Legends Guild Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.GILDED_TOTEM_750, 250)
        drawReward(player, "4 Quest Points", ln++)
        drawReward(player, "7,650 XP in each of four skills", ln++)
        drawReward(player, "Access to the Legends' Guild", ln++)
        drawReward(player, "The cape of legends and dragon square shield", ln++)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 1. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = player.questRepository.points >= 107 &&
        listOf(Quests.HEROES_QUEST, Quests.FAMILY_CREST, Quests.SHILO_VILLAGE, Quests.UNDERGROUND_PASS, Quests.WATERFALL_QUEST).all { isQuestComplete(player, it) }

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

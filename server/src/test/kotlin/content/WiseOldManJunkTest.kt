package content

import TestUtils
import content.area.draynor.QuestJunk
import content.area.draynor.WiseOldManDialogue
import content.data.Quests
import content.data.consumables.Consumables
import content.quest.KeyRing
import content.skill.construction.Storable
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/** "Could you check my things for junk, please?": the Wise Old Man takes what finished quests left behind, and nothing that is still of use. */
class WiseOldManJunkTest {
    companion object { init { TestUtils.preTestSetup(); WiseOldManDialogue().init() } }

    private fun finish(p: Player, vararg quests: Quests) = quests.forEach { p.questRepository.setStage(p.questRepository.getQuest(it), 100) }
    private fun held(p: Player, id: Int) = p.inventory.toArray().filterNotNull().filter { it.id == id }.sumOf { it.amount }
    private fun banked(p: Player, id: Int) = p.bank.toArray().filterNotNull().filter { it.id == id }.sumOf { it.amount }

    /** Talks to him, asks for the bank (1) or the inventory (2), and answers his question with [answer]. */
    private fun ask(p: Player, bank: Boolean, answer: Int = 1) {
        val npc = NPC(NPCs.WISE_OLD_MAN_2253, p.location)
        p.dialogueInterpreter.open(NPCs.WISE_OLD_MAN_2253, npc)
        p.dialogueInterpreter.handle(0, 0)
        p.dialogueInterpreter.handle(0, 3)
        p.dialogueInterpreter.handle(0, if (bank) 2 else 3)
        repeat(300) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, answer + 1) }
        assertNull(p.dialogueInterpreter.dialogue, "he comes to an end")
    }

    @Test fun leftovers_go_once_their_quest_is_done_and_not_before() {
        for (bank in listOf(true, false)) TestUtils.getMockPlayer("junk-basic$bank").use { p ->
            val box = if (bank) p.bank else p.inventory
            box.add(Item(Items.BONE_KEY_4272)); box.add(Item(Items.MAP_SCRAP_4274)); box.add(Item(Items.COINS_995, 500)); box.add(Item(Items.PORTRAIT_666))
            ask(p, bank)
            assertEquals(4, box.itemCount(), "no quest done: nothing goes")
            finish(p, Quests.GHOSTS_AHOY)
            ask(p, bank, answer = 2)
            assertEquals(4, box.itemCount(), "No keeps it all")
            ask(p, bank)
            assertEquals(listOf(Items.COINS_995, Items.PORTRAIT_666), box.toArray().filterNotNull().map { it.id }, "the portrait's quest is not done")
            assertEquals(500, box.getAmount(Items.COINS_995))
        }
    }

    @Test fun he_looks_only_where_he_was_asked_to_and_takes_every_copy() {
        TestUtils.getMockPlayer("junk-copies").use { p ->
            finish(p, Quests.CLOCK_TOWER)
            repeat(3) { p.inventory.add(Item(Items.WHITE_COG_20)) }
            p.bank.add(Item(Items.WHITE_COG_20, 7))
            ask(p, bank = true)
            assertEquals(3 to 0, held(p, Items.WHITE_COG_20) to banked(p, Items.WHITE_COG_20))
            ask(p, bank = false)
            assertEquals(0, held(p, Items.WHITE_COG_20))
        }
    }

    @Test fun an_item_two_quests_want_waits_for_both() {
        val shared = QuestJunk.AFTER.filterValues { it.size > 1 }
        assertTrue(Items.TRUTH_SERUM_6952 in shared && Items.HOLY_GRAIL_19 in shared && Items.RAILING_14 in shared)
        for ((id, quests) in shared) for (one in quests) TestUtils.getMockPlayer("junk-two$id$one").use { p ->
            p.inventory.add(Item(id))
            finish(p, one)
            ask(p, bank = false)
            assertEquals(1, held(p, id), "$id after $one alone")
            finish(p, *quests.toTypedArray())
            ask(p, bank = false)
            assertEquals(0, held(p, id), "$id after $quests")
        }
    }

    @Test fun every_item_goes_after_all_quests_and_none_with_none_done() {
        TestUtils.getMockPlayer("junk-all").use { p ->
            for (id in QuestJunk.AFTER.keys.take(400)) p.bank.add(Item(id))
            val held = p.bank.itemCount()
            assertTrue(held > 300, "$held")
            ask(p, bank = true)
            assertEquals(held, p.bank.itemCount())
            finish(p, *QuestJunk.AFTER.values.flatten().distinct().toTypedArray())
            ask(p, bank = true)
            assertEquals(0, p.bank.itemCount(), p.bank.toArray().filterNotNull().joinToString { "${it.id}" })
        }
    }

    @Test fun his_books_go_one_by_one_and_the_chicken_book_waits_for_sir_amik() {
        for (bank in listOf(true, false)) TestUtils.getMockPlayer("junk-books$bank").use { p ->
            val box = if (bank) p.bank else p.inventory
            box.add(Item(Items.STRANGE_BOOK_5507)); box.add(Item(Items.BOOK_ON_CHICKENS_7464))
            ask(p, bank)
            assertEquals(listOf(Items.BOOK_ON_CHICKENS_7464), box.toArray().filterNotNull().map { it.id })
            finish(p, Quests.RECIPE_FOR_DISASTER)
            ask(p, bank)
            assertEquals(0, box.itemCount())
        }
    }

    @Test fun asking_him_still_does_the_diary_task() {
        TestUtils.getMockPlayer("junk-diary").use { p ->
            assertFalse(p.achievementDiaryManager.getDiary(DiaryType.LUMBRIDGE).isComplete(1, 16))
            ask(p, bank = true)
            assertTrue(p.achievementDiaryManager.getDiary(DiaryType.LUMBRIDGE).isComplete(1, 16))
        }
    }

    @Test fun a_placeholder_is_no_junk() {
        TestUtils.getMockPlayer("junk-placeholder").use { p ->
            finish(p, Quests.GHOSTS_AHOY)
            p.bank.addPlaceholder(Items.BONE_KEY_4272)
            assertEquals(emptyList<Item>(), QuestJunk.find(p, p.bank))
        }
    }

    @Test fun what_he_says_fits_the_chatbox() {
        TestUtils.getMockPlayer("junk-lines").use { p ->
            val lines = QuestJunk.describe(QuestJunk.AFTER.keys.map { Item(it, 2) })
            assertTrue(lines.all { it.isNotBlank() && it.length <= 54 }, lines.filter { it.length > 54 || it.isBlank() }.toString())
            assertEquals(listOf("Clock Tower: White cog x3."), QuestJunk.describe(List(3) { Item(Items.WHITE_COG_20) }))
        }
    }

    @Test fun nothing_worn_traded_stored_or_used_up_is_on_the_list() {
        val stored = Storable.values().flatMap { s -> s.takeIds.toList() + s.displayId }.toSet()
        val wrong = QuestJunk.AFTER.keys.filter { id ->
            val def = ItemDefinition.forId(id)
            def.isTradeable || id in KeyRing.KEYS || id in stored || Consumables.getConsumableById(id) != null || def.getConfiguration<Any?>(ItemConfigParser.EQUIP_SLOT, null) != null
        }
        assertEquals(emptyList<String>(), wrong.map { "$it ${ItemDefinition.forId(it).name}" })
        // the ones a player would miss
        for (id in intArrayOf(Items.STAFF_OF_ARMADYL_84, Items.MAGIC_WHISTLE_16, Items.SLASHED_BOOK_9715, Items.RUSTY_CASKET_3849, Items.NUGGETS_680,
            Items.STONE_TABLET_699, Items.MONKEY_CORPSE_3166, Items.ENCHANTED_BAR_4007, Items.COMMORB_6635, Items.SKULL_964, Items.KGP_ID_CARD_10600))
            assertFalse(id in QuestJunk.AFTER, "$id")
    }

    /**
     * Every file that names one of these items by its constant or in an Item(..), outside the folder of a quest it waits for, was
     * read and is that quest's own talk, or makes the item and nothing from it. A file new to this list may be a new use of the item:
     * read it, and take the item off QuestJunk or let it wait for the other quest too.
     */
    @Test fun no_code_outside_its_quest_wants_it() {
        val root = File("src/main").canonicalFile
        val use = Regex("""Items\.[A-Z0-9_]*?_(\d+)\b|\bItem\((\d+)[,)]""")
        val found = java.util.TreeMap<String, java.util.TreeSet<Int>>()
        for (f in root.walkTopDown()) if (f.extension in listOf("kt", "java") && f.name != "QuestJunk.kt") for (line in f.readLines()) for (m in use.findAll(line)) {
            val id = (m.groupValues[1] + m.groupValues[2]).toInt()
            if (id in QuestJunk.AFTER && id > 1) found.getOrPut(f.relativeTo(root).path) { java.util.TreeSet() } += id
        }
        // one quest folder an item, or as many as the quests it waits for
        val folders = HashMap<Int, HashSet<String>>()
        for ((path, ids) in found) if (path.startsWith("content/quest/") && path.count { it == '/' } > 2) for (id in ids) folders.getOrPut(id) { HashSet() } += path.split('/')[2]
        val crowded = folders.filter { (id, seen) -> (seen - READ_QUESTS[id].orEmpty()).size > QuestJunk.AFTER.getValue(id).size }
        val outside = found.filterKeys { !(it.startsWith("content/quest/") && it.count { c -> c == '/' } > 2) }
        val news = outside.mapValues { (path, ids) -> ids - READ[path].orEmpty().toSet() }.filterValues { it.isNotEmpty() }
        assertTrue(crowded.isEmpty() && news.isEmpty(), "wanted by another quest: $crowded\na use outside its quest: $news")
    }

    private val READ_QUESTS = mapOf(300 to setOf("dragonslayer"), // a rat's drop
        9718 to setOf("elementalworkshop"), 9720 to setOf("elementalworkshop"), // the second workshop's crane, made at the first one's anvil
        4654 to setOf("thedigsite"), 5008 to setOf("shieldofarrav")) // the archaeologist's and Reldo's talk
    private val READ = mapOf(
        "content/area/asgarnia/ThuroDialogue.java" to listOf(666),
        "content/area/digsite/ExaminerDialogue.kt" to listOf(682, 683),
        "content/area/draynor/AggieDialogue.java" to listOf(2424),
        "content/area/draynor/LeelaDialogue.java" to listOf(2418, 2424),
        "content/area/draynor/ManorFountainDialogue.java" to listOf(271),
        "content/area/draynor/PrinceAliDialogue.java" to listOf(2418, 2424),
        "content/area/draynor/ProfessorOddensteinPlugin.java" to listOf(271, 276, 277),
        "content/area/entrana/HighPriestEntranaDialogue.kt" to listOf(4658, 4659, 4660, 4661, 4662, 4663, 4664, 4665, 4666, 4667),
        "content/area/entrana/MazionDialogue.kt" to listOf(6957),
        "content/area/falador/FaladorNodePlugin.java" to listOf(666),
        "content/area/karamja/TrufitusHandler.kt" to listOf(604, 606, 607, 608, 609, 610, 611, 618, 623, 624, 625),
        "content/area/morytania/DustyScroll.kt" to listOf(7629),
        "content/area/portsarim/RedbeardFrankDialogue.java" to listOf(432),
        "content/area/taverley/SanfewDialogue.java" to listOf(522, 523, 524, 525),
        "content/area/tutisland/RatTutorialNPC.java" to listOf(300),
        "content/area/varrock/ApothecaryDialogue.java" to listOf(756),
        "content/area/wiztower/WizardTowerPlugin.java" to listOf(290),
        "content/area/yanille/ZavisticRarveDialogue.kt" to listOf(6946, 6949, 6950, 6951, 6957),
        "content/item/CadavaPotionListener.kt" to listOf(756),
        "content/item/CauldronOfThunderListener.kt" to listOf(522, 523, 524, 525),
        "content/item/ChestKeyListener.kt" to listOf(432, 433),
        "content/item/FishbowlPlugin.java" to listOf(274),
        "content/item/FishfoodPlugin.java" to listOf(274),
        "content/item/PoisonFountainListener.kt" to listOf(274),
        "content/item/Toolbelt.kt" to listOf(604, 3209, 3213, 4620, 11156),
        "content/minigame/sorceress/GardenObjectsPlugin.kt" to listOf(2423, 2424),
        "content/npc/RatNPC.java" to listOf(300),
        "content/quest/TheKnightsSword.java" to listOf(666),
        "content/skill/crafting/SilverCraftingListener.kt" to listOf(6748),
        "content/skill/crafting/SilverProduct.kt" to listOf(4200, 6748),
        "content/skill/herblore/GrindingItem.java" to listOf(4668, 11155, 11156),
        "core/cache/def/impl/ItemDefinition.java" to listOf(6819, 6821))
}

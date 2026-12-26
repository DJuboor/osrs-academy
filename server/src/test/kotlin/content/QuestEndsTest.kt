package content

import TestUtils
import content.area.trollheim.TenzingDialogue
import content.data.Quests
import content.item.LampPlugin
import content.quest.contact.Contact
import content.quest.contact.ContactListeners
import content.quest.darknessofhallowvale.DarknessOfHallowvale
import content.quest.darknessofhallowvale.HallowvaleListeners
import content.quest.greatbrainrobbery.BrainItems
import content.quest.legacyofseergaze.LegacyOfSeergaze
import content.quest.legacyofseergaze.SeergazeListeners
import content.quest.monksfriend.MonksFriend
import content.quest.murdermystery.MurderMystery
import content.quest.recipefordisaster.Guest
import content.quest.recipefordisaster.RecipeForDisaster
import content.quest.recruitmentdrive.RecruitmentDrive
import content.quest.summersend.BeastRealm
import content.quest.summersend.ShiningSpiritDialogue
import content.quest.summersend.SummersEnd
import content.quest.swansong.SwanSong
import content.quest.swansong.SwanSongDialogues
import content.quest.templeatsenntisten.TempleAtSenntisten
import content.quest.templeatsenntisten.TempleIds
import content.quest.templeatsenntisten.TempleTalk
import content.quest.thefeud.FeudChat
import content.quest.thefeud.FeudHooks
import content.quest.thefeud.TheFeud
import content.quest.thefremennikisles.FremennikIsles
import content.quest.thefremennikisles.IslesDialogues
import core.api.isQuestComplete
import core.api.openDialogue
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** A quest gives its rewards with its end, and the lamps and tomes among them give what one of them holds. */
class QuestEndsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (quest in listOf(SwanSong(), FremennikIsles(), SummersEnd(), TempleAtSenntisten(), TheFeud(), Contact(), DarknessOfHallowvale(),
                LegacyOfSeergaze(), RecipeForDisaster(), MonksFriend(), MurderMystery(), RecruitmentDrive())) QuestRepository.register(quest)
            ContactListeners().defineListeners(); HallowvaleListeners().defineListeners(); SeergazeListeners().defineListeners()
        }
    }

    private fun stage(p: Player, quest: Quests, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(quest), stage)
    private fun xp(p: Player) = Skills.SKILL_NAME.indices.sumOf { p.skills.getExperience(it) }

    /** The pages of [quest]'s last talk up to its end, or up to [most] of them and then away; [answer] at a menu. */
    private fun talk(p: Player, quest: Quests, answer: Int, most: Int, open: (Player) -> Unit): Int {
        open(p)
        var pages = 0
        while (pages < most && p.dialogueInterpreter.dialogue != null && !isQuestComplete(p, quest)) {
            p.dialogueInterpreter.handle(0, answer + 1)
            TestUtils.advanceTicks(1, false)
            pages++
        }
        p.dialogueInterpreter.close()
        return pages
    }

    /** [quest] at [stage], its last talk left a page before its end twice, then had to the end: its [gifts] come with the end. */
    private fun ends(quest: Quests, stage: Int, gifts: Map<Int, Int>, answer: Int = 1, open: (Player) -> Unit) {
        val pages = TestUtils.getMockPlayer("ends-${quest.ordinal}-$answer").use { p ->
            stage(p, quest, stage)
            talk(p, quest, answer, 200, open).also { assertTrue(isQuestComplete(p, quest), "$quest ends") }
        }
        TestUtils.getMockPlayer("left-${quest.ordinal}-$answer").use { p ->
            stage(p, quest, stage)
            repeat(2) {
                talk(p, quest, answer, pages - 1, open)
                assertFalse(isQuestComplete(p, quest))
                for (id in gifts.keys) assertEquals(0, p.inventory.getAmount(id), "$quest, left before its end: $id")
            }
            talk(p, quest, answer, 200, open)
            assertTrue(isQuestComplete(p, quest))
            for ((id, n) in gifts) assertEquals(n, p.inventory.getAmount(id), "$quest: $id")
        }
    }

    @Test
    fun a_quests_gifts_come_with_its_end() {
        ends(Quests.SWAN_SONG, SwanSong.QUEEN_DEAD, mapOf(Items.COINS_995 to 25000)) { SwanSongDialogues.herman(it, NPC(SwanSongDialogues.HERMAN)) }
        ends(Quests.THE_FREMENNIK_ISLES, FremennikIsles.HEAD, mapOf(Items.HELM_OF_NEITIZNOT_10828 to 1)) {
            if (it.inventory.getAmount(Items.DECAPITATED_HEAD_10842) == 0) it.inventory.add(Item(Items.DECAPITATED_HEAD_10842))
            IslesDialogues.open(it, NPC(NPCs.MAWNIS_BUROWGAR_5503))
        }
        ends(Quests.SUMMERS_END, SummersEnd.DESTROYED, mapOf(Items.SPIRIT_SHIELD_13734 to 1)) {
            it.equipment.replace(Item(Items.GHOSTSPEAK_AMULET_552), EquipmentContainer.SLOT_AMULET)
            DialogueLabeller.open(it, ShiningSpiritDialogue(it.name, BeastRealm.ERIK), NPC(BeastRealm.ERIK))
        }
        ends(Quests.THE_TEMPLE_AT_SENNTISTEN, TempleAtSenntisten.CONTACT, mapOf(TempleIds.COMBAT_LAMP to 2, TempleIds.XP_LAMP to 1, TempleIds.HYMNAL to 1)) {
            TempleTalk.answer(it, NPC(TempleIds.AZZANADRA))
        }
        for (answer in 1..2) ends(Quests.THE_FEUD, 27, mapOf(Items.COINS_995 to 500), answer) { openDialogue(it, FeudChat("s114"), NPC(FeudHooks.ALI_MORRISANE)) }
    }

    @Test
    fun a_full_pack_leaves_a_quests_reward_at_the_players_feet() {
        for ((quest, reward) in listOf(Quests.MONKS_FRIEND to Item(Items.LAW_RUNE_563, 8), Quests.MURDER_MYSTERY to Item(Items.COINS_995, 2000), Quests.RECRUITMENT_DRIVE to Item(Items.INITIATE_SALLET_5574))) {
            TestUtils.getMockPlayer("full-${quest.ordinal}").use { p ->
                p.location = Location.create(3200, 3200 + quest.ordinal, 0)
                repeat(28) { p.inventory.add(Item(Items.BRONZE_PICKAXE_1265)) }
                p.questRepository.getQuest(quest).finish(p)
                assertEquals(reward.amount, GroundItemManager.get(reward.id, p.location, p)?.amount, "$quest")
            }
        }
    }

    /** Reads or rubs [item] for [skill], as its picker does once a skill is chosen; the experience it gave. */
    @Suppress("UNCHECKED_CAST")
    private fun use(p: Player, item: Int, option: String, skill: Int): Double {
        val before = xp(p)
        InteractionListeners.run(item, IntType.ITEM, option, p, p.inventory.getItem(Item(item)))
        (p.getAttribute<Any>("caller") as (Int, Player) -> Unit).invoke(skill, p)
        return xp(p) - before
    }

    @Test
    fun a_lamp_or_a_tome_gives_what_one_of_them_holds() {
        TestUtils.getMockPlayer("ends-lamps").use { p ->
            for (s in Skills.SKILL_NAME.indices) p.skills.setStaticLevel(s, 60)
            // Contact!'s lamp: two wishes
            setAttribute(p, Contact.ATTR_WISHES, 2)
            p.inventory.add(Item(Contact.COMBAT_LAMP), Item(Contact.COMBAT_LAMP))
            assertTrue(use(p, Contact.COMBAT_LAMP, "rub", Skills.ATTACK) > 0)
            assertTrue(use(p, Contact.COMBAT_LAMP, "rub", Skills.ATTACK) > 0)
            assertEquals(0.0, use(p, Contact.COMBAT_LAMP, "rub", Skills.ATTACK))
            assertEquals(0, p.inventory.getAmount(Contact.COMBAT_LAMP))
            // The Darkness of Hallowvale's tome: three pages, and one lost comes back with what is left of it
            p.inventory.add(Item(DarknessOfHallowvale.TOME_3), Item(DarknessOfHallowvale.TOME_3))
            for (page in listOf(DarknessOfHallowvale.TOME_3, DarknessOfHallowvale.TOME_2, DarknessOfHallowvale.TOME_1)) assertTrue(use(p, page, "read", Skills.ATTACK) > 0)
            assertEquals(0.0, use(p, DarknessOfHallowvale.TOME_3, "read", Skills.ATTACK))
            // Legacy of Seergaze's: three chapters
            p.inventory.add(Item(LegacyOfSeergaze.TOME_3), Item(LegacyOfSeergaze.TOME_3))
            for (chapter in listOf(LegacyOfSeergaze.TOME_3, LegacyOfSeergaze.TOME_2, LegacyOfSeergaze.TOME_1)) assertTrue(use(p, chapter, "read", Skills.ATTACK) > 0)
            assertEquals(0.0, use(p, LegacyOfSeergaze.TOME_3, "read", Skills.ATTACK))
            // The Great Brain Robbery's blessed lamp: once
            repeat(2) { p.inventory.add(Item(BrainItems.BLESSED_LAMP)) }
            fun pray(): Double {
                val before = xp(p)
                p.setAttribute("lamp", p.inventory.getItem(Item(BrainItems.BLESSED_LAMP)))
                LampPlugin().handleSelectionCallback(Skills.ATTACK, p)
                return xp(p) - before
            }
            assertTrue(pray() > 0)
            assertEquals(0.0, pray())
            assertEquals(0, p.inventory.freeSlots() - 28)
        }
    }

    @Test
    fun the_hideouts_barrel_holds_two_bars_of_each() {
        TestUtils.getMockPlayer("ends-bars").use { p ->
            fun search() = InteractionListeners.get(SeergazeListeners.BARREL, IntType.SCENERY.ordinal, "search")!!.invoke(p, Scenery(SeergazeListeners.BARREL, p.location))
            search()
            assertEquals(2, p.inventory.getAmount(Items.MITHRIL_BAR_2359))
            p.inventory.clear()
            search()
            assertEquals(0, p.inventory.getAmount(Items.MITHRIL_BAR_2359))
        }
    }

    @Test
    fun a_guest_is_freed_once() {
        TestUtils.getMockPlayer("ends-guest").use { p ->
            stage(p, Quests.RECIPE_FOR_DISASTER, RecipeForDisaster.FROZEN)
            val points = p.questRepository.points
            repeat(2) { RecipeForDisaster.freeGuest(p, Guest.DAVE, null) }
            assertEquals(1, p.questRepository.points - points)
        }
    }

    @Test
    fun tenzing_sells_his_boots_for_twelve_coins() {
        TestUtils.getMockPlayer("ends-boots").use { p ->
            fun buy() { val t = TenzingDialogue(p); t.stage = 12; t.handle(0, 0) }
            buy()
            assertEquals(0, p.inventory.getAmount(Items.CLIMBING_BOOTS_3105))
            p.inventory.add(Item(Items.COINS_995, 12))
            buy()
            assertEquals(1, p.inventory.getAmount(Items.CLIMBING_BOOTS_3105))
            assertEquals(0, p.inventory.getAmount(Items.COINS_995))
        }
    }
}

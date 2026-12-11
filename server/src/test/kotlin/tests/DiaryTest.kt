package tests

import MockSession
import TestUtils
import content.diary.FaladorAchievementDiary
import content.diary.FremennikAchievementDiary
import content.diary.SeersVillageAchievementDiary
import content.diary.KaramjaAchievementDiary
import content.diary.LumbridgeAchivementDiary
import content.diary.VarrockAchivementDiary
import core.game.event.Event
import core.game.event.NPCKillEvent
import core.game.event.ResourceProducedEvent
import core.game.event.SpellCastEvent
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.diary.AchievementDiary
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.game.world.map.Location
import content.diary.DiaryJournal
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Achievement Diary: a task per area and tier ticked by the hook the content fires, seen in what the journal and the
 * list send the client; a tier's claim; and a reward item's effect.
 */
class DiaryTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private var n = 0
    }

    private fun player(): Player {
        val p = TestUtils.getMockPlayer("diary${n++}")
        listOf(KaramjaAchievementDiary(), VarrockAchivementDiary(), LumbridgeAchivementDiary(), FaladorAchievementDiary(),
            FremennikAchievementDiary(), SeersVillageAchievementDiary()).forEach { it.login(p) }
        return p
    }

    /** At [at], the content fires [events]; the task is then done, in the journal and the list the client is sent. */
    private fun ticks(type: DiaryType, level: Int, task: Int, at: Location, vararg events: (Player) -> Event?) {
        val p = player()
        p.location = at
        DiaryJournal.open(p, type)
        val session = p.details.session as MockSession
        core.net.packet.PacketWriteQueue.flush()
        session.clear()
        events.forEach { it(p)?.let(p::dispatch) }
        core.net.packet.PacketWriteQueue.flush() // the packets go out at the tick's end
        val text = type.getAchievements(level)[task]
        Assertions.assertTrue(p.achievementDiaryManager.hasCompletedTask(type, level, task), "$type $level $task: $text")
        val sent = session.getPacketsWithOpcode(171).map { String(it, Charsets.ISO_8859_1) }
        Assertions.assertTrue(sent.any { it.contains("t|<str>" + DiaryJournal.plain(text)) }, "the journal sent: $text")
        Assertions.assertTrue(DiaryJournal.tabRow(p, type).split("|")[2].toInt() >= 1, "the list counts it")
    }

    private fun produced(item: Int) = { p: Player -> ResourceProducedEvent(item, 1, p) }
    private fun killed(npc: Int, at: Location) = { _: Player -> NPCKillEvent(NPC(npc, at)) }
    private fun cast(book: SpellBook, id: Int) = { _: Player -> SpellCastEvent(book, id) }

    @Test fun karamjaEasyGold() = ticks(DiaryType.KARAMJA, 0, 2, Location(2730, 3230, 0), produced(Items.GOLD_ORE_444))
    @Test fun karamjaMediumKarambwan() = ticks(DiaryType.KARAMJA, 1, 9, Location(2900, 3115, 0), produced(Items.RAW_KARAMBWAN_3142))
    @Test fun karamjaHardDeathwing() = Location(2400, 4700, 0).let { ticks(DiaryType.KARAMJA, 2, 5, it, killed(NPCs.DEATH_WING_79, it)) }

    /** The Ancient home teleport went by the shared home teleport, which never ticked the task. */
    @Test fun varrockHardAncientHomeTeleportTicksOnLanding() {
        content.skill.magic.AncientTeleportPlugin().newInstance(null)
        val p = player()
        p.location = Location(3222, 3218, 0)
        p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        core.game.node.entity.combat.spell.MagicSpell.castSpell(p, SpellBook.ANCIENT, 28, p)
        TestUtils.advanceTicks(25, false)
        Assertions.assertTrue(p.location.withinDistance(Location(3087, 3495, 0), 2), "landed at ${p.location}")
        Assertions.assertTrue(p.achievementDiaryManager.hasCompletedTask(DiaryType.VARROCK, 2, 11))
    }

    /** One Small Favour's roof ladder took the climb from the ladder that ticked the task. */
    @Test fun seersMediumHighestPointFromTheSpinningHouseLadder() {
        content.quest.onesmallfavour.FavourListeners().defineListeners()
        val p = player()
        p.location = Location(2715, 3472, 1)
        p.skills.setStaticLevel(core.game.node.entity.skill.Skills.AGILITY, 36); p.skills.setLevel(core.game.node.entity.skill.Skills.AGILITY, 36)
        val ladder = core.game.node.scenery.Scenery(content.quest.onesmallfavour.FavourListeners.ROOF_LADDER, Location(2715, 3472, 1))
        core.game.interaction.InteractionListeners.get(ladder.id, core.game.interaction.IntType.SCENERY.ordinal, "climb-up")!!.invoke(p, ladder)
        Assertions.assertTrue(p.achievementDiaryManager.hasCompletedTask(DiaryType.SEERS_VILLAGE, 1, 3))
    }

    @Test fun varrockEasyIron() = ticks(DiaryType.VARROCK, 0, 2, Location(3290, 3360, 0), produced(Items.IRON_ORE_440))
    // 2009's task, with the Varrock Museum: Orlando Smith at 153 kudos
    @Test fun varrockHardKudos() = ticks(DiaryType.VARROCK, 2, 4, Location(1759, 4956, 0), { p ->
        core.api.setVarbit(p, content.area.varrock.Kudos.VB_KUDOS, 153, true)
        (content.area.varrock.NaturalHistory.orlando(p).first() as content.area.varrock.Act).run(p)
        null
    })

    @Test fun lumbridgeBeginnerCopper() = ticks(DiaryType.LUMBRIDGE, 0, 12, Location(3150, 3150, 0), produced(Items.COPPER_ORE_436))
    @Test fun lumbridgeEasyPike() = ticks(DiaryType.LUMBRIDGE, 1, 4, Location(3230, 3230, 0), produced(Items.RAW_PIKE_349))
    @Test fun lumbridgeMediumCoal() = ticks(DiaryType.LUMBRIDGE, 2, 11, Location(3150, 3150, 0), produced(Items.COAL_453))

    @Test fun faladorEasyDuck() = Location(2990, 3383, 0).let { ticks(DiaryType.FALADOR, 0, 9, it, killed(NPCs.DUCK_46, it)) }
    // 2009's free trip, with Garden of Tranquillity: a seaman charmed with the Ring of charos (a)
    @Test fun faladorMediumFreeTrip() = Location(3027, 3217, 0).let { at -> ticks(DiaryType.FALADOR, 1, 10, at, { p ->
        p.equipment.replace(Item(Items.RING_OF_CHAROSA_6465), core.game.container.impl.EquipmentContainer.SLOT_RING)
        val seaman = content.travel.SeamanDialoguePlugin(p)
        seaman.open(NPC(376, at))
        seaman.handle(0, 0); seaman.handle(0, 0) // the fare, then the options
        seaman.handle(0, 3) // (Charm) Or I could pay you nothing at all...
        seaman.handle(0, 0); seaman.handle(0, 0)
        null
    }) }
    @Test fun faladorHardMogre() = Location(2990, 3110, 0).let { ticks(DiaryType.FALADOR, 2, 7, it, killed(NPCs.MOGRE_114, it)) }

    @Test fun fremennikEasyCaveCrawler() = Location(2791, 9997, 0).let { ticks(DiaryType.FREMENNIK, 0, 0, it, killed(NPCs.CAVE_CRAWLER_1600, it)) }
    @Test fun fremennikMediumCheese() = ticks(DiaryType.FREMENNIK, 1, 6, Location(2650, 3670, 0), produced(Items.CHEESE_1985))
    @Test fun fremennikHardHonorific() = ticks(DiaryType.FREMENNIK, 2, 1, Location(2640, 3680, 0), { p ->
        p.setAttribute("/save:fremennikname", "Talkur")
        Assertions.assertEquals("Talkur", content.quest.thefremenniktrials.FremennikName.of(p), "no honorific in plain clothes")
        p.equipment.replace(Item(Items.SPINED_HELM_6131), core.game.container.impl.EquipmentContainer.SLOT_HAT)
        p.equipment.replace(Item(Items.SPINED_BODY_6133), core.game.container.impl.EquipmentContainer.SLOT_CHEST)
        Assertions.assertEquals("Talkur", content.quest.thefremenniktrials.FremennikName.of(p), "the helm, body and legs make the set")
        p.equipment.replace(Item(Items.SPINED_CHAPS_6135), core.game.container.impl.EquipmentContainer.SLOT_LEGS)
        Assertions.assertEquals("Talkur Spinewielder", content.quest.thefremenniktrials.FremennikName.of(p))
        null
    })
    @Test fun fremennikHardEtceteriaMahogany() = ticks(DiaryType.FREMENNIK, 2, 8, Location(2502, 3860, 1), { p ->
        core.api.setQuestStage(p, content.data.Quests.ROYAL_TROUBLE, 100)
        p.questRepository.syncPoints() // the requirement check counts the quest's point
        content.quest.throneofmiscellania.MiscKingdom.deliver(p, mapOf(Items.MAHOGANY_LOGS_6332 to 4))
        null
    })
    /** The task listened for 530's glassblowing window, which the Make-X menu replaced. */
    @Test fun fremennikMediumThreeVialsInRellekka() = ticks(DiaryType.FREMENNIK, 1, 3, Location(2618, 3662, 0), *Array(3) { produced(Items.VIAL_229) })
    /** Only the first fishing lesson ticked Otto's task, so a player with every lesson
     *  done before the diary never could. Talking to Otto as a finished barbarian ticks it. */
    @Test fun fremennikEasyOttoForAFinishedBarbarian() {
        val p = player()
        p.location = Location(2500, 3488, 0)
        val B = content.quest.barbariantraining.BarbarianTraining
        listOf(B.attributeRod, B.attributeFist, B.attributeHerblore, B.attributeSpear, B.attributeHasta, B.attributeBowFire, B.attributePyreShip).forEach { core.api.setAttribute(p, it, 3) }
        core.game.dialogue.DialogueLabeller.open(p, content.quest.barbariantraining.OttoGodblessedDialogueFile(), core.game.node.entity.npc.NPC.create(NPCs.OTTO_GODBLESSED_2725, p.location))
        var n = 0
        while (p.dialogueInterpreter.dialogue != null && n++ < 12 && !p.achievementDiaryManager.hasCompletedTask(DiaryType.FREMENNIK, 0, FremennikAchievementDiary.Companion.EasyTasks.OTTO_GODBLESSED_LEARN_BARBARIAN_FISHING)) p.dialogueInterpreter.handle(0, 0)
        Assertions.assertTrue(p.achievementDiaryManager.hasCompletedTask(DiaryType.FREMENNIK, 0, FremennikAchievementDiary.Companion.EasyTasks.OTTO_GODBLESSED_LEARN_BARBARIAN_FISHING))
    }

    @Test fun fremennikHardLunarEssence() = ticks(DiaryType.FREMENNIK, 2, 3, Location(2336, 10338, 2), produced(Items.PURE_ESSENCE_7936))

    @Test fun seersEasyMackerel() = ticks(DiaryType.SEERS_VILLAGE, 0, 11, Location(2850, 3430, 0), produced(Items.RAW_MACKEREL_353))
    @Test fun seersMediumBass() = ticks(DiaryType.SEERS_VILLAGE, 1, 11, Location(2850, 3430, 0), produced(Items.RAW_BASS_363), produced(Items.BASS_365))
    @Test fun seersHardSharks() = ticks(DiaryType.SEERS_VILLAGE, 2, 7, Location(2850, 3430, 0), *Array(5) { produced(Items.RAW_SHARK_383) })

    /** A tier is claimed in order, only with room, and its reward replaces the tier below's; the journal shows it claimed. */
    @Test fun claimingATierGivesItsRewardInOrder() {
        val p = player()
        val diary = p.achievementDiaryManager.getDiary(DiaryType.FALADOR)
        for (level in 0..1) for (i in DiaryType.FALADOR.getAchievements(level).indices) diary.setCompleted(level, i)
        Assertions.assertFalse(AchievementDiary.canClaimLevelRewards(p, DiaryType.FALADOR, 1), "medium waits for easy")
        Assertions.assertTrue(AchievementDiary.flagRewarded(p, DiaryType.FALADOR, 0))
        Assertions.assertTrue(p.inventory.contains(Items.FALADOR_SHIELD_1_14577, 1) && p.inventory.contains(Items.ANTIQUE_LAMP_14580, 1))
        Assertions.assertEquals(1, DiaryJournal.lines(p, DiaryType.FALADOR).count { it.endsWith("Claimed.") })

        p.inventory.add(Item(Items.COINS_995, 1)) // a full backpack less the shield's slot: no room for shield 2 and its lamp
        while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.LOGS_1511))
        Assertions.assertFalse(AchievementDiary.flagRewarded(p, DiaryType.FALADOR, 1))
        Assertions.assertTrue(p.inventory.contains(Items.FALADOR_SHIELD_1_14577, 1), "a full backpack keeps shield 1")

        p.inventory.clear()
        p.inventory.add(Item(Items.FALADOR_SHIELD_1_14577))
        Assertions.assertTrue(AchievementDiary.flagRewarded(p, DiaryType.FALADOR, 1))
        Assertions.assertFalse(p.inventory.contains(Items.FALADOR_SHIELD_1_14577, 1))
        Assertions.assertTrue(p.inventory.contains(Items.FALADOR_SHIELD_2_14578, 1))
        Assertions.assertTrue(diary.isLevelRewarded(1))
    }

    /** Karamja gloves, worn on Karamja: shops charge 13.33% less and pay as much more; off Karamja, nothing changes. */
    @Test fun karamjaGlovesLowerKaramjaShopPrices() {
        val p = player()
        val shop = TestUtils.getMockShop("Karamja General Store", true, false, Item(Items.STEEL_PLATEBODY_1119, 10))
        p.location = Location(2906, 3144, 0)
        shop.openFor(p)
        val full = shop.getBuyPrice(p, 0).amount
        p.equipment.replace(Item(Items.KARAMJA_GLOVES_1_11136), core.game.container.impl.EquipmentContainer.SLOT_HANDS)
        Assertions.assertEquals(Math.round(full * 0.8667).toInt(), shop.getBuyPrice(p, 0).amount)
        p.location = Location(3222, 3218, 0)
        Assertions.assertEquals(full, shop.getBuyPrice(p, 0).amount)
    }
}

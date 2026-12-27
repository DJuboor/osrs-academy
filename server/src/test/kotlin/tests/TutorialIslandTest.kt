package tests

import MockPlayer
import MockSession
import TestUtils
import com.moandjiezana.toml.Toml
import content.area.tutisland.CharacterDesign
import content.area.tutisland.CombatInstructorDialogueFile
import content.area.tutisland.MiningInstructorDialogueFile
import content.area.tutisland.SurvivalExpertDialogueFile
import content.area.tutisland.TutorialDialogPreserver
import content.area.tutisland.TutorialFinanceAdvisorDialogue
import content.area.tutisland.TutorialFireReceiver
import content.area.tutisland.TutorialInteractionReceiver
import content.area.tutisland.TutorialMagicTutorDialogueFile
import content.area.tutisland.TutorialMasterChefDialogue
import content.area.tutisland.TutorialPrayerDialogue
import content.area.tutisland.TutorialQuestGuideDialogue
import content.area.tutisland.TutorialRSGuideDialogue
import content.area.tutisland.TutorialStage
import content.quest.plaguecity.PlagueCityListeners
import core.api.Event
import core.api.getAttribute
import core.api.getVarbit
import core.api.getVarp
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.event.InteractionEvent
import core.game.event.LitFireEvent
import core.game.event.TickEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.NPCSpawner
import core.game.system.config.ServerConfigParser
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.repository.Repository
import content.interfaces.QuestTab
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.scaling.Batching
import platform.scaling.Preset

/** Tutorial Island's stages with the academy's conveniences: each way the world offers to do a step passes it. */
class TutorialIslandTest {
    companion object {
        init { TestUtils.preTestSetup(); content.area.tutisland.TutorialListeners().defineListeners() }
        /** The instructors whose talks are plugins, registered once. */
        private val talks by lazy {
            for (talk in listOf(TutorialRSGuideDialogue(), TutorialMasterChefDialogue(), TutorialQuestGuideDialogue(), TutorialFinanceAdvisorDialogue(), TutorialPrayerDialogue())) talk.init()
            content.area.tutisland.TutorialMagicTutorDialogue().defineListeners()
        }
    }

    private fun onStage(name: String, stage: Int) = TestUtils.getMockPlayer(name).also {
        it.flagTutComplete(false)
        setAttribute(it, "tutorial:stage", stage)
    }

    /** Apply [conf], then the test config's preset again. */
    private fun <T> with(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    private val express = "[world]\npreset = \"express\""

    /** [p]'s packets written so far (the queue is flushed at the end of a tick; here, now). */
    private fun sent(p: MockPlayer): List<MockSession.Packet> {
        core.net.packet.PacketWriteQueue.flush()
        return (p.details.session as MockSession).receivedPackets.toList()
    }

    /** Whether [packets] open the run orb: an interface packet (walkable byte, window and child, count, id) whose id is 750. */
    private fun opensRunOrb(packets: List<MockSession.Packet>) = packets.any {
        it.payload.size == 9 && ((it.payload[7].toInt() and 0xFF) shl 8 or (it.payload[8].toInt() and 0xFF)) == Components.TOPSTAT_RUN_750
    }

    /** The run orb is not on screen before the step that teaches running (stage 25), as in 2009; that step puts it there. */
    @Test fun runOrbAppearsAtTheRunStep() {
        onStage("tut-orb", 24).use { p ->
            var from = sent(p).size
            p.interfaceManager.openInfoBars()
            assertFalse(opensRunOrb(sent(p).drop(from)), "no run orb before the run step")
            from = sent(p).size
            setAttribute(p, "tutorial:stage", 25)
            TutorialStage.load(p, 25)
            assertTrue(opensRunOrb(sent(p).drop(from)), "the run step shows it")
            p.flagTutComplete(true)
            setAttribute(p, "tutorial:stage", 3)
            from = sent(p).size
            p.interfaceManager.openInfoBars()
            assertTrue(opensRunOrb(sent(p).drop(from)), "off the island it is always there")
        }
    }

    /** Skippy's skip goes from the first stage to the magic tutor's (71), past the run step: that stage shows the run orb. */
    @Test fun skippingPastTheRunStepShowsTheRunOrb() {
        onStage("tut-skip-orb", 1).use { p ->
            val from = sent(p).size
            setAttribute(p, "tutorial:stage", 71)
            TutorialStage.load(p, 71)
            assertTrue(opensRunOrb(sent(p).drop(from)), "the magic tutor's stage shows the run orb")
        }
    }

    /** A new account's Hitpoints XP is level 10's on the world's curve: on Express's (divisor 10) 1,154 XP is level 11. */
    @Test fun newAccountsStartAtTenHitpointsOnEveryCurve() = with(express) {
        TestUtils.getMockPlayer("tut-hp").use { p ->
            val skills = Skills(p)
            assertEquals(10, skills.getStaticLevel(Skills.HITPOINTS))
            assertEquals(10, skills.getStaticLevelByExperience(Skills.HITPOINTS), "the level the XP says, which the client shows")
        }
    }

    /** A new character (every skill 1, Hitpoints 10, Dungeoneering counted) is not taken for a used one: it gets the
     *  island, where it was marked done and left standing on the island's tile. A used one skips it. */
    @Test fun aNewCharacterIsNotTakenForAUsedOne() {
        TestUtils.getMockPlayer("tut-new").use { p ->
            p.flagTutComplete(false)
            p.inventory.clear(); p.bank.clear()
            assertEquals(content.area.tutisland.TutorialLoginCheck.NEW_TOTAL, p.skills.totalLevel)
            content.area.tutisland.TutorialLoginCheck().login(p)
            assertFalse(getAttribute(p, "tutorial:complete", false), "a new character does the tutorial")
            p.skills.setStaticLevel(Skills.ATTACK, 2)
            content.area.tutisland.TutorialLoginCheck().login(p)
            assertTrue(getAttribute(p, "tutorial:complete", false), "a used one is let off")
        }
    }

    /** The batch dial gives nothing extra on Tutorial Island: logs, fish, ore and bars come one at a time until it is left. */
    @Test fun noBatchesOnTheIsland() = with(express) {
        onStage("tut-batch", 8).use { p ->
            val notedLogs = Item(Items.LOGS_1511).noteChange
            Batching.gathered(p, Items.LOGS_1511, 1)
            p.inventory.add(Item(Items.COPPER_ORE_436, 4), Item(Items.TIN_ORE_438, 4))
            Batching.process(p, listOf(Item(Items.COPPER_ORE_436), Item(Items.TIN_ORE_438)), Items.BRONZE_BAR_2349, 1)
            assertEquals(0, p.inventory.getAmount(notedLogs), "no noted logs on the island")
            assertEquals(0, p.inventory.getAmount(Item(Items.BRONZE_BAR_2349).noteChange), "no noted bars on the island")
            assertEquals(4, p.inventory.getAmount(Items.COPPER_ORE_436), "nor ore taken for them")
            p.flagTutComplete(true)
            Batching.gathered(p, Items.LOGS_1511, 1)
            assertEquals(Batching.batch - 1, p.inventory.getAmount(notedLogs), "off the island the batch comes")
        }
    }

    /** Where quests_complete is on, leaving the island by the Magic Instructor completes every quest, Plague City's teleport with it. */
    @Test fun leavingTheIslandCompletesTheQuestsWhereTheDialSaysSo() = with(express) {
        TestUtils.registerQuests()
        onStage("tut-leave", 71).use { p ->
            val d = TutorialMagicTutorDialogueFile()
            DialogueLabeller.open(p, d, NPC(NPCs.MAGIC_INSTRUCTOR_946, p.location))
            d.jumpTo = d.labelStageMap["leave:yes"]
            d.handle(0, 0)
            assertTrue(getAttribute(p, "tutorial:complete", false))
            val open = QuestRepository.getQuests().values.filter { p.questRepository.getStage(it) < 100 }.map { it.quest }
            assertTrue(open.isEmpty(), "quests left open: $open")
            assertTrue(getAttribute(p, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, false), "Ardougne Teleport learnt")
        }
    }

    @Test fun logsLitWithLightPassTheFiremakingStep() {
        onStage("tut-light", 8).use { p ->
            TutorialFireReceiver.process(p, LitFireEvent(Items.LOGS_1511)) // Light skips stage 8's tinderbox-on-logs
            assertEquals(10, getAttribute(p, "tutorial:stage", 0))
        }
    }

    @Test fun runIsLockedUntilTheRunStep() {
        onStage("tut-run", 24).use { p ->
            assertTrue(TutorialStage.runLocked(p))
            setAttribute(p, "tutorial:stage", 25)
            assertFalse(TutorialStage.runLocked(p))
            setAttribute(p, "tutorial:stage", 3)
            p.flagTutComplete(true)
            assertFalse(TutorialStage.runLocked(p))
        }
    }

    @Test fun anvilsSmithPassesTheSmithingStep() {
        onStage("tut-smith", 41).use { p ->
            val anvil = Scenery(2783, Location.create(3083, 9499, 0))
            TutorialInteractionReceiver.process(p, InteractionEvent(anvil, "smith"))
            assertEquals(41, getAttribute(p, "tutorial:stage", 0), "no bar, no step")
            p.inventory.add(Item(Items.BRONZE_BAR_2349))
            TutorialInteractionReceiver.process(p, InteractionEvent(anvil, "smith"))
            assertEquals(42, getAttribute(p, "tutorial:stage", 0))
        }
    }

    @Test fun boothsOpenPassesTheBankStep() {
        onStage("tut-bank", 56).use { p ->
            TutorialInteractionReceiver.process(p, InteractionEvent(Scenery(3045, Location.create(3122, 3123, 0)), "open"))
            assertEquals(57, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** The island's Skippy offers Skip Tutorial, not Mudskipper Point's Sober-up. */
    @Test fun skippyOffersSkipTutorialNotSoberUp() {
        val def = core.cache.def.impl.NPCDefinition.forId(content.area.tutisland.SkippyNPC.TUTORIAL_SKIPPY)
        assertEquals("Skippy", def.name)
        val ops = def.options.filterNotNull().map { it.lowercase() }
        assertTrue("skip tutorial" in ops && ops.none { "sober" in it }, "options: $ops")
    }

    /** A step's hint has its blue title and its text in the middle of the box, whatever blank lines it was padded with. */
    @Test fun hintsKeepTheirTitleAndSitInTheMiddle() {
        val box = core.game.dialogue.DialogueInterpreter.hintBox("", "", "", "Game options", "Please click on the spanner.", "")!!
        assertEquals(listOf("Game options", "Please click on the spanner.", "", "", ""), box.toList())
        val four = core.game.dialogue.DialogueInterpreter.hintDrop(4)
        assertTrue(four in 1 until core.game.dialogue.DialogueInterpreter.hintDrop(1), "fewer lines sit lower")
        assertEquals(null, core.game.dialogue.DialogueInterpreter.hintBox("Title", "1", "2", "3", "4", "5"), "five lines scroll")
    }

    /** Every step's hint fits the plain box: none falls back to the scrolling one, whose text ran off its sides. */
    @Test fun everyStepsHintFitsThePlainBox() {
        onStage("tut-hints", 0).use { p ->
            for (stage in 0..80) {
                content.area.tutisland.sendStageDialog(p, stage)
                assertTrue(p.interfaceManager.chatbox?.id != 421, "stage $stage scrolls")
            }
        }
    }

    /** Nothing is worn before the dagger's step, and the island's anvil makes only the dagger. */
    @Test fun noEquippingBeforeItIsTaughtAndOnlyTheDaggerIsSmithed() {
        onStage("tut-equip", 42).use { p ->
            p.inventory.add(Item(Items.BRONZE_SWORD_1277))
            core.game.global.action.EquipHandler().handleEquip(p, p.inventory.get(p.inventory.getSlot(Item(Items.BRONZE_SWORD_1277))))
            assertEquals(0, p.equipment.getAmount(Items.BRONZE_SWORD_1277), "no sword before stage 46")
            setAttribute(p, "tutorial:stage", 48)
            core.game.global.action.EquipHandler().handleEquip(p, p.inventory.get(p.inventory.getSlot(Item(Items.BRONZE_SWORD_1277))))
            assertEquals(1, p.equipment.getAmount(Items.BRONZE_SWORD_1277), "the sword at its step")
            assertTrue(TutorialStage.smithingLocked(p, Items.BRONZE_MED_HELM_1139))
            assertFalse(TutorialStage.smithingLocked(p, Items.BRONZE_DAGGER_1205))
            p.flagTutComplete(true)
            assertFalse(TutorialStage.smithingLocked(p, Items.BRONZE_MED_HELM_1139))
        }
    }

    /** What the packets of [block] say to [p], as text. */
    private fun said(p: MockPlayer, block: () -> Unit): String {
        val from = sent(p).size
        block()
        return sent(p).drop(from).joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
    }

    /** [option] on [target], as when the player has walked up to it. */
    private fun act(p: MockPlayer, target: Scenery, option: String) = InteractionListeners.get(target.id, IntType.SCENERY.ordinal, option)!!.invoke(p, target)

    /** The island's doors and gates, each with its tile and the step it ends. */
    private val doors = mapOf(3014 to (Location(3098, 3107) to 3), 3016 to (Location(3089, 3091) to 16), 3017 to (Location(3079, 3084) to 17),
        3018 to (Location(3072, 3090) to 22), 3019 to (Location(3086, 3126) to 26), 3021 to (Location(3095, 9502) to 43),
        3024 to (Location(3125, 3124) to 57), 3025 to (Location(3130, 3124) to 59), 3026 to (Location(3122, 3102) to 66))
    private fun open(p: MockPlayer, door: Int, taken: Boolean = false): Boolean {
        val tile = doors[door]!!.first
        val at = (Direction.values().map { tile.transform(it) } + tile).firstNotNullOf { l -> RegionManager.getObject(l)?.takeIf { it.id == door } }
        val free = at.charge
        p.logoutListeners.remove("autowalk")
        p.location = at.location
        if (taken) at.charge = 88 // DoorActionHandler's: somebody is walking through
        act(p, at, "open")
        at.charge = free
        return "autowalk" in p.logoutListeners
    }

    /** A door ends its step by letting the player through: with somebody else in it the step stays, and one who is put
     *  back on its near side (a logout in the doorway) is let through again. */
    @Test fun aDoorNeverLocksThePlayerIn() {
        onStage("tut-doors", 1).use { p ->
            val wrong = ArrayList<String>()
            for ((door, at) in doors) {
                val step = at.second
                fun now() = getAttribute(p, "tutorial:stage", 0)
                setAttribute(p, "tutorial:stage", step - 1)
                if (open(p, door) || now() != step - 1) wrong.add("$door opens before its step")
                setAttribute(p, "tutorial:stage", step)
                if (open(p, door, taken = true) || now() != step) wrong.add("$door ends step $step with somebody else in it")
                if (!open(p, door) || now() != step + 1) wrong.add("$door does not open at step $step")
                if (!open(p, door) || now() != step + 1) wrong.add("$door is shut after its step")
            }
            assertEquals(emptyList<String>(), wrong)
        }
    }

    /** The designer's two mice each set what they are drawn as, clicked once or again. */
    @Test fun theDesignersMouseIsTheOneClicked() {
        onStage("tut-mouse", 0).use { p ->
            for ((button, single) in listOf(37 to false, 37 to false, 40 to true, 40 to true, 37 to false)) {
                CharacterDesign.handleButtons(p, button)
                assertEquals(single, p.settings.isSingleMouseButton, "button $button")
            }
        }
    }

    /** The designer as the client runs it: its scripts step through its own lists by themselves (1583 to 1605) from the places
     *  the server last sent (1710), which they take up when varp 1262 changes. What it shows is what the character gets. */
    @Test fun theDesignerGivesTheLooksItShows() {
        val lists = listOf(listOf(701, 703, 1128, 1130, 1132, 1134, 1136), listOf(689, -1, 1129, 1131, 1133, 1135, 1137))
        val arrows = listOf(92 to 93, 97 to 98, 341 to 342, 345 to 346, 349 to 350, 353 to 354, 357 to 358)
        onStage("tut-looks", 0).use { p ->
            var seen = 0
            val at = IntArray(7)
            var female = 0
            fun client() {
                val now = getVarp(p, 1262)
                if (now == seen) return
                seen = now
                if (getVarbit(p, 5008) != 0) female = 0
                if (getVarbit(p, 5009) != 0) female = 1
                for (i in at.indices) at[i] = getVarbit(p, 4208 + i)
            }
            fun list(i: Int) = core.cache.def.impl.DataMap.get(lists[female][i])
            fun click(i: Int, next: Boolean) {
                CharacterDesign.handleButtons(p, if (next) arrows[i].second else arrows[i].first)
                if (lists[female][i] == -1) return
                val (first, last) = (if (i < 2) 1 else 0) to list(i).dataStore.size
                at[i] = if (next) { if (at[i] == last) first else at[i] + 1 }
                    else if (at[i] == first) { if (i == 4) last - 1 else last } else at[i] - 1
            }
            fun same(what: String) {
                CharacterDesign.handleButtons(p, 362)
                val shown = at.indices.map { i -> if (lists[female][i] == -1) 1000 else list(i).dataStore[at[i]] ?: list(i).defaultInt }
                assertEquals(shown, p.appearance.appearanceCache.map { it.look }, what)
            }
            CharacterDesign.open(p); client(); same("opened and confirmed")
            CharacterDesign.open(p); client(); repeat(12) { click(0, true) }; same("the twelfth hair on")
            CharacterDesign.open(p); client(); click(0, false); click(1, false); same("the first click is back")
            CharacterDesign.reopen(p); client(); click(0, true); same("on from the hair they have")
            val dice = java.util.Random(7)
            CharacterDesign.open(p); client()
            repeat(600) { n ->
                when (dice.nextInt(12)) {
                    0 -> { CharacterDesign.handleButtons(p, 169); client() }
                    1 -> { CharacterDesign.handleButtons(p, 321); client() }
                    2 -> { CharacterDesign.handleButtons(p, if (dice.nextBoolean()) 49 else 52); client() }
                    3 -> { same("click $n"); CharacterDesign.reopen(p); client() }
                    else -> click(dice.nextInt(7), dice.nextBoolean())
                }
            }
            same("in the end")
        }
    }

    /** The first screen's box speaks of the designer alone, for as long as it is open. */
    @Test fun theDesignersStepSaysNothingOfAnArrow() {
        onStage("tut-design", 0).use { p ->
            val text = said(p) { TutorialStage.load(p, 0); TestUtils.advanceTicks(12, false) }
            assertTrue("design your character" in text)
            assertFalse("flashing" in text, "no arrow is up yet")
        }
    }

    /** The worn tab's step says what to click, at once; a player who has moved on is not told it again. */
    @Test fun theWornTabsStepSaysWhatToClick() {
        onStage("tut-worn", 45).use { p ->
            assertFalse("dagger" in said(p) { TutorialStage.load(p, 45) }, "the dagger is the next step's")
            setAttribute(p, "tutorial:stage", 46)
            TutorialStage.load(p, 46)
            assertFalse("Wielding weapons" in said(p) { TestUtils.advanceTicks(12, false) })
        }
    }

    /** A tab's arrow is up until it is opened, and the progress bar only grows. */
    @Test fun theTabsArrowGoesOnceItIsOpened() {
        onStage("tut-tabs", 5).use { p ->
            var bar = 0
            for (stage in 5..22) {
                setAttribute(p, "tutorial:stage", stage)
                TutorialStage.load(p, stage)
                assertEquals(mapOf(5 to 4, 10 to 2, 21 to 14)[stage] ?: 0, getVarbit(p, 3756), "the tab arrow at step $stage")
                assertTrue(getVarp(p, 406) >= bar, "the bar at step $stage")
                bar = getVarp(p, 406)
            }
        }
    }

    @Test fun skippingFromATabsStepTakesItsArrowAway() {
        TestUtils.getMockPlayer("tut-skip-arrow").use { p ->
            TutorialStage.load(p, 1)
            assertEquals(12, getVarbit(p, 3756))
            TutorialStage.load(p, 71)
            assertEquals(0, getVarbit(p, 3756))
        }
    }

    /** An AI's new character is taken off the island at its designer's step: the step's hint goes with it. */
    @Test fun anAgentsNewCharacterLeavesTheHintBehind() {
        onStage("tut-ai-skip", 0).use { p ->
            TutorialStage.load(p, 0, login = true)
            assertEquals(372, p.interfaceManager.chatbox?.id)
            platform.agent.Tutorial.skip(p)
            assertTrue(p.interfaceManager.chatbox?.id != 372, "the hint is still up")
        }
    }

    /** One who logs in has every tab the steps before opened, and is told to do again what the logout broke off. */
    @Test fun loggingInComesBackToTheStep() {
        onStage("tut-login", 1).use { p ->
            fun login(stage: Int) { setAttribute(p, "tutorial:stage", stage); TutorialStage.load(p, stage, login = true) }
            login(27); assertEquals(null, p.interfaceManager.tabs[2])
            login(28); assertEquals(Components.QUESTJOURNAL_V2_274, p.interfaceManager.tabs[2]?.id)
            login(49); login(50); assertTrue(p.interfaceManager.tabs[0] != null, "the combat tab")
            for ((waiting, again) in mapOf(7 to 6, 9 to 8, 13 to 12, 36 to 35, 42 to 41, 52 to 51)) {
                login(waiting)
                assertEquals(again, getAttribute(p, "tutorial:stage", 0), "logged out at $waiting")
            }
        }
    }

    /** Who walks away from the tree, the fishing spot or the rock is asked for it again: 'Please wait' lasts as long as the work. */
    @Test fun walkingAwayFromTheTreeSpotOrRockComesBackToTheStep() {
        content.skill.woodcutting.WoodcuttingListener().defineListeners()
        val spot = NPC.create(NPCs.FISHING_SPOT_952, Location.create(3101, 3092, 0)).also { it.init() } // the fishing step's arrow is over it
        try {
            onStage("tut-left", 6).use { p ->
                fun stage() = getAttribute(p, "tutorial:stage", 0)
                p.location = Location.create(2972, 3530, 0) // an open field
                p.inventory.add(Item(Items.BRONZE_AXE_1351))
                TutorialStage.load(p, 6, login = true)
                val tree = Scenery(1276, p.location.transform(5, 0, 0))
                InteractionListeners.run(tree.id, IntType.SCENERY, "chop down", p, tree)
                TestUtils.advanceTicks(2, false)
                assertEquals(7, stage(), "on the way to the tree")
                p.scripts.reset(); p.pulseManager.clear() // a click on the ground
                assertTrue("Cut down a tree" in said(p) { TestUtils.advanceTicks(1, false) }, "the tree's step again")
                assertEquals(6, stage())
                for ((waiting, again) in mapOf(13 to 12, 36 to 35)) {
                    setAttribute(p, "tutorial:stage", waiting)
                    TestUtils.advanceTicks(1, false)
                    assertEquals(again, stage())
                }
            }
        } finally { spot.clear() }
    }

    /** The shrimp's step asks for a fire first, and for the shrimp on it once it is lit. */
    @Test fun theShrimpWantsAFireFirst() {
        onStage("tut-shrimp", 14).use { p ->
            assertTrue("First light a" in said(p) { TutorialStage.load(p, 14) })
            p.inventory.add(Item(Items.RAW_SHRIMPS_317))
            assertTrue("the fire you just lit" in said(p) { TutorialFireReceiver.process(p, LitFireEvent(Items.LOGS_1511)) })
            assertEquals(14, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** What an instructor hands over is never lost: a tool lost while the shrimp burnt, or one given to a full pack. */
    @Test fun theInstructorsToolsAreAlwaysToBeHad() {
        onStage("tut-tools", 15).use { p ->
            DialogueLabeller.open(p, content.area.tutisland.SurvivalExpertDialogueFile(), NPC(NPCs.SURVIVAL_EXPERT_943, p.location))
            assertEquals(1, p.inventory.getAmount(Items.BRONZE_AXE_1351), "a spare axe at the burnt shrimp's step")
            for ((stage, tool) in mapOf(35 to Items.BRONZE_PICKAXE_1265, 41 to Items.HAMMER_2347)) {
                p.inventory.clear()
                if (stage == 41) p.inventory.add(Item(Items.BRONZE_PICKAXE_1265))
                p.inventory.add(Item(Items.TIN_ORE_438, p.inventory.freeSlots()))
                setAttribute(p, "tutorial:stage", stage)
                DialogueLabeller.open(p, content.area.tutisland.MiningInstructorDialogueFile(), NPC(NPCs.MINING_INSTRUCTOR_948, p.location))
                assertTrue(GroundItemManager.get(tool, p.location, p) != null, "$tool with a full pack")
            }
        }
    }

    /** Bread baked and bars smelted again, later on, take nobody back to those steps. */
    @Test fun doingAStepAgainGoesNowhere() {
        onStage("tut-again", 44).use { p ->
            p.inventory.add(Item(Items.BREAD_DOUGH_2307), Item(Items.COPPER_ORE_436), Item(Items.TIN_ORE_438))
            val text = said(p) {
                act(p, Scenery(3039, p.location), "use"); TestUtils.advanceTicks(20, false)
                act(p, Scenery(3044, p.location), "use"); TestUtils.advanceTicks(20, false)
            }
            assertEquals(1, p.inventory.getAmount(Items.BREAD_2309))
            assertEquals(1, p.inventory.getAmount(Items.BRONZE_BAR_2349))
            assertEquals(44, getAttribute(p, "tutorial:stage", 0))
            assertFalse("made a bronze bar!" in text)
        }
    }

    /** Dough mixed at its step ends it; from the chef's second flour and water, later on, it is only dough. */
    @Test fun mixingDoughAgainGoesNowhere() {
        content.skill.cooking.DoughMakingListener().defineListeners()
        onStage("tut-dough", 19).use { p ->
            for ((step, after) in listOf(19 to 20, 20 to 20, 30 to 30)) {
                p.inventory.clear()
                p.inventory.add(Item(Items.BUCKET_OF_WATER_1929), Item(Items.POT_OF_FLOUR_1933))
                setAttribute(p, "tutorial:stage", step)
                val water = p.inventory.get(Item(Items.BUCKET_OF_WATER_1929))
                val flour = p.inventory.get(Item(Items.POT_OF_FLOUR_1933))
                InteractionListeners.get(water.id, flour.id, IntType.ITEM.ordinal)!!.invoke(p, water, flour)
                assertEquals(1, p.inventory.getAmount(Items.BREAD_DOUGH_2307), "dough at step $step")
                assertEquals(after, getAttribute(p, "tutorial:stage", 0), "mixed at step $step")
            }
        }
    }

    /** The bank's step is done by a banker's Bank as by the booth beside him. */
    @Test fun theBankersBankPassesTheBankStep() {
        onStage("tut-banker", 56).use { p ->
            TutorialInteractionReceiver.process(p, InteractionEvent(NPC(494, p.location), "bank"))
            assertEquals(57, getAttribute(p, "tutorial:stage", 0))
        }
    }

    @Test fun learningTheRopesIsCompleteOnlyOffTheIsland() {
        assertTrue(QuestTab.tutorialLines(false).none { "COMPLETE" in it || "<str>" in it })
        assertTrue(QuestTab.tutorialLines(true).any { "QUEST COMPLETE" in it })
    }

    /** What each of [p]'s arrows is over: the NPC's name, or the scenery's on its tile and beside it (a door is on its wall's tile). */
    private fun over(p: MockPlayer): List<Set<String>> = arrows(p).map { icon ->
        if (icon.index >= 0) setOf(Repository.npcs[icon.index]!!.name)
        else (listOf(icon.location) + Direction.values().map { icon.location.transform(it) }).mapNotNull { RegionManager.getObject(it)?.name }.toSet()
    }
    private fun arrows(p: MockPlayer) = (0 until HintIconManager.MAXIMUM_SIZE).mapNotNull { p.hintIconManager.getIcon(it) }

    /** Every step's arrow is over what its text sends the player to, for one who logs in on that step too. */
    @Test fun everyStepsArrowIsOverWhatItsTextSays() {
        val steps = mapOf(
            2 to "RuneScape guide", 3 to "Door", 4 to "Survival expert", 11 to "Survival expert", 12 to "Fishing spot",
            16 to "Gate", 17 to "Door", 18 to "Master chef", 20 to "Range", 22 to "Door", 26 to "Door", 27 to "Quest guide",
            28 to "Quest guide", 29 to "Ladder", 30 to "Mining instructor", 31 to "Rocks", 33 to "Rocks",
            34 to "Mining instructor", 35 to "Rocks", 37 to "Rocks", 38 to "Furnace", 40 to "Mining instructor", 41 to "Anvil",
            43 to "Gate", 44 to "Combat instructor", 47 to "Combat instructor", 50 to "Gate", 51 to "Giant rat",
            52 to "Giant rat", 53 to "Combat instructor", 54 to "Giant rat", 55 to "Ladder", 56 to "Bank booth", 57 to "Door",
            58 to "Financial advisor", 59 to "Door", 60 to "Brother Brace", 62 to "Brother Brace", 65 to "Brother Brace",
            66 to "Door", 67 to "Magic instructor", 69 to "Magic instructor", 70 to "Chicken", 71 to "Magic instructor")
        onStage("tut-arrows", 1).use { p ->
            val wrong = ArrayList<String>()
            for (stage in (1..71) - 45) { // 45 is locked into the interface it opens
                p.location = if (stage == 70) Location(3140, 3091, 0) else Location(3107, 9511, 0)
                p.hintIconManager.clear(); p.removeAttribute("tutorial:hinticon")
                setAttribute(p, "tutorial:stage", stage)
                TutorialStage.load(p, stage)
                val over = over(p)
                if (over.size != (if (stage in steps) 1 else 0) || over.any { steps[stage] !in it }) wrong.add("$stage: $over, not ${steps[stage]}")
            }
            assertEquals(emptyList<String>(), wrong)
        }
    }

    /** The arrow of the fighting steps: the nearest rat nobody else fights, the next one when somebody takes it, and the
     *  one the player fights while they do, on the melee step and the ranged one. */
    @Test fun theArrowIsOverARatThePlayerCanGoFor() {
        onStage("tut-rat", 54).use { p -> TestUtils.getMockPlayer("tut-rat-other").use { other ->
            val from = other.location
            other.location = Location(3107, 9511, 0)
            RegionManager.move(other, from, other.location)
            for (stage in listOf(51, 54)) {
                p.location = Location(3107, 9511, 0)
                setAttribute(p, "tutorial:stage", stage)
                TutorialStage.load(p, stage, login = stage == 51) // logging in hooks the tick
                fun target() = arrows(p).single().index.let { Repository.npcs[it]!! }
                val nearest = target()
                val rats = RegionManager.getLocalNPCs(p.location).filter { it.id == NPCs.GIANT_RAT_86 }
                assertEquals(rats.minOf { it.location.getDistance(p.location) }, nearest.location.getDistance(p.location))
                other.properties.combatPulse.setVictim(nearest)
                p.dispatch(TickEvent(0))
                val next = target()
                assertTrue(next.id == NPCs.GIANT_RAT_86 && next !== nearest, "a rat somebody else fights is not pointed at")
                other.properties.combatPulse.stop()
                p.dispatch(TickEvent(0))
                assertEquals(next, target(), "the arrow stays where it is while that rat is free")
                val mine = rats.first { it !== next && it !== nearest }
                p.properties.combatPulse.setVictim(mine)
                p.dispatch(TickEvent(0))
                assertEquals(mine, target(), "the rat being fought")
                p.properties.combatPulse.stop()
            }
            setAttribute(p, "tutorial:stage", 53)
            TutorialStage.load(p, 53)
            p.dispatch(TickEvent(0))
            assertEquals(listOf(setOf("Combat instructor")), over(p), "told to go back")
        } }
    }

    /** No walk of a rat's takes it from where it spawns to the instructor's side of the fence. */
    @Test fun theRatsStayInTheirPen() {
        fun from(start: Location, steps: List<Direction>, passes: (Location, Direction) -> Boolean): Set<Location> {
            val seen = hashSetOf(start); val next = ArrayDeque(seen)
            while (next.isNotEmpty()) { val at = next.removeFirst()
                for (d in steps) at.transform(d).takeIf { it.getDistance(start) < 25 && passes(at, d) && seen.add(it) }?.let(next::add) }
            return seen
        }
        val outside = from(Location(3107, 9511, 0), listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) { at, d -> d.canMove(at.transform(d)) }
        val spawns = NPCSpawner.spawns().filter { it.id == NPCs.GIANT_RAT_86 && it.location.regionId == 12436 }.map { it.location }
        assertEquals(15, spawns.size)
        val out = spawns.filter { spawn ->
            from(spawn, Direction.values().toList()) { at, d ->
                val path = Pathfinder.DUMB.find(at, 2, at.transform(d), 0, 0, 0, 0, 0, false, RegionManager::getClippingFlag)
                path.isSuccessful && path.points.size == 1
            }.any { it in outside }
        }
        assertEquals(emptyList<Location>(), out)
    }

    /** One click on the line's continue, or on the [n]th answer, as a client sends it. */
    private fun click(p: MockPlayer, n: Int = 0) {
        val box = p.interfaceManager.chatbox!!.id
        PacketProcessor.enqueue(Packet.ContinueOption(p, box, if (n == 0) -1 else n + 1, -1, 132))
        PacketProcessor.processQueue()
    }

    private fun talk(p: MockPlayer, id: Int) {
        val npc = NPC(id, p.location)
        when (id) {
            NPCs.SURVIVAL_EXPERT_943 -> DialogueLabeller.open(p, SurvivalExpertDialogueFile(), npc)
            NPCs.MINING_INSTRUCTOR_948 -> DialogueLabeller.open(p, MiningInstructorDialogueFile(), npc)
            NPCs.COMBAT_INSTRUCTOR_944 -> DialogueLabeller.open(p, CombatInstructorDialogueFile(), npc)
            NPCs.MAGIC_INSTRUCTOR_946 -> InteractionListeners.get(id, IntType.NPC.ordinal, "talk-to")!!.invoke(p, npc)
            else -> p.dialogueInterpreter.open(id, npc)
        }
    }

    /** A door, gate or ladder clicked before its step says why it is shut, and the step's hint is back after. */
    @Test fun whatIsShutSaysWhy() {
        onStage("tut-shut", 1).use { p ->
            val words = mapOf(3014 to "RuneScape Guide", 3016 to "Survival Guide and complete", 3018 to "Master Chef's tasks", 3019 to "turning run on",
                3021 to "Mining and Smithing", 3024 to "open your bank", 3025 to "Financial Advisor", 3026 to "Brother Brace's tasks")
            val wrong = ArrayList<String>()
            fun shut(what: Any, step: Int, why: String, click: () -> Unit) {
                setAttribute(p, "tutorial:stage", step)
                TutorialStage.load(p, step, login = step == 1)
                val text = said(p, click)
                if (why !in text) wrong.add("$what says $text")
                click(p)
                if (p.interfaceManager.chatbox?.id != 372) wrong.add("$what: no hint after")
                if (getAttribute(p, "tutorial:stage", 0) != step) wrong.add("$what moved the step")
            }
            p.hook(Event.DialogueClosed, TutorialDialogPreserver)
            for ((door, why) in words) shut(door, doors[door]!!.second - 1, why) { open(p, door) }
            shut("the ladder down", 28, "go down there yet") { act(p, Scenery(3029, p.location), "climb-down") }
            shut("the ladder out", 54, "know about combat") { act(p, Scenery(3030, p.location), "climb-up") }
            shut("the rat pen", 54, "outside the cage") { act(p, Scenery(3022, p.location), "open") }
            assertEquals(emptyList<String>(), wrong)
        }
    }

    /** An instructor come back to tells what he taught, topic by topic, and lets the player go with the step's hint up. */
    @Test fun instructorsTellAgainWhatTheyTaught() {
        talks
        val lessons = mapOf(NPCs.SURVIVAL_EXPERT_943 to (16 to listOf("Woodcutting", "tinderbox", "Fishing", "cooked", "stats")),
            NPCs.MASTER_CHEF_942 to (22 to listOf("dough", "range", "music")), NPCs.QUEST_GUIDE_949 to (29 to listOf("star icons")),
            NPCs.MINING_INSTRUCTOR_948 to (43 to listOf("prospect", "pickaxe", "furnace", "anvil")),
            NPCs.COMBAT_INSTRUCTOR_944 to (55 to listOf("Strength", "melee", "ranger")), NPCs.FINANCIAL_ADVISOR_947 to (59 to listOf("quests")),
            NPCs.BROTHER_BRACE_954 to (66 to listOf("prayer", "ignore")))
        onStage("tut-recap", 16).use { p ->
            p.inventory.add(Item(Items.BRONZE_PICKAXE_1265), Item(Items.HAMMER_2347))
            val menus = listOf(228, 230, 232, 234)
            val wrong = ArrayList<String>()
            for ((npc, taught) in lessons) {
                val (step, topics) = taught
                setAttribute(p, "tutorial:stage", step)
                TutorialStage.load(p, step)
                for ((n, topic) in topics.withIndex()) {
                    talk(p, npc)
                    fun toMenu(): String = said(p) { for (i in 0..12) { if (p.interfaceManager.chatbox!!.id in menus + 372) break; click(p) } }
                    toMenu()
                    if (p.interfaceManager.chatbox!!.id == 372) { wrong.add("$npc has no menu"); break }
                    click(p, n + 1)
                    val text = toMenu()
                    if (!text.contains(topic, true)) wrong.add("$npc's $topic: $text")
                    if (topics.size > 1) { // the last line lets the player go
                        click(p, minOf(topics.size + 1, 5))
                        toMenu()
                    }
                    if (p.interfaceManager.chatbox?.id != 372) wrong.add("$npc: no hint after $topic")
                }
                if (getAttribute(p, "tutorial:stage", 0) != step) wrong.add("$npc moved the step")
            }
            assertEquals(emptyList<String>(), wrong)
        }
    }

    /** The bank's hint and Millie name the game's own world, whatever the server is called: the bank's window is headed the same. */
    @Test fun theWorldKeepsItsName() {
        content.quest.cooksassistant.MillieMillerDialogue().init()
        onStage("tut-name", 56).use { p ->
            assertTrue("RuneScape, where you can store" in said(p) { TutorialStage.load(p, 56) })
            p.dialogueInterpreter.open(3806, NPC(3806, p.location))
            p.dialogueInterpreter.dialogue!!.stage = 20
            assertTrue("Gielinor" in said(p) { p.dialogueInterpreter.dialogue!!.handle(0, 0) })
        }
    }

    /** The rocks are prospected in either order, and a rock always answers. */
    @Test fun eitherRockIsProspectedFirst() {
        val tin = Scenery(3043, Location(3076, 9504)); val copper = Scenery(3042, Location(3086, 9501))
        onStage("tut-rocks", 31).use { p ->
            assertTrue("not ready to mine" in said(p) { TutorialInteractionReceiver.process(p, InteractionEvent(tin, "mine")) })
            assertTrue("contains" !in said(p) { act(p, copper, "prospect") })
            assertTrue("copper in the brown rocks" in said(p) { TestUtils.advanceTicks(5, false) })
            assertTrue("contains copper" in said(p) { act(p, copper, "prospect") })
            assertEquals(33, getAttribute(p, "tutorial:stage", 0))
            assertTrue("It's tin" in said(p) { act(p, tin, "prospect") })
            assertEquals(34, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** An instructor clicked in the middle of his lesson says what to do: none is silent, and the step's hint is back after. */
    @Test fun noInstructorIsSilent() {
        talks
        val steps = mapOf(NPCs.SURVIVAL_EXPERT_943 to (5..15) - 11, NPCs.MASTER_CHEF_942 to 19..20, NPCs.MINING_INSTRUCTOR_948 to (31..42) - 34 - 40,
            NPCs.COMBAT_INSTRUCTOR_944 to (45..54) - 47 - 53, NPCs.BROTHER_BRACE_954 to listOf(61, 63, 64), NPCs.MAGIC_INSTRUCTOR_946 to listOf(68, 70))
        onStage("tut-mid", 5).use { p ->
            for (id in intArrayOf(Items.BRONZE_AXE_1351, Items.TINDERBOX_590, Items.SMALL_FISHING_NET_303, Items.BUCKET_OF_WATER_1929, Items.POT_OF_FLOUR_1933, Items.BRONZE_PICKAXE_1265,
                Items.HAMMER_2347, Items.BRONZE_SWORD_1277, Items.WOODEN_SHIELD_1171, Items.SHORTBOW_841, Items.BRONZE_ARROW_882, Items.AIR_RUNE_556, Items.MIND_RUNE_558)) p.inventory.add(Item(id))
            val silent = ArrayList<String>()
            for ((npc, during) in steps) for (step in during) {
                setAttribute(p, "tutorial:stage", step)
                TutorialStage.load(p, step)
                talk(p, npc)
                if (p.interfaceManager.chatbox?.id !in 241..244) silent.add("$npc at $step")
                click(p)
                if (p.interfaceManager.chatbox?.id !in listOf(372, 421) || getAttribute(p, "tutorial:stage", 0) != step) silent.add("$npc at $step: no hint after")
            }
            assertEquals(emptyList<String>(), silent)
        }
    }

    /** A step passed stays passed: a click on the hint does not play the end of the talk again. */
    @Test fun noStepGoesBackwards() {
        talks
        onStage("tut-back", 2).use { p ->
            talk(p, NPCs.RUNESCAPE_GUIDE_945)
            for (i in 0..5) click(p)
            assertEquals(3, getAttribute(p, "tutorial:stage", 0))
            assertEquals(372, p.interfaceManager.chatbox?.id)
            setAttribute(p, "tutorial:stage", 4) // through the door
            TutorialStage.load(p, 4)
            for (i in 0..5) click(p)
            assertEquals(4, getAttribute(p, "tutorial:stage", 0), "the hint clicked")
        }
    }

    /** What an instructor hands over that the pack has no room for is said to lie on the ground. */
    @Test fun aGiftOnTheGroundIsTold() {
        onStage("tut-gift", 47).use { p ->
            p.inventory.add(Item(Items.TIN_ORE_438, p.inventory.freeSlots() - 1))
            val text = said(p) {
                DialogueLabeller.open(p, CombatInstructorDialogueFile(), NPC(NPCs.COMBAT_INSTRUCTOR_944, p.location))
                click(p)
            }
            assertTrue("the wooden shield" in text && "under your feet" in text, text)
            assertTrue(GroundItemManager.get(Items.WOODEN_SHIELD_1171, p.location, p) != null)
            click(p)
            assertEquals(48, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** The chickens' step: the first cast has no effect and says to try again, the second lands and ends the step. */
    @Test fun theSecondWindStrikeLands() {
        content.skill.magic.AirSpell().newInstance(null)
        for (n in 1..10) onStage("tut-cast$n", 70).use { p ->
            p.inventory.add(Item(Items.AIR_RUNE_556, 15), Item(Items.MIND_RUNE_558, 15))
            val chicken = NPC(NPCs.CHICKEN_41, p.location)
            fun cast(): Int {
                p.properties.spell = SpellBook.MODERN.getSpell(1) as CombatSpell
                val state = BattleState(p, chicken)
                CombatStyle.MAGIC.swingHandler.swing(p, chicken, state)
                return state.targets.single().estimatedHit
            }
            assertTrue("you cast a spell" in said(p) { assertEquals(-1, cast()) })
            assertEquals(70, getAttribute(p, "tutorial:stage", 0))
            assertTrue(cast() >= 0)
            assertEquals(71, getAttribute(p, "tutorial:stage", 0))
        }
    }

    /** The mainland's first chat has no line for a track every account has; the bar's last word fits beside it. */
    @Test fun leavingSaysWhatIsNews() {
        onStage("tut-chat", 71).use { p ->
            assertTrue("98% Done" in said(p) { TutorialStage.load(p, 71) })
            val d = TutorialMagicTutorDialogueFile()
            DialogueLabeller.open(p, d, NPC(NPCs.MAGIC_INSTRUCTOR_946, p.location))
            d.jumpTo = d.labelStageMap["leave:yes"]
            val text = said(p) { d.handle(0, 0) }
            assertTrue("Welcome to Lumbridge" in text)
            assertFalse("new music track" in text, text)
        }
    }
}

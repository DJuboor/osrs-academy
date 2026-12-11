package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.thefremennikisles.Bridges
import content.quest.thefremennikisles.FremennikIsles
import content.quest.thefremennikisles.IslesDialogues
import content.quest.thefremennikisles.IslesRules
import content.quest.thefremennikisles.JesterShow
import core.api.getAttribute
import core.api.getVarbit
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** The Fremennik Isles: the stages the transcript's lines move, the King's ore, the tax bag, the bridges and the gates. */
class FremennikIslesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.THE_FREMENNIK_ISLES] == null) QuestRepository.register(FremennikIsles())
            content.quest.thefremennikisles.IslesListeners().defineListeners() // the tax bag's check
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FREMENNIK_ISLES), stage)
    private fun level(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }

    @Test
    fun the_king_asks_for_eight_tin_seven_coal_or_six_mithril_by_mining_level() {
        TestUtils.getMockPlayer("fremisles-ore").use { p ->
            val rules = IslesRules()
            for ((mining, ore, count, words) in listOf(
                listOf(1, Items.TIN_ORE_438, 8, "eight lumps of tin"), listOf(30, Items.COAL_453, 7, "seven lumps of coal"),
                listOf(55, Items.MITHRIL_ORE_447, 6, "six lumps of mithril"))) {
                level(p, Skills.MINING, mining as Int)
                val kind = FremennikIsles.oreKind(p)
                assertEquals(ore, FremennikIsles.oreId(kind))
                assertEquals(count, FremennikIsles.oreAmount(kind))
                assertEquals("Thorkel Silkbeard takes $words.", rules.fill(p, "Thorkel Silkbeard takes [six/seven/eight] lumps of [tin/coal/mithril]."))
            }
        }
    }

    @Test
    fun the_transcripts_lines_walk_every_stage_from_the_tuna_to_the_oath() {
        TestUtils.getMockPlayer("fremisles-walk").use { p ->
            level(p, Skills.MINING, 1)
            val rules = IslesDialogues.Rules()
            stage(p, FremennikIsles.STARTED)
            rules.said(p, null, "King Sorvott IV", "Hrafn will only eat raw tuna.")
            assertEquals(FremennikIsles.FETCH_TUNA, FremennikIsles.stage(p))
            p.inventory.add(Item(Items.RAW_TUNA_359))
            rules.box(p, null, "Hopefully Hrafn won't disturb your discussion with the King now.")
            assertEquals(FremennikIsles.CAT_FED, FremennikIsles.stage(p))
            assertEquals(0, p.inventory.getAmount(Items.RAW_TUNA_359))

            rules.said(p, null, "Thorkel Silkbeard", "We need [six/seven/eight] pieces of [tin/coal/mithril] for Keldagrim's merchants.")
            assertEquals(FremennikIsles.BRING_ORE, FremennikIsles.stage(p))
            p.inventory.add(Item(Items.TIN_ORE_438, 8))
            rules.box(p, null, "Thorkel Silkbeard takes [six/seven/eight] lumps of [tin/coal/mithril].")
            rules.box(p, null, "Thorkel Silkbeard hands you [amount] coins.")
            assertEquals(0, p.inventory.getAmount(Items.TIN_ORE_438))
            assertEquals(1000, p.inventory.getAmount(Items.COINS_995))
            assertEquals(FremennikIsles.GET_COSTUME, FremennikIsles.stage(p))

            rules.said(p, null, "Slug Hemligssen", "You're ready to entertain the Burgher then?")
            assertEquals(FremennikIsles.SLUG_BRIEFED, FremennikIsles.stage(p))
            stage(p, FremennikIsles.PERFORMED) // the show itself is JesterShow's
            rules.box(p, null, "Slug Hemligssen hands you 2500 coins.")
            assertEquals(FremennikIsles.SPY_REPORTED, FremennikIsles.stage(p))

            stage(p, FremennikIsles.ROPES)
            rules.box(p, null, "Thakkrad Sigmundson hands you 1000 coins.")
            assertEquals(FremennikIsles.SPLIT_LOGS, FremennikIsles.stage(p))
            rules.box(p, null, "Thakkrad Sigmundson hands you 1500 coins.")
            assertEquals(FremennikIsles.REPAIRING, FremennikIsles.stage(p))
            stage(p, FremennikIsles.TO_JATIZSO)

            rules.box(p, null, "Thorkel Silkbeard hands you an empty money bag, which bears the symbol of King Sorvott IV.")
            assertEquals(FremennikIsles.WINDOW_TAX, FremennikIsles.stage(p))
            for ((npc, coins) in listOf(NPCs.RAUM_URDA_STEIN_5485 to 8000, NPCs.SKULI_MYRKA_5486 to 6000, NPCs.VANLIGGA_GASTFRIHET_5495 to 5000, NPCs.KEEPA_KETTILON_5487 to 5000))
                rules.box(p, NPC(npc), "Someone puts ${coins}gp into the tax bag.")
            assertTrue(IslesDialogues.windowsDone(p))
            assertEquals(24000, getAttribute(p, FremennikIsles.ATTR_TAX, 0))
            assertEquals(1, p.inventory.getAmount(Items.HEFTY_TAX_BAG_10834))
            rules.box(p, null, "Chancellor Silkbeard checks the bag.")
            assertEquals(FremennikIsles.BEARD_TAX, FremennikIsles.stage(p))
            for (npc in IslesDialogues.BEARDS.keys) rules.box(p, NPC(npc), "Someone puts 1000gp into the tax bag.")
            assertTrue(IslesDialogues.beardsDone(p))
            rules.box(p, null, "Chancellor Silkbeard checks the bag a second time.")
            assertEquals(FremennikIsles.SPY_AGAIN, FremennikIsles.stage(p))
            assertFalse(FremennikIsles.TAX_BAGS.any { p.inventory.contains(it, 1) })

            rules.said(p, null, "Slug Hemligssen", "I am sure you know what I require of you by now.")
            assertEquals(FremennikIsles.SLUG_BRIEFED_AGAIN, FremennikIsles.stage(p))
            stage(p, FremennikIsles.PERFORMED_AGAIN)
            rules.box(p, null, "The Spymaster hands you 2500 coins.")
            assertEquals(FremennikIsles.REPORT_KING, FremennikIsles.stage(p))
            rules.box(p, null, "King Sorvott hands you a sealed document.")
            assertEquals(FremennikIsles.DECREE, FremennikIsles.stage(p))
            assertEquals(1, p.inventory.getAmount(Items.ROYAL_DECREE_10830))
            rules.box(p, null, "You hand King Sorvott's document to Mawnis Burowgar.")
            assertEquals(FremennikIsles.ARMOUR, FremennikIsles.stage(p))
            rules.said(p, null, "Mawnis Burowgar", "Excellent news. Now you have just one more item to craft and I can appoint you as leader of my warband; then you may lead our raid against the trolls.")
            assertEquals(FremennikIsles.SHIELD, FremennikIsles.stage(p))
            rules.said(p, null, "Mawnis Burowgar", "I hearby appoint [Fremennik name] as Champion of Neitiznot.")
            assertEquals(FremennikIsles.KILL_KING, FremennikIsles.stage(p))
        }
    }

    @Test
    fun the_tax_bag_fills_from_empty_to_bulging() {
        assertEquals(Items.EMPTY_TAX_BAG_10831, IslesDialogues.bagFor(0))
        assertEquals(Items.LIGHT_TAX_BAG_10832, IslesDialogues.bagFor(8000))
        assertEquals(Items.NORMAL_TAX_BAG_10833, IslesDialogues.bagFor(14000))
        assertEquals(Items.HEFTY_TAX_BAG_10834, IslesDialogues.bagFor(24000))
        assertEquals(Items.BULGING_TAXBAG_10835, IslesDialogues.bagFor(29000))
    }

    @Test
    fun a_bridge_mends_with_four_ropes_four_split_logs_a_knife_and_twenty_construction() {
        TestUtils.getMockPlayer("fremisles-bridge").use { p ->
            val west = Scenery(21310, Location.create(2314, 3840, 0))
            val centre = Scenery(21312, Location.create(2355, 3840, 0))
            stage(p, FremennikIsles.SPLIT_LOGS)
            assertFalse(Bridges.mended(p, 21310))
            stage(p, FremennikIsles.REPAIRING)
            level(p, Skills.CONSTRUCTION, 20)
            p.inventory.add(Item(Items.KNIFE_946), Item(Items.ROPE_954, 8), Item(Items.SPLIT_LOG_10812, 7))
            Bridges.repair(p, west)
            TestUtils.advanceTicks(7, false)
            assertTrue(Bridges.mended(p, 21311))
            assertEquals(1, getVarbit(p, FremennikIsles.VARBIT_WEST_BRIDGE))
            Bridges.repair(p, centre) // three split logs left: refused
            TestUtils.advanceTicks(7, false)
            assertFalse(Bridges.mended(p, 21312))
            p.inventory.add(Item(Items.SPLIT_LOG_10812))
            Bridges.repair(p, centre)
            TestUtils.advanceTicks(7, false)
            assertTrue(FremennikIsles.bridgesMended(p))
            assertFalse(Bridges.mended(p, 21314)) // the runite isle waits for the quest's end
        }
    }

    @Test
    fun the_isles_open_with_the_quest() {
        TestUtils.getMockPlayer("fremisles-new").use { p ->
            assertFalse(FremennikIsles.unlocked(p))
            assertFalse(Bridges.mended(p, 21314))
            stage(p, FremennikIsles.COMPLETE)
            FremennikIsles().updateVarps(p)
            assertTrue(Bridges.mended(p, 21314))
            assertEquals(FremennikIsles.VARBIT_COMPLETE, getVarbit(p, FremennikIsles.VARBIT))
            assertEquals(1, getVarbit(p, FremennikIsles.VARBIT_BURGHER))
        }
    }

    @Test
    fun each_of_the_burghers_calls_has_its_own_control() {
        assertEquals(JesterShow.ACTS.size, JesterShow.ACTS.map { it.child }.toSet().size)
        assertFalse(JesterShow.ACTS.any { it.child == JesterShow.BOW.child })
    }

    /** The game messages sent to [p] since the last call. */
    private fun messages(p: Player): List<String> {
        core.net.packet.PacketWriteQueue.flush()
        val session = p.details.session as MockSession
        val out = session.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1).trimEnd('\u0000') }
        session.receivedPackets.clear()
        return out
    }

    @Test
    fun the_bridges_refuse_in_the_transcripts_words_until_mended() {
        TestUtils.getMockPlayer("fremisles-bridgewords").use { p ->
            val west = Scenery(21310, Location.create(2314, 3840, 0))
            stage(p, FremennikIsles.ROPES)
            messages(p)
            Bridges.cross(p, west)
            Bridges.repair(p, west)
            assertEquals(List(2) { "The bridge is broken. I should speak to Thakkrad about repairing these." }, messages(p))
            Bridges.cross(p, Scenery(21314, Location.create(2390, 3870, 0)))
            // one message, over two chat lines
            assertEquals("Thakkrad will repair this bridge after you have completed all of Burgher Mawnis Burowgar's tasks.", messages(p).joinToString(" "))

            stage(p, FremennikIsles.REPAIRING)
            level(p, Skills.CONSTRUCTION, 1)
            Bridges.repair(p, west)
            level(p, Skills.CONSTRUCTION, 20)
            Bridges.repair(p, west)
            p.inventory.add(Item(Items.KNIFE_946))
            Bridges.repair(p, west)
            p.inventory.add(Item(Items.SPLIT_LOG_10812, 4))
            Bridges.repair(p, west)
            assertEquals(listOf("You need a Construction level of 20 to repair the bridge.", "You will need a knife to repair the bridge.",
                "You need four split logs to repair the bridge.", "You need four lengths of rope to repair the bridge."), messages(p))

            stage(p, FremennikIsles.TO_JATIZSO)
            Bridges.repair(p, west)
            assertEquals(listOf("I have already repaired this bridge; I can cross it."), messages(p))
        }
    }

    @Test
    fun the_tax_bag_counts_and_a_full_pack_has_the_transcripts_odd_bag() {
        TestUtils.getMockPlayer("fremisles-taxwords").use { p ->
            p.inventory.add(Item(Items.EMPTY_TAX_BAG_10831))
            messages(p)
            core.game.interaction.InteractionListeners.run(Items.EMPTY_TAX_BAG_10831, core.game.interaction.IntType.ITEM, "check tax", p, p.inventory.get(0))
            assertEquals(listOf("The bag contains 0 gold pieces."), messages(p))

            p.inventory.clear() // the bag lost, the pack full: no room for the one the count wants
            while (core.api.freeSlots(p) > 0) p.inventory.add(Item(Items.ROPE_954))
            IslesDialogues.setBag(p, 8000)
            assertEquals(listOf("Something odd has happened to your taxbag.", "Please clear some space in your inventory for your replacement tax bag.",
                "Then try collecting tax again."), messages(p))
        }
    }

    @Test
    fun the_troll_caves_turn_you_back_early_and_count_trolls_to_the_king_in_the_transcripts_words() {
        TestUtils.getMockPlayer("fremisles-caves").use { p ->
            val west = Scenery(21585, Location.create(2316, 3893, 0))
            stage(p, FremennikIsles.TO_JATIZSO)
            messages(p)
            content.quest.thefremennikisles.TrollCave.enterOther(p, west)
            assertEquals(listOf("Entering these caves without the support of the Burgher's guards would be suicide."), messages(p))
            content.quest.thefremennikisles.TrollCave.enter(p)
            assertTrue(p.interfaceManager.hasChatbox(), "no box for the eastern caves")
            p.interfaceManager.closeChatbox()

            stage(p, FremennikIsles.KILL_KING)
            content.quest.thefremennikisles.TrollCave.enterOther(p, west)
            assertEquals(listOf("Just inside the cave mouth lays the body of one of Jatizso's guards.",
                "Maybe I should enter the caves to the east, so I can find Neitiznot's militia."), messages(p))

            // the bridge to the King, in a copy of the caves: refused while trolls remain, then the count is reached
            val run = content.quest.thefremennikisles.TrollCave.Run(Location.create(6400, 6400, 0), true)
            core.api.setAttribute(p, content.quest.thefremennikisles.TrollCave.ATTR_RUN, run)
            try {
                val bridge = Scenery(21316, run.local(content.quest.thefremennikisles.TrollCave.BRIDGE_NORTH))
                core.api.setAttribute(p, FremennikIsles.ATTR_TROLLS, 3)
                content.quest.thefremennikisles.TrollCave.crossKingBridge(p, bridge)
                core.api.setAttribute(p, FremennikIsles.ATTR_TROLLS, 9)
                content.quest.thefremennikisles.TrollCave.crossKingBridge(p, bridge)
                content.quest.thefremennikisles.TrollCave.KillCounter.process(p, core.game.event.NPCKillEvent(NPC(5521)))
                assertEquals(listOf("You have 7 more trolls to kill before you can kill the Troll King.",
                    "You have one more troll to kill before you can kill the Troll King.", "You have defeated enough trolls to attack the King."), messages(p))
            } finally { core.api.removeAttribute(p, content.quest.thefremennikisles.TrollCave.ATTR_RUN) }
        }
    }

    @Test
    fun the_second_show_is_the_first_ones_calls_mutters_and_thanks() {
        val calls = content.quest.thefremennikisles.IslesScript.L655().filterIsInstance<content.quest.thefremennikisles.O>().map { it.text }
        assertEquals(calls, JesterShow.ACTS.map { it.call })
        assertEquals(calls, content.quest.thefremennikisles.IslesLines.above(content.quest.thefremennikisles.IslesScript.L1698(), content.quest.thefremennikisles.IslesScript.L655())
            .filterIsInstance<content.quest.thefremennikisles.O>().map { it.text })
        assertEquals(content.quest.thefremennikisles.IslesScript.L664().size,
            content.quest.thefremennikisles.IslesLines.above(content.quest.thefremennikisles.IslesScript.L1701(), content.quest.thefremennikisles.IslesScript.L664()).size)
        assertEquals(content.quest.thefremennikisles.IslesScript.L691().size,
            content.quest.thefremennikisles.IslesLines.above(content.quest.thefremennikisles.IslesScript.L1716(), content.quest.thefremennikisles.IslesScript.L691()).size)
    }

    @Test
    fun yak_hide_armour_and_the_shield_are_made_in_the_transcripts_words() {
        TestUtils.getMockPlayer("fremisles-craft").use { p ->
            level(p, Skills.CRAFTING, 46)
            level(p, Skills.WOODCUTTING, 56)
            p.inventory.add(Item(Items.NEEDLE_1733), Item(Items.THREAD_1734, 5), Item(Items.CURED_YAK_HIDE_10820, 2))
            messages(p)
            val plugin = content.area.neitiznot.YakArmourPlugin()
            p.pulseManager.run(plugin.YakArmourPulse(p, Item(Items.YAK_HIDE_ARMOUR_10822), 1, 1))
            TestUtils.advanceTicks(8, false)
            assertEquals(1, p.inventory.getAmount(Items.YAK_HIDE_ARMOUR_10822))

            stage(p, FremennikIsles.SHIELD)
            p.inventory.add(Item(Items.ARCTIC_PINE_LOGS_10810, 2), Item(Items.ROPE_954), Item(Items.BRONZE_NAILS_4819), Item(Items.HAMMER_2347))
            content.quest.thefremennikisles.IslesListeners.makeShield(p)
            TestUtils.advanceTicks(5, false)
            assertEquals(listOf("You make yak-hide body armour.", "You make a Fremennik round shield."), messages(p).filter { it.startsWith("You make") })
        }
    }
}

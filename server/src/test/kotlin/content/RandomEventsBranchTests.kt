package content

import MockSession
import TestUtils
import content.event.random.RandomEvents
import content.event.random.EntRENPC
import content.event.random.GravediggerNPC
import content.event.random.JekyllHerbs
import content.event.random.StrangeBox
import core.api.*
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import core.game.system.timer.impl.AntiMacro
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The twelve random events of branch r-events: they register, and their rules hold. */
class RandomEventsBranchTests {
    init {
        TestUtils.preTestSetup()
    }

    private val added = listOf(
        RandomEvents.GRAVEDIGGER, RandomEvents.KISS_THE_FROG, RandomEvents.PRISON_PETE, RandomEvents.CAPT_ARNAV,
        RandomEvents.JEKYLL, RandomEvents.STRANGE_BOX, RandomEvents.OLD_MAN_GIFT, RandomEvents.PINBALL,
        RandomEvents.BEEKEEPER, RandomEvents.EVIL_TWIN, RandomEvents.CAPN_HAND, RandomEvents.SECURITY_GUARD
    )

    @Test fun everyNewEventCanBeForced() {
        for (event in added) {
            TestUtils.getMockPlayer("revent${event.name.lowercase().take(8)}").use { p ->
                TestUtils.advanceTicks(5, false)
                AntiMacro.forceEvent(p, event)
                TestUtils.advanceTicks(1, false)
                Assertions.assertEquals(event.npc.id, AntiMacro.getEventNpc(p)?.originalId, event.name)
            }
        }
    }

    @Test fun entIsAWoodcuttingEvent() {
        Assertions.assertTrue(RandomEvents.skillMap[core.game.node.entity.skill.Skills.WOODCUTTING]!!.contains(RandomEvents.ENT))
    }

    @Test fun jekyllAsksForTheBestHerbAndPaysItsPotion() {
        TestUtils.getMockPlayer("jekyllherbs").use { p ->
            Assertions.assertNull(JekyllHerbs.wanted(p))
            addItem(p, 249) // guam
            addItem(p, 257) // ranarr
            Assertions.assertEquals(257, JekyllHerbs.wanted(p))
            Assertions.assertEquals(3008, JekyllHerbs.potionFor(257)) // energy potion(4)
            addItem(p, 269) // torstol is ignored
            Assertions.assertEquals(257, JekyllHerbs.wanted(p))
        }
    }

    @Test fun strangeBoxStacksOnlyWhenTheInventoryIsFull() {
        TestUtils.getMockPlayer("strangeboxstack").use { p ->
            StrangeBox.give(p)
            StrangeBox.give(p)
            Assertions.assertEquals(2, amountInInventory(p, Items.STRANGE_BOX_3062))
            Assertions.assertEquals(26, freeSlots(p))
            while (freeSlots(p) > 0) addItem(p, Items.BRONZE_DAGGER_1205)
            StrangeBox.give(p)
            Assertions.assertEquals(3, amountInInventory(p, Items.STRANGE_BOX_3062))
            Assertions.assertEquals(0, freeSlots(p))
        }
    }

    @Test fun strangeBoxesGiveOnePrizeWithTheLastOfThem() {
        fun boxes(p: core.game.node.entity.player.Player) = amountInInventory(p, Items.STRANGE_BOX_3062)
        fun won(p: core.game.node.entity.player.Player) = p.inventory.toArray().count { it != null && it.id != Items.STRANGE_BOX_3062 }
        fun answer(p: core.game.node.entity.player.Player, right: Boolean) {
            StrangeBox.open(p)
            val at = getAttribute<StrangeBox.Puzzle?>(p, "strangebox:puzzle", null)!!.answer
            StrangeBox.answer(p, if (right) at else (at + 1) % 3)
        }
        TestUtils.getMockPlayer("strangeboxprize").use { p ->
            StrangeBox.give(p)
            answer(p, false)
            Assertions.assertEquals(2, boxes(p)); Assertions.assertEquals(0, won(p))
            StrangeBox.give(p)
            answer(p, true); answer(p, true)
            Assertions.assertEquals(1, boxes(p)); Assertions.assertEquals(0, won(p), "one is left")
            p.bankPrimary.add(Item(Items.STRANGE_BOX_3062))
            answer(p, true)
            Assertions.assertEquals(0, won(p), "one is in the bank")
            p.bankPrimary.remove(Item(Items.STRANGE_BOX_3062)); StrangeBox.give(p)
            answer(p, true)
            Assertions.assertEquals(0, boxes(p)); Assertions.assertEquals(1, won(p))
        }
        TestUtils.getMockPlayer("strangeboxpack").use { p ->
            while (freeSlots(p) > 0) StrangeBox.give(p)
            repeat(3) { StrangeBox.give(p) }
            Assertions.assertEquals(31, boxes(p))
            repeat(30) { answer(p, true) }
            Assertions.assertEquals(0, won(p))
            answer(p, true)
            Assertions.assertEquals(1, won(p))
            // the event switched off: every box at once, one prize
            p.inventory.clear(); repeat(5) { StrangeBox.give(p) }
            StrangeBox.openWithoutPuzzle(p)
            Assertions.assertEquals(0, boxes(p)); Assertions.assertEquals(1, won(p))
        }
    }

    @Test fun theStrangeBoxAsksOfThreeShapesAndTheNumbersOnThemAndShowsAllSix() {
        repeat(200) {
            val box = StrangeBox.newPuzzle()
            Assertions.assertEquals(3, box.sides.map { it.first }.distinct().size)
            Assertions.assertEquals(3, box.sides.map { it.second }.distinct().size)
            val (shape, number) = box.sides[box.answer]
            Assertions.assertTrue(box.question == "Which shape has the number $number?" && box.options[box.answer] == shape ||
                box.question == "Which number is in the ${shape.lowercase()}?" && box.options[box.answer] == "$number", box.question)
        }
        TestUtils.getMockPlayer("strangeboxopen").use { p ->
            val session = p.session as MockSession
            core.net.packet.PacketWriteQueue.flush()
            session.receivedPackets.clear()
            StrangeBox.open(p)
            core.net.packet.PacketWriteQueue.flush()
            // IF_SETMODEL: the component (little end first), the interface count, the model
            val shown = session.receivedPackets.filter { it.opcode == 130 }.map { java.nio.ByteBuffer.wrap(it.payload) }
                .associate { Integer.reverseBytes(it.getInt(0)) - (StrangeBox.IFACE shl 16) to it.getInt(6) }
            Assertions.assertEquals((1..6).toSet(), shown.keys)
            Assertions.assertTrue((1..3).all { shown[it] in StrangeBox.SHAPES.values } && (4..6).all { shown[it]!! in 11028..11057 && (shown[it]!! - 11028) % 3 == it - 4 }, "$shown")
            Assertions.assertEquals(6, session.receivedPackets.count { it.opcode == 36 }, "each turns")
        }
    }

    @Test fun gravediggerGivesALampOnceEveryPieceAndEmoteIsHad() {
        TestUtils.getMockPlayer("gravediggerfull").use { p ->
            for (id in intArrayOf(Items.ZOMBIE_MASK_7594, Items.ZOMBIE_SHIRT_7592, Items.ZOMBIE_TROUSERS_7593, Items.ZOMBIE_GLOVES_7595, Items.ZOMBIE_BOOTS_7596)) addItem(p, id)
            p.emoteManager.unlock(Emotes.ZOMBIE_WALK)
            p.emoteManager.unlock(Emotes.ZOMBIE_DANCE)
            GravediggerNPC.reward(p)
            Assertions.assertEquals(1, amountInInventory(p, Items.LAMP_2528))
        }
    }

    @Test fun gravediggerGivesSomethingMissing() {
        TestUtils.getMockPlayer("gravediggerfirst").use { p ->
            GravediggerNPC.reward(p)
            val pieces = intArrayOf(Items.ZOMBIE_MASK_7594, Items.ZOMBIE_SHIRT_7592, Items.ZOMBIE_TROUSERS_7593, Items.ZOMBIE_GLOVES_7595, Items.ZOMBIE_BOOTS_7596).count { inInventory(p, it) }
            val emotes = listOf(Emotes.ZOMBIE_WALK, Emotes.ZOMBIE_DANCE).count { p.emoteManager.isUnlocked(it) }
            Assertions.assertTrue(pieces == 2 && emotes == 0 || pieces == 0 && emotes == 1, "$pieces pieces, $emotes emotes")
            Assertions.assertEquals(0, amountInInventory(p, Items.COINS_995))
        }
    }

    @Test fun anEntBreaksABronzeAxe() {
        TestUtils.getMockPlayer("entbreaksaxe").use { p ->
            p.inventory.add(Item(Items.BRONZE_AXE_1351))
            Assertions.assertTrue(EntRENPC.breakAxe(p))
            Assertions.assertFalse(inInventory(p, Items.BRONZE_AXE_1351))
            Assertions.assertTrue(inInventory(p, Items.BROKEN_AXE_494))
        }
    }
}

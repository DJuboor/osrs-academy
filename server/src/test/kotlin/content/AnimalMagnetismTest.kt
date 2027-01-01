package content

import MockSession
import TestUtils
import content.data.Quests
import content.quest.anma.*
import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.component.Component
import core.game.interaction.NodeUsageEvent
import core.game.interaction.OptionHandler
import core.game.interaction.UseWithHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/** Animal Magnetism: the research notes' lights turn red and green, and each step's own sound and animation. */
class AnimalMagnetismTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(AnimalMagnetism())
            AliceHusbandDialogue().init()
        }
    }

    private val notes = AnimalMagnetismPlugin.ResearchNoteHandler()

    /** What [session] was sent since the last call: the sounds, and interface 480's components hidden (true) or shown. */
    private fun sent(session: MockSession): Pair<List<Int>, Map<Int, Boolean>> {
        core.net.packet.PacketWriteQueue.flush()
        fun bytes(b: ByteArray) = b.map { it.toInt() and 0xff }
        val out = session.receivedPackets.toList()
        session.receivedPackets.clear()
        return out.map { bytes(it.payload) }.filter { it.size == 6 && it[0] == 172 }.map { (it[1] shl 8) or it[2] } to
            out.filter { it.opcode == 21 }.map { bytes(it.payload) }.filter { (it[5] or (it[6] shl 8)) == 480 }.associate { (it[3] or (it[4] shl 8)) to (it[0] != 0) }
    }
    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ANIMAL_MAGNETISM), stage)
    private fun click(p: Player, button: Int) = notes.handle(p, Component(480), 155, button, -1, -1)
    private fun use(p: Player, handler: UseWithHandler, used: Item, with: core.game.node.Node) = handler.handle(NodeUsageEvent(p, 0, used, with))

    @Test fun aLightClickedChangesColourWithItsPartOfTheNotes() {
        TestUtils.getMockPlayer("anma-lights").use { p ->
            val s = p.session as MockSession
            stage(p, 33)
            val shown = mutableSetOf<Int>()
            for (light in 0 until 9) {
                sent(s)
                click(p, 40 + 2 * light) // green: De-select
                val (sound, off) = sent(s)
                assertEquals(listOf(Sounds.ANMA_INTERFACE_BUTTON_3279), sound)
                assertEquals(true, off[12 + light], "the green light goes")
                assertEquals(false, off[21 + light], "the red light comes")
                val part = (off.keys - setOf(12 + light, 21 + light)).single()
                assertEquals(true, off[part]); shown += part
                click(p, 39 + 2 * light) // red: Select
                assertEquals(mapOf(12 + light to false, 21 + light to true, part to false), sent(s).second)
            }
            assertEquals((3..11).toSet(), shown, "each light has its own part of the notes")
            click(p, 2) // the close button is no light
            assertEquals(emptyMap<Int, Boolean>(), sent(s).second)
        }
    }

    @Test fun theSecondFifthAndNinthLightsTranslateTheNotes() {
        TestUtils.getMockPlayer("anma-translate").use { p ->
            val s = p.session as MockSession
            stage(p, 33)
            p.inventory.add(Item(Items.RESEARCH_NOTES_10492))
            val off = listOf(0, 2, 3, 5, 6, 7)
            for (light in off.dropLast(1)) click(p, 40 + 2 * light)
            assertEquals(0, amountInInventory(p, Items.TRANSLATED_NOTES_10493))
            sent(s)
            click(p, 40 + 2 * off.last())
            assertEquals(listOf(Sounds.ANMA_INTERFACE_BUTTON_3279, Sounds.ANMA_PUZZLE_COMPLETE_3283), sent(s).first)
            assertEquals(1, amountInInventory(p, Items.TRANSLATED_NOTES_10493))
            assertEquals(0, amountInInventory(p, Items.RESEARCH_NOTES_10492))
        }
    }

    @Test fun theMagnetTheTreesAndTheContainerMakeTheirSounds() {
        TestUtils.getMockPlayer("anma-sounds").use { p ->
            val s = p.session as MockSession
            // the undead tree: an ordinary axe bounces off
            stage(p, 28)
            sent(s)
            use(p, AnimalMagnetismPlugin.UndeadTreePlugin(), Item(Items.MITHRIL_AXE_1355), NPC(5208))
            TestUtils.advanceTicks(4, false)
            assertTrue(Sounds.ANMA_AXE_BOUNCE_3274 in sent(s).first)

            // the container
            for (i in listOf(Items.HARD_LEATHER_1743, Items.POLISHED_BUTTONS_10496, Items.A_PATTERN_10494)) p.inventory.add(Item(i))
            use(p, AnimalMagnetismPlugin.ContainerHandler(), Item(Items.A_PATTERN_10494), Item(Items.HARD_LEATHER_1743))
            assertEquals(1, amountInInventory(p, Items.A_CONTAINER_10495))
            assertTrue(Sounds.ANMA_CRAFT_CONTAINER_3278 in sent(s).first)

            // the buttons
            p.skills.setStaticLevel(Skills.CRAFTING, 19); p.skills.setLevel(Skills.CRAFTING, 19)
            p.inventory.add(Item(Items.BUTTONS_688))
            AnimalMagnetismPlugin().handle(p, p.inventory.get(Item(Items.BUTTONS_688)), "polish")
            assertTrue(Sounds.ANMA_POLISH_BUTTONS_3281 in sent(s).first)

            // the hammer
            use(p, AnimalMagnetismPlugin.HammerMagnetPlugin(), Item(Items.SELECTED_IRON_10488), Item(Items.HAMMER_2347))
            assertTrue(Sounds.ANMA_HAMMER_IRON_3280 in sent(s).first)
        }
    }

    @Test fun theFarmerPutsTheAmuletOnAndWearsItFromThen() {
        TestUtils.getMockPlayer("anma-amulet").use { p ->
            val s = p.session as MockSession
            fun worn() = NPCDefinition.forId(5206).getChildNPC(p).id
            p.equipment.replace(Item(Items.GHOSTSPEAK_AMULET_552), 2)
            stage(p, 18); p.questRepository.syncronizeTab(p)
            assertEquals(5202, worn())
            p.inventory.add(AnimalMagnetism.CRONE_AMULET)
            val farmer = NPC.create(5206, Location(3621, 3528, 0)).also { it.init() }
            p.location = farmer.location.transform(1, 0, 0)
            assertTrue(p.dialogueInterpreter.open(5202, farmer))
            sent(s)
            repeat(9) { if (p.dialogueInterpreter.dialogue != null) p.dialogueInterpreter.handle(0, 0) }
            assertEquals(19, p.questRepository.getStage(Quests.ANIMAL_MAGNETISM))
            assertTrue(Sounds.ANMA_ADORN_AMULET_3273 in sent(s).first)
            p.questRepository.syncronizeTab(p)
            assertEquals(5203, worn())
            for (stage in listOf(20, 25, 27, 28, 33, 100)) { stage(p, stage); p.questRepository.syncronizeTab(p); assertEquals(5203, worn(), "stage $stage") }
            farmer.clear()
        }
    }

    /** The blessed axe swings with its own animation (5383, which sounds by itself, or 5384 for a miss), for as long as the player is held. */
    @Test fun theBlessedAxeHasItsOwnSwingThatStops() {
        AnimalMagnetismPlugin.UndeadTreePlugin().newInstance(null)
        val chop = NPCDefinition.forId(5208).handlers["option:chop"] as OptionHandler
        TestUtils.getMockPlayer("anma-chop").use { p ->
            stage(p, 31)
            p.inventory.add(AnimalMagnetism.BLESSED_AXE)
            val seen = mutableSetOf<Int>()
            var tries = 0
            while (seen.size < 2 && tries++ < 100) {
                val had = amountInInventory(p, Items.UNDEAD_TWIGS_10490)
                chop.handle(p, NPC(5208), "chop")
                val got = amountInInventory(p, Items.UNDEAD_TWIGS_10490) > had
                TestUtils.advanceTicks(3, false)
                assertEquals(if (got) 5383 else 5384, p.animator.animation.id)
                seen += p.animator.animation.id
                TestUtils.advanceTicks(5, false)
                if (got) assertEquals(-1, p.animator.animation.id, "the chop has stopped")
                assertFalse(p.locks.isMovementLocked)
                if (got) p.inventory.remove(AnimalMagnetism.UNDEAD_TWIGS)
            }
            assertEquals(setOf(5383, 5384), seen)
        }
    }
}

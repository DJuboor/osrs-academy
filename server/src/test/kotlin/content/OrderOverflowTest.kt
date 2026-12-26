package content

import MockPlayer
import TestUtils
import content.area.dorgeshuun.BarlakDialogue
import content.area.falador.RisingSunInnBartenderDialogue
import content.area.wiztower.SplitbarkWizardDialogue.SplitBark
import content.area.wiztower.SplitbarkWizardDialogueFile
import content.area.wiztower.TokenExchangeInterface
import content.minigame.dungeoneering.RewardRunes
import content.minigame.vinesweeper.BlinkinDialogue
import content.minigame.vinesweeper.Vinesweeper
import content.quest.scabaras.ScabarasListeners
import core.api.amountInBank
import core.api.amountInInventory
import core.api.openDialogue
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import platform.market.Recipes

/** Orders and payouts whose amount times its price passes the largest Int: none is sold for less than it costs, none pays less than it is worth. */
class OrderOverflowTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private const val COINS = Items.COINS_995
        private const val MAX = Int.MAX_VALUE
    }

    private fun player(name: String, vararg pack: Pair<Int, Int>, then: (MockPlayer) -> Unit) = TestUtils.getMockPlayer(name).use { p ->
        p.location = Location.create(1637, 4709, 0)
        p.inventory.clear()
        p.bankPrimary.clear()
        for ((id, n) in pack) p.inventory.add(Item(id, n))
        then(p)
    }

    private fun answer(p: MockPlayer, text: String) {
        PacketProcessor.enqueue(Packet.InputPromptResponse(p, text))
        TestUtils.advanceTicks(1, false)
    }

    private fun MockPlayer.has(id: Int) = amountInInventory(this, id)
    private fun MockPlayer.coins() = has(COINS).toLong() + amountInBank(this, COINS, false)

    /** A splitbark body is 4 bark, 4 fine cloth and 37,000 coins; short of any of them, none is taken. The exchange prices its materials by the same bill. */
    @Test fun splitbarkIsPaidForInFull() = player("of-bark", COINS to 80_000, Items.BARK_3239 to 4, Items.FINE_CLOTH_3470 to 3) { p ->
        val wizard = SplitbarkWizardDialogueFile().also { it.player = p; it.interpreter = p.dialogueInterpreter }
        wizard.make(p, NPC(NPCs.WIZARD_1263), SplitBark.BODY, 1_073_741_824)
        assertEquals(0, p.has(Items.SPLITBARK_BODY_3387))
        assertEquals(80_000, p.has(COINS))
        wizard.make(p, NPC(NPCs.WIZARD_1263), SplitBark.BODY, 1)
        assertEquals(listOf(0, 80_000, 4, 3), listOf(Items.SPLITBARK_BODY_3387, COINS, Items.BARK_3239, Items.FINE_CLOTH_3470).map { p.has(it) }, "a piece of cloth short")
        p.inventory.add(Item(Items.FINE_CLOTH_3470))
        wizard.make(p, NPC(NPCs.WIZARD_1263), SplitBark.BODY, 1)
        assertEquals(1, p.has(Items.SPLITBARK_BODY_3387))
        assertEquals(43_000, p.has(COINS))
        assertEquals(0, p.has(Items.BARK_3239))
        assertEquals(0, p.has(Items.FINE_CLOTH_3470))
        val bill = Recipes.conversions.single { it.name == "splitbark BODY" }.inputs.associate { it.id to it.amount }
        assertEquals(mapOf(Items.BARK_3239 to 4, Items.FINE_CLOTH_3470 to 4, COINS to 37_000), bill)
    }

    @Test fun ogleRootsArePaidForInFull() = player("of-roots", COINS to 100) { p ->
        fun ask(n: String) {
            val d = BlinkinDialogue()
            d.stage = 42
            openDialogue(p, d, NPC(NPCs.FARMER_BLINKIN_7131, p.location))
            if (!p.attributes.containsKey("runscript")) d.handle(0, 0)
            answer(p, n)
        }
        ask("429496730")
        assertEquals(0, p.has(Items.OGLEROOT_12624))
        assertEquals(100, p.has(COINS))
        ask("7")
        assertEquals(7, p.has(Items.OGLEROOT_12624))
        assertEquals(30, p.has(COINS))
    }

    @Test fun leftoverRootsArePaidBackInFull() {
        player("of-leave", Items.OGLEROOT_12624 to 12) { p ->
            Vinesweeper().areaLeave(p, false)
            assertEquals(120, p.has(COINS))
        }
        player("of-leave2", Items.OGLEROOT_12624 to 214_748_365) { p ->
            Vinesweeper().areaLeave(p, false)
            assertEquals(0, p.has(Items.OGLEROOT_12624))
            assertEquals(2_147_483_650L, p.coins())
        }
    }

    @Test fun vinesweeperRewardsArePaidForInFull() = player("of-points") { p ->
        p.setAttribute("/save:vinesweeper:points", 200)
        for (button in Vinesweeper.REWARDS.keys) for (n in listOf(333_992_275, 1_288_490_189, 1_717_986_919, 42_949_673, 1_116_691_497)) Vinesweeper.buy(p, button, n)
        assertEquals(200, p.getAttribute("vinesweeper:points", 0))
        assertEquals(0, p.inventory.itemCount())
        Vinesweeper.buy(p, 22, 3)
        assertEquals(170, p.getAttribute("vinesweeper:points", 0))
        assertEquals(3, p.has(Items.GUAM_SEED_5291))
    }

    @Test fun guildTabletsArePaidForInFull() = player("of-tabs", Items.RUNECRAFTING_GUILD_TOKEN_13650 to 100) { p ->
        TokenExchangeInterface().defineInterfaceListeners()
        fun buy(n: String) {
            InterfaceListeners.run(p, Component(Components.RCGUILD_REWARDS_779), 196, 72, -1, -1)
            answer(p, n)
            InterfaceListeners.run(p, Component(Components.RCGUILD_REWARDS_779), 155, 163, -1, -1)
        }
        buy("71582789")
        assertEquals(0, p.has(Items.AIR_ALTAR_TELEPORT_13599))
        buy("3")
        assertEquals(3, p.has(Items.AIR_ALTAR_TELEPORT_13599))
        assertEquals(10, p.has(Items.RUNECRAFTING_GUILD_TOKEN_13650))
    }

    @Test fun barlakPaysForEveryBone() = player("of-bones") { p ->
        p.bankPrimary.add(Item(Items.CURVED_BONE_10977, 1_073_742))
        BarlakDialogue(p).also { it.curItem = 1 }.exchange()
        assertEquals(2_147_484_000L, p.coins())
    }

    @Test fun simonPaysForEveryCertificate() = player("of-certs", 9039 to 10_737_419) { p ->
        ScabarasListeners.sellNotedArtefacts(p)
        assertEquals(2_147_483_800L, p.coins())
    }

    @Test fun theBarPaysForEveryGlass() = player("of-glass", Items.BEER_GLASS_1920 to 1_073_741_824) { p ->
        RisingSunInnBartenderDialogue(p).trySellAllBeerGlasses()
        assertEquals(2_147_483_648L, p.coins())
    }

    @Test fun aSurgeboxEmptiesNoMoreThanThePackHolds() = player("of-box", Items.AIR_RUNE_556 to MAX, Items.BLOOD_RUNE_565 to 429_496_730) { p ->
        val box = RewardRunes.Mode.WAVE.box
        RewardRunes.charge(p, RewardRunes.Mode.WAVE)
        val first = RewardRunes.charges(p, box)
        assertEquals(429_496_729, first)
        p.inventory.add(Item(Items.AIR_RUNE_556, 5))
        RewardRunes.charge(p, RewardRunes.Mode.WAVE)
        assertEquals(429_496_730, RewardRunes.charges(p, box))
        p.inventory.clear()
        assertEquals(false, RewardRunes.empty(p, box))
        assertEquals(1, RewardRunes.charges(p, box))
        assertEquals(429_496_729 * 5, p.has(Items.AIR_RUNE_556))
        assertEquals(429_496_729, p.has(Items.BLOOD_RUNE_565))
    }
}

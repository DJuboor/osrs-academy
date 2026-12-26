package tests

import MockPlayer
import TestUtils
import content.quest.throneofmiscellania.MiscKingdom
import content.scenery.BankBoothListener
import content.skill.construction.StorageInterface
import content.skill.construction.StorageOptionPlugin
import content.skill.runecrafting.UltraPouch
import content.skill.slayer.RewardItemListener
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerRewards
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.link.BankPinManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The bank's PIN is asked for wherever something leaves the bank without its window, and before a kingdom's coffers open. */
class BankPinTest {
    companion object {
        init { TestUtils.preTestSetup(); UltraPouch.Listener().defineListeners(); RewardItemListener().defineListeners() }
        private const val PAD = 13
    }

    /** [act] for a player whose PIN isn't entered, then once it is. */
    private fun asked(name: String, setup: (MockPlayer) -> Unit, act: (MockPlayer) -> Unit, untouched: (MockPlayer) -> Unit, taken: (MockPlayer) -> Unit) {
        val settings = GameWorld.settings!!; val dev = settings.isDevMode
        settings.isDevMode = false // a dev world asks for no PIN
        try {
            TestUtils.getMockPlayer(name).use { p ->
                p.bank.clear(); p.inventory.clear()
                p.bankPinManager.setPin("4826"); p.bankPinManager.setStatus(BankPinManager.PinStatus.ACTIVE)
                setup(p)
                act(p)
                assertEquals(PAD, p.interfaceManager.opened?.id, "the PIN's pad")
                untouched(p)
                p.interfaceManager.close()
                p.bankPinManager.isUnlocked = true
                act(p)
                taken(p)
            }
        } finally { settings.isDevMode = dev }
    }

    private fun use(p: MockPlayer, item: Int) {
        val booth = Scenery(BankBoothListener.BANK_BOOTHS[0], p.location.transform(1, 0, 0))
        InteractionListeners.get(item, booth.id, IntType.SCENERY.ordinal)!!(p, Item(item), booth)
    }

    @Test fun anUltraPouchUsedOnABooth() = asked("pin-pouch",
        { p -> p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.bank.add(Item(Items.PURE_ESSENCE_7936, 500)) },
        { p -> use(p, UltraPouch.ID) },
        { p -> assertEquals(500 to 0, p.bank.getAmount(Items.PURE_ESSENCE_7936) to UltraPouch.amount(p)) },
        { p -> assertEquals(0 to 500, p.bank.getAmount(Items.PURE_ESSENCE_7936) to UltraPouch.amount(p)) })

    @Test fun aSeedBoxUsedOnABooth() {
        fun box(p: MockPlayer) = SlayerRewards.of(p).seeds.amount(Items.RANARR_SEED_5295)
        asked("pin-seeds",
            { p -> SlayerRewards.of(p).seedBoxTier = 3; p.bank.add(Item(Items.RANARR_SEED_5295, 50)) },
            { p -> use(p, RewardItems.SEED_BOX) },
            { p -> assertEquals(50 to 0, p.bank.getAmount(Items.RANARR_SEED_5295) to box(p)) },
            { p -> assertEquals(0 to 50, p.bank.getAmount(Items.RANARR_SEED_5295) to box(p)) })
    }

    @Test fun aCostumeRoomsBox() = asked("pin-costumes",
        { StorageInterface() },
        { p -> StorageOptionPlugin().handle(p, Scenery(org.rs09.consts.Scenery.MARBLE_CAPE_RACK_18770, p.location), "search") },
        { p -> assertNull(p.getAttribute("con:storage:type"), "nothing of it shown") },
        { p -> assertEquals(467, p.interfaceManager.opened?.id) })

    @Test fun aKingdomsCoffers() = asked("pin-coffers",
        { p -> setAttribute(p, MiscKingdom.ATTR_COFFER, 1_000) },
        { p -> MiscKingdom.withdraw(p) },
        { p -> assertNull(p.getAttribute("runscript"), "no amount asked for") },
        { p -> assertNotNull(p.getAttribute("runscript")) })
}

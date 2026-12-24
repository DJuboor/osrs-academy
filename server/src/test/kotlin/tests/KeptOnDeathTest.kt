package tests

import MockSession
import TestUtils
import content.interfaces.EquipmentTabInterface
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.Rights
import core.game.node.item.Item
import core.game.world.map.Location
import content.interfaces.EquipStats
import content.skill.skillcapes.MaxCape
import content.skill.slayer.RewardItems
import content.skill.slayer.SlayerRewards
import content.skill.slayer.SuperiorItems
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

class KeptOnDeathTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val rewards = listOf(MaxCape.CAPE, Items.SLAYER_HELMET_13263, SuperiorItems.ETERNAL_GEM)

    @Test fun theDeathAdviceOpensOnlyWhereADeathCostsSomething() {
        for (safe in listOf(true, false)) TestUtils.getMockPlayer("deathadvice$safe", rights = Rights.REGULAR_PLAYER).use { p ->
            p.location = Location.create(3222, 3218, 0)
            p.properties.isSafeZone = safe
            p.finalizeDeath(NPC(1, Location.create(0, 0, 0)))
            Assertions.assertEquals(if (safe) null else 153, p.interfaceManager.opened?.id)
        }
    }

    @Test fun rewardsAreKeptBeyondTheThreeOutsidePvp() {
        val killers: List<(String) -> Entity> = listOf(
            { _ -> NPC(1, Location.create(0, 0, 0)) },
        )
        killers.forEachIndexed { i, killer ->
            val p = TestUtils.getMockPlayer("keptdeath$i", rights = Rights.REGULAR_PLAYER)
            p.location = Location.create(3222, 3218, 0) // Lumbridge: clear of the dynamic regions reserved from region 0 up
            p.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE)
            p.equipment.replace(Item(Items.SLAYER_HELMET_13263), EquipmentContainer.SLOT_HAT)
            p.inventory.add(Item(SuperiorItems.ETERNAL_GEM))
            repeat(3) { p.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
            p.inventory.add(Item(Items.BRONZE_DAGGER_1205))

            // the kept-on-death interface's lists: the three whips kept, the rewards kept beside them, only the dagger lost
            val (kept, lost, always) = DeathTask.getContainers(p)
            Assertions.assertEquals(List(3) { Items.ABYSSAL_WHIP_4151 }, kept.toArray().filterNotNull().map { it.id })
            Assertions.assertEquals(rewards.sorted(), always.toArray().filterNotNull().map { it.id }.sorted())
            Assertions.assertEquals(listOf(Items.BRONZE_DAGGER_1205), lost.toArray().filterNotNull().map { it.id })

            p.finalizeDeath(killer("keptdeath$i"))
            for (id in rewards) Assertions.assertEquals(1, p.inventory.getAmount(id), "killer $i: $id")
            Assertions.assertEquals(3, p.inventory.getAmount(Items.ABYSSAL_WHIP_4151), "killer $i")
            Assertions.assertEquals(0, p.inventory.getAmount(Items.BRONZE_DAGGER_1205), "killer $i")
        }
    }

    /** Rule Q3: in a PvP zone, or to a player's blow, 2009's kept three decide for the rewards as for everything. */
    @Test fun nothingIsAlwaysKeptUnderThePvpRule() {
        val p = TestUtils.getMockPlayer("keptpvp", rights = Rights.REGULAR_PLAYER)
        p.location = Location.create(3222, 3218, 0)
        p.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE)
        p.equipment.replace(Item(Items.SLAYER_HELMET_13263), EquipmentContainer.SLOT_HAT)
        p.inventory.add(Item(SuperiorItems.ETERNAL_GEM), Item(Items.BRONZE_DAGGER_1205))
        val held = rewards + Items.BRONZE_DAGGER_1205

        // where the player stands decides what the window shows: the Wilderness flag is a PvP zone
        Assertions.assertEquals(3, DeathTask.getContainers(p)[2].itemCount())
        p.skullManager.isWilderness = true
        val (kept, lost, always) = DeathTask.getContainers(p)
        Assertions.assertEquals(0, always.itemCount())
        Assertions.assertEquals(3, kept.itemCount())
        Assertions.assertEquals(held.sorted(), (kept.toArray() + lost.toArray()).filterNotNull().map { it.id }.sorted())
        p.skullManager.isSkulled = true
        Assertions.assertEquals(0, DeathTask.getContainers(p)[0].itemCount(), "a skull keeps none of them")
        p.skullManager.isSkulled = false
        p.skullManager.isWilderness = false

        // and a player's killing blow is the PvP rule wherever it lands: three kept, the fourth gone
        p.finalizeDeath(TestUtils.getMockPlayer("keptpvppker", rights = Rights.REGULAR_PLAYER))
        Assertions.assertEquals(3, held.sumOf { p.inventory.getAmount(it) })
    }

    /** A rune pouch a grave keeps still holds its runes, as in OSRS; to a player's blow they drop with it. */
    @Test fun aPouchInAGraveKeepsItsRunes() {
        fun runesAfter(name: String, killer: Entity): Int {
            val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
            p.location = Location.create(3222, 3218, 0)
            p.inventory.add(Item(RewardItems.RUNE_POUCH))
            repeat(3) { p.inventory.add(Item(Items.ABYSSAL_WHIP_4151)) }
            SlayerRewards.of(p).pouch.add(Items.LAW_RUNE_563, 40)
            p.finalizeDeath(killer)
            return SlayerRewards.of(p).pouch.amount(Items.LAW_RUNE_563)
        }
        Assertions.assertEquals(40, runesAfter("pouchgrave", NPC(1, Location.create(0, 0, 0))))
        Assertions.assertEquals(0, runesAfter("pouchpvp", TestUtils.getMockPlayer("pouchpker", rights = Rights.REGULAR_PLAYER)))
    }

    /** Every skillcape, plain and trimmed, and its hood is untradeable, so it is always kept rather than lost for coins. */
    @Test fun everySkillcapeIsUntradeableAndAlwaysKept() {
        for (cape in core.game.global.Skillcape.SKILLCAPES) for (id in listOf(cape, cape + 1, cape + 2)) {
            val name = core.cache.def.impl.ItemDefinition.forId(id).name
            Assertions.assertFalse(core.cache.def.impl.ItemDefinition.forId(id).isTradeable, "$name ($id) is tradeable")
            Assertions.assertTrue(content.item.KeptOnDeath.isAlwaysKept(id), "$name ($id) is not always kept")
        }
    }

    @Test fun theWindowSendsTheRewardsAsKept() {
        EquipmentTabInterface().defineInterfaceListeners()
        val p = TestUtils.getMockPlayer("keptwindow", rights = Rights.REGULAR_PLAYER)
        p.equipment.replace(Item(MaxCape.CAPE), EquipmentContainer.SLOT_CAPE)
        p.inventory.add(Item(Items.SLAYER_HELMET_13263))
        p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
        val session = p.details.session as MockSession
        session.clear()

        p.interfaceManager.open(Component(EquipStats.DEATH))
        core.net.packet.PacketWriteQueue.flush() // the packets go out at the end of the tick

        // the container packet for EquipStats.ALWAYS: interface -1, child -2, key, count, then (128 - amount, id + 1) each
        val sent = session.receivedPackets.filter { it.payload.size >= 8 }.map { java.nio.ByteBuffer.wrap(it.payload) }
            .single { it.getShort(0).toInt() == -1 && it.getShort(2).toInt() == -2 && it.getShort(4).toInt() == EquipStats.ALWAYS }
        val ids = (0 until sent.getShort(6).toInt()).map { (sent.getShort(8 + 3 * it + 1).toInt() and 0xFFFF) - 1 }
        Assertions.assertEquals(listOf(Items.SLAYER_HELMET_13263, MaxCape.CAPE).sorted(), ids.sorted(), "the rewards, not the dagger")
    }
}

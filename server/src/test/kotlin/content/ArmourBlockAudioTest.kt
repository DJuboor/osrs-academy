package content

import MockSession
import TestUtils
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/** A melee hit that is blocked sounds on what is worn: the shield, else the body, else the person. */
class ArmourBlockAudioTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val kite = (Sounds.SWORDCLASH6_1_2746..Sounds.SWORDCLASH6_5_2750).toSet()
    private val dragon = (Sounds.DRAGON_ARMOUR_1_2791..Sounds.DRAGON_ARMOUR_5_2795).toSet()

    /** The sound effects sent to [p] while a goblin that cannot hurt them swings at them. */
    private fun heard(p: Player, vararg worn: Int): Set<Int> {
        for (s in intArrayOf(Skills.HITPOINTS, Skills.DEFENCE)) p.skills.setStaticLevel(s, 99)
        p.skills.lifepoints = 99
        worn.forEach { val i = Item(it); p.equipment.replace(i, i.definition.getConfiguration<Int>("equipment_slot")) }
        val goblin = NPC(NPCs.GOBLIN_100, p.location.transform(1, 0, 0)).also { it.init() }
        val session = p.session as MockSession
        session.receivedPackets.clear()
        goblin.attack(p)
        TestUtils.advanceTicks(40, false)
        core.net.packet.PacketWriteQueue.flush()
        goblin.clear()
        return session.receivedPackets.map { it.payload }.filter { it.size == 6 && (it[0].toInt() and 0xff) == 172 }
            .map { ((it[1].toInt() and 0xff) shl 8) or (it[2].toInt() and 0xff) }.toSet()
    }

    @Test fun a_blocked_hit_sounds_on_the_shield_then_the_body_then_the_person() {
        TestUtils.getMockPlayer("blockshield").use { p ->
            p.location = Location.create(3222, 3222, 0)
            val s = heard(p, Items.RUNE_KITESHIELD_1201, Items.DRAGON_PLATEBODY_14479)
            assertTrue(s.any { it in kite } && s.none { it in dragon }, "the shield's, over the body's: $s")
        }
        TestUtils.getMockPlayer("blockbody").use { p ->
            p.location = Location.create(3222, 3222, 0)
            val s = heard(p, Items.DRAGON_PLATEBODY_14479)
            assertTrue(s.any { it in dragon }, "the body's with no shield: $s")
        }
        TestUtils.getMockPlayer("blockbare").use { p ->
            p.location = Location.create(3222, 3222, 0)
            val s = heard(p)
            assertTrue(Sounds.HUMAN_BLOCK_1_511 in s, "a person's with neither: $s")
        }
    }
}

package content

import MockSession
import TestUtils
import content.quest.deserttreasure.FareedBehavior
import content.quest.romeo.RomeoNPC
import content.quest.shilovillage.AhZaRhoonListeners
import content.skill.summoning.FamiliarDialoguePlugin
import content.skill.summoning.Pets
import core.api.EquipmentSlot
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Smaller pieces the prune found never ran: Fareed's disarm, the raft's fall, pet talk, Romeo's approach. */
class DeadCodeWiredTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun weapon(p: Player) = p.equipment.get(EquipmentSlot.WEAPON.ordinal)?.id

    @Test fun fareeds_heat_takes_the_weapon_even_from_a_full_pack_but_not_through_ice_gloves() {
        TestUtils.getMockPlayer("fareed-heat").use { p ->
            val fareed = NPC(NPCs.FAREED_1977, p.location)
            p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), EquipmentSlot.WEAPON.ordinal)
            FareedBehavior().beforeAttackFinalized(fareed, p, BattleState(fareed, p))
            assertNull(weapon(p))
            assertEquals(1, p.inventory.getAmount(Items.RUNE_SCIMITAR_1333))

            p.inventory.clear()
            while (core.api.freeSlots(p) > 0) p.inventory.add(Item(Items.ROPE_954))
            p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), EquipmentSlot.WEAPON.ordinal)
            FareedBehavior().beforeAttackFinalized(fareed, p, BattleState(fareed, p))
            assertNull(weapon(p), "a full pack kept the weapon wielded")

            p.equipment.replace(Item(Items.ICE_GLOVES_1580), EquipmentSlot.HANDS.ordinal)
            p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), EquipmentSlot.WEAPON.ordinal)
            FareedBehavior().beforeAttackFinalized(fareed, p, BattleState(fareed, p))
            assertEquals(Items.RUNE_SCIMITAR_1333, weapon(p))
        }
    }

    @Test fun the_raft_comes_out_under_the_falls_and_the_player_swims_to_the_bank() {
        TestUtils.getMockPlayer("raft-ride").use { p ->
            p.location = Location.create(2894, 9377, 0)
            AhZaRhoonListeners().raftCutScript(p)
            TestUtils.advanceTicks(40, false)
            assertEquals(Location.create(2931, 2953, 0), p.location)
        }
    }

    @Test fun a_pet_talks_only_to_an_owner_ten_summoning_levels_past_it() {
        TestUtils.getMockPlayer("pet-talk").use { p ->
            p.skills.setStaticLevel(Skills.SUMMONING, 49)
            assertTrue(FamiliarDialoguePlugin.cannotTalk(p, Pets.GIANT_CRAB)) // a level 40 pet
            p.skills.setStaticLevel(Skills.SUMMONING, 50)
            assertFalse(FamiliarDialoguePlugin.cannotTalk(p, Pets.GIANT_CRAB))
            assertFalse(FamiliarDialoguePlugin.cannotTalk(p, Pets.CAT)) // cats need no Summoning
            p.skills.setStaticLevel(Skills.SUMMONING, 99)
            assertTrue(FamiliarDialoguePlugin.cannotTalk(p, Pets.BABY_DRAGON))
            assertTrue(FamiliarDialoguePlugin.cannotTalk(p, Pets.MONKEY))
            p.equipment.replace(Item(Items.MSPEAK_AMULET_4021), EquipmentSlot.NECK.ordinal)
            assertFalse(FamiliarDialoguePlugin.cannotTalk(p, Pets.MONKEY))
        }
    }

    @Test fun romeo_approaches_a_player_who_has_not_started_his_quest() {
        TestUtils.getMockPlayer("romeo-near").use { p ->
            val romeo = RomeoNPC().construct(NPCs.ROMEO_639, Location.create(3211, 3425, 0)).also { it.init() }
            try {
                var approached = false
                val session = p.details.session as MockSession
                for (i in 0 until 300) {
                    p.location = romeo.location.transform(1, 0, 0)
                    TestUtils.advanceTicks(10, false)
                    core.net.packet.PacketWriteQueue.flush()
                    approached = session.receivedPackets.any { String(it.payload, Charsets.ISO_8859_1).contains("Romeo approaches you...") }
                    session.receivedPackets.clear()
                    if (approached) break
                }
                assertTrue(approached, "Romeo never approached")
            } finally { romeo.clear() }
        }
    }
}

package core

import TestUtils
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.repository.Repository
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A fighter's walk to its target (CombatPulse's MovementPulse): a target on its way is waited for, one held up is gone to. */
class CombatFollowTest {
    companion object { init { TestUtils.preTestSetup(); ZoneBuilder.configure(MultiwayCombatZone.getInstance()) } }

    /** A strip of open Wilderness in multi-combat, 12 tiles by 3, nothing on it. */
    private fun strip(): Location = (0 until 60).asSequence().flatMap { dy -> (0 until 100).asSequence().map { dx -> Location.create(3200 + dx, 3660 + dy, 0) } }
        .first { at -> (0 until 12).all { x -> (0 until 3).all { y -> RegionManager.getClippingFlag(0, at.x + x, at.y + y) == 0 } } }

    /** A cow no other monster walks over, as the Fight Cave's monsters are to each other. */
    private class Cow(at: Location) : NPC(81, at) { override fun shouldPreventStacking(mover: Entity): Boolean = mover is NPC }

    private fun cow(at: Location) = Cow(at).also {
        it.init(); it.isRespawn = false
        it.skills.setStaticLevel(Skills.HITPOINTS, 250); it.skills.setLevel(Skills.HITPOINTS, 250); it.skills.lifepoints = 250
    }

    @Test fun a_monster_stuck_behind_another_is_walked_to() {
        // Given a monster fighting a player ten tiles off, another standing in its way
        val at = strip()
        Repository.npcs.toTypedArray().filter { it.location.withinDistance(at, 20) }.forEach { it.isRespawn = false; it.clear() }
        TestUtils.getMockPlayer("followstuck").use { p ->
            p.properties.teleportLocation = at.transform(11, 1, 0)
            TestUtils.advanceTicks(2, false)
            val blocker = cow(at.transform(2, 1, 0)).also { it.isNeverWalks = true }
            val stuck = cow(at.transform(1, 1, 0)).also { it.properties.combatTimeOut = Int.MAX_VALUE } // as the Fight Cave's
            try {
                TestUtils.advanceTicks(2, false)
                stuck.attack(p)
                TestUtils.advanceTicks(3, false)
                assertEquals(at.transform(1, 1, 0), stuck.location, "the other does not stand in its way")
                // When the player attacks it, Then the player goes to it
                p.attack(stuck)
                TestUtils.advanceTicks(16, false)
                assertTrue(p.location.getDistance(stuck.location) < 3, "the player stood at ${p.location}, the monster at ${stuck.location}")
            } finally {
                stuck.clear(); blocker.clear()
            }
        }
    }

    @Test fun a_monster_walking_home_is_followed_and_still_hit() {
        // Given a monster dragged past its range, nine tiles from home, fought by a player beside it
        val at = strip()
        Repository.npcs.toTypedArray().filter { it.location.withinDistance(at, 20) }.forEach { it.isRespawn = false; it.clear() }
        TestUtils.getMockPlayer("followhome").use { p ->
            p.skills.setStaticLevel(Skills.ATTACK, 99); p.skills.setLevel(Skills.ATTACK, 99)
            p.skills.setStaticLevel(Skills.STRENGTH, 99); p.skills.setLevel(Skills.STRENGTH, 99)
            p.properties.teleportLocation = at.transform(11, 1, 0)
            TestUtils.advanceTicks(2, false)
            val cow = cow(at.transform(10, 1, 0)).also {
                it.properties.spawnLocation = at.transform(0, 1, 0); it.setWalkRadius(2); it.setAttribute("spawn-return", true)
            }
            try {
                // When the player attacks it and it turns for home
                p.attack(cow)
                var hit = false
                for (t in 0 until 16) { TestUtils.advanceTicks(1, false); if (cow.skills.lifepoints < 250) hit = true }
                // Then the player went after it and kept hitting it
                assertTrue(p.location.x <= at.x + 6, "the player stood at ${p.location}, the monster at ${cow.location}")
                assertTrue(hit, "the monster walking home was never hit")
                assertTrue(p.properties.combatPulse.isAttacking, "the player gave the fight up")
            } finally {
                cow.clear()
            }
        }
    }

    @Test fun bones_buried_and_a_monster_clicked_right_after_are_both_done() {
        val at = strip()
        Repository.npcs.toTypedArray().filter { it.location.withinDistance(at, 20) }.forEach { it.isRespawn = false; it.clear() }
        core.plugin.ClassScanner.loadContentInterface(content.skill.prayer.BoneBuryListener())
        core.plugin.ClassScanner.loadContentInterface(content.skill.AttackListener())
        // Given a player with bones, a cow four tiles off; When the cow is clicked on the bones' tick, or one or two after
        for (gap in 0..2) TestUtils.getMockPlayer("buryattack$gap").use { p ->
            p.properties.teleportLocation = at.transform(1, 1, 0)
            TestUtils.advanceTicks(2, false)
            p.inventory.clear(); p.inventory.add(Item(526))
            val cow = cow(at.transform(5, 1, 0)).also { it.isNeverWalks = true }
            try {
                fun option(n: core.game.node.Node, name: String) = n.interaction.options.first { it != null && it.name.equals(name, true) }.index
                PacketProcessor.enqueue(Packet.ItemAction(p, option(p.inventory.get(0), "bury"), 526, 0, 149, 0))
                if (gap > 0) TestUtils.advanceTicks(gap, false)
                PacketProcessor.enqueue(Packet.InteractWalk(p, at.x + 4, at.y + 1, false))
                PacketProcessor.enqueue(Packet.NpcAction(p, option(cow, "attack"), cow.clientIndex))
                TestUtils.advanceTicks(10, false)
                // Then the bones are in the ground and the cow is being fought
                assertEquals(0, p.inventory.getAmount(526), "gap $gap: the bones were not buried")
                assertTrue(p.properties.combatPulse.isAttacking && p.location.getDistance(cow.location) < 2, "gap $gap: the player stands at ${p.location}, the cow at ${cow.location}")
            } finally { cow.clear() }
        }
    }

    @Test fun bones_dropped_while_they_are_buried_give_nothing() {
        core.plugin.ClassScanner.loadContentInterface(content.skill.prayer.BoneBuryListener())
        TestUtils.getMockPlayer("burydrop").use { p ->
            p.inventory.clear(); p.inventory.add(Item(526))
            val xp = p.skills.getExperience(Skills.PRAYER)
            PacketProcessor.enqueue(Packet.ItemAction(p, p.inventory.get(0).interaction.options.first { it != null && it.name.equals("bury", true) }.index, 526, 0, 149, 0))
            // When they dig, and the bones are not in the ground yet, a sword comes to lie in the bones' slot
            for (t in 0..3) if (!p.locks.isMovementLocked) TestUtils.advanceTicks(1, false)
            assertEquals(1, p.inventory.getAmount(526), "buried as the digging began")
            p.inventory.replace(Item(1277), 0)
            TestUtils.advanceTicks(4, false)
            // Then nothing is buried
            assertEquals(1, p.inventory.getAmount(1277), "the sword was buried")
            assertEquals(xp, p.skills.getExperience(Skills.PRAYER))
        }
    }

    @Test fun a_wandering_monster_walks_onto_nobody() {
        // Given a chicken of the world's own in a field with no multi-combat, and who stands in its way
        val at = (0 until 60).asSequence().flatMap { dy -> (0 until 60).asSequence().map { dx -> Location.create(3200 + dx, 3260 + dy, 0) } }
            .first { a -> (0 until 8).all { x -> (0 until 3).all { y -> RegionManager.getClippingFlag(0, a.x + x, a.y + y) == 0 } } }
        Repository.npcs.toTypedArray().filter { it.location.withinDistance(at, 20) }.forEach { it.isRespawn = false; it.clear() }
        fun world(x: Int) = NPC.create(41, at.transform(x, 1, 0)).also { it.init(); it.setAttribute("spawned:npc", true); it.isNeverWalks = true; assertEquals(1, it.size()) }
        fun walk(n: NPC, x: Int) { core.game.world.map.path.Pathfinder.find(n, at.transform(x, 1, 0), true, core.game.world.map.path.Pathfinder.DUMB).walk(n); TestUtils.advanceTicks(6, false) }
        TestUtils.getMockPlayer("inthewayofacow").use { p ->
            p.properties.teleportLocation = at.transform(4, 1, 0)
            TestUtils.advanceTicks(2, false)
            val hen = world(1); val other = world(0)
            try {
                walk(hen, 7)
                assertEquals(at.transform(3, 1, 0), hen.location, "a player in the way")
                walk(hen, 0)
                assertEquals(at.transform(1, 1, 0), hen.location, "a chicken in the way")
                // two on one tile walk apart
                other.location = hen.location
                walk(hen, 3)
                assertEquals(at.transform(3, 1, 0), hen.location, "stacked for good")
            } finally { hen.clear(); other.clear() }
        }
    }
}

package content.area.lumbridge

import TestUtils
import core.api.EquipmentSlot
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The tormented demons of the Ancient Guthix Temple: who they pick a fight with, and what hurts them. */
class TormentedDemonTest {
    companion object { init { TestUtils.preTestSetup(); TormentedDemonNPC().newInstance(null) } }

    /** The six spawns (npc_spawns.json). */
    private val spawns = listOf(2589 to 5735, 2589 to 5713, 2610 to 5709, 2613 to 5732, 2601 to 5710, 2603 to 5737)
        .map { (x, y) -> Location(x, y, 0) }

    private fun demon(at: Location, id: Int = 8358) =
        NPC.create(id, at).also { it.isRespawn = false; it.isWalks = false; it.init() } as TormentedDemonNPC

    private fun fighter(name: String) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also { p -> // monsters leave administrators be
        for (s in listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.setLevel(Skills.HITPOINTS, 5000) // outlives the demons' hits
    }

    /** Tormented demons attacked all at once. A demon attacks a player who comes near it; the
     *  others, across the cave, stay where they are. */
    @Test fun onlyTheDemonNearAPlayerAttacksThem() {
        Region.load(RegionManager.forId(spawns[0].regionId))
        val demons = spawns.map { demon(it) }
        val p = fighter("td-aggro")
        try {
            p.location = spawns.last().transform(-4, 0, 0)
            p.init()
            for (d in demons) d.aggressiveHandler.selectTarget()
            val on = demons.filter { it.properties.combatPulse.getVictim() === p }.map { it.location }
            assertEquals(listOf(spawns.last()), on, "demons that went for a player beside the one at ${spawns.last()}")
        } finally { p.close(); demons.forEach { it.clear() } }
    }

    /**
     * It turns its prayer after 31 damage from one style, not 26 (the wiki's January 2009 figure, corrected to 31 on
     * 13 April 2009), and misses are no damage.
     */
    @Test fun missesDoNotTurnItsPrayerAndThirtyOneDamageDoes() {
        Region.load(RegionManager.forId(spawns[0].regionId))
        val d = demon(spawns.last())
        val p = fighter("td-misses")
        try {
            fun shot(damage: Int) = BattleState(p, d).also { it.style = CombatStyle.RANGE; it.estimatedHit = damage; d.checkImpact(it); d.onImpact(p, it) }
            repeat(40) { shot(0) }
            assertEquals(CombatStyle.MELEE, d.properties.protectStyle, "after 40 missed shots")
            shot(26)
            assertEquals(CombatStyle.MELEE, d.properties.protectStyle, "after 26")
            shot(5)
            assertEquals(CombatStyle.RANGE, d.properties.protectStyle, "after 31 in all")
            assertEquals(1, shot(3).estimatedHit, "a blow that lands hurts through the fire shield, or its last three life points could not be taken")
            assertEquals(0, shot(0).estimatedHit)
        } finally { p.close(); d.clear() }
    }

    /** The styles [d] turns through in [ticks] of fighting a player [away] tiles east of it, each once a turn. */
    private fun turns(away: Int, ticks: Int): List<CombatStyle> {
        val at = spawns.last()
        Region.load(RegionManager.forId(at.regionId))
        RegionManager.getLocalNPCs(at, 64).filter { it.id in 8349..8366 }.forEach { it.isRespawn = false; it.clear() }
        val d = demon(at)
        val p = fighter("td-turns$away")
        try {
            p.location = at.transform(away, 0, 0)
            p.properties.isRetaliating = false // it stands where it is, not walks up to hit back
            val out = arrayListOf(d.attackStyle)
            repeat(ticks) {
                p.skills.lifepoints = 5000
                if (d.properties.combatPulse.getVictim() !== p) d.attack(p)
                TestUtils.advanceTicks(1, false)
                if (d.attackStyle != out.last()) out += d.attackStyle
            }
            return out
        } finally { p.close(); d.clear() }
    }

    /** "The demons will ... not try to use melee attacks if the opponent is attacking them from a distance" (the wiki's
     *  4 December 2008 update): one that turned to melee there went back to the magic it had just been casting. */
    @Test fun aDemonFoughtFromADistanceTurnsBetweenMagicAndRangedAlone() {
        val far = turns(7, 2000)
        assertTrue(far.size > 40, "turns in 2000 ticks: $far")
        assertTrue(CombatStyle.MELEE !in far, "it turned to melee out of reach: $far")
        assertEquals(CombatStyle.values().toSet(), turns(3, 1000).toSet(), "beside it, it uses all three")
    }

    /** One in melee whose target is out of its reach turns "randomly to a magic or ranged attack" (the OSRS wiki's strategy page). */
    @Test fun aDemonThatCannotReachWithMeleeTurnsToEitherMagicOrRanged() {
        val at = spawns.last()
        Region.load(RegionManager.forId(at.regionId))
        val d = demon(at)
        val p = fighter("td-reach")
        try {
            p.location = at.transform(7, 0, 0)
            p.properties.isRetaliating = false
            d.isNeverWalks = true
            val turned = (1..40).map {
                d.transformDemon(CombatStyle.MELEE, null)
                p.skills.lifepoints = 5000
                d.attack(p)
                var n = 0
                while (d.attackStyle == CombatStyle.MELEE && n++ < 20) TestUtils.advanceTicks(1, false)
                d.attackStyle
            }
            assertEquals(setOf(CombatStyle.MAGIC, CombatStyle.RANGE), turned.toSet())
        } finally { p.close(); d.clear() }
    }

    /** [p] fights [d] for [ticks], or until a hit does damage when [first]; the damage each hit did. */
    private fun hits(p: core.game.node.entity.player.Player, d: TormentedDemonNPC, ticks: Int, first: Boolean = false): List<Int> {
        val out = ArrayList<Int>()
        var hp = d.skills.lifepoints
        p.attack(d)
        for (i in 0 until ticks) {
            TestUtils.advanceTicks(1, false)
            if (d.skills.lifepoints != hp) { out += hp - d.skills.lifepoints; hp = d.skills.lifepoints }
            if (first && out.isNotEmpty()) break
        }
        return out
    }

    /** the owner's kit: dragon darts with the mith grapple left in the quiver hurt a demon (its fire shield quarters them)
     *  until it has taken 31 from Ranged and prays against missiles; from then Ranged does nothing, as in 2009, and a
     *  second style is what hurts it. Through its shield the whip does damage about one tick in forty: it fights until it
     *  has, not a fixed 100 ticks (none in 100 about one fight in 150). */
    @Test fun dartsHurtADemonUntilItPraysMissilesThenMeleeDoes() {
        val at = spawns.last()
        Region.load(RegionManager.forId(at.regionId))
        // the region's own six out: one stands on this spawn, and the player turned on whichever hit it and darted that one
        // instead of [d] (one fight in ten, run in a loop)
        RegionManager.getLocalNPCs(at, 64).filter { it.id in 8349..8366 }.forEach { it.isRespawn = false; it.clear() }
        val d = demon(at)
        val p = fighter("td-darts")
        try {
            assertEquals(CombatStyle.MELEE, d.properties.protectStyle, "it rises praying against melee")
            p.location = at.transform(5, 0, 0)
            p.equipment.replace(Item(Items.DRAGON_DARTP_PLUS_PLUS_11234, 1000), EquipmentSlot.WEAPON.ordinal)
            p.equipment.replace(Item(Items.MITH_GRAPPLE_9419), EquipmentSlot.AMMO.ordinal)
            val darts = hits(p, d, 400)
            assertTrue(darts.isNotEmpty(), "no dart did damage in 400 ticks")
            assertEquals(CombatStyle.RANGE, d.properties.protectStyle, "after ${darts.sum()} from darts it prays against missiles")
            assertEquals(emptyList<Int>(), hits(p, d, 30), "darts on a demon praying against missiles")
            p.properties.combatPulse.stop()
            p.equipment.replace(Item(Items.ABYSSAL_WHIP_4151), EquipmentSlot.WEAPON.ordinal)
            p.location = at.transform(3, 0, 0)
            assertTrue(hits(p, d, 1000, first = true).isNotEmpty(), "the whip does damage once it prays against missiles")
        } finally { p.close(); d.clear() }
    }
}

package content

import TestUtils
import content.area.daemonheim.Daemonheim
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.KinshipClasses
import content.minigame.dungeoneering.KinshipListeners
import content.minigame.dungeoneering.KinshipClasses.Kin
import core.api.EquipmentSlot
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** The ring of kinship's classes: bought with tokens, switched to, worn inside a dungeon, reset once; the Customise interface's clicks. */
class DungeonKinshipTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private val made = ArrayList<Player>()

    /** A player on the peninsula with the plain ring carried and [tokens]. */
    private fun dungeoneer(name: String, tokens: Int = 0) = TestUtils.getMockPlayer("dgk-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3445, 3730, 0)
        it.inventory.clear(); it.equipment.clear(); it.inventory.add(Item(KinshipClasses.PLAIN))
        Dungeoneering.addTokens(it, tokens)
    }

    /** [p] down a floor, wearing their ring. */
    private fun inside(p: Player) {
        Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
        TestUtils.advanceTicks(2, false)
        val ring = p.inventory.toArray().first { it != null && KinshipClasses.isRing(it.id) }!!
        p.inventory.remove(ring); p.equipment.replace(Item(ring.id), EquipmentSlot.RING.ordinal)
    }

    @AfterEach fun after() {
        made.forEach { p -> Dungeon.of(p)?.leave(p, false) }
        made.forEach { (it as AutoCloseable).close() }
    }

    @Test fun quick_switch_with_one_other_class_switches_to_it() {
        val p = dungeoneer("quick", tokens = 1000)
        KinshipClasses.upgrade(p, Kin.TANK); KinshipClasses.upgrade(p, Kin.BERSERKER)
        assertNull(KinshipClasses.switchTo(p, Kin.TANK))
        KinshipClasses.quickSwitch(p)
        assertEquals(Kin.BERSERKER, KinshipClasses.current(p))
    }

    @Test fun a_tier_costs_its_tokens() {
        val p = dungeoneer("buy", tokens = 400)
        assertNull(KinshipClasses.upgrade(p, Kin.TANK))
        assertEquals(1, KinshipClasses.tier(p, Kin.TANK)); assertEquals(265, Dungeoneering.tokens(p))
        assertNull(KinshipClasses.upgrade(p, Kin.TANK))
        assertEquals(90, Dungeoneering.tokens(p))
        assertNotNull(KinshipClasses.upgrade(p, Kin.TANK)) // the third tier is 335
        assertEquals(2, KinshipClasses.tier(p, Kin.TANK)); assertEquals(90, Dungeoneering.tokens(p))
    }

    @Test fun switching_turns_the_ring_into_the_classs_once_bought() {
        val p = dungeoneer("switch", tokens = 135)
        assertNotNull(KinshipClasses.switchTo(p, Kin.SNIPER))
        assertTrue(p.inventory.containsItem(Item(KinshipClasses.PLAIN)))
        KinshipClasses.upgrade(p, Kin.SNIPER)
        assertNull(KinshipClasses.switchTo(p, Kin.SNIPER))
        assertTrue(p.inventory.containsItem(Item(Kin.SNIPER.ring)))
        assertEquals(Kin.SNIPER, KinshipClasses.current(p))
        assertNull(Dungeon.canEnter(p)) // a class's ring goes in as the plain one
    }

    @Test fun a_class_works_only_worn_inside_a_dungeon_and_in_its_stance() {
        val p = dungeoneer("berserk", tokens = 135)
        KinshipClasses.upgrade(p, Kin.BERSERKER); KinshipClasses.switchTo(p, Kin.BERSERKER)
        p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_AGGRESSIVE, WeaponInterface.BONUS_CRUSH)
        assertEquals(1.0, KinshipClasses.levelBoost(p, Skills.STRENGTH)) // outside
        inside(p)
        assertEquals(1.11, KinshipClasses.levelBoost(p, Skills.STRENGTH), 1e-9)
        assertEquals(1.0, KinshipClasses.levelBoost(p, Skills.ATTACK))
        p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_ACCURATE, WeaponInterface.BONUS_CRUSH)
        assertEquals(1.0, KinshipClasses.levelBoost(p, Skills.STRENGTH))
    }

    @Test fun the_tank_takes_less_with_a_shield() {
        val p = dungeoneer("tank", tokens = 310); val foe = dungeoneer("foe")
        repeat(2) { KinshipClasses.upgrade(p, Kin.TANK) }; KinshipClasses.switchTo(p, Kin.TANK)
        inside(p)
        fun hitFor(raw: Int) = BattleState(foe, p).also { it.estimatedHit = raw; KinshipClasses.adjust(foe, p, it, Random(1)) }.estimatedHit
        p.equipment.replace(null, EquipmentSlot.SHIELD.ordinal) // the floor's kit may wield one
        assertEquals(100, hitFor(100)) // no shield
        p.equipment.replace(Item(1201), EquipmentSlot.SHIELD.ordinal) // a rune kiteshield
        assertEquals(93, hitFor(100)) // tier 2: 7%
    }

    @Test fun the_one_reset_refunds_every_token() {
        val p = dungeoneer("reset", tokens = 1000)
        KinshipClasses.upgrade(p, Kin.MEDIC); KinshipClasses.upgrade(p, Kin.MEDIC); KinshipClasses.upgrade(p, Kin.ARTISAN)
        KinshipClasses.switchTo(p, Kin.MEDIC)
        assertNull(KinshipClasses.reset(p))
        assertEquals(1000, Dungeoneering.tokens(p))
        assertEquals(0, KinshipClasses.tier(p, Kin.MEDIC))
        assertTrue(p.inventory.containsItem(Item(KinshipClasses.PLAIN)))
        assertNotNull(KinshipClasses.reset(p))
    }

    @Test fun the_interface_upgrades_through_its_dialog() {
        val p = dungeoneer("iface", tokens = 200)
        KinshipClasses.open(p)
        assertTrue(p.interfaceManager.hasMainComponent(KinshipClasses.IFACE))
        KinshipClasses.click(p, 242, 155) // the Ranged tab
        KinshipClasses.click(p, 46, 155) // the second row's Upgrade: keen-eye
        KinshipClasses.click(p, 279, 155) // Confirm
        assertEquals(1, KinshipClasses.tier(p, Kin.KEEN_EYE))
        assertEquals(65, Dungeoneering.tokens(p))
        KinshipClasses.click(p, 44, 155) // its Switch-to
        assertEquals(Kin.KEEN_EYE, KinshipClasses.current(p))
    }

    @Test fun a_new_ring_from_the_tutor_keeps_the_classes() {
        val p = dungeoneer("lost", tokens = 135)
        KinshipClasses.upgrade(p, Kin.GATHERER)
        p.inventory.clear()
        assertTrue(content.minigame.dungeoneering.KinshipListeners.giveRing(p))
        assertNull(KinshipClasses.switchTo(p, Kin.GATHERER))
        assertTrue(p.inventory.containsItem(Item(Kin.GATHERER.ring)))
    }

    private fun ring(p: Player) = (p.inventory.toArray() + p.equipment.toArray()).first { it != null && KinshipClasses.isRing(it.id) }!!

    /** 601's Teleport to Daemonheim: its own cast, then the castle's front on its own arrival; a hit does not stop it. */
    @Test fun the_ring_teleports_to_daemonheim_on_its_own_seqs() {
        val p = dungeoneer("tele")
        val lumbridge = Location.create(3222, 3218, 0)
        p.location = lumbridge; TestUtils.advanceTicks(1, false)
        KinshipListeners.teleport(p, ring(p))
        assertEquals(Dg.seq(13652), p.animator.animation?.id)
        assertEquals(Dg.spot(2602), p.animator.graphics?.id)
        p.setAttribute("combat-time", platform.clock.GameClock.millis() + 10_000) // struck mid-cast
        TestUtils.advanceTicks(KinshipListeners.TELEPORT_TICKS - 1, false)
        assertEquals(lumbridge, p.location, "still casting")
        TestUtils.advanceTicks(2, false)
        assertEquals(Daemonheim.ENTRANCE_RETURN, p.location)
        assertEquals(Dg.seq(13654), p.animator.animation?.id)
    }

    /** 2010's wiki: it "can not be used over Level 20 Wilderness, or while in combat"; nor out of a dungeon. */
    @Test fun the_ring_does_not_teleport_in_combat_or_from_a_dungeon() {
        val p = dungeoneer("tele-no")
        val lumbridge = Location.create(3222, 3218, 0)
        p.location = lumbridge; TestUtils.advanceTicks(1, false)
        p.setAttribute("combat-time", platform.clock.GameClock.millis() + 10_000)
        KinshipListeners.teleport(p, ring(p))
        TestUtils.advanceTicks(KinshipListeners.TELEPORT_TICKS + 2, false)
        assertEquals(lumbridge, p.location)
        p.removeAttribute("combat-time")
        inside(p)
        val at = p.location
        KinshipListeners.teleport(p, ring(p))
        TestUtils.advanceTicks(KinshipListeners.TELEPORT_TICKS + 2, false)
        assertEquals(at, p.location)
    }
}

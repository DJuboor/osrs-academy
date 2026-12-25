package content

import TestUtils
import content.minigame.dungeoneering.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.RangeSwingHandler
import core.game.node.entity.combat.equipment.Ammunition
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.config.RangedConfigLoader
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Slayer creatures' uniques (DungeonDrops.UNIQUES, the icefiend's daggers): each is worn at its level, and does what its page says. */
class DungeonUniquesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); RangedConfigLoader().load() } }

    private fun ids(name: String) = ItemDefinition.getDefinitions().values.filter { it.isUnnoted && (it.name == name || it.name == "$name (b)") }.map { it.id }
    private fun id(name: String) = ids(name).first { ItemDefinition.forId(it).name == name }

    private fun withFloor(tag: String, body: (Player, Dungeon) -> Unit) {
        val p = TestUtils.getMockPlayer("dgu-$tag")
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeoneering.start(listOf(p), DungeonSettings(1, 1, DungeonSize.SMALL, 1))!!
            TestUtils.advanceTicks(2, false)
            body(p, d)
        } finally {
            Dungeon.of(p)?.leave(p, false)
            p.close()
        }
    }

    @Test fun each_unique_is_worn_at_its_level_and_not_below() {
        val D = Skills.DEFENCE; val R = Skills.RANGE; val M = Skills.MAGIC; val A = Skills.ATTACK
        // name, slot, the levels it takes
        val all = listOf(
            Triple("Frostbite dagger", 3, mapOf(A to 36, M to 36)), Triple("Hailstorm dagger", 3, mapOf(A to 68, M to 68)),
            Triple("Flameburst defender", 5, mapOf(D to 33, M to 33)),
            Triple("Sunstriker boots", 10, mapOf(D to 21)), Triple("Marksman boots", 10, mapOf(D to 48)),
            Triple("Incantor's boots", 10, mapOf(D to 28)), Triple("Sorcerer's boots", 10, mapOf(D to 54)),
            Triple("Absorption boots", 10, mapOf(D to 57, R to 57)), Triple("Grounding boots", 10, mapOf(D to 83, R to 83)),
            Triple("Silver precision bracelet", 9, mapOf(D to 15)), Triple("Golden precision bracelet", 9, mapOf(D to 45)),
            Triple("Shadow silk hood", 0, mapOf(D to 45)),
            Triple("Protector's ward", 5, mapOf(D to 65)), Triple("Guardian's ward", 5, mapOf(D to 94)),
            Triple("Seeker's charm", 2, emptyMap()), Triple("Blood necklace", 2, emptyMap()),
            Triple("Doomcore staff", 3, mapOf(M to 83)), Triple("Hexhunter bow", 3, mapOf(R to 98)),
        )
        assertTrue((DungeonDrops.UNIQUES.values.flatten() + listOf("Frostbite dagger", "Hailstorm dagger")).all { n -> all.any { it.first == n } }, "every unique is listed here")
        val p = TestUtils.getMockPlayer("dgu-wear")
        try {
            for ((name, slot, needs) in all) {
                val both = ids(name)
                assertEquals(2, both.size, "$name and its bound copy")
                for (id in both) {
                    val def = ItemDefinition.forId(id)
                    assertEquals(slot, def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1), "$name ($id): its slot")
                    assertNotNull(def.getConfiguration<IntArray>(ItemConfigParser.BONUS), "$name ($id): bonuses")
                    assertFalse(def.examine.startsWith("It's a"), "$name ($id): its own examine, not ${def.examine}")
                    for (s in needs.keys) p.skills.setStaticLevel(s, needs.getValue(s))
                    assertTrue(def.hasRequirement(p, true, false), "$name ($id) at its level")
                    for (s in needs.keys) {
                        p.skills.setStaticLevel(s, needs.getValue(s) - 1)
                        assertFalse(def.hasRequirement(p, true, false), "$name ($id) a level below in ${Skills.SKILL_NAME[s]}")
                        p.skills.setStaticLevel(s, needs.getValue(s))
                    }
                    for (s in needs.keys) p.skills.setStaticLevel(s, 1)
                }
            }
        } finally { p.close() }
    }

    @Test fun a_dropped_anti_dragon_shield_is_worn_by_its_wear_option_and_takes_the_fire() {
        val p = TestUtils.getMockPlayer("dgu-dragon-shield")
        try {
            val both = ids("Anti-dragon shield").filter { it in Dg.DUNGEON_OBJS } + Binds.boundOf.getValue(id601Shield)
            for (id in both.distinct()) {
                p.inventory.clear(); p.equipment.clear()
                p.equipment.replace(Item(id("Frostbite dagger")), 3)
                p.inventory.add(Item(id))
                assertTrue(ItemDefinition.forId(id).hasAction("wear"), "$id has Wear")
                core.game.global.action.EquipHandler().handleEquip(p, p.inventory[0])
                assertEquals(id, p.equipment[5]?.id, "$id: worn in the shield's place")
                assertNull(p.inventory[0], "$id: out of the pack")
                assertEquals(listOf(7, 9, 8, 2, 8), ItemDefinition.forId(id).getConfiguration<IntArray>(ItemConfigParser.BONUS).slice(5..9), "$id: its page's defence")
                assertTrue(core.api.hasDragonfireShieldProtection(p), "$id: against dragonfire")
                assertFalse(core.api.hasDragonfireShieldProtection(p, true), "$id: not against a wyvern's ice")
                assertEquals(0x4, p.getDragonfireProtection(true) and 0x4)
                assertEquals(0, p.getDragonfireProtection(false) and 0x4)
            }
            assertEquals(2, both.distinct().size, "the shield and its bound copy")
        } finally { p.close() }
    }
    private val id601Shield = Dg.obj(16933)

    /** An obj with a Wear or Wield option but no slot does nothing when clicked. */
    @Test fun every_dungeon_obj_with_a_wear_or_wield_option_has_a_slot() {
        val none = Dg.DUNGEON_OBJS.mapNotNull { ItemDefinition.forId(it) }.filter { d ->
            d.isUnnoted && (d.hasAction("wear") || d.hasAction("wield")) && d.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) < 0
        }.map { it.name }
        // 601's Catalytic warstaff: no page has it, nothing gives it
        assertEquals(listOf("Catalytic warstaff"), none)
    }

    @Test fun the_hood_hides_its_wearer_from_humanoids_till_they_are_hit() = withFloor("hood") { p, d ->
        d.layout.rooms.forEach { d.open(it) }
        val room = d.layout.rooms.first { it != d.layout.start && it != d.layout.boss }
        p.properties.teleportLocation = d.map.tile(room, 8, 8); TestUtils.advanceTicks(1, false)
        fun monster(name: String) = DungeonMonster(Monsters.pick(name, 5)!!, d.map.tile(room, 7, 7), d, room).also { it.init() }
        val warrior = monster("Forgotten warrior"); val mage = monster("Forgotten mage"); val rat = monster("Giant rat")
        try {
            assertTrue(warrior.canSelectTarget(p), "bare-headed, it sees them")
            p.equipment.replace(Item(id("Shadow silk hood")), 0)
            assertFalse(warrior.canSelectTarget(p), "a humanoid does not see the hood's wearer")
            assertTrue(mage.canSelectTarget(p), "a forgotten mage does")
            assertTrue(rat.canSelectTarget(p), "and a rat")
            warrior.checkImpact(BattleState(p, warrior))
            assertTrue(warrior.canSelectTarget(p), "hit, it sees them")
            assertTrue((Monsters.EVERY_FLOOR + Monsters.THEMED.values.flatten()).containsAll(SlayerUniques.HUMANOIDS - "Reborn warrior"), "the humanoids are floor monsters")
        } finally { warrior.clear(); mage.clear(); rat.clear() }
    }

    @Test fun the_bow_shoots_harder_at_a_mage_and_the_staff_adds_its_damage() = withFloor("bow") { p, d ->
        val m = DungeonMonster(Monsters.pick("Forgotten mage", 5)!!, d.map.tile(d.layout.start, 7, 7), d, d.layout.start).also { it.init() }
        try {
            assertEquals(1.0, RewardEffects.magicDamage(p))
            p.equipment.replace(Item(id("Doomcore staff")), 3)
            assertEquals(1.2, RewardEffects.magicDamage(p), 1e-9, "the Doomcore staff's 20%")
            assertEquals(1.0, SlayerUniques.hexhunter(p, m), "no bow, no bonus")

            val bow = id("Hexhunter bow"); val arrows = id("Sagittarian arrows")
            assertTrue(arrows in RangeWeapon.get(bow).ammunition && Ammunition.get(arrows) != null, "it fires Daemonheim's arrows")
            p.skills.setStaticLevel(Skills.RANGE, 99); p.skills.setLevel(Skills.RANGE, 99)
            p.equipment.replace(Item(bow), 3); p.equipment.replace(Item(arrows, 50), 13)
            m.skills.setLevel(Skills.MAGIC, 1)
            val handler = RangeSwingHandler()
            val plain = handler.calculateHit(p, m, 1.0)
            m.skills.setLevel(Skills.MAGIC, 80)
            assertEquals(1.2, SlayerUniques.hexhunter(p, m), 1e-9, "1% for every 4 Magic levels")
            assertTrue(handler.calculateHit(p, m, 1.0) > plain, "a harder hit at a mage")
            m.skills.setLevel(Skills.MAGIC, 150)
            assertEquals(1.25, SlayerUniques.hexhunter(p, m), 1e-9, "25% at most")
            assertNotEquals(-1, handler.swing(p, m, BattleState(p, m)), "and it shoots")
            p.equipment.replace(Item(id("Tangle gum longbow")), 3)
            assertNotEquals(-1, handler.swing(p, m, BattleState(p, m)), "as every Daemonheim bow does")
        } finally { m.clear() }
    }
}

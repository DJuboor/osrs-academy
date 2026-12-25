package content

import TestUtils
import content.minigame.dungeoneering.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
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
        val room = apart(p, d)
        fun monster(name: String) = DungeonMonster(if (name == "Skeleton") 10918 else Monsters.pick(name, 5)!!, d.map.tile(room, 7, 7), d, room).also { it.init() } // 10918: one with a sword
        val hidden = SlayerUniques.HUMANOIDS.map { monster(it) }
        val sees = listOf("Forgotten mage", "Giant rat", "Mysterious shade", "Hobgoblin", "Earth warrior", "Brute", "Ice warrior", "Ghost").map { monster(it) }
        val mage = DungeonMonster(castingSkeletons.last(), d.map.tile(room, 7, 7), d, room).also { it.init() }
        try {
            for (m in hidden) assertTrue(m.canSelectTarget(p), "bare-headed, a ${m.name} sees them")
            p.equipment.replace(Item(id("Shadow silk hood")), 0)
            for (m in hidden) assertFalse(m.canSelectTarget(p), "a ${m.name} does not see the hood's wearer")
            for (m in sees) assertTrue(m.canSelectTarget(p), "a ${m.name} does")
            assertTrue(mage.canSelectTarget(p), "and a skeleton that casts")
            hidden[0].checkImpact(BattleState(p, hidden[0]))
            assertTrue(hidden[0].canSelectTarget(p), "hit, it sees them")
            assertFalse(hidden[1].canSelectTarget(p), "the others still do not")
        } finally { (hidden + sees + mage).forEach { it.clear() } }
    }

    /** 601's skeletons that cast. */
    private val castingSkeletons = 10971..10982

    /** [p] stands in a room of its own, every room open and no other monster in it. */
    private fun apart(p: Player, d: Dungeon): Int {
        d.layout.rooms.forEach { d.open(it) }
        val room = d.layout.rooms.first { it != d.layout.start && it != d.layout.boss }
        p.properties.teleportLocation = d.map.tile(room, 8, 8); TestUtils.advanceTicks(1, false)
        return room
    }

    @Test fun a_mages_first_attack_uncloaks_the_hoods_wearer_for_a_while() = withFloor("uncloak") { p, d ->
        val room = apart(p, d)
        // a room's own scenery may stand anywhere in it: two clear tiles side by side
        val (x, y) = (3..11).flatMap { x -> (3..11).map { y -> x to y } }.first { (x, y) ->
            listOf(y, y + 1).all { core.game.world.map.RegionManager.getClippingFlag(d.map.tile(room, x, it)) == 0 } }
        p.properties.teleportLocation = d.map.tile(room, x, y); TestUtils.advanceTicks(1, false)
        val warrior = DungeonMonster(Monsters.pick("Forgotten warrior", 5)!!, d.map.tile(room, 7, 7), d, room).also { it.init() }
        try {
            for (name in SlayerUniques.REVEALERS) {
                p.fullRestore(); SlayerUniques.clear(p)
                p.equipment.replace(Item(id("Shadow silk hood")), 0)
                assertTrue(SlayerUniques.concealed(p), name)
                val mage = DungeonMonster(if (name == "Mercenary leader") Dg.npc634(MercenaryLeader.LEADERS.first) else Monsters.pick(name, 5)!!, d.map.tile(room, x, y + 1), d, room).also { it.init() }
                try {
                    p.skills.lifepoints = 10
                    mage.attack(p)
                    var n = 0
                    while (SlayerUniques.concealed(p) && n++ < 10) TestUtils.advanceTicks(1, false)
                    assertFalse(SlayerUniques.concealed(p), "a $name uncloaks them")
                    assertEquals(10, p.skills.lifepoints, "with no damage")
                    assertTrue(mage.properties.combatPulse.getNextAttack() > core.game.world.GameWorld.ticks, "in a swing's place")
                    assertNotSame(SlayerUniques.Uncloak, mage.getSwingHandler(true), "its next attack is its own")
                    assertTrue(warrior.canSelectTarget(p), "a humanoid sees them now")
                    p.equipment.replace(Item(ids("Shadow silk hood").last()), 0)
                    assertTrue(warrior.canSelectTarget(p), "another hood does not help")
                    val lasts = SlayerUniques.REVEAL_TICKS * mage.definition.combatLevel
                    val left = p.getAttribute("dungeoneering:hood-revealed", 0) - core.game.world.GameWorld.ticks
                    assertTrue(left in lasts - 2..lasts, "a $name's lasts by its level: $left of $lasts ticks")
                    p.setAttribute("dungeoneering:hood-revealed", core.game.world.GameWorld.ticks)
                    assertTrue(SlayerUniques.concealed(p), "till it wears off")
                } finally { mage.clear() }
            }
        } finally { warrior.clear() }
    }

    @Test fun the_bow_shoots_harder_at_a_mage() = withFloor("bow") { p, d ->
        fun monster(name: String, level: Int) = DungeonMonster(Monsters.pick(name, level)!!, d.map.tile(d.layout.start, 7, 7), d, d.layout.start).also { it.init() }
        val m = monster("Forgotten mage", 5); val demon = monster("Black demon", 200); val brute = monster("Brute", 100)
        try {
            assertEquals(1.0, SlayerUniques.hexhunter(p, m), "no bow, no bonus")
            val bow = id("Hexhunter bow"); val arrows = id("Sagittarian arrows")
            assertTrue(arrows in RangeWeapon.get(bow).ammunition && Ammunition.get(arrows) != null, "it fires Daemonheim's arrows")
            p.skills.setStaticLevel(Skills.RANGE, 99); p.skills.setLevel(Skills.RANGE, 99)
            p.equipment.replace(Item(bow), 3); p.equipment.replace(Item(arrows, 50), 13)
            m.skills.setLevel(Skills.MAGIC, 0)
            val handler = RangeSwingHandler()
            val plain = handler.calculateHit(p, m, 1.0)
            m.skills.setLevel(Skills.MAGIC, 33)
            assertEquals(1.0 + 1 / 3.0, SlayerUniques.hexhunter(p, m), 1e-9, "a third of the way")
            m.skills.setLevel(Skills.MAGIC, 150)
            assertEquals(2.0, SlayerUniques.hexhunter(p, m), 1e-9, "twice the damage at most, from level 99")
            assertTrue(handler.calculateHit(p, m, 1.0) in plain * 2..plain * 2 + 1, "and it hits so")
            assertTrue(handler.calculateHit(p, m, 1.0) in 34..42, "400 life points or near it before any boost: ${handler.calculateHit(p, m, 1.0)}")
            assertEquals(2.0, SlayerUniques.hexhunter(p, demon), 1e-9, "a demon counts as magical")
            assertTrue(SlayerUniques.hexhunter(p, brute) < 1.05, "a brute does not")
            assertNotEquals(-1, handler.swing(p, m, BattleState(p, m)), "and it shoots")
            p.equipment.replace(Item(id("Tangle gum longbow")), 3)
            assertNotEquals(-1, handler.swing(p, m, BattleState(p, m)), "as every Daemonheim bow does")
        } finally { m.clear(); demon.clear(); brute.clear() }
    }

    @Test fun each_staff_adds_its_magic_damage() {
        val p = TestUtils.getMockPlayer("dgu-staves")
        try {
            assertEquals(1.0, RewardEffects.magicDamage(p))
            for ((name, more) in listOf("Water staff" to 0, "Entgallow staff" to 0, "Empowered water staff" to 10, "Empowered earth staff" to 10,
                "Empowered fire staff" to 10, "Empowered air staff" to 10, "Catalytic staff" to 15, "Empowered catalytic staff" to 20,
                "Celestial catalytic staff" to 30, "Doomcore staff" to 25)) for (id in ids(name)) {
                p.equipment.replace(Item(id), 3)
                assertEquals(1 + more / 100.0, RewardEffects.magicDamage(p), 1e-9, "$name ($id)")
            }
            for (id in ids("Doomcore staff")) assertFalse(ItemDefinition.forId(id).getConfiguration(ItemConfigParser.TWO_HANDED, false), "a shield goes with the Doomcore staff")
        } finally { p.close() }
    }

    @Test fun the_frostbite_dagger_and_the_flameburst_defender_together() {
        val p = TestUtils.getMockPlayer("dgu-ice-fire")
        try {
            p.skills.setStaticLevel(Skills.STRENGTH, 80); p.skills.setLevel(Skills.STRENGTH, 80); p.skills.setStaticLevel(Skills.ATTACK, 80); p.skills.setLevel(Skills.ATTACK, 80)
            val melee = CombatStyle.MELEE.swingHandler
            // the defender's own bonuses out of the way: what is left is the pair's effect
            fun with(dagger: String): Pair<Int, Int> {
                p.equipment.replace(Item(id(dagger)), 3); p.equipment.replace(Item(id("Flameburst defender")), 5)
                p.properties.bonuses.fill(0)
                return Pair(melee.calculateAccuracy(p), melee.calculateHit(p, p, 1.0))
            }
            val (acc, max) = with("Hailstorm dagger"); val (acc2, max2) = with("Frostbite dagger")
            assertEquals(max - 1, max2, "10 life points off the most")
            assertEquals(1.10, acc2 / acc.toDouble(), 0.02, "10% more Attack")
        } finally { p.close() }
    }

    @Test fun the_ice_daggers_extra_hit_is_magic() = withFloor("dagger") { p, d ->
        val room = apart(p, d)
        val m = DungeonMonster(Monsters.pick("Brute", 100)!!, d.map.tile(room, 7, 7), d, room).also { it.init() }
        try {
            p.equipment.replace(Item(id("Hailstorm dagger")), 3)
            fun extra(style: CombatStyle): Double {
                m.properties.protectStyle = style
                val xp = p.skills.getExperience(Skills.MAGIC); val life = m.skills.lifepoints
                repeat(300) { Supplies.iceDagger(p, m, 1); m.skills.lifepoints = life }
                return p.skills.getExperience(Skills.MAGIC) - xp
            }
            assertEquals(0.0, extra(CombatStyle.MAGIC), "a foe that prays against magic stops it")
            val got = extra(CombatStyle.MELEE)
            assertTrue(got >= 10 && got % 10 == 0.0, "one that prays against melee does not, and it gives Magic experience: $got")
        } finally { m.clear() }
    }

    /**
     * Every wearable Daemonheim item and reward against Jagex's own numbers (gear.tsv: our id, name, ten attack and defence
     * bonuses, strength, prayer, an arrow's ranged strength; levels to wear it; ticks a swing): bonuses of build 685
     * (November 2011, the first files that hold them), levels, speeds and arrows of build 727 (July 2012).
     */
    @Test fun every_item_has_jagexs_numbers() {
        val wrong = ArrayList<String>(); var n = 0
        for (line in java.io.File("src/test/resources/dungeoneering/gear.tsv").readLines()) {
            val (id, name, bonuses, levels, speed) = line.split("\t"); n++
            val def = ItemDefinition.forId(id.toInt())
            val b = def.getConfiguration<IntArray>(ItemConfigParser.BONUS) ?: IntArray(15)
            val ours = (b.slice(0..9) + b[11] + b[12] + if (" arrows" in name) b[14] else 0).joinToString(",")
            if (ours != bonuses) wrong += "$id $name: bonuses $ours, not $bonuses"
            val needs = def.getConfiguration<HashMap<Int, Int>>(ItemConfigParser.REQUIREMENTS)?.filterKeys { it != Skills.DUNGEONEERING } ?: emptyMap()
            val should = if (levels == "-") emptyMap() else levels.split("-").associate { it.split(",").let { (s, l) -> s.toInt() to l.toInt() } }
            // Jagex's file had 57 for the Grounding boots till they put it right; their page had 83 in 2011
            if (needs != should && !name.startsWith("Grounding boots")) wrong += "$id $name: levels $needs, not $should"
            if (speed != "0" && def.getConfiguration(ItemConfigParser.ATTACK_SPEED, 4).toString() != speed) wrong += "$id $name: a swing in $speed ticks"
        }
        assertTrue(n > 1000, "$n items")
        assertEquals(emptyList<String>(), wrong)
    }
}

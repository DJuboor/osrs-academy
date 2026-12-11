package tests

import MockPlayer
import TestUtils
import content.area.polypore.Polypore
import content.area.polypore.PolyporeArmour
import content.area.polypore.PolyporeCreatures
import content.area.polypore.PolyporeDungeon
import content.area.polypore.PolyporeItems
import content.area.polypore.PolyporeStaff
import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import core.api.getScenery
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Polypore Dungeon (content.area.polypore): the way in and about, the drupes and oil, the creatures, the staff and the armour. */
class PolyporeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            PolyporeDungeon().also { it.defineListeners(); it.startup() }
            PolyporeItems().defineListeners()
            content.area.polypore.PolyporeTalk().also { it.defineListeners(); it.defineDestinationOverrides() }
            PolyporeCreatures().also { NPCBehavior.register(it.ids, it) } // as ClassScanner does
        }
        /** A platform tile on the top floor, by the Merchant. */
        val TOP: Location = Polypore.INSIDE
    }

    private fun player(name: String, at: Location = TOP): MockPlayer = TestUtils.getMockPlayer(name).also { p ->
        p.setAttribute("slayer-manager", SlayerManager(p))
        for (s in intArrayOf(Skills.SLAYER, Skills.MAGIC, Skills.FARMING, Skills.CRAFTING, Skills.AGILITY, Skills.DUNGEONEERING, Skills.HERBLORE, Skills.HITPOINTS)) {
            p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99)
        }
        p.skills.lifepoints = 99
        p.location = at
    }

    private fun creature(id: Int, at: Location): NPC = NPC.create(id, at).also { it.isWalks = false; it.isRespawn = false; it.init() }

    /** Where [p] is or is being sent (a teleport lands at the next player update, which the tests don't run). */
    private fun at(p: MockPlayer): Location = p.properties.teleportLocation ?: p.location

    /** [option] on the loc [node], and the ticks the walk to it (a movement pulse) and its handler take. */
    private fun use(p: MockPlayer, node: core.game.node.Node, option: String, ticks: Int = 3) {
        InteractionListeners.run(node.id, IntType.SCENERY, option, p, node)
        TestUtils.advanceTicks(ticks, false)
    }

    /** An open tile beside [l]. */
    private fun beside(l: Location): Location =
        listOf(l.transform(0, -1, 0), l.transform(-1, 0, 0), l.transform(1, 0, 0), l.transform(0, 1, 0)).first { !RegionManager.isClipped(it) }

    @Test fun theWayInAndOutLandOnOpenTiles() {
        for (at in listOf(Polypore.INSIDE, Polypore.OUTSIDE, Polypore.RESOURCE_IN, Polypore.RESOURCE_OUT))
            assertFalse(RegionManager.isClipped(at), "$at is open")
        assertEquals(Polypore.CAVE_ENTRANCE, getScenery(Location.create(3410, 3330, 0))?.id, "the cave stands on the island")
        val p = player("poly-way", beside(Location.create(3410, 3330, 0)))
        try {
            use(p, getScenery(Location.create(3410, 3330, 0))!!, "enter", 5)
            assertEquals(Polypore.INSIDE, at(p))
        } finally { p.close() }
    }

    /** Her throne closes every tile beside her: Talk-to walks to the tile before it and opens her talk ("I can't reach that" before). */
    @Test fun theSkinweaverOnHerThroneIsTalkedTo() {
        val her = creature(Polypore.SKINWEAVER, Location.create(4646, 5383, 0))
        val p = player("poly-skinweaver", Location.create(4647, 5388, 0))
        try {
            assertFalse(RegionManager.isClipped(Polypore.BEFORE_THRONE), "the tile before the throne is open")
            InteractionListeners.run(her.id, IntType.NPC, "talk-to", p, her)
            TestUtils.advanceTicks(8, false)
            assertEquals(Polypore.BEFORE_THRONE, p.location)
            assertNotNull(p.dialogueInterpreter.dialogue, "her talk opens")
        } finally { p.close(); her.clear() }
    }

    /** The wiki's two ways there: on foot from the Duel Arena (a ring of duelling's) through its north gate, up the Salve's bank and over the bridge, and fairy ring B-I-P. */
    @Test fun theCaveIsReachedOnFootFromTheDuelArenaAndFromRingBIP() {
        val steps = listOf(Triple(0, 1, Pathfinder.PREVENT_NORTH), Triple(1, 0, Pathfinder.PREVENT_EAST), Triple(0, -1, Pathfinder.PREVENT_SOUTH), Triple(-1, 0, Pathfinder.PREVENT_WEST))
        fun reach(from: Location): Set<Location> {
            val seen = hashSetOf(from); val todo = ArrayDeque(listOf(from))
            while (todo.isNotEmpty()) {
                val at = todo.removeFirst()
                for ((dx, dy, mask) in steps) {
                    val n = at.transform(dx, dy, 0)
                    if (n in seen || n.x !in 3280..3440 || n.y !in 3200..3345 || RegionManager.getClippingFlag(0, n.x, n.y) and mask != 0) continue
                    seen += n; todo += n
                }
            }
            return seen
        }
        // the ring stands on its own tile (a blocked loc): the player lands on it and walks off
        assertTrue(Polypore.OUTSIDE in reach(content.interfaces.FairyRing.BIP.tile!!), "from ring B-I-P")
        // on foot: the Duel Arena's north gate (530's loc 27852 at 3348, 3279, opened, which clipping can't), then up the bank
        assertTrue(Location.create(3348, 3278, 0) in reach(Location.create(3315, 3235, 0)), "from the Duel Arena to its north gate")
        assertTrue(Polypore.OUTSIDE in reach(Location.create(3348, 3280, 0)), "from the north gate up the Salve's bank and over 2011's bridge")
    }

    /** The skill guides list the dungeon's unlocks (the cache tool's POLYPORE_GUIDE_ROWS). */
    @Test fun theSkillGuidesListTheDungeonsUnlocks() {
        val want = listOf(
            Triple(988, 1, Triple(82, Polypore.GRIFOLIC_FLAKE, "Grifolaroo")), Triple(988, 1, Triple(88, Polypore.SPORE, "Grifolapine")),
            Triple(988, 1, Triple(95, Polypore.GANODERMIC_FLAKE, "Ganodermic beast")),
            Triple(1008, 1, Triple(73, 6514, "Polypore Dungeon gap jumps")),
            Triple(996, 5, Triple(80, Polypore.STAFF, "Members: Polypore staff")), Triple(1014, 7, Triple(80, Polypore.STAFF, "Polypore staff")),
            Triple(3355, 0, Triple(82, Polypore.GORAJIAN_MUSHROOM, "Polypore resource dungeon")),
        ) + PolyporeArmour.PIECES.map { Triple(1000, 1, Triple(it.level, it.whole, "Members: " + core.cache.def.impl.ItemDefinition.forId(it.whole).name)) }
        for ((script, submenu, row) in want) assertTrue(row in guideRows(script, submenu), "guide $script sub-menu $submenu lists $row")
    }

    @Test fun everyVineDownLandsBesideAVineUpOnAnOpenTile() {
        var vines = 0
        for (region in intArrayOf(18516, 18517, 18773, 18775)) {
            val rx = (region shr 8) shl 6; val ry = (region and 0xff) shl 6
            for (z in 1..3) for (x in rx until rx + 64) for (y in ry until ry + 64) {
                val o = RegionManager.getObject(x, y, z) ?: continue
                if (o.id != Polypore.VINE_DOWN && o.id != Polypore.VINE_DOWN_TOP) continue
                val land = Polypore.vineLanding(o.location, true)
                assertNotNull(land, "the vine at ${o.location} leads down")
                assertFalse(RegionManager.isClipped(land!!), "$land is open")
                val up = (-1..1).flatMap { dx -> (-1..1).map { dy -> RegionManager.getObject(o.location.transform(dx, dy, -1)) } }
                    .first { it?.id == Polypore.VINE_UP || it?.id == Polypore.VINE_UP_BOTTOM }!!
                val back = Polypore.vineLanding(up.location, false)!!
                assertFalse(RegionManager.isClipped(back), "climbing back up the vine at ${up.location} lands open")
                assertTrue(back.z == o.location.z && back.getDistance(o.location) < 3, "and beside the vine down at ${o.location}")
                vines++
            }
        }
        assertEquals(15, vines, "699's vines down: ten in the dungeon, five in the resource dungeon")
    }

    @Test fun theGapsTakeSeventyThreeAgilityAndLandAcross() {
        val gap = RegionManager.getObject(4659, 5476, 3)!!
        assertEquals(Polypore.GAP_WEST, gap.id)
        val to = Polypore.gapLanding(gap.location)
        assertEquals(Location.create(4662, 5476, 3), to)
        assertFalse(RegionManager.isClipped(to))
        val p = player("poly-gap", Location.create(4658, 5476, 3))
        try {
            p.skills.setLevel(Skills.AGILITY, 72)
            InteractionListeners.run(gap.id, IntType.SCENERY, "jump", p, gap)
            TestUtils.advanceTicks(4, false)
            assertEquals(Location.create(4658, 5476, 3), at(p), "72 Agility can't")
            p.skills.setLevel(Skills.AGILITY, 73)
            InteractionListeners.run(gap.id, IntType.SCENERY, "jump", p, gap)
            TestUtils.advanceTicks(4, false)
            assertEquals(to, at(p))
        } finally { p.close() }
    }

    @Test fun theResourceDungeonTakesEightyTwoDungeoneeringAndPaysOnce() {
        val door = RegionManager.getObject(4662, 5490, 3)!!
        val p = player("poly-rd", Polypore.RESOURCE_OUT)
        try {
            p.skills.setLevel(Skills.DUNGEONEERING, 81)
            use(p, door, "enter")
            assertEquals(Polypore.RESOURCE_OUT, at(p))
            p.skills.setLevel(Skills.DUNGEONEERING, 82)
            val xp = p.skills.getExperience(Skills.DUNGEONEERING)
            use(p, door, "enter")
            assertEquals(Polypore.RESOURCE_IN, at(p))
            assertEquals(13500.0, p.skills.getExperience(Skills.DUNGEONEERING) - xp, 0.01, "13,500 XP the first time")
            val after = p.skills.getExperience(Skills.DUNGEONEERING)
            p.properties.teleportLocation = null; p.location = Polypore.RESOURCE_OUT
            use(p, door, "enter")
            assertEquals(after, p.skills.getExperience(Skills.DUNGEONEERING), "only the first time")
        } finally { p.close() }
    }

    @Test fun aVineGivesSixDrupesStraightIntoAJugWithAPestleAndMortar() {
        val vine = RegionManager.getObject(4626, 5463, 3)!!
        assertEquals(Polypore.DRUPES, vine.id)
        val p = player("poly-drupe", beside(vine.location))
        try {
            repeat(7) { use(p, vine, "pick", 2) }
            assertEquals(6, p.inventory.getAmount(Polypore.NEEM_DRUPE), "six a vine")
            p.inventory.clear()
            TestUtils.advanceTicks(Polypore.DRUPE_TICKS * 6, false)
            p.inventory.add(Item(Polypore.PESTLE_AND_MORTAR), Item(Polypore.JUG))
            repeat(3) { use(p, vine, "pick", 2) }
            assertEquals(0, p.inventory.getAmount(Polypore.NEEM_DRUPE))
            val jug = p.inventory.toArray().first { it?.id == Polypore.NEEM_OIL }!!
            assertEquals(3, PolyporeItems.doses(jug), "squished straight in")
        } finally { p.close() }
    }

    @Test fun neemOilWeakensTheNearestCreatureForTwentySeconds() {
        val p = player("poly-oil")
        val beast = creature(Polypore.GANODERMIC_BEAST, TOP.transform(3, 0, 0))
        try {
            p.inventory.add(Item(Polypore.NEEM_OIL, 1, 10))
            val herb = p.skills.getExperience(Skills.HERBLORE)
            InteractionListeners.run(Polypore.NEEM_OIL, IntType.ITEM, "sprinkle", p, p.inventory.toArray().first { it?.id == Polypore.NEEM_OIL }!!)
            assertEquals(Polypore.GANODERMIC_BEAST + 1, beast.id, "its weakened twin")
            assertTrue(PolyporeCreatures.oiled(beast))
            assertEquals(9, PolyporeItems.doses(p.inventory.toArray().first { it?.id == Polypore.NEEM_OIL }!!))
            assertEquals(6.5, p.skills.getExperience(Skills.HERBLORE) - herb, 0.01)
            TestUtils.advanceTicks(PolyporeCreatures.OIL_TICKS + 1, false)
            assertEquals(Polypore.GANODERMIC_BEAST, beast.id, "itself again")
        } finally { p.close(); beast.clear() }
    }

    @Test fun theBeastNeedsNinetyFiveSlayerAndInfestsWhoeverStandsBesideIt() {
        val p = player("poly-beast")
        val beast = creature(Polypore.GANODERMIC_BEAST, TOP.transform(1, 0, 0))
        try {
            assertEquals(Tasks.GANODERMIC_CREATURES, beast.task)
            fun spell(): BattleState = BattleState(p, beast).also { it.style = CombatStyle.MAGIC; it.estimatedHit = 10 }
            p.skills.setLevel(Skills.SLAYER, 94)
            assertEquals(-1, spell().also { beast.checkImpact(it) }.estimatedHit, "below 95 Slayer a hit does nothing")
            p.skills.setLevel(Skills.SLAYER, 95)
            assertEquals(10, spell().also { beast.checkImpact(it) }.estimatedHit)
            beast.attack(p)
            TestUtils.advanceTicks(8, false)
            assertTrue(p.skills.lifepoints < 99, "spores and spells hit")
        } finally { p.close(); beast.clear() }
    }

    @Test fun theOilTakesTheirMagicAwayButNotTheirOtherAttacks() {
        val p = player("poly-oiled")
        val behaviour = PolyporeCreatures()
        for ((id, oiledAttack) in listOf(Polypore.GANODERMIC_BEAST to "its swing", Polypore.GRIFOLAROO to "its shot", Polypore.FUNGAL_MAGE to "its spell")) {
            val npc = creature(id, TOP.transform(2, 0, 0))
            try {
                val kind = PolyporeCreatures.kind(id)!!
                npc.attack(p)
                TestUtils.advanceTicks(1, false)
                repeat(20) { assertTrue(behaviour.getSwingHandlerOverride(npc, CombatStyle.MELEE.swingHandler) in kind.attacks, "unoiled, $id never swings") }
                PolyporeCreatures.oil(p, npc)
                val want = kind.melee ?: kind.attacks.getOrNull(1) ?: kind.attacks.first()
                assertEquals(want, behaviour.getSwingHandlerOverride(npc, CombatStyle.MELEE.swingHandler), "oiled, $id keeps $oiledAttack")
            } finally { npc.clear() }
        }
        p.close()
    }

    @Test fun fungalMagesDropAccursedAshesThatScatterForPrayer() {
        val mage = core.cache.def.impl.NPCDefinition.forId(Polypore.FUNGAL_MAGE).dropTables.table.guaranteedItems
        assertTrue(mage.any { it.id == content.skill.prayer.BoneBuryListener.ACCURSED_ASHES && it.guaranteed }, "every kill")
        assertTrue(core.cache.def.impl.NPCDefinition.forId(Polypore.GANODERMIC_BEAST).dropTables.table.any { it.id == 31 }, "the beast rolls the rare drop table")
        content.skill.prayer.BoneBuryListener().defineListeners()
        val p = player("poly-ashes")
        try {
            p.inventory.add(Item(content.skill.prayer.BoneBuryListener.ACCURSED_ASHES))
            val xp = p.skills.getExperience(Skills.PRAYER)
            InteractionListeners.run(content.skill.prayer.BoneBuryListener.ACCURSED_ASHES, IntType.ITEM, "scatter", p, p.inventory.toArray().first { it != null }!!)
            assertEquals(0, p.inventory.getAmount(content.skill.prayer.BoneBuryListener.ACCURSED_ASHES))
            assertEquals(12.5, p.skills.getExperience(Skills.PRAYER) - xp, 0.01)
        } finally { p.close() }
    }

    @Test fun theStaffIsGrownCastsItsOwnSpellAndRunsDownToAStick() {
        val p = player("poly-staff")
        try {
            p.inventory.add(Item(Polypore.STICK), Item(Polypore.SPORE, 3000), Item(Polypore.FIRE_RUNE, 14999))
            InteractionListeners.run(Item(Polypore.SPORE), p.inventory.toArray().first { it?.id == Polypore.STICK }!!, IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(Polypore.STICK), "5 fire runes a spore, no fewer")
            p.inventory.add(Item(Polypore.FIRE_RUNE))
            val farming = p.skills.getExperience(Skills.FARMING)
            InteractionListeners.run(Item(Polypore.SPORE), p.inventory.toArray().first { it?.id == Polypore.STICK }!!, IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(Polypore.STAFF))
            assertEquals(300.0, p.skills.getExperience(Skills.FARMING) - farming, 0.01)
            assertEquals(0, p.inventory.getAmount(Polypore.SPORE) + p.inventory.getAmount(Polypore.FIRE_RUNE))

            p.equipment.replace(Item(Polypore.STAFF, 1, PolyporeItems.STAFF_CHARGES), EquipmentContainer.SLOT_WEAPON)
            assertEquals(PolyporeStaff, p.getSwingHandler(false), "its own spell with no spell chosen")
            assertEquals(31 * 113 / 100, PolyporeStaff.max(p), "(5 x 99 - 180) / 10, and 13%")
            val target = creature(Polypore.FUNGAL_RODENT, TOP.transform(3, 0, 0))
            try {
                PolyporeStaff.swing(p, target, BattleState(p, target))
                assertEquals(Polypore.STAFF_DEGRADED, p.equipment[3].id, "degraded at its first cast")
                p.equipment[3].charge = 1501
                PolyporeStaff.swing(p, target, BattleState(p, target))
                assertEquals(Polypore.STAFF_SPENT, p.equipment[3].id, "its look changes at half")
                p.equipment[3].charge = 1
                PolyporeStaff.swing(p, target, BattleState(p, target))
                assertEquals(Polypore.STICK, p.equipment[3].id, "a stick at its last charge")
            } finally { target.clear() }
        } finally { p.close() }
    }

    @Test fun flakesSewnOnAWebMakeArmourThatWearsInCombatBackToTheWeb() {
        val p = player("poly-armour")
        try {
            p.inventory.add(Item(Polypore.VISOR_WEB), Item(Polypore.GANODERMIC_FLAKE, 500), Item(Polypore.NEEDLE), Item(Polypore.THREAD))
            val piece = PolyporeArmour.PIECES.first { it.flake == Polypore.GANODERMIC_FLAKE && it.web == Polypore.VISOR_WEB }
            p.skills.setLevel(Skills.CRAFTING, 85)
            InteractionListeners.run(Item(Polypore.GANODERMIC_FLAKE), p.inventory.toArray().first { it?.id == Polypore.VISOR_WEB }!!, IntType.ITEM, p)
            assertEquals(0, p.inventory.getAmount(piece.whole), "86 Crafting")
            p.skills.setLevel(Skills.CRAFTING, 86)
            InteractionListeners.run(Item(Polypore.GANODERMIC_FLAKE), p.inventory.toArray().first { it?.id == Polypore.VISOR_WEB }!!, IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(piece.whole))
            assertEquals(0, p.inventory.getAmount(Polypore.GANODERMIC_FLAKE))
            assertEquals(0, p.inventory.getAmount(Polypore.THREAD), "the thread is used")

            p.inventory.clear()
            p.equipment.replace(Item(piece.whole), 0)
            TestUtils.advanceTicks(8, false)
            PolyporeArmour.wearArmour(p)
            assertEquals(piece.worn, p.equipment[0].id, "degraded at its first hit")
            p.equipment[0].charge = PolyporeArmour.LIFE / 2 + 1
            TestUtils.advanceTicks(8, false)
            PolyporeArmour.wearArmour(p)
            assertEquals(piece.spent, p.equipment[0].id, "its look changes at half")
            p.equipment[0].charge = 1
            TestUtils.advanceTicks(8, false)
            PolyporeArmour.wearArmour(p)
            assertEquals(Polypore.VISOR_WEB, p.equipment[0].id, "back to its web")
        } finally { p.close() }
    }

    @Test fun theMerchantKeepsFlakesSporesAndOneJugOfOil() {
        val p = player("poly-store")
        try {
            p.inventory.add(Item(Polypore.SPORE, 9000), Item(Polypore.FUNGAL_FLAKE, 40), Item(Polypore.NEEM_OIL, 1, 50), Item(Polypore.NEEM_OIL, 1, 80))
            PolyporeItems.store(p)
            assertEquals(9000 - Polypore.SPORE_STORE_MAX, p.inventory.getAmount(Polypore.SPORE), "8,191 spores at most")
            assertEquals(0, p.inventory.getAmount(Polypore.FUNGAL_FLAKE))
            assertEquals(50, PolyporeItems.doses(p.inventory.toArray().first { it?.id == Polypore.NEEM_OIL }!!), "the fuller jug kept")
            PolyporeItems.takeBack(p)
            assertEquals(9000, p.inventory.getAmount(Polypore.SPORE))
            assertEquals(40, p.inventory.getAmount(Polypore.FUNGAL_FLAKE))
            assertEquals(2, p.inventory.getAmount(Polypore.NEEM_OIL))
        } finally { p.close() }
    }
}

package tests

import TestUtils
import content.data.RepairItem
import content.item.tier90.DualWield
import content.item.tier90.Tier90
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The tier-90 rewards (content.item.tier90). The cache must hold server/tools/cache Tier90.kt (`just cache-edit`). */
class Tier90Test {
    companion object { init { TestUtils.preTestSetup() } }

    private val zulrah = ZulrahTest()

    @Test fun everyItemLoadsWithItsModelsInTheirHands() {
        val models = core.cache.Cache.getIndexes()[7]
        for (id in 16300..16329) {
            val def = ItemDefinition.forId(id)
            assertTrue(def.name != "null" && def.name.isNotEmpty(), "$id has a name")
            assertNotNull(models.getFileData(def.interfaceModelId, 0), "$id ${def.name}'s inventory model ${def.interfaceModelId}")
            if (id in Tier90.GREAVES + 1..Tier90.STAFF_OF_LIGHT - 1) continue
            assertNotNull(models.getFileData(def.maleWornModelId1, 0), "$id ${def.name}'s worn model ${def.maleWornModelId1}")
            // the right hand holds a main-hand weapon (label 50), the left an off-hand (its grip, 194) or a shield (161)
            val hand = when (id) { in Tier90.MAIN_HANDS, Tier90.STAFF_OF_LIGHT -> 50; in Tier90.OFF_HANDS -> 194; in Tier90.KITESHIELDS -> 161; else -> null }
            if (hand != null) assertEquals(setOf(hand), zulrah.labels(def.maleWornModelId1), "${def.name}'s worn labels")
        }
    }

    @Test fun theDualSwingMovesBothHandsAndTheRapierStabsWithItsOwn() {
        val dual = zulrah.moves(Tier90.DUAL_ATTACK)
        assertTrue(dual != null && 50 in dual && 194 in dual, "the dual attack moves both hands: $dual")
        assertTrue(zulrah.moves(Tier90.RAPIER_STAB)?.contains(50) == true, "the rapier's stab moves the right hand")
        assertTrue(zulrah.moves(Tier90.DUAL_STAB)?.containsAll(listOf(50, 194)) == true, "a pair of rapiers stabs with both hands")
        assertTrue(zulrah.moves(Tier90.LIGHT_SPECIAL)?.contains(50) == true, "Power of Light moves the staff")
        val spots = core.cache.Cache.getIndexes()[21]
        for (spot in listOf(Tier90.LIGHT_GLOW, Tier90.LIGHT_GLOW_HIT)) assertNotNull(spots.getFileData(spot ushr 8, spot and 0xff), "spot $spot")
    }

    /**
     * A turn of a held weapon (labels 50, 194) pivots on the origin before it: with no vertex on that origin's labels it
     * pivots on the model's origin, and the rapier's stab swung the weapon round the feet (OSRS's wrist, 27, which the
     * 530 body lacks). Every turn the seqs' frames make pivots on a label of the default male body's kits.
     */
    @Test fun everyTurnOfAHeldWeaponPivotsOnTheBody() {
        val idx = core.cache.Cache.getIndexes()
        val body = listOf(0, 10, 18, 26, 33, 36, 42).flatMap { kit -> // identikits (archive 2 group 3): opcode 2 lists the models
            val b = java.nio.ByteBuffer.wrap(idx[2].getFileData(3, kit))
            val models = ArrayList<Int>()
            while (true) when (val op = b.get().toInt() and 0xff) {
                0 -> break; 1 -> b.get(); 3 -> Unit; in 60..69 -> b.short
                2 -> repeat(b.get().toInt() and 0xff) { models += b.short.toInt() and 0xffff }
                40, 41 -> repeat(2 * (b.get().toInt() and 0xff)) { b.short }
                else -> org.junit.jupiter.api.Assertions.fail<Unit>("kit $kit: opcode $op")
            }
            models.flatMap { zulrah.labels(it) }
        }.toSet()
        for (id in listOf(Tier90.DUAL_ATTACK, Tier90.RAPIER_STAB, Tier90.DUAL_STAB, Tier90.LIGHT_SPECIAL)) {
            val seq = java.nio.ByteBuffer.wrap(idx[20].getFileData(id ushr 7, id and 0x7f))
            while (true) when (val op = seq.get().toInt()) { 1 -> break; 2 -> seq.short; 3 -> repeat(seq.get().toInt() and 0xff) { seq.get() }; 4 -> Unit; 5, 8, 9, 10, 11 -> seq.get(); else -> org.junit.jupiter.api.Assertions.fail<Unit>("seq $id: opcode $op before its frames") }
            val n = seq.short.toInt() and 0xffff
            repeat(n) { seq.short }
            val files = List(n) { seq.short.toInt() and 0xffff }
            for (file in files) {
                val frame = idx[0].getFileData(seq.short.toInt() and 0xffff, file)
                val base = idx[1].getFileData(((frame[0].toInt() and 0xff) shl 8) or (frame[1].toInt() and 0xff), 0)
                val count = base[0].toInt() and 0xff
                var at = 1 + 5 * count
                val bones = List(count) { t -> base[1 + 4 * count + t].toInt() and 0xff }.map { c -> (at until at + c).map { base[it].toInt() and 0xff }.also { at += c } }
                for (t in 0 until (frame[2].toInt() and 0xff)) {
                    if (frame[3 + t].toInt() == 0 || base[1 + t].toInt() != 2 || bones[t].none { it == 50 || it == 194 }) continue
                    val origin = (t - 1 downTo 0).first { base[1 + it].toInt() == 0 }
                    assertTrue(bones[origin].any { it in body }, "seq $id turns transform $t about origin $origin (labels ${bones[origin]}), on no body label")
                }
            }
        }
    }

    @Test fun powerOfLightHalvesMeleeHitsWhileTheStaffIsHeld() {
        TestUtils.getMockPlayer("tier90-light").use { p ->
            p.equipment.replace(Item(Tier90.STAFF_OF_LIGHT), EquipmentContainer.SLOT_WEAPON)
            assertEquals(30, content.item.tier90.StaffOfLight.shield(p, CombatStyle.MELEE, 30), "not yet")
            p.settings.specialEnergy = 100
            p.settings.isSpecialToggled = true
            assertEquals(-1, content.item.tier90.StaffOfLight().swing(p, null, null))
            assertEquals(0, p.settings.specialEnergy, "the whole bar")
            assertEquals(15, content.item.tier90.StaffOfLight.shield(p, CombatStyle.MELEE, 30))
            assertEquals(30, content.item.tier90.StaffOfLight.shield(p, CombatStyle.MAGIC, 30), "melee only")
            assertTrue(content.item.tier90.StaffOfLight.slayerStaff(p), "it casts Magic Dart")
            p.equipment.replace(Item(4151), EquipmentContainer.SLOT_WEAPON)
            assertEquals(30, content.item.tier90.StaffOfLight.shield(p, CombatStyle.MELEE, 30), "a hit without the staff ends it")
            p.equipment.replace(Item(Tier90.STAFF_OF_LIGHT), EquipmentContainer.SLOT_WEAPON)
            assertEquals(30, content.item.tier90.StaffOfLight.shield(p, CombatStyle.MELEE, 30))
        }
    }

    @Test fun powerOfLightKeepsItsRingUpWhileTheStaffIsHeld() {
        TestUtils.getMockPlayer("tier90-ring").use { p ->
            p.equipment.replace(Item(Tier90.STAFF_OF_LIGHT), EquipmentContainer.SLOT_WEAPON)
            p.settings.specialEnergy = 100
            p.settings.isSpecialToggled = true
            content.item.tier90.StaffOfLight().swing(p, null, null)
            p.animator.graphics = null
            TestUtils.advanceTicks(6, false)
            assertEquals(Tier90.LIGHT_GLOW, p.animator.graphics?.id, "the ring is sent again before its seq ends")
            p.equipment.replace(Item(4151), EquipmentContainer.SLOT_WEAPON)
            TestUtils.advanceTicks(1, false)
            assertEquals(-1, p.animator.graphics?.id, "the staff put away clears it")
        }
    }

    @Test fun drygoresOutclassTheWhipAndAskForNinety() {
        val whip = ItemDefinition.forId(4151).getConfiguration<IntArray>(ItemConfigParser.BONUS)!!
        for ((id, style) in listOf(Tier90.RAPIER to 0, Tier90.LONGSWORD to 1, Tier90.MACE to 2)) {
            val def = ItemDefinition.forId(id)
            val b = def.getConfiguration<IntArray>(ItemConfigParser.BONUS)!!
            assertTrue(b[style] > whip[1] && b[11] > whip[11], "${def.name}: $style ${b[style]}, strength ${b[11]}")
            assertEquals(EquipmentContainer.SLOT_WEAPON, def.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
            assertEquals(EquipmentContainer.SLOT_SHIELD, ItemDefinition.forId(id + 3).getConfiguration(ItemConfigParser.EQUIP_SLOT, -1))
        }
    }

    /**
     * A roll for each hand: 99 Strength, an accurate style and the longsword's 96 strength with the
     * off-hand mace's 54 make one max hit of floor(0.5 + 107 x 214 / 640) = 36 (27 without the off-hand), the main hand's
     * share 24 and the off-hand's 12; over 3000 swings at a 1 Defence target each hand reaches its share and no more, and
     * the off-hand never shows a zero (no splat), so a miss is one zero.
     */
    @Test fun eachHandRollsItsShareOf36AndAMissShowsOneZero() {
        TestUtils.getMockPlayer("tier90-dual").use { p ->
            p.equipment.replace(Item(Tier90.LONGSWORD), EquipmentContainer.SLOT_WEAPON)
            assertNull(DualWield.swingHandler(p, Tier90.LONGSWORD, CombatStyle.MELEE), "no off-hand, one hand")
            p.equipment.replace(Item(Tier90.OFF_MACE), EquipmentContainer.SLOT_SHIELD)
            assertSame(DualWield, DualWield.swingHandler(p, Tier90.LONGSWORD, CombatStyle.MELEE))
            assertNull(DualWield.swingHandler(p, Tier90.LONGSWORD, CombatStyle.RANGE))
            for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            p.properties.attackStyle = WeaponInterface.getWeaponInterface(p.equipment[EquipmentContainer.SLOT_WEAPON]).attackStyles[0]
            EquipmentContainer.updateBonuses(p)
            val target = TestUtils.getMockPlayer("tier90-target")
            target.use {
                target.skills.lifepoints = 10_000 // no cap at what it has left
                val max = DualWield.calculateHit(p, target, 1.0)
                assertEquals(36, max, "the one max hit, the off-hand's strength in the wielder's")
                var main = 0
                var off = 0
                var mainOnly = 0
                repeat(3000) {
                    val state = BattleState(p, target)
                    DualWield.swing(p, target, state)
                    assertTrue(state.estimatedHit in 0..24, "the main hand's ${state.estimatedHit} over 24")
                    assertTrue(state.secondaryHit == -1 || state.secondaryHit in 1..12, "the off-hand's ${state.secondaryHit}")
                    main = maxOf(main, state.estimatedHit)
                    off = maxOf(off, state.secondaryHit)
                    if (state.secondaryHit == -1) mainOnly++
                }
                assertEquals(24 to 12, main to off, "each hand reaches its share of the max")
                assertTrue(mainOnly > 0, "an off-hand's 0 shows no splat")
            }
        }
    }

    /**
     * The off-hand's splat lands a tick after the main hand's, as the dual swing's second hand strikes, and a
     * pair of rapiers stabs where the other pairs make the dual swing.
     */
    @Test fun theOffHandsSplatLandsATickAfterTheMainHandsAndRapiersStab() {
        TestUtils.getMockPlayer("tier90-late").use { p ->
            val target = TestUtils.getMockPlayer("tier90-late-target")
            target.use {
                target.skills.lifepoints = 1000
                val state = BattleState(p, target)
                state.estimatedHit = 20
                state.secondaryHit = 10
                DualWield.impact(p, target, state)
                assertEquals(980, target.skills.lifepoints, "the main hand's lands with the swing")
                TestUtils.advanceTicks(1, false)
                assertEquals(970, target.skills.lifepoints, "the off-hand's a tick later")
                TestUtils.advanceTicks(2, false)
                assertEquals(970, target.skills.lifepoints, "once")
            }
            for ((main, seq) in listOf(Tier90.RAPIER to Tier90.DUAL_STAB, Tier90.LONGSWORD to Tier90.DUAL_ATTACK, Tier90.MACE to Tier90.DUAL_ATTACK)) {
                p.equipment.replace(Item(main), EquipmentContainer.SLOT_WEAPON)
                p.equipment.replace(Item(main + 3), EquipmentContainer.SLOT_SHIELD)
                DualWield.visualize(p, null, null)
                assertEquals(seq, p.animator.animation?.id, "${ItemDefinition.forId(main).name}'s pair")
            }
        }
    }

    @Test fun aWornOutPieceBreaksIntoThePackAndBobMendsIt() {
        TestUtils.getMockPlayer("tier90-wear").use { p ->
            p.equipment.replace(Item(Tier90.RAPIER, 1, 1), EquipmentContainer.SLOT_WEAPON)
            p.equipment.replace(Item(Tier90.MALEVOLENT_KITESHIELD, 1, 1), EquipmentContainer.SLOT_SHIELD)
            repeat(2000) { Tier90.wearWeapons(p); Tier90.wearArmour(p) }
            assertNull(p.equipment.get(EquipmentContainer.SLOT_WEAPON))
            assertNull(p.equipment.get(EquipmentContainer.SLOT_SHIELD))
            for (id in listOf(Tier90.RAPIER, Tier90.MALEVOLENT_KITESHIELD)) {
                assertTrue(p.inventory.contains(Tier90.broken(id), 1), "broken $id in the pack")
                assertEquals(id, RepairItem.forId(Tier90.broken(id))?.product?.id, "Bob mends $id")
            }
        }
    }

    /** Every piece that wears out has Check, in the pack and worn, and it says how much charge is left. */
    @Test fun aDegradablePieceIsCheckedInThePackAndWorn() {
        Tier90.Listeners().defineListeners()
        for (id in Tier90.DEGRADABLE) {
            assertEquals("Check", ItemDefinition.forId(id).inventoryOptions[2], "obj $id")
            assertEquals(listOf("Check"), content.item.ItemOps.options(id, content.item.ItemOps.WORN), "obj $id worn")
            assertNotNull(core.game.interaction.InteractionListeners.get(id, core.game.interaction.IntType.ITEM.ordinal, "check"), "obj $id")
        }
        assertEquals("Your drygore mace has 100% of its charge left.", Tier90.checked(Item(Tier90.MACE)))
        assertEquals("Your malevolent helm has 87% of its charge left.", Tier90.checked(Item(Tier90.HELM, 1, 870)))
        assertEquals("Your malevolent helm has 1% of its charge left.", Tier90.checked(Item(Tier90.HELM, 1, 3)))
    }

    /** 2013's recipe: a helm takes Smithing 91, 14 malevolent energy and a reinforcing plate; plates cost 500,000. */
    @Test fun theHelmTakes2013sEnergyAndLevelAndPlatesCost500k() {
        assertEquals(500000, ItemDefinition.forId(Tier90.REINFORCING_PLATE).value, "a plate's price")
        TestUtils.getMockPlayer("tier90-smith").use { p ->
            p.inventory.add(Item(2347), Item(Tier90.ENERGY, 14), Item(Tier90.REINFORCING_PLATE, 1))
            p.skills.setStaticLevel(Skills.SMITHING, 90); p.skills.setLevel(Skills.SMITHING, 90)
            Tier90.smith(p)
            assertEquals(0, p.inventory.getAmount(Tier90.HELM), "no helm at Smithing 90")
            p.skills.setStaticLevel(Skills.SMITHING, 91); p.skills.setLevel(Skills.SMITHING, 91)
            Tier90.smith(p)
            p.dialogueInterpreter.actions.last().handle(p, 2) // the menu's first option
            assertEquals(1, p.inventory.getAmount(Tier90.HELM), "a helm at 91")
            assertEquals(0, p.inventory.getAmount(Tier90.ENERGY), "its 14 energy used")
            assertEquals(0, p.inventory.getAmount(Tier90.REINFORCING_PLATE), "its plate used")
        }
    }

    /** The Stats tab's guides list the gear where 530's list the other members' weapons and armour (Edits.kt's GUIDE_ROWS). */
    @Test fun theAttackDefenceAndSmithingGuidesListTheGear() {
        val drygores = (16300..16305).map { Triple(90, it, "Members: ${ItemDefinition.forId(it).name}") }
        assertEquals(drygores, guideRows(982, 10).takeLast(6), "Attack's other weapons, after Zuriel's staff at 78")
        val armour = listOf(16309, 16310, 16311, 16306, 16307, 16308).map { Triple(90, it, "Members: ${ItemDefinition.forId(it).name}") }
        assertEquals(armour, guideRows(978, 11).takeLast(6), "Defence's other armour, after Vesta's plateskirt at 78")
        assertEquals(listOf(Triple(90, 11283, "Dragonfire shield"), Triple(91, 16309, "Malevolent helm"), Triple(92, 14479, "Repair dragon platebody"),
            Triple(92, 16311, "Malevolent greaves"), Triple(93, 16310, "Malevolent cuirass")), guideRows(1022, 10).takeLast(5), "Smithing's 91, 92 and 93, round the platebody's repair")
    }
}

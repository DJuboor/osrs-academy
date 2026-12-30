package tests

import TestUtils
import content.boss.zulrah.ZulrahItems
import content.boss.zulrah.ZulrahWeapons
import content.interfaces.CombatTabInterface
import content.item.Defenders
import content.item.DragonPickaxe
import content.item.PoisonedWeaponListeners
import content.item.SeverSpecialHandler
import content.minigame.pyramidplunder.PharaohSceptre
import content.skill.Satchel
import core.cache.Cache
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.system.config.ItemConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.nio.ByteBuffer

/** What was held out of the hand, and those items' effects. The cache must hold server/tools/cache Edits.kt (`just server cache`). */
class HeldItemsTest {
    companion object { init {
        TestUtils.preTestSetup()
        DragonPickaxe.configure()
        DragonPickaxe.RockKnocker().newInstance(null); ZulrahWeapons.ToxicSiphon().newInstance(null); SeverSpecialHandler().newInstance(null) // the test setup starts no plugins
    } }

    /** Where obj [id]'s worn models are moved, the man's and the woman's (opcodes 125 and 126, which the server's own definitions don't keep). */
    private fun shifts(id: Int): Pair<List<Int>?, List<Int>?> {
        val buf = ByteBuffer.wrap(Cache.getIndexes()[19].getFileData(id ushr 8, id and 0xff))
        val out = arrayOfNulls<List<Int>>(2)
        fun skip(n: Int) { buf.position(buf.position() + n) }
        fun text() { while (buf.get() != 0.toByte()) Unit }
        while (true) when (val op = buf.get().toInt() and 0xff) {
            0 -> return out[0] to out[1]
            125, 126 -> out[op - 125] = List(3) { buf.get().toInt() }
            2, in 30..39 -> text()
            11, 16, 65 -> Unit
            1, 4, 5, 6, 7, 8, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93, 95, 97, 98, 110, 111, 112, 121, 122 -> skip(2)
            12, in 100..109 -> skip(4)
            96, 113, 114, 115 -> skip(1)
            40, 41 -> skip((buf.get().toInt() and 0xff) * 4)
            127, 128, 129, 130 -> skip(3)
            249 -> repeat(buf.get().toInt() and 0xff) { val string = buf.get().toInt() == 1; skip(3); if (string) text() else skip(4) }
            151, 173, 174, 175, 176, 228, 229, 240, 241, 242, 243 -> skip(4) // a model past 65535: its opcode and 150
            else -> error("obj $id: opcode $op")
        }
    }

    @Test fun eachIsHeldInTheHandOnBothBodies() {
        // OSRS's models moved to 530's hands: the woman's hand is 11 higher than the man's
        assertEquals(listOf(0, 15, 0) to listOf(2, -2, 6), shifts(Defenders.DRAGON))
        assertEquals(listOf(0, 15, 0) to listOf(0, 0, 4), shifts(Defenders.AVERNIC))
        assertEquals(listOf(-2, 13, 0) to listOf(1, 2, 6), shifts(DragonPickaxe.ID))
        assertEquals(listOf(-2, 13, 0) to listOf(1, 2, 6), shifts(ZulrahItems.BLOWPIPE))
        for (id in listOf(16012, 16015, 15705, 15706)) assertEquals(listOf(-2, 13, 0) to listOf(1, 2, 6), shifts(id), "$id")
        // as the item it is made from or belongs with
        assertEquals(shifts(10877), shifts(Satchel.ID))
        assertEquals(listOf(3, -11, 6), shifts(Satchel.ID).second)
        assertEquals(shifts(Items.PHARAOHS_SCEPTRE_9044), shifts(Items.PHARAOHS_SCEPTRE_9050))
        assertEquals(shifts(Items.RUNE_JAVELIN_830), shifts(Items.RUNE_JAVELINP_PLUS_PLUS_5653))
        for (id in 13953..13956) assertEquals(listOf(0, -9, 0) to listOf(3, -22, 6), shifts(id), "$id")
    }

    @Test fun theCorruptWeaponsStandAsTheirKind() {
        fun stance(id: Int) = ItemDefinition.forId(id).getConfiguration(ItemConfigParser.RENDER_ANIM_ID, 1426)
        for (id in listOf(13477, 13979, 13981)) assertEquals(stance(Items.DRAGON_SCIMITAR_4587), stance(id), "$id")
        for (id in 13953..13956) assertEquals(stance(Items.RUNE_JAVELIN_830), stance(id), "$id")
    }

    @Test fun eachAsksItsOwnLevels() {
        fun levels(id: Int) = ItemDefinition.forId(id).getConfiguration<Map<Int, Int>>(ItemConfigParser.REQUIREMENTS)
        for (id in listOf(830, 836, 5647, 5653)) assertEquals(mapOf(Skills.RANGE to 40), levels(id), "$id")
        for (id in listOf(13979, 13981)) assertEquals(mapOf(Skills.ATTACK to 60), levels(id), "$id")
    }

    @Test fun theZaryteCrossbowGuardsAndPraysAsInOsrs() {
        val bonus = ItemDefinition.forId(16012).getConfiguration<IntArray>(ItemConfigParser.BONUS)
        assertEquals(listOf(14, 14, 12, 15, 16), bonus.slice(5..9), "defence")
        assertEquals(1, bonus[12], "prayer")
    }

    @Test fun corruptJavelinsBreakOnEveryThrow() {
        for (id in 13953..13956) assertFalse(RangeWeapon.get(id).isDropAmmo, "$id")
        assertTrue(RangeWeapon.get(13879).isDropAmmo)
    }

    @Test fun poisonLeavesAJavelinItsMetal() {
        for (set in PoisonedWeaponListeners.PoisonSets.values().filter { it.name.endsWith("JAVELIN") }) {
            val metal = ItemDefinition.forId(set.base).name.substringBefore(' ')
            for (id in listOf(set.p, set.pp, set.ppp)) assertEquals(metal, ItemDefinition.forId(id).name.substringBefore(' '), "$set $id")
        }
    }

    private fun special(id: Int) = ItemDefinition.forId(id).getConfiguration(ItemConfigParser.HAS_SPECIAL, false)

    @Test fun rockKnockerTakesTheBarForThreeMining() {
        assertTrue(special(DragonPickaxe.ID))
        TestUtils.getMockPlayer("rock-knocker").use { p ->
            p.skills.setStaticLevel(Skills.MINING, 61)
            p.skills.setLevel(Skills.MINING, 61)
            p.equipment.replace(Item(DragonPickaxe.ID), EquipmentContainer.SLOT_WEAPON)
            fun knock(energy: Int) {
                p.settings.specialEnergy = energy
                p.settings.setSpecialToggled(true)
                CombatTabInterface.instantSpec(p)
            }
            knock(99)
            assertEquals(61 to 99, p.skills.getLevel(Skills.MINING) to p.settings.specialEnergy, "not without the whole bar")
            repeat(2) {
                knock(100)
                assertEquals(64 to 0, p.skills.getLevel(Skills.MINING) to p.settings.specialEnergy, "3 over the player's own, never more")
            }
        }
    }

    private fun shooter(name: String) = TestUtils.getMockPlayer(name).also { p ->
        for (s in listOf(Skills.RANGE, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
        p.skills.setLevel(Skills.RANGE, 99)
        p.equipment.replace(Item(ZulrahItems.BLOWPIPE, 1, 16000), EquipmentContainer.SLOT_WEAPON)
        core.api.setAttribute(p, ZulrahItems.DARTS_ATTR, "${Items.DRAGON_DART_11230}:16000")
    }

    @Test fun toxicSiphonHitsHalfAsHardAgainAndHealsHalf() {
        assertTrue(special(ZulrahItems.BLOWPIPE))
        val siphon = CombatStyle.RANGE.swingHandler.getSpecial(ZulrahItems.BLOWPIPE)!!
        shooter("siphon").use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                npc.skills.setStaticLevel(Skills.HITPOINTS, 1000)
                npc.skills.lifepoints = 1000
                val plain = ZulrahWeapons.Blowpipe.calculateHit(p, npc, 1.0)
                var healed = 0
                repeat(200) {
                    p.skills.lifepoints = 10
                    p.settings.specialEnergy = 100
                    p.settings.setSpecialToggled(true)
                    val state = BattleState(p, npc)
                    assertTrue(siphon.swing(p, npc, state) > 0)
                    assertEquals(50, p.settings.specialEnergy)
                    if (state.maximumHit > 0) assertEquals(ZulrahWeapons.Blowpipe.calculateHit(p, npc, 1.5), state.maximumHit)
                    assertEquals(10 + state.estimatedHit / 2, p.skills.lifepoints)
                    healed += state.estimatedHit / 2
                }
                assertTrue(healed > 0 && ZulrahWeapons.Blowpipe.calculateHit(p, npc, 1.5) in plain * 3 / 2..plain * 3 / 2 + 1)
                p.settings.specialEnergy = 49
                p.settings.setSpecialToggled(true)
                assertEquals(-1, siphon.swing(p, npc, BattleState(p, npc)), "half the bar or nothing")
            } finally { npc.clear() }
        }
    }

    @Test fun theBlowpipeIsATickSlowerOnAPlayer() {
        val npc = NPC(1)
        shooter("slower").use { p ->
            val siphon = CombatStyle.RANGE.swingHandler.getSpecial(ZulrahItems.BLOWPIPE)
            for (handler in listOf(ZulrahWeapons.Blowpipe, siphon)) assertEquals(1 to 0, ZulrahWeapons.slower(handler, p) to ZulrahWeapons.slower(handler, npc))
            assertEquals(0, ZulrahWeapons.slower(CombatStyle.RANGE.swingHandler, p), "no other weapon is")
        }
    }

    private fun sceptreLeft(p: Player, level: Int): Int {
        p.equipment.replace(Item(Items.PHARAOHS_SCEPTRE_9044), EquipmentContainer.SLOT_WEAPON)
        p.location = Location.create(3069, 3520 + (level - 1) * 8, 0)
        p.skullManager.level = level
        PharaohSceptre.SceptreDialog().also { it.load(p, null, p.dialogueInterpreter); it.stage = 1 }.handle(0, 2)
        return p.equipment[EquipmentContainer.SLOT_WEAPON].id
    }

    @Test fun theSceptreTeleportsUpToLevel30Wilderness() {
        TestUtils.getMockPlayer("sceptre-31").use { assertEquals(Items.PHARAOHS_SCEPTRE_9044, sceptreLeft(it, 31), "no charge spent past 30") }
        TestUtils.getMockPlayer("sceptre-30").use { assertEquals(Items.PHARAOHS_SCEPTRE_9046, sceptreLeft(it, 30)) }
    }

    @Test fun aCorruptScimitarSevers() {
        for (id in listOf(13979, 13981)) {
            assertTrue(special(id), "$id")
            assertTrue(CombatStyle.MELEE.swingHandler.getSpecial(id) is SeverSpecialHandler, "$id")
        }
        for (id in 13953..13956) { assertFalse(special(id), "$id"); assertNull(CombatStyle.RANGE.swingHandler.getSpecial(id), "$id") }
    }
}

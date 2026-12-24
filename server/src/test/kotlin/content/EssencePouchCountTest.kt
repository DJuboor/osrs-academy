package content

import TestUtils
import content.skill.runecrafting.EssencePouchLogin
import content.skill.runecrafting.PouchManager
import content.skill.runecrafting.UltraPouch
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The world tells the client what each essence pouch holds, so the count on the pouch is the pouch's own. */
class EssencePouchCountTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test
    fun a_fill_an_empty_a_decay_a_repair_and_a_login_each_send_what_the_pouch_holds() {
        val p = TestUtils.getMockPlayer("pouch-count")
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.skills.setLevel(Skills.RUNECRAFTING, 99)
        val medium = p.pouchManager.pouches[Items.MEDIUM_POUCH_5510]!!
        val cap = medium.capacity // 6 x the pouch_capacity dial
        fun sent() = getVarp(p, PouchManager.VARP + 1)
        fun fills() = (medium.charges + medium.currentCap - 1) / medium.currentCap

        p.inventory.add(Item(Items.MEDIUM_POUCH_5510)); p.inventory.add(Item(Items.PURE_ESSENCE_7936, 4))
        p.pouchManager.addToPouch(Items.MEDIUM_POUCH_5510, 4, Items.PURE_ESSENCE_7936)
        assertEquals(PouchManager.varpValue(4, cap, fills()), sent(), "after a fill")

        p.pouchManager.withdrawFromPouch(Items.MEDIUM_POUCH_5510)
        assertEquals(PouchManager.varpValue(0, cap, fills()), sent(), "after an empty")

        medium.charges = 1 // the next fill decays it: one less room, 9 fills
        p.pouchManager.addToPouch(Items.MEDIUM_POUCH_5510, 3, Items.PURE_ESSENCE_7936)
        assertEquals(PouchManager.varpValue(3, cap - 1, 9), sent(), "after a decay")

        p.pouchManager.repair()
        assertEquals(PouchManager.varpValue(3, cap, fills()), sent(), "after a repair")

        setVarp(p, PouchManager.VARP + 1, 0)
        EssencePouchLogin().login(p)
        TestUtils.advanceTicks(2, false)
        assertEquals(PouchManager.varpValue(3, cap, fills()), sent(), "after a login")
        assertEquals(PouchManager.varpValue(0, cap / 2, -1), getVarp(p, PouchManager.VARP), "the small pouch never decays")
    }

    @Test
    fun a_fill_from_the_bank_takes_what_fits_of_the_kind_it_holds() {
        val p = TestUtils.getMockPlayer("pouch-bank")
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.skills.setLevel(Skills.RUNECRAFTING, 99)
        val medium = p.pouchManager.pouches[Items.MEDIUM_POUCH_5510]!!
        p.inventory.add(Item(Items.MEDIUM_POUCH_5510))
        p.pouchManager.fillFromBank(Items.MEDIUM_POUCH_5510)
        assertEquals(0, medium.container.getAmount(Items.PURE_ESSENCE_7936), "an empty bank fills nothing")

        p.bank.add(Item(Items.RUNE_ESSENCE_1436, 500)); p.bank.add(Item(Items.PURE_ESSENCE_7936, 500))
        p.pouchManager.fillFromBank(Items.MEDIUM_POUCH_5510)
        assertEquals(medium.capacity, medium.container.getAmount(Items.PURE_ESSENCE_7936))
        assertEquals(500 - medium.capacity, p.bank.getAmount(Items.PURE_ESSENCE_7936), "the bank gave just that")
        p.pouchManager.fillFromBank(Items.MEDIUM_POUCH_5510)
        assertEquals(500 - medium.capacity, p.bank.getAmount(Items.PURE_ESSENCE_7936), "a full pouch takes no more")
        assertEquals(500, p.bank.getAmount(Items.RUNE_ESSENCE_1436))
    }

    @Test
    fun a_decay_keeps_what_the_pouch_already_held() {
        val p = TestUtils.getMockPlayer("pouch-decay-keeps")
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.skills.setLevel(Skills.RUNECRAFTING, 99)
        val large = p.pouchManager.pouches[Items.LARGE_POUCH_5512]!!
        p.inventory.add(Item(Items.LARGE_POUCH_5512)); p.inventory.add(Item(Items.PURE_ESSENCE_7936, 4))
        p.pouchManager.addToPouch(Items.LARGE_POUCH_5512, 2, Items.PURE_ESSENCE_7936)

        large.charges = 1 // the next fill decays it
        p.pouchManager.addToPouch(Items.LARGE_POUCH_5512, 2, Items.PURE_ESSENCE_7936)
        assertEquals(4, large.container.getAmount(Items.PURE_ESSENCE_7936), "the two held before the decay are still in it")
        assertEquals(0, p.inventory.getAmount(Items.PURE_ESSENCE_7936))
        assertEquals(PouchManager.varpValue(4, large.capacity - 2, 9), getVarp(p, PouchManager.VARP + 2))
    }

    /** The ultra pouch's count goes beside the others', amount | capacity << 14: it holds past the others' 12 bits. */
    @Test
    fun the_ultra_pouch_sends_what_it_holds_too() {
        val p = TestUtils.getMockPlayer("pouch-ultra")
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.skills.setLevel(Skills.RUNECRAFTING, 99)
        p.inventory.add(Item(UltraPouch.ID)); p.inventory.add(Item(Items.PURE_ESSENCE_7936, 20))
        UltraPouch.fill(p)
        assertEquals(20 or (UltraPouch.CAPACITY shl 14), getVarp(p, PouchManager.VARP + 4), "after a fill")
        UltraPouch.empty(p)
        assertEquals(UltraPouch.CAPACITY shl 14, getVarp(p, PouchManager.VARP + 4), "after an empty")
    }
}

package tests

import TestUtils
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.summoning.FamiliarChat
import content.skill.summoning.Headgear
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Summoning gaps: enchanted headgear's scroll storage, familiar chat from the transcripts, the dead specials. */
class SummoningGapsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
        }
    }

    @Test fun anEnchantedHelmTakesCombatScrollsUpToItsCapacity() {
        val p = TestUtils.getMockPlayer("helm-charge")
        p.inventory.add(Item(Items.RUNE_FULL_HELM_E_12664), Item(Items.HOWL_SCROLL_12425, 100))
        Headgear.charge(p, p.inventory.get(p.inventory.getSlot(Item(Items.HOWL_SCROLL_12425))), p.inventory.get(p.inventory.getSlot(Item(Items.RUNE_FULL_HELM_E_12664))))
        Assertions.assertTrue(p.inventory.contains(Items.RUNE_FULL_HELM_CHARGED_12665, 1))
        Assertions.assertEquals(40, p.inventory.getAmount(Items.HOWL_SCROLL_12425), "a rune full helm holds 60")
        Assertions.assertEquals(60, Headgear.of(p)!!.count)
        Headgear.uncharge(p, Items.RUNE_FULL_HELM_CHARGED_12665, false)
        Assertions.assertTrue(p.inventory.contains(Items.RUNE_FULL_HELM_E_12664, 1))
        Assertions.assertEquals(100, p.inventory.getAmount(Items.HOWL_SCROLL_12425))
        Assertions.assertNull(Headgear.of(p))
    }

    @Test fun aHelmKeptElsewhereStaysCharged() {
        val p = TestUtils.getMockPlayer("helm-away")
        p.inventory.add(Item(Items.ARMADYL_HELMET_E_12670), Item(Items.HOWL_SCROLL_12425, 10))
        Headgear.charge(p, p.inventory.get(p.inventory.getSlot(Item(Items.HOWL_SCROLL_12425))), p.inventory.get(p.inventory.getSlot(Item(Items.ARMADYL_HELMET_E_12670))))
        Assertions.assertTrue(p.inventory.contains(Items.ARMADYL_HELMET_CHARGED_12671, 1))
        p.equipment.replace(Item(Items.RUNE_FULL_HELM_1163), 0)
        Headgear.uncharge(p, Items.ARMADYL_HELMET_CHARGED_12671, true)
        Assertions.assertEquals(Items.RUNE_FULL_HELM_1163, p.equipment.get(0)?.id)
        Assertions.assertEquals(10, Headgear.of(p)?.count)
        Assertions.assertEquals(0, p.inventory.getAmount(Items.HOWL_SCROLL_12425))
    }

    @Test fun onlyOneHelmChargedAndOnlyCombatScrolls() {
        val p = TestUtils.getMockPlayer("helm-one")
        p.inventory.add(Item(Items.ANTLERS_12204), Item(Items.LIZARD_SKULL_12207), Item(Items.HOWL_SCROLL_12425, 5), Item(Items.EGG_SPAWN_SCROLL_12428, 5))
        fun slot(id: Int) = p.inventory.get(p.inventory.getSlot(Item(id)))
        Headgear.charge(p, slot(Items.EGG_SPAWN_SCROLL_12428), slot(Items.ANTLERS_12204))
        Assertions.assertTrue(p.inventory.contains(Items.ANTLERS_12204, 1), "Egg Spawn is not a combat scroll")
        Headgear.charge(p, slot(Items.HOWL_SCROLL_12425), slot(Items.ANTLERS_12204))
        Assertions.assertTrue(p.inventory.contains(Items.ANTLERS_CHARGED_12206, 1), "antlers need no enchanting")
        p.inventory.add(Item(Items.HOWL_SCROLL_12425, 5))
        Headgear.charge(p, slot(Items.HOWL_SCROLL_12425), slot(Items.LIZARD_SKULL_12207))
        Assertions.assertTrue(p.inventory.contains(Items.LIZARD_SKULL_12207, 1), "a second helm stays uncharged while the first is owned")
    }

    @Test fun aPlainHelmNeedsPikkupstixFirst() {
        val p = TestUtils.getMockPlayer("helm-plain")
        p.inventory.add(Item(Items.RUNE_FULL_HELM_1163), Item(Items.HOWL_SCROLL_12425, 5))
        Headgear.charge(p, p.inventory.get(p.inventory.getSlot(Item(Items.HOWL_SCROLL_12425))), p.inventory.get(p.inventory.getSlot(Item(Items.RUNE_FULL_HELM_1163))))
        Assertions.assertEquals(5, p.inventory.getAmount(Items.HOWL_SCROLL_12425))
        Assertions.assertTrue(Items.DEADLY_CLAW_SCROLL_12831 in Headgear.SCROLLS && Items.HEALING_AURA_SCROLL_12434 !in Headgear.SCROLLS)
    }

    @Test fun anyScrollOnAnyHelmSaysWhyNotInsteadOfNothingInteresting() { // Winter storage scrolls on a plain Armadyl helmet
        Headgear.Listeners().defineListeners() // tests load no listeners
        val p = TestUtils.getMockPlayer("helm-why")
        p.inventory.add(Item(Items.ARMADYL_HELMET_11718), Item(Items.ARMADYL_HELMET_E_12670), Item(Items.WINTER_STORAGE_SCROLL_12435, 50))
        val scroll = p.inventory.get(p.inventory.getSlot(Item(Items.WINTER_STORAGE_SCROLL_12435)))
        for (helm in listOf(Items.ARMADYL_HELMET_11718, Items.ARMADYL_HELMET_E_12670))
            Assertions.assertTrue(core.game.interaction.InteractionListeners.run(scroll, p.inventory.get(p.inventory.getSlot(Item(helm))), core.game.interaction.IntType.ITEM, p), "a handler for the scroll on $helm")
        Assertions.assertEquals(50, p.inventory.getAmount(Items.WINTER_STORAGE_SCROLL_12435), "a non-combat scroll is never stored")
    }

    @Test fun everyFamiliarHasItsTranscriptChat() {
        for (name in listOf("spirit wolf", "giant ent", "karamthulhu overlord", "vampire bat", "pack yak", "talon beast", "honey badger"))
            Assertions.assertTrue(FamiliarChat.ENTRIES[name]?.conv?.isNotEmpty() == true, name)
        val known = setOf("inv", "have", "equip", "notEquip", "weapon", "weaponAny", "run0", "hurt", "area", "notArea", "dark", "bob", "bobCount", "quest", "attr")
        for ((name, e) in FamiliarChat.ENTRIES) for (c in e.conv) for (cond in c.conds)
            Assertions.assertTrue(cond["t"] in known, "$name: ${cond["t"]}")
    }

    @Test fun conditionsReadTheBackpack() {
        val p = TestUtils.getMockPlayer("chat-cond")
        val bones = mapOf("t" to "inv", "ids" to listOf(Items.BONES_526.toLong()))
        Assertions.assertFalse(FamiliarChat.holds(p, null, bones))
        p.inventory.add(Item(Items.BONES_526))
        Assertions.assertTrue(FamiliarChat.holds(p, null, bones))
        val wolf = FamiliarChat.ENTRIES["spirit wolf"]!!
        Assertions.assertEquals(11, wolf.lowLevel, "below 11 Summoning the wolf's words come untranslated")
        p.skills.setStaticLevel(Skills.SUMMONING, 1)
        Assertions.assertTrue(wolf.low!!.isNotEmpty())
    }

    @Test fun theStubPengatriceIsGone() {
        Assertions.assertThrows(ClassNotFoundException::class.java) { Class.forName("content.skill.summoning.SpiritPengatriceNPC") }
    }
}

package content

import TestUtils
import content.activity.penguinhns.LarryHandler
import content.item.TeleportCrystalPlugin
import content.minigame.barbassault.BARewards
import content.minigame.barbassault.BarbAssault
import content.minigame.mta.MTAShop
import content.minigame.mta.TelekineticGrabSpell
import content.minigame.pyramidplunder.RechargeSceptre
import content.minigame.stealingcreation.StealingCreationListeners
import content.quest.hauntedmine.AbandonedMineL5Zone
import content.skill.cooking.WineFermentingPulse
import content.skill.crafting.SnelmCraftPlugin
import content.skill.magic.Lunar
import content.skill.magic.Modern
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** What is paid for once is had once, and what is paid for is had: a spell's runes, a tablet, points spent on a prize. */
class RewardCostTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            content.skill.magic.LunarListeners().defineListeners(); content.skill.magic.ModernListeners().defineListeners(); content.skill.magic.SpellTablets().defineListeners()
        }
    }

    @Test
    fun runes_for_one_pie_bake_one_pie() {
        TestUtils.getMockPlayer("bake-pie-runes").use { p ->
            for (s in intArrayOf(Skills.MAGIC, Skills.COOKING)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            p.inventory.add(Item(Items.ASTRAL_RUNE_9075), Item(Items.FIRE_RUNE_554, 5), Item(Items.WATER_RUNE_555, 4))
            repeat(5) { p.inventory.add(Item(Items.UNCOOKED_BERRY_PIE_2321)) }
            SpellListeners.run(Lunar.BAKE_PIE, SpellListener.NONE, "lunar", p)
            TestUtils.advanceTicks(80, false)
            assertEquals(1, p.inventory.getAmount(Items.REDBERRY_PIE_2325))
            assertEquals(4, p.inventory.getAmount(Items.UNCOOKED_BERRY_PIE_2321))
        }
    }

    @Test
    fun a_broken_tablet_is_its_own_spell_and_no_other() {
        TestUtils.getMockPlayer("tablet-spell").use { p ->
            p.inventory.add(Item(Items.BONES_TO_BANANAS_8014), Item(Items.RUNE_PLATEBODY_1127))
            p.setAttribute("magic-delay", GameWorld.ticks + 3)
            InteractionListeners.run(Items.BONES_TO_BANANAS_8014, IntType.ITEM, "break", p, p.inventory.get(0))
            p.removeAttribute("magic-delay")
            SpellListeners.run(Modern.HIGH_ALCHEMY, SpellListener.ITEM, "modern", p, p.inventory.get(1))
            assertEquals(1, p.inventory.getAmount(Items.RUNE_PLATEBODY_1127))
            assertEquals(0, p.inventory.getAmount(Items.COINS_995))
        }
    }

    @Test
    fun water_puts_out_a_worn_mining_helmet_where_it_is() {
        TestUtils.getMockPlayer("worn-lamp").use { p ->
            p.equipment.replace(Item(Items.MINING_HELMET_5013), 0)
            p.inventory.add(Item(Items.LIT_CANDLE_33))
            AbandonedMineL5Zone().swapLitLightSources(p)
            assertEquals(Items.MINING_HELMET_5014, p.equipment.get(0)?.id)
            assertEquals(0, intArrayOf(Items.MINING_HELMET_5013, Items.MINING_HELMET_5014).sumOf { p.inventory.getAmount(it) })
            assertEquals(1, p.inventory.getAmount(Items.CANDLE_36))
            assertEquals(0, p.inventory.getAmount(Items.LIT_CANDLE_33))
        }
    }

    /** Everything in [p]'s pack, by id. */
    private fun pack(p: Player) = p.inventory.toArray().filterNotNull().groupBy { it.id }.mapValues { (_, i) -> i.sumOf { it.amount } }
    private fun lying(p: Player) = GroundItemManager.getItems().filter { it.droppedBy(p) }

    /** Clicks through [p]'s dialogue: 0 a page, else that option. */
    private fun answer(p: Player, vararg options: Int) = options.forEach { p.dialogueInterpreter.handle(0, it + 1) }

    @Test
    fun a_sceptre_is_recharged_for_its_own_artefacts() {
        RechargeSceptre().newInstance(null)
        TestUtils.getMockPlayer("sceptre-a").use { a -> TestUtils.getMockPlayer("sceptre-b").use { b ->
            a.inventory.add(Item(Items.PHARAOHS_SCEPTRE_9046)); repeat(6) { a.inventory.add(Item(Items.GOLD_SEAL_9040)) }
            b.inventory.add(Item(Items.PHARAOHS_SCEPTRE_9050))
            for (p in listOf(a, b)) p.dialogueInterpreter.open(999876, p.inventory.get(0))
            answer(a, 0, 1, 3)
            assertEquals(mapOf(Items.PHARAOHS_SCEPTRE_9044 to 1), pack(a))
            answer(b, 0, 1, 3)
            assertEquals(mapOf(Items.PHARAOHS_SCEPTRE_9050 to 1), pack(b))
        } }
    }

    @Test
    fun a_snelm_takes_its_shell() {
        TestUtils.getMockPlayer("snelm-shell").use { p ->
            val (shell, snelm) = SnelmCraftPlugin.DATA[0]
            p.inventory.add(Item(shell))
            val craft = SnelmCraftPlugin.SnelmCraftPulse(p, p.inventory.get(0), SnelmCraftPlugin.DATA[0])
            p.inventory.replace(Item(Items.BUCKET_1925), 0); p.inventory.replace(Item(shell), 5) // moved aside meanwhile
            craft.reward()
            assertEquals(mapOf(shell to 1, Items.BUCKET_1925 to 1), pack(p))
            SnelmCraftPlugin.SnelmCraftPulse(p, p.inventory.get(5), SnelmCraftPlugin.DATA[0]).reward()
            assertEquals(mapOf(snelm to 1, Items.BUCKET_1925 to 1), pack(p))
        }
    }

    @Test
    fun a_jug_ferments_alone_in_the_bank() {
        TestUtils.getMockPlayer("wine-banked").use { p ->
            p.bank.add(Item(Items.UNFERMENTED_WINE_1995, 5))
            WineFermentingPulse(1, p).let { wine -> repeat(20) { if (p.bank.getAmount(Items.UNFERMENTED_WINE_1995) == 5) wine.pulse() } }
            assertEquals(4, p.bank.getAmount(Items.UNFERMENTED_WINE_1995))
            assertEquals(1, p.bank.getAmount(Items.JUG_OF_WINE_1993) + p.bank.getAmount(Items.JUG_OF_BAD_WINE_1991))
        }
    }

    @Test
    fun larrys_coins_are_had_with_a_full_pack_too() {
        LarryHandler().init()
        TestUtils.getMockPlayer("penguin-pay").use { p ->
            repeat(28) { p.inventory.add(Item(Items.BUCKET_1925)) }
            p.setAttribute("phns:points", 10)
            p.dialogueInterpreter.open(5424)
            answer(p, 3, 0, 0, 1)
            assertEquals(0, p.getAttribute("phns:points", 0))
            assertEquals(listOf(Items.COINS_995 to 65_000), lying(p).map { it.id to it.amount })
        }
    }

    @Test
    fun a_crystal_is_spent_by_a_teleport_alone() {
        TeleportCrystalPlugin().newInstance(null)
        TestUtils.getMockPlayer("elf-crystal").use { p ->
            p.inventory.add(Item(Items.TELEPORT_CRYSTAL_4_6099))
            fun use() { p.dialogueInterpreter.open(TeleportCrystalPlugin.TeleportCrystalDialogue.ID, 1, p.inventory.getId(0)); repeat(2) { if (p.dialogueInterpreter.dialogue != null) answer(p, 1) } }
            p.locks.lockTeleport(100)
            use()
            assertEquals(mapOf(Items.TELEPORT_CRYSTAL_4_6099 to 1), pack(p))
            p.locks.unlockTeleport()
            use()
            assertEquals(mapOf(Items.TELEPORT_CRYSTAL_3_6100 to 1), pack(p))
        }
    }

    @Test
    fun a_grab_takes_what_it_was_cast_at_and_only_with_room() {
        TestUtils.getMockPlayer("grab-own", IronmanMode.STANDARD).use { p -> TestUtils.getMockPlayer("grab-other").use { other ->
            val at = p.location.transform(2, 0, 0)
            fun grab(item: GroundItem) = TelekineticGrabSpell().getGrabPulse(p, item)
            val own = GroundItemManager.create(Item(Items.COINS_995), at, p)
            val landing = grab(own)
            GroundItemManager.destroy(own)
            val others = GroundItemManager.create(Item(Items.COINS_995, 1_000_000), at, other).also { it.forceVisible = true }
            landing.pulse()
            assertEquals(emptyMap<Int, Int>(), pack(p)); assertTrue(others in lying(other))
            repeat(28) { p.inventory.add(Item(Items.BUCKET_1925)) }
            val axe = GroundItemManager.create(Item(Items.RUNE_AXE_1359), at, p)
            grab(axe).pulse()
            assertTrue(axe in lying(p))
            p.inventory.replace(null, 0)
            grab(axe).pulse()
            assertEquals(1, p.inventory.getAmount(Items.RUNE_AXE_1359)); assertTrue(axe !in lying(p))
            GroundItemManager.destroy(others)
        } }
    }

    @Test
    fun a_gambles_prize_is_had_with_its_points_spent() {
        TestUtils.getMockPlayer("ba-gamble").use { p ->
            BarbAssault.setPoints(p, BarbAssault.Role.ATTACKER, 200)
            BARewards.buy(p, 13)
            p.dialogueInterpreter.actions.removeLast().handle(p, 2)
            assertEquals(0, BarbAssault.points(p, BarbAssault.Role.ATTACKER))
            assertTrue(p.inventory.itemCount() + lying(p).size > 0)
        }
    }

    @Test
    fun a_wand_bought_is_had() {
        TestUtils.getMockPlayer("mta-wand").use { p ->
            p.inventory.add(Item(Items.MASTER_WAND_6914)) // it stands for the wand the next is made from
            for (i in 0..3) p.savedData.activityData.incrementPizazz(i, 1_000)
            MTAShop().buy(p, Item(Items.APPRENTICE_WAND_6910, 100), 1)
            assertEquals(940, p.savedData.activityData.getPizazzPoints(0))
            assertEquals(mapOf(Items.MASTER_WAND_6914 to 1, Items.APPRENTICE_WAND_6910 to 1), pack(p))
        }
    }

    @Test
    fun a_worn_clay_tool_goes_back_to_its_first_form_itself() {
        StealingCreationListeners().defineListeners()
        TestUtils.getMockPlayer("clay-tool").use { p ->
            p.equipment.replace(Item(Items.SACRED_CLAY_PICKAXE_14107), 3)
            p.inventory.replace(Item(Items.RUNE_AXE_1359), 3)
            InteractionListeners.run(Items.SACRED_CLAY_PICKAXE_14107, IntType.ITEM, "operate", p, p.equipment.get(3))
            assertEquals(mapOf(Items.RUNE_AXE_1359 to 1, Items.PROTO_TOOL_14106 to 1), pack(p))
            assertEquals(null, p.equipment.get(3))
        }
    }
}

package tests

import TestUtils
import content.area.miscellania.FlowerGirlDialogue
import content.data.Quests
import core.api.setQuestStage
import core.game.bots.CombatBotAssembler
import core.game.node.entity.npc.NPC
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Fixes from the content board's bug items that no other test holds. */
class BoardBugsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theFlowerGirlTalksToAnyoneAndCallsTheRegentHighness() {
        // x-flower-girl-crash: talking to her threw while Throne of Miscellania was unbuilt
        TestUtils.getMockPlayer("flowergirl").use { p ->
            Assertions.assertTrue(FlowerGirlDialogue(p).open(NPC(NPCs.FLOWER_GIRL_1378)))
            setQuestStage(p, Quests.THRONE_OF_MISCELLANIA, 100)
            Assertions.assertTrue(FlowerGirlDialogue(p).open(NPC(NPCs.FLOWER_GIRL_1378)))
        }
    }

    @Test fun botsWearTheWearableDragonChainbody() {
        // x-dragon-chainbody-wrong-id: 2513 is the value-6 copy that nothing drops
        val tops = CombatBotAssembler().MELEE_TOP
        Assertions.assertTrue(3140 in tops)
        Assertions.assertFalse(2513 in tops)
    }

    @Test fun everyPenguinPairHidesItsOwnTwoPointPenguin() {
        // m-penguin-hide-and-seek: the Ape Atoll, Dragontooth and Neitiznot stand-ins are gone now their places are reachable
        val one = content.activity.penguinhns.Penguin.onePointPenguins
        val two = content.activity.penguinhns.Penguin.twoPointPenguins
        for (offset in 0 until 32) {
            val spawned = content.activity.penguinhns.PenguinSpawner().spawnPenguins(offset)
            for (i in spawned.indices step 2) Assertions.assertEquals(one.indexOfFirst { it.ordinal == spawned[i] }, two.indexOfFirst { it.ordinal == spawned[i + 1] })
        }
    }

    @Test fun mogresAreASlayerTaskOnlyAfterSkippy() {
        // mq-skippy-and-the-mogres: the miniquest before mogre tasks
        TestUtils.getMockPlayer("skippymogres").use { p ->
            Assertions.assertFalse(content.area.mudskipperpoint.MogreCamp.mayAssignMogres(p))
            core.api.setVarbit(p, org.rs09.consts.Vars.VARBIT_MINI_QUEST_MOGRE, content.area.mudskipperpoint.SkippyBucketDialogue.DONE_QUEST)
            Assertions.assertTrue(content.area.mudskipperpoint.MogreCamp.mayAssignMogres(p))
        }
    }
    @Test fun aStaffsStylesKeepTheSpellbookVarbit() {
        // a staff's styles set varp 439, whose low two bits are 530's spellbook (varbit 357): defensive set them to 3, a
        // book the magic tab's layout script (2059) has no struct for ("Clientscript error"), and the others to 0, the
        // standard book's layout over the Lunar or Ancient spells
        TestUtils.getMockPlayer("staffbook").use { p ->
            p.spellBookManager.setSpellBook(core.game.node.entity.player.link.SpellBookManager.SpellBook.LUNAR)
            p.spellBookManager.update(p)
            p.equipment.replace(core.game.node.item.Item(org.rs09.consts.Items.STAFF_OF_AIR_1381), 3)
            val weapon = p.getExtension<core.game.node.entity.combat.equipment.WeaponInterface>(core.game.node.entity.combat.equipment.WeaponInterface::class.java)
            weapon.updateInterface()
            for (button in 1..4) {
                weapon.setAttackStyle(button)
                Assertions.assertEquals(2, core.api.getVarbit(p, 357), "button $button")
            }
        }
    }
}

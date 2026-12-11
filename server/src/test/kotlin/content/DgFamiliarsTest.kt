package content

import TestUtils
import content.data.Quests
import content.minigame.dungeoneering.DaemonheimTasks
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.DgBurden
import content.minigame.dungeoneering.DgFamiliar
import content.minigame.dungeoneering.DgFamiliars
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonMonster
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Summoning
import content.minigame.dungeoneering.Summoning.Family
import content.skill.summoning.FamiliarSpecial
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Daemonheim's familiars: summoning, the families' passives and specials, the obelisk's scrolls, Gorajo Fandango. */
class DgFamiliarsTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private val made = ArrayList<Player>()

    private fun summoner(name: String, level: Int = 99, wolfWhistle: Boolean = true) = TestUtils.getMockPlayer("dgf-$name", rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = Location.create(3445, 3730, 0)
        it.inventory.clear(); it.equipment.clear()
        it.skills.setStaticLevel(Skills.SUMMONING, level); it.skills.setLevel(Skills.SUMMONING, level)
        it.skills.setStaticLevel(Skills.HITPOINTS, 99); it.skills.setLevel(Skills.HITPOINTS, 99)
        if (wolfWhistle) it.questRepository.setStageNonmonotonic(it.questRepository.getQuest(Quests.WOLF_WHISTLE), 100)
    }

    private fun floor(p: Player): Dungeon =
        Dungeon(DungeonSettings(1, 5, DungeonSize.SMALL, 1), listOf(p)).also { it.start(); TestUtils.advanceTicks(2, false) }

    private fun pouch(f: Family, t: Int) = Item(Dg.obj(f.pouch(t)))

    private fun summon(p: Player, f: Family, t: Int) {
        p.inventory.add(pouch(f, t))
        DgFamiliars.summon(p, pouch(f, t))
        TestUtils.advanceTicks(1, false)
    }

    @AfterEach fun after() {
        made.forEach { p -> Dungeon.of(p)?.leave(p, false) }
        made.forEach { (it as AutoCloseable).close() }
    }

    @Test fun a_pouch_summons_its_familiar_for_a_point_a_tier_and_goes_when_its_owner_leaves() {
        val p = summoner("summon")
        val d = floor(p)
        p.inventory.clear()
        val before = p.skills.getExperience(Skills.SUMMONING)
        summon(p, Family.BLOODRAGER, 2) // a naive bloodrager: level 21, three points
        val f = p.familiarManager.familiar
        assertTrue(f is DgFamiliar)
        assertEquals(Dg.npc(11110), f.originalId)
        assertTrue(f.isActive && !f.isInvisible)
        assertEquals(96, p.skills.getLevel(Skills.SUMMONING))
        val gained = p.skills.getExperience(Skills.SUMMONING) - before
        core.api.rewardXP(p, Skills.SUMMONING, 1.5) // 0.5 and 0.5 a tier, at this world's rate
        assertEquals(gained, p.skills.getExperience(Skills.SUMMONING) - before - gained, 0.01)
        d.leave(p, false)
        assertNull(p.familiarManager.familiar)
    }

    @Test fun summoning_needs_wolf_whistle_the_level_and_the_points() {
        val none = summoner("nowhistle", wolfWhistle = false)
        floor(none)
        summon(none, Family.BLOODRAGER, 0)
        assertFalse(none.familiarManager.hasFamiliar())

        val low = summoner("low", level = 20)
        floor(low)
        summon(low, Family.BLOODRAGER, 2) // needs 21
        assertFalse(low.familiarManager.hasFamiliar())
        low.skills.setLevel(Skills.SUMMONING, 0)
        summon(low, Family.BLOODRAGER, 0)
        assertFalse(low.familiarManager.hasFamiliar())
    }

    @Test fun a_worldbearer_carries_twelve_and_two_a_tier_and_takes_what_the_dungeon_gives() {
        val p = summoner("bob")
        floor(p)
        summon(p, Family.WORLDBEARER, 2)
        val bob = p.familiarManager.familiar as DgBurden
        assertEquals(16, bob.container.capacity())
        assertTrue(bob.isAllowed(p, Item(Dg.obj(17630)))) // novite ore, untradeable
        assertFalse(bob.isAllowed(p, Item(Dungeon.RING_OF_KINSHIP)))
    }

    @Test fun a_combat_familiar_adds_its_tier_to_its_styles_defence_bonus() {
        val p = summoner("defence")
        floor(p)
        summon(p, Family.DEATHSLINGER, 4)
        assertEquals(5, DgFamiliars.defenceBonus(p, CombatStyle.RANGE))
        assertEquals(0, DgFamiliars.defenceBonus(p, CombatStyle.MELEE))
    }

    @Test fun a_skinweaver_feeds_better_and_its_scroll_heals() {
        val p = summoner("heal")
        floor(p)
        summon(p, Family.SKINWEAVER, 4)
        assertEquals(2, DgFamiliars.foodBonus(p))
        val f = p.familiarManager.familiar
        p.skills.lifepoints = 1
        f.executeSpecialMove(FamiliarSpecial(p))
        assertEquals(1, p.skills.lifepoints) // no scroll
        p.inventory.add(Item(DgFamiliars.scroll(Family.SKINWEAVER, 4), 2))
        f.executeSpecialMove(FamiliarSpecial(p))
        assertEquals(21, p.skills.lifepoints)
        assertEquals(1, p.inventory.getAmount(DgFamiliars.scroll(Family.SKINWEAVER, 4)))
    }

    @Test fun the_obelisk_makes_a_pouch_into_ten_scrolls() {
        val p = summoner("scrolls")
        floor(p)
        p.inventory.clear()
        p.inventory.add(pouch(Family.SKINWEAVER, 0))
        assertTrue(Summoning.scrolls(p).single().once(p))
        assertEquals(10, p.inventory.getAmount(DgFamiliars.scroll(Family.SKINWEAVER, 0)))
        assertEquals(0, p.inventory.getAmount(pouch(Family.SKINWEAVER, 0).id))
    }

    @Test fun gorajo_fandango_counts_a_familiars_own_hit_on_the_boss() {
        val p = summoner("gorajo")
        val d = floor(p)
        summon(p, Family.BLOODRAGER, 0)
        val f = p.familiarManager.familiar
        val monster = DungeonMonster(Dg.npc(11106), d.home, d, -1, boss = false)
        val boss = DungeonMonster(Dg.npc(11106), d.home, d, -1, boss = true)
        DgFamiliars.hit(monster, BattleState(f, monster).also { it.estimatedHit = 3 })
        DgFamiliars.hit(boss, BattleState(f, boss).also { it.estimatedHit = 0 })
        assertFalse(DaemonheimTasks.Task.GORAJO_FANDANGO in DaemonheimTasks.done(p))
        DgFamiliars.hit(boss, BattleState(f, boss).also { it.estimatedHit = 3 })
        assertTrue(DaemonheimTasks.Task.GORAJO_FANDANGO in DaemonheimTasks.done(p))
    }
}

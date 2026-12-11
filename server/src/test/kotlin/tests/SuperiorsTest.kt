package tests

import TestUtils
import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import core.game.event.NPCKillEvent
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import content.skill.slayer.Capability
import content.skill.slayer.SlayerRewards
import content.skill.slayer.Superiors
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Bigger and badder: superior slayer monsters (content.skill.slayer.Superiors). */
class SuperiorsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val player = TestUtils.getMockPlayer("superiors")
    private val slayer get() = SlayerManager.getInstance(player)

    private fun withPreset(name: String, block: () -> Unit) =
        try { platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"$name\"")); block() }
        finally { platform.scaling.Preset.apply(core.game.system.config.ServerConfigParser.tomlData!!) }

    @BeforeEach fun onAbyssalDemonTask() {
        player.setAttribute("slayer-manager", SlayerManager(player))
        player.skills.setStaticLevel(Skills.SLAYER, 99)
        player.skills.setLevel(Skills.SLAYER, 99)
        SlayerRewards.of(player).unlocks.add(Capability.BIGGER_AND_BADDER.name)
        slayer.master = Master.DURADEL
        // Slayer points are halved until Smoking Kills (content.skill.slayer.PointsRate)
        player.questRepository.setStageNonmonotonic(player.questRepository.getQuest(content.data.Quests.SMOKING_KILLS), 100)
        slayer.task = Tasks.ABYSSAL_DEMONS
        slayer.amount = 10
    }

    @Test fun aForcedRollSpawnsTheTasksSuperiorOwnedByThePlayer() {
        val demon = NPC.create(1615, Location(3100, 3500, 0)).also { it.isRespawn = false; it.init() }
        val superior = Superiors.roll(player, demon, oneIn = 1)
        Assertions.assertNotNull(superior, "spawned")
        Assertions.assertEquals(8608, superior!!.id, "the greater abyssal demon")
        Assertions.assertEquals(player.location, superior.location, "on the killer's tile")
        Assertions.assertEquals(player, Superiors.owner(superior))
        Assertions.assertEquals(400, superior.skills.maximumLifepoints)
        TestUtils.getMockPlayer("superiors-other").use { other ->
            Assertions.assertFalse(superior.isAttackable(other, CombatStyle.MELEE, false), "another player can't fight it yet")
        }
        Assertions.assertNull(Superiors.roll(player, superior, oneIn = 1), "a superior brings no superior")
        superior.clear()
        demon.clear()
    }

    /** superior_per_task (Express): until a task's superior has come, a kill's odds are one in the kills left, so the
     *  last kill brings it at the latest; once it has come, 2009's 1 in 200 again; a new task starts over. */
    @Test fun aTaskBringsItsSuperiorByItsLastKillOnExpress() {
        withPreset("express") {
            slayer.amount = 7
            Assertions.assertEquals(7, Superiors.chance(player))
            slayer.amount = 1
            Assertions.assertEquals(1, Superiors.chance(player), "the last kill: certain")
            slayer.amount = 500
            Assertions.assertEquals(Superiors.SPAWN_CHANCE, Superiors.chance(player), "never longer odds than 1 in 200")
            slayer.amount = 3
            val demon = NPC.create(1615, Location(3100, 3500, 0)).also { it.isRespawn = false; it.init() }
            var superior: NPC? = null
            repeat(3) { if (superior == null) superior = Superiors.roll(player, demon) ; slayer.amount-- }
            Assertions.assertNotNull(superior, "three kills left: it came")
            Assertions.assertEquals(Superiors.SPAWN_CHANCE, Superiors.chance(player), "seen: 1 in 200 for the rest of the task")
            content.skill.slayer.SlayerUtils.assign(player, Master.DURADEL.tasks.first { it.task == Tasks.ABYSSAL_DEMONS }, Master.DURADEL)
            slayer.amount = 5
            Assertions.assertEquals(5, Superiors.chance(player), "a new task brings one again")
            superior?.clear(); demon.clear()
        }
        withPreset("authentic") {
            player.removeAttribute(Superiors.SEEN)
            slayer.amount = 1
            Assertions.assertEquals(Superiors.SPAWN_CHANCE, Superiors.chance(player), "2009's odds off Express")
        }
    }

    @Test fun aSuperiorKillGivesItsXpAndOneTaskKill() {
        val agility = player.skills.getExperience(Skills.AGILITY)
        player.skills.addExperience(Skills.AGILITY, 100.0)
        val rate = (player.skills.getExperience(Skills.AGILITY) - agility) / 100 // the world's and player's XP rate
        val superior = Superiors.spawn(player, Superiors.forId(8608)!!)
        val xp = player.skills.getExperience(Skills.SLAYER)
        slayer.process(player, NPCKillEvent(superior))
        Assertions.assertEquals(4_000.0 * rate, player.skills.getExperience(Skills.SLAYER) - xp, 0.01, "400 hitpoints x 10")
        Assertions.assertEquals(9, slayer.amount, "one task kill")
        superior.clear()
    }

    @Test fun aSuperiorKillPaysATasksWorthOfPoints() {
        val task = (Master.DURADEL.taskPoints[0] * Superiors.POINTS_IN_TASKS * maxOf(1.0, platform.scaling.Scaling.slayerPoints)).toInt()
        Assertions.assertEquals(task, Superiors.points(player), "Duradel's base task points, scaled by the preset")
        val superior = Superiors.spawn(player, Superiors.forId(8608)!!)
        val before = slayer.flags.getPoints()
        slayer.process(player, NPCKillEvent(superior))
        Assertions.assertEquals(task, slayer.flags.getPoints() - before)
        Assertions.assertEquals(9, slayer.amount, "the task goes on: these are the superior's points")
        superior.clear()
    }
}

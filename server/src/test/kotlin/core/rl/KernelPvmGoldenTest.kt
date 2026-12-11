package core.rl

import core.game.system.config.ServerConfigParser
import core.rl.KernelGoldenTest.LairPhase
import core.rl.KernelGoldenTest.LairPlan
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Test

/**
 * The boss_pvm lairs' golden files (server/src/test/kernel-golden/<lair>.txt and <lair>_data.txt: KernelGoldenTest.lairGolden), in a
 * JVM of their own: a lair's play-area copies and logins made beside the Jad and scripted duel files moved where those land.
 */
class KernelPvmGoldenTest {
    companion object {
        init { KernelGoldenTest } // its setup: ReplayTest's accounts and listeners, the specials, the equip handler
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
    }

    private val k = KernelGoldenTest()

    /** The lairs' NPC handlers and the zones their fights need, once. */
    private fun lairs() {
        content.area.desert.KalphiteQueenNPC().newInstance(null)
        content.area.waterbirth.DagannothKingNPC().newInstance(null); content.area.waterbirth.SpinolypNPC().newInstance(null)
        content.skill.magic.WaterSpell().newInstance(null) // Prime's water wave and the Spinolyps' water bolt (NPC.init reads the spell book)
        content.area.wilderness.DarkEnergyCoreNPC().newInstance(null)
        core.plugin.ClassScanner.loadContentInterface(content.area.wilderness.CorporealBeastNPC())
        content.area.wilderness.KingBlackDragonNPC().newInstance(null)
        content.area.falador.GiantMoleNPC().newInstance(null)
        content.area.wilderness.ChaosElementalNPC().newInstance(null)
        core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.PoisonImmunity()) // a super antipoison's cure (the class scan registers it)
        core.game.world.map.zone.ZoneBuilder.configure(core.game.world.map.zone.impl.MultiwayCombatZone.getInstance())
    }

    private fun lairTest(area: String, body: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        lairs()
        platform.rl.Lean.forced = true; platform.rl.PlayArea.forced = listOf(area)
        try { body() } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** The Kalphite Queen (boss_kq): both forms (two players start her at 15%: her rise and second form in reach), her
     *  guardians first, moves, no prayer or food, protect from melee or magic. */
    @Test fun theKalphiteQueensTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.KQ.area) {
        k.lairGolden("kq", platform.rl.Boss.KQ.task, 20261201L, listOf(
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1)), LairPlan(0.1, 3, listOf(1)), LairPlan(0.3, 1, listOf(1)), LairPlan(1.0, 1, listOf(1)),
                LairPlan(0.0, 3, listOf(2, 3, 4, 5, 1)), LairPlan(0.2, 1, listOf(1), moves = true), LairPlan(0.0, 1, listOf(1), bare = true)), null, 600),
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1)), LairPlan(0.1, 3, listOf(1))), mapOf("boss_hp" to 0.15), 400)))
    }

    /** The Dagannoth Kings (boss_dks): Prime, Supreme, Rex in turn or Rex first, the Spinolyps, moves, no prayer or food; two
     *  players start Prime at 10%. */
    @Test fun theDagannothKingsTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.DKS.area) {
        k.lairGolden("dks", platform.rl.Boss.DKS.task, 20261202L, listOf(
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1, 2, 3)), LairPlan(0.1, 1, listOf(1, 2, 3)), LairPlan(0.3, 2, listOf(2, 1, 3)), LairPlan(1.0, 1, listOf(1, 2, 3)),
                LairPlan(0.0, 3, listOf(3, 1, 2)), LairPlan(0.2, 1, listOf(1, 2, 3, 4, 5), moves = true), LairPlan(0.0, 1, listOf(1, 2, 3), bare = true)), null, 600),
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1, 2, 3)), LairPlan(0.1, 3, listOf(3, 1, 2))), mapOf("boss_hp" to 0.1), 400)))
    }

    /** The Corporeal Beast (boss_corp): the spear and the godsword's special, his core (one player kills it first), moves, no
     *  prayer or food; two players start him at 5% (below half: a core roll every swing; the kill in reach). */
    @Test fun theCorporealBeastsTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.CORP.area) {
        k.lairGolden("corp", platform.rl.Boss.CORP.task, 20261203L, listOf(
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1)), LairPlan(0.1, 1, listOf(1)), LairPlan(0.3, 3, listOf(1)), LairPlan(1.0, 1, listOf(1)),
                LairPlan(0.0, 1, listOf(2, 1)), LairPlan(0.2, 1, listOf(1), moves = true), LairPlan(0.0, 1, listOf(1), bare = true)), null, 600),
            LairPhase(listOf(LairPlan(0.0, 1, listOf(2, 1)), LairPlan(0.1, 3, listOf(1))), mapOf("boss_hp" to 0.05), 400)))
    }

    /** The King Black Dragon (boss_kbd): protect from melee or magic, moves, no prayer or food; two players start him at
     *  15% (the kill in reach). */
    @Test fun theKingBlackDragonsTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.KBD.area) {
        k.lairGolden("kbd", platform.rl.Boss.KBD.task, 20261211L, listOf(
            LairPhase(listOf(LairPlan(0.0, 3, listOf(1)), LairPlan(0.1, 1, listOf(1)), LairPlan(0.3, 3, listOf(1)), LairPlan(1.0, 1, listOf(1)),
                LairPlan(0.0, 1, listOf(1)), LairPlan(0.2, 3, listOf(1), moves = true), LairPlan(0.0, 1, listOf(1), bare = true)), null, 700),
            LairPhase(listOf(LairPlan(0.0, 3, listOf(1)), LairPlan(0.1, 1, listOf(1))), mapOf("boss_hp" to 0.15), 300)), dbg = { n ->
                // the handler's style and breath (its last swing's), and its victim's freeze and immunity left
                val h = n.getSwingHandler(false)
                fun f(name: String) = runCatching { h.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(h) }.getOrNull()
                val v = n.properties.combatPulse.getVictim(); val t = core.game.world.GameWorld.ticks
                "st${f("style")} ft${f("fireType")} fz${v?.timers?.getTimer("frozen")?.let { it.nextExecution - t } ?: "-"} im${v?.timers?.getTimer("frozen:immunity")?.let { it.nextExecution - t } ?: "-"}" })
    }

    /** The Giant Mole (boss_mole): protect from melee, moves, no prayer or food; two players start her at 45% (below half:
     *  she digs). */
    @Test fun theGiantMolesTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.MOLE.area) {
        k.lairGolden("mole", platform.rl.Boss.MOLE.task, 20261212L, listOf(
            LairPhase(listOf(LairPlan(0.0, 3, listOf(1)), LairPlan(0.1, 3, listOf(1)), LairPlan(0.3, 3, listOf(1)), LairPlan(1.0, 3, listOf(1)),
                LairPlan(0.2, 3, listOf(1), moves = true), LairPlan(0.0, 3, listOf(1), bare = true)), null, 700),
            LairPhase(listOf(LairPlan(0.0, 3, listOf(1)), LairPlan(0.1, 3, listOf(1), moves = true)), mapOf("boss_hp" to 0.45), 400)),
            ground = intArrayOf(-16, 80, -16, 144))
    }

    /** The Chaos Elemental (boss_chaos): protect from magic, moves, no prayer or food; two players start it at 15%. */
    @Test fun theChaosElementalsTicksAreTheGoldenFiles() = lairTest(platform.rl.Boss.CHAOS.area) {
        k.lairGolden("chaos", platform.rl.Boss.CHAOS.task, 20261213L, listOf(
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1)), LairPlan(0.1, 1, listOf(1)), LairPlan(0.3, 1, listOf(1)), LairPlan(1.0, 1, listOf(1)),
                LairPlan(0.0, 3, listOf(1)), LairPlan(0.2, 1, listOf(1), moves = true), LairPlan(0.0, 1, listOf(1), bare = true)), null, 700),
            LairPhase(listOf(LairPlan(0.0, 1, listOf(1)), LairPlan(0.1, 1, listOf(1))), mapOf("boss_hp" to 0.15), 300)),
            ground = intArrayOf(-16, 144, -16, 80))
    }
}

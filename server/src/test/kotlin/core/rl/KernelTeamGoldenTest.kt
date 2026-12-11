package core.rl

import MockPlayer
import TestUtils
import content.boss.kalphiteking.KalphiteKing
import content.minigame.riseofthesix.RiseOfTheSix
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import tests.BossFightsTest
import java.io.File

/**
 * The engine's side of the kernel's two team fights (research/rl/kernel/src/kk.rs, six.rs): the Kalphite King's lair and the Six's
 * arena as their copies stand (each tile's clip and projectile flags from the copy's corner), their NPCs as configured,
 * and the scripted teams' fights (tests.BossFightsTest, its seeds 1..[N] a side) whose outcomes the kernel's own copy of
 * those teams is held to in distribution (research/rl/kernel/tests/team.rs: a kill rate and a fight's length within bounds, not
 * tick for tick: the fights draw from RandomFunction in an order the kernel does not keep). Held against
 * server/src/test/kernel-golden/{kk,six}_data.txt and team_outcomes.txt; -Dkernel.regen=1 writes them. Its own class, so its own
 * JVM on the host's test runs.
 */
class KernelTeamGoldenTest {
    companion object {
        init {
            TestUtils.preTestSetup(); KalphiteKing.configure(); RiseOfTheSix.configure()
            for (b in listOf(KalphiteKing.Behavior(), KalphiteKing.MarauderBehavior(), RiseOfTheSix.Behavior())) NPCBehavior.register(b.ids, b)
        }
        private val dir = File(System.getProperty("kernel.golden") ?: "src/test/kernel-golden")
        private val regen = System.getProperty("kernel.regen") != null
        /** The scripted fights a side the outcome table holds. */
        private val N: Int = Integer.getInteger("kernel.team.n", 40)
        private val S = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)
    }

    private fun hold(name: String, text: String) {
        val f = File(dir, name)
        if (regen) { dir.mkdirs(); f.writeText(text); return }
        assumeTrue(f.exists(), "no golden file $f in this copy of the server")
        assertEquals(f.readText(), text, "$name: the engine's fight moved; -Dkernel.regen=1 makes the files again, then the kernel follows")
    }

    /** Ground lines as KernelGoldenTest's lairData writes them: x, a run of y with one clip and projectile flag. */
    private fun ground(out: StringBuilder, base: Location, w: Int, h: Int) {
        for (x in 0 until w) {
            var y = 0
            while (y < h) {
                val cf = RegionManager.getClippingFlag(0, base.x + x, base.y + y); val pf = RegionManager.getProjectileFlag(0, base.x + x, base.y + y)
                var end = y
                while (end < h - 1 && RegionManager.getClippingFlag(0, base.x + x, base.y + end + 1) == cf && RegionManager.getProjectileFlag(0, base.x + x, base.y + end + 1) == pf) end++
                if (cf != 0 || pf != 0) out.append("chamber $x $y $end ${Integer.toHexString(cf)} ${Integer.toHexString(pf)}\n")
                y = end + 1
            }
        }
    }

    /** An NPC as configured, in npc_data.txt's line (KernelGoldenTest.npcData's: no Fight Cave top hit here). */
    private fun npc(id: Int): String {
        val n = NPC.create(id, Location.create(3200, 3200, 0)).also { it.initConfig(); it.configure() }
        return "npc ${n.id} ${n.size()} ${n.skills.maximumLifepoints} ${S.joinToString(" ") { n.skills.getLevel(it).toString() }} ${(0 until 15).joinToString(" ") { n.properties.bonuses.getOrElse(it) { 0 }.toString() }} " +
            "${n.properties.attackSpeed} ${n.properties.attackStyle.style} ${n.properties.attackStyle.bonusType} ${n.properties.combatPulse.style.ordinal} 0 " +
            "${if (n.isAggressive) 1 else 0} ${if (n.isPoisonous) 1 else 0} ${n.name.replace(' ', '_')}\n" +
            "level ${n.id} ${n.definition.combatLevel} ${n.aggressiveHandler?.radius ?: 0}\n"
    }

    /** The scripted team's rolls at [n] and its at them (BossFightsTest's kit: Torva, a whip, Piety on): accuracy, defence, top hit. */
    private fun rolls(n: NPC, p: core.game.node.entity.player.Player): String {
        val melee = CombatStyle.MELEE.swingHandler; val range = CombatStyle.RANGE.swingHandler; val magic = CombatStyle.MAGIC.swingHandler
        return "F ${n.id} " + listOf(melee.calculateAccuracy(p), melee.calculateDefence(n, p), melee.calculateHit(p, n, 1.0),
            melee.calculateAccuracy(n), range.calculateAccuracy(n), magic.calculateAccuracy(n), melee.calculateDefence(p, n), range.calculateDefence(p, n), magic.calculateDefence(p, n),
            melee.calculateHit(n, p, 1.0), range.calculateHit(n, p, 1.0)).joinToString(" ") + "\n"
    }

    private fun scriptedPlayer(): MockPlayer {
        val p = TestUtils.getMockPlayer("kt-rolls")
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.HITPOINTS)) p.skills.setStaticLevel(s, 99)
        for ((id, slot) in listOf(16006 to 0, 16007 to 4, 16008 to 7, 4151 to 3, 8850 to 5, 6585 to 2, 6570 to 1, 7462 to 9, 11732 to 10, 6737 to 12))
            p.equipment.replace(core.game.node.item.Item(id), slot)
        core.game.container.impl.EquipmentContainer.updateBonuses(p)
        core.game.node.entity.player.link.prayer.PrayerType.PIETY.toggle(p, true)
        return p
    }

    @Test fun theKingsLairIsTheGoldenFile() {
        val lair = KalphiteKing.open()
        try {
            val out = StringBuilder()
            ground(out, lair.base, 64, 64)
            val p = scriptedPlayer()
            for (id in KalphiteKing.STANCES + KalphiteKing.MARAUDER) out.append(npc(id))
            for (id in KalphiteKing.STANCES + KalphiteKing.MARAUDER) out.append(rolls(NPC.create(id, Location.create(3200, 3200, 0)).also { it.initConfig(); it.configure() }, p))
            p.close()
            hold("kk_data.txt", out.toString())
        } finally { lair.end() }
    }

    @Test fun theSixsArenaIsTheGoldenFile() {
        val fight = RiseOfTheSix.open()
        try {
            val out = StringBuilder()
            ground(out, fight.base, 64, 128)
            val p = scriptedPlayer()
            for (id in RiseOfTheSix.BROTHERS) out.append(npc(id))
            for (id in RiseOfTheSix.BROTHERS) out.append(rolls(NPC.create(id, Location.create(3200, 3200, 0)).also { it.initConfig(); it.configure() }, p))
            p.close()
            hold("six_data.txt", out.toString())
        } finally { fight.end() }
    }

    /** The scripted teams' fights, seed by seed: won, ticks, deaths, for the kernel's copy to match in distribution. */
    @Test fun theScriptedTeamsOutcomesAreTheGoldenFile() {
        assumeTrue(regen, "560 scripted fights: written with -Dkernel.regen=1 only, kept out of the gate's time")
        val t = BossFightsTest()
        val out = StringBuilder()
        for (plays in listOf(true, false)) for (seed in 1..N) {
            val k = t.kalphiteKing(seed.toLong(), plays)
            out.append("kk ${if (plays) "p" else "i"} $seed ${if (k.won) 1 else 0} ${k.ticks} ${k.deaths}\n")
        }
        for (plays in listOf(true, false)) for (seed in 1..N) {
            val s = t.riseOfTheSix(seed.toLong(), plays)
            out.append("six ${if (plays) "p" else "i"} $seed ${if (s.won) 1 else 0} ${s.ticks} ${s.deaths}\n")
        }
        // the max team's, after the rest: playing all, ignoring all, and skipping each of SKIPS' one
        val fights = listOf<Pair<String, (Long, Boolean, Boolean, String?) -> BossFightsTest.Result>>("kk" to t::kalphiteKing, "six" to t::riseOfTheSix)
        for ((key, fight) in fights) {
            val scripts = listOf<Triple<String, Boolean, String?>>(Triple("mp", true, null), Triple("mi", false, null)) + t.SKIPS.getValue(key).map { Triple("m-$it", true, it) }
            for ((side, plays, skip) in scripts) for (seed in 1..N) {
                val r = fight(seed.toLong(), plays, true, skip)
                out.append("$key $side $seed ${if (r.won) 1 else 0} ${r.ticks} ${r.deaths}\n")
            }
        }
        hold("team_outcomes.txt", out.toString())
    }
}

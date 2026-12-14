package core.rl

import core.cache.def.impl.ItemDefinition
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The engine's side of the kernel seat's familiars (research/rl/kernel/src/seat.rs Fam): boss_seat's trips and
 * boss_seat_hour's hours with a pack yak or a unicorn stallion (Boss.SUMMONS; the steel titan's, the war tortoise's and the bunyip's
 * below) at General Graardor, K'ril, the King Black
 * Dragon and the Corporeal Beast, on forced rolls, a plan that uses the familiar head, held against
 * server/src/test/kernel-golden/seat_familiar.txt as KernelEpisodeGoldenTest holds the seat (its runs, rows and act), and the
 * pouches' and scrolls' prices a death loses (familiar_data.txt). Its own class, so its own JVM: the league's prices it
 * applies last stay out of the other runs.
 */
class KernelFamiliarGoldenTest {
    companion object {
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
    }

    private val e = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    /** [what]'s task with the familiar [key]: one player on the familiar plan, one on it with noise, one leaving. */
    private fun with(what: Triple<String, Map<String, Any>, List<Pair<String, Double>>>, key: String) =
        Triple(what.first, what.second + ("familiar" to key), listOf("fam" to 0.0, "fam" to 0.3, "leave" to 0.1))

    @Test fun theSeatFamiliarsTicksAreTheGoldenFiles() {
        e.setup()
        // the familiars' NPCs (a lean world's class scan does not find them: FamiliarManager knows none, and a pouch summons nothing)
        content.skill.summoning.PackYakNPC().newInstance(null); content.skill.summoning.UnicornStallionNPC().newInstance(null)
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val file = "seat_familiar.txt"
        val runs = listOf(KernelEpisodeGoldenTest.Run("graardor", with(e.trip, "yak"), file), KernelEpisodeGoldenTest.Run("graardor", with(e.hour, "unicorn"), file),
            KernelEpisodeGoldenTest.Run("kril", with(e.trip, "unicorn"), file), KernelEpisodeGoldenTest.Run("kbd", with(e.hour, "yak"), file),
            KernelEpisodeGoldenTest.Run("corp", with(e.hour, "unicorn"), file))
        try { LockstepTest.lockstep {
            e.play(runs, 1500, 20261204L, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "familiar_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "familiar_dbg.txt").writeText(dbg.toString()) }
            for ((f, text) in out) g.hold(f, text.toString())
            g.hold("familiar_data.txt", prices())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** The steel titan's fights (Boss.TITAN) held against server/src/test/kernel-golden/seat_titan.txt: a trip and an hour at
     *  General Graardor, a trip at K'ril, an hour at the Corporeal Beast and one at the King Black Dragon, the familiar plan
     *  casting Steel of Legends whenever it is open and summoning the spare pouch once the titan is gone. */
    @Test fun theSteelTitansFightsAreTheGoldenFile() {
        e.setup()
        content.skill.summoning.SteelTitanNPC().newInstance(null)
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val file = "seat_titan.txt"
        val runs = listOf(KernelEpisodeGoldenTest.Run("graardor", with(e.trip, "titan"), file), KernelEpisodeGoldenTest.Run("graardor", with(e.hour, "titan"), file),
            KernelEpisodeGoldenTest.Run("kril", with(e.trip, "titan"), file), KernelEpisodeGoldenTest.Run("corp", with(e.hour, "titan"), file),
            KernelEpisodeGoldenTest.Run("kbd", with(e.hour, "titan"), file))
        try { LockstepTest.lockstep {
            e.play(runs, 1500, 20261205L, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "titan_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "titan_dbg.txt").writeText(dbg.toString()) }
            for ((f, text) in out) g.hold(f, text.toString())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** The war tortoise's and the bunyip's trips and hours (Boss.TORTOISE, Boss.BUNYIP) held against
     *  server/src/test/kernel-golden/seat_tortoise.txt: General Graardor's trip and hour, K'ril's trip, the King Black
     *  Dragon's hour and the Corporeal Beast's, the familiar plan casting Testudo whenever it is open, withdrawing from the
     *  tortoise and summoning the spare pouch; the bunyip heals on its own. */
    @Test fun theWarTortoisesAndBunyipsTicksAreTheGoldenFile() {
        e.setup()
        content.skill.summoning.WarTortoiseNPC().newInstance(null); content.skill.summoning.BunyipNPC().newInstance(null)
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val file = "seat_tortoise.txt"
        val runs = listOf(KernelEpisodeGoldenTest.Run("graardor", with(e.trip, "tortoise"), file), KernelEpisodeGoldenTest.Run("graardor", with(e.hour, "bunyip"), file),
            KernelEpisodeGoldenTest.Run("kril", with(e.trip, "bunyip"), file), KernelEpisodeGoldenTest.Run("kbd", with(e.hour, "tortoise"), file),
            KernelEpisodeGoldenTest.Run("corp", with(e.hour, "bunyip"), file))
        try { LockstepTest.lockstep {
            e.play(runs, 1500, 20261213L, out, full, dbg)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); File(KernelGoldenTest.dir, "tortoise_full.txt").writeText(full.toString()); File(KernelGoldenTest.dir, "tortoise_dbg.txt").writeText(dbg.toString()) }
            for ((f, text) in out) g.hold(f, text.toString())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** familiar_data.txt: each familiar's pouch and scroll at the test world's prices (I: high alchemy, guide), then at the
     *  league's (V: seatData's rule, the exchange's values applied after the runs). */
    private fun prices(): String {
        val ids = platform.rl.Boss.SUMMONS.flatMap { listOf(it.pouch, it.scroll) }.distinct().sorted()
        val out = StringBuilder()
        for (id in ids) out.append("I $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${platform.rl.Boss.guide(id)}\n")
        out.append(g.npcData(g.monster(7343))) // the steel titan's npc line (its levels, bonuses, speed and size)
        // and its death sequence in ticks (DeathTask: its death animation's length, 6 past 1-30), as seat_data.txt's P death lines
        val anim = core.cache.def.impl.NPCDefinition.forId(7343).getCombatAnimation(4) ?: core.game.world.update.flag.context.Animation(9055)
        out.append("P death titan 7343 ${anim.duration.let { if (it < 1 || it > 30) 6 else it }}\n")
        if (platform.market.Values.version == null) platform.market.Values.apply()
        for (id in ids) {
            val d = ItemDefinition.forId(id)
            out.append("V $id ${d.getAlchemyValue(true)} ${if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n")
        }
        return out.toString()
    }
}

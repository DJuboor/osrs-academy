package core.rl

import core.cache.def.impl.ItemDefinition
import org.junit.jupiter.api.Test
import platform.rl.Boss
import java.io.File

/**
 * The engine's side of the kernel's loadouts in a boss's room (research/rl/kernel/src/kits.rs loadout): env_reset's kits at
 * a boss task, each player in the gear, at the levels, with the supplies and the familiar its text names, played by
 * KernelEpisodeGoldenTest's seat plan: hours at General Graardor and Commander Zilyana (seat_loadout.txt) and a mixed party at
 * the Corporeal Beast whose dead and leavers walk back (party_loadout.txt); and what a death costs of any piece a loadout wears (loadout_prices.txt:
 * seat_data.txt's I, K and V lines). Its own class, so its own JVM on the host's test runs.
 */
class KernelLoadoutGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 1500
        private const val ROLLS = 20261217L
        private fun k(stats: String, sets: String, food: String, pots: String, boosts: String = "", ammo: String = "0x0", combo: Int = 2, runes: Int = 0, book: String = "modern", familiar: String = "") =
            "stats=$stats;sets=$sets;items=;food=$food;combo=3144x$combo;pots=$pots;boosts=$boosts;eagle=0;mystic=0;smite=0;ammo=$ammo;runes=$runes;book=$book;" +
                "quests=LOST_CITY,DEATH_PLATEAU,MONKEY_MADNESS,DESERT_TREASURE,THE_FREMENNIK_ISLES,RECIPE_FOR_DISASTER,THE_FREMENNIK_TRIALS,SUMMERS_END,DRAGON_SLAYER,ANIMAL_MAGNETISM,HEROES_QUEST" +
                (if (familiar.isEmpty()) "" else ";familiar=$familiar")
        /** ruby bolts and a ranging potion; dragon claws beside a whip and a steel titan; Verac's set at 43 Prayer with a dragon
         *  mace and a unicorn */
        val GRAARDOR = listOf(
            k("1,70,1,80,82,44,1", "9185,1201,10828,1712,10499,2503,2497,7462,6328", "385x14", "0,0,3,1,2,1", ammo = "9242x150", familiar = "bunyip"),
            k("80,70,80,85,1,70,1", "4151,14671,10828,6585,6570,10551,1079,7462,11732,6737/14484", "385x10", "1,1,3,0,2,1", boosts = "26", familiar = "titan"),
            k("72,70,75,78,1,43,1", "4755,4753,4757,4759,8850,1725,6568,7462,4131/1434", "373x12", "1,1,2,0,1,1", familiar = "unicorn"))
        /** a dark bow beside a dragon scimitar and a pack yak; a Saradomin godsword alone and a war tortoise; onyx bolts
         *  behind a dragonfire shield */
        val ZILYANA = listOf(
            k("60,60,70,80,60,70,1", "4587,14670,3751,1712,6568,1127,1079,7462,4131/11235", "379x10", "1,1,3,0,2,1", boosts = "14", ammo = "11212x40", familiar = "yak"),
            k("75,70,85,90,1,70,1", "11698,10828,6585,6570,11724,11726,7462,11732,6737", "385x12", "1,1,3,0,2,1", familiar = "tortoise"),
            k("1,75,1,85,85,70,1", "9185,11283,10828,6585,10499,2503,2497,7462,6328,6733", "385x15", "0,0,3,1,2,2", ammo = "9245x100"))
        /** a short walk back for the party's dead and its leaver, so they come in again inside the steps */
        private val LEGS = mapOf("inbound" to 60, "out" to 12, "bank" to 9, "death" to 31, "kits" to 3, "spares" to 1)
        /** who shoots ruby bolts, who barrages, who stabs (and drains with a godsword), who bears the whip and a dragon dagger */
        val CORP = listOf(
            k("1,70,1,85,80,44,1", "9185,12934,10828,1712,10499,2503,2497,7462,6328", "385x14", "0,0,3,1,2,1", ammo = "9242x150", familiar = "tortoise"),
            k("50,70,1,85,1,70,94", "4675,6889,4708,6585,2414,4712,4714,7462,3105", "385x10", "0,0,3,0,2,1", combo = 0, runes = 1, book = "ancient"),
            k("75,70,80,99,1,70,1", "11716,10828,6585,6570,10551,1079,7462,4131/11696", "385x8", "1,1,4,0,3,2", boosts = "26", familiar = "unicorn"),
            k("70,70,70,85,1,60,1", "4151,8850,3751,1725,6568,1127,1079,7462,4131/1215", "373x10", "1,1,3,0,2,1", familiar = "yak"))
    }

    private val ep = KernelEpisodeGoldenTest()
    private val g = KernelGoldenTest()

    @Test fun theLoadoutsTicksAreTheGoldenFiles() {
        ep.setup()
        // the familiars' NPCs (a lean world's class scan does not find them, and a pouch summons nothing)
        content.skill.summoning.PackYakNPC().newInstance(null); content.skill.summoning.UnicornStallionNPC().newInstance(null); content.skill.summoning.SteelTitanNPC().newInstance(null)
        content.skill.summoning.WarTortoiseNPC().newInstance(null); content.skill.summoning.BunyipNPC().newInstance(null)
        content.item.Defenders.configure() // the avernic defender, as a full world configures it
        content.item.BarrowsEquipmentRegister().newInstance(null) // and Barrows armour's wear
        val out = LinkedHashMap<String, StringBuilder>(); val full = StringBuilder(); val dbg = StringBuilder()
        val party = StringBuilder(); val pfull = StringBuilder(); val pdbg = StringBuilder()
        val plans = listOf("fam" to 0.0, "" to 0.0, "fam" to 0.15)
        fun run(boss: String, kits: List<String>) = KernelEpisodeGoldenTest.Run(boss, Triple(Boss.SEAT_HOUR_TASK, mapOf("legs" to ep.legs, "kits" to kits), plans), "seat_loadout.txt")
        try { LockstepTest.lockstep {
            ep.play(listOf(run("graardor", GRAARDOR), run("zilyana", ZILYANA)), STEPS, ROLLS, out, full, dbg)
            KernelPartyGoldenTest().party(party, pfull, pdbg, plans + ("leave" to 0.1), CORP, LEGS)
            // every row whole and what a line leaves out, for finding where a port parts (regen only, not committed)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); for ((n, t) in listOf("seat_loadout_full" to full, "seat_loadout_dbg" to dbg, "party_loadout_full" to pfull, "party_loadout_dbg" to pdbg)) File(KernelGoldenTest.dir, "$n.txt").writeText(t.toString()) }
            g.hold("seat_loadout.txt", out.getValue("seat_loadout.txt").toString())
            g.hold("party_loadout.txt", party.toString())
            g.hold("loadout_prices.txt", prices())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** Each piece a loadout may wear (what coins buy, in the state a fight leaves it) and the foods: its high alchemy and guide
     *  price, whether it is always kept, then the league's prices (a pool world's exchange), applied last. */
    private fun prices(): String {
        val out = StringBuilder()
        val worn = ItemDefinition.getDefinitions().keys.filter { platform.rl.Duel.slot(it) in 0..13 && platform.live.Ladder.budgeted(it) } + listOf(14670, 14671)
        val ids = (worn + worn.map(Boss::used) + listOf(373, 379, 560, 565, 555, 566)).toSortedSet()
        for (id in ids) out.append("I $id ${ItemDefinition.forId(id).getAlchemyValue(true)} ${Boss.guide(id)}\n")
        for (id in ids) if (content.item.KeptOnDeath.isAlwaysKept(id)) out.append("K $id\n")
        if (platform.market.Values.version == null) platform.market.Values.apply()
        for (id in ids) { val d = ItemDefinition.forId(id)
            out.append("V $id ${d.getAlchemyValue(true)} ${if (d.isTradeable && d.value >= 1) d.value.toLong() else 0L}\n") }
        return out.toString()
    }
}

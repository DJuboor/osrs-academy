package core.rl

import core.game.system.timer.TimerRegistry
import org.junit.jupiter.api.Test

/**
 * The Fight Cave in any loadout against the kernel (research/rl/kernel/src/caves.rs, loadout.rs): pvm_survival's `caves` task
 * on forced rolls with env_reset's kits, each step's whole row and masks (caves_kits.txt, its header `kits`, each R line's
 * loadout at its end). The plan of KernelCavesGoldenTest with every loadout head drawn now and then: [KITS]' ranged, melee,
 * mage and low-level builds from the first wave, among Tok-Xil and Yt-MejKot and at Jad, then the rarer weapons and the cave's own kit. Its own
 * class, so its own JVM, as KernelCaveClockGoldenTest.
 */
class KernelCaveKitsGoldenTest {
    companion object {
        init {
            KernelGoldenTest // its setup: the agent layer, the listeners and handlers the fights reach
            register()
        }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()

        /** What a world's class scan registers that these loadouts reach: poison's and venom's timers. */
        fun register() { for (t in listOf(core.game.system.timer.impl.Poison(), content.boss.zulrah.Venom.Active())) TimerRegistry.registerTimer(t) }

        private const val QUESTS = "LOST_CITY,DEATH_PLATEAU,MONKEY_MADNESS,DESERT_TREASURE,THE_FREMENNIK_ISLES,RECIPE_FOR_DISASTER,THE_FREMENNIK_TRIALS,SUMMERS_END,DRAGON_SLAYER,ANIMAL_MAGNETISM"
        private fun kit(stats: String, sets: String, items: String, food: String, pots: String, boosts: String, styles: String, ammo: String, rest: String) =
            "stats=$stats;sets=$sets;items=$items;$food;pots=$pots;boosts=$boosts;$styles;ammo=$ammo;$rest".replace("QUESTS", QUESTS)
        private const val MAXED = "99,99,99,99,99,99,99"
        private const val MEALS = "food=385x7;combo=3144x2"
        private const val MODERN = "runes=0;book=modern;quests=QUESTS"

        /** The kernel's smoke of every style: each name's loadout. */
        val KITS = linkedMapOf(
            "ranged" to kit(MAXED, "9185,10828,10499,6585,2503,11283,2497,7462,2577,6733/861", "", MEALS, "0,0,0,1,6,6", "20", "eagle=0;mystic=0;smite=0", "9244x800", MODERN),
            "melee" to kit("90,80,95,92,70,75,1", "4151,10828,6570,6585,11724,14670,11726,7462,11732,6737/5698/11694", "14484,11696", MEALS, "1,1,4,0,2,2", "26", "eagle=0;mystic=0;smite=1", "0x0", MODERN),
            "mage" to kit("70,70,70,90,1,74,97", "4675,6916,6924,6889,6920,6922,6585,2412,6731/4151,8850", "", MEALS, "0,0,0,0,5,5", "", "eagle=0;mystic=1;smite=0", "0x0",
                "runes=0;book=ancient;quests=QUESTS;more_runes=560x2000,565x2000,555x2000,566x500,562x200,554x200"),
            "low" to kit("40,40,42,50,40,43,1", "1333,1163,1127,1079,1201,1725/853,1169,1135", "1215", "food=379x16;combo=3144x0", "1,1,2,0,0,0", "14,15", "eagle=0;mystic=0;smite=0", "890x300", MODERN),
            "modern" to kit("50,50,50,62,50,45,76", "1401,4089,4091,4093,1731,2412", "", "food=385x14;combo=3144x0", "0,0,3,0,0,0", "14,15", "eagle=0;mystic=1;smite=0", "0x0",
                "runes=0;book=modern;quests=QUESTS;more_runes=560x500,562x500,565x500,556x2000,555x1000,557x1000,561x200"),
            "curses" to kit(MAXED, "16300,16309,16310,16311,16303,6570,6585,7462,11732,2550/9185,10499,2503,2497", "", MEALS, "1,1,2,1,2,2", "48", "eagle=1;mystic=0;smite=1", "9245x500", "$MODERN;curses=1"),
            "barrows" to kit(MAXED, "4718,4716,4720,4722,6570,6585,7462,11732,6737/4726,4724,4728,4730", "4153,11235", "food=385x4;combo=3144x2", "1,1,2,0,2,2", "26", "eagle=1;mystic=0;smite=0", "11212x500", MODERN),
            "thrown" to kit(MAXED, "10034,10828,10499,6585,2503,11283,2497,7462,2577,6733/15703", "", MEALS, "0,0,0,1,6,5", "27", "eagle=1;mystic=0;smite=0", "10034x900", MODERN))
    }

    @Test fun theCavesLoadoutsTicksAreTheGoldenFile() {
        fun phase(wave: Int, steps: Int, vararg names: String) = KernelCavesGoldenTest.Phase(wave, List(names.size) { 0.08 }, steps, kits = names.map { KITS[it] ?: it })
        val main = arrayOf("ranged", "melee", "mage", "low")
        KernelCavesGoldenTest().play(listOf(phase(1, 220, *main), phase(16, 300, *main), phase(33, 260, *main), phase(62, 260, *main),
            phase(12, 260, "modern", "curses", "barrows", "thrown"), phase(47, 200, "modern", "curses", "barrows", "thrown"), phase(30, 150, "own")), "caves_kits", tiles = true, clock = true)
    }
}

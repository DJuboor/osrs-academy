package tests

import content.skill.crafting.Gems
import content.skill.farming.Plantable
import content.skill.herblore.BarbarianPotion
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Overload
import content.skill.summoning.SummoningScroll
import content.skill.thieving.Pickpockets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** XP rates that once differed from the wiki's pages of 2010 and 2011. */
class SkillXpTest {
    @Test
    fun ratesMatch2010And2011() {
        val rates = listOf(
            Triple("defence potion", 75.0, FinishedPotion.DEFENCE_POTION.experience),
            Triple("super defence", 150.0, FinishedPotion.SUPER_DEFENCE.experience),
            Triple("goblin potion", 85.0, FinishedPotion.GOBLIN_POTION.experience),
            Triple("overload", 1000.0, Overload.XP),
            Triple("super energy mix", 39.0, BarbarianPotion.values().first { it.name.startsWith("SUPER_ENERGY") }.getExp()),
            Triple("opal", 15.0, Gems.OPAL.exp),
            Triple("emerald", 67.5, Gems.EMERALD.exp),
            Triple("thieving fingers scroll", 0.9, SummoningScroll.THIEVING_FINGERS_SCROLL.experience),
            Triple("rogue", 36.5, Pickpockets.ROGUE.experience),
            Triple("cave nightshade", 512.0, Plantable.BELLADONNA_SEED.harvestXP),
        )
        for ((name, real, ours) in rates) assertEquals(real, ours, 1e-9, name)
    }

    /** A sanfew serum's three steps give 96, 128, 160 and 192 XP in all, by dose. */
    @Test
    fun sanfewSerumPaysByDose() {
        for (dose in 1..4) {
            val steps = listOf("SANFEW_SERUM_MIX1_$dose", "SANFEW_SERUM_MIX2_$dose", "SANFEW_SERUM$dose")
            assertEquals(64.0 + 32 * dose, steps.sumOf { FinishedPotion.valueOf(it).experience }, 1e-9, "$dose doses")
        }
    }
}

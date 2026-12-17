package tests

import ClientView
import TestUtils
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.ResourceListeners
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty

/**
 * ClientViewTest's floors over many seeds: -Dclient.floors=<seeds>, off in the gate. Every theme, complexity and size, parties of one to
 * three. What differs goes to target/clientview-floors.txt.
 */
@EnabledIfSystemProperty(named = "client.floors", matches = "\\d+")
class ClientViewSweepTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); ResourceListeners().defineListeners() } }

    @Test fun floors_of_every_kind() {
        val out = java.io.File("target/clientview-floors.txt").also { it.delete() }
        var differ = 0
        for (seed in 1L..System.getProperty("client.floors").toLong()) {
            val size = (seed % 3).toInt() + 1
            val settings = DungeonSettings(listOf(1, 12, 18, 36, 60)[(seed % 5).toInt()], (seed % 6).toInt() + 1,
                if (size == 3 && seed % 2 == 0L) DungeonSize.LARGE else if (seed % 4 == 0L) DungeonSize.MEDIUM else DungeonSize.SMALL, size)
            val began = System.nanoTime()
            val play = PartyFloor("cvs-$seed", settings, size, seed)
            val broke = try { play.play(); null } catch (e: Exception) { e }
            val found = play.views.flatMap { v -> v.found.values.map { "${v.player.name} $it" } }
            out.appendText("seed $seed floor ${settings.floor} c${settings.complexity} ${settings.size} party $size: ${(System.nanoTime() - began) / 1_000_000} ms, ${found.size} differences${broke?.let { ", stopped by $it at ${it.stackTrace.take(6)}" } ?: ""}\n")
            found.take(40).forEach { out.appendText("  $it\n") }
            if (found.isNotEmpty() || broke != null) differ++
        }
        assertEquals(0, differ, "floors that differ: target/clientview-floors.txt")
    }
}

package content

import TestUtils
import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Monsters
import content.minigame.dungeoneering.SkeletalHorde
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** The wiki's Daemonheim boss pages against the bosses the server spawns. */
class DungeonBossPagesTest {
    init { TestUtils.preTestSetup() }

    private fun first(cell: String): Int = Regex("\\d+").find(cell)!!.value.toInt()

    /** The life points of each of [ids] of combat level [level], as it is spawned. */
    private fun life(ids: Iterable<Int>, level: Int): Set<Int> = ids.filter { NPCDefinition.forId(it).combatLevel == level }
        .map { id -> NPC(id, Location.create(3222, 3222, 0)).also { it.init() }.let { n -> n.skills.maximumLifepoints.also { n.clear() } } }.toSet()

    @Test fun each_boss_pages_levels_have_the_life_points_the_boss_spawns_with() {
        val wrong = ArrayList<String>()
        var pages = 0
        for ((boss, name) in Monsters.BOSS_NAMES) {
            val page = when (boss) { Boss.SKELETAL_TRIO -> "Skeletal trio"; Boss.DIVINE_SKINWEAVER -> "Skeletal horde"; else -> name }
            val table = File("../wiki/pages/$page.wikitext").readText().substringAfter("== Levels ==").substringBefore("\n|}").lines()
            val at = table.first { it.startsWith("!") }.split("!!").indexOfFirst { it.trim().startsWith("Life points") }
            val rows = table.filter { it.startsWith("| ") }.map { it.drop(1).split("||").map(String::trim) }
            for (row in rows) {
                // a skeleton of the horde comes with half its life points
                val (ids, level) = if (boss != Boss.DIVINE_SKINWEAVER) Monsters.byName.getValue(name).map { it.first } to first(row[0]) else
                    SkeletalHorde.STYLES[listOf("Warrior", "Ranger", "Mage").indexOf(row[0])].map { Dg.npc(it) } to first(row[1])
                val has = life(ids, level).map { if (boss == Boss.DIVINE_SKINWEAVER) it / 2 else it }
                // the trio's warrior has another step's level under another prayer, so a level may be two steps'
                if (first(row[at]) !in has || (has.toSet().size > 1 && boss != Boss.SKELETAL_TRIO)) wrong += "$page, level $level: the page says ${row[at]}, it has $has"
            }
            if (rows.isNotEmpty()) pages++
        }
        assertEquals(emptyList<String>(), wrong)
        assertEquals(30, pages)
    }
}

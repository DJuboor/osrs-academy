package content

import TestUtils
import content.data.Quests
import core.cache.Cache
import core.cache.def.impl.DataMap
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.player.link.quest.QuestRepository
import core.api.getVarbit
import core.api.getVarp
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * What the client makes of each quest from the varps it is sent: the quest list's scripts (4 the free quests, 5 the
 * members') run here as the client runs them, for its rows' colours and the world map's marks (AcademyDiary.questState).
 */
class QuestListStateTest {
    init { TestUtils.preTestSetup() }

    private class Script(id: Int) {
        val ops = ArrayList<Int>(); val args = ArrayList<Int>()
        init {
            val bytes = Cache.getIndexes()[12].getFileData(id, 0)
            val b = ByteBuffer.wrap(bytes)
            val end = bytes.size - 2 - (b.getShort(bytes.size - 2).toInt() and 0xffff) - 12
            while (b.get() != 0.toByte()) Unit
            while (b.position() < end) {
                val op = b.short.toInt() and 0xffff
                ops += op
                args += if (op < 100 && op != 21 && op != 38 && op != 39) b.int else b.get().toInt() and 0xff
            }
        }

        fun run(player: Player, index: Int): Int {
            val stack = ArrayDeque<Int>()
            var pc = 0
            while (true) {
                val arg = args[pc]
                fun jump(test: (Int, Int) -> Boolean) { val b = stack.removeLast(); val a = stack.removeLast(); if (test(a, b)) pc += arg }
                when (val op = ops[pc]) {
                    0 -> stack.addLast(arg)
                    1 -> stack.addLast(getVarp(player, arg))
                    25 -> stack.addLast(getVarbit(player, arg))
                    33 -> { check(arg == 0); stack.addLast(index) }
                    6 -> pc += arg
                    7 -> jump { a, b -> a != b }
                    8 -> jump { a, b -> a == b }
                    9 -> jump { a, b -> a < b }
                    10 -> jump { a, b -> a > b }
                    31 -> jump { a, b -> a <= b }
                    32 -> jump { a, b -> a >= b }
                    4010 -> { val bit = stack.removeLast(); stack.addLast(stack.removeLast() shr bit and 1) }
                    21 -> return stack.last()
                    else -> error("opcode $op at $pc")
                }
                pc++
            }
        }
    }

    /** Each row of the list (274) to its script and number there: 530's enums 208, the free quests', and 209, the members'. */
    private fun rows(): Map<Int, Pair<Int, Int>> = listOf(4 to 208, 5 to 209).flatMap { (script, map) ->
        DataMap.get(map).dataStore.map { (index, row) -> (row as Int and 0xffff) to (script to index) }
    }.toMap()

    /** Quests that begin by setting a stage of their own, not by [core.game.node.entity.player.link.quest.Quest.startStage]. */
    private val firstStage = listOf(Quests.CREATURE_OF_FENKENSTRAIN, Quests.GHOSTS_AHOY, Quests.HORROR_FROM_THE_DEEP, Quests.OBSERVATORY_QUEST).associateWith { 1 }

    /** Stages on the way that the list's scripts read another way than the quest means them, were they sent as they are. */
    private val onTheWay = mapOf(Quests.MOURNINGS_END_PART_I to 8, Quests.MOURNINGS_END_PART_II to 50, Quests.DWARF_CANNON to 50)

    @Test fun theClientReadsEveryQuestsStateAsTheWorldHasIt() {
        val scripts = mapOf(4 to Script(4), 5 to Script(5))
        val rows = rows()
        val wrong = ArrayList<String>()
        TestUtils.getMockPlayer("questliststate").use { p ->
            val quests = QuestRepository.getQuests().values.filter { it.quest != Quests.TEST_QUEST }
            assertTrue(quests.size > 100)
            fun state(q: Quest): Int { val (s, i) = rows.getValue(q.buttonId); return scripts.getValue(s).run(p, i) }
            for (q in quests) for ((stage, want) in listOf((firstStage[q.quest] ?: q.startStage()) to 1, (onTheWay[q.quest] ?: q.startStage().takeIf { q.quest !in firstStage } ?: 1) to 1, 100 to 2, 0 to 0)) {
                p.questRepository.setStageNonmonotonic(q, stage)
                p.questRepository.syncronizeTab(p)
                if (state(q) != want) wrong += "${q.quest} at $stage: ${state(q)}, not $want"
                for (other in quests) if (other != q && state(other) != 0) wrong += "${other.quest}: ${state(other)} with ${q.quest} at $stage"
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** The world map's quests (the client's worldmap/points.json) name every quest's row, so each has its mark. */
    @Test fun everyQuestIsOnTheWorldMap() {
        val places = JSONParser().parse(File("../client/src/main/resources/worldmap/points.json").readText()) as JSONArray
        val shown = places.map { it as JSONObject }.filter { it["t"] == "quest" }.map { (it["q"] as JSONArray).map { n -> (n as Long).toInt() } }.map { (s, i) -> s to i }.toSet()
        val rows = rows()
        assertEquals(emptyList<Quests>(), QuestRepository.getQuests().values.filter { it.quest != Quests.TEST_QUEST && rows[it.buttonId] !in shown }.map { it.quest })
    }
}

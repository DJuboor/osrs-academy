package tests

import TestUtils
import core.api.getVarbit
import core.api.getVarp
import core.cache.Cache
import core.cache.def.impl.DataMap
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/**
 * The quest list (274) colours a quest's row in the client from the cache's own clientscripts (4 for the free quests'
 * rows, enum 208; 5 for the members', enum 209), each reading the quest's varp or varbit: 0 red, 1 yellow, 2 green.
 * A quest's config (the varp or varbit and the values the world sets) has to be the one the script reads.
 */
class QuestListTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A 530 clientscript's instructions (opcode, int operand), as the client's ClientScript decode reads them. */
    private fun script(id: Int): List<Pair<Int, Int>> {
        val b = ByteBuffer.wrap(Cache.getIndexes()[12].getFileData(id, 0))
        val end = b.capacity() - 2 - (b.getShort(b.capacity() - 2).toInt() and 0xffff) - 12
        while (b.get() != 0.toByte()) Unit // the name
        val ops = ArrayList<Pair<Int, Int>>()
        while (b.position() < end) {
            val op = b.short.toInt() and 0xffff
            ops += op to when {
                op == 3 -> { while (b.get() != 0.toByte()) Unit; 0 }
                op < 100 && op != 21 && op != 38 && op != 39 -> b.int
                else -> b.get().toInt() and 0xff
            }
        }
        return ops
    }

    /** Runs a colour script for row [index] against the player's varps: the ops scripts 4 and 5 are made of. */
    private fun colour(ops: List<Pair<Int, Int>>, index: Int, player: Player): Int {
        val stack = ArrayDeque<Int>()
        var pc = 0
        while (true) {
            val (op, v) = ops[pc]
            when (op) {
                0 -> stack.addLast(v)
                1 -> stack.addLast(getVarp(player, v))
                25 -> stack.addLast(getVarbit(player, v))
                33 -> stack.addLast(index)
                21 -> return stack.removeLast()
                6 -> pc += v
                4010 -> { val bit = stack.removeLast(); stack.addLast(if (stack.removeLast() and (1 shl bit) != 0) 1 else 0) }
                7, 8, 9, 10, 31, 32 -> {
                    val b = stack.removeLast(); val a = stack.removeLast()
                    if (when (op) { 7 -> a != b; 8 -> a == b; 9 -> a < b; 10 -> a > b; 31 -> a <= b; else -> a >= b }) pc += v
                }
                else -> error("opcode $op")
            }
            pc++
        }
    }

    /** Every quest's row is red before it starts and green once it is complete (the quests_complete dial's report). */
    @Test fun everyQuestIsRedUnstartedAndGreenComplete() {
        val free = DataMap.get(208).dataStore.entries.associate { (it.value as Int and 0xffff) to it.key }
        val members = DataMap.get(209).dataStore.entries.associate { (it.value as Int and 0xffff) to it.key }
        val scripts = mapOf(4 to script(4), 5 to script(5))
        TestUtils.getMockPlayer("questlist").use { player ->
            val repo = player.questRepository
            val wrong = ArrayList<String>()
            for (quest in QuestRepository.getQuests().values) {
                val found = free[quest.buttonId]?.let { 4 to it } ?: members[quest.buttonId]?.let { 5 to it }
                if (found == null) { wrong += "${quest.quest}: no row for button ${quest.buttonId}"; continue }
                val (id, row) = found
                for ((stage, want) in listOf(0 to 0, 100 to 2)) {
                    repo.setStageNonmonotonic(quest, stage)
                    repo.syncronizeTab(player)
                    val got = colour(scripts.getValue(id), row, player)
                    if (got != want) wrong += "${quest.quest} at stage $stage: colour $got, not $want"
                }
            }
            assertEquals(emptyList<String>(), wrong)
        }
    }

    /** Underground Pass's row is yellow once King Lathas starts it: the list reads bit 11 of varp 162 for started, not
     *  varp 161 (its row read red until complete). */
    @Test fun undergroundPassIsYellowOnceStarted() {
        val members = DataMap.get(209).dataStore.entries.associate { (it.value as Int and 0xffff) to it.key }
        TestUtils.getMockPlayer("ugp").use { player ->
            val quest = QuestRepository.getQuests().values.first { it.quest == content.data.Quests.UNDERGROUND_PASS }
            val row = members.getValue(quest.buttonId)
            for ((stage, want) in listOf(10 to 1, 50 to 1, 99 to 1, 100 to 2, 0 to 0)) {
                player.questRepository.setStageNonmonotonic(quest, stage)
                player.questRepository.syncronizeTab(player)
                assertEquals(want, colour(script(5), row, player), "stage $stage")
            }
        }
    }

    /**
     * No script paints a quest's row a colour of its own: 530 keeps hidden rows for its holiday events and scripts that
     * paint them green (398 paints 274:7, 399 274:10, called by the list's colouring and the holiday rows' mouse-leave),
     * and quests take some of those rows: such a quest would read complete for everyone until the mouse left its name.
     */
    @Test fun noScriptPaintsAQuestsRow() {
        val rows = (DataMap.get(208).dataStore.values + DataMap.get(209).dataStore.values).map { it as Int }.toSet()
        val index = Cache.getIndexes()[12]
        val painted = ArrayList<String>()
        for (id in 0 until index.containersSize) {
            if (!index.validFile(id, 0) || index.getFileData(id, 0) == null) continue
            val ops = script(id)
            for (i in 2 until ops.size) {
                // push_int colour, push_int component, if_setcolour
                if (ops[i].first == 2101 && ops[i - 1].first == 0 && ops[i - 2].first == 0 && ops[i - 1].second in rows)
                    painted += "clientscript $id paints 274:${ops[i - 1].second and 0xffff}"
            }
        }
        assertEquals(emptyList<String>(), painted)
    }
}

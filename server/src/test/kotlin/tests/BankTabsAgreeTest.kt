package tests

import TestUtils
import content.interfaces.BankSort
import core.game.component.Component
import core.game.node.item.Item
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The bank's tabs and its items agree whatever is done to it: random deposits, withdrawals, drags (onto tabs, onto
 * slots, past the items, from the backpack), tab moves and closes, releases, sorts, items taken behind the bank's back
 * and views of tabs that are gone, in any order, leave no hole, no tab counting slots that hold nothing, no empty tab
 * before a used one and no "new" mark on an empty tab. A player's bank had six empty places ahead of
 * the item in its New tab.
 */
class BankTabsAgreeTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val pool = intArrayOf(995, 1163, 1127, 1079, 1201, 4131, 1247, 1237, 5730, 2503, 2497, 2491, 857, 841, 861, 892, 890, 1381, 565, 560,
        563, 561, 562, 558, 556, 385, 9791, 9790, 9789, 882, 3497, 14660, 1351, 449, 447, 444, 453, 1511, 1617, 1265, 8794, 1755, 2347, 1733, 7936, 303, 5509, 1734, 590)

    private fun broken(player: core.game.node.entity.player.Player): String? {
        val bank = player.bank
        val n = bank.itemCount()
        val starts = bank.tabStartSlot
        for (i in 0 until n) if (bank.get(i) == null) return "hole at $i of $n"
        for (t in 1..9) if (starts[t + 1] < starts[t]) return "starts fall at $t: ${starts.toList()}"
        if (starts[10] > n) return "tabs hold ${starts[10]} of $n items: ${starts.toList()}"
        var ended = false
        for (t in 1..9) {
            val c = bank.getItemsInTab(t)
            if (c == 0) ended = true else if (ended) return "an empty tab before tab $t: ${starts.toList()}"
        }
        val marked = core.api.getAttribute(player, "/save:academy:bank-new-tab", 0)
        if (marked in 1..8 && bank.getItemsInTab(marked) == 0 && core.api.getVarp(player, 3403) != 0) return "the new mark on empty tab $marked"
        return null
    }

    @Test fun anyOrderOfOperationsLeavesTabsAndItemsAgreeing() {
        val found = LinkedHashMap<String, String>()
        val player = TestUtils.getMockPlayer("banktabsagree")
        for (seed in 1..300) {
            val rnd = Random(seed)
            val bank = player.bank
            bank.clear()
            player.removeAttribute("/save:academy:bank-new-tab")
            bank.tabIndex = 0
            for (i in bank.tabStartSlot.indices) bank.tabStartSlot[i] = 0
            player.inventory.clear()
            player.interfaceManager.open(Component(762))
            val placeholders = rnd.nextBoolean()
            player.setAttribute("/save:academy:bank-placeholders", placeholders)
            val log = ArrayList<String>()
            log.add("placeholders=$placeholders")
            var last = "start"
            val wide = seed % 2 == 0 // stale views, drags from the backpack, drops past the items
            for (step in 0 until 60) {
                val n = bank.itemCount()
                val tabs = (1..8).filter { bank.getItemsInTab(it) > 0 }
                val op = rnd.nextInt(14)
                if (wide && rnd.nextInt(5) == 0) bank.tabIndex = rnd.nextInt(9)
                when {
                    op <= 2 || n < 3 -> {
                        val held = (0 until 28).mapNotNull { player.inventory.get(it) }
                        val id = if (held.isNotEmpty() && rnd.nextBoolean()) held[rnd.nextInt(held.size)].id else pool[rnd.nextInt(pool.size)]
                        if (!player.inventory.containsAtLeastOneItem(id)) { if (player.inventory.freeSlots() < 2) player.inventory.clear(); player.inventory.add(Item(id, 1 + rnd.nextInt(3))) }
                        if (!wide) bank.tabIndex = if (tabs.isEmpty() || rnd.nextInt(3) > 0) 0 else tabs[rnd.nextInt(tabs.size)]
                        last = "deposit $id viewing ${bank.tabIndex}"
                        bank.addItem(player.inventory.getSlot(Item(id)), 1 + rnd.nextInt(3))
                    }
                    op == 3 -> {
                        val slot = rnd.nextInt(n)
                        val all = rnd.nextBoolean()
                        last = "withdraw slot $slot all=$all"
                        if (player.inventory.freeSlots() < 4) player.inventory.clear()
                        bank.takeItem(slot, if (all) Int.MAX_VALUE else 1)
                    }
                    op == 4 -> {
                        val slot = rnd.nextInt(n)
                        val tab = if (rnd.nextInt(4) == 0) 0 else rnd.nextInt(minOf(8, tabs.size + 1)) + 1
                        val from = if (wide && rnd.nextInt(5) == 0) 763 else 762
                        last = "drag $from slot $slot onto tab $tab"
                        PacketProcessor.enqueue(Packet.SlotSwitchMultiComponent(player, from, if (from == 762) 73 else 0, if (from == 762) slot else rnd.nextInt(28), 762, 41 - 2 * tab, 0))
                        PacketProcessor.processQueue()
                    }
                    op == 5 -> {
                        val a = rnd.nextInt(n); val b = if (wide && rnd.nextInt(6) == 0) n + rnd.nextInt(3) else rnd.nextInt(n)
                        bank.isInsertItems = rnd.nextBoolean()
                        val from = if (wide && rnd.nextInt(5) == 0) 763 else 762
                        last = "drag $from slot $a to slot $b insert=${bank.isInsertItems}"
                        PacketProcessor.enqueue(Packet.SlotSwitchMultiComponent(player, from, if (from == 762) 73 else 0, if (from == 762) a else rnd.nextInt(28), 762, 73, b))
                        PacketProcessor.processQueue()
                    }
                    op == 6 && tabs.isNotEmpty() -> {
                        val a = tabs[rnd.nextInt(tabs.size)]; val b = rnd.nextInt(8) + 1
                        last = "move tab $a to $b"
                        bank.moveTab(a, b)
                    }
                    op == 7 && tabs.isNotEmpty() -> {
                        val a = tabs[rnd.nextInt(tabs.size)]
                        last = "collapse tab $a"
                        bank.collapseTab(a)
                    }
                    op == 8 -> {
                        val slot = rnd.nextInt(n)
                        last = "release slot $slot"
                        if (rnd.nextInt(6) == 0) bank.releasePlaceholders() else bank.releasePlaceholder(slot)
                    }
                    op == 9 -> {
                        last = "deposit inventory viewing ${bank.tabIndex}"
                        if (player.inventory.isEmpty) player.inventory.add(Item(pool[rnd.nextInt(pool.size)], 1), Item(pool[rnd.nextInt(pool.size)], 2))
                        core.api.dumpContainer(player, player.inventory)
                    }
                    op == 11 -> {
                        val item = bank.get(rnd.nextInt(n))
                        last = "taken behind the bank's back: ${item.id} x ${item.amount}"
                        if (item.amount > 0) Assertions.assertTrue(bank.remove(Item(item.id, item.amount)))
                    }
                    op == 10 -> {
                        last = "toggle placeholders"
                        player.setAttribute("/save:academy:bank-placeholders", !core.api.getAttribute(player, "/save:academy:bank-placeholders", false))
                    }
                    else -> {
                        if (!wide) bank.tabIndex = if (tabs.isEmpty() || rnd.nextBoolean()) 0 else tabs[rnd.nextInt(tabs.size)]
                        last = "sort viewing ${bank.tabIndex}"
                        BankSort.click(player)
                    }
                }
                log.add(last)
                val why = broken(player)
                if (why != null) {
                    found.putIfAbsent((if (wide) "wide " else "") + last.replace(Regex("\\d+"), "#") + " -> " + why.replace(Regex("\\d+"), "#"), "seed $seed step $step: $why after: " + log.takeLast(8).joinToString(" | "))
                    break
                }
            }
        }
        Assertions.assertTrue(found.isEmpty(), "\n" + found.values.joinToString("\n"))
    }
}

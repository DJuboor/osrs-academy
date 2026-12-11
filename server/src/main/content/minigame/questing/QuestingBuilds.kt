package content.minigame.questing

import core.game.node.item.Item
import org.json.simple.JSONValue

/**
 * Saved Open builds, per account and quest, ten a quest (table questing_builds in the account database, so every world
 * of the account reads the same builds): a build is a loadout, the worn and carried items, never the items themselves
 * (Open kits are handed out by the world at setup). Copy kit on a leaderboard row saves that run's loadout, named
 * "<runner> <time>".
 */
object QuestingBuilds {
    const val PER_QUEST = 10

    class Kit(val worn: List<Item>, val inventory: List<Item>) {
        fun json(): Map<String, Any?> = mapOf("worn" to list(worn), "inventory" to list(inventory))
        private fun list(items: List<Item>) = items.map { mapOf("id" to it.id, "count" to it.amount) }
        /** As Questing.start takes an Open kit's worn and carried items. */
        fun worn() = list(worn)
        fun carried() = list(inventory)
    }

    class Build(val slot: Int, val name: String, val kit: Kit)

    /** Ten builds already: a new one names the slot it replaces. */
    class Full(val quest: String) : Exception("Your builds for $quest are full ($PER_QUEST): pick one to replace.")

    fun kit(m: Map<*, *>?): Kit {
        fun items(k: String) = (m?.get(k) as? List<*>).orEmpty().mapNotNull { e ->
            (e as? Map<*, *>)?.let { Item((it["id"] as Number).toInt(), (it["count"] as? Number)?.toInt() ?: 1) }
        }
        return Kit(items("worn"), items("inventory"))
    }

    fun list(account: String, quest: String): List<Build> = QuestingStore.db { c ->
        QuestingStore.query(c, "SELECT slot, name, kit FROM ${QuestingStore.BUILDS} WHERE account = ? AND quest = ? ORDER BY slot", account, quest).map {
            Build((it["slot"] as Number).toInt(), it["name"].toString(), kit(JSONValue.parse(it["kit"].toString()) as? Map<*, *>))
        }
    }

    /** Saves [kit] as [name] in [slot] (1-10, replacing what is there) or the first free slot; returns the slot. [Full] when none is free. */
    fun save(account: String, quest: String, name: String, kit: Kit, slot: Int?, now: Long = platform.clock.GameClock.wallMillis()): Int {
        val used = list(account, quest).map { it.slot }.toSet()
        val at = slot?.coerceIn(1, PER_QUEST) ?: (1..PER_QUEST).firstOrNull { it !in used } ?: throw Full(quest)
        QuestingStore.db { c ->
            c.prepareStatement("DELETE FROM ${QuestingStore.BUILDS} WHERE account = ? AND quest = ? AND slot = ?").use {
                it.setString(1, account); it.setString(2, quest); it.setInt(3, at); it.executeUpdate()
            }
            c.prepareStatement("INSERT INTO ${QuestingStore.BUILDS} (account, quest, slot, name, kit, at) VALUES (?, ?, ?, ?, ?, ?)").use {
                listOf(account, quest, at, name.take(48), JSONValue.toJSONString(kit.json()), now).forEachIndexed { k, a -> it.setObject(k + 1, a) }
                it.executeUpdate()
            }
        }
        return at
    }

    fun delete(account: String, quest: String, slot: Int) = QuestingStore.db { c ->
        c.prepareStatement("DELETE FROM ${QuestingStore.BUILDS} WHERE account = ? AND quest = ? AND slot = ?").use {
            it.setString(1, account); it.setString(2, quest); it.setInt(3, slot); it.executeUpdate()
        }
    }

    /** A run's time as the boards write it: m:ss.t at the world's tick. */
    fun time(ticks: Int): String {
        val tenths = ticks.toLong() * core.ServerConstants.TICK_MS / 100
        return "%d:%02d.%d".format(tenths / 600, tenths / 10 % 60, tenths % 10)
    }

    /** A runner's name as the boards show it: the account's words capitalised. */
    fun display(account: String) = account.split('_').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

    /** Copies run [id]'s loadout into [account]'s builds for its quest, named "<runner> <time>"; returns the slot. */
    fun copy(account: String, id: Long, slot: Int?): Int {
        val run = QuestingStore.run(id) ?: throw IllegalArgumentException("no run $id")
        val name = "${display(run["account"].toString())} ${time((run["ticks"] as Number).toInt())}"
        return save(account, run["quest"].toString(), name, kit(run["kit"] as? Map<*, *>), slot)
    }
}

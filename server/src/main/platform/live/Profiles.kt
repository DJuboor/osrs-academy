package platform.live

import content.data.BossKillCounter
import content.minigame.questing.Kits
import content.minigame.questing.QuestingStore
import content.system.CollectionLog
import core.game.node.entity.player.Player
import core.game.system.command.PlayerCommands
import platform.agent.Copilot
import org.json.simple.JSONValue
import java.io.File

/**
 * A character's own hiscores page (GET /api/hiscores/player?name=, the website's player page and the client's Hiscores
 * panel): every skill with its rank, wealth with its rank and its most valuable things (what it wears, slot by slot, and
 * the bank's [BANK_TOP] most valuable stacks), boss kill counts, the collection log's obtained items and the Standard
 * quest speedruns' best times. Only what a hiscores page may show: never a whole bank, a position, an email or a run's kit.
 * A player may keep their bank private (`/bankprivacy`, [BANK_PRIVATE]; an opt-out): their page then
 * has no bank's best and no most valuable stacks, and says so; their wealth and its rank stand. A character whose levels
 * a staff command set ([STAFF_SET]) keeps its page, marked, with no ranks. A character the table does not hold (a new
 * account before its first build) has no page.
 */
object Profiles {
    const val BANK_TOP = 8
    /** Set: the player keeps their bank off the public hiscores. Saved with the character. */
    const val BANK_PRIVATE = "/save:academy:hiscores:bank-private"

    fun bankPrivate(p: Player): Boolean = p.getAttribute(BANK_PRIVATE, false)

    /** Set for good when a staff command (::max, ::setlevel, ::addxp, ::noobme) sets the character's levels or XP: it
     *  leaves every hiscores board. Saved with the character. */
    const val STAFF_SET = "/save:academy:hiscores:staff-set"

    fun staffSet(p: Player): Boolean = p.getAttribute(STAFF_SET, false)

    /** [p]'s levels were set by a staff command. */
    @JvmStatic fun markStaffSet(p: Player) = p.setAttribute(STAFF_SET, true)

    /** What the table does not hold: the character as it is now, its kill counts by boss and its collection log (item to count). */
    class Details(val char: Academy.Char, val kills: Map<String, Int>, val log: Map<Int, Int>)

    fun bossName(k: BossKillCounter) = if (k == BossKillCounter.JAD) "TzTok-Jad" else k.bossName

    /** An online player's details, read on the game thread. */
    fun live(p: Player): Details {
        val g = p.savedData.globalData
        val kills = BossKillCounter.values().associate { bossName(it) to g.bossCounters.getOrElse(it.ordinal) { 0 } } +
            mapOf("Zulrah" to content.boss.zulrah.Zulrah.killCount(p), "Barrows chests" to g.barrowsLoots)
        return Details(Academy.live(p), kills, CollectionLog.of(p).toMap())
    }

    private fun num(v: Any?) = v?.toString()?.toIntOrNull() ?: 0

    /** An offline character's details, from its save. */
    fun saved(f: File): Details? {
        val c = Academy.saved(f) ?: return null
        val d = try { core.tools.LegacyNames.upgradeSave(JSONValue.parse(f.readText()) as org.json.simple.JSONObject) } catch (e: Exception) { return null }
        val g = d["globalData"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val counters = (g["bossCounters"] as? List<*>).orEmpty()
        val zulrah = (d["attributes"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.firstOrNull { it["key"] == "academy:zulrah:kc" }?.get("value")
        val kills = BossKillCounter.values().associate { bossName(it) to num(counters.getOrNull(it.ordinal)) } +
            mapOf("Zulrah" to num(zulrah), "Barrows chests" to num(g["barrowsLoots"]))
        val log = (d["academyCollectionLog"] as? Map<*, *>).orEmpty().entries.associate { (id, n) -> num(id) to num(n) }
        return Details(c, kills, log)
    }

    /** [name]'s details: live where it is online ([game] runs on the game thread), else from its save in [dir]. */
    fun details(name: String, game: (() -> Details?) -> Details?, dir: File = File("data/players")): Details? =
        game { core.game.world.repository.Repository.getPlayerByName(name)?.takeIf { it.isActive }?.let(::live) }
            ?: File(dir, "$name.json").takeIf { it.isFile }?.let(::saved)

    /** [account]'s best Standard time of each quest with its place on that quest's board, fastest first; none where this world keeps no runs. */
    fun speedruns(account: String): List<Map<String, Any?>> = try {
        QuestingStore.bests(account, Kits.STANDARD).entries.sortedBy { it.key }.map { (quest, ticks) ->
            val place = QuestingStore.place(account, quest, Kits.STANDARD, null)
            mapOf("quest" to quest, "ticks" to ticks, "rank" to place?.first, "of" to place?.second)
        }
    } catch (e: Exception) { emptyList() }

    /** The page of [name] from table [t] and its [details] (null: only what the table holds), with its [runs]; null when unranked. */
    fun view(t: Hiscores.Table, name: String, details: Details?, runs: List<Map<String, Any?>> = emptyList()): Map<String, Any?>? {
        val key = Live.key(name)
        val at = t.rows.indexOfFirst { it.name == key }.takeIf { it >= 0 } ?: return null
        val r = t.rows[at]
        fun rank(skill: Int) = t.order(Hiscores.EVERYONE, skill).indexOf(at).takeIf { it >= 0 }?.plus(1)
        // what an AI did, each counted from its own day on: XP per skill, kills per boss, log items (platform.agent.Copilot)
        val ai = Copilot.xpOf(r.name); val bot = Copilot.scriptXpOf(r.name); val aiKills = Copilot.kills.of(r.name); val aiItems = Copilot.items.of(r.name)
        val skills = listOf(mapOf("skill" to Hiscores.OVERALL, "level" to r.total, "xp" to r.totalXp, "rank" to rank(-1), "time" to Hiscores.time(r, -1), "ai" to Hiscores.share(r, -1, ai), "bot" to Hiscores.botShare(r, -1, bot), "aiXp" to (ai?.sum() ?: 0.0).toLong())) +
            Academy.SKILLS.indices.map { i -> mapOf("skill" to Academy.SKILLS[i], "level" to r.levels[i], "xp" to r.xp[i].toLong(), "rank" to rank(i),
                "time" to Hiscores.time(r, i), "ai" to Hiscores.share(r, i, ai), "bot" to Hiscores.botShare(r, i, bot), "aiXp" to (ai?.get(i) ?: 0.0).toLong()) }
        val c = details?.char
        val worn = c?.let { ch -> Academy.gear(ch, wornOnly = true).filter { it["id"] != null }.map { g -> g + ("value" to Hiscores.item(g["id"] as Int, 1, t.guides)["value"]) } }
        val private = c?.bankPrivate == true
        val bank = c?.takeIf { !private }?.let { ch -> Hiscores.top(ch.bank, t.guides, BANK_TOP).map { (id, n) -> Hiscores.item(id, n, t.guides) } }
        // the table's top stacks are as of its build: a player who has just hidden their bank shows none at once
        val top = if (private) emptyList() else r.top
        val log = details?.log.orEmpty()
        fun byAi(item: Int) = aiItems[item.toString()] ?: 0
        val categories = CollectionLog.CATEGORIES.mapNotNull { cat ->
            val have = cat.items.filter { (log[it] ?: 0) > 0 }
            if (have.isEmpty()) null else mapOf("tab" to CollectionLog.TABS[cat.tab], "name" to cat.name, "have" to have.size, "of" to cat.items.size,
                "ai" to have.count { byAi(it) > 0 }, "items" to have.map { mapOf("id" to it, "name" to Academy.itemName(it), "count" to log[it], "ai" to byAi(it)) })
        }
        return mapOf(
            // never whether it is online: polled, it would time a player-killer's or scammer's approach
            "name" to r.name, "who" to r.who, "ironman" to r.ironman, "group" to r.group, "staffSet" to r.staffSet, "at" to t.at, "tickMs" to core.ServerConstants.TICK_MS,
            "combat" to c?.let(Academy::combat), "questPoints" to c?.questPoints,
            "skills" to skills, "ai" to Hiscores.share(r, -1, ai), "bot" to Hiscores.botShare(r, -1, bot), "aiXp" to (ai?.sum() ?: 0.0).toLong(), "aiSince" to Copilot.xpSince, "timeSince" to platform.scaling.Telemetry.SKILL_TIME_SINCE,
            "wealth" to mapOf("value" to t.wealth(r), "exchange" to t.exchange(r), "rank" to rank(Hiscores.BY_WEALTH),
                "top" to top.map { (id, n) -> Hiscores.item(id, n, t.guides) }, "worn" to worn, "bank" to bank, "bankPrivate" to private),
            "kills" to details?.kills.orEmpty().filterValues { it > 0 }.map { (boss, n) -> mapOf("boss" to boss, "count" to n, "ai" to (aiKills[boss] ?: 0)) },
            "aiKillsSince" to Copilot.kills.since,
            "log" to mapOf("have" to CollectionLog.ITEMS.count { (log[it] ?: 0) > 0 }, "of" to CollectionLog.ITEMS.size, "categories" to categories,
                "ai" to CollectionLog.ITEMS.count { (log[it] ?: 0) > 0 && byAi(it) > 0 }, "aiSince" to Copilot.items.since),
            "speedruns" to runs,
        )
    }
}

/** `/bankprivacy`, a player command ([PlayerCommands]): a player hides their bank from the public hiscores, or shows it
 *  again ([Profiles.BANK_PRIVATE]). */
class HiscoresPrivacyCommands : core.api.Commands {
    override fun defineCommands() {
        PlayerCommands.register("bankprivacy", "/bankprivacy", "hide your bank from the hiscores, or show it again") { player, _ ->
            val hide = !Profiles.bankPrivate(player)
            player.setAttribute(Profiles.BANK_PRIVATE, hide)
            player.sendMessage(if (hide) "Your bank and your most valuable items are now hidden from the hiscores: your page shows only what you wear."
                else "Your bank and your most valuable items are now shown on the hiscores again.")
        }
    }
}

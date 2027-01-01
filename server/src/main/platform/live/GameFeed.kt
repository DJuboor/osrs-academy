package platform.live

import content.clue.ClueLevel
import content.data.Quests
import core.api.Event
import core.api.LoginListener
import core.api.LogoutListener
import core.api.TickListener
import core.api.utils.WeightBasedTable
import core.game.system.config.ClueRewardParser
import content.data.tables.RareDropTable
import core.game.event.EventHook
import core.game.event.XPGainEvent
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.zone.ZoneType
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * What people do in the world, written down for a Discord channel where the world's `game_feed` is on (config.yaml
 * defaults.game_feed; off, nothing is written).
 *
 * One line of JSON for each thing that happens to a person goes to data/logs/live/gamefeed.jsonl: a level gained, a
 * million of experience passed (in a skill, and over all skills), a quest finished (with the quest points it brings the
 * player to and whether that was the last quest), a death (who or what killed, and whether it was a safe one), and each
 * item an NPC dropped for them or another source handed them (the collection log's sources: the Barrows chest, clue
 * caskets, minigame rewards). The world decides nothing about what is worth telling and never talks to Discord: the
 * host's deploy/host/gamefeed.py reads the file, keeps the lines its rules name (every fifth level, the drops on its
 * lists) and posts them, so the rules change without a restart and Discord being slow or away never touches a tick.
 *
 * A drop's line carries the chance of it as this world rolls it, where that can be worked out: on the NPC's own table
 * or through the rare drop table ([killChance]), a Barrows chest's piece ([barrowsChance]), a clue casket's reward
 * ([casketChance]); and a hand-out's line the collection log's categories that list the item, as where it came from.
 *
 * Only people are written: no bot, no trained fighter, nobody in a task's kit ([counts]). Levels and experience come
 * from the engine's own XP event, quests from a look at each person's quest stages every [EVERY] ticks (as
 * Progress looks), deaths and drops from one line each in Player.finalizeDeath, NPCDropTables.drop and
 * CollectionLog.obtain. Lines are written off the game thread; the file is renamed to gamefeed.1.jsonl at [MAX_BYTES].
 */
class GameFeed : LoginListener, LogoutListener, TickListener {
    override fun login(player: Player) {
        if (player.isArtificial || !on()) return
        seen[player.username] = Seen(player)
        player.hook(Event.XpGained, xpHook)
    }

    override fun logout(player: Player) {
        seen.remove(player.username)
    }

    override fun tick() {
        if (seen.isEmpty()) return
        val slot = GameWorld.ticks % EVERY
        for (p in Repository.players) if (p != null && p.isActive && !p.isArtificial && p.index % EVERY == slot) quests(p)
    }

    /** What a person had when last looked at: levels, experience and quest stages. */
    class Seen(p: Player) {
        val levels = IntArray(Skills.NUM_SKILLS) { p.skills.getStaticLevel(it) }
        val xp = DoubleArray(Skills.NUM_SKILLS) { p.skills.getExperience(it) }
        var stages: IntArray = Progress.stages(p)
    }

    companion object {
        private const val EVERY = 10
        const val MILLION = 1_000_000L
        private const val MAX_BYTES = 8L shl 20
        private val seen = ConcurrentHashMap<String, Seen>()
        /** Whether the world writes its feed (`game_feed` under [world]; read each time: a test changes it). */
        @Volatile @JvmField var on: () -> Boolean = { try { core.game.system.config.ServerConfigParser.tomlData?.getBoolean("world.game_feed") == true } catch (e: Exception) { false } }
        @JvmField var file = File("data/logs/live/gamefeed.jsonl")
        /** A test's reader of every line, in place of the file. */
        @JvmField var tap: ((Map<String, Any?>) -> Unit)? = null
        private val writer: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "gamefeed").apply { isDaemon = true } }
        /** The NPC drops of this tick, by player and item: CollectionLog.obtain is told of the same items right after. */
        private val dropped = HashSet<Long>()
        private var droppedAt = -1

        /** Whether [p] is a person playing their own character (no bot, no trained fighter, nobody in a task's kit) on a
         *  world that writes its feed. */
        @JvmStatic fun counts(p: Player?): Boolean =
            p != null && on() && !p.isArtificial && Actor.of(p) == Actor.PERSON && !platform.rl.Duel.arenaCharacter(p) && !platform.rl.Seat.seated(p)

        private val xpHook = object : EventHook<XPGainEvent> {
            override fun process(entity: Entity, event: XPGainEvent) {
                try { gained(entity as? Player ?: return, event.skillId) } catch (e: Exception) { e.printStackTrace() }
            }
        }

        /** The millions in [xp]: 13,034,431 is 13. */
        @JvmStatic fun millions(xp: Double): Long = (xp / MILLION).toLong()

        /** [p] gained experience in [skill]: a line for a level gained and for each million passed, against the last look. */
        @JvmStatic fun gained(p: Player, skill: Int) {
            val was = seen[p.username] ?: return
            val level = p.skills.getStaticLevel(skill)
            val xp = p.skills.getExperience(skill)
            val fromLevel = was.levels[skill]
            val fromXp = was.xp[skill]
            was.levels[skill] = level
            was.xp[skill] = xp
            if (!counts(p) || !p.getAttribute("tutorial:complete", false)) return
            val name = Skills.SKILL_NAME[skill]
            if (level > fromLevel) {
                val total = p.skills.totalLevel
                write(p, "level", "skill" to name, "from" to fromLevel, "level" to level, "total" to total, "totalFrom" to total - (level - fromLevel),
                    "combat" to p.properties.currentCombatLevel, "maxed" to (0 until Skills.NUM_SKILLS).all { p.skills.getStaticLevel(it) >= 99 })
            }
            if (millions(xp) > millions(fromXp)) write(p, "xp", "skill" to name, "from" to fromXp.toLong(), "xp" to xp.toLong())
            val all = was.xp.sum()
            if (millions(all) > millions(all - (xp - fromXp))) write(p, "totalxp", "from" to (all - (xp - fromXp)).toLong(), "xp" to all.toLong())
        }

        /** [p]'s quest stages against the last look: a line for each quest that is now complete. */
        @JvmStatic fun quests(p: Player) {
            val was = seen[p.username] ?: return
            val now = Progress.stages(p)
            val before = was.stages
            was.stages = now
            if (!counts(p)) return
            val qs = Quests.values()
            for (i in now.indices) if (now[i] >= 100 && before[i] < 100) {
                val repo = p.questRepository
                write(p, "quest", "quest" to qs[i].questName, "points" to (try { repo.getQuest(qs[i])?.questPoints } catch (_: Exception) { null }),
                    "qp" to repo.points, "qpMax" to repo.availablePoints, "done" to now.count { it >= 100 }, "quests" to now.size,
                    "all" to repo.hasCompletedAll())
            }
        }

        /** Player.finalizeDeath: [p] died to [killer] (itself when nothing did the killing); [zoneHandled] when the
         *  place took the death as its own (a minigame's). */
        @JvmStatic fun died(p: Player, killer: Entity?, zoneHandled: Boolean) {
            try {
                if (!counts(p)) return
                val safe = zoneHandled || core.game.node.entity.combat.DeathTask.isSafe(p) || p.properties.isSafeZone || p.zoneMonitor.type == ZoneType.SAFE.id || content.minigame.questing.QuestingRules.safeDeath(p)
                val by = when {
                    killer == null || killer === p -> null
                    killer is Player -> mapOf("kind" to if (killer.isArtificial) "bot" else "player", "name" to killer.username, "combat" to killer.properties.currentCombatLevel)
                    killer is NPC -> mapOf("kind" to "npc", "name" to killer.name, "id" to killer.id, "combat" to killer.definition.combatLevel)
                    else -> mapOf("kind" to "other", "name" to killer.name)
                }
                write(p, "death", "by" to by, "safe" to safe, "combat" to p.properties.currentCombatLevel, "total" to p.skills.totalLevel,
                    "x" to p.location.x, "y" to p.location.y, "z" to p.location.z)
            } catch (e: Exception) { e.printStackTrace() }
        }

        private fun key(p: Player, item: Int) = (p.details.uid.toLong() shl 32) or item.toLong()

        // ---- the chance of a drop, as this world rolls it ----

        /** The chance of [item] on one roll of [table] here (the preset's drop dials counted); 0 when it is not on it. */
        @JvmStatic fun share(table: WeightBasedTable?, item: Int): Double {
            if (table == null || table.totalWeight <= 0) return 0.0
            val dialled = if (table.dialled) try { platform.scaling.Drops.weights(table, table.totalWeight) } catch (_: Exception) { null } else null
            var sum = 0.0
            for ((i, e) in table.withIndex()) if (e.id == item) sum += dialled?.get(i) ?: e.weight
            return sum / table.totalWeight
        }

        /** The shared rare drop table (RareDropTable keeps it to itself). */
        private val rareTable: WeightBasedTable? by lazy {
            try { RareDropTable::class.java.getDeclaredField("TABLE").apply { isAccessible = true }.get(null) as? WeightBasedTable } catch (_: Throwable) { null }
        }

        /** The chance that a kill of [npc] drops [item]: on its own table or its tertiary one, else through the rare drop table; over
         *  [rolls] rolls (a superior's three). 0 when its table does not say (a drop its code adds). */
        @JvmStatic fun killChance(npc: NPC?, item: Int, rolls: Int = 1): Double {
            val table = try { npc?.definition?.dropTables?.table } catch (_: Exception) { null } ?: return 0.0
            var p = share(table, item)
            if (p <= 0.0) p = share(table.tertiaryDrops, item)
            if (p <= 0.0) {
                val rare = rareTable
                val slot = share(table, WeightBasedTable.SLOT_RDT)
                if (rare != null && slot > 0.0 && rare.totalWeight > 0) p = slot * rare.filter { it.id == item }.sumOf { it.weight } / rare.totalWeight
            }
            return if (p <= 0.0) 0.0 else 1.0 - Math.pow(1.0 - minOf(p, 1.0), maxOf(rolls, 1).toDouble())
        }

        private val BARROWS = setOf(4708, 4710, 4712, 4714, 4716, 4718, 4720, 4722, 4724, 4726, 4728, 4730, 4732, 4734, 4736, 4738, 4745, 4747, 4749, 4751, 4753, 4755, 4757, 4759)

        /** The chance that a Barrows chest opened with [brothers] killed holds one given piece (RewardChest.reward:
         *  a roll for each brother and one more, each 1 in 450 - 58 a brother, the piece one of four a brother). */
        @JvmStatic fun barrowsChance(brothers: Int): Double {
            if (brothers !in 1..6) return 0.0
            val piece = platform.scaling.Drops.chance(450 - 58 * brothers) / (4 * brothers)
            return 1.0 - Math.pow(1.0 - piece, (brothers + 1).toDouble())
        }

        /** The chance that a clue casket holds [item], when one level's table alone has it: over the casket's number of
         *  rewards (ClueLevel.rollLoot), or the hard casket's rare roll (ClueLevel.rareIn). */
        @JvmStatic fun casketChance(item: Int): Double {
            val tables = listOf(ClueRewardParser.easyTable to ClueLevel.EASY, ClueRewardParser.medTable to ClueLevel.MEDIUM, ClueRewardParser.hardTable to ClueLevel.HARD)
            val held = tables.map { (t, level) -> share(t, item) to level }.filter { it.first > 0.0 }
            if (held.size > 1) return 0.0 // a reward every level gives: which casket this was is not known here
            if (held.size == 1) {
                val (p, level) = held[0]
                val counts = when {
                    !ClueRewardParser.even -> (level.minRewards..level.maxRewards).toList()
                    level == ClueLevel.HARD -> listOf(4, 4, 5, 5, 5)
                    else -> (1..5).toList()
                }
                return counts.map { 1.0 - Math.pow(1.0 - p, it.toDouble()) }.average()
            }
            val rare = platform.scaling.Drops.chance(ClueLevel.rareIn())
            val old = if (content.event.holiday.Seasons.on) 0.0 else 1.0 / ClueLevel.DISCONTINUED_IN
            return rare * (1 - old) * share(ClueRewardParser.rareTable, item) + rare * old * share(ClueRewardParser.discontinuedTable, item)
        }

        /** A chance as "1 in N" (N to one decimal), or null for none. */
        private fun oneIn(p: Double): Double? = if (p > 0.0 && p < 1.0) Math.round(10.0 / p) / 10.0 else null

        /** NPCDropTables.drop: what [npc] dropped for [p], before any of it lands. */
        @JvmStatic fun npcDrops(p: Player?, npc: NPC?, drops: List<Item?>) {
            try {
                if (p == null || !counts(p)) return
                if (droppedAt != GameWorld.ticks) { dropped.clear(); droppedAt = GameWorld.ticks }
                val rolls = if (npc != null) content.skill.slayer.Superiors.rolls(npc) else 1
                for (d in drops) {
                    if (d == null || d.id <= 0 || d.amount <= 0) continue
                    val logged = content.system.CollectionLog.canonical(d.id)
                    dropped.add(key(p, logged))
                    val first = if (logged in content.system.CollectionLog.ITEMS) content.system.CollectionLog.count(p, logged) == 0 else null
                    write(p, "drop", "item" to d.id, "name" to d.name, "amount" to d.amount, "from" to npc?.name, "npc" to npc?.id, "first" to first,
                        "odds" to oneIn(killChance(npc, d.id, rolls)), "per" to "kill")
                }
            } catch (e: Exception) { e.printStackTrace() }
        }

        /** CollectionLog.obtain: [p] was handed [amount] of a collection log [item]; an NPC's drop was written already.
         *  Where it came from is the log's own categories; a boss whose code hands out its drops itself (Zulrah) is
         *  the NPC the player was fighting, when that NPC's table has the item. */
        @JvmStatic fun obtained(p: Player?, item: Int, amount: Int, first: Boolean) {
            try {
                if (p == null || !counts(p)) return
                if (droppedAt == GameWorld.ticks && key(p, item) in dropped) return
                val sources = content.system.CollectionLog.CATEGORIES.filter { item in it.items }.map { it.name }
                val foe = p.properties.combatPulse.getVictim() as? NPC
                val kill = killChance(foe, item)
                val (from, odds, per) = when {
                    kill > 0.0 -> Triple(foe?.name, oneIn(kill), "kill")
                    item in BARROWS -> Triple(null, oneIn(barrowsChance(p.savedData.activityData.barrowBrothers.count { it })), "chest")
                    sources.any { it.endsWith("Treasure Trails") } -> Triple(null, oneIn(casketChance(item)), "casket")
                    else -> Triple(null, null, null)
                }
                write(p, "drop", "item" to item, "name" to core.cache.def.impl.ItemDefinition.forId(item)?.name, "amount" to amount, "from" to from,
                    "first" to first, "sources" to sources, "odds" to odds, "per" to per,
                    "brothers" to if (item in BARROWS) p.savedData.activityData.barrowBrothers.count { it } else null)
            } catch (e: Exception) { e.printStackTrace() }
        }

        /** Seasons.award: [p] won the holiday rare [item], 1 in [odds] each active minute; the collection log's own line of it is left out. */
        @JvmStatic fun rare(p: Player, item: Int, holiday: String, odds: Double) {
            try {
                if (!counts(p)) return
                if (droppedAt != GameWorld.ticks) { dropped.clear(); droppedAt = GameWorld.ticks }
                dropped.add(key(p, item))
                write(p, "drop", "item" to item, "name" to core.cache.def.impl.ItemDefinition.forId(item)?.name, "amount" to 1, "from" to null,
                    "first" to (content.system.CollectionLog.count(p, item) == 0), "sources" to listOf("the $holiday event"), "odds" to Math.round(odds).toDouble(), "per" to "minute")
            } catch (e: Exception) { e.printStackTrace() }
        }

        /** One line: when, what kind, who (the name as the world keeps it, and the account's rights), then [more]. */
        @JvmStatic fun line(at: Long, kind: String, player: String, rights: Int, vararg more: Pair<String, Any?>): Map<String, Any?> =
            linkedMapOf<String, Any?>("t" to at, "kind" to kind, "player" to player, "rights" to rights).apply { putAll(more) }

        private fun write(p: Player, kind: String, vararg more: Pair<String, Any?>) {
            if (!on()) return
            val rec = line(System.currentTimeMillis(), kind, p.username, p.details.rights.ordinal, *more)
            tap?.let { it(rec); return }
            val text = JSONValue.toJSONString(rec) + "\n"
            writer.execute {
                try {
                    file.parentFile?.mkdirs()
                    if (file.length() > MAX_BYTES) file.renameTo(File(file.parentFile, "gamefeed.1.jsonl"))
                    file.appendText(text)
                } catch (_: Exception) {}
            }
        }
    }
}

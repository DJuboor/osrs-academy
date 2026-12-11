package platform.live

import content.data.Quests
import core.api.Event
import core.api.LoginListener
import core.api.LogoutListener
import core.api.TickListener
import core.api.getAttribute
import core.api.setAttribute
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Milestones from ordinary play, for measuring how fast anyone (a person, a co-pilot, a resident) gets things done
 * without staging a start: each level gained (Telemetry.levelled, from the engine's level-up),
 * each quest stage reached and each NPC kind's kills (the 1st, 10th, 25th, 50th, 100th, then every 250th) go to
 * data/logs/live/progress.jsonl with the ticks played so far (Telemetry's, logged in only and kept in the save, so a
 * goal done over many sessions measures as if in one), the world's preset (rates differ by preset) and what the player
 * had about them: combat and total level, the combat stats, the worn gear's bonus totals, the weapon and the region, and
 * its coin ledger, the coins it has had in and out by where they came from or went (CoinFlow's faucets and sinks, and
 * every GE trade bought or sold, a person's too), so a segment can be told apart by what was bought rather than made.
 * A segment's time is the ticks played between two of its milestones; its context, and the coins it took, the
 * differences between what the two carry. Bots are left out, as Telemetry leaves them out. Quest stages
 * are looked at a tenth of the players a tick, each every 10 ticks; what a player logs in with is no milestone.
 */
class Progress : LoginListener, LogoutListener, TickListener {
    override fun login(player: Player) {
        if (player.isArtificial) return
        pending.remove(player.details.uid)?.forEach { (k, v) -> book(player, k, v) } // GE trades that settled while it was away
        seen[player.username] = stages(player)
        player.hook(Event.NPCKilled, killHook)
    }

    override fun logout(player: Player) {
        seen.remove(player.username)
        kills.remove(player.username)
    }

    override fun tick() {
        val slot = GameWorld.ticks % EVERY
        for (p in Repository.players) if (p != null && p.isActive && !p.isArtificial && p.index % EVERY == slot) check(p)
    }

    companion object {
        private const val EVERY = 10
        private val KILLS_AT = setOf(1, 10, 25, 50, 100)
        private val seen = ConcurrentHashMap<String, IntArray>()
        /** Each player's kills by NPC name, from its save ([KILLS]) at its first kill of a session. */
        private val kills = ConcurrentHashMap<String, MutableMap<String, Int>>()
        private const val KILLS = "/save:academy:kills"
        private val file = File("data/logs/live/progress.jsonl")
        private const val MAX_BYTES = 64L shl 20
        private const val LEDGER = "/save:academy:coins"
        private val pending = ConcurrentHashMap<Int, MutableMap<String, Long>>()
        private val STATS = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE, Skills.MAGIC, Skills.PRAYER)

        @Suppress("UNCHECKED_CAST")
        fun ledger(p: Player): Map<String, Long> = try {
            ((JSONValue.parse(getAttribute(p, LEDGER, "{}")) as? Map<String, Number>) ?: emptyMap()).mapValues { it.value.toLong() }
        } catch (_: Exception) { emptyMap() }

        private fun book(p: Player, key: String, amount: Long) {
            val m = ledger(p).toMutableMap()
            m[key] = (m[key] ?: 0L) + amount
            setAttribute(p, LEDGER, JSONValue.toJSONString(m))
        }

        /** Coins [p] gained ([gained]) or lost by [source]: its ledger's "in:<source>" or "out:<source>". */
        @JvmStatic fun coins(p: Player?, source: String, amount: Long, gained: Boolean) {
            if (p == null || p.isArtificial || platform.rl.Duel.arenaCharacter(p) || amount <= 0) return
            book(p, (if (gained) "in:" else "out:") + source, amount)
        }

        /** Coins [p] picked up off the floor, or a kill's coins a container took for it: "took:floor_coins", beside the
         *  drops' "in:drops" and "in:kill_coins", so the share of dropped coins a player takes can be read. Not a flow
         *  (the coins came in when they dropped), so no "in:" key. */
        @JvmStatic fun tookCoins(p: Player?, amount: Long) {
            if (p == null || p.isArtificial || platform.rl.Duel.arenaCharacter(p) || amount <= 0) return
            book(p, "took:floor_coins", amount)
        }

        /** The same by account id (a GE offer's owner): kept for its next login when it is not on. */
        @JvmStatic fun coinsUid(uid: Int, source: String, amount: Long, gained: Boolean) {
            if (amount <= 0) return
            val p = Repository.uid_map[uid]
            if (p != null) return coins(p, source, amount, gained)
            pending.computeIfAbsent(uid) { ConcurrentHashMap() }.merge((if (gained) "in:" else "out:") + source, amount, Long::plus)
        }

        private fun stage(p: Player, q: Quests): Int = try { p.questRepository.getStage(q) } catch (_: Exception) { 0 }

        fun stages(p: Player) = Quests.values().map { stage(p, it) }.toIntArray()

        /** A level gained (Telemetry.levelled, on the engine's level-up). */
        fun levelled(p: Player, skill: Int, level: Int) = write(p, "level", Skills.SKILL_NAME[skill], level, null)

        /** [p]'s quest stages against the last look: a milestone for each that rose. */
        fun check(p: Player) {
            val was = seen[p.username] ?: return
            val now = stages(p)
            val qs = Quests.values()
            for (i in now.indices) if (now[i] > was[i]) write(p, "quest", qs[i].questName, now[i], was[i])
            seen[p.username] = now
        }

        private val killHook = object : EventHook<NPCKillEvent> {
            override fun process(entity: Entity, event: NPCKillEvent) {
                killed(entity as? Player ?: return, event.npc.name)
            }
        }

        /** [p] killed one more [npc]: the count is the account's (kept in its save, so a restart or a relog does not
         *  start it again), a milestone at the 1st, 10th, 25th, 50th, 100th and every 250th. */
        @Suppress("UNCHECKED_CAST")
        fun killed(p: Player, npc: String) {
            val mine = kills.computeIfAbsent(p.username) {
                try { ((JSONValue.parse(getAttribute(p, KILLS, "{}")) as? Map<String, Number>) ?: emptyMap()).mapValuesTo(HashMap()) { it.value.toInt() } }
                catch (_: Exception) { HashMap() }
            }
            val n = (mine[npc] ?: 0) + 1
            mine[npc] = n
            setAttribute(p, KILLS, JSONValue.toJSONString(mine))
            if (n in KILLS_AT || n % 250 == 0) write(p, "kill", npc, n, null)
        }

        /** One milestone line. */
        fun write(p: Player, type: String, what: String, value: Int, from: Int?) {
            if (platform.rl.Duel.arenaCharacter(p) || platform.rl.Seat.seated(p)) return // the RL arena's characters and a person in a task's kit are kitted, not played: their levels are no milestones
            val rec = linkedMapOf<String, Any?>("t" to System.currentTimeMillis(), "tick" to GameWorld.ticks, "world" to GameWorld.settings?.worldId,
                "preset" to platform.scaling.Preset.name, "dials" to platform.scaling.Preset.fingerprint, "player" to Live.key(p), "actor" to Actor.of(p), "type" to type, "what" to what,
                "value" to value, "from" to from, "played" to platform.scaling.Telemetry.ticks(p), "combat" to p.properties.currentCombatLevel,
                "total" to p.skills.totalLevel, "stats" to STATS.map { p.skills.getStaticLevel(it) }, "bonus" to p.properties.bonuses.toList(),
                "weapon" to p.equipment[3]?.id, "region" to p.location.regionId, "coins" to ledger(p))
            try {
                file.parentFile.mkdirs()
                if (file.length() > MAX_BYTES) file.renameTo(File(file.parentFile, "progress.1.jsonl"))
                file.appendText(JSONValue.toJSONString(rec) + "\n")
            } catch (_: Exception) {}
        }
    }
}

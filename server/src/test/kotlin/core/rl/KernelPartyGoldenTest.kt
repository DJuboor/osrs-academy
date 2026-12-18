package core.rl

import org.junit.jupiter.api.Test

/**
 * The engine's side of the kernel's party at the Corporeal Beast (research/rl/kernel/src/seat.rs's Party): a room of players
 * (env_reset's room) in one copy of his lair on boss_seat_hour's one trip, each played by KernelEpisodeGoldenTest's seat
 * plan, a member whose trip ends (a leave, a death) starting over at once and rejoining the fight as it stands, held
 * against server/src/test/kernel-golden/party_corp.txt. The room draws from one generator set (Rolls.group: its players' swings,
 * his and his core's), installed once with the chamber made again in its scope; a member's restart draws nothing new.
 * Its own class, so its own JVM on the host's test runs.
 */
@Suppress("UNCHECKED_CAST")
class KernelPartyGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val STEPS = 1500
        private const val ROLLS = 20261202L
        /** each player's plan and noise (KernelEpisodeGoldenTest.seatAct): the trip's, a leaver among them */
        private val PLANS = listOf("" to 0.0, "bare" to 0.0, "leave" to 0.1, "" to 0.3)
    }

    private val g = KernelGoldenTest()
    private val ep = KernelEpisodeGoldenTest()

    @Test fun theCorpPartysTicksAreTheGoldenFile() {
        ep.setup()
        val o = StringBuilder(); val full = StringBuilder(); val dbg = StringBuilder()
        try { LockstepTest.lockstep {
            party(o, full, dbg)
            // every row whole and what a line leaves out, for finding where a port parts (regen only, not committed)
            if (KernelGoldenTest.regen) { KernelGoldenTest.dir.mkdirs(); java.io.File(KernelGoldenTest.dir, "party_full.txt").writeText(full.toString()); java.io.File(KernelGoldenTest.dir, "party_dbg.txt").writeText(dbg.toString()) }
            g.hold("party_corp.txt", o.toString())
        } } finally { platform.rl.Lean.forced = null; platform.rl.PlayArea.forced = null }
    }

    /** One room of [plans]' players at Corp, [STEPS] steps, each step's line per player as seat_<boss>.txt's; [kits] each one's
     *  loadout (none: the boss's kit), whose member that died or left walks [legs] back (env_reset's walk_back). */
    internal fun party(o: StringBuilder, full: StringBuilder, dbg: StringBuilder, plans: List<Pair<String, Double>> = PLANS, kits: List<String>? = null,
                       legs: Map<String, Int> = ep.legs) {
        repeat(200) { if (!core.game.world.repository.Repository.players.isEmpty()) platform.rl.Lockstep.step(1) }
        val task = platform.rl.Boss.SEAT_HOUR_TASK; val space = platform.rl.Boss.SEAT_HOUR_SPACE
        val names = plans.indices.map { "kp$it" }
        var rs = g.tool("env_reset", *(listOf("players" to names, "task" to task, "seed" to 7L, "general" to "corp", "familiar" to "none", "one_trip" to true,
            "room" to names.size, "legs" to legs) + (kits?.let { listOf("kits" to it, "walk_back" to true) } ?: emptyList())).toTypedArray())["agents"] as List<Map<String, Any?>>
        try {
            o.append("party $task players ${names.size} steps $STEPS general corp one_trip ${if (kits != null) "walk_back " else ""}plans ${plans.joinToString(",") { "${it.first.ifEmpty { "-" }}:${it.second}" }} legs ${legs.values.joinToString(",")}\n")
            kits?.forEachIndexed { i, t -> o.append("L $i $t\n") }
            // the room's generators, then its chamber made again in their scope (the first restart below rejoins it as it stands)
            platform.rl.Lockstep.onGame {
                val ps = names.map { g.p(it) }
                platform.rl.Rolls.group(ps, ROLLS, 0)
                val f = g.bossFight(names[0])!!
                platform.rl.Rolls.area(f.chamber.getRegionIds(), ps[0])
                platform.rl.Rolls.with(ps[0]) { platform.rl.Boss.resetChamber(platform.rl.Boss.anchor(0, platform.rl.Boss.CORP), platform.rl.Boss.CORP) }
                for ((i, q) in ps.withIndex()) o.append("R $i $ROLLS ${platform.rl.Rolls.counters(q).joinToString(" ")}\n")
            }.get()
            val rngs = names.indices.map { java.util.Random(4646L + it) }
            fun emit(acts: List<List<Int>?>) = platform.rl.Lockstep.onGame { for ((i, n) in names.withIndex()) {
                val q = g.p(n); val r = rs[i]; val f = g.bossFight(n)!!; val sw = f.chamber.southWestX; val sy = f.chamber.southWestY
                val info = r["info"] as? Map<String, Any?> ?: emptyMap()
                val npcs = f.npcs.joinToString(";") { it?.let { x -> "${x.id}:${x.skills.lifepoints}:${x.location.x - sw}:${x.location.y - sy}:${if (x.isActive && !core.game.node.entity.combat.DeathTask.isDead(x) && x.respawnTick <= core.game.world.GameWorld.ticks) 1 else 0}" } ?: "-" }
                val (obs, mask) = ep.floorless(space, r["obs"] as Map<String, List<Double>>, r["privileged"] as List<Double>, r["mask"] as Map<String, List<Int>>, wide = kits != null, loadouts = kits != null)
                o.append(listOf("E", i, acts[i]?.joinToString(",") ?: "-", String.format(java.util.Locale.ROOT, "%.9f", (r["reward"] as? Number)?.toDouble() ?: 0.0), r["terminated"] ?: false, r["truncated"] ?: false, info["dealt"] ?: 0, info["taken"] ?: 0,
                    info["success"] ?: false, info["ticks"] ?: 0, f.kills, f.deaths, f.leaves, f.trips, f.kitsLeft, f.gpLost, q.skills.lifepoints, q.skills.prayerPoints, q.settings.specialEnergy,
                    platform.rl.Boss.seen(f, q).first, platform.rl.Boss.seen(f, q).second, npcs, g.hash(obs), mask).joinToString(" ")).append('\n')
                full.append(obs.joinToString(" ") { it.toFloat().toString() }).append('\n')
                if (KernelGoldenTest.regen) dbg.append("$i ${core.game.world.GameWorld.ticks} p:${q.walkingQueue.isMoving}:${q.properties.combatPulse.isAttacking}:${q.properties.combatPulse.getVictim()?.id}:${q.properties.combatPulse.getNextAttack()}:w${q.equipment[3]?.id}:spec${q.settings.isSpecialToggled} r${platform.rl.Rolls.of(q)?.r?.s} m${platform.rl.Rolls.of(q)?.m?.s} hp${q.skills.lifepoints} " +
                    f.npcs.joinToString(" ") { x -> x?.let { "${it.id}:${it.walkingQueue.isMoving}:${it.properties.combatPulse.isAttacking}:${it.properties.combatPulse.getVictim()?.name}:${it.properties.combatPulse.getNextAttack()}" } ?: "-" } + "\n")
            } }.get()
            var done = BooleanArray(names.size) { true }
            repeat(STEPS + 1) { k ->
                val acts = names.indices.map { i -> if (done[i]) null else ep.seatAct(rs[i], rngs[i], plans[i].second, plans[i].first, k, space, general = "corp") }
                rs = g.tool("env_step", "players" to names, "acts" to acts, "ticks" to 1)["agents"] as List<Map<String, Any?>>
                emit(acts)
                done = BooleanArray(names.size) { i -> rs[i]["terminated"] == true || rs[i]["truncated"] == true }
            }
        } finally {
            platform.rl.Rolls.clearAreas(); g.tool("env_logout", "players" to names)
            repeat(500) { if (core.game.world.repository.Repository.players.any { p -> p.name in names }) platform.rl.Lockstep.step(1) }
        }
    }
}

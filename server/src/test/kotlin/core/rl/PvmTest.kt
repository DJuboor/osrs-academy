package core.rl

import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Boss
import platform.rl.Env
import platform.rl.Lockstep
import platform.rl.PlayArea

/**
 * boss_pvm, the PvM generalist's space: the four generals and the Kalphite Queen. The Queen's scripted fight in
 * a copy of her lair goes through her first form (no kill when it dies) and her second (the kill); each boss's swings show
 * what they are (a special, an area attack, through prayer, the max hit) on the NPC that swung and on the hit on its way;
 * the Queen's prayers follow her form.
 */
@Suppress("UNCHECKED_CAST")
class PvmTest {
    companion object {
        init {
            GwdTest // its setup: the generals' NPCs, specials, the dungeon's multi-combat
            content.area.desert.KalphiteQueenNPC().newInstance(null)
            content.area.waterbirth.DagannothKingNPC().newInstance(null)
            content.area.waterbirth.SpinolypNPC().newInstance(null)
            content.area.falador.GiantMoleNPC().newInstance(null)
            content.area.wilderness.ChaosElementalNPC().newInstance(null)
            content.area.wilderness.KingBlackDragonNPC().newInstance(null)
            content.skill.magic.WaterSpell().newInstance(null) // Prime's water wave and the Spinolyps' water bolt (NPC.init reads the spell book)
        }
        @AfterAll @JvmStatic fun restore() { PlayArea.forced = null; ReplayTest.restore() }
        private const val NAME = "rlpvma"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private fun p(): Player = Agents.get(NAME)!!.player!!
    private fun mask(r: Map<String, Any?>) = r["mask"] as Map<String, List<Int>>
    private val spaces: Map<String, Map<String, Any?>> by lazy { tool("env_contract")["spaces"] as Map<String, Map<String, Any?>> }
    private fun cols(r: Map<String, Any?>, entry: String, task: String = Boss.PVM_TASK): Map<String, Double> {
        val c = (spaces[platform.rl.Episodes.task(task).space]!!["observation"] as List<Map<String, Any?>>).first { it["name"] == entry }
        val v = (r["obs"] as Map<String, List<Double>>)[entry]!!
        assertEquals((c["columns"] as List<String>).size, v.size, "$entry's columns")
        return (c["columns"] as List<String>).withIndex().associate { (i, n) -> n to v[i] }
    }

    private fun world(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        platform.rl.Lean.forced = true
        PlayArea.forced = (Boss.BOSSES + Boss.KBD).map { it.area }
        try { LockstepTest.lockstep(block) } finally { platform.rl.Lean.forced = null }
    }

    /** The scripted baseline (rs_rl.boss.BossBaseline's rules) in boss_pvm: protect from missiles against Kree'arra, from magic
     *  against the Chaos Elemental, from melee against the rest, the boost, the special while open, else the main set on the
     *  boss (the Dagannoth Kings: Prime, Supreme, Rex in turn, each not yet down, praying against the one it fights); food,
     *  prayer, brew, antipoison, restore and boosts by thresholds. */
    private fun plan(r: Map<String, Any?>, task: String = Boss.PVM_TASK): List<Int> {
        val s = cols(r, "self", task); val g = cols(r, "general", task); val m = mask(r); val n = cols(r, "npcs", task)
        fun ok(h: String, k: Int) = m[h]!![k] == 1
        val a = HashMap<String, Int>()
        var target = 1
        var overhead = if (g["kreearra"] == 1.0) 2 else if (g["chaos"] == 1.0) 1 else 3
        if (g["dks"] == 1.0) { // the kings in order of their max hit, Prime (magic), Supreme (ranged), Rex (melee), each not yet down
            val k = listOf("boss", "guard_1", "guard_2").indexOfFirst { n["${it}_kill_needed"] == 1.0 && n["${it}_alive"] == 1.0 }.coerceAtLeast(0)
            target = k + 1; overhead = k + 1
        }
        if (s[listOf("", "protect_magic", "protect_missiles", "protect_melee")[overhead]] == 0.0 && ok("prayer", overhead)) a["prayer"] = overhead
        if (s["boost_on"] == 0.0 && ok("boost", 1)) a["boost"] = 1
        val hp = s["hitpoints"]!! / s["max_hitpoints"]!!
        if (hp < 0.55 && ok("food", 1)) a["food"] = if (hp < 0.35 && ok("food", 3)) 3 else 1
        a["potion"] = listOf(4 to (s["prayer"]!! * 99 < 25), 5 to (hp < 0.35 && !ok("food", 1)), 8 to (s["poisoned"] == 1.0),
            6 to (s["attack_boost"]!! < 0 || s["strength_boost"]!! < 0 || s["ranged_boost"]!! < 0), 1 to true, 2 to true, 3 to true, 7 to true)
            .firstOrNull { (k, want) -> want && ok("potion", k) }?.first ?: 0
        // the Giant Mole dug away out of an attack's reach (12 tiles): walk to her
        if (g["mole"] == 1.0 && n["boss_distance"]!! * 16 > 12 && ok("move", 3)) a["move"] = 3
        else if (ok("target", target)) { a["attack"] = if (ok("attack", 2)) 2 else 1; a["target"] = target }
        return Boss.PVM_LAYOUT.heads.keys.map { a[it] ?: 0 }
    }

    /** One baseline fight against [g] in boss_pvm from [seed]: its info.fight; [seen] counts each "<npc> <column>" set on a
     *  step's swing, "incoming <column>" on the hit on its way, and the boss's prayers by form. */
    private fun fight(g: Boss.General, seed: Long, seen: MutableMap<String, Int>, forms: MutableList<Int>? = null,
                      each: ((Map<String, Any?>) -> Unit)? = null): Map<String, Any?> {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.PVM_TASK, "seed" to seed, "general" to g.key)
        assertEquals(g, Env.episode(NAME)!!.general)
        assertEquals(1.0, cols(r, "general")[g.key])
        assertEquals(1.0, cols(r, "npcs")["boss_alive"], "${g.title} stands in the copy")
        var last = r; var damage = 0.0
        fun count(k: String) { seen[k] = (seen[k] ?: 0) + 1 }
        for (i in 0 until Boss.BUDGET) {
            r = tool("env_step", "player" to NAME, "act" to plan(r), "ticks" to 1)
            last = r
            damage += ((r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>)["damage"]!!
            val n = cols(r, "npcs"); val s = cols(r, "self")
            for (who in listOf("boss") + (1..4).map { "guard_$it" }) if (n["${who}_swung"] == 1.0) {
                val style = listOf("melee", "ranged", "magic").first { n["${who}_swing_$it"] == 1.0 }
                count("$who $style")
                for (c in listOf("special", "area", "through_prayer")) if (n["${who}_swing_$c"] == 1.0) count("$who $style $c")
                if (n["${who}_swing_max_hit"]!! > 0) count("$who max_hit")
                if (who == "boss") seen["boss top max_hit"] = maxOf(seen["boss top max_hit"] ?: 0, Math.round(n["boss_swing_max_hit"]!! * 99).toInt())
            }
            for (c in listOf("special", "area", "through_prayer", "max_hit")) if (s["incoming_$c"]!! > 0) count("incoming $c")
            if (n["boss_alive"] == 1.0) count("boss form ${n["boss_form"]!!.toInt()} protects " +
                listOf("melee", "ranged", "magic").filter { n["boss_protects_$it"] == 1.0 }.joinToString(","))
            forms?.add(n["boss_form"]!!.toInt())
            each?.invoke(r)
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        val info = last["info"] as Map<String, Any?>
        val f = info["fight"] as Map<String, Any?>
        println("BENCH boss_pvm ${g.key} baseline seed $seed: $f${if (info["left_area"] == true) " LEFT" else ""}")
        assertEquals(g.key, f["general"])
        assertEquals(Boss.DAMAGE * (f["dealt_boss"] as Int) / g.whole, damage, 1e-9, "the damage term over all the boss's forms and kings")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        return f
    }

    @Test fun theQueensFightGoesThroughBothFormsAndOnlyTheSecondsDeathIsTheKill() = world {
        val seen = HashMap<String, Int>()
        var kills = 0
        for (seed in 1L..4L) {
            val forms = ArrayList<Int>()
            val f = fight(Boss.KQ, seed, seen, forms)
            if (f["killed"] == true) {
                kills++
                assertTrue(forms.contains(1), "a kill comes in her second form: $forms")
                assertTrue((f["dealt_boss"] as Int) >= 2 * 255 - 10, "both forms' hitpoints dealt: $f")
                assertEquals(0.0, f["boss_left"])
            }
            if (forms.contains(1)) assertTrue((f["boss_left"] as Double) <= 0.5, "past her first form, at most half of her is left: $f")
        }
        println("BENCH boss_pvm kq: $kills kills of 4; seen $seen")
        assertTrue(kills > 0, "the kit kills the Queen: $seen")
        assertTrue((seen.keys.firstOrNull { it.startsWith("boss form 0 protects") } ?: "") == "boss form 0 protects ranged,magic", "her first form protects from missiles and magic: $seen")
        assertTrue(seen.containsKey("boss form 1 protects melee"), "her second, from melee: $seen")
    }

    /** A trip (env_reset's trip): after a kill the fight goes on in the same chamber with nothing restocked, the boss
     *  respawns as the game respawns it, and the episode ends at a death or the trip's budget, its result the kills. */
    @Test fun aTripFightsOnAfterAKillOnWhatIsLeftUntilADeath() = world {
        for ((g, task) in listOf(Boss.GRAARDOR to Boss.PVM1_TASK, Boss.KQ to Boss.PVM_TASK)) {
            var r = tool("env_reset", "player" to NAME, "task" to task, "seed" to 5L, "general" to g.key, "trip" to true)
            assertEquals(1.0, cols(r, "general", task)[g.key])
            var kills = 0; var respawned = 0; var wasDead = false; var food = cols(r, "self", task)["food"]!!
            for (i in 0 until Boss.TRIP) {
                r = tool("env_step", "player" to NAME, "act" to plan(r, task), "ticks" to 1)
                val parts = (r["info"] as Map<String, Any?>)["parts"] as Map<String, Double>
                val s = cols(r, "self", task); val n = cols(r, "npcs", task)
                assertTrue(s["food"]!! <= food, "nothing restocked in a trip: ${s["food"]} after $food")
                food = s["food"]!!
                if (parts["kill"]!! > 0) { kills++; assertTrue(r["terminated"] != true, "a kill in a trip is no end") }
                if (n["boss_alive"] == 0.0) wasDead = true else if (wasDead) { respawned++; wasDead = false }
                if (r["terminated"] == true || r["truncated"] == true) break
            }
            val f = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
            println("BENCH trip ${g.key}: $kills kills, the boss stood again $respawned times; $f")
            assertEquals(true, f["trip"]); assertEquals(kills, f["kills"], "the trip's result is its kills")
            assertTrue(f["died"] == true || f["timeout"] == true, "a trip ends at a death or its budget: $f")
            assertTrue(kills >= 1 && respawned >= 1, "${g.title}: a kill in the trip and the boss standing again after it ($kills, $respawned)")
            tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        }
    }

    /** A fight started again in place (the player stays in its lair's region) finds its monsters as aggressive as a new
     *  arrival does: the region's ten-minute tolerance clock starts over with each fight. */
    @Test fun aNewFightStartsTheLairsToleranceOver() = world {
        tool("env_reset", "player" to NAME, "task" to Boss.DKS.task, "seed" to 3L)
        val region = p().location.region
        region.tolerances[p().name] = platform.clock.GameClock.millis() - java.util.concurrent.TimeUnit.MINUTES.toMillis(11) // ten minutes and more there
        assertTrue(region.isTolerated(p()))
        tool("env_reset", "player" to NAME, "task" to Boss.DKS.task, "seed" to 4L)
        assertTrue(!p().location.region.isTolerated(p()), "a new fight's kings attack as on arrival")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    /** A copy of the Kings' lair is multi-combat as the lair is, so a Blood Barrage at one king hits each king standing
     *  in the 3x3 about its south-west tile (findMultihitTargets asks both caster and target to be in a multi zone). */
    @Test fun aBarrageInACopyOfTheKingsLairHitsAllThreeKings() = world {
        content.skill.magic.BloodSpells().newInstance(null)
        tool("env_reset", "player" to NAME, "task" to Boss.DKS.task, "seed" to 3L)
        val f = Env.episode(NAME)!!.fight!!
        assertTrue(f.start != Boss.DKS.start, "in a copy of the lair: ${f.start}")
        val kings = (0 until 3).map { f.npcs[it]!! }
        Lockstep.onGame {
            val at = kings[0].location
            for (k in kings) { k.walkingQueue.reset(); k.lock(3) } // stood still while they land
            kings[1].properties.teleportLocation = at.transform(1, 1, 0); kings[2].properties.teleportLocation = at.transform(-1, 0, 0)
        }.get()
        Lockstep.step(1)
        Lockstep.onGame {
            assertTrue(p().properties.isMultiZone, "the player in the copy is in multi-combat")
            for (k in kings) assertTrue(k.properties.isMultiZone, "${k.name} in the copy is in multi-combat")
            val spell = core.game.node.entity.player.link.SpellBookManager.SpellBook.ANCIENT.getSpell(7) as core.game.node.entity.combat.spell.CombatSpell
            val hit = spell.getTargets(p(), kings[0]).map { it.victim }
            assertTrue(kings.all { it in hit }, "the barrage at Prime hits all three kings: ${hit.map { "${it.name}@${it.location}" }} (kings at ${kings.map { it.location }})")
        }.get()
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    /** Every lair the kernel's pvm.rs plays is multi-combat in its copy as in the map (MultiwayCombatZone: the King Black
     *  Dragon's lair and the Mole's by their borders, the Chaos Elemental's ground inside the deep Wilderness's, the Queen's
     *  and the Corporeal Beast's regions), so a barrage there hits about its target: the kernel's Lair::multi. */
    @Test fun everyLairsCopyIsMultiCombat() = world {
        content.area.wilderness.DarkEnergyCoreNPC().newInstance(null); core.plugin.ClassScanner.loadContentInterface(content.area.wilderness.CorporealBeastNPC())
        PlayArea.forced = Boss.ALL.map { it.area }
        for (g in listOf(Boss.KQ, Boss.MOLE, Boss.CHAOS, Boss.KBD, Boss.CORP, Boss.DKS)) {
            tool("env_reset", "player" to NAME, "task" to g.task, "seed" to 3L)
            val f = Env.episode(NAME)!!.fight!!
            assertTrue(f.start != g.start, "${g.key} in a copy of the lair: ${f.start}")
            Lockstep.step(1)
            Lockstep.onGame {
                assertTrue(p().properties.isMultiZone, "the player in ${g.key}'s copy is in multi-combat")
                assertTrue(f.npcs[0]!!.properties.isMultiZone, "${g.key} in its copy is in multi-combat")
            }.get()
            tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
        }
    }

    @Test fun theDagannothKingsAreOneKillOfThreeAndAKingDownStaysCounted() = world {
        val kings = listOf("boss", "guard_1", "guard_2")
        var kills = 0; var downs = 0
        for (seed in 1L..6L) {
            var needed = 3
            val f = fight(Boss.DKS, seed, HashMap()) { r ->
                val fight = Env.episode(NAME)!!.fight!!
                for (i in 0 until 3) fight.npcs[i]?.let { assertEquals(Boss.DKS.hp, it.skills.maximumLifepoints, "each king's hitpoints as the General has them") }
                val n = cols(r, "npcs")
                val now = kings.count { n["${it}_kill_needed"] == 1.0 }
                assertTrue(now <= needed, "a king down once stays counted: $needed -> $now")
                downs += needed - now; needed = now
                val info = r["info"] as Map<String, Any?>
                assertEquals(info["success"] == true, now == 0 && (info["fight"] as Map<String, Any?>?)?.get("died") != true, "the kill is the third king down")
                assertEquals(now / 3.0, (r["privileged"] as List<Double>).last(), 1e-9, "the critic sees the kings still to down")
            }
            if (f["killed"] == true) { kills++; assertEquals(0.0, f["boss_left"]) }
        }
        println("BENCH boss_pvm dks: $kills kills of 6, $downs kings down")
        assertTrue(downs > 0, "the kit downs a king")
    }

    @Test fun theMoleDigsToHerHolesInsideHerCopyAndDies() = world {
        var digs = 0; var kills = 0
        for (seed in 1L..4L) {
            var last: core.game.world.map.Location? = null
            val f = fight(Boss.MOLE, seed, HashMap()) { _ ->
                val fight = Env.episode(NAME)!!.fight!!
                fight.npcs[0]?.let { m ->
                    val was = last
                    if (was != null && m.location.getDistance(was) > 6) {
                        digs++
                        assertTrue(fight.chamber.insideBorder(m.location), "she comes up in her own copy's lair: ${m.location} in ${fight.chamber}")
                    }
                    last = m.location
                }
            }
            if (f["killed"] == true) kills++
        }
        println("BENCH boss_pvm mole: $kills kills of 4, $digs digs")
        assertTrue(kills > 0 && digs > 0, "the kit kills her ($kills) and she dug away ($digs)")
    }

    @Test fun theChaosElementalsTeleportKeepsThePlayerOnItsGround() = world {
        var kills = 0; var left = 0
        for (seed in 1L..4L) {
            val f = fight(Boss.CHAOS, seed, HashMap()) { r -> if ((r["info"] as Map<String, Any?>)["left_area"] == true) left++ }
            if (f["killed"] == true) kills++
        }
        println("BENCH boss_pvm chaos: $kills kills of 4, $left left the ground")
        assertEquals(0, left, "its teleport leaves the player inside the fence")
        assertTrue(kills > 0, "the kit kills it")
    }

    @Test fun eachBossesSwingsShowWhatTheyAre() = world {
        // the area attacks: Graardor's ranged slam, Kree'arra's ranged (with his knock-back, a special) and magic, the Chaos Elemental's teleport and disarm (specials),
        // Zilyana's magic, the Queen's ranged and leaping magic; K'ril's slam through protect from melee (a special); each
        // also on the hit on its way, and a max hit on every boss's swings
        val want = mapOf(
            Boss.GRAARDOR to listOf("boss ranged area", "incoming area"),
            Boss.ZILYANA to listOf("boss magic area", "incoming area"),
            Boss.KREEARRA to listOf("boss ranged area", "boss ranged special", "boss magic area", "incoming special"),
            Boss.KRIL to listOf("boss melee special", "boss melee through_prayer", "incoming through_prayer"),
            Boss.KQ to listOf("boss ranged area", "boss magic area", "incoming area"),
            Boss.DKS to listOf("boss magic", "guard_1 ranged", "guard_2 melee"),
            Boss.MOLE to listOf("boss melee"),
            Boss.CHAOS to listOf("boss magic special", "incoming special"))
        for ((g, keys) in want) {
            val seen = HashMap<String, Int>()
            for (seed in 1L..6L) { fight(g, seed * 11, seen); if ((keys + "boss max_hit" + "incoming max_hit").all { (seen[it] ?: 0) > 0 }) break }
            println("BENCH boss_pvm ${g.key} swings: $seen")
            val missing = (keys + "boss max_hit" + "incoming max_hit").filter { (seen[it] ?: 0) == 0 }
            assertTrue(missing.isEmpty(), "${g.title}: missing $missing in $seen")
            // a swing of one kind is never shown as another: no area melee, nothing through prayer but K'ril's slam
            assertTrue(seen.keys.none { it.startsWith("boss melee") && it.endsWith("area") }, "${g.title}: an area melee swing in $seen")
            if (g !== Boss.KRIL) assertTrue(seen.keys.none { it.endsWith("through_prayer") }, "${g.title}: through prayer in $seen")
            // Kree'arra's knock-back follows his ranged only (the 2009 wiki): his magic is no special
            if (g === Boss.KREEARRA) assertTrue(!seen.containsKey("boss magic special"), "Kree'arra's magic knocks back: $seen")
            // the max hit is the most a hit can do: the Queen's never over 31 (her code's cap), Kree'arra's within his sendImpact's (71 ranged)
            assertTrue(seen["boss top max_hit"]!! <= (g.caps.values.maxOrNull() ?: 99), "${g.title}'s max hit within its cap: $seen")
        }
    }

    /** boss_kbd: the King Black Dragon alone in boss_pvm's space, its `general` one-hot all zeros (the entry names the
     *  eight), his styles set; the baseline fights him to an end. */
    @Test fun theKingBlackDragonFightsInThePvmSpaceUnnamed() = world {
        var r = tool("env_reset", "player" to NAME, "task" to Boss.KBD.task, "seed" to 3L)
        assertEquals(Boss.KBD, Env.episode(NAME)!!.general)
        val g = cols(r, "general", Boss.KBD.task)
        assertEquals(0.0, Boss.BOSSES.sumOf { g[it.key]!! }, "no boss of the eight named")
        assertEquals(listOf(1.0, 1.0, 0.0, 1.0), listOf("boss_melee", "boss_ranged", "boss_magic", "boss_meleeable").map { g[it] })
        assertEquals(1.0, cols(r, "npcs", Boss.KBD.task)["boss_alive"], "the dragon stands in the copy")
        for (i in 0 until Boss.BUDGET) {
            r = tool("env_step", "player" to NAME, "act" to plan(r, Boss.KBD.task), "ticks" to 1)
            if (r["terminated"] == true || r["truncated"] == true) break
        }
        val f = (r["info"] as Map<String, Any?>)["fight"] as Map<String, Any?>
        println("BENCH boss_kbd baseline: $f")
        assertEquals("kbd", f["general"])
        assertTrue((f["dealt_boss"] as Int) > 0, "the kit hurts him: $f")
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    /** The King Black Dragon's breaths go out as ranged swings, but only protect from magic meets them: a breath counts
     *  as prayed under protect from magic, not under protect from missiles. */
    @Test fun theDragonsBreathIsPrayedOnlyUnderProtectFromMagic() = world {
        tool("env_reset", "player" to NAME, "task" to Boss.KBD.task, "seed" to 3L)
        Lockstep.onGame {
            val q = p(); val n = Env.episode(NAME)!!.fight!!.npcs[0]!!
            fun breath(pr: PrayerType): String {
                q.prayer.reset(); pr.toggle(q, true); q.removeAttribute("rl:boss-taken-by")
                Boss.swung(n, q, BattleState(n, q).also { it.style = CombatStyle.RANGE; it.estimatedHit = 0 }, 2)
                return q.getAttribute<HashMap<String, IntArray>>("rl:boss-taken-by")!!.keys.single()
            }
            assertEquals("kbd:ranged:unprayed", breath(PrayerType.PROTECT_FROM_MISSILES))
            assertEquals("kbd:ranged:prayed", breath(PrayerType.PROTECT_FROM_MAGIC))
            q.prayer.reset()
        }.get()
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }

    /** The Chaos Elemental, a Wilderness boss, keeps its aggression however long a player stays on its ground (no
     *  tolerance), and its anti-safespot rule (Entity.checkImpact) does not take a first hit at it, before it has swung,
     *  for a safespot: the player is not walked into it nor its fight stopped. */
    @Test fun theChaosElementalsFirstHitIsNoSafespotAndItsAggressionLasts() = world {
        tool("env_reset", "player" to NAME, "task" to Boss.CHAOS.task, "seed" to 5L)
        Lockstep.onGame {
            val q = p(); val n = Env.episode(NAME)!!.fight!!.npcs[0]!!
            assertTrue(n.aggressiveHandler != null && !n.aggressiveHandler.isAllowTolerance, "no tolerance on its ground")
            q.walkingQueue.reset()
            n.checkImpact(core.game.node.entity.combat.BattleState(q, n))
            assertTrue(q.walkingQueue.queue.size <= 1, "a first hit walks the player nowhere: ${q.walkingQueue.queue}")
        }.get()
        tool("env_logout", "players" to listOf(NAME)); Lockstep.step(5)
    }
}

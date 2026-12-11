package core.rl

import content.minigame.duel.ChallengeOptionPlugin
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.system.config.ServerConfigParser
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Tools
import platform.rl.Duel
import platform.rl.Gallery

/**
 * The champions' gallery: a row along the Duel Arena lobby's wall, one stretch a kit, weakest first; each champion
 * named from a fixed list of first names by its version; a Challenge goes to the one clicked.
 */
@Suppress("UNCHECKED_CAST")
class GalleryTest {
    companion object {
        init {
            ReplayTest // its setup: accounts in memory, the agent layer's tick, the consumable listener
            core.game.global.action.EquipHandler().defineListeners()
            content.item.ItemQuestRequirementListener().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen())
            core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.FrozenImmunity())
        }
        @AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private var arenaUp = false
        private const val TASK = "duel_tribrid"
    }

    private fun tool(name: String, vararg args: Pair<String, Any?>) = Tools.all.first { it.name == name }.run(mapOf(*args)) as Map<String, Any?>
    private val idle = Duel.HEADS.keys.map { 0 }
    private fun p(n: String): Player = Agents.get(n)!!.player!!
    private val stood = ArrayList<String>()

    /** A gallery champion of [label] at [place], named by the world: its name. */
    private fun stand(label: String, place: Int): String {
        val r = tool("env_reset", "task" to TASK, "world" to false, "champion" to true, "label" to label, "gallery" to place)
        return ((r["agents"] as List<Map<String, Any?>>)[0]["info"] as Map<String, Any?>)["player"].toString().also { stood += it }
    }

    private fun leave(vararg names: String) {
        tool("env_logout", "players" to names.toList())
        repeat(40) { if (names.any { Repository.getPlayerByName(it) != null }) platform.rl.Lockstep.step(1) }
        platform.rl.Lockstep.step(5)
        stood.removeAll(names.toSet())
    }

    private fun gallery(block: () -> Unit) {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
        LockstepTest.lockstep {
            if (!arenaUp) { core.game.world.map.zone.ZoneBuilder.configure(content.minigame.duel.DuelArenaActivity()); arenaUp = true }
            try { block() } finally {
                ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = true")
                if (stood.isNotEmpty()) leave(*stood.toTypedArray())
            }
        }
    }

    /** Every place of every kit's stretch is its own standable tile; each kit has one unbroken stretch of the row,
     *  weakest first, two tiles a step. */
    @Test fun theRowHoldsEachKitsStretchWeakestFirstOnStandableTiles() {
        assertEquals(Gallery.KITS.toSet(), Gallery.ROW_ORDER.toSet())
        val row = Gallery.ROW_ORDER.flatMap { k -> (0 until Gallery.PER_KIT).map { Gallery.spot(k, it) } }
        assertEquals(row.size, row.toSet().size, "every spot distinct: $row")
        for (l in row) assertTrue(RegionManager.isTeleportPermitted(l), "$l can be stood on")
        for ((a, b) in row.zipWithNext()) assertEquals(2.0, a.getDistance(b), "a step along the row: $a to $b")
    }

    /** A label goes to the client in its own charset (Windows-1252): "·" is the one byte 0xB7, not UTF-8's two, which
     *  the client drew as "Â·" over every champion. */
    @Test fun aLabelReachesTheClientInItsCharset() {
        val b = core.net.packet.IoBuffer().putString("Pure · 1103")
        assertEquals("Pure · 1103".toByteArray(charset("windows-1252")).toList() + 0.toByte(), b.array().copyOf(b.readableBytes()).toList())
    }

    /** A champion's name is a listed first name with no digits, the same for the same version after a restart; one
     *  that is taken goes to the next name. */
    @Test fun aChampionIsNamedFromTheListByItsVersion() = gallery {
        assertTrue(Gallery.NAMES.size >= 80 && Gallery.NAMES.toSet().size == Gallery.NAMES.size, "at least 80 names, each once")
        assertTrue(Gallery.NAMES.all { it.length <= 12 && it.all(Char::isLetter) }, "short, no digits")
        assertTrue(Gallery.NAMES.none { it.lowercase() in setOf("bram", "flint", "pip", "rook", "thorn", "wren") }, "no resident's name")
        val first = stand("duel-g/u100", 0)
        assertTrue(Gallery.listed(first) && first.none(Char::isDigit), first)
        assertEquals(Gallery.names(TASK, "duel-g/u100")[0], first, "its version's own name")
        assertEquals(Gallery.names(TASK, "duel-g/u100")[1], stand("duel-g/u100", 1), "taken: the next name")
        leave(*stood.toTypedArray())
        assertEquals(first, stand("duel-g/u100", 0), "the same name after a restart")
        assertEquals(Gallery.spot(TASK, 0), p(first).location, "on its place in the row")
    }

    /** [at]'s champions (label to place) stood by resets in flight at once, each on its own thread: their names. */
    private fun standAtOnce(vararg at: Pair<String, Int>): List<String> {
        val go = java.util.concurrent.CyclicBarrier(at.size)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(at.size)
        try {
            val fs = at.map { (label, place) -> pool.submit<Map<String, Any?>> { go.await()
                tool("env_reset", "task" to TASK, "world" to false, "champion" to true, "label" to label, "gallery" to place) } }
            return fs.map { ((it.get(120, java.util.concurrent.TimeUnit.SECONDS)["agents"] as List<Map<String, Any?>>)[0]["info"] as Map<String, Any?>)["player"].toString() }
                .also { stood += it.distinct() }
        } finally { pool.shutdownNow() }
    }

    /** Two champions stood at once (three arenas share the live wall) get two names: the reset that picks a name claims
     *  it, so the other never kits the same character (igor stood as two champions 1 ms apart). */
    @Test fun twoChampionsStoodAtOnceGetTwoNames() = gallery {
        val (a, b) = standAtOnce("duel-g/u400" to 0, "duel-g/u400" to 1)
        assertNotEquals(a, b, "two characters")
        assertEquals(setOf(0, 1), setOf(a, b).map { p(it).getAttribute(platform.rl.Env.SPOT, -1) }.toSet(), "one at each place")
    }

    /** A reset that fails after its name was picked gives the name back: the next champion of that version takes it. */
    @Test fun aFailedResetFreesItsName() = gallery {
        val label = "duel-g/u500"
        val refused = runCatching { tool("env_reset", "task" to TASK, "champion" to true, "label" to label, "gallery" to 0) }.exceptionOrNull()
        assertTrue("world false" in ((refused?.cause ?: refused)?.message ?: ""), "a champion resets with world false: $refused")
        assertEquals(Gallery.names(TASK, label)[0], stand(label, 0), "its version's own name, free again")
    }

    /** A champion stood again at its own place keeps its name while another of its version stands beside it at once. */
    @Test fun aChampionStoodAgainKeepsItsNameBesideAnotherStanding() = gallery {
        val label = "duel-g/u600"
        val own = stand(label, 0)
        val (again, other) = standAtOnce(label to 0, label to 1)
        assertEquals(own, again, "its own name")
        assertNotEquals(own, other, "the other its own")
    }

    /** The live world kits a listed name or an rl_ name, and no other. */
    @Test fun theFixtureGuardTakesListedAndArenaNamesOnly() = gallery {
        assertTrue(Duel.arenaName("alma") && Duel.arenaName("Greta") && Duel.arenaName("rl_tribrid"))
        assertFalse(Duel.arenaName("zander") || Duel.arenaName("alma1") || Duel.arenaName("bram"))
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ReplayTest.conf).read("[world]\nfixtures = false\nrl_arena = true")
        val refused = runCatching { tool("env_reset", "player" to "zander", "task" to TASK, "world" to false, "champion" to true) }.exceptionOrNull()
        assertTrue("only the RL arena" in ((refused?.cause ?: refused)?.message ?: ""), "a person's name: $refused")
        assertTrue(Gallery.listed(stand("duel-g/u200", 0)), "a gallery champion stands on the live world")
    }

    /** With two champions standing, a Challenge goes to the one clicked; the other goes on waiting. */
    @Test fun aChallengeReachesTheClickedChampion() = gallery {
        val weak = stand("duel-g/u300", 0); val strong = stand("duel-g/u900", 1)
        val bot = TestUtils.getMockPlayer("rlgalbot", isBot = true).also { it.session.lastPing = Long.MAX_VALUE }
        bot.location = p(strong).location.transform(0, -1, 0)
        try {
            ChallengeOptionPlugin().handle(bot, p(strong), "challenge")
            val s = bot.getExtension<DuelSession>(DuelSession::class.java)
            assertTrue(s != null && s.getOpposite(bot) === p(strong), "a duel with the one clicked")
            assertEquals(true, (tool("env_step", "player" to weak, "act" to idle, "ticks" to 1)["info"] as Map<*, *>)["waiting"], "the other waits")
        } finally { Repository.removePlayer(bot) }
    }

    // ---- the generalist: one macro policy for every build, a champion in each kit's stretch ----

    private val MIXED = "duel_macro_mixed"
    private val macroIdle = platform.rl.DuelMacro.HEADS.keys.map { 0 }

    /** [label]'s champion of the mixed-build run fixed to [kit] at [place]: its name and its reset's info. */
    private fun standKit(label: String, kit: String, place: Int, ladder: String? = null, tier: String? = null): Pair<String, Map<String, Any?>> {
        val r = tool("env_reset", "task" to MIXED, "world" to false, "champion" to true, "label" to label, "gallery" to place, "kit" to kit,
            *listOfNotNull(ladder?.let { "ladder" to it }, tier?.let { "tier" to it }).toTypedArray())
        val info = (r["agents"] as List<Map<String, Any?>>)[0]["info"] as Map<String, Any?>
        return info["player"].toString().also { stood += it } to info
    }

    /** A mixed-build run's champion stands in its kit's stretch, in that kit as it is (not drawn), named per checkpoint
     *  and kit, and says "<Kit> · <rating>" with its rating in that kit (its run's when the ladder has none). */
    @Test fun aMixedRunsChampionStandsInEachKitsStretchInThatKit() = gallery {
        val run = "gallery-mm-" + System.nanoTime().toString(36).takeLast(5)
        val dir = java.io.File(platform.live.Arena.root, run).also { it.mkdirs() }
        java.io.File(dir, "ladder.json").writeText("""{"entrants":[{"name":"u100","elo":1210.4,"games":90,""" +
            """"kits":{"pure":{"elo":1102.6,"games":22},"tribrid":{"elo":1250,"games":23},"nh":{"elo":1301.2,"games":21}}}]}""")
        try {
            val label = "$run/u100"
            val names = HashSet<String>()
            for ((kit, said) in listOf("pure" to "Pure · 1103", "tribrid" to "Tribrid · 1250", "nh" to "NH · 1301", "main" to "Main · 1210")) {
                val (name, info) = standKit(label, kit, 1, "$run:u100@$kit")
                val c = p(name)
                assertEquals(Gallery.spot("duel_$kit", 1), c.location, "$kit: on its stretch's place")
                assertEquals(Gallery.names("duel_$kit", label)[0], name, "$kit: its checkpoint's and kit's own name")
                assertTrue(names.add(name), "a name a kit: $names")
                assertEquals(said, platform.rl.Env.label(c), kit)
                // its live fights are rated as its play in this kit, apart from the same checkpoint's other kits
                assertEquals("$label@$kit", c.getAttribute<String?>(platform.live.Fights.PLAYS, null), kit)
                assertTrue(platform.live.Arena.pretty("$label@$kit").endsWith(", ${Gallery.kit("duel_$kit")} kit"), platform.live.Arena.pretty("$label@$kit"))
                assertEquals(name, standKit(label, kit, 1, "$run:u100@$kit").first, "$kit: stood again while online, the same name")
                // with its place's tier the tier leads the label; stood again without one, it is gone
                assertEquals(name, standKit(label, kit, 1, "$run:u100@$kit", "Adept").first, "$kit: a tier keeps its name")
                assertEquals("Adept $said", platform.rl.Env.label(p(name)), kit)
                standKit(label, kit, 1, "$run:u100@$kit")
                assertEquals(said, platform.rl.Env.label(p(name)), kit)
                val b = Duel.kit(kit)!!
                assertEquals(kit, (info["build"] as Map<String, Any?>)["build"])
                assertEquals(b.stats, (info["build"] as Map<String, Any?>)["stats"], "$kit: its own stats, nothing moved")
                assertEquals(false, (info["build"] as Map<String, Any?>)["tier_down"])
                assertEquals(b.stats["Attack"], c.skills.getStaticLevel(core.game.node.entity.skill.Skills.ATTACK))
                assertEquals(b.sets[0].toSet(), c.equipment.toArray().filterNotNull().map { it.id }.toSet() - setOfNotNull(b.ammo?.first), "$kit: its kit worn")
            }
            val refused = runCatching { tool("env_reset", "task" to "duel_tribrid", "world" to false, "champion" to true, "label" to "x/u1", "gallery" to 0, "kit" to "pure") }.exceptionOrNull()
            assertTrue("mixed-build" in ((refused?.cause ?: refused)?.message ?: ""), "a kit for a task of one build: $refused")
        } finally { dir.deleteRecursively() }
    }

    /** A wall tier (click budget, levels and gear choice) stands in its kit's stretch as that kit, its
     *  trained stats lower down to their floors, a tier down, at its own click budget; a person who takes its kit gets
     *  the kit itself, not the tier's. */
    @Test fun aTierStandsAsItsKitLowerAndAPersonTakesTheKitItself() = gallery {
        val (name, info) = standKit("r39-v4p-s2/u1114", "main;levels=30;down=1;clicks=2", 0)
        val champ = p(name)
        val build = info["build"] as Map<String, Any?>
        assertEquals("main", build["build"])
        assertEquals(true, build["tier_down"])
        assertEquals(Gallery.spot("duel_main", 0), champ.location, "on the main's stretch")
        val att = core.game.node.entity.skill.Skills.ATTACK; val def = core.game.node.entity.skill.Skills.DEFENCE
        assertEquals(75, champ.skills.getStaticLevel(att), "Attack at the godsword's 75, its floor")
        assertEquals(69, champ.skills.getStaticLevel(def), "Defence 30 lower")
        assertTrue(champ.equipment.toArray().filterNotNull().none { it.id == org.rs09.consts.Items.INFINITY_TOP_6916 }, "a tier down: no infinity top worn")
        assertEquals(2, platform.rl.Env.episode(name)!!.clicks!!.lo, "its own click budget")
        val q = TestUtils.getMockPlayer("rlgaltier").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true); it.location = champ.location.transform(1, 0, 0) }
        try {
            ChallengeOptionPlugin().handle(q, champ, "challenge")
            q.dialogueInterpreter.actions.removeLast().handle(q, 2) // its kit
            assertEquals("main", platform.rl.Seat.build(q))
            assertEquals(99, q.skills.getStaticLevel(att), "the challenger in the main kit itself")
        } finally { Repository.removePlayer(q) }
    }

    /** A person who challenges the generalist's pure champion and takes its kit fights as a pure under the pure's rules;
     *  the champion's macro moves work in the Duel Arena's ring; People records the duel as duel_macro_mixed's in the pure kit. */
    @Test fun aPersonFightsTheMixedRunsChampionInItsKit() = gallery {
        val d = java.io.File("target/people-gallery").also { it.deleteRecursively(); platform.rl.People.dir = it }
        val (name, _) = standKit("duel-mm/u100", "pure", 0)
        val champ = p(name)
        val q = TestUtils.getMockPlayer("rlgalperson").also { it.session.lastPing = Long.MAX_VALUE; it.setAttribute("tutorial:complete", true); it.location = champ.location.transform(1, 0, 0) }
        try {
            ChallengeOptionPlugin().handle(q, champ, "challenge")
            q.dialogueInterpreter.actions.removeLast().handle(q, 2) // its kit
            assertEquals("pure", platform.rl.Seat.build(q))
            assertEquals(Duel.PURE.stats["Attack"], q.skills.getStaticLevel(core.game.node.entity.skill.Skills.ATTACK))
            val s = q.getExtension<DuelSession>(DuelSession::class.java)!!
            assertTrue(s.hasRule(content.minigame.duel.DuelRule.NO_MAGIC) && s.hasRule(content.minigame.duel.DuelRule.NO_RANGE), "the pure's rules")
            assertTrue(platform.rl.People.recording(q))
            fun step() = tool("env_step", "player" to name, "act" to macroIdle, "ticks" to 1)
            var n = 0
            while (n++ < 40 && !(q.zoneMonitor.zones.any { it.zone is content.minigame.duel.DuelArea } && s.fightState == 1)) step()
            val mask = step()["mask"] as Map<String, List<Number>>
            assertTrue(mask["farcast"]!!.drop(1).any { it.toInt() == 1 }, "a farcast tile in the ring: $mask")
            repeat(10) { step() } // the countdown
            platform.rl.Lockstep.onGame { champ.skills.lifepoints = 1; q.attack(champ) }.get()
            n = 0
            while (n++ < 60 && platform.rl.People.recording(q)) { if (platform.rl.Env.episode(name)?.done == false) step() else platform.rl.Lockstep.step(1) }
            repeat(10) { platform.rl.Lockstep.step(1) }
            platform.rl.People.flush()
            val f = java.io.File(d, "rlgalperson").listFiles()!!.single()
            val h = org.json.simple.JSONValue.parse(java.util.zip.GZIPInputStream(f.inputStream()).bufferedReader().readLine()) as Map<String, Any?>
            assertEquals(listOf(MIXED, "pure", "duel_macro"), listOf("task", "build", "space").map { h[it] })
        } finally { Repository.removePlayer(q); platform.rl.People.dir = java.io.File("data/logs/people") }
    }
}

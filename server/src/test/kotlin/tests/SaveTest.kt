package tests

import TestUtils
import core.ServerConstants
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.item.Item
import platform.integrations.sqlite.SQLiteProvider
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class SaveTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun file(name: String, suffix: String = "") = File("${ServerConstants.PLAYER_SAVE_PATH}$name.json$suffix")
    private fun coins(json: JSONObject): Int {
        val inv = (json["core_data"] as JSONObject)["inventory"] as List<*>
        return (inv.single() as Map<*, *>)["amount"].toString().toInt()
    }
    private fun parse(f: File) = f.reader().use { JSONParser().parse(it) as JSONObject }

    private fun player(name: String) = TestUtils.getMockPlayer(name).also {
        it.details.saveParsed = true
        for (s in listOf("", ".bak", ".tmp")) file(name, s).delete()
    }

    /** A save lands whole, round-trips, leaves no temp file, and keeps the save it replaced as <name>.json.bak. */
    @Test fun aSaveRoundTripsAndKeepsThePreviousGeneration() {
        val p = player("saveround")
        p.inventory.add(Item(995, 100))
        PlayerSaver(p).save()
        assertEquals(100, coins(parse(file("saveround"))))
        assertFalse(file("saveround", ".tmp").exists())
        assertFalse(file("saveround", ".bak").exists(), "nothing before the first save")
        p.inventory.add(Item(995, 50))
        PlayerSaver(p).save()
        assertEquals(150, coins(parse(file("saveround"))))
        assertEquals(100, coins(parse(file("saveround", ".bak"))), "the generation before")
        assertEquals(150, coins(PlayerSaveParser(p).also { it.parse() }.saveFile!!))
    }

    /** Saved attributes are written once each, in the order they were first saved, however often they are set (a counter
     *  set every tick); one removed is not written. */
    @Test fun savedAttributesAreWrittenOnceInTheOrderFirstSaved() {
        val p = player("saveattrs")
        p.setAttribute("/save:b", 1)
        p.setAttribute("/save:a", true)
        repeat(3) { p.setAttribute("/save:b", it + 2) }
        p.setAttribute("/save:gone", 5)
        p.removeAttribute("gone")
        p.setAttribute("/save:gone2", 5)
        p.removeAttribute("/save:gone2")
        assertEquals(0, p.getAttribute("gone2", 0), "removed by the name it was saved under")
        p.setAttribute("unsaved", 7)
        assertEquals(4, p.getAttribute("/save:b", 0))
        PlayerSaver(p).save()
        val attrs = (parse(file("saveattrs"))["attributes"] as List<*>).map { (it as Map<*, *>)["key"] to it["value"].toString() }
        assertEquals(listOf("b" to "4", "a" to "true"), attrs.filter { it.first in setOf("a", "b", "gone", "gone2", "unsaved") }) // a mock player's own saved keys aside
    }

    /** A save written under the old names (attributes lab:..., tables such as labPotionStore) loads under the new names,
     *  and the next save writes those. */
    @Test fun aSaveFromBeforeTheRenameLoadsUnderTheNewNames() {
        val p = player("saveold")
        p.setAttribute("/save:academy:zulrah:kc", 7)
        PlayerSaver(p).save()
        val old = file("saveold").readText().replace("\"academy:", "\"lab:").replaceFirst("{", """{"labPotionStore":{"x":1},""")
        assertTrue("\"lab:zulrah:kc\"" in old)
        file("saveold").writeText(old)
        val q = TestUtils.getMockPlayer("saveold").also { it.details.saveParsed = true }
        val parsed = PlayerSaveParser(q).also { it.parse() }.saveFile!!
        assertEquals(7, q.getAttribute("academy:zulrah:kc", 0))
        assertTrue(parsed.containsKey("academyPotionStore") && !parsed.containsKey("labPotionStore"))
        PlayerSaver(q).save()
        val again = file("saveold").readText()
        assertTrue("\"academy:zulrah:kc\"" in again && "\"lab" !in again, again)
    }

    /** A save cut short (a crash mid-write, as the old writer could leave) loads the generation before it. */
    @Test fun aTruncatedSaveLoadsThePreviousGeneration() {
        val p = player("savecut")
        p.inventory.add(Item(995, 100))
        PlayerSaver(p).save()
        p.inventory.add(Item(995, 50))
        PlayerSaver(p).save()
        val whole = file("savecut").readText()
        file("savecut").writeText(whole.take(whole.length / 2))
        file("savecut", ".tmp").writeText(whole.take(10)) // and a temp file a crash left
        assertEquals(100, coins(PlayerSaveParser(p).also { it.parse() }.saveFile!!))
        // the next save replaces the broken file and the stray temp file
        PlayerSaver(p).save()
        assertEquals(100, coins(parse(file("savecut"))), "the player as loaded")
        assertFalse(file("savecut", ".tmp").exists())
    }

    /** The autosave's text is what the player held when it was asked for, whatever changes before it is written. */
    @Test fun anAutosaveWritesWhatThePlayerHeldWhenItWasTaken() {
        val p = player("savelater")
        p.inventory.add(Item(995, 100))
        PlayerSaver(p).saveLater()
        p.inventory.add(Item(995, 900))
        PlayerSaver.write("savelater-flush", "{}").get() // the save thread is in order: the autosave has landed
        assertEquals(100, coins(parse(file("savelater"))))
        file("savelater-flush").delete()
    }

    /** The autosave takes each player slot once in AUTOSAVE_TICKS ticks, a share of them each tick rather than all on
     *  one: 300 players' save texts, built at once, are printed against the worst tick of the spread. */
    @Test fun theAutosaveSpreadsThePlayersOverItsTicks() {
        val n = 2_000
        val counts = IntArray(n + 1)
        var most = 0
        for (tick in 1_000 until 1_000 + core.game.world.GameWorld.AUTOSAVE_TICKS) {
            val due = (1..n).count { core.game.world.GameWorld.autosaveDue(it, tick).also { d -> if (d) counts[it]++ } }
            most = maxOf(most, due)
        }
        assertTrue((1..n).all { counts[it] == 1 }, "each slot once")
        assertEquals(n / core.game.world.GameWorld.AUTOSAVE_TICKS, most)
        val ps = (0 until 300).map { player("autosave$it").also { p -> p.inventory.add(Item(995, 100)); p.bank.add(Item(1511, 50)) } }
        repeat(3) { ps.forEach { PlayerSaver(it).render() } } // warm
        val start = System.nanoTime()
        ps.forEach { PlayerSaver(it).render() }
        val ms = (System.nanoTime() - start) / 1e6
        val line = "BENCH autosave texts: ${"%.2f".format(ms / ps.size)} ms a player; 1,000 people at once ${"%.0f".format(ms / ps.size * 1000)} ms in one tick, spread ${"%.1f".format(ms / ps.size * 1000 / core.game.world.GameWorld.AUTOSAVE_TICKS)} ms a tick"
        println(line); File("target/bench.txt").appendText("$line\n")
        ps.forEach { it.close() }
    }

    /** A tick's autosave texts, built on the render's threads (GameWorld.pulse), are the texts built one after another
     *  on the tick thread: 400 players with different packs, banks, levels, quests and attributes, over and over. */
    @Test fun autosaveTextsBuiltOnAllCoresAreTheOnesBuiltOneByOne() {
        val rnd = kotlin.random.Random(3)
        val ps = (0 until 400).map { i ->
            player("savepar$i").also { p ->
                repeat(rnd.nextInt(1, 28)) { p.inventory.add(Item(1511 + 2 * rnd.nextInt(200), 1)) }
                repeat(rnd.nextInt(1, 200)) { p.bank.add(Item(1000 + 2 * rnd.nextInt(1500), 1 + rnd.nextInt(1000))) }
                for (s in 0 until 24) { p.skills.setStaticLevel(s, 1 + rnd.nextInt(99)); p.skills.setLevel(s, p.skills.getStaticLevel(s)) }
                repeat(rnd.nextInt(0, 12)) { p.setAttribute("/save:savepar:$it", rnd.nextInt()) }
                core.game.node.entity.player.link.quest.QuestRepository.getQuests().values.filter { rnd.nextInt(4) == 0 }.forEach { q -> p.questRepository.setStageNonmonotonic(q, rnd.nextInt(0, 100)) }
            }
        }
        try {
            val alone = ps.map { PlayerSaver(it).render() }
            for (i in ps.indices) assertEquals(PlayerSaver(ps[i]).populate().toJSONString(), alone[i], "${ps[i].name}'s text as json-simple's toJSONString writes it")
            val threads = core.game.world.update.RenderPass.threads
            core.game.world.update.RenderPass.threads = 8
            try {
                repeat(20) { round ->
                    val built = arrayOfNulls<String>(ps.size)
                    core.game.world.update.RenderPass.forEach(ps.size, 1) { i -> built[i] = PlayerSaver(ps[i]).render() }
                    for (i in ps.indices) assertEquals(alone[i], built[i], "round $round: ${ps[i].name}'s text")
                }
            } finally { core.game.world.update.RenderPass.threads = threads }
            assertTrue(alone.toSet().size > 390, "the players' saves differ")
        } finally { ps.forEach { it.close() } }
    }

    /** A caller that cannot have the database in time fails with a clear error; the lock survives it and a closure that throws. */
    @Test fun aBusyDatabaseFailsTheCallInsteadOfRunningUnlocked() {
        val db = SQLiteProvider(File.createTempFile("lock", ".db").path).also { it.initTables(); it.lockWaitMs = 100 }
        val held = CountDownLatch(1); val release = CountDownLatch(1)
        val holder = thread { db.run { held.countDown(); release.await() } }
        held.await()
        var ran = false
        val e = assertThrows(IllegalStateException::class.java) { db.run { ran = true } }
        assertTrue(e.message!!.contains("busy"), e.message)
        assertFalse(ran, "the closure does not run without the lock")
        release.countDown(); holder.join()
        assertThrows(RuntimeException::class.java) { db.run { throw RuntimeException("query failed") } }
        thread { db.run { ran = true } }.join()
        assertTrue(ran, "the lock was given back")
    }
}

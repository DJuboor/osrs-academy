package tests

import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.ge.GEDB
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.item.Item
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import core.storage.AccountStorageProvider
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.Rename
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.accounts.WorldRow
import platform.agent.Agents
import platform.live.AccountDesk
import platform.live.Attention
import platform.live.BotHabits
import platform.live.BotWatch
import platform.live.EconomyWatch
import platform.live.GoldWatch
import platform.live.Moderation
import platform.live.Staff
import platform.live.StaffTools
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import platform.live.WorldPreset
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.Random

/**
 * The staff portal's Players, Bot watch, Gold and Economy tabs (platform.live.StaffTools, world.staff_tools): off, there is nothing;
 * on, an administrator reads and an owner sets; hands that move like a script's are flagged and a person's are not; what
 * passes between players and where coins come from is kept; and what is done to an account keeps to the portal's ranks and log.
 */
class StaffToolsTest {
    companion object {
        init { TestUtils.preTestSetup(); GEDB.init(File.createTempFile("stafftools-ge", ".db").also { it.deleteOnExit() }.path) }
        private const val MIN = 60_000L
        private const val HOUR = 3_600_000L
    }

    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasChars = Triple(Characters.here, Characters.rows, Characters.forward)
    private val wasSaves = ServerConstants.PLAYER_SAVE_PATH
    private val wasPath = StaffTools.path
    private val wasPrices = GoldWatch.prices
    private val wasAccounts = AccountDesk.accounts
    private val wasRename = Rename.backups to Rename.hiscores
    private val db = File.createTempFile("stafftools", ".db")
    private val dir = Files.createTempDirectory("stafftools").toFile()
    private val watch = File(dir, "staffwatch.db")
    private val people = ArrayList<Player>()
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    @BeforeEach fun fresh() {
        ServerConstants.STAFF_TOOLS = true
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
        Characters.forward = { _, _, _, _ -> 200 to "{\"ok\":true}" }
        ServerConstants.PLAYER_SAVE_PATH = dir.path
        Rename.backups = { File(dir, "renames") }; Rename.hiscores = { File(dir, "hiscores.tsv") }
        StaffTools.path = { watch.path }
        // coins 1, an abyssal whip 2,000,000, a shark 1,000
        GoldWatch.prices = { mapOf(995 to 1, 4151 to 2_000_000, 385 to 1_000) }
        WorldPreset.forgetGrants()
        ticker.start()
    }

    @AfterEach fun back() {
        StaffTools.settle()
        ticking = false; ticker.join()
        ServerConstants.STAFF_TOOLS = false
        people.forEach { Repository.removePlayer(it) }
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration
        Characters.here = wasChars.first; Characters.rows = wasChars.second; Characters.forward = wasChars.third
        ServerConstants.PLAYER_SAVE_PATH = wasSaves
        Rename.backups = wasRename.first; Rename.hiscores = wasRename.second
        StaffTools.path = wasPath; GoldWatch.prices = wasPrices; AccountDesk.accounts = wasAccounts
        WorldPreset.forgetGrants()
        db.delete(); dir.deleteRecursively()
    }

    private fun account(name: String, rights: Int = 0): String {
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.rights = rights })
        return name
    }
    private fun owner(name: String = "boss"): String { account(name); Moderation.record(Moderation.By.OPERATOR, "owner", name, 1, ""); WorldPreset.forgetGrants(); return name }

    private val sessions = HashMap<String, String>()
    /** [name] signed in with two-factor, as staff beside other staff must be. */
    private fun twoFactor(name: String) {
        val secret = TwoFactorTest.unbase32(TwoFactor.begin(name, "test")!!.first)
        TwoFactor.confirm(name, TwoFactor.code(secret, System.currentTimeMillis() / 30_000))!!
        sessions[name] = WebSessions.issue(name)!!.also { TwoFactor.pass(it, name) }
    }
    private fun act(who: String, action: String, vararg fields: Pair<String, Any?>) = Staff.act(who, action, mapOf(*fields) + ("session" to sessions[who]))
    private fun ok(who: String, action: String, vararg fields: Pair<String, Any?>) = act(who, action, *fields).let { (s, b) -> assertEquals(200, s, "$action: $b"); b }
    private fun no(who: String, action: String, vararg fields: Pair<String, Any?>) = act(who, action, *fields).let { (s, b) -> assertEquals(400, s, "$action: $b"); b["why"].toString() }
    private fun logged(n: Int = 1) = Moderation.log(n).map { listOf(it["actor"], it["action"], it["target"], it["reason"]) }
    private fun player(name: String, bot: Boolean = false) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER, isBot = bot).also { people += it; if (it.details.uid == 0) it.details.accountInfo.uid = 900_001 }
    @Suppress("UNCHECKED_CAST") private fun Any?.maps() = this as List<Map<String, Any?>>
    @Suppress("UNCHECKED_CAST") private fun Any?.map() = this as Map<String, Any?>
    private fun box(vararg items: Item) = Container(28).also { c -> items.forEach { c.add(it) } }
    private fun moves() = StaffTools.db { c -> c.rows("SELECT kind, a_name, b_name, a_value, b_value FROM moves ORDER BY id") { listOf(it.getString(1), it.getString(2), it.getString(3), it.getLong(4), it.getLong(5)) } }

    // ---- the switch and the roles ----

    @Test fun offThereIsNothing() {
        ServerConstants.STAFF_TOOLS = false
        val boss = owner()
        for (action in StaffTools.ACTIONS.keys) assertEquals(404, act(boss, action).first, action)
        val (a, b) = player("off_a") to player("off_b")
        GoldWatch.passed("trade", a, b, box(Item(4151))); GoldWatch.coins(a.details.uid, "shops", 5_000_000, true); GoldWatch.snapshot(a); EconomyWatch.look(a); EconomyWatch.found(a, Item(4151))
        BotWatch.seen(Packet.TrackingMouseClick(a, 1, 1, false, 5))
        StaffTools.Hooks().let { it.login(a); it.tick(); it.logout(a); it.shutdown() }
        StaffTools.prune(); StaffTools.forget(a.details.uid)
        assertFalse(watch.exists(), "off makes no file")
    }

    @Test fun theBotWatchCanStartOffWhereTheRestIsOn() {
        val p = player("unwatched"); val uid = p.details.uid
        fun click() = BotWatch.seen(Packet.TrackingMouseClick(p, 200, 640, false, 20))
        ServerConstants.BOT_WATCH = false
        try {
            click()
            assertEquals(0, BotWatch.hand(uid).recent(0).size, "nothing of a click is kept")
            assertEquals(1, StaffTools.setting("gold"), "wealth is still recorded")
            StaffTools.choose(Moderation.By.OPERATOR, mapOf("bots" to 1)); click()
            assertEquals(1, BotWatch.hand(uid).recent(0).size, "an owner turns it on")
        } finally { ServerConstants.BOT_WATCH = true; BotWatch.forget(uid) }
    }

    @Test fun anAdministratorReadsAnOwnerSetsAndNobodyElseIsLetIn() {
        val admin = account("admin", 2); val mod = account("moddy", 1); val pleb = account("pleb"); val boss = owner()
        for ((action, a) in StaffTools.ACTIONS) if (a.need == 2) assertEquals(403 to "twofactor", act(admin, action).let { it.first to it.second["error"] }, "beside other staff only with two-factor")
        twoFactor(admin); twoFactor(boss)
        for ((action, a) in StaffTools.ACTIONS) {
            assertTrue(a.need >= 2, action)
            assertEquals(403, act(pleb, action).first, action); assertEquals(403, act(mod, action).first, action)
            if (a.need == 3) assertEquals(403, act(admin, action).first, action)
        }
        assertEquals(setOf("rename", "twofactor_reset", "delete_character", "tool_save"), StaffTools.ACTIONS.filter { it.value.need == 3 }.keys)
        for (action in listOf("attention", "botwatch", "gold", "economy", "tool_settings", "players")) { ok(admin, action); ok(boss, action) }
    }

    @Test fun theGameFindsItsHooks() {
        val hooks = StaffTools.Hooks::class.java
        assertTrue(java.lang.reflect.Modifier.isPublic(hooks.modifiers) && hooks.getConstructor() != null)
        assertTrue(listOf(core.api.LoginListener::class.java, core.api.LogoutListener::class.java, core.api.TickListener::class.java, core.api.ShutdownListener::class.java).all { it.isAssignableFrom(hooks) })
    }

    @Test fun settingsKeepToTheirBoundsAndAreLogged() {
        val boss = owner()
        assertEquals(3, StaffTools.setting("flag_points"))
        ok(boss, "tool_save", "settings" to mapOf("flag_points" to 5L, "big_move" to 2_000_000L))
        assertEquals(listOf(5, 2_000_000), listOf(StaffTools.setting("flag_points"), StaffTools.setting("big_move")))
        assertEquals(listOf(boss, "stafftools", "settings", "flag_points 3 to 5, big_move 1000000 to 2000000"), logged().single())
        for (bad in listOf(mapOf("flag_points" to 0L), mapOf("flag_points" to 1.5), mapOf("flag_points" to "9"), mapOf("nothing" to 1L), mapOf("keep_days" to 9_999_999_999L))) no(boss, "tool_save", "settings" to bad)
        assertEquals(5, StaffTools.setting("flag_points"))
        StaffTools.path = { watch.path } // opened anew
        assertEquals(5, StaffTools.setting("flag_points"), "saved")
    }

    // ---- hands ----

    /** [n] presses from [at], each what [press] says: its gap in twentieths of a second, x, y. */
    private fun hand(uid: Int, n: Int, now: Long, press: (Int) -> Triple<Int, Int, Int>): BotWatch.Hand {
        BotWatch.forget(uid)
        val h = BotWatch.hand(uid); val all = (0 until n).map(press)
        var at = now - all.sumOf { it.first } * BotWatch.UNIT.toLong()
        for ((gap, x, y) in all) { at += gap * BotWatch.UNIT; h.press(at, gap, x, y) }
        return h
    }
    private fun signs(h: BotWatch.Hand, now: Long) = BotWatch.judge(h, now).map { it.sign }

    @Test fun aPersonsClicksAreNoSign() {
        val now = System.currentTimeMillis(); val r = Random(530)
        // fishing, a bank and back, over and over: the same few places, never the same pixel and never the same wait
        repeat(20) { round ->
            val spots = listOf(400 to 300, 250 to 180, 600 to 420, 420 to 90)
            val h = hand(900 + round, 400, now) { i -> val (x, y) = spots[i % 4]; Triple(waits(r, 20.0), x + (r.nextGaussian() * 6).toInt(), y + (r.nextGaussian() * 6).toInt()) }
            assertEquals(emptyList<String>(), signs(h, now), "round $round")
        }
        // alchemy by hand: the mouse hardly moves, and the wait follows the spell
        val alch = hand(950, 390, now) { Triple(if (r.nextInt(12) == 0) 50 + r.nextInt(200) else 30 + r.nextInt(6), 640, 320) }
        assertEquals(listOf("spot"), signs(alch, now))
        assertTrue(BotWatch.points(BotWatch.judge(alch, now)) < StaffTools.setting("flag_points"), "one spot alone flags nobody")
        // too few to say
        assertEquals(emptyList<String>(), signs(hand(951, 40, now) { Triple(20, 5, 5) }, now))
    }

    @Test fun aScriptsClicksAre() {
        val now = System.currentTimeMillis(); val r = Random(530)
        val flagged = { h: BotWatch.Hand -> BotWatch.points(BotWatch.judge(h, now)) >= StaffTools.setting("flag_points") }
        val auto = hand(960, 400, now) { Triple(20 + r.nextInt(2), 640, 320) }
        assertEquals(listOf("steady", "spot"), signs(auto, now)); assertTrue(flagged(auto), "an auto clicker")
        val macro = hand(961, 300, now) { i -> Triple(10 + r.nextInt(40), 100 + 37 * (i % 7), 50 + 11 * (i % 7)) }
        assertTrue("pattern" in signs(macro, now)); assertTrue(flagged(macro), "a recorded round, its waits varied")
        // several minutes on end, more clicks than a hand makes
        val fast = hand(962, 800, now) { Triple(1, r.nextInt(700), r.nextInt(500)) }
        for (m in 1L..5L) repeat(300) { fast.press(now - m * MIN, 1, r.nextInt(700), r.nextInt(500)) }
        assertTrue("rapid" in signs(fast, now))
        BotWatch.forget(963); val packets = BotWatch.hand(963); repeat(90) { packets.action(now - (90 - it) * 6_000L) }
        assertEquals(listOf("no_clicks"), signs(packets, now)); assertTrue(flagged(packets), "no mouse at all")
        // the kind the crude signs miss: every place varied, every wait drawn between two bounds
        val smooth = hand(964, 400, now) { i -> Triple(16 + r.nextInt(12), 300 * (i % 3) + r.nextInt(40), 200 + r.nextInt(40)) }
        assertEquals(listOf("even_waits"), signs(smooth, now)); assertFalse(flagged(smooth), "alone it is only a hint")
    }

    /** A person's wait: most near [middle], some far longer (log-normal). */
    private fun waits(r: Random, middle: Double) = Math.exp(Math.log(middle) + r.nextGaussian() * 0.6).toInt().coerceAtLeast(2)

    private class Life(val hours: List<BotHabits.Hour>, val trained: List<BotHabits.Trained>, val sessions: List<BotHabits.Session>)
    /** The last [days] days of someone who on day d plays from minute .first for .second minutes; an hour's pace, waits and XP spread by [vary] (0.2: 20%). */
    private fun life(now: Long, days: Int, vary: Double, r: Random, plays: (Int) -> List<Pair<Int, Int>>): Life {
        val minutes = java.util.TreeMap<Long, Int>(); val sessions = ArrayList<BotHabits.Session>()
        val midnight = now / (24 * HOUR) * 24 * HOUR
        for (d in days downTo 0) for ((from, length) in plays(d)) {
            val start = midnight - d * 24 * HOUR + from * MIN; val end = minOf(start + length * MIN, now)
            if (end <= start) continue
            sessions += BotHabits.Session(start, end)
            for (m in start / MIN until end / MIN) minutes.merge(m / 60, 1, Int::plus)
        }
        fun by() = 1 + r.nextGaussian() * vary
        val hours = minutes.map { (h, m) -> BotHabits.Hour(h, minOf(60, m), (m * 12 * by()).toInt(), (m * 15 * by()).toInt(), (24 * by()).toInt(), (60 * by()).toInt()) }
        val trained = hours.filter { it.hour > now / HOUR - 24 }.map { BotHabits.Trained(it.hour, 10, (it.minutes * 700 * by()).toLong(), it.minutes) }
        return Life(hours, trained, sessions.filter { it.start > now - 7 * 24 * HOUR })
    }
    private fun habits(l: Life, now: Long) = BotHabits.judge(l.hours, l.trained, l.sessions, now)
    private val evening = 1_798_066_800_000L // 23:00 UTC

    @Test fun aScriptThatClicksLikeAPersonIsFlaggedByItsHours() {
        val r = Random(530); val now = evening
        // day and night, with a break of an hour and a half now and then
        val always = habits(life(now, 14, 0.02, r) { listOf(0 to 300, 390 to 400, 880 to 400) }, now)
        val shown = always.map { it.sign }
        for (sign in listOf("long_day", "long_week", "no_rest", "round_clock", "long_training", "same_pace", "same_xp")) assertTrue(sign in shown, "$sign: $shown")
        assertEquals(5, BotWatch.points(always), "the strongest of its hours and of its rhythm")
        // one that keeps to ten hours a day, begun and ended by a timer
        val timed = habits(life(now, 14, 0.02, r) { listOf(720 + r.nextInt(4) to 640) }, now)
        assertTrue(listOf("long_training", "same_pace", "timetable").all { s -> timed.any { it.sign == s } }, timed.map { it.text }.toString())
        assertTrue(BotWatch.points(timed) >= StaffTools.setting("flag_points"))
        // the same hours a person never kept before
        val taken = habits(life(now, 20, 0.2, r) { d -> listOf(if (d == 0) 240 to 300 else 1000 + r.nextInt(100) to 200) }, now)
        assertTrue("odd_hours" in taken.map { it.sign })
    }

    @Test fun aPersonWhoPlaysALotIsNot() {
        val r = Random(530); val now = evening; val flagged = ArrayList<String>()
        // three or four hours most evenings, and a holiday's: ten to thirteen hours a day, slept between, an hour's pace a fifth off the last's
        repeat(500) { n -> habits(life(now, 28, 0.2, r) { listOf(1000 + r.nextInt(150) to 120 + r.nextInt(150)) }, now).let { if (BotWatch.points(it) > 0) flagged += "evenings $n: ${it.map { s -> s.sign }}" } }
        assertTrue(flagged.size <= 10, "$flagged")
        flagged.clear()
        repeat(500) { n -> habits(life(now, 28, 0.2, r) { val start = 480 + r.nextInt(150); listOf(start to 200 + r.nextInt(100), start + 340 + r.nextInt(60) to 350 + r.nextInt(130)) }, now)
            .let { if (BotWatch.points(it) >= StaffTools.setting("flag_points")) flagged += "holiday $n: ${it.map { s -> s.sign }}" } }
        assertTrue(flagged.size <= 15, "$flagged")
    }

    @Test fun hoursAreKeptAsTheyArePlayed() {
        val uid = 985; BotWatch.forget(uid); val h = BotWatch.hand(uid); val now = evening
        for (m in 0L until 130) if (m !in 60L..100L) { // two sittings, forty minutes apart
            repeat(4) { h.press(now + m * MIN + it * 10_000, 100 + it, 5, 5) }; h.action(now + m * MIN)
            BotWatch.minute(uid, "keeper", "", now + (m + 1) * MIN, mapOf(10 to 50, 3 to 10))
        }
        assertEquals(listOf(listOf(60, 240, 60), listOf(29, 116, 29)), StaffTools.db { c -> c.rows("SELECT minutes, clicks, actions FROM activity WHERE uid = $uid ORDER BY hour") { listOf(it.getInt(1), it.getInt(2), it.getInt(3)) } }.let { l -> listOf(l[0], listOf(l.drop(1).sumOf { it[0] }, l.drop(1).sumOf { it[1] }, l.drop(1).sumOf { it[2] })) })
        assertEquals(89L * 50, StaffTools.db { c -> c.rows("SELECT SUM(xp) FROM training WHERE uid = $uid AND skill = 10") { it.getLong(1) } }.single())
        assertEquals(2, StaffTools.db { c -> c.rows("SELECT start FROM sessions WHERE uid = $uid") { it.getLong(1) } }.size)
        @Suppress("UNCHECKED_CAST") val week = BotHabits.week(uid, now + 3 * HOUR)["minutes"] as List<Int>
        assertEquals(168 to true, week.size to (week.sum() == 89))
        StaffTools.forget(uid)
        for (t in listOf("activity", "training", "sessions")) assertEquals(0, StaffTools.db { c -> c.rows("SELECT 1 FROM $t WHERE uid = $uid") { 1 } }.size, t)
    }

    @Test fun aLongSittingIsASignAndAPauseEndsIt() {
        val now = System.currentTimeMillis()
        BotWatch.forget(970); val h = BotWatch.hand(970)
        for (m in 7 * 60 downTo 0) h.action(now - m * MIN)
        assertTrue("no_break" in signs(h, now))
        BotWatch.forget(971); val rested = BotWatch.hand(971)
        for (m in 7 * 60 downTo 0) if (m !in 60..66) rested.action(now - m * MIN)
        assertFalse("no_break" in signs(rested, now))
    }

    @Test fun aFlagIsRaisedOnceAnsweredOnceAndThenQuiet() {
        val admin = account("admin", 2); val now = System.currentTimeMillis()
        hand(980, 400, now) { Triple(20, 640, 320) }
        repeat(3) { BotWatch.minute(980, "clicky", "3200, 3200, 0", now + it) }
        val flag = ok(admin, "botwatch")["open"].maps().single()
        assertEquals(listOf("clicky", 3, "3200, 3200, 0", 200), listOf(flag["name"], flag["points"], flag["place"], (flag["clicks"] as List<*>).size))
        assertEquals(listOf("Steady clicks", "Same spot"), flag["signs"].maps().map { it["label"] })
        no(admin, "botflag", "id" to flag["id"], "verdict" to "banned")
        ok(admin, "botflag", "id" to flag["id"], "verdict" to "cleared", "reason" to "watched them, a person")
        assertEquals(listOf(admin, "botflag", "clicky", "cleared: watched them, a person"), logged().single())
        no(admin, "botflag", "id" to flag["id"], "verdict" to "confirmed")
        BotWatch.minute(980, "clicky", "", now + 5)
        assertEquals(0, ok(admin, "botwatch")["open"].maps().size, "quiet after a clear")
        StaffTools.db { c -> c.createStatement().use { it.executeUpdate("UPDATE flags SET closed = ${now - 8 * 24 * HOUR}") } }
        BotWatch.minute(980, "clicky", "", now + 6)
        assertEquals(1, ok(admin, "botwatch")["open"].maps().size, "and flagged again after quiet_days")
        assertEquals(1, StaffTools.db { c -> c.rows("SELECT minutes FROM activity WHERE uid = 980") { it.getInt(1) } }.sum(), "a minute counts once")
    }

    @Test fun thePacketsAPersonSendsAreReadAndABotsAreNot() {
        val (p, bot) = player("handed") to player("scripted", bot = true)
        for (who in listOf(p, bot)) { BotWatch.forget(who.details.uid); repeat(3) { BotWatch.seen(Packet.TrackingMouseClick(who, 200, 640, false, 20)) }; BotWatch.seen(Packet.WorldspaceWalk(who, 3200, 3200, false)) }
        val seen = BotWatch.now(p.details.uid)
        assertEquals(listOf(3, 1), listOf(seen["clicks"], seen["actions"]))
        assertEquals(640 to 200, BotWatch.hand(p.details.uid).recent(0).last().let { it.x to it.y }, "the window's x and y")
        assertEquals(0, BotWatch.now(bot.details.uid)["clicks"])
    }

    // ---- gold ----

    @Test fun whatPassesBetweenPlayersIsKept() {
        val (a, b) = player("giver") to player("getter"); val bot = player("shopbot", bot = true); val bot2 = player("shopbot2", bot = true)
        bot.details.accountInfo.uid = -51; bot2.details.accountInfo.uid = -52 // as a bot's is (AIPlayer)
        GoldWatch.snapshot(a); GoldWatch.snapshot(b) // their logins
        GoldWatch.passed("trade", a, b, box(Item(4151)), box(Item(995, 100)))
        GoldWatch.picked("drop", a, b, listOf(Item(995, 50_000)))
        GoldWatch.passed("stake", a, b, box(Item(995, 20_000)))
        GoldWatch.picked("drop", a, b, listOf(Item(995, 9_999)))      // under keep_from
        GoldWatch.picked("drop", a, a, listOf(Item(995, 90_000)))     // their own
        GoldWatch.passed("trade", bot, bot2, box(Item(4151)))         // nobody's business
        GoldWatch.passed("trade", bot, b, box(Item(4151)))
        GoldWatch.sold(a.details.uid, b.details.uid, 385, 100, 5_000, 10)
        assertTrue(StaffTools.settle())
        assertEquals(listOf(listOf("trade", "giver", "getter", 2_000_000L, 100L), listOf("drop", "giver", "getter", 50_000L, 0L), listOf("stake", "giver", "getter", 20_000L, 0L),
            listOf("trade", "shopbot (bot)", "getter", 2_000_000L, 0L), listOf("exchange", "giver", "getter", 100_000L, 500_000L)), moves())

        val g = GoldWatch.of(b.details.uid, 7)
        assertEquals(2_000_000L + 50_000 + 20_000 + 2_000_000 + 100_000, g["got"]); assertEquals(100L + 500_000, g["gave"])
        val whip = g["moves"].maps().first { it["kind"] == "trade" && it["from"] == "giver" }
        assertEquals(listOf(true, true, ItemDefinition.forId(4151).name), listOf(whip["big"], whip["fromPlayer"], whip["gaveItems"].maps().single()["name"]))
        assertEquals(false, g["moves"].maps().first { it["from"] == "shopbot (bot)" }["fromPlayer"])
        assertEquals(listOf(100L, 500_000L, false, false), g["sales"].maps().single().let { listOf(it["amount"], it["coins"], it["sold"], it["bots"]) })
        assertEquals(499_990L, GoldWatch.of(a.details.uid, 7)["sales"].maps().single()["coins"], "a sale less its tax")

        val admin = account("admin", 2)
        val tab = ok(admin, "gold", "days" to 7L, "kind" to "trade", "least" to 1_000_000L)
        assertEquals(2, tab["moves"].maps().size)
        assertEquals("trade", ok(admin, "gold", "days" to 1L)["moves"].maps().first()["kind"], "the most one-sided first")
    }

    @Test fun theOverviewSaysWhoToLookAtAndWhyUntilStaffHave() {
        val admin = account("admin", 2); val (mule, farm, friend) = listOf("mule", "farm", "friend").map { n -> account(n); player(n).also { it.details.accountInfo = store.getAccountInfo(n) } }
        val uids = listOf(mule, farm, friend).mapIndexed { i, p -> (9001 + i).also { p.details.accountInfo.uid = it } }
        fun list() = ok(admin, "attention")["players"].maps()
        assertEquals(0, list().size, "nothing to look at says so")
        val now = System.currentTimeMillis()
        for (p in listOf(mule, farm, friend)) GoldWatch.snapshot(p)
        // a flagged player hands what it makes to another; two friends swap like for like
        hand(uids[1], 400, now) { Triple(20, 640, 320) }; BotWatch.minute(uids[1], "farm", "", now)
        repeat(3) { GoldWatch.passed("trade", farm, mule, box(Item(995, 1_000_000))) }
        GoldWatch.passed("trade", friend, mule, box(Item(4151)), box(Item(995, 1_950_000)))
        val seen = list()
        assertEquals(listOf("farm", "mule"), seen.map { it["name"] })
        assertEquals(3, ok(admin, "attention")["played"], "one whose clicks are not recorded played too")
        assertEquals(listOf("Plays like a bot", "Passes wealth on"), seen[0]["reasons"].maps().map { it["label"] }); assertEquals(true, seen[0]["first"])
        assertTrue(seen[0]["flag"].map().containsKey("week"))
        val given = seen[1]["reasons"].maps().single()
        assertEquals(listOf("Was given wealth", "3.0M more than went back, in 3 goes, from", listOf("farm")), listOf(given["label"], given["text"], given["players"]))

        // wealth from nowhere
        StaffTools.settle(); Thread.sleep(3)
        GoldWatch.keep(uids[2], "friend", System.currentTimeMillis(), mapOf("bank" to listOf(4151 to 8)), "{}")
        assertEquals(listOf("farm", "mule"), list().map { it["name"] }, "a good week alone is no reason")
        GoldWatch.keep(uids[2], "friend", System.currentTimeMillis(), mapOf("bank" to listOf(4151 to 80)), "{}")
        assertEquals("Grew without a clear source", list().single { it["name"] == "friend" }["reasons"].maps().single()["label"])
        ok(admin, "handled", "target" to "farm", "reason" to "spoke to them"); ok(admin, "handled", "target" to "mule"); ok(admin, "handled", "target" to "friend")
        assertEquals(listOf(admin, "handled", "farm", "nothing wrong, bot flag cleared: spoke to them"), logged(3).last())
        assertEquals(0, list().size); assertEquals(0, BotWatch.open().size)
        Thread.sleep(3); GoldWatch.passed("trade", farm, mule, box(Item(995, 10_000_000)))
        assertEquals(listOf("mule"), list().map { it["name"] }, "something new brings it back")
    }

    /** What honest play does all the time lists nobody; the same gift from one who is flagged, or ten times it, does. */
    @Test fun aGiftAloneListsNobody() {
        val admin = account("admin", 2); val (a, b, c) = Triple(player("alfa"), player("bravo"), player("carol"))
        listOf(a, b, c).forEachIndexed { i, p -> p.details.accountInfo.uid = 9201 + i; GoldWatch.snapshot(p) }
        fun list() = ok(admin, "attention")["players"].maps().map { it["name"] }
        GoldWatch.passed("trade", a, b, box(Item(995, 3_000_000)))
        assertEquals(emptyList<Any?>(), list())
        GoldWatch.passed("trade", a, c, box(Item(995, 10_000_000)))
        assertEquals(listOf<Any?>("carol"), list())
    }

    /** The house's own (its residents, the models that play the Bench) are no players: none of theirs is kept, and what passes to or from one is a bot's. */
    @Test fun whatTheHousePlaysIsNobodysPlay() {
        val admin = account("admin", 2); val now = System.currentTimeMillis()
        val (ours, zan) = player("anchor_bot") to player("zander"); ours.details.accountInfo.uid = 9101; zan.details.accountInfo.uid = 9102
        // recorded while it was taken for a player
        for ((at, whips) in listOf(now - HOUR to 0, now to 50)) GoldWatch.keep(9101, "anchor_bot", at, mapOf("bank" to listOf(4151 to whips)), "{}")
        EconomyWatch.keep(9101, "anchor_bot", now, listOf(4151 to 50)); GoldWatch.keep(9102, "zander", now, emptyMap(), "{}")
        StaffTools.db { c -> c.put("INSERT INTO moves(time, kind, a, a_name, b, b_name, a_value, b_value, a_items, b_items) VALUES (?, 'trade', 9101, 'anchor_bot', 9102, 'zander', 30000000, 0, '[]', '[]')", now) }
        assertTrue("anchor_bot" in ok(admin, "attention")["players"].maps().map { it["name"] })

        StaffTools.tidy()
        val card = ok(admin, "attention")["players"].maps().single()
        assertEquals("zander" to listOf("anchor_bot (bot)"), card["name"] to card["reasons"].maps().single()["players"], "what a player was given by it stays")
        assertEquals(listOf("zander"), GoldWatch.view(7, "", 0)["richest"].maps().map { it["name"] })
        assertEquals(listOf("trade"), moves().map { it[0] }); assertEquals(1, ok(admin, "attention")["played"])

        // and from its login on nothing is
        val hooks = StaffTools.Hooks(); hooks.login(ours); hooks.login(zan)
        ours.inventory.add(Item(4151)); hooks.logout(ours)
        platform.market.CoinFlow.into(ours, "alchemy", 7_000); GoldWatch.sold(9101, 9102, 4151, 1, 2_000_000, 0); GoldWatch.passed("trade", ours, zan, box(Item(4151)))
        assertEquals(listOf("zander"), GoldWatch.view(7, "", 0)["richest"].maps().map { it["name"] })
        assertEquals(emptyList<Any>(), GoldWatch.of(9101, 7)["income"].map()["in"]); assertEquals(true, GoldWatch.of(9102, 7)["sales"].maps().single()["bots"])
        assertEquals(listOf(listOf<Any>("trade", "anchor_bot (bot)", "zander", 30_000_000L, 0L), listOf<Any>("trade", "anchor_bot (bot)", "zander", 2_000_000L, 0L)), moves())
    }

    /** A kit lent for a fight is not its wearer's wealth, and the world's owner need not be told to look at their own characters. */
    @Test fun aLentKitIsNoWealthAndTheOwnersOwnAreNoNews() {
        val boss = owner(); val p = player("fighter"); GoldWatch.snapshot(p); StaffTools.settle()
        p.setAttribute("/save:rl:seat", "{}"); p.inventory.add(Item(4151, 1)); p.bankPrimary.add(Item(4151, 60))
        GoldWatch.snapshot(p); StaffTools.settle()
        assertEquals(emptyList<Any>(), moves())
        p.removeAttribute("rl:seat")
        GoldWatch.snapshot(p); StaffTools.settle()
        assertEquals(listOf("fighter"), ok(boss, "attention")["players"].maps().map { it["name"] })
        account("fighter"); assertNull(McpTokens.link(boss, "fighter"))
        assertEquals(emptyList<Any>(), ok(boss, "attention")["players"].maps())
        assertEquals(1, GoldWatch.view(7, "", 0)["risen"].maps().size, "the Gold tab has them")
    }

    @Test fun coinsAreBookedBySourceAndNetWorthByPlace() {
        val p = player("earner"); val uid = p.details.uid
        platform.market.CoinFlow.into(p, "alchemy", 7_000); platform.market.CoinFlow.into(p, "alchemy", 3_000); platform.market.CoinFlow.outOf(p, "repairs", 400)
        val income = GoldWatch.of(uid, 1)["income"].map()
        assertEquals(listOf("alchemy" to 10_000L), income["in"].maps().map { it["source"] to it["amount"] }); assertEquals(listOf("repairs" to 400L), income["out"].maps().map { it["source"] to it["amount"] })

        p.inventory.add(Item(995, 1_000)); p.bankPrimary.add(Item(385, 10)); p.bankSecondary.add(Item(995, 500))
        GoldWatch.snapshot(p); assertTrue(StaffTools.settle())
        p.bankPrimary.add(Item(4151, 3))
        GoldWatch.snapshot(p); assertTrue(StaffTools.settle())
        val held = GoldWatch.of(uid, 7)["held"].map()
        assertEquals(6_011_500L, held["total"]); assertEquals(1_500L, held["coins"])
        assertEquals(listOf(6_010_500L, 1_000L, 0L, 0L), listOf("bank", "carried", "worn", "exchange").map { (held["places"].map()[it] as Number).toLong() })
        assertEquals(4151, held["top"].maps().first()["id"])
        assertTrue(moves().any { it[0] == "rise" && it[2] == "earner" && it[3] == 6_000_000L }, "a rise nothing explains is a movement: ${moves()}")
        val row = GoldWatch.view(7, "", 0)["risen"].maps().single { it["name"] == "earner" }
        assertEquals(6_011_500L, row["change"], "from the first look, when it had nothing")
        assertEquals(6_011_500L, GoldWatch.of(uid, 7)["change"])
    }

    @Test fun anOfferHoldsWhatIsNotYetSoldOrSpent() {
        val uid = 777_001
        GEDB.run { c -> c.createStatement().use { s ->
            fun offer(slot: Int, item: Int, total: Int, done: Int, price: Int, state: Int, sale: Int, box: String) =
                s.executeUpdate("INSERT INTO player_offers(player_uid, item_id, amount_total, amount_complete, offered_value, time_stamp, offer_state, is_sale, withdraw_items, slot_index, total_coin_xc) VALUES ($uid, $item, $total, $done, $price, 1, $state, $sale, '$box', $slot, 0)")
            offer(0, 385, 10, 4, 900, 3, 1, "0,995,3600:"); offer(1, 385, 10, 4, 900, 3, 0, "0,385,4:"); offer(2, 385, 10, 0, 900, 2, 0, "0,995,9000:"); offer(3, 4151, 5, 0, 1, 6, 1, "")
        } }
        try {
            assertEquals(listOf(listOf(995 to 3600, 385 to 6), listOf(385 to 4, 995 to 5400), listOf(995 to 9000)), GoldWatch.offers(uid).map { it.held }, "a cleared offer holds nothing")
        } finally { GEDB.run { c -> c.createStatement().use { it.executeUpdate("DELETE FROM player_offers WHERE player_uid = $uid") } } }
    }

    @Test fun oldRecordsAreDroppedAndADeletedCharactersAtOnce() {
        val (a, b) = player("leaver_a") to player("stayer_b"); val now = System.currentTimeMillis()
        GoldWatch.passed("trade", a, b, box(Item(4151))); GoldWatch.snapshot(a); GoldWatch.snapshot(b); GoldWatch.coins(a.details.uid, "shops", 5, true); GoldWatch.flush()
        assertTrue(StaffTools.settle())
        assertEquals(0, StaffTools.prune(now)); assertTrue(StaffTools.prune(now + 31 * 24 * HOUR) >= 4)
        assertEquals(emptyList<Any>(), moves())
        GoldWatch.passed("trade", a, b, box(Item(4151)))
        StaffTools.forget(a.details.uid)
        assertEquals(emptyList<Any>(), moves())
        assertEquals(listOf(b.details.uid), StaffTools.db { c -> c.rows("SELECT uid FROM holdings") { it.getInt(1) } })
    }

    // ---- accounts ----

    @Test fun theListFindsAccountsAndTakesNoTricks() {
        DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
            c.createStatement().use { s ->
                s.executeUpdate("CREATE TABLE members(username TEXT, UID INTEGER, rights INTEGER, joined_date TIMESTAMP, lastLogin INTEGER, muteTime INTEGER, banTime INTEGER, online INTEGER, lastGameIp TEXT, lastActive TIMESTAMP)")
                val later = System.currentTimeMillis() + HOUR
                s.executeUpdate("INSERT INTO members VALUES ('mr_a', 1, 0, 1000, 30, 0, 0, 1, '203.0.113.9', 1), ('mrxa', 2, 1, 3000, 20, $later, 0, 0, NULL, 1), ('zed', 3, 2, 2000, 0, 0, $later, 0, '', 15), " +
                    "('mr_boss', 4, 2, 500, 40, 0, 0, 1, '203.0.113.50', 1), ('mr_bot', 5, 0, 600, 50, 0, 0, 1, 'agent', 1), ('mr_test', 6, 0, 700, 60, 0, 0, 0, '203.0.113.50', 1), ('mr_new', 7, 0, 4000, 0, 0, 0, 0, '127.0.0.1', 12)")
            }
            fun rows(find: String, show: String) = AccountDesk.read(c, find, show, setOf("mr_boss"))
            fun names(find: String, show: String) = rows(find, show).map { it.name }
            // the last login first; before one was kept, the account's last change stands for it
            assertEquals(listOf("mr_a", "mrxa", "zed", "mr_new"), names("", "")); assertEquals(listOf(30L, 20L, 15L, 12L), rows("", "").map { it.lastLogin })
            assertEquals(listOf("mr_a"), names("Mr A", "")); assertEquals(listOf("mr_new", "mrxa", "zed", "mr_a"), names("", "new"))
            assertEquals(listOf("mr_a"), names("", "online")); assertEquals(listOf("mrxa"), names("", "muted")); assertEquals(listOf("zed"), names("", "banned")); assertEquals(setOf("zed", "mrxa", "mr_boss"), names("", "staff").toSet())
            // ours: a staff account's characters, what its home plays and what the operator's agents play; a name looked for finds them too
            assertEquals(listOf("mr_boss" to "staff", "mr_test" to "home", "mr_bot" to "bot"), rows("", "ours").map { it.name to it.ours })
            assertEquals(listOf("bot"), rows("mr bot", "").map { it.ours }); assertEquals(listOf(null), rows("mr a", "").map { it.ours })
            assertEquals(6, AccountDesk.read(c, "", "", emptySet()).size, "with no staff only the agents' are ours")
            assertEquals(7, names("%' OR '1'='1", "").size.let { 7 - it }, "a quote is no way in")
            org.junit.jupiter.api.Assertions.assertThrows(Moderation.Refused::class.java) { names("", "1=1") }
        }
        val admin = account("admin", 2)
        AccountDesk.accounts = { _, _ -> listOf(AccountDesk.Row("zed", 3, 2, 2000, 10, 0, 5, false), AccountDesk.Row("anchor_bot", 8, 0, 2000, 0, 0, 0, false)) }
        val row = ok(admin, "players")["accounts"].maps().single()
        assertEquals(listOf("zed", "administrator", null, "1970-01-01T00:00:02Z"), listOf(row["name"], row["role"], row["banned"], row["created"]))
        assertEquals(listOf(null, "bot"), ok(admin, "players", "find" to "e")["accounts"].maps().map { it["ours"] }, "one of the house's that never played is a bot too")
    }

    @Test fun aPlayersPageHasNoSecretAndTheLookIsLogged() {
        val admin = account("admin", 2); val zan = account("zander")
        val session = WebSessions.issue(zan)!!
        val page = ok(admin, "player", "target" to "Zander", "days" to 7L)
        assertEquals("zander", page["account"]); assertEquals(false, page["here"])
        assertTrue(page["bot"].map().containsKey("signs") && page["gold"].map().containsKey("income"))
        assertEquals("lookup", logged().single()[1])
        val text = StaffTools.json(page)
        for (secret in listOf(store.getAccountInfo(zan).password, session, "hunter22")) assertFalse(secret in text)
        no(admin, "player", "target" to "ghost")
        ok(admin, "note", "target" to zan, "reason" to "asked about bots"); assertEquals(listOf(admin, "note", zan, "asked about bots"), logged().single())
        no(admin, "note", "target" to zan, "reason" to " ")
    }

    @Test fun nobodyActsOnTheirOwnRankOrHigher() {
        val admin = account("admin", 2); val other = account("other", 2); val boss = owner(); val zan = account("zander")
        twoFactor(admin); twoFactor(boss)
        for (who in listOf(other, boss)) { no(admin, "signout", "target" to who); no(admin, "sendhome", "target" to who); no(admin, "ipban", "target" to who, "duration" to "2d") }
        no(boss, "twofactor_reset", "target" to other); no(boss, "delete_character", "target" to other, "confirm" to other, "reason" to "x")
        val session = WebSessions.issue(zan)!!
        assertEquals(zan, WebSessions.account(session))
        ok(admin, "signout", "target" to zan, "reason" to "lost laptop")
        assertNull(WebSessions.account(session)); assertEquals(listOf(admin, "signout", zan, "lost laptop"), logged().single { it[1] == "signout" })
    }

    @Test fun anOwnerRenamesAndDeletesACharacter() {
        val boss = owner(); val old = account("oldname"); account("taken"); Characters.seen(old, 6)
        val save = File(dir, "oldname.json").also { it.writeText("{}") }
        no(boss, "rename", "target" to old, "name" to "taken"); no(boss, "rename", "target" to old, "name" to "../x")
        GoldWatch.keep(1234, old, System.currentTimeMillis(), emptyMap(), "{}")
        ok(boss, "rename", "target" to old, "name" to "New Name", "reason" to "asked")
        assertEquals(listOf("new_name"), StaffTools.db { c -> c.rows("SELECT name FROM holdings") { it.getString(1) } })
        assertTrue(store.checkUsernameTaken("new_name")); assertFalse(save.exists()); assertTrue(File(dir, "new_name.json").exists())
        assertEquals(setOf("to new_name: asked", "was oldname: asked"), logged(2).map { it[3] }.toSet())

        no(boss, "delete_character", "target" to "new_name", "confirm" to "new_nam", "reason" to "asked"); no(boss, "delete_character", "target" to "new_name", "confirm" to "new_name")
        ok(boss, "delete_character", "target" to "new_name", "confirm" to "New Name", "reason" to "asked")
        assertFalse(File(dir, "new_name.json").exists()); assertTrue(store.checkUsernameTaken("new_name"), "its login stands")
    }

    @Test fun anAddressIsBannedAndAPlayerSentHome() {
        val admin = account("admin", 2); val zan = account("zander")
        store.getAccountInfo(zan).lastUsedIp = "203.0.113.50"
        ok(admin, "ipban", "target" to zan, "duration" to "2d", "reason" to "bots")
        assertEquals(true, ok(admin, "alts", "target" to zan)["addressBanned"])
        assertEquals(listOf(admin, "ipban", "203.0.113.50", "bots"), logged(4).single { it[1] == "ipban" })
        // the test's store does not search by address, as the database does
        Auth.storageProvider = object : AccountStorageProvider by store { override fun getUsernamesWithIP(ip: String) = listOf(zan, admin).filter { store.getAccountInfo(it).lastUsedIp == ip } }
        store.getAccountInfo(admin).lastUsedIp = "203.0.113.51"; store.getAccountInfo(zan).lastUsedIp = "203.0.113.51"
        for (who in listOf(zan, "203.0.113.51")) assertTrue("staff" in no(admin, "ipban", "target" to who, "duration" to "2d"), "never an address staff play from")
        store.getAccountInfo(zan).lastUsedIp = "203.0.113.50"
        ok(admin, "unipban", "target" to "203.0.113.50"); assertEquals(false, ok(admin, "alts", "target" to zan)["addressBanned"])
        no(admin, "sendhome", "target" to zan)
        val p = player("zander"); p.location = core.game.world.map.Location.create(2500, 3500, 0)
        ok(admin, "sendhome", "target" to zan)
        assertEquals(ServerConstants.HOME_LOCATION, p.properties.teleportLocation)
        val boss = owner(); twoFactor(boss)
        no(boss, "twofactor_reset", "target" to zan)
        twoFactor(zan); assertTrue(TwoFactor.on(zan)); ok(boss, "twofactor_reset", "target" to zan)
        assertFalse(TwoFactor.on(zan))
    }

    // ---- the Economy tab: each cheat done by its result, things put straight in or left behind ----

    private fun economy(who: String = "boss") = ok(who, "economy", "days" to 7L)
    private fun events(e: Map<String, Any?> = economy()) = e["events"].maps().map { it["label"] to it["name"] }
    private fun look(vararg p: Player) { p.forEach { EconomyWatch.look(it) }; StaffTools.settle() }
    /** [name] on file with [items] in the pack. */
    private fun known(name: String, vararg items: Item) = player(name).also { p -> items.forEach { p.inventory.add(it) }; look(p) }
    private val nowhere = "Coins from nowhere"; private val items = "Items from nowhere"; private val fast = "Gained too fast"

    @Test fun whatNothingExplainsIsListedWorstFirstAndClearedByStaff() {
        owner()
        assertEquals(emptyList<Any>(), economy()["events"], "nothing yet")
        val (a, b, c) = Triple(known("dupe_a", Item(995, 100)), known("dupe_b"), known("dupe_c"))
        assertEquals(emptyList<Any>(), events(), "a first look is only where the count starts")
        a.inventory.add(Item(995, 3_000_000)); b.inventory.add(Item(4151, 1)); b.bank.add(Item(4151, 3)); c.inventory.add(Item(385, 5)); look(a, b, c)
        val e = economy()
        assertEquals(listOf(items to "dupe_b", nowhere to "dupe_a"), events(e))
        val (whips, coins) = e["events"].maps()
        assertEquals(listOf(8_000_000L, 4L, 3_000_000L), listOf(whips["amount"], whips["items"].maps().single()["amount"], coins["amount"]))
        assertEquals(setOf("dupe_a", "dupe_b"), e["nowhere"].maps().map { it["name"] }.toSet(), "five sharks are not worth a line")
        assertEquals(listOf("dupe_b", "dupe_a"), ok("boss", "attention")["players"].maps().map { it["name"] }, "and on the Overview, first")
        account("dupe_b"); StaffTools.db { c -> c.put("UPDATE nowhere SET uid = ? WHERE uid = ?", store.getAccountInfo("dupe_b").uid, b.details.uid) }
        Thread.sleep(5); ok("boss", "handled", "target" to "dupe_b")
        assertEquals(listOf(nowhere to "dupe_a"), events())
        look(a); assertEquals(listOf(nowhere to "dupe_a"), events(), "counted once")
    }

    @Test fun aTradeWhoseGiverKeepsTheirThingsShowsAndAnHonestOneDoesNot() {
        owner()
        val (a, b) = known("giver", Item(4151), Item(995, 5_000_000)) to known("taker")
        a.inventory.remove(Item(4151)); b.inventory.add(Item(4151)); GoldWatch.passed("trade", a, b, box(Item(4151)), box()); look(a, b)
        assertEquals(emptyList<Any>(), events())
        // the coins are the other's too, and the giver's save comes back from before
        b.inventory.add(Item(995, 5_000_000)); GoldWatch.passed("trade", a, b, box(Item(995, 5_000_000)), box()); look(a, b)
        assertEquals(listOf(nowhere to "giver"), events())
    }

    @Test fun aDropPickedUpAgainIsNothingAndOneStillInThePackIsSomething() {
        owner()
        val (a, b) = known("dropper", Item(4151)) to known("keeper", Item(4151))
        for (p in listOf(a, b)) { EconomyWatch.passed(p, 4151, -1) } // dropped
        a.inventory.remove(Item(4151)); look(a, b)
        a.inventory.add(Item(4151)); EconomyWatch.passed(a, 4151, 1); look(a) // picked up
        assertEquals(listOf(items to "keeper"), events())
    }

    @Test fun anExchangeOfferCollectedTwiceShows() {
        owner()
        val (a, b) = known("once", Item(4151)) to known("twice", Item(4151))
        for (p in listOf(a, b)) {
            p.inventory.remove(Item(4151)); EconomyWatch.collected(p, 4151, -1)
            GoldWatch.sold(p.details.uid, null, 4151, 1, 2_000_000, 0)
            repeat(if (p === b) 2 else 1) { p.inventory.add(Item(995, 2_000_000)); EconomyWatch.collected(p, 995, 2_000_000) }
        }
        look(a, b)
        assertEquals(listOf("The exchange paid out too much" to "twice"), events())
    }

    @Test fun aShopLoopIsTooFastAndAHeavyBotterIsNot() {
        owner()
        val (looper, botter) = known("looper") to known("botter")
        looper.inventory.add(Item(995, 30_000_000)); platform.market.CoinFlow.into(looper, "shops", 30_000_000); look(looper)
        val now = System.currentTimeMillis()
        StaffTools.db { c -> for (h in 1L..160L) c.put("INSERT INTO pace VALUES (?, ?, ?)", botter.details.uid, now / HOUR - h, 1_500_000L) } // a week without sleep
        botter.inventory.add(Item(385, 5)); EconomyWatch.found(botter, Item(385, 5)); look(botter)
        val e = economy()
        assertEquals(listOf(fast to "looper"), events(e))
        assertEquals(1_500_000L, e["pace"])
        assertEquals(listOf("looper", "botter"), e["fastest"].maps().map { it["name"] })
    }

    @Test fun luckGiftsAndMendedThingsAreNoSigns() {
        owner()
        GoldWatch.prices = { mapOf(995 to 1, 4151 to 30_000_000, 4708 to 9_000_000, 4860 to 8_000_000) }
        val (lucky, given, mender) = Triple(known("lucky"), known("given"), known("mender", Item(4860)))
        lucky.inventory.add(Item(4151)); EconomyWatch.found(lucky, Item(4151))
        given.inventory.add(Item(4151)); EconomyWatch.passed(given, 4151, 1)
        mender.inventory.remove(Item(4860)); mender.inventory.add(Item(4708)) // worn away, and whole again
        look(lucky, given, mender)
        assertEquals(emptyList<Any>(), events())
    }

    @Test fun staffToolsAndBotsAreKeptApart() {
        owner()
        val staff = known("spawner").also { it.details.rights = Rights.ADMINISTRATOR }; val tested = known("tested"); val bot = player("robot", bot = true)
        staff.inventory.add(Item(4151)); tested.inventory.add(Item(4151)); bot.inventory.add(Item(4151))
        EconomyWatch.look(tested, given = true); look(staff, bot); bot.bank.add(Item(4151)); look(bot)
        val e = economy()
        assertEquals(emptyList<Any>(), events(e))
        assertEquals(setOf(items to "spawner", "Set by a test tool" to "tested"), e["staff"].maps().map { it["label"] to it["name"] }.toSet())
    }

    @Test fun aSourceFarAboveItsUsualHourIsNamed() {
        owner()
        val p = known("grinder"); GoldWatch.snapshot(p); StaffTools.settle()
        val hour = System.currentTimeMillis() / HOUR
        StaffTools.db { c -> for (h in 1L..20L) c.put("INSERT INTO income VALUES (?, ?, 'in:shops', 100000)", p.details.uid, hour - h) }
        assertEquals(emptyList<Any>(), events())
        StaffTools.db { c -> c.put("INSERT INTO income VALUES (?, ?, 'in:shops', 40000000)", p.details.uid, hour) }
        val e = economy()["events"].maps().single()
        assertEquals(listOf("in:shops", 40_000_000L, listOf("grinder")), listOf(e["label"], e["amount"], e["players"]))
    }

    @Test fun theWorldsCountOfAnItemJumpsAndAgeAndForgettingEmptyTheTables() {
        owner()
        val p = known("holder", Item(4151)); GoldWatch.snapshot(p); StaffTools.settle()
        val now = System.currentTimeMillis(); val day = now / (24 * HOUR)
        EconomyWatch.world(now)
        StaffTools.db { c -> c.put("INSERT INTO rares VALUES (?, 4151, 4, 0)", day - 1); c.put("UPDATE rares SET n = 9, fresh = 1 WHERE day = ?", day); c.put("INSERT INTO rares VALUES (1, 4151, 1, 0)"); c.put("INSERT INTO nowhere(uid, time) VALUES (1, 1)") }
        val e = economy(); val whip = e["rares"].maps().single()
        assertEquals(listOf(9L, 4L, true), listOf(whip["now"], whip["rise"], whip["jump"]), "one of the five came with a player first seen")
        assertEquals(1, (e["line"] as List<*>).size)
        StaffTools.prune(); StaffTools.forget(p.details.uid); StaffTools.settle()
        fun count(t: String) = StaffTools.db { c -> c.rows("SELECT COUNT(*) FROM $t") { it.getInt(1) }.single() }
        assertEquals(listOf(2, 0, 0, 0), listOf("rares", "nowhere", "looks", "dear").map(::count))
    }

    @Test fun recordingOffForgetsTheLastLook() {
        val boss = owner(); val p = known("away")
        ok(boss, "tool_save", "settings" to mapOf("gold" to 0L)); StaffTools.settle()
        p.inventory.add(Item(995, 9_000_000)); look(p)
        ok(boss, "tool_save", "settings" to mapOf("gold" to 1L)); look(p)
        assertEquals(emptyList<Any>(), events())
    }

    @Test fun anOpenTradeWaitsAndTheRealDropAndPickupAreTold() {
        owner()
        val p = known("trader", Item(4151))
        core.game.node.entity.player.link.request.trade.TradeModule.extend(p, player("trade_other"))
        p.inventory.remove(Item(4151)); look(p) // in the trade's window
        p.removeExtension(core.game.node.entity.player.link.request.trade.TradeModule::class.java)
        p.inventory.add(Item(4151)); look(p) // declined
        assertEquals(emptyList<Any>(), events())
        val ground = core.game.node.item.GroundItemManager.create(Item(4151), p.location, p).also { it.belongings = true }
        p.inventory.remove(Item(4151)); EconomyWatch.passed(p, 4151, -1); look(p)
        assertTrue(core.game.global.action.PickupHandler.take(p, ground)); look(p)
        assertTrue(p.inventory.contains(4151, 1)); assertEquals(emptyList<Any>(), events())
    }

    @Test fun signedOutAndAPlainPlayerGetNothingOfTheEconomy() {
        owner(); val pleb = account("pleb2")
        for ((who, body) in listOf(pleb to act(pleb, "economy", "days" to 7L), "" to act("", "economy", "days" to 7L))) {
            assertEquals(403, body.first, who); assertFalse(body.second.keys.any { it in setOf("events", "nowhere", "total", "fastest") }, who)
        }
    }
}

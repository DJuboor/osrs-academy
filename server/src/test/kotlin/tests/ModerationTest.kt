package tests

import MockPlayer
import MockSession
import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.game.node.entity.player.info.PlayerDetails
import core.game.node.entity.player.info.Rights
import core.game.system.command.CommandMapping
import core.game.system.command.CommandSystem
import core.game.system.command.Privilege
import core.game.system.command.sets.ModerationCommandSet
import core.game.world.GameWorld
import core.net.IoSession
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import core.net.registry.AccountRegister
import core.storage.AccountStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Access
import platform.live.ChatFilter
import platform.live.Lines
import platform.live.Live
import platform.live.Moderation
import platform.live.Moderation.By
import platform.live.Reports
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.sql.DriverManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Moderation of a public world (platform.live.Moderation, ChatFilter): mutes,
 * bans, address bans, Report Abuse, the chat filter and flood limit, who may do what, and the log of it. The world here
 * is set as a public one: not a dev world, player_commands off.
 */
class ModerationTest {
    companion object {
        init { TestUtils.preTestSetup(); ModerationCommandSet().defineCommands() }
        val served: Unit by lazy { Live.register(); Mcp.start(0) }
        private var n = 0
    }

    /** The accounts as the database keeps them, with the query ::alts and the login alert use. */
    private class Store : AccountStorageProvider {
        val rows = ConcurrentHashMap<String, UserAccountInfo>()
        override fun checkUsernameTaken(username: String) = rows.containsKey(username.lowercase())
        override fun getAccountInfo(username: String) = rows[username.lowercase()] ?: UserAccountInfo.createDefault()
        override fun getUsernamesWithIP(ip: String) = rows.values.filter { it.lastUsedIp == ip }.map { it.username }
        override fun store(info: UserAccountInfo) { info.uid = info.username.hashCode(); rows[info.username] = info }
        override fun update(info: UserAccountInfo) { rows[info.username] = info }
        override fun remove(info: UserAccountInfo) { rows.remove(info.username) }
        override fun getOnlineFriends(username: String) = emptyList<String>()
    }

    /** A client's connection from [address]; [closed] once the world has dropped it. */
    private class Remote(address: String) : IoSession(null, null, address) {
        var closed = false
        private val isaac = ISAACPair(ISAACCipher(intArrayOf(0)), ISAACCipher(intArrayOf(0)))
        override fun getIsaacPair() = isaac
        override fun write(context: Any?, instant: Boolean) {}
        override fun queue(buffer: ByteBuffer?) {}
        override fun write() {}
        override fun disconnect() { closed = true }
    }

    private val store = Store()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val db = File.createTempFile("moderation", ".db")
    private val reports = File.createTempFile("reports", ".jsonl").also { it.delete() }
    private val wasDev = GameWorld.settings!!.isDevMode
    private val wasCommands = ServerConstants.PLAYER_COMMANDS
    private val wasReports = Reports.file

    @BeforeEach fun aPublicWorld() {
        Auth.storageProvider = store
        Auth.authenticator = auth
        Moderation.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Reports.file = { reports }
        GameWorld.settings!!.isDevMode = false
        ServerConstants.PLAYER_COMMANDS = false
    }

    @AfterEach fun back() {
        GameWorld.settings!!.isDevMode = wasDev
        ServerConstants.PLAYER_COMMANDS = wasCommands
        Reports.file = wasReports
        db.delete(); reports.delete()
    }

    /** An account with a password, logged in; each test's names are its own. */
    private fun player(name: String, rights: Rights = Rights.REGULAR_PLAYER, from: String? = null): MockPlayer {
        val key = "${name}${n++}"
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = key; it.password = "hunter22" })
        val p = TestUtils.getMockPlayer(key, rights = Rights.REGULAR_PLAYER)
        p.details.accountInfo = store.getAccountInfo(key)
        p.details.rights = rights
        if (from != null) { p.details.session = Remote(from); p.details.accountInfo.lastUsedIp = from }
        store.update(p.details.accountInfo)
        return p
    }

    private fun command(p: MockPlayer, line: String) = CommandSystem.commandSystem.parse(p, line)
    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
    private fun say(p: MockPlayer, text: String) { PacketProcessor.enqueue(Packet.ChatMessage(p, 0, text)); TestUtils.advanceTicks(1) }
    private fun pm(p: MockPlayer, to: MockPlayer, text: String) { PacketProcessor.enqueue(Packet.PrivateMessage(p, to.name, text)); TestUtils.advanceTicks(1) }
    private fun heard(p: MockPlayer) = Lines.since(0).filter { it["kind"] == "public" && it["who"] == p.name }.map { it["text"] }
    private fun dropped(p: MockPlayer) = (p.details.session as? MockSession)?.disconnected ?: (p.details.session as Remote).closed
    private fun login(p: MockPlayer) = auth.checkLogin(p.name, "hunter22").first

    /** The private messages [to] has been sent (packet 0), once the management events queued so far have been handled. */
    private fun received(to: MockPlayer, atLeast: Int): Int {
        val until = System.currentTimeMillis() + 3000
        while (true) {
            PacketWriteQueue.flush()
            val got = (to.details.session as MockSession).getPacketsWithOpcode(0).size
            if (got >= atLeast || System.currentTimeMillis() > until) return got
            Thread.sleep(20)
        }
    }

    /** A moderator's ::mute stops the player's public, clan and private chat; it is in the account's row, ends by the clock, and ::unmute lifts it. */
    @Test fun aMuteStopsEveryKindOfChatUntilItEndsOrIsLifted() {
        val mod = player("mod", Rights.PLAYER_MODERATOR)
        val loud = player("loud")
        val friend = player("friend")
        say(loud, "before the mute")
        pm(loud, friend, "one")
        assertEquals(listOf<Any?>("before the mute"), heard(loud))
        assertEquals(1, received(friend, 1))

        command(mod, "mute ${loud.name} 2h spamming the bank")
        val until = store.getAccountInfo(loud.name).muteEndTime
        assertTrue(until > System.currentTimeMillis() + 7_000_000 && until < System.currentTimeMillis() + 7_300_000, "the row holds the mute's end: $until")
        assertTrue(PlayerDetails(loud.name).also { it.accountInfo = store.getAccountInfo(loud.name) }.isMuted, "a new login of the account, in any world or after a restart, reads it muted")
        say(loud, "public while muted")
        say(loud, "/clan while muted")
        say(loud, "//global while muted")
        pm(loud, friend, "two")
        assertEquals(listOf<Any?>("before the mute"), heard(loud))
        assertNull(Moderation.chat(loud, "/clan while muted"), "clan and global chat are the same packet as public chat: one gate")
        assertTrue(messages(loud).any { it.contains("You are muted until") }, messages(loud).toString())
        assertTrue(messages(loud).any { it.contains("You have been muted until") && it.contains("spamming the bank") })

        loud.details.accountInfo.muteEndTime = System.currentTimeMillis() - 1 // its time is up
        say(loud, "after it ended")
        pm(loud, friend, "three")
        assertEquals(listOf<Any?>("before the mute", "after it ended"), heard(loud))
        assertEquals(2, received(friend, 2), "the muted message never came; the ones before and after did")

        command(mod, "mute ${loud.name} 7d again")
        assertNull(Moderation.chat(loud, "muted again"))
        command(mod, "unmute ${loud.name}")
        assertEquals(0L, store.getAccountInfo(loud.name).muteEndTime)
        assertEquals("free again", Moderation.chat(loud, "free again"))
        val log = Moderation.log(10, loud.name)
        assertEquals(listOf("unmute", "mute", "mute"), log.map { it["action"] })
        assertEquals(listOf<Any?>(mod.name, "spamming the bank"), listOf(log[2]["actor"], log[2]["reason"]))
    }

    /** A ban closes the player's connection, the login answers "account disabled" (4) until it ends or is lifted; a moderator's lasts at most 7 days. */
    @Test fun aBanKicksAndRefusesTheLoginUntilItEndsOrIsLifted() {
        val mod = player("mod", Rights.PLAYER_MODERATOR)
        val admin = player("admin", Rights.ADMINISTRATOR)
        val bad = player("bad")
        assertEquals(AuthResponse.Success, login(bad))
        command(mod, "ban ${bad.name} perm luring")
        assertEquals(AuthResponse.Success, login(bad), "a permanent ban is not a moderator's")
        assertFalse(dropped(bad))

        command(mod, "ban ${bad.name} 2d luring")
        assertTrue(dropped(bad))
        assertEquals(AuthResponse.AccountDisabled, login(bad))
        assertEquals(4, AuthResponse.AccountDisabled.ordinal, "the client's \"Your account has been disabled.\"")
        store.getAccountInfo(bad.name).banEndTime = System.currentTimeMillis() - 1
        assertEquals(AuthResponse.Success, login(bad), "its time is up")

        command(admin, "ban ${bad.name} perm luring again")
        assertTrue(store.getAccountInfo(bad.name).banEndTime > System.currentTimeMillis() + 3_000_000_000_000L)
        assertEquals(AuthResponse.AccountDisabled, login(bad))
        command(mod, "unban ${bad.name}")
        assertEquals(AuthResponse.Success, login(bad))

        val here = player("here")
        command(mod, "kick ${here.name} afk in the way")
        assertTrue(dropped(here))
        assertEquals(AuthResponse.Success, login(here), "a kick is not a ban")
        val elsewhere = player("elsewhere")
        Moderation.apply("ban", elsewhere.name, System.currentTimeMillis() + 60_000) // another world of the account group banned it
        assertTrue(dropped(elsewhere))
    }

    /** An address ban refuses the login and a new account from that address, kicks who is on it and outlives a restart; the alts of a banned account are flagged and listed. */
    @Test fun anAddressBanShutsTheAddressAndEvasionIsFlagged() {
        val admin = player("admin", Rights.ADMINISTRATOR)
        val mod = player("mod", Rights.PLAYER_MODERATOR)
        val bad = player("bad", from = "203.0.113.7")
        val alt = player("alt", from = "203.0.113.7")
        val other = player("other", from = "198.51.100.2")

        Moderation.ban(By.of(admin), bad.name, Moderation.PERMANENT_MS, "botting")
        fun details(p: MockPlayer) = PlayerDetails(p.name).also { it.accountInfo = store.getAccountInfo(p.name); it.session = p.details.session }
        assertFalse(Moderation.refusesLogin(details(alt)), "the alt's own account is not banned")
        val alert = Moderation.log(5, alt.name).single()
        assertEquals("alert", alert["action"])
        assertTrue(alert["reason"].toString().contains(bad.name), alert.toString())
        command(mod, "alts ${bad.name}")
        assertTrue(messages(mod).any { it.contains(alt.name) && !it.contains("203.0.113.7") }, "a moderator sees the names, not the address")

        assertThrows(Moderation.Refused::class.java) { Moderation.banAddress(By.of(mod), bad.name, 60_000, "") }
        assertThrows(Moderation.Refused::class.java) { Moderation.banAddress(By.of(admin), "127.0.0.1", 60_000, "") }
        assertThrows(Moderation.Refused::class.java) { Moderation.banAddress(By.of(admin), "10.0.0.8", 60_000, "") }
        command(admin, "ipban ${bad.name} perm botting")
        assertTrue(dropped(alt), "who is on the address is kicked")
        assertFalse(dropped(other))
        assertTrue(Moderation.refusesLogin(details(alt)))
        assertFalse(Moderation.refusesLogin(details(other)))
        assertTrue(Moderation.addressBanned("203.0.113.7"), "the register screen asks the same (AccountRegister)")
        Moderation.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") } // the world starts again
        assertTrue(Moderation.refusesLogin(details(alt)))
        command(admin, "unipban 203.0.113.7")
        assertFalse(Moderation.refusesLogin(details(alt)))
    }

    /** Report Abuse files one report with the reported player's own last lines, taken by the world; the mute tick counts only from staff; reports are rate-limited; a moderator reads them. */
    @Test fun aReportCarriesTheReportedPlayersChatAndIsRateLimited() {
        val mod = player("mod", Rights.PLAYER_MODERATOR)
        val rude = player("rude")
        val victim = player("victim")
        val bystander = player("bystander")
        say(rude, "you are a noob")
        pm(rude, victim, "give me your password")
        pm(rude, bystander, "not the reporter's business")
        say(bystander, "someone else's line")
        fun report(by: MockPlayer, mute: Boolean) { PacketProcessor.enqueue(Packet.ReportAbuse(by, rude.name, 2, mute)); TestUtils.advanceTicks(1) }

        report(victim, true) // a player's client claims the moderator's mute tick
        val filed = Reports.latest(reports).map { it as Map<*, *> }
        assertEquals(1, filed.size)
        assertEquals(listOf<Any?>(victim.name, rude.name, "PASSWORD_SCAMMING", false), listOf(filed[0]["reporter"], filed[0]["target"], filed[0]["rule"], filed[0]["muted"]))
        val chat = (filed[0]["chat"] as List<*>).map { it.toString().substring(9) }
        assertEquals(listOf("you are a noob", "(private) give me your password"), chat)
        assertFalse(rude.details.isMuted, "the mute tick from a player does nothing")
        assertTrue(messages(mod).any { it.contains("[Report]") && it.contains(rude.name) }, "the staff online are told")

        report(victim, false)
        assertEquals(1, Reports.latest(reports).size, "a second report within the minute is not filed")
        assertTrue(messages(victim).any { it.contains("one report a minute") })

        command(mod, "reports")
        command(mod, "reports 1")
        assertTrue(messages(mod).any { it.contains("#1") && it.contains("PASSWORD_SCAMMING") })
        assertTrue(messages(mod).any { it.contains("give me your password") })

        report(mod, true) // a moderator's tick mutes for 48 hours
        assertTrue(rude.details.isMuted)
        assertEquals(true, (Reports.latest(reports)[0] as Map<*, *>)["muted"])
    }

    /** The shipped word list stars a word out in chat, spelled out, with look-alikes and with repeats, leaves innocent text alone, and refuses such a name. */
    @Test fun theFilterStarsWordsOutAndRefusesNames() {
        assertEquals("you ****ing noob", ChatFilter.censor("you fucking noob"))
        assertEquals("****InG", ChatFilter.censor("FuCkInG"))
        assertEquals("what a *******", ChatFilter.censor("what a f u c k"))
        assertEquals("*******", ChatFilter.censor("f.u.c.k"))
        assertEquals("*****", ChatFilter.censor("fvuck"))
        assertEquals("******", ChatFilter.censor("fuuuck"))
        assertEquals("**** off", ChatFilter.censor("\$h1t off"))
        assertEquals("you ***", ChatFilter.censor("you a55"))
        assertEquals("you ***** hat", ChatFilter.censor("you a s s hat"))
        for (fine in listOf("first class pass", "selling 455 grapes", "a bit cheap", "magic until 99", "who reads this", "raccoon and cocoon", "i got a 5 5 split", "wtf u c kid", "the assistant")) {
            assertEquals(fine, ChatFilter.censor(fine))
        }
        assertTrue(AccountRegister.invalidUsername("xx_fuck_xx"))
        assertTrue(AccountRegister.invalidUsername("b1g_a55"))
        assertFalse(AccountRegister.invalidUsername("zander"))
        assertFalse(AccountRegister.invalidUsername("class_act"))

        val p = player("mouth")
        say(p, "well shit")
        assertEquals(listOf<Any?>("well ****"), heard(p), "public chat is delivered filtered")
        assertEquals("**** you", Moderation.chat(p, "fuck you", "someone"), "and so is a private message")
    }

    /** A player's seventh message within six seconds is dropped, with a line saying so. */
    @Test fun aFloodIsCutOff() {
        val p = player("flood")
        val sent = (1..10).map { Moderation.chat(p, "buying gf $it") }
        assertEquals(Moderation.FLOOD_MAX, sent.count { it != null })
        assertTrue(sent.drop(Moderation.FLOOD_MAX).all { it == null })
        assertTrue(messages(p).any { it.contains("too quickly") })
    }

    /** No moderation command answers a player, on a dev world either; a moderator cannot touch staff, ban an address or set rights; nothing a client sends sets rights. */
    @Test fun onlyStaffModerateAndRanksHold() {
        val player = player("pleb")
        val mod = player("mod", Rights.PLAYER_MODERATOR)
        val mod2 = player("modtwo", Rights.PLAYER_MODERATOR)
        val admin = player("admin", Rights.ADMINISTRATOR)
        val target = player("target", from = "203.0.113.50")
        val names = listOf("kick", "mute", "unmute", "ban", "unban", "ipban", "unipban", "alts", "reports", "modlog")
        for (name in names) {
            val c = CommandMapping.get(name)!!
            assertTrue(c.staff && c.privilege != Privilege.STANDARD, name)
        }
        for (dev in listOf(false, true)) {
            GameWorld.settings!!.isDevMode = dev
            for (line in listOf("kick T", "mute T 1h", "ban T 1h", "ipban T 1h", "ipban 203.0.113.50 1h", "unmute T", "unban T", "alts T", "reports", "modlog")) {
                command(player, line.replace("T", target.name))
            }
            assertFalse(dropped(target), "dev=$dev")
            assertFalse(target.details.isMuted || target.details.isBanned || Moderation.addressBanned("203.0.113.50"), "dev=$dev")
        }
        GameWorld.settings!!.isDevMode = false
        assertEquals(emptyList<Any>(), Moderation.log(50))
        assertFalse(messages(player).any { it.contains("#1") || it.contains(target.name) }, "nor does a player read reports, alts or the log")

        command(mod, "mute ${admin.name} 1h")
        command(mod, "ban ${mod2.name} 1h")
        command(mod, "ipban ${target.name} 1h")
        assertFalse(admin.details.isMuted || mod2.details.isBanned || Moderation.addressBanned("203.0.113.50"))
        assertThrows(Moderation.Refused::class.java) { Moderation.rights(By.of(admin), player.name, 1) }
        assertEquals(Rights.REGULAR_PLAYER, player.details.rights)
        command(admin, "mute ${mod.name} 1h")
        assertTrue(mod.details.isMuted, "an administrator moderates a moderator")
    }

    /** The host's operator does the same over HTTP with the operator token (`just mod`), sets rights, and reads the log. */
    @Test fun theOperatorsRouteNeedsTheTokenAndIsLogged() {
        served
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen) = Access.file to Access.open
        val p = player("helper")
        fun post(body: Map<String, Any?>, withToken: Boolean = true): Pair<Int, Map<*, *>> {
            val call = CompletableFuture.supplyAsync {
                val c = URL("http://127.0.0.1:${Mcp.port}/api/moderation").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                if (withToken) c.setRequestProperty(Access.TOKEN_HEADER, "s3cret")
                c.outputStream.use { it.write(JSONValue.toJSONString(body).toByteArray()) }
                val code = c.responseCode
                code to (JSONValue.parse((if (code < 400) c.inputStream else c.errorStream).bufferedReader().readText()) as Map<*, *>)
            }
            while (!call.isDone) { Agents.tick(); Thread.sleep(5) }
            return call.get()
        }
        try {
            Access.file = { token }; Access.open = { false }
            assertEquals(401, post(mapOf("action" to "ban", "target" to p.name, "duration" to "1d"), withToken = false).first)
            assertFalse(p.details.isBanned)
            assertEquals(200, post(mapOf("action" to "rights", "target" to p.name, "rights" to 1)).first)
            assertEquals(Rights.PLAYER_MODERATOR, p.details.rights)
            assertEquals(1, store.getAccountInfo(p.name).rights, "in the account's row: it holds after a relog")
            assertEquals(400, post(mapOf("action" to "mute", "target" to "nobody_at_all", "duration" to "1d")).first)
            val (code, answer) = post(mapOf("action" to "ban", "target" to p.name, "duration" to "perm", "reason" to "abused it"))
            assertEquals(200, code, answer.toString())
            assertTrue(dropped(p))
            assertEquals(AuthResponse.AccountDisabled, login(p))
            @Suppress("UNCHECKED_CAST") val log = post(mapOf("action" to "log", "target" to p.name)).second["log"] as List<Map<*, *>>
            assertEquals(listOf("ban", "rights"), log.map { it["action"] })
            assertEquals(listOf<Any?>("operator", "abused it"), listOf(log[0]["actor"], log[0]["reason"]))
        } finally { Access.file = wasFile; Access.open = wasOpen; token.delete() }
    }

    /** Upstream's default clan account (an administrator whose password is the config's secret_key) is closed at start. */
    @Test fun theDefaultClanAccountIsNotAWayIn() {
        val (wasName, wasKey) = ServerConstants.SERVER_NAME to ServerConstants.MS_SECRET_KEY
        try {
            ServerConstants.SERVER_NAME = "ModWorld"; ServerConstants.MS_SECRET_KEY = "2009scape_development"
            auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = "modworld"; it.password = "2009scape_development"; it.rights = 2 })
            assertEquals(AuthResponse.Success, auth.checkLogin("modworld", "2009scape_development").first, "as upstream leaves it")
            assertTrue(Moderation.closeClanHolder())
            assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("modworld", "2009scape_development").first)
            assertEquals(0, store.getAccountInfo("modworld").rights)
            assertFalse(Moderation.closeClanHolder(), "an account with its own password is left alone")
        } finally { ServerConstants.SERVER_NAME = wasName; ServerConstants.MS_SECRET_KEY = wasKey }
    }
}

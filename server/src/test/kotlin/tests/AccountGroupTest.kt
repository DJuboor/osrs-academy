package tests

import content.event.holiday.Holiday
import com.google.protobuf.Message
import platform.accounts.GroupEvents
import platform.accounts.LoginLock
import platform.accounts.WorldGroups
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import proto.management.PrivateMessage
import proto.management.RequestContactInfo
import java.io.File
import java.sql.DriverManager

/** Account groups (platform.accounts): the world list's groups, the login lock and the events between a group's worlds. */
class AccountGroupTest {
    /** A database the two "worlds" share, as the worlds of a group share MariaDB. */
    private val db = File.createTempFile("group", ".db").also { it.deleteOnExit() }
    private val connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }

    private val list = listOf(
        "6|rs09.main|192.0.2.11|The academy world.|express|",
        "7|rs09.dev|192.0.2.11|The bench world.|dev|unlisted",
        "8|rs09.quest|192.0.2.11|New content.|beta|",
        "9|rs09.clone|192.0.2.11|Practice.|express|",
    )

    @Test fun worldListGroupsAndFlags() {
        val rows = WorldGroups.rows(list)
        assertEquals(listOf(9), WorldGroups.peers(rows, 6))
        assertEquals(emptyList<Int>(), WorldGroups.peers(rows, 8))
        assertEquals(WorldGroups.FLAG_SAME_ACCOUNTS or WorldGroups.FLAG_SAME_LOGIN, WorldGroups.flags(rows, 9, 6))
        assertEquals(0, WorldGroups.flags(rows, 8, 6))
        assertEquals(WorldGroups.FLAG_UNLISTED, WorldGroups.flags(rows, 7, 6))
        // a row from before the group column is a group of its own
        val old = WorldGroups.rows(listOf("6|rs09.main|192.0.2.11|The academy world.", "8|rs09.quest|192.0.2.11|New content."))
        assertEquals(emptyList<Int>(), WorldGroups.peers(old, 6))
        assertEquals("The academy world.", old[0].activity)
    }

    /** The Questing world shares live's accounts (one friends list, its events, the same logins) but not its characters:
     *  the switcher gets its tag and does not call it the same character; the login screen offers the same accounts. */
    @Test fun aWorldWithItsOwnSavesSharesTheAccountsNotTheCharacters() {
        val rows = WorldGroups.rows(listOf("6|rs09.main|192.0.2.11|The academy world.|express|", "9|Questing|192.0.2.11|Quest Speedruns|express|ownsaves,questing"))
        val login = WorldGroups.FLAG_SAME_LOGIN
        assertEquals(listOf(9), WorldGroups.peers(rows, 6))
        assertEquals(WorldGroups.FLAG_QUESTING or login, WorldGroups.flags(rows, 9, 6))
        assertEquals(login, WorldGroups.flags(rows, 6, 9))
        assertEquals(WorldGroups.FLAG_SAME_ACCOUNTS or WorldGroups.FLAG_QUESTING or login, WorldGroups.flags(rows, 9, 9))
    }

    /** Players see a world's number (Normal 1, Express 2, ...), not its id: the list carries it in the flags' top bits for
     *  the hopper, and "World N" texts use it; a row without one shows the id. */
    @Test fun aWorldIsShownByItsNumberAndItsIdKeepsThePorts() {
        val rows = WorldGroups.rows(listOf("5|Normal|192.0.2.11|Normal|express|ownsaves|1", "6|Express|192.0.2.11|Express|express||2", "7|Testing|192.0.2.11|Agent Testing|dev|unlisted"))
        assertEquals(1, WorldGroups.number(rows, 5))
        assertEquals(2, WorldGroups.number(rows, 6))
        assertEquals(7, WorldGroups.number(rows, 7))
        assertEquals(2, WorldGroups.flags(rows, 6, 5) ushr WorldGroups.NUMBER_SHIFT)
        assertEquals(WorldGroups.FLAG_UNLISTED, WorldGroups.flags(rows, 7, 6))
    }

    /** The login screen reads the holiday event on from its world's row: apart from the number and the hopper's bits, and
     *  never on the quest speedrun world, which has none. */
    @Test fun theListSaysWhichHolidayEventIsOn() {
        val rows = WorldGroups.rows(listOf("6|Express|192.0.2.11|Express|express||2", "9|Questing|192.0.2.11|Quest Speedruns|express|ownsaves,questing|4"))
        val express = WorldGroups.flags(rows, 6, 6)
        val seasons = mapOf(Holiday.Season.HALLOWEEN to 1, Holiday.Season.CHRISTMAS to 2, Holiday.Season.EASTER to 3)
        for ((season, bits) in seasons) {
            val said = WorldGroups.withSeason(express, season)
            assertEquals(bits, said shr WorldGroups.SEASON_SHIFT and 3)
            assertEquals(express, said and (3 shl WorldGroups.SEASON_SHIFT).inv())
            assertEquals(WorldGroups.flags(rows, 9, 6), WorldGroups.withSeason(WorldGroups.flags(rows, 9, 6), season))
        }
        assertEquals(express, WorldGroups.withSeason(express, null))
    }

    @Test fun oneAccountOnOneWorldOfTheGroup() {
        connect().use { c ->
            c.createStatement().use {
                it.executeUpdate("CREATE TABLE members (username TEXT, online INT NOT NULL DEFAULT 0, lastWorld INT NOT NULL DEFAULT -1)")
                it.executeUpdate("INSERT INTO members (username) VALUES ('alice')")
            }
        }
        val prod = LoginLock(6, connect)
        val clone = LoginLock(9, connect)
        assertTrue(prod.acquire("Alice"))
        assertFalse(clone.acquire("alice"))
        assertEquals(6, clone.worldOf("alice"))
        assertTrue(prod.acquire("alice")) // a world retakes its own lock
        prod.release("alice")
        assertTrue(clone.acquire("alice")) // logged out of prod, the save landed: the clone may have it
        assertFalse(prod.acquire("alice"))
        clone.release("nobody")
        prod.release("alice") // not prod's to give back
        assertFalse(prod.acquire("alice"))
        assertEquals(1, clone.releaseWorld()) // the clone crashed and started again: nobody is in it
        assertTrue(prod.acquire("alice"))
        assertTrue(clone.acquire("someone new")) // no row yet: nothing to lock
    }

    /** A login the lock's database can't answer is turned away to be tried again on a world with others in its group
     *  (let through, two worlds could hold one character); a world of its own lets it through. */
    @Test fun aLockTheDatabaseCantAnswerFailsClosedInAGroup() {
        val lock = LoginLock.instance
        val events = GroupEvents.instance
        try {
            LoginLock.instance = LoginLock(6) { throw java.sql.SQLException("the database is down") }
            GroupEvents.instance = null
            assertEquals(core.auth.AuthResponse.Success, LoginLock.tryAcquire("alice"))
            GroupEvents.instance = GroupEvents(6, connect) { }
            assertEquals(core.auth.AuthResponse.LoginServerOffline, LoginLock.tryAcquire("alice"))
        } finally {
            LoginLock.instance = lock
            GroupEvents.instance = events
        }
    }

    @Test fun eventsCrossToTheGroupsOtherWorlds() {
        val toProd = mutableListOf<Message>()
        val toClone = mutableListOf<Message>()
        val prod = GroupEvents(6, connect) { toProd += it }
        val clone = GroupEvents(9, connect) { toClone += it }
        prod.step()
        clone.step() // both started: each reads what is written from now on
        val pm = PrivateMessage.newBuilder().setSender("alice").setReceiver("zander").setMessage("hi").setRank(2).build()
        prod.send(pm)
        prod.send(RequestContactInfo.newBuilder().setUsername("alice").setWorld(6).build()) // answered by the world itself
        assertEquals(0, prod.step())
        assertEquals(1, clone.step())
        assertEquals(listOf<Message>(pm), toClone)
        assertEquals(0, clone.step())
        assertTrue(toProd.isEmpty())
    }
}

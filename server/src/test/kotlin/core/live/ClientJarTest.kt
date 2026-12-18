package core.live

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Mcp
import platform.live.Access
import platform.live.ClientJar
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The shipped client jar a friend's client checks itself against (platform.live.ClientJar, GET /api/client/version). */
class ClientJarTest {
    @Test fun theVersionIsTheJarsOwnBuildStampAndSha256() {
        val dir = Files.createTempDirectory("clientjar").toFile()
        val jar = File(dir, "client.jar")
        assertNull(ClientJar.version(jar), "no jar shipped: nothing to offer")
        ZipOutputStream(jar.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("academy-build.txt")); z.write("abc1234\n".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("academy-stamp.txt")); z.write("1765200000\n".toByteArray()); z.closeEntry()
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(jar.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(mapOf("build" to "abc1234", "sha256" to sha, "size" to jar.length(), "stamp" to 1765200000L), ClientJar.version(jar))
    }

    /** The stamp signature (over "<stamp>:<sha256>") is served beside the old one, which clients before stamps check. */
    @Test fun theVersionCarriesTheStampSignature() {
        val dir = Files.createTempDirectory("clientstampsig").toFile()
        assertNull(ClientJar.sig(dir, "client.jar.stamp.sig"))
        File(dir, "client.jar.stamp.sig").writeText("c3RhbXA=\n")
        assertEquals("c3RhbXA=", ClientJar.sig(dir, "client.jar.stamp.sig"))
    }

    /** The ship's signature beside the jar is the version's sig: a client stages only a jar signed by the ships' key. */
    @Test fun theVersionCarriesTheShipsSignature() {
        val dir = Files.createTempDirectory("clientsig").toFile()
        assertNull(ClientJar.sig(dir), "an unsigned ship: no sig, and clients stage nothing")
        File(dir, "client.jar.sig").writeText("c2lnbmVk\n")
        assertEquals("c2lnbmVk", ClientJar.sig(dir))
    }

    private fun ship(line: String,client: String, required: Boolean = false) = mapOf("line" to line, "client" to client, "required" to required)
    private val history = listOf(ship("bank tabs", "a1"), ship("server only", "a1"), ship("the friends' client", "b2"), ship("chat fix", "c3", required = true), ship("map", "d4"))

    @Test fun whatsNewIsTheShipLinesBetweenTwoClients() {
        assertEquals(listOf("the friends' client", "chat fix"), ClientJar.notes("a1", "c3", history))
        assertEquals(listOf("chat fix", "map"), ClientJar.notes("b2-dirty", null, history), "no target: up to the newest ship")
        assertEquals(emptyList<String>(), ClientJar.notes("c3", "c3", history))
        assertEquals(history.map { it["line"] }, ClientJar.notes("unknown", "d4", history), "an unknown client: the last few")
    }

    /** Twenty lines filled half the screen for two minutes (overlays take no clicks); the newest five. */
    @Test fun whatsNewShowsOnlyTheNewestFive() {
        val many = (1..30).map { ship("line $it", "c$it") }
        assertEquals((26..30).map { "line $it" }, ClientJar.notes("c1", "c30", many))
        assertEquals((26..30).map { "line $it" }, ClientJar.notes("unknown", "c30", many))
    }

    /** The website's download page: only the zips a ship placed, with their sizes, and when the client's build first shipped. */
    @Test fun theDownloadsAreTheZipsPlacedAndTheBuildsFirstShipTime() {
        val dir = Files.createTempDirectory("clientzips").toFile()
        assertEquals(emptyMap<String, Any?>(), ClientJar.downloads(dir))
        File(dir, "osrs-academy-windows-x64.zip").writeBytes(ByteArray(7))
        assertEquals(mapOf("windows" to mapOf("file" to "osrs-academy-windows-x64.zip", "size" to 7L, "sha256" to null)), ClientJar.downloads(dir))
        // the ship's <zip>.sha256 beside it: the download page shows it
        val hash = "ab".repeat(32)
        File(dir, "osrs-academy-windows-x64.zip.sha256").writeText("$hash\n")
        assertEquals(hash, ClientJar.downloads(dir)["windows"]!!["sha256"])
        // another server's zips, under its own name (config's web.name: client/justfile friends-zips)
        File(dir, "example-world-mac.zip").writeBytes(ByteArray(5))
        assertEquals(mapOf("file" to "example-world-mac.zip", "size" to 5L, "sha256" to null), ClientJar.downloads(dir)["mac"])
        val ships = listOf(mapOf("client" to "a1", "time" to "2026-12-01T10:00:00+00:00"), mapOf("client" to "a1", "time" to "2026-12-02T10:00:00+00:00"))
        assertEquals("2026-12-01T10:00:00+00:00", ClientJar.shipped("a1-dirty", ships))
        assertNull(ClientJar.shipped("zz", ships))
    }

    @Test fun aRequiredShipRefusesOnlyTheClientsShippedBeforeIt() {
        assertFalse(ClientJar.refuses("a1", history.take(3)), "nothing required yet")
        assertTrue(ClientJar.refuses("a1", history))
        assertTrue(ClientJar.refuses("b2", history))
        assertTrue(ClientJar.refuses("", history), "a client too old to send its build")
        assertFalse(ClientJar.refuses("c3", history))
        assertFalse(ClientJar.refuses("d4", history), "newer than the required one")
        assertFalse(ClientJar.refuses("e5f6-dirty", history), "a dev or test client the history never shipped")
    }

    /** The friends' zips the ship places beside the jar: public, saved under their own names, and nothing else by that path. */
    @Test fun theFriendsZipsDownloadUnderTheirOwnNamesToAnyone() {
        LiveTests.served
        val token = File.createTempFile("operator", ".token").apply { writeText("s3cret\n") }
        val (wasFile, wasOpen) = Access.file to Access.open
        val zips = listOf("osrs-academy-windows-x64.zip", "osrs-academy-mac.zip").map { File(ClientJar.dir(), it) }
        val kept = zips.associateWith { it.takeIf { f -> f.isFile }?.readBytes() }
        Access.file = { token }; Access.open = { false }
        fun get(path: String) = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        try {
            zips.forEach { it.delete() }
            assertEquals(404, get("/api/client/download/windows").responseCode, "nothing shipped yet")
            ClientJar.dir().mkdirs()
            zips.forEachIndexed { i, f -> f.writeBytes(byteArrayOf(0x50, 0x4b, 3, 4, i.toByte())) }
            for ((os, name) in mapOf("windows" to "osrs-academy-windows-x64.zip", "mac" to "osrs-academy-mac.zip")) {
                val c = get("/api/client/download/$os")
                assertEquals(200, c.responseCode, "$os without the operator's token")
                assertEquals("attachment; filename=\"$name\"", c.getHeaderField("Content-Disposition"))
                assertEquals("application/zip", c.contentType)
                assertTrue(File(ClientJar.dir(), name).readBytes().contentEquals(c.inputStream.readBytes()))
            }
            assertEquals(404, get("/api/client/download/linux").responseCode, "no Linux zip placed")
            assertEquals(404, get("/api/client/download/client.jar").responseCode)
        } finally {
            Access.file = wasFile; Access.open = wasOpen; token.delete()
            kept.forEach { (f, b) -> if (b != null) f.writeBytes(b) else f.delete() }
        }
    }
}

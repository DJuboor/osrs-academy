package core.net

import core.auth.AuthResponse
import core.cache.misc.buffer.ByteBufferUtils
import core.net.packet.`in`.Login
import core.net.registry.AccountRegister
import core.tools.StringUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import platform.accounts.LoginKey
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.util.Base64

/** The world's own login key (platform.accounts.LoginKey) and the server key a login's block must carry back. */
class LoginKeyTest {
    private val was = LoginKey.file
    private val wasRequired = LoginKey.required

    @AfterEach fun restore() { LoginKey.file = was; LoginKey.required = wasRequired }

    /** A key of the world's own in a file, as `deploy/stack.sh login-key` makes it; its modulus. */
    private fun ownKey(): BigInteger {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(1024) }.generateKeyPair()
        val pem = File.createTempFile("login-rsa", ".pem").apply { deleteOnExit() }
        pem.writeText("-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(pair.private.encoded) + "\n-----END PRIVATE KEY-----\n")
        LoginKey.file = { pem }
        return (pair.private as RSAPrivateKey).modulus
    }

    @Test fun aBlockForTheWorldsOwnKeyOpensAndOneForThePublishedKeyIsAnOldClient() {
        val mine = ownKey()
        val (response, info) = Login.decodeFromBuffer(loginPacket(mine, 77L), 77L)
        assertEquals(AuthResponse.Success, response)
        assertEquals("woox" to "hunter22", info!!.username to info.password)
        assertEquals(AuthResponse.Updated, Login.decodeFromBuffer(loginPacket(LoginKey.STOCK.modulus, 77L), 77L).first, "a client from before the world's key restarts onto the shipped one")
    }

    /** The longest password, symbols and spaces in it, beside the longest build stamp and the phone's mark: still a block the world opens. */
    @Test fun theLongestPasswordWithSymbolsComesThroughTheBlockAsTyped() {
        val mine = ownKey()
        val password = ("Dapper-Quiz7 flank! ~{|}\\\"'" + "x".repeat(AccountRegister.PASSWORD_MAX)).take(AccountRegister.PASSWORD_MAX)
        val (response, info) = Login.decodeFromBuffer(loginPacket(mine, 77L, password = password, spare = listOf("123456789abc-dirty", "mobile", "")), 77L)
        assertEquals(AuthResponse.Success, response)
        assertEquals(password, info!!.password)
        assertEquals(true, info.mobile)
        assertNull(AccountRegister.passwordProblem("woox", password))
    }

    @Test fun aBlockReplayedOnAnotherConnectionIsRefused() {
        val mine = ownKey()
        val sniffed = loginPacket(mine, 0x1122334455667788L)
        assertEquals(AuthResponse.Success, Login.decodeFromBuffer(sniffed.duplicate(), 0x1122334455667788L).first)
        assertEquals(AuthResponse.BadSessionID, Login.decodeFromBuffer(sniffed.duplicate(), 0x1122334455667799L).first, "this connection was sent another server key")
    }

    @Test fun aKeyFileThatCannotBeReadOpensNothingAndNeverFallsBackToThePublishedKey() {
        val bad = File.createTempFile("login-rsa", ".pem").apply { deleteOnExit(); writeText("not a key") }
        LoginKey.file = { bad }
        assertEquals(AuthResponse.UnexpectedError, Login.decodeFromBuffer(ByteBuffer.wrap(LoginTests.validLoginPacket.copyOf())).first)
    }

    @Test fun aWorldOtherMachinesReachWithoutItsKeyFileOpensNothingAndNeverThePublishedKey() {
        LoginKey.file = { File("no-such-dir/login-rsa.pem") }
        LoginKey.required = { true }
        assertEquals(AuthResponse.UnexpectedError, Login.decodeFromBuffer(loginPacket(LoginKey.STOCK.modulus, 77L), 77L).first)
        LoginKey.required = { false }
        assertEquals(AuthResponse.Success, Login.decodeFromBuffer(loginPacket(LoginKey.STOCK.modulus, 77L), 77L).first, "a machine of one's own keeps the published key")
    }
}

/** A login packet as 530's client sends it: [LoginTests]' header, then a block for [modulus] carrying [serverKey]. */
internal fun loginPacket(modulus: BigInteger, serverKey: Long, name: String = "woox", password: String = "hunter22", spare: List<String> = emptyList()): ByteBuffer {
    val valid = ByteBuffer.wrap(LoginTests.validLoginPacket)
    valid.position(1 + 2 + 4 + 1 + 1 + 1 + 1 + 2 + 2 + 1 + 24)
    ByteBufferUtils.getString(valid)
    val head = valid.position() + 4 + 4 + 2 + Login.CACHE_INDEX_COUNT * 4
    val plain = ByteBuffer.allocate(127).put(10.toByte()).putInt(1).putInt(2).putInt((serverKey shr 32).toInt()).putInt(serverKey.toInt())
        .putLong(StringUtils.stringToLong(name)).put(password.toByteArray(Charsets.ISO_8859_1)).put(0.toByte())
    spare.forEach { plain.put(it.toByteArray()).put(0.toByte()) }
    val block = BigInteger(1, plain.array().copyOf(plain.position())).modPow(BigInteger.valueOf(65537), modulus).toByteArray()
    val out = ByteBuffer.allocate(head + 1 + block.size).put(LoginTests.validLoginPacket, 0, head).put(block.size.toByte()).put(block)
    out.putShort(1, (out.capacity() - 3).toShort())
    return out.flip() as ByteBuffer
}


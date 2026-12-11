package platform.accounts

import core.ServerConstants
import core.api.log
import core.tools.Log
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64

/**
 * The RSA key a login's and a registration's block (the password in it) is opened with. 2009scape's own key is in every
 * copy of its source, private half included, so a block made for it is readable by anyone who can see the connection. A
 * world that strangers reach has a key of its own: a PKCS#8 PEM file on the host, data/academy/login-rsa.pem, which
 * `deploy/stack.sh login-key` makes once and every `up` places beside the operator token; its public half goes into the
 * client's jar at build (config.yaml's login_modulus; the client's AcademyLoginKey). A world without the file keeps 2009scape's
 * key (a machine of one's own, the tests) and says so once, unless other machines reach it (LOGIN_KEY_REQUIRED=1, which
 * deploy/config.py sets for a world published off loopback): then, as with a file that is there and can't be read, it
 * opens no block. The world never falls back to the published key on its own.
 */
object LoginKey {
    class Key(val modulus: BigInteger, val exponent: BigInteger)

    /** 2009scape's published key: what a client built before the world had its own still encrypts to. */
    val STOCK = Key(ServerConstants.MODULUS, ServerConstants.EXPONENT)
    private val NONE = Key(BigInteger.TWO, BigInteger.ONE) // opens nothing: x mod 2 is never a block's leading 10

    /** The key's file on the host (a test puts its own here). */
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/login-rsa.pem") }
        set(value) { field = value; loaded = null }
    @Volatile private var loaded: Key? = null

    /** Whether other machines reach this world, so a missing file opens nothing (a test sets its own). */
    @Volatile var required: () -> Boolean = { System.getenv("LOGIN_KEY_REQUIRED") == "1" }
        set(value) { field = value; loaded = null }

    /** A PKCS#8 PEM's ("BEGIN PRIVATE KEY", as `openssl genpkey -algorithm RSA` writes it) modulus and private exponent. */
    fun read(pem: String): Key {
        val der = Base64.getMimeDecoder().decode(pem.lines().filterNot { it.startsWith("-----") }.joinToString("\n"))
        val k = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der)) as RSAPrivateKey
        return Key(k.modulus, k.privateExponent)
    }

    /** The world's key: its own file's, 2009scape's where there is no file, none where the file can't be read or must be there. */
    @Synchronized fun key(): Key {
        loaded?.let { return it }
        val f = file()
        val k = if (!f.isFile && required()) NONE.also {
            log(this::class.java, Log.ERR, "login key: no ${f.path} on a world other machines reach, so no login is accepted until deploy/stack.sh login-key makes one and up places it")
        } else if (!f.isFile) STOCK.also {
            log(this::class.java, Log.WARN, "logins are opened with 2009scape's published key (no ${f.path}): anyone on the connection's path can read a password. deploy/stack.sh login-key makes this deployment's own")
        } else try { read(f.readText()) } catch (e: Exception) {
            log(this::class.java, Log.ERR, "login key: ${f.path} can't be read ($e), so no login is accepted until it can")
            NONE
        }
        loaded = k
        return k
    }

    /** Whether this world has a key of its own, so a block only the published key opens came from a client older than it. */
    val own: Boolean get() = key().let { it !== STOCK && it !== NONE }
}

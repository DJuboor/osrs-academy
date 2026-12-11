package core.auth

import TestUtils
import core.ServerConstants
import core.net.registry.AccountRegister
import core.net.registry.RegistryResponse
import core.storage.InMemoryStorageProvider
import core.tools.StringUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.Agents

/**
 * Making an account (login screen): players make one only through the client's create window (530's register
 * calls, core.net.registry.AccountRegister); the agent layer still makes one on a name's first use.
 */
class AccountCreateTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> withProduction(block: (ProductionAuthenticator, InMemoryStorageProvider) -> T): T {
        val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
        val auto = ServerConstants.AUTO_REGISTER
        val store = InMemoryStorageProvider()
        val auth = ProductionAuthenticator().also { it.configureFor(store) }
        try {
            Auth.authenticator = auth
            ServerConstants.AUTO_REGISTER = true
            return block(auth, store)
        } finally { was?.let { Auth.authenticator = it }; ServerConstants.AUTO_REGISTER = auto }
    }

    /** A game login under an unknown name is refused and makes nothing, even with auto_register on. */
    @Test fun aClientLoginNeverRegisters() = withProduction { auth, store ->
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("newcomer", "hunter22").first)
        assertFalse(store.checkUsernameTaken("newcomer"))
    }

    /** The agent layer's login makes the account on first use (residents, the harness, tc login), and only with auto_register on. */
    @Test fun theAgentLayerRegistersOnFirstUse() = withProduction { _, store ->
        assertEquals(AuthResponse.Success, Agents.credentials("Res Ident", "a-password").first)
        assertTrue(store.checkUsernameTaken("res_ident"))
        assertEquals(AuthResponse.InvalidCredentials, Agents.credentials("res_ident", "wrong-one").first, "later logins must match")
        ServerConstants.AUTO_REGISTER = false
        assertEquals(AuthResponse.InvalidCredentials, Agents.credentials("other_one", "a-password").first)
        assertFalse(store.checkUsernameTaken("other_one"))
    }

    /** The agent layer's first use never makes a name the chat filter would star out: the player paths all refuse one,
     *  and the operator's login made `xx_fuck_xx`. */
    @Test fun theAgentLayerNeverMakesAFilteredName() = withProduction { _, store ->
        assertEquals(AuthResponse.InvalidCredentials, Agents.credentials("xx_fuck_xx", "a-password").first)
        assertFalse(store.checkUsernameTaken("xx_fuck_xx"))
    }

    /** A taken name gets up to three free names like it (2009's suggestions), each a valid name of at most 12. */
    @Test fun aTakenNameGetsSuggestions() {
        val taken = setOf("zander", "zander2", "zander07")
        assertEquals(listOf("zander_rs", "zander3", "zander_x"), AccountRegister.suggestions("zander") { it !in taken })
        val long = AccountRegister.suggestions("abcdefghijkl") { true }
        assertEquals(3, long.size)
        assertTrue(long.all { it.length <= 12 && !AccountRegister.invalidUsername(it) }, long.toString())
        assertEquals(emptyList<String>(), AccountRegister.suggestions("zander") { false })
    }

    /** The reply the client's CreateManager reads: 21, a count, then each name as base37. */
    @Test fun theNameTakenReplyCarriesTheNames() {
        val b = AccountRegister.nameTaken(listOf("zander_rs", "zander3"))
        assertEquals(21, b.get().toInt())
        assertEquals(2, b.get().toInt())
        assertEquals(StringUtils.stringToLong("zander_rs"), b.long)
        assertEquals(StringUtils.stringToLong("zander3"), b.long)
        assertFalse(b.hasRemaining())
    }

    /** 5 to 50 printable characters, symbols and spaces inside, not the name; what 530 took still passes. */
    @Test fun passwordsTakeSymbolsAndKeepTheOldRules() {
        assertNull(AccountRegister.passwordProblem("zander", "hunter22"))
        assertNull(AccountRegister.passwordProblem("zander", "hunter-22"))
        assertNull(AccountRegister.passwordProblem("zander", "dapper-Quiz7-flank"))
        assertNull(AccountRegister.passwordProblem("zander", "correct horse battery staple"))
        assertNull(AccountRegister.passwordProblem("zander", "!\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~"))
        assertNull(AccountRegister.passwordProblem("zander", "a".repeat(AccountRegister.PASSWORD_MAX)))
        assertEquals(50, AccountRegister.PASSWORD_MAX)
        assertEquals(RegistryResponse.INVALID_PASS_LENGTH, AccountRegister.passwordProblem("zander", "abcd"))
        assertEquals(RegistryResponse.INVALID_PASS_LENGTH, AccountRegister.passwordProblem("zander", "a".repeat(51)))
        assertEquals(RegistryResponse.INVALID_PASS, AccountRegister.passwordProblem("zander", " hunter22"))
        assertEquals(RegistryResponse.INVALID_PASS, AccountRegister.passwordProblem("zander", "hunter22 "))
        assertEquals(RegistryResponse.INVALID_PASS, AccountRegister.passwordProblem("zander", "hunter\t22"))
        assertEquals(RegistryResponse.INVALID_PASS, AccountRegister.passwordProblem("zander", "hünter22"))
        assertEquals(RegistryResponse.INVALID_PASS, AccountRegister.passwordProblem("zander", "hunter€22"))
        assertEquals(RegistryResponse.PASS_SIMILAR_TO_USER, AccountRegister.passwordProblem("big_boss", "BigBoss"))
        assertEquals(RegistryResponse.PASS_SIMILAR_TO_USER, AccountRegister.passwordProblem("big_boss", "big boss"))
    }

    /** At most five accounts a day from one address; another address is not held up by it. */
    @Test fun createsAreCappedPerAddress() {
        repeat(AccountRegister.CREATES_PER_DAY) {
            assertFalse(AccountRegister.CREATES.blocked("198.51.100.7"))
            AccountRegister.CREATES.wrong("198.51.100.7")
        }
        assertTrue(AccountRegister.CREATES.blocked("198.51.100.7"))
        assertFalse(AccountRegister.CREATES.blocked("198.51.100.8"))
        assertEquals(5, AccountRegister.CREATES_PER_DAY)
    }
}

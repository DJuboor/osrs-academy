package core.auth

import TestUtils
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import core.net.registry.AccountRegister
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.rl.Env

/** The RL environment's characters log in with a password of the host's own, not the one in the source (platform.rl.Env). */
class EnvPasswordTest {
    companion object { init { TestUtils.preTestSetup() } }

    // the tests' world has no authenticator until one is put there
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }

    @AfterEach fun restore() { was?.let { Auth.authenticator = it } }

    @Test fun thePasswordIsTheHostsOwnAndAnOldAccountIsMovedToIt() {
        // Given a host with an operator token: the password is made from it, and is no login token's shape
        val mine = Env.password("0123abcd")
        assertNotEquals(Env.OLD_PASSWORD, mine)
        assertEquals(mine, Env.password("0123abcd"))
        assertNotEquals(mine, Env.password("another host"))
        assertFalse(LoginTokens.looksLike(mine))
        assertEquals(Env.OLD_PASSWORD, Env.password(null), "a world that runs open keeps the old one")
        // And an environment character made with the old password, beside a person's account of an rl_ name
        val store = InMemoryStorageProvider()
        val auth = ProductionAuthenticator().also { a ->
            a.configureFor(store)
            a.createAccountWith(UserAccountInfo.createDefault().also { it.username = "rl_old"; it.password = Env.OLD_PASSWORD })
            a.createAccountWith(UserAccountInfo.createDefault().also { it.username = "rl_person"; it.password = "theirown1" })
        }
        Auth.authenticator = auth
        // When the environment asks for each
        assertEquals(AuthResponse.Success, Env.account("rl_old", mine).first)
        // Then the old character has the host's password, and the old one no longer opens it
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("rl_old", Env.OLD_PASSWORD).first)
        assertEquals(AuthResponse.Success, auth.checkLogin("rl_old", mine).first)
        // And the person's account is not the environment's, and keeps its password
        assertEquals(AuthResponse.InvalidCredentials, Env.account("rl_person", mine).first)
        assertEquals(AuthResponse.Success, auth.checkLogin("rl_person", "theirown1").first)
        // And an rl_ name is the environment's alone: nobody registers one, and no sign-in but the environment's (a token
        // route, OAuth, Remember me; a game client's: tests.WatchTest) takes its password, the old public one least of all
        assertTrue(AccountRegister.invalidUsername("rl_mred"))
        assertFalse(AccountRegister.invalidUsername("carl_mred"))
        assertFalse(McpTokens.password("rl_old", mine))
        assertEquals(AuthResponse.InvalidCredentials, LoginTokens.signIn("rl_old", mine))
        assertEquals(AuthResponse.Success, Env.account("rl_old", mine).first, "the environment's own login still works")
    }
}

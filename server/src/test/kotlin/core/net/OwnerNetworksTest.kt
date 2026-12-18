package core.net

import com.moandjiezana.toml.Toml
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginGuard
import platform.accounts.OwnerNetworks
import platform.live.WorldPreset

/** An owner and an administrator are checked only from world.owner_networks; a moderator and a player from anywhere. */
class OwnerNetworksTest {
    private val home = "192.168.20.28"
    private val away = "203.0.113.9"
    private val staff = listOf(mapOf<String, Any>("account" to "the_admin", "rights" to 2), mapOf<String, Any>("account" to "the_mod", "rights" to 1))

    private fun with(staff: List<Map<String, Any>>, nets: String = "\"192.168.20.0/26\", \"127.0.0.0/8\"", block: () -> Unit) {
        val conf = ServerConfigParser.tomlData
        val list = WorldPreset.staffList
        try {
            ServerConfigParser.tomlData = Toml().read("[world]\nowners = [\"theowner\"]\nowner_networks = [$nets]")
            WorldPreset.staffList = { staff }
            OwnerNetworks.forget()
            block()
        } finally {
            ServerConfigParser.tomlData = conf
            WorldPreset.staffList = list
            OwnerNetworks.forget()
        }
    }

    @Test fun anAdministratorIsCheckedOnlyFromTheListedNetworks() = with(staff) {
        assertTrue(OwnerNetworks.allows("the_admin", home))
        assertTrue(OwnerNetworks.allows("the_admin", "127.0.0.1"))
        assertFalse(OwnerNetworks.allows("the_admin", away))
        assertFalse(OwnerNetworks.allows("The Admin", away), "however the name is typed")
        assertFalse(OwnerNetworks.allows("the_admin", "2001:db8::1"), "no IPv6 address is listed")
        assertFalse(LoginGuard.mayTry("the_admin", away), "so every login route turns it away")
    }

    @Test fun anOwnerIsAndAModeratorAndAPlayerAreNot() = with(staff) {
        assertFalse(OwnerNetworks.allows("theowner", away))
        assertTrue(OwnerNetworks.allows("theowner", home))
        assertTrue(OwnerNetworks.allows("the_mod", away), "a moderator from anywhere")
        assertTrue(OwnerNetworks.allows("someone", away), "a player from anywhere")
    }

    @Test fun rightsGivenOrTakenHoldWithinTheRefresh() {
        var now = listOf(mapOf<String, Any>("account" to "riser", "rights" to 1))
        with(emptyList()) {
            WorldPreset.staffList = { now }
            assertFalse(OwnerNetworks.bound("riser", 1_000_000L))
            now = listOf(mapOf("account" to "riser", "rights" to 2))
            assertFalse(OwnerNetworks.bound("riser", 1_000_000L + OwnerNetworks.REFRESH_MS - 1), "the last read stands until it is old")
            assertTrue(OwnerNetworks.bound("riser", 1_000_000L + OwnerNetworks.REFRESH_MS))
            now = emptyList()
            assertFalse(OwnerNetworks.bound("riser", 1_000_000L + 2 * OwnerNetworks.REFRESH_MS))
        }
    }

    @Test fun theLastReadStandsWhileTheAccountsCannotBeRead() = with(staff) {
        assertTrue(OwnerNetworks.bound("the_admin", 5_000_000L))
        WorldPreset.staffList = { throw IllegalStateException("no database") }
        assertTrue(OwnerNetworks.bound("the_admin", 5_000_000L + 3 * OwnerNetworks.REFRESH_MS))
    }

    @Test fun withNoNetworksListedEveryAddressIsAllowed() = with(staff, nets = "") {
        assertTrue(OwnerNetworks.allows("the_admin", away))
        assertTrue(OwnerNetworks.allows("theowner", away))
    }
}

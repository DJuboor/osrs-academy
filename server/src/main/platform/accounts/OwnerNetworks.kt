package platform.accounts

import platform.live.WorldPreset

/**
 * Who logs in only from the IPv4 networks in world.owner_networks ("192.168.20.0/26", "127.0.0.0/8"): an owner (world.owners,
 * or one granted at the staff portal) and an account with administrator rights; a moderator and a player from anywhere.
 * [LoginGuard.mayTry] refuses such an account from anywhere else before its password is read, so the game, the website's
 * Account page, remembered devices and the sign-in pages all turn it away. An empty or missing list allows every address.
 * The administrators are the accounts' own rows (rights 2), read again every [REFRESH_MS] as the staff portal's owners
 * are (WorldPreset.granted), so a login never waits on more than that one short read; the last read stands while the
 * accounts cannot be read.
 */
object OwnerNetworks {
    const val ADMINISTRATOR = 2
    const val REFRESH_MS = 10_000L
    private val V4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")

    /** Every account with administrator rights (a test's own). */
    @Volatile internal var read: () -> Set<String> = {
        WorldPreset.staffList().filter { ((it["rights"] as? Number)?.toInt() ?: 0) >= ADMINISTRATOR }.map { key(it["account"].toString()) }.toSet()
    }
    @Volatile private var held: Pair<Long, Set<String>> = 0L to emptySet()

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')

    private fun networks(): List<String> = core.game.system.config.ServerConfigParser.tomlData?.getList<String>("world.owner_networks").orEmpty()

    /** The administrators as last read; read again once [REFRESH_MS] old. */
    fun administrators(now: Long = System.currentTimeMillis()): Set<String> {
        held.let { (at, set) -> if (now - at in 0 until REFRESH_MS) return set }
        val set = try { read() } catch (e: Exception) { held.second }
        held = now to set
        return set
    }

    /** The administrators are read again at the next ask (a test's change). */
    fun forget() { held = 0L to emptySet() }

    /** Whether [account] logs in only from world.owner_networks: an owner or an administrator. */
    fun bound(account: String, now: Long = System.currentTimeMillis()): Boolean =
        WorldPreset.ownerName(account) || key(account) in administrators(now)

    /** Whether [account] may be checked from [address]: anyone where no networks are listed, else a bound account only from one of them. */
    fun allows(account: String, address: String): Boolean {
        val nets = networks()
        if (nets.isEmpty() || !bound(account)) return true
        val ip = V4.find(address.substringBefore('/'))?.value?.let { v4(it) } ?: return false
        return nets.any { n ->
            val base = v4(n.trim().substringBefore('/')) ?: return@any false
            val bits = n.trim().substringAfter('/', "32").toIntOrNull()?.takeIf { it in 0..32 } ?: return@any false
            val mask = if (bits == 0) 0L else (0xFFFFFFFFL shl (32 - bits)) and 0xFFFFFFFFL
            (ip and mask) == (base and mask)
        }
    }

    /** A dotted IPv4 literal as a number, or null: never a DNS lookup. */
    private fun v4(s: String): Long? = s.takeIf { V4.matches(it) }?.split('.')?.map { it.toLong() }?.takeIf { b -> b.all { it <= 255 } }
        ?.fold(0L) { acc, b -> (acc shl 8) or b }
}

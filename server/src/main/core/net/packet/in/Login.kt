package core.net.packet.`in`

import com.moandjiezana.toml.Toml
import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.cache.misc.buffer.ByteBufferUtils
import core.game.node.entity.player.Player
import core.net.Constants
import core.net.IoSession
import core.net.producer.LoginEventProducer
import core.game.system.task.Pulse
import core.tools.StringUtils
import platform.integrations.discord.Discord
import proto.management.JoinClanRequest
import proto.management.PlayerStatusUpdate
import proto.management.RequestContactInfo
import core.ServerConstants
import core.ServerStore
import core.ServerStore.Companion.addToList
import core.ServerStore.Companion.getList
import core.api.log
import core.auth.AuthResponse
import core.game.node.entity.player.info.*
import core.game.node.entity.player.info.login.LoginParser
import core.tools.SystemLogger
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.tools.Log
import core.worker.ManagementEvents.publish
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

object Login {
    private const val ENCRYPTION_VERIFICATION_BYTE: Int = 10
    private const val NORMAL_LOGIN_OP = 16
    private const val RECONNECT_LOGIN_OP = 18
    const val CACHE_INDEX_COUNT = 29

    @Volatile private var exceptionData: Toml? = null
    @Volatile private var exceptionsRead = ""

    /**
     * academy: [serverKey] is the key this connection was sent in its handshake (HSReadEvent): the block must carry it back,
     * as 530's client does (the last two of its four seeds), or a block read off the wire once would log its account in
     * again from anywhere, with no password. Null (a test's packet): not checked.
     */
    fun decodeFromBuffer(buffer: ByteBuffer, serverKey: Long? = null) : Pair<AuthResponse, LoginInfo?> {
        try {
            val info = LoginInfo.createDefault()

            info.opcode = buffer.get().toInt()
            if (buffer.short.toInt() != buffer.remaining()) {
                return Pair(AuthResponse.BadSessionID, null)
            }
            val revision = buffer.int
            if (revision != Constants.REVISION) {
                return Pair(AuthResponse.Updated, null)
            }
            if (info.opcode != NORMAL_LOGIN_OP && info.opcode != RECONNECT_LOGIN_OP && info.opcode != platform.live.Watch.LOGIN && info.opcode != platform.live.Handover.LOGIN) { // academy: and a watch, and a handover
                log(this::class.java, Log.WARN, "Invalid Login Opcode: ${info.opcode}")
                return Pair(AuthResponse.InvalidLoginServer, null)
            }

            noop(buffer)
            info.showAds = buffer.get().toInt() == 1
            noop(buffer)
            info.windowMode = buffer.get().toInt()
            info.screenWidth = buffer.short.toInt()
            info.screenHeight = buffer.short.toInt()
            info.displayMode = buffer.get().toInt()
            noop(buffer, 24) //Skip past a bunch of random (actually random) data the client sends
            ByteBufferUtils.getString(buffer) //same as above
            info.adAffiliateId = buffer.int
            info.settingsHash = buffer.int
            info.currentPacketCount = buffer.short.toInt()

            //Read client-reported CRC sums
            for (i in 0 until CACHE_INDEX_COUNT) info.crcSums[i] = buffer.int

            val (decryptedBuffer, stale) = openBlock(buffer)
            if (stale) return Pair(AuthResponse.Updated, info) // academy: a client from before the world's own key: it restarts onto the shipped one
            decryptedBuffer.rewind()

            if (decryptedBuffer.get().toInt() != ENCRYPTION_VERIFICATION_BYTE) {
                return Pair(AuthResponse.UnexpectedError, info)
            }

            if (serverKey != null && !carries(decryptedBuffer, serverKey)) return Pair(AuthResponse.BadSessionID, null)
            info.isaacPair = produceISAACPairFrom(decryptedBuffer)
            info.username = StringUtils.longToString(decryptedBuffer.long)
            info.password = ByteBufferUtils.getString(decryptedBuffer)
            // academy: the client sends its build in the first of the three spare strings (older clients send ""); a ship that
            // requires the client it placed refuses the clients shipped before it (platform.live.ClientJar)
            val build = if (decryptedBuffer.hasRemaining()) ByteBufferUtils.getString(decryptedBuffer) else ""
            if (platform.live.ClientJar.refuses(build)) return Pair(AuthResponse.Updated, info)
            info.mobile = mobile(decryptedBuffer)
            info.loginSecret = secret(decryptedBuffer)
            info.capabilities = capabilities(decryptedBuffer)

            return Pair(AuthResponse.Success, info)
        } catch (buf: BufferUnderflowException) {
            //some issue in either the data they sent us or how we read it, either way out of scope of this class's handling.
            return Pair(AuthResponse.UnexpectedError, null)
        } catch (e: Exception) {
            log(this::class.java, Log.ERR,  "Exception encountered during login packet parsing! See stack trace below.")
            e.printStackTrace()
            return Pair(AuthResponse.UnexpectedError, null)
        }
    }

    /**
     * academy: the RSA block opened with the world's key (platform.accounts.LoginKey), and whether it is stale: only 2009scape's
     * published key opens it, on a world that has its own, so the client is older than that key.
     */
    @JvmStatic fun openBlock(buffer: ByteBuffer): Pair<ByteBuffer, Boolean> {
        val key = platform.accounts.LoginKey.key()
        val start = buffer.position()
        val mine = decryptRSABuffer(buffer, key.exponent, key.modulus)
        // a block that opened starts with 10 and is as short as what a client wrote; the wrong key leaves a modulus' worth of noise
        fun opened(b: ByteBuffer) = b.remaining() in 1..120 && b.get(0).toInt() == ENCRYPTION_VERIFICATION_BYTE
        if (!platform.accounts.LoginKey.own || opened(mine)) return mine to false
        val end = buffer.position()
        buffer.position(start)
        val stock = platform.accounts.LoginKey.STOCK
        val old = decryptRSABuffer(buffer, stock.exponent, stock.modulus)
        buffer.position(end)
        return mine to opened(old)
    }

    /** academy: whether the block's four seeds (next in [buffer], left unread) end in [serverKey], high half first. */
    private fun carries(buffer: ByteBuffer, serverKey: Long): Boolean {
        if (buffer.remaining() < 16) return false
        val at = buffer.position()
        return buffer.getInt(at + 8) == (serverKey shr 32).toInt() && buffer.getInt(at + 12) == serverKey.toInt()
    }

    /** academy: the RSA block's second spare string, after the build: "mobile" from the phone's client (the client's AcademyLogin.mobile), "" from the rest. */
    fun mobile(buffer: ByteBuffer) = buffer.hasRemaining() && ByteBufferUtils.getString(buffer) == "mobile"

    /**
     * academy: the RSA block's third spare string: 32 hex digits the client drew at random for this login (the client's
     * AcademySession.newLoginSecret), or "" from an older client. It never travels outside the block, so unlike the session
     * key (two varps on the plain game connection) an eavesdropper cannot learn it: a login token is minted only to a
     * request that shows it (platform.live.Access.requireLogin).
     */
    fun secret(buffer: ByteBuffer): String =
        if (buffer.hasRemaining()) ByteBufferUtils.getString(buffer).takeIf { it.matches(Regex("[0-9a-f]{32}")) } ?: "" else ""

    /** academy: the RSA block's fourth spare string: the letters of what the client can take beyond 530's protocol
     *  (the client's AcademyLogin.CAPABILITIES; core.game.world.update.ChatFilter.CAPABILITY), or "" from an older client. */
    fun capabilities(buffer: ByteBuffer): String = if (buffer.hasRemaining()) ByteBufferUtils.getString(buffer).take(16) else ""

    private fun produceISAACPairFrom(buffer: ByteBuffer): ISAACPair {
        val incomingSeed = IntArray(4)
        for(i in incomingSeed.indices) {
            incomingSeed[i] = buffer.int
        }
        val inCipher = ISAACCipher(incomingSeed)
        for(i in incomingSeed.indices) {
            incomingSeed[i] += 50
        }
        val outCipher = ISAACCipher(incomingSeed)
        return ISAACPair(inCipher, outCipher)
    }

    @JvmStatic fun decryptRSABuffer(buffer: ByteBuffer, exponent: BigInteger, modulus: BigInteger): ByteBuffer {
        return try {
            val numBytes = buffer.get().toInt() and 0xFF
            val encryptedBytes = ByteArray(numBytes)
            buffer.get(encryptedBytes)

            val encryptedBigInt = BigInteger(encryptedBytes)
            ByteBuffer.wrap(encryptedBigInt.modPow(exponent, modulus).toByteArray())
        } catch (e: BufferUnderflowException) {
            ByteBuffer.wrap(byteArrayOf(-1))
        }
    }

    private fun noop(buffer: ByteBuffer, amount: Int = 1) {buffer.get(ByteArray(amount))}

    fun proceedWith(session: IoSession, details: PlayerDetails, opcode: Int) {
        // academy: the next server has the world and takes the logins (platform.relay.Crossing): a new connection goes to it
        if (platform.relay.Crossing.handed) {
            session.write(AuthResponse.Updating)
            return
        }
        if (Repository.uid_map.contains(details.uid) || platform.relay.Crossing.elsewhere(details.username)) {
            session.write(AuthResponse.AlreadyOnline)
            return
        }
        details.session = session
        details.info.translate(UIDInfo(details.ipAddress, "DEPRECATED", "DEPRECATED", "DEPRECATED"))

        val archive = ServerStore.getArchive("flagged-ips")
        val flaggedIps = archive.getList<String>("ips")
        if (flaggedIps.contains(details.ipAddress)) {
            Discord.postPlayerAlert(details.username, "Login from flagged IP ${details.ipAddress}")
        }

        // academy: a banned address is answered as a disabled account; a login from a banned account's address is flagged to the staff (platform.live.Moderation)
        if (platform.live.Moderation.refusesLogin(details)) {
            session.write(AuthResponse.AccountDisabled)
            return
        }

        val player = Player(details)
        PlayerMonitor.log(player, LogType.IP_LOG, details.ipAddress)
        // academy: an address's characters in this world at once, every login path together (a client's, a player's own AI's at
        // its caller's address); staff and the operator's agents (address "agent": residents, the harness, RL) aside
        if (!canBypassAccountLimitCheck(player) && crowded(details.ipAddress)) {
            session.write(AuthResponse.LoginLimitExceeded)
            return
        }
        // academy: the agent layer's logins (the operator's residents, harness and RL; a player's own AI, by a token its password
        // made) stay out of the day's accounts an address: counted under the operator's one address, the day's fifth AI on the
        // world refused every other
        if (canBypassAccountLimitCheck(player) || uncounted(session)) {
            proceedWithAcceptableLogin(session, player, opcode)
        } else {
            if (checkAccountLimit(details.ipAddress, details.username)) {
                proceedWithAcceptableLogin(session, player, opcode)
            } else {
                session.write(AuthResponse.LoginLimitExceeded)
            }
        }
    }

    /** academy: a login the day's accounts-per-address limit does not count: the agent layer's (above). */
    fun uncounted(session: IoSession): Boolean = session is platform.agent.AgentSession

    private fun canBypassAccountLimitCheck(player: Player): Boolean {
        return player.rights == Rights.ADMINISTRATOR || player.rights == Rights.PLAYER_MODERATOR
    }

    /** `characters_per_address` under [world]: the characters one address may have in this world at once, a client's and a
     *  player's own AI's together (a home of several players fits; one machine's crowd of alts does not); 0: no cap. An
     *  [address] listed in account_limit_exceptions.conf has its entry where that is more ([exception]). */
    fun perAddress(address: String? = null): Int {
        val world = core.game.system.config.ServerConfigParser.tomlData?.getLong("world.characters_per_address", 50L)?.toInt() ?: 50
        return if (world <= 0) world else maxOf(world, exception(address) ?: 0)
    }

    /** Whether [address] already has [perAddress] characters in this world (bots aside); the operator's agents' "agent" never does. */
    @JvmStatic fun crowded(address: String?, cap: Int = perAddress(address), players: Iterable<Player?> = Repository.players): Boolean {
        if (cap <= 0 || address.isNullOrEmpty() || address == "agent") return false
        val key = sameAddress(address)
        return players.count { it != null && !it.isArtificial && sameAddress(it.details.ipAddress) == key } >= cap
    }

    /** [address] in one spelling: an IPv6 address unbracketed and in its full form, as a socket's and a proxy's header differ. */
    private fun sameAddress(address: String?): String {
        val bare = address?.removeSurrounding("[", "]") ?: return ""
        if (':' !in bare || !Regex("[0-9a-fA-F:.]{2,45}").matches(bare)) return bare
        return try { java.net.InetAddress.getByName(bare).hostAddress } catch (e: Exception) { bare }
    }

    /** `player_cap` under [world]: the most people (not bots) the world takes; the engine's slots unless set. */
    fun playerCap(): Int = core.game.system.config.ServerConfigParser.tomlData?.getLong("world.player_cap", ServerConstants.MAX_PLAYERS.toLong())?.toInt() ?: ServerConstants.MAX_PLAYERS

    /** No room for one more login: the list of [players] (bots too) is at its [slots], or its [people] are at the [cap] and this is not [staff]. */
    @JvmStatic fun full(players: Int, people: Int, staff: Boolean, cap: Int = playerCap(), slots: Int = ServerConstants.MAX_PLAYERS - 1): Boolean =
        players >= slots || (!staff && people >= cap)

    private fun proceedWithAcceptableLogin(session: IoSession, player: Player, opcode: Int) {
        // academy: a full world says so: the player list's add failed silently and the player came in with no index. The
        // bots keep slots free for people as it fills (platform.bots.minigames.MinigameBots.share)
        // and `player_cap` under [world] (default: every slot) is the most people it takes, staff aside
        if (full(Repository.players.size, Repository.players.count { !it.isArtificial }, canBypassAccountLimitCheck(player))) {
            session.write(AuthResponse.FullWorld)
            return
        }
        // academy: the login lock (platform.accounts.LoginLock): refused while the account is in another world of its account group
        val locked = platform.accounts.LoginLock.tryAcquire(player.details.username)
        if (locked != AuthResponse.Success) {
            session.write(locked)
            return
        }
        // academy: the character is recorded on this world for its account's list (platform.accounts.Characters), once a start
        if (!player.isArtificial) try { platform.accounts.Characters.seen(player.details.username) } catch (_: Exception) {}
        // academy: its trades count against its login's exchange limits (platform.market.LimitHolder)
        if (!player.isArtificial) try { platform.market.LimitHolder.seen(player) } catch (_: Exception) {}
        // academy: a staff login's other characters show a crown (platform.live.Staff.crown)
        if (!player.isArtificial) try { platform.live.Staff.crown(player) } catch (_: Exception) {}
        // academy: at a game client, however short the visit (the staff portal's Players page: platform.live.Visitors)
        if (!player.isArtificial && session !is platform.agent.AgentSession) platform.live.Academy.sawPerson(platform.live.Live.key(player))
        Repository.addPlayer(player)
        session.lastPing = System.currentTimeMillis()
        try {
            LoginParser(player.details).initialize(player, opcode == RECONNECT_LOGIN_OP)
            afterAnswered(player) { sendMSEvents(player) }
        } catch (e: Exception) {
            e.printStackTrace()
            session.disconnect()
        }
    }

    /**
     * [address]'s own limit from account_limit_exceptions.conf in the configs folder (`[exceptions]`, then
     * `"<address>" = n`): n new accounts a day and n characters at once where the world's are fewer, never fewer; null
     * when it is not listed. The file is the host's own (deploy/README.md, Load test), reread when it changes; an IPv6
     * address matches however it is spelled.
     */
    internal fun exception(address: String?): Int? {
        if (address.isNullOrEmpty()) return null
        val f = File(ServerConstants.CONFIG_PATH + "account_limit_exceptions.conf")
        if (!f.exists()) return null
        return try {
            val stamp = "${f.path}@${f.lastModified()}"
            if (stamp != exceptionsRead) { exceptionData = Toml().read(f); exceptionsRead = stamp }
            val key = sameAddress(address)
            exceptionData?.getTable("exceptions")?.toMap()?.entries
                ?.firstOrNull { sameAddress(it.key.removeSurrounding("\"")) == key }?.let { (it.value as Number).toInt() }
        } catch (e: Exception) {
            log(this::class.java, Log.ERR, "account_limit_exceptions.conf: ${e.message}")
            null
        }
    }

    internal fun checkAccountLimit(ipAddress: String, username: String): Boolean {
        val accountLimit = maxOf(ServerConstants.DAILY_ACCOUNT_LIMIT, exception(ipAddress) ?: 0)

        val archive = ServerStore.getArchive("daily-accounts")
        val accounts = archive.getList<String>(ipAddress)
        if (username in accounts) return true

        if (accounts.size >= accountLimit)
            return false

        archive.addToList(ipAddress, username)
        return true
    }

    /** Ticks a login's social events wait at most for its answer (a login can be held a few ticks). */
    private const val ANSWER_WAIT_TICKS = 100

    /**
     * [send] once [player]'s login has been answered: at once if it has, else on the first tick after; never for a
     * session that closed or a login not answered within [ANSWER_WAIT_TICKS]. LoginParser only hands the login to the
     * tick, the management queue answers the friends list, its loaded state and the channel rejoin at once, and the
     * session drops every packet but the login's answer until that has gone: sent then, the client never hears its list
     * is loaded and draws every friend's name blank.
     */
    internal fun afterAnswered(player: Player, send: () -> Unit) {
        if (answered(player.details.session)) return send()
        GameWorld.Pulser.submit(object : Pulse(1) {
            var waited = 0
            override fun pulse(): Boolean {
                val session = player.details.session
                if (session == null || !session.isActive) return true
                if (answered(session)) { send(); return true }
                return ++waited >= ANSWER_WAIT_TICKS
            }
        })
    }

    private fun answered(session: IoSession?) = session != null && session.producer !is LoginEventProducer

    private fun sendMSEvents(player: Player) {
        val details = player.details
        val statusEvent = PlayerStatusUpdate.newBuilder()
        statusEvent.username = details.username
        statusEvent.world = GameWorld.settings!!.worldId
        statusEvent.notifyFriendsOnly = false
        publish(statusEvent.build())

        val contactEvent = RequestContactInfo.newBuilder()
        contactEvent.username = details.username
        contactEvent.world = GameWorld.settings!!.worldId
        publish(contactEvent.build())

        val channel = platform.live.GlobalChannel.atLogin(player) // academy: the last channel, else Global
        if (channel != null && details.communication.clan == null) {
            val clanEvent = JoinClanRequest.newBuilder()
            clanEvent.username = details.username
            clanEvent.clanName = channel
            player.setAttribute(platform.live.GlobalChannel.JOINING, true)
            publish(clanEvent.build())
        }
    }
}
